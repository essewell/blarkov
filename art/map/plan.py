"""Cheap plan view of the exported map, no Blender: tiles, props by name, lamps, spawns, routes and exits.

    python art/map/plan.py [--rect x0,y0,x1,y1] [--ppt 16] [--labels] [--out art-build/map/plan.png]

Prop boxes are red when solid and pale when you walk over them. Orange rings are lamps that always burn, blue ones need power.
"""
import argparse
import json
import math
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
COLORS = {'a': '#5c6650', 'b': '#6b5e4a', 'c': '#4b4d50', 'd': '#77736a', 'e': '#8a8a84', 'f': '#7d6446', 'g': '#94764c', 'h': '#3d4c30',
          'i': '#2d4450', 'j': '#9fc0cc', 'k': '#c9b25a', 'l': '#26211e', 'm': '#40301f', 'n': '#6b5e4a', 'o': '#8a5638', 'p': '#5a3a30', 'q': '#d98a3a'}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--rect', default=None)
    ap.add_argument('--ppt', type=int, default=16)
    ap.add_argument('--labels', action='store_true')
    ap.add_argument('--out', default=str(ROOT / 'art-build' / 'map' / 'plan.png'))
    a = ap.parse_args()
    d = json.loads((ROOT / 'art' / 'map' / 'brackwater.json').read_text())
    x0, y0, x1, y1 = [int(v) for v in a.rect.split(',')] if a.rect else (0, 0, d['width'], d['height'])
    s = a.ppt
    im = Image.new('RGB', ((x1 - x0) * s, (y1 - y0) * s))
    g = ImageDraw.Draw(im, 'RGBA')

    def at(x, y):
        return (x - x0) * s, (y - y0) * s

    def ring(x, y, r, **kw):
        cx, cy = at(x, y)
        g.ellipse((cx - r * s, cy - r * s, cx + r * s, cy + r * s), **kw)

    reeds = {tuple(r) for r in d['reeds']}
    for y in range(y0, y1):
        for x in range(x0, x1):
            t = d['tiles'][y][x]
            px, py = at(x, y)
            g.rectangle((px, py, px + s - 1, py + s - 1), fill='#8c8a4a' if (x, y) in reeds else COLORS[t])
    for y in range(y0, y1):
        for x in range(x0, x1):
            if d['tiles'][y][x] == 'n':
                ring(x + 0.5, y + 0.5, 1.5, fill=(34, 52, 26, 150), outline=(20, 30, 16, 200))
                ring(x + 0.5, y + 0.5, 0.25, fill='#1a120a')
    for p in d['props']:
        c, n = math.cos(p['rot']), math.sin(p['rot'])
        box = [at(p['x'] + u * p['w'] / 2 * c - v * p['h'] / 2 * n, p['y'] + u * p['w'] / 2 * n + v * p['h'] / 2 * c) for u, v in ((-1, -1), (1, -1), (1, 1), (-1, 1))]
        g.polygon(box, fill=(150, 60, 40, 150) if p['solid'] else (220, 210, 180, 60), outline=(20, 10, 8, 255) if p['solid'] else (230, 220, 190, 120))
        if a.labels:
            g.text(at(p['x'] - p['w'] * abs(c) / 2, p['y'] - 0.3), p['kind'], fill='white')
    for l in d['lights']:
        ring(l['x'], l['y'], l['radius'], outline=(90, 170, 255, 160) if l['needsPower'] else (255, 170, 60, 220))
    for e in d['extracts']:
        g.rectangle((*at(e['x'], e['y']), *at(e['x'] + e['w'], e['y'] + e['h'])), outline='#e8e23a', width=2)
    for r in d['scavRoutes']:
        g.line([at(*p) for p in r], fill=(255, 255, 255, 60))
    for key, color in (('playerSpawns', '#40ff70'), ('pmcSpawns', '#ff50ff')):
        for x, y in d[key]:
            ring(x, y, 0.45, fill=color)
    for c in d['containers']:
        ring(c['x'], c['y'], 0.3, fill='#fff25a' if c['rich'] else '#ffffff')
    Path(a.out).parent.mkdir(parents=True, exist_ok=True)
    im.save(a.out)
    print(a.out)


main()
