"""Generate the twelve named acceptance scenarios for both engines."""

import gzip
import json
from pathlib import Path

from scripts.generate_fixtures import Sequence

ROOT = Path(__file__).resolve().parents[1] / "tests" / "qa"


def main():
    ROOT.mkdir(parents=True, exist_ok=True)
    cases = []

    def add(number, name, sequence, expected, profile="music", check=None):
        filename = f"QA-{number:02}.jsonl.gz"
        data = "".join(
            json.dumps(f, separators=(",", ":")) + "\n" for f in sequence.frames
        ).encode()
        with (
            (ROOT / filename).open("wb") as raw,
            gzip.GzipFile(filename="", mode="wb", fileobj=raw, mtime=0) as stream,
        ):
            stream.write(data)
        cases.append(
            dict(
                id=f"QA-{number:02}",
                name=name,
                file=filename,
                profile=profile,
                expected=expected,
                check=check,
            )
        )

    s = Sequence().wake()
    for scale in (0.68, 1, 1.35):
        s.add(12, "pinch", scale=scale).add(35, "open", scale=scale)
    add(1, "Distance invariance", s, {"play_pause": 3})

    s = Sequence()
    for aspect, width, height in ((4 / 3, 640, 480), (16 / 9, 1280, 720)):
        start = len(s.frames)
        s.add(42, aspect=aspect).add(8, "point", aspect=aspect).add(
            12, "pinch", aspect=aspect
        ).add(35, "open", aspect=aspect)
        for frame in s.frames[start:]:
            frame.update(width=width, height=height)
        s.add(6, None)
    add(2, "Aspect ratio invariance", s, {"play_pause": 2}, check="aspect")

    import math

    s = Sequence().wake().add(12, "pinch", ratio=0.22)
    for i in range(90):
        s.add(1, "pinch", ratio=0.32 + 0.025 * math.sin(2 * i))
    s.add(15, "open")
    add(3, "Hysteresis hover", s, {"volume": 1, "volume_end": 1})

    s = (
        Sequence()
        .wake()
        .add(9, "open", x=0.5, end_x=0.72)
        .add(9, "open", x=0.72, end_x=0.5)
        .add(38)
    )
    add(4, "Wave and fast retraction", s, {"next": 1})

    import math

    s = Sequence()
    for i in range(61):
        x, y = 0.5 + 0.13 * math.sin(i), 0.65 + 0.08 * math.cos(i)
        s.add(6, "open", x=x, y=y).add(24, "point" if i % 2 else "two", x=x, y=y)
    add(5, "Conversational motion", s, {})

    s = Sequence().add(42, y=0.78).add(8, "point", y=0.78).add(20, "pinch", y=0.78)
    s.add(28, "pinch", y=0.78, end_y=0.45).add(12, "pinch", y=0.45).add(
        16, "open", y=0.45
    )
    add(6, "Pinch slide volume", s, {"volume_end": 1}, check="volume")

    s = (
        Sequence()
        .wake()
        .add(10, "pinch")
        .add(6, None)
        .add(20, "open", x=0.74)
        .add(10, "point", x=0.74)
    )
    add(7, "Mid-gesture dropout", s, {"jump_down": 1, "jump_up": 1}, "game", "dropout")

    s = Sequence().wake().add(12, "point").add(12, "open", x=0.23).add(12, "point")
    add(8, "Background hand crossing", s, {})

    s = (
        Sequence()
        .wake()
        .add(6, None)
        .add(450, None)
        .add(80, "point", x=0.48, jitter=0.018)
    )
    add(9, "Low-light rejected frames", s, {})

    s = (
        Sequence()
        .wake()
        .add(90, "fist", x=0.92)
        .add(90, "pinch", y=0.18)
        .add(15, "point")
    )
    add(10, "Out-of-zone reach", s, {})

    s = (
        Sequence()
        .wake()
        .add(8, "fist")
        .add(20, "point")
        .add(36, "fist")
        .add(20, "point")
    )
    add(11, "Short and sustained fist", s, {"mute": 1})

    s = Sequence().add(6, None)
    add(12, "Runtime fault recovery", s, {}, check="runtime")
    (ROOT / "manifest.json").write_text(
        json.dumps(cases, indent=2) + "\n", encoding="utf-8"
    )


if __name__ == "__main__":
    main()
