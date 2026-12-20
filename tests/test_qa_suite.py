"""Acceptance scenarios with the same numeric fixtures used by the web tests."""

import gzip
import json
from collections import Counter

import pytest

from gesture_ctrl.config import ROOT, load_settings
from gesture_ctrl.engine import GestureEngine
from gesture_ctrl.ownership import HandOwnership

QA = ROOT / "tests" / "qa"
CASES = json.loads((QA / "manifest.json").read_text(encoding="utf-8"))


@pytest.mark.parametrize("case", CASES, ids=lambda c: c["id"] + " " + c["name"])
def test_acceptance(case):
    settings = load_settings()
    engine = GestureEngine(settings, case["profile"])
    owner = HandOwnership(
        settings["zone"],
        settings["gestures"]["dropout_frames"],
        settings["gestures"]["ownership_lock_ms"],
    )
    events = []
    with gzip.open(QA / case["file"], "rt", encoding="utf-8") as stream:
        for line in stream:
            f = json.loads(line)
            points = owner.select(
                f["points"], f["timestamp_ms"], f["width"], f["height"]
            )
            events.extend(
                engine.update(points, f["timestamp_ms"], f["width"], f["height"])
            )
    counts = Counter(e["type"] for e in events)
    if case["check"] == "volume":
        volume = [e for e in events if e["type"] == "volume"]
        assert len(volume) >= 5
        assert all(
            b["timestamp_ms"] - a["timestamp_ms"]
            >= settings["gestures"]["axis_interval_ms"]
            for a, b in zip(volume, volume[1:])
        )
        assert all(a["value"] <= b["value"] for a, b in zip(volume, volume[1:]))
        assert all(
            abs(a["value"] - b["value"]) >= settings["gestures"]["axis_deadband"] - 1e-9
            for a, b in zip(volume, volume[1:])
        )
        assert set(counts) <= {"volume", "volume_end"}
    elif case["check"] == "dropout":
        assert not engine.awake
        assert counts.pop("steer", 0) >= 1
        assert counts.pop("steer_end", 0) >= 1
    assert (
        dict(counts) == case["expected"]
        if case["check"] != "volume"
        else counts["volume_end"] == 1
    )
