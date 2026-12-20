import type { Landmark } from '../core/types';

export interface StructuredLogEntry {
  level: 'info' | 'warn' | 'error';
  stage: string;
  message: string;
  timestampIso: string;
}

export interface RecordedCoordinateFrame {
  timestampMs: number;
  width: number;
  height: number;
  landmarks: Landmark[];
}

/**
 * Bounded structured log buffer (zero unbounded memory growth).
 */
export class StructuredLogger {
  private readonly entries: StructuredLogEntry[] = [];
  private readonly maxEntries: number;

  constructor(maxEntries = 120) {
    this.maxEntries = maxEntries;
  }

  log(level: StructuredLogEntry['level'], stage: string, message: string): void {
    this.entries.unshift({
      level,
      stage,
      message,
      timestampIso: new Date().toISOString(),
    });
    if (this.entries.length > this.maxEntries) {
      this.entries.length = this.maxEntries;
    }
  }

  getEntries(): StructuredLogEntry[] {
    return [...this.entries];
  }

  clear(): void {
    this.entries.length = 0;
  }
}

/**
 * Privacy-preserving anonymized numeric coordinate-only recorder for QA fixture tuning.
 * Never captures, encodes, or stores raw webcam video pixels.
 */
export class CoordinateFixtureRecorder {
  private recording = false;
  private frames: RecordedCoordinateFrame[] = [];
  private readonly maxFrames: number;

  constructor(maxFrames = 300) {
    this.maxFrames = maxFrames;
  }

  isRecording(): boolean {
    return this.recording;
  }

  getFrameCount(): number {
    return this.frames.length;
  }

  start(): void {
    this.frames = [];
    this.recording = true;
  }

  stop(): RecordedCoordinateFrame[] {
    this.recording = false;
    return [...this.frames];
  }

  record(timestampMs: number, width: number, height: number, landmarks: Landmark[]): void {
    if (!this.recording || landmarks.length !== 21) return;
    if (this.frames.length >= this.maxFrames) {
      this.recording = false;
      return;
    }
    this.frames.push({
      timestampMs: Math.round(timestampMs),
      width,
      height,
      landmarks: landmarks.map((p) => ({
        x: Number(p.x.toFixed(4)),
        y: Number(p.y.toFixed(4)),
        z: Number(p.z.toFixed(4)),
      })),
    });
  }

  exportJson(): string {
    return JSON.stringify(
      {
        schema: 'air-gesture-numeric-fixture-v1',
        videoIncluded: false,
        frameCount: this.frames.length,
        frames: this.frames,
      },
      null,
      2,
    );
  }
}
