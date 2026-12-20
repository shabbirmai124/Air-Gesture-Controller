# Air Gesture Controller — Complete Engineering Guide

## 1. Project Overview & Key Features
**AirGesture** is a 100% local, zero-cloud, privacy-preserving **Webcam Air-Gesture Controller** built with React, TypeScript, Vite, Tailwind CSS, and Google's modern **MediaPipe Tasks Hand Landmarker** (`@mediapipe/tasks-vision@^1.5.0`).

Rest your elbow on a desk or armrest, raise one hand into the lower-center virtual **Active Control Zone**, and operate three complete interactive modes in mid-air without wearables, depth cameras, or cloud APIs:
- **Music Control Mode**: Pinch tap for Play/Pause, pinch-and-slide vertically for rate-capped analog volume mixing (built-in Web Audio API synthesizer), horizontal open-palm wave for Next/Previous track, and sustained closed fist hold for Mute/Unmute.
- **Slide Deck Presenter Mode**: Fast horizontal swipe for Next/Previous slides, single index-finger pointing for a rock-steady One Euro smoothed laser pointer, and sustained 1-second open-palm hold to toggle the gesture clutch (Sleep/Active).
- **Browser Game Controller Mode (`Air Runner`)**: Continuous horizontal palm steering inside the active control zone with a center neutral dead zone, low-latency pinch tap for Jump/Fire, and two-finger upward flick for Boost—with guaranteed key release on tracking dropout.
- **Diagnostic HUD & Compact Pill Mode**: Mirrored 21-point hand skeleton, lower-center active control zone box, live pinch proximity meter with engage/release markers, radial hold progress ring, 3-color status badge (`Gray` = Sleeping, `Amber` = Arming, `Green` = Active), FPS counter, and collapsible Compact Status Pill.
- **Virtual Hand Simulator**: Full mouse/touch 21-point synthetic hand pad with pose buttons, Wave Left/Right, and Flick Up triggers so every mode and gesture can be tested immediately without a webcam.

---

## 2. System Architecture & Pipeline Diagram
Every frame flows strictly through a decoupled 5-stage pipeline with immutable data contracts:

```text
[Webcam / Virtual Hand Pad]
        │  Single mirror flip (aligned coordinate frame)
        ▼
[Stage 1: Capture & Vision]
  - TasksHandLandmarkerService (runningMode: "VIDEO", numHands: 1, GPU -> CPU fallback)
  - Off-main-thread option via visionWorker.ts
  - HandSelector (active-zone priority + handedness lock + largest palm span)
        │  HandObservation
        ▼
[Stage 2: Processing]
  - normalizer.ts (aspect correction x * w/h, palm span Wrist 0 <-> Middle_MCP 9)
  - smoother.ts (One Euro Filter bank + duplicate-TS guard + dropout flush)
  - featureExtractor.ts (pinch ratio, curl booleans, rolling velocity ring buffer)
        │  FeatureVector
        ▼
[Stage 3: Gesture Engine]
  - staticPoses.ts (dual-threshold pinch hysteresis, fist, open palm, index point, 2-finger)
  - dynamicWaves.ts (2:1 horizontal dominance, retraction lockout, upward flick)
  - clutchGuard.ts (active zone gate, 1s open-palm wake/sleep, 15s idle sleep)
  - stateMachine.ts (Idle -> Armed -> Active -> Cooldown + mutual exclusion)
        │  GestureEvent[]
        ▼
[Stage 4: Safety & Action Dispatcher]
  - dispatcher.ts (routes events, enforces releaseAllHeldInputs())
  - keyboardAdapter.ts (tracks logically held keys, guaranteed release on dropout/exit)
        │
        ▼
[Stage 5: Interactive Targets]
  - webAudioPlayer.ts (local Web Audio synth, cues, volume mixer, mute)
  - TargetsPanel.tsx (Music deck, 4-slide laser deck, Air Runner game)
```

---

