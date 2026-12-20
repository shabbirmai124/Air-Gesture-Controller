import { DEFAULT_CONFIG, parseConfigJson } from '../config/defaults';
import { computePalmSpan, distAspect2D } from '../processing/normalizer';
import { OneEuroFilter } from '../processing/smoother';
import { GesturePipeline } from '../pipeline';
import { buildSyntheticHand } from '../simulation/syntheticHand';
import type { GestureEvent, Landmark } from '../core/types';

export interface QaTestResult {
  id: string;
  name: string;
  passed: boolean;
  detail: string;
  durationMs: number;
}

function makePipeline(mode: 'music' | 'slides' | 'game', active = true) {
  const cfg = structuredClone(DEFAULT_CONFIG);
  cfg.activeMode = mode;
  // Disable heavy smoothing only when testing crisp synthetic boundaries? No — keep REAL production smoothing!
  const pipeline = new GesturePipeline(cfg);
  if (active) {
    pipeline.setClutchState('active', 0);
  }
  return { pipeline, cfg };
}

function feed(
  pipeline: GesturePipeline,
  landmarks: Landmark[],
  t: number,
  w = 640,
  h = 480,
): GestureEvent[] {
  return pipeline.processFrame([{ landmarks, handedness: 'Right', score: 0.95 }], t, w, h).newEvents;
}

