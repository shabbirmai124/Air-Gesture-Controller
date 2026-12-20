"""Fetch the official local hand model, or copy it from an offline mirror."""

import argparse
import hashlib
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
URL = "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task"
SHA256 = "fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", help="Local copy of the official model")
    parser.add_argument(
        "--output", type=Path, default=ROOT / "models" / "hand_landmarker.task"
    )
    args = parser.parse_args()
    if (
        args.output.exists()
        and hashlib.sha256(args.output.read_bytes()).hexdigest() == SHA256
    ):
        print(f"Model already present: {args.output}")
        return
    if args.source:
        data = Path(args.source).read_bytes()
    else:
        with urllib.request.urlopen(URL, timeout=60) as response:
            data = response.read()
    if hashlib.sha256(data).hexdigest() != SHA256:
        raise SystemExit("Model checksum did not match the expected file")
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_bytes(data)
    print(f"Saved {args.output} ({len(data)} bytes)")


if __name__ == "__main__":
    main()
