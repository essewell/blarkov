"""Pack art/sprites into the game's atlas, and art/icons into the Compose icons. Formats: docs/ARCHITECTURE.md.

    python tools/pack-sprites.py            write app/src/main/assets/sprites and assets/icons
    python tools/pack-sprites.py --test     check the packer on made-up sprites

Output depends only on the input files, so after a merge conflict in the atlas just run it again.
"""
import argparse
import json
import math
import re
import sys
import tempfile
from pathlib import Path

import numpy as np
from PIL import Image
from scipy import ndimage

ROOT = Path(__file__).resolve().parents[1]
PAGE = 2048
PAD = 2                                         # pixels of bled edge on every side of a sprite
FRAME = re.compile(r'^(.+)#(\d\d+)$')


def fail(msg):
    raise SystemExit(f'pack-sprites: {msg}')


def load(src):
    """[(name, albedo, surface, sidecar)] sorted by name. Refuses anything the game could not draw."""
    src, out = Path(src), []
    paths = sorted({p.parent / p.name[:-len(s)] for s in ('.a.png', '.s.png', '.json') for p in src.rglob('*' + s)})
    for base in paths:
        name = base.relative_to(src).as_posix()
        files = [base.with_name(base.name + s) for s in ('.a.png', '.s.png', '.json')]
        for f in files:
            if not f.exists():
                fail(f'{name} has no {f.name}. Render it again')
        a, s = (np.asarray(Image.open(f).convert('RGBA')) for f in files[:2])
        side = json.loads(files[2].read_text())
        if a.shape != s.shape:
            fail(f'{name}: albedo is {a.shape[1::-1]} but surface is {s.shape[1::-1]}')
        if max(a.shape[:2]) + 2 * PAD > PAGE:
            fail(f'{name} is {a.shape[1]}x{a.shape[0]}, too large for a {PAGE} px page')
        missing = {'px', 'py', 'ppt', 'height', 'anchors'} - side.keys()
        if missing:
            fail(f'{name}.json has no {", ".join(sorted(missing))}')
        out.append((name, a, s, side))
    if not out:
        fail(f'no sprites under {src}')
    return out


def place(sizes):
    """Bottom-left skyline packing. sizes: [(w, h)] with padding. Returns [(page, x, y)] and the page sizes."""
    order = sorted(range(len(sizes)), key=lambda i: (-sizes[i][1], -sizes[i][0], i))
    pages, spots = [], [None] * len(sizes)
    for i in order:
        w, h = sizes[i]
        for n in range(len(pages) + 1):
            if n == len(pages):
                pages.append(np.zeros(PAGE, int))
            sky = pages[n]
            starts = np.unique(np.r_[0, np.flatnonzero(np.diff(sky)) + 1])
            starts = starts[starts + w <= PAGE]
            tops = [(int(sky[x:x + w].max()), int(x)) for x in starts]
            y, x = min(tops)
            if y + h <= PAGE:
                sky[x:x + w] = y + h
                spots[i] = (n, x, y)
                break
    # Power-of-two pages, no larger than what is used.
    dims = []
    for n in range(len(pages)):
        r = [(s[1] + sizes[i][0], s[2] + sizes[i][1]) for i, s in enumerate(spots) if s[0] == n]
        dims.append(tuple(1 << math.ceil(math.log2(max(v))) for v in zip(*r)))
    return spots, dims


def bleed(a, s):
    """Pad both images. Color spreads under transparent pixels and past the edge, so filtering never picks up
    black. Alpha is not spread: the padding of a sprite that is cut by its own edge repeats that edge."""
    clear = a[..., 3] == 0
    if clear.any() and not clear.all():
        iy, ix = ndimage.distance_transform_edt(clear, return_distances=False, return_indices=True)
        a = np.dstack([a[iy, ix, :3], a[..., 3]])
        s = np.dstack([s[iy, ix, :3], s[..., 3]])
    grow = ((PAD, PAD), (PAD, PAD), (0, 0))
    return np.pad(a, grow, mode='edge'), np.pad(s, grow, mode='edge')


