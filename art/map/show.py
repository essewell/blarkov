"""One card with every prop of an area file on it, at the sizes and variants the map really uses. Quick to render.

    art/blender.sh art/map/show.py freight [kind ...] [--ppt 128]
    $PY art/preview.py --ground art-build/show/freight --ground-ppt 128 --ppt 83 -o out.png     lit, at the game's own scale

With kinds given, only those are drawn (any file's). Prints what stands where, row by row.
"""
import argparse
import math
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent)]

from lib import mats, model, render  # noqa: E402

import areas  # noqa: E402
import decor  # noqa: E402, F401  (adds the dinghy)
import mapdata as md  # noqa: E402

GAP, WIDE = 0.7, 16.0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('area')
    ap.add_argument('kinds', nargs='*')
    ap.add_argument('--ppt', type=int, default=128)
    a = ap.parse_args(sys.argv[sys.argv.index('--') + 1:])
    build = areas.builders()
    mine = a.kinds or [k for k in build if areas.source(k).stem == a.area]
    seen = {}
    for p in md.Map().props:
        if p['kind'] in mine:
            seen.setdefault((p['kind'], p['variant'], p['w'], p['h'], p['height']), p)
    if not seen:
        sys.exit(f'nothing on the map is built by {a.area}: {areas.BROKEN or "PROPS is empty"}')
    render.reset()
    x, y, row = GAP, GAP, 0.0
    for (kind, variant, w, h, height), p in sorted(seen.items()):
        if x + w + GAP > WIDE and x > GAP:
            x, y, row = GAP, y + row + GAP, 0.0
        print(f'  {x + w / 2:.1f},{y + h / 2:.1f}  {kind} variant {variant}, {w:g} x {h:g} x {height:g}')
        build[kind]((x + w / 2, -(y + h / 2)), 0, md.seed_at(p['x'] * 2, p['y'] * 2, 3), variant=variant, w=w, h=h, height=height)
        x, row = x + w + GAP, max(row, h)
    deep = math.ceil(y + row + GAP)
    model.box((WIDE + 4, deep + 4, 0.1), mats.concrete(crack=0.5, grime=0.6, space='world'), (WIDE / 2, -deep / 2, -0.1))
    render.ground(render.SCRATCH / 'show' / a.area, md.blender_area(0, 0, WIDE, deep), a.ppt)


main()
