"""Measure camera delivery rates without storing or displaying frames."""

import argparse
import json
import time

import cv2


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--camera", type=int, default=0)
    parser.add_argument("--seconds", type=float, default=3)
    args = parser.parse_args()
    if args.seconds <= 0:
        parser.error("seconds must be positive")
    results = []
    for name, backend in [
        ("DirectShow", cv2.CAP_DSHOW),
        ("Media Foundation", cv2.CAP_MSMF),
        ("Auto", cv2.CAP_ANY),
    ]:
        cap = cv2.VideoCapture(args.camera, backend)
        count = 0
        try:
            if not cap.isOpened():
                results.append(dict(backend=name, opened=False))
                continue
            cap.set(cv2.CAP_PROP_FRAME_WIDTH, 640)
            cap.set(cv2.CAP_PROP_FRAME_HEIGHT, 480)
            cap.set(cv2.CAP_PROP_FPS, 30)
            start = time.monotonic()
            while time.monotonic() - start < args.seconds:
                ok, frame = cap.read()
                if not ok or frame is None:
                    break
                count += 1
            elapsed = time.monotonic() - start
            results.append(
                dict(
                    backend=name,
                    opened=True,
                    frames=count,
                    fps=round(count / elapsed, 2),
                )
            )
        finally:
            cap.release()
    print(json.dumps(results, indent=2))


if __name__ == "__main__":
    main()
