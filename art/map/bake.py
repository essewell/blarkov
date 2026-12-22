"""Bake the ground layers of the map in whole 8x8 tile chunks.

    art/blender.sh art/map/bake.py [--chunks 1-4,0-2] [--only 2,1] [--out DIR]

Writes <out>/ground/<cx>_<cy>.a.png and .s.png (512 px, opaque) and prints the time per chunk. webp.py turns them into
the shipped assets. Everything is parametrised by tile data, so the same script bakes the whole 110x80 map.
"""
import argparse
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent)]

import numpy as np  # noqa: E402

from lib import foliage, mats, model, render  # noqa: E402

import mapdata as md  # noqa: E402
import terrain  # noqa: E402


def parse():
    argv = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else sys.argv[1:]
    ap = argparse.ArgumentParser()
    ap.add_argument('--chunks', default='1-4,0-2', help='cx range,cy range, inclusive')
    ap.add_argument('--only', default=None, help='one chunk, cx,cy')
    ap.add_argument('--out', default=str(render.SCRATCH / 'map'))
    ap.add_argument('--samples', type=int, default=None)
    return ap.parse_args(argv)


def build_chunk(m, cx, cy, out, samples=None):
    t0 = time.time()
    render.reset(**({'samples': samples} if samples else {}))
    area = md.chunk_area(cx, cy)
    win = terrain.window_for(area)
    G = terrain.Ground(m, win)
    import decor
    decor.dress(m, G, win)
    mat = G.finish()
    G.earth(mat)
    blade = mats.blade(dry=0.35)
    G.grass(blade, mats.blade(dry=0.8, seed=2))
    G.weeds(mats.blade(dry=0.55, seed=4))
    G.rubble(mats.concrete(crack=0, grime=0.5, space='world'))
    G.leaves(mats.blade(base='sedge_dry', tip='rust_light', dry=0.8))
    G.trunks(mats.worn_wood(space='world') if hasattr(mats, 'worn_wood') else mats.planks())
    decor.solid(m, G, win, cx, cy)
    render.floor(-0.2)
    path = Path(out) / 'ground' / f'{cx}_{cy}'
    path.parent.mkdir(parents=True, exist_ok=True)
    render.ground(path, md.blender_area(*area))
    return time.time() - t0


def main():
    a = parse()
    m = md.Map()
    if a.only:
        todo = [tuple(int(v) for v in a.only.split(','))]
    else:
        (x0, x1), (y0, y1) = [tuple(int(v) for v in r.split('-')) for r in a.chunks.split(',')]
        todo = [(cx, cy) for cy in range(y0, y1 + 1) for cx in range(x0, x1 + 1)]
    times = []
    for cx, cy in todo:
        dt = build_chunk(m, cx, cy, a.out, a.samples)
        times.append(dt)
        print(f'CHUNK {cx},{cy}: {dt:.1f} s')
    print(f'TOTAL {len(times)} chunks, mean {np.mean(times):.1f} s, full map (140) about {np.mean(times) * 140 / 60:.0f} min')


main()
