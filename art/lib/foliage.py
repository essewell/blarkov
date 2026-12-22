"""Grass, reeds and leaves as real blades in one mesh. Seen from above a plant is a star of bent blades."""
import math

import numpy as np

from . import fields, model


def blades(root, heading, length, width, lean, mat, rng, segments=4, name='blades'):
    """One curved, tapering blade per row of root (n, 3). heading and lean are radians, lean is measured from
    vertical at the tip. The mesh carries 't', 0 at the root and 1 at the tip."""
    n, m = len(root), segments + 1
    s = np.linspace(0, 1, m)
    ang = lean[:, None] * (0.25 + 0.75 * s)                      # starts upright, droops
    piece = length[:, None] / segments
    out = np.concatenate([np.zeros((n, 1)), np.cumsum(np.sin(ang[:, 1:]) * piece, 1)], 1)
    up = np.concatenate([np.zeros((n, 1)), np.cumsum(np.cos(ang[:, 1:]) * piece, 1)], 1)
    w = width[:, None] * np.sqrt(np.clip(1 - s ** 2, 0.02, 1)) / 2
    dx, dy = np.cos(heading)[:, None], np.sin(heading)[:, None]
    sway = np.sin(s * 2.2) * rng.normal(0, 0.12, n)[:, None] * length[:, None]
    x, y, z = root[:, :1] + dx * out - dy * sway, root[:, 1:2] + dy * out + dx * sway, root[:, 2:3] + up
    roll = rng.normal(0, 0.5, n)[:, None]
    lx, ly, lz = -dy * w * np.cos(roll), dx * w * np.cos(roll), w * np.sin(roll)
    v = np.stack([np.stack([x - lx, y - ly, z - lz], -1), np.stack([x + lx, y + ly, z + lz], -1)], 2)
    base = (np.arange(n) * m * 2)[:, None] + np.arange(segments) * 2
    f = np.stack([base, base + 2, base + 3, base + 1], -1).reshape(-1, 4)
    return model.mesh(v.reshape(-1, 3), f, mat, name=name, smooth=180, attrs={'t': np.tile(np.repeat(s, 2), n)})


def grass(bounds, mat, density=1200, mask=None, height=0.2, width=0.014, lean=1.2, seed=0, clump=4.5, wind=20,
          ground=None):
    """Tufted grass. mask(x, y) 0..1 thins and shortens it, so it feathers out instead of stopping.
    wind is the direction most blades lean to, in degrees from +x. ground(x, y) gives the root heights."""
    rng = np.random.default_rng(seed)
    p = model.points_in(bounds, density, mask, seed)
    k = fields.noise(p[:, 0], p[:, 1], clump, 2, seed + 1)
    p = p[rng.random(len(p)) < fields.smooth(k, 0.25, 0.6) * 0.85 + 0.15]
    n = len(p)
    if not n:
        return None
    x, y = p[:, 0], p[:, 1]
    k, big = fields.noise(x, y, clump, 2, seed + 1), fields.noise(x, y, 0.7, 2, seed + 2)
    edge = mask(x, y) if mask is not None else np.ones(n)
    z = ground(x, y) if ground else np.zeros(n)
    head = math.radians(wind) + rng.normal(0, 1.1, n) + (big - 0.5) * 3
    tall = height * (0.4 + 0.9 * k) * (0.45 + 0.55 * edge) * rng.uniform(0.6, 1.4, n)
    return blades(np.column_stack([p, z]), head, tall, width * rng.uniform(0.7, 1.4, n),
                  np.clip(rng.normal(lean, 0.3, n), 0.2, 1.75), mat, rng, name='grass')


def reeds(points, mat, each=26, height=1.5, width=0.022, spread=0.12, seed=0, wind=20):
    """Clumps of tall reed, one at each (x, y) point."""
    rng = np.random.default_rng(seed)
    p = np.repeat(np.asarray(points, float)[:, :2], each, 0)
    n = len(p)
    a, r = rng.uniform(0, 2 * math.pi, n), spread * np.sqrt(rng.random(n))
    root = np.column_stack([p[:, 0] + np.cos(a) * r, p[:, 1] + np.sin(a) * r, np.zeros(n)])
    head = np.where(rng.random(n) < 0.4, math.radians(wind) + rng.normal(0, 0.6, n), a + rng.normal(0, 0.5, n))
    lean = np.clip(np.abs(rng.normal(0.55, 0.3, n)), 0.1, 1.5)
    return blades(root, head, height * rng.uniform(0.35, 1, n), width * rng.uniform(0.7, 1.5, n), lean, mat, rng, 6, 'reeds')


def canopy(radius, mat, bark, height=3.0, density=420, leaf=0.09, limbs=7, seed=0, bare=0.15):
    """A small wind-bitten tree crown: limbs with clusters of leaves at different heights. Returns its objects.
    bare is the share of dead limbs."""
    rng = np.random.default_rng(seed)
    objs, hubs = [], [(np.array([0, 0, height + 0.3]), radius * 0.35)]
    for i in range(limbs):
        a = i / limbs * 2 * math.pi + rng.normal(0, 0.25)
        r, z, bend = radius * rng.uniform(0.6, 0.95), height + rng.uniform(-0.6, 0.5), a + rng.normal(0, 0.4)
        path = model.smooth_path([(0, 0, height * 0.45),
                                  (math.cos(bend) * r * 0.45, math.sin(bend) * r * 0.45, z * 0.85),
                                  (math.cos(a) * r, math.sin(a) * r, z)], 6)
        objs.append(model.loft(path, np.linspace(0.055, 0.012, len(path)) * radius, bark, 8, name='limb'))
        if rng.random() > bare:
            hubs += [(path[k], radius * rng.uniform(0.2, 0.34)) for k in (len(path) // 2, len(path) - 1)]
    roots, heads, leans = [], [], []
    for c, r in hubs:
        n = max(1, int(density * r * r * 9))
        d = rng.normal(size=(n, 3))
        d[:, 2] = np.abs(d[:, 2]) * 0.8
        d /= np.linalg.norm(d, axis=1, keepdims=True)
        roots.append(c + d * (r * rng.uniform(0.55, 1.05, n))[:, None])
        heads.append(np.arctan2(d[:, 1], d[:, 0]) + rng.normal(0, 0.7, n))
        leans.append(rng.uniform(1.0, 2.0, n))
    root = np.vstack(roots)
    n = len(root)
    objs.append(blades(root, np.concatenate(heads), leaf * rng.uniform(0.7, 1.4, n),
                       leaf * 0.5 * rng.uniform(0.7, 1.2, n), np.concatenate(leans), mat, rng, 2, 'leaves'))
    return objs
