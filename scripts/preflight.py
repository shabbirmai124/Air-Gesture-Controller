"""Report the local runtime and installed package versions before starting."""

import importlib.metadata
import platform
import shutil
import subprocess
import sys


def main():
    errors = []
    system, machine = platform.system(), platform.machine().lower()
    version = sys.version_info[:2]
    print(
        f"OS: {platform.platform()} | CPU: {machine} | Python: {platform.python_version()}"
    )
    if version not in ((3, 11), (3, 12)):
        errors.append(
            "This project requires Python 3.11 or 3.12. Create a new virtual environment with Python 3.12."
        )
    if sys.maxsize <= 2**32:
        errors.append("Use a 64-bit Python interpreter.")
    if system == "Windows" and machine not in ("amd64", "x86_64", "arm64", "aarch64"):
        errors.append("Use 64-bit Windows on x86-64 or ARM64.")
    elif system == "Darwin" and (
        machine not in ("arm64", "aarch64")
        or int(platform.mac_ver()[0].split(".")[0]) < 11
    ):
        errors.append("Use macOS 11 or newer on Apple Silicon.")
    elif system == "Linux":
        libc, release = platform.libc_ver()
        print(f"C library: {libc} {release}")
        if (
            machine not in ("x86_64", "aarch64", "arm64")
            or libc != "glibc"
            or tuple(map(int, release.split(".")[:2])) < (2, 28)
        ):
            errors.append("Use x86-64 or ARM64 Linux with glibc 2.28 or newer.")
    elif system not in ("Windows", "Darwin"):
        errors.append("This operating system is not a supported target.")
    packages = ["mediapipe", "opencv-contrib-python", "numpy"]
    if system == "Windows":
        packages.append("pycaw")
    for package in packages:
        try:
            installed = importlib.metadata.version(package)
            print(f"{package}: {installed}")
            if package == "mediapipe" and installed != "1.5.0":
                errors.append("Install the project-pinned MediaPipe 1.5.0 release.")
        except importlib.metadata.PackageNotFoundError:
            errors.append(
                f"Missing {package}. Install the project requirements in the virtual environment."
            )
    node = shutil.which("node")
    if node:
        node_version = subprocess.check_output([node, "--version"], text=True).strip()
        print("Node: " + node_version)
        if int(node_version.lstrip("v").split(".")[0]) < 20:
            errors.append("Install Node.js 20 or newer.")
    else:
        errors.append("Install Node.js 20 or newer to build the browser studio.")
    for error in errors:
        print("ERROR: " + error, file=sys.stderr)
    return int(bool(errors))


if __name__ == "__main__":
    raise SystemExit(main())