## 3. Complete Project File Map
- `index.html` — Entry HTML page with synced metadata, fonts (`Plus Jakarta Sans`, `DM Sans`, `JetBrains Mono`), and root mount.
- `metadata.json` — App identity, description, and browser camera permission declaration.
- `package.json` — Dependencies (`@mediapipe/tasks-vision@^1.5.0`, React 19, Vite 8, Tailwind v4) and scripts (`dev`, `build`, `preview`, `lint`, `test`, `verify:model`).
- `vite.config.ts` — Vite config serving on `0.0.0.0:3000`, `hmr: false`, and binary `application/octet-stream` MIME header for `.task` assets.
- `tsconfig.json` — Strict TypeScript compiler configuration.
- `BUILD_AUDIT.md` — Live requirement, file, gesture, QA test, 18-bug audit, and README completion tracker.
- `README.md` — This 14-section engineering guide.
- `public/models/hand_landmarker.task` — Self-hosted same-origin MediaPipe float16 hand landmark model bundle (7.5 MB).
- `public/wasm/vision_wasm_internal.{js,wasm}` & `vision_wasm_module_internal.{js,wasm}` — Self-hosted same-origin MediaPipe WASM runtime files.
- `scripts/run-qa.ts` — TypeScript CLI entrypoint executing QA-01 through QA-12.
- `scripts/run-qa-runner.mjs` — Portable Node runner bundling `scripts/run-qa.ts` via `rolldown` for `npm test`.
- `scripts/verify-model.mjs` — Verifies model file existence, binary non-HTML header, size, and SHA-256 checksum.
- `src/main.tsx` — React DOM bootstrap.
- `src/vite-env.d.ts` — Vite client asset type declarations.
- `src/index.css` — Tailwind v4 import, font tokens, tabular numerals utility, and precision slider styling.
- `src/App.tsx` — Top-level shell wiring camera lifecycle, Virtual Hand loop, `ActionDispatcher`, `KeyboardAdapter`, `StructuredLogger`, `CoordinateFixtureRecorder`, tab-visibility warning, Escape kill hotkey, and Compact Pill mode.
- `src/gesture_ctrl/core/types.ts` — Immutable contracts (`Landmark`, `AppConfig`, `FramePacket`, `HandObservation`, `FeatureVector`, `GestureEvent`, `EngineSnapshot`, `HAND_CONNECTIONS`).
- `src/gesture_ctrl/core/clock.ts` — Strictly monotonic millisecond clock (`performance.now()`) and rolling FPS tracker.
- `src/gesture_ctrl/config/defaults.ts` — Schema validation, safe clamping/fallback defaults, `localStorage` persistence, and JSON import/export helpers.
- `src/gesture_ctrl/vision/landmarker.ts` — MediaPipe Tasks `HandLandmarker` wrapper with binary verification, `modelAssetBuffer`, `GPU -> CPU` fallback, strict monotonic timestamps, and `close()` disposal.
- `src/gesture_ctrl/vision/visionWorker.ts` — Off-main-thread Web Worker running `HandLandmarker` in `VIDEO` mode with `GPU -> CPU` fallback and bitmap disposal.
- `src/gesture_ctrl/vision/handSelector.ts` — Single-hand ownership lock favoring active-zone containment, locked handedness, and largest palm span.
- `src/gesture_ctrl/processing/normalizer.ts` — Aspect-ratio correction (`x * width / height`) and palm-span scaling (`0 <-> 9`).
- `src/gesture_ctrl/processing/smoother.ts` — Per-axis One Euro Filter bank with duplicate-timestamp protection and mandatory dropout flush.
- `src/gesture_ctrl/processing/featureExtractor.ts` — Scale-invariant pinch ratio, finger curl/extension booleans, steering dead-zone axis, and bounded rolling velocity ring buffer.
- `src/gesture_ctrl/gestures/detectors/staticPoses.ts` — Dual-threshold pinch hysteresis evaluator and static pose classifier.
- `src/gesture_ctrl/gestures/detectors/dynamicWaves.ts` — Rolling 250–350 ms wave detector with 2:1 dominance ratio, retraction lockout, and two-finger upward flick detector.
- `src/gesture_ctrl/gestures/clutchGuard.ts` — Active-zone containment gate, 1-second open-palm toggle, and 15-second idle auto-sleep.
- `src/gesture_ctrl/gestures/stateMachine.ts` — 4-state gesture engine (`idle -> armed -> active -> cooldown`), mutual exclusion, fist mute hold, volume rate limiting, and dropout release.
- `src/gesture_ctrl/pipeline.ts` — Unified 5-stage pipeline orchestrator.
- `src/gesture_ctrl/actions/keyboardAdapter.ts` — Logically held key tracker with guaranteed `releaseAll()`.
- `src/gesture_ctrl/actions/dispatcher.ts` — Decoupled Stage 5 event dispatcher calling target adapters and cleanup hooks.
- `src/gesture_ctrl/targets/webAudioPlayer.ts` — Local Web Audio API ambient chord synth and audio feedback cue generator.
- `src/gesture_ctrl/simulation/syntheticHand.ts` — Anatomically consistent 21-point hand generator used by both Virtual Hand mode and QA tests.
- `src/gesture_ctrl/utils/loggingSetup.ts` — Bounded `StructuredLogger` and anonymized numeric coordinate-only `CoordinateFixtureRecorder`.
- `src/gesture_ctrl/qa/qaSuite.ts` — All 12 deterministic offline coordinate-replay QA tests (QA-01 to QA-12).
- `src/components/HudViewfinder.tsx` — Mirrored Diagnostic HUD canvas, pinch meter, hold progress ring, 3-color clutch badge, FPS counter, and Virtual Hand controls.
- `src/components/TargetsPanel.tsx` — Mode switcher, Music synth panel, 4-slide presenter deck with laser pointer, playable `Air Runner` canvas game, and event log.
- `src/components/CalibrationPanel.tsx` — Preflight environment check and 5-second personal hand calibration wizard.
- `src/components/SettingsAndQaPanel.tsx` — One Euro Filter & guardrail sliders, JSON import/export/reset, and interactive 12-test QA Replay Runner.
- `src/components/CompactPill.tsx` — Non-intrusive floating status pill for daily use.

