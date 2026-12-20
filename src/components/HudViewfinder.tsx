import React, { useEffect, useRef } from 'react';
import { Camera, CameraOff, Hand, MoveHorizontal, Pause, Play, Sparkles, Video } from 'lucide-react';
import { HAND_CONNECTIONS, type AppConfig, type EngineSnapshot } from '../gesture_ctrl/core/types';
import type { VirtualPose } from '../gesture_ctrl/simulation/syntheticHand';

interface HudViewfinderProps {
  config: AppConfig;
  snapshot: EngineSnapshot | null;
  cameraActive: boolean;
  cameraLoading: boolean;
  cameraError: string | null;
  delegateLabel: string;
  videoRef: React.RefObject<HTMLVideoElement | null>;
  mirrorCanvasRef: React.RefObject<HTMLCanvasElement | null>;
  useVirtualHand: boolean;
  virtualPose: VirtualPose;
  onStartCamera: () => void;
  onStopCamera: () => void;
  onToggleVirtualHand: (enabled: boolean) => void;
  onVirtualPoseChange: (pose: VirtualPose) => void;
  onVirtualMove: (nx: number, ny: number) => void;
  onVirtualWave: (dir: 'left' | 'right') => void;
  onVirtualFlickUp: () => void;
  onToggleClutch: () => void;
}

const POSE_OPTIONS: Array<{ id: VirtualPose; label: string }> = [
  { id: 'open_palm', label: 'Open Palm' },
  { id: 'pinch', label: 'Pinch' },
  { id: 'fist', label: 'Fist' },
  { id: 'index_point', label: 'Point' },
  { id: 'two_finger', label: 'Two Finger' },
  { id: 'relaxed', label: 'Relaxed' },
];

