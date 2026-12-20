# Proof-of-working report

## Configuration

The six fields in the attachment were blank. This repair uses the existing project and these defaults.

| Field | Selected value |
| --- | --- |
| Execution | Audit and repair existing project |
| Stack | Python desktop and JavaScript browser studio |
| OS | Windows 11 x86-64 |
| Runtime | Python 3.12 and Chrome/Edge |
| Controls | Music, slides and game |
| Webcam | Camera 0, 640 × 480 requested at 30 FPS |

The optional browser-to-desktop bridge is outside this selection. The installed environment reported Python 3.12.6, Node 24.22.1, MediaPipe 1.5.0, OpenCV 4.12.0.88, NumPy 2.2.6 and Pycaw 20240210. `pip check` reported no broken requirements.

## Directory map

```text
config/                 Settings, defaults and profile smoothing
models/                 Local hand model
src/gesture_ctrl/       Capture, vision, records, processing, gestures, actions, UI
tests/qa/               Twelve named acceptance fixtures and manifest
tests/fixtures/         Earlier regression fixtures
tests/                  Runtime and replay tests
web/src/                Studio, worker, vision fallback and gesture engine
web/public/             Static interface assets
web/scripts/            Build and settings validation
web/tests/              Browser-engine tests
scripts/                Preflight, model setup, fixture generation, packaging
benchmarks/             Measured reports
release/                Windows executable, web archive and checksums
docs/                   Architecture, acceptance and this report
demo/                   Synthetic demonstration
```

## Verification

The following commands were run in the project directory. Use the virtual environment executables shown in the README on Windows.

| Command | Result |
| --- | --- |
| `python scripts/preflight.py` | Passed environment and package checks |
| `python -m pip check` | No broken requirements |
| `ruff check src tests scripts` | Passed |
| `mypy src/gesture_ctrl` | Passed, including untyped function bodies |
| `python -m pytest -q` | 41 passed |
| `npm.cmd test --prefix web` | 26 passed |
| `npm.cmd run build --prefix web` | Passed |
| `python scripts/package_desktop.py` | Windows executable built |
| `AirGesture.exe --self-test --self-test-output …` | Exit 0, model and audio endpoint available |
| `AirGesture.exe --tray --skip-calibration --run-seconds 4 --metrics …` | Exit 0, live camera processed 29.78 FPS in the rebuilt app |

The rebuilt app's [camera report](../benchmarks/qa-build-camera.json) measured 10.15 ms mean capture-delivery-to-dispatch time. The [self-test](../benchmarks/qa-build-self-test.json) passed. A source preview run measured 29.67 active FPS and 9.1 ms mean in [this report](../benchmarks/camera-final.json). These short runs exclude physical sensor delay. The startup guide opened and closed in a source smoke test. Model inference also passed from a temporary Unicode path.

Both engines now run the twelve named scenarios in `tests/qa/`. Regenerate them with `python -m scripts.generate_qa_suite`. QA-12 combines a tracking fixture with separate runtime tests for clocks, invalid settings, missing cameras and held-input release. The low-light fixture represents rejected observations, and the conversational and multi-person fixtures approximate real scenes with coordinates. Physical distance and false-positive rates remain unmeasured.

## Functional defect checklist

| Item | Handling and verification |
| --- | --- |
| 1. Modern API | Tasks VIDEO used in both runtimes; desktop model smoke passed. |
| 2. Model availability | Model checksum and binary checks; web build passed. Live browser asset loading remains unverified here. |
| 3. Unicode paths | Python loads model bytes; Unicode inference smoke passed. |
| 4. Dependencies | Preflight and package checks passed on Windows x64. Other platforms remain untested. |
| 5. Timestamps | Monotonic frame clocks and duplicate-clock regression test. |
| 6. Mirroring | One mirror before inference; physical direction needs confirmation. |
| 7. Color | RGB for inference and BGR for the desktop preview; live loop passed. |
| 8. Aspect ratio | QA-02 compares 4:3 and 16:9. |
| 9. Distance | QA-01 tests three simulated palm scales. |
| 10. Pinch chatter | QA-03 exercises hysteresis. |
| 11. Retraction | QA-04 checks a right swipe and return. |
| 12. Dropout | QA-07 checks release and re-entry. |
| 13. Held input | Release on loss, pause, exit and handled signals, with a mock-key test. No bridge is included. Forced process termination cannot guarantee cleanup. |
| 14. OS actions | Focus checks and visible errors. macOS accessibility preflight added. Wayland focused input remains unavailable. Real target playback and slides need testing. |
| 15. Resources | Latest-frame capture, bounded histories and explicit cleanup. Long thermal soak remains untested. |
| 16. Configuration | Validated settings fall back to bundled defaults; malformed file test passed. |
| 17. Camera loss | Camera backend fallback and reconnect; missing-device mock passed. Physical unplug remains untested. |
| 18. Browser lifecycle | GPU/CPU and main-thread fallback plus hidden-tab pause are implemented. Live browser behavior remains unverified in this session. |

## Run now

Open `release/AirGesture.exe`, choose a profile, and select **Start camera**. Practice mode is the default. For desktop actions, enable them in the startup guide. Slides and games require the title of the intended foreground window.

For source development from PowerShell in this folder

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -e ".[dev,tray,build]"
.\.venv\Scripts\python.exe scripts\preflight.py
.\.venv\Scripts\python.exe -m gesture_ctrl.main
```

For the browser studio

```powershell
npm.cmd ci --prefix web
npm.cmd run dev --prefix web
```

Open `http://127.0.0.1:5173/`. Allow camera access when prompted. Browser targets run inside the studio. Windows requires camera access for desktop apps. macOS requires camera and Accessibility consent for focused input. Linux needs the media tools described in the README. Wayland focused input is unavailable.

## Two-minute physical check

1. Hold an open palm in the box for one second. Pinch and release once. Confirm the practice player changes state once.
2. Swipe right and return to center. Confirm only one next event. Repeat left, then hold a fist for one second.
3. Hold a pinch and move vertically. Check the volume meter. Remove the hand and check that control sleeps.
4. Enable desktop control and check the intended player or focused slide window. Confirm the pause shortcut releases held inputs.
5. In Chrome or Edge, run the local model check, start the camera, then hide the tab and confirm the studio pauses.

Physical gesture accuracy, audible playback, live browser behavior, macOS/Linux execution and a 20-minute thermal soak remain unverified. Frames are processed locally and are not saved by the application.
