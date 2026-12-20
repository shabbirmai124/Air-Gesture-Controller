export interface Landmark {
  x: number;
  y: number;
  z: number;
}

export type ModeId = 'music' | 'slides' | 'game';

export type ClutchState = 'sleeping' | 'arming' | 'active';

export type GesturePhase = 'idle' | 'armed' | 'active' | 'cooldown';

export type GestureActionType =
  | 'play_pause'
  | 'volume_set'
  | 'next_track'
  | 'prev_track'
  | 'mute_toggle'
  | 'next_slide'
  | 'prev_slide'
  | 'laser_move'
  | 'clutch_toggle'
  | 'game_steer'
  | 'game_jump'
  | 'game_boost'
  | 'release_all';

export interface ActiveZone {
  /** Normalized left edge (0..1) */
  xMin: number;
  /** Normalized right edge (0..1) */
  xMax: number;
  /** Normalized top edge (0..1) */
  yMin: number;
  /** Normalized bottom edge (0..1) */
  yMax: number;
}

export interface OneEuroParams {
  minCutoff: number;
  beta: number;
  dCutoff: number;
}

export interface MusicProfileConfig {
  pinchEngage: number;
  pinchRelease: number;
  pinchArmMs: number;
  pinchCooldownMs: number;
  volumeDeadband: number;
  volumeUpdateHz: number;
  volumeSensitivity: number;
  waveWindowMs: number;
  waveMinDistance: number;
  waveDominanceRatio: number;
  waveRetractionLockoutMs: number;
  muteHoldMs: number;
  muteResetThresholdMs: number;
}

export interface SlidesProfileConfig {
  swipeWindowMs: number;
  swipeMinDistance: number;
  swipeDominanceRatio: number;
  swipeCooldownMs: number;
  laserMinCutoff: number;
  laserBeta: number;
  clutchHoldMs: number;
}

export interface GameProfileConfig {
  minCutoff: number;
  steerDeadZone: number;
  steerSensitivity: number;
  pinchEngage: number;
  pinchRelease: number;
  pinchArmMs: number;
  pinchCooldownMs: number;
  flickWindowMs: number;
  flickMinUpwardDistance: number;
  flickCooldownMs: number;
}

export interface CalibrationBaseline {
  calibratedAt: string | null;
  palmSpan: number;
  openPinchRatio: number;
  closedPinchRatio: number;
  recommendedPinchEngage: number;
  recommendedPinchRelease: number;
}

export interface AppConfig {
  cameraWidth: number;
  cameraHeight: number;
  targetFps: number;
  mirror: boolean;
  showSkeleton: boolean;
  activeZone: ActiveZone;
  activeMode: ModeId;
  idleSleepMs: number;
  clutchWakeHoldMs: number;
  minDetectionConfidence: number;
  minPresenceConfidence: number;
  minTrackingConfidence: number;
  smoothing: OneEuroParams;
  music: MusicProfileConfig;
  slides: SlidesProfileConfig;
  game: GameProfileConfig;
  calibration: CalibrationBaseline;
}

export interface FramePacket {
  timestampMs: number;
  width: number;
  height: number;
  mirrored: boolean;
}

export interface HandObservation {
  timestampMs: number;
  handIndex: number;
  handedness: 'Left' | 'Right';
  score: number;
  landmarks: Landmark[];
  palmSpan: number;
  center: { x: number; y: number };
  inActiveZone: boolean;
}

export interface FingerExtensions {
  thumb: boolean;
  index: boolean;
  middle: boolean;
  ring: boolean;
  pinky: boolean;
}

export interface FeatureVector {
  timestampMs: number;
  palmSpan: number;
  pinchRatio: number;
  pinchMidpoint: { x: number; y: number };
  indexTip: { x: number; y: number };
  palmCenter: { x: number; y: number };
  wrist: { x: number; y: number };
  extensions: FingerExtensions;
  isPinchingRaw: boolean;
  isFist: boolean;
  isOpenPalm: boolean;
  isIndexPoint: boolean;
  isTwoFingerUp: boolean;
  inActiveZone: boolean;
  steerAxis: number; // -1.0 (left) .. 0 (neutral dead zone) .. +1.0 (right)
  steerNormalized: number; // 0.0 .. 1.0
  palmVelocityX: number; // palm-spans per second
  palmVelocityY: number; // palm-spans per second
  twoFingerVelocityY: number; // negative = upward in screen coords
}

export interface GestureEvent {
  id: string;
  timestampMs: number;
  mode: ModeId;
  action: GestureActionType;
  label: string;
  detail: string;
  value?: number;
  x?: number;
  y?: number;
}

export interface EngineSnapshot {
  timestampMs: number;
  fps: number;
  trackingActive: boolean;
  mode: ModeId;
  clutchState: ClutchState;
  gesturePhase: GesturePhase;
  activePoseLabel: string;
  pinchRatio: number;
  pinchEngageThreshold: number;
  pinchReleaseThreshold: number;
  isPinched: boolean;
  isVolumeDragging: boolean;
  holdProgress: number; // 0..1 radial ring
  holdLabel: string;
  inActiveZone: boolean;
  steerAxis: number;
  steerNormalized: number;
  laserPoint: { x: number; y: number } | null;
  volumeValue: number;
  handCount: number;
  idleRemainingMs: number;
  events: GestureEvent[];
  features: FeatureVector | null;
  smoothedLandmarks: Landmark[] | null;
  retractionLockoutMs: number;
  cooldownRemainingMs: number;
}

export const HAND_CONNECTIONS: ReadonlyArray<[number, number]> = [
  [0, 1], [1, 2], [2, 3], [3, 4],       // Thumb
  [0, 5], [5, 6], [6, 7], [7, 8],       // Index
  [5, 9], [9, 10], [10, 11], [11, 12],  // Middle
  [9, 13], [13, 14], [14, 15], [15, 16],// Ring
  [13, 17], [17, 18], [18, 19], [19, 20], // Pinky
  [0, 17],                              // Palm base
];
