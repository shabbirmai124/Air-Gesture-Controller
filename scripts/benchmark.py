"""Measure local model inference on blank frames without opening a camera."""

import argparse
import json
import platform
import statistics
import time
from pathlib import Path

import numpy as np

from gesture_ctrl.config import ROOT, load_settings
from gesture_ctrl.contracts import FramePacket
from gesture_ctrl.vision import Landmarker

parser = argparse.ArgumentParser()
parser.add_argument("--frames", type=int, default=300)
parser.add_argument(
    "--output", type=Path, default=ROOT / "benchmarks" / "blank-frame.json"
)
args = parser.parse_args()
if args.frames < 1:
    parser.error("--frames must be positive")
task = Landmarker(ROOT / "models" / "hand_landmarker.task", load_settings()["vision"])
frame = np.zeros((480, 640, 3), dtype=np.uint8)
times = []
try:
    for i in range(10):
        task.observe(FramePacket(frame, 640, 480, i + 1))
    cpu_start, start = time.process_time(), time.perf_counter()
    for i in range(args.frames):
        before = time.perf_counter()
        task.observe(FramePacket(frame, 640, 480, i + 11))
        times.append((time.perf_counter() - before) * 1000)
    elapsed, cpu = time.perf_counter() - start, time.process_time() - cpu_start
finally:
    task.close()
result = {
    "measurement": "CPU inference on blank RGB frames, no camera or action dispatch",
    "platform": platform.platform(),
    "processor": platform.processor(),
    "python": platform.python_version(),
    "resolution": "640x480",
    "frames": args.frames,
    "mean_ms": round(statistics.mean(times), 3),
    "p95_ms": round(sorted(times)[min(len(times) - 1, int(len(times) * 0.95))], 3),
    "inference_fps": round(args.frames / elapsed, 2),
    "process_cpu_percent_one_core": round(cpu / elapsed * 100, 1),
    "end_to_end_latency_ms": None,
    "camera_fps": None,
    "false_positives": None,
    "thermal_soak": "not measured",
}
args.output.parent.mkdir(parents=True, exist_ok=True)
args.output.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
print(json.dumps(result, indent=2))
