import type { Landmark } from '../core/types';

export type VirtualPose =
  | 'open_palm'
  | 'pinch'
  | 'fist'
  | 'index_point'
  | 'two_finger'
  | 'relaxed';

export interface SyntheticHandOptions {
  /** Normalized palm center X (0..1) */
  cx: number;
  /** Normalized palm center Y (0..1) */
  cy: number;
  /** Palm span relative to image height (e.g., 0.16 at 110cm, 0.22 at 75cm, 0.30 at 45cm) */
  scale?: number;
  /** Image width / height for circular aspect correction */
  aspect?: number;
  pose: VirtualPose;
  /** Explicit pinch ratio override (distance thumb_tip <-> index_tip / palmSpan) */
  pinchRatioOverride?: number;
  /** Optional random jitter amplitude in palm-span units */
  jitter?: number;
  /** Optional extra upward offset for index+middle tips (used for upward flick) */
  twoFingerOffsetY?: number;
}

/**
 * Generates a anatomically consistent 21-point MediaPipe hand landmark array.
 * Used by both the Virtual Hand Pad fallback UI and automated QA replay tests (QA-01 to QA-12).
 */
export function buildSyntheticHand(opts: SyntheticHandOptions): Landmark[] {
  const aspect = opts.aspect ?? 4 / 3;
  const s = opts.scale ?? 0.2;
  const invA = 1 / aspect;
  const jitter = opts.jitter ?? 0;
  const twoUp = opts.twoFingerOffsetY ?? 0;

  let seed = Math.round((opts.cx * 1000 + opts.cy * 700 + s * 300) * 13);
  const rand = () => {
    seed = (seed * 1664525 + 1013904223) % 4294967296;
    return ((seed / 4294967296) - 0.5) * 2 * jitter * s;
  };

  // Convert local palm-span coords (origin = palm center, +x right, -y up) to normalized frame coords
  const pt = (lx: number, ly: number, lz = 0): Landmark => ({
    x: opts.cx + (lx * s + rand()) * invA,
    y: opts.cy + ly * s + rand(),
    z: lz * s,
  });

  // Base wrist (0) and middle MCP (9): exact distance = 1.0 * palmSpan
  const wrist = pt(0, 0.5, 0);
  const middleMcp = pt(0, -0.5, 0);

  const indexMcp = pt(-0.34, -0.42, 0);
  const ringMcp = pt(0.32, -0.44, 0);
  const pinkyMcp = pt(0.58, -0.32, 0);

  const thumbCmc = pt(-0.32, 0.28, -0.02);
  const thumbMcp = pt(-0.56, 0.02, -0.04);

  // Determine finger extension factors (0 = curled fist, 1 = fully extended)
  // In a real thumb-index pinch, middle/ring/pinky remain relaxed/open rather than clenched into a fist.
  const pose = opts.pose;
  const extIndex = pose === 'fist' ? 0 : pose === 'pinch' ? 0.55 : pose === 'relaxed' ? 0.72 : 1;
  const extMiddle =
    pose === 'open_palm' || pose === 'two_finger' ? 1 : pose === 'pinch' ? 0.85 : pose === 'relaxed' ? 0.68 : 0;
  const extRing = pose === 'open_palm' ? 1 : pose === 'pinch' ? 0.82 : pose === 'relaxed' ? 0.62 : 0;
  const extPinky = pose === 'open_palm' ? 1 : pose === 'pinch' ? 0.8 : pose === 'relaxed' ? 0.58 : 0;
  const extThumb = pose === 'open_palm' ? 1 : pose === 'relaxed' ? 0.55 : 0.25;

  const fingerChain = (
    mcpX: number,
    mcpY: number,
    dxDir: number,
    len: number,
    ext: number,
    extraY = 0,
  ): [Landmark, Landmark, Landmark] => {
    if (ext > 0.75) {
      return [
        pt(mcpX + dxDir * 0.08, mcpY - len * 0.36 + extraY * 0.3),
        pt(mcpX + dxDir * 0.14, mcpY - len * 0.7 + extraY * 0.65),
        pt(mcpX + dxDir * 0.18, mcpY - len + extraY),
      ];
    }
    if (ext > 0.45) {
      // Relaxed / semi-curled
      return [
        pt(mcpX + dxDir * 0.06, mcpY - len * 0.3 + extraY * 0.3),
        pt(mcpX + dxDir * 0.09, mcpY - len * 0.5 + extraY * 0.6),
        pt(mcpX + dxDir * 0.08, mcpY - len * 0.62 + extraY),
      ];
    }
    // Curled closed into palm
    return [
      pt(mcpX, mcpY - 0.16),
      pt(mcpX, mcpY + 0.12),
      pt(mcpX, mcpY + 0.26),
    ];
  };

  let thumbIp: Landmark;
  let thumbTip: Landmark;
  let [indexPip, indexDip, indexTip] = fingerChain(-0.34, -0.42, -0.22, 0.88, extIndex, twoUp);
  const [middlePip, middleDip, middleTip] = fingerChain(0, -0.5, 0, 0.98, extMiddle, twoUp);
  const [ringPip, ringDip, ringTip] = fingerChain(0.32, -0.44, 0.16, 0.88, extRing);
  const [pinkyPip, pinkyDip, pinkyTip] = fingerChain(0.58, -0.32, 0.3, 0.7, extPinky);

  if (pose === 'pinch' || opts.pinchRatioOverride !== undefined) {
    const ratio = opts.pinchRatioOverride ?? 0.16;
    const meetX = -0.38;
    const meetY = -0.92;
    thumbIp = pt(meetX - 0.18, meetY + 0.38);
    thumbTip = pt(meetX - ratio * 0.5, meetY);
    indexPip = pt(-0.34, -0.78);
    indexDip = pt(meetX + 0.08, meetY - 0.16);
    indexTip = pt(meetX + ratio * 0.5, meetY);
  } else if (extThumb > 0.75) {
    thumbIp = pt(-0.82, -0.22, -0.05);
    thumbTip = pt(-1.05, -0.46, -0.06);
  } else {
    thumbIp = pt(-0.48, -0.06, -0.04);
    thumbTip = pt(-0.24, -0.14, -0.04);
  }

  return [
    wrist,       // 0
    thumbCmc,    // 1
    thumbMcp,    // 2
    thumbIp,     // 3
    thumbTip,    // 4
    indexMcp,    // 5
    indexPip,    // 6
    indexDip,    // 7
    indexTip,    // 8
    middleMcp,   // 9
    middlePip,   // 10
    middleDip,   // 11
    middleTip,   // 12
    ringMcp,     // 13
    ringPip,     // 14
    ringDip,     // 15
    ringTip,     // 16
    pinkyMcp,    // 17
    pinkyPip,    // 18
    pinkyDip,    // 19
    pinkyTip,    // 20
  ];
}