export const HudViewfinder: React.FC<HudViewfinderProps> = ({
  config,
  snapshot,
  cameraActive,
  cameraLoading,
  cameraError,
  delegateLabel,
  videoRef,
  mirrorCanvasRef,
  useVirtualHand,
  virtualPose,
  onStartCamera,
  onStopCamera,
  onToggleVirtualHand,
  onVirtualPoseChange,
  onVirtualMove,
  onVirtualWave,
  onVirtualFlickUp,
  onToggleClutch,
}) => {
  const overlayRef = useRef<HTMLCanvasElement | null>(null);
  const stageRef = useRef<HTMLDivElement | null>(null);

  // Draw HUD overlay: active control zone, 21-point skeleton, hold progress ring, laser dot
  useEffect(() => {
    const canvas = overlayRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const w = canvas.width;
    const h = canvas.height;
    ctx.clearRect(0, 0, w, h);

    // 1. Subtle coordinate grid when in Virtual Hand mode
    if (useVirtualHand && !cameraActive) {
      ctx.strokeStyle = 'rgba(255,255,255,0.04)';
      ctx.lineWidth = 1;
      const step = 48;
      for (let x = step; x < w; x += step) {
        ctx.beginPath();
        ctx.moveTo(x, 0);
        ctx.lineTo(x, h);
        ctx.stroke();
      }
      for (let y = step; y < h; y += step) {
        ctx.beginPath();
        ctx.moveTo(0, y);
        ctx.lineTo(w, y);
        ctx.stroke();
      }
    }

    // 2. Lower-center Active Control Zone box
    const z = config.activeZone;
    const zx = z.xMin * w;
    const zy = z.yMin * h;
    const zw = (z.xMax - z.xMin) * w;
    const zh = (z.yMax - z.yMin) * h;

    const zoneColor =
      snapshot?.clutchState === 'active'
        ? snapshot.inActiveZone
          ? 'rgba(22, 163, 74, 0.72)'
          : 'rgba(22, 163, 74, 0.35)'
        : snapshot?.clutchState === 'arming'
          ? 'rgba(217, 119, 6, 0.75)'
          : 'rgba(148, 155, 168, 0.42)';

    ctx.fillStyle =
      snapshot?.inActiveZone && snapshot.clutchState === 'active'
        ? 'rgba(22, 163, 74, 0.05)'
        : 'rgba(255, 255, 255, 0.015)';
    ctx.fillRect(zx, zy, zw, zh);

    ctx.save();
    ctx.strokeStyle = zoneColor;
    ctx.lineWidth = 1.5;
    ctx.setLineDash([6, 5]);
    ctx.strokeRect(zx, zy, zw, zh);
    ctx.restore();

    // Active zone neutral dead zone indicator in Game mode
    if (config.activeMode === 'game') {
      const dzW = zw * config.game.steerDeadZone;
      const cx = zx + zw * 0.5;
      ctx.fillStyle = 'rgba(59, 130, 246, 0.09)';
      ctx.fillRect(cx - dzW * 0.5, zy, dzW, zh);
      ctx.strokeStyle = 'rgba(59, 130, 246, 0.35)';
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(cx, zy);
      ctx.lineTo(cx, zy + zh);
      ctx.stroke();
    }

    ctx.font = '500 11px "JetBrains Mono", monospace';
    ctx.fillStyle = 'rgba(226, 232, 240, 0.72)';
    ctx.fillText('Active Control Zone', zx + 10, zy + 18);

    // 3. 21-point hand skeleton & landmarks
    const lms = snapshot?.smoothedLandmarks;
    if (lms && config.showSkeleton) {
      const boneColor =
        snapshot.clutchState === 'active'
          ? 'rgba(59, 130, 246, 0.85)'
          : snapshot.clutchState === 'arming'
            ? 'rgba(217, 119, 6, 0.85)'
            : 'rgba(148, 155, 168, 0.65)';

      ctx.strokeStyle = boneColor;
      ctx.lineWidth = 2;
      for (const [a, b] of HAND_CONNECTIONS) {
        const pa = lms[a];
        const pb = lms[b];
        if (!pa || !pb) continue;
        ctx.beginPath();
        ctx.moveTo(pa.x * w, pa.y * h);
        ctx.lineTo(pb.x * w, pb.y * h);
        ctx.stroke();
      }

      // Joints
      lms.forEach((p, idx) => {
        const isTip = idx === 4 || idx === 8 || idx === 12 || idx === 16 || idx === 20;
        const isKey = idx === 0 || idx === 9;
        ctx.beginPath();
        ctx.arc(p.x * w, p.y * h, isTip ? 4.5 : isKey ? 4 : 2.6, 0, Math.PI * 2);
        ctx.fillStyle =
          snapshot.isPinched && (idx === 4 || idx === 8)
            ? '#22C55E'
            : isTip
              ? '#F8FAFC'
              : isKey
                ? '#3B82F6'
                : 'rgba(226, 232, 240, 0.8)';
        ctx.fill();
      });

      // Pinch vector line (4 <-> 8)
      const thumb = lms[4];
      const index = lms[8];
      if (thumb && index) {
        ctx.beginPath();
        ctx.strokeStyle = snapshot.isPinched ? '#22C55E' : 'rgba(255,255,255,0.35)';
        ctx.lineWidth = snapshot.isPinched ? 2.5 : 1.2;
        ctx.moveTo(thumb.x * w, thumb.y * h);
        ctx.lineTo(index.x * w, index.y * h);
        ctx.stroke();
      }

      // 4. Radial Hold Progress Ring (Fist Mute / Open-Palm Clutch)
      if (snapshot.holdProgress > 0.02 && lms[9]) {
        const rx = lms[9].x * w;
        const ry = lms[9].y * h;
        const radius = 34;
        ctx.beginPath();
        ctx.arc(rx, ry, radius, 0, Math.PI * 2);
        ctx.strokeStyle = 'rgba(255,255,255,0.18)';
        ctx.lineWidth = 4;
        ctx.stroke();

        ctx.beginPath();
        ctx.arc(
          rx,
          ry,
          radius,
          -Math.PI / 2,
          -Math.PI / 2 + Math.PI * 2 * snapshot.holdProgress,
        );
        ctx.strokeStyle = snapshot.clutchState === 'arming' ? '#D97706' : '#22C55E';
        ctx.lineWidth = 4;
        ctx.lineCap = 'round';
        ctx.stroke();

        if (snapshot.holdLabel) {
          ctx.font = '600 11px "DM Sans", sans-serif';
          ctx.fillStyle = '#F8FAFC';
          ctx.textAlign = 'center';
          ctx.fillText(snapshot.holdLabel, rx, ry - radius - 10);
          ctx.textAlign = 'left';
        }
      }
    }

    // 5. Laser pointer preview inside camera HUD
    if (snapshot?.laserPoint) {
      const lx = snapshot.laserPoint.x * w;
      const ly = snapshot.laserPoint.y * h;
      ctx.beginPath();
      ctx.arc(lx, ly, 12, 0, Math.PI * 2);
      ctx.fillStyle = 'rgba(239, 68, 68, 0.28)';
      ctx.fill();
      ctx.beginPath();
      ctx.arc(lx, ly, 4.5, 0, Math.PI * 2);
      ctx.fillStyle = '#EF4444';
      ctx.fill();
    }
  }, [snapshot, config, cameraActive, useVirtualHand]);

  const handlePointer = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!useVirtualHand || cameraActive) return;
    const rect = stageRef.current?.getBoundingClientRect();
    if (!rect || rect.width <= 0 || rect.height <= 0) return;
    const nx = Math.min(0.95, Math.max(0.05, (e.clientX - rect.left) / rect.width));
    const ny = Math.min(0.95, Math.max(0.05, (e.clientY - rect.top) / rect.height));
    onVirtualMove(nx, ny);
  };

  const clutchState = snapshot?.clutchState ?? 'sleeping';
  const badgeStyle =
    clutchState === 'active'
      ? 'bg-[#16A34A]/18 border-[#16A34A]/50 text-[#4ADE80]'
      : clutchState === 'arming'
        ? 'bg-[#D97706]/18 border-[#D97706]/50 text-[#FBBF24]'
        : 'bg-[#6B7280]/20 border-[#6B7280]/45 text-[#D1D5DB]';

  const badgeLabel =
    clutchState === 'active'
      ? 'Active'
      : clutchState === 'arming'
        ? 'Arming'
        : 'Sleeping';

  const pinchRatio = snapshot?.pinchRatio ?? 1;
  const engage = snapshot?.pinchEngageThreshold ?? config.music.pinchEngage;
  const release = snapshot?.pinchReleaseThreshold ?? config.music.pinchRelease;
  const pinchPct = Math.min(100, Math.max(0, ((1 - Math.min(1, pinchRatio)) / 1) * 100));
  const engagePct = Math.min(100, Math.max(0, (1 - engage) * 100));
  const releasePct = Math.min(100, Math.max(0, (1 - release) * 100));

  const modeLabel =
    config.activeMode === 'music'
      ? 'Music Control'
      : config.activeMode === 'slides'
        ? 'Slide Deck'
        : 'Browser Game';

  return (
    <div className="bg-[#15181F] border border-[#252932] rounded-xl overflow-hidden flex flex-col">
      {/* Top Diagnostic Header Bar */}
      <div className="px-4 py-3 border-b border-[#252932] flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3 text-sm">
          <button
            type="button"
            onClick={onToggleClutch}
            className={`px-2.5 py-1 text-xs font-semibold border rounded-md transition-colors whitespace-nowrap shrink-0 ${badgeStyle}`}
            title="Click or hold open palm for 1s to toggle gesture clutch"
          >
            {badgeLabel}
          </button>
          <span className="text-[#F1F3F6] font-medium whitespace-nowrap">{modeLabel}</span>
          <span className="text-[#4B5563]" aria-hidden="true">·</span>
          <span className="text-xs text-[#949BA8] font-mono tabular-nums whitespace-nowrap">
            {snapshot?.fps ?? 0} FPS
          </span>
          {delegateLabel !== 'none' && cameraActive && (
            <>
              <span className="text-[#4B5563]" aria-hidden="true">·</span>
              <span className="text-xs text-[#949BA8] whitespace-nowrap">{delegateLabel}</span>
            </>
          )}
        </div>

        <div className="flex items-center gap-2 shrink-0">
          {!cameraActive ? (
            <button
              type="button"
              onClick={onStartCamera}
              disabled={cameraLoading}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium bg-[#3B82F6] hover:bg-[#2563EB] disabled:opacity-60 text-white rounded-md transition-colors whitespace-nowrap shrink-0"
            >
              <Camera className="w-3.5 h-3.5" />
              {cameraLoading ? 'Starting...' : 'Start Camera'}
            </button>
          ) : (
            <button
              type="button"
              onClick={onStopCamera}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium bg-[#252932] hover:bg-[#323846] text-[#F1F3F6] rounded-md transition-colors whitespace-nowrap shrink-0"
            >
              <CameraOff className="w-3.5 h-3.5" />
              Stop Camera
            </button>
          )}
          {!cameraActive && (
            <button
              type="button"
              onClick={() => onToggleVirtualHand(!useVirtualHand)}
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium border rounded-md transition-colors whitespace-nowrap shrink-0 ${
                useVirtualHand
                  ? 'bg-[#252932] border-[#3B82F6]/60 text-[#F1F3F6]'
                  : 'bg-transparent border-[#252932] text-[#949BA8] hover:text-[#F1F3F6]'
              }`}
            >
              <Hand className="w-3.5 h-3.5" />
              Virtual Hand
            </button>
          )}
        </div>
      </div>

      {/* Main Mirrored Viewfinder Stage */}
      <div
        ref={stageRef}
        onPointerMove={handlePointer}
        onPointerDown={handlePointer}
        className="relative aspect-[4/3] w-full bg-[#0A0C10] overflow-hidden select-none touch-none"
      >
        {/* Hidden raw video element (single mirror flip is drawn to mirrorCanvasRef) */}
        <video
          ref={videoRef}
          playsInline
          muted
          autoPlay
          className="hidden"
        />

        {/* Mirrored capture frame canvas (single source of truth for inference & display) */}
        <canvas
          ref={mirrorCanvasRef}
          width={640}
          height={480}
          className={`absolute inset-0 w-full h-full object-cover ${cameraActive ? 'block' : 'hidden'}`}
        />

        {/* HUD Overlay Canvas */}
        <canvas
          ref={overlayRef}
          width={640}
          height={480}
          className="absolute inset-0 w-full h-full object-cover pointer-events-none"
        />

        {/* Empty / Error overlay when neither camera nor virtual hand is running */}
        {!cameraActive && !useVirtualHand && (
          <div className="absolute inset-0 flex flex-col items-center justify-center p-6 text-center bg-[#0A0C10]/90">
            <Video className="w-8 h-8 text-[#6B7280] mb-3" />
            <p className="text-sm font-medium text-[#F1F3F6]">Webcam is stopped</p>
            <p className="text-xs text-[#949BA8] mt-1 max-w-xs">
              Start your camera for local MediaPipe hand tracking, or switch to Virtual Hand to test every gesture with your mouse.
            </p>
            <div className="flex items-center gap-2 mt-4">
              <button
                type="button"
                onClick={onStartCamera}
                className="px-3.5 py-1.5 text-xs font-medium bg-[#3B82F6] hover:bg-[#2563EB] text-white rounded-md transition-colors"
              >
                Start Camera
              </button>
              <button
                type="button"
                onClick={() => onToggleVirtualHand(true)}
                className="px-3.5 py-1.5 text-xs font-medium border border-[#252932] hover:bg-[#1E232D] text-[#F1F3F6] rounded-md transition-colors"
              >
                Use Virtual Hand
              </button>
            </div>
          </div>
        )}

        {cameraError && (
          <div className="absolute top-3 left-3 right-3 px-3 py-2 bg-[#451A1A]/95 border border-[#DC2626]/50 rounded-md text-xs text-[#FCA5A5]">
            {cameraError}
          </div>
        )}

        {/* Quiet bottom-left pose readout */}
        <div className="absolute bottom-3 left-3 px-2.5 py-1 bg-[#0E1014]/85 border border-[#252932] rounded text-xs text-[#D1D5DB] flex items-center gap-2 pointer-events-none">
          <span>{snapshot?.activePoseLabel ?? 'No Hand'}</span>
          {snapshot?.retractionLockoutMs ? (
            <>
              <span className="text-[#4B5563]">·</span>
              <span className="text-[#FBBF24] font-mono tabular-nums">
                Lock {snapshot.retractionLockoutMs}ms
              </span>
            </>
          ) : null}
          {snapshot?.idleRemainingMs && snapshot.clutchState === 'active' ? (
            <>
              <span className="text-[#4B5563]">·</span>
              <span className="text-[#949BA8] font-mono tabular-nums">
                Idle {Math.ceil(snapshot.idleRemainingMs / 1000)}s
              </span>
            </>
          ) : null}
        </div>

        {/* Top-right wake/sleep quick button on canvas */}
        <button
          type="button"
          onClick={onToggleClutch}
          className="absolute bottom-3 right-3 inline-flex items-center gap-1.5 px-2.5 py-1 bg-[#0E1014]/85 hover:bg-[#1C212B] border border-[#252932] rounded text-xs text-[#F1F3F6] transition-colors"
        >
          {clutchState === 'active' ? <Pause className="w-3 h-3" /> : <Play className="w-3 h-3" />}
          {clutchState === 'active' ? 'Pause' : 'Wake'}
        </button>
      </div>

      {/* Live Pinch Meter (with engage/release hysteresis lines) */}
      <div className="px-4 py-3 border-t border-[#252932] space-y-2">
        <div className="flex items-center justify-between text-xs">
          <span className="text-[#949BA8]">Pinch proximity meter (4 ↔ 8 / palm span)</span>
          <span className="font-mono tabular-nums text-[#F1F3F6]">
            {pinchRatio.toFixed(2)} · E {engage.toFixed(2)} / R {release.toFixed(2)}
          </span>
        </div>
        <div className="relative h-2.5 bg-[#0E1014] border border-[#252932] rounded overflow-hidden">
          <div
            className={`h-full transition-[width] duration-75 ${
              snapshot?.isPinched ? 'bg-[#16A34A]' : 'bg-[#3B82F6]/75'
            }`}
            style={{ width: `${pinchPct}%` }}
          />
          {/* Release line */}
          <div
            className="absolute top-0 bottom-0 w-0.5 bg-[#F59E0B]"
            style={{ left: `${releasePct}%` }}
            title={`Release >= ${release.toFixed(2)}`}
          />
          {/* Engage line */}
          <div
            className="absolute top-0 bottom-0 w-0.5 bg-[#22C55E]"
            style={{ left: `${engagePct}%` }}
            title={`Engage <= ${engage.toFixed(2)}`}
          />
        </div>
      </div>

      {/* Virtual Hand Controls (shown when camera is off and Virtual Hand is enabled) */}
      {useVirtualHand && !cameraActive && (
        <div className="px-4 py-3 border-t border-[#252932] bg-[#11141A] space-y-2.5">
          <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-[#949BA8]">
            <span>Move mouse over the frame to steer the hand · hold pose below</span>
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={() => onVirtualWave('left')}
                className="inline-flex items-center gap-1 px-2 py-1 text-xs bg-[#1A1F29] hover:bg-[#252B39] border border-[#2B313E] text-[#E5E7EB] rounded transition-colors whitespace-nowrap"
              >
                <MoveHorizontal className="w-3 h-3" />
                Wave Left
              </button>
              <button
                type="button"
                onClick={() => onVirtualWave('right')}
                className="inline-flex items-center gap-1 px-2 py-1 text-xs bg-[#1A1F29] hover:bg-[#252B39] border border-[#2B313E] text-[#E5E7EB] rounded transition-colors whitespace-nowrap"
              >
                <MoveHorizontal className="w-3 h-3" />
                Wave Right
              </button>
              <button
                type="button"
                onClick={onVirtualFlickUp}
                className="inline-flex items-center gap-1 px-2 py-1 text-xs bg-[#1A1F29] hover:bg-[#252B39] border border-[#2B313E] text-[#E5E7EB] rounded transition-colors whitespace-nowrap"
              >
                <Sparkles className="w-3 h-3" />
                Flick Up
              </button>
            </div>
          </div>

          <div className="grid grid-cols-3 sm:grid-cols-6 gap-1.5">
            {POSE_OPTIONS.map((p) => (
              <button
                key={p.id}
                type="button"
                onClick={() => onVirtualPoseChange(p.id)}
                className={`px-2 py-1.5 text-xs font-medium rounded border transition-colors whitespace-nowrap ${
                  virtualPose === p.id
                    ? 'bg-[#3B82F6] border-[#3B82F6] text-white'
                    : 'bg-[#181C24] border-[#252932] text-[#C9CFD9] hover:bg-[#222732]'
                }`}
              >
                {p.label}
              </button>
            ))}
          </div>
        </div>
      )}
    </div>
  );
};