---

## 4. Scope & Requirements: What Is Needed vs. What Is Not Needed
- **Needed**:
  - Any modern Chromium/Firefox/Safari browser with WebGL/WebAssembly support (Chrome/Edge recommended for best WebGL throughput).
  - Node.js 22+ and `npm` for local development/builds.
  - Standard 480p or 720p USB/built-in webcam at 30 FPS (optional—Virtual Hand mode works without a camera).
  - Self-hosted `@mediapipe/tasks-vision@^1.5.0` WASM + `hand_landmarker.task` float16 model (~7.5 MB).
- **Explicitly Excluded (Zero Bloat)**:
  - No deprecated `mediapipe.solutions` or `mp.solutions.hands`.
  - No PyTorch, TensorFlow, YOLO, custom ML training, or cloud vision APIs.
  - No 4K capture, depth cameras (Kinect/RealSense), or dedicated CUDA GPU requirements.
  - No Kalman filters, LSTM/Transformer sequence models, databases, user accounts, or telemetry servers.
  - No raw webcam video written to disk and no root/Administrator requirement.

---

## 5. Complete Gesture Reference Table
All distances are aspect-ratio corrected (`x * w / h`) and divided by palm span (`Wrist 0` to `Middle_MCP 9`).

| Mode | Gesture | Landmarks | Input Type | Mapped Action | Anti-Jitter / Safety Guardrail |
|---|---|---|---|---|---|
| **Music** | Thumb-index pinch tap | `4 <-> 8` / (`0 -> 9`) | Discrete edge | Play / Pause | Engage `<= 0.28`, Release `>= 0.38`; `140 ms` arming; `600 ms` cooldown; ignored when fingers form a closed fist |
| **Music** | Pinch-and-hold vertical slide | Midpoint `4 & 8` (Y) | Continuous axis | Volume mixer (0–100%) | Locks out waves while pinched; `2.5%` deadband; capped to `18 Hz` |
| **Music** | Right / Left open-palm wave | `0 & 9` horizontal | Dynamic swipe | Next / Previous track | `320 ms` rolling window; `|dx| >= 2.0 * |dy|`; `820 ms` retraction lockout |
| **Music** | Closed fist held steady | `8, 12, 16, 20` curled | Sustained hold (`800 ms`) | Mute / Unmute | Radial hold progress ring; `< 700 ms` resets cleanly to `Idle` |
| **Slides** | Fast right / left swipe | `0 & 9` horizontal | Dynamic swipe | Next / Previous slide | `|dx| >= 2.0 * |dy|`; `800 ms` cooldown + retraction lockout |
| **Slides** | Single index point | `8` extended; `12,16,20` curled | Continuous 2D pointer | Laser pointer | Heavier One Euro smoothing (`minCutoff = 0.5 Hz`) |
| **Slides** | Open palm held steady | `4,8,12,16,20` extended | Sustained hold (`1,000 ms`) | Toggle clutch (Sleep/Active) | 3-color badge (`Gray`/`Amber`/`Green`) + audio cue |
| **Game** | Horizontal palm position | `9` inside active box | Continuous axis | Steer left/right | Normalized `0..1` + `12%` neutral center dead zone |
| **Game** | Quick thumb-index pinch | `4 <-> 8` / (`0 -> 9`) | Low-latency edge | Jump / Fire | `20 ms` arming; guaranteed release on tracking loss |
| **Game** | Two-finger upward flick | `8 & 12` upward velocity | Dynamic burst | Boost | `240 ms` window; vertical burst dominance + `480 ms` cooldown |

