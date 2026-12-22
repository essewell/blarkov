"""Preview of the baked map at the game's own scale: 13 tiles tall, 83 px per tile, lit like the game will.

    python art/map/view.py [--center 22.5,7] [--mood lowtide] [--roof] [--bake art-build/map] [-o out.png]

Stitches baked chunks, drops the container, door and canopy sprites on top, rasterises wall heights so walls cast their
shadows, and lights it with the map's lamps through art/preview.py. Needs only numpy, scipy, Pillow.
"""
import argparse
import sys
from pathlib import Path

import numpy as np
from PIL import Image

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path[:0] = [str(HERE), str(ROOT / 'art')]
import preview  # noqa: E402
import mapdata as md  # noqa: E402

PPT = 64


def crop(bake, layer, rect, out):
    """Write <out>.a.png and .s.png: the tile rectangle `rect` from the baked chunks (transparent where nothing is baked)."""
    x0, y0, x1, y1 = rect
    for k in 'as':
        w, h = round((x1 - x0) * PPT), round((y1 - y0) * PPT)
        img = Image.new('RGBA', (w, h), (0, 0, 0, 0) if layer == 'roof' else (110, 108, 100, 255))
        for cx in range(int(x0 // 8), int(x1 // 8) + 1):
            for cy in range(int(y0 // 8), int(y1 // 8) + 1):
                f = bake / layer / f'{cx}_{cy}.{k}.png'
                if f.exists():
                    img.paste(Image.open(f).convert('RGBA'), (round((cx * 8 - x0) * PPT), round((cy * 8 - y0) * PPT)))
        Path(out).parent.mkdir(parents=True, exist_ok=True)
        img.save(f'{out}.{k}.png')


def build(args):
    m = md.Map()
    cx, cy = (float(v) for v in args.center.split(','))
    h = 13.0
    w = round(2400 / 1080 * h * 83) / 83
    rect = (cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
    # whole-pixel crop so the scene and the picture agree
    rect = (np.floor(rect[0] * PPT) / PPT, np.floor(rect[1] * PPT) / PPT, 0, 0)
    rect = (rect[0], rect[1], rect[0] + round(w * PPT) / PPT, rect[1] + round(h * PPT) / PPT)
    w, h = rect[2] - rect[0], rect[3] - rect[1]
    bake = Path(args.bake)
    crop(bake, 'ground', rect, ROOT / 'art-build' / 'view' / 'ground')
    sc = preview.Scene(w, h, preview.GAME_PPT, ground=ROOT / 'art-build' / 'view' / 'ground')
    X = lambda x: x - rect[0]
    Y = lambda y: y - rect[1]
    # wall heights, so walls shade their surroundings
    yy, xx = np.mgrid[0:sc.height.shape[0], 0:sc.height.shape[1]]
    gx, gy = xx / sc.ppt + rect[0], yy / sc.ppt + rect[1]
    for ax, ay, bx, by, t, orient in m.runs('lmj'):
        hh = 3.0 if t in 'lm' else 1.0
        inside = (gx >= min(ax, bx) - (0.225 if orient == 'v' else 0)) & (gx <= max(ax, bx) + (0.225 if orient == 'v' else 0)) & \
                 (gy >= min(ay, by) - (0.225 if orient == 'h' else 0)) & (gy <= max(ay, by) + (0.225 if orient == 'h' else 0))
        sc.height = np.where(inside, np.maximum(sc.height, hh), sc.height)
    for c in m.containers:
        if rect[0] - 1 < c['x'] < rect[2] + 1 and rect[1] - 1 < c['y'] < rect[3] + 1:
            sc.add(f"box/{c['kind']}", X(c['x']), Y(c['y']))
    for (dx, dy), d in m.doors.items():
        if rect[0] - 1 < dx < rect[2] and rect[1] - 1 < dy < rect[3]:
            state = 'locked' if d['lock'] else 'closed'
            if d['wall'] == 'ew':
                sc.add(f'door/wood_{state}', X(dx), Y(dy + 0.5))
            else:
                sc.add(f'door/wood_{state}', X(dx + 0.5), Y(dy), 90)
    trees = []
    for ty in range(max(0, int(rect[1]) - 3), min(m.h, int(rect[3]) + 3)):
        for tx in range(max(0, int(rect[0]) - 3), min(m.w, int(rect[2]) + 3)):
            t = m.tile(tx, ty)
            if t in 'nh':
                rng = np.random.default_rng(md.seed_at(tx, ty, 9))
                jx, jy = rng.normal(0, 0.08), rng.normal(0, 0.08)
                trees.append((tx + 0.5 + jx, ty + 0.5 + jy, t, md.seed_at(tx, ty, 5)))
    lamps = [(l['x'] - (rect[0] + w / 2), l['y'] - (rect[1] + h / 2), 1.2) for l in m.lights if
             not l['needsPower'] and rect[0] - 6 < l['x'] < rect[2] + 6 and rect[1] - 6 < l['y'] < rect[3] + 6]
    return m, sc, rect, trees, lamps


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--center', default='22.5,7')
    ap.add_argument('--mood', default='lowtide')
    ap.add_argument('--roof', action='store_true')
    ap.add_argument('--bake', default=str(ROOT / 'art-build' / 'map'))
    ap.add_argument('-o', '--out', default=str(ROOT / 'art-build' / 'view.png'))
    a = ap.parse_args()
    m, sc, rect, trees, lamps = build(a)
    for x, y, t, seed in trees:
        sc.add(f"canopy/{'tree' if t == 'n' else 'bush'}_{seed % (4 if t == 'n' else 3)}", x - rect[0], y - rect[1])
    img = preview.to_image(sc.light(a.mood, lamps))
    if a.roof:
        crop(Path(a.bake), 'roof', rect, ROOT / 'art-build' / 'view' / 'roof')
        rs = preview.Scene(sc.w, sc.h, sc.ppt, ground=ROOT / 'art-build' / 'view' / 'roof')
        top = preview.to_image(rs.light(a.mood, []))
        alpha = np.asarray(Image.open(ROOT / 'art-build' / 'view' / 'roof.a.png').convert('RGBA'), float)[..., 3] / 255
        alpha = preview._resample(alpha, (sc.albedo.shape[0], sc.albedo.shape[1]), PPT / sc.ppt)
        img = Image.composite(top, img, Image.fromarray((np.clip(alpha, 0, 1) * 255).astype(np.uint8)))
    Path(a.out).parent.mkdir(parents=True, exist_ok=True)
    img.save(a.out)
    print(a.out, img.size)


main()
