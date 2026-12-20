# BUILD_AUDIT.md — Live Zero-Gap Verification Tracker

Target Stack: **JavaScript / TypeScript Browser App** (React 19 + Vite 8 + `@mediapipe/tasks-vision@^1.5.0`)
Modes Enabled: **All Three** (Music Control, Slide Decks, Browser Game)

## 1. File Map Checklist
- [x] `README.md` (all 14 mandatory sections complete)
- [x] `BUILD_AUDIT.md` (this file)
- [x] `package.json` (`dev`, `build`, `preview`, `lint`, `test`, `verify:model`)
- [x] `index.html`
- [x] `metadata.json`
- [x] `vite.config.ts` (`.task` binary MIME middleware, `0.0.0.0:3000`, `hmr: false`)
- [x] `tsconfig.json`
- [x] `public/models/hand_landmarker.task` (7.5 MB float16 binary, SHA-256 verified)
- [x] `public/wasm/vision_wasm_internal.{js,wasm}` & `vision_wasm_module_internal.{js,wasm}`
- [x] `scripts/run-qa.ts` & `scripts/run-qa-runner.mjs`
- [x] `scripts/verify-model.mjs`
- [x] `src/main.tsx`
- [x] `src/vite-env.d.ts`
- [x] `src/index.css`
- [x] `src/App.tsx`
- [x] `src/gesture_ctrl/core/types.ts`
- [x] `src/gesture_ctrl/core/clock.ts`
- [x] `src/gesture_ctrl/config/defaults.ts`
- [x] `src/gesture_ctrl/vision/landmarker.ts`
- [x] `src/gesture_ctrl/vision/visionWorker.ts`
- [x] `src/gesture_ctrl/vision/handSelector.ts`
- [x] `src/gesture_ctrl/processing/normalizer.ts`
- [x] `src/gesture_ctrl/processing/smoother.ts`
- [x] `src/gesture_ctrl/processing/featureExtractor.ts`
- [x] `src/gesture_ctrl/gestures/detectors/staticPoses.ts`
- [x] `src/gesture_ctrl/gestures/detectors/dynamicWaves.ts`
- [x] `src/gesture_ctrl/gestures/clutchGuard.ts`
- [x] `src/gesture_ctrl/gestures/stateMachine.ts`
- [x] `src/gesture_ctrl/pipeline.ts`
- [x] `src/gesture_ctrl/actions/keyboardAdapter.ts`
- [x] `src/gesture_ctrl/actions/dispatcher.ts`
- [x] `src/gesture_ctrl/targets/webAudioPlayer.ts`
- [x] `src/gesture_ctrl/simulation/syntheticHand.ts`
- [x] `src/gesture_ctrl/utils/loggingSetup.ts`
- [x] `src/gesture_ctrl/qa/qaSuite.ts`
- [x] `src/components/HudViewfinder.tsx`
- [x] `src/components/TargetsPanel.tsx`
- [x] `src/components/CalibrationPanel.tsx`
- [x] `src/components/SettingsAndQaPanel.tsx`
- [x] `src/components/CompactPill.tsx`

## 2. Gesture-to-Action Spec Checklist (Section 3)
- [x] Music: Thumb-index pinch tap (`4 <-> 8`, engage <= 0.28, release >= 0.38, 140 ms arm, 600 ms cooldown)
- [x] Music: Pinch-and-hold vertical slide (wave lockout, 2.5% deadband, 18 Hz cap)
- [x] Music: Right/left open-palm wave (320 ms window, 2:1 dominance, 820 ms retraction lockout)
- [x] Music: Closed fist sustained hold (800 ms Mute/Unmute, radial ring, suppressed from pinch misread)
- [x] Slides: Fast right/left swipe (2:1 dominance, 800 ms cooldown + retraction lockout)
- [x] Slides: Single index finger laser pointer (`minCutoff = 0.5 Hz`)
- [x] Slides: Open palm sustained hold (1,000 ms clutch toggle, Gray/Amber/Green badge + cue)
- [x] Game: Horizontal palm steering inside active box + neutral center dead zone
- [x] Game: Quick thumb-index pinch jump/fire (`20 ms` arm, guaranteed release on dropout)
- [x] Game: Two-finger upward flick boost (`240 ms` window, short cooldown)

