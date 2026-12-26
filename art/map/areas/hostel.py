"""Props of both houses of the Seamen's Hostel and the yard between them.

Kinds to build: bunk, bed_single, locker, bedding_heap, floor_litter, strewn_papers, desk, med_cupboard, wash_trough,
bath_tub, broken_tiles, mess_table, stove, range, smashed_crockery, wash_copper, mangle, clothes_horse, linen_shelf,
privy, coal_bunker, coal_spill, bicycle_rack, water_butt, washing_line, garden_bed.
How a builder looks is in areas/__init__.py. Look at yours with art/map/show.py hostel.

The story: lived in, then left in a hurry. Beds were slept in and stripped, drawers are out, the stove is cold. Every
prop takes its wear from `seed`, so two bunks never match, and nothing here depends on the chunk it is baked in.
"""
import math

import numpy as np

from lib import fields, mats, model
from lib.mats import PAL, Surf
from lib.nodes import hexc, shade

PROPS = {}

# -- small shared things ---------------------------------------------------------------------------------------------

# blanket and cloth colours, as dull as wool gets after a few winters (sRGB hex)
CLOTH = ['#4A5566', '#5F6650', '#6E3E39', '#8A7444', '#6B6C67', '#5B4A38', '#B0A78C', '#3F5A58', '#7A5C48', '#8C8F86']


def _rng(seed, salt=0):
    return np.random.default_rng(abs(int(seed)) * 7919 + salt)


def fabric(base, seed=0, stripe=None, freq=9.0, axis='y', check=False, stain=0.5, wear=0.2, grime=0.5, wet=0.0, nap=1.0,
           name='cloth', bands=None):
    """Woven stuff in any colour: blanket, sheet, ticking, coat. stripe is a second colour, in stripes `freq` per metre
    across the object's local `axis`; check adds the other direction too."""
    import bpy
    key = f'hostel-fabric|{base}|{seed % 7}|{stripe}|{freq}|{axis}|{check}|{stain}|{wear}|{grime}|{wet}|{nap}|{name}|{bands}'
    old = next((m for m in bpy.data.materials if m.get('key') == key), None)
    if old:
        return old
    base_c = hexc(base)
    stripe_c = hexc(stripe) if stripe else None

    def build(g):
        n = g.noise(g.p, 4.5, 4)
        fuzz = g.noise(g.p, 70, 3, 0.7)
        c = g.mix(shade(base_c, 0.78), shade(base_c, 1.18), n)
        if stripe_c:
            u = g.local.y if axis == 'y' else g.local.x
            d = ((u * freq).frac() - 0.5).abs()
            s = g.step(d, 0.32, 0.2)
            if check:
                v = g.local.x if axis == 'y' else g.local.y
                s = s.max(g.step(((v * freq).frac() - 0.5).abs(), 0.32, 0.2) * 0.7)
            c = g.mix(c, stripe_c, s * 0.85)
        if bands:                                                            # two dark bands near the ends, a binding round the hem
            bw, bh, bc = bands
            nx, ny = g.local.x.abs() / (bw / 2), g.local.y.abs() / (bh / 2)
            band = g.step((nx - 0.78).abs(), 0.075, 0.04)
            hem = g.step(nx.max(ny), 0.93, 0.96)
            c = g.mix(c, hexc(bc), (band * 0.9).max(hem * 0.7))
        weave = g.noise(g.p * (110, 24, 50), 1.0, 2) * 0.5 + g.noise(g.p * (24, 110, 50), 1.0, 2) * 0.5
        c = c * (0.88 + weave * 0.2) * (0.68 + 0.32 * g.ao(0.06, samples=6))
        blot = g.step(g.noise(g.p, 1.7, 5, 0.6), 0.56, 0.88) * stain
        c = g.mix(c, g.mix(shade(PAL['silt'], 0.55), shade(PAL['oxide'], 0.42), g.noise(g.p, 3, 3)), blot * 0.6)
        return Surf(c, mats.folds(g, 7, 0.01) + fuzz * 0.004 * nap, 0.05 + blot * 0.1)
    m = mats.custom(name, build, wear=wear, grime=grime, wet=wet, seed=seed, space='object', edge=0.02)
    m['key'] = key
    return m


def crochet(seed=0):
    """A crocheted counterpane: a net of cream thread over a dark ground, gone yellow with age."""
    def build(g):
        net = g.step(g.cells(g.warp(g.p, 9, 0.012), 24, 'DISTANCE_TO_EDGE'), 0.03, 0.0)
        eye = g.step(g.cells(g.warp(g.p, 9, 0.012), 24), 0.1, 0.03)
        c = g.mix(shade(hexc('#5E4B3E'), 0.8), shade(PAL['oilskin'], 1.0), (net * 0.9).max(eye * 0.6))
        c = g.mix(c, shade(PAL['silt'], 0.55), g.step(g.noise(g.p, 2, 5), 0.6, 0.9) * 0.5)
        return Surf(c, (net * 0.006 + eye * 0.004) + g.noise(g.p, 90, 2) * 0.002, 0.05)
    return mats.custom('crochet', build, wear=0.1, grime=0.5, seed=seed, space='object')


def paper(seed=0, tone=0.55, ruled=True):
    def build(g):
        n = g.noise(g.p, 11, 4)
        c = g.mix(shade(PAL['chalk'], tone * 0.95), shade(PAL['oilskin'], tone * 1.15), n * 0.7)
        if ruled:
            line = g.step(((g.local.y * 44).frac() - 0.5).abs(), 0.42, 0.47) * 0.28
            ink = g.step(g.noise(g.p * (16.0, 60.0, 1.0), 1.0, 2), 0.55, 0.78) * g.step(g.noise(g.p, 5, 2), 0.25, 0.55) * 0.55
            c = g.mix(c, shade(PAL['soot'], 1.6), (line + ink).clamp())
        c = g.mix(c, shade(PAL['silt'], 0.6), g.step(g.noise(g.p, 2.4, 5), 0.6, 0.9) * 0.5)
        return Surf(c, g.noise(g.p, 60, 2) * 0.0015, 0.16)
    return mats.custom('paper', build, grime=0.45, wet=0.15, seed=seed, space='object')


def _stuff(seed):
    """Horsehair and kapok out of a slashed mattress."""
    def build(g):
        f = g.noise(g.p, 40, 4, 0.75)
        c = g.mix(shade(PAL['oilskin'], 0.6), shade(PAL['chalk'], 0.62), f)
        c = g.mix(c, shade(PAL['soot'], 1.4), g.step(g.noise(g.p, 15, 3), 0.7, 0.95) * 0.5)
        return Surf(c, f * 0.012, 0.04)
    return mats.custom('stuffing', build, grime=0.4, seed=seed, space='object')


def _iron(seed, color='bottle', rust=0.45, wear=0.65):
    return mats.painted_steel(color=color, rust=rust, fade=0.55, wear=wear, grime=0.5, seed=seed, space='object', edge=0.012)


def _ceramic(seed, tint='chalk', wear=0.5):
    return mats.enamel(color=tint, wear=wear, grime=0.6, seed=seed, space='object')


