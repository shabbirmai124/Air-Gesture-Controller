import type { Landmark } from '../core/types';

export interface AspectPoint {
  x: number;
  y: number;
  z: number;
}

/**
 * Corrects normalized image X coordinate by aspect ratio (x * w/h)
 * so Euclidean distances remain circular across 4:3 and 16:9 webcams.
 */
export function toAspectCorrected(p: Landmark, width: number, height: number): AspectPoint {
  const safeH = height > 0 ? height : 1;
  const aspect = width > 0 ? width / safeH : 1;
  return {
    x: p.x * aspect,
    y: p.y,
    z: p.z * aspect,
  };
}

export function dist2D(a: { x: number; y: number }, b: { x: number; y: number }): number {
  const dx = a.x - b.x;
  const dy = a.y - b.y;
  return Math.hypot(dx, dy);
}

export function distAspect2D(a: Landmark, b: Landmark, width: number, height: number): number {
  const pa = toAspectCorrected(a, width, height);
  const pb = toAspectCorrected(b, width, height);
  return dist2D(pa, pb);
}

/**
 * Computes palm span reference: Wrist (0) <-> Middle_MCP (9)
 * in aspect-ratio-corrected coordinate space.
 */
export function computePalmSpan(landmarks: Landmark[], width: number, height: number): number {
  if (landmarks.length < 10) return 0;
  return distAspect2D(landmarks[0], landmarks[9], width, height);
}

/**
 * Normalizes a distance between two landmark indices by palm span (0..9).
 */
export function normalizedPairDistance(
  landmarks: Landmark[],
  idxA: number,
  idxB: number,
  width: number,
  height: number,
  palmSpan?: number,
): number {
  const span = palmSpan ?? computePalmSpan(landmarks, width, height);
  if (span <= 1e-4) return 1;
  return distAspect2D(landmarks[idxA], landmarks[idxB], width, height) / span;
}
