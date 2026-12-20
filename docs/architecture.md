# Architecture

## Data flow

1. Capture produces a mirrored RGB `FramePacket` with dimensions and a strictly increasing millisecond timestamp.
2. MediaPipe returns a `HandObservation` with normalized and world landmarks, handedness and its confidence score. The ownership guard rejects abrupt changes before processing.
3. `SignalProcessor` corrects aspect ratio, filters landmarks and pinch ratio, measures palm-relative geometry and produces a `FeatureVector` with five extension flags, velocity and a reset marker.
4. The gesture engine applies the active zone, wake hold, hysteresis, cooldown and swipe retraction checks. Events carry a timestamp, profile, gesture, phase and confidence.
5. The dispatcher resolves profile bindings and sends supported actions to the desktop adapter or in-page target. Cleanup events release held inputs and pointer or steering state.

The browser implements the same behavior in JavaScript. Its worker owns model inference and receives at most one frame at a time. New frames are dropped while inference is busy. The UI and target adapters stay on the main thread.

## State and failure behavior

An open palm held steadily wakes the controller. A short pinch is confirmed on release. A longer pinch controls volume. Swipes require a return to center and a settled hand before re-arming. A sustained fist toggles mute. Loss of tracking releases outputs immediately and clears filter state after the configured frame count.

The ownership guard uses location and scale continuity. It does not identify people. A single tracked candidate can disappear behind another hand, which may require the user to wake the controller again.

## Delivery gates

| Phase | Evidence available | Remaining check |
| --- | --- | --- |
| Foundation | Model self-tests, monotonic clock and overlay implementation | Real camera FPS and skeleton stability |
| Gesture logic | Ten deterministic replay scenarios in both engines | Three real sitting distances |
| Actions | Profile adapters and Windows audio endpoint read | Real player, slide and game control |
| Calibration and QA | Calibration tests, replay fixtures and metrics capture | Five-minute false-positive test and 20-minute soak |
| Release | Windows executable, web archive, checksums and browser model test | Clean-account onboarding and signed distribution |

See [acceptance.md](acceptance.md) for the physical test procedure.
