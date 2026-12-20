import type { FeatureVector } from '../../core/types';

export interface StaticPoseSnapshot {
  isOpenPalm: boolean;
  isFist: boolean;
  isIndexPoint: boolean;
  isTwoFingerUp: boolean;
  pinchActive: boolean;
}

/**
 * Dual-threshold hysteresis evaluator for thumb-index pinch.
 * Prevents chattering when pinch distance hovers near the threshold boundary.
 */
export function evaluatePinchHysteresis(
  ratio: number,
  currentlyPinched: boolean,
  engageThreshold: number,
  releaseThreshold: number,
): boolean {
  if (currentlyPinched) {
    return ratio < releaseThreshold;
  }
  return ratio <= engageThreshold;
}

export function classifyStaticPoses(
  features: FeatureVector,
  pinchActive: boolean,
): StaticPoseSnapshot {
  return {
    isOpenPalm: features.isOpenPalm,
    isFist: features.isFist,
    isIndexPoint: features.isIndexPoint && !pinchActive,
    isTwoFingerUp: features.isTwoFingerUp && !pinchActive,
    pinchActive,
  };
}
