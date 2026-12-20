import type {
  AppConfig,
  FeatureVector,
  GestureActionType,
  GestureEvent,
  GesturePhase,
  ModeId,
} from '../core/types';
import { classifyStaticPoses, evaluatePinchHysteresis } from './detectors/staticPoses';
import { DynamicWaveDetector } from './detectors/dynamicWaves';
import { ClutchGuard } from './clutchGuard';

export interface StateMachineOutput {
  clutchState: 'sleeping' | 'arming' | 'active';
  phase: GesturePhase;
  activePoseLabel: string;
  isPinched: boolean;
  isVolumeDragging: boolean;
  holdProgress: number;
  holdLabel: string;
  laserPoint: { x: number; y: number } | null;
  volumeValue: number;
  idleRemainingMs: number;
  retractionLockoutMs: number;
  cooldownRemainingMs: number;
  emittedEvents: GestureEvent[];
}

/**
 * 4-State Gesture Engine: Idle -> Armed -> Triggered/Active -> Cooldown
 * Implements dual hysteresis, mutual exclusion (pinch locks out wave),
 * sustained holds with radial progress, volume rate limiting (15-20 Hz),
 * and mandatory tracking-dropout release.
 */
export class GestureStateMachine {
  private readonly waveDetector = new DynamicWaveDetector();
  private readonly clutch = new ClutchGuard();

  private phase: GesturePhase = 'idle';
  private isPinched = false;
  private isVolumeDragging = false;
  private pinchArmStartMs: number | null = null;
  private pinchPressStartY = 0;
  private volumeAtPinchStart = 55;
  private currentVolume = 55;
  private lastVolumeEmitMs = 0;
  private lastVolumeEmitted = 55;
  private pinchTriggeredTap = false;

  private fistHoldStartMs: number | null = null;
  private fistFired = false;

  private cooldownUntilMs = 0;
  private flickCooldownUntilMs = 0;
  private consecutiveDroppedFrames = 0;
  private heldGamePinch = false;
  private eventSeq = 0;

  setVolume(vol: number): void {
    const clamped = Math.min(100, Math.max(0, vol));
    this.currentVolume = clamped;
    this.lastVolumeEmitted = clamped;
  }

  getVolume(): number {
    return Math.round(this.currentVolume);
  }

  getClutchState(): 'sleeping' | 'arming' | 'active' {
    return this.clutch.getState();
  }

  setClutchState(next: 'sleeping' | 'active', nowMs: number): void {
    this.clutch.setState(next, nowMs);
    if (next === 'sleeping') {
      this.releaseAllHeldInputs(nowMs, 'music');
    }
  }

  toggleClutch(nowMs: number, mode: ModeId): GestureEvent {
    const next = this.clutch.toggle(nowMs);
    if (next === 'sleeping') {
      this.resetGestureStates();
    }
    return this.makeEvent(
      nowMs,
      mode,
      'clutch_toggle',
      next === 'active' ? 'Clutch Active' : 'Clutch Sleeping',
      next === 'active' ? 'Gesture tracking enabled' : 'Gesture tracking paused',
    );
  }

  /**
   * Called when tracking is lost for consecutive frames (> 3-5 frames).
   * Immediately flushes holds, resets state to Idle, and releases held game inputs.
   */
  handleTrackingLoss(nowMs: number, mode: ModeId, maxMissedFrames = 4): GestureEvent[] {
    this.consecutiveDroppedFrames += 1;
    if (this.consecutiveDroppedFrames > maxMissedFrames) {
      return this.releaseAllHeldInputs(nowMs, mode);
    }
    return [];
  }

  releaseAllHeldInputs(nowMs: number, mode: ModeId): GestureEvent[] {
    const events: GestureEvent[] = [];
    const hadHeld = this.heldGamePinch || this.isPinched || this.isVolumeDragging;
    this.resetGestureStates();
    this.waveDetector.reset();
    this.clutch.reset();
    if (hadHeld) {
      events.push(
        this.makeEvent(
          nowMs,
          mode,
          'release_all',
          'Inputs Released',
          'Tracking lost — cleared held controls cleanly',
        ),
      );
    }
    return events;
  }

  private resetGestureStates(): void {
    this.phase = 'idle';
    this.isPinched = false;
    this.isVolumeDragging = false;
    this.pinchArmStartMs = null;
    this.pinchTriggeredTap = false;
    this.fistHoldStartMs = null;
    this.fistFired = false;
    this.heldGamePinch = false;
  }

