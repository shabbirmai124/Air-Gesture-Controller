import type { AppConfig } from '../core/types';

export const DEFAULT_CONFIG: AppConfig = {
  cameraWidth: 640,
  cameraHeight: 480,
  targetFps: 30,
  mirror: true,
  showSkeleton: true,
  activeZone: {
    xMin: 0.18,
    xMax: 0.82,
    yMin: 0.3,
    yMax: 0.94,
  },
  activeMode: 'music',
  idleSleepMs: 15000,
  clutchWakeHoldMs: 1000,
  minDetectionConfidence: 0.65,
  minPresenceConfidence: 0.6,
  minTrackingConfidence: 0.55,
  smoothing: {
    minCutoff: 1.0,
    beta: 0.007,
    dCutoff: 1.0,
  },
  music: {
    pinchEngage: 0.28,
    pinchRelease: 0.38,
    pinchArmMs: 140,
    pinchCooldownMs: 600,
    volumeDeadband: 2.5,
    volumeUpdateHz: 18,
    volumeSensitivity: 2.1,
    waveWindowMs: 320,
    waveMinDistance: 0.9,
    waveDominanceRatio: 2.0,
    waveRetractionLockoutMs: 820,
    muteHoldMs: 800,
    muteResetThresholdMs: 700,
  },
  slides: {
    swipeWindowMs: 320,
    swipeMinDistance: 0.85,
    swipeDominanceRatio: 2.0,
    swipeCooldownMs: 800,
    laserMinCutoff: 0.5,
    laserBeta: 0.007,
    clutchHoldMs: 1000,
  },
  game: {
    minCutoff: 1.6,
    steerDeadZone: 0.12,
    steerSensitivity: 1.35,
    pinchEngage: 0.28,
    pinchRelease: 0.38,
    pinchArmMs: 20,
    pinchCooldownMs: 160,
    flickWindowMs: 240,
    flickMinUpwardDistance: 0.42,
    flickCooldownMs: 480,
  },
  calibration: {
    calibratedAt: null,
    palmSpan: 0.2,
    openPinchRatio: 0.72,
    closedPinchRatio: 0.18,
    recommendedPinchEngage: 0.28,
    recommendedPinchRelease: 0.38,
  },
};

const STORAGE_KEY = 'air_gesture_controller_config_v1';

function clamp(n: unknown, min: number, max: number, fallback: number): number {
  if (typeof n !== 'number' || !Number.isFinite(n)) return fallback;
  return Math.min(max, Math.max(min, n));
}

