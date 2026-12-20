import React, { useCallback, useEffect, useRef, useState } from 'react';
import { AlertTriangle, Minimize2 } from 'lucide-react';
import { loadConfig, saveConfig } from './gesture_ctrl/config/defaults';
import { MonotonicClock } from './gesture_ctrl/core/clock';
import type { AppConfig, EngineSnapshot, GestureEvent, ModeId } from './gesture_ctrl/core/types';
import { GesturePipeline } from './gesture_ctrl/pipeline';
import { TasksHandLandmarkerService } from './gesture_ctrl/vision/landmarker';
import { buildSyntheticHand, type VirtualPose } from './gesture_ctrl/simulation/syntheticHand';
import { DEMO_TRACKS, LocalMusicPlayer } from './gesture_ctrl/targets/webAudioPlayer';
import { KeyboardAdapter } from './gesture_ctrl/actions/keyboardAdapter';
import { ActionDispatcher } from './gesture_ctrl/actions/dispatcher';
import { CoordinateFixtureRecorder, StructuredLogger } from './gesture_ctrl/utils/loggingSetup';
import { HudViewfinder } from './components/HudViewfinder';
import { DEMO_SLIDES, TargetsPanel } from './components/TargetsPanel';
import { CalibrationPanel } from './components/CalibrationPanel';
import { SettingsAndQaPanel } from './components/SettingsAndQaPanel';
import { CompactPill } from './components/CompactPill';

type ViewTab = 'controller' | 'sandbox' | 'calibration' | 'settings';