---

## 6. Exact Step-by-Step Installation & Setup
```bash
# 1. Install dependencies
npm install

# 2. Verify self-hosted MediaPipe float16 model integrity (size + binary header + SHA-256)
npm run verify:model

# 3. Type-check, run all 12 QA replay tests, and build
npm run lint
npm test
npm run build

# 4. Launch the development server on http://localhost:3000
npm run dev
```

For webcam access outside `localhost`, browsers strictly require **HTTPS**. All `.task` and `.wasm` files are served same-origin from `public/models/` and `public/wasm/` with zero external CDN requests or CORS headers required.

---

## 7. OS-Specific Permissions & Setup Guide
Because this project runs on the **JavaScript Browser Stack**, camera access is mediated by your browser and OS privacy settings:
- **Browser (Chrome / Edge / Firefox / Safari)**: Click **Start Camera**, choose **Allow** when prompted, and verify the page is served over `https://` or `http://localhost`.
- **Windows 11**: Settings → Privacy & security → Camera → enable **Camera access** and **Let desktop apps access your camera** (for your browser). *(Note: Native desktop OS audio mixing via `pycaw` requires the optional Python desktop stack on Python 3.10–3.14; inside the browser sandbox, Music mode drives the local Web Audio API synthesizer.)*
- **macOS 14+ (Apple Silicon / Intel)**: System Settings → Privacy & Security → Camera → enable your browser. *(Desktop global key/AppleScript control via `osascript` additionally requires Accessibility permission.)*
- **Linux (X11 / Wayland)**: Ensure your user is in the `video` group (`sudo usermod -aG video $USER`) and PipeWire/V4L2 camera sharing is permitted. *(Desktop Wayland global injection requires `uinput`/`evdev` rather than X11 tools.)*

---

## 8. First-Run Onboarding, Calibration & Practice Sandbox Guide
1. **Preflight Check (`Calibration` tab)**: Confirm Secure Context, binary model bundle loaded, GPU/CPU inference delegate, and camera permission.
2. **5-Second Personal Calibration**: Click **Start 5s Calibration**. Hold an open palm for 3 seconds, then touch thumb & index for 2 seconds. Personalized `pinchEngage` and `pinchRelease` hysteresis values are computed automatically and persisted to `localStorage`.
3. **3-Color Clutch Status Badge**:
   - **Gray (`Sleeping`)**: All gestures ignored except manual **Wake**, **Esc**, or a 1-second open-palm hold inside the active control zone.
   - **Amber (`Arming`)**: Open-palm wake hold is in progress (radial ring filling).
   - **Green (`Active`)**: Gestures execute live inside the lower-center Active Control Zone; auto-sleeps after 15 seconds with no hand in zone.
4. **Practice Sandbox (`Sandbox` tab)**: Safe built-in Web Audio player, 4-slide laser deck, and `Air Runner` game—works with either a real webcam or the **Virtual Hand** pad.
5. **Emergency Pause & Compact Pill**: Press **Escape** anytime to immediately sleep the clutch and release held keys. Click **Compact Pill** in the top bar to collapse the camera view into a minimal bottom-right status strip.

---

