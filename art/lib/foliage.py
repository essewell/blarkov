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


# -- crowns that read as trees from above: limbs and twigs with flat, uneven sprays of leaves and gaps between ----------------------------


def _bough(rng, a, reach, z0, z1, droop=0.0, wiggle=0.0, k=3):
    """Path of one limb from the trunk top out to `reach` along heading `a`, rising to z1 then sagging by droop."""
    pts = [(0.0, 0.0, z0)]
    for i in range(1, k + 1):
        u = i / k
        w = rng.normal(0, wiggle) * u
        pts.append((math.cos(a + w) * reach * u, math.sin(a + w) * reach * u,
                    z0 + (z1 - z0) * math.sin(u * 1.4) - droop * u * u))
    return model.smooth_path(pts, 5)


def _sprays(rng, path, n, small, big, share_big, spread, lean, narrow=0.5, from_u=0.0, power=1.3):
    """n leaves scattered along a path, thinning toward its tip, each a flat spray fanned round the twig direction."""
    seg = np.diff(path, axis=0)
    u = from_u + (1 - from_u) * rng.random(n) ** power
    i = np.minimum((u * (len(path) - 1)).astype(int), len(path) - 2)
    f = (u * (len(path) - 1) - i)[:, None]
    root = path[i] + seg[i] * f
    head = np.arctan2(seg[i, 1], seg[i, 0]) + rng.normal(0, spread, n)
    side = rng.normal(0, 0.035, (n, 2))
    root = root + np.column_stack([side, np.zeros(n)])
    size = np.where(rng.random(n) < share_big, big, small) * rng.uniform(0.8, 1.2, n)
    return root, head, size, narrow * size, np.clip(rng.normal(lean, 0.2, n), 0.5, 1.7)


def _gather(parts):
    cols = list(zip(*parts))
    return [np.concatenate(c) if c else np.zeros(0) for c in map(list, cols)] if parts else None


def crown(kind, radius, height, leaf_mat, dark_mat, bark, seed=0):
    """A tree crown seen from above. kind: alder (dark, round, full), willow (long drooping sprays), thorn (half dead),
    bare (limbs only). Leaves lie in flat sprays along limbs and side twigs, thinning outward, with 25 to 35% gaps through
    which limbs and the ground show. Inner leaves are darker. Returns the objects."""
    rng = np.random.default_rng(seed)
    R = radius
    spec = dict(alder=dict(limbs=(7, 9), dead=0.08, small=0.075, big=0.2, big_share=0.4, twigs=(3, 5), leaves=1.0, narrow=0.55,
                           droop=0.1, wiggle=0.15, spread=1.0, lean=1.25),
                willow=dict(limbs=(10, 12), dead=0.0, small=0.14, big=0.32, big_share=0.35, twigs=(4, 6), leaves=0.9, narrow=0.22,
                            droop=0.9, wiggle=0.12, spread=0.7, lean=1.0),
                thorn=dict(limbs=(8, 10), dead=0.6, small=0.06, big=0.14, big_share=0.3, twigs=(3, 6), leaves=0.55, narrow=0.5,
                           droop=0.2, wiggle=0.45, spread=1.1, lean=1.35),
                bare=dict(limbs=(8, 10), dead=1.0, small=0.06, big=0.1, big_share=0.3, twigs=(4, 7), leaves=0.0, narrow=0.5,
                          droop=0.15, wiggle=0.4, spread=1.0, lean=1.3))[kind]
    objs, leafy = [], []
    n_limbs = int(rng.integers(*spec['limbs']))
    for i in range(n_limbs):
        a = i / n_limbs * 2 * math.pi + rng.normal(0, 0.3)
        reach = R * rng.uniform(0.7, 1.0)
        z0 = height * rng.uniform(0.6, 0.9)                                 # limbs leave the trunk at different heights and off the middle
        b = rng.uniform(0, 2 * math.pi)
        start = np.array([math.cos(b), math.sin(b), 0.0]) * R * rng.uniform(0.0, 0.25)
        path = _bough(rng, a, reach, z0, height + rng.uniform(-0.2, 0.5), spec['droop'] * rng.uniform(0.5, 1.3), spec['wiggle']) + start
        objs.append(model.loft(path, np.linspace(0.026, 0.007, len(path)) * R, bark, 7, name='limb'))
        dead = rng.random() < spec['dead']
        twigs = [path]
        for _ in range(int(rng.integers(*spec['twigs']))):
            u = rng.uniform(0.1, 0.9)
            j = int(u * (len(path) - 1))
            side = rng.choice((-1, 1)) * rng.uniform(0.4, 1.0)
            h = math.atan2(path[j + 1][1] - path[j][1], path[j + 1][0] - path[j][0]) + side
            L = R * rng.uniform(0.18, 0.4) * (1.2 if kind == 'willow' else 1.0)
            t = _bough(rng, h, L, path[j][2], path[j][2] + 0.15, spec['droop'] * (2.5 if kind == 'willow' else 1.0), spec['wiggle'] * 1.5, 2)
            t = t + path[j] * np.array([1, 1, 0])
            objs.append(model.loft(t, np.linspace(0.009, 0.0035, len(t)) * R, bark, 5, name='twig'))
            twigs.append(t)
            if kind == 'bare' and rng.random() < 0.7:                       # a fork on the twig
                t2 = _bough(rng, h + rng.choice((-1, 1)) * 0.7, L * 0.55, t[-3][2], t[-3][2] + 0.05, 0.0, 0.5, 2) + t[-3] * np.array([1, 1, 0])
                objs.append(model.loft(t2, np.linspace(0.008, 0.003, len(t2)) * R, bark, 4, name='twig'))
        if not dead and spec['leaves'] > 0:
            for t in twigs:
                n = int(spec['leaves'] * (260 if t is path else 190) * rng.uniform(0.7, 1.3) * (np.linalg.norm(t[-1] - t[0]) / R) ** 0.8)
                leafy.append(_sprays(rng, t, n, spec['small'] * 1.5, spec['big'] * 1.5, spec['big_share'], spec['spread'], spec['lean'],
                                     spec['narrow'], 0.05 if t is path else 0.0))
    if spec['leaves'] > 0:                                                  # a leafy leader over the middle: no pale star of bare limbs
        for _ in range(3):
            lead = _bough(rng, rng.uniform(0, 2 * math.pi), R * rng.uniform(0.3, 0.45), height * 0.95, height + rng.uniform(0.2, 0.5), spec['droop'], spec['wiggle'])
            objs.append(model.loft(lead, np.linspace(0.016, 0.007, len(lead)) * R, bark, 6, name='leader'))
            leafy.append(_sprays(rng, lead, int(spec['leaves'] * 150 * rng.uniform(0.8, 1.2)), spec['small'] * 1.5, spec['big'] * 1.5, spec['big_share'],
                                 spec['spread'], spec['lean'], spec['narrow'], 0.0, 0.9))
    if leafy:
        root, head, size, width, lean = _gather(leafy)
        inner = np.hypot(root[:, 0], root[:, 1]) < R * 0.5
        for sel, mat, nm in ((~inner, leaf_mat, 'leaves'), (inner, dark_mat, 'leaves_inner')):
            if sel.any():
                objs.append(blades(root[sel], head[sel], size[sel], width[sel], lean[sel], mat, rng, 2, nm))
    return objs