export default function App() {
  const initialLoad = useRef(loadConfig());
  const [config, setConfig] = useState<AppConfig>(initialLoad.current.config);
  const [corruptBanner, setCorruptBanner] = useState(initialLoad.current.recoveredFromCorrupt);
  const [activeTab, setActiveTab] = useState<ViewTab>('controller');
  const [compactMode, setCompactMode] = useState(false);

  // Camera & Landmarker refs
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const mirrorCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const landmarkerRef = useRef<TasksHandLandmarkerService>(new TasksHandLandmarkerService());
  const clockRef = useRef<MonotonicClock>(new MonotonicClock());
  const pipelineRef = useRef<GesturePipeline>(new GesturePipeline(initialLoad.current.config));
  const musicPlayerRef = useRef<LocalMusicPlayer>(new LocalMusicPlayer());
  const keyboardAdapterRef = useRef<KeyboardAdapter>(new KeyboardAdapter());
  const loggerRef = useRef<StructuredLogger>(new StructuredLogger(120));
  const recorderRef = useRef<CoordinateFixtureRecorder>(new CoordinateFixtureRecorder(300));
  const lastVideoTimeRef = useRef<number>(-1);

  const [cameraActive, setCameraActive] = useState(false);
  const [cameraLoading, setCameraLoading] = useState(false);
  const [cameraError, setCameraError] = useState<string | null>(null);
  const [delegateLabel, setDelegateLabel] = useState<string>('none');
  const [modelBytes, setModelBytes] = useState<number>(0);
  const [tabHiddenWarning, setTabHiddenWarning] = useState(false);

  // Virtual Hand Simulator state (works immediately without a webcam)
  const [useVirtualHand, setUseVirtualHand] = useState(true);
  const [virtualPose, setVirtualPose] = useState<VirtualPose>('open_palm');
  const virtualPosRef = useRef({ x: 0.5, y: 0.62 });
  const virtualAnimRef = useRef<
    | null
    | { kind: 'wave'; dir: 'left' | 'right'; startMs: number; startX: number; durationMs: number }
    | { kind: 'flick'; startMs: number; startY: number; durationMs: number }
  >(null);

  // Live Engine & Target state
  const [snapshot, setSnapshot] = useState<EngineSnapshot | null>(null);
  const [musicState, setMusicState] = useState(() => ({
    playing: false,
    muted: false,
    volume: 55,
    track: DEMO_TRACKS[0],
  }));
  const [slideIndex, setSlideIndex] = useState(0);
  const [gameActionPulse, setGameActionPulse] = useState<{ type: 'jump' | 'boost'; seq: number } | null>(null);
  const pulseSeqRef = useRef(0);

  const syncMusicState = useCallback(() => {
    const st = musicPlayerRef.current.getState();
    setMusicState({
      playing: st.playing,
      muted: st.muted,
      volume: st.volume,
      track: st.track,
    });
  }, []);

  // Update config everywhere and persist safely
  const updateConfig = useCallback((next: AppConfig) => {
    setConfig(next);
    pipelineRef.current.updateConfig(next);
    saveConfig(next);
  }, []);

  const handleSelectMode = useCallback(
    (mode: ModeId) => {
      updateConfig({ ...config, activeMode: mode });
    },
    [config, updateConfig],
  );

  // Dispatch emitted gesture events through Stage 5 ActionDispatcher
  const dispatcherRef = useRef<ActionDispatcher | null>(null);
  if (!dispatcherRef.current) {
    dispatcherRef.current = new ActionDispatcher({
      musicPlayer: musicPlayerRef.current,
      keyboardAdapter: keyboardAdapterRef.current,
      onSyncMusic: syncMusicState,
      onNextSlide: () => setSlideIndex((idx) => Math.min(DEMO_SLIDES.length - 1, idx + 1)),
      onPrevSlide: () => setSlideIndex((idx) => Math.max(0, idx - 1)),
      onGameJump: () => {
        pulseSeqRef.current += 1;
        setGameActionPulse({ type: 'jump', seq: pulseSeqRef.current });
      },
      onGameBoost: () => {
        pulseSeqRef.current += 1;
        setGameActionPulse({ type: 'boost', seq: pulseSeqRef.current });
      },
    });
  }

  const dispatchEvents = useCallback((events: GestureEvent[]) => {
    if (events.length === 0) return;
    const nowMs = clockRef.current.nowMs();
    dispatcherRef.current?.dispatch(events, nowMs);
    for (const evt of events) {
      loggerRef.current.log('info', 'dispatcher', `${evt.action}: ${evt.label}`);
    }
  }, []);

  // Start Webcam & self-hosted MediaPipe Tasks Hand Landmarker
  const startCamera = useCallback(async () => {
    setCameraLoading(true);
    setCameraError(null);
    try {
      if (!navigator.mediaDevices?.getUserMedia) {
        throw new Error('Webcam API unavailable in this browser context. Use HTTPS/localhost or Virtual Hand mode.');
      }

      const stream = await navigator.mediaDevices.getUserMedia({
        video: {
          width: { ideal: config.cameraWidth },
          height: { ideal: config.cameraHeight },
          frameRate: { ideal: config.targetFps, max: 60 },
          facingMode: 'user',
        },
        audio: false,
      });

      streamRef.current = stream;
      const video = videoRef.current;
      if (video) {
        video.srcObject = stream;
        await video.play();
      }

      const status = await landmarkerRef.current.init(config);
      setDelegateLabel(status.delegate);
      setModelBytes(status.modelBytes);

      if (!status.ready) {
        throw new Error(status.error ?? 'Failed to initialize MediaPipe Hand Landmarker');
      }

      lastVideoTimeRef.current = -1;
      pipelineRef.current.resetAll(clockRef.current.nowMs());
      setCameraActive(true);
      setUseVirtualHand(false);
    } catch (err) {
      if (streamRef.current) {
        streamRef.current.getTracks().forEach((t) => t.stop());
        streamRef.current = null;
      }
      const msg =
        err instanceof Error ? err.message : 'Unable to access webcam. Switching to Virtual Hand mode.';
      setCameraError(msg);
      setCameraActive(false);
      setUseVirtualHand(true);
    } finally {
      setCameraLoading(false);
    }
  }, [config]);

  const stopCamera = useCallback(() => {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((t) => t.stop());
      streamRef.current = null;
    }
    if (videoRef.current) {
      videoRef.current.srcObject = null;
    }
    landmarkerRef.current.close();
    const releaseEvts = pipelineRef.current.resetAll(clockRef.current.nowMs());
    dispatchEvents(releaseEvts);
    setCameraActive(false);
    setDelegateLabel('none');
  }, [dispatchEvents]);

  // Tab visibility warning + mandatory cleanup on unmount
  useEffect(() => {
    const onVisibility = () => {
      setTabHiddenWarning(document.hidden);
      if (document.hidden) {
        const nowMs = clockRef.current.nowMs();
        dispatcherRef.current?.releaseAllHeldInputs(nowMs);
        const release = pipelineRef.current.resetAll(nowMs);
        dispatchEvents(release);
      }
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      document.removeEventListener('visibilitychange', onVisibility);
      if (streamRef.current) {
        streamRef.current.getTracks().forEach((t) => t.stop());
      }
      dispatcherRef.current?.releaseAllHeldInputs(clockRef.current.nowMs());
      landmarkerRef.current.close();
      musicPlayerRef.current.dispose();
    };
  }, [dispatchEvents]);

  // Universal emergency pause/kill hotkey (Escape)
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement | null;
      if (target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.tagName === 'SELECT')) {
        return;
      }
      if (e.key === 'Escape') {
        const evt = pipelineRef.current.toggleClutch(clockRef.current.nowMs());
        dispatchEvents([evt]);
      } else if (e.key === 'ArrowRight' && config.activeMode === 'slides') {
        setSlideIndex((i) => Math.min(DEMO_SLIDES.length - 1, i + 1));
      } else if (e.key === 'ArrowLeft' && config.activeMode === 'slides') {
        setSlideIndex((i) => Math.max(0, i - 1));
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [config.activeMode, dispatchEvents]);

  // Main real-time inference / simulation loop (strictly monotonic timestamps)
  useEffect(() => {
    let rafId = 0;

    const tick = () => {
      const nowMs = clockRef.current.nowMs();

      if (cameraActive) {
        const video = videoRef.current;
        const mCanvas = mirrorCanvasRef.current;
        if (video && mCanvas && video.readyState >= 2) {
          if (video.currentTime !== lastVideoTimeRef.current) {
            lastVideoTimeRef.current = video.currentTime;
            const ctx = mCanvas.getContext('2d');
            if (ctx) {
              ctx.save();
              ctx.clearRect(0, 0, mCanvas.width, mCanvas.height);
              if (config.mirror) {
                // Single mirror flip so inference, handedness, swipe sign, and HUD all align
                ctx.translate(mCanvas.width, 0);
                ctx.scale(-1, 1);
              }
              ctx.drawImage(video, 0, 0, mCanvas.width, mCanvas.height);
              ctx.restore();
            }

            const rawHands = landmarkerRef.current.detectVideo(mCanvas, nowMs);
            const { snapshot: nextSnap, newEvents } = pipelineRef.current.processFrame(
              rawHands,
              nowMs,
              mCanvas.width,
              mCanvas.height,
            );
            if (nextSnap.smoothedLandmarks) {
              recorderRef.current.record(nowMs, mCanvas.width, mCanvas.height, nextSnap.smoothedLandmarks);
            }
            if (config.activeMode === 'game' && nextSnap.clutchState === 'active') {
              keyboardAdapterRef.current.updateSteerKeys(nextSnap.steerAxis, nowMs);
            } else {
              keyboardAdapterRef.current.releaseAll(nowMs);
            }
            setSnapshot(nextSnap);
            dispatchEvents(newEvents);
          }
        }
      } else if (useVirtualHand) {
        let cx = virtualPosRef.current.x;
        let cy = virtualPosRef.current.y;
        let pose: VirtualPose = virtualPose;
        let twoFingerOffsetY = 0;

        const anim = virtualAnimRef.current;
        if (anim) {
          const p = Math.min(1, (nowMs - anim.startMs) / anim.durationMs);
          if (anim.kind === 'wave') {
            pose = 'open_palm';
            const delta = anim.dir === 'right' ? 0.36 : -0.36;
            cx = Math.min(0.84, Math.max(0.16, anim.startX + delta * p));
            if (p >= 1) {
              virtualPosRef.current.x = 0.5;
              virtualAnimRef.current = null;
              pipelineRef.current.resetExtractorHistory();
            }
          } else if (anim.kind === 'flick') {
            pose = 'two_finger';
            twoFingerOffsetY = -0.68 * Math.sin(p * Math.PI * 0.5);
            cy = anim.startY - 0.14 * Math.sin(p * Math.PI * 0.5);
            if (p >= 1) {
              virtualAnimRef.current = null;
              pipelineRef.current.resetExtractorHistory();
            }
          }
        }

        const lms = buildSyntheticHand({
          cx,
          cy,
          scale: 0.21,
          aspect: 4 / 3,
          pose,
          twoFingerOffsetY,
        });

        const { snapshot: nextSnap, newEvents } = pipelineRef.current.processFrame(
          [{ landmarks: lms, handedness: 'Right', score: 0.99 }],
          nowMs,
          640,
          480,
        );
        if (config.activeMode === 'game' && nextSnap.clutchState === 'active') {
          keyboardAdapterRef.current.updateSteerKeys(nextSnap.steerAxis, nowMs);
        } else {
          keyboardAdapterRef.current.releaseAll(nowMs);
        }
        setSnapshot(nextSnap);
        dispatchEvents(newEvents);
      }

      rafId = requestAnimationFrame(tick);
    };

    rafId = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(rafId);
  }, [cameraActive, useVirtualHand, virtualPose, config.mirror, dispatchEvents]);

  const handleToggleClutch = useCallback(() => {
    const evt = pipelineRef.current.toggleClutch(clockRef.current.nowMs());
    dispatchEvents([evt]);
  }, [dispatchEvents]);

  const handleVirtualWave = (dir: 'left' | 'right') => {
    const nowMs = clockRef.current.nowMs();
    if (pipelineRef.current.getClutchState() !== 'active') {
      pipelineRef.current.setClutchState('active', nowMs);
    }
    pipelineRef.current.resetExtractorHistory();
    const startX = dir === 'right' ? 0.28 : 0.72;
    virtualPosRef.current.x = startX;
    virtualAnimRef.current = {
      kind: 'wave',
      dir,
      startMs: nowMs,
      startX,
      durationMs: 300,
    };
  };

  const handleVirtualFlickUp = () => {
    const nowMs = clockRef.current.nowMs();
    if (pipelineRef.current.getClutchState() !== 'active') {
      pipelineRef.current.setClutchState('active', nowMs);
    }
    pipelineRef.current.resetExtractorHistory();
    virtualAnimRef.current = {
      kind: 'flick',
      startMs: nowMs,
      startY: virtualPosRef.current.y,
      durationMs: 220,
    };
  };

  const handleManualVolume = (vol: number) => {
    musicPlayerRef.current.setVolume(vol);
    pipelineRef.current.setVolume(vol);
    syncMusicState();
  };

  return (
    <div className="min-h-screen bg-[#0E1014] text-[#F1F3F6] flex flex-col">
      {/* Clean 3-Zone Top Navigation Bar */}
      <header className="border-b border-[#20242D] bg-[#0E1014]/95 sticky top-0 z-30 backdrop-blur">
        <div className="max-w-[1280px] mx-auto px-6 h-16 flex items-center justify-between gap-8">
          <button
            type="button"
            onClick={() => setActiveTab('controller')}
            className="text-lg font-bold tracking-tight text-[#F1F3F6] whitespace-nowrap shrink-0"
            style={{ fontFamily: 'var(--font-display)' }}
          >
            AirGesture
          </button>

          <nav className="hidden md:flex items-center gap-6 text-sm text-[#949BA8]">
            {(
              [
                { id: 'controller', label: 'Controller' },
                { id: 'sandbox', label: 'Sandbox' },
                { id: 'calibration', label: 'Calibration' },
                { id: 'settings', label: 'Settings & QA' },
              ] as const
            ).map((item) => (
              <button
                key={item.id}
                type="button"
                onClick={() => {
                  setActiveTab(item.id);
                  if (compactMode) setCompactMode(false);
                }}
                className={`whitespace-nowrap shrink-0 transition-colors ${
                  activeTab === item.id
                    ? 'text-[#F1F3F6] font-medium'
                    : 'hover:text-[#F1F3F6]'
                }`}
              >
                {item.label}
              </button>
            ))}
          </nav>

          <button
            type="button"
            onClick={() => setCompactMode((c) => !c)}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 text-xs font-medium bg-[#1C212B] hover:bg-[#272D3B] border border-[#2A303D] text-[#F1F3F6] rounded-md transition-colors whitespace-nowrap shrink-0"
          >
            <Minimize2 className="w-3.5 h-3.5" />
            {compactMode ? 'Show HUD' : 'Compact Pill'}
          </button>
        </div>
      </header>

      {/* Mobile Tab Strip */}
      <div className="md:hidden border-b border-[#20242D] px-4 py-2 flex items-center gap-2 overflow-x-auto">
        {(
          [
            { id: 'controller', label: 'Controller' },
            { id: 'sandbox', label: 'Sandbox' },
            { id: 'calibration', label: 'Calibration' },
            { id: 'settings', label: 'Settings & QA' },
          ] as const
        ).map((item) => (
          <button
            key={item.id}
            type="button"
            onClick={() => setActiveTab(item.id)}
            className={`px-3 py-1 text-xs font-medium rounded whitespace-nowrap shrink-0 ${
              activeTab === item.id ? 'bg-[#252B37] text-white' : 'text-[#949BA8]'
            }`}
          >
            {item.label}
          </button>
        ))}
      </div>

      {/* Resilience Banners */}
      {corruptBanner && (
        <div className="max-w-[1280px] w-full mx-auto px-6 pt-4">
          <div className="px-4 py-2.5 bg-[#3A2B12] border border-[#D97706]/50 rounded-lg text-xs text-[#FDE68A] flex items-center justify-between gap-3">
            <span className="inline-flex items-center gap-2">
              <AlertTriangle className="w-4 h-4 shrink-0" />
              Saved configuration was corrupted and safely restored to validated defaults.
            </span>
            <button
              type="button"
              onClick={() => setCorruptBanner(false)}
              className="text-[#FDE68A] underline shrink-0"
            >
              Dismiss
            </button>
          </div>
        </div>
      )}

      {tabHiddenWarning && (
        <div className="max-w-[1280px] w-full mx-auto px-6 pt-4">
          <div className="px-4 py-2.5 bg-[#3A2B12] border border-[#D97706]/50 rounded-lg text-xs text-[#FDE68A]">
            Browser tab was backgrounded. Held inputs were released and inference timers may throttle while hidden.
          </div>
        </div>
      )}

      {/* Main Content */}
      <main className="flex-1 max-w-[1280px] w-full mx-auto px-6 py-6">
        {compactMode ? (
          <div className="bg-[#15181F] border border-[#252932] rounded-xl p-10 text-center max-w-xl mx-auto mt-10">
            <h1 className="text-xl font-semibold text-[#F1F3F6]">Compact Status Pill Active</h1>
            <p className="text-sm text-[#949BA8] mt-2 leading-relaxed">
              The webcam diagnostic view is tucked away so your workspace stays unobstructed. Use the floating status pill in the bottom-right corner to switch modes, check clutch status, or press Escape to pause instantly.
            </p>
            <button
              type="button"
              onClick={() => setCompactMode(false)}
              className="mt-5 px-4 py-2 text-xs font-medium bg-[#3B82F6] hover:bg-[#2563EB] text-white rounded-md transition-colors"
            >
              Restore Full Diagnostic HUD
            </button>
          </div>
        ) : (
          <>
            {(activeTab === 'controller' || activeTab === 'sandbox') && (
              <div className="space-y-5">
                <div className="flex flex-wrap items-end justify-between gap-4">
                  <div>
                    <h1 className="text-2xl font-semibold tracking-tight text-[#F1F3F6]">
                      {activeTab === 'sandbox'
                        ? 'Practice Sandbox'
                        : 'Webcam Air-Gesture Controller'}
                    </h1>
                    <p className="text-sm text-[#949BA8] mt-1">
                      100% local MediaPipe Tasks Hand Landmarker · 21-point normalized tracking · Press Esc anytime to pause
                    </p>
                  </div>
                </div>

                <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
                  <div className="lg:col-span-7">
                    <HudViewfinder
                      config={config}
                      snapshot={snapshot}
                      cameraActive={cameraActive}
                      cameraLoading={cameraLoading}
                      cameraError={cameraError}
                      delegateLabel={delegateLabel}
                      videoRef={videoRef}
                      mirrorCanvasRef={mirrorCanvasRef}
                      useVirtualHand={useVirtualHand}
                      virtualPose={virtualPose}
                      onStartCamera={startCamera}
                      onStopCamera={stopCamera}
                      onToggleVirtualHand={setUseVirtualHand}
                      onVirtualPoseChange={setVirtualPose}
                      onVirtualMove={(nx, ny) => {
                        virtualPosRef.current = { x: nx, y: ny };
                      }}
                      onVirtualWave={handleVirtualWave}
                      onVirtualFlickUp={handleVirtualFlickUp}
                      onToggleClutch={handleToggleClutch}
                    />
                  </div>

                  <div className="lg:col-span-5">
                    <TargetsPanel
                      mode={config.activeMode}
                      onSelectMode={handleSelectMode}
                      snapshot={snapshot}
                      musicState={musicState}
                      onPlayPause={() => {
                        musicPlayerRef.current.togglePlay();
                        syncMusicState();
                      }}
                      onPrevTrack={() => {
                        musicPlayerRef.current.prevTrack();
                        syncMusicState();
                      }}
                      onNextTrack={() => {
                        musicPlayerRef.current.nextTrack();
                        syncMusicState();
                      }}
                      onVolumeChange={handleManualVolume}
                      onToggleMute={() => {
                        musicPlayerRef.current.toggleMute();
                        syncMusicState();
                      }}
                      slideIndex={slideIndex}
                      onSlideChange={setSlideIndex}
                      gameActionPulse={gameActionPulse}
                      recentEvents={snapshot?.events ?? []}
                      onClearEvents={() => pipelineRef.current.clearEvents()}
                    />
                  </div>
                </div>
              </div>
            )}

            {activeTab === 'calibration' && (
              <div className="space-y-5">
                <div>
                  <h1 className="text-2xl font-semibold tracking-tight text-[#F1F3F6]">
                    Onboarding & Calibration
                  </h1>
                  <p className="text-sm text-[#949BA8] mt-1">
                    Preflight environment check and 5-second personal palm span calibration.
                  </p>
                </div>
                <CalibrationPanel
                  config={config}
                  snapshot={snapshot}
                  cameraActive={cameraActive}
                  delegateLabel={delegateLabel}
                  modelBytes={modelBytes}
                  isSecureContext={typeof window !== 'undefined' ? window.isSecureContext : true}
                  onStartCamera={startCamera}
                  onApplyCalibration={(cal, engage, release) => {
                    updateConfig({
                      ...config,
                      calibration: cal,
                      music: {
                        ...config.music,
                        pinchEngage: engage,
                        pinchRelease: release,
                      },
                      game: {
                        ...config.game,
                        pinchEngage: engage,
                        pinchRelease: release,
                      },
                    });
                  }}
                  onGoSandbox={() => setActiveTab('sandbox')}
                />
              </div>
            )}

            {activeTab === 'settings' && (
              <div className="space-y-5">
                <div>
                  <h1 className="text-2xl font-semibold tracking-tight text-[#F1F3F6]">
                    Settings & Automated QA
                  </h1>
                  <p className="text-sm text-[#949BA8] mt-1">
                    Tune One Euro Filter smoothing, dual hysteresis thresholds, or run all 12 offline replay tests.
                  </p>
                </div>
                <SettingsAndQaPanel config={config} onUpdateConfig={updateConfig} />
              </div>
            )}
          </>
        )}
      </main>

      {compactMode && (
        <CompactPill
          mode={config.activeMode}
          snapshot={snapshot}
          volume={musicState.volume}
          muted={musicState.muted}
          onSelectMode={handleSelectMode}
          onToggleClutch={handleToggleClutch}
          onExpand={() => setCompactMode(false)}
        />
      )}

      <footer className="border-t border-[#1D212A] py-4 px-6">
        <div className="max-w-[1280px] mx-auto flex flex-wrap items-center justify-between gap-2 text-xs text-[#6B7280]">
          <span>AirGesture · 100% Local Zero-Cloud Vision</span>
          <span>Self-hosted MediaPipe Tasks Hand Landmarker v1.5.0</span>
        </div>
      </footer>
    </div>
  );
}
