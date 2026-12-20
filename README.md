# Air Gesture Controller

Local webcam control for music, slides and games. The project includes a Windows desktop executable, a Python desktop app and a self-hosted browser studio. The desktop app can control supported local applications. The browser studio controls its own audio player, slide deck and game.

## Start here

### Windows desktop

Open [AirGesture.exe](release/AirGesture.exe). Choose a profile and camera in the startup guide, then select **Start camera**. Practice is selected by default. To control desktop apps, check **Enable real desktop actions**. Slides and games also require a target window title. Follow the calibration prompts or press **X** to skip. Keep your palm in the lower-center box.

Use **E** in the preview to enable or disable real desktop control. Use **T** to enter part of the slide or game window title, then focus that window. The tray menu provides the same controls. Hold an open palm steadily in the box for one second to wake the controller.

| Control | Shortcut |
| --- | --- |
| Emergency pause | Ctrl + Alt + P |
| Resume in preview or tray | P or Pause / resume |
| Music / Slides / Game | Ctrl + Alt + 1 / 2 / 3 |
| Calibrate | C |
| Toggle preview and tray | V, when the tray is available |
| Exit | Q or Esc in the preview, or Quit in the tray |

The tray is available in the standalone build. Compact status and optional sound cues are also available from the command line. The executable is unsigned. Its checksum is in [release/manifest.json](release/manifest.json).

### Browser studio

From the project folder, install Node.js 20 or newer, then run

```powershell
npm.cmd ci --prefix web
npm.cmd run dev --prefix web
```

Open `http://127.0.0.1:5173/`. Choose **Start camera** and allow camera access when asked. The browser guide opens on first use. You can select local audio files, navigate the practice deck and play the steering game. **Check local vision model** tests the bundled model without opening the camera.

For deployment, build with `npm.cmd run build --prefix web` and serve the contents of `web/dist` from the same HTTPS origin. Localhost also works for development. The versioned archive in `release/air-gesture-web-1.0.0.zip` contains the static build. The service worker caches the app, model and WebAssembly files for offline use after the first successful load. The browser app pauses when its tab is hidden.

## Gesture guide

Keep your elbow supported and your palm inside the lower-center box. The status indicator is gray while sleeping, amber while arming and green while active.

| Profile | Gesture | Action |
| --- | --- | --- |
| All | Steady open palm for one second | Wake after release of the previous hold |
| Music | Pinch, then release | Play or pause |
| Music | Hold a pinch and move vertically | Set volume |
| Music | Open-palm swipe right / left | Next / previous track |
| Music | Hold a fist | Mute / unmute |
| Slides | Open-palm swipe right / left | Next / previous slide |
| Slides | Point with index finger | Move the pointer |
| Slides | Hold a steady open palm after releasing it | Pause slide control |
| Game | Move palm horizontally | Steer |
| Game | Pinch / release | Jump / release |
| Game | Flick index and middle fingers upward | Boost |

Swipes start near the center and re-arm after the hand returns and settles. A pause or tracking loss releases held inputs. The desktop game profile uses the focused window, while the browser game reads the gesture state directly.

## Run from source