## 9. Configuration & Tuning Guide
All parameters live in `src/gesture_ctrl/config/defaults.ts`, validated on load with safe clamping and persisted in `localStorage` (`air_gesture_controller_config_v1`). Use **Settings & QA** to adjust visually or import/export JSON:
- **Camera & Gates**: `cameraWidth` (640), `cameraHeight` (480), `targetFps` (30), `minDetectionConfidence` (0.65), `minPresenceConfidence` (0.60), `minTrackingConfidence` (0.55).
- **Active Zone**: `xMin` (0.18), `xMax` (0.82), `yMin` (0.30), `yMax` (0.94) — lower-center ergonomic box.
- **One Euro Filter**: baseline `minCutoff` (1.0 Hz), `beta` (0.007), `dCutoff` (1.0 Hz); profile overrides: `slides.laserMinCutoff` (0.5 Hz) and `game.minCutoff` (1.6 Hz).
- **Music Profile**: `pinchEngage` (0.28), `pinchRelease` (0.38), `pinchArmMs` (140), `pinchCooldownMs` (600), `volumeDeadband` (2.5%), `volumeUpdateHz` (18 Hz), `waveWindowMs` (320 ms), `waveDominanceRatio` (2.0), `waveRetractionLockoutMs` (820 ms), `muteHoldMs` (800 ms).
- **Slides Profile**: `swipeWindowMs` (320 ms), `swipeCooldownMs` (800 ms), `clutchHoldMs` (1000 ms).
- **Game Profile**: `steerDeadZone` (0.12), `steerSensitivity` (1.35), `pinchArmMs` (20 ms), `flickWindowMs` (240 ms), `flickCooldownMs` (480 ms).
- Corrupt JSON imports or tampered `localStorage` entries automatically fall back to validated defaults and display a warning banner.

---

## 10. Hybrid WebSocket Bridge Security Model
This build runs 100% locally in the browser with no WebSocket server open by default. If you later attach a local desktop companion bridge, enforce these mandatory constraints:
- Bind strictly to `127.0.0.1` (never `0.0.0.0`).
- Validate exact `Origin` header and require a random per-launch authentication token.
- Permit only an explicit allowlist of named gesture actions (never arbitrary shell/key strings).
- Maintain a 250 ms heartbeat and 300 ms dead-man switch that calls `releaseAllHeldInputs()` immediately if the browser tab disconnects.

---

## 11. Privacy, Safety & Data Guarantee
- **On-device processing only**: Video frames from `getUserMedia` are copied onto an in-memory canvas strictly for `detectForVideo()` and never leave the browser.
- **Zero raw video storage**: No video, images, or screenshots are recorded or persisted.
- **Anonymous numeric recorder**: `CoordinateFixtureRecorder` (`src/gesture_ctrl/utils/loggingSetup.ts`) records strictly capped numeric `{ x, y, z }` landmark coordinates with `videoIncluded: false` for QA tuning.
- **Stuck-key protection**: Abrupt tracking loss (>4 frames), tab backgrounding (`visibilitychange`), clutch sleep, **Escape**, and component unmount all invoke `releaseAllHeldInputs()`.

---

## 12. Automated QA Test Suite & How to Run Verification
Run the deterministic offline coordinate-replay suite (no webcam required):
```bash
npm test
```
Or run interactively inside the app under **Settings & QA → Run All 12 Tests**.

| Test | What It Verifies |
|---|---|
| `QA-01` | Distance invariance at simulated 45 cm, 75 cm, and 110 cm |
| `QA-02` | Aspect-ratio invariance on 4:3 vs. 16:9 frames |
| `QA-03` | Hysteresis boundary hover (3s oscillation triggers ≤1 Play/Pause) |
| `QA-04` | Wave right + immediate retraction fires 1 `next_track`, 0 `prev_track` |
| `QA-05` | 60s relaxed conversational hand motion triggers 0 unintended actions |
| `QA-06` | Pinch-slide volume capped at ≤18 Hz with deadband and 0 stray swipes |
| `QA-07` | 6-frame tracking dropout flushes filters, fires `release_all`, 0 re-entry spikes |
| `QA-08` | Multi-person background hand never steals active-zone focus or triggers actions |
| `QA-09` | Low-light jitter noise burst absorbed with 0 phantom clicks |
| `QA-10` | Out-of-zone reaches (cup/desk rest) trigger 0 actions |
| `QA-11` | Short 250 ms fist ignored; sustained 1,000 ms fist triggers Mute exactly once |
| `QA-12` | Duplicate timestamps guarded, corrupt JSON caught, `resetAll()` releases held inputs |

