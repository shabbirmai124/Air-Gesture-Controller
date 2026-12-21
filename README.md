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
![Tests](https://img.shields.io/badge/Tests-42%20%2F%2042%20Passing-2FA86E?style=flat-square&labelColor=0D0D0F)
![Refresh](https://img.shields.io/badge/FPS-Adaptive%20up%20to%20120Hz-F04E23?style=flat-square&labelColor=0D0D0F)

</div>

> **Note on Visuals:** The 10 images below are illustrated studio UI previews and technical diagrams matching the application's actual matte carbon (`#0D0D0F`), ivory (`#F3F3F1`), and Signal Vermilion (`#F04E23`) design system.

---

## Table of Contents

1. [Overview](#1-overview)
2. [Visual Walkthrough (All 10 App Screens & Diagrams)](#2-visual-walkthrough)
3. [Engineering Architecture & Signal Pipeline](#3-engineering-architecture--signal-pipeline)
4. [22-Gesture Recognition Matrix](#4-22-gesture-recognition-matrix)
5. [34 Daily System Actions & 5 Preset Packs](#5-34-daily-system-actions--5-preset-packs)
6. [Camera Pipeline Fixes, 120 FPS & Alignment Design](#6-camera-pipeline-fixes-120-fps--alignment-design)
7. [Security, Privacy & Play Policy Hardening](#7-security-privacy--play-policy-hardening)
8. [Project Structure](#8-project-structure)
9. [Build, Install & Automated Testing](#9-build-install--automated-testing)
10. [Real-World Usage & Troubleshooting](#10-real-world-usage--troubleshooting)

---

## 1. Overview

**Air Gesture** turns your Android device's front or rear camera into a responsive, completely private touchless controller. Every camera frame is analyzed **strictly in memory on your device** using a locally bundled 7.5 MB `hand_landmarker.task` model — no cloud servers, no accounts, no analytics, and zero network permissions.

### Highlights
- **Device-Adaptive High-FPS Tracking (up to 120 Hz)** — Negotiates the highest real Camera2 hardware FPS range (`CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES` up to `120 FPS`) and matches Simulation Lab refresh rate to your display (`8 ms` on 120 Hz, `11 ms` on 90 Hz, `16 ms` on 60 Hz, `33 ms` fallback) with a compact `288px` RGBA analysis pipeline and GPU-first / CPU-fallback MediaPipe inference.
- **22 Mappable Gestures (16 Static + 4 Swipes + 2 Dynamic Scale/Span Commands)** — Robotics-grade pose separation including **Vulcan Split** (inter-finger abduction spread), **Call Me / Shaka**, **L-Sign**, **I Love You (ILY)**, **Four Fingers**, **Pinky Up**, and dynamic **Expand / Extend** & **Contract / Shrink** commands triggered by whole-hand spread, palm depth zoom, or thumb–index caliper span.
- **Global Index-Finger Pointer (Click Any Button)** — Optional full-screen non-intercepting crosshair overlay (`AirPointerOverlay`) mapped from index fingertip (`landmarks[8]`) with configurable sensitivity (`1.0×–2.2×`). Dispatches genuine `MotionEvent` taps on **pinch-click** or **750 ms hover-dwell** so you can point at and click any button, chip, slider, or bottom tab across the entire app hands-free.
- **Thumb–Index Span, Hand Up/Down & One-Tap `AUTO` Automation** — Modulate **Volume** and **Brightness** continuously via thumb–index expand/contract, open-palm up/down movement, pinch-drag, or 2-hand pinch-spread — with a `2.5%` deadband and `18 Hz` rate cap. Tap **`AUTO`** in the Track command strip to arm full hands-free control (Global Index Pointer + Dwell-to-Click + Hand Up/Down Volume + awake session) in a single click.
- **Anatomical Human Hand Guide (`Lab`)** — Dedicated interactive anatomical hand skeleton guide inside the **Lab** tab with per-gesture finger guidance tips and live filter diagnostics.
- **34 Real Offline Actions & 5 Preset Packs** — Control media (`Play/Pause`, `Next`, `Prev`, `FF+10s`, `RW-10s`, `Stop`), audio (`Vol+`, `Vol-`, `75%`, `Mute`, `Sound Settings`), display (`Brt+`, `Brt-`, `100%`, `Dim 15%`, `Display Settings`), apps (`Music`, `Dialer`, `Camera`, `Video`, `Voice Assistant`, `Calculator`, `Calendar`, `Alarms`, `Contacts`, `Messages`), tools (`Air Click`, `Scroll ↑/↓`, `Flashlight`, `Settings`, `Home`), and safety (`Arm/Standby`). Switch instantly between **Default**, **Music DJ**, **Night / Bed**, **Desk Pro**, and **Quick Apps**.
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

- **Image 2 — Track Screen (Live CV Monitor):** The top status bar reports live engine health (`CV · GPU · 120Hz` or the device's real negotiated hardware cap, `INIT` / `ERROR`, or `SIM`), an **ARMED / STANDBY** safety tally switch, one-tap **SIM**, **Active Zone**, **PiP Mini Mode**, rear **Torch**, and **Camera Lens Switch**. Inside the viewfinder, the 21-point hand skeleton (with 2-hand support) renders with corner ROI L-brackets, pinch caliper, and 6 hover-dwell/pinch **Air Pointer targets** (`PREV`, `PLAY`, `NEXT`, `MUTE`, `VOL+`, `BRT+`) in `POINTER` mode. Directly below sit the live `Detected Gesture → Mapped Action` badge, 4-node state stepper, `SOUND | VOLUME | BRIGHT | POINTER` mode deck (with quick `IDX PTR`, `DWELL`, `UP/DN`, `EXPD/CNTR→MEDIA`, and `EXPD/CNTR→BRT` controls), and the dynamic `AUTO` + live Action Map command strip.
- **Image 3 — Active Modulation & Live Gauge:** When pinching, expanding/contracting the **thumb–index span**, moving an **open palm up/down** in `VOLUME` mode, or spreading both hands, a live left-edge vertical studio gauge (`VOL %`, `BRT %`, `SPAN V`, or `SPAN B`) tracks output in real time with `2.5%` deadband and `18 Hz` throttling.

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

- **Image 4 — Interactive Simulation Bench & Anatomical Guide:** Runs the exact same `HandGeometry` → `OneEuroFilter` → `GestureClassifier` pipeline used by the live camera — synced to your display refresh rate (up to 120 Hz). You can drag the 21-point skeleton across the optical grid to simulate motion and swipes, toggle the **amber raw-vs-smoothed ghost overlay**, switch across all **16 static poses** (`PALM`, `PINCH`, `OK`, `FIST`, `POINT`, `L-SIGN`, `PEACE`, `THREE`, `FOUR`, `SPLIT`, `THM+`, `THM-`, `PINKY`, `SHAKA`, `ROCK`, `ILY`), fire directional swipe tests, and follow the Lab-exclusive **Anatomical Human Hand Skeleton Guide** with per-pose coaching tips.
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

- **Image 6 — Action Map Studio (`Map`):** A unified `1dp` hairline studio pairing all **22 recognized gestures** with any of **34 real offline Android actions** via a searchable, category-filtered bottom-sheet picker (`MEDIA`, `AUDIO`, `DISPLAY`, `APPS`, `TOOLS`, `SAFETY`). Includes **5 one-tap preset packs** (`Default`, `Music DJ`, `Night / Bed`, `Desk Pro`, `Quick Apps`), per-row **Test Fire** buttons, JSON **Export / Import**, and **Reset to Defaults**.
- **Image 7 — Calibration & Camera Tuning (`Tune`):** Provides live control over the **One-Euro Filter**, **Hysteresis & Timing**, **MediaPipe Confidence** (`20%–90%`), **Index Finger Pointer (Click Any Button)**, **Pointer Dwell-to-Click (750 ms Hold)**, **Pointer Sensitivity (`1.0×–2.2×`)**, **Hand Up/Down Volume Control**, overlay toggles, **Front Camera Default**, **Mirror Front Preview & Skeleton**, and the 3-step **Auto-Calibration Wizard**.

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
| Camera & MediaPipe | `cv/HandTrackerEngine.kt` | `288px` RGBA input cap, `140ms` stale timeout, GPU-first / CPU-fallback delegates, reusable src bitmap, monotonic timestamps, `1` in-flight backpressure cap |
| Adaptive Smoothing | `engine/OneEuroFilter.kt` | Independent 1D filters across 63 channels with live-tunable `minCutoff` and `beta` |
| Geometry Math | `engine/HandGeometry.kt` | Aspect-ratio correction (`x * w / h`), scale invariance (`wrist → middleMcp`), palm-normalized inter-finger spreads (`indexMiddle`, `middleRing`, `ringPinky`), relaxed real-world thresholds (`>= 134°` / `130°` extended) |
| State Machine | `engine/GestureClassifier.kt` | 22 gestures, Spatial Active Zone gate, `IDLE → ARMED → ACTIVE → COOLDOWN`, 850 ms opposite-swipe retraction lockout, monotonic Expand/Contract detector (aperture, palm scale, thumb–index span) |
| Global Air Pointer | `ui/components/AirPointerOverlay.kt` | Non-intercepting full-screen crosshair overlay dispatching genuine `ACTION_DOWN` / `ACTION_UP` taps on `rootView` via pinch-click or 750 ms hover-dwell |
| Action Execution | `control/SystemActionExecutor.kt` | 34 offline actions, guaranteed ±1 hardware volume step, CameraX torch delegation, sanitized `ACTION_DIAL`, exception-safe Intent launches |
| State & Persistence | `ui/GestureViewModel.kt`, `data/GesturePreferencesRepository.kt` | Display-refresh-synced loop (up to 120 Hz), 2-hand pinch-spread, thumb–index span & open-palm height modulation, one-tap `AUTO` hands-free mode, 2.5% deadband / 18 Hz cap, DataStore JSON persistence |
| Studio HUD & Lab Guide | `ui/components/HudWidgets.kt`, `HandSkeletonCanvas.kt`, `AnatomicalHandGuideCanvas.kt` | Vertical Pinch Meter Gauge, live `VOL`/`BRT`/`SPAN` drag bar, 6 viewport Air Targets, 4-node stepper, radial hold ring (`Middle_MCP 9`), anatomical human hand Lab guide, PiP Mini Mode |

---

## 4. 22-Gesture Recognition Matrix

| # | Gesture | Short | Category | Detection Rule | Default Action |
| :-: | :--- | :---: | :---: | :--- | :--- |
| 1 | **Open Palm** | `PALM` | Static | 4 fingers extended, thumb not curled | Play / Pause Media |
| 2 | **Four Fingers** | `FOUR` | Static | 4 fingers extended, thumb tucked/curled | Open Camera App |
| 3 | **Vulcan Split** | `SPLIT` | Static | 4 ext + wide Middle–Ring V-gap (`>= 1.38×` neighbors) | Device Settings |
| 4 | **Pinch** | `PINCH` | Static | Thumb–Index ratio `< engage`, not compact fist | Air Cursor Click *(or drag)* |
| 5 | **OK Sign** | `OK` | Static | Pinch + Middle & Ring extended, Pinky relaxed/ext | Open Music App |
| 6 | **Fist** | `FIST` | Static | Compact curled fist (thumb not extended) | Toggle Mute |
| 7 | **Air Point** | `POINT` | Static | Index extended only (thumb not extended) | No Action *(Pointer Aim)* |
| 8 | **L-Sign / Pointer+** | `L-SIGN` | Static | Thumb + Index extended | Max Brightness (100%) |
| 9 | **Peace / Two** | `PEACE` | Static | Index + Middle extended | Next Track |
| 10 | **Three Fingers** | `THREE` | Static | Index + Middle + Ring extended | Brightness +15% |
| 11 | **Thumb Up** | `THM+` | Static | Thumb extended up (`dirY < -0.50`), others curled | Volume +10% |
| 12 | **Thumb Down** | `THM-` | Static | Thumb extended down (`dirY > +0.50`), others curled | Volume -10% |
| 13 | **Pinky Up** | `PINKY` | Static | Pinky extended only (thumb not extended) | Toggle Flashlight |
| 14 | **Call Me / Shaka** | `SHAKA` | Static | Thumb + Pinky extended | Open Phone Dialer |
| 15 | **Rock On** | `ROCK` | Static | Index + Pinky extended (thumb not extended) | Arm / Standby Toggle |
| 16 | **I Love You (ILY)** | `ILY` | Static | Thumb + Index + Pinky extended | Open Music App |
| 17 | **Hand Expand / Extend** | `EXPD` | Dynamic | Monotonic aperture spread, scale zoom forward, or thumb–index widen | Volume +10% *(quick-bind to Open Media / Bright+)* |
| 18 | **Hand Contract / Shrink** | `CNTR` | Dynamic | Monotonic aperture close, scale zoom back, or thumb–index shrink | Volume -10% *(quick-bind to Stop Media / Bright-)* |
| 19 | **Swipe Left** | `SWP←` | Swipe | Palm `Vx < -threshold`, `linearity >= 0.78` | Previous Track |
| 20 | **Swipe Right** | `SWP→` | Swipe | Palm `Vx > +threshold`, `linearity >= 0.78` | Next Track |
| 21 | **Swipe Up** | `SWP↑` | Swipe | Palm `Vy < -threshold`, `linearity >= 0.78` | Scroll Feed Up |
| 22 | **Swipe Down** | `SWP↓` | Swipe | Palm `Vy > +threshold`, `linearity >= 0.78` | Scroll Feed Down |

---

## 5. 34 Daily System Actions & 5 Preset Packs

| Category | Included Actions |
| :--- | :--- |
| **Media (6)** | Play / Pause (`PLAY`), Next Track (`NEXT`), Previous Track (`PREV`), Seek Forward +10s (`FF+`), Seek Rewind -10s (`RW-`), Stop Media (`STOP`) |
| **Audio (5)** | Volume +10% (`VOL+`), Volume -10% (`VOL-`), Safe Volume Boost 75% (`75%`), Toggle Mute (`MUTE`), Sound Settings (`SND`) |
| **Display (5)** | Brightness +15% (`BRT+`), Brightness -15% (`BRT-`), Max Brightness 100% (`100%`), Night Dim 15% (`DIM`), Display Settings (`DISP`) |
| **Apps (10)** | Music (`MUS`), Phone Dialer (`CALL`, safe `ACTION_DIAL`), Camera (`CAM`), Video Recorder (`VID`), Voice Assistant (`VOX`), Calculator (`CALC`), Calendar (`CAL`), Alarms & Timers (`ALRM`), Contacts (`CONT`), Messages (`MSG`) |
| **Tools (6)** | Air Cursor Click (`CLK`), Scroll Up (`SCR↑`), Scroll Down (`SCR↓`), Device Settings (`SET`), Toggle Flashlight (`TORCH`), Go Home (`HOME`) |
| **Safety (2)** | Arm / Standby Toggle (`LOCK`), No Action (`—`) |

**One-Tap Preset Packs (`Map`):** `Default` · `Music DJ` · `Night / Bed` · `Desk Pro` · `Quick Apps`

---

## 6. Camera Pipeline Fixes, 120 FPS & Alignment Design

- **Device-Adaptive High-FPS Negotiation:** `TrackScreen.selectBestHardwareFpsRange()` queries `CameraManager.getCameraCharacteristics()` for `CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES` and picks the highest real hardware range up to `120 FPS`, applying `CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE` to both `Preview` and `ImageAnalysis` via `Camera2Interop.Extender`. The status pill displays the actual negotiated ceiling (e.g., `CV · GPU · 120Hz`, `60Hz`, or `30Hz`).
- **Zero Aspect-Ratio Drift:** Both `Preview` and `ImageAnalysis` share `AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY` and `previewView.display?.rotation` so landmarks line up pixel-for-pixel under `ScaleType.FILL_CENTER`.
- **True Mirror Synchronization:** Toggling **Mirror Front Preview & Skeleton** in **Tune** reconfigures CameraX `MirrorMode` (`MIRROR_MODE_ON_FRONT_ONLY` vs `MIRROR_MODE_OFF`) and flips the analysis bitmap identically so handedness and overlay remain accurate.
- **Non-Blocking Lifecycle & Fast Throughput:** `HandTrackerEngine` downscales to `288px` long edge, uses a `140ms` stale in-flight timeout, reuses its RGBA source bitmap, initializes off the UI thread, and guards disposal cleanly. Returning from Android Settings re-checks `CAMERA` permission on `Lifecycle.Event.ON_RESUME`.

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
│       │       └── ui/               # GestureViewModel, Theme, AirPointerOverlay, Guide, 4 Screens
│       └── test/java/com/example/
│           ├── GestureEngineTest.kt          # 31 physics/geometry/orthogonality/expand tests
│           └── AppConfigRobolectricTest.kt   # 11 security/config/action/target tests
├── .gitignore
├── build.gradle.kts
├── metadata.json
└── README.md
```

---

## 9. Build, Install & Automated Testing

### Prerequisites
- Android Studio (with JDK 17+ / 21) and Android SDK API 36
- Physical Android 8.0+ (`API 26+`) device recommended for live camera and high-FPS testing

### Build & Run Tests
```bash
# Run all 42 unit and Robolectric tests
./gradlew :app:testDebugUnitTest --console=plain

# Build debug APK
./gradlew :app:assembleDebug
```

### Verified Test Suite (`42 / 42` Passing — Zero Failures)
- **`GestureEngineTest` (31 tests):** All 16 static poses pairwise orthogonal with confidence `>= 0.75f`, Vulcan spread ratio check, scale invariance (`0.65×–1.35×`), tilted-wrist rotation (`±20°`), aspect-ratio invariance (`4:3`, `16:9`, `9:16`), relaxed-pinky `OK_SIGN` & loose-fist protection, `FOUR_FINGERS` & `PINKY_UP` accuracy, `HAND_EXPAND` / `HAND_CONTRACT` (scale zoom forward/back, thumb–index spread/contract, zero static false triggers), global index pointer sensitivity clamping, One-Euro jitter attenuation & step response, pinch hysteresis deadband, debounce/cooldown suppression, 850 ms retraction lockout, swipe stale-vote clearing, dropout grace vs `dropoutReset`, Active Zone gate, 4-state machine, monotonic timestamps, and `4:3` coordinate mapping.
- **`AppConfigRobolectricTest` (11 tests):** `app_name` metadata sync, JSON export/import round-trip, threshold clamping & `0.20f` confidence lower bound, corrupt & >16 KB JSON rejection, quick-dial sanitization, merged manifest permission audit (confirming `INTERNET`, `ACCESS_NETWORK_STATE`, `CALL_PHONE`, and `READ_EXTERNAL_STORAGE` are absent and `allowBackup == false`), 34-action offline verification, 6 non-overlapping Air Pointer targets inside Active Zone, brightness clamping, volume step & mute safety, and hands-free action delegation.
- See [`BUILD_AUDIT.md`](BUILD_AUDIT.md) for the complete verified checklist.

---

## 10. Real-World Usage & Troubleshooting

- **Click any button hands-free:** Enable **`IDX PTR`** (in `Track → POINTER` or `Tune`) or tap **`AUTO`** in the Track command strip. Aim with your index finger and either **pinch** or **hold steady for 750 ms** to click any button or bottom nav tab.
- **Hand Up/Down & Thumb–Index Span:** Switch to **`VOLUME`** or **`BRIGHT`** mode — expand/contract your thumb and index finger (or raise/lower an open palm with `UP/DN ON`) to smoothly dial levels in real time.
- **Hand isn't detected quickly:** Hold your hand **30–70 cm** from the lens in even lighting, avoid strong backlighting, and lower **MediaPipe Detection Confidence** to `35%–45%` in **Tune**. On the rear camera, tap the **Torch** icon in low light.
- **Skeleton looks shifted on front camera:** Confirm **Mirror Front Preview & Skeleton** matches your view, or tap **Retry Camera** after rotating.
- **Gesture triggers in Standby:** Check the top-left tally badge — **STANDBY** blocks actions by design. Make a **Rock On** gesture (or tap **STANDBY**) to switch back to **ARMED**.
- **Testing without a camera:** Tap **SIM** in the top bar of **Track**, or open the **Lab** tab for the anatomical hand guide, all 16 static poses, swipe tests, and live filter oscilloscope.
