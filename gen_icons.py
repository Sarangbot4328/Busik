# -*- coding: utf-8 -*-
import struct
import zlib
from pathlib import Path


def write_png(path: Path, width: int, height: int, rgb_func):
    rows = []
    for y in range(height):
        row = bytearray()
        row.append(0)  # filter none
        for x in range(width):
            r, g, b = rgb_func(x, y, width, height)
            row.extend((r, g, b))
        rows.append(bytes(row))
    raw = b"".join(rows)

    def chunk(tag: bytes, data: bytes) -> bytes:
        return (
            struct.pack(">I", len(data))
            + tag
            + data
            + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
        )

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(raw, 9))
    png += chunk(b"IEND", b"")
    path.write_bytes(png)


def color(x, y, w, h):
    cx, cy = w / 2, h / 2
    r = w * 0.28
    dx, dy = x - cx, y - cy
    if dx * dx + dy * dy <= r * r:
        return (245, 158, 11)
    # rounded-ish edge darken
    return (13, 110, 110)


def main():
    base = Path(__file__).parent / "app" / "src" / "main" / "res"
    sizes = {
        "mdpi": 48,
        "hdpi": 72,
        "xhdpi": 96,
        "xxhdpi": 144,
        "xxxhdpi": 192,
    }
    for density, size in sizes.items():
        d = base / f"mipmap-{density}"
        d.mkdir(parents=True, exist_ok=True)
        write_png(d / "ic_launcher.png", size, size, color)
        write_png(d / "ic_launcher_round.png", size, size, color)
        print("wrote", d, size)
    # verify
    sample = base / "mipmap-mdpi" / "ic_launcher.png"
    data = sample.read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n", data[:16]
    print("ok", sample, len(data))


if __name__ == "__main__":
    main()