---

## 13. Complete Troubleshooting & Failure-Mode Matrix
| # | Symptom / Bug Risk | Root Cause & Safeguard Implemented |
|---|---|---|
| 1 | `mediapipe.solutions` crash | Never used; imports `@mediapipe/tasks-vision@^1.5.0` `HandLandmarker` only. |
| 2 | Missing/HTML-fallback `.task` or CORS error | Self-hosted same-origin in `public/models/` & `public/wasm/`, binary MIME middleware in `vite.config.ts`, HTML header check in `landmarker.ts`, verified by `npm run verify:model`. |
| 3 | Windows Unicode/spaces path crash | Weights loaded via raw `Uint8Array` into `modelAssetBuffer`. |
| 4 | OS/runtime mismatch | Pure browser WASM/WebGL runtime removes native Python/pycaw wheel conflicts. |
| 5 | Non-monotonic timestamp crash | `MonotonicClock` + integer `intTs <= lastTimestampMs` clamping in both `landmarker.ts` and `visionWorker.ts`. |
| 6 | Double-mirroring inverting swipes | Frame mirrored once onto `mirrorCanvasRef` before inference and HUD drawing. |
| 7 | Swapped color channels (`BGR` vs `RGB`) | Canvas 2D RGBA image data passed cleanly to MediaPipe Web API. |
| 8 | 16:9 aspect distortion | `normalizer.ts` multiplies `x * (width / height)` before all distances. |
| 9 | Raw pixel thresholds failing at distance | All ratios divided by palm span (`Wrist 0 <-> Middle_MCP 9`). |
| 10 | Pinch chattering | Dual hysteresis (`0.28 / 0.38`), `140 ms` arming, `600 ms` cooldown. |
| 11 | Retraction double-fire after wave | `820 ms` opposite-direction lockout + `2.0x` horizontal dominance ratio. |
| 12 | Post-dropout phantom swipe spike | Mandatory flush of One Euro filters and velocity buffer after >4 missed frames. |
| 13 | Stuck held key on loss/unmount | `KeyboardAdapter.releaseAll()` triggered on dropout, sleep, tab hide, Esc, and unmount. |
| 14 | Silent OS input limitation | Explicit browser target adapters (Web Audio synth, in-page deck, `Air Runner`) + OS guide in Section 7. |
| 15 | CPU/memory bloat | 640×480 default, `numHands: 1`, bounded velocity/log buffers, `close()` & bitmap disposal. |
| 16 | Corrupt config startup crash | `validateConfig()` clamps all numeric fields and falls back safely with warning banner. |
| 17 | Camera unplug/denied crash | Try/catch stream teardown + graceful fallback to Virtual Hand simulator. |
| 18 | GPU delegate crash / background tab throttling | Automatic `GPU -> CPU` fallback + `visibilitychange` warning banner & input release. |

---

## 14. Packaging, Distribution & Performance Benchmarks
Build static production assets into `dist/` (includes self-hosted `dist/models/` and `dist/wasm/`):
```bash
npm run build
npm run preview
```
Deploy `dist/` to any HTTPS static host ensuring `.wasm` serves as `application/wasm` and `.task` serves as `application/octet-stream` (not SPA `index.html`).

### Reproducible Benchmark Template
*(Fill in locally on your target machine with your physical webcam — synthetic CI sandboxes do not include hardware cameras.)*

| Metric | Target | Measured (Fill In Locally) |
|---|---|---|
| Live Inference FPS (640×480, GPU) | 28–30 FPS | `___ FPS` |
| Live Inference FPS (640×480, CPU fallback) | 18–25 FPS | `___ FPS` |
| End-to-End Gesture Latency (pinch -> UI) | `< 60 ms` | `___ ms` |
| Browser Tab CPU Utilization | `< 25%` | `___ %` |
| 5-Minute Desk False-Positive Count | `0` | `___ triggers` |