def _under(w, h, seed, blobs):
    """The height of what is under a cloth: a few soft lumps, as (x, y, rx, ry, height) in a plan w x h."""
    def over(x, y):
        s = 0 * x
        for cx, cy, rx, ry, ht in blobs:
            s = np.maximum(s, ht * np.exp(-(((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2)))
        return s
    return over


def _lump(size, height, mat, seed, at=(0, 0, 0), rot=0, fold=0.018, res=60, p=3, skew=0.0):
    """A soft heap of cloth (or ash, stuffing): draped over a few hidden lumps, so it has creases, a soft ragged outline and a
    shadowed fold where it meets the floor."""
    w, h = size
    rng = _rng(seed, 5)
    blobs = [(rng.normal(0, w * 0.12), rng.normal(0, h * 0.12), w * rng.uniform(0.2, 0.3), h * rng.uniform(0.2, 0.32), height * rng.uniform(0.6, 1.0)) for _ in range(3)]
    return model.drape(size, _under(w, h, seed, blobs), mat, max(fold, 0.015) * 1.8, 4.5, min(res, 70), seed, max(min(w, h) * 0.3, 0.08), at, rot)


def _folded(size, n, base, seed, at=(0, 0, 0), rot=0, stripe=None):
    """A stack of folded sheets or blankets: n layers, each a little out of line with the last, so it reads as cloth and not as a block."""
    rng = _rng(seed, 21)
    w, d = size
    m1 = fabric(base, seed, stripe=stripe, freq=10, axis='y', stain=0.8, grime=0.7, name='linen')
    m2 = fabric(base, seed + 3, stain=0.8, grime=0.7, name='linen2')
    parts, z = [], 0.0
    for i in range(n):
        th = rng.uniform(0.028, 0.05)
        parts.append(model.box((w + rng.normal(0, 0.012), d + rng.normal(0, 0.012), th), m1 if i % 3 else m2,
                               (rng.normal(0, 0.012), rng.normal(0, 0.012), z), rng.normal(0, 1.8), 0.012, 3))
        z += th * 0.92
    return model.group(parts, at, rot)


def _deck(cx, cy, z, length, width, thick, seed, n, wet=0.2, wear=0.7, grime=0.7, rot=0.0):
    """A top or shelf made of n separate boards laid side by side with hairline gaps, each its own length of timber."""
    rng = _rng(seed, 41)
    mat = mats.planks(board=None, axis='x', color='plank', wear=wear, grime=grime, wet=wet, seed=seed, space='object')
    bw = width / n
    parts = []
    for i in range(n):
        shift = rng.uniform(-0.01, 0.01)
        parts.append(model.board(length - rng.uniform(0, 0.03), bw - 0.006, thick - rng.uniform(0, 0.004), mat, seed + i * 5, (shift, -width / 2 + bw * (i + 0.5), 0.0), rng.normal(0, 0.4), 0.003, 0.004))
    return model.group(parts, (cx, cy, z), rot)


def _mound(x, y, L, W, t, p=8):
    q = (np.abs(x) / (L / 2)) ** p + (np.abs(y) / (W / 2)) ** p
    return t * np.clip(1 - q, 0, 1) ** 0.42


def _mattress(L, W, t, mat, seed, at=(0, 0, 0), rot=0, tufts=True, slit=None, sag=0.0):
    """Ticking over horsehair: rounded edge, tuft dimples, a sag in the middle, and, if `slit` (x0, y0, x1, y1), a cut with
    its lips pulled apart."""
    rng = _rng(seed, 3)
    pts = [(gx, gy) for gx in np.arange(-L / 2 + 0.28, L / 2 - 0.15, 0.34) for gy in (-W * 0.25, W * 0.25)] if tufts else []

    def z(x, y):
        h = _mound(x, y, L, W, t)
        h = h - sag * np.exp(-((x / (L * 0.28)) ** 2 + (y / (W * 0.6)) ** 2)) * (h > 0)
        h = h + model.crumple(x, y, 4, t * 0.22, seed) * (h > 0.02)
        for gx, gy in pts:
            h = h - t * 0.3 * np.exp(-((x - gx) ** 2 + (y - gy) ** 2) / 0.0011) * (h > 0.02)
        if slit:
            x0, y0, x1, y1 = slit
            dx, dy = x1 - x0, y1 - y0
            ln = math.hypot(dx, dy)
            s = np.clip(((x - x0) * dx + (y - y0) * dy) / ln ** 2, 0, 1)
            d = np.hypot(x - (x0 + dx * s), y - (y0 + dy * s))
            lip = np.exp(-(d / 0.025) ** 2)
            h = h - t * 0.5 * np.exp(-(d / 0.012) ** 2) * (h > 0.02) + t * 0.1 * lip * np.sin(s * 3.1) * (h > 0.02)
        return h

    def inside(x, y):
        return (np.abs(x) / (L / 2)) ** 8 + (np.abs(y) / (W / 2)) ** 8 < 0.985 + 0.01 * rng.random()
    return model.grid((L, W), z, mat, 64, at, rot, smooth=75, inside=inside)


def _pillow(at, rot, mat, seed, size=(0.5, 0.33), flat=0.0):
    w, h = size

    def z(x, y):
        q = (np.abs(x) / (w / 2)) ** 3 + (np.abs(y) / (h / 2)) ** 3
        pinch = 1 - 0.55 * np.exp(-((np.abs(x) - w / 2) ** 2 + (np.abs(y) - h / 2) ** 2) / 0.006)
        return np.clip(1 - q, 0, 1) ** 0.5 * 0.09 * (1 - flat) * pinch + model.crumple(x, y, 9, 0.006, seed) * (q < 0.8)
    return model.grid(size, z, mat, 200, at, rot, smooth=80, inside=lambda x, y: (np.abs(x) / (w / 2)) ** 3 + (np.abs(y) / (h / 2)) ** 3 < 0.97)


def _duffel(at, rot, seed, mat=None):
    """A kit bag someone left behind: a lumpy canvas sausage with a strap."""
    rng = _rng(seed, 11)
    canvas = mat or mats.canvas(color=('webbing', 'canvas', 'oilskin')[seed % 3], wear=0.6, grime=0.7, seed=seed, space='object')
    L = rng.uniform(0.42, 0.52)
    path = [(-L / 2, 0, 0.13), (-L / 4, rng.normal(0, 0.02), 0.16), (L / 4, rng.normal(0, 0.02), 0.16), (L / 2, 0, 0.12)]
    body = model.loft(path, [(0.12, 0.13), (0.17, 0.17), (0.18, 0.16), (0.12, 0.12)], canvas, 14)
    body = model.wrinkle(body, 0.01, 8, seed, 1)
    strap = model.tube([(-L / 5, -0.17, 0.13), (-L / 5, 0.0, 0.31), (-L / 5, 0.17, 0.13)], 0.017, mats.webbing(wear=0.5, grime=0.6, seed=seed),
                       per=6, sides=6)
    return model.group([body, strap], at, rot)


def _coat(at, rot, seed):
    """A coat dropped in a heap: the body bunched up round a few lumps, one sleeve folded across the chest, the other trailing under
    it, so that it never reads as a person lying down."""
    rng = _rng(seed, 13)
    col = ('#3F4A55', '#5A5240', '#4B4F4A', '#6A5846')[seed % 4]
    cloth = fabric(col, seed + 5, wear=0.2, grime=0.6, name='coat')
    blobs = [(rng.normal(0, 0.06), rng.normal(0, 0.05), 0.17, 0.15, 0.1), (0.12, 0.08, 0.1, 0.12, 0.07), (-0.1, -0.1, 0.12, 0.1, 0.08)]
    body = model.drape((0.6, 0.5), _under(0.6, 0.5, seed, blobs), cloth, 0.05, 4, 56, seed, 0.14)
    s1 = model.loft([(0.12, 0.2, 0.05), (0.22, 0.14, 0.1), (0.3, 0.02, 0.09), (0.26, -0.08, 0.07)], [(0.055, 0.075), (0.05, 0.06), (0.045, 0.055), (0.035, 0.045)], cloth, 10)
    s2 = model.loft([(-0.1, -0.22, 0.03), (0.0, -0.3, 0.035), (0.16, -0.3, 0.03), (0.26, -0.22, 0.03)], [(0.05, 0.07), (0.05, 0.06), (0.04, 0.05), (0.035, 0.04)], cloth, 10)
    return model.group([body, model.wrinkle(s1, 0.012, 9, seed, 1), model.wrinkle(s2, 0.012, 9, seed + 3, 1)], at, rot)


def _book(size, at, rot, seed, z=0.0):
    rng = _rng(seed, 17)
    cover = mats.leather(color=('leather', 'oxide', 'bottle')[seed % 3], wear=0.7, grime=0.7, seed=seed, space='object') if seed % 3 == 0 else \
        mats.canvas(color=('canvas', 'webbing')[seed % 2], wear=0.7, grime=0.7, seed=seed, space='object') if seed % 3 == 1 else \
        mats.enamel(color='bottle', wear=0.8, grime=0.7, seed=seed, space='object')
    pages = mats.custom('pages', lambda g: Surf(g.mix(shade(PAL['oilskin'], 0.95), shade(PAL['silt'], 0.9), g.noise(g.p, 30, 3)),
                                                g.noise(g.p * (6, 6, 200), 1, 3) * 0.002, 0.1), grime=0.4, seed=seed, space='object')
    w, d, t = size
    blk = model.box((w - 0.012, d - 0.008, t - 0.01), pages, (0.004, 0, 0.005), 0, 0.001)
    top = model.box((w, d, 0.006), cover, (0, 0, t - 0.006), 0, 0.002)
    low = model.box((w, d, 0.006), cover, (0, 0, 0), 0, 0.002)
    spine = model.box((0.012, d, t), cover, (-w / 2 + 0.006, 0, 0), 0, 0.003)
    return model.group([blk, top, low, spine], (at[0], at[1], at[2] if len(at) > 2 else z), rot + rng.normal(0, 1.5))


def _bottle(r, h, at, glass_mat, cap_mat=None, label=None, seed=0):
    prof = [(0, 0), (r * 0.92, 0), (r, 0.004), (r, h * 0.62), (r * 0.9, h * 0.72), (r * 0.42, h * 0.8), (r * 0.4, h * 0.97), (0, h * 0.97)]
    parts = [model.lathe(prof, glass_mat, segments=16, smooth=40)]
    if cap_mat is not None:
        parts.append(model.cylinder(r * 0.46, h * 0.07, cap_mat, (0, 0, h * 0.93), segments=12, bevel=0.003))
    if label is not None:
        parts.append(model.cylinder(r * 1.012, h * 0.3, label, (0, 0, h * 0.18), segments=16, bevel=0.0015))
    return model.group(parts, at, 0)


def _glass(seed, tint='#2E4A38'):
    def build(g):
        n = g.noise(g.p, 4, 4)
        return Surf(g.mix(shade(hexc(tint), 0.55), shade(hexc(tint), 0.95), n), 0.0, 0.92, 0.0)
    return mats.custom('bottle', build, grime=0.3, seed=seed, space='object')


def _label(seed, col='#C8C0A0'):
    def build(g):
        c = g.mix(shade(hexc(col), 0.75), shade(PAL['silt'], 0.8), g.noise(g.p, 8, 4))
        ink = g.step(g.noise(g.p * (30.0, 30.0, 1.0), 1.0, 2), 0.55, 0.8) * 0.6
        return Surf(g.mix(c, shade(PAL['soot'], 1.5), ink), 0.0, 0.14)
    return mats.custom('label', build, grime=0.5, seed=seed, space='object')


def _sheet(at, rot, size, mat, seed, curl=0.012, z0=0.0):
    """A sheet of paper or card lying slightly curled."""
    w, h = size
    cx, cy = (np.random.default_rng(seed).normal(0, 1, 2))

    def z(x, y):
        return z0 + curl * ((x / w * 2) ** 2 * (0.5 + 0.5 * math.tanh(cx)) + (y / h * 2) ** 2 * 0.25 * (1 + math.tanh(cy))) \
            + model.crumple(x, y, 6, curl * 0.4, seed)
    return model.grid(size, z, mat, 36, at, rot, smooth=80, inside=lambda x, y: (np.abs(x) < w / 2 - 0.001) & (np.abs(y) < h / 2 - 0.001))


# -- bedrooms --------------------------------------------------------------------------------------------------------


def bunk(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=1.6, **_):
    """Iron two-tier bunk. From above: a frame of angle iron round the top mattress, and what was left on it. The state of
    the bed (made, stripped, slashed, half dragged off) and what was left behind (kit bag, coat) come from the seed."""
    rng = _rng(seed, 1)
    state = int(rng.integers(4))
    frame = _iron(seed, ('bottle', 'bottle', 'steel', 'oxide')[int(rng.integers(4))], 0.5, 0.7)
    iron2 = _iron(seed + 1, 'soot', 0.4, 0.7)
    L, W = 1.92, 0.86
    zt = 1.3                                                              # top of the slat deck of the upper tier
    parts = []
    for sx in (-1, 1):
        for sy in (-1, 1):
            parts.append(model.box((0.05, 0.05, 1.56), frame, (sx * 0.965, sy * 0.435, 0), bevel=0.008))
            parts.append(model.box((0.065, 0.065, 0.03), iron2, (sx * 0.965, sy * 0.435, 1.55), bevel=0.01))
    for sy in (-1, 1):
        parts.append(model.box((1.92, 0.035, 0.1), frame, (0, sy * 0.44, zt - 0.1), bevel=0.006))             # upper side angle
        parts.append(model.box((1.92, 0.035, 0.1), frame, (0, sy * 0.44, 0.34), bevel=0.006))               # lower
        parts.append(model.box((1.92, 0.05, 0.02), iron2, (0, sy * 0.455, zt - 0.016), bevel=0.004))
    for sx in (-1, 1):
        parts.append(model.box((0.035, 0.84, 0.035), frame, (sx * 0.965, 0, 1.5), bevel=0.006))             # head and foot rails
        parts.append(model.box((0.03, 0.84, 0.03), frame, (sx * 0.965, 0, 0.96), bevel=0.005))
        for yy in (-0.2, 0.0, 0.2):
            parts.append(model.box((0.018, 0.018, 0.5), iron2, (sx * 0.965, yy, 1.0), bevel=0.003))
    for xx in np.linspace(-0.86, 0.86, 8):                                  # slats under the mattress, seen where it is slashed
        parts.append(model.box((0.045, 0.82, 0.016), iron2, (xx, 0, zt - 0.03), bevel=0.003))
    lx = 0.3 + rng.uniform(-0.25, 0.4)                                      # ladder hooked on one side
    side = 1 if rng.random() < 0.5 else -1
    for dx in (-0.14, 0.14):
        parts.append(model.box((0.02, 0.025, 1.38), iron2, (lx + dx, side * 0.475, 0.05), bevel=0.004))
    for zz in np.linspace(0.3, 1.2, 5):
        parts.append(model.box((0.3, 0.022, 0.022), iron2, (lx, side * 0.475, zz), bevel=0.004))
    tick = fabric('#A89F86', seed + 2, stripe='#56626B', freq=13, axis='y', stain=1.0, grime=0.8, name='ticking')
    cheek = _mattress(1.9, 0.84, 0.12, tick, seed, (0, 0, zt), 0, tufts=True,
                      slit=((-0.5 + rng.uniform(-0.2, 0.2), -0.28, 0.35 + rng.uniform(-0.2, 0.2), 0.25 + rng.uniform(-0.1, 0.05)) if state == 2 else None),
                      sag=0.02)
    parts.append(cheek)
    head = 1 if rng.random() < 0.5 else -1
    bw = 1.25 if state == 0 else 1.0
    bh = 0.88 if state == 0 else 0.84
    cloth = fabric(CLOTH[int(rng.integers(len(CLOTH)))], seed + 3, name='blanket', grime=0.7,
                   bands=(bw, bh, ('#2B2D2C', '#D5CFB8', '#6E3E39')[int(rng.integers(3))]))
    if state in (0, 3):                                                      # made, or dragged half off
        def under(x, y, st=state):
            return _mound(x + 0.0, y, 1.9, 0.84, 0.12) if True else 0.0
        bx = -head * (0.9 - bw / 2) if state == 0 else -head * 0.28
        by = 0.0 if state == 0 else side * 0.1
        parts.append(model.drape((bw, bh), lambda x, y, bx=bx, by=by: _mound(x + bx, y + by, 1.9, 0.84, 0.12),
                                 cloth, 0.11, 3.0, 50, seed + 4, 0.07, (bx, by, zt), rng.normal(0, 3 if state == 0 else 9)))
        parts.append(_pillow((head * 0.72, rng.normal(0, 0.02), zt + 0.05), rng.normal(0, 6), fabric('#CFC9B2', seed + 6, stain=0.8, wear=0.1, name='pillow'),
                             seed + 6, (0.5, 0.34)))
        if state == 3:                                                       # the rest of it pooled on the floor beyond the rail
            parts.append(_lump((0.9, 0.5), 0.07, cloth, seed + 8, (rng.uniform(-0.5, 0.5), side * 0.72, 0.0), rng.uniform(-20, 20), 0.03))
    elif state == 1:                                                         # stripped to the ticking
        parts.append(_lump((0.5, 0.36), 0.06, cloth, seed + 4, (-head * 0.62, rng.uniform(-0.15, 0.15), zt + 0.1), rng.uniform(-15, 15), 0.02))
    else:                                                                    # slashed: stuffing pulled out
        sf = _stuff(seed)
        for i in range(int(rng.integers(5, 9))):
            q = model.pebble(rng.uniform(0.035, 0.07), sf, seed + i, 0.6)
            q.location = (rng.uniform(-0.55, 0.45), rng.uniform(-0.3, 0.25), zt + 0.1)
            q.scale = (1.0, 1.0, 0.8)
            parts.append(q)
        parts.append(_lump((0.8, 0.4), 0.05, cloth, seed + 4, (head * 0.5, rng.uniform(-0.2, 0.2), zt + 0.1), rng.uniform(-25, 25), 0.02))
    if rng.random() < 0.55:
        if rng.random() < 0.5:
            parts.append(_duffel((-head * 0.3 + rng.uniform(-0.2, 0.2), rng.uniform(-0.15, 0.15), zt + 0.1), rng.uniform(-30, 30), seed + 7))
        else:
            parts.append(_coat((rng.uniform(-0.4, 0.2), rng.uniform(-0.15, 0.1), zt + 0.11), rng.uniform(-40, 40), seed + 9))
    return model.group(parts, (*at, 0), rot)


PROPS['bunk'] = bunk


def bed_single(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=0.6, **_):
    """A single iron bed. variant 0 is the Purser's (black iron, brass knobs, a good blanket), 2 the Matron's (white iron, a
    crocheted cover), 1 and 3 the sick bay's (white iron, a stained sheet half dragged off)."""
    rng = _rng(seed, 2)
    style = {0: 'purser', 2: 'matron'}.get(variant, 'sick')
    if style == 'purser':
        frame = mats.painted_steel(color='soot', rust=0.3, fade=0.3, wear=0.5, grime=0.4, seed=seed, space='object', edge=0.012)
    else:
        frame = mats.enamel(color='chalk', wear=0.85 if style == 'sick' else 0.5, grime=0.7, seed=seed, space='object')
    knob = mats.brass(wear=0.5, grime=0.5, seed=seed)
    iron2 = _iron(seed + 1, 'soot', 0.4, 0.7)
    parts = []
    ht, hf = 0.78, 0.56
    for sx, hh in ((-1, ht), (1, hf)):                               # head at -x, foot at +x
        for sy in (-1, 1):
            parts.append(model.cylinder(0.02, hh, frame, (sx * 0.965, sy * 0.445, 0), segments=10, bevel=0.003))
            parts.append(model.lathe([(0, 0), (0.026, 0), (0.03, 0.02), (0.022, 0.04), (0, 0.045)], knob, (sx * 0.965, sy * 0.445, hh), segments=10))
        parts.append(model.tube([(sx * 0.965, -0.445, hh - 0.08), (sx * 0.965, -0.2, hh - 0.02), (sx * 0.965, 0.2, hh - 0.02),
                                 (sx * 0.965, 0.445, hh - 0.08)], 0.014, frame, per=6, sides=8))
        parts.append(model.box((0.03, 0.89, 0.025), frame, (sx * 0.965, 0, hh * 0.42), bevel=0.005))
    for sy in (-1, 1):
        parts.append(model.box((1.93, 0.03, 0.07), frame, (0, sy * 0.445, 0.24), bevel=0.006))
    for xx in np.linspace(-0.9, 0.9, 13):                                 # the wire spring base
        parts.append(model.box((0.01, 0.86, 0.01), iron2, (xx, 0, 0.27), bevel=0.002))
    tick = fabric('#A89F86', seed + 2, stripe='#56626B', freq=13, axis='y', stain=1.0, grime=0.8, name='ticking')
    zt = 0.31
    sag = 0.03 if style == 'sick' else 0.015
    parts.append(_mattress(1.88, 0.86, 0.11, tick, seed, (0, 0, zt), 0, tufts=True, sag=sag))
    if style == 'purser':
        cloth = fabric('#6E3E39' if rng.random() < 0.5 else '#46535F', seed + 3, name='blanket', grime=0.5, bands=(1.7, 0.92, '#2B2D2C'))
        parts.append(model.drape((1.7, 0.92), lambda x, y: _mound(x + 0.1, y, 1.88, 0.86, 0.11), cloth, 0.1, 3.0, 50, seed + 4, 0.06,
                                 (0.1, 0, zt + 0.0), rng.normal(0, 1.5)))
        parts.append(_pillow((-0.68, 0, zt + 0.07), rng.normal(0, 3), fabric('#D3CDB8', seed + 6, stain=0.4, wear=0.05, grime=0.3, name='pillow'),
                             seed + 6, (0.52, 0.36)))
    elif style == 'matron':
        parts.append(model.drape((1.62, 0.95), lambda x, y: _mound(x + 0.12, y, 1.88, 0.86, 0.11), crochet(seed), 0.09, 3.0, 50, seed + 4, 0.08,
                                 (0.12, 0, zt), rng.normal(0, 2)))
        parts.append(_pillow((-0.7, 0.0, zt + 0.07), rng.normal(0, 3), fabric('#D3CDB8', seed + 6, stain=0.6, wear=0.05, grime=0.5, name='pillow'),
                             seed + 6, (0.5, 0.35)))
    else:                                                                 # sick bay: sheet gone yellow, half dragged to the floor
        sheet = fabric('#C0B79B', seed + 3, stain=1.0, grime=0.9, name='sheet', wet=0.15)
        off = rng.choice([-1, 1])
        parts.append(model.drape((1.2, 0.95), lambda x, y: _mound(x - 0.25, y - off * 0.15, 1.88, 0.86, 0.11), sheet, 0.12, 2.8, 50, seed + 4, 0.1,
                                 (-0.25, off * 0.15, zt), rng.normal(0, 14)))
        parts.append(_lump((0.8, 0.45), 0.06, sheet, seed + 5, (0.3, off * 0.62, 0.0), rng.uniform(-20, 20), 0.035))
        parts.append(_pillow((-0.7, rng.normal(0, 0.05), zt + 0.06), rng.normal(0, 10), fabric('#B9B093', seed + 6, stain=1.0, wear=0.05, grime=0.8, name='pillow'),
                             seed + 6, (0.5, 0.34), 0.2))
        if rng.random() < 0.7:                                            # a rust-brown stain on the mattress where the sheet is gone
            parts.append(model.cylinder(0.14, 0.003, mats.custom('stain', lambda g: Surf(shade(PAL['oxide'], 0.45), 0.0, 0.5, 0.0), space='object'),
                                        (0.5, rng.uniform(-0.2, 0.2), zt + 0.105), 0, 0.001, 18))
    return model.group(parts, (*at, 0), rot)


PROPS['bed_single'] = bed_single


def _locker_door(hinge, face, open_deg, mat, hang=0.0, lift=0.0):
    """One steel door hinged at the front corner. face is -1 when the hinge is on the +x side. Open angles run from 0
    (shut) to 110 (flung back). hang tilts a door that has lost its top hinge."""
    d = model.box((0.44, 0.018, 1.58), mat, (face * -0.22, 0, 0), 0, 0.004)
    vent = [model.box((0.2, 0.02, 0.012), mats.custom('slot', lambda g: Surf(shade(PAL['soot'], 0.5), -0.002, 0.2), space='object'),
                      (face * -0.22, 0, 1.24 + 0.04 * k), 0, 0.002) for k in range(5)]
    g = model.group([d] + vent, (hinge[0], hinge[1], 0.06 + lift), 0)
    g.rotation_euler = (math.radians(hang), 0, math.radians(face * open_deg))
    return g


def locker(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=1.7, **_):
    """A pair of steel kit lockers jammed into a corner, back at -y, doors on +y. Some doors are shut, some ajar, one hangs."""
    rng = _rng(seed, 4)
    color = ('bottle', 'steel', 'bottle', 'oxide')[int(rng.integers(4))]
    steel = mats.painted_steel(color=color, rust=0.3, fade=0.4, wear=0.55, grime=0.6, seed=seed, space='object', edge=0.012)
    soot = mats.painted_steel(color='soot', rust=0.4, fade=0.5, wear=0.6, grime=0.6, seed=seed + 1, space='object', edge=0.012)
    parts = [model.box((0.94, 0.5, height - 0.06), steel, (0, -0.25, 0.06), 0, 0.01),
             model.box((0.96, 0.52, 0.03), soot, (0, -0.25, height - 0.03), 0, 0.01)]
    for sx in (-1, 1):                                                       # leg stubs and the door frame lip
        parts.append(model.box((0.05, 0.03, height - 0.06), soot, (sx * 0.455, -0.005, 0.06), 0, 0.004))
    parts.append(model.box((0.03, 0.03, height - 0.06), soot, (0, -0.005, 0.06), 0, 0.004))
    for side in (-1, 1):
        r = rng.random()
        a = 0.0 if r < 0.4 else (rng.uniform(14, 40) if r < 0.6 else (rng.uniform(80, 112) if r < 0.9 else 55))
        if a > 0:
            parts.append(_locker_door((side * 0.455 if side == -1 else 0.455, 0.0) if side == 1 else (-0.455, 0.0), 1 if side == -1 else -1, a, steel,
                                      hang=(4 if a == 55 else 0)))
        else:
            parts.append(model.box((0.44, 0.018, 1.58), steel, (side * 0.235, 0.012, 0.06), 0, 0.004))
    # what is on top: a folded rag, a tin, a cap, a bottle, dust
    top = height
    if rng.random() < 0.7:
        tin = mats.painted_steel(color='oxide', rust=0.5, fade=0.6, wear=0.7, grime=0.6, seed=seed + 5, space='object')
        parts.append(model.box((0.2, 0.14, 0.08), tin, (rng.uniform(-0.3, 0.3), -0.3, top), rng.uniform(-30, 30), 0.01))
    if rng.random() < 0.5:
        parts.append(_lump((0.34, 0.26), 0.04, fabric(CLOTH[int(rng.integers(len(CLOTH)))], seed + 7, name='rag'), seed + 7,
                           (rng.uniform(-0.2, 0.3), -0.22, top), rng.uniform(0, 360), 0.015))
    if rng.random() < 0.4:
        parts.append(_bottle(0.035, 0.2, (rng.uniform(-0.4, 0.4), -0.4, top), _glass(seed, '#6B5A33'), soot, seed=seed))
    return model.group(parts, (*at, 0), rot)


PROPS['locker'] = locker


def _lamp(at, seed):
    """Paraffin lamp: brass font, glass chimney."""
    brass = mats.brass(wear=0.6, grime=0.6, seed=seed)
    glass = mats.glass(dirt=0.7)
    font = model.lathe([(0, 0), (0.05, 0), (0.07, 0.03), (0.075, 0.07), (0.06, 0.1), (0.025, 0.12), (0.02, 0.16), (0, 0.16)], brass, segments=18)
    chimney = model.lathe([(0.016, 0.16), (0.034, 0.2), (0.04, 0.26), (0.025, 0.31), (0.022, 0.36), (0.02, 0.36), (0.02, 0.31), (0.036, 0.26), (0.03, 0.2), (0.014, 0.16)],
                          glass, segments=16)
    return model.group([font, chimney], at, 0)


def _cup(at, rot, seed, r=0.045, h=0.07):
    cer = _ceramic(seed, 'chalk', 0.3)
    cup = model.lathe([(0, 0), (r * 0.55, 0), (r, 0.012), (r * 1.05, h), (r * 0.95, h), (r * 0.85, h - 0.005), (r * 0.8, 0.02), (0, 0.016)], cer, segments=18)
    saucer = model.lathe([(0, 0), (r * 1.3, 0), (r * 1.9, 0.014), (r * 1.85, 0.018), (r * 1.2, 0.006), (0, 0.006)], cer, segments=22)
    handle = model.tube([(r * 1.0, 0, h * 0.8), (r * 1.55, 0, h * 0.85), (r * 1.55, 0, h * 0.3), (r * 1.05, 0, h * 0.2)], 0.007, cer, per=5, sides=6)
    return model.group([saucer, cup, handle], at, rot)


def desk(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=0.8, **_):
    """A clerk's desk, back at -y. variant 0 the Purser's: ledgers, a cash box with its lid up, a lamp. variant 1 the Matron's:
    pill bottles, record cards, a cup of tea gone cold."""
    rng = _rng(seed, 5)
    wood = mats.worn_wood(wear=0.6, grime=0.55, seed=seed, space='object', edge=0.02)
    dark = mats.planks(board=0.2, axis='x', color='plank', wear=0.5, grime=0.6, seed=seed + 1, space='object')
    leather = mats.custom('baize', lambda g: Surf(g.mix(shade(PAL['bottle'], 1.0), shade(PAL['silt'], 0.8), g.noise(g.p, 5, 4)),
                                                  g.noise(g.p, 120, 2) * 0.002, 0.08), wear=0.3, grime=0.8, seed=seed, space='object')
    zt = 0.76
    parts = [model.box((1.96, 0.9, 0.05), wood, (0, -0.0, zt - 0.05), 0, 0.01)]
    parts.append(model.box((1.7, 0.66, 0.006), leather, (0, 0.02, zt - 0.003), 0, 0.002))
    for sx in (-1, 1):                                                       # pedestals peep out at the sides
        parts.append(model.box((0.5, 0.82, 0.6), dark, (sx * 0.72, 0, 0.1), 0, 0.01))
    paperm = paper(seed)
    if variant == 0:
        for i in range(3):                                                    # ledgers
            parts.append(_book((0.28 - i * 0.01, 0.2, 0.05 + 0.01 * (i % 2)), (-0.75 + rng.normal(0, 0.01), -0.12 + rng.normal(0, 0.01), zt + 0.05 * i + 0.006),
                               rng.normal(0, 4), seed + i))
        parts.append(_book((0.3, 0.22, 0.04), (-0.35, 0.1, zt + 0.006), 17, seed + 9))                   # an open one
        steel = mats.painted_steel(color='steel', rust=0.5, fade=0.6, wear=0.7, grime=0.6, seed=seed + 4, space='object')
        box = model.box((0.26, 0.17, 0.09), steel, (0.1, -0.02, zt + 0.006), 8, 0.008)
        lid = model.box((0.26, 0.17, 0.012), steel, (0, 0, 0), 0, 0.004)
        lidg = model.group([lid], (0.1 - 0.13, -0.02 + 0.095, zt + 0.095), 0)
        lidg.rotation_euler = (math.radians(100), 0, math.radians(8))
        parts += [box, lidg]
        parts.append(_lamp((0.78, -0.2, zt), seed))
        parts.append(model.cylinder(0.03, 0.04, _ceramic(seed + 2, 'oxide', 0.6), (0.55, 0.2, zt), segments=12))                    # inkwell
        for i in range(5):
            parts.append(_sheet((0.0 + rng.uniform(-0.5, 0.7), 0.15 + rng.uniform(-0.2, 0.2), zt + 0.002 + 0.002 * i), rng.uniform(0, 360), (0.21, 0.29),
                                paperm, seed + 20 + i, 0.01))
        for k in range(4):                                                    # coins spilled from the box
            parts.append(model.cylinder(0.013, 0.003, mats.brass(wear=0.7, grime=0.8, seed=seed + k), (0.26 + rng.normal(0, 0.06), -0.12 + rng.normal(0, 0.05), zt),
                                        0, 0.001, 12))
    else:
        glass = _glass(seed, '#6B4A25')
        cap = mats.enamel(color='chalk', wear=0.6, grime=0.7, seed=seed + 3, space='object')
        for i in range(6):
            x, y = -0.85 + 0.1 * i + rng.normal(0, 0.02), -0.2 + rng.normal(0, 0.05)
            b = _bottle(0.03, 0.11, (x, y, zt), glass, cap, _label(seed + i), seed + i)
            if i in (2, 5):                                                  # knocked over
                b.rotation_euler = (math.radians(90), 0, math.radians(rng.uniform(0, 360)))
                b.location = (x, y, zt + 0.032)
            parts.append(b)
        for i in range(14):                                                   # record cards, spread out and slipping
            parts.append(_sheet((-0.1 + rng.uniform(-0.5, 0.8), 0.05 + rng.uniform(-0.25, 0.25), zt + 0.002 + 0.0015 * i), rng.uniform(-30, 30) + (i % 3) * 7,
                                (0.15, 0.1), paper(seed + i % 3, 0.7, True), seed + 40 + i, 0.004))
        parts.append(_cup((0.7, 0.15, zt), 20, seed))
        parts.append(model.cylinder(0.02, 0.07, mats.worn_wood(wear=0.5, seed=seed), (0.35, -0.2, zt), segments=10))        # a rubber stamp
        for i in range(5):                                                    # tablets across the baize
            parts.append(model.cylinder(0.008, 0.004, _ceramic(seed + i, 'chalk', 0.1), (-0.3 + rng.normal(0, 0.08), 0.18 + rng.normal(0, 0.05), zt), 0, 0.001, 8))
    return model.group(parts, (*at, 0), rot)


PROPS['desk'] = desk


def med_cupboard(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=1.7, **_):
    """The sick bay's white cabinet, back at -y, ransacked: one glass door hanging, one off and on the floor, a red cross on
    top gone to pink, bottles and bandage rolls strewn in front."""
    rng = _rng(seed, 6)
    white = mats.enamel(color='chalk', wear=0.75, grime=0.7, seed=seed, space='object')
    cross_m = mats.enamel(color='oxide', wear=0.9, grime=0.6, seed=seed + 2, space='object')
    glassm = mats.glass(dirt=0.6)
    parts = [model.box((0.82, 0.46, height - 0.08), white, (0, -0.25, 0.08), 0, 0.012),
             model.box((0.9, 0.52, 0.05), white, (0, -0.24, height - 0.05), 0, 0.01),
             model.box((0.86, 0.5, 0.04), white, (0, -0.24, height - 0.09), 0, 0.008)]
    parts.append(model.box((0.24, 0.07, 0.004), cross_m, (0, -0.24, height + 0.0), 0, 0.001))
    parts.append(model.box((0.07, 0.24, 0.004), cross_m, (0, -0.24, height + 0.0), 0, 0.001))
    # hanging door: hinged on the right, swung part way and sagging
    dr = model.box((0.4, 0.016, 1.4), white, (-0.2, 0, 0), 0, 0.004)
    gl = model.box((0.3, 0.008, 1.1), glassm, (-0.2, 0.0, 0.14), 0, 0.002)
    hg = model.group([dr, gl], (0.41, 0.0, 0.2), 0)
    hg.rotation_euler = (math.radians(rng.uniform(-6, 6)), math.radians(rng.uniform(4, 9)), math.radians(-rng.uniform(40, 70)))
    parts.append(hg)
    # the other door is off its hinges and lies across the floor in front, its glass still in it and cracked
    ld = model.box((1.4, 0.4, 0.016), white, (0, 0, 0), 0, 0.004)
    lg = model.box((1.1, 0.3, 0.006), glassm, (0, 0, 0.014), 0, 0.002)
    parts.append(model.group([ld, lg], (-0.3, 0.36, 0.0), rng.uniform(-9, 9)))
    for i in range(7):
        pts = [(rng.uniform(-0.15, 0.15) * k, rng.uniform(-0.12, 0.12) * k) for k in (1.0,)]
        sh = model.slab(model.roughen([(0, 0), (0.07, 0.01), (0.045, 0.06)], 0.01, 0.03, seed + i), glassm, 0.0, 0.004, 0.001,
                        (rng.uniform(-0.7, 0.2), rng.uniform(0.2, 0.55), 0.0), rng.uniform(0, 360))
        parts.append(sh)
    parts.append(_lump((0.2, 0.2), 0.03, fabric('#CFC9B2', seed + 3, stain=0.9, name='bandage'), seed + 3, (rng.uniform(0.1, 0.35), 0.25, 0.0), rng.uniform(0, 360), 0.01))
    gb = _glass(seed, '#6B4A25')
    for i in range(int(rng.integers(5, 8))):
        x, y = rng.uniform(-0.45, 0.4), rng.uniform(0.08, 0.45)
        b = _bottle(0.028, 0.1, (x, y, 0.028), gb, mats.enamel(color='chalk', wear=0.5, seed=seed + i, space='object'), _label(seed + i), seed + i)
        b.rotation_euler = (math.radians(90), 0, math.radians(rng.uniform(0, 360)))
        parts.append(b)
    parts.append(_bottle(0.03, 0.14, (rng.uniform(-0.3, 0.3), -0.2, height), gb, white, _label(seed + 1), seed + 1))
    tin = mats.painted_steel(color='steel', rust=0.5, fade=0.8, wear=0.7, grime=0.6, seed=seed + 7, space='object')
    parts.append(model.box((0.2, 0.14, 0.06), tin, (0.25, 0.3, 0.0), rng.uniform(-30, 30), 0.006))
    return model.group(parts, (*at, 0), rot)


PROPS['med_cupboard'] = med_cupboard


# -- washroom and laundry --------------------------------------------------------------------------------------------


def _rim_dist(x, y, L, W, corner):
    """Distance inside a rounded rectangle, measured in from its outline (negative outside)."""
    qx, qy = np.abs(x) - (L / 2 - corner), np.abs(y) - (W / 2 - corner)
    return -(np.hypot(np.maximum(qx, 0), np.maximum(qy, 0)) + np.minimum(np.maximum(qx, qy), 0) - corner)


def _basin(L, W, rim, depth, wall, mat, corner, at=(0, 0, 0), rot=0, res=64):
    """A trough or tub as a height field: rolled rim, sloping inner wall, flat floor."""
    def z(x, y):
        d = _rim_dist(x, y, L, W, corner)
        roll = rim - 0.035 * (1 - np.sin(np.clip(d / wall, 0, 1) * math.pi))
        inner = fields.smooth((d - wall) / 0.09, 0.0, 1.0)
        return roll - (depth - 0.035) * inner
    return model.grid((L, W), z, mat, res, at, rot, smooth=70, inside=lambda x, y: _rim_dist(x, y, L, W, corner) > 0.002)


def _water(L, W, level, wall, mat, corner, at=(0, 0, 0), rot=0, seed=0):
    def z(x, y):
        return level + (fields.noise(x, y, 6, 2, seed) - 0.5) * 0.004
    return model.grid((L, W), z, mat, 32, (at[0], at[1], at[2]), rot, smooth=80,
                      inside=lambda x, y: _rim_dist(x, y, L, W, corner) > wall + 0.04)


def _stained(base_surf, seed, strength=0.6, name='stained'):
    """Enamel or iron with brown tide marks and rust streaks, for basins."""
    from dataclasses import replace

    def build(g):
        s = base_surf(g)
        n = g.noise(g.p * (1.0, 1.0, 1.0), 2.4, 5)
        streak = g.step(g.noise(g.p * (3.0, 14.0, 1.0), 1.0, 3), 0.45, 0.8)
        m = (g.step(n, 0.42, 0.9) * strength).max(streak * strength * 0.7)
        tide = g.mix(shade(PAL['oxide'], 0.5), shade(PAL['silt'], 0.62), g.noise(g.p, 5, 3))
        return replace(s, color=g.mix(s.color, tide, m * 0.7), gloss=g.mix(s.gloss, 0.3, m))
    return build


def _water_mat(seed, scum=0.7, tint='#2F4441'):
    def build(g):
        n = g.noise(g.p, 3.5, 5)
        flake = g.step(g.cells(g.warp(g.p, 6, 0.05), 11), 0.35, 0.18) * g.step(g.noise(g.p, 2.5, 4), 0.4, 0.8)
        c = g.mix(shade(hexc(tint), 0.5), shade(PAL['sedge'], 0.4), n * 0.5)
        c = g.mix(c, shade(PAL['oilskin'], 0.55), flake * scum)
        return Surf(c, flake * 0.002, g.mix(0.96, 0.3, flake * scum))
    return mats.custom('slopwater', build, grime=0.3, seed=seed, space='object')


def _tap(at, rot, seed, reach=0.16):
    brass = mats.brass(wear=0.6, grime=0.6, seed=seed)
    spout = model.tube([(0, 0, 0), (0, 0, 0.06), (reach * 0.5, 0, 0.09), (reach, 0, 0.07), (reach, 0, 0.0)], 0.014, brass, per=5, sides=8)
    stem = model.cylinder(0.014, 0.1, brass, (0, 0, 0.0), segments=8)
    bar1 = model.box((0.075, 0.016, 0.014), brass, (0, 0, 0.1), 0, 0.003)
    bar2 = model.box((0.016, 0.075, 0.014), brass, (0, 0, 0.1), 0, 0.003)
    return model.group([spout, stem, bar1, bar2], at, rot)


def wash_trough(at=(0, 0), rot=0, seed=0, variant=0, w=3.0, h=1.0, height=0.9, **_):
    """The washroom's long enamel trough with a row of taps along its +y edge. variant 0 still holds a skin of grey water,
    the others have run dry, streaked and stained."""
    rng = _rng(seed, 8)
    dry = variant != 0
    L, W, rim = 2.9, 0.66, 0.86
    en = mats.custom('trough', _stained(lambda g: mats.enamel.surf(g, color='chalk'), seed, 0.9 if dry else 0.45), wear=0.85, grime=0.7, seed=seed,
                     space='object', edge=0.03)
    parts = [_basin(L, W, rim, 0.24, 0.07, en, 0.12, (0, -0.02, 0))]
    for sx in (-1, 1):                                                         # cast-iron trestles
        parts.append(model.box((0.1, 0.1, rim - 0.1), _iron(seed, 'soot', 0.5, 0.6), (sx * 1.3, -0.02, 0), 0, 0.01))
    if not dry:
        parts.append(_water(L, W, rim - 0.17, 0.07, _water_mat(seed), 0.12, (0, -0.02, 0), 0, seed))
    else:
        for i in range(int(rng.integers(3, 6))):                               # grit and a dead moth on the floor
            parts.append(model.pebble(rng.uniform(0.012, 0.025), mats.concrete(grime=0.8, seed=seed + i, space='object'), seed + i, 0.5))
            parts[-1].location = (rng.uniform(-1.2, 1.2), rng.uniform(-0.15, 0.1), rim - 0.24 + 0.01)
    galv = mats.galvanised(rust=0.4, wear=0.5, grime=0.6, seed=seed, space='object')
    parts.append(model.cylinder(0.03, 2.9, galv, (-1.45, 0.4, 0.97), 0, 0.004, 12))
    parts[-1].rotation_euler = (0, math.radians(90), 0)
    for sx in (-1, 1):
        parts.append(model.cylinder(0.035, 0.97, galv, (sx * 1.43, 0.4, 0), 0, 0.004, 12))
    for k, x in enumerate((-0.95, 0.0, 0.95)):
        parts.append(_tap((x, 0.4, 0.96), -90, seed + k, 0.2))
    parts.append(model.box((0.12, 0.07, 0.03), mats.enamel(color='chalk', wear=0.6, grime=0.9, seed=seed + 4, space='object'), (rng.uniform(-1.1, 1.1), 0.25, rim - 0.003), rng.uniform(-30, 30), 0.012))
    return model.group(parts, (*at, 0), rot)


PROPS['wash_trough'] = wash_trough


def bath_tub(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=0.6, **_):
    """Enamel bath on iron feet, the water in it gone green and skinned over; taps at the +x end against the wall."""
    rng = _rng(seed, 9)
    L, W, rim = 1.86, 0.82, 0.58
    en = mats.custom('bath', _stained(lambda g: mats.enamel.surf(g, color='chalk'), seed, 0.8), wear=0.8, grime=0.75, seed=seed, space='object', edge=0.03)
    parts = [_basin(L, W, rim, 0.42, 0.075, en, 0.32, (-0.04, 0, 0))]
    parts.append(_water(L, W, rim - 0.12, 0.075, _water_mat(seed, 0.9, '#34502F'), 0.32, (-0.04, 0, 0), 0, seed))
    brass = mats.brass(wear=0.6, grime=0.6, seed=seed)
    galv = mats.galvanised(rust=0.5, wear=0.5, grime=0.6, seed=seed, space='object')
    parts.append(model.box((0.12, 0.34, 0.06), galv, (0.9, 0, rim - 0.03), 0, 0.01))
    parts.append(_tap((0.9, 0.12, rim + 0.03), 180, seed, 0.2))
    parts.append(_tap((0.9, -0.12, rim + 0.03), 180, seed + 1, 0.2))
    for k in range(5):                                                         # things floating in it
        parts.append(model.cylinder(rng.uniform(0.02, 0.05), 0.002, mats.custom('leaf', lambda g: Surf(g.mix(shade(PAL['sedge_dry'], 0.6), shade(PAL['oxide'], 0.5), g.noise(g.p, 20, 2)),
                                                                                                    0.0, 0.5), space='object'),
                                    (rng.uniform(-0.6, 0.5), rng.uniform(-0.25, 0.25), rim - 0.118), rng.uniform(0, 360), 0.0005, 8))
    cloth = fabric('#B7AE92', seed + 3, stain=0.9, grime=0.8, name='towel')
    parts.append(_lump((0.34, 0.24), 0.02, cloth, seed + 3, (-0.62, 0.0, rim - 0.116), 20, 0.01))
    return model.group(parts, (*at, 0), rot)


PROPS['bath_tub'] = bath_tub


def _copper(seed):
    def build(g):
        n = g.noise(g.p, 4, 5)
        green = g.step(g.noise(g.p, 3, 5) + g.noise(g.p, 14, 3) * 0.3, 0.45, 0.8)
        c = g.mix(shade(hexc('#8A5A3A'), 0.8), shade(hexc('#9B6A44'), 1.1), n)
        c = g.mix(c, shade(hexc('#4F7A66'), 0.9), green * 0.8)
        return Surf(c, green * 0.004 + n * 0.002, g.mix(0.55, 0.2, green), g.mix(0.8, 0.0, green), under=shade(hexc('#B07848'), 1.0), under_gloss=0.7)
    return mats.custom('copper', build, wear=0.5, grime=0.6, seed=seed, space='object', edge=0.02)


def wash_copper(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=1.1, **_):
    """A laundry copper: brickwork firebox, a verdigrised pot with a brass rim, half its wooden lid slid off, the copper stick across."""
    rng = _rng(seed, 10)
    brick = mats.brick(coursed=True, wear=0.6, grime=0.8, seed=seed, space='object')
    cu = _copper(seed)
    brassm = mats.brass(wear=0.6, grime=0.6, seed=seed)
    parts = [model.box((0.94, 0.94, 0.78), brick, (0, 0, 0), 0, 0.012)]
    pot = model.lathe([(0, 0.72), (0.34, 0.72), (0.4, 0.82), (0.42, 1.04), (0.45, 1.09), (0.455, 1.12), (0.42, 1.12), (0.4, 1.06), (0.37, 1.02), (0.0, 1.02)],
                      cu, segments=40, smooth=40)
    parts.append(pot)
    parts.append(model.cylinder(0.375, 0.003, _water_mat(seed, 0.5, '#2A3B36'), (0, 0, 0.83), 0, 0.0005, 36))
    parts.append(model.lathe([(0.4, 1.1), (0.46, 1.1), (0.462, 1.13), (0.42, 1.135), (0.4, 1.13)], brassm, segments=40))
    lidm = mats.planks(board=0.11, axis='y', color='plank', wear=0.7, grime=0.8, wet=0.3, seed=seed, space='object')
    ang = rng.uniform(0, 360)
    half = [(0.4 * math.cos(a), 0.4 * math.sin(a)) for a in np.linspace(-math.pi / 2, math.pi / 2, 14)]
    lid = model.slab(half, lidm, 0.0, 0.03, 0.006)
    handle = model.box((0.13, 0.03, 0.03), mats.worn_wood(wear=0.6, seed=seed), (0.15, 0, 0.03), 0, 0.006)
    lg = model.group([lid, handle], (0.1 * math.cos(math.radians(ang)) + 0.0, 0.1 * math.sin(math.radians(ang)), 1.13), ang + 180)
    parts.append(lg)
    stick = model.cylinder(0.018, 1.05, mats.worn_wood(wear=0.6, grime=0.7, seed=seed + 2), (-0.5, 0.0, 1.17), 0, 0.004, 10)
    stick.rotation_euler = (0, math.radians(90), math.radians(rng.uniform(25, 60)))
    stick.location = (-0.46 * math.cos(math.radians(40)), -0.46 * math.sin(math.radians(40)), 1.17)
    parts.append(stick)
    return model.group([p for p in parts if p is not None], (*at, 0), rot)


PROPS['wash_copper'] = wash_copper


def mangle(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=1.2, **_):
    """Cast-iron mangle: two side frames, a wooden roller between, a pressure screw with its hand wheel, and a sheet still
    being fed through."""
    rng = _rng(seed, 12)
    iron = _iron(seed, 'soot', 0.5, 0.7)
    iron2 = mats.rusted_steel(clean=0.3, wear=0.5, grime=0.7, seed=seed, space='object')
    wood = mats.worn_wood(wear=0.6, grime=0.8, seed=seed, space='object', edge=0.02)
    parts = []
    for sx in (-1, 1):
        parts.append(model.box((0.07, 0.6, 1.0), iron, (sx * 0.4, 0, 0.0), 0, 0.012))
        parts.append(model.box((0.07, 0.7, 0.06), iron, (sx * 0.4, 0, 0.0), 0, 0.01))
        parts.append(model.box((0.09, 0.2, 0.06), iron2, (sx * 0.4, 0, 1.0), 0, 0.01))
    for yy in (-0.22, 0.22):
        parts.append(model.box((0.8, 0.07, 0.07), iron, (0, yy, 0.98), 0, 0.01))
    parts.append(model.box((0.8, 0.07, 0.06), iron, (0, 0, 0.18), 0, 0.01))
    parts.append(model.cylinder(0.08, 0.76, wood, (-0.38, 0, 0.58), 0, 0.01, 18))
    parts[-1].rotation_euler = (0, math.radians(90), 0)
    parts.append(model.cylinder(0.08, 0.76, wood, (-0.38, 0, 0.78), 0, 0.01, 18))
    parts[-1].rotation_euler = (0, math.radians(90), 0)
    parts.append(model.cylinder(0.028, 0.3, iron2, (0, 0, 1.0), 0, 0.004, 10))
    ring = model.tube([(0.14 * math.cos(a), 0.14 * math.sin(a), 1.3) for a in np.linspace(0, 2 * math.pi, 16)], 0.014, iron, per=0, sides=8)
    parts.append(ring)
    parts.append(model.box((0.3, 0.024, 0.024), iron, (0, 0, 1.3), 0, 0.004))
    parts.append(model.box((0.024, 0.3, 0.024), iron, (0, 0, 1.3), 0, 0.004))
    parts.append(model.cylinder(0.05, 0.05, iron2, (0, 0, 1.28), 0, 0.01, 12))
    sheet_m = fabric('#CFC9B2', seed + 3, stain=0.8, grime=0.7, name='sheet')

    def zs(x, y):
        feed = 0.84 + 0.0 * x
        base = np.where(y > 0.05, feed, 0.9)
        out = np.where(y < -0.05, 0.9 - 0.8 * fields.smooth(-y - 0.05, 0.0, 0.5), base)
        return out + model.crumple(x, y, 5, 0.03, seed) + 0.02 * fields.smooth(y, -0.1, 0.3)
    parts.append(model.grid((0.52, 1.0), zs, sheet_m, 44, (rng.uniform(-0.15, 0.15), 0.0, 0.0), rng.normal(0, 4), smooth=70,
                            inside=lambda x, y: np.abs(x) < 0.26 - 0.03 * (fields.noise(x, y, 6, 2, seed) - 0.5) * 3))
    parts.append(model.box((0.7, 0.2, 0.03), wood, (0, 0.38, 0.74), 0, 0.006))                 # feed board
    return model.group(parts, (*at, 0), rot)


PROPS['mangle'] = mangle


def _hung(center, heading, length, spread, drop, z, mat, seed, folds=0.025, res=36):
    """Cloth slung over a rail running along `heading` (degrees) at height z: it hangs each side, `spread` wide in plan, dropping
    `drop` metres, and is creased."""
    def f(u, v):
        t = np.clip(np.abs(v) / (spread / 2), 0, 1)
        hang = -drop * t ** 1.5
        return hang + model.crumple(u, v, 5, folds, seed) * (0.3 + 0.7 * t) + 0.01 * np.cos(u * 9 + seed)

    def inside(u, v):
        return (np.abs(u) < length / 2 - 0.02 * (fields.noise(u, v, 5, 2, seed + 4) * 2)) & \
               (np.abs(v) < spread / 2 - 0.03 * fields.noise(u, v, 4, 2, seed + 3))
    return model.grid((length, spread), f, mat, res, (center[0], center[1], z), heading, smooth=75, inside=inside)


def clothes_horse(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=1.4, **_):
    """A three-leaf folding airer opened out into a zigzag, with a few stiff clothes still on it."""
    rng = _rng(seed, 14)
    wood = mats.worn_wood(wear=0.6, grime=0.6, seed=seed, space='object', edge=0.012)
    pts = [(-0.95, -0.2), (-0.32, 0.2), (0.32, -0.2), (0.95, 0.2)]
    parts = []
    rails = []
    for i in range(3):
        (x0, y0), (x1, y1) = pts[i], pts[i + 1]
        ang = math.degrees(math.atan2(y1 - y0, x1 - x0))
        ln = math.hypot(x1 - x0, y1 - y0)
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        for sgn in (-1, 1):
            dx, dy = math.cos(math.radians(ang)), math.sin(math.radians(ang))
            parts.append(model.box((0.035, 0.035, 1.4), wood, (cx + sgn * dx * (ln / 2 - 0.02), cy + sgn * dy * (ln / 2 - 0.02), 0), ang, 0.005))
        for zz in np.linspace(0.18, 1.36, 6):
            parts.append(model.cylinder(0.011, ln - 0.03, wood, (cx - math.cos(math.radians(ang)) * (ln / 2 - 0.015), cy - math.sin(math.radians(ang)) * (ln / 2 - 0.015), zz),
                                        0, 0.002, 8))
            parts[-1].rotation_euler = (0, math.radians(90), math.radians(ang))
        rails.append((cx, cy, ang, ln))
    items = ['sheet', 'johns', 'shirt', 'none']
    rng.shuffle(items)
    for (cx, cy, ang, ln), kind in zip(rails, items):
        col = CLOTH[int(rng.integers(len(CLOTH)))]
        if kind == 'sheet':
            m = fabric('#BDB59B', seed + 3, stain=1.0, grime=0.8, name='sheet')
            parts.append(_hung((cx, cy), ang, 0.56, 0.62, 0.7, 1.34, m, seed + 4, 0.04))
        elif kind == 'johns':
            m = fabric('#9A9A8E', seed + 5, stain=0.7, grime=0.7, name='johns')
            for off in (-0.14, 0.14):
                px, py = cx + math.cos(math.radians(ang)) * off, cy + math.sin(math.radians(ang)) * off
                parts.append(_hung((px, py), ang, 0.2, 0.32, 0.75, 1.34 - 0.0, m, seed + 6 + int(off * 10), 0.02))
        elif kind == 'shirt':
            m = fabric(col, seed + 7, stripe='#B7AE92' if rng.random() < 0.5 else None, freq=14, axis='x', stain=0.7, grime=0.6, name='shirt')
            parts.append(_hung((cx, cy), ang, 0.4, 0.5, 0.65, 1.12, m, seed + 8, 0.03))
    return model.group(parts, (*at, 0), rot)


PROPS['clothes_horse'] = clothes_horse


def linen_shelf(at=(0, 0), rot=0, seed=0, variant=0, w=4.0, h=1.0, height=2.0, **_):
    """The linen store's slatted shelves, back at -y, 4 m long: folded sheets and blankets in stacks, half of them pulled down."""
    rng = _rng(seed, 15)
    post = mats.worn_wood(wear=0.5, grime=0.6, seed=seed + 1, space='object', edge=0.012)
    L, D = 3.9, 0.52
    parts = []
    for i in range(9):
        parts.append(model.box((0.06, D, height), post, (-L / 2 + i * L / 8, -0.24, 0), 0, 0.006))
    zs = (0.25, 0.7, 1.15, 1.6, 1.95)
    for z in zs:
        parts.append(_deck(0, -0.24, z - 0.03, L, D - 0.02, 0.03, seed + int(z * 10), 4, 0.1, 0.6, 0.6))
    whites = ['#B9B198', '#A9A48F', '#C3BC9F', '#8E9188', '#7B8A8A', '#8D8470']
    for z in zs:
        x = -L / 2 + 0.12
        while x < L / 2 - 0.2:
            r = rng.random()
            if r < 0.22:
                x += rng.uniform(0.25, 0.7)
                continue
            wd = rng.uniform(0.34, 0.55)
            ht = rng.uniform(0.07, 0.26)
            col = whites[int(rng.integers(len(whites)))]
            st = rng.uniform(-0.04, 0.0)
            nl = max(2, int(ht / 0.04))
            if r < 0.4 and z == zs[-1]:                                       # one on the top shelf has slid and spilled over the front
                parts.append(_folded((wd, 0.4), nl, col, seed + int(x * 7), (x + wd / 2, -0.17, z), rng.uniform(-14, 14),
                                     '#5A6772' if rng.random() < 0.2 else None))
            else:
                parts.append(_folded((wd, 0.4), nl, col, seed + int(x * 7), (x + wd / 2, -0.25 + st, z), rng.uniform(-3, 3),
                                     '#5A6772' if rng.random() < 0.2 else None))
            x += wd + rng.uniform(0.02, 0.18)
    for k in range(5):                                                           # pulled down and left on the floor in front
        m = fabric(whites[int(rng.integers(len(whites)))], seed + 90 + k, stain=0.9, grime=0.9, name='fallen')
        parts.append(_lump((rng.uniform(0.5, 0.9), rng.uniform(0.35, 0.55)), rng.uniform(0.04, 0.09), m, seed + 100 + k,
                           (-1.4 + k * 0.65 + rng.normal(0, 0.15), 0.3 + rng.normal(0, 0.06), 0.0), rng.uniform(0, 360), 0.025))
    return model.group(parts, (*at, 0), rot)


PROPS['linen_shelf'] = linen_shelf


# -- kitchen and mess ------------------------------------------------------------------------------------------------


def _plate(at, rot, seed, r=0.1, rim=None, up=True):
    cer = _ceramic(seed, 'chalk', 0.7)
    rimm = _ceramic(seed + 1, 'bottle', 0.8)
    body = model.lathe([(0, 0), (r * 0.7, 0), (r, 0.012), (r * 1.02, 0.018), (r * 0.98, 0.02), (r * 0.7, 0.008), (0, 0.008)], cer, segments=24, smooth=35)
    ring = model.lathe([(r * 0.88, 0.0155), (r * 0.99, 0.0185), (r * 0.99, 0.0195), (r * 0.88, 0.0170)], rimm, segments=24)
    g = model.group([body, ring], at, rot)
    if not up:
        g.rotation_euler = (math.pi, 0, math.radians(rot))
    return g


def _mug(at, seed, tipped=0.0, rot=0.0):
    tin = mats.enamel(color=('chalk', 'bottle', 'oxide')[seed % 3], wear=0.8, grime=0.8, seed=seed, space='object')
    m = model.lathe([(0, 0), (0.036, 0), (0.04, 0.004), (0.042, 0.09), (0.04, 0.09), (0.036, 0.008), (0, 0.006)], tin, segments=16, smooth=40)
    hd = model.tube([(0.042, 0, 0.075), (0.075, 0, 0.07), (0.075, 0, 0.025), (0.04, 0, 0.02)], 0.006, tin, per=5, sides=6)
    g = model.group([m, hd], at, rot)
    if tipped:
        g.rotation_euler = (math.radians(90), 0, math.radians(rot))
        g.location = (at[0], at[1], at[2] + 0.04)
    return g


def _card(at, rot, seed, up, red):
    face = mats.custom('card', lambda g: Surf(g.mix(shade(PAL['chalk'], 0.62), shade(PAL['oilskin'], 0.8), g.noise(g.p, 20, 3)), 0.0, 0.2) if up else
                       Surf(g.mix(shade(PAL['eel'], 0.9), shade(PAL['bottle'], 1.2), g.noise(g.p, 30, 3)), 0.0, 0.2), grime=0.5, seed=seed, space='object')
    parts = [model.box((0.063, 0.09, 0.0025), face)]
    if up:
        pip = mats.custom('pip', lambda g: Surf(shade(PAL['arterial'] if red else PAL['soot'], 0.9 if red else 1.4), 0.0, 0.2), space='object')
        parts.append(model.cylinder(0.012, 0.001, pip, (0.0, 0.0, 0.0025), 0, 0.0004, 6))
    return model.group(parts, at, rot)


def mess_table(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=0.8, **_):
    """A trestle mess table with a bench down each side, a game of cards left mid-hand, tin plates, a knocked-over mug."""
    rng = _rng(seed, 16)
    leg = mats.worn_wood(wear=0.6, grime=0.7, seed=seed + 2, space='object')
    parts = [_deck(0, 0, 0.74, 1.92, 0.56, 0.04, seed, 5, 0.2, 0.55, 0.5)]
    for sx in (-1, 1):
        parts.append(model.box((0.06, 0.56, 0.74), leg, (sx * 0.75, 0, 0), 0, 0.006))
    parts.append(model.box((1.7, 0.04, 0.05), leg, (0, 0, 0.3), 0, 0.006))
    for sy in (-1, 1):
        off = rng.uniform(-0.03, 0.03) if sy == 1 else rng.uniform(0.0, 0.1)
        rt = rng.uniform(-1.5, 1.5) if sy == 1 else rng.uniform(4, 9)
        parts.append(_deck(rng.uniform(-0.05, 0.05), sy * (0.385 + off), 0.43, 1.8, 0.21, 0.04, seed + 9 + sy, 1, 0.2, 0.6, 0.55, rt))
        for sx in (-0.7, 0.7):
            parts.append(model.box((0.05, 0.17, 0.43), leg, (sx, sy * 0.385, 0), 0, 0.005))
    zt = 0.78
    for i, x in enumerate((-0.65, -0.1, 0.55, 0.85)):
        y = rng.choice([-0.18, 0.18])
        parts.append(_plate((x + rng.normal(0, 0.03), y + rng.normal(0, 0.02), zt), rng.uniform(0, 360), seed + i, 0.1 + rng.uniform(0, 0.02),
                            up=bool(rng.random() < 0.85)))
    parts.append(_mug((-0.35, -0.12, zt), seed + 3))
    parts.append(_mug((0.2, 0.17, zt), seed + 4, 1.0, rng.uniform(0, 360)))
    for i in range(7):                                                      # the hand, face up where it was played, and the stock face down
        parts.append(_card((0.0 + i * 0.045, -0.05 + rng.normal(0, 0.004), zt + 0.001 * i), rng.normal(0, 3), seed + i, True, i % 2 == 0))
    for i in range(5):
        parts.append(_card((0.15 + rng.normal(0, 0.05), 0.12 + rng.normal(0, 0.03), zt + 0.0015 * i), rng.uniform(-40, 40), seed + 20 + i, False, False))
    for i in range(4):
        parts.append(_card((rng.uniform(-0.9, 0.9), rng.uniform(-0.25, 0.25), zt + 0.0005), rng.uniform(0, 360), seed + 30 + i, i % 2 == 0, i % 3 == 0))
    for k in range(6):
        parts.append(model.cylinder(0.012, 0.003, mats.brass(wear=0.7, grime=0.8, seed=seed + k), (0.5 + rng.normal(0, 0.1), -0.05 + rng.normal(0, 0.06), zt), 0, 0.001, 10))
    parts.append(model.cylinder(0.04, 0.003, mats.custom('ring', lambda g: Surf(shade(PAL['oxide'], 0.45), 0.0, 0.5), space='object'), (-0.9, 0.0, zt), 0, 0.001, 18))
    return model.group(parts, (*at, 0), rot)


PROPS['mess_table'] = mess_table


def _soot_iron(seed, rust=0.55):
    return mats.painted_steel(color='soot', rust=rust, fade=0.2, wear=0.7, grime=0.8, seed=seed, space='object', edge=0.012)


def stove(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=1.1, **_):
    """A cast-iron potbelly stove, cold, its ash pan pulled and left on the floor; the flue stub is at the back (-x)."""
    rng = _rng(seed, 18)
    iron = _soot_iron(seed)
    rusty = mats.rusted_steel(clean=0.2, wear=0.5, grime=0.7, seed=seed, space='object')
    body = model.lathe([(0, 0.2), (0.22, 0.2), (0.28, 0.3), (0.33, 0.5), (0.31, 0.7), (0.24, 0.82), (0.17, 0.88), (0.0, 0.9)], iron, segments=36, smooth=50)
    parts = [model.box((0.62, 0.62, 0.05), iron, (0, 0, 0.0), 0, 0.01), body]
    for a in (45, 135, 225, 315):
        parts.append(model.cylinder(0.035, 0.2, iron, (0.22 * math.cos(math.radians(a)), 0.22 * math.sin(math.radians(a)), 0.0), 0, 0.004, 8))
    parts.append(model.lathe([(0.0, 0.88), (0.15, 0.88), (0.16, 0.9), (0.14, 0.94), (0.06, 0.95), (0.0, 0.95)], rusty, segments=24))   # lid
    parts.append(model.cylinder(0.025, 0.04, rusty, (0, 0, 0.95), 0, 0.006, 10))
    flue = model.lathe([(0.075, 0.9), (0.083, 0.92), (0.083, 1.08), (0.092, 1.1), (0.092, 1.1), (0.07, 1.1), (0.07, 0.93)], rusty, segments=20)
    flue.location = (-0.14, 0, 0)
    parts.append(flue)
    bore = model.cylinder(0.068, 0.002, mats.custom('bore', lambda g: Surf(shade(PAL['soot'], 0.25), 0.0, 0.1), space='object'), (-0.14, 0, 1.0), 0, 0.0005, 14)
    parts.append(bore)
    parts.append(model.box((0.12, 0.28, 0.2), iron, (0.31, 0, 0.18), 0, 0.012))                       # ash door
    parts.append(model.box((0.03, 0.12, 0.03), rusty, (0.39, 0, 0.3), 0, 0.006))
    pan = model.box((0.24, 0.3, 0.025), rusty, (0.5 + 0.0 - 0.14, 0.04, 0.0), rng.uniform(-8, 8), 0.004)
    parts.append(pan)
    ash = mats.custom('ash', lambda g: Surf(g.mix(shade(PAL['soot'], 1.2), shade(PAL['pewter'], 0.55), g.noise(g.p, 25, 4)), g.noise(g.p, 40, 3) * 0.01, 0.1), space='object')
    parts.append(_lump((0.2, 0.24), 0.03, ash, seed, (0.36, 0.04, 0.02), 0, 0.01))
    for k in range(5):                                                                          # soot and cold ash round the foot
        parts.append(model.pebble(rng.uniform(0.012, 0.03), ash, seed + k, 0.5))
        parts[-1].location = (rng.uniform(0.2, 0.46), rng.uniform(-0.25, 0.25), 0.0)
    return model.group(parts, (*at, 0), rot)


PROPS['stove'] = stove


def _pan(at, rot, seed, kind='sauce', over=False):
    pm = mats.enamel(color=('chalk', 'bottle', 'soot')[seed % 3], wear=0.9, grime=0.9, seed=seed, space='object') if kind == 'sauce' else \
        mats.painted_steel(color='soot', rust=0.6, fade=0.2, wear=0.8, grime=0.9, seed=seed, space='object')
    if kind == 'sauce':
        body = model.lathe([(0, 0), (0.1, 0), (0.115, 0.01), (0.12, 0.12), (0.11, 0.12), (0.105, 0.015), (0, 0.012)], pm, segments=24, smooth=40)
        hd = model.box((0.17, 0.03, 0.012), pm, (0.2, 0, 0.1), 0, 0.004)
    elif kind == 'fry':
        body = model.lathe([(0, 0), (0.1, 0), (0.16, 0.035), (0.155, 0.037), (0.095, 0.012), (0, 0.01)], pm, segments=24, smooth=40)
        hd = model.box((0.26, 0.025, 0.012), pm, (0.28, 0, 0.026), 0, 0.004)
    else:
        body = model.lathe([(0, 0), (0.1, 0), (0.12, 0.05), (0.09, 0.14), (0.05, 0.16), (0.0, 0.165)], pm, segments=20, smooth=40)
        hd = model.tube([(0.02, -0.1, 0.12), (0.0, -0.17, 0.17), (0.0, 0.17, 0.17), (0.02, 0.1, 0.12)], 0.006, pm, per=6, sides=6)
        sp = model.tube([(0.1, 0, 0.1), (0.17, 0, 0.14), (0.2, 0, 0.18)], 0.016, pm, per=4, sides=8)
        hd = model.group([hd, sp], (0, 0, 0), 0)
    g = model.group([body, hd], at, rot)
    if over:
        g.rotation_euler = (math.pi, 0, math.radians(rot))
        g.location = (at[0], at[1], at[2] + 0.12)
    return g


def cooking_range(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=1.0, **_):
    """A black-leaded cooking range, back at -y: four hot plates, a brass rail, a flue collar, pans left where they were."""
    rng = _rng(seed, 19)
    iron = _soot_iron(seed, 0.4)
    rusty = mats.rusted_steel(clean=0.3, wear=0.5, grime=0.8, seed=seed, space='object')
    brass = mats.brass(wear=0.6, grime=0.6, seed=seed)
    parts = [model.box((1.8, 0.72, 0.86), iron, (0, -0.1, 0.0), 0, 0.012), model.box((1.84, 0.76, 0.04), iron, (0, -0.1, 0.86), 0, 0.01)]
    for i, x in enumerate((-0.55, 0.05)):
        for y in (-0.22, 0.04):
            parts.append(model.lathe([(0, 0), (0.13, 0), (0.135, 0.01), (0.12, 0.016), (0, 0.016)], rusty, (x, y - 0.0, 0.9), 0, segments=24))
            parts.append(model.cylinder(0.04, 0.014, iron, (x, y, 0.916), 0, 0.004, 12))
    parts.append(model.box((0.5, 0.5, 0.012), rusty, (0.65, -0.12, 0.9), 0, 0.004))                  # the oven shelf
    for i, x in enumerate((0.5, 0.65, 0.8)):
        parts.append(model.box((0.1, 0.008, 0.007), iron, (x, -0.12, 0.915), 0, 0.001))
    rail = model.tube([(-0.9, 0.31, 0.98), (0.9, 0.31, 0.98)], 0.012, brass, per=0, sides=8)
    parts.append(rail)
    for x in (-0.9, 0.0, 0.9):
        parts.append(model.cylinder(0.01, 0.1, brass, (x, 0.31, 0.88), 0, 0.002, 8))
    flue = model.lathe([(0.1, 0.9), (0.11, 0.92), (0.11, 1.3), (0.125, 1.32), (0.1, 1.32)], rusty, (0.65, -0.34, 0.0), segments=22)
    parts.append(flue)
    parts.append(model.cylinder(0.092, 0.002, mats.custom('bore', lambda g: Surf(shade(PAL['soot'], 0.25), 0.0, 0.1), space='object'), (0.65, -0.34, 1.22), 0, 0.0005, 16))
    parts.append(_pan((-0.55, -0.22, 0.906), 0, seed, 'sauce'))
    parts.append(_pan((0.05, 0.04, 0.906), rng.uniform(100, 200), seed + 1, 'fry'))
    parts.append(_pan((0.05, -0.22, 0.906), 20, seed + 2, 'kettle'))
    parts.append(_pan((-0.55, 0.04, 0.906), rng.uniform(0, 360), seed + 3, 'sauce', True))
    burnt = mats.custom('burnt', lambda g: Surf(g.mix(shade(PAL['soot'], 1.5), shade(PAL['oxide'], 0.4), g.noise(g.p, 18, 4)), g.noise(g.p, 30, 3) * 0.006, 0.2), space='object')
    parts.append(_lump((0.2, 0.18), 0.012, burnt, seed + 5, (-0.4, 0.2, 0.9), 0, 0.006))
    parts.append(_hung((0.05, 0.31), 0, 0.35, 0.22, 0.5, 0.98, fabric('#B9B096', seed + 6, stripe='#4A5566', freq=16, axis='x', stain=0.9, grime=0.9, name='teatowel'),
                       seed + 6, 0.02))
    return model.group([p for p in parts if p is not None], (*at, 0), rot)


PROPS['range'] = cooking_range


# -- yard ------------------------------------------------------------------------------------------------------------


def _plank(kind, cx, cy, z0, length, width, thick, mat, seed, face='y'):
    """A timber standing or lying in a wall. kind 'v' is upright, `length` tall; 'h' is horizontal, `width` tall. `face` is the
    axis the wall is thin in. (cx, cy, z0) is the middle of its plan footprint and its foot."""
    if kind == 'v':
        if face == 'x':
            return model.board(length, width, thick, mat, seed, (cx + thick / 2, cy, z0 + length / 2), (0, -90, 0))
        return model.board(length, width, thick, mat, seed, (cx, cy + thick / 2, z0 + length / 2), (0, -90, 90))
    if face == 'y':
        return model.board(length, width, thick, mat, seed, (cx, cy + thick / 2, z0 + width / 2), (90, 0, 0))
    return model.board(length, width, thick, mat, seed, (cx - thick / 2, cy, z0 + width / 2), (90, 0, 90))


def _timber(seed, wet=0.3, wear=0.7, grime=0.7, name=0):
    return mats.planks(board=None, axis='x', color='plank', wear=wear, grime=grime, wet=wet, seed=seed + name, space='object')


def _coal(seed):
    def build(g):
        facet = g.cells(g.warp(g.p, 25, 0.02), 70)
        edge = g.step(g.cells(g.warp(g.p, 25, 0.02), 70, 'DISTANCE_TO_EDGE'), 0.06, 0.0)
        n = g.noise(g.p, 40, 3)
        c = g.mix(shade(PAL['soot'], 0.7), shade(PAL['steel'], 0.55), n * 0.5 + facet * 0.5)
        c = g.mix(c, shade(PAL['pewter'], 0.6), edge * 0.55)
        glint = g.step(g.noise(g.p, 160, 2), 0.7, 0.9)
        return Surf(c, facet * 0.006 + edge * 0.003, g.mix(0.4, 0.85, glint), 0.0)
    return mats.custom('coal', build, grime=0.15, seed=seed, space='object')


def _dust(seed, tone=0.9):
    def build(g):
        c = g.mix(shade(PAL['soot'], tone * 1.3), shade(PAL['silt'], 0.5), g.noise(g.p, 12, 4))
        return Surf(c, g.noise(g.p, 70, 3) * 0.004, 0.25)
    return mats.custom('slack', build, grime=0.2, wet=0.35, seed=seed, space='object')


def _heap(size, peak, seed, mat, at=(0, 0, 0), rot=0, bumps=0.03, res=90, flat=0.0, tilt=(0.0, 0.0)):
    """A pile of loose stuff as a height field with a ragged foot, peak off centre."""
    w, h = size
    rng = _rng(seed, 77)
    cx, cy = rng.normal(0, 0.12 * w), rng.normal(0, 0.12 * h)

    def z(x, y):
        q = np.hypot((x - cx) / (w / 2), (y - cy) / (h / 2))
        base = np.clip(1 - q ** 1.7, 0, 1) ** 0.8 * peak
        return base + fields.noise(x, y, 14, 3, seed) * bumps * (base > 0.004) + tilt[0] * x + tilt[1] * y * (base > 0.004)

    def inside(x, y):
        q = np.hypot(x / (w / 2), y / (h / 2))
        return q < 0.97 + (fields.noise(x, y, 5, 3, seed + 4) - 0.5) * 0.4
    return model.grid(size, z, mat, res, at, rot, smooth=70, inside=inside)


def _clumps(rng, bounds, density, mat, seed, lo=0.014, hi=0.04, flat=0.6, mask=None, name=0):
    """Loose small lumps (coal, plaster, grit) strewn over a rectangle."""
    pts = model.points_in(bounds, density, mask, seed + name)
    if not len(pts):
        return None
    var = [model.pebble(float(rng.uniform(lo, hi)), mat, seed + name * 5 + k, flat) for k in range(5)]
    return model.scatter(var, pts, seed + name, (0.7, 1.3), 360, 6)


def coal_spill(at=(0, 0), rot=0, seed=0, variant=0, w=1.6, h=1.2, height=0.1, **_):
    """Coal that missed the scuttle: black dust trodden into the ground, lumps thinning out from a low heap, a few big ones."""
    rng = _rng(seed, 31)
    coal = _coal(seed)
    mask = lambda x, y: np.clip(1.15 - np.hypot(x / (w * 0.5), y / (h * 0.5)) ** 1.5 + 0.4 * (fields.noise(x, y, 6, 2, seed) - 0.5), 0, 1)
    parts = [_heap((w * 0.95, h * 0.95), 0.012, seed, _dust(seed), (0, 0, 0), 0, 0.004, res=80)]
    for k, (lo, hi, dens) in enumerate(((0.012, 0.03, 160), (0.03, 0.06, 30))):
        c = _clumps(rng, (-w / 2 * 0.95, -h / 2 * 0.95, w / 2 * 0.95, h / 2 * 0.95), dens, coal, seed, lo, hi, 0.7, mask, k)
        parts.append(c) if c is not None else None
    if variant % 2:                                                   # a scuttle shovel left in it
        iron = _iron(seed, 'soot', 0.7, 0.7)
        blade = model.slab([(-0.11, -0.12), (0.11, -0.12), (0.09, 0.14), (0, 0.18), (-0.09, 0.14)], iron, 0.0, 0.012, 0.004)
        grip = model.tube([(0.0, -0.1, 0.03), (0.0, -0.4, 0.2), (0.0, -0.6, 0.31)], 0.014, mats.worn_wood(wear=0.6, grime=0.7, seed=seed), sides=8)
        parts.append(model.group([blade, grip], (0.35, 0.05, 0.005), rng.uniform(-35, 35)))
    return model.group(parts, (*at, 0), rot)


PROPS['coal_spill'] = coal_spill


def _walls_brick(seed, H, t, mat):
    return [model.box((2.0, t, H), mat, (0, -1 + t / 2, 0), 0, 0.012),
            model.box((t, 1.0, H), mat, (-1 + t / 2, -0.5, 0), 0, 0.012), model.box((t, 1.0, H), mat, (1 - t / 2, -0.5, 0), 0, 0.012),
            model.box((t, 1.0 - t, H * 0.5), mat, (-1 + t / 2, 0.5 - t / 2, 0), 0, 0.012),
            model.box((t, 1.0 - t, H * 0.5), mat, (1 - t / 2, 0.5 - t / 2, 0), 0, 0.012)]


def coal_bunker(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=2.0, height=1.2, **_):
    """A three-sided coal bunker, front (+y) slotted for boards: v0 brick, v1 poured concrete, v2 timber. Coal is heaped inside and
    has slumped out through the gap where the front boards are gone; a sheet of tin covers the back half."""
    rng = _rng(seed, 32)
    v = variant % 3
    H, t = height, 0.22
    if v == 0:
        wall = mats.brick(coursed=True, wear=0.6, grime=0.9, wet=0.1, seed=seed, space='object')
    elif v == 1:
        wall = mats.concrete(crack=0.7, stain=0.9, grime=0.8, wear=0.6, wet=0.2, seed=seed, space='object')
    else:
        wall = None
    t = 0.2 if v == 1 else (0.06 if v == 2 else 0.22)
    parts = []
    if v < 2:
        parts += _walls_brick(seed, H, t, wall)
        for sx in (-1, 1):                                              # slots the boards drop into
            parts.append(model.box((0.05, 0.06, H * 0.55), _iron(seed, 'soot', 0.6, 0.7), (sx * (1 - t - 0.025), 0.97, 0), 0, 0.006))
    else:
        tim = _timber(seed, 0.4, 0.8, 0.8)
        for i in range(8):                                              # board walls on corner posts
            zz = i * 0.15
            for (cx, cy, L, face) in ((0, -0.97, 2.0, 'y'), (-0.97, -0.0, 1.9, 'x'), (0.97, 0.0, 1.9, 'x')):
                if face == 'x' and zz > H * 0.55 and cy >= 0 and i > 5:
                    continue
                parts.append(_plank('h', cx, cy, zz, L - rng.uniform(0, 0.04), 0.145, t, tim, seed + i * 3 + int(cx * 5), 'y' if face == 'y' else 'x'))
        for (px, py) in ((-0.97, -0.97), (0.97, -0.97), (-0.97, 0.97), (0.97, 0.97)):
            parts.append(model.box((0.1, 0.1, H + 0.08), tim, (px, py, 0), 0, 0.008))
    slat = _timber(seed + 3, 0.5, 0.8, 0.9)
    gone = rng.integers(0, 3)                                            # front boards: some in, one missing, one fallen forward
    for i in range(3):
        if i == gone:
            continue
        L = 2 - 2 * t - 0.08
        parts.append(_plank('h', 0, 0.97, i * 0.17 + 0.02, L, 0.15, 0.035, slat, seed + 40 + i, 'y'))
    fall = model.board(1.55, 0.15, 0.035, slat, seed + 50, (rng.uniform(-0.15, 0.15), 0.9, 0.0), rng.uniform(-12, 12))
    parts.append(fall)
    inner = 2 - 2 * t
    coal = _coal(seed)

    def zheap(x, y):
        slope = (0.78 * H) - (y + 0.8) * 0.36
        return np.clip(slope, 0.03, H * 0.8) + fields.noise(x, y, 7, 3, seed + 9) * 0.07 + model.crumple(x, y, 14, 0.03, seed) - 0.02
    parts.append(model.grid((inner, 1.95), lambda x, y: zheap(x, y + 0.0) * (1 - 0.0 * x), coal, 44, (0, 0.0, 0.0), 0, smooth=70,
                            inside=lambda x, y: np.abs(x) < inner / 2 - 0.01))
    spill = _clumps(rng, (-inner / 2 + 0.05, 0.55, inner / 2 - 0.05, 1.0), 40, coal, seed, 0.02, 0.05, 0.65, name=3)
    parts.append(spill) if spill is not None else None
    tin = mats.galvanised(rust=0.85, wear=0.8, grime=0.9, seed=seed + 1, space='object')
    sheet = model.corrugated((0.9, 1.5), tin, 0.09, 0.016, 0.02, seed + 2, (-0.42 + rng.normal(0, 0.05), -0.28, H + 0.004), rng.uniform(-9, -3))
    parts.append(sheet)
    for (bx, by) in ((-0.2, -0.75), (-0.2, 0.1)):                        # a brick and a stone keep the tin on
        parts.append(model.box((0.22, 0.105, 0.065), mats.brick(coursed=False, wear=0.6, grime=0.9, seed=seed + 7, space='object'),
                               (bx - 0.2, by, H + 0.02 + 0.0), rng.uniform(0, 90), 0.008))
    return model.group(parts, (*at, 0), rot)


PROPS['coal_bunker'] = coal_bunker


def _felt(seed, fresh=False):
    """Tarred roofing felt gone grey: a dark line at each lap, bleached patches, moss in the damp corners."""
    def build(g):
        n = g.noise(g.p, 2.6, 5)
        lap = g.step(((g.p.x / 0.86 + 0.5).frac() - 0.5).abs(), 0.43, 0.5)
        grit = g.noise(g.p, 150, 2)
        bleach = g.step(g.noise(g.p, 4.2, 4), 0.45, 0.85) * (0.3 if fresh else 1.0)
        c = g.mix(shade(PAL['pewter'], 0.55), shade(PAL['pewter'], 0.95), n * 0.5 + bleach * 0.5)
        c = g.mix(c, shade(PAL['soot'], 0.7), lap * 0.8)
        if not fresh:
            c = g.mix(c, shade(PAL['sedge'], 0.8), g.step(g.noise(g.p, 7, 4), 0.6, 0.85) * 0.5)
        return Surf(c * (0.84 + grit * 0.3), grit * 0.004 - lap * 0.004, 0.22)
    return mats.custom('felt', build, wear=0.2, grime=0.2, wet=0.15, seed=seed, space='object')


def privy(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=2.0, height=2.2, **_):
    """A plank outhouse with a tarred-felt mono-pitch roof (high at the front, +y) and its door hanging open on one hinge."""
    rng = _rng(seed, 33)
    tim = _timber(seed, 0.5, 0.85, 0.85)
    W, D, t = 1.25, 1.3, 0.025
    cy = -0.25
    top_f, top_b = 2.02, 1.78
    RW, RD = W + 0.34, D + 0.4
    rcy = cy + 0.03

    def roof_h(y):
        return top_b - 0.02 + (top_f - top_b + 0.06) * (y - rcy + RD / 2) / RD
    wall_h = lambda y: roof_h(y) - 0.1                                        # boards stop just under the felt
    parts = []
    n = int(W / 0.14)
    for i in range(n + 1):                                                    # back wall, vertical boards
        parts.append(_plank('v', -W / 2 + 0.07 + i * (W - 0.14) / n, cy - D / 2 + t / 2, 0.0, wall_h(cy - D / 2) + rng.uniform(-0.03, 0.0), 0.14, t, tim, seed + i, 'y'))
    m = int(D / 0.14)
    for i in range(m + 1):                                                    # side walls follow the slope of the roof
        y = cy - D / 2 + 0.07 + i * (D - 0.14) / m
        hs = wall_h(y)
        for sx in (-1, 1):
            parts.append(_plank('v', sx * (W / 2 - t / 2), y, 0.0, hs, 0.14, t, tim, seed + 20 + i * 2 + (sx > 0), 'x'))
    for i in range(2):                                                        # front: two boards either side of the door gap
        for sx in (-1, 1):
            parts.append(_plank('v', sx * (0.41 + i * 0.14), cy + D / 2 - t / 2, 0.0, wall_h(cy + D / 2), 0.14, t, tim, seed + 60 + i * 2 + (sx > 0), 'y'))
    for sx in (-1, 1):
        parts.append(model.box((0.07, 0.07, wall_h(cy + D / 2) + 0.02), tim, (sx * (W / 2 + 0.01), cy + D / 2, 0), 0, 0.008))
        parts.append(model.box((0.07, 0.07, wall_h(cy - D / 2) + 0.02), tim, (sx * (W / 2 + 0.01), cy - D / 2, 0), 0, 0.008))
    s_ = 1 if variant % 2 else -1                                             # hinge side; leaf runs from the hinge towards -s_
    dw = 0.68
    leaf = [_plank('v', (i + 0.5) * dw / 5, 0.0, 0.0, 1.84 - 0.025 * (i % 2), dw / 5 - 0.004, 0.022, tim, seed + 80 + i, 'y') for i in range(5)]
    leaf += [model.box((dw, 0.022, 0.08), tim, (dw / 2, 0.02, z), 0, 0.005) for z in (0.3, 1.45)]
    angle = (180 - rng.uniform(50, 75)) if s_ > 0 else rng.uniform(50, 75)
    parts.append(model.group(leaf, (s_ * 0.34, cy + D / 2 + 0.01, 0.0), angle))
    felt = _felt(seed)

    def roof_z(x, y):
        k = (y + RD / 2) / RD
        slump = 0.05 * np.clip(np.abs(x) - (RW / 2 - 0.25), 0, 1) * 4 * (fields.noise(x, y, 6, 2, seed) > 0.5)
        lap = 0.02 * (np.mod(x / 0.86 + 0.5, 1.0) < 0.07)
        return top_b - 0.02 + (top_f - top_b + 0.06) * k - slump + model.crumple(x, y, 9, 0.014, seed) + lap \
            - 0.012 * np.abs(np.sin(y * 2 * math.pi / 0.62))

    def roof_in(x, y):
        return (np.abs(x) < RW / 2 - 0.03 * fields.noise(x, y, 8, 2, seed + 1)) & (np.abs(y) < RD / 2 - 0.03 * fields.noise(x, y, 8, 2, seed + 2))
    parts.append(model.grid((RW, RD), roof_z, felt, 40, (0, rcy, 0), 0, smooth=60, inside=roof_in))
    patch = _felt(seed + 3, fresh=True)
    px, py = rng.uniform(-0.3, 0.3), rng.uniform(-0.3, 0.3)
    parts.append(model.grid((0.46, 0.52), lambda x, y: roof_z(x + px, y + py) + 0.016, patch, 30, (px, rcy + py, 0.0), 0, smooth=60,
                            inside=lambda x, y: (np.abs(x) < 0.22) & (np.abs(y) < 0.25)))
    for bx in (-0.43, 0.43):                                                  # battens nailed down over each lap
        parts.append(model.grid((0.06, RD - 0.1), lambda x, y, bx=bx: roof_z(x + bx + 0.035, y) + 0.022, tim, 12, (bx + 0.035, rcy, 0.0), 0, smooth=40))
    rust = mats.rusted_steel(clean=0.1, wear=0.6, grime=0.8, seed=seed, space='object')
    parts.append(model.lathe([(0.0, 0.0), (0.05, 0.0), (0.05, 0.5), (0.065, 0.52), (0.065, 0.56), (0.0, 0.56)], rust, (0.38, cy - 0.35, wall_h(cy - 0.35)), segments=14))
    parts = [model.group(parts, (0, 0, 0), (rng.uniform(8, 12), rng.choice((-1, 1)) * rng.uniform(5, 9), 0))]     # the whole thing has settled on one corner
    return model.group(parts, (*at, 0), rot)


PROPS['privy'] = privy


def _ring(r, z, tube, mat, segments=28, at=(0, 0, 0)):
    pts = [(at[0] + r * math.cos(a), at[1], z + r * math.sin(a)) for a in np.linspace(0, 2 * math.pi, segments + 1)]
    return model.tube(pts, tube, mat, per=0, sides=6)


def _bicycle(seed, wheels=(True, True)):
    """An old roadster standing upright, heading +x: wheels with spokes, diamond frame, mudguards, bars, saddle, chain guard."""
    rng = _rng(seed, 51)
    frame = _iron(seed, ('soot', 'bottle', 'oxide')[seed % 3], 0.75, 0.8)
    rubber = mats.rubber(wear=0.5, grime=0.8, seed=seed, space='object')
    steel = mats.rusted_steel(clean=0.05, wear=0.7, grime=0.8, seed=seed + 2, space='object')
    leather = mats.leather(color='soot', wear=0.8, grime=0.8, seed=seed, space='object')
    R, WB = 0.33, 1.08
    parts = []
    for k, cx in enumerate((-WB / 2, WB / 2)):
        if wheels[k]:
            parts.append(_ring(R, R, 0.022, rubber, at=(cx, 0, 0)))
            parts.append(_ring(R - 0.03, R, 0.005, steel, at=(cx, 0, 0), segments=24))
            for a in np.linspace(0, math.pi, 7)[:-1] + rng.uniform(0, 0.4):
                parts.append(model.tube([(cx, 0, R), (cx + (R - 0.03) * math.cos(a), 0, R + (R - 0.03) * math.sin(a))], 0.0025, steel, per=0, sides=4))
                parts.append(model.tube([(cx, 0, R), (cx - (R - 0.03) * math.cos(a), 0, R - (R - 0.03) * math.sin(a))], 0.0025, steel, per=0, sides=4))
            parts.append(model.cylinder(0.02, 0.07, steel, (cx, 0.0, R), 0, 0.004, 8))
            parts[-1].rotation_euler = (math.pi / 2, 0, 0)
            parts[-1].location = (cx, -0.035, R)
        else:
            parts.append(model.box((0.03, 0.05, 0.35), frame, (cx, 0, 0.0), 0, 0.004))
    bb, seat, head, rear = (0.1, 0, 0.3), (-0.2, 0, 0.88), (0.38, 0, 0.9), (-WB / 2, 0, R)
    front = (WB / 2, 0, R)
    for a, b in ((bb, seat), (bb, head), (seat, head), (seat, rear), (bb, rear), (head, front)):
        parts.append(model.tube([a, b], 0.014, frame, per=0, sides=8))
    parts.append(model.tube([(-0.28, 0, 0.9), (-0.2, 0, 0.88)], 0.01, steel, per=0, sides=6))
    parts.append(model.tube([(head[0], -0.28, head[2] + 0.1), (head[0] - 0.03, -0.1, head[2] + 0.06), (head[0] - 0.03, 0.1, head[2] + 0.06), (head[0], 0.28, head[2] + 0.1)],
                            0.011, steel, per=5, sides=6))                                                   # swept-back bars
    parts.append(model.box((0.24, 0.12, 0.05), leather, (-0.26, 0, 0.9), rng.normal(0, 3), 0.015, 3))
    parts.append(model.box((0.4, 0.014, 0.016), steel, (bb[0] - 0.1, 0.06, 0.3), 0, 0.003))               # pedal
    parts.append(model.tube([(bb[0] - 0.02, 0.03, 0.3), (bb[0] - 0.1, 0.13, 0.3)], 0.008, steel, per=0, sides=6))
    return model.group(parts, (0, 0, 0), 0)


def bicycle_rack(at=(0, 0), rot=0, seed=0, variant=0, w=3.0, h=1.0, height=1.0, **_):
    """A toast-rack of angle iron holding five old roadsters leaning in it at a stagger, one with its front wheel gone."""
    rng = _rng(seed, 52)
    iron = _iron(seed, 'soot', 0.7, 0.8)
    parts = [model.box((2.9, 0.045, 0.045), iron, (0, 0.2, 0.0), 0, 0.006), model.box((2.9, 0.045, 0.045), iron, (0, -0.2, 0.0), 0, 0.006)]
    for i in range(6):
        x = -1.35 + i * 0.54
        parts.append(model.box((0.03, 0.46, 0.04), iron, (x, 0.0, 0.0), 0, 0.005))
        parts.append(model.tube([(x, -0.2, 0.04), (x, -0.2, 0.3), (x, 0.2, 0.3), (x, 0.2, 0.04)], 0.009, iron, per=3, sides=6))
    for i in range(5):
        x = -1.08 + i * 0.54
        bike = _bicycle(seed + i * 13, (i != 3, True))
        lean = math.radians(rng.uniform(6, 13) * (1 if i % 2 else -1))
        sub = model.group([bike], (0, 0, 0), 0)
        sub.rotation_euler = (lean, 0, 0)
        parts.append(model.group([sub], (x + rng.normal(0, 0.04), rng.normal(0, 0.06), 0.0), 90 + (-1) ** i * rng.uniform(18, 28)))
    return model.group(parts, (*at, 0), rot)


PROPS['bicycle_rack'] = bicycle_rack


def water_butt(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=1.2, **_):
    """A rain barrel brim-full of dark water with leaves on it, staves bellied, three rusted hoops, one slipped."""
    rng = _rng(seed, 53)
    stave = mats.planks(board=None, axis='x', color='plank', wear=0.5, grime=0.8, wet=0.7, seed=seed, space='object', edge=0.012)
    prof = [(0.0, 0.0), (0.36, 0.0), (0.4, 0.04), (0.44, 0.35), (0.465, 0.62), (0.45, 0.9), (0.42, 1.16), (0.405, 1.2), (0.385, 1.2), (0.385, 1.14)]
    body = model.lathe(prof, stave, segments=40, smooth=30)
    model.deform(body, lambda v: np.stack([v[:, 2], v[:, 1], -v[:, 0]], -1))           # axis along x so the grain runs up the staves once stood
    body.rotation_euler = (0, math.radians(-90), 0)
    iron = _iron(seed, 'soot', 0.85, 0.85)
    parts = [body]
    for z, r, k in ((0.1, 0.382, 0), (0.3, 0.436, 0), (0.95, 0.443, 1), (1.12, 0.42, 0)):
        ring = model.lathe([(r - 0.004, z), (r + 0.014, z), (r + 0.016, z + 0.012), (r + 0.014, z + 0.04), (r - 0.004, z + 0.04)], iron, segments=40, smooth=35)
        if k:                                                                           # a hoop that has slipped and sits crooked
            ring.rotation_euler = (math.radians(rng.uniform(2, 4)), 0, 0)
            ring.location.z = -0.07
        parts.append(ring)
    parts.append(model.cylinder(0.385, 0.01, _water_mat(seed, 0.8, '#243B36'), (0, 0, 1.12), 0, 0.001, 40))
    leaf = mats.custom('leaf', lambda g: Surf(g.mix(shade(hexc('#6B5A30'), 0.65), shade(hexc('#8A6A32'), 1.0), g.noise(g.p, 18, 3)), 0.0, 0.3),
                       grime=0.3, wet=0.4, seed=seed, space='object')
    for k in range(9):
        a, d = rng.uniform(0, 2 * math.pi), rng.uniform(0.0, 0.33)
        parts.append(_sheet((d * math.cos(a), d * math.sin(a), 1.123), rng.uniform(0, 360), (rng.uniform(0.06, 0.11), rng.uniform(0.035, 0.06)), leaf, seed + k, 0.004))
    return model.group(parts, (*at, 0), rot)


PROPS['water_butt'] = water_butt


def _peg(at, seed, mat):
    return model.box((0.012, 0.012, 0.07), mat, at, 0, 0.002, 1)


def washing_line(at=(0, 0), rot=0, seed=0, variant=0, w=5.0, h=1.0, height=0.2, **_):
    """A clothes line between two poles, one propped with a forked stick, sagging under grey sheets, long johns and a shirt
    that nobody came back for. Built 1.9 m high whatever `height` says: the map gives fence runs 0.2 on purpose."""
    rng = _rng(seed, 54)
    pole = mats.worn_wood(wear=0.5, grime=0.8, wet=0.3, seed=seed, space='object', edge=0.02)
    rope = mats.rope(wear=0.6, grime=0.8, seed=seed)
    L, zt = 4.8, 1.86
    parts = []
    for sx in (-1, 1):
        px = sx * (L / 2 + 0.06)
        top = sx * rng.uniform(0.32, 0.6)                                                               # both posts lean outward, 10 to 18 degrees, dragged by the load
        p = model.tube([(px, 0.0, 0.0), (px + top * 0.45, 0.0, zt / 2), (px + top, 0.0, zt + 0.1)], 0.036, pole, per=5, sides=8)
        parts.append(p)
        parts.append(model.box((0.28, 0.035, 0.04), pole, (px + top * 0.95, 0.0, zt - 0.08), 0, 0.005))             # cross-arm the line is hooked on
    prop = model.tube([(L / 2 - 1.2, 0.0, 0.0), (L / 2 - 0.45, 0.0, 1.5), (L / 2 - 0.4, 0.0, 1.62)], 0.022, pole, per=4, sides=6)   # the prop pole
    parts.append(prop)
    xs = np.linspace(-L / 2 - 0.5, L / 2 + 0.5, 40)
    sag = 0.4
    zline = lambda x: zt - 0.08 - sag * (1 - (x / (L / 2 + 0.5)) ** 2)
    parts.append(model.tube([(x, 0.0, zline(x)) for x in xs], 0.005, rope, per=0, sides=5))
    peg = mats.worn_wood(wear=0.5, grime=0.8, seed=seed + 1, space='object')
    items = [('sheet', -1.7, 1.2), ('johns', -0.45, 0.5), ('sheet', 0.75, 1.3), ('shirt', 1.8, 0.55)]
    for kind, x0, ln in items:
        x0 += rng.normal(0, 0.08)
        billow = rng.uniform(-0.06, 0.06)
        if kind == 'sheet':
            m = fabric(('#B4B3A6', '#A6A79F', '#BDB8A2')[int(rng.integers(3))], seed + int(x0 * 9), stain=0.95, grime=0.9, wet=0.15, name='linesheet')
            drop, spread = rng.uniform(0.9, 1.05), rng.uniform(0.5, 0.62)
            z = zline(x0) + 0.02
            parts.append(_hung((x0, billow), 0, ln, spread, drop, z, m, seed + int(x0 * 7), 0.09, 60))
        elif kind == 'johns':
            m = fabric('#9E9A8A', seed + 5, stain=0.9, grime=0.9, name='longjohns')
            for off in (-0.12, 0.12):
                parts.append(_hung((x0 + off, billow), 0, 0.17, 0.32, 0.85, zline(x0 + off) + 0.02, m, seed + 11 + int(off * 20), 0.02))
            parts.append(_hung((x0, billow), 0, 0.5, 0.2, 0.18, zline(x0) + 0.02, m, seed + 12, 0.02))
        else:
            m = fabric('#5F6650', seed + 8, stripe='#B7AE92', freq=16, axis='x', stain=0.8, grime=0.8, name='shirt')
            parts.append(_hung((x0, billow), 0, ln, 0.46, 0.7, zline(x0) + 0.02, m, seed + 13, 0.03))
        for off in (-ln / 2 + 0.06, ln / 2 - 0.06):
            parts.append(_peg((x0 + off, 0.0, zline(x0 + off) - 0.03), seed, peg))
    parts.append(_hung((-L / 2 + 0.3, 0.0), 0, 0.35, 0.15, 0.3, zline(-L / 2 + 0.3) + 0.02, fabric('#6E3E39', seed + 20, stain=0.8, name='sock'), seed + 21, 0.015))
    return model.group(parts, (*at, 0), rot)


PROPS['washing_line'] = washing_line


def _soil(seed, wet=0.45):
    def build(g):
        n = g.noise(g.p, 9, 5)
        clod = g.cells(g.warp(g.p, 14, 0.03), 38)
        c = g.mix(shade(hexc('#3E352B'), 0.75), shade(hexc('#5A4C3A'), 1.05), n * 0.6 + clod * 0.4)
        c = g.mix(c, shade(PAL['sedge'], 0.6), g.step(g.noise(g.p, 4, 4), 0.62, 0.9) * 0.35)         # weeds coming through
        return Surf(c, clod * 0.012 + n * 0.01, 0.12 + wet * 0.2)
    return mats.custom('loam', build, grime=0.3, wet=wet, seed=seed, space='object')


def _leaf_mat(seed, rot=0.4, tone='#566048'):
    def build(g):
        n = g.noise(g.p, 14, 4)
        vein = g.step((g.noise(g.p * (1.0, 1.0, 1.0), 38, 2) - 0.5).abs(), 0.0, 0.035) * 0.35
        c = g.mix(shade(hexc(tone), 0.65), shade(hexc(tone), 1.15), n)
        spoil = g.step(g.noise(g.p, 6, 4), 1.0 - rot, 1.1 - rot * 0.6)
        c = g.mix(c, g.mix(shade(hexc('#8A7A3A'), 0.7), shade(PAL['rust_dark'], 0.8), g.noise(g.p, 20, 3)), spoil * 0.85)
        c = g.mix(c, c * 1.4, vein)
        return Surf(c, vein * 0.004 + n * 0.003, 0.2)
    return mats.custom('cabbage', build, grime=0.3, wet=0.25, seed=seed, space='object')


def _cabbage(at, seed, bolted=False):
    """A cabbage gone over: ruffled outer leaves eaten into lace, the heart split and run to a seed stalk."""
    rng = _rng(seed, 55)
    R = rng.uniform(0.19, 0.27)
    mat = _leaf_mat(seed, rng.uniform(0.25, 0.6))
    ph = rng.uniform(0, 6.28)

    def z(x, y):
        r = np.hypot(x, y) / R
        a = np.arctan2(y, x)
        ruffle = 1 + 0.5 * np.sin(a * 7 + ph + r * 4) * np.clip(r, 0, 1) ** 2
        return (0.05 + 0.1 * np.clip(r, 0, 1) ** 0.8 * ruffle - 0.07 * np.clip(r - 0.6, 0, 1) * (1 - r)) * (1.0 + 0.0 * x) + model.crumple(x, y, 9, 0.012, seed)

    def inside(x, y):
        r = np.hypot(x, y) / R
        a = np.arctan2(y, x)
        return (r < 1.0 + 0.15 * np.sin(a * 5 + ph) - 0.1) & ((fields.noise(x, y, 14, 3, seed + 3) > 0.22) | (r < 0.5))
    parts = [model.grid((R * 2.1, R * 2.1), z, mat, 44, at, rng.uniform(0, 360), smooth=75, inside=inside)]
    head = model.lathe([(0, 0.04), (R * 0.45, 0.05), (R * 0.5, 0.11), (R * 0.36, 0.2), (0, 0.22)], mat, (at[0], at[1], 0), segments=18) if not bolted else None
    if head is not None:
        parts.append(head)
    else:
        parts.append(model.tube([(at[0], at[1], 0.05), (at[0] + 0.02, at[1], 0.3), (at[0] - 0.03, at[1] + 0.02, 0.58)], 0.013,
                                mats.custom('stalk', lambda g: Surf(g.mix(shade(hexc('#7B7A48'), 0.7), shade(hexc('#9C8E4F'), 0.9), g.noise(g.p, 20, 3)), 0.0, 0.25),
                                            seed=seed, space='object'), per=4, sides=6))
    return parts


def garden_bed(at=(0, 0), rot=0, seed=0, variant=0, w=4.0, h=1.6, height=0.15, **_):
    """A raised vegetable bed gone over: cabbages bolting or rotting, a wigwam of bean poles hung with dead vines, weeds, a garden fork
    left standing in the soil. Scaled to whatever `w` x `h` the map gives."""
    rng = _rng(seed, 56)
    soil = _soil(seed)
    edge = _timber(seed, 0.7, 0.9, 0.9, 4)
    parts = []

    def z(x, y):
        furrow = 0.025 * np.cos(y / h * 2 * math.pi * 4)
        return 0.1 + furrow + fields.noise(x, y, 12, 3, seed) * 0.03 - 0.08 * np.clip(np.hypot(x / (w / 2), y / (h / 2)) - 0.9, 0, 1)
    parts.append(model.grid((w - 0.1, h - 0.1), z, soil, 40, (0, 0, 0), 0, smooth=70))
    for sy in (-1, 1):
        parts.append(model.board(w, 0.18, 0.035, edge, seed + 1, (0, sy * (h / 2 - 0.02), 0.0), 0 + rng.normal(0, 1.2), 0.01))
    for sx in (-1, 1):
        parts.append(model.board(h, 0.18, 0.035, edge, seed + 5 + sx, (sx * (w / 2 - 0.02), 0.0, 0.0), 90, 0.01))
    cols = max(3, int(w / 0.62))
    for i in range(cols):
        for j in range(2):
            if rng.random() < 0.12:
                continue
            x = -w / 2 + 0.38 + i * (w - 0.76) / (cols - 1) + rng.normal(0, 0.05)
            y = (-0.27 if j == 0 else 0.27) * (h / 1.6) + rng.normal(0, 0.04)
            if abs(x - (w / 2 - 0.9)) < 0.45 and abs(y) < 0.4:               # keep the middle of the right half clear for the wigwam
                continue
            parts += _cabbage((x, y, 0.1), seed + i * 7 + j, rng.random() < 0.4)
    px = w / 2 - 0.9
    can = mats.worn_wood(wear=0.5, grime=0.8, seed=seed + 2, space='object')
    vine = mats.custom('vine', lambda g: Surf(g.mix(shade(hexc('#6B5A38'), 0.6), shade(hexc('#8C7A4A'), 0.9), g.noise(g.p, 25, 3)), 0.0, 0.2), seed=seed, space='object')
    tops = []
    for k in range(5):
        a = math.radians(k * 72 + rng.uniform(-8, 8))
        foot = (px + 0.3 * math.cos(a), 0.3 * math.sin(a), 0.1)
        top = (px + 0.02, 0.02, 1.35)
        parts.append(model.tube([foot, ((foot[0] + top[0]) / 2, (foot[1] + top[1]) / 2, 0.75), top], 0.012, can, per=3, sides=6))
        for q in range(2):                                                     # dead bean vines twined up each cane
            pts = [(foot[0] + (top[0] - foot[0]) * t + 0.035 * math.sin(t * 22 + q * 3), foot[1] + (top[1] - foot[1]) * t + 0.035 * math.cos(t * 22 + q * 3),
                    0.1 + 1.2 * t) for t in np.linspace(0.05, rng.uniform(0.55, 0.9), 14)]
            parts.append(model.tube(pts, 0.004, vine, per=0, sides=4))
    parts.append(model.tube([(px - 0.3, 0.0, 0.62), (px + 0.3, 0.05, 0.6)], 0.006, mats.rope(wear=0.6, grime=0.8, seed=seed), per=0, sides=4))
    iron = _iron(seed, 'soot', 0.8, 0.85)                                      # the fork, standing where it was left
    fx, fy = -w / 2 + 0.8 + rng.uniform(0, 0.4), rng.uniform(-0.2, 0.2)
    tines = [model.tube([(0, y, 0.0), (0, y, 0.2)], 0.007, iron, per=0, sides=6) for y in (-0.08, -0.027, 0.027, 0.08)]
    shaft = model.tube([(0, 0, 0.2), (0.0, 0.0, 0.26), (-0.12, 0.0, 0.8), (-0.2, 0.0, 1.1)], 0.014, mats.worn_wood(wear=0.6, grime=0.8, seed=seed), per=4, sides=8)
    cross = model.box((0.02, 0.17, 0.02), iron, (0, 0, 0.19), 0, 0.003)
    grip = model.tube([(-0.2, -0.07, 1.1), (-0.2, 0.07, 1.1)], 0.015, mats.worn_wood(wear=0.6, grime=0.8, seed=seed), per=0, sides=8)
    fork = model.group(tines + [shaft, cross, grip], (fx, fy, 0.08), rng.uniform(0, 360))
    parts.append(fork)
    return model.group(parts, (*at, 0), rot)


PROPS['garden_bed'] = garden_bed


# -- flat dressing ---------------------------------------------------------------------------------------------------


def bedding_heap(at=(0, 0), rot=0, seed=0, variant=0, w=1.1, h=0.8, height=0.2, **_):
    """What a bed turned into when its sleeper left in a hurry: one of a blanket and pillow dragged off, a ticking mattress spilling
    horsehair, or a sheet-and-coat bundle."""
    rng = _rng(seed, 61)
    kind = (variant + seed) % 3
    parts = []
    stuff = _stuff(seed)

    def blanket(size, ht, col, off, spin, stripe=None, name='blanket'):
        m = fabric(col, seed + int(off[0] * 17), stripe=stripe, freq=7, axis='y', check=bool(stripe) and rng.random() < 0.3, stain=0.85, grime=0.8, wear=0.3, name=name)
        sx, sy = size
        blobs = [(rng.normal(0, sx * 0.2), rng.normal(0, sy * 0.2), sx * rng.uniform(0.12, 0.24), sy * rng.uniform(0.14, 0.28), ht * rng.uniform(0.5, 1.3)) for _ in range(5)]
        return model.drape(size, _under(sx, sy, seed, blobs), m, 0.07, 3.8, 56, seed + int(off[1] * 13), 0.14, (off[0], off[1], 0.0), spin)
    col = CLOTH[int(rng.integers(len(CLOTH)))]
    if kind == 0:
        parts.append(blanket((w * 0.95, h * 0.9), height * 0.9, col, (0, 0), rng.uniform(-30, 30), '#C9C0A4' if rng.random() < 0.4 else None))
        pm = fabric('#B9B196', seed + 2, stain=0.8, grime=0.8, name='pillowcase')
        parts.append(_pillow((w * 0.28, -h * 0.1, 0.0), rng.uniform(0, 360), pm, seed + 3, (0.46, 0.3), 0.15))
    elif kind == 1:
        tick = fabric('#C2BA9E', seed + 4, stripe='#4F5C6B', freq=15, axis='x', stain=0.95, grime=0.9, name='ticking')
        parts.append(_lump((w * 0.92, h * 0.85), height * 0.9, tick, seed + 5, (0, 0, 0), rng.uniform(-25, 25), 0.04))
        for k in range(7):
            parts.append(_lump((rng.uniform(0.12, 0.26), rng.uniform(0.08, 0.14)), rng.uniform(0.02, 0.05), stuff, seed + 10 + k,
                               (rng.normal(0, w * 0.28), rng.normal(0, h * 0.28), height * 0.2 * (k < 3)), rng.uniform(0, 360), 0.02, 40))
    else:
        parts.append(blanket((w * 0.7, h * 0.7), height * 0.6, '#B7AE94', (-w * 0.08, h * 0.05), rng.uniform(0, 360), None, 'sheetbundle'))
        parts.append(blanket((w * 0.55, h * 0.6), height * 0.5, col, (w * 0.12, -h * 0.05), rng.uniform(0, 360), None, 'blankettop'))
        shirt = fabric('#5F6650', seed + 8, stripe='#B7AE92', freq=16, axis='x', stain=0.8, grime=0.8, name='shirt')
        parts.append(_lump((w * 0.4, h * 0.34), height * 0.45, shirt, seed + 9, (-w * 0.22, -h * 0.26, 0.0), rng.uniform(0, 360), 0.03))
    return model.group(parts, (*at, 0), rot)


PROPS['bedding_heap'] = bedding_heap


def _tin(at, seed, rot):
    """A tin can on its side, label gone to rust, one end opened."""
    lab = mats.custom('tinlabel', lambda g: Surf(g.mix(shade(hexc(('#8C3A2E', '#5A6B48', '#9A8A5A')[seed % 3]), 0.7), shade(PAL['oxide'], 0.7), g.noise(g.p, 14, 4)), 0.0, 0.3),
                      wear=0.6, grime=0.8, seed=seed, space='object')
    rus = mats.rusted_steel(clean=0.1, wear=0.7, grime=0.8, seed=seed, space='object')
    body = model.cylinder(0.037, 0.1, lab, (0, 0, 0), 0, 0.003, 14)
    top = model.cylinder(0.038, 0.01, rus, (0, 0, 0.1), 0, 0.002, 14)
    g = model.group([body, top], (0, 0, 0), 0)
    g.rotation_euler = (math.pi / 2, 0, 0)
    g.location = (0, 0, 0.037)
    return model.group([g], at, rot)


def _boot(at, seed, rot):
    """One boot on its side, sole worn through, laces trailing."""
    lea = mats.leather(wear=0.8, grime=0.9, wet=0.2, seed=seed, space='object')
    sole = mats.rubber(wear=0.6, grime=0.9, seed=seed, space='object')
    upper = model.loft([(-0.13, 0, 0.055), (0.0, 0, 0.075), (0.13, 0, 0.05), (0.2, 0, 0.035)], [(0.04, 0.055), (0.05, 0.075), (0.045, 0.055), (0.03, 0.035)], lea, 12)
    shaft = model.loft([(-0.14, 0, 0.065), (-0.14, 0.0, 0.2)], [(0.045, 0.06), (0.04, 0.05)], lea, 10)
    shaft.rotation_euler = (math.radians(90), 0, 0)
    shaft.location = (-0.14, 0.0, 0.11)
    heel = model.box((0.07, 0.085, 0.03), sole, (-0.115, 0, 0.0), 0, 0.006)
    sl = model.box((0.3, 0.09, 0.012), sole, (0.025, 0, 0.0), 0, 0.004)
    lace = model.tube([(0.0, 0, 0.1), (0.05, 0.06, 0.04), (0.1, 0.12, 0.004), (0.17, 0.09, 0.004)], 0.003, mats.webbing(wear=0.5, grime=0.8, seed=seed), per=4, sides=4)
    return model.group([upper, shaft, heel, sl, lace], at, rot)


def floor_litter(at=(0, 0), rot=0, seed=0, variant=0, w=1.2, h=1.0, height=0.05, **_):
    """The small things people drop on the way out: screwed-up papers, a tin, a boot, plaster off the ceiling, a lath, a rag, fag
    ends, a button. How much and which depends on the size asked for and on the seed."""
    rng = _rng(seed, 62)
    area = w * h
    pap = paper(seed, 0.62, False)
    plaster = mats.limewash(flake=0.8, wear=0.5, grime=0.6, seed=seed, space='object')
    box = (-w / 2 + 0.1, -h / 2 + 0.1, w / 2 - 0.1, h / 2 - 0.1)
    spot = lambda f=0.38: (rng.uniform(-w * f, w * f), rng.uniform(-h * f, h * f), 0.0)
    parts = []
    var = [model.pebble(0.06, pap, seed + k, 0.8) for k in range(4)]
    balls = model.scatter(var, model.points_in(box, 3.4 * area, None, seed, 0.25), seed, (0.6, 1.3), 360, 20)
    parts.append(balls) if balls is not None else None
    chips = _clumps(rng, box, 16 * area, plaster, seed, 0.02, 0.07, 0.45, name=2)
    parts.append(chips) if chips is not None else None
    for k in range(max(2, round(area * 3))):
        parts.append(_sheet((rng.uniform(-w / 2 + 0.2, w / 2 - 0.2), rng.uniform(-h / 2 + 0.15, h / 2 - 0.15), 0.002), rng.uniform(0, 360),
                            (rng.uniform(0.2, 0.34), rng.uniform(0.13, 0.22)), pap, seed + k, 0.012))
    if variant % 2 == 0 or area > 2:
        parts.append(_tin(spot(), seed, rng.uniform(0, 360)))
    if area > 1.1 and variant % 3 != 1:
        parts.append(_boot(spot(), seed, rng.uniform(0, 360)))
    if variant % 3 == 2 or area > 2:
        parts.append(model.board(rng.uniform(0.35, 0.6), 0.032, 0.008, _timber(seed, 0.2, 0.8, 0.8, 9), seed + 5, spot(0.3), rng.uniform(0, 360), 0.01, 0.001))
        rag = fabric(CLOTH[seed % len(CLOTH)], seed + 6, stain=0.9, grime=0.9, name='rag')
        parts.append(_lump((0.3, 0.2), 0.02, rag, seed + 7, spot(0.3), rng.uniform(0, 360), 0.012))
    brass = mats.brass(wear=0.7, grime=0.8, seed=seed)
    parts.append(model.cylinder(0.011, 0.004, brass, spot(), 0, 0.001, 10))
    ash = mats.custom('butt', lambda g: Surf(g.mix(shade(PAL['chalk'], 0.55), shade(PAL['oxide'], 0.5), g.noise(g.p, 40, 2)), 0.0, 0.15), grime=0.6, seed=seed, space='object')
    for k in range(5):
        c = model.cylinder(0.005, 0.034, ash, (*spot()[:2], 0.005), 0, 0.001, 6)
        c.rotation_euler = (math.pi / 2, 0, rng.uniform(0, 6.28))
        parts.append(c)
    return model.group(parts, (*at, 0), rot)


PROPS['floor_litter'] = floor_litter


def strewn_papers(at=(0, 0), rot=0, seed=0, variant=0, w=1.6, h=1.2, height=0.03, **_):
    """A drawer's worth of paper thrown across the floor: ruled ledger sheets, plain sheets, a boot-print through one, an envelope."""
    rng = _rng(seed, 63)
    parts = []
    mats_ = [paper(seed + k, rng.uniform(0.45, 0.75), k % 2 == 0) for k in range(4)]
    n = 17
    for k in range(n):
        s = (rng.uniform(0.2, 0.3), rng.uniform(0.14, 0.2)) if k % 3 else (0.22, 0.28)
        r = rng.random() ** 0.8
        a = rng.uniform(0, 6.28)
        pos = (r * (w / 2 - 0.17) * math.cos(a), r * (h / 2 - 0.15) * math.sin(a), 0.002 + 0.0035 * k)
        parts.append(_sheet(pos, rng.uniform(0, 360), s, mats_[k % 4], seed + k, 0.007 + 0.01 * rng.random()))
    cover = mats.leather(color='oxide', wear=0.7, grime=0.8, seed=seed, space='object')
    parts.append(_book((0.3, 0.22, 0.02), (rng.uniform(-0.3, 0.3), rng.uniform(-0.25, 0.25), 0.0), rng.uniform(0, 360), seed + 3, 0.0))
    return model.group(parts, (*at, 0), rot)


PROPS['strewn_papers'] = strewn_papers


def _tile_mat(seed, base):
    """Glazed floor tile that has been trodden on for forty years: crazed glaze, grey dirt in the crazing, brown stains, a chipped edge."""
    def build(g):
        craze = g.step(g.cells(g.warp(g.p, 20, 0.02), 60, 'DISTANCE_TO_EDGE'), 0.05, 0.0)
        dirt = g.step(g.noise(g.p, 5, 5), 0.4, 0.85)
        c = g.mix(shade(hexc(base), 0.85), shade(hexc(base), 1.12), g.noise(g.p, 14, 3))
        c = g.mix(c, shade(PAL['silt'], 0.55), dirt * 0.55)
        c = g.mix(c, shade(PAL['soot'], 1.2), craze * 0.4)
        c = g.mix(c, shade(PAL['oxide'], 0.45), g.step(g.noise(g.p * (1.0, 6.0, 1.0), 4, 3), 0.62, 0.9) * 0.5)
        return Surf(c, craze * -0.002, g.mix(0.55, 0.2, dirt), 0.0, under=shade(PAL['silt'], 0.7))
    return mats.custom('tile', build, wear=0.7, grime=0.7, wet=0.2, seed=seed, space='object', edge=0.006)


def broken_tiles(at=(0, 0), rot=0, seed=0, variant=0, w=1.8, h=1.6, height=0.04, **_):
    """A patch where the washroom floor has cracked up: glazed tiles broken into shards, some tilted on the mortar bed, a hollow of bare
    screed and rubble where they have gone altogether."""
    rng = _rng(seed, 64)
    cream = _tile_mat(seed, '#B9B093')
    green = _tile_mat(seed + 1, '#3F5A4C')
    screed = mats.concrete(crack=0.8, stain=0.9, grime=0.9, wear=0.7, wet=0.4, seed=seed, space='object')
    parts = []
    hollow = (rng.uniform(-w * 0.1, w * 0.1), rng.uniform(-h * 0.1, h * 0.1))

    def sink(x, y):
        return -0.018 * np.exp(-(((x - hollow[0]) / (w * 0.22)) ** 2 + ((y - hollow[1]) / (h * 0.24)) ** 2))
    parts.append(model.grid((w, h), lambda x, y: 0.004 + sink(x, y) + model.crumple(x, y, 9, 0.008, seed), screed, 36, (0, 0, 0), 0, smooth=60,
                            inside=lambda x, y: np.hypot(x / (w / 2), y / (h / 2)) < 0.97 + (fields.noise(x, y, 6, 3, seed + 2) - 0.5) * 0.3))
    pieces = model.shatter((-w / 2 + 0.05, -h / 2 + 0.05, w / 2 - 0.05, h / 2 - 0.05), 38, seed, 0.012)
    for k, poly in enumerate(pieces):
        c = np.mean(poly, axis=0)
        d = np.hypot((c[0] - hollow[0]) / (w * 0.22), (c[1] - hollow[1]) / (h * 0.24))
        if d < 0.55 and rng.random() < 0.8:
            continue                                                          # gone
        poly = model.roughen(poly, 0.01, 0.06, seed + k)
        lift = 0.0 if d > 1.4 else rng.uniform(0.0, 0.025) * (1.6 - d)
        sl = model.slab([(x - c[0], y - c[1]) for x, y in poly], green if (int(c[0] * 9) + int(c[1] * 9)) % 3 == 0 else cream, 0.0, 0.012, 0.002)
        sl.location = (c[0], c[1], 0.002 + lift)
        sl.rotation_euler = (rng.normal(0, 0.1) * lift * 20, rng.normal(0, 0.1) * lift * 20, rng.uniform(-0.15, 0.15))
        parts.append(sl)
    rub = _clumps(rng, (-w / 2 + 0.1, -h / 2 + 0.1, w / 2 - 0.1, h / 2 - 0.1), 9, screed, seed, 0.015, 0.045, 0.5, name=7)
    parts.append(rub) if rub is not None else None
    return model.group(parts, (*at, 0), rot)


PROPS['broken_tiles'] = broken_tiles


def smashed_crockery(at=(0, 0), rot=0, seed=0, variant=0, w=1.2, h=1.0, height=0.05, **_):
    """Plates, a mug and a bowl dropped from the dresser: white shards with a blue rim line, a loose handle, a tea stain."""
    rng = _rng(seed, 65)
    china = mats.custom('china', lambda g: Surf(g.mix(g.mix(shade(PAL['chalk'], 0.78), shade(PAL['silt'], 1.1), g.noise(g.p, 14, 4) * 0.6), shade(hexc('#33506B'), 0.8),
                                                    g.step(g.noise(g.p, 1.0, 1), 0.0, 0.0) * 0.0), g.noise(g.p, 50, 2) * 0.001, 0.82),
                        wear=0.2, grime=0.5, seed=seed, space='object')
    rim = mats.custom('chinarim', lambda g: Surf(g.mix(shade(hexc('#2F4B68'), 0.7), shade(PAL['chalk'], 0.7), g.noise(g.p, 20, 3) * 0.5), 0.0, 0.8), grime=0.4, seed=seed,
                      space='object')
    stain = mats.custom('tea', lambda g: Surf(shade(hexc('#4A3828'), 0.55), 0.0, 0.5), seed=seed, space='object')
    parts = [_heap((0.5, 0.4), 0.002, seed, stain, (rng.uniform(-0.2, 0.2), rng.uniform(-0.15, 0.15), 0.0), rng.uniform(0, 360), 0.0, 70)]
    for k in range(3):
        cx, cy = rng.uniform(-w * 0.28, w * 0.28), rng.uniform(-h * 0.25, h * 0.25)
        for poly in model.shatter((-0.12, -0.12, 0.12, 0.12), int(rng.integers(5, 8)), seed + k, 0.004):
            c = np.mean(poly, axis=0)
            if np.hypot(*c) > 0.14:
                continue
            push = rng.uniform(1.0, 3.2) * (1 + (k == 0))
            a = math.atan2(c[1], c[0]) + rng.normal(0, 0.4)
            sl = model.slab([(x - c[0], y - c[1]) for x, y in model.roughen(poly, 0.004, 0.03, seed + k)], rim if np.hypot(*c) > 0.075 and rng.random() < 0.5 else china, 0.0, 0.006, 0.001)
            sl.location = (cx + c[0] + math.cos(a) * 0.1 * push, cy + c[1] + math.sin(a) * 0.1 * push, 0.001 * rng.integers(0, 4))
            sl.rotation_euler = (rng.normal(0, 0.12), rng.normal(0, 0.12), rng.uniform(0, 6.28))
            parts.append(sl)
    mug = model.lathe([(0, 0), (0.04, 0), (0.042, 0.003), (0.042, 0.09), (0.038, 0.09), (0.038, 0.01), (0, 0.008)], china, (rng.uniform(-0.3, 0.3), rng.uniform(-0.2, 0.2), 0.042), segments=18)
    mug.rotation_euler = (math.pi / 2, 0, rng.uniform(0, 6.28))
    parts.append(mug)
    handle = model.tube([(0.0, 0.0, 0.0), (0.03, 0.0, 0.035), (0.06, 0.0, 0.0)], 0.006, china, per=6, sides=6)
    handle.location = (rng.uniform(-0.4, 0.4), rng.uniform(-0.3, 0.3), 0.006)
    handle.rotation_euler = (math.pi / 2, 0, rng.uniform(0, 6.28))
    parts.append(handle)
    return model.group(parts, (*at, 0), rot)


PROPS['smashed_crockery'] = smashed_crockery