export function runAllQaTests(): QaTestResult[] {
  const tests: Array<{ id: string; name: string; fn: () => string }> = [
    {
      id: 'QA-01',
      name: 'Distance Invariance (45 cm, 75 cm, 110 cm)',
      fn: () => {
        const scales = [0.3, 0.22, 0.16]; // ~45cm, 75cm, 110cm
        const ratios: number[] = [];
        for (const scale of scales) {
          const lms = buildSyntheticHand({ cx: 0.5, cy: 0.62, scale, pose: 'pinch', pinchRatioOverride: 0.18 });
          const span = computePalmSpan(lms, 640, 480);
          const ratio = distAspect2D(lms[4], lms[8], 640, 480) / span;
          ratios.push(ratio);
        }
        const spread = Math.max(...ratios) - Math.min(...ratios);
        if (spread > 0.015) throw new Error(`Pinch ratio drifted across distances: ${ratios.map((r) => r.toFixed(3)).join(', ')}`);
        return `Pinch ratios identical (${ratios.map((r) => r.toFixed(3)).join(' / ')}, Δ=${spread.toFixed(4)})`;
      },
    },
    {
      id: 'QA-02',
      name: 'Aspect-Ratio Invariance (4:3 vs 16:9)',
      fn: () => {
        const hand43 = buildSyntheticHand({ cx: 0.5, cy: 0.6, scale: 0.2, aspect: 4 / 3, pose: 'pinch', pinchRatioOverride: 0.2 });
        const hand169 = buildSyntheticHand({ cx: 0.5, cy: 0.6, scale: 0.2, aspect: 16 / 9, pose: 'pinch', pinchRatioOverride: 0.2 });
        const r43 = distAspect2D(hand43[4], hand43[8], 640, 480) / computePalmSpan(hand43, 640, 480);
        const r169 = distAspect2D(hand169[4], hand169[8], 1280, 720) / computePalmSpan(hand169, 1280, 720);
        if (Math.abs(r43 - r169) > 0.01) {
          throw new Error(`Aspect mismatch: 4:3=${r43.toFixed(3)}, 16:9=${r169.toFixed(3)}`);
        }
        return `4:3=${r43.toFixed(3)} · 16:9=${r169.toFixed(3)} (Δ=${Math.abs(r43 - r169).toFixed(4)})`;
      },
    },
    {
      id: 'QA-03',
      name: 'Hysteresis Hover Boundary (No Chatter)',
      fn: () => {
        const { pipeline } = makePipeline('music', true);
        let fires = 0;
        // 3s of noise oscillating tightly across engage=0.28 (0.26..0.33, never hitting release 0.38)
        for (let t = 0; t <= 3000; t += 33) {
          const ratio = t % 66 === 0 ? 0.26 : 0.33;
          const lms = buildSyntheticHand({ cx: 0.5, cy: 0.6, scale: 0.22, pose: 'pinch', pinchRatioOverride: ratio });
          const evts = feed(pipeline, lms, t);
          fires += evts.filter((e) => e.action === 'play_pause').length;
        }
        // Release cleanly well above 0.38
        const open = buildSyntheticHand({ cx: 0.5, cy: 0.6, scale: 0.22, pose: 'open_palm' });
        for (let t = 3033; t <= 3200; t += 33) {
          fires += feed(pipeline, open, t).filter((e) => e.action === 'play_pause').length;
        }
        if (fires > 1) throw new Error(`Expected <=1 play/pause trigger, got ${fires}`);
        return `3s oscillation across boundary fired ${fires} time (0 chatter)`;
      },
    },
    {
      id: 'QA-04',
      name: 'Wave Right + Fast Retraction Suppression',
      fn: () => {
        const { pipeline } = makePipeline('music', true);
        let rightCount = 0;
        let leftCount = 0;
        // Hold neutral open palm first
        for (let t = 0; t <= 200; t += 33) {
          feed(pipeline, buildSyntheticHand({ cx: 0.32, cy: 0.6, scale: 0.2, pose: 'open_palm' }), t);
        }
        // Sweep right across active zone over 300 ms
        for (let i = 1; i <= 10; i += 1) {
          const t = 200 + i * 30;
          const cx = 0.32 + (i / 10) * 0.38;
          const evts = feed(pipeline, buildSyntheticHand({ cx, cy: 0.6, scale: 0.2, pose: 'open_palm' }), t);
          rightCount += evts.filter((e) => e.action === 'next_track').length;
          leftCount += evts.filter((e) => e.action === 'prev_track').length;
        }
        // Immediately retract back left within lockout window
        for (let i = 1; i <= 10; i += 1) {
          const t = 500 + i * 30;
          const cx = 0.7 - (i / 10) * 0.38;
          const evts = feed(pipeline, buildSyntheticHand({ cx, cy: 0.6, scale: 0.2, pose: 'open_palm' }), t);
          rightCount += evts.filter((e) => e.action === 'next_track').length;
          leftCount += evts.filter((e) => e.action === 'prev_track').length;
        }
        if (rightCount !== 1 || leftCount !== 0) {
          throw new Error(`Expected 1 next / 0 prev, got ${rightCount} next / ${leftCount} prev`);
        }
        return `1 next_track fired · 0 retraction prev_track false fires`;
      },
    },
    {
      id: 'QA-05',
      name: 'Talking With Hands (60s Relaxed Gesturing)',
      fn: () => {
        const { pipeline } = makePipeline('music', false); // Clutch sleeping (realistic conversational state)
        let triggers = 0;
        for (let t = 0; t <= 60000; t += 100) {
          const cx = 0.45 + Math.sin(t * 0.004) * 0.25;
          const cy = 0.58 + Math.cos(t * 0.006) * 0.12;
          const evts = feed(pipeline, buildSyntheticHand({ cx, cy, scale: 0.2, pose: 'relaxed' }), t);
          triggers += evts.filter((e) => e.action !== 'release_all').length;
        }
        if (triggers !== 0) throw new Error(`Conversational motion caused ${triggers} unintended triggers`);
        return `60s conversational motion · 0 unintended triggers`;
      },
    },
    {
      id: 'QA-06',
      name: 'Pinch-Slide Volume (Rate-Cap + Deadband + Zero Swipe)',
      fn: () => {
        const { pipeline } = makePipeline('music', true);
        pipeline.setVolume(40);
        let volEvents = 0;
        let swipes = 0;
        // Start pinch at y=0.68
        for (let t = 0; t <= 200; t += 25) {
          const evts = feed(pipeline, buildSyntheticHand({ cx: 0.5, cy: 0.68, scale: 0.22, pose: 'pinch' }), t);
          volEvents += evts.filter((e) => e.action === 'volume_set').length;
          swipes += evts.filter((e) => e.action === 'next_track' || e.action === 'prev_track').length;
        }
        // Slide smoothly upward to y=0.45 over 1s
        for (let i = 1; i <= 40; i += 1) {
          const t = 200 + i * 25;
          const cy = 0.68 - (i / 40) * 0.23;
          const evts = feed(pipeline, buildSyntheticHand({ cx: 0.5, cy, scale: 0.22, pose: 'pinch' }), t);
          volEvents += evts.filter((e) => e.action === 'volume_set').length;
          swipes += evts.filter((e) => e.action === 'next_track' || e.action === 'prev_track').length;
        }
        // Release
        for (let t = 1225; t <= 1350; t += 25) {
          const evts = feed(pipeline, buildSyntheticHand({ cx: 0.5, cy: 0.45, scale: 0.22, pose: 'open_palm' }), t);
          swipes += evts.filter((e) => e.action === 'next_track' || e.action === 'prev_track').length;
        }
        if (volEvents < 2 || volEvents > 22 || swipes > 0) {
          throw new Error(`Expected 2..22 rate-capped vol events & 0 swipes; got vol=${volEvents}, swipes=${swipes}`);
        }
        return `${volEvents} rate-capped updates (<=18 Hz) · 0 stray swipes`;
      },
    },
    {
      id: 'QA-07',
      name: 'Mid-Gesture Dropout Flush & Input Release',
      fn: () => {
        const { pipeline } = makePipeline('game', true);
        // Engage pinch jump in game mode
        for (let t = 0; t <= 90; t += 30) {
          feed(pipeline, buildSyntheticHand({ cx: 0.5, cy: 0.6, scale: 0.22, pose: 'pinch' }), t);
        }
        // 6-frame abrupt dropout
        let released = false;
        for (let i = 1; i <= 6; i += 1) {
          const res = pipeline.processFrame([], 90 + i * 33, 640, 480);
          if (res.newEvents.some((e) => e.action === 'release_all')) released = true;
        }
        // Re-entry at opposite edge must NOT trigger phantom flick or jump
        const reenter = feed(pipeline, buildSyntheticHand({ cx: 0.72, cy: 0.55, scale: 0.22, pose: 'open_palm' }), 330);
        const phantom = reenter.some((e) => e.action === 'game_boost' || e.action === 'game_jump');
        if (!released || phantom) {
          throw new Error(`released=${released}, phantomOnReentry=${phantom}`);
        }
        return `Dropout flushed filters & fired release_all · 0 re-entry spikes`;
      },
    },
    {
      id: 'QA-08',
      name: 'Multi-Person Background Lock Stability',
      fn: () => {
        const { pipeline } = makePipeline('music', true);
        let bgTriggers = 0;
        const primary = buildSyntheticHand({ cx: 0.5, cy: 0.65, scale: 0.23, pose: 'relaxed' });
        for (let i = 0; i < 20; i += 1) {
          const t = i * 33;
          // Smaller background hand waving outside zone
          const bgX = 0.08 + (i / 20) * 0.85;
          const bg = buildSyntheticHand({ cx: bgX, cy: 0.16, scale: 0.11, pose: 'open_palm' });
          const res = pipeline.processFrame(
            [
              { landmarks: bg, handedness: 'Left', score: 0.75 },
              { landmarks: primary, handedness: 'Right', score: 0.96 },
            ],
            t,
            640,
            480,
          );
          bgTriggers += res.newEvents.filter((e) => e.action === 'next_track' || e.action === 'prev_track').length;
          if (!res.snapshot.inActiveZone) {
            throw new Error('Background passerby stole active-zone lock');
          }
        }
        if (bgTriggers > 0) throw new Error(`Background hand triggered ${bgTriggers} actions`);
        return `Primary hand locked for 20 frames · 0 background steals`;
      },
    },
    {
      id: 'QA-09',
      name: 'Low-Light Noise Burst Rejection',
      fn: () => {
        const { pipeline } = makePipeline('music', true);
        let triggers = 0;
        for (let i = 0; i < 30; i += 1) {
          const t = i * 33;
          const noisy = buildSyntheticHand({ cx: 0.5, cy: 0.6, scale: 0.2, pose: 'relaxed', jitter: 0.22 });
          const evts = feed(pipeline, noisy, t);
          triggers += evts.filter((e) => e.action !== 'release_all').length;
        }
        if (triggers > 0) throw new Error(`Noise burst triggered ${triggers} phantom events`);
        return `30 jittery frames absorbed cleanly · 0 phantom clicks`;
      },
    },
    {
      id: 'QA-10',
      name: 'Out-of-Zone Reach (Cup / Desk Rest)',
      fn: () => {
        const { pipeline } = makePipeline('music', true);
        let triggers = 0;
        // Pinch and wave completely outside active control box
        for (let i = 0; i < 20; i += 1) {
          const t = i * 33;
          const cx = 0.08;
          const cy = 0.2;
          const pose = i % 2 === 0 ? 'pinch' : 'fist';
          triggers += feed(pipeline, buildSyntheticHand({ cx, cy, scale: 0.2, pose }), t).length;
        }
        if (triggers > 0) throw new Error(`Out-of-zone hand fired ${triggers} triggers`);
        return `Out-of-zone pinches & fists ignored (0 triggers)`;
      },
    },
    {
      id: 'QA-11',
      name: 'Short Fist (250 ms) vs. Sustained Mute (1,000 ms)',
      fn: () => {
        const { pipeline } = makePipeline('music', true);
        let mutes = 0;
        // Short 250 ms fist -> release
        for (let t = 0; t <= 250; t += 33) {
          mutes += feed(pipeline, buildSyntheticHand({ cx: 0.5, cy: 0.6, scale: 0.22, pose: 'fist' }), t).filter(
            (e) => e.action === 'mute_toggle',
          ).length;
        }
        feed(pipeline, buildSyntheticHand({ cx: 0.5, cy: 0.6, scale: 0.22, pose: 'open_palm' }), 300);
        if (mutes !== 0) throw new Error(`Short 250ms fist triggered mute ${mutes} times`);

        // Sustained 1,000 ms fist -> triggers ONCE
        for (let t = 400; t <= 1450; t += 33) {
          mutes += feed(pipeline, buildSyntheticHand({ cx: 0.5, cy: 0.6, scale: 0.22, pose: 'fist' }), t).filter(
            (e) => e.action === 'mute_toggle',
          ).length;
        }
        if (mutes !== 1) throw new Error(`Expected exactly 1 mute after 1s fist, got ${mutes}`);
        return `250 ms fist ignored · 1,000 ms fist fired mute once`;
      },
    },
    {
      id: 'QA-12',
      name: 'Fault & Resilience (Duplicate TS, Corrupt Config, Cleanup)',
      fn: () => {
        // 1. Duplicate timestamp safety in OneEuroFilter
        const f = new OneEuroFilter({ minCutoff: 1.0, beta: 0.007, dCutoff: 1.0 });
        const v1 = f.filter(0.5, 100);
        const v2 = f.filter(0.8, 100); // duplicate timestamp
        if (!Number.isFinite(v1) || !Number.isFinite(v2) || v2 !== v1) {
          throw new Error(`OneEuroFilter did not guard duplicate timestamp (${v1} vs ${v2})`);
        }
        // 2. Corrupt config recovery
        let recovered = false;
        try {
          parseConfigJson('{broken json');
        } catch {
          recovered = true;
        }
        if (!recovered) throw new Error('Expected corrupt JSON to throw cleanly');
        // 3. Forced cleanup releases held inputs cleanly
        const { pipeline } = makePipeline('game', true);
        feed(pipeline, buildSyntheticHand({ cx: 0.5, cy: 0.6, scale: 0.22, pose: 'pinch' }), 10);
        feed(pipeline, buildSyntheticHand({ cx: 0.5, cy: 0.6, scale: 0.22, pose: 'pinch' }), 50);
        const cleanupEvts = pipeline.resetAll(90);
        if (!cleanupEvts.some((e) => e.action === 'release_all')) {
          throw new Error('resetAll did not emit release_all cleanup event');
        }
        return `Duplicate TS guarded · corrupt JSON caught · resetAll released held input`;
      },
    },
  ];

  return tests.map((t) => {
    const start = performance.now();
    try {
      const detail = t.fn();
      return {
        id: t.id,
        name: t.name,
        passed: true,
        detail,
        durationMs: Math.round((performance.now() - start) * 100) / 100,
      };
    } catch (err) {
      return {
        id: t.id,
        name: t.name,
        passed: false,
        detail: err instanceof Error ? err.message : String(err),
        durationMs: Math.round((performance.now() - start) * 100) / 100,
      };
    }
  });
}
