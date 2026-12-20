"""Regenerate the bundled app icons using Pillow."""

import math
from pathlib import Path

from PIL import Image, ImageDraw

root = Path(__file__).resolve().parents[1]
for size in (192, 512):
    image = Image.new("RGB", (size, size), "#c5f377")
    draw = ImageDraw.Draw(image)
    center, radius, width = size / 2, size * 0.32, round(size * 0.075)
    for angle in (0, math.pi / 4, math.pi / 2, 3 * math.pi / 4):
        dx, dy = radius * math.cos(angle), radius * math.sin(angle)
        draw.line(
            (center - dx, center - dy, center + dx, center + dy),
            fill="#182217",
            width=width,
        )
    image.save(root / "web" / "public" / f"icon-{size}.png")
    if size == 512:
        image.save(
            root / "web" / "public" / "air-gesture.ico",
            sizes=[(16, 16), (32, 32), (48, 48), (256, 256)],
        )
