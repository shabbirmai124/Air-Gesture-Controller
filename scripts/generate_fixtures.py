"""Generate reproducible synthetic landmark replays. No camera or video is used."""

import gzip
import json
import math
import random
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "tests" / "fixtures"
BASE = [
    (0, 0.09),
    (-0.025, 0.055),
    (-0.055, 0.035),
    (-0.085, 0.02),
    (-0.11, 0.0),
    (-0.035, 0.005),
    (-0.045, -0.045),
    (-0.05, -0.07),
    (-0.05, -0.10),
    (0, 0),
    (0, -0.06),
    (0, -0.09),
    (0, -0.13),
    (0.03, 0.008),
    (0.04, -0.045),
    (0.045, -0.075),
    (0.05, -0.105),
    (0.055, 0.025),
    (0.07, -0.015),
    (0.075, -0.04),
    (0.08, -0.065),
]


def hand(
    pose="open", x=0.5, y=0.67, scale=1, ratio=0.12, jitter=0, rng=None, aspect=4 / 3
):
    points = list(BASE)
    if pose in ("fist", "point", "two"):
        keep = {"fist": 0, "point": 1, "two": 2}[pose]
        for n, (m, pip, dip, tip) in enumerate(
            ((5, 6, 7, 8), (9, 10, 11, 12), (13, 14, 15, 16), (17, 18, 19, 20))
        ):
            if n < keep:
                continue
            a, b = points[m]
            points[pip], points[dip], points[tip] = (
                (a, b - 0.025),
                (a + 0.018, b - 0.015),
                (a + 0.02, b + 0.014),
            )
        if pose == "fist":
            points[4] = (-0.02, 0.04)
    elif pose == "pinch":
        a, b = points[8]
        points[4] = (a + ratio * 0.09, b)
    noise = rng or random.Random(0)
    return [
        [
            round(x + (a * scale + noise.uniform(-jitter, jitter)) / aspect, 6),
            round(y + b * scale + noise.uniform(-jitter, jitter), 6),
            0,
        ]
        for a, b in points
    ]


class Sequence:
    def __init__(self):
        self.frames = []
        self.time = 0
        self.rng = random.Random(27)

    def add(self, n, pose="open", x=0.5, y=0.67, end_x=None, end_y=None, **kwargs):
        for i in range(n):
            a = i / max(1, n - 1)
            px = x if end_x is None else x + (end_x - x) * a
            py = y if end_y is None else y + (end_y - y) * a
            points = (
                None if pose is None else hand(pose, px, py, rng=self.rng, **kwargs)
            )
            self.frames.append(
                {
                    "timestamp_ms": self.time,
                    "width": 640,
                    "height": 480,
                    "points": points,
                }
            )
            self.time += 33
        return self

    def wake(self):
        return self.add(42).add(8, "point")


def main():
    ROOT.mkdir(parents=True, exist_ok=True)
    cases = []

    def case(id, name, seq, profile, expected, **extra):
        filename = id + ".jsonl.gz"
        data = "".join(
            json.dumps(f, separators=(",", ":")) + "\n" for f in seq.frames
        ).encode()
        with (ROOT / filename).open("wb") as raw:
            with gzip.GzipFile(filename="", mode="wb", fileobj=raw, mtime=0) as stream:
                stream.write(data)
        cases.append(
            dict(
                id=id,
                name=name,
                file=filename,
                profile=profile,
                expected=expected,
                **extra,
            )
        )

    s = Sequence().wake()
    for scale in (0.68, 1, 1.35):
        s.add(12, "pinch", scale=scale).add(35, "open", scale=scale)
    case("QA-01", "Pinch at three scales", s, "music", {"play_pause": 3})

    s = Sequence().wake().add(12, "pinch", ratio=0.22)
    for i in range(90):
        s.add(1, "pinch", ratio=0.32 + 0.025 * math.sin(i * 2))
    s.add(15, "open")
    case(
        "QA-02",
        "Pinch boundary hover",
        s,
        "music",
        {"volume": 1, "volume_end": 1},
        check="hover",
    )

    s = Sequence().wake()
    for i in range(20):
        end = 0.72 if i % 2 == 0 else 0.28
        s.add(9, "open", x=0.5, end_x=end).add(9, "open", x=end, end_x=0.5).add(
            38, "open"
        )
    case("QA-03", "Swipe and retraction", s, "music", {"next": 10, "previous": 10})

    s = Sequence()
    for i in range(60):
        x = 0.5 + 0.13 * math.sin(i)
        y = 0.65 + 0.08 * math.cos(i)
        s.add(6, "open", x=x, y=y).add(24, "point" if i % 2 else "two", x=x, y=y)
    case(
        "QA-04",
        "Conversational gestures inside the box",
        s,
        "music",
        {},
        profiles=["music", "slides", "game"],
    )

    s = (
        Sequence()
        .add(42, y=0.78)
        .add(8, "point", y=0.78)
        .add(20, "pinch", y=0.78)
        .add(28, "pinch", y=0.78, end_y=0.45)
        .add(12, "pinch", y=0.45)
        .add(28, "pinch", y=0.45, end_y=0.78)
        .add(16, "open", y=0.78)
    )
    case("QA-05", "Rate-limited volume slide", s, "music", {}, check="volume")

    s = (
        Sequence()
        .wake()
        .add(10, "pinch")
        .add(6, None)
        .add(20, "open", x=0.74)
        .add(10, "point", x=0.74)
    )
    case(
        "QA-06",
        "Tracking loss releases game hold",
        s,
        "game",
        {"jump_down": 1, "jump_up": 1},
        check="dropout",
    )

    s = Sequence().wake().add(12, "point").add(12, "open", x=0.23).add(12, "point")
    case("QA-07", "Background hand jump", s, "music", {}, check="ownership")

    s = (
        Sequence()
        .wake()
        .add(450, None)
        .add(80, "point", x=0.48, jitter=0.018)
        .add(20, "point")
    )
    case("QA-08", "Rejected blur and noisy landmarks", s, "music", {})

    s = (
        Sequence()
        .wake()
        .add(90, "fist", x=0.92)
        .add(90, "pinch", y=0.18)
        .add(15, "point")
    )
    case(
        "QA-09",
        "Out-of-zone reaching",
        s,
        "music",
        {},
        profiles=["music", "slides", "game"],
    )

    s = (
        Sequence()
        .wake()
        .add(8, "fist")
        .add(20, "point")
        .add(36, "fist")
        .add(20, "point")
    )
    case("QA-10", "Brief and sustained fist", s, "music", {"mute": 1})

    (ROOT / "manifest.json").write_text(
        json.dumps(cases, indent=2) + "\n", encoding="utf-8"
    )
    print(f"Generated {len(cases)} synthetic replays in {ROOT}")


if __name__ == "__main__":
    main()