Python 3.11 or 3.12 is recommended. On Windows

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe scripts\download_model.py
.\.venv\Scripts\air-gesture.exe
```

The model is already included in `models/`. The download script checks the expected SHA-256 and accepts `--source` for an offline copy. On macOS and Linux, use the equivalent virtual-environment Python and `air-gesture` commands.

Examples

```powershell
.\.venv\Scripts\air-gesture.exe --profile music --control
.\.venv\Scripts\air-gesture.exe --profile slides --control --target-title "PowerPoint"
.\.venv\Scripts\air-gesture.exe --profile game --control --target-title "My Game"
.\.venv\Scripts\air-gesture.exe --with-tray --compact
.\.venv\Scripts\air-gesture.exe --self-test
```

`--control` enables real actions. Slide and game actions require a matching foreground window title. `--tray` starts in the tray after first-run setup. `--sound` enables optional Windows sound cues. Use `--camera 1` to select another camera. `--skip-calibration` skips the guide for the current launch.

## Configuration

Edit [config/settings.json](config/settings.json) for camera settings, confidence gates, the active box, filter parameters, gesture timing, hotkeys and profile bindings. Each profile has a `landmark_filter` override. Desktop changes apply on restart. For the standalone executable, place `config/settings.json` beside `AirGesture.exe` to override the bundled settings. Rebuild the web app after changing settings. Invalid settings fall back to [bundled defaults](config/defaults.json). Set a binding to `null` to disable that action. Bindings are limited to actions supported by each profile.

Calibration is saved per profile in `~/.air-gesture-controller/calibration.json` on desktop and in the browser's local storage on the web. The guide records palm span, open and pinch baselines and swipe speeds. It updates the pinch thresholds after successful calibration.

## Compatibility and privacy

| Platform | Control support | Requirements |
| --- | --- | --- |
| Windows | Core Audio volume and mute, media keys, focused slides and game input | Camera consent and a normal desktop session |
| macOS | Music or Spotify through AppleScript, system volume, focused input | Camera and OS Accessibility consent for input automation |
| Linux X11 | MPRIS through `playerctl`, volume through `pactl`, focused input | `playerctl`, `pactl` and `xdotool` for title matching |
| Linux Wayland | MPRIS and volume where the tools are available | Focused input is unavailable in this build |
| Browser | In-page audio, slides and game | Camera consent, HTTPS or localhost, WebAssembly and OffscreenCanvas |

The Windows build and source were tested on Windows 11 build 26200, Python 3.12.6 and Node 24.22.1. The updated browser build passed replay tests and bundling. Its live browser UI and vision fallback still need on-device verification, along with macOS and Linux execution.

For the latest fixes, measured results and remaining manual checks, see [the engineering report](docs/engineering-report.md). Desktop logs are written to `~/.air-gesture-controller/logs/controller.log`.

Camera frames are processed locally. The application does not upload or save raw video. Optional `--record` writes timestamped landmarks to a local JSONL file. Landmarks may still reveal movement patterns, so review them before sharing. Browser audio files remain on the device. The optional browser-to-desktop bridge is not included.

## Replay and measurement

```powershell
.\.venv\Scripts\python.exe -m pytest -q
.\.venv\Scripts\ruff.exe check src tests scripts
.\.venv\Scripts\mypy.exe src/gesture_ctrl
npm.cmd test --prefix web
.\.venv\Scripts\air-gesture.exe --record desk-session.jsonl --events desk-events.jsonl
.\.venv\Scripts\air-gesture.exe --replay desk-session.jsonl
.\.venv\Scripts\air-gesture.exe --metrics desk-metrics.json --run-seconds 1200
```

Recording and metrics files must be new paths. Replay never sends desktop actions. The twelve named acceptance scenarios in `tests/qa/` use **synthetic** coordinates and runtime checks. Additional tests cover aspect ratios, jitter, camera failure, timestamps and model loading. Generate the acceptance streams again with `python -m scripts.generate_qa_suite`. Earlier regression fixtures remain in `tests/fixtures/`. The metrics command records aggregate performance and event counts, without video. False positives require an observer to label unintended events. Install the check tools with `python -m pip install -e ".[dev,tray]"` in the virtual environment.

### Measured performance

The following measurements are from the included [blank-frame benchmark](benchmarks/blank-frame.json). They measure CPU model inference on 300 synthetic 640 × 480 RGB frames after warm-up.

| Machine | Inference FPS | Mean / p95 inference | Process CPU | Camera FPS | End-to-end latency | False positives, 5 min |
| --- | ---: | ---: | ---: | --- | --- | --- |
| Intel Core i5-10400, Windows 11 | 79.54 | 12.57 / 12.98 ms | 102.7% of one core | Not measured | Not measured | Not measured |

The [30-second demonstration](demo/air-gesture-replay.mp4) uses synthetic replay and mock targets. It illustrates the HUD and gesture events. Real webcam accuracy, thermal behavior and physical latency still require a desk test. See the [acceptance checklist](docs/acceptance.md) and [architecture and delivery gates](docs/architecture.md).

## Build and release

```powershell
.\.venv\Scripts\python.exe -m pip install -e ".[build,tray]"
.\.venv\Scripts\python.exe scripts\create_icons.py
.\.venv\Scripts\python.exe scripts\package_desktop.py
npm.cmd ci --prefix web
npm.cmd run build --prefix web
.\.venv\Scripts\python.exe scripts\package_release.py
```

The desktop build targets the operating system on which it runs. The release script creates a static web archive and a checksum manifest. The bundled model comes from the [official MediaPipe model distribution](https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task). The task APIs are documented in the [MediaPipe Hand Landmarker guide](https://ai.google.dev/edge/mediapipe/solutions/vision/hand_landmarker).

## Project map

| Location | Purpose |
| --- | --- |
| `src/gesture_ctrl/` | Desktop capture, vision, processing, gesture engine, actions, calibration and UI |
| `web/src/` | Browser worker, gesture engine, in-page targets and studio UI |
| `config/` | Editable settings and bundled fallback defaults |
| `models/` | Local hand landmark model |
| `tests/fixtures/` | Compressed synthetic landmark replays |
| `scripts/` | Model setup, packaging, benchmarks, fixture and demo generation |
| `release/` | Windows executable, static web archive and checksums |

## Troubleshooting

| Symptom | What to check |
| --- | --- |
| Camera unavailable | Check camera consent, camera selection and whether another app is using it. The desktop app retries after disconnection. |
| Hand is visible but inactive | Move the palm into the box, hold it open steadily for one second and check the pause indicator. |
| Gestures appear backward | The preview and inference are mirrored together. Move your physical hand right and check that it moves right on screen. |
| Slides do not move | Set the target title and focus the intended window. On macOS, the OS may require Accessibility consent. Wayland focused input is unavailable. |
| Volume or media actions fail | Check the displayed action error and the selected player. Linux requires its media and volume tools to be installed. |
| Tracking jitters | Add front lighting, avoid bright backgrounds and recalibrate at your normal distance. |
| Browser model will not load | Check that the complete `web/dist` folder is served from one origin and run the local vision check. |
