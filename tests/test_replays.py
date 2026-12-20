import gzip
import json
from collections import Counter

import pytest

from gesture_ctrl.calibration import Calibration
from gesture_ctrl.config import ROOT, load_calibration, load_settings, save_calibration
from gesture_ctrl.engine import GestureEngine
from gesture_ctrl.features import extract
from gesture_ctrl.filters import OneEuro
from gesture_ctrl.ownership import HandOwnership
from scripts.generate_fixtures import hand

FIXTURES = ROOT / "tests" / "fixtures"
CASES = json.loads((FIXTURES / "manifest.json").read_text(encoding="utf-8"))


@pytest.mark.parametrize("case", CASES, ids=lambda c: c["id"])
def test_replay(case):
    settings = load_settings()
    engine = GestureEngine(settings, case["profile"])
    owner = HandOwnership(settings["zone"], settings["gestures"]["dropout_frames"])
    events = []
    with gzip.open(FIXTURES / case["file"], "rt", encoding="utf-8") as stream:
        for line in stream:
            frame = json.loads(line)
            t, w, h = frame["timestamp_ms"], frame["width"], frame["height"]
            points = owner.select(frame["points"], t, w, h)
            events.extend(engine.update(points, t, w, h))
    counts = Counter(e["type"] for e in events)
    for kind, expected in case["expected"].items():
        assert counts[kind] == expected, counts
    allowed = set(case["expected"])
    if case.get("check") == "volume":
        allowed.update(("volume", "volume_end"))
        volume = [e for e in events if e["type"] == "volume"]
        assert len(volume) >= 5
        assert all(0 <= e["value"] <= 1 for e in volume)
        assert all(
            b["timestamp_ms"] - a["timestamp_ms"] >= 60
            for a, b in zip(volume, volume[1:])
        )
        values = [e["value"] for e in volume]
        assert max(values) - min(values) > 0.35
        assert counts["volume_end"] == 1
    if case.get("check") == "dropout":
        allowed.update(("steer", "steer_end"))
        types = [e["type"] for e in events]
        assert types.index("jump_down") < types.index("jump_up")
        assert not engine.awake
    if case.get("check") == "hover":
        assert counts["play_pause"] == 0
    assert set(counts) <= allowed, counts


def test_scale_and_aspect_invariance():
    for aspect in (4 / 3, 16 / 9):
        for scale in (0.68, 1, 1.35):
            f = extract(hand("pinch", scale=scale, aspect=aspect), aspect * 480, 480)
            assert f["pinch"] == pytest.approx(0.12, abs=0.001)
            assert f["palm"] == pytest.approx(0.09 * scale, abs=0.001)


def test_filter_time_reset():
    f = OneEuro()
    assert f.update(0, 0) == 0
    assert 0 < f.update(1, 33) < 1
    assert f.update(8, 1000) == 8
    assert f.update(3, 1000) == 3


def test_wake_with_small_tracking_jitter():
    import random

    rng = random.Random(123)
    engine = GestureEngine(load_settings())
    for t in range(0, 2300, 33):
        points = hand(
            "open",
            x=0.5 + rng.uniform(-0.008, 0.008),
            y=0.67 + rng.uniform(-0.008, 0.008),
            jitter=0.0005,
            rng=rng,
        )
        engine.update(points, t, 640, 480)
    assert engine.awake


def test_moving_open_hand_does_not_wake():
    import math

    engine = GestureEngine(load_settings())
    for t in range(0, 2300, 33):
        engine.update(hand("open", x=0.5 + 0.14 * math.sin(t / 100)), t, 640, 480)
    assert not engine.awake


def test_calibration_persistence(tmp_path):
    path = tmp_path / "calibration.json"
    save_calibration("music", {"pinch_engage": 0.25, "pinch_release": 0.34}, path)
    save_calibration("slides", {"pinch_engage": 0.2, "pinch_release": 0.3}, path)
    assert set(load_calibration(path)) == {"music", "slides"}


def test_calibration_requires_swipes():
    cal = Calibration()
    settings = load_settings()
    open_hand = extract(hand("open"), 640, 480)
    for t in range(0, 4500, 33):
        cal.update(open_hand, t, settings["zone"])
    assert not cal.done


def test_calibration_completes_with_valid_baselines():
    cal, settings, t = Calibration(), load_settings(), 0
    for step in range(5):
        for i in range(32):
            x = 0.5
            if step in (3, 4):
                x += (1 if step == 3 else -1) * 0.2 * min(1, i / 9)
            f = extract(hand("pinch" if step == 2 else "open", x=x), 640, 480)
            cal.update(f, t, settings["zone"])
            t += 33
    assert cal.done
    assert 0 < cal.values["pinch_engage"] < cal.values["pinch_release"] < 1
    assert cal.values["wave_speed_right"] >= 1.5


def test_owner_keeps_primary_during_crossing():
    owner = HandOwnership(load_settings()["zone"])
    primary, background = hand("open"), hand("open", x=0.24)
    assert owner.select(primary, 0, 640, 480) is not None
    for t in range(33, 430, 33):
        assert owner.select(background, t, 640, 480) is None
    assert owner.select(primary, 450, 640, 480) is not None


@pytest.mark.parametrize(
    "case", [c for c in CASES if c.get("profiles")], ids=lambda c: c["id"]
)
def test_conversation_and_reaching_in_all_profiles(case):
    settings = load_settings()
    for profile in case["profiles"]:
        engine, owner = (
            GestureEngine(settings, profile),
            HandOwnership(settings["zone"]),
        )
        with gzip.open(FIXTURES / case["file"], "rt", encoding="utf-8") as stream:
            for line in stream:
                f = json.loads(line)
                p = owner.select(
                    f["points"], f["timestamp_ms"], f["width"], f["height"]
                )
                events = engine.update(p, f["timestamp_ms"], f["width"], f["height"])
                if case["id"] == "QA-04":
                    assert not events
                elif 50 * 33 <= f["timestamp_ms"] < 230 * 33:
                    assert all(e["phase"] == "end" for e in events)


def test_invalid_settings_fall_back(tmp_path):
    invalid = tmp_path / "settings.json"
    invalid.write_text('{"zone": {"left": 2}}', encoding="utf-8")
    assert load_settings(invalid) == load_settings()


def test_capture_resizes_driver_override():
    import numpy as np

    from gesture_ctrl.capture import fit_frame

    frame = np.zeros((1080, 1920, 3), dtype=np.uint8)
    assert fit_frame(frame, 640, 480).shape == (480, 640, 3)
    assert fit_frame(frame, 1280, 720).shape == (720, 1280, 3)
