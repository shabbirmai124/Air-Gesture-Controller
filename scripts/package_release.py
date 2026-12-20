"""Create a versioned web archive and local release checksum manifest."""

import hashlib
import json
import shutil
from pathlib import Path

root = Path(__file__).resolve().parents[1]
release = root / "release"
release.mkdir(exist_ok=True)
web = root / "web" / "dist"
if not (web / "sw.js").is_file():
    raise SystemExit("Build the web app first with npm run build --prefix web")
archive = Path(shutil.make_archive(str(release / "air-gesture-web-1.0.0"), "zip", web))
files = [archive, root / "models" / "hand_landmarker.task"]
if (release / "AirGesture.exe").is_file():
    files.append(release / "AirGesture.exe")
artifacts = []
for file in files:
    artifacts.append(
        {
            "path": file.relative_to(root).as_posix(),
            "bytes": file.stat().st_size,
            "sha256": hashlib.sha256(file.read_bytes()).hexdigest(),
        }
    )
manifest = {
    "version": "1.0.0",
    "model": "MediaPipe Hand Landmarker float16 v1",
    "artifacts": artifacts,
}
(release / "manifest.json").write_text(
    json.dumps(manifest, indent=2) + "\n", encoding="utf-8"
)
print(f"Created {archive} and {release / 'manifest.json'}")
