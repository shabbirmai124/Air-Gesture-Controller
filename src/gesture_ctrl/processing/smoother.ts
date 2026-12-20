import type { Landmark, OneEuroParams } from '../core/types';

class LowPassFilter {
  private prev: number | null = null;

  filter(value: number, alpha: number): number {
    if (this.prev === null) {
      this.prev = value;
      return value;
    }
    const next = alpha * value + (1 - alpha) * this.prev;
    this.prev = next;
    return next;
  }

  lastValue(): number {
    return this.prev ?? 0;
  }

  hasValue(): boolean {
    return this.prev !== null;
  }

  reset(): void {
    this.prev = null;
  }
}

function smoothingFactor(dtSec: number, cutoffHz: number): number {
  const r = 2 * Math.PI * cutoffHz * dtSec;
  return r / (r + 1);
}

export class OneEuroFilter {
  private readonly xFilter = new LowPassFilter();
  private readonly dxFilter = new LowPassFilter();
  private lastTimestampMs: number | null = null;

  private minCutoff: number;
  private beta: number;
  private dCutoff: number;

  constructor(params: OneEuroParams) {
    this.minCutoff = params.minCutoff;
    this.beta = params.beta;
    this.dCutoff = params.dCutoff;
  }

  setParams(params: OneEuroParams): void {
    this.minCutoff = params.minCutoff;
    this.beta = params.beta;
    this.dCutoff = params.dCutoff;
  }

  filter(value: number, timestampMs: number): number {
    if (this.lastTimestampMs === null) {
      this.lastTimestampMs = timestampMs;
      this.dxFilter.filter(0, 1);
      return this.xFilter.filter(value, 1);
    }

    // Protect against duplicate or out-of-order timestamps
    const dtMs = timestampMs - this.lastTimestampMs;
    if (dtMs <= 0) {
      return this.xFilter.hasValue() ? this.xFilter.lastValue() : value;
    }

    const dtSec = Math.min(0.2, dtMs / 1000);
    this.lastTimestampMs = timestampMs;

    const aD = smoothingFactor(dtSec, this.dCutoff);
    const dx = this.xFilter.hasValue() ? (value - this.xFilter.lastValue()) / dtSec : 0;
    const edx = this.dxFilter.filter(dx, aD);
    const cutoff = this.minCutoff + this.beta * Math.abs(edx);
    const a = smoothingFactor(dtSec, cutoff);
    return this.xFilter.filter(value, a);
  }

  reset(): void {
    this.xFilter.reset();
    this.dxFilter.reset();
    this.lastTimestampMs = null;
  }
}

export class OneEuroBank2D {
  private readonly fx: OneEuroFilter;
  private readonly fy: OneEuroFilter;

  constructor(params: OneEuroParams) {
    this.fx = new OneEuroFilter(params);
    this.fy = new OneEuroFilter(params);
  }

  setParams(params: OneEuroParams): void {
    this.fx.setParams(params);
    this.fy.setParams(params);
  }

  filter(point: { x: number; y: number }, timestampMs: number): { x: number; y: number } {
    return {
      x: this.fx.filter(point.x, timestampMs),
      y: this.fy.filter(point.y, timestampMs),
    };
  }

  reset(): void {
    this.fx.reset();
    this.fy.reset();
  }
}

export class HandLandmarkSmoother {
  private readonly filters: Array<{ x: OneEuroFilter; y: OneEuroFilter; z: OneEuroFilter }>;

  constructor(params: OneEuroParams) {
    this.filters = Array.from({ length: 21 }, () => ({
      x: new OneEuroFilter(params),
      y: new OneEuroFilter(params),
      z: new OneEuroFilter(params),
    }));
  }

  setParams(params: OneEuroParams): void {
    for (const f of this.filters) {
      f.x.setParams(params);
      f.y.setParams(params);
      f.z.setParams(params);
    }
  }

  filter(landmarks: Landmark[], timestampMs: number): Landmark[] {
    return landmarks.map((lm, i) => {
      const f = this.filters[i];
      if (!f) return lm;
      return {
        x: f.x.filter(lm.x, timestampMs),
        y: f.y.filter(lm.y, timestampMs),
        z: f.z.filter(lm.z, timestampMs),
      };
    });
  }

  /** Mandatory state flush on tracking dropout to prevent stale jumps */
  reset(): void {
    for (const f of this.filters) {
      f.x.reset();
      f.y.reset();
      f.z.reset();
    }
  }
}
