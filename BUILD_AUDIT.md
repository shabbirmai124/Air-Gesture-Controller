# Build Audit Checklist — Air Gesture (Android Kotlin / Jetpack Compose)

This audit records every implemented component, safety guard, HUD feature, automated test, and documentation artifact verified on the repository.

## 1. Core Pipeline & Computer Vision
- [x] `app/src/main/java/com/example/cv/HandTrackerEngine.kt` — MediaPipe `HandLandmarker` `0.10.32` (`LIVE_STREAM`), bundled `hand_landmarker.task`, monotonic timestamps, `ConcurrentHashMap` per-frame latency, CPU→GPU fallback, backpressure cap (`MAX_IN_FLIGHT_FRAMES = 1`), lock-safe disposal.
- [x] `app/src/main/java/com/example/cv/CoordinateMapper.kt` — Exact `FILL_CENTER` projection for `4:3` buffers across `9:16` portrait and `16:9` landscape screens, front/rear mirroring sync.
- [x] `app/src/main/java/com/example/engine/OneEuroFilter.kt` — 63-channel adaptive One-Euro filter (21 landmarks × 3 axes).
- [x] `app/src/main/java/com/example/engine/HandGeometry.kt` — Aspect-ratio-corrected (`x * width / height`) isotropic geometry, palm-normalized pinch ratio, `z`-dampened 3D joint angles, wrist roll, estimated distance (`cm`).
- [x] `app/src/main/java/com/example/engine/GestureClassifier.kt` — 14-gesture recognizer (10 static poses + 4 directional swipes), Fist-vs-Pinch protection, dual-threshold pinch hysteresis, lower-center **Spatial Active Zone** gate, 4-state machine (`IDLE → ARMED → ACTIVE → COOLDOWN`), **850 ms opposite-direction retraction lockout**, 2-frame dropout grace / 3-frame `dropoutReset` flush.
- [x] `app/src/main/java/com/example/engine/GestureModels.kt` — Serializable configs, `EngineState`, active zone bounds, `autoSleepEnabled`, 14 gestures, 19 system actions.

## 2. Control, Safety & Persistence
- [x] `app/src/main/java/com/example/control/SystemActionExecutor.kt` — 19 real actions (media, volume ±1 guaranteed step, mute, window brightness, cursor click, scroll, lock, music app, safe `ACTION_DIAL`, camera, voice assistant, CameraX-aware flashlight, home).
- [x] `app/src/main/java/com/example/ui/GestureViewModel.kt` — Main-thread serialized CV callbacks (`Dispatchers.Main.immediate`), frame aspect-ratio pass-through, **2.5% deadband + 18 Hz (`>= 55 ms`) rate limit** on pinch-drag volume/brightness, **15 s idle auto-sleep**, and `emergencyPause()`.
- [x] `app/src/main/java/com/example/data/GesturePreferencesRepository.kt` — DataStore JSON persistence, `0.20f..0.92f` confidence clamping, **16 KB JSON import cap**, dialer input sanitization.
- [x] `app/src/main/AndroidManifest.xml` — `INTERNET` and `ACCESS_NETWORK_STATE` stripped via `tools:node="remove"`, `allowBackup="false"`, `usesCleartextTraffic="false"`, `supportsPictureInPicture="true"`.
- [x] `app/src/main/res/xml/backup_rules.xml` & `data_extraction_rules.xml` — Full backup exclusion.
- [x] Dynamic `FLAG_SECURE` toggle in `MainActivity.kt` & `TuneScreen.kt`.

