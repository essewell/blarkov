"""Props of the west road, the Chandlery and its yards, the main road and the Storm Drain: the first ten minutes of the game.

Kinds to build: signpost, milestone, telegraph_pole, bell_post, handcart, hay_cart, lorry, coach, road_barrier,
sandbags, tarp_stack, brazier, lantern, spar_stack, anchor_heap, drain_head, culvert_wing, drain_grating, fallen_block,
drift_wrack, tyre_pile, spilled_load, wire_down, buoy, chain_pile.
How a builder looks is in areas/__init__.py. Look at yours with art/map/show.py first_walk.

Everything here is seen from straight above at 64 px per tile, so a prop has to be read by its outline, the thickness of
its parts (the lighting does that), the colour of its top faces and the wear on them. Vertical faces do not show; paint,
rust, moss, chalk and water marks go where the camera can see them.
"""
import math

import bpy
import numpy as np

from lib import fields, foliage, mats, model
from lib.mats import PAL, Surf
from lib.nodes import shade

import props

PROPS = {}
_MATS = {}


def _cached(key, make):
    """One material per recipe in a scene. A cache entry from an earlier scene is dead and is made again."""
    m = _MATS.get(key)
    try:
        if m is not None and bpy.data.materials.get(m.name) is m:
            return m
    except ReferenceError:
        pass
    m = _MATS[key] = make()
    return m


def prop(fn):
    PROPS[fn.__name__] = fn
    return fn


# -- shared materials -----------------------------------------------------------------------------------------------------


def _weather(g, s, flow='y', streak=0.5, blotch=0.4, panel=None, seams=0.5, oil=0.0):
    """What a year of rain does to a painted top: big uneven tone, streaks running to the edges, grease, panel seams.
    flow is the way water runs in the object's own axes."""
    p = g.p
    big = g.noise(g.warp(p, 1.1, 0.3), 0.8, 5, 0.62)
    s.color = s.color * (1.0 - blotch * 1.0 + big * blotch * 2.0)
    q = g.vec(p.x * 7.0, p.y * 0.55, p.z * 7.0) if flow == 'y' else g.vec(p.x * 0.55, p.y * 7.0, p.z * 7.0)
    st = g.noise(g.warp(q, 3, 0.05), 1.0, 5, 0.62)
    s.color = g.mix(s.color, shade(PAL['soot'], 1.7), g.step(st, 0.5, 0.8) * streak * 0.8)
    s.color = g.mix(s.color, shade(PAL['pewter'], 0.85), g.step(st, 0.32, 0.12) * streak * 0.5)
    if oil:
        spot = g.step(g.noise(g.warp(p, 2.2, 0.2), 2.6, 4, 0.6), 0.62, 0.8) * oil
        s.color = g.mix(s.color, shade(PAL['soot'], 0.8), spot * 0.8)
        s.gloss = g.mix(s.gloss, 0.8, spot)
    if panel:
        lx, ly = g.local.x, g.local.y
        line = 0.0
        for pitch, v in ((panel[0], lx), (panel[1], ly)):
            if pitch:
                d = ((v / pitch + 0.5).frac() - 0.5).abs() * pitch
                line = g.step(d, 0.012, 0.004).max(line)
        s.color = g.mix(s.color, shade(PAL['soot'], 1.2), line * seams)
        s.h = s.h - line * 0.006
    return s


def _paint(color='bottle', seed=0, rust=0.4, fade=0.5, wear=0.5, grime=0.4, wet=0.0, moss=0.0, edge=0.03, flow='y', streak=0.5,
           blotch=0.4, panel=None, oil=0.0):
    """Painted steel with the weather on it: moss on the upward faces and in the seams, rain streaks, panel lines."""
    def build(g):
        s = _weather(g, mats.painted_steel.surf(g, color, rust=rust, fade=fade), flow, streak, blotch, panel, 0.5, oil)
        if moss:
            crev = 1.0 - g.ao(0.1, local=True)
            m = g.step(g.noise(g.warp(g.p, 4, 0.12), 7, 6, 0.62) * 0.7 + crev * 0.45 + g.up * 0.25, 1.15 - moss * 0.55, 1.32 - moss * 0.55)
            mc = g.mix(shade(PAL['sedge'], 0.5), shade(PAL['sedge'], 0.95), g.noise(g.p, 40, 3))
            s.color = g.mix(s.color, mc, m * 0.85)
            s.gloss = g.mix(s.gloss, 0.08, m)
            s.h = s.h + m * g.noise(g.p, 60, 3) * 0.004
        return s
    key = ('paint', color, seed, rust, fade, wear, grime, wet, moss, edge, flow, streak, blotch, panel, oil)
    return _cached(key, lambda: mats.custom(f'paint_{color}_{seed}', build, wear=wear, grime=grime, wet=wet, seed=seed, edge=edge))


def _wood(seed=0, wear=0.6, grime=0.5, wet=0.0, board=None, axis='x', color='plank'):
    if board:
        return mats.planks(board=board, axis=axis, color=color, wear=wear, grime=grime, wet=wet, seed=seed, space='object')
    return mats.worn_wood(axis=axis, color=color, wear=wear, grime=grime, wet=wet, seed=seed, space='object', edge=0.012)


def _wood_w(seed=0, flow='x', dark=0.8, wet=0.0, wear=0.8, grime=0.8):
    """Timber that has been out in all weathers: silvered, streaked, mossy where it stays wet."""
    def build(g):
        s = mats.worn_wood.surf(g, 'x', 'plank')
        s.color = s.color * dark
        s = _weather(g, s, flow, 0.6, 0.55, None)
        sil = g.step(g.noise(g.warp(g.p, 3, 0.1), 2.0, 5, 0.6), 0.45, 0.8)
        s.color = g.mix(s.color, shade(PAL['pewter'], 0.55), sil * 0.5)
        return s
    return _cached(('woodw', seed, flow, dark, wet, wear, grime), lambda: mats.custom('woodw', build, wear=wear, grime=grime, wet=wet, seed=seed, edge=0.012))


def _iron(seed=0, rust=0.7, wear=0.5, grime=0.5):
    return mats.rusted_steel(clean=1.0 - rust, wear=wear, grime=grime, seed=seed, space='object', edge=0.02)


def _tarp_mat(color='canvas', seed=0, wet=0.3, mildew=0.4):
    """Rubberised canvas that holds water in its hollows: the mesh carries 'pool' (0..1) where rain stands."""
    def build(g):
        s = mats.canvas.surf(g, color)
        s.color = s.color * 0.62
        pool = g.attr('pool')
        streak = g.noise(g.vec(g.p.x * 1.4, g.p.y * 7.0, g.p.z), 1.0, 5, 0.65)
        mil = g.step(g.noise(g.warp(g.p, 3, 0.1), 3.2, 6, 0.62) * 0.65 + streak * 0.35, 0.62, 0.9) * mildew
        s.color = g.mix(s.color, shade(PAL['soot'], 1.6), mil * 0.45)
        s.color = g.mix(s.color, shade(PAL['sedge'], 0.5), mil * 0.22)
        ring = g.step((pool - 0.12).abs(), 0.1, 0.0)                               # tide line of a dried pool
        s.color = g.mix(s.color, shade(PAL['silt'], 0.85), ring * 0.35)
        wetm = g.step(pool, 0.1, 0.4)
        s.color = g.mix(s.color, shade(PAL['eel'], 0.8), wetm * 0.7)
        s.gloss = g.mix(g.mix(0.16, 0.4, g.up * g.noise(g.p, 3, 3)), 0.96, wetm)
        s.h = s.h * 0.5
        return s
    return _cached(('tarp', color, seed, wet, mildew), lambda: mats.custom(f'tarp_{color}_{seed}', build, wear=0.15, grime=0.35, wet=wet, seed=seed, edge=0.03))


def _moss_stone(seed=0, moss=0.6, wet=0.2):
    """Cut stone or concrete with moss on top and in the cracks."""
    def build(g):
        s = mats.concrete.surf(g, crack=0.5, stain=0.7)
        crev = 1.0 - g.ao(0.12, local=True)
        m = g.step(g.noise(g.warp(g.p, 3, 0.15), 5, 6, 0.62) * 0.7 + crev * 0.35 + g.up * 0.3, 1.1 - moss * 0.6, 1.3 - moss * 0.6)
        mc = g.mix(shade(PAL['sedge'], 0.42), shade(PAL['sedge'], 0.9), g.noise(g.p, 30, 3))
        s.color = g.mix(s.color, mc, m * 0.9)
        s.gloss = g.mix(s.gloss, 0.1, m)
        s.h = s.h + m * g.noise(g.p, 50, 3) * 0.006
        return s
    return _cached(('stone', seed, moss, wet), lambda: mats.custom(f'mossstone_{seed}', build, wear=0.55, grime=0.5, wet=wet, seed=seed, edge=0.03))


def _mask(name, fn, bounds, ppm=80):
    return fields.Mask(name, fn, bounds, ppm)


def _strokes(segs, width=0.035, rough=0.35, seed=0):
    """Hand chalk: a mask function drawing (x0, y0, x1, y1) segments, a little uneven."""
    def fn(x, y):
        x, y = np.asarray(x, float), np.asarray(y, float)
        best = np.full(x.shape, 9.0)
        for (a, b, c, d) in segs:
            dx, dy = c - a, d - b
            t = np.clip(((x - a) * dx + (y - b) * dy) / max(dx * dx + dy * dy, 1e-9), 0, 1)
            wob = (fields.noise(x * 1.0, y * 1.0, 22, 2, seed) - 0.5) * rough * width
            best = np.minimum(best, np.hypot(x - a - t * dx, y - b - t * dy) + wob)
        return fields.smooth(best, width, width * 0.35)
    return fn


# -- shared parts ---------------------------------------------------------------------------------------------------------


def _blur(a, r):
    if r < 1:
        return a
    for ax in (0, 1):
        c = np.cumsum(np.pad(a, [(r + 1, r) if i == ax else (0, 0) for i in (0, 1)], mode='edge'), axis=ax)
        n = a.shape[ax]
        a = (np.take(c, np.arange(2 * r + 1, 2 * r + 1 + n), axis=ax) - np.take(c, np.arange(0, n), axis=ax)) / (2 * r + 1)
    return a


def _hf(size, zfn, mat, res=48, at=(0, 0, 0), rot=0, inside=None, pool=0.0, smooth=70, name='hf'):
    """A height field like model.grid, which also writes 'pool': how far each point lies below its neighbourhood, so
    tarpaulins can show standing water. pool is the depth in metres that counts as full."""
    w, h = size
    if inside is not None:
        res = max(res, 72)                                                    # a cut-out edge is made of whole cells: fine cells keep it from stepping
    nx, ny = max(2, round(w * res)) + 1, max(2, round(h * res)) + 1
    x, y = np.meshgrid(np.linspace(-w / 2, w / 2, nx), np.linspace(-h / 2, h / 2, ny))
    z = np.array(np.broadcast_to(np.asarray(zfn(x, y), float), x.shape))
    i = (np.arange(ny - 1)[:, None] * nx + np.arange(nx - 1)).ravel()
    f = np.stack([i, i + 1, i + nx + 1, i + nx], -1)
    if inside is not None:
        f = f[np.asarray(inside(x, y), bool).ravel()[f].all(axis=1)]
    attrs = None
    if pool:
        zb = _blur(_blur(z, max(2, int(0.18 * res))), max(2, int(0.18 * res)))
        gy, gx = np.gradient(z, 1 / res)
        level = np.clip(1.0 - np.hypot(gx, gy) * 2.5, 0, 1)                 # water stands on the flat, it does not stand on a skirt
        attrs = {'pool': (np.clip((zb - z) / pool, 0, 1) * level).ravel()}
    return model.mesh(np.stack([x, y, z], -1).reshape(-1, 3), f, mat, at, rot, name, smooth, attrs)


def _rope(pts, r=0.014, seed=0, wet=0.3):
    return model.rope(pts, r, mats.rope(wear=0.5, grime=0.6, wet=wet, seed=seed, space='object'), per=0, sides=6)


def _wire(pts, r=0.011, seed=0, rust=0.6):
    return model.tube(pts, r, _iron(seed, rust, 0.3, 0.4), sides=6, per=6)


def _tyre(at, r=0.5, wd=0.26, seed=0, flat=0.0):
    """A tyre standing on its edge, axle along y: seen from above it is a dark rounded strip."""
    rub = mats.rubber(wear=0.5, grime=0.75, wet=0.25, seed=seed, space='object')
    k = wd / 2
    prof = [(0, -k), (r * 0.6, -k), (r - 0.07, -k), (r - 0.02, -k + 0.03), (r, -k * 0.55), (r, k * 0.55), (r - 0.02, k - 0.03), (r - 0.07, k),
            (r * 0.6, k), (0, k)]
    t = model.lathe(prof, rub, (at[0], at[1], at[2]), (90, 0, 0), segments=44, smooth=40)
    return t


def _fabric(size, over, mat, seed=0, res=52, at=(0, 0, 0), rot=0, inside=None, folds=0.025, pool=0.025, hang_to=0.0):
    """Cloth lying over whatever `over(x, y)` says is underneath, taut across the tops, hanging off the sides, with
    folds running downhill and rain pooled in the hollows."""
    w, h = size

    def zfn(x, y):
        under = np.asarray(over(x, y), float)
        o = under.copy()
        for _ in range(res * 6):
            q = np.pad(o, 1, mode='edge')
            o = np.maximum((q[2:, 1:-1] + q[:-2, 1:-1] + q[1:-1, 2:] + q[1:-1, :-2]) / 4 - 2.4 / res ** 2, under)
        gy, gx = np.gradient(o, 1 / res)
        slope = np.hypot(gx, gy)
        hang = fields.smooth(slope, 0.2, 1.0)
        along = (x * gy - y * gx) / np.maximum(slope, 1e-6)
        r = fields.noise(along + (fields.noise(x, y, 3, 2, seed + 5) - 0.5) * 0.1, 0 * x, 9, 2, seed + 11)
        pleat = (1 - np.abs(r * 2 - 1)) ** 2 * folds * 1.6 * hang
        return np.maximum(o, hang_to) + 0.006 + pleat + model.crumple(x, y, 2.2, folds * 0.5, seed) * (1 - hang * 0.6)

    return _hf(size, zfn, mat, res, at, rot, inside, pool, name='cloth')


def _bumps(boxes):
    """A height function from rounded boxes (cx, cy, hx, hy, top, softness): the shape of cargo under a cloth."""
    def over(x, y):
        z = np.zeros_like(x)
        for cx, cy, hx, hy, top, soft in boxes:
            dx = np.maximum(np.abs(x - cx) - hx, 0)
            dy = np.maximum(np.abs(y - cy) - hy, 0)
            d = np.hypot(dx, dy)
            z = np.maximum(z, top * np.clip(1 - d / soft, 0, 1) ** 0.6)
        return z
    return over


# -- vehicles -------------------------------------------------------------------------------------------------------------