## 3. Automated QA Tests Checklist (QA-01 to QA-12)
- [x] QA-01 Distance Invariance (45 cm, 75 cm, 110 cm)
- [x] QA-02 Aspect-Ratio Invariance (4:3 vs. 16:9)
- [x] QA-03 Hysteresis Boundary Hover
- [x] QA-04 Wave + Retraction Suppression
- [x] QA-05 60s Conversational Hand Talking
- [x] QA-06 Pinch-Slide Volume Rate-Cap + Deadband + Zero Swipe
- [x] QA-07 Mid-Gesture Tracking Dropout Flush & Release
- [x] QA-08 Multi-Person Background Lock Stability
- [x] QA-09 Low-Light Noise Burst Rejection
- [x] QA-10 Out-of-Zone Reach Rejection
- [x] QA-11 Short Fist (250 ms) vs. Sustained Mute (1,000 ms)
- [x] QA-12 Resilience Suite (duplicate TS, corrupt JSON, `resetAll` cleanup)

## 4. 18-Bug Self-Healing Audit Checklist
- [x] 1. No legacy `mediapipe.solutions` imports
- [x] 2. Self-hosted binary `.task` and `.wasm` assets verified (no HTML fallback / CORS)
- [x] 3. Raw `Uint8Array` passed via `modelAssetBuffer`
- [x] 4. Browser WASM/WebGL runtime free of Python/wheel mismatches
- [x] 5. Strictly monotonic integer millisecond timestamps
- [x] 6. Single mirror-flip aligned across capture, inference, and HUD
- [x] 7. RGBA canvas input passed cleanly (no BGR channel swap)
- [x] 8. Aspect-ratio correction (`x * width / height`) applied before distances
- [x] 9. Palm-span normalization (`0 <-> 9`) replaces raw pixel distances
- [x] 10. Dual pinch hysteresis + arming + cooldown prevent chattering
- [x] 11. Retraction lockout prevents reverse-swipe double-fire
- [x] 12. Dropout filter & velocity flush prevents post-dropout phantom spikes
- [x] 13. `KeyboardAdapter.releaseAll()` prevents stuck keys on dropout/exit/tab-hide
- [x] 14. Clear browser target adapters & OS permissions documented in README Section 7
- [x] 15. 640×480 default, `numHands: 1`, bounded buffers, `close()` & bitmap cleanup
- [x] 16. Corrupt config recovers safely to validated defaults with banner
- [x] 17. Missing/denied camera falls back cleanly to Virtual Hand simulator
- [x] 18. Automatic `GPU -> CPU` fallback + `visibilitychange` throttling warning

## 5. README.md 14 Mandatory Sections
- [x] 1. Project Overview & Key Features
- [x] 2. System Architecture & Pipeline Diagram
- [x] 3. Complete Project File Map
- [x] 4. Scope & Requirements (Needed vs. Not Needed)
- [x] 5. Complete Gesture Reference Table
- [x] 6. Exact Step-by-Step Installation & Setup
- [x] 7. OS-Specific Permissions & Setup Guide
- [x] 8. First-Run Onboarding, Calibration & Practice Sandbox Guide
- [x] 9. Configuration & Tuning Guide
- [x] 10. Hybrid WebSocket Bridge Security Model
- [x] 11. Privacy, Safety & Data Guarantee
- [x] 12. Automated QA Test Suite & How to Run Verification
- [x] 13. Complete Troubleshooting & Failure-Mode Matrix
- [x] 14. Packaging, Distribution & Performance Benchmarks
