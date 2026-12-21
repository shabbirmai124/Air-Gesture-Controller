<div align="center">

<img src="docs/images/01_hero_banner.jpg" alt="Air Gesture — Offline On-Device Computer Vision Controller Hero Banner" width="100%" />

# Air Gesture

**Offline-first, on-device 21-point hand tracking and air gesture controller for Android.**  
Built with **Kotlin**, **Jetpack Compose (Material 3)**, **CameraX**, and **MediaPipe HandLandmarker**.

![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026–36)-141417?style=flat-square&labelColor=0D0D0F)
![Language](https://img.shields.io/badge/Kotlin-2.2.10-141417?style=flat-square&labelColor=0D0D0F)
![UI](https://img.shields.io/badge/UI-Jetpack%20Compose%20M3-141417?style=flat-square&labelColor=0D0D0F)
![CV](https://img.shields.io/badge/MediaPipe-0.10.32%20(Local)-141417?style=flat-square&labelColor=0D0D0F)
![Network](https://img.shields.io/badge/Network-100%25%20Offline-2FA86E?style=flat-square&labelColor=0D0D0F)
![Tests](https://img.shields.io/badge/Tests-33%20%2F%2033%20Passing-2FA86E?style=flat-square&labelColor=0D0D0F)

</div>

> **Note on Visuals:** The 10 images below are illustrated studio UI previews and technical diagrams matching the application's actual matte carbon (`#0D0D0F`), ivory (`#F3F3F1`), and Signal Vermilion (`#F04E23`) design system.

---

## Table of Contents

1. [Overview](#1-overview)
2. [Visual Walkthrough (All 10 App Screens & Diagrams)](#2-visual-walkthrough)
3. [Engineering Architecture & Signal Pipeline](#3-engineering-architecture--signal-pipeline)
4. [14-Gesture Recognition Matrix](#4-14-gesture-recognition-matrix)
5. [19 System & Hands-Free Phone Actions](#5-19-system--hands-free-phone-actions)
6. [Camera Pipeline Fixes & Alignment Design](#6-camera-pipeline-fixes--alignment-design)
7. [Security, Privacy & Play Policy Hardening](#7-security-privacy--play-policy-hardening)
8. [Project Structure](#8-project-structure)
9. [Build, Install & Automated Testing](#9-build-install--automated-testing)
10. [Real-World Usage & Troubleshooting](#10-real-world-usage--troubleshooting)

---

## 1. Overview

**Air Gesture** turns your Android device's front or rear camera into a responsive, completely private touchless controller. Every camera frame is analyzed **strictly in memory on your device** using a locally bundled 7.5 MB `hand_landmarker.task` model — no cloud servers, no accounts, no analytics, and zero network permissions.

### Highlights
- **Pixel-Aligned Live Camera Tracking** — CameraX `Preview` and `ImageAnalysis` share a matched `4:3` `AspectRatioStrategy` and synced `MirrorMode` so the 21-point skeleton stays locked to your hand across portrait and landscape viewports.
- **Physics-Grade Signal Filtering** — A 63-channel **One-Euro adaptive low-pass filter** removes webcam jitter while keeping fast hand sweeps crisp and low-latency.
- **Fist-vs-Pinch Safety & 4-State Machine** — Aspect-ratio-corrected, scale- and rotation-invariant geometry checks prevent false triggers, backed by a lower-center **Spatial Active Zone** gate, explicit `IDLE → ARMED → ACTIVE → COOLDOWN` progression, an **850 ms opposite-direction retraction lockout**, dual-threshold pinch hysteresis, 2-frame dropout grace / 3-frame filter reset, and a **15 s idle auto-sleep** timer.
- **Studio Instrumentation & Mini Mode** — Includes a docked vertical **Pinch Meter Gauge**, radial hold progress ring around `Middle_MCP (9)`, 4-node state stepper, **2.5% deadband / 18 Hz rate-limited** pinch-drag control, emergency pause disarm, and Android **Picture-in-Picture (Mini Mode)**.
- **19 Real Phone Commands** — Control music playback, volume, mute, brightness, air cursor, scroll, lock state, launch Music / Camera / Voice Assistant, toggle the rear flashlight, go Home, or pre-fill the Phone Dialer safely (`ACTION_DIAL`, never auto-calls).
- **Zero-Network Android Hardening** — Transitive `INTERNET` and `ACCESS_NETWORK_STATE` permissions are explicitly stripped at manifest merge time (`tools:node="remove"`), backups are disabled, cleartext traffic is blocked, and an optional `FLAG_SECURE` switch blocks screenshots and screen recordings.

---

## 2. Visual Walkthrough

### Image 1 — Hero Banner & Design System Identity
<img src="docs/images/01_hero_banner.jpg" alt="Air Gesture Hero Banner" width="100%" />

Introduces **Air Gesture's** industrial optical-instrument aesthetic: solid matte carbon/graphite surfaces (`#0D0D0F`, `#141417`), crisp ivory geometry (`#F3F3F1`), `1dp` hairline borders (`#2B2B32`), tabular monospace readouts, and a single intentional accent — **Signal Vermilion (`#F04E23`)** reserved strictly for active latches, pinch calipers, and armed states.

---

### Images 2 & 3 — Live Camera Monitor & Pinch Volume Drag (`Track`)

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/images/02_track_live_camera.jpg" alt="Track Screen Live Camera View" width="90%" /><br/>
      <sub><b>Image 2 — Track (Live On-Device CV)</b></sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/images/03_track_pinch_drag.jpg" alt="Track Screen Active Pinch Volume Drag" width="90%" /><br/>
      <sub><b>Image 3 — Track (Active Pinch Volume Drag)</b></sub>
    </td>
  </tr>
</table>

- **Image 2 — Track Screen (Live CV Monitor):** The top status bar reports live engine health (`CV · CPU` in sage, `INIT` or `ERROR` when starting/faulted, or `SIM` in bench mode), an **ARMED / STANDBY** safety tally switch, a one-tap **SIM** toggle, rear **Torch** button (when available), and **Camera Lens Switch**. Inside the viewfinder, the 21-point hand skeleton renders with corner ROI L-brackets and a dashed pinch caliper. Directly below sits a hairline-divided telemetry row showing real **FPS**, per-frame **Latency (ms)**, **Handedness**, **Confidence (%)**, and **Estimated Distance (cm)**, followed by the `MEDIA | VOLUME | BRIGHT | CURSOR` control deck.
- **Image 3 — Active Pinch Drag (Continuous Control):** When the thumb tip (landmark `4`) and index tip (landmark `8`) close below the **Pinch Engage** threshold (default `0.30`), the caliper locks solid **Signal Vermilion** and displays the live palm-normalized ratio (`0.18`). Moving the pinched hand vertically smoothly modulates **Volume** or **Brightness** in real time without emitting spurious Air Click events. A top toast confirms the active mode while the debounce progress bar glows sage.

---

### Images 4 & 5 — Interactive Simulation Lab & Signal Oscilloscope (`Lab`)

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/images/04_lab_simulation_bench.jpg" alt="Simulation Lab Calibration Grid" width="90%" /><br/>
      <sub><b>Image 4 — Lab (Simulation Bench & Ghost Overlay)</b></sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/images/05_lab_oscilloscope_telemetry.jpg" alt="Pinch Hysteresis, Joint Angles and One-Euro Oscilloscope" width="90%" /><br/>
      <sub><b>Image 5 — Lab (Hysteresis, Angles & Oscilloscope)</b></sub>
    </td>
  </tr>
</table>

- **Image 4 — Interactive Simulation Bench:** Runs the exact same `HandGeometry` → `OneEuroFilter` → `GestureClassifier` pipeline used by the live camera — no mock shortcuts. You can drag the 21-point skeleton across the optical grid to simulate motion and swipes, toggle the **amber raw-vs-smoothed ghost overlay** to visualize jitter attenuation, switch instantaneously across all 10 static poses (`PALM`, `PINCH`, `OK`, `FIST`, `POINT`, `PEACE`, `THREE`, `THM+`, `THM-`, `ROCK`), or fire directional swipe tests (`LEFT`, `RIGHT`, `UP`, `DOWN`).
- **Image 5 — Real-Time Physics Telemetry:** Breaks down the classifier's live decision math into three instrumentation panels:
  1. **Pinch Hysteresis Bar** — Displays the live normalized thumb–index gap between the **Engage (`0.30`)** and **Release (`0.44`)** thresholds; the shaded deadband eliminates rapid latch chatter.
  2. **5-Finger Joint Telemetry** — Reports interior joint angles (`THM`, `IDX`, `MID`, `RNG`, `PNK`) in degrees with live `EXT` (extended), `HLF` (half), or `CRL` (curled) states.
  3. **One-Euro Filter Oscilloscope** — Plots raw fingertip speed jitter (amber) directly behind the smoothed filtered curve (ivory) across a rolling 48-sample window.

---

### Images 6 & 7 — Action Map Studio & Calibration Controls (`Map` & `Tune`)

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/images/06_action_map_studio.jpg" alt="Action Map Studio Screen" width="90%" /><br/>
      <sub><b>Image 6 — Map (14-Gesture Action Studio)</b></sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/images/07_tune_calibration_controls.jpg" alt="Tune Calibration Controls Screen" width="90%" /><br/>
      <sub><b>Image 7 — Tune (Filter, Confidence & Mirroring)</b></sub>
    </td>
  </tr>
</table>

- **Image 6 — Action Map Studio (`Map`):** A unified `1dp` hairline table pairing each of the 14 recognized gestures (with a rendered mini skeleton thumbnail) to any of the 19 real Android actions via an action picker sheet. Each row includes a one-tap **Test Fire** play button so you can verify haptics and actions immediately. Top toolbar icons handle **JSON Profile Export**, **Profile Import** (with strict bounds checking), and **Reset to Defaults**.
- **Image 7 — Calibration & Camera Tuning (`Tune`):** Provides full live control over the **One-Euro Filter** (`Min Cutoff Frequency`, `Speed Slope / Beta`), **Hysteresis & Timing** (`Pinch Engage`, `Pinch Release`, `Debounce Window`, `Action Cooldown`, `Swipe Velocity`), **MediaPipe Confidence** (`20%–90%` for reliable dim-light detection), overlay toggles, **Front Camera Default**, and **Mirror Front Preview & Skeleton**. The **Auto-Calibration Wizard** (`Calibrate` button) samples your open hand, closed pinch, and resting noise floor over 3 quick steps and applies optimal personalized thresholds automatically.

---

### Image 8 — On-Device Security, Privacy & Diagnostic Log (`Tune`)
<img src="docs/images/08_security_privacy_panel.jpg" alt="Security and Privacy Hardening Panel" width="52%" />

Displays verified on-device security guarantees directly inside **Tune → Security & Privacy**:
- Confirms `INTERNET` and `ACCESS_NETWORK_STATE` are stripped, cloud/ADB backup is disabled, cleartext HTTP is blocked, and phone dialing uses safe `ACTION_DIAL` only.
- Provides a live **Block Screenshots (`FLAG_SECURE`)** toggle that dynamically adds or clears `WindowManager.LayoutParams.FLAG_SECURE` on `MainActivity` to shield the live camera feed from screenshots and screen recorders.
- Includes a **Quick-Dial Number** input strictly sanitized to dialer-safe characters (`0-9`, `+`, `*`, `#`, max 20 characters) for the `Open Phone Dialer` gesture.
- Beneath sits the timestamped, thread-safe **Event Log** (`LocalTime` + `DateTimeFormatter`) with **Copy** and **Clear** controls.

---

### Image 9 — End-to-End Engineering Architecture Diagram
<img src="docs/images/09_architecture_pipeline.jpg" alt="Air Gesture Architecture and Signal Pipeline" width="100%" />

Shows the strict unidirectional pipeline from raw camera pixels to hardware execution:

1. **CameraX `4:3` (`Preview` + `ImageAnalysis`)** — Both use cases share `AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY`, `targetRotation`, and synced `MirrorMode` (`MIRROR_MODE_ON_FRONT_ONLY` / `MIRROR_MODE_OFF`) with `STRATEGY_KEEP_ONLY_LATEST` and `OUTPUT_IMAGE_FORMAT_RGBA_8888`.
2. **`HandTrackerEngine` (MediaPipe `LIVE_STREAM`)** — Initializes off the UI thread with CPU-first / GPU-fallback delegates, enforces **strictly monotonic timestamps** (`nextMonotonicTimestamp`), tracks per-frame metadata and exact latency in a `ConcurrentHashMap`, gates in-flight frames to prevent bitmap buildup, and guards `initialize` / `detectAsync` / `close` with a dedicated lock.
3. **`OneEuroFilter` (63 channels)** — Adaptively filters `(x, y, z)` for all 21 landmarks, suppressing high-frequency jitter at low velocity while raising cutoff frequency during rapid sweeps.
4. **`HandGeometry`** — Computes palm-normalized pinch ratios (`thumbTip–indexTip / palmScale`), 3D interior joint angles (`MCP–PIP–DIP`, `z` dampened by `0.45f`), thumb abduction, wrist roll, and distance estimates (`cm`) invariant to hand distance and wrist tilt.
5. **`GestureClassifier`** — Runs Fist-vs-Pinch protection, dual-threshold pinch hysteresis, 2-frame tracking dropout grace, linearity-checked palm swipe detection (`>= 5` samples, `>= 110ms`, `linearity >= 0.78`, `netDisp >= 0.50 * palmWidth`), majority-vote debouncing, and cooldown gating. All camera callbacks marshal onto `Dispatchers.Main.immediate` inside `GestureViewModel` so UI state, calibration accumulators, and event logging stay 100% race-free.
6. **`SystemActionExecutor`** — Enforces the **Armed / Standby** safety gate (while always allowing `TOGGLE_ARM` so you can re-arm hands-free) and executes `AudioManager`, `MediaKey`, window brightness, `VibrationEffect`, CameraX-aware torch control, and scoped implicit Android Intents.

---

### Image 10 — 14-Gesture Recognition Matrix
<img src="docs/images/10_gesture_library_chart.jpg" alt="14-Gesture Recognition Reference Matrix" width="100%" />

Reference chart covering every supported static pose and directional motion swipe, with active fingertip landmarks highlighted in Signal Vermilion.

---

## 3. Engineering Architecture & Signal Pipeline

| Stage | File | Key Engineering Guarantee |
| :--- | :--- | :--- |
| Coordinate Mapping | `cv/CoordinateMapper.kt` | Exact `FILL_CENTER` projection matching `4:3` buffers inside `9:16` portrait and `16:9` landscape screens |
| Camera & MediaPipe | `cv/HandTrackerEngine.kt` | Monotonic timestamps, per-frame `ConcurrentHashMap` latency, lock-safe disposal, backpressure cap (`1` in-flight), bitmap recycling safety |
| Adaptive Smoothing | `engine/OneEuroFilter.kt` | Independent 1D filters across 63 channels with live-tunable `minCutoff` and `beta` |
| Geometry Math | `engine/HandGeometry.kt` | Aspect-ratio correction (`x * w / h`), scale invariance (`wrist → middleMcp`), `z` depth dampening (`0.45f`), real-world relaxed angle thresholds (`>= 136°` extended, `<= 118°` curled) |
| State Machine | `engine/GestureClassifier.kt` | Spatial Active Zone gate, `IDLE → ARMED → ACTIVE → COOLDOWN`, 850 ms opposite-swipe retraction lockout, Fist-vs-Pinch guard, dual-threshold hysteresis, 2-frame grace / 3-frame `dropoutReset` |
| Action Execution | `control/SystemActionExecutor.kt` | Guaranteed ±1 hardware volume step, CameraX torch delegation, sanitized `ACTION_DIAL`, exception-safe Intent launches |
| State & Persistence | `ui/GestureViewModel.kt`, `data/GesturePreferencesRepository.kt` | Main-thread serialized mutations, 2.5% deadband & 18 Hz pinch-drag rate limit, 15 s idle auto-sleep, `emergencyPause()`, DataStore JSON persistence with 16 KB import guard |
| Studio HUD | `ui/components/HudWidgets.kt`, `HandSkeletonCanvas.kt` | Vertical Pinch Meter Gauge, 4-node State Machine Stepper, dashed Active Zone frame, radial hold ring (`Middle_MCP 9`), PiP Mini Mode |

---

## 4. 14-Gesture Recognition Matrix

| # | Gesture | Short | Detection Rule | Default Action |
| :-: | :--- | :---: | :--- | :--- |
| 1 | **Open Palm** | `PALM` | 4 fingers extended, thumb not curled | Play / Pause Media |
| 2 | **Pinch** | `PINCH` | Thumb–Index ratio `< engage`, index not clenched in a fist | Air Cursor Click *(or continuous drag in Volume/Bright mode)* |
| 3 | **OK Sign** | `OK` | Pinch latched + Middle, Ring, Pinky extended | Play / Pause Media |
| 4 | **Fist** | `FIST` | 4 fingers curled, thumb not extended | Toggle Mute |
| 5 | **Air Point** | `POINT` | Index extended only | No Action (Pointer Tracking) |
| 6 | **Peace / Two** | `PEACE` | Index + Middle extended; Ring, Pinky curled | Next Track |
| 7 | **Three Fingers** | `THREE` | Index + Middle + Ring extended; Pinky curled | Brightness +12% |
| 8 | **Thumb Up** | `THM+` | Thumb extended upward (`dirY < -0.50`), others curled | Volume +10% |
| 9 | **Thumb Down** | `THM-` | Thumb extended downward (`dirY > +0.50`), others curled | Volume -10% |
| 10 | **Rock On** | `ROCK` | Index + Pinky extended; Middle, Ring curled | Arm / Standby Toggle |
| 11 | **Swipe Left** | `SWP←` | Palm `Vx < -threshold`, `linearity >= 0.78` | Previous Track |
| 12 | **Swipe Right** | `SWP→` | Palm `Vx > +threshold`, `linearity >= 0.78` | Next Track |
| 13 | **Swipe Up** | `SWP↑` | Palm `Vy < -threshold`, `linearity >= 0.78` | Scroll Feed Up |
| 14 | **Swipe Down** | `SWP↓` | Palm `Vy > +threshold`, `linearity >= 0.78` | Scroll Feed Down |

---

## 5. 19 System & Hands-Free Phone Actions

| Category | Action | Code | Mechanism & Safety |
| :--- | :--- | :---: | :--- |
| **Media** | Play / Pause Media | `PLAY` | `AudioManager.dispatchMediaKeyEvent(KEYCODE_MEDIA_PLAY_PAUSE)` |
| | Next Track | `NEXT` | `AudioManager.dispatchMediaKeyEvent(KEYCODE_MEDIA_NEXT)` |
| | Previous Track | `PREV` | `AudioManager.dispatchMediaKeyEvent(KEYCODE_MEDIA_PREVIOUS)` |
| | Open Music App | `MUS` | Scoped `ACTION_MAIN` + `CATEGORY_APP_MUSIC` |
| **Audio** | Volume +10% / -10% | `VOL+` / `VOL-` | `STREAM_MUSIC` with guaranteed ±1 hardware step movement |
| | Toggle Mute | `MUTE` | Saves and restores last non-zero step; DND `SecurityException` guarded |
| **Display** | Brightness +12% / -12% | `BRT+` / `BRT-` | Safe Activity `window.attributes.screenBrightness` (`0.05..1.0`) |
| **Pointer** | Air Cursor Click | `CLK` | Virtual cursor ripple & click counter synced to index tip |
| | Scroll Feed Up / Down | `SCR↑` / `SCR↓` | Stateful virtual scroll telemetry (`0%–100%`) |
| **Phone / Cool** | Open Phone Dialer | `CALL` | Safe `Intent.ACTION_DIAL` + sanitized `tel:` URI (**never auto-calls**) |
| | Open Camera App | `CAM` | `MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA` |
| | Voice Assistant | `VOX` | `Intent.ACTION_VOICE_COMMAND` |
| | Toggle Flashlight | `TORCH` | CameraX `enableTorch` when rear camera active, else `CameraManager.setTorchMode` |
| | Go to Home Screen | `HOME` | `Intent.ACTION_MAIN` + `CATEGORY_HOME` |
| **Safety** | Arm / Standby Toggle | `LOCK` | Master safety gate; always allowed even when disarmed |
| | No Action | `—` | Leaves gesture unassigned |

---

## 6. Camera Pipeline Fixes & Alignment Design

- **Zero Aspect-Ratio Drift:** Both `Preview` and `ImageAnalysis` share `AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY` and `previewView.display?.rotation` so landmarks line up pixel-for-pixel under `ScaleType.FILL_CENTER`.
- **True Mirror Synchronization:** Toggling **Mirror Front Preview & Skeleton** in **Tune** reconfigures CameraX `MirrorMode` (`MIRROR_MODE_ON_FRONT_ONLY` vs `MIRROR_MODE_OFF`) and flips the analysis bitmap identically so handedness and overlay remain accurate in either mode.
- **Non-Blocking Lifecycle:** `HandTrackerEngine.initialize()` and slider confidence updates run on the background analyzer executor; `onDispose` never calls blocking `cameraProviderFuture.get()`, and the executor shuts down cleanly when leaving `Track`.
- **Permission Refresh & Error Recovery:** Returning from Android Settings re-checks `CAMERA` permission on `Lifecycle.Event.ON_RESUME`. Runtime camera or model errors surface a clear **Retry Camera** card with a one-tap **Use Simulation Bench** fallback.

---

## 7. Security, Privacy & Play Policy Hardening

- **Strictly Offline APK:** `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` (transitively bundled by MediaPipe's `datatransport` AAR) are explicitly stripped with `tools:node="remove"` in `AndroidManifest.xml` and verified by automated Robolectric tests.
- **Zero Cloud / ADB Extraction:** `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`, and full-exclusion `res/xml/data_extraction_rules.xml` and `res/xml/backup_rules.xml` keep all user preferences strictly local.
- **Minimal Permissions Only:** Only `CAMERA` and `VIBRATE` are requested. No `CALL_PHONE`, no `READ_EXTERNAL_STORAGE`, no `READ_MEDIA_IMAGES`, and no `QUERY_ALL_PACKAGES`.
- **Input Validation & Injection Defense:**
  - `SystemActionExecutor.sanitizeDialNumber()` strips everything except digits, `+`, `*`, `#`, capped at 20 characters.
  - `GesturePreferencesRepository.importJson()` rejects payloads over **16 KB** and clamps every numeric threshold to safe bounds.
- **Dynamic Screen Protection:** Toggle **Block Screenshots (`FLAG_SECURE`)** in **Tune → Security & Privacy** to prevent screen capture of the camera viewport.
- **Clean Repository Hygiene:** `.gitignore` prevents accidental commits of `*.apk`, `*.aab`, `.gradle/`, `local.properties`, `.env*`, and private `*.jks` / `*.keystore` files. Zero API keys or hardcoded secrets exist anywhere in the codebase.

---

## 8. Project Structure

```text
.
├── docs/images/                      # 10 README showcase & architecture visuals
├── app/
│   ├── proguard-rules.pro            # MediaPipe + kotlinx.serialization keep rules
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml   # Offline-hardened manifest + scoped <queries>
│       │   ├── assets/
│       │   │   └── hand_landmarker.task
│       │   ├── res/
│       │   │   ├── font/             # Bundled Space Grotesk, JetBrains Mono, Inter
│       │   │   ├── values/           # strings.xml & themes.xml
│       │   │   └── xml/              # backup_rules.xml & data_extraction_rules.xml
│       │   └── java/com/example/
│       │       ├── MainActivity.kt   # Edge-to-edge shell, adaptive Nav, FLAG_SECURE
│       │       ├── control/SystemActionExecutor.kt
│       │       ├── cv/               # CoordinateMapper.kt, HandTrackerEngine.kt
│       │       ├── data/GesturePreferencesRepository.kt
│       │       ├── engine/           # Models, OneEuroFilter, HandGeometry, Classifier, Poses
│       │       └── ui/               # GestureViewModel, Theme, Components, 4 Screens
│       └── test/java/com/example/
│           ├── GestureEngineTest.kt          # 15 physics/geometry/cv unit tests
│           └── AppConfigRobolectricTest.kt   # 9 security/config/action tests
├── .gitignore
├── build.gradle.kts
├── metadata.json
└── README.md
```

---

## 9. Build, Install & Automated Testing

### Prerequisites
- Android Studio (with JDK 17+ / 21) and Android SDK API 36
- Physical Android 8.0+ (`API 26+`) device recommended for live camera testing

### Build & Run Tests
```bash
# Run all 33 unit and Robolectric tests
./gradlew :app:testDebugUnitTest --console=plain

# Build debug APK
./gradlew :app:assembleDebug
```

### Verified Test Suite (`33 / 33` Passing — `QA-01` through `QA-12`)
- **`GestureEngineTest` (24 tests):** All 10 static poses, scale invariance (`0.65×–1.35×`), tilted-wrist rotation (`±20°`), aspect-ratio invariance (`4:3`, `16:9`, `9:16`), exact joint-angle math & masks, One-Euro jitter attenuation & step response, smoother reset, pinch hysteresis deadband, Fist-vs-Pinch protection, debounce flicker rejection, cooldown suppression, 850 ms opposite-direction retraction lockout, conversational noise rejection, 2.5% / 18 Hz rate-limit & 15 s auto-sleep constants, 2-frame dropout grace vs 6-frame `dropoutReset` & zero re-entry swipe, low-light jitter burst, Spatial Active Zone upper-reach suppression, short fist blip vs sustained fist commit, 4-state machine progression, 4-direction swipes + zigzag rejection, monotonic timestamps, and `4:3`-on-`9:16` / `16:9` coordinate mapping.
- **`AppConfigRobolectricTest` (9 tests):** `app_name` metadata sync, JSON export/import round-trip, threshold clamping & `0.20f` confidence lower bound, corrupt & >16 KB JSON rejection, quick-dial sanitization, merged manifest permission audit (confirming `INTERNET`, `ACCESS_NETWORK_STATE`, `CALL_PHONE`, and `READ_EXTERNAL_STORAGE` are absent and `allowBackup == false`), brightness clamping, volume step & mute safety, and hands-free phone action delegation.
- See [`BUILD_AUDIT.md`](BUILD_AUDIT.md) for the complete verified checklist.

---

## 10. Real-World Usage & Troubleshooting

- **Hand isn't detected quickly:** Hold your hand **30–70 cm** from the lens in even lighting, avoid strong backlighting, and lower **MediaPipe Detection Confidence** to `35%–45%` in **Tune**. On the rear camera, tap the **Torch** icon in low light.
- **Skeleton looks shifted on front camera:** Confirm **Mirror Front Preview & Skeleton** matches how you expect the selfie view to behave, or tap **Retry Camera** after rotating the screen.
- **Gesture triggers in Standby:** Check the top-left tally badge — **STANDBY** blocks actions by design for safety. Make a **Rock On** gesture (or tap **STANDBY**) to switch back to **ARMED**.
- **Testing without a camera:** Tap **SIM** in the top bar of **Track**, or open the **Lab** tab to explore every pose, swipe, filter curve, and action command offline.
