"""Draw the app icons (sun behind a cloud) into static/icons/. Standard library only.

    python tools/make_icons.py
"""
import math
import struct
import zlib
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "static" / "icons"
SKY = (29, 79, 145)
SUN = (255, 196, 61)
CLOUD = (244, 248, 253)
SAMPLES = 3  # per pixel in each direction, for smooth edges


def color_at(x, y):
    """Color at a point of the unit square. The art stays inside the middle 80%
    so Android can crop it to a circle."""
    circles = ((0.36, 0.60, 0.12), (0.52, 0.53, 0.17), (0.67, 0.61, 0.11))
    in_base = 0.36 <= x <= 0.67 and 0.60 <= y <= 0.72
    if in_base or any(math.hypot(x - cx, y - cy) <= r for cx, cy, r in circles):
        return CLOUD
    if math.hypot(x - 0.63, y - 0.37) <= 0.15:
        return SUN
    return SKY


def png(size):
    rows = bytearray()
    for py in range(size):
        rows.append(0)  # no row filter
        for px in range(size):
            total = [0, 0, 0]
            for sy in range(SAMPLES):
                for sx in range(SAMPLES):
                    color = color_at((px + (sx + 0.5) / SAMPLES) / size,
                                     (py + (sy + 0.5) / SAMPLES) / size)
                    total = [t + c for t, c in zip(total, color)]
            rows.extend(t // (SAMPLES * SAMPLES) for t in total)

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    header = struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0)  # 8-bit RGB
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header)
            + chunk(b"IDAT", zlib.compress(bytes(rows), 9)) + chunk(b"IEND", b""))


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for name, size in (("icon-192.png", 192), ("icon-512.png", 512), ("apple-touch-icon.png", 180)):
        (OUT / name).write_bytes(png(size))
        print("wrote", OUT / name)
