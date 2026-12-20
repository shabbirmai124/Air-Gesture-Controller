# AirGesture Controller (Android)

## 1. Overview & Architecture
AirGesture Controller is a native Kotlin Android application built with Jetpack Compose, Material 3, CameraX, and MediaPipe Tasks Vision (`1.4.0`). It transforms a live front or rear camera feed into real-time, low-latency hand gesture commands across **Music**, **Slides**, and a built-in **60 FPS Vector Drift Air Game**.

## 2. Privacy & 100% On-Device Guarantee
All camera frames are processed strictly in device memory using the bundled local `hand_landmarker.task` float16 model (`app/src/main/assets/hand_landmarker.task`, uncompressed via `noCompress += "task"`). No video frames are ever uploaded, logged, or saved to disk. The optional PC Companion Bridge transmits **only** discrete JSON gesture commands over a user-configured local WebSocket URL with a shared token.

## 3. Key Features & Modes
- **Music Control:** Play/Pause, pinch-hold volume slide, Next/Previous track waves, and 800 ms closed-fist Mute toggle via Android `AudioManager`.
- **Slides Presenter:** Fast horizontal slide navigation, smoothed 0.5 Hz index-finger laser pointer, and 1,000 ms open-palm clutch toggle.
- **Built-in Air Game (`Vector Drift`):** 60 FPS Jetpack Compose `Canvas` arcade game driven by horizontal palm steering, quick pinch firing, and two-finger upward flick boost shockwaves.
- **Utility Tools:** 5-second Calibration Wizard (DataStore-persisted), safe Practice Sandbox, Picture-in-Picture Mini Mode, and a red-outlined Pause/Kill Switch.

## 4. Gesture-to-Action Reference
| Mode | Gesture | Landmarks | Action | Guardrail |
|---|---|---|---|---|
| Music | Thumb-index pinch tap | `4 ↔ 8` / palm (`0–9`) | Play / Pause | `<= 0.28` engage, `>= 0.38` release, `140 ms` arming, `600 ms` cooldown |
| Music | Pinch-hold vertical slide | Midpoint of `4` & `8` Y | Volume % | Swipes locked while pinched, `2.5%` deadband, `18 Hz` cap |
| Music | Right / Left open-palm wave | `0` & `9` horizontal | Next / Prev track | `300 ms` window, H `>= 2.0×` V, `820 ms` retraction lockout |
| Music | Closed fist hold | `8, 12, 16, 20` curled | Mute / Unmute | `800 ms` hold with radial ring; `< 700 ms` resets |
| Slides | Fast right / left swipe | `0` & `9` horizontal | Next / Prev slide | H `>= 2.0×` V, `800 ms` cooldown + retraction lockout |
| Slides | Single index point | `8` ext; `12, 16, 20` curled | Laser pointer | One Euro `minCutoff = 0.5 Hz` |
| Slides | Open palm hold | `4, 8, 12, 16, 20` ext | Toggle clutch | `1,000 ms` sustained hold |
| Game | Horizontal palm position | `9` in Active Zone | Steer / Move | Normalized `0.0–1.0` + neutral center dead zone |
| Game | Quick thumb-index pinch | `4 ↔ 8` / palm (`0–9`) | Jump / Fire | `20 ms` debounce + guaranteed release on tracking loss |
| Game | Two-finger upward flick | `8` & `12` upward velocity | Boost burst | Above drift floor + `550 ms` cooldown |

## 5. Exact Normalization & Filtering Math
- **Aspect-ratio correction:** `x' = x * (frameWidth / frameHeight)` so horizontal and vertical distances are isotropic.
- **Palm-span scaling:** All pinch/spread metrics divide by `dist(Wrist 0, Middle_MCP 9)`.
- **One Euro Filter:** Adaptive low-pass filter (`default minCutoff = 1.2 Hz`, `pointer minCutoff = 0.5 Hz`, `beta = 0.04`). After **>4 consecutive missed frames**, the filter bank and velocity history reset to prevent ghost jumps.
- **Single-Hand Ownership:** `HandOwnerSelector` prioritizes hands inside the Active Zone and breaks ties by previous owner proximity and largest palm span.