def _lorry_cab(parts, xf, W, col, seed, rng, open_top=False, moss=0.4):
    """Bonnet, wings, cab and their fittings. xf is the front of the bumper."""
    body = _paint(col, seed, 0.5, 0.6, 0.55, 0.5, moss=moss)
    dark = _paint('steel', seed + 1, 0.4, 0.7, 0.6, 0.75)
    black = _iron(seed + 2, 0.6, 0.4, 0.6)
    if not open_top:                                                                              # the bonnet is up in a stripped one
        parts.append(model.box((0.95, 1.3, 0.62), body, (xf - 1.1, 0, 0.82), bevel=0.1, segments=4))
        parts.append(model.box((0.9, 0.04, 0.02), dark, (xf - 1.08, 0, 1.44), bevel=0.006))       # the crease down the middle
        for sgn in (-1, 1):
            for k in range(6):
                parts.append(model.box((0.035, 0.22, 0.012), black, (xf - 0.72 - k * 0.1, sgn * 0.5, 1.4 - 0.025 * abs(k - 2.5)), bevel=0.003))
            parts.append(model.box((0.8, 0.012, 0.5), dark, (xf - 1.1, sgn * 0.655, 0.86), bevel=0.003))
    parts.append(model.box((0.1, 1.0, 0.7), dark, (xf - 0.12, 0, 0.72), bevel=0.02))            # radiator
    parts.append(model.cylinder(0.05, 0.06, mats.brass(wear=0.7, grime=0.7, seed=seed, space='object'), (xf - 0.2, 0, 1.43), segments=14))
    parts.append(model.box((0.14, W + 0.04, 0.16), dark, (xf - 0.06, 0, 0.3), bevel=0.03))      # bumper
    for sgn in (-1, 1):
        lamp = mats.glass(dirt=0.7, seed=seed, space='object')
        parts.append(model.lathe([(0, 0), (0.12, 0), (0.13, 0.03), (0.1, 0.12), (0, 0.15)], lamp, (xf - 0.16, sgn * 0.62, 1.0), (0, 90, 0), segments=18))
        parts.append(model.box((0.95, 0.34, 0.05), dark, (xf - 1.0, sgn * 0.88, 0.8), bevel=0.02))     # wings
        parts.append(model.box((0.8, 0.26, 0.05), dark, (xf - 2.0, sgn * 0.88, 0.55), bevel=0.015))    # running board
    parts.append(model.tube([(xf + 0.2, 0.0, 0.52), (xf - 0.05, 0.0, 0.5)], 0.018, black, per=0, sides=6))  # starting handle
    cab_x = xf - 1.85
    if open_top:                                                                                  # a stripped cab: floor, scuttle, seat frame
        floor = _wood(seed + 3, 0.8, 0.9, board=0.15, axis='x')
        parts.append(model.box((1.2, 1.78, 0.06), floor, (cab_x, 0, 0.7), bevel=0.008))
        parts.append(model.box((0.1, 1.8, 1.05), body, (xf - 1.5, 0, 0.7), bevel=0.02))
        parts.append(model.box((0.1, 1.8, 0.95), body, (cab_x - 0.62, 0, 0.7), bevel=0.02))
        for sgn in (-1, 1):
            parts.append(model.box((1.25, 0.06, 0.1), body, (cab_x, sgn * 0.89, 0.72), bevel=0.012))
            for px in (-0.6, 0.0, 0.6):
                parts.append(model.box((0.05, 0.05, 1.3), body, (cab_x + px, sgn * 0.88, 0.7), bevel=0.01))
        parts.append(model.tube([(xf - 1.6, 0.4, 1.4), (xf - 1.45, 0.4, 1.1), (xf - 1.35, 0.4, 0.8)], 0.02, black, per=0, sides=8))
        ring = [(xf - 1.55 + 0.04 * math.sin(a), 0.4 + 0.2 * math.cos(a), 1.42 + 0.0) for a in np.linspace(0, 2 * math.pi, 14)]
        parts.append(model.tube(ring + ring[:1], 0.018, black, per=0, sides=6))
        for k in range(5):                                                                        # seat springs, the cloth gone
            parts.append(model.tube([(cab_x - 0.45 + k * 0.0, -0.8 + 0.4 * k, 0.78), (cab_x - 0.45, -0.8 + 0.4 * k + 0.1, 1.0)], 0.014, black, per=0, sides=6))
        parts.append(model.box((0.05, 1.5, 0.05), black, (cab_x - 0.5, 0.0, 1.0), bevel=0.008))
        return
    parts.append(model.box((1.22, 1.8, 1.32), body, (cab_x, 0, 0.8), bevel=0.07, segments=3))
    nx, ny = 60, 40
    roof = _hf((1.3, 1.86), lambda x, y: 2.14 + 0.06 * (1 - (y / 0.93) ** 2) + (fields.noise(x, y, 2.4, 3, seed) - 0.5) * 0.035 -
               0.04 * np.exp(-((x - 0.2) ** 2 + (y + 0.3) ** 2) / 0.05) - 0.03 * np.exp(-((x + 0.25) ** 2 + (y - 0.4) ** 2) / 0.03),
               _paint(col, seed + 4, 0.75, 0.85, 0.8, 0.9, wet=0.4, moss=moss * 1.8, streak=0.9, blotch=0.6, panel=(0.0, 0.46)),
               60, (cab_x, 0, 0), name='cabroof', inside=lambda x, y: (np.abs(x) < 0.65) & (np.abs(y) < 0.93))
    parts.append(roof)
    parts.append(model.box((0.3, W + 0.02, 0.03), dark, (xf - 1.18, 0, 2.12), bevel=0.01))        # sun peak over the screen
    for sgn in (-1, 1):
        parts.append(model.box((1.3, 0.05, 0.05), dark, (cab_x, sgn * 0.9, 2.1), bevel=0.01))
    parts.append(model.box((0.16, 0.16, 0.08), dark, (cab_x - 0.2, 0.3, 2.2), bevel=0.02))


def _lorry_wheels(parts, xs, seed, W, bare=False, r=0.5):
    for k, x in enumerate(xs):
        for sgn in (-1, 1):
            if bare:
                parts.append(model.cylinder(0.2, 0.2, _iron(seed + k, 0.8, 0.6, 0.6), (x, sgn * 0.82 - 0.1, r - 0.03), (90, 0, 0), segments=18))
                parts.append(model.box((0.5, 0.3, 0.3), _wood(seed + k, 0.8, 0.8), (x, sgn * 0.82, 0.0), bevel=0.01))       # chocked on timber
            else:
                parts.append(_tyre((x, sgn * 0.83, r - 0.03), r, 0.26, seed + k * 2 + (sgn > 0)))


def _lorry_chassis(parts, x0, x1, seed):
    rail = _iron(seed, 0.75, 0.6, 0.7)
    for sgn in (-1, 1):
        parts.append(model.box((x1 - x0, 0.11, 0.18), rail, ((x0 + x1) / 2, sgn * 0.46, 0.5), bevel=0.012))
    for x in np.linspace(x0 + 0.2, x1 - 0.2, 5):
        parts.append(model.box((0.08, 0.95, 0.08), rail, (x, 0, 0.55), bevel=0.01))


@prop
def lorry(at=(0, 0), rot=0, seed=0, variant=0, w=5.0, h=2.0, height=2.2, **_):
    rng = np.random.default_rng(seed)
    v = variant % 4
    L, W = float(w), 1.84
    xf = L / 2
    col = ('bottle', 'steel', 'bottle', 'steel')[(seed >> 2) % 4] if v != 2 else ('oxide', 'bottle')[seed % 2]
    parts = []
    bed_x0, bed_x1 = -L / 2, xf - 2.35
    B = bed_x1 - bed_x0
    cx = (bed_x0 + bed_x1) / 2
    _lorry_chassis(parts, -L / 2, xf - 0.1, seed)
    _lorry_cab(parts, xf, W, col, seed, rng, open_top=(v == 3), moss=0.35 if v != 3 else 0.6)
    _lorry_wheels(parts, (xf - 0.8, bed_x0 + 0.85), seed, W, bare=(v == 3))
    for x in (xf - 0.8, bed_x0 + 0.85):                                                            # mudguards over the wheels
        for sgn in (-1, 1):
            parts.append(model.box((1.05 if x > 0 or v != 3 else 1.1, 0.34, 0.04), _paint('steel', seed + 7, 0.6, 0.7, 0.6, 0.6),
                                   (x, sgn * 0.83, 1.02 if x < xf - 1 else 0.92), bevel=0.012))
    plank = _wood(seed + 11, 0.75, 0.7, board=0.14, axis='x')
    side_wood = _wood(seed + 12, 0.75, 0.7)
    crate = lambda s, x, y, z, a=0, ww=0.7, hh=0.6, ht=0.55: _on(props.crate((x, y), a, s, w=ww, h=hh, height=ht), z)

    if v == 0:                                                                                      # canvas tilt torn over its hoops
        parts.append(model.box((B, W, 0.1), side_wood, (cx, 0, 0.82), bevel=0.01))
        parts.append(_boards(B, W, 1.0, seed, 0.14, plank, gaps=0.15))
        hoops = np.linspace(bed_x0 + 0.2, bed_x1 - 0.2, 5)
        hoop = _iron(seed + 13, 0.7, 0.5, 0.5)
        for hx in hoops:
            arc = [(hx, 0.88 * math.sin(a), 1.0 + 1.07 * math.cos(a)) for a in np.linspace(-1.35, 1.35, 12)]
            parts.append(model.tube(arc, 0.022, hoop, per=0, sides=8))
        for s, (px, py) in enumerate(((cx - 0.2, 0.2), (cx + 0.3, -0.3))):                          # what the tear shows
            parts.append(crate(seed + s, px, py, 1.0, rng.uniform(-30, 30), 0.7, 0.6, 0.5))
        parts.append(_sacks(rng, (cx - 0.5, -0.25), 3, 1.0, seed))
        tx, ty, ax, ay = cx + 0.15, 0.1, 0.62 * B / 2.6, 0.5

        def over(x, y):
            arch = 1.0 + 1.04 * np.sqrt(np.clip(1 - (y / 0.9) ** 4, 0, 1))
            sag = 0.0
            for hx in hoops:
                sag = np.maximum(sag, np.exp(-((x + cx - hx) / 0.22) ** 2))
            return arch - 0.15 * (1 - sag) * np.clip(1 - (y / 0.9) ** 4, 0, 1)

        def intact(x, y):
            wob = (fields.noise(x + cx, y, 5, 3, seed + 3) - 0.5) * 0.9
            d = ((x + cx - tx) / ax) ** 2 + ((y - ty) / ay) ** 2
            gone = d < 1.0 + wob
            ragged = (x + cx > bed_x1 - 0.45) & (np.abs(y) > 0.6) & (fields.noise(x + cx, y, 6, 2, seed + 9) > 0.5)   # frayed at the front
            return ~(gone | ragged) & (np.abs(x) < B / 2 - 0.01) & (np.abs(y) < 0.93)

        cloth = _hf((B, 1.88), lambda x, y: over(x, y) + model.crumple(x, y, 3, 0.02, seed) + 0.006,
                    _tarp_mat(('webbing', 'canvas', 'oilskin')[(seed >> 3) % 3], seed, 0.35, 0.5), 84, (cx, 0, 0), inside=intact, pool=0.03, name='tilt')
        parts.append(cloth)
        for k in range(3):                                                                           # lashing over the top
            hx = hoops[k + 1] - cx
            pts = [(hx, y, float(over(np.array(hx), np.array(y))) + 0.03 + model.crumple(np.array(hx), np.array(y), 3, 0.02, seed) * 0)
                   for y in np.linspace(-0.98, 0.98, 13)]
            parts.append(_rope(pts, 0.016, seed + k))
        parts.append(model.box((0.03, 1.5, 0.02), side_wood, (bed_x0 + 0.03, 0, 1.78), bevel=0.004))
    elif v == 1:                                                                                    # bare plank bed with rope and a few crates
        parts.append(model.box((B, W, 0.1), side_wood, (cx, 0, 0.82), bevel=0.01))
        parts.append(_boards(B, W, 1.0, seed, 0.14, plank, gaps=0.22))
        for sgn in (-1, 1):
            parts.append(model.box((B, 0.05, 0.34), side_wood, (cx, sgn * 0.9, 1.0), bevel=0.01))   # drop sides
            for sx in np.linspace(bed_x0 + 0.1, bed_x1 - 0.1, 5):
                parts.append(model.box((0.07, 0.07, 0.62), side_wood, (sx, sgn * 0.93, 0.95), bevel=0.01))
        spots = [(cx - 0.55, -0.3, 8), (cx - 0.5, 0.35, -12), (cx + 0.35, -0.1, 3)]
        for s, (px, py, a) in enumerate(spots):
            parts.append(crate(seed + s, px, py, 1.0, a, 0.6 + 0.1 * s, 0.55, 0.5 + 0.1 * (s % 2)))
        parts.append(_on(props.barrel((cx + 0.2, 0.55), 0, seed + 2), 1.0))
        parts.append(model.box((0.5, 0.35, 0.03), _tarp_mat('oilskin', seed, 0.3, 0.6), (cx - 0.55, -0.3, 1.5), bevel=0.01))
        for k, px in enumerate((cx - 0.2, cx + 0.1)):                                                # rope across the load
            parts.append(_rope([(px + rng.normal(0, 0.02), -0.95, 1.02), (px, -0.3, 1.28), (px + 0.03, 0.4, 1.3), (px, 0.95, 1.02)], 0.016, seed + k))
        parts.append(model.box((0.03, W - 0.1, 0.34), side_wood, (bed_x0 + 0.02, 0, 1.0), bevel=0.006))
    elif v == 2:                                                                                    # box body, roof torn, a door ajar
        wall = _paint(col, seed + 20, 0.55, 0.65, 0.55, 0.6, moss=0.5)
        inner = _wood(seed + 21, 0.9, 0.95, board=0.15, axis='x')
        top = 2.17
        parts.append(model.box((B, W, 0.08), inner, (cx, 0, 0.96), bevel=0.008))
        for sgn in (-1, 1):
            parts.append(model.box((B, 0.07, top - 0.96), wall, (cx, sgn * (W / 2 - 0.035), 0.96), bevel=0.01))
        parts.append(model.box((0.07, W, top - 0.96), wall, (bed_x1 - 0.035, 0, 0.96), bevel=0.01))
        for k, (px, py, a) in enumerate(((cx - 0.4, 0.4, 14), (cx + 0.2, -0.45, -8))):
            parts.append(crate(seed + 30 + k, px, py, 1.04, a, 0.7, 0.55, 0.7))
        parts.append(_sacks(rng, (cx - 0.55, -0.45), 3, 1.04, seed + 5))
        tx, ty = cx - 0.25, 0.35
        rib = _paint(col, seed + 22, 0.7, 0.7, 0.6, 0.7)

        def roof_ok(x, y):
            wob = (fields.noise(x + cx, y, 4.5, 3, seed + 3) - 0.5) * 0.5
            d = ((x + cx - tx) / 0.8) ** 2 + ((y - ty) / 0.62) ** 2
            return ~(d < 1.0 + wob) & (np.abs(x) < B / 2 + 0.01) & (np.abs(y) < W / 2 + 0.02)

        parts.append(_hf((B + 0.02, W + 0.04), lambda x, y: top + 0.03 * (1 - (y / 0.95) ** 2) + 0.012 * np.sin((x + cx) * 7.5) +
                         (fields.noise(x, y, 2.2, 3, seed) - 0.5) * 0.03, _paint(col, seed + 23, 0.65, 0.7, 0.55, 0.7, moss=0.9), 60,
                         (cx, 0, 0), inside=roof_ok, name='boxroof'))
        parts.append(model.box((0.06, W + 0.06, 0.07), rib, (bed_x1 - 0.03, 0, top - 0.02), bevel=0.012))
        d1 = model.box((0.05, 0.9, 1.15), wall, (0, 0, 0), bevel=0.01)                                # the one rear door still hung, ajar
        parts.append(model.group([d1], (bed_x0 + 0.02, W / 2 - 0.02, 1.0), 0))
        d1.location = (0.0, -0.45, 0.0)
        d1.parent.rotation_euler = (0, 0, math.radians(-14))
        parts.append(model.box((0.1, 0.25, 0.1), _iron(seed + 24, 0.8, 0.5, 0.6), (bed_x0 + 0.1, -0.7, 0.96), bevel=0.01))
    else:                                                                                           # stripped, bonnet up, wheels gone
        parts.append(model.box((B, 0.1, 0.12), _iron(seed + 30, 0.8, 0.6, 0.7), (cx, 0.5, 0.82), bevel=0.01))
        parts.append(model.box((B, 0.1, 0.12), _iron(seed + 31, 0.8, 0.6, 0.7), (cx, -0.5, 0.82), bevel=0.01))
        for bx in np.linspace(bed_x0 + 0.1, bed_x1 - 0.1, 6):
            parts.append(model.box((0.1, W - 0.1, 0.1), _iron(seed + 32, 0.7, 0.6, 0.7), (bx, 0, 0.92), bevel=0.01))
        for k, bx in enumerate(np.linspace(bed_x0 + 0.1, bed_x1 - 0.1, 6)):                          # a few floor boards left
            if rng.random() < 0.55:
                parts.append(model.board(rng.uniform(0.45, 1.0), 0.14, 0.035, plank, seed + k, (bx + rng.uniform(-0.03, 0.03), rng.uniform(-0.5, 0.5), 1.02),
                                         90 + rng.normal(0, 3)))
        parts.append(_on(_tyre((0, 0, 0), 0.5, 0.26, seed + 40), 0.0))                                # the spare, lying on the bed
        parts[-1].rotation_euler = (0, 0, 0)
        parts[-1].location = (cx - 0.3, 0.3, 1.04)
        # engine bay: bonnet up on its hinge at the cab, engine standing in the open
        eng = _iron(seed + 33, 0.55, 0.55, 0.8)
        parts.append(model.box((0.75, 0.55, 0.45), eng, (xf - 1.35, 0, 0.62), bevel=0.04))            # block
        parts.append(model.box((0.7, 0.4, 0.08), _iron(seed + 34, 0.4, 0.4, 0.7), (xf - 1.35, 0, 1.06), bevel=0.02))    # head and rocker cover
        parts.append(model.cylinder(0.24, 0.05, _iron(seed + 35, 0.5, 0.5, 0.6), (xf - 0.45, 0, 0.9), (0, 90, 0), segments=20))
        parts.append(model.tube([(xf - 0.6, 0.1, 0.8), (xf - 1.0, 0.25, 1.0), (xf - 1.2, 0.2, 0.95)], 0.025, mats.rubber(wear=0.7, grime=0.8, seed=seed, space='object'), per=6))
        parts.append(model.tube([(xf - 0.58, -0.1, 0.9), (xf - 1.0, -0.3, 0.7), (xf - 1.25, -0.25, 0.7)], 0.025, mats.rubber(wear=0.7, grime=0.8, seed=seed + 1, space='object'), per=6))
        flap = model.box((0.95, 1.3, 0.04), _paint(col, seed + 36, 0.5, 0.6, 0.55, 0.5, moss=0.4), (0, 0, 0), bevel=0.01)   # the lifted bonnet
        parts.append(model.group([flap], (xf - 1.58, 0, 0.9), (0, -74, 0)))
        flap.location = (0.475, 0, 0)
    if v >= 2:                                                                                      # a wreck sits canted on a collapsed axle, so it cannot be a tidy rectangle
        parts = [model.group(parts, (0, 0, 0), (rng.choice((-1, 1)) * (12 if v == 3 else 8), 0, rng.uniform(-3, 3)))]
    return model.group(parts, (*at, 0), rot)