export function validateConfig(raw: unknown): AppConfig {
  const base = structuredClone(DEFAULT_CONFIG);
  if (!raw || typeof raw !== 'object') return base;
  const obj = raw as Partial<AppConfig>;

  if (obj.activeMode === 'music' || obj.activeMode === 'slides' || obj.activeMode === 'game') {
    base.activeMode = obj.activeMode;
  }
  base.cameraWidth = clamp(obj.cameraWidth, 320, 1280, base.cameraWidth);
  base.cameraHeight = clamp(obj.cameraHeight, 240, 720, base.cameraHeight);
  base.targetFps = clamp(obj.targetFps, 15, 60, base.targetFps);
  base.mirror = typeof obj.mirror === 'boolean' ? obj.mirror : base.mirror;
  base.showSkeleton = typeof obj.showSkeleton === 'boolean' ? obj.showSkeleton : base.showSkeleton;
  base.idleSleepMs = clamp(obj.idleSleepMs, 5000, 120000, base.idleSleepMs);
  base.clutchWakeHoldMs = clamp(obj.clutchWakeHoldMs, 400, 2000, base.clutchWakeHoldMs);
  base.minDetectionConfidence = clamp(obj.minDetectionConfidence, 0.2, 0.95, base.minDetectionConfidence);
  base.minPresenceConfidence = clamp(obj.minPresenceConfidence, 0.2, 0.95, base.minPresenceConfidence);
  base.minTrackingConfidence = clamp(obj.minTrackingConfidence, 0.2, 0.95, base.minTrackingConfidence);

  if (obj.activeZone && typeof obj.activeZone === 'object') {
    const xMin = clamp(obj.activeZone.xMin, 0.05, 0.45, base.activeZone.xMin);
    const xMax = clamp(obj.activeZone.xMax, 0.55, 0.95, base.activeZone.xMax);
    const yMin = clamp(obj.activeZone.yMin, 0.05, 0.55, base.activeZone.yMin);
    const yMax = clamp(obj.activeZone.yMax, 0.55, 0.98, base.activeZone.yMax);
    if (xMax - xMin >= 0.2 && yMax - yMin >= 0.25) {
      base.activeZone = { xMin, xMax, yMin, yMax };
    }
  }

  if (obj.smoothing && typeof obj.smoothing === 'object') {
    base.smoothing.minCutoff = clamp(obj.smoothing.minCutoff, 0.2, 5.0, base.smoothing.minCutoff);
    base.smoothing.beta = clamp(obj.smoothing.beta, 0.0, 1.0, base.smoothing.beta);
    base.smoothing.dCutoff = clamp(obj.smoothing.dCutoff, 0.2, 5.0, base.smoothing.dCutoff);
  }

  if (obj.music && typeof obj.music === 'object') {
    base.music.pinchEngage = clamp(obj.music.pinchEngage, 0.12, 0.5, base.music.pinchEngage);
    base.music.pinchRelease = clamp(
      obj.music.pinchRelease,
      base.music.pinchEngage + 0.05,
      0.7,
      base.music.pinchRelease,
    );
    base.music.pinchArmMs = clamp(obj.music.pinchArmMs, 40, 400, base.music.pinchArmMs);
    base.music.pinchCooldownMs = clamp(obj.music.pinchCooldownMs, 200, 1500, base.music.pinchCooldownMs);
    base.music.volumeDeadband = clamp(obj.music.volumeDeadband, 0.5, 8.0, base.music.volumeDeadband);
    base.music.volumeUpdateHz = clamp(obj.music.volumeUpdateHz, 5, 30, base.music.volumeUpdateHz);
    base.music.volumeSensitivity = clamp(obj.music.volumeSensitivity, 0.5, 4.0, base.music.volumeSensitivity);
    base.music.waveWindowMs = clamp(obj.music.waveWindowMs, 180, 500, base.music.waveWindowMs);
    base.music.waveMinDistance = clamp(obj.music.waveMinDistance, 0.35, 2.5, base.music.waveMinDistance);
    base.music.waveDominanceRatio = clamp(obj.music.waveDominanceRatio, 1.2, 4.0, base.music.waveDominanceRatio);
    base.music.waveRetractionLockoutMs = clamp(
      obj.music.waveRetractionLockoutMs,
      300,
      1500,
      base.music.waveRetractionLockoutMs,
    );
    base.music.muteHoldMs = clamp(obj.music.muteHoldMs, 400, 2000, base.music.muteHoldMs);
  }

  if (obj.slides && typeof obj.slides === 'object') {
    base.slides.swipeWindowMs = clamp(obj.slides.swipeWindowMs, 180, 500, base.slides.swipeWindowMs);
    base.slides.swipeMinDistance = clamp(obj.slides.swipeMinDistance, 0.35, 2.5, base.slides.swipeMinDistance);
    base.slides.swipeDominanceRatio = clamp(obj.slides.swipeDominanceRatio, 1.2, 4.0, base.slides.swipeDominanceRatio);
    base.slides.swipeCooldownMs = clamp(obj.slides.swipeCooldownMs, 300, 1500, base.slides.swipeCooldownMs);
    base.slides.laserMinCutoff = clamp(obj.slides.laserMinCutoff, 0.2, 2.0, base.slides.laserMinCutoff);
    base.slides.laserBeta = clamp(obj.slides.laserBeta, 0.0, 0.5, base.slides.laserBeta);
    base.slides.clutchHoldMs = clamp(obj.slides.clutchHoldMs, 500, 2000, base.slides.clutchHoldMs);
  }

  if (obj.game && typeof obj.game === 'object') {
    base.game.minCutoff = clamp(obj.game.minCutoff, 0.5, 5.0, base.game.minCutoff);
    base.game.steerDeadZone = clamp(obj.game.steerDeadZone, 0.0, 0.35, base.game.steerDeadZone);
    base.game.steerSensitivity = clamp(obj.game.steerSensitivity, 0.5, 2.5, base.game.steerSensitivity);
    base.game.pinchEngage = clamp(obj.game.pinchEngage, 0.12, 0.5, base.game.pinchEngage);
    base.game.pinchRelease = clamp(
      obj.game.pinchRelease,
      base.game.pinchEngage + 0.05,
      0.7,
      base.game.pinchRelease,
    );
    base.game.pinchArmMs = clamp(obj.game.pinchArmMs, 0, 120, base.game.pinchArmMs);
    base.game.pinchCooldownMs = clamp(obj.game.pinchCooldownMs, 80, 500, base.game.pinchCooldownMs);
    base.game.flickWindowMs = clamp(obj.game.flickWindowMs, 120, 420, base.game.flickWindowMs);
    base.game.flickMinUpwardDistance = clamp(
      obj.game.flickMinUpwardDistance,
      0.15,
      1.5,
      base.game.flickMinUpwardDistance,
    );
    base.game.flickCooldownMs = clamp(obj.game.flickCooldownMs, 200, 1200, base.game.flickCooldownMs);
  }

  if (obj.calibration && typeof obj.calibration === 'object') {
    base.calibration.calibratedAt =
      typeof obj.calibration.calibratedAt === 'string' ? obj.calibration.calibratedAt : null;
    base.calibration.palmSpan = clamp(obj.calibration.palmSpan, 0.05, 0.6, base.calibration.palmSpan);
    base.calibration.openPinchRatio = clamp(obj.calibration.openPinchRatio, 0.4, 1.5, base.calibration.openPinchRatio);
    base.calibration.closedPinchRatio = clamp(
      obj.calibration.closedPinchRatio,
      0.05,
      0.4,
      base.calibration.closedPinchRatio,
    );
    base.calibration.recommendedPinchEngage = clamp(
      obj.calibration.recommendedPinchEngage,
      0.14,
      0.45,
      base.calibration.recommendedPinchEngage,
    );
    base.calibration.recommendedPinchRelease = clamp(
      obj.calibration.recommendedPinchRelease,
      base.calibration.recommendedPinchEngage + 0.06,
      0.65,
      base.calibration.recommendedPinchRelease,
    );
  }

  return base;
}

export function loadConfig(): { config: AppConfig; recoveredFromCorrupt: boolean } {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return { config: structuredClone(DEFAULT_CONFIG), recoveredFromCorrupt: false };
    const parsed = JSON.parse(raw);
    return { config: validateConfig(parsed), recoveredFromCorrupt: false };
  } catch {
    return { config: structuredClone(DEFAULT_CONFIG), recoveredFromCorrupt: true };
  }
}

export function saveConfig(config: AppConfig): void {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(validateConfig(config)));
  } catch {
    // Ignore storage quota errors in restricted sandboxes
  }
}

export function parseConfigJson(jsonText: string): AppConfig {
  const parsed = JSON.parse(jsonText);
  return validateConfig(parsed);
}