## 6. HUD Layout & Visual Language
- Obsidian-slate dark theme: `#0B1018` canvas, `#121926` cards, `1 dp` `#223047` borders.
- Accents: cyan (`#22D3EE`) for the 21-point skeleton, emerald (`#10B981`) for `ACTIVE` / in-zone, amber (`#F59E0B`) for `ARMING` / hold rings, slate (`#64748B`) for `SLEEPING`.
- Responsive layouts: 65% camera / 35% right panel on tablets & landscape (`>= 720 dp`), stacked scrollable HUD on portrait phones, and Picture-in-Picture Mini Mode.
- Docked vertical Pinch Meter gauge (`0.0–1.0`) with dynamic **Release** and **Engage** threshold ticks.

## 7. Calibration Wizard Guide
Tap **Calibrate** in the top bar to launch the 5-second guided scan (2.5 s open palm + 2.5 s natural pinch). Personalized `engage` and `release` hysteresis thresholds are saved locally in Jetpack DataStore and immediately update the Pinch Meter ticks and detector state machine.

## 8. Practice Sandbox Guide
Tap **Sandbox** to test Music, Slides (with live laser dot), and Vector Drift safely without triggering hardware `AudioManager` media keys or system volume changes.

## 9. Remote Companion Bridge Protocol (Optional)
Enable **PC Companion Bridge** in the Clutch & Safety card, enter your local WebSocket URL (`ws://<pc-ip>:8765`) and shared token, then tap **Reconnect Bridge**.
- Auth message: `{"type":"auth","token":"<token>"}`
- Heartbeat every 250 ms: `{"type":"ping","ts":<epochMs>}`
- Event messages: `{"type":"event","cmd":"play_pause|next_track|prev_track|toggle_mute|volume|next_slide|prev_slide|laser|steer|action|boost|toggle_clutch"}`

## 10. Requirements & Dependencies
- Android 9.0+ (`minSdk = 28`, required by MediaPipe Tasks Vision `1.4.0`), `targetSdk = 35`, `compileSdk = 36`, JDK 17/21
- CameraX `1.5.2` (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`)
- MediaPipe Tasks Vision `1.4.0` (`com.google.mediapipe:tasks-vision:1.4.0`)
- Jetpack Compose BOM `2026.05.00`, Material 3, DataStore Preferences `1.2.0`, OkHttp `4.12.0`

## 11. Build & Run Instructions
```bash
# Build debug APK (hand_landmarker.task is bundled in app/src/main/assets/)
./gradlew :app:assembleDebug

# Run pure JVM automated QA tests (no emulator required)
./gradlew :app:testDebugUnitTest
```
If the model file is ever removed, run `./gradlew :app:downloadHandLandmarkerModel`.

## 12. Automated QA Tests (QA-01 to QA-12)
Pure JVM JUnit4 tests live under `app/src/test/java/com/airgesture/controller/`:
- `FeaturesAndNormalizerTest`: QA-01 normalization invariance, QA-11 One Euro dropout reset
- `StateMachineAndHysteresisTest`: QA-02 pinch hysteresis, QA-03 arming filter, QA-04 cooldown, QA-05 volume deadband & 18 Hz cap, QA-08 800 ms fist mute, QA-09 clutch toggle & 15 s auto-sleep
- `DynamicWavesAndRetractionTest`: QA-06 mutual exclusion while pinched, QA-07 2.0× H/V dominance + retraction lockout, QA-10 two-finger upward flick boost
- `ResilienceAndDropoutTest`: QA-12 guaranteed tracking-loss Game release + monotonic clock guard

## 13. Manual Hardware Verification Checklist
Because automated builds run without a physical camera or speakers, manually confirm on a real Android device:
1. Front and rear camera preview orientation and horizontal mirroring align with your real hand.
2. Adequate room lighting yields smooth 25–30+ FPS tracking and responsive cyan skeleton rendering.
3. Pinch tap plays/pauses an active media player (e.g., Spotify/YouTube Music) and pinch-slide changes hardware media volume smoothly.
4. Closed fist held for 800 ms shows the amber radial progress ring and toggles system mute.
5. Entering Mini Mode (PiP) displays the compact overlay cleanly.

## 14. Troubleshooting & Known Limitations
- **Camera unavailable / denied:** Tap **Enable Camera** or **Settings** in the permission screen to grant `CAMERA` access.
- **Slow FPS on older GPUs:** `HandLandmarkerEngine` automatically falls back from GPU delegate to CPU delegate on error.
- **Media keys ignored by a background player:** Android routes `dispatchMediaKeyEvent` to the currently active media session; use the **Practice Sandbox** to verify gesture firing independently.
- **Scope note:** This imported workspace contains only the native Android Kotlin application (`app/`); no desktop Python/Web host scripts were present in the source repository.
