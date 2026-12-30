"""Makes the JPEGs and the contact sheet for tools/capture.sh, and compares two runs.

    python tools/capture-pack.py <raw-folder> <out-folder> <contact-sheet.jpg>
    python tools/capture-pack.py --compare <folder1> <folder2>

<raw-folder> holds <scene>.png and order.txt (the scenes, one per line). Pictures are shrunk to half size.
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

JPEG_QUALITY = 80
SHRINK = 2
SHEET_COLUMNS = 4
# Two runs of the same scene differ by timing alone (a bot a step further on, a mist drifting); above this mean
# difference per channel (0..255) a scene is reported as changed.
SAME_SCENE_LIMIT = 6.0


def pack(raw: Path, out: Path, sheet_path: Path) -> None:
    names = [n for n in (raw / "order.txt").read_text().split() if n]
    out.mkdir(parents=True, exist_ok=True)
    tiles = []
    for name in names:
        src = raw / f"{name}.png"
        if not src.exists():
            sys.exit(f"capture-pack: {src} is missing")
        img = Image.open(src).convert("RGB")
        small = img.resize((img.width // SHRINK, img.height // SHRINK), Image.LANCZOS)
        small.save(out / f"{name}.jpg", quality=JPEG_QUALITY, optimize=True)
        tiles.append((name, small))
    w, h = tiles[0][1].size
    tw, th = w // 2, h // 2
    rows = (len(tiles) + SHEET_COLUMNS - 1) // SHEET_COLUMNS
    sheet = Image.new("RGB", (tw * SHEET_COLUMNS, th * rows), (20, 20, 20))
    draw = ImageDraw.Draw(sheet)
    for i, (name, img) in enumerate(tiles):
        x, y = (i % SHEET_COLUMNS) * tw, (i // SHEET_COLUMNS) * th
        sheet.paste(img.resize((tw, th), Image.LANCZOS), (x, y))
        draw.rectangle((x, y, x + 8 * len(name) + 8, y + 14), fill=(0, 0, 0))
        draw.text((x + 4, y + 2), name, fill=(255, 255, 255))
    sheet_path.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(sheet_path, quality=JPEG_QUALITY, optimize=True)
    total = sum(p.stat().st_size for p in out.glob("*.jpg"))
    print(f"capture-pack: {len(tiles)} pictures, {total // 1024} KB in {out}; sheet {sheet_path}")


def compare(a: Path, b: Path) -> int:
    worst = 0
    for pa in sorted(a.glob("*.jpg")):
        pb = b / pa.name
        if not pb.exists():
            print(f"{pa.stem:14} missing in {b}")
            worst = 1
            continue
        x = np.asarray(Image.open(pa).convert("RGB"), dtype=np.int16)
        y = np.asarray(Image.open(pb).convert("RGB"), dtype=np.int16)
        if x.shape != y.shape:
            print(f"{pa.stem:14} different size")
            worst = 1
            continue
        d = np.abs(x - y)
        changed = float((d.max(axis=2) > 24).mean()) * 100
        mean = float(d.mean())
        flag = "" if mean <= SAME_SCENE_LIMIT else "  DIFFERENT"
        worst = worst or int(bool(flag))
        print(f"{pa.stem:14} mean diff {mean:5.2f}   pixels changed {changed:5.2f}%{flag}")
    return worst


if __name__ == "__main__":
    if len(sys.argv) == 4 and sys.argv[1] == "--compare":
        sys.exit(compare(Path(sys.argv[2]), Path(sys.argv[3])))
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    pack(Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3]))
