export class MonotonicClock {
  private lastMs = 0;

  /** Strictly monotonic millisecond clock derived from performance.now() */
  nowMs(): number {
    const raw = performance.now();
    if (raw <= this.lastMs) {
      this.lastMs += 0.01;
      return this.lastMs;
    }
    this.lastMs = raw;
    return raw;
  }

  reset(): void {
    this.lastMs = 0;
  }
}

export class FpsTracker {
  private readonly samples: number[] = [];
  private readonly maxSamples: number;
  private lastTimestamp: number | null = null;

  constructor(windowSize = 24) {
    this.maxSamples = windowSize;
  }

  tick(timestampMs: number): number {
    if (this.lastTimestamp !== null) {
      const dt = timestampMs - this.lastTimestamp;
      if (dt > 0 && dt < 2000) {
        this.samples.push(dt);
        if (this.samples.length > this.maxSamples) {
          this.samples.shift();
        }
      }
    }
    this.lastTimestamp = timestampMs;
    return this.getFps();
  }

  getFps(): number {
    if (this.samples.length === 0) return 0;
    const avgDt = this.samples.reduce((sum, v) => sum + v, 0) / this.samples.length;
    return avgDt > 0 ? Math.min(240, Math.round(1000 / avgDt)) : 0;
  }

  reset(): void {
    this.samples.length = 0;
    this.lastTimestamp = null;
  }
}
