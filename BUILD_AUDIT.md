# AirGesture Controller — Build & QA Audit Anchor

Status key: `[ ]` Pending | `[x]` Written, wired, and verified

## 1. Platform & Assets
- [x] `metadata.json` (`AirGesture`)
- [x] `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`
- [x] `app/build.gradle.kts` (`noCompress += "task"`, MediaPipe `tasks-vision:1.4.0`, CameraX `1.5.2`, Compose BOM `2026.05.00`, DataStore `1.2.0`, OkHttp `4.12.0`, `minSdk = 28`)
- [x] `app/src/main/assets/hand_landmarker.task` (float16, 7.5 MB, local & uncompressed)
- [x] Custom adaptive launcher icon + mipmap PNGs (`mdpi`..`xxxhdpi`, square & circular)
- [x] Bundled Google Fonts (`space_grotesk.ttf`, `inter.ttf`, `jetbrains_mono.ttf`)
- [x] `app/src/main/AndroidManifest.xml` (CAMERA, VIBRATE, optional INTERNET, PiP)

## 2. Core Kotlin Architecture (`app/src/main/java/com/airgesture/controller/`)
- [x] `core/Models.kt` — Immutable FrameMeta, HandObservation, FeatureVector, GestureEvent, AppMode, EngineState, CalibrationConfig
- [x] `core/MonotonicClock.kt` — Strictly monotonic ms clock + FPS & inference latency tracker
- [x] `core/ConfigRepository.kt` — Jetpack DataStore persistence for calibration, thresholds, smoothing, clutch, active zone, remote bridge
- [x] `camera/FrameConverter.kt` — Reusable bitmap rotation & front-camera mirroring buffer (no per-frame OOM)
- [x] `camera/CameraPipeline.kt` — CameraX Preview + ImageAnalysis (`KEEP_ONLY_LATEST`, `RGBA_8888`, safe `imageProxy.close()`)
- [x] `vision/HandOwnerSelector.kt` — Single-hand ownership lock (active-zone priority + largest palm span)
- [x] `vision/HandLandmarkerEngine.kt` — MediaPipe `LIVE_STREAM` wrapper, GPU->CPU delegate fallback, listeners, `close()`
- [x] `processing/LandmarkNormalizer.kt` — Aspect-ratio X correction + Wrist(0)-Middle_MCP(9) palm scaling
- [x] `processing/OneEuroFilter.kt` — Pure Kotlin One Euro Filter bank with mandatory >4-frame dropout reset
- [x] `processing/FeatureExtractor.kt` — Pinch ratio, finger curl/extension, palm velocities, active-zone containment
- [x] `gestures/StaticPoseDetector.kt` — Pinch, fist, open palm, index point classifiers
- [x] `gestures/DynamicWaveDetector.kt` — Rolling 250-350 ms wave & upward-flick detectors + opposite-direction retraction lockout
- [x] `gestures/ClutchGuard.kt` — Active-zone gate + open-palm clutch (1000 ms) + 15 s idle auto-sleep
- [x] `gestures/GestureStateMachine.kt` — `IDLE -> ARMED -> ACTIVE -> COOLDOWN` + hysteresis + mutual exclusion + 15-20 Hz volume rate cap
- [x] `actions/AndroidMediaController.kt` — `AudioManager` media keys (Play/Pause/Next/Prev) + `STREAM_MUSIC` volume/mute
- [x] `actions/SlideDeckController.kt` — Built-in Compose slide presenter + laser pointer coordinates
- [x] `actions/AirGameController.kt` — Built-in 60 FPS Compose canvas mini-game (steer, jump/fire, boost)
- [x] `actions/RemoteBridgeClient.kt` — Optional token-authenticated WebSocket client with 250 ms heartbeat
- [x] `actions/ActionDispatcher.kt` — Mode routing + `releaseAllHeldInputs()`

