"""Build a standalone desktop executable for the current operating system."""

import os
import subprocess
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[1]
build = root / ".build" / "pyinstaller"
build.mkdir(parents=True, exist_ok=True)
args = [
    sys.executable,
    "-m",
    "PyInstaller",
    "--noconfirm",
    "--clean",
    "--onefile",
    "--windowed",
    "--log-level",
    "WARN",
    "--name",
    "AirGesture",
    "--distpath",
    str(root / "release"),
    "--workpath",
    str(build / "work"),
    "--specpath",
    str(build),
    "--collect-all",
    "mediapipe",
    "--collect-submodules",
    "pynput",
    "--collect-all",
    "pystray",
    "--add-data",
    f"{root / 'models' / 'hand_landmarker.task'}{os.pathsep}models",
    "--add-data",
    f"{root / 'config'}{os.pathsep}config",
    str(root / "scripts" / "desktop_entry.py"),
]
if sys.platform == "win32":
    args[3:3] = [
        "--collect-all",
        "pycaw",
        "--icon",
        str(root / "web" / "public" / "air-gesture.ico"),
    ]
subprocess.run(args, cwd=root, check=True)
print(f"Standalone application saved in {root / 'release'}")
