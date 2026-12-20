import { FilesetResolver, HandLandmarker } from '@mediapipe/tasks-vision';
import type { AppConfig } from '../core/types';
import type { RawHandResult } from './handSelector';

export interface LandmarkerStatus {
  ready: boolean;
  delegate: 'GPU' | 'CPU' | 'none';
  error: string | null;
  modelBytes: number;
}

const LOCAL_WASM_PATH = '/wasm';
const LOCAL_MODEL_PATH = '/models/hand_landmarker.task';

/**
 * Verifies the self-hosted .task bundle is real binary data and NOT an SPA HTML fallback.
 */
async function verifyAndLoadModelBuffer(url: string): Promise<Uint8Array> {
  const res = await fetch(url, { cache: 'force-cache' });
  if (!res.ok) {
    throw new Error(`Model fetch failed (${res.status}) at ${url}`);
  }
  const contentType = res.headers.get('content-type') ?? '';
  if (contentType.includes('text/html')) {
    throw new Error(`Model path ${url} returned HTML instead of binary .task data`);
  }
  const buf = new Uint8Array(await res.arrayBuffer());
  if (buf.byteLength < 100_000) {
    throw new Error(`Model bundle at ${url} is truncated (${buf.byteLength} bytes)`);
  }
  // Guard against HTML fallback even if server sent generic MIME header
  const head = new TextDecoder().decode(buf.slice(0, 32)).toLowerCase();
  if (head.includes('<!doctype') || head.includes('<html')) {
    throw new Error(`Model bundle at ${url} contains HTML content instead of binary weights`);
  }
  return buf;
}

export class TasksHandLandmarkerService {
  private landmarker: HandLandmarker | null = null;
  private lastTimestampMs = 0;
  private delegate: 'GPU' | 'CPU' | 'none' = 'none';
  private modelBytes = 0;

  getDelegate(): 'GPU' | 'CPU' | 'none' {
    return this.delegate;
  }

  getModelBytes(): number {
    return this.modelBytes;
  }

  isReady(): boolean {
    return this.landmarker !== null;
  }

  async init(config: AppConfig): Promise<LandmarkerStatus> {
    this.close();
    try {
      const modelBuffer = await verifyAndLoadModelBuffer(LOCAL_MODEL_PATH);
      this.modelBytes = modelBuffer.byteLength;

      const vision = await FilesetResolver.forVisionTasks(LOCAL_WASM_PATH);

      const baseOptions = {
        modelAssetBuffer: modelBuffer,
      };

      const commonOptions = {
        runningMode: 'VIDEO' as const,
        numHands: 1,
        minHandDetectionConfidence: config.minDetectionConfidence,
        minHandPresenceConfidence: config.minPresenceConfidence,
        minTrackingConfidence: config.minTrackingConfidence,
      };

      // Try GPU delegate first, automatically fall back to CPU if WebGL fails
      try {
        this.landmarker = await HandLandmarker.createFromOptions(vision, {
          ...commonOptions,
          baseOptions: { ...baseOptions, delegate: 'GPU' },
        });
        this.delegate = 'GPU';
      } catch {
        this.landmarker = await HandLandmarker.createFromOptions(vision, {
          ...commonOptions,
          baseOptions: { ...baseOptions, delegate: 'CPU' },
        });
        this.delegate = 'CPU';
      }

      this.lastTimestampMs = 0;
      return {
        ready: true,
        delegate: this.delegate,
        error: null,
        modelBytes: this.modelBytes,
      };
    } catch (err) {
      this.delegate = 'none';
      const msg = err instanceof Error ? err.message : 'Unable to initialize hand landmarker';
      return {
        ready: false,
        delegate: 'none',
        error: msg,
        modelBytes: this.modelBytes,
      };
    }
  }

  /**
   * Runs VIDEO-mode inference on a frame with strictly monotonic integer ms timestamp.
   */
  detectVideo(source: HTMLVideoElement | HTMLCanvasElement, timestampMs: number): RawHandResult[] {
    if (!this.landmarker) return [];

    // Ensure strictly increasing integer ms timestamps (prevents MediaPipe ordering crash)
    let intTs = Math.floor(timestampMs);
    if (intTs <= this.lastTimestampMs) {
      intTs = this.lastTimestampMs + 1;
    }
    this.lastTimestampMs = intTs;

    const result = this.landmarker.detectForVideo(source, intTs);
    if (!result.landmarks || result.landmarks.length === 0) {
      return [];
    }

    return result.landmarks.map((lms, idx) => {
      const cat = result.handednesses?.[idx]?.[0];
      const rawName = cat?.categoryName ?? 'Right';
      return {
        landmarks: lms.map((p) => ({ x: p.x, y: p.y, z: p.z })),
        handedness: rawName === 'Left' ? 'Left' : 'Right',
        score: cat?.score ?? 1,
      };
    });
  }

  close(): void {
    if (this.landmarker) {
      try {
        this.landmarker.close();
      } catch {
        // Ignore already-closed detector
      }
      this.landmarker = null;
    }
    this.delegate = 'none';
    this.lastTimestampMs = 0;
  }
}