## 3. UI & Optical Studio HUD
- [x] `app/src/main/java/com/example/ui/components/HandSkeletonCanvas.kt` — 21-point monochrome skeleton, ROI L-brackets, pinch caliper, dashed **ACTIVE ZONE** overlay, and **radial hold progress ring** centered on `Middle_MCP (9)`.
- [x] `app/src/main/java/com/example/ui/components/HudWidgets.kt` — Docked vertical **Pinch Meter Gauge** (`0.0–1.0` with Release/Engage deadband) and 4-node **State Machine Stepper** (`IDLE | ARMED | ACTIVE | COOLDOWN / LOCK`).
- [x] `app/src/main/java/com/example/ui/screens/TrackScreen.kt` — Live camera + SIM bench, `ACTIVE ZONE` quick toggle, **Picture-in-Picture (Mini Mode)** button, `emergencyPause()` disarm, torch toggle, lens switch, telemetry bar, pinch gauge, state stepper.
- [x] `app/src/main/java/com/example/ui/screens/LabScreen.kt` — Interactive simulation bench, raw-vs-smoothed ghost overlay, hysteresis meter, 5-finger joint angles, One-Euro oscilloscope.
- [x] `app/src/main/java/com/example/ui/screens/MapScreen.kt` — 14-gesture action mapping studio with one-tap Test Fire, JSON export/import, reset.
- [x] `app/src/main/java/com/example/ui/screens/TuneScreen.kt` — One-Euro sliders, hysteresis/timing sliders, MediaPipe confidence, Active Zone & 15s Auto-Sleep toggles, 3-step Auto-Calibration wizard, Security & Privacy panel, Event Log.

## 4. Automated Verification (`QA-01`–`QA-12`)
- [x] `QA-01` — All 10 static poses + scale (`0.65×–1.35×`) + wrist tilt (`±20°`) + exact joint-angle math (`GestureEngineTest.kt`).
- [x] `QA-02` — Aspect-ratio invariance across `4:3`, `16:9`, and `9:16` (`GestureEngineTest.kt`).
- [x] `QA-03` — Pinch hysteresis deadband & Fist-vs-Pinch protection (`GestureEngineTest.kt`).
- [x] `QA-04` — 4-direction swipes, zigzag rejection & **850 ms opposite-direction retraction lockout** (`GestureEngineTest.kt`).
- [x] `QA-05` — Conversational pose alternation noise produces zero unintended commits (`GestureEngineTest.kt`).
- [x] `QA-06` — Continuous drag **2.5% deadband & 18 Hz (`55 ms`) rate-limit** constants + `15 s` idle auto-sleep (`GestureEngineTest.kt`).
- [x] `QA-07` — 2-frame grace vs 6-frame dropout flush, `dropoutReset == true`, `IDLE` state, zero re-entry swipe (`GestureEngineTest.kt`).
- [x] `QA-08` — Monotonic timestamps & `4:3`-on-`9:16` / `16:9` coordinate mapping (`GestureEngineTest.kt`).
- [x] `QA-09` — Low-light jitter burst (`0.025`) with intermittent drops produces zero phantom swipes (`GestureEngineTest.kt`).
- [x] `QA-10` — Out-of-zone upper reach suppressed by Spatial Active Zone gate (`GestureEngineTest.kt`).
- [x] `QA-11` — Short 2-frame fist blip resets cleanly; sustained fist commits once (`GestureEngineTest.kt`).
- [x] `QA-12` — 4-state machine progression (`IDLE → ARMED → COOLDOWN`) (`GestureEngineTest.kt`).
- [x] Security, manifest offline audit, metadata sync, JSON import bounds, dialer sanitization, and action execution (`AppConfigRobolectricTest.kt` — 9 tests).

## 5. Zero-Gap Scan & Documentation
- [x] Grep scan on `app/src/main/` for `TODO`, `FIXME`, `TBD`, `NotImplementedError`, `mp.solutions`, `mediapipe.solutions`: **0 matches**.
- [x] `README.md` with 10 embedded studio visuals (`docs/images/01_hero_banner.jpg`–`10_gesture_library_chart.jpg`).
- [x] **Hardware validation note:** Cloud build environment has no physical camera or Android Emulator; camera, PiP, torch, haptics, and `AudioManager` volume keys should be manually verified on a physical Android 8.0+ device.
