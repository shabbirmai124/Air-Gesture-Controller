"""Render a 30-second, clearly labeled synthetic gesture replay demonstration."""

import cv2
import numpy as np
from generate_fixtures import Sequence

from gesture_ctrl.config import ROOT, load_settings
from gesture_ctrl.engine import GestureEngine
from gesture_ctrl.overlay import CONNECTIONS
from gesture_ctrl.ownership import HandOwnership

OUT = ROOT / "demo" / "air-gesture-replay.mp4"
OUT.parent.mkdir(exist_ok=True)
writer = cv2.VideoWriter(str(OUT), cv2.VideoWriter_fourcc(*"mp4v"), 30, (1280, 720))
if not writer.isOpened():
    raise RuntimeError("MP4 encoder is unavailable")

sequences = {}
sequences["music"] = (
    Sequence()
    .wake()
    .add(15, "pinch")
    .add(23, "open")
    .add(20, "pinch", y=0.67)
    .add(45, "pinch", y=0.67, end_y=0.43)
    .add(18, "open", y=0.43)
    .add(15, "open", y=0.43, end_y=0.67)
    .add(9, "open", x=0.5, end_x=0.72)
    .add(9, "open", x=0.72, end_x=0.5)
    .add(32, "open")
    .add(37, "fist")
    .add(30, "point")
)
sequences["slides"] = (
    Sequence()
    .wake()
    .add(35, "point", x=0.5, end_x=0.68)
    .add(30, "point", x=0.68, end_x=0.5)
    .add(10, "open")
    .add(9, "open", x=0.5, end_x=0.72)
    .add(9, "open", x=0.72, end_x=0.5)
    .add(38, "point", x=0.5, end_x=0.68)
    .add(30, "point", x=0.68, end_x=0.4)
    .add(40, "point", x=0.4)
)
sequences["game"] = (
    Sequence()
    .wake()
    .add(45, "point", x=0.5, end_x=0.75)
    .add(15, "pinch", x=0.75)
    .add(40, "point", x=0.75, end_x=0.3)
    .add(20, "point", x=0.3)
    .add(15, "pinch", x=0.3)
    .add(42, "two", x=0.3, end_x=0.5)
    .add(15, "two", y=0.67, end_y=0.44)
    .add(30, "point", y=0.44, end_y=0.67)
    .add(40, "point", x=0.5, end_x=0.65)
)


def text(frame, value, x, y, size=0.65, color=(228, 239, 229), thickness=1):
    cv2.putText(
        frame,
        str(value),
        (x, y),
        cv2.FONT_HERSHEY_SIMPLEX,
        size,
        color,
        thickness,
        cv2.LINE_AA,
    )