def animations(sprites):
    found = {}
    for name, _, _, side in sprites:
        m = FRAME.match(name)
        if m:
            found.setdefault(m[1], []).append((int(m[2]), name, side.get('fps'), side.get('loop')))
    anims = {}
    for base, frames in sorted(found.items()):
        frames.sort()
        if [f[0] for f in frames] != list(range(len(frames))):
            fail(f'animation {base} has gaps: frames {[f[0] for f in frames]}')
        if len({f[2:] for f in frames}) != 1 or frames[0][2] is None:
            fail(f'animation {base}: frames disagree on fps or loop. Render the whole animation again')
        anims[base] = {'frames': [f[1] for f in frames], 'fps': frames[0][2], 'loop': bool(frames[0][3])}
    return anims


def pack(src, out):
    """Returns the atlas dict. Replaces every page in out."""
    sprites, out = load(src), Path(out)
    anims = animations(sprites)
    spots, dims = place([(a.shape[1] + 2 * PAD, a.shape[0] + 2 * PAD) for _, a, _, _ in sprites])
    sheets = [[np.zeros((h, w, 4), np.uint8) for _ in 'as'] for w, h in dims]
    atlas = {'pages': [], 'sprites': {}, 'anims': anims}
    for (name, a, s, side), (n, x, y) in zip(sprites, spots):
        for sheet, img in zip(sheets[n], bleed(a, s)):
            sheet[y:y + img.shape[0], x:x + img.shape[1]] = img
        atlas['sprites'][name] = {
            'page': n, 'x': x + PAD, 'y': y + PAD, 'w': a.shape[1], 'h': a.shape[0], 'px': side['px'], 'py': side['py'],
            'ppt': side['ppt'], 'height': side['height'], 'anchors': side['anchors']}
    out.mkdir(parents=True, exist_ok=True)
    keep = set()
    for n, (w, h) in enumerate(dims):
        files = [f'p{n}_{k}.webp' for k in 'as']
        for f, sheet in zip(files, sheets[n]):
            # exact keeps color under zero alpha: the bled edges, and all of the surface data
            Image.fromarray(sheet).save(out / f, lossless=True, quality=100, method=4, exact=True)
        atlas['pages'].append({'albedo': files[0], 'surface': files[1], 'w': w, 'h': h})
        keep.update(files)
    for old in out.glob('p*_[as].webp'):
        if old.name not in keep:
            old.unlink()
    rows = ',\n'.join(f'    {json.dumps(k)}: {json.dumps(v)}' for k, v in atlas['sprites'].items())
    plays = ',\n'.join(f'    {json.dumps(k)}: {json.dumps(v)}' for k, v in anims.items())
    text = (f'{{\n  "pages": {json.dumps(atlas["pages"])},\n  "sprites": {{\n{rows}\n  }},\n'
            f'  "anims": {{{chr(10) + plays + chr(10) + "  " if plays else ""}}}\n}}\n')
    assert json.loads(text) == atlas
    (out / 'atlas.json').write_text(text, newline='\n')
    return atlas


def icons(src, out):
    src, out = Path(src), Path(out)
    names = sorted(p.stem for p in src.glob('*.png'))
    if names:
        out.mkdir(parents=True, exist_ok=True)
    for n in names:
        Image.open(src / f'{n}.png').convert('RGBA').save(out / f'{n}.webp', quality=90, method=6)
    return names


