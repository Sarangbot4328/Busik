# -*- coding: utf-8 -*-
"""Copy the latest HTML order page into Android assets."""
from pathlib import Path
import shutil
import sys

ROOT = Path(__file__).resolve().parent
PARENT = ROOT.parent
SRC_CANDIDATES = [
    PARENT / "씨제이프레시웨이_주문목록.html",
    ROOT / "www-source" / "index.html",
]
DST = ROOT / "app" / "src" / "main" / "assets" / "www" / "index.html"

def main() -> int:
    src = next((p for p in SRC_CANDIDATES if p.exists()), None)
    if src is None:
        print("ERROR: HTML source not found. Expected one of:")
        for p in SRC_CANDIDATES:
            print(" -", p)
        return 1
    DST.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, DST)
    size_kb = DST.stat().st_size // 1024
    print(f"OK: copied {src.name} -> {DST.relative_to(ROOT)} ({size_kb} KB)")
    return 0

if __name__ == "__main__":
    sys.exit(main())
