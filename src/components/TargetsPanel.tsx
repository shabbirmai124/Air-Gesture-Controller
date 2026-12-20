import React, { useEffect, useRef, useState } from 'react';
import {
  ChevronLeft,
  ChevronRight,
  Pause,
  Play,
  SkipBack,
  SkipForward,
  Volume2,
  VolumeX,
} from 'lucide-react';
import type { EngineSnapshot, GestureEvent, ModeId } from '../gesture_ctrl/core/types';
import type { TrackInfo } from '../gesture_ctrl/targets/webAudioPlayer';

export const DEMO_SLIDES = [
  {
    index: 1,
    title: 'Zero-Cloud Local Vision',
    body: 'Every camera frame stays strictly inside browser memory. MediaPipe Tasks Hand Landmarker runs locally via self-hosted WebAssembly with automatic GPU to CPU fallback.',
    footer: 'Stage 1 · Capture & Inference',
  },
  {
    index: 2,
    title: 'Scale & Aspect Invariant Math',
    body: 'Horizontal coordinates are multiplied by frame aspect ratio before Euclidean measurement, and every distance is normalized by palm span from Wrist (0) to Middle MCP (9).',
    footer: 'Stage 2 · Feature Normalization',
  },
  {
    index: 3,
    title: 'Dual Hysteresis & Retraction Guards',
    body: 'Thumb-index pinch engages at 0.28 and releases at 0.38 to eliminate chattering. Dynamic waves enforce a 2:1 horizontal dominance ratio and 820 ms retraction lockout.',
    footer: 'Stage 3 · 4-State Machine',
  },
  {
    index: 4,
    title: 'Intentional Clutch & Safety Release',
    body: 'Active-zone containment pairs with a 1-second open-palm clutch toggle and 15-second idle sleep. Any tracking loss flushes filters and releases held game inputs.',
    footer: 'Stage 4 · Safety Architecture',
  },
];

interface TargetsPanelProps {
  mode: ModeId;
  onSelectMode: (mode: ModeId) => void;
  snapshot: EngineSnapshot | null;
  musicState: {
    playing: boolean;
    muted: boolean;
    volume: number;
    track: TrackInfo;
  };
  onPlayPause: () => void;
  onPrevTrack: () => void;
  onNextTrack: () => void;
  onVolumeChange: (vol: number) => void;
  onToggleMute: () => void;
  slideIndex: number;
  onSlideChange: (idx: number) => void;
  gameActionPulse: { type: 'jump' | 'boost'; seq: number } | null;
  recentEvents: GestureEvent[];
  onClearEvents: () => void;
}

const HIGH_SCORE_KEY = 'air_gesture_runner_best_v1';

