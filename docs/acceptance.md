# Acceptance checklist

## Automated checks

Run the Python and browser replay suites from the README. Both use the same ten synthetic fixtures. They cover scale changes, boundary hover, 20 swipes with retraction, out-of-zone conversation, volume rate limiting, tracking loss, background hand jumps, noisy or rejected frames, reaching and fist holds.

The local vision self-test loads the real model on a blank frame. It does not validate a camera, real hand detection, system actions or thermals.

## Desk validation

1. Start in practice mode. Confirm the preview is mirrored, the skeleton follows your hand and the camera holds at least 25 FPS.
2. Complete calibration. Test ten pinch taps at each of approximately 45, 75 and 110 cm. Record successes and misses. The target is at least 95% accuracy.
3. Perform 20 alternating swipes, returning to center and settling each time. Count exactly 20 changes and no reverse-bounce changes.
4. Run a five-minute desk test while typing, drinking and talking. Record unintended events from the event log. The target is zero.
5. Have another person walk behind the active user. Check for stolen gestures or jumps. Single-hand tracking and spatial continuity reduce jumps but cannot establish identity.
6. Unplug or cover the camera during a hold. Check that held input releases, the app resumes after reconnection and a new wake hold is required after sustained loss.
7. Run a 20-minute session with `--metrics desk-metrics.json --run-seconds 1200`. Review FPS, CPU, RSS and latency. Observe temperature and throttling separately. The reported latency starts when a camera read returns and does not include physical camera or display delay.
8. Enable one real target. Verify playback, volume and slide focus as appropriate. Test emergency pause, profile switching and shutdown while holding a gesture.
9. On a clean account or second machine, open the packaged app, finish calibration and practice within three minutes. Record the result and exact OS version.

## Release evidence

The included video is a synthetic demonstration. For real-world release evidence, capture the HUD beside a real player, slide deck and game for 30 seconds after completing the desk checks. Avoid recording the webcam feed unless the participants agree to the recording.

## Limits

The physical desk checks, clean-account installation, thermal soak and real-target control require a person and hardware. Their results are currently unverified. The model's handedness confidence is reported as a confidence proxy in events. MediaPipe's internal detection and presence gates are configured separately.