  update(
    features: FeatureVector,
    mode: ModeId,
    config: AppConfig,
    getDisplacement: (windowMs: number) => { dx: number; dy: number; twoFingerDy: number; dtMs: number } | null,
    overrideSmoothedLaser?: { x: number; y: number } | null,
  ): StateMachineOutput {
    const nowMs = features.timestampMs;
    this.consecutiveDroppedFrames = 0;
    const emitted: GestureEvent[] = [];

    const engage = mode === 'game' ? config.game.pinchEngage : config.music.pinchEngage;
    const release = mode === 'game' ? config.game.pinchRelease : config.music.pinchRelease;

    // 1. Evaluate pinch dual hysteresis
    const nextPinched = evaluatePinchHysteresis(
      features.pinchRatio,
      this.isPinched,
      engage,
      release,
    );

    const poses = classifyStaticPoses(features, nextPinched);

    // 2. Evaluate intentional clutch (1s open palm toggle inside active zone)
    const clutchHoldMs = mode === 'slides' ? config.slides.clutchHoldMs : config.clutchWakeHoldMs;
    const clutchTick = this.clutch.tick(
      nowMs,
      true,
      features.inActiveZone,
      poses.isOpenPalm && !this.isPinched && !this.isVolumeDragging,
      clutchHoldMs,
      config.idleSleepMs,
    );

    if (clutchTick.toggled) {
      const activated = clutchTick.state === 'active';
      if (!activated) {
        this.resetGestureStates();
      }
      emitted.push(
        this.makeEvent(
          nowMs,
          mode,
          'clutch_toggle',
          activated ? 'Controller Active' : 'Controller Sleeping',
          activated ? 'Open palm hold woke gesture clutch' : 'Open palm hold paused gestures',
        ),
      );
      this.cooldownUntilMs = nowMs + 400;
    }

    let activePoseLabel = this.describePose(poses, features.inActiveZone);
    let holdProgress = clutchTick.holdProgress;
    let holdLabel = clutchTick.holdProgress > 0
      ? clutchTick.state === 'arming' ? 'Waking Clutch' : 'Pausing Clutch'
      : '';
    let laserPoint: { x: number; y: number } | null = null;

    // 3. Guard: must be inside Active Control Zone AND Clutch must be Active
    if (!features.inActiveZone || this.clutch.getState() !== 'active') {
      if (this.heldGamePinch || this.isVolumeDragging) {
        emitted.push(...this.releaseAllHeldInputs(nowMs, mode));
      } else {
        this.pinchArmStartMs = null;
        this.fistHoldStartMs = null;
        this.fistFired = false;
        this.isPinched = nextPinched;
      }

      return {
        clutchState: clutchTick.state,
        phase: this.phase,
        activePoseLabel: !features.inActiveZone ? 'Outside Zone' : activePoseLabel,
        isPinched: this.isPinched,
        isVolumeDragging: false,
        holdProgress,
        holdLabel,
        laserPoint: null,
        volumeValue: Math.round(this.currentVolume),
        idleRemainingMs: clutchTick.idleRemainingMs,
        retractionLockoutMs: this.waveDetector.getRemainingLockoutMs(nowMs),
        cooldownRemainingMs: Math.max(0, Math.round(this.cooldownUntilMs - nowMs)),
        emittedEvents: emitted,
      };
    }

    // 4. Mode-specific gesture rules
    if (mode === 'music') {
      const musicOut = this.updateMusicMode(features, nextPinched, poses, config, getDisplacement, emitted);
      if (musicOut.holdProgress > holdProgress) {
        holdProgress = musicOut.holdProgress;
        holdLabel = musicOut.holdLabel;
      }
      if (musicOut.poseLabel) activePoseLabel = musicOut.poseLabel;
    } else if (mode === 'slides') {
      const slidesOut = this.updateSlidesMode(
        features,
        nextPinched,
        poses,
        config,
        getDisplacement,
        overrideSmoothedLaser,
        emitted,
      );
      laserPoint = slidesOut.laserPoint;
      if (slidesOut.poseLabel) activePoseLabel = slidesOut.poseLabel;
    } else if (mode === 'game') {
      const gameOut = this.updateGameMode(features, nextPinched, poses, config, getDisplacement, emitted);
      if (gameOut.poseLabel) activePoseLabel = gameOut.poseLabel;
    }

    this.isPinched = nextPinched;

    return {
      clutchState: clutchTick.state,
      phase: this.phase,
      activePoseLabel,
      isPinched: this.isPinched,
      isVolumeDragging: this.isVolumeDragging,
      holdProgress,
      holdLabel,
      laserPoint,
      volumeValue: Math.round(this.currentVolume),
      idleRemainingMs: clutchTick.idleRemainingMs,
      retractionLockoutMs: this.waveDetector.getRemainingLockoutMs(nowMs),
      cooldownRemainingMs: Math.max(0, Math.round(this.cooldownUntilMs - nowMs)),
      emittedEvents: emitted,
    };
  }