def _on(obj, z):
    obj.location.z += z
    return obj


def _boards(L, W, z, seed, bw, mat, gaps=0.2):
    """A bed or deck of planks along x with some missing or broken. Returns one joined object."""
    rng = np.random.default_rng(seed + 400)
    out = []
    n = int(W / (bw + 0.008))
    for i in range(n):
        y = -W / 2 + (i + 0.5) * W / n
        if rng.random() < gaps * 0.5:
            continue
        if rng.random() < gaps:
            a = rng.uniform(0.35, 0.8) * L
            out.append(model.board(a, bw, 0.035, mat, seed + i, (-L / 2 + a / 2, y, z - 0.035), rng.normal(0, 1.2)))
        else:
            out.append(model.board(L - 0.02, bw, 0.035, mat, seed + i, (0, y, z - 0.035), rng.normal(0, 0.5)))
    return model.join(out, 'boards', smooth=None) if out else model.box((0.01, 0.01, 0.01), mat)


def _sacks(rng, at, n, z, seed):
    sack = mats.canvas(color='canvas', wear=0.5, grime=0.7, seed=seed, space='object')
    out = []
    for i in range(n):
        ox, oy, a = at[0] + rng.uniform(-0.2, 0.2), at[1] + rng.uniform(-0.15, 0.15), rng.uniform(0, 180)

        def lump(x, y, i=i):
            return np.maximum(0, 1 - (x / 0.34) ** 2 - (y / 0.21) ** 2) ** 0.55 * 0.2 + model.crumple(x, y, 6, 0.012, seed + i)
        out.append(model.grid((0.72, 0.46), lump, sack, 36, (ox, oy, z + 0.2 * (i // 3)), a, smooth=80,
                              inside=lambda x, y: (x / 0.36) ** 2 + (y / 0.23) ** 2 < 1.0))
    return model.group(out)


# -- the evacuation coach -------------------------------------------------------------------------------------------------


def _suitcase(size, kind, seed, at, rot, z):
    """A case on a roof rack: leather or canvas, strapped, corners capped, with a handle."""
    rng = np.random.default_rng(seed)
    body = (mats.leather(wear=0.7, grime=0.7, seed=seed, space='object') if kind == 'leather' else
            mats.canvas(color='webbing' if kind == 'canvas' else 'oilskin', wear=0.6, grime=0.7, seed=seed, space='object'))
    brass = mats.brass(wear=0.7, grime=0.7, seed=seed, space='object')
    strap = mats.webbing(wear=0.6, grime=0.6, seed=seed, space='object')
    w, d, hh = size
    parts = [model.box(size, body, (0, 0, 0), bevel=0.04, segments=3)]
    for sx in (-w * 0.3, w * 0.3):
        parts.append(model.box((0.04, d + 0.02, hh + 0.02), strap, (sx, 0, -0.005), bevel=0.006))
        parts.append(model.box((0.045, 0.03, 0.03), brass, (sx, d * 0.25, hh + 0.012), bevel=0.004))
    for sx in (-1, 1):
        for sy in (-1, 1):
            parts.append(model.box((0.06, 0.06, hh * 0.9), brass, (sx * (w / 2 - 0.025), sy * (d / 2 - 0.025), hh * 0.05), bevel=0.012))
    parts.append(model.tube([(-0.09, d / 2 - 0.03, hh), (-0.07, d / 2 - 0.01, hh + 0.05), (0.07, d / 2 - 0.01, hh + 0.05), (0.09, d / 2 - 0.03, hh)],
                            0.013, strap, per=4, sides=6))
    return model.group(parts, (at[0], at[1], z), rot)


def _bike(at, rot, z, seed):
    """A bicycle lying flat on its side: two thin wheel rings, a diamond frame, bars and a saddle."""
    iron = _iron(seed, 0.55, 0.4, 0.5)
    rub = mats.rubber(wear=0.6, grime=0.8, seed=seed, space='object')
    parts = []
    for cx in (-0.5, 0.5):
        ring = [(cx + 0.33 * math.cos(a), 0.33 * math.sin(a), 0.0) for a in np.linspace(0, 2 * math.pi, 28)]
        parts.append(model.tube(ring, 0.017, rub, per=0, sides=6))
        for a in np.linspace(0, math.pi, 5)[:-1]:
            parts.append(model.tube([(cx + 0.3 * math.cos(a), 0.3 * math.sin(a), 0.0), (cx - 0.3 * math.cos(a), -0.3 * math.sin(a), 0.0)], 0.004, iron, per=0, sides=4))
    for a, b in (((-0.5, 0, 0.02), (-0.1, 0.0, 0.05)), ((-0.1, 0, 0.05), (0.38, 0, 0.02)), ((0.38, 0.0, 0.02), (0.5, 0, 0.0)),
                 ((-0.5, 0, 0.0), (-0.12, 0.0, 0.03)), ((0.4, 0.0, 0.02), (0.38, 0.12, 0.05))):
        parts.append(model.tube([a, b], 0.014, iron, per=0, sides=6))
    parts.append(model.tube([(0.38, -0.2, 0.05), (0.4, 0.2, 0.05)], 0.011, iron, per=0, sides=6))
    parts.append(model.box((0.16, 0.08, 0.03), mats.leather(wear=0.8, grime=0.8, seed=seed, space='object'), (-0.14, 0.02, 0.05), bevel=0.012))
    return model.group(parts, (at[0], at[1], z), rot)


def _chair_up(at, rot, z, seed):
    """A kitchen chair lashed to a rack upside down: four legs and the back stand up."""
    wood = _wood(seed, 0.7, 0.7)
    parts = [model.box((0.4, 0.4, 0.035), wood, (0, 0, 0), bevel=0.008)]
    for sx in (-1, 1):
        for sy in (-1, 1):
            parts.append(model.tube([(sx * 0.17, sy * 0.17, 0.0), (sx * 0.19, sy * 0.19, 0.42)], 0.016, wood, per=0, sides=6))
    parts.append(model.tube([(-0.19, -0.19, 0.0), (-0.19, 0.19, 0.0)], 0.014, wood, per=0, sides=6))
    for k in range(3):
        parts.append(model.tube([(0.19, -0.18 + 0.18 * k, 0.0), (0.19, -0.18 + 0.18 * k, -0.4)], 0.012, wood, per=0, sides=6))
    parts.append(model.tube([(0.19, -0.19, -0.4), (0.19, 0.19, -0.4)], 0.016, wood, per=0, sides=6))
    return model.group(parts, (at[0], at[1], z), rot)


@prop
def coach(at=(0, 0), rot=0, seed=0, variant=0, w=7.0, h=2.0, height=2.4, **_):
    rng = np.random.default_rng(seed)
    L, W = float(w), 1.84
    parts = []
    shell = _paint('bottle', seed + 1, 0.45, 0.7, 0.55, 0.55, moss=0.5, flow='y', streak=0.6)
    dark = _iron(seed + 2, 0.7, 0.5, 0.6)
    top = 2.26
    parts.append(model.box((L - 0.14, W, top - 0.5), shell, (0, 0, 0.5), bevel=0.13, segments=4))
    for x in (L / 2 - 1.05, -L / 2 + 1.55):
        for sgn in (-1, 1):
            parts.append(_tyre((x, sgn * 0.87, 0.47), 0.5, 0.26, seed + int(x * 7) + (sgn > 0)))
    chalk = _mask('coach_chalk', _strokes([(0.0, 0.0, 0.5, 0.0), (0.4, 0.1, 0.5, 0.0), (0.4, -0.1, 0.5, 0.0)], 0.03, 0.3, seed), (-0.3, -0.3, 0.8, 0.3), 100)
    marks = _mask('coach_marks', _strokes(
        [(1.55 + 0.08 * i, 0.55, 1.55 + 0.08 * i, 0.78) for i in range(4)] + [(1.5, 0.78, 1.8, 0.56)] +
        [(2.0 + 0.08 * i, 0.55, 2.0 + 0.08 * i, 0.78) for i in range(4)] + [(1.95, 0.78, 2.25, 0.56)] +
        [(2.55 + 0.08 * i, 0.55, 2.55 + 0.08 * i, 0.78) for i in range(2)] +
        [(0.6, -0.28, 1.15, 0.28), (0.6, 0.28, 1.15, -0.28)] +                                    # searched: a cross over the hatch
        [(2.3 + 0.55 * math.cos(a), -0.05 + 0.55 * math.sin(a), 2.3 + 0.55 * math.cos(a + 0.4), -0.05 + 0.55 * math.sin(a + 0.4))
         for a in np.linspace(0.3, 6.1, 20)] +
        [(1.65, -0.62, 3.0, -0.62), (2.8, -0.74, 3.0, -0.62), (2.8, -0.5, 3.0, -0.62)],
        0.032, 0.4, seed + 3), (-L / 2, -1, L / 2, 1), 70)
    num = fields.label('41', 0.46)

    def roof_build(g):
        s = _weather(g, mats.painted_steel.surf(g, 'bottle', rust=0.72, fade=0.9), 'y', 0.9, 0.65, (0.9, 0.0), 0.8, oil=0.5)
        worn = g.step(g.noise(g.p, 13, 5, 0.7), 0.25, 0.6)
        ink = (marks.at(g, 0.0, 0.0, 0.0) * 0.7).max(num.at(g, 2.3, -0.02, 0.0) * 0.6) * worn
        s.color = g.mix(s.color, shade(PAL['chalk'], 0.78), ink)
        s.gloss = g.mix(s.gloss, 0.05, ink)
        crev = 1.0 - g.ao(0.1, local=True)
        m = g.step(g.noise(g.warp(g.p, 4, 0.12), 6, 6, 0.62) * 0.6 + crev * 0.5 + g.up * 0.15, 0.8, 1.05)
        s.color = g.mix(s.color, g.mix(shade(PAL['sedge'], 0.5), shade(PAL['sedge'], 0.9), g.noise(g.p, 40, 3)), m * 0.8)
        return s
    roof_mat = _cached(('coachroof', seed), lambda: mats.custom('coachroof', roof_build, wear=0.7, grime=0.8, wet=0.25, seed=seed, edge=0.03))
    hatch = (0.85, 0.0, 0.5, 0.5)

    def roof_z(x, y):
        rib = 0.012 * np.exp(-((((x + L / 2) % 0.9) - 0.45) / 0.045) ** 2)
        return top + 0.012 + 0.07 * (1 - (y / (W / 2 + 0.03)) ** 2) + rib + (fields.noise(x, y, 1.7, 3, seed) - 0.5) * 0.035 - \
            0.025 * np.exp(-((x - 2.5) ** 2 + (y - 0.4) ** 2) / 0.12)

    def roof_in(x, y):
        hx, hy, hw, hh = hatch
        hole = (np.abs(x - hx) < hw / 2 + (fields.noise(x, y, 9, 2, seed + 4) - 0.5) * 0.08) & (np.abs(y - hy) < hh / 2)
        return ~hole & (np.abs(x) < L / 2 - 0.07) & (np.abs(y) < W / 2 + 0.03)

    parts.append(_hf((L - 0.12, W + 0.06), roof_z, roof_mat, 72, (0, 0, 0), inside=roof_in, name='coachroof'))
    parts.append(model.box((0.9, 0.7, 0.04), _paint('steel', seed + 5, 0.5, 0.7, 0.5, 0.7), (hatch[0], hatch[1], top - 0.16), bevel=0.01))  # seat backs below
    parts.append(model.box((hatch[2] + 0.1, hatch[3] + 0.1, 0.02), mats.custom(
        'dark', lambda g: Surf(shade(PAL['soot'], 0.7), 0.0, 0.1), space='object'), (hatch[0], hatch[1], top - 0.1), bevel=0.003))
    lid = model.box((0.58, 0.56, 0.025), shell, (0, 0, 0), bevel=0.008)                              # the hatch lid, bent up on one hinge
    parts.append(model.group([lid], (hatch[0], 0.25, top + 0.1), (62, 0, 4)))
    lid.location = (0, -0.28, 0.0)
    for sgn in (-1, 1):
        parts.append(model.box((L - 0.3, 0.05, 0.05), dark, (0, sgn * 0.935, top + 0.012), bevel=0.012))     # rain gutters
    parts.append(model.box((0.3, 1.1, 0.12), shell, (L / 2 - 0.4, 0, top + 0.06), bevel=0.02))               # destination box
    parts.append(model.box((0.12, W + 0.04, 0.13), dark, (L / 2 - 0.05, 0, 0.42), bevel=0.03))               # bumper
    for sgn in (-1, 1):
        parts.append(model.lathe([(0, 0), (0.1, 0), (0.11, 0.03), (0.08, 0.1), (0, 0.12)], mats.glass(dirt=0.7, seed=seed, space='object'),
                                 (L / 2 - 0.1, sgn * 0.62, 0.75), (0, 90, 0), segments=16))
        parts.append(model.tube([(L / 2 - 0.55, sgn * 0.9, 1.55), (L / 2 - 0.4, sgn * 1.0, 1.5), (L / 2 - 0.4, sgn * 1.0, 1.2)], 0.012, dark, per=4, sides=6))
        parts.append(model.box((0.03, 0.12, 0.32), dark, (L / 2 - 0.4, sgn * 1.0, 1.2), bevel=0.006))   # mirror glass on its arm
    # the rack and what is lashed to it
    rx0, rx1, ry = -3.35, 0.35, 0.78
    rz = top + 0.1
    for sx in (rx0, (rx0 + rx1) / 2, rx1):
        for sy in (-ry, ry):
            parts.append(model.box((0.035, 0.035, 0.2), dark, (sx, sy, rz - 0.02), bevel=0.006))
    for sy in (-ry, ry):
        parts.append(model.box((rx1 - rx0, 0.035, 0.035), dark, ((rx0 + rx1) / 2, sy, rz + 0.17), bevel=0.006))
    for sx in (rx0, rx1):
        parts.append(model.box((0.035, 2 * ry, 0.035), dark, (sx, 0, rz + 0.17), bevel=0.006))
    for sx in np.linspace(rx0 + 0.25, rx1 - 0.25, 9):
        parts.append(model.box((0.03, 2 * ry, 0.025), dark, (sx, 0, rz + 0.02), bevel=0.005))
    zl = rz + 0.045
    parts.append(model.box((0.9, 0.55, 0.38), _paint('oxide', seed + 6, 0.5, 0.6, 0.6, 0.6), (-2.7, 0.42, zl), 3, 0.03, 3))          # a steamer trunk
    for sx in (-3.0, -2.4):
        parts.append(model.box((0.04, 0.6, 0.4), dark, (sx, 0.42, zl - 0.005), bevel=0.01))
    parts.append(model.cylinder(0.025, 0.02, mats.brass(wear=0.7, grime=0.8, seed=seed, space='object'), (-2.7, 0.42, zl + 0.38), segments=10))
    parts.append(_suitcase((0.66, 0.42, 0.2), 'leather', seed + 7, (-2.75, -0.4), -8, zl))
    parts.append(_suitcase((0.58, 0.38, 0.2), 'canvas', seed + 8, (-0.6, 0.45), 14, zl))
    parts.append(_bike((-0.75, -0.42), 3, zl + 0.16, seed + 9))
    cargo = _bumps([(0, 0, 0.5, 0.35, 0.34, 0.2), (0.12, 0.1, 0.25, 0.2, 0.5, 0.2), (-0.45, -0.2, 0.2, 0.28, 0.28, 0.15)])
    parts.append(_fabric((1.5, 1.25), cargo, _tarp_mat('oilskin', seed, 0.35, 0.5), seed, 56, (-1.65, 0.0, zl), 0, folds=0.03, pool=0.03))
    for k, px in enumerate((-2.2, -1.65, -1.1)):                                                    # lashings over the tarpaulin
        parts.append(_rope([(px, -0.76, zl + 0.2), (px + 0.02, -0.4, zl + 0.5), (px - 0.02, 0.4, zl + 0.5), (px, 0.76, zl + 0.2)], 0.015, seed + k))
    parts.append(_chair_up((-0.1, 0.4), 22, zl + 0.04, seed + 10))
    return model.group(parts, (*at, 0), rot)


# -- carts ----------------------------------------------------------------------------------------------------------------


def _spoked_wheel(r, seed, flat=False, at=(0, 0, 0), rot=0):
    """A cart wheel, axle along y when it stands (rot (90, 0, 0)); flat=True lays it on the ground with its spokes showing."""
    wood = _wood(seed, 0.8, 0.8)
    iron = _iron(seed + 1, 0.8, 0.5, 0.6)
    parts = [model.lathe([(r - 0.07, -0.04), (r, -0.04), (r, 0.04), (r - 0.07, 0.04), (r - 0.07, -0.04)], wood, segments=40, smooth=40),
             model.lathe([(r - 0.012, -0.05), (r + 0.012, -0.05), (r + 0.012, 0.05), (r - 0.012, 0.05), (r - 0.012, -0.05)], iron, segments=40, smooth=40),
             model.cylinder(0.09, 0.2, wood, (0, 0, -0.1), segments=16)]
    for a in np.linspace(0, math.pi * 2, 12, endpoint=False):
        parts.append(model.box((r - 0.12, 0.045, 0.035), wood, ((r + 0.05) / 2 * math.cos(a) * 0.5 + 0.0, 0.0, 0.0), 0, 0.006))
        parts[-1].location = (math.cos(a) * (r - 0.1) / 2 - 0.0, math.sin(a) * (r - 0.1) / 2, 0.0)
        parts[-1].rotation_euler = (0, 0, a)
        parts[-1].location.z = -0.018
    return model.group(parts, at, rot)


def _hay_mat(seed):
    def build(g):
        flow = g.vec(g.p.x * 26.0, g.p.y * 3.0, g.p.z * 26.0)
        st = g.noise(g.warp(flow, 2.5, 0.12), 1.0, 5, 0.65)
        c = g.mix(shade(PAL['sedge_dry'], 0.38), shade(PAL['sedge_dry'], 0.78), st)
        mould = g.step(g.noise(g.warp(g.p, 3, 0.2), 2.4, 5, 0.62), 0.58, 0.8)
        c = g.mix(c, g.mix(shade(PAL['soot'], 1.7), shade(PAL['sedge'], 0.5), g.noise(g.p, 8, 3)), mould * 0.65)
        c = g.mix(c, shade(PAL['chalk'], 0.5), g.step(g.noise(g.p, 11, 4), 0.74, 0.9) * 0.25)         # white mildew
        return Surf(c, st * 0.012 + mould * 0.004, 0.08 + mould * 0.2)
    return _cached(('hay', seed), lambda: mats.custom('hay', build, wear=0.0, grime=0.4, wet=0.3, seed=seed))


def _cart_body(parts, seed, rng, tilt=0.0, planks_missing=0.0, rave_broken=False):
    """Bed, raves and tailboard of a two-wheeled cart. The bed lies x -1.1 to 0.8, y -0.62 to 0.62."""
    plank = _wood(seed + 3, 0.8, 0.8, board=0.15, axis='x')
    side = _wood(seed + 4, 0.8, 0.8)
    wood = _wood(seed + 5, 0.85, 0.85)
    bits = []
    for sy in (-0.57, 0.57):
        bits.append(model.box((2.1, 0.07, 0.05), side, (-0.15, sy, 0.78), bevel=0.01))               # side bearers
    bits.append(_boards(1.9, 1.24, 0.84, seed, 0.145, plank, gaps=planks_missing))
    bits[-1].location.x = -0.15
    for sy in (-0.66, 0.66):
        bits.append(model.box((1.9, 0.04, 0.2), side, (-0.15, sy, 0.84), bevel=0.01))
        for sx in np.linspace(-1.0, 0.7, 5):
            bits.append(model.box((0.05, 0.05, 0.62), side, (sx, sy, 0.8), bevel=0.01))
        for lvl in (0.36, 0.55):
            bits.append(model.box((1.9, 0.035, 0.07), wood, (-0.15, sy * 1.0, 0.84 + lvl - 0.07), bevel=0.008))
    bits.append(model.box((0.06, 1.3, 0.55), wood, (-1.15, 0, 0.85), bevel=0.01))                  # tailboard
    bits.append(model.box((0.06, 1.3, 0.5), wood, (0.85, 0, 0.85), bevel=0.01))                    # headboard
    return bits


@prop
def hay_cart(at=(0, 0), rot=0, seed=0, variant=0, w=3.0, h=2.0, height=2.0, **_):
    rng = np.random.default_rng(seed)
    v = (seed + variant) % 3
    parts = []
    iron = _iron(seed + 6, 0.8, 0.5, 0.6)
    wood = _wood(seed + 5, 0.85, 0.85)
    body = _cart_body(parts, seed, rng, planks_missing=0.28 if v == 2 else 0.04)
    cart = model.group(body, (0, 0, 0), 0)
    if v == 2:
        cart.rotation_euler = (math.radians(7), 0, 0)                                              # one wheel gone: the bed sags to that side
        cart.location = (0, 0.0, -0.08)
    parts.append(cart)
    parts.append(model.box((0.1, 1.6, 0.1), iron, (-0.15, 0, 0.52), bevel=0.02))                    # axle
    for sgn in (-1, 1):
        if v == 2 and sgn < 0:
            continue
        parts.append(_spoked_wheel(0.62, seed + 8 + (sgn > 0), False, (-0.15, sgn * 0.8, 0.62), (90, 0, 0)))
        parts.append(model.cylinder(0.045, 0.14, iron, (-0.15, sgn * 0.93 if sgn > 0 else sgn * 0.93 - 0.14, 0.62), (90, 0, 0), segments=10))
    for sgn in (-1, 1):                                                                             # shafts
        end = 1.45 if not (v == 2 and sgn < 0) else 0.72
        path = [(0.4, sgn * 0.38, 0.7), (0.9, sgn * 0.4, 0.55), (end, sgn * 0.4, 0.12 if end > 1 else 0.3)]
        parts.append(model.tube(path, 0.035, wood, per=6, sides=8) if end > 1 else model.tube(path[:2], 0.035, wood, per=0, sides=8))
    if v == 2:
        parts.append(_spoked_wheel(0.62, seed + 20, True, (-0.35, -0.9, 0.05), 20))
        parts.append(model.tube([(0.72, -0.38, 0.45), (1.05, -0.62, 0.04)], 0.03, wood, per=0, sides=8))      # the broken half of the shaft
        parts.append(model.box((0.5, 0.12, 0.03), wood, (1.15, -0.5, 0.0), 40, 0.006))
    if v == 0:                                                                                      # rotten hay, going green
        hm = _hay_mat(seed)

        def mound(x, y):
            dome = np.clip(1 - (x / 1.15) ** 2, 0, 1) ** 0.55 * np.clip(1 - (y / 0.82) ** 2, 0, 1) ** 0.5
            return 0.8 + 0.75 * dome + model.crumple(x, y, 5, 0.06, seed) + (fields.noise(x, y, 2.0, 3, seed) - 0.5) * 0.25
        parts.append(_hf((2.3, 1.7), lambda x, y: np.maximum(mound(x, y) * (np.clip(1 - (y / 0.83) ** 6, 0, 1)), 0.82), hm, 60, (-0.15, 0, 0),
                         inside=lambda x, y: ((x / 1.15) ** 2 + (y / 0.85) ** 4) < 1 + 0.12 * (fields.noise(x, y, 5, 2, seed + 2) - 0.5), name='hay'))
        parts.append(model.tube([(0.3, -0.1, 1.9), (-0.1, 0.1, 1.4), (-0.45, 0.3, 1.1)], 0.018, wood, per=0, sides=6))   # a pitchfork left in it
        for k in (-1, 0, 1):
            parts.append(model.tube([(-0.45 + 0.0, 0.3 + k * 0.05, 1.1), (-0.7, 0.36 + k * 0.06, 0.95)], 0.007, iron, per=0, sides=5))
        parts.append(model.tube([(-0.45, 0.25, 1.1), (-0.45, 0.35, 1.1)], 0.008, iron, per=0, sides=5))
    elif v == 1:                                                                                    # household goods under a sheet
        goods = [(-0.55, 0.15, 0.4, 0.3, 0.78, 0.18), (0.25, -0.2, 0.3, 0.45, 0.55, 0.2), (0.35, 0.3, 0.25, 0.22, 0.95, 0.2), (-0.1, -0.35, 0.5, 0.15, 0.42, 0.15)]
        parts.append(model.box((0.8, 0.5, 0.7), _wood(seed + 9, 0.7, 0.7), (-0.55, 0.15, 0.86), 4, 0.02))
        parts.append(_chair_up((0.6, -0.35), 10, 0.92, seed + 11))
        parts[-1].location = (0.55, -0.35, 0.92)
        cargo = _bumps([(g[0], g[1], g[2], g[3], g[4], g[5]) for g in goods])
        parts.append(_fabric((2.0, 1.45), lambda x, y: cargo(x, y), _tarp_mat('chalk', seed, 0.3, 0.7), seed, 58, (-0.15, 0, 0.88), 0, folds=0.035, pool=0.03))
        for k, px in enumerate((-0.7, -0.05, 0.5)):
            parts.append(_rope([(px, -0.76, 0.95), (px + 0.03, -0.35, 1.3), (px, 0.4, 1.35), (px - 0.02, 0.76, 0.95)], 0.017, seed + k))
    else:                                                                                           # empty, sagging, planks gone
        parts.append(model.board(1.2, 0.14, 0.035, _wood(seed + 12, 0.85, 0.85, board=0.15), seed, (-0.3, 0.1, 0.9), 12))
        parts.append(model.tube([(-0.8, -0.2, 0.9), (-0.2, 0.0, 0.88)], 0.012, mats.rope(wear=0.7, grime=0.8, seed=seed, space='object'), per=0, sides=6))
        parts.append(_hf((0.8, 0.6), lambda x, y: np.maximum(0, 1 - (x / 0.4) ** 2 - (y / 0.3) ** 2) ** 0.6 * 0.12 + model.crumple(x, y, 8, 0.015, seed), _hay_mat(seed + 3), 36,
                         (0.0, -0.05, 0.9), inside=lambda x, y: (x / 0.4) ** 2 + (y / 0.3) ** 2 < 1, name='scraps'))
    return model.group(parts, (*at, 0), rot)


@prop
def handcart(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=0.9, **_):
    rng = np.random.default_rng(seed)
    v = (variant + seed) % 3
    parts = []
    wood = _wood(seed + 1, 0.8, 0.8)
    bed = _wood(seed + 2, 0.8, 0.85, board=0.12, axis='x')
    iron = _iron(seed + 3, 0.75, 0.5, 0.6)
    parts.append(model.box((1.0, 0.7, 0.04), bed, (0.1, 0, 0.42), bevel=0.008))
    for sy in (-0.35, 0.35):
        parts.append(model.box((1.0, 0.04, 0.2), wood, (0.1, sy, 0.42), bevel=0.008))
    parts.append(model.box((0.04, 0.7, 0.2), wood, (0.6, 0, 0.42), bevel=0.008))
    parts.append(model.box((0.04, 0.7, 0.14), wood, (-0.4, 0, 0.42), bevel=0.008))
    for sy in (-0.28, 0.28):                                                                        # the long handles
        parts.append(model.tube([(0.5, sy, 0.45), (-0.4, sy, 0.46), (-0.95, sy * 1.05, 0.52)], 0.025, wood, per=0, sides=8))
        parts.append(model.tube([(-0.55, sy, 0.46), (-0.58, sy, 0.1)], 0.02, wood, per=0, sides=6))   # rear legs
    for sgn in (-1, 1):
        parts.append(_spoked_wheel(0.42, seed + 5 + (sgn > 0), False, (0.15, sgn * 0.42, 0.42), (90, 0, 0)))
    parts.append(model.box((0.06, 0.6, 0.05), iron, (0.15, 0, 0.4), bevel=0.01))
    if v == 0:                                                                                      # sacks
        parts.append(_sacks(rng, (0.1, 0.0), 3, 0.46, seed))
    elif v == 1:                                                                                    # a trunk, corded
        parts.append(model.box((0.7, 0.45, 0.32), mats.leather(wear=0.8, grime=0.8, seed=seed, space='object'), (0.1, 0, 0.46), 5, 0.03, 3))
        for sx in (-0.15, 0.35):
            parts.append(model.box((0.05, 0.48, 0.34), mats.brass(wear=0.7, grime=0.8, seed=seed, space='object'), (sx, 0, 0.455), 5, 0.01))
        parts.append(_rope([(0.0, -0.4, 0.5), (0.1, 0.0, 0.8), (0.0, 0.4, 0.5)], 0.013, seed))
    else:                                                                                           # a rolled tarpaulin and a lantern hook
        parts.append(model.loft([(-0.3, 0.0, 0.58), (-0.05, 0.01, 0.58), (0.25, 0.01, 0.58), (0.55, 0.02, 0.58)], [0.14, 0.17, 0.17, 0.15], _tarp_mat('bottle', seed, 0.3, 0.5), 14))
        parts.append(_rope([(0.0, -0.3, 0.45), (0.0, 0.0, 0.76), (0.0, 0.3, 0.45)], 0.013, seed))
        parts.append(_sacks(rng, (0.35, 0.1), 1, 0.46, seed + 1))
    return model.group(parts, (*at, 0), rot)


# -- roadside -------------------------------------------------------------------------------------------------------------

_BLACK = lambda: mats.custom('fw_black', lambda g: Surf(shade(PAL['soot'], 0.55), 0.0, 0.08), space='object')


def _sign_mat(text, seed, ground='chalk', ink='soot', size=0.085, at=0.4):
    """Painted board: flaking paint with stencil lettering, the wood showing through."""
    art = fields.label(text, size)

    def build(g):
        s = mats.worn_wood.surf(g, 'x', 'plank')
        flake = g.step(g.noise(g.warp(g.p, 5, 0.06), 9, 5, 0.7), 0.3, 0.55)
        c = g.mix(s.color, shade(PAL[ground], 0.62), flake * 0.92)
        c = g.mix(c, shade(PAL['sedge'], 0.55), g.step(g.noise(g.p, 6, 4), 0.62, 0.8) * 0.35 * flake)
        c = g.mix(c, shade(PAL[ink], 0.9), art.at(g, at, 0.0, 0.0) * (0.35 + 0.65 * flake))
        s.color = c
        s.gloss = g.mix(s.gloss, 0.3, flake)
        return s
    return _cached(('sign', text, seed, ground, ink), lambda: mats.custom('sign', build, wear=0.5, grime=0.6, seed=seed, edge=0.012))


def _grass_at(box, mat, seed, density=900, height=0.2, z=0.0):
    g = foliage.grass(box, mat, density=density, height=height, seed=seed, ground=lambda x, y: np.full_like(x, z))
    return [g] if g is not None else []


@prop
def signpost(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=1.2, **_):
    rng = np.random.default_rng(seed)
    names = ('WHARF 2', 'SLUICE 4', 'TOLL ARCH', 'LOCK ROW', 'BRACK 3', 'THE DRAIN', 'EEL END', 'CHANDLERY')
    pick = rng.permutation(len(names))
    post = _wood(seed, 0.8, 0.8, color='plank')
    base = _moss_stone(seed, 0.7, 0.3)
    parts = [model.box((0.62, 0.55, 0.14), base, (0.0, 0.0, 0.0), 3, 0.05, 3)]
    for k in range(7):                                                                                # rubble round the foot
        a = rng.uniform(0, 6.28)
        parts.append(model.pebble(rng.uniform(0.05, 0.1), base, seed + k, 0.6))
        parts[-1].location = (0.36 * math.cos(a), 0.34 * math.sin(a), 0.03)
    tilt = (rng.uniform(11, 18), rng.uniform(-8, 8), 0)
    leaning = [model.box((0.13, 0.13, 2.15), post, (0, 0, 0.1), bevel=0.012)]
    leaning.append(model.box((0.19, 0.19, 0.05), post, (0, 0, 2.25), bevel=0.01))                       # a cap, split
    leaning.append(model.box((0.19, 0.19, 0.07), _iron(seed, 0.8, 0.5, 0.6), (0, 0, 0.1), bevel=0.01))
    for i, (z, ang, ln) in enumerate(((2.0, rng.uniform(-35, -10), 1.4), (1.72, rng.uniform(55, 95), 1.1))):
        nm = names[pick[i]]
        pts = [(0.06, -0.1), (ln - 0.18, -0.1), (ln, 0.0), (ln - 0.18, 0.1), (0.06, 0.1)]
        arm = model.slab(pts, _sign_mat(nm, seed + i, ('chalk', 'oilskin')[i % 2], 'soot', 0.085, ln * 0.45), 0.0, 0.035, 0.006,
                         (0, 0, z), ang)
        leaning.append(arm)
        leaning.append(model.box((0.03, 0.03, 0.05), _iron(seed + i, 0.9, 0.5, 0.6), (0.09 * math.cos(math.radians(ang)), 0.09 * math.sin(math.radians(ang)), z + 0.03), bevel=0.004))
    parts.append(model.group(leaning, (0, 0, 0.14), tilt))
    parts.append(model.slab([(0.0, -0.09), (0.7, -0.09), (0.88, 0.0), (0.7, 0.09), (0.0, 0.09)],
                            _sign_mat(names[pick[2]], seed + 9, 'chalk', 'soot', 0.085, 0.36), 0.0, 0.03, 0.006,
                            (0.28, -0.42, 0.01), rng.uniform(-30, 25)))                                  # the arm that has fallen off
    parts += _grass_at((-0.5, -0.5, 0.5, 0.5), mats.sedge(), seed, 500, 0.22, 0.0)
    return model.group(parts, (*at, 0), rot)


@prop
def milestone(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=0.8, **_):
    rng = np.random.default_rng(seed)
    stone = _moss_stone(seed, 0.85, 0.35)
    parts = []
    lean = (rng.uniform(3, 9), rng.uniform(-6, 6), rng.uniform(-30, 30))
    body = model.box((0.38, 0.2, 0.62), stone, (0, 0, 0.0), 2, 0.07, 4)                                 # round shouldered stone
    cap = model.box((0.32, 0.17, 0.1), stone, (0.0, 0.0, 0.58), 0, 0.06, 4)
    cut = model.box((0.18, 0.02, 0.1), mats.custom('fw_cut', lambda g: Surf(shade(PAL['soot'], 1.0), -0.003, 0.1), space='object'), (0.0, 0.1, 0.38), bevel=0.003)
    parts.append(model.group([body, cap, cut], (0, 0, 0.02), lean))
    for k in range(7):
        a = rng.uniform(0, 6.28)
        parts.append(model.pebble(rng.uniform(0.03, 0.07), stone, seed + k, 0.5))
        parts[-1].location = (0.28 * math.cos(a), 0.2 * math.sin(a), 0.02)
    parts += _grass_at((-0.45, -0.4, 0.45, 0.4), mats.sedge(), seed, 800, 0.26, 0.0)
    return model.group(parts, (*at, 0), rot)


@prop
def telegraph_pole(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=1.2, **_):
    rng = np.random.default_rng(seed)
    wood = _wood(seed, 0.85, 0.85, color='plank')
    iron = _iron(seed, 0.85, 0.6, 0.7)
    porc = mats.custom('porcelain', lambda g: Surf(g.mix(shade(PAL['chalk'], 0.6), shade(PAL['sedge'], 0.8), g.noise(g.p, 12, 3) * 0.5), 0.0, 0.7), space='object', wear=0.2, grime=0.7)
    H = 4.6
    pole = model.loft([(0, 0, 0.0), (0, 0, H * 0.5), (0, 0, H)], [0.17, 0.14, 0.11], wood, 14)
    cap = model.cylinder(0.12, 0.04, iron, (0, 0, H - 0.01), segments=14)
    arm_mat = _wood(seed + 3, 0.9, 0.9)
    lean = rng.choice((-1, 1)) * rng.uniform(10, 16)                                                    # the whole pole, arm and wires, leans over
    parts = [pole, cap]
    parts.append(model.box((0.1, 2.1, 0.1), arm_mat, (0, 0, H - 0.28), bevel=0.012))                      # crossarm, along y
    for sgn in (-1, 1):
        parts.append(model.tube([(0.0, sgn * 0.3, H - 0.55), (0.0, sgn * 0.8, H - 0.2)], 0.02, arm_mat, per=0, sides=8))  # braces
    broken = rng.random() < 0.4
    for k, y in enumerate((-0.95, -0.45, 0.45, 0.95)):
        if broken and k == 0:
            continue
        pin = model.cylinder(0.014, 0.09, iron, (0.0, y, H - 0.18), segments=8)
        cup = model.lathe([(0, 0), (0.05, 0), (0.055, 0.03), (0.045, 0.06), (0.06, 0.09), (0.035, 0.11), (0.0, 0.11)], porc, (0, y, H - 0.1), segments=14)
        parts += [pin, cup]
        direction = -1 if k % 2 else 1
        sag = [(0.0, y, H - 0.1), (direction * 0.6, y, H - 0.09), (direction * 1.3, y, H - 0.13), (direction * 1.9, y, H - 0.2)]
        parts.append(model.tube(sag, 0.008, _iron(seed + k, 0.6, 0.3, 0.4), sides=5, per=6))
    if broken:                                                                                        # one wire down: a coil and a loose tail
        pts = [(0.0, -0.95, H - 0.1), (0.35, -0.85, H - 0.5), (0.5, -0.4, H - 1.4), (0.55, -0.2, H - 2.6), (0.5, -0.1, H - 3.6), (0.7, 0.0, 0.05)]
        parts.append(model.tube(pts, 0.008, _iron(seed + 8, 0.7, 0.3, 0.4), sides=5, per=6))
    parts = [model.group(parts, (0, 0, 0), (lean, rng.uniform(-4, 4), 0))]
    if rng.random() < 0.5:                                                                            # stay wire to an anchor stone
        a = rng.uniform(0, 6.28)
        parts.append(model.tube([(0.0, 0.0, H - 0.9), (0.6 * math.cos(a), 0.6 * math.sin(a), H * 0.4), (1.2 * math.cos(a), 1.2 * math.sin(a), 0.1)],
                                0.01, iron, sides=5, per=6))
        parts.append(model.pebble(0.12, _moss_stone(seed, 0.6, 0.2), seed + 20, 0.6))
        parts[-1].location = (1.2 * math.cos(a), 1.2 * math.sin(a), 0.02)
    parts.append(model.box((0.26, 0.26, 0.04), _moss_stone(seed, 0.8, 0.3), (0, 0, 0.0), bevel=0.02))       # the footing ring
    parts += _grass_at((-0.4, -0.4, 0.4, 0.4), mats.sedge(), seed, 600, 0.3, 0.0)
    return model.group(parts, (*at, 0), rot)


@prop
def bell_post(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=1.4, **_):
    rng = np.random.default_rng(seed)
    wood = _wood(seed, 0.8, 0.8, wet=0.4, color='plank')
    beam = _sign_mat('FLOOD', seed, 'arterial', 'chalk', 0.07, 0.0)
    iron = _iron(seed, 0.75, 0.5, 0.6)
    bronze = mats.brass(wear=0.5, grime=0.9, wet=0.3, seed=seed, space='object')
    foot = _moss_stone(seed, 0.8, 0.5)
    parts = []
    for sgn in (-1, 1):
        parts.append(model.box((0.46, 0.4, 0.14), foot, (sgn * 0.4, 0, 0.0), 3, 0.04, 3))
        parts.append(model.box((0.2, 0.2, 2.1), wood, (sgn * 0.4, 0, 0.12), bevel=0.02))
        parts.append(model.tube([(sgn * 0.4, 0.1, 0.2), (sgn * 0.18, 0.1, 1.2), (sgn * 0.0, 0.1, 1.6)], 0.045, wood, per=0, sides=8))   # raking braces
        parts.append(model.tube([(sgn * 0.4, -0.1, 0.2), (sgn * 0.18, -0.1, 1.2), (sgn * 0.0, -0.1, 1.6)], 0.045, wood, per=0, sides=8))
        parts.append(model.box((0.22, 0.4, 0.08), iron, (sgn * 0.4, 0, 1.5), bevel=0.01))
    top = model.box((1.2, 0.2, 0.2), wood, (0, 0, 2.15), bevel=0.02)
    parts.append(top)
    plate = model.box((0.9, 0.17, 0.012), beam, (0, 0.0, 2.352), 0, 0.003)                               # stencilled warning on the beam
    parts.append(plate)
    bell = model.lathe([(0, 0), (0.1, 0), (0.12, 0.04), (0.16, 0.12), (0.2, 0.26), (0.26, 0.38), (0.26, 0.4), (0.19, 0.4), (0.12, 0.42), (0.0, 0.44)],
                       bronze, (0, 0, 1.52), segments=40)
    parts.append(model.group([bell], (0, 0, 0), (rng.uniform(-5, 5), rng.uniform(-6, 6), 0)))
    parts.append(model.tube([(0, 0, 1.96), (0, 0, 2.15)], 0.025, iron, per=0, sides=8))
    parts.append(model.box((0.5, 0.04, 0.05), iron, (0, 0, 2.12), bevel=0.01))                           # headstock yoke
    rope = [(0.0, 0.0, 1.5), (0.02, 0.1, 1.1), (0.05, 0.22, 0.6), (0.1, 0.34, 0.15), (0.2, 0.5, 0.02), (0.1, 0.65, 0.02), (-0.15, 0.62, 0.02), (-0.2, 0.5, 0.02)]
    parts.append(_rope(rope, 0.019, seed, 0.5))
    parts.append(model.tube([(-0.2, 0.5, 0.03), (-0.35, 0.58, 0.03), (-0.42, 0.45, 0.03), (-0.32, 0.38, 0.03)], 0.022, mats.rope(wear=0.7, grime=0.8, seed=seed, space='object'), per=6, sides=6))  # a loop on the ground
    gauge = model.box((0.07, 0.025, 1.9), _sign_mat('0 1 2 3 4', seed + 2, 'chalk', 'arterial', 0.05, 0.0), (0.0, 0.14, 0.15), bevel=0.004)
    parts.append(gauge)
    parts += _grass_at((-0.55, -0.45, 0.55, 0.45), mats.sedge(), seed, 400, 0.3, 0.0)
    return model.group(parts, (*at, 0), rot)


def _stripes(seed, a='arterial', b='chalk', pitch=0.3):
    def build(g):
        s = mats.worn_wood.surf(g, 'x', 'plank')
        k = ((g.local.x + g.local.y) / pitch).frac()
        band = g.step((k - 0.5).abs(), 0.26, 0.24)
        faded = g.step(g.noise(g.warp(g.p, 6, 0.05), 5, 5, 0.65), 0.2, 0.7)
        paint = g.mix(shade(PAL[a], 0.42), shade(PAL[b], 0.34), band)
        paint = g.mix(paint, shade(PAL['soot'], 1.4), g.step(g.noise(g.p, 4, 4), 0.45, 0.85) * 0.6)
        paint = g.mix(paint, shade(PAL['pewter'], 0.5), g.step(g.noise(g.vec(g.p.x * 9.0, g.p.y * 1.5, g.p.z * 9.0), 1.0, 5), 0.55, 0.85) * 0.45)
        c = g.mix(s.color, paint, faded * 0.92)
        s.color = c
        s.gloss = g.mix(s.gloss, 0.3, faded)
        return s
    return _cached(('stripes', seed, a, b, pitch), lambda: mats.custom('stripes', build, wear=0.7, grime=0.85, wet=0.2, seed=seed, edge=0.012))


@prop
def road_barrier(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=1.0, **_):
    rng = np.random.default_rng(seed)
    L = float(w) - 0.14
    stripe = _stripes(seed)
    leg = _wood(seed + 1, 0.85, 0.85)
    iron = _iron(seed + 2, 0.8, 0.5, 0.6)
    parts = []
    parts.append(model.box((L, 0.24, 0.045), stripe, (0, 0, 0.82), bevel=0.01))
    parts.append(model.box((L, 0.2, 0.04), stripe, (0, 0, 0.55), bevel=0.01))
    for sgn in (-1, 1):
        x = sgn * (L / 2 - 0.2)
        for sy in (-1, 1):
            parts.append(model.tube([(x, sy * 0.06, 0.88), (x + sgn * 0.02, sy * 0.4, 0.0)], 0.032, leg, per=0, sides=8))   # splayed legs
        parts.append(model.box((0.06, 0.2, 0.06), iron, (x, 0.0, 0.84), bevel=0.01))
    parts.append(model.box((0.1, 0.05, 0.6), leg, (0, 0.0, 0.5), bevel=0.01))
    if variant in (1, 5) or rng.random() < 0.15:                                                       # barbed wire wound on and trailing
        pts = []
        for t in np.linspace(0, 9 * math.pi, 60):
            x = -L / 2 + 0.1 + (t / (9 * math.pi)) * (L - 0.2)
            pts.append((x, 0.13 * math.cos(t), 0.86 + 0.07 * math.sin(t)))
        parts.append(model.tube(pts, 0.007, iron, sides=5, per=0))
        tail = [(L / 2 - 0.1, 0.05, 0.86), (L / 2 + 0.25, 0.3, 0.3), (L / 2 + 0.55, 0.38, 0.05), (L / 2 + 0.9, 0.2, 0.03), (L / 2 + 1.0, 0.45, 0.03), (L / 2 + 0.7, 0.55, 0.03)]
        parts.append(model.tube(tail, 0.007, iron, sides=5, per=5))
        for q in np.linspace(0.1, 0.9, 7):
            x = -L / 2 + q * L
            parts.append(model.box((0.02, 0.07, 0.007), iron, (x, 0.13 * math.cos(q * 9 * math.pi), 0.88), q * 90, 0.002))
    if variant == 3:                                                                                   # a dead lamp on top
        parts.append(model.cylinder(0.07, 0.09, iron, (L / 2 - 0.35, 0.0, 0.865), segments=12))
        parts.append(model.cylinder(0.045, 0.06, mats.custom('fw_redlens', lambda g: Surf(shade(PAL['arterial'], 0.8), 0.0, 0.7), space='object'), (L / 2 - 0.35, 0.0, 0.955), segments=12))
    ob = model.group(parts, (*at, 0), rot)
    if variant in (2, 4) or rng.random() < 0.2:                                                        # knocked askew
        ob.rotation_euler = (0, 0, ob.rotation_euler[2] + math.radians(rng.uniform(-12, 12)))
    return ob


def _bag_surf(g):
    s = mats.canvas.surf(g, 'canvas')
    s.color = s.color * 0.72
    wea = g.noise(g.p, 3, 4)
    s.color = g.mix(s.color, shade(PAL['pewter'], 0.6), g.step(wea, 0.55, 0.9) * 0.5)
    s.color = g.mix(s.color, shade(PAL['soot'], 1.5), g.step(g.noise(g.warp(g.p, 6, 0.1), 6, 5), 0.6, 0.9) * 0.5)
    return s


def _bag(at, rot, z, size, seed, mat, slump=0.0):
    """A sandbag: a pillow, creased across the middle, pinched and tied at the ends."""
    hx, hy, hz = size[0] / 2, size[1] / 2, size[2]

    def lump(x, y):
        u, v = np.clip(1 - np.abs(x / hx) ** 3, 0, 1), np.clip(1 - np.abs(y / hy) ** 3, 0, 1)
        crease = 1 - 0.18 * np.exp(-((x - 0.08 * math.sin(seed)) / 0.05) ** 2)
        return hz * (u * v) ** 0.5 * (1 - slump * 0.3 * (x / hx)) * crease + model.crumple(x, y, 7, 0.016, seed) * (u * v) ** 0.3
    return model.grid(size[:2], lump, mat, 44, (at[0], at[1], z), rot, smooth=80,
                      inside=lambda x, y: np.abs(x / hx) ** 3 + np.abs(y / hy) ** 3 < 1.0)


@prop
def sandbags(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=1.0, **_):
    rng = np.random.default_rng(seed)
    v = (variant + seed) % 4
    mat = _cached(('bag', seed % 7), lambda: mats.custom('bag', lambda g: _bag_surf(g), wear=0.5, grime=0.95, wet=0.35, seed=seed % 7, space='object', edge=0.03))
    sand = _cached(('sand', seed % 5), lambda: mats.custom('sand', lambda g: Surf(g.mix(shade(PAL['silt'], 0.85), shade(PAL['silt'], 1.25), g.noise(g.p, 18, 4)), g.noise(g.p, 70, 3) * 0.004, 0.1),
                                                  wet=0.3, seed=seed % 5, space='object'))
    parts, L = [], float(w) - 0.1
    bw, bd, bh = 0.5, 0.34, 0.15
    courses = 3 if w > 2.5 else 2
    for c in range(courses):
        off = 0.25 if c % 2 else 0.0
        n = int((L - off - c * 0.12) / bw)
        x0 = -L / 2 + off + bw / 2 + c * 0.06 + (L - off - c * 0.12 - n * bw) / 2
        for row in (-1, 1):
            for i in range(n):
                if v == 1 and c == courses - 1 and rng.random() < 0.55:                                  # the top has slumped off
                    continue
                jit = rng.normal(0, 0.015 if v != 1 else 0.06)
                y = row * (0.17 - c * 0.03) + rng.normal(0, 0.012 if v != 1 else 0.05)
                parts.append(_bag((x0 + i * bw + jit + (0.12 if row > 0 and c % 2 == 0 else 0.0) * 0, y), rng.normal(0, 2.5 if v != 1 else 14) + (180 if row > 0 else 0),
                                  c * bh * 0.82, (bw, bd, bh), seed + c * 9 + i + row * 31, mat, rng.uniform(-1, 1)))
    if v in (1, 3):                                                                                       # one burst, sand fanned out
        cx = rng.uniform(-L * 0.25, L * 0.25)
        parts.append(_hf((1.1, 0.9), lambda x, y: np.clip(1 - (x / 0.5) ** 2 - (y / 0.38) ** 2, 0, 1) ** 0.6 * 0.08 + (fields.noise(x, y, 18, 3, seed) - 0.5) * 0.014,
                         sand, 40, (cx, -0.38 if v == 1 else 0.38, 0.0), rng.uniform(-20, 20),
                         inside=lambda x, y: (x / 0.52) ** 2 + (y / 0.4) ** 2 < 1.0 + (fields.noise(x, y, 7, 2, seed) - 0.5) * 0.4, name='spill'))
        parts.append(_bag((cx, 0.0), 0, 0.0, (0.5, 0.3, 0.05), seed + 5, mat, 0.0))
        parts[-1].location.z = 0.0
    if v == 3 or v == 0 and rng.random() < 0.5:                                                           # grass rooted in the top
        parts += _grass_at((-L / 2, -0.3, L / 2, 0.3), mats.sedge(), seed, 500, 0.32, (courses - 1) * 0.12 + 0.12)
    return model.group(parts, (*at, 0), rot)


@prop
def tarp_stack(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=2.0, height=2.0, **_):
    rng = np.random.default_rng(seed)
    cols = ('bottle', 'oxide', 'canvas', 'webbing', 'oilskin', 'steel')
    color = cols[variant % 6]
    mat = _tarp_mat(color, seed, 0.35, 0.5)
    hx, hy = w / 2 - 0.16, h / 2 - 0.16
    boxes = []
    for k in range(int(rng.integers(3, 6))):
        bx, by = rng.uniform(-hx * 0.5, hx * 0.5), rng.uniform(-hy * 0.5, hy * 0.5)
        boxes.append((bx, by, rng.uniform(0.12, 0.35) * hx, rng.uniform(0.12, 0.4) * hy, rng.uniform(0.4, 1.3), rng.uniform(0.35, 0.6)))
    over = _bumps(boxes)
    parts = []
    wood = _wood(seed + 1, 0.8, 0.8, board=0.12)
    parts.append(model.box((w - 0.3, h - 0.3, 0.13), wood, (0, 0, 0.0), bevel=0.01))                      # the pallet under it all
    for k in range(3):
        a = rng.uniform(0, 6.28)
        parts.append(model.box((0.35, 0.3, 0.3), wood, (hx * 0.95 * math.cos(a), hy * 0.95 * math.sin(a), 0.0), rng.uniform(0, 90), 0.01))   # crate corners peeping out
    skirt = lambda x, y: np.clip(1.0 - np.maximum(np.abs(x) / (w / 2 - 0.05), np.abs(y) / (h / 2 - 0.05)) ** 8, 0, 1) > 0.5
    edge = lambda x, y: (np.maximum(np.abs(x) / (w / 2 - 0.04), np.abs(y) / (h / 2 - 0.04)) + (fields.noise(x, y, 5, 3, seed) - 0.5) * 0.3) < 1.0
    parts.append(_fabric((w - 0.06, h - 0.06), lambda x, y: over(x, y) + 0.13, mat, seed, 72, (0, 0, 0.0), 0, inside=edge, folds=0.04, pool=0.07))
    for k in range(int(rng.integers(2, 4))):
        if rng.random() < 0.5:
            px = rng.uniform(-hx * 0.6, hx * 0.6)
            ys = np.linspace(-hy, hy, 14)
            pts = [(px + math.sin(y * 3 + k) * 0.03, y, float(over(np.array(px), np.array(y))) + 0.2) for y in ys]
        else:
            py = rng.uniform(-hy * 0.6, hy * 0.6)
            xs = np.linspace(-hx, hx, 14)
            pts = [(x, py + math.sin(x * 3 + k) * 0.03, float(over(np.array(x), np.array(py))) + 0.2) for x in xs]
        parts.append(_rope(pts, 0.017, seed + k, 0.4))
    for k in range(int(rng.integers(2, 5))):                                                              # a puddle's worth of litter: a bottle, a plank end
        if rng.random() < 0.5:
            a = rng.uniform(0, 6.28)
            parts.append(model.board(rng.uniform(0.3, 0.7), 0.1, 0.03, wood, seed + k, (hx * math.cos(a), hy * math.sin(a), 0.0), rng.uniform(0, 180)))
    return model.group(parts, (*at, 0), rot)


@prop
def brazier(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=0.9, **_):
    rng = np.random.default_rng(seed)
    drum = _iron(seed, 0.8, 0.6, 0.8)
    soot = mats.custom('fw_ashgrey', lambda g: Surf(g.mix(shade(PAL['soot'], 1.3), shade(PAL['pewter'], 0.65), g.noise(g.warp(g.p, 14, 0.04), 16, 5, 0.7)), g.noise(g.p, 40, 3) * 0.01, 0.1), space='object')
    ember = mats.custom('fw_ember', lambda g: Surf(g.mix(shade(PAL['soot'], 1.0), shade(PAL['lamp'], 0.72), g.step(g.noise(g.p, 22, 4), 0.55, 0.8)), 0.0, 0.2), space='object')
    r = 0.34
    shell = model.lathe([(r - 0.03, 0.46), (r, 0.47), (r, 0.9), (r - 0.04, 0.9), (r - 0.04, 0.5)], drum, segments=36, smooth=45)
    parts = [shell, model.lathe([(0, 0.5), (r - 0.04, 0.5), (r - 0.04, 0.5)], drum, segments=24)]
    parts.append(model.lathe([(r + 0.015, 0.5), (r + 0.015, 0.82), (r + 0.045, 0.85), (r + 0.015, 0.88)], drum, segments=36, smooth=40))   # rim roll
    for k in range(18):                                                                                    # punched holes, rust-ringed
        a = k / 18 * 6.28
        parts.append(model.cylinder(0.02, 0.004, mats.custom('fw_hole', lambda g: Surf(shade(PAL['soot'], 0.4), 0, 0.05), space='object'), (math.cos(a) * (r - 0.03), math.sin(a) * (r - 0.03), 0.59 + 0.09 * (k % 3)), (0, 90, 0), segments=8))
    for a in (0.4, 2.5, 4.4):                                                                                # legs, splayed
        parts.append(model.tube([(math.cos(a) * 0.22, math.sin(a) * 0.22, 0.55), (math.cos(a) * 0.4, math.sin(a) * 0.4, 0.0)], 0.03, drum, per=0, sides=6))
    ash = _hf((2 * r - 0.1, 2 * r - 0.1), lambda x, y: 0.82 + 0.05 * np.exp(-(x ** 2 + y ** 2) / 0.04) + (fields.noise(x, y, 14, 3, seed) - 0.5) * 0.03, soot, 40, (0, 0, 0),
              inside=lambda x, y: x ** 2 + y ** 2 < (r - 0.06) ** 2, name='ash')
    parts.append(ash)
    ptsE = rng.uniform(-0.2, 0.2, (9, 2))
    for i, (x, y) in enumerate(ptsE):
        if x * x + y * y < 0.2 ** 2:
            parts.append(model.box((rng.uniform(0.15, 0.3), 0.04, 0.035), _wood(seed + i, 0.4, 0.9), (x, y, 0.86), rng.uniform(0, 180), 0.008))   # charred sticks
    parts.append(_hf((0.34, 0.3), lambda x, y: 0.855 + (fields.noise(x, y, 16, 3, seed + 3) - 0.5) * 0.02, ember, 40, (0.02, -0.03, 0),
                     inside=lambda x, y: (x / 0.16) ** 2 + (y / 0.14) ** 2 < 1.0 + (fields.noise(x, y, 11, 2, seed) - 0.5) * 0.4, name='coals'))
    scorch = mats.custom('fw_scorch', lambda g: Surf(shade(PAL['soot'], 0.8), 0.0, 0.12), space='object')
    parts.append(_hf((1.0, 1.0), lambda x, y: 0.004 + 0 * x, scorch, 24, (0, 0, 0),
                     inside=lambda x, y: x ** 2 + y ** 2 < (0.38 + (fields.noise(x, y, 6, 3, seed) - 0.5) * 0.3) ** 2, name='scorch'))
    return model.group(parts, (*at, 0), rot)


@prop
def lantern(at=(0, 0), rot=0, seed=0, variant=0, w=0.2, h=0.2, height=0.25, **_):
    iron = _iron(seed, 0.4, 0.5, 0.7)
    glass = mats.custom('fw_lamp', lambda g: Surf(shade(PAL['lamp'], 0.85), 0.0, 0.85), space='object')
    parts = [model.cylinder(0.075, 0.025, iron, (0, 0, 0.0), segments=20)]
    parts.append(model.lathe([(0.055, 0.02), (0.07, 0.04), (0.085, 0.1), (0.07, 0.17), (0.055, 0.19)], glass, segments=22, smooth=60))
    parts.append(model.lathe([(0, 0.19), (0.085, 0.19), (0.09, 0.205), (0.05, 0.225), (0.03, 0.24), (0.0, 0.24)], iron, segments=22))
    for k in range(4):
        a = k * math.pi / 2 + 0.4
        parts.append(model.tube([(0.07 * math.cos(a), 0.07 * math.sin(a), 0.03), (0.088 * math.cos(a), 0.088 * math.sin(a), 0.1), (0.07 * math.cos(a), 0.07 * math.sin(a), 0.19)], 0.004, iron, per=0, sides=4))
    ring = [(0.0, 0.07 * math.cos(t), 0.2 + 0.07 * math.sin(t)) for t in np.linspace(0.1, math.pi - 0.1, 12)]
    parts.append(model.tube(ring, 0.004, iron, per=0, sides=5))
    return model.group(parts, (*at, 0), rot)


# -- chandlery yards ------------------------------------------------------------------------------------------------------


def _chain(path, seed, mat, link=(0.075, 0.045), r=0.02, pitch=0.1, per=8, sag=0.0):
    """Chain laid along a path: links alternate flat and on edge. Returns the links joined into one object."""
    p = model.smooth_path(path, per)
    d = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
    s = np.arange(0.0, d[-1], pitch)
    c = np.column_stack([np.interp(s, d, p[:, k]) for k in range(3)])
    rng = np.random.default_rng(seed)
    links = []
    th = np.linspace(0, 2 * math.pi, 15)
    for i in range(len(c) - 1):
        t = c[i + 1] - c[i]
        t /= max(np.linalg.norm(t), 1e-9)
        up = np.array([0.0, 0.0, 1.0])
        sd = np.cross(t, up)
        n = np.linalg.norm(sd)
        sd = sd / n if n > 1e-6 else np.array([0.0, 1.0, 0.0])
        o = up if i % 2 else sd
        pts = [tuple(c[i] + t * link[0] * math.cos(a) + o * link[1] * math.sin(a) + rng.normal(0, 0.003, 3)) for a in th]
        links.append(model.tube(pts, r, mat, sides=6, per=0))
    return model.join(links, 'chain', smooth=50) if links else model.box((0.01, 0.01, 0.01), mat)


def _anchor(at, rot, z, seed, mat, L=1.2):
    """An admiralty anchor lying on its side: shank, ring, stock, two arms and flukes."""
    parts = [model.tube([(-L / 2, 0, 0.06), (L / 2 - 0.1, 0, 0.06)], 0.05, mat, per=0, sides=10)]
    parts.append(model.tube([(-L / 2 - 0.04, 0, 0.07), (-L / 2 - 0.12, 0.0, 0.14), (-L / 2 - 0.22, 0.0, 0.07), (-L / 2 - 0.12, 0.0, 0.0), (-L / 2 - 0.04, 0, 0.06)], 0.02, mat, per=6, sides=6))
    parts.append(model.tube([(-L / 2 + 0.12, -0.3, 0.1), (-L / 2 + 0.12, 0.3, 0.1)], 0.04, mat, per=0, sides=8))        # stock
    for sgn in (-1, 1):
        parts.append(model.tube([(L / 2 - 0.12, 0, 0.06), (L / 2 - 0.02, sgn * 0.12, 0.06), (L / 2 - 0.1, sgn * 0.34, 0.06), (L / 2 - 0.26, sgn * 0.44, 0.06)], 0.045, mat, per=6, sides=8))
        parts.append(model.slab([(0, 0), (0.0, sgn * 0.2), (-0.26, sgn * 0.1)], mat, 0.045, 0.09, 0.008, (L / 2 - 0.2, sgn * 0.3, 0.0), sgn * 14))   # the fluke
    return model.group(parts, (at[0], at[1], z), rot)


@prop
def anchor_heap(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=0.9, **_):
    rng = np.random.default_rng(seed)
    mat = _iron(seed, 0.9, 0.5, 0.8)
    parts = [_anchor((-0.25, 0.12), 12 + rng.uniform(-8, 8), 0.12, seed, mat, 1.25)]
    parts.append(_anchor((0.18, -0.12), -22 + rng.uniform(-10, 10), 0.26, seed + 1, mat, 1.05))
    for bx in (-0.55, 0.3):                                                                      # bearers lift them clear of the weeds
        parts.append(model.box((0.14, 1.15, 0.12), _wood(seed + 4, 0.9, 0.9), (bx, 0.0, 0.0), 6, 0.01))
    path = [(-0.7, -0.35, 0.05), (-0.3, -0.38, 0.08), (0.2, -0.28, 0.06), (0.62, -0.1, 0.09), (0.7, 0.25, 0.06), (0.3, 0.38, 0.1), (-0.15, 0.3, 0.12), (-0.55, 0.36, 0.06)]
    parts.append(_chain(path, seed, mat, (0.08, 0.05), 0.021, 0.115, 5))
    parts.append(model.box((0.28, 0.14, 0.2), _wood(seed + 2, 0.9, 0.9), (0.55, -0.32, 0.0), 8, 0.01))               # a chock under it
    parts.append(_hf((1.9, 0.9), lambda x, y: 0.003 + 0 * x, mats.custom('fw_rustwash', lambda g: Surf(g.mix(shade(PAL['soot'], 1.5), shade(PAL['rust_dark'], 0.8), g.noise(g.p, 12, 4)), 0.0, 0.2), space='object'), 24, (0, 0, 0),
                     inside=lambda x, y: (x / 0.8) ** 2 + (y / 0.36) ** 2 < 0.8 + (fields.noise(x, y, 6, 3, seed) - 0.5) * 0.9, name='stain'))
    return model.group(parts, (*at, 0), rot)


@prop
def chain_pile(at=(0, 0), rot=0, seed=0, variant=0, w=0.9, h=0.7, height=0.4, **_):
    rng = np.random.default_rng(seed)
    mat = _iron(seed, 0.85, 0.5, 0.8)
    path = [(-0.35, -0.2, 0.03), (0.0, -0.28, 0.05), (0.32, -0.12, 0.07), (0.25, 0.14, 0.09), (-0.05, 0.2, 0.11), (-0.28, 0.1, 0.13), (-0.12, -0.02, 0.17), (0.12, 0.02, 0.2), (0.4, 0.28, 0.04)]
    parts = [_chain(path, seed, mat, (0.07, 0.045), 0.019, 0.105, 5)]
    parts.append(model.tube([(0.4, 0.28, 0.04), (0.52, 0.2, 0.02)], 0.03, mat, per=0, sides=8))
    return model.group(parts, (*at, 0), rot)


@prop
def spar_stack(at=(0, 0), rot=0, seed=0, variant=0, w=5.0, h=1.0, height=0.9, **_):
    rng = np.random.default_rng(seed)
    L = float(w) - 0.2
    wood = _wood_w(seed, 'x', 0.75)
    band = _cached(('sparband', seed), lambda: mats.custom('sparband', lambda g: Surf(g.mix(mats.worn_wood.surf(g, 'x', 'plank').color, shade(PAL['chalk'], 0.55), g.step(((g.local.x + 3) / 1.0).frac(), 0.12, 0.1) * 0.8 * g.step(g.noise(g.p, 8, 4), 0.2, 0.5)), 0.0, 0.2), wear=0.8, grime=0.8, seed=seed, edge=0.02))
    iron = _iron(seed + 1, 0.85, 0.5, 0.7)
    rope = mats.rope(wear=0.7, grime=0.8, seed=seed, space='object')
    parts = []
    for bx in (-L * 0.38, -L * 0.05, L * 0.3):                                                       # bearers
        parts.append(model.box((0.18, 0.95, 0.13), _wood(seed + 4, 0.9, 0.9), (bx, 0.0, 0.0), bevel=0.012))
    rows = [(0.22, [-0.28, 0.0, 0.28]), (0.46, [-0.14, 0.14]), (0.66, [0.0])]
    for z, ys in rows:
        for y in ys:
            ln = L * rng.uniform(0.82, 1.0)
            x0 = -L / 2 + rng.uniform(0, L - ln)
            r0 = rng.uniform(0.075, 0.12)
            ctr = [(x0, y, z), (x0 + ln * 0.5, y + rng.normal(0, 0.004), z + 0.005), (x0 + ln, y + rng.normal(0, 0.02), z)]
            m = wood if rng.random() < 0.7 else band
            parts.append(model.loft(ctr, [r0, r0 * 0.9, r0 * 0.55], m, 12))
            parts.append(model.cylinder(r0 * 0.92, 0.012, iron, (x0 + ln * 0.06, y, z - r0 * 0.7), (0, 90, 0), segments=12))
            h2 = model.loft([(x0 + ln * 0.18, y, z), (x0 + ln * 0.2, y, z)], [r0 * 1.02, r0 * 1.02], iron, 12)
            parts.append(h2)
    for sx in (-L * 0.3, L * 0.25):                                                                   # lashings round the whole stack
        pts = [(sx, -0.46, 0.2), (sx + 0.02, -0.36, 0.7), (sx, 0.0, 0.82), (sx - 0.02, 0.36, 0.7), (sx, 0.46, 0.2)]
        parts.append(_rope(pts, 0.017, seed + int(sx * 7), 0.4))
    parts.append(model.cylinder(0.06, 0.1, iron, (rng.uniform(-L * 0.3, L * 0.3), 0.0, 0.84), (0, 90, 0), segments=10))   # a sheave block left on top
    return model.group(parts, (*at, 0), rot)


@prop
def buoy(at=(0, 0), rot=0, seed=0, variant=0, w=0.5, h=0.5, height=0.5, **_):
    rng = np.random.default_rng(seed)
    pair = (('arterial', 'chalk'), ('oxide', 'bottle'), ('bottle', 'chalk'))[seed % 3]
    paint = _cached(('buoy', seed), lambda: mats.custom('buoy', lambda g: Surf(
        g.mix(g.mix(shade(PAL[pair[0]], 0.55), shade(PAL[pair[1]], 0.5), g.step(((g.local.z * 3.3) + 4).frac(), 0.5, 0.52)),
              g.mix(shade(PAL['rust_dark'], 1.2), shade(PAL['oxide'], 0.75), g.noise(g.p, 22, 4)), g.step(g.noise(g.warp(g.p, 5, 0.1), 7, 5, 0.65), 0.45, 0.7) * 0.85),
        g.noise(g.p, 50, 3) * 0.004, 0.25), wear=0.7, grime=0.8, wet=0.2, seed=seed, edge=0.02))
    iron = _iron(seed, 0.9, 0.6, 0.8)
    R = 0.23
    prof = [(0, 0.0)] + [(R * math.sin(t), R - R * math.cos(t)) for t in np.linspace(0.12, math.pi - 0.12, 18)] + [(0, 2 * R)]
    ball = model.lathe(prof, paint, segments=36, smooth=60)
    parts = [model.group([ball], (0, 0, 0.0), (rng.uniform(-8, 8), rng.uniform(-8, 8), 0))]
    ring = [(0.07 * math.cos(t), 0.0, 2 * R + 0.06 + 0.07 * math.sin(t)) for t in np.linspace(0, 2 * math.pi, 16)]
    parts.append(model.tube(ring + ring[:1], 0.017, iron, per=0, sides=6))
    belt = [(R * 1.0 * math.cos(t), R * math.sin(t), R) for t in np.linspace(0, 2 * math.pi, 28)]
    parts.append(model.tube(belt + belt[:1], 0.013, iron, per=0, sides=6))
    parts.append(model.tube([(0.07, 0, 2 * R + 0.06), (0.25, 0.1, 0.05), (0.38, -0.12, 0.02), (0.2, -0.2, 0.02)], 0.018, mats.rope(wear=0.8, grime=0.9, seed=seed, space='object'), per=5, sides=6))
    return model.group(parts, (*at, 0), rot)


# -- the storm drain ------------------------------------------------------------------------------------------------------


def _bar_stain(seed):
    """Concrete with rust and wet streaks running down from where the bars set into it."""
    def build(g):
        s = mats.concrete.surf(g, crack=0.7, stain=0.9)
        rs = g.noise(g.vec(g.p.x * 14.0, g.p.y * 0.8, g.p.z * 14.0), 1.0, 5, 0.62)
        s.color = g.mix(s.color, shade(PAL['rust_dark'], 1.1), g.step(rs, 0.62, 0.9) * 0.55)
        s.color = g.mix(s.color, shade(PAL['eel'], 0.7), g.step(g.noise(g.vec(g.p.x * 6.0, g.p.y * 0.7, g.p.z * 6.0), 1.0, 5, 0.6), 0.6, 0.9) * 0.6)
        crev = 1.0 - g.ao(0.12, local=True)
        m = g.step(g.noise(g.warp(g.p, 3, 0.15), 5, 6, 0.62) * 0.7 + crev * 0.4 + g.up * 0.15, 0.78, 1.1)
        s.color = g.mix(s.color, g.mix(shade(PAL['sedge'], 0.42), shade(PAL['sedge'], 0.9), g.noise(g.p, 30, 3)), m * 0.8)
        s.gloss = g.mix(s.gloss, 0.1, m)
        return s
    return _cached(('barstain', seed), lambda: mats.custom('barstain', build, wear=0.55, grime=0.6, wet=0.35, seed=seed, edge=0.03))


@prop
def drain_head(at=(0, 0), rot=0, seed=0, variant=0, w=7.0, h=1.0, height=2.6, **_):
    rng = np.random.default_rng(seed)
    W = float(w)
    stone = _bar_stain(seed)
    stencil = fields.label('OUTFALL 4', 0.22)
    top = _cached(('drainhead_top', seed), lambda: mats.custom('dh_top', lambda g: _with_ink(g, stencil), wear=0.55, grime=0.6, wet=0.2, seed=seed, edge=0.03))
    dark = mats.custom('dh_dark', lambda g: Surf(shade(PAL['soot'], 0.45), 0.0, 0.5), space='object')
    iron = _iron(seed + 1, 0.8, 0.5, 0.7)
    m0, m1 = -1.55, 1.55                                                                      # the mouth, along x
    parts = []
    # the headwall: two thick piers and a lintel, a gap between
    for sgn, (x0, x1) in ((-1, (-W / 2, m0)), (1, (m1, W / 2))):
        parts.append(model.box((x1 - x0, 0.96, 2.5), stone, ((x0 + x1) / 2, 0.0, 0.0), 0, 0.05, 3))
    parts.append(model.box((W, 0.2, 0.1), top, (0, -0.4, 2.5), bevel=0.012))                        # coping strip carrying the stencil, at the front
    # the mouth: an open throat with a dark floor, a grating of bars lying over the top of it
    parts.append(model.box((m1 - m0, 1.0, 0.03), dark, (0, 0.0, 0.0), bevel=0.004))
    for z in (2.4, 2.44):
        for y in (0.3, -0.3):
            parts.append(model.box((m1 - m0 + 0.3, 0.07, 0.06), iron, (0.0, y, z - 0.03), bevel=0.01))
    n = 17
    for i in range(n):
        x = m0 + 0.08 + (m1 - m0 - 0.16) * i / (n - 1)
        if i == 9:                                                                                    # bent up and out, leaving the gap
            pts = [(x, 0.46, 2.47), (x + 0.02, 0.0, 2.55), (x + 0.1, -0.5, 2.45), (x + 0.4, -0.95, 1.7), (x + 0.75, -1.2, 0.9), (x + 0.9, -1.3, 0.06)]
            parts.append(model.tube(pts, 0.024, iron, sides=6, per=6))
        elif i == 10:
            parts.append(model.tube([(x, 0.46, 2.47), (x - 0.02, 0.0, 2.5), (x - 0.03, -0.46, 2.47)], 0.024, iron, sides=6, per=4))
        else:
            parts.append(model.box((0.05, 0.98, 0.05), iron, (x, 0.0, 2.44), bevel=0.008))
    # the apron and the stain below the mouth
    wet = mats.custom('dh_wet', lambda g: Surf(g.mix(shade(PAL['eel'], 0.55), shade(PAL['silt'], 0.5), g.noise(g.p, 15, 4)), g.noise(g.p, 40, 3) * 0.004, 0.85), wear=0, grime=0.4, wet=0.8, seed=seed, space='object')
    parts.append(_hf((m1 - m0 + 1.6, 1.25), lambda x, y: 0.006 + (fields.noise(x, y, 10, 3, seed) - 0.5) * 0.01, wet, 40, (0.0, -1.0, 0.0),
                     inside=lambda x, y: (x / ((m1 - m0 + 1.6) / 2)) ** 2 + (y / 0.6) ** 2 < 1.0 + (fields.noise(x, y, 6, 3, seed) - 0.5) * 0.6, name='apron'))
    for k, dx in enumerate((-1.0, 0.1, 1.05)):                                                    # the runnels the outflow has worn across the apron
        run = [(dx + 0.05 * math.sin(t * 5 + k), -0.55 - t * 0.6, 0.012) for t in np.linspace(0, 1, 9)]
        parts.append(model.tube(run, 0.035 - 0.006 * k, wet, per=0, sides=6))
    chalk = mats.custom('fw_dhchalk', lambda g: Surf(shade(PAL['chalk'], 0.7), 0.0, 0.2), space='object', wear=0.6, grime=0.8, seed=seed)
    for (x0, y0, x1, y1) in ((-1.9, -1.3, -1.9, -0.85), (-1.9, -0.85, -2.05, -1.0), (-1.9, -0.85, -1.75, -1.0)):   # a raider's chalk arrow up to the mouth
        d = math.hypot(x1 - x0, y1 - y0)
        parts.append(model.box((0.035, d, 0.008), chalk, ((x0 + x1) / 2, (y0 + y1) / 2, 0.0), math.degrees(math.atan2(x1 - x0, -(y1 - y0))) + 0, 0.002))
    # weed in the cracks and a drift of silt in the corners
    weed = mats.sedge()
    for gx in (-W / 2 + 0.3, W / 2 - 0.3, m0 - 0.25, m1 + 0.25):
        parts += _grass_at((gx - 0.3, -0.35, gx + 0.3, 0.4), weed, seed + int(gx * 5), 200, 0.35, 2.5)
    return model.group(parts, (*at, 0), rot)


def _with_ink(g, art):
    s = mats.concrete.surf(g, crack=0.7, stain=0.9)
    flake = g.step(g.noise(g.p, 12, 5, 0.7), 0.25, 0.55)
    s.color = g.mix(s.color, shade(PAL['chalk'], 0.6), art.at(g, 0.0, 0.0, 0.0) * 0.9 * flake)
    crev = 1.0 - g.ao(0.12, local=True)
    m = g.step(g.noise(g.warp(g.p, 3, 0.15), 5, 6, 0.62) * 0.7 + crev * 0.35 + g.up * 0.3, 0.8, 1.05)
    s.color = g.mix(s.color, g.mix(shade(PAL['sedge'], 0.42), shade(PAL['sedge'], 0.9), g.noise(g.p, 30, 3)), m * 0.85)
    return s


def _poly_blob(rng, rx, ry, n=9, jag=0.28):
    a = np.sort(rng.uniform(0, 2 * math.pi, n))
    return [(rx * math.cos(t) * rng.uniform(1 - jag, 1.0), ry * math.sin(t) * rng.uniform(1 - jag, 1.0)) for t in a]


@prop
def culvert_wing(at=(0, 0), rot=0, seed=0, variant=0, w=4.0, h=1.0, height=1.0, **_):
    rng = np.random.default_rng(seed)
    mirror = -1 if variant % 2 else 1
    stone = _bar_stain(seed + variant)
    L = float(w)
    parts = []
    y_at = lambda x: mirror * (0.2 - 0.1 * (x + L / 2))                                           # splays out as it runs from the mouth
    pts = [(-L / 2, y_at(-L / 2) + 0.18), (L / 2 - (0.9 if variant % 2 == 0 else 0.0), y_at(L / 2) + 0.18), (L / 2 - (0.9 if variant % 2 == 0 else 0.0), y_at(L / 2) - 0.18), (-L / 2, y_at(-L / 2) - 0.18)]
    pts = model.roughen([tuple(q) for q in pts], 0.03, 0.12, seed)
    parts.append(model.slab(pts, stone, 0.0, 1.0, 0.045, (0, 0, 0.0), 0))
    foot = [(-L / 2 + 0.05, y_at(-L / 2) + 0.34), (L / 2 - 0.1, y_at(L / 2) + 0.34), (L / 2 - 0.1, y_at(L / 2) - 0.34), (-L / 2 + 0.05, y_at(-L / 2) - 0.34)]
    parts.append(model.slab(model.roughen([tuple(q) for q in foot], 0.04, 0.2, seed + 2), stone, 0.0, 0.1, 0.03))
    if variant % 2 == 0:                                                                          # the end has broken off: rebar and chunks
        ex = L / 2 - 0.9
        for k in range(3):
            parts.append(model.tube([(ex - 0.02, y_at(ex) + (k - 1) * 0.1, 0.6 + 0.12 * (k % 2)), (ex + 0.12, y_at(ex) + (k - 1) * 0.11, 0.76 - 0.14 * k), (ex + 0.26, y_at(ex) + (k - 1) * 0.1 + 0.08, 0.5 - 0.12 * k)], 0.011, _iron(seed + k, 0.95, 0.5, 0.7), sides=5, per=5))
        for k in range(5):
            c = model.slab(_poly_blob(rng, 0.15, 0.11, 7), stone, 0.0, rng.uniform(0.09, 0.22), 0.025,
                           (ex + rng.uniform(0.15, 0.95), y_at(ex + 0.5) + rng.uniform(-0.3, 0.3), 0.0), rng.uniform(0, 180))
            parts.append(c)
    else:
        for k in range(4):                                                                        # a hairline split, rebar ends rusting through
            parts.append(model.box((0.02, 0.2, 0.012), _iron(seed + k, 0.9, 0.5, 0.7), (-L / 2 + 0.6 + k * 0.9, y_at(-L / 2 + 0.6 + k * 0.9) + rng.choice([-0.1, 0.1]), 1.0), 0, 0.002))
    parts += _grass_at((-L / 2, -0.5, L / 2, 0.5), mats.sedge(), seed, 150, 0.3, 0.0)
    return model.group(parts, (*at, 0), rot)


@prop
def fallen_block(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=0.9, **_):
    rng = np.random.default_rng(seed)
    stone = _bar_stain(seed)
    iron = _iron(seed, 0.95, 0.5, 0.7)
    parts = [model.slab(model.roughen(_poly_blob(rng, 0.42, 0.34, 8, 0.22), 0.035, 0.1, seed), stone, 0.0, 0.62, 0.05, (0, 0, 0.0), rng.uniform(0, 180))]
    parts.append(model.slab(model.roughen(_poly_blob(rng, 0.22, 0.2, 7, 0.3), 0.025, 0.08, seed + 3), stone, 0.0, 0.34, 0.04, (0.36, 0.16, 0.0), rng.uniform(0, 180)))
    parts.append(model.slab(_poly_blob(rng, 0.13, 0.1, 6, 0.3), stone, 0.0, 0.18, 0.03, (-0.38, -0.3, 0.0), rng.uniform(0, 180)))
    for k in range(4):                                                                                  # rebar sprouting from the broken face
        y = -0.18 + k * 0.12
        parts.append(model.tube([(0.2, y, 0.5), (0.34 + 0.05 * k, y + 0.05, 0.6 - 0.05 * k), (0.52, y + 0.12 * (k % 2 - 0.5), 0.45 - 0.07 * k)], 0.011, iron, sides=5, per=5))
    for k in range(9):
        a = rng.uniform(0, 6.28)
        parts.append(model.pebble(rng.uniform(0.025, 0.06), stone, seed + k, 0.5))
        parts[-1].location = (0.5 * math.cos(a), 0.45 * math.sin(a), 0.01)
    parts += _grass_at((-0.5, -0.5, 0.5, 0.5), mats.sedge(), seed, 300, 0.25, 0.0)
    return model.group(parts, (*at, 0), rot)


@prop
def drain_grating(at=(0, 0), rot=0, seed=0, variant=0, w=1.6, h=1.2, height=0.05, **_):
    rng = np.random.default_rng(seed)
    iron = _iron(seed, 0.85, 0.5, 0.8)
    pit = mats.custom('fw_pit', lambda g: Surf(g.mix(shade(PAL['soot'], 0.5), shade(PAL['eel'], 0.45), g.noise(g.p, 14, 3)), 0.0, 0.7), space='object', wet=0.4)
    W, H = float(w) - 0.1, float(h) - 0.1
    parts = [model.box((W, H, 0.012), pit, (0, 0, 0.0), bevel=0.002)]
    for sy in (-1, 1):
        parts.append(model.box((W + 0.1, 0.06, 0.05), iron, (0, sy * (H / 2 + 0.01), 0.0), bevel=0.008))
    for sx in (-1, 1):
        parts.append(model.box((0.06, H, 0.05), iron, (sx * (W / 2 + 0.01), 0, 0.0), bevel=0.008))
    n = 13
    for i in range(n):
        x = -W / 2 + 0.08 + (W - 0.16) * i / (n - 1)
        if i == 4:
            pts = [(x, -H / 2, 0.05), (x + 0.02, -0.1, 0.12), (x + 0.12, 0.2, 0.2), (x + 0.1, H / 2 - 0.1, 0.1)]                 # a bent bar
            parts.append(model.tube(pts, 0.014, iron, sides=6, per=5))
        else:
            parts.append(model.box((0.028, H, 0.035), iron, (x, 0, 0.012), bevel=0.005))
    parts.append(model.box((W, 0.025, 0.025), iron, (0, 0, 0.04), bevel=0.004))
    silt = mats.custom('fw_silt', lambda g: Surf(g.mix(shade(PAL['silt'], 0.7), shade(PAL['eel'], 0.6), g.noise(g.p, 12, 4)), g.noise(g.p, 40, 3) * 0.004, 0.4), space='object', wet=0.3)
    for k in range(3):
        parts.append(_hf((0.5, 0.3), lambda x, y: 0.02 + (fields.noise(x, y, 14, 3, seed + k) - 0.5) * 0.01, silt, 32,
                         (rng.uniform(-W / 2 + 0.2, W / 2 - 0.2), rng.uniform(-H / 2 + 0.1, H / 2 - 0.1), 0.0), rng.uniform(0, 180),
                         inside=lambda x, y: (x / 0.24) ** 2 + (y / 0.14) ** 2 < 1.0, name='silt'))
    return model.group(parts, (*at, 0), rot)


@prop
def drift_wrack(at=(0, 0), rot=0, seed=0, variant=0, w=1.6, h=2.2, height=0.1, **_):
    rng = np.random.default_rng(seed)
    kelp = mats.custom('fw_kelp', lambda g: Surf(g.mix(g.mix(shade(PAL['soot'], 1.9), shade(PAL['silt'], 0.7), g.noise(g.p, 14, 4)), shade(PAL['sedge_dry'], 0.42), g.step(g.noise(g.p, 8, 4), 0.45, 0.75) * 0.7),
                                                    g.noise(g.p, 36, 4) * 0.012, 0.55), wet=0.5, seed=seed, space='object')
    wood = _wood(seed, 0.9, 0.9, wet=0.5)
    parts = []
    W, H = float(w), float(h)
    kind = seed % 3                                                                                  # a heap of weed, of sticks, or of what the river threw out with it
    parts.append(_hf((W, H), lambda x, y: np.clip(1 - np.abs(x / (W / 2)) ** 2 - np.abs(y / (H / 2)) ** 2, 0, 1) ** 0.5 * 0.045 + model.crumple(x, y, 9, 0.025, seed),
                     kelp, 44, (0, 0, 0.0), rng.uniform(0, 180),
                     inside=lambda x, y: np.abs(x / (W / 2 - 0.05)) ** 2 + np.abs(y / (H / 2 - 0.05)) ** 2 < 1.0 + (fields.noise(x, y, 4, 3, seed) - 0.5) * 0.55, name='weed'))
    for k in range(int(rng.integers(10, 16)) * (2 if kind == 1 else 1)):                            # twigs and sticks
        a, r = rng.uniform(0, 6.28), rng.uniform(0.1, 0.9)
        x, y = r * (W / 2 - 0.15) * math.cos(a), r * (H / 2 - 0.15) * math.sin(a)
        d = rng.uniform(0, 6.28)
        ln = rng.uniform(0.25, 0.85)
        parts.append(model.tube([(x, y, 0.04), (x + ln * 0.5 * math.cos(d), y + ln * 0.5 * math.sin(d) + rng.normal(0, 0.03), 0.05), (x + ln * math.cos(d), y + ln * math.sin(d), 0.04)],
                                rng.uniform(0.006, 0.02), wood, sides=5, per=4))
    strand = mats.custom('fw_strand', lambda g: Surf(g.mix(shade(PAL['sedge_dry'], 0.35), shade(PAL['sedge'], 0.5), g.noise(g.p, 20, 3)), 0.0, 0.5), wet=0.4, seed=seed, space='object')
    for k in range((34, 14, 22)[kind]):                                                              # ribbons of weed lying every way
        a, r = rng.uniform(0, 6.28), rng.uniform(0.0, 0.95)
        x, y = r * (W / 2 - 0.25) * math.cos(a), r * (H / 2 - 0.25) * math.sin(a)
        d, ln = rng.uniform(0, 6.28), rng.uniform(0.35, 0.8)
        mid = (x + ln * 0.5 * math.cos(d) + rng.normal(0, 0.07), y + ln * 0.5 * math.sin(d) + rng.normal(0, 0.07))
        parts.append(model.loft([(x, y, 0.045), (mid[0], mid[1], 0.06), (x + ln * math.cos(d), y + ln * math.sin(d), 0.045)], [(0.012, 0.035)] * 3, strand, 6))
    glass = mats.glass(dirt=0.7, seed=seed, space='object')
    for k in range(int(rng.integers(2, 5)) + (4 if kind == 2 else 0)):                            # bottles
        a = rng.uniform(0, 6.28)
        x, y = rng.uniform(-W / 2 + 0.2, W / 2 - 0.2), rng.uniform(-H / 2 + 0.2, H / 2 - 0.2)
        prof = [(0, 0), (0.04, 0), (0.04, 0.14), (0.02, 0.2), (0.015, 0.26), (0.0, 0.26)]
        parts.append(model.group([model.lathe(prof, glass, (0, 0, 0), (0, 90, 0), segments=12)], (x, y, 0.045), (0, 0, math.degrees(a))))
    for k in range(int(rng.integers(1, 3)) + (2 if kind == 1 else 0)):                              # a plank, a rope end
        parts.append(model.board(rng.uniform(0.4, 0.9), 0.12, 0.03, wood, seed + k, (rng.uniform(-W / 3, W / 3), rng.uniform(-H / 3, H / 3), 0.04), rng.uniform(0, 180)))
    parts.append(model.tube([(0.0, 0.0, 0.05), (0.3, 0.15, 0.06), (0.45, -0.1, 0.05), (0.2, -0.25, 0.05)], 0.02, mats.rope(wear=0.7, grime=0.9, seed=seed, space='object'), per=6, sides=6))
    return model.group(parts, (*at, 0), rot)


@prop
def tyre_pile(at=(0, 0), rot=0, seed=0, variant=0, w=0.9, h=0.9, height=0.5, **_):
    rng = np.random.default_rng(seed)
    rub = mats.rubber(wear=0.6, grime=0.9, wet=0.3, seed=seed, space='object')
    prof = [(0.245 + 0.07 * np.sign(math.cos(t)) * abs(math.cos(t)) ** 0.66, 0.1 + 0.1 * np.sign(math.sin(t)) * abs(math.sin(t)) ** 0.66) for t in np.linspace(-math.pi / 2, 3 * math.pi / 2, 28)]
    water = mats.custom('fw_tyrewater', lambda g: Surf(shade(PAL['eel'], 0.4), 0.0, 0.95), space='object')
    parts = []
    for k in range(3):
        a = rng.uniform(0, 6.28)
        ring = model.lathe(prof, rub, (0, 0, 0), 0, 28, 45)
        parts.append(model.group([ring], (0.08 * math.cos(a), 0.08 * math.sin(a), 0.2 * k), (0, 0, rng.uniform(0, 360))))
    parts.append(model.cylinder(0.15, 0.004, water, (0.08 * math.cos(a), 0.08 * math.sin(a), 0.2 * 2 + 0.07), segments=24))
    parts.append(model.group([model.lathe(prof, rub, (0, 0, 0), 0, 28, 45)], (0.2, 0.2, 0.0), (rng.uniform(40, 70), rng.uniform(-10, 10), rng.uniform(0, 360))))
    return model.group(parts, (*at, 0), rot)


@prop
def spilled_load(at=(0, 0), rot=0, seed=0, variant=0, w=1.8, h=1.6, height=0.3, **_):
    rng = np.random.default_rng(seed)
    v = seed % 2
    W, H = float(w), float(h)
    wood = _wood(seed, 0.9, 0.9, board=0.11)
    parts = []
    if v == 0:                                                                                      # burst sacks of grain, loose across the road
        grain = mats.custom('fw_grain', lambda g: Surf(g.mix(shade(PAL['sedge_dry'], 0.6), shade(PAL['silt'], 0.8), g.noise(g.p, 25, 4)), g.noise(g.p, 90, 2) * 0.006, 0.12), space='object', grime=0.3, seed=seed)
        parts.append(_hf((W, H), lambda x, y: np.clip(1 - (x / (W * 0.45)) ** 2 - (y / (H * 0.4)) ** 2, 0, 1) ** 0.5 * 0.05 + (fields.noise(x, y, 25, 3, seed) - 0.5) * 0.012, grain, 40, (0.1, 0.0, 0.0), 0,
                         inside=lambda x, y: (x / (W * 0.48)) ** 2 + (y / (H * 0.44)) ** 2 < 1.0 + (fields.noise(x, y, 6, 3, seed) - 0.5) * 0.55, name='grain'))
        parts.append(_sacks(rng, (-0.5, 0.15), 2, 0.0, seed))
        parts.append(_sacks(rng, (0.4, -0.35), 1, 0.0, seed + 2))
    else:                                                                                           # a smashed crate with its packing and tins
        straw = _hay_mat(seed)
        parts.append(_hf((W * 0.8, H * 0.7), lambda x, y: np.clip(1 - (x / (W * 0.38)) ** 2 - (y / (H * 0.32)) ** 2, 0, 1) ** 0.5 * 0.07 + model.crumple(x, y, 14, 0.02, seed), straw, 44, (0.0, 0.0, 0.0), 0,
                         inside=lambda x, y: (x / (W * 0.4)) ** 2 + (y / (H * 0.35)) ** 2 < 1.0 + (fields.noise(x, y, 7, 3, seed) - 0.5) * 0.5, name='straw'))
        tin = mats.custom('fw_tin', lambda g: Surf(g.mix(shade(PAL['pewter'], 0.7), shade(PAL['rust_light'], 0.7), g.step(g.noise(g.p, 16, 4), 0.5, 0.8)), 0.0, 0.45), wear=0.5, grime=0.8, seed=seed, space='object')
        for k in range(7):
            parts.append(model.cylinder(0.05, 0.07, tin, (rng.uniform(-W * 0.45, W * 0.45), rng.uniform(-H * 0.4, H * 0.4), 0.0), 0, 0.006, 14))
    for k in range(int(rng.integers(4, 7))):
        parts.append(model.board(rng.uniform(0.3, 0.8), 0.11, 0.03, wood, seed + k, (rng.uniform(-W * 0.4, W * 0.4), rng.uniform(-H * 0.4, H * 0.4), 0.0), rng.uniform(0, 180)))
    return model.group(parts, (*at, 0), rot)


@prop
def wire_down(at=(0, 0), rot=0, seed=0, variant=0, w=4.0, h=0.8, height=0.1, **_):
    rng = np.random.default_rng(seed)
    iron = _iron(seed, 0.7, 0.3, 0.5)
    porc = mats.custom('porcelain2', lambda g: Surf(shade(PAL['chalk'], 0.55), 0.0, 0.6), space='object', wear=0.2, grime=0.8)
    parts = []
    for k, y0 in enumerate((-0.18, 0.05)):
        xs = np.linspace(-w / 2 + 0.1, w / 2 - 0.1, 22)
        pts = [(x, y0 + 0.12 * math.sin(x * 1.7 + k * 2) + rng.normal(0, 0.03), 0.012 + 0.02 * (1 + math.sin(x * 5 + k)) * (rng.random() < 0.3)) for x in xs]
        parts.append(model.tube(pts, 0.013, iron, sides=5, per=0))
    loop = [(0.7 + 0.2 * math.cos(t), 0.16 + 0.14 * math.sin(t), 0.02 + 0.015 * math.sin(3 * t)) for t in np.linspace(0, 4.4 * math.pi, 44)]
    parts.append(model.tube(loop, 0.013, iron, sides=5, per=0))
    parts.append(model.group([model.lathe([(0, 0), (0.05, 0), (0.055, 0.03), (0.045, 0.06), (0.06, 0.09), (0.035, 0.11), (0.0, 0.11)], porc, (0, 0, 0), (0, 90, 0), segments=14)], (-0.9, 0.12, 0.06), (0, 0, 20)))
    parts.append(model.box((0.8, 0.1, 0.1), _wood(seed, 0.9, 0.9), (-0.4, -0.22, 0.0), -16, 0.012))                    # a splintered chunk of crossarm
    parts.append(model.box((0.3, 0.07, 0.07), _wood(seed + 1, 0.9, 0.9), (0.55, -0.28, 0.0), 24, 0.012))
    return model.group(parts, (*at, 0), rot)
