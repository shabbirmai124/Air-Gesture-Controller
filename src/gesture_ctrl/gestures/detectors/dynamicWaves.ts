export type WaveDirection = 'left' | 'right';

export interface WaveResult {
  direction: WaveDirection;
  dx: number;
  dy: number;
}

export interface WaveConfig {
  minDistance: number;
  dominanceRatio: number;
  retractionLockoutMs: number;
}

/**
 * Detects fast horizontal open-palm waves with strict dominance ratio
 * (horizontal travel >= 2.0x vertical) and opposite-direction retraction lockout.
 */
export class DynamicWaveDetector {
  private lastWaveDirection: WaveDirection | null = null;
  private lockoutUntilMs = 0;

  getRemainingLockoutMs(nowMs: number): number {
    return Math.max(0, Math.round(this.lockoutUntilMs - nowMs));
  }

  detectWave(
    displacement: { dx: number; dy: number; dtMs: number } | null,
    nowMs: number,
    config: WaveConfig,
    allowWhenNotOpenPalm = false,
    isOpenPalm = true,
  ): WaveResult | null {
    if (!displacement) return null;
    if (!allowWhenNotOpenPalm && !isOpenPalm) return null;

    const absX = Math.abs(displacement.dx);
    const absY = Math.abs(displacement.dy);

    if (absX < config.minDistance) return null;
    if (absX < absY * config.dominanceRatio) return null;

    const dir: WaveDirection = displacement.dx > 0 ? 'right' : 'left';

    // Suppress opposite-direction retraction immediately after a wave
    if (nowMs < this.lockoutUntilMs && this.lastWaveDirection && dir !== this.lastWaveDirection) {
      return null;
    }
    if (nowMs < this.lockoutUntilMs && this.lastWaveDirection === dir) {
      return null;
    }

    this.lastWaveDirection = dir;
    this.lockoutUntilMs = nowMs + config.retractionLockoutMs;
    return { direction: dir, dx: displacement.dx, dy: displacement.dy };
  }

  detectTwoFingerUpFlick(
    displacement: { dx: number; dy: number; twoFingerDy: number; dtMs: number } | null,
    minUpwardDistance: number,
  ): boolean {
    if (!displacement) return false;
    // Screen Y decreases upward, so upward flick has negative twoFingerDy
    const upDist = -displacement.twoFingerDy;
    const horizDist = Math.abs(displacement.dx);
    return upDist >= minUpwardDistance && upDist > horizDist * 1.15;
  }

  reset(): void {
    this.lastWaveDirection = null;
    this.lockoutUntilMs = 0;
  }
}
