import React, { useEffect, useState } from 'react';
import { CheckCircle2, Play, RotateCcw, ShieldCheck } from 'lucide-react';
import type { AppConfig, EngineSnapshot } from '../gesture_ctrl/core/types';

interface CalibrationPanelProps {
  config: AppConfig;
  snapshot: EngineSnapshot | null;
  cameraActive: boolean;
  delegateLabel: string;
  modelBytes: number;
  isSecureContext: boolean;
  onStartCamera: () => void;
  onApplyCalibration: (update: AppConfig['calibration'], pinchEngage: number, pinchRelease: number) => void;
  onGoSandbox: () => void;
}

type CalPhase = 'idle' | 'open' | 'pinch' | 'done';

export const CalibrationPanel: React.FC<CalibrationPanelProps> = ({
  config,
  snapshot,
  cameraActive,
  delegateLabel,
  modelBytes,
  isSecureContext,
  onStartCamera,
  onApplyCalibration,
  onGoSandbox,
}) => {
  const [phase, setPhase] = useState<CalPhase>('idle');
  const [countdown, setCountdown] = useState(0);
  const [openSamples, setOpenSamples] = useState<number[]>([]);
  const [pinchSamples, setPinchSamples] = useState<number[]>([]);
  const [spanSamples, setSpanSamples] = useState<number[]>([]);

  useEffect(() => {
    if (phase !== 'open' && phase !== 'pinch') return;
    if (!snapshot?.trackingActive) return;

    if (phase === 'open') {
      setOpenSamples((prev) => [...prev.slice(-30), snapshot.pinchRatio]);
      if (snapshot.features) {
        setSpanSamples((prev) => [...prev.slice(-30), snapshot.features!.palmSpan]);
      }
    } else if (phase === 'pinch') {
      setPinchSamples((prev) => [...prev.slice(-30), snapshot.pinchRatio]);
    }
  }, [phase, snapshot]);

  useEffect(() => {
    if (phase !== 'open' && phase !== 'pinch') return;
    const timer = window.setInterval(() => {
      setCountdown((c) => {
        if (c <= 1) {
          if (phase === 'open') {
            setPhase('pinch');
            return 2;
          }
          setPhase('done');
          return 0;
        }
        return c - 1;
      });
    }, 1000);
    return () => window.clearInterval(timer);
  }, [phase]);

  useEffect(() => {
    if (phase !== 'done') return;
    const openAvg =
      openSamples.length > 0
        ? openSamples.reduce((a, b) => a + b, 0) / openSamples.length
        : 0.72;
    const pinchAvg =
      pinchSamples.length > 0
        ? pinchSamples.reduce((a, b) => a + b, 0) / pinchSamples.length
        : 0.18;
    const spanAvg =
      spanSamples.length > 0
        ? spanSamples.reduce((a, b) => a + b, 0) / spanSamples.length
        : 0.2;

    const delta = Math.max(0.22, openAvg - pinchAvg);
    const engage = Math.min(0.4, Math.max(0.18, pinchAvg + delta * 0.24));
    const release = Math.min(0.55, Math.max(engage + 0.08, pinchAvg + delta * 0.44));

    onApplyCalibration(
      {
        calibratedAt: new Date().toISOString(),
        palmSpan: Number(spanAvg.toFixed(3)),
        openPinchRatio: Number(openAvg.toFixed(3)),
        closedPinchRatio: Number(pinchAvg.toFixed(3)),
        recommendedPinchEngage: Number(engage.toFixed(2)),
        recommendedPinchRelease: Number(release.toFixed(2)),
      },
      Number(engage.toFixed(2)),
      Number(release.toFixed(2)),
    );
  }, [phase]);

  const startWizard = () => {
    setOpenSamples([]);
    setPinchSamples([]);
    setSpanSamples([]);
    setPhase('open');
    setCountdown(3);
  };

  return (
    <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
      {/* Left: 60-Second Preflight Checklist */}
      <div className="bg-[#15181F] border border-[#252932] rounded-xl p-6 space-y-5">
        <div>
          <h2 className="text-lg font-semibold text-[#F1F3F6]">Preflight Check</h2>
          <p className="text-xs text-[#949BA8] mt-1">
            Verify local browser runtime, self-hosted model bundle, and camera permissions before calibrating.
          </p>
        </div>

        <div className="divide-y divide-[#20242D] text-sm">
          <CheckRow
            label="Secure Context (HTTPS / localhost)"
            value={isSecureContext ? 'Ready' : 'Required'}
            ok={isSecureContext}
          />
          <CheckRow
            label="MediaPipe Model Bundle (self-hosted)"
            value={modelBytes > 0 ? `${(modelBytes / 1024 / 1024).toFixed(1)} MB binary` : 'Loaded on camera start'}
            ok={true}
          />
          <CheckRow
            label="Inference Delegate"
            value={cameraActive ? `${delegateLabel} active` : 'GPU with CPU fallback'}
            ok={true}
          />
          <CheckRow
            label="Webcam Stream"
            value={cameraActive ? 'Connected' : 'Off (Virtual Hand active)'}
            ok={cameraActive}
          />
          <CheckRow
            label="Privacy Guarantee"
            value="0 frames uploaded · 0 video saved"
            ok={true}
          />
        </div>

        {!cameraActive && (
          <button
            type="button"
            onClick={onStartCamera}
            className="inline-flex items-center gap-2 px-4 py-2 text-xs font-medium bg-[#3B82F6] hover:bg-[#2563EB] text-white rounded-md transition-colors"
          >
            <ShieldCheck className="w-4 h-4" />
            Enable Webcam for Live Calibration
          </button>
        )}
      </div>

      {/* Right: 5-Second Personal Hand Calibration */}
      <div className="bg-[#15181F] border border-[#252932] rounded-xl p-6 space-y-5">
        <div>
          <h2 className="text-lg font-semibold text-[#F1F3F6]">5-Second Hand Calibration</h2>
          <p className="text-xs text-[#949BA8] mt-1">
            Captures your comfortable palm span, open hand baseline, and pinch touch ratio to set hysteresis thresholds automatically.
          </p>
        </div>

        <div className="bg-[#0E1014] border border-[#252932] rounded-lg p-5 min-h-[140px] flex flex-col items-center justify-center text-center">
          {phase === 'idle' && (
            <>
              <p className="text-sm font-medium text-[#F1F3F6]">Ready to calibrate</p>
              <p className="text-xs text-[#949BA8] mt-1 max-w-sm">
                Works with either your real webcam hand or the Virtual Hand pad. Rest your elbow comfortably and click Start.
              </p>
            </>
          )}
          {phase === 'open' && (
            <>
              <p className="text-sm font-semibold text-[#4ADE80]">Step 1 of 2 · Hold Open Palm</p>
              <p className="text-3xl font-mono tabular-nums text-[#F1F3F6] mt-2">{countdown}s</p>
              <p className="text-xs text-[#949BA8] mt-1">
                Collected {openSamples.length} frames
              </p>
            </>
          )}
          {phase === 'pinch' && (
            <>
              <p className="text-sm font-semibold text-[#FBBF24]">Step 2 of 2 · Touch Thumb & Index</p>
              <p className="text-3xl font-mono tabular-nums text-[#F1F3F6] mt-2">{countdown}s</p>
              <p className="text-xs text-[#949BA8] mt-1">
                Collected {pinchSamples.length} frames
              </p>
            </>
          )}
          {phase === 'done' && (
            <>
              <CheckCircle2 className="w-7 h-7 text-[#4ADE80] mb-2" />
              <p className="text-sm font-semibold text-[#F1F3F6]">Calibration Saved</p>
              <p className="text-xs text-[#949BA8] font-mono tabular-nums mt-1">
                Engage &le; {config.calibration.recommendedPinchEngage.toFixed(2)} · Release &ge; {config.calibration.recommendedPinchRelease.toFixed(2)}
              </p>
            </>
          )}
        </div>

        <div className="grid grid-cols-3 gap-3 text-xs">
          <MetricBox label="Palm Span" value={config.calibration.palmSpan.toFixed(3)} />
          <MetricBox label="Open Ratio" value={config.calibration.openPinchRatio.toFixed(2)} />
          <MetricBox label="Pinch Ratio" value={config.calibration.closedPinchRatio.toFixed(2)} />
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={startWizard}
            className="inline-flex items-center gap-1.5 px-4 py-2 text-xs font-medium bg-[#3B82F6] hover:bg-[#2563EB] text-white rounded-md transition-colors"
          >
            {phase === 'done' ? <RotateCcw className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
            {phase === 'done' ? 'Recalibrate' : 'Start 5s Calibration'}
          </button>
          <button
            type="button"
            onClick={onGoSandbox}
            className="px-4 py-2 text-xs font-medium border border-[#252932] hover:bg-[#1E232D] text-[#F1F3F6] rounded-md transition-colors"
          >
            Open Practice Sandbox
          </button>
        </div>
      </div>
    </div>
  );
};

const CheckRow: React.FC<{ label: string; value: string; ok: boolean }> = ({ label, value, ok }) => (
  <div className="py-2.5 flex items-center justify-between gap-4">
    <span className="text-[#C9CFD9]">{label}</span>
    <span className={`text-xs font-mono tabular-nums ${ok ? 'text-[#4ADE80]' : 'text-[#FBBF24]'}`}>
      {value}
    </span>
  </div>
);

const MetricBox: React.FC<{ label: string; value: string }> = ({ label, value }) => (
  <div className="bg-[#0E1014] border border-[#252932] rounded-lg px-3 py-2">
    <p className="text-[#949BA8]">{label}</p>
    <p className="font-mono tabular-nums text-sm text-[#F1F3F6] mt-0.5">{value}</p>
  </div>
);
