"""All seven guns side by side, to check that each is told apart in one second.

    $PY art/weapons/lineup.py [-o art-build/guns.png] [--look]

Black outlines of the icons (cut to their own size) and of the in-hand sprites (as the player sees them, at 1x, and 3x),
one row each. --look draws them lit instead, on mud.
"""
import argparse
import json
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
GUNS = ['w_p9', 'w_kord', 'w_rook', 'w_vk74', 'w_kestrel', 'w_boar', 'w_strelok']


def load(path, look):
    im = Image.open(path).convert('RGBA')
    if look:
        return im
    a = np.array(im)
    a[..., :3] = 18
    a[..., 3] = np.where(a[..., 3] > 40, 255, 0)
    return Image.fromarray(a)


def sprite(name, look, scale):
    base = ROOT / 'art' / 'sprites' / 'wpn' / name
    im = Image.open(f'{base}.a.png').convert('RGBA')
    meta = json.loads(Path(f'{base}.json').read_text())
    if not look:
        a = np.array(im)
        a[..., :3] = 18
        a[..., 3] = np.where(a[..., 3] > 40, 255, 0)
        im = Image.fromarray(a)
    return im.resize((int(im.width * scale), int(im.height * scale)), Image.LANCZOS), meta


def pack(canvas_w, items, gap=14):
    """Lay pictures left to right, wrapping. Returns (placed, height)."""
    x = y = 10
    line, placed = 0, []
    for im in items:
        if x + im.width > canvas_w - 10:
            x, y, line = 10, y + line + gap, 0
        placed.append((im, x, y))
        x += im.width + gap
        line = max(line, im.height)
    return placed, y + line + 24


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('-o', default='art-build/guns.png')
    ap.add_argument('--look', action='store_true')
    ap.add_argument('--icon', type=float, default=0.5, help='icon scale: 0.5 is 64 px to a grid cell')
    o = ap.parse_args()
    bg = (150, 140, 120, 255) if o.look else (232, 228, 218, 255)
    W = 1500
    icons = [load(ROOT / 'art' / 'icons' / f'{g}.png', o.look) for g in GUNS]
    icons = [i.resize((int(i.width * o.icon), int(i.height * o.icon)), Image.LANCZOS) for i in icons]
    rows = [icons, [sprite(g, o.look, 1.0)[0] for g in GUNS], [sprite(g, o.look, 2.5)[0] for g in GUNS]]
    laid = [pack(W, r) for r in rows]
    canvas = Image.new('RGBA', (W, sum(h for _, h in laid) + 20), bg)
    y0 = 0
    for placed, h in laid:
        for im, x, y in placed:
            canvas.alpha_composite(im, (x, y0 + y))
        y0 += h
    canvas.convert('RGB').save(ROOT / o.o)
    print('wrote', o.o, canvas.size)


if __name__ == '__main__':
    main()
