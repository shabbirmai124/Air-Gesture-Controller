import type { ActiveZone, FeatureVector, FingerExtensions, Landmark } from '../core/types';
import { computePalmSpan, distAspect2D } from './normalizer';

export interface HistorySample {
  timestampMs: number;
  palmX: number; // aspect-corrected normalized by palmSpan? Stored raw aspect-corrected + span
  palmY: number;
  twoFingerY: number;
  palmSpan: number;
}

/**
 * Determines whether a finger is extended by comparing tip->wrist distance
 * against PIP/MCP->wrist distance (invariant to scale & camera distance).
 */
function isFingerExtended(
  landmarks: Landmark[],
  tipIdx: number,
  pipIdx: number,
  width: number,
  height: number,
): boolean {
  const tipDist = distAspect2D(landmarks[tipIdx], landmarks[0], width, height);
  const pipDist = distAspect2D(landmarks[pipIdx], landmarks[0], width, height);
  return tipDist > pipDist * 1.12;
}

function isThumbExtended(landmarks: Landmark[], width: number, height: number): boolean {
  const tipToPinkyMcp = distAspect2D(landmarks[4], landmarks[17], width, height);
  const ipToPinkyMcp = distAspect2D(landmarks[3], landmarks[17], width, height);
  const span = Math.max(1e-4, computePalmSpan(landmarks, width, height));
  return tipToPinkyMcp > ipToPinkyMcp * 1.08 && tipToPinkyMcp / span > 0.72;
}

export class FeatureExtractor {
  private readonly history: HistorySample[] = [];
  private readonly maxHistoryMs = 600;
  private readonly maxSamples = 60;

  extract(
    landmarks: Landmark[],
    timestampMs: number,
    width: number,
    height: number,
    activeZone: ActiveZone,
    steerDeadZone: number,
    steerSensitivity: number,
    pinchEngageThreshold: number,
  ): FeatureVector {
    const palmSpan = Math.max(1e-4, computePalmSpan(landmarks, width, height));
    const aspect = height > 0 ? width / height : 1;

    const thumbTip = landmarks[4];
    const indexTip = landmarks[8];
    const middleTip = landmarks[12];
    const wrist = landmarks[0];
    const middleMcp = landmarks[9];

    const pinchRatio = distAspect2D(thumbTip, indexTip, width, height) / palmSpan;
    const pinchMidpoint = {
      x: (thumbTip.x + indexTip.x) * 0.5,
      y: (thumbTip.y + indexTip.y) * 0.5,
    };

    const palmCenter = {
      x: (wrist.x + middleMcp.x) * 0.5,
      y: (wrist.y + middleMcp.y) * 0.5,
    };

    const extensions: FingerExtensions = {
      thumb: isThumbExtended(landmarks, width, height),
      index: isFingerExtended(landmarks, 8, 6, width, height),
      middle: isFingerExtended(landmarks, 12, 10, width, height),
      ring: isFingerExtended(landmarks, 16, 14, width, height),
      pinky: isFingerExtended(landmarks, 20, 18, width, height),
    };

    const isPinchingRaw = pinchRatio <= pinchEngageThreshold;
    const isFist =
      !extensions.index && !extensions.middle && !extensions.ring && !extensions.pinky;
    const isOpenPalm =
      extensions.thumb &&
      extensions.index &&
      extensions.middle &&
      extensions.ring &&
      extensions.pinky;
    const isIndexPoint =
      extensions.index && !extensions.middle && !extensions.ring && !extensions.pinky;
    const isTwoFingerUp =
      extensions.index && extensions.middle && !extensions.ring && !extensions.pinky;

    const inActiveZone =
      palmCenter.x >= activeZone.xMin &&
      palmCenter.x <= activeZone.xMax &&
      palmCenter.y >= activeZone.yMin &&
      palmCenter.y <= activeZone.yMax;

    // Continuous steering axis mapped strictly across active zone width
    const zoneW = Math.max(0.1, activeZone.xMax - activeZone.xMin);
    const rawNorm = Math.min(1, Math.max(0, (middleMcp.x - activeZone.xMin) / zoneW));
    const centered = (rawNorm - 0.5) * 2; // -1..+1
    let steerAxis = 0;
    if (Math.abs(centered) > steerDeadZone) {
      const sign = Math.sign(centered);
      const scaled = ((Math.abs(centered) - steerDeadZone) / (1 - steerDeadZone)) * steerSensitivity;
      steerAxis = sign * Math.min(1, Math.max(0, scaled));
    }

    // Store bounded rolling history for velocity calculation
    const twoFingerY = (indexTip.y + middleTip.y) * 0.5;
    this.history.push({
      timestampMs,
      palmX: palmCenter.x * aspect,
      palmY: palmCenter.y,
      twoFingerY,
      palmSpan,
    });

    const cutoff = timestampMs - this.maxHistoryMs;
    while (this.history.length > 0 && this.history[0].timestampMs < cutoff) {
      this.history.shift();
    }
    while (this.history.length > this.maxSamples) {
      this.history.shift();
    }

    const palmVel = this.computePalmVelocity(timestampMs, 280);
    const twoFingerVelocityY = this.computeTwoFingerVelocityY(timestampMs, 200);

    return {
      timestampMs,
      palmSpan,
      pinchRatio,
      pinchMidpoint,
      indexTip: { x: indexTip.x, y: indexTip.y },
      palmCenter,
      wrist: { x: wrist.x, y: wrist.y },
      extensions,
      isPinchingRaw,
      isFist,
      isOpenPalm,
      isIndexPoint,
      isTwoFingerUp,
      inActiveZone,
      steerAxis,
      steerNormalized: rawNorm,
      palmVelocityX: palmVel.vx,
      palmVelocityY: palmVel.vy,
      twoFingerVelocityY,
    };
  }

  getDisplacement(
    windowMs: number,
    nowMs: number,
  ): { dx: number; dy: number; dtMs: number; twoFingerDy: number } | null {
    if (this.history.length < 2) return null;
    const latest = this.history[this.history.length - 1];
    const targetStart = nowMs - windowMs;
    let earliest = this.history[0];
    for (let i = 0; i < this.history.length; i += 1) {
      if (this.history[i].timestampMs >= targetStart) {
        earliest = this.history[i];
        break;
      }
    }
    const dtMs = latest.timestampMs - earliest.timestampMs;
    if (dtMs <= 20) return null;
    const avgSpan = Math.max(1e-4, (latest.palmSpan + earliest.palmSpan) * 0.5);
    return {
      dx: (latest.palmX - earliest.palmX) / avgSpan,
      dy: (latest.palmY - earliest.palmY) / avgSpan,
      twoFingerDy: (latest.twoFingerY - earliest.twoFingerY) / avgSpan,
      dtMs,
    };
  }

  private computePalmVelocity(nowMs: number, windowMs: number): { vx: number; vy: number } {
    const disp = this.getDisplacement(windowMs, nowMs);
    if (!disp) return { vx: 0, vy: 0 };
    const dtSec = disp.dtMs / 1000;
    return { vx: disp.dx / dtSec, vy: disp.dy / dtSec };
  }

  private computeTwoFingerVelocityY(nowMs: number, windowMs: number): number {
    const disp = this.getDisplacement(windowMs, nowMs);
    if (!disp) return 0;
    return disp.twoFingerDy / (disp.dtMs / 1000);
  }

  reset(): void {
    this.history.length = 0;
  }
}
