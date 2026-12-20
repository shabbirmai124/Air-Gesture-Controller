import { FilesetResolver, HandLandmarker } from '@mediapipe/tasks-vision';

export interface WorkerInitMessage {
  type: 'init';
  wasmPath: string;
  modelBuffer: ArrayBuffer;
  minDetectionConfidence: number;
  minPresenceConfidence: number;
  minTrackingConfidence: number;
}

export interface WorkerDetectMessage {
  type: 'detect';
  bitmap: ImageBitmap;
  timestampMs: number;
}

export interface WorkerCloseMessage {
  type: 'close';
}

type IncomingMessage = WorkerInitMessage | WorkerDetectMessage | WorkerCloseMessage;

let landmarker: HandLandmarker | null = null;
let lastTimestampMs = 0;

self.onmessage = async (event: MessageEvent<IncomingMessage>) => {
  const msg = event.data;
  if (msg.type === 'init') {
    try {
      if (landmarker) {
        landmarker.close();
        landmarker = null;
      }
      const vision = await FilesetResolver.forVisionTasks(msg.wasmPath);
      const common = {
        runningMode: 'VIDEO' as const,
        numHands: 1,
        minHandDetectionConfidence: msg.minDetectionConfidence,
        minHandPresenceConfidence: msg.minPresenceConfidence,
        minTrackingConfidence: msg.minTrackingConfidence,
      };
      let delegate: 'GPU' | 'CPU' = 'CPU';
      try {
        landmarker = await HandLandmarker.createFromOptions(vision, {
          ...common,
          baseOptions: {
            modelAssetBuffer: new Uint8Array(msg.modelBuffer),
            delegate: 'GPU',
          },
        });
        delegate = 'GPU';
      } catch {
        landmarker = await HandLandmarker.createFromOptions(vision, {
          ...common,
          baseOptions: {
            modelAssetBuffer: new Uint8Array(msg.modelBuffer),
            delegate: 'CPU',
          },
        });
        delegate = 'CPU';
      }
      lastTimestampMs = 0;
      self.postMessage({ type: 'ready', delegate });
    } catch (err) {
      self.postMessage({
        type: 'error',
        message: err instanceof Error ? err.message : 'Worker initialization failed',
      });
    }
  } else if (msg.type === 'detect') {
    if (!landmarker) {
      msg.bitmap.close();
      return;
    }
    let intTs = Math.floor(msg.timestampMs);
    if (intTs <= lastTimestampMs) intTs = lastTimestampMs + 1;
    lastTimestampMs = intTs;
    try {
      const result = landmarker.detectForVideo(msg.bitmap, intTs);
      const hands = (result.landmarks ?? []).map((lms, idx) => {
        const cat = result.handednesses?.[idx]?.[0];
        return {
          landmarks: lms.map((p) => ({ x: p.x, y: p.y, z: p.z })),
          handedness: cat?.categoryName === 'Left' ? 'Left' : 'Right',
          score: cat?.score ?? 1,
        };
      });
      self.postMessage({ type: 'result', timestampMs: intTs, hands });
    } catch (err) {
      self.postMessage({
        type: 'error',
        message: err instanceof Error ? err.message : 'Worker detect error',
      });
    } finally {
      msg.bitmap.close();
    }
  } else if (msg.type === 'close') {
    if (landmarker) {
      landmarker.close();
      landmarker = null;
    }
    lastTimestampMs = 0;
  }
};