settings = load_settings()
try:
    for profile, sequence in sequences.items():
        engine = GestureEngine(settings, profile)
        owner = HandOwnership(settings["zone"])
        slide, playing, volume, steer, last, last_time = (
            1,
            False,
            0.5,
            0,
            "Waiting",
            -1000,
        )
        jump_y = jump_v = 0
        for i in range(300):
            source = sequence.frames[min(i, len(sequence.frames) - 1)]
            t = i * 1000 / 30
            points = owner.select(source["points"], t, 640, 480)
            events = engine.update(points, t)
            for event in events:
                kind = event["type"]
                if kind == "play_pause":
                    playing = not playing
                if kind == "volume":
                    volume = event["value"]
                if kind == "next":
                    slide = slide % 3 + 1
                if kind == "previous":
                    slide = (slide - 2) % 3 + 1
                if kind == "steer":
                    steer = event["value"]
                if kind == "jump_down" and jump_y == 0:
                    jump_v = 1.9
                if kind == "boost":
                    jump_v = 2.5
                if event.get("phase") == "start":
                    last, last_time = event["gesture"], t
            jump_v -= 4.7 / 30
            jump_y = max(0, min(0.75, jump_y + jump_v / 30))
            if jump_y == 0 and jump_v < 0:
                jump_v = 0
            f = np.full((720, 1280, 3), (21, 29, 24), dtype=np.uint8)
            text(f, "AIR GESTURE STUDIO", 35, 43, 0.8, (130, 230, 185), 2)
            text(
                f,
                "SYNTHETIC REPLAY  |  " + profile.upper(),
                35,
                78,
                0.55,
                (180, 196, 181),
            )
            cv2.rectangle(f, (34, 102), (843, 691), (38, 53, 43), -1)
            for x in range(35, 844, 28):
                cv2.line(f, (x, 103), (x, 690), (43, 59, 48), 1)
            for y in range(103, 692, 28):
                cv2.line(f, (35, y), (842, y), (43, 59, 48), 1)

            def pixel(p):
                return (35 + round(p[0] * 807), 103 + round(p[1] * 587))

            z = settings["zone"]
            cv2.rectangle(
                f,
                pixel((z["left"], z["top"])),
                pixel((z["right"], z["bottom"])),
                (125, 215, 148),
                2,
                cv2.LINE_AA,
            )
            if points:
                for a, b in CONNECTIONS:
                    cv2.line(
                        f,
                        pixel(points[a]),
                        pixel(points[b]),
                        (155, 231, 180),
                        3,
                        cv2.LINE_AA,
                    )
                for p in points:
                    cv2.circle(f, pixel(p), 5, (230, 245, 230), -1, cv2.LINE_AA)
            state = "ACTIVE" if engine.awake else "SLEEPING"
            text(
                f,
                state + "  |  " + engine.phase + "  |  30 FPS",
                52,
                132,
                0.58,
                (135, 230, 158) if engine.awake else (170, 180, 170),
                2,
            )
            cv2.rectangle(f, (865, 102), (1245, 691), (30, 42, 34), -1)
            text(f, "PRACTICE TARGET", 887, 137, 0.5, (130, 230, 185), 1)
            if profile == "music":
                text(f, "Local player", 887, 202, 0.9)
                text(
                    f,
                    "Playing" if playing else "Paused",
                    887,
                    238,
                    0.65,
                    (165, 195, 175),
                )
                cv2.rectangle(f, (888, 280), (1218, 295), (65, 82, 68), -1)
                cv2.rectangle(
                    f, (888, 280), (888 + round(330 * volume), 295), (130, 230, 185), -1
                )
                text(f, f"Volume {round(volume * 100)}%", 887, 332, 0.65)
            elif profile == "slides":
                text(f, f"Slide {slide} / 3", 887, 202, 0.9)
                cv2.rectangle(f, (888, 231), (1217, 391), (57, 82, 59), -1)
                text(
                    f,
                    ["Welcome", "Gesture control", "Ready to present"][slide - 1],
                    901,
                    270,
                    0.65,
                )
                if engine.last_axis and isinstance(engine.last_axis, tuple):
                    x, y = engine.last_axis
                    cv2.circle(
                        f,
                        (888 + round(x * 329), 231 + round(y * 160)),
                        7,
                        (100, 115, 255),
                        -1,
                        cv2.LINE_AA,
                    )
            else:
                text(f, "Steering game", 887, 202, 0.9)
                cv2.rectangle(f, (888, 231), (1217, 391), (38, 54, 42), -1)
                x = 1052 + round(140 * steer)
                y = 370 - round(145 * jump_y)
                cv2.circle(f, (x, y), 13, (130, 230, 185), -1, cv2.LINE_AA)
            text(f, "LAST GESTURE", 887, 476, 0.48, (160, 183, 164))
            text(
                f,
                last if t - last_time < 3500 else "--",
                887,
                514,
                0.66,
                (130, 230, 185),
            )
            ratio = engine.features["pinch"] if engine.features else 0
            text(f, f"Pinch ratio  {ratio:.2f}", 887, 574, 0.58)
            text(f, "Simulated landmarks", 887, 656, 0.49, (155, 175, 160))
            writer.write(f)
finally:
    writer.release()
capture = cv2.VideoCapture(str(OUT))
try:
    thumbnails = []
    for frame_no in (60, 185, 375, 685):
        capture.set(cv2.CAP_PROP_POS_FRAMES, frame_no)
        ok, frame = capture.read()
        if ok:
            thumbnails.append(cv2.resize(frame, (640, 360)))
    if len(thumbnails) == 4:
        sheet = np.vstack((np.hstack(thumbnails[:2]), np.hstack(thumbnails[2:])))
        cv2.imwrite(str(OUT.parent / "preview.png"), sheet)
finally:
    capture.release()
print(f"Saved {OUT}")
