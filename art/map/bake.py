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

import buildings  # noqa: E402
import mapdata as md  # noqa: E402
import terrain  # noqa: E402


def parse():
    argv = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else sys.argv[1:]
    ap = argparse.ArgumentParser()
    ap.add_argument('--chunks', default='1-4,0-2', help='cx range,cy range, inclusive')
    ap.add_argument('--only', default=None, help='one chunk, cx,cy')
    ap.add_argument('--out', default=str(render.SCRATCH / 'map'))
    ap.add_argument('--samples', type=int, default=None)
    ap.add_argument('--rect', default=None, help='x0,y0,x1,y1 tiles, written as ground/<name>.a.png')
    ap.add_argument('--no-roof', action='store_true')
    ap.add_argument('--roof-only', action='store_true')
    ap.add_argument('--ppt', type=int, default=md.PPT)
    ap.add_argument('--name', default='rect')
    return ap.parse_args(argv)


def build_chunk(m, cx, cy, out, samples=None, rect=None, ppt=md.PPT, name=None):
    t0 = time.time()
    render.reset(**({'samples': samples} if samples else {}))
    area = rect or md.chunk_area(cx, cy)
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
    path = Path(out) / 'ground' / (name or f'{cx}_{cy}')
    path.parent.mkdir(parents=True, exist_ok=True)
    render.ground(path, md.blender_area(*area), ppt)
    return time.time() - t0


def roof_chunk(m, cx, cy, out, samples=None):
    """Roof layer of one chunk: transparent where there is no roof. Skips chunks that no roof touches."""
    area = md.chunk_area(cx, cy)
    if not any(r['x'] < area[2] + 1 and r['x'] + r['w'] > area[0] - 1 and r['y'] < area[3] + 1 and r['y'] + r['h'] > area[1] - 1 for r in m.roofs):
        return None
    t0 = time.time()
    render.reset(**({'samples': samples} if samples else {}))
    win = terrain.window_for(area, 1.5)
    buildings.build_roofs(m, win)
    x0, y0, x1, y1 = md.blender_area(*area)
    w = h = md.CHUNK * md.PPT
    render._camera((x0 + x1) / 2, (y0 + y1) / 2, w / md.PPT, h / md.PPT)
    p = render._passes(w, h, render.SUPER)
    albedo, surf = render._images(p, md.PPT, 0, 0, False)
    if albedo[..., 3].max() < 0.01:
        return None
    surf[..., 3] = 1
    path = Path(out) / 'roof' / f'{cx}_{cy}'
    render._write(path.with_name(path.name + '.a.png'), albedo)
    render._write(path.with_name(path.name + '.s.png'), surf)
    return time.time() - t0


def main():
    a = parse()
    m = md.Map()
    if a.only:
        todo = [tuple(int(v) for v in a.only.split(','))]
    else:
        (x0, x1), (y0, y1) = [tuple(int(v) for v in r.split('-')) for r in a.chunks.split(',')]
        todo = [(cx, cy) for cy in range(y0, y1 + 1) for cx in range(x0, x1 + 1)]
    if a.rect:
        r = tuple(float(v) for v in a.rect.split(','))
        dt = build_chunk(m, int(r[0] // 8), int(r[1] // 8), a.out, a.samples, r, a.ppt, a.name)
        print(f'RECT {a.name}: {dt:.1f} s')
        return
    times = []
    for cx, cy in todo:
        dt = 0 if a.roof_only else build_chunk(m, cx, cy, a.out, a.samples)
        times.append(dt)
        rt = roof_chunk(m, cx, cy, a.out, a.samples) if not a.no_roof else None
        print(f'CHUNK {cx},{cy}: ground {dt:.1f} s' + (f', roof {rt:.1f} s' if rt else ''))
    print(f'TOTAL {len(times)} chunks, mean {np.mean(times):.1f} s, full map (140) about {np.mean(times) * 140 / 60:.0f} min')


main()