export const TargetsPanel: React.FC<TargetsPanelProps> = ({
  mode,
  onSelectMode,
  snapshot,
  musicState,
  onPlayPause,
  onPrevTrack,
  onNextTrack,
  onVolumeChange,
  onToggleMute,
  slideIndex,
  onSlideChange,
  gameActionPulse,
  recentEvents,
  onClearEvents,
}) => {
  return (
    <div className="flex flex-col gap-4">
      {/* Mode Segmented Switcher */}
      <div className="bg-[#15181F] border border-[#252932] rounded-xl p-1 flex items-center gap-1">
        {(
          [
            { id: 'music', label: 'Music Control' },
            { id: 'slides', label: 'Slide Deck' },
            { id: 'game', label: 'Browser Game' },
          ] as const
        ).map((tab) => (
          <button
            key={tab.id}
            type="button"
            onClick={() => onSelectMode(tab.id)}
            className={`flex-1 px-3 py-2 text-xs font-medium rounded-lg transition-colors whitespace-nowrap ${
              mode === tab.id
                ? 'bg-[#252B37] text-[#F1F3F6]'
                : 'text-[#949BA8] hover:text-[#F1F3F6]'
            }`}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {/* Active Target Stage */}
      {mode === 'music' && (
        <div className="bg-[#15181F] border border-[#252932] rounded-xl p-5 space-y-5">
          <div className="flex items-start justify-between gap-4">
            <div>
              <p className="text-xs text-[#949BA8]">Local Web Audio Synth</p>
              <h3 className="text-lg font-semibold text-[#F1F3F6] mt-0.5">
                {musicState.track.title}
              </h3>
              <p className="text-xs text-[#949BA8] mt-0.5">
                {musicState.track.artist} · {musicState.track.bpm} BPM
              </p>
            </div>
            <span className="text-xs font-mono tabular-nums text-[#949BA8]">
              {musicState.muted ? 'MUTED' : `${musicState.volume}%`}
            </span>
          </div>

          <div className="flex items-center justify-center gap-3 py-2">
            <button
              type="button"
              onClick={onPrevTrack}
              className="p-2.5 rounded-lg border border-[#252932] hover:bg-[#1E232D] text-[#E5E7EB] transition-colors"
              aria-label="Previous track"
            >
              <SkipBack className="w-4 h-4" />
            </button>
            <button
              type="button"
              onClick={onPlayPause}
              className="p-3.5 rounded-full bg-[#3B82F6] hover:bg-[#2563EB] text-white transition-colors"
              aria-label={musicState.playing ? 'Pause' : 'Play'}
            >
              {musicState.playing ? <Pause className="w-5 h-5" /> : <Play className="w-5 h-5 ml-0.5" />}
            </button>
            <button
              type="button"
              onClick={onNextTrack}
              className="p-2.5 rounded-lg border border-[#252932] hover:bg-[#1E232D] text-[#E5E7EB] transition-colors"
              aria-label="Next track"
            >
              <SkipForward className="w-4 h-4" />
            </button>
          </div>

          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={onToggleMute}
              className="p-2 rounded-md border border-[#252932] hover:bg-[#1E232D] text-[#E5E7EB] transition-colors"
              aria-label={musicState.muted ? 'Unmute' : 'Mute'}
            >
              {musicState.muted ? <VolumeX className="w-4 h-4 text-[#F87171]" /> : <Volume2 className="w-4 h-4" />}
            </button>
            <input
              type="range"
              min={0}
              max={100}
              value={musicState.muted ? 0 : musicState.volume}
              onChange={(e) => onVolumeChange(Number(e.target.value))}
              className="flex-1"
              aria-label="Volume"
            />
            <span className="w-10 text-right text-xs font-mono tabular-nums text-[#E5E7EB]">
              {musicState.muted ? '0%' : `${musicState.volume}%`}
            </span>
          </div>

          <div className="border-t border-[#252932] pt-3 grid grid-cols-2 gap-x-4 gap-y-1.5 text-xs text-[#949BA8]">
            <span>Pinch tap · Play / Pause</span>
            <span>Pinch & slide Y · Volume</span>
            <span>Wave left / right · Tracks</span>
            <span>Hold fist 0.8s · Mute</span>
          </div>
        </div>
      )}

      {mode === 'slides' && (
        <div className="bg-[#15181F] border border-[#252932] rounded-xl p-5 space-y-4">
          <div className="relative aspect-[16/9] bg-[#0B0D12] border border-[#252932] rounded-lg p-6 flex flex-col justify-between overflow-hidden">
            <div className="flex items-center justify-between text-xs text-[#949BA8]">
              <span>Slide {slideIndex + 1} of {DEMO_SLIDES.length}</span>
              <span>{DEMO_SLIDES[slideIndex].footer}</span>
            </div>

            <div>
              <h3 className="text-xl font-semibold text-[#F1F3F6] leading-snug">
                {DEMO_SLIDES[slideIndex].title}
              </h3>
              <p className="text-sm text-[#B6BDC9] mt-2 max-w-lg leading-relaxed">
                {DEMO_SLIDES[slideIndex].body}
              </p>
            </div>

            <div className="flex items-center gap-1.5">
              {DEMO_SLIDES.map((s, idx) => (
                <button
                  key={s.index}
                  type="button"
                  onClick={() => onSlideChange(idx)}
                  className={`h-1.5 rounded-full transition-all ${
                    idx === slideIndex ? 'w-6 bg-[#3B82F6]' : 'w-1.5 bg-[#323846]'
                  }`}
                  aria-label={`Go to slide ${idx + 1}`}
                />
              ))}
            </div>

            {/* Rock-steady One Euro smoothed laser pointer */}
            {snapshot?.laserPoint && (
              <div
                className="pointer-events-none absolute w-4 h-4 -ml-2 -mt-2 rounded-full bg-[#EF4444] shadow-[0_0_16px_4px_rgba(239,68,68,0.65)] transition-none"
                style={{
                  left: `${snapshot.laserPoint.x * 100}%`,
                  top: `${snapshot.laserPoint.y * 100}%`,
                }}
              />
            )}
          </div>

          <div className="flex items-center justify-between gap-2">
            <button
              type="button"
              onClick={() => onSlideChange(Math.max(0, slideIndex - 1))}
              disabled={slideIndex === 0}
              className="inline-flex items-center gap-1 px-3 py-1.5 text-xs font-medium border border-[#252932] hover:bg-[#1E232D] disabled:opacity-40 text-[#F1F3F6] rounded-md transition-colors"
            >
              <ChevronLeft className="w-3.5 h-3.5" />
              Previous
            </button>
            <span className="text-xs text-[#949BA8]">
              Swipe L/R · Point index for laser · Open palm 1s to pause
            </span>
            <button
              type="button"
              onClick={() => onSlideChange(Math.min(DEMO_SLIDES.length - 1, slideIndex + 1))}
              disabled={slideIndex === DEMO_SLIDES.length - 1}
              className="inline-flex items-center gap-1 px-3 py-1.5 text-xs font-medium border border-[#252932] hover:bg-[#1E232D] disabled:opacity-40 text-[#F1F3F6] rounded-md transition-colors"
            >
              Next
              <ChevronRight className="w-3.5 h-3.5" />
            </button>
          </div>
        </div>
      )}

      {mode === 'game' && (
        <AirRunnerGame
          steerAxis={snapshot?.clutchState === 'active' ? (snapshot?.steerAxis ?? 0) : 0}
          actionPulse={gameActionPulse}
        />
      )}

      {/* Event Log (clean hairline rows, no pill clutter) */}
      <div className="bg-[#15181F] border border-[#252932] rounded-xl overflow-hidden">
        <div className="px-4 py-2.5 border-b border-[#252932] flex items-center justify-between">
          <span className="text-xs font-medium text-[#E5E7EB]">Dispatched Actions</span>
          <button
            type="button"
            onClick={onClearEvents}
            className="text-xs text-[#949BA8] hover:text-[#F1F3F6] transition-colors"
          >
            Clear
          </button>
        </div>
        <div className="max-h-44 overflow-y-auto divide-y divide-[#1E222B]">
          {recentEvents.length === 0 ? (
            <p className="px-4 py-5 text-xs text-[#6B7280] text-center">
              Wake the clutch and perform a gesture inside the active zone to see dispatched actions.
            </p>
          ) : (
            recentEvents.slice(0, 8).map((evt) => (
              <div key={evt.id} className="px-4 py-2 flex items-center justify-between gap-3 text-xs">
                <div className="min-w-0 truncate">
                  <span className="text-[#F1F3F6] font-medium">{evt.label}</span>
                  <span className="text-[#4B5563] mx-1.5">·</span>
                  <span className="text-[#949BA8]">{evt.detail}</span>
                </div>
                <span className="font-mono tabular-nums text-[#6B7280] shrink-0">
                  {(evt.timestampMs / 1000).toFixed(1)}s
                </span>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
};

interface AirRunnerGameProps {
  steerAxis: number;
  actionPulse: { type: 'jump' | 'boost'; seq: number } | null;
}

const AirRunnerGame: React.FC<AirRunnerGameProps> = ({ steerAxis, actionPulse }) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const steerRef = useRef(0);
  const [score, setScore] = useState(0);
  const [best, setBest] = useState(() => {
    try {
      return Number(localStorage.getItem(HIGH_SCORE_KEY) ?? 0) || 0;
    } catch {
      return 0;
    }
  });
  const [running, setRunning] = useState(true);

  const stateRef = useRef({
    px: 0.5,
    py: 0,
    vy: 0,
    boostTimer: 0,
    obstacles: [] as Array<{ x: number; y: number; w: number; h: number }>,
    spawnTimer: 0,
    score: 0,
  });

  useEffect(() => {
    steerRef.current = steerAxis;
  }, [steerAxis]);

  useEffect(() => {
    if (!actionPulse || !running) return;
    const st = stateRef.current;
    if (actionPulse.type === 'jump' && st.py <= 0.01) {
      st.vy = 1.65;
    } else if (actionPulse.type === 'boost') {
      st.boostTimer = 0.65;
      st.score += 15;
    }
  }, [actionPulse, running]);

  useEffect(() => {
    if (!running) return;
    let raf = 0;
    let last = performance.now();
    const canvas = canvasRef.current;
    const ctx = canvas?.getContext('2d');
    if (!canvas || !ctx) return;

    const loop = (now: number) => {
      const dt = Math.min(0.05, (now - last) / 1000);
      last = now;
      const st = stateRef.current;
      const w = canvas.width;
      const h = canvas.height;
      const groundY = h - 34;

      // Steer player horizontally with dead-zone-filtered palm position
      st.px = Math.min(0.92, Math.max(0.08, st.px + steerRef.current * dt * 0.92));

      // Jump physics
      if (st.py > 0 || st.vy > 0) {
        st.py += st.vy * dt;
        st.vy -= 4.2 * dt;
        if (st.py <= 0) {
          st.py = 0;
          st.vy = 0;
        }
      }

      if (st.boostTimer > 0) st.boostTimer = Math.max(0, st.boostTimer - dt);

      const speed = st.boostTimer > 0 ? 0.95 : 0.56;
      st.spawnTimer -= dt;
      if (st.spawnTimer <= 0) {
        st.obstacles.push({
          x: 0.1 + Math.random() * 0.8,
          y: 0,
          w: 0.07,
          h: 0.12,
        });
        st.spawnTimer = st.boostTimer > 0 ? 0.58 : 0.95;
      }

      st.obstacles.forEach((ob) => {
        ob.y += speed * dt;
      });
      st.obstacles = st.obstacles.filter((ob) => ob.y < 1.15);

      // Collision check
      const playerScreenY = groundY - st.py * 110;
      let hit = false;
      for (const ob of st.obstacles) {
        const oy = ob.y * groundY;
        if (Math.abs(ob.x - st.px) < 0.065 && oy > playerScreenY - 22 && oy < groundY + 12 && st.py < 0.25) {
          hit = true;
          break;
        }
      }

      if (hit && st.boostTimer <= 0) {
        st.obstacles = [];
        const finalScore = Math.floor(st.score);
        if (finalScore > best) {
          setBest(finalScore);
          try {
            localStorage.setItem(HIGH_SCORE_KEY, String(finalScore));
          } catch {
            // ignore
          }
        }
        st.score = 0;
      } else {
        st.score += dt * (st.boostTimer > 0 ? 32 : 12);
      }

      setScore(Math.floor(st.score));

      // Draw frame
      ctx.fillStyle = '#0A0C10';
      ctx.fillRect(0, 0, w, h);

      // Lane guide lines
      ctx.strokeStyle = 'rgba(255,255,255,0.06)';
      ctx.lineWidth = 1;
      for (let i = 1; i < 4; i += 1) {
        const lx = (w / 4) * i;
        ctx.beginPath();
        ctx.moveTo(lx, 0);
        ctx.lineTo(lx, groundY);
        ctx.stroke();
      }

      // Ground
      ctx.fillStyle = '#1C212B';
      ctx.fillRect(0, groundY, w, h - groundY);

      // Incoming obstacles
      ctx.fillStyle = '#EF4444';
      for (const ob of st.obstacles) {
        const ox = ob.x * w - (ob.w * w) / 2;
        const oy = ob.y * groundY;
        ctx.fillRect(ox, oy - 16, ob.w * w, 16);
      }

      // Player craft
      const px = st.px * w;
      ctx.fillStyle = st.boostTimer > 0 ? '#22C55E' : '#3B82F6';
      ctx.beginPath();
      ctx.roundRect(px - 18, playerScreenY - 18, 36, 18, 5);
      ctx.fill();

      raf = requestAnimationFrame(loop);
    };

    raf = requestAnimationFrame(loop);
    return () => cancelAnimationFrame(raf);
  }, [running, best]);

  return (
    <div className="bg-[#15181F] border border-[#252932] rounded-xl p-5 space-y-3">
      <div className="flex items-center justify-between text-xs">
        <div className="flex items-center gap-3">
          <span className="font-semibold text-[#F1F3F6] text-sm">Air Runner</span>
          <span className="text-[#949BA8] font-mono tabular-nums">
            Score {score} · Best {best}
          </span>
        </div>
        <button
          type="button"
          onClick={() => setRunning((r) => !r)}
          className="px-2.5 py-1 text-xs border border-[#252932] hover:bg-[#1E232D] rounded text-[#E5E7EB]"
        >
          {running ? 'Pause' : 'Resume'}
        </button>
      </div>

      <canvas
        ref={canvasRef}
        width={480}
        height={210}
        className="w-full aspect-[480/210] rounded-lg border border-[#252932] bg-[#0A0C10]"
      />

      <div className="space-y-1.5">
        <div className="flex items-center justify-between text-xs text-[#949BA8]">
          <span>Steer Axis (dead zone filtered)</span>
          <span className="font-mono tabular-nums text-[#E5E7EB]">{steerAxis.toFixed(2)}</span>
        </div>
        <div className="relative h-2 bg-[#0E1014] border border-[#252932] rounded overflow-hidden">
          <div className="absolute top-0 bottom-0 left-1/2 w-px bg-[#4B5563]" />
          <div
            className="absolute top-0 bottom-0 bg-[#3B82F6]"
            style={{
              left: steerAxis >= 0 ? '50%' : `${50 + steerAxis * 50}%`,
              width: `${Math.abs(steerAxis) * 50}%`,
            }}
          />
        </div>
      </div>

      <p className="text-xs text-[#949BA8]">
        Palm X · Steer left/right · Quick pinch · Jump · Two-finger flick up · Boost
      </p>
    </div>
  );
};
