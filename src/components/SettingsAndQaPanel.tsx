import React, { useState } from 'react';
import { CheckCircle2, Download, Play, RotateCcw, Upload, XCircle } from 'lucide-react';
import type { AppConfig } from '../gesture_ctrl/core/types';
import { DEFAULT_CONFIG, parseConfigJson } from '../gesture_ctrl/config/defaults';
import { runAllQaTests, type QaTestResult } from '../gesture_ctrl/qa/qaSuite';

interface SettingsAndQaPanelProps {
  config: AppConfig;
  onUpdateConfig: (next: AppConfig) => void;
}

export const SettingsAndQaPanel: React.FC<SettingsAndQaPanelProps> = ({
  config,
  onUpdateConfig,
}) => {
  const [qaResults, setQaResults] = useState<QaTestResult[] | null>(null);
  const [importError, setImportError] = useState<string | null>(null);

  const patch = (fn: (draft: AppConfig) => void) => {
    const next = structuredClone(config);
    fn(next);
    onUpdateConfig(next);
  };

  const handleExport = () => {
    const blob = new Blob([JSON.stringify(config, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'air-gesture-config.json';
    a.click();
    URL.revokeObjectURL(url);
  };

  const handleImport = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      try {
        const parsed = parseConfigJson(String(reader.result ?? ''));
        onUpdateConfig(parsed);
        setImportError(null);
      } catch (err) {
        setImportError(err instanceof Error ? err.message : 'Invalid JSON config');
      }
    };
    reader.readAsText(file);
    e.target.value = '';
  };

  const passCount = qaResults ? qaResults.filter((r) => r.passed).length : 0;

  return (
    <div className="space-y-6">
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* Smoothing & Active Zone */}
        <div className="bg-[#15181F] border border-[#252932] rounded-xl p-6 space-y-5">
          <div className="flex items-center justify-between gap-2">
            <div>
              <h2 className="text-base font-semibold text-[#F1F3F6]">One Euro Filter & Ergonomics</h2>
              <p className="text-xs text-[#949BA8] mt-0.5">
                Speed-adaptive smoothing tuned separately for music, laser aiming, and low-latency games.
              </p>
            </div>
          </div>

          <div className="space-y-4">
            <SliderField
              label="Baseline Min Cutoff (Hz)"
              value={config.smoothing.minCutoff}
              min={0.3}
              max={3.0}
              step={0.1}
              display={`${config.smoothing.minCutoff.toFixed(1)} Hz`}
              onChange={(v) => patch((d) => { d.smoothing.minCutoff = v; })}
            />
            <SliderField
              label="Speed Slope (Beta)"
              value={config.smoothing.beta}
              min={0.0}
              max={0.1}
              step={0.001}
              display={config.smoothing.beta.toFixed(3)}
              onChange={(v) => patch((d) => { d.smoothing.beta = v; })}
            />
            <SliderField
              label="Laser Pointer Min Cutoff"
              value={config.slides.laserMinCutoff}
              min={0.2}
              max={1.5}
              step={0.1}
              display={`${config.slides.laserMinCutoff.toFixed(1)} Hz`}
              onChange={(v) => patch((d) => { d.slides.laserMinCutoff = v; })}
            />
            <SliderField
              label="Game Steer Dead Zone"
              value={config.game.steerDeadZone}
              min={0.0}
              max={0.3}
              step={0.01}
              display={`${Math.round(config.game.steerDeadZone * 100)}%`}
              onChange={(v) => patch((d) => { d.game.steerDeadZone = v; })}
            />
            <SliderField
              label="Idle Auto-Sleep"
              value={config.idleSleepMs / 1000}
              min={5}
              max={60}
              step={1}
              display={`${Math.round(config.idleSleepMs / 1000)}s`}
              onChange={(v) => patch((d) => { d.idleSleepMs = v * 1000; })}
            />
          </div>

          <div className="flex flex-wrap items-center gap-4 pt-2 border-t border-[#252932] text-xs text-[#C9CFD9]">
            <label className="inline-flex items-center gap-2 cursor-pointer">
              <input
                type="checkbox"
                checked={config.mirror}
                onChange={(e) => patch((d) => { d.mirror = e.target.checked; })}
                className="accent-[#3B82F6]"
              />
              Mirror webcam frame
            </label>
            <label className="inline-flex items-center gap-2 cursor-pointer">
              <input
                type="checkbox"
                checked={config.showSkeleton}
                onChange={(e) => patch((d) => { d.showSkeleton = e.target.checked; })}
                className="accent-[#3B82F6]"
              />
              Show 21-point skeleton
            </label>
          </div>
        </div>

        {/* Thresholds & Hysteresis */}
        <div className="bg-[#15181F] border border-[#252932] rounded-xl p-6 space-y-5">
          <div>
            <h2 className="text-base font-semibold text-[#F1F3F6]">Gesture Guardrails & Config</h2>
            <p className="text-xs text-[#949BA8] mt-0.5">
              Dual hysteresis thresholds, hold durations, and validated JSON import/export.
            </p>
          </div>

          <div className="space-y-4">
            <SliderField
              label="Pinch Engage Threshold"
              value={config.music.pinchEngage}
              min={0.14}
              max={0.42}
              step={0.01}
              display={config.music.pinchEngage.toFixed(2)}
              onChange={(v) => patch((d) => {
                d.music.pinchEngage = v;
                if (d.music.pinchRelease < v + 0.06) d.music.pinchRelease = Number((v + 0.06).toFixed(2));
              })}
            />
            <SliderField
              label="Pinch Release Threshold"
              value={config.music.pinchRelease}
              min={0.22}
              max={0.6}
              step={0.01}
              display={config.music.pinchRelease.toFixed(2)}
              onChange={(v) => patch((d) => {
                d.music.pinchRelease = Math.max(v, Number((d.music.pinchEngage + 0.05).toFixed(2)));
              })}
            />
            <SliderField
              label="Music Wave Retraction Lockout"
              value={config.music.waveRetractionLockoutMs}
              min={400}
              max={1400}
              step={20}
              display={`${config.music.waveRetractionLockoutMs} ms`}
              onChange={(v) => patch((d) => { d.music.waveRetractionLockoutMs = v; })}
            />
            <SliderField
              label="Mute Fist Hold Duration"
              value={config.music.muteHoldMs}
              min={500}
              max={1600}
              step={50}
              display={`${config.music.muteHoldMs} ms`}
              onChange={(v) => patch((d) => { d.music.muteHoldMs = v; })}
            />
          </div>

          {importError && (
            <p className="text-xs text-[#FCA5A5] bg-[#451A1A]/70 border border-[#DC2626]/40 rounded px-3 py-2">
              {importError}
            </p>
          )}

          <div className="flex flex-wrap items-center gap-2 pt-2 border-t border-[#252932]">
            <button
              type="button"
              onClick={handleExport}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium border border-[#252932] hover:bg-[#1E232D] text-[#F1F3F6] rounded-md transition-colors"
            >
              <Download className="w-3.5 h-3.5" />
              Export JSON
            </button>
            <label className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium border border-[#252932] hover:bg-[#1E232D] text-[#F1F3F6] rounded-md transition-colors cursor-pointer">
              <Upload className="w-3.5 h-3.5" />
              Import JSON
              <input type="file" accept="application/json" onChange={handleImport} className="hidden" />
            </label>
            <button
              type="button"
              onClick={() => onUpdateConfig(structuredClone(DEFAULT_CONFIG))}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-[#949BA8] hover:text-[#F1F3F6] rounded-md transition-colors"
            >
              <RotateCcw className="w-3.5 h-3.5" />
              Reset Defaults
            </button>
          </div>
        </div>
      </div>

      {/* Automated 12-Test Offline QA Replay Runner */}
      <div className="bg-[#15181F] border border-[#252932] rounded-xl overflow-hidden">
        <div className="px-6 py-4 border-b border-[#252932] flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="text-base font-semibold text-[#F1F3F6]">Automated QA Replay Suite (QA-01 to QA-12)</h2>
            <p className="text-xs text-[#949BA8] mt-0.5">
              Deterministic coordinate-sequence tests validating invariance, hysteresis, retraction suppression, dropout release, and fault recovery.
            </p>
          </div>
          <div className="flex items-center gap-3">
            {qaResults && (
              <span className="text-xs font-mono tabular-nums text-[#E5E7EB]">
                {passCount} / {qaResults.length} Passed
              </span>
            )}
            <button
              type="button"
              onClick={() => setQaResults(runAllQaTests())}
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 text-xs font-medium bg-[#3B82F6] hover:bg-[#2563EB] text-white rounded-md transition-colors whitespace-nowrap"
            >
              <Play className="w-3.5 h-3.5" />
              Run All 12 Tests
            </button>
          </div>
        </div>

        <div className="divide-y divide-[#1E222B]">
          {!qaResults ? (
            <p className="px-6 py-8 text-xs text-[#6B7280] text-center">
              Click "Run All 12 Tests" to execute the offline coordinate replay suite against the live gesture engine.
            </p>
          ) : (
            qaResults.map((r) => (
              <div key={r.id} className="px-6 py-2.5 flex items-center justify-between gap-4 text-xs">
                <div className="flex items-center gap-3 min-w-0">
                  {r.passed ? (
                    <CheckCircle2 className="w-4 h-4 text-[#4ADE80] shrink-0" />
                  ) : (
                    <XCircle className="w-4 h-4 text-[#F87171] shrink-0" />
                  )}
                  <span className="font-mono text-[#949BA8] shrink-0">{r.id}</span>
                  <span className="text-[#F1F3F6] font-medium truncate">{r.name}</span>
                </div>
                <div className="flex items-center gap-3 shrink-0 text-right">
                  <span className="text-[#949BA8] hidden md:inline">{r.detail}</span>
                  <span className="font-mono tabular-nums text-[#6B7280]">{r.durationMs.toFixed(1)} ms</span>
                </div>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
};

interface SliderFieldProps {
  label: string;
  value: number;
  min: number;
  max: number;
  step: number;
  display: string;
  onChange: (v: number) => void;
}

const SliderField: React.FC<SliderFieldProps> = ({
  label,
  value,
  min,
  max,
  step,
  display,
  onChange,
}) => (
  <div className="space-y-1.5">
    <div className="flex items-center justify-between text-xs">
      <span className="text-[#C9CFD9]">{label}</span>
      <span className="font-mono tabular-nums text-[#F1F3F6]">{display}</span>
    </div>
    <input
      type="range"
      min={min}
      max={max}
      step={step}
      value={value}
      onChange={(e) => onChange(Number(e.target.value))}
      className="w-full"
    />
  </div>
);