def bramble(kind, radius, leaf_mat, cane_mat, seed=0):
    """Low, open ground cover seen from above, under a metre high, ground showing through. kind: bramble (arching canes with a
    few small leaves), reed (a ragged clump of dead reed), sedge (tufts of drooping sedge blades round a gap)."""
    rng = np.random.default_rng(seed)
    objs = []
    if kind == 'bramble':
        n = int(rng.integers(6, 9))
        leafy = []
        for i in range(n):
            a = i / n * 2 * math.pi + rng.normal(0, 0.35)
            reach = radius * rng.uniform(0.55, 1.0)
            pts = [(0.0, 0.0, 0.05), (math.cos(a) * reach * 0.35, math.sin(a) * reach * 0.35, rng.uniform(0.45, 0.8)),
                   (math.cos(a + rng.normal(0, 0.25)) * reach, math.sin(a + rng.normal(0, 0.25)) * reach, rng.uniform(0.1, 0.45))]
            path = model.smooth_path(pts, 6)
            objs.append(model.loft(path, np.linspace(0.016, 0.006, len(path)), cane_mat, 5, name='cane'))
            leafy.append(_sprays(rng, path, int(rng.integers(30, 48)), 0.09, 0.17, 0.3, 1.2, 1.2, 0.5, 0.25))
        root, head, size, width, lean = _gather(leafy)
        objs.append(blades(root, head, size, width, lean, leaf_mat, rng, 2, 'leaves'))
    elif kind == 'reed':
        k = int(rng.integers(4, 7))
        pts = [(math.cos(a) * radius * rng.uniform(0.15, 0.6), math.sin(a) * radius * rng.uniform(0.15, 0.6))
               for a in rng.uniform(0, 2 * math.pi, k)]
        objs.append(reeds(pts, leaf_mat, 14, 0.95, 0.02, 0.22, seed, 20))
    else:
        k = int(rng.integers(5, 8))
        pts = np.array([(math.cos(a) * radius * rng.uniform(0.25, 0.75), math.sin(a) * radius * rng.uniform(0.25, 0.75))
                        for a in np.linspace(0, 2 * math.pi, k, endpoint=False) + rng.normal(0, 0.3, k)])
        each = 16
        p = np.repeat(pts, each, 0)
        n = len(p)
        a = rng.uniform(0, 2 * math.pi, n)
        root = np.column_stack([p[:, 0] + np.cos(a) * 0.05, p[:, 1] + np.sin(a) * 0.05, np.zeros(n)])
        head = np.arctan2(p[:, 1], p[:, 0]) + rng.normal(0, 0.9, n)
        objs.append(blades(root, head, rng.uniform(0.3, 0.65, n), np.full(n, 0.03) * rng.uniform(0.8, 1.4, n),
                           np.clip(rng.normal(1.0, 0.25, n), 0.3, 1.6), leaf_mat, rng, 4, 'sedge'))
    return objs