  private updateMusicMode(
    features: FeatureVector,
    nextPinched: boolean,
    poses: ReturnType<typeof classifyStaticPoses>,
    config: AppConfig,
    getDisplacement: (windowMs: number) => { dx: number; dy: number; twoFingerDy: number; dtMs: number } | null,
    emitted: GestureEvent[],
  ): { holdProgress: number; holdLabel: string; poseLabel?: string } {
    const nowMs = features.timestampMs;
    const mc = config.music;
    let holdProgress = 0;
    let holdLabel = '';

    // Pinch lifecycle: Armed -> Active (Volume Slide if moved vertically OR Play/Pause on quick tap release)
    // Guard: a closed fist (all four fingers curled) places thumb next to index; do not treat it as a pinch tap.
    const pinchCandidate = nextPinched && (!poses.isFist || this.isVolumeDragging);

    if (pinchCandidate) {
      if (!this.isPinched) {
        if (nowMs >= this.cooldownUntilMs) {
          this.pinchArmStartMs = nowMs;
          this.pinchPressStartY = features.pinchMidpoint.y;
          this.volumeAtPinchStart = this.currentVolume;
          this.isVolumeDragging = false;
          this.pinchTriggeredTap = false;
          this.phase = 'armed';
        }
      } else if (this.pinchArmStartMs !== null) {
        const heldMs = nowMs - this.pinchArmStartMs;
        const deltaY = this.pinchPressStartY - features.pinchMidpoint.y; // up = positive

        if (heldMs >= mc.pinchArmMs) {
          this.phase = 'active';
          // Enter continuous analog volume mixer mode when moved vertically while pinched
          if (Math.abs(deltaY) > 0.032 || this.isVolumeDragging) {
            this.isVolumeDragging = true;
            const nextVol = Math.min(
              100,
              Math.max(0, this.volumeAtPinchStart + deltaY * 100 * mc.volumeSensitivity),
            );
            this.currentVolume = nextVol;

            const minIntervalMs = 1000 / mc.volumeUpdateHz;
            if (
              nowMs - this.lastVolumeEmitMs >= minIntervalMs &&
              Math.abs(nextVol - this.lastVolumeEmitted) >= mc.volumeDeadband
            ) {
              this.lastVolumeEmitMs = nowMs;
              this.lastVolumeEmitted = nextVol;
              emitted.push(
                this.makeEvent(
                  nowMs,
                  'music',
                  'volume_set',
                  'Volume Adjusted',
                  `Mixer set to ${Math.round(nextVol)}%`,
                  Math.round(nextVol),
                ),
              );
            }
            return { holdProgress: 0, holdLabel: '', poseLabel: 'Pinch Slide Volume' };
          }
        }
      }
      // Mutual exclusion: lock out wave detection while pinched
      this.fistHoldStartMs = null;
      this.fistFired = false;
      return { holdProgress: 0, holdLabel: '', poseLabel: this.phase === 'armed' ? 'Pinch Arming' : 'Pinch Held' };
    } else if (this.isPinched && !poses.isFist) {
      // Pinch released
      if (this.pinchArmStartMs !== null) {
        const heldMs = nowMs - this.pinchArmStartMs;
        if (!this.isVolumeDragging && !this.pinchTriggeredTap && heldMs >= mc.pinchArmMs && nowMs >= this.cooldownUntilMs) {
          this.pinchTriggeredTap = true;
          this.cooldownUntilMs = nowMs + mc.pinchCooldownMs;
          this.phase = 'cooldown';
          emitted.push(
            this.makeEvent(nowMs, 'music', 'play_pause', 'Play / Pause', `Pinch ratio ${features.pinchRatio.toFixed(2)}`),
          );
        } else if (this.isVolumeDragging) {
          // Lock out swipe immediately after releasing volume drag
          this.cooldownUntilMs = nowMs + 320;
          this.phase = 'cooldown';
        } else {
          this.phase = 'idle';
        }
      }
      this.pinchArmStartMs = null;
      this.isVolumeDragging = false;
      return { holdProgress: 0, holdLabel: '' };
    } else if (poses.isFist && !this.isVolumeDragging) {
      // Hand transitioned cleanly into a closed fist; cancel any pending pinch arm state
      this.pinchArmStartMs = null;
      this.pinchTriggeredTap = false;
    }

    if (nowMs < this.cooldownUntilMs) {
      this.phase = 'cooldown';
    } else if (!this.isPinched) {
      this.phase = 'idle';
    }

    // Closed fist sustained hold (800 ms) -> Mute / Unmute
    if (poses.isFist) {
      if (this.fistHoldStartMs === null) {
        this.fistHoldStartMs = nowMs;
        this.fistFired = false;
      }
      const heldMs = nowMs - this.fistHoldStartMs;
      holdProgress = Math.min(1, heldMs / mc.muteHoldMs);
      holdLabel = this.fistFired ? 'Muted' : 'Hold Fist: Mute';
      this.phase = this.fistFired ? 'cooldown' : 'armed';

      if (heldMs >= mc.muteHoldMs && !this.fistFired) {
        this.fistFired = true;
        this.cooldownUntilMs = nowMs + 500;
        emitted.push(
          this.makeEvent(nowMs, 'music', 'mute_toggle', 'Mute Toggled', `Sustained fist (${Math.round(heldMs)} ms)`),
        );
      }
      return { holdProgress, holdLabel, poseLabel: 'Closed Fist' };
    } else {
      // Brief closing (< 700 ms) resets cleanly to Idle
      this.fistHoldStartMs = null;
      this.fistFired = false;
    }

    // Open-palm horizontal wave -> Next / Previous Track
    if (nowMs >= this.cooldownUntilMs) {
      const disp = getDisplacement(mc.waveWindowMs);
      const wave = this.waveDetector.detectWave(
        disp,
        nowMs,
        {
          minDistance: mc.waveMinDistance,
          dominanceRatio: mc.waveDominanceRatio,
          retractionLockoutMs: mc.waveRetractionLockoutMs,
        },
        false,
        poses.isOpenPalm,
      );
      if (wave) {
        const isNext = wave.direction === 'right';
        this.cooldownUntilMs = nowMs + mc.pinchCooldownMs;
        this.phase = 'cooldown';
        emitted.push(
          this.makeEvent(
            nowMs,
            'music',
            isNext ? 'next_track' : 'prev_track',
            isNext ? 'Next Track' : 'Previous Track',
            `Wave ${wave.direction} (dx ${wave.dx.toFixed(2)} vs dy ${Math.abs(wave.dy).toFixed(2)})`,
          ),
        );
      }
    }

    return { holdProgress, holdLabel };
  }

