"""Startup, asset and camera recovery checks without a physical camera."""

import shutil

import cv2
import numpy as np
import pytest

from gesture_ctrl.actions import DesktopActions
from gesture_ctrl.capture import Camera
from gesture_ctrl.config import ROOT, load_settings
from gesture_ctrl.engine import GestureEngine
from gesture_ctrl.features import extract
from gesture_ctrl.model import read_model
from gesture_ctrl.vision import FrameClock
from scripts.generate_fixtures import hand


def test_aspect_ratio_circular_pinch():
    a = extract(hand("pinch", aspect=4 / 3), 640, 480)
    b = extract(hand("pinch", aspect=16 / 9), 1280, 720)
    assert a["pinch"] == pytest.approx(b["pinch"], abs=0.001)
    assert a["palm"] == pytest.approx(b["palm"], abs=0.001)


def test_unicode_model_and_invalid_bundle(tmp_path):
    directory = tmp_path / "模型 with spaces"
    directory.mkdir()
    model = directory / "hand.task"
    shutil.copyfile(ROOT / "models" / "hand_landmarker.task", model)
    assert len(read_model(model)) > 1_000_000
    model.write_bytes(b"incomplete")
    with pytest.raises(ValueError, match="incomplete"):
        read_model(model)
    with pytest.raises(FileNotFoundError):
        read_model(directory / "missing.task")


def test_qa12_clock_and_corrupt_settings(monkeypatch, tmp_path):
    import gesture_ctrl.vision as vision

    monkeypatch.setattr(vision.time, "monotonic_ns", lambda: 1000000)
    clock = FrameClock()
    assert [clock.tick() for _ in range(4)] == [1, 2, 3, 4]
    bad = tmp_path / "settings.json"
    bad.write_text("{broken", encoding="utf-8")
    assert load_settings(bad)["gestures"]["pinch_engage"] == 0.28


def test_camera_falls_back_and_releases(monkeypatch):
    instances = []

    class FakeCapture:
        def __init__(self, index, backend):
            self.backend, self.closed = backend, False
            instances.append(self)

        def isOpened(self):
            return self.backend != cv2.CAP_MSMF

        def set(self, *args):
            return True

        def read(self):
            return True, np.zeros((8, 8, 3), dtype=np.uint8)

        def release(self):
            self.closed = True

    monkeypatch.setattr(cv2, "VideoCapture", FakeCapture)
    monkeypatch.setattr("gesture_ctrl.capture.sys.platform", "win32")
    camera = Camera(0, 640, 480, 30)
    assert camera.open()
    assert instances[0].closed
    assert camera.read()[0]
    camera.close()
    assert instances[-1].closed


def test_missing_camera_releases_every_backend(monkeypatch):
    instances = []

    class Missing:
        def __init__(self, *args):
            self.closed = False
            instances.append(self)

        def isOpened(self):
            return False

        def release(self):
            self.closed = True

    monkeypatch.setattr(cv2, "VideoCapture", Missing)
    camera = Camera(999, 640, 480, 30)
    assert not camera.open()
    assert not camera.read()[0]
    assert all(c.closed for c in instances)


def test_profile_switch_applies_smoothing():
    settings = load_settings()
    engine = GestureEngine(settings)
    engine.set_profile("game")
    assert (
        engine.processor.landmarks.axes[0][0].min_cutoff
        == settings["profiles"]["game"]["landmark_filter"]["min_cutoff"]
    )
    engine.set_profile("music")
    assert (
        engine.processor.landmarks.axes[0][0].min_cutoff
        == settings["profiles"]["music"]["landmark_filter"]["min_cutoff"]
    )


def test_qa12_release_held_inputs_after_loss():
    class Keyboard:
        def __init__(self):
            self.released = []

        def release(self, key):
            self.released.append(key)

    actions = DesktopActions(enabled=True)
    keyboard = Keyboard()
    actions.keyboard = keyboard
    actions.held.update(("left", "space"))
    actions.direction, actions.jump_key = "left", "space"
    actions.release()
    assert set(keyboard.released) == {"left", "space"}
    assert not actions.held and actions.direction is None and actions.jump_key is None
