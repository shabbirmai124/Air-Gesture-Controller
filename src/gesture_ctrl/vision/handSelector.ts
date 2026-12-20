import type { ActiveZone, HandObservation, Landmark } from '../core/types';
import { computePalmSpan } from '../processing/normalizer';

export interface RawHandResult {
  landmarks: Landmark[];
  handedness: 'Left' | 'Right';
  score: number;
}

export class HandSelector {
  private lockedHandedness: 'Left' | 'Right' | null = null;
  private missedFrames = 0;

  select(
    hands: RawHandResult[],
    timestampMs: number,
    width: number,
    height: number,
    activeZone: ActiveZone,
  ): HandObservation | null {
    if (hands.length === 0) {
      this.missedFrames += 1;
      if (this.missedFrames > 8) {
        this.lockedHandedness = null;
      }
      return null;
    }

    const candidates: HandObservation[] = hands.map((h, handIndex) => {
      const palmSpan = computePalmSpan(h.landmarks, width, height);
      const wrist = h.landmarks[0];
      const middleMcp = h.landmarks[9];
      const center = {
        x: (wrist.x + middleMcp.x) * 0.5,
        y: (wrist.y + middleMcp.y) * 0.5,
      };
      const inActiveZone =
        center.x >= activeZone.xMin &&
        center.x <= activeZone.xMax &&
        center.y >= activeZone.yMin &&
        center.y <= activeZone.yMax;

      return {
        timestampMs,
        handIndex,
        handedness: h.handedness,
        score: h.score,
        landmarks: h.landmarks,
        palmSpan,
        center,
        inActiveZone,
      };
    });

    // Prefer active-zone hands, then previously locked hand, then largest palm span
    candidates.sort((a, b) => {
      if (a.inActiveZone !== b.inActiveZone) return a.inActiveZone ? -1 : 1;
      if (this.lockedHandedness) {
        const aLock = a.handedness === this.lockedHandedness;
        const bLock = b.handedness === this.lockedHandedness;
        if (aLock !== bLock) return aLock ? -1 : 1;
      }
      return b.palmSpan - a.palmSpan;
    });

    const chosen = candidates[0];
    this.lockedHandedness = chosen.handedness;
    this.missedFrames = 0;
    return chosen;
  }

  reset(): void {
    this.lockedHandedness = null;
    this.missedFrames = 0;
  }
}
