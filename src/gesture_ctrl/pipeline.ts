import type { AppConfig, EngineSnapshot, GestureEvent, Landmark, ModeId } from './core/types';
import { FpsTracker } from './core/clock';
import { HandSelector, type RawHandResult } from './vision/handSelector';
import { HandLandmarkSmoother, OneEuroBank2D } from './processing/smoother';
import { FeatureExtractor } from './processing/featureExtractor';
import { GestureStateMachine } from './gestures/stateMachine';

/**
 * Decoupled 5-Stage Pipeline Orchestrator:
 * Capture/Input -> Hand Selection -> Processing (Normalize + One Euro) -> Gesture Engine -> Snapshot/Events
 */
export class GesturePipeline {
  private readonly fpsTracker = new FpsTracker(24);
  private readonly selector = new HandSelector();
  private readonly landmarkSmoother: HandLandmarkSmoother;
  private readonly laserSmoother: OneEuroBank2D;
  private readonly extractor = new FeatureExtractor();
  private readonly stateMachine = new GestureStateMachine();
  private readonly eventLog: GestureEvent[] = [];
  private config: AppConfig;
  private hadHandLastFrame = false;

  constructor(config: AppConfig) {
    this.config = config;
    this.landmarkSmoother = new HandLandmarkSmoother(this.resolveSmoothing(config));
    this.laserSmoother = new OneEuroBank2D({
      minCutoff: config.slides.laserMinCutoff,
      beta: config.slides.laserBeta,
      dCutoff: config.smoothing.dCutoff,
    });
  }

  private resolveSmoothing(config: AppConfig) {
    if (config.activeMode === 'game') {
      return { ...config.smoothing, minCutoff: config.game.minCutoff };
    }
    if (config.activeMode === 'slides') {
      return { ...config.smoothing, minCutoff: config.slides.laserMinCutoff };
    }
    return config.smoothing;
  }

  updateConfig(config: AppConfig): void {
    const modeChanged = config.activeMode !== this.config.activeMode;
    this.config = config;
    this.landmarkSmoother.setParams(this.resolveSmoothing(config));
    this.laserSmoother.setParams({
      minCutoff: config.slides.laserMinCutoff,
      beta: config.slides.laserBeta,
      dCutoff: config.smoothing.dCutoff,
    });
    if (modeChanged) {
      this.extractor.reset();
      this.laserSmoother.reset();
    }
  }

  setVolume(vol: number): void {
    this.stateMachine.setVolume(vol);
  }

  getClutchState(): 'sleeping' | 'arming' | 'active' {
    return this.stateMachine.getClutchState();
  }

  setClutchState(next: 'sleeping' | 'active', nowMs: number): void {
    this.stateMachine.setClutchState(next, nowMs);
  }

  toggleClutch(nowMs: number): GestureEvent {
    const evt = this.stateMachine.toggleClutch(nowMs, this.config.activeMode);
    this.pushEvents([evt]);
    return evt;
  }

  clearEvents(): void {
    this.eventLog.length = 0;
  }

  resetExtractorHistory(): void {
    this.extractor.reset();
    this.landmarkSmoother.reset();
  }