  private updateSlidesMode(
    features: FeatureVector,
    _nextPinched: boolean,
    poses: ReturnType<typeof classifyStaticPoses>,
    config: AppConfig,
    getDisplacement: (windowMs: number) => { dx: number; dy: number; twoFingerDy: number; dtMs: number } | null,
    overrideSmoothedLaser: { x: number; y: number } | null | undefined,
    emitted: GestureEvent[],
  ): { laserPoint: { x: number; y: number } | null; poseLabel?: string } {
    const nowMs = features.timestampMs;
    const sc = config.slides;

    // Single index finger point -> rock-steady laser pointer
    if (poses.isIndexPoint) {
      const laser = overrideSmoothedLaser ?? features.indexTip;
      this.phase = 'active';
      return { laserPoint: laser, poseLabel: 'Laser Pointer' };
    }

    if (nowMs < this.cooldownUntilMs) {
      this.phase = 'cooldown';
      return { laserPoint: null };
    }

    this.phase = 'idle';

    // Fast horizontal swipe -> Next / Previous slide
    const disp = getDisplacement(sc.swipeWindowMs);
    const wave = this.waveDetector.detectWave(
      disp,
      nowMs,
      {
        minDistance: sc.swipeMinDistance,
        dominanceRatio: sc.swipeDominanceRatio,
        retractionLockoutMs: sc.swipeCooldownMs,
      },
      true,
      true,
    );

    if (wave) {
      const isNext = wave.direction === 'right';
      this.cooldownUntilMs = nowMs + sc.swipeCooldownMs;
      this.phase = 'cooldown';
      emitted.push(
        this.makeEvent(
          nowMs,
          'slides',
          isNext ? 'next_slide' : 'prev_slide',
          isNext ? 'Next Slide' : 'Previous Slide',
          `Swipe ${wave.direction} (dx ${wave.dx.toFixed(2)})`,
        ),
      );
    }

    return { laserPoint: null };
  }