def test():
    rng = np.random.default_rng(1)
    with tempfile.TemporaryDirectory() as tmp:
        src, out = Path(tmp) / 'src', Path(tmp) / 'out'

        def put(name, w, h, side=None, **more):
            f = src / name
            f.parent.mkdir(parents=True, exist_ok=True)
            a, s = rng.integers(0, 256, (h, w, 4), np.uint8), rng.integers(0, 256, (h, w, 4), np.uint8)
            a[:, :w // 3, 3] = 0
            Image.fromarray(a).save(f'{f}.a.png')
            Image.fromarray(s).save(f'{f}.s.png')
            Path(f'{f}.json').write_text(json.dumps(side if side is not None else {
                'px': w / 2, 'py': h / 2, 'ppt': 128, 'height': 1.0, 'anchors': {'muzzle': [0.62, 0.0]}, **more}))
            return a, s
        real = {f'prop/p{i:02d}': put(f'prop/p{i:02d}', *rng.integers(20, 700, 2)) for i in range(40)}
        for i in range(12):
            real[f'legs/walk#{i:02d}'] = put(f'legs/walk#{i:02d}', 60, 90, fps=30, loop=True)
        out.mkdir()
        (out / 'p99_a.webp').write_bytes(b'stale')
        atlas = pack(src, out)
        assert len(atlas['pages']) > 1, 'the test should need two pages'
        assert not (out / 'p99_a.webp').exists(), 'stale page kept'
        assert atlas['anims']['legs/walk'] == {'frames': [f'legs/walk#{i:02d}' for i in range(12)], 'fps': 30, 'loop': True}
        used = []
        for p in atlas['pages']:
            assert p['w'] <= PAGE and p['h'] <= PAGE
            pics = [np.asarray(Image.open(out / p[k]).convert('RGBA')) for k in ('albedo', 'surface')]
            assert all(i.shape == (p['h'], p['w'], 4) for i in pics)
            used.append((np.zeros((p['h'], p['w']), int), pics))
        assert atlas['sprites'].keys() == real.keys()
        for name, r in atlas['sprites'].items():
            taken, pics = used[r['page']]
            y, x, h, w = r['y'], r['x'], r['h'], r['w']
            taken[y - PAD:y + h + PAD, x - PAD:x + w + PAD] += 1
            a, s = (i[y:y + h, x:x + w] for i in pics)
            src_a, src_s = real[name]
            on = src_a[..., 3] > 0
            assert (a[..., 3] == src_a[..., 3]).all() and (a[on] == src_a[on]).all() and (s[on] == src_s[on]).all(), name
            edge = pics[0][y - PAD:y + h + PAD, x - PAD:x + w + PAD]
            assert (edge[0] == edge[PAD]).all() and (edge[:, -1] == edge[:, -1 - PAD]).all(), f'{name}: no bleed'
            assert (a[:, :w // 3, :3] == a[:, w // 3:w // 3 + 1, :3]).mean() > 0.5, f'{name}: no color under clear pixels'
        assert max(t.max() for t, _ in used) == 1, 'sprites overlap'
        first = {f.name: f.read_bytes() for f in out.iterdir()}
        pack(src, out)
        assert first == {f.name: f.read_bytes() for f in out.iterdir()}, 'not deterministic'

        def refuses(why):
            try:
                pack(src, out)
            except SystemExit as e:
                assert why in str(e), e
            else:
                raise AssertionError(f'accepted: {why}')
        (src / 'legs/walk#05.s.png').unlink()
        refuses('has no walk#05.s.png')
        for f in src.glob('legs/walk#05*'):
            f.unlink()
        refuses('has gaps')
        for f in src.glob('legs/*'):
            f.unlink()
        put('prop/huge', 2046, 10)
        refuses('too large')
    print('pack-sprites: all checks passed')


if __name__ == '__main__':
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--src', default=ROOT / 'art' / 'sprites')
    ap.add_argument('--out', default=ROOT / 'app' / 'src' / 'main' / 'assets')
    ap.add_argument('--test', action='store_true')
    opt = ap.parse_args()
    if opt.test:
        test()
        sys.exit()
    result = pack(opt.src, Path(opt.out) / 'sprites')
    made = icons(Path(opt.src).parent / 'icons', Path(opt.out) / 'icons')
    print(f'{len(result["sprites"])} sprites, {len(result["anims"])} animations, pages '
          + ', '.join(f'{p["w"]}x{p["h"]}' for p in result['pages']) + f', {len(made)} icons')