  processFrame(
    hands: RawHandResult[],
    timestampMs: number,
    width: number,
    height: number,
  ): { snapshot: EngineSnapshot; newEvents: GestureEvent[] } {
    const fps = this.fpsTracker.tick(timestampMs);
    const mode: ModeId = this.config.activeMode;

    const selected = this.selector.select(hands, timestampMs, width, height, this.config.activeZone);

    if (!selected) {
      // Mandatory tracking-dropout state flush after > 4 consecutive missed frames
      const releaseEvents = this.stateMachine.handleTrackingLoss(timestampMs, mode, 4);
      if (releaseEvents.length > 0 || !this.hadHandLastFrame) {
        this.landmarkSmoother.reset();
        this.laserSmoother.reset();
        this.extractor.reset();
      }
      this.hadHandLastFrame = false;
      this.pushEvents(releaseEvents);

      return {
        snapshot: {
          timestampMs,
          fps,
          trackingActive: false,
          mode,
          clutchState: this.stateMachine.getClutchState(),
          gesturePhase: 'idle',
          activePoseLabel: 'No Hand',
          pinchRatio: 1,
          pinchEngageThreshold:
            mode === 'game' ? this.config.game.pinchEngage : this.config.music.pinchEngage,
          pinchReleaseThreshold:
            mode === 'game' ? this.config.game.pinchRelease : this.config.music.pinchRelease,
          isPinched: false,
          isVolumeDragging: false,
          holdProgress: 0,
          holdLabel: '',
          inActiveZone: false,
          steerAxis: 0,
          steerNormalized: 0.5,
          laserPoint: null,
          volumeValue: this.stateMachine.getVolume(),
          handCount: 0,
          idleRemainingMs: 0,
          events: [...this.eventLog],
          features: null,
          smoothedLandmarks: null,
          retractionLockoutMs: 0,
          cooldownRemainingMs: 0,
        },
        newEvents: releaseEvents,
      };
    }

    this.hadHandLastFrame = true;

    const smoothedLandmarks: Landmark[] = this.landmarkSmoother.filter(selected.landmarks, timestampMs);
    const pinchEngage =
      mode === 'game' ? this.config.game.pinchEngage : this.config.music.pinchEngage;

    const features = this.extractor.extract(
      smoothedLandmarks,
      timestampMs,
      width,
      height,
      this.config.activeZone,
      this.config.game.steerDeadZone,
      this.config.game.steerSensitivity,
      pinchEngage,
    );

    const smoothedLaser = features.isIndexPoint
      ? this.laserSmoother.filter(features.indexTip, timestampMs)
      : null;

    const sm = this.stateMachine.update(
      features,
      mode,
      this.config,
      (windowMs) => this.extractor.getDisplacement(windowMs, timestampMs),
      smoothedLaser,
    );

    this.pushEvents(sm.emittedEvents);

    return {
      snapshot: {
        timestampMs,
        fps,
        trackingActive: true,
        mode,
        clutchState: sm.clutchState,
        gesturePhase: sm.phase,
        activePoseLabel: sm.activePoseLabel,
        pinchRatio: features.pinchRatio,
        pinchEngageThreshold:
          mode === 'game' ? this.config.game.pinchEngage : this.config.music.pinchEngage,
        pinchReleaseThreshold:
          mode === 'game' ? this.config.game.pinchRelease : this.config.music.pinchRelease,
        isPinched: sm.isPinched,
        isVolumeDragging: sm.isVolumeDragging,
        holdProgress: sm.holdProgress,
        holdLabel: sm.holdLabel,
        inActiveZone: features.inActiveZone,
        steerAxis: features.steerAxis,
        steerNormalized: features.steerNormalized,
        laserPoint: sm.laserPoint,
        volumeValue: sm.volumeValue,
        handCount: hands.length,
        idleRemainingMs: sm.idleRemainingMs,
        events: [...this.eventLog],
        features,
        smoothedLandmarks,
        retractionLockoutMs: sm.retractionLockoutMs,
        cooldownRemainingMs: sm.cooldownRemainingMs,
      },
      newEvents: sm.emittedEvents,
    };
  }

  resetAll(nowMs: number): GestureEvent[] {
    const events = this.stateMachine.releaseAllHeldInputs(nowMs, this.config.activeMode);
    this.landmarkSmoother.reset();
    this.laserSmoother.reset();
    this.extractor.reset();
    this.selector.reset();
    this.fpsTracker.reset();
    this.pushEvents(events);
    return events;
  }

  private pushEvents(events: GestureEvent[]): void {
    if (events.length === 0) return;
    for (const evt of events) {
      this.eventLog.unshift(evt);
    }
    if (this.eventLog.length > 40) {
      this.eventLog.length = 40;
    }
  }
}