  private updateGameMode(
    features: FeatureVector,
    nextPinched: boolean,
    poses: ReturnType<typeof classifyStaticPoses>,
    config: AppConfig,
    getDisplacement: (windowMs: number) => { dx: number; dy: number; twoFingerDy: number; dtMs: number } | null,
    emitted: GestureEvent[],
  ): { poseLabel?: string } {
    const nowMs = features.timestampMs;
    const gc = config.game;

    // Low-latency pinch edge trigger -> Jump / Fire / Grab
    if (nextPinched && !this.isPinched && nowMs >= this.cooldownUntilMs) {
      if (gc.pinchArmMs <= 0) {
        this.heldGamePinch = true;
        this.cooldownUntilMs = nowMs + gc.pinchCooldownMs;
        this.phase = 'active';
        emitted.push(this.makeEvent(nowMs, 'game', 'game_jump', 'Jump / Fire', 'Instant pinch trigger'));
      } else {
        this.pinchArmStartMs = nowMs;
        this.phase = 'armed';
      }
    } else if (nextPinched && this.pinchArmStartMs !== null && !this.heldGamePinch) {
      if (nowMs - this.pinchArmStartMs >= gc.pinchArmMs) {
        this.heldGamePinch = true;
        this.pinchArmStartMs = null;
        this.cooldownUntilMs = nowMs + gc.pinchCooldownMs;
        this.phase = 'active';
        emitted.push(this.makeEvent(nowMs, 'game', 'game_jump', 'Jump / Fire', 'Low-latency pinch tap'));
      }
    } else if (!nextPinched) {
      this.heldGamePinch = false;
      this.pinchArmStartMs = null;
      this.phase = nowMs < this.cooldownUntilMs ? 'cooldown' : 'idle';
    }

    // Two-finger upward flick -> Boost / Secondary action
    if (poses.isTwoFingerUp && nowMs >= this.flickCooldownUntilMs) {
      const disp = getDisplacement(gc.flickWindowMs);
      if (this.waveDetector.detectTwoFingerUpFlick(disp, gc.flickMinUpwardDistance)) {
        this.flickCooldownUntilMs = nowMs + gc.flickCooldownMs;
        emitted.push(
          this.makeEvent(nowMs, 'game', 'game_boost', 'Boost Triggered', 'Two-finger upward flick'),
        );
        return { poseLabel: 'Two-Finger Boost' };
      }
    }

    return { poseLabel: this.heldGamePinch ? 'Jump / Fire' : Math.abs(features.steerAxis) > 0.05 ? 'Steering' : 'Neutral Steer' };
  }

  private describePose(poses: ReturnType<typeof classifyStaticPoses>, inZone: boolean): string {
    if (!inZone) return 'Outside Zone';
    if (poses.pinchActive) return 'Pinch';
    if (poses.isFist) return 'Closed Fist';
    if (poses.isIndexPoint) return 'Index Point';
    if (poses.isTwoFingerUp) return 'Two-Finger Up';
    if (poses.isOpenPalm) return 'Open Palm';
    return 'Hand Tracked';
  }

  private makeEvent(
    timestampMs: number,
    mode: ModeId,
    action: GestureActionType,
    label: string,
    detail: string,
    value?: number,
  ): GestureEvent {
    this.eventSeq += 1;
    return {
      id: `evt-${this.eventSeq}-${Math.floor(timestampMs)}`,
      timestampMs,
      mode,
      action,
      label,
      detail,
      value,
    };
  }
}