## 3. UI & Dark HUD Specification
- [x] `ui/theme/Theme.kt` — Obsidian-slate `#0B1018`, `#121926`, `#223047`, cyan `#22D3EE`, emerald `#10B981`, amber `#F59E0B`, slate `#64748B`
- [x] `ui/MainViewModel.kt` — `StateFlow` orchestrator for camera, engine, mode, calibration, sandbox, remote bridge, kill switch
- [x] `ui/components/TopControlBar.kt` — Brand title, Music/Slides/Game tabs (wide) / compact mobile header, pulsing 3-color status pill, FPS/ms, 100% Local, Calibrate/Sandbox/Mini Mode/Help
- [x] `ui/components/CameraHudOverlay.kt` — Toggleable glowing cyan 21-point skeleton, ACTIVE ZONE dashed box with corner reticles, radial hold ring, FIT_CENTER-aligned laser dot
- [x] `ui/components/PinchMeterGauge.kt` — Vertical 0.0-1.0 live gauge with Release (0.38) & Engage (0.28) dynamic tick marks
- [x] `ui/components/StateMachineCard.kt` — 4-node progression `IDLE -> ARMED -> ACTIVE -> COOLDOWN` + live volume/slide/game telemetry
- [x] `ui/components/GestureListCard.kt` — Active mode icon + label rows with trigger flash highlight
- [x] `ui/components/ClutchSafetyCard.kt` — Active Zone Gate, Open-Palm Clutch, Skeleton & Haptics toggles, expandable Gesture Tuning sliders, Remote Bridge, Camera Flip, Pause/Kill Switch
- [x] `ui/CalibrationDialog.kt` — Guided 5-second resting/open/pinch/wave wizard saved to DataStore
- [x] `ui/OnboardingDialog.kt` — Mobile Phone Setup & Preflight checklist (Camera Permission, Live Lighting Check, Local Model Ready)
- [x] `ui/PracticeSandboxScreen.kt` — Built-in safe mock music player, 3-slide deck with laser dot, playable Air Game canvas
- [x] `ui/MainScreen.kt` — Responsive portrait (bottom NavigationBar, lighting warning pill, floating camera controls, quick media transport) & landscape/tablet HUD + Mini Mode PiP layout
- [x] `MainActivity.kt` — Edge-to-edge host, runtime CAMERA permission flow, ambient luma wiring, PiP controller, lifecycle teardown

## 4. Complete Gesture Specification (10/10)
- [x] Music: Thumb-index pinch tap -> Play/Pause (0.28/0.38 hysteresis, 140 ms arming, 600 ms cooldown)
- [x] Music: Pinch-and-hold vertical slide -> Volume (2.5% deadband, swipe locked, 18 Hz cap)
- [x] Music: Right/Left open-palm wave -> Next/Prev track (300 ms window, >=2.0x H/V ratio, 820 ms retraction lockout)
- [x] Music: Closed fist hold (800 ms) -> Mute/Unmute (radial ring, <700 ms resets cleanly)
- [x] Slides: Fast right/left swipe -> Next/Prev slide (>=2.0x H/V, 800 ms cooldown + retraction lockout)
- [x] Slides: Single index point -> Laser pointer (One Euro minCutoff 0.5 Hz)
- [x] Slides: Open palm hold (1000 ms) -> Toggle clutch Sleep/Active
- [x] Game: Horizontal palm position -> Steer/move (0.0-1.0 across active box + neutral center dead zone)
- [x] Game: Quick thumb-index pinch -> Jump/Fire (20 ms debounce, guaranteed release on tracking loss)
- [x] Game: Two-finger upward flick -> Boost/Secondary burst

