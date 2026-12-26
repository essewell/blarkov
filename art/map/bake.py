"""Bake the ground layers of the map in whole 8x8 tile chunks.

    art/blender.sh art/map/bake.py [--chunks 1-4,0-2] [--part 2/8] [--only 2,1] [--force] [--strict] [--out DIR]

Writes <out>/ground/<cx>_<cy>.a.png and .s.png (512 px, opaque) and prints the time per chunk. webp.py turns them into
the shipped assets. Everything is parametrised by tile data, so the same script bakes the whole 110x80 map.

The whole map is --chunks 0-13,0-9 (140 chunks). Split it over runs with --part 1/8 ... 8/8, and run any part again after it
was stopped: a chunk that is up to date is skipped. Each chunk leaves a .key beside it, a hash of the map data in and around it
and of the scripts that draw it, so editing one area file only re-bakes the chunks that hold its props.
"""
import argparse
import hashlib
import json
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent)]

import numpy as np  # noqa: E402

from lib import foliage, mats, model, render  # noqa: E402

import areas  # noqa: E402
import buildings  # noqa: E402
import decor  # noqa: E402
import doors  # noqa: E402
import mapdata as md  # noqa: E402
import terrain  # noqa: E402


def parse():
    argv = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else sys.argv[1:]
    ap = argparse.ArgumentParser()
    ap.add_argument('--chunks', default='1-4,0-2', help='cx range,cy range, inclusive')
    ap.add_argument('--only', default=None, help='one chunk, cx,cy')
    ap.add_argument('--part', default='1/1', help='i/n: only every n-th chunk, starting at the i-th')
    ap.add_argument('--force', action='store_true', help='bake chunks that are up to date too')
    ap.add_argument('--keys', action='store_true', help='bake nothing: write <out>/keys.json, the key every chunk has now (webp.py checks the bakes against it)')
    ap.add_argument('--strict', action='store_true', help='fail when a prop kind has no builder')
    ap.add_argument('--out', default=str(render.SCRATCH / 'map'))
    ap.add_argument('--samples', type=int, default=None)
    ap.add_argument('--rect', default=None, help='x0,y0,x1,y1 tiles, written as ground/<name>.a.png')
    ap.add_argument('--no-roof', action='store_true')
    ap.add_argument('--roof-only', action='store_true')
    ap.add_argument('--ppt', type=int, default=md.PPT)
    ap.add_argument('--name', default='rect')
    return ap.parse_args(argv)


def chunk_key(m, cx, cy, samples):
    """Changes when anything that can show in this chunk changes."""
    area = md.chunk_area(cx, cy)
    x0, y0, x1, y1 = terrain.window_for(area, 8)
    inside = decor.props_in(m, terrain.window_for(area))
    files = {f for d in (HERE, HERE.parent / 'lib') for f in d.glob('*.py') if f.stem not in ('plan', 'show', 'view', 'webp', 'mosaic', 'sheet', 'sprites')}
    if not doors.touching(m, (area[0] - 0.5, area[1] - 0.5, area[2] + 0.5, area[3] + 0.5)):
        files.discard(HERE / 'doors.py')                                               # chunks without a door do not depend on it
    files |= {f for f in (areas.source(p['kind']) for p in inside) if f}
    h = hashlib.sha1(json.dumps([[m.rows[y][max(0, x0):x1] for y in range(max(0, y0), min(m.h, y1))], inside, samples,
                                 [r for r in m.roofs if decor.near((x0, y0, x1, y1), (r['x'], r['y'], r['x'] + r['w'], r['y'] + r['h']))],
                                 sorted(p['kind'] for p in inside if not areas.source(p['kind']))]).encode())
    for f in sorted(files):
        h.update(f.read_bytes())
    return h.hexdigest()


def build_chunk(m, cx, cy, out, samples=None, rect=None, ppt=md.PPT, name=None):
    t0 = time.time()
    render.reset(**({'samples': samples} if samples else {}))
    area = rect or md.chunk_area(cx, cy)
    win = terrain.window_for(area)
    G = terrain.Ground(m, win)
    decor.dress(m, G, win)
    doors.dress(m, G, win)
    mat = G.finish()
    G.earth(mat)
    blade = mats.blade(dry=0.35)
    G.grass(blade, mats.blade(dry=0.8, seed=2))
    G.weeds(mats.blade(dry=0.55, seed=4))
    G.rubble(mats.concrete(crack=0, grime=0.5, space='world'))
    G.leaves(mats.blade(base='sedge_dry', tip='rust_light', dry=0.8))
    G.trunks(mats.worn_wood(space='world') if hasattr(mats, 'worn_wood') else mats.planks())
    decor.solid(m, G, win, cx, cy)
    doors.solid(m, win)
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
    doors.trim(m, win)
    x0, y0, x1, y1 = md.blender_area(*area)
    w = h = md.CHUNK * md.PPT
    render._camera((x0 + x1) / 2, (y0 + y1) / 2, w / md.PPT, h / md.PPT)
    p = render._passes(w, h, render.SUPER)
    albedo, surf = render._images(p, md.PPT, 0, 0, False)
    if albedo[..., 3].max() < 0.01:
        return None
    surf[..., 3] = 1
    doors.cut(m, area, albedo)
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
    if a.keys:
        keys = {f'{cx}_{cy}': chunk_key(m, cx, cy, a.samples) for cy in range(m.h // 8 + (m.h % 8 > 0)) for cx in range(m.w // 8 + (m.w % 8 > 0))}
        (Path(a.out) / 'keys.json').write_text(json.dumps(keys, indent=0, sort_keys=True) + '\n')
        print(f'KEYS {len(keys)} chunks')
        return
    part, parts = (int(v) for v in a.part.split('/'))
    todo = todo[part - 1::parts]
    times, skipped = [], 0
    for cx, cy in todo:
        ground = Path(a.out) / 'ground' / f'{cx}_{cy}'
        key, mark = chunk_key(m, cx, cy, a.samples), ground.with_name(ground.name + '.key')
        if not a.force and not a.roof_only and mark.exists() and mark.read_text() == key and ground.with_name(ground.name + '.s.png').exists():
            skipped += 1
            continue
        mark.unlink(missing_ok=True)
        dt = 0 if a.roof_only else build_chunk(m, cx, cy, a.out, a.samples)
        rt = roof_chunk(m, cx, cy, a.out, a.samples) if not a.no_roof else None
        if not (a.roof_only or a.no_roof):
            mark.write_text(key)                                                    # last, so a killed run bakes this one again
        times.append(dt + (rt or 0))
        mb = sum(f.stat().st_size for d in ('ground', 'roof') for f in (Path(a.out) / d).glob(f'{cx}_{cy}.?.png')) / 1e6
        print(f'CHUNK {cx},{cy}: ground {dt:.1f} s' + (f', roof {rt:.1f} s' if rt else '') + f', {mb:.1f} MB of PNG', flush=True)
    print(f'TOTAL {len(times)} baked, {skipped} up to date' + (f', mean {np.mean(times):.1f} s, full map (140) about {np.mean(times) * 140 / 60:.0f} min' if times else ''))
    missing = {p['kind'] for p in m.props} - areas.builders().keys() - {'shelving'}          # the whole map, so skipped chunks count too
    if missing or areas.BROKEN:
        print('NO BUILDER YET:', ', '.join(sorted(missing)), '| BROKEN FILES:', areas.BROKEN)
        if a.strict:
            sys.exit(1)


main()
