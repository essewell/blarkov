"""The ground beyond the border of the map, made from plain patches of the shipped ground pictures.

    python art/edge.py        writes app/src/main/assets/map/edge_a/<name>.webp and edge_s/<name>.webp

marsh   8 x 8 tiles of grass and mud with nothing in it that could be recognised twice; repeats both ways.
paths   8 tiles long, repeats along x: what runs on past an exit. Rows (tiles): rails 0 to 2.5, road 2.5 to 8.5, yard slab 8.5 to 16.
Run it again after a new bake (`webp.py`). Needs Pillow with WebP and numpy. Output depends only on the inputs.
"""
from pathlib import Path

import numpy as np
from PIL import Image

MAP = Path(__file__).resolve().parents[1] / 'app' / 'src' / 'main' / 'assets' / 'map'
P = 64
# Windows of plain ground, x, y, w, h in tiles: no prop, no tree, no writing.
GRASS = [(1.5, 5, 5, 3.5), (86.3, 16, 4, 2.5), (39.2, 24.5, 3.4, 3.4), (73, 16.2, 2.7, 2.6)]
MUD = [(55.4, 39.8, 3.5, 2.5), (32, 38.4, 3.3, 2.5)]
ROAD = [(1.6, 12.4, 3.9, 2.5)]
SLAB = [(102.3, 46.6, 5, 3.4), (93, 52.4, 2.8, 2.4)]
RAILS = (32, 65.8, 8, 2.5)    # one whole length of track, so the sleepers meet where it repeats
RAILS_END = 110             # the track of the map ends here: the picture starts at the same sleeper


def ground(kind, x, y, w, h):
    x0, y0, x1, y1 = (round(v * P) for v in (x, y, x + w, y + h))
    out = np.zeros((y1 - y0, x1 - x0, 3))
    for cy in range(y0 // 512, (y1 - 1) // 512 + 1):
        for cx in range(x0 // 512, (x1 - 1) // 512 + 1):
            c = np.asarray(Image.open(MAP / f'ground_{kind}' / f'{cx}_{cy}.webp').convert('RGB'), float)
            ax, ay, bx, by = max(x0, cx * 512), max(y0, cy * 512), min(x1, cx * 512 + 512), min(y1, cy * 512 + 512)
            out[ay - y0:by - y0, ax - x0:bx - x0] = c[ay - cy * 512:by - cy * 512, ax - cx * 512:bx - cx * 512]
    return out


def noise(rng, h, w, cells):
    """Smooth noise 0..1 that repeats at both edges."""
    g = rng.random((max(1, round(cells * h / w)), cells))
    y = np.arange(h) * g.shape[0] / h
    x = np.arange(w) * g.shape[1] / w
    yi, xi = y.astype(int), x.astype(int)
    fy, fx = (y - yi)[:, None], (x - xi)[None]
    fy, fx = fy * fy * (3 - 2 * fy), fx * fx * (3 - 2 * fx)
    at = lambda j, i: g[np.ix_((yi + j) % g.shape[0], (xi + i) % g.shape[1])]
    return (at(0, 0) * (1 - fx) + at(0, 1) * fx) * (1 - fy) + (at(1, 0) * (1 - fx) + at(1, 1) * fx) * fy


def quilt(rng, windows, h, w, size=2.4, step=1.2):
    """Covers h x w tiles with soft-edged patches taken anywhere in the windows. Returns both pictures side by side in depth."""
    src = [np.dstack((ground('a', *q), ground('s', *q))) for q in windows]
    n = int(size * P)
    H, W = h * P, w * P
    out = np.zeros((H, W, 6))
    r = np.hypot(*np.meshgrid(np.linspace(-1, 1, n), np.linspace(-1, 1, n)))
    spots = [(j, i) for j in range(round(h / step)) for i in range(round(w / step))]
    for turn in range(2):       # the first turn only fills the canvas: soft edges need something below them
        for j, i in rng.permutation(spots):
            s = src[rng.integers(len(src))]
            sy, sx = rng.integers(s.shape[0] - n + 1), rng.integers(s.shape[1] - n + 1)
            m = np.clip((1.0 - r + (noise(rng, n, n, 6) - 0.5) * 0.5) / 0.3, 0, 1)[..., None]
            yy = (int((j + rng.random() * 0.6) * step * P) + np.arange(n)) % H
            xx = (int((i + rng.random() * 0.6) * step * P) + np.arange(n)) % W
            at = np.ix_(yy, xx)
            out[at] = out[at] * (1 - m) + s[sy:sy + n, sx:sx + n] * m
    return out


def save(name, p):
    for k, kind in enumerate('as'):
        f = MAP / f'edge_{kind}' / f'{name}.webp'
        f.parent.mkdir(exist_ok=True)
        Image.fromarray(np.clip(p[..., k * 3:k * 3 + 3] + 0.5, 0, 255).astype('uint8')).save(f, 'WEBP', quality=88, method=6)
        print(f, p.shape[:2], f.stat().st_size)


def main():
    rng = np.random.default_rng(7)
    grass, mud = quilt(rng, GRASS, 8, 8), quilt(rng, MUD, 8, 8)
    k = noise(rng, 512, 512, 4) * 0.6 + noise(rng, 512, 512, 9) * 0.3 + noise(rng, 512, 512, 40) * 0.1
    k = np.clip((k - 0.34) / 0.10, 0, 1)[..., None]
    save('marsh', mud * (1 - k) + grass * k)

    x, y, w, h = RAILS
    rails = np.dstack((ground('a', *RAILS), ground('s', *RAILS)))
    lead = np.dstack([ground(c, x - 0.5, y, 0.5, h) for c in 'as'])
    f = np.linspace(0, 1, 32)[None, :, None]
    rails[:, -32:] = rails[:, -32:] * (1 - f) + lead * f
    rails = np.roll(rails, round((x - RAILS_END) % 8 * P), axis=1)
    # Nobody sweeps the road out there: dry silt lies on it in patches, and the broken line down the middle is worn.
    road, silt = quilt(rng, ROAD, 6, 8), quilt(rng, MUD, 6, 8)
    k = noise(rng, 384, 512, 5) * 0.6 + noise(rng, 384, 512, 14) * 0.3 + noise(rng, 384, 512, 60) * 0.1
    road[..., :3] *= 1.35
    line = np.zeros((384, 512))
    line[189:195, np.arange(512) % 128 < 62] = 1
    line *= np.clip((noise(rng, 384, 512, 90) * 0.6 + noise(rng, 384, 512, 20) * 0.4 - 0.36) / 0.12, 0, 1) * 0.75
    road[..., :3] = road[..., :3] * (1 - line[..., None]) + np.array([176, 176, 166]) * line[..., None]
    k = np.clip((k - 0.50) / 0.12, 0, 1)[..., None] * 0.85
    road = road * (1 - k) + silt * k
    save('paths', np.concatenate((rails, road, quilt(rng, SLAB, 8, 8)))[:1024])


main()