## 5. Automated QA Tests (`app/src/test/java/com/airgesture/controller/`) — ALL PASSED
- [x] QA-01: Aspect-ratio X correction & Wrist(0)-Middle_MCP(9) palm normalization invariance
- [x] QA-02: Pinch hysteresis prevents chatter between engage (0.28) and release (0.38)
- [x] QA-03: Arming window (120-180 ms) filters transient micro-pinches
- [x] QA-04: Cooldown (600 ms) blocks rapid double-trigger on pinch taps
- [x] QA-05: Pinch-hold vertical volume slide applies 2.5% deadband and caps updates at <=20 Hz
- [x] QA-06: Mutual exclusion locks out horizontal swipes while pinched
- [x] QA-07: Right/left wave requires H >= 2.0x V travel and triggers opposite-direction retraction lockout
- [x] QA-08: Fist hold <700 ms resets cleanly; >=800 ms fires Mute toggle once
- [x] QA-09: Open palm hold 1000 ms toggles Sleep/Active clutch; 15 s idle triggers auto-sleep
- [x] QA-10: Two-finger upward flick triggers boost burst above drift floor and respects cooldown
- [x] QA-11: One Euro Filter resets state cleanly after >4 dropped frames (zero ghost jumps)
- [x] QA-12: Tracking loss during Game pinch immediately calls releaseAllHeldInputs()

## 6. 22-Bug Self-Healing Checklist
- [x] B01: Non-monotonic timestamps -> `MonotonicClock` enforces strictly increasing ms
- [x] B02: CameraX frame leak / freeze -> `imageProxy.close()` inside `finally`
- [x] B03: Uncompressed `.task` asset missing -> `noCompress += "task"` + bundled asset + Gradle task
- [x] B04: Legacy MediaPipe Solutions API -> Exclusively `tasks-vision:1.4.0`
- [x] B05: GPU delegate crash on older devices -> Automatic GPU -> CPU fallback
- [x] B06: Per-frame Bitmap OOM -> Reusable bitmap pool in `FrameConverter`
- [x] B07: Front-camera unmirrored skeleton -> Consistent X mirroring between preview & landmarks
- [x] B08: Orientation rotation mismatch -> `rotationDegrees` applied in `FrameConverter`
- [x] B09: Two-hand oscillation -> `HandOwnerSelector` locks to active-zone / largest palm span
- [x] B10: Aspect-ratio pinch distortion -> `LandmarkNormalizer` scales X by width/height
- [x] B11: Pinch jitter / chatter -> Dual-threshold hysteresis (0.28 / 0.38)
- [x] B12: False track skip on hand return -> 820 ms opposite-direction retraction lockout
- [x] B13: Diagonal wave false trigger -> Horizontal travel >= 2.0x vertical travel
- [x] B14: Stuck Game jump/fire on hand drop -> Guaranteed `releaseAllHeldInputs()` on tracking loss
- [x] B15: Ghost velocity jump after dropout -> One Euro & velocity history reset after >4 missed frames
- [x] B16: Accidental triggers when resting -> Active Zone Gate + Open-Palm Clutch + 15 s auto-sleep
- [x] B17: AudioManager spam -> 18 Hz update rate cap + 2.5% deadband
- [x] B18: Volume slide firing swipe -> Mutual exclusion while pinched
- [x] B19: Fist hold firing immediately -> Requires sustained 800 ms hold with ring feedback
- [x] B20: Dead camera / permission denied crash -> Graceful UI permission prompt & Settings link
- [x] B21: Activity leak on background/rotate -> Proper `close()` & camera unbind on lifecycle teardown
- [x] B22: Placeholder/TODO/empty catch gaps -> Static scan verified zero gaps

## 7. Documentation (14 README Sections)
- [x] 1. Overview & Architecture
- [x] 2. Privacy & 100% On-Device Guarantee
- [x] 3. Key Features & Modes
- [x] 4. Gesture-to-Action Reference
- [x] 5. Exact Normalization & Filtering Math
- [x] 6. HUD Layout & Visual Language
- [x] 7. Calibration Wizard Guide
- [x] 8. Practice Sandbox Guide
- [x] 9. Remote Companion Bridge Protocol (Optional)
- [x] 10. Requirements & Dependencies
- [x] 11. Build & Run Instructions
- [x] 12. Automated QA Tests (QA-01 to QA-12)
- [x] 13. Manual Hardware Verification Checklist
- [x] 14. Troubleshooting & Known Limitations
