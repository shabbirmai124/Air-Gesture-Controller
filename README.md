# Air Gesture (Android)

An engineering-grade, on-device **Air Gesture Controller** built with **Kotlin**, **Jetpack Compose (Material 3)**, **CameraX**, and **MediaPipe HandLandmarker** (`hand_landmarker.task` bundled locally).

## Core Engineering Features

- **Real On-Device Computer Vision (`Track`)**:
  - CameraX `Preview` + `ImageAnalysis` (`KEEP_ONLY_LATEST`, `RGBA_8888`, front/rear camera toggle).
  - MediaPipe `HandLandmarker` (`0.10.32`, `LIVE_STREAM`) with automatic CPU/GPU fallback and real FPS / latency telemetry.
  - Pixel-accurate `FILL_CENTER` coordinate mapping and front-camera mirroring alignment.
  - Live `Media`, `Volume`, `Brightness`, and `Cursor` control deck with Master Armed/Standby lock.
  - Honest one-tap `SIM` switch so every control can also be driven via the Simulation Bench when no camera is attached.
- **Signal Processing & Temporal Classifier (`engine/`)**:
  - **One-Euro Adaptive Low-Pass Filter** (Casiez et al., CHI 2012) across all 21 3D landmarks (63 channels).
  - **Scale- and Rotation-Invariant Geometry Extractor**: palm-normalized distances, 3D interior joint angles (`MCP–PIP–DIP`), thumb abduction, wrist roll, and distance estimation (cm).
  - **Dual-Threshold Pinch Hysteresis** (`engage` / `release` deadband) eliminating chatter.
  - **Majority-Vote Debounce Window**, **Discrete Cooldown Timer**, and **Linearity-Checked Swipe Velocity Detector**.
- **Interactive Simulation Lab (`Lab`)**:
  - Drag the 21-point hand skeleton directly across the grid canvas to trigger smooth palm motion and directional swipes.
  - All 10 posture presets with smooth spring morphing + 4 swipe triggers + Auto-Sequence Demo.
  - Live **Pinch Hysteresis Bar**, **5-Finger Joint-Angle Gauges**, and **Raw vs One-Euro Smoothed Oscilloscope**.
  - Physics injection sliders for Pinch Gap, Sensor Jitter Noise, and Hand Scale (distance).
- **Action Studio (`Map`) & Calibration (`Tune`)**:
  - Bind 14 gestures to real Android actions (`AudioManager` volume/mute/media keys, safe window brightness, haptic pulse, air cursor click, scroll, arm toggle).
  - JSON Profile Export/Import & DataStore persistence.
  - 3-Step **Auto-Calibration Wizard** (Open Palm → Pinch Closed → Rest Stability) that computes optimal thresholds.
  - Timestamped Diagnostic Event Log with Copy & Clear actions.
