"""Props of the Eel Huts, the boats, the bridges, the Pump House, the Toll Arch, the Sluice Gate and the Eelman's Punt.

Kinds to build: eel_traps, smoke_box, smoke_rack, eel_tank, tar_pot, eel_skins, net_rack, hull_upturned, dinghy, punt,
eel_punt, anchor, pier_stump, ferry, wreck_ribs, bridge_rail, chain_fence, toll_arch, toll_booth, toll_boom,
sluice_gate, pump_engine, switchboard, strong_shelf, transformer, oil_leak.
How a builder looks is in areas/__init__.py. Look at yours with art/map/show.py water.

Seen from above a boat is its inside: strakes, ribs, thwarts, the water lying in the bilge. A hull turned over is its
tarred bottom. Everything wet carries a dark waterline and a little weed, nothing is symmetrical.
"""
import math

import bpy
import numpy as np

from lib import fields, foliage, mats, model
from lib.mats import PAL, Surf
from lib.nodes import shade

PROPS = {}
sm = fields.smooth


def prop(fn):
    PROPS[fn.__name__] = fn
    return fn


# -- materials of this file ---------------------------------------------------------------------------------------------


def _keyed(key, make):
    for m in bpy.data.materials:
        if m.get('key') == key:
            return m
    m = make()
    m['key'] = key
    return m


def wood(seed=0, wet=0.4, wear=0.7, grime=0.6, color='silt', axis='x'):
    """Weathered, unpainted timber. Silvered where dry, black where it holds water."""
    return mats.planks(board=None, axis=axis, color=color, wear=wear, grime=grime, wet=wet, seed=seed, space='object', edge=0.012)


def painted(color, seed=0, wear=0.7, grime=0.6, wet=0.3, fade=0.55, tone=1.0):
    """Paint on boat timber: chalked and faded, chipped through to the wood, with a dark line of dirt at every joint."""
    key = f'painted|{color}|{seed}|{wear}|{grime}|{wet}|{fade}|{tone}'

    def make():
        def b(g):
            base = PAL[color] if isinstance(color, str) else color
            big, mid = g.noise(g.p, 2.2, 5), g.noise(g.p, 9, 5)
            grain = g.noise(g.p * (2.0, 36.0, 36.0), 1.0, 4)
            streak = g.noise(g.p * (0.7, 9.0, 3.0), 1.0, 5)                                           # run-off down the strakes
            c = g.mix(shade(base, 0.7 * tone), shade(base, 1.2 * tone), big * 0.5 + mid * 0.5)
            c = g.mix(c, shade(PAL['pewter'], 0.62 * tone), g.step(g.noise(g.p, 3, 5), 0.5, 0.95) * fade)       # chalking
            c = g.mix(c, shade(PAL['soot'], 1.6), g.step(streak, 0.55, 0.95) * 0.55 * min(1.0, grime + 0.2))
            c = g.mix(c, shade(PAL['sedge'], 0.5 * tone), g.step(g.noise(g.p, 5, 5), 0.55, 0.9) * min(1.0, grime) * 0.55)     # algae and mould
            c = c * (0.86 + grain * 0.22)
            return Surf(c, grain * 0.003 + mid * 0.002, 0.2 + mid * 0.14, under=shade(PAL['plank'], 0.9), under_gloss=0.12)
        return mats.custom('painted', b, wear=wear, grime=grime, wet=wet, seed=seed, space='object', edge=0.012)
    return _keyed(key, make)


def tar(seed=0, wear=0.35, wet=0.15):
    """Black pitch on timber: glossy where it is thick, brown and cracked where the weather got in."""
    key = f'tar|{seed}|{wear}|{wet}'

    def make():
        def b(g):
            n, fib = g.noise(g.p, 11, 5), g.noise(g.p * (2.0, 40.0, 40.0), 1.0, 4)
            crack = g.step(g.noise(g.warp(g.p, 14, 0.04), 22, 3), 0.8, 0.9)
            c = g.mix(shade(PAL['soot'], 1.9), shade(PAL['rust_dark'], 1.0), g.noise(g.p, 3, 5) * 0.55 + fib * 0.2)
            c = g.mix(c, shade(PAL['plank'], 0.8), crack * 0.5)
            return Surf(c, fib * 0.003 - crack * 0.003, 0.58 + n * 0.22 - crack * 0.4, under=shade(PAL['plank'], 1.1), under_gloss=0.12)
        return mats.custom('tar', b, wear=wear, grime=0.35, wet=wet, seed=seed, space='object', edge=0.012)
    return _keyed(key, make)


def water(seed=0, scum=0.35, k=1.0):
    """Eel water lying in a boat or against a hull: dark, glossy, with a green skin of leaf litter."""
    key = f'water|{seed}|{scum}|{k}'

    def make():
        def b(g):
            n, rip = g.noise(g.p, 2.5, 4), g.noise(g.p, 20, 3)
            c = g.mix(shade(PAL['eel'], 0.62 * k), shade(PAL['eel'], 1.15 * k), n)
            litter = g.step(g.noise(g.p, 7, 5), 0.62, 0.9) * scum
            c = g.mix(c, shade(PAL['sedge'], 0.6), litter)
            c = g.mix(c, shade(PAL['rust_dark'], 1.1), g.step(g.noise(g.p, 31, 3), 0.8, 0.95) * scum * 0.7)   # leaves
            return Surf(c, rip * 0.0015, 0.97 - litter * 0.55)
        return mats.custom('bilge', b, seed=seed, space='object')
    return _keyed(key, make)


def weed(seed=0):
    """Wet green-brown weed lying on a waterline or on timber."""
    key = f'weed|{seed}'

    def make():
        def b(g):
            n = g.noise(g.p, 18, 5)
            c = g.mix(shade(PAL['sedge'], 0.42), shade(PAL['rust_dark'], 1.1), g.noise(g.p, 5, 4))
            return Surf(c * (0.7 + n * 0.5), n * 0.004, 0.62)
        return mats.custom('weed', b, grime=0.2, seed=seed, space='object')
    return _keyed(key, make)


def wicker(seed=0, wear=0.5, wet=0.4, pale=0.0):
    """Split willow wicker: vertical stakes with rings woven over and under them. Round things only (it reads the angle)."""
    key = f'wicker|{seed}|{wear}|{wet}|{pale}'

    def make():
        def b(g):
            ang = g.math('ARCTAN2', g.local.y, g.local.x)
            stake = ((ang * (14.0 / math.pi)).frac() - 0.5).abs()
            ring = (g.local.z * 24.0).frac()
            over = (((ang * (14.0 / math.pi)).floor() + (g.local.z * 24.0).floor()) * 0.5).frac()
            woven = g.step(over, 0.25, 0.75)
            tone = g.noise(g.p, 6, 5)
            c = g.mix(shade(PAL['sedge_dry'], 0.42 + pale * 0.25), shade(PAL['sedge_dry'], 0.95 + pale * 0.25), tone * 0.6 + woven * 0.35)
            c = c * (0.62 + 0.38 * g.step(ring, 0.0, 0.3) * g.step(ring, 1.0, 0.7))        # dark where one ring meets the next
            c = g.mix(c, shade(PAL['soot'], 1.4), g.step(stake, 0.5, 0.42) * 0.25)
            return Surf(c, woven * 0.006 + g.step(ring, 0.0, 0.3) * 0.004, 0.14, under=shade(PAL['sedge_dry'], 1.1))
        return mats.custom('wicker', b, wear=wear, grime=0.5, wet=wet, seed=seed, space='object', edge=0.012)
    return _keyed(key, make)


def rust(seed=0, clean=0.1, wear=0.3):
    return mats.rusted_steel(clean=clean, wear=wear, grime=0.5, seed=seed, space='object')


def iron(color='bottle', seed=0, rust_=0.5, wear=0.6, fade=0.55, grime=0.6, wet=0.2):
    return mats.painted_steel(color=color, rust=rust_, fade=fade, wear=wear, grime=grime, wet=wet, seed=seed, space='object')


def rope_mat(seed=0, wet=0.4):
    return mats.rope(wear=0.5, grime=0.7, wet=wet, seed=seed, space='object')


def stone(seed=0, stain=0.8, crack=0.5, wet=0.4):
    return mats.concrete(crack=crack, stain=stain, grime=0.7, wear=0.55, wet=wet, seed=seed, space='object')


# -- small shared parts --------------------------------------------------------------------------------------------------


def streamers(rng, centre, n, length, mat, height=0.0, spread=0.2):
    """Weed hanging off something: wet flat ribbons that wander out and lie down."""
    out = []
    for _ in range(n):
        x, y = centre[0] + rng.normal(0, spread), centre[1] + rng.normal(0, spread)
        a, ln = rng.uniform(0, 2 * math.pi), length * rng.uniform(0.6, 1.1)
        pts = []
        for k in range(7):
            pts.append((x, y, max(0.012, height * (1 - k / 5.0) + 0.012)))
            a += rng.normal(0, 0.45)
            x, y = x + math.cos(a) * ln / 6, y + math.sin(a) * ln / 6
        out.append(model.loft(pts, [(0.006, 0.03 * (1 - 0.7 * k / 6) + 0.004) for k in range(7)], mat, 6))
    return model.group(out, (0, 0, 0), 0, 'weed')


def chain_path(pts, link, mat, seed=0, r=0.012):
    """A chain along a polyline (x, y, z): alternate flat and upright oval links."""
    pts = np.asarray(pts, float)
    d = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(pts, axis=0), axis=1))])
    out = []
    for k, s in enumerate(np.arange(0.0, d[-1], link * 0.82)):
        p = np.array([np.interp(s, d, pts[:, i]) for i in range(3)])
        q = np.array([np.interp(min(s + 0.01, d[-1]), d, pts[:, i]) for i in range(3)])
        head = math.degrees(math.atan2(q[1] - p[1], q[0] - p[0]))
        a = np.linspace(0, 2 * math.pi, 14, endpoint=False)
        ring = [(math.cos(t) * link * 0.5 + math.copysign(link * 0.18, math.cos(t)) , math.sin(t) * link * 0.3) for t in a]
        ring = [(x, y) for x, y in ring]
        if k % 2:
            loop = [(x, 0, y + r * 2) for x, y in ring]
        else:
            loop = [(x, y, r) for x, y in ring]
        o = model.tube(loop + loop[:1], r, mat, per=0, sides=6)
        out.append(model.group([o], tuple(p), head))
    return out


# -- boats -----------------------------------------------------------------------------------------------------------------


def hull(L, B, seed, half, sheer, prof, bottom=0.05, strakes=5, rib_pitch=0.3, inner=None, trim=None, wat=None, level=0.045,
         hole=None, res=56, lap=0.011, scum=0.4):
    """The inside of an open boat as a height field, plus its gunwales and the water lying in the bilge.

    half(u)   plan half-width as a fraction of B / 2, u = -1 (stern) .. +1 (bow)
    sheer(u)  height of the gunwale
    prof(q)   section: 0 at the keel line, 1 at the gunwale, q = |y| / half-width
    hole(x,y) True where a plank is gone"""
    hb = B / 2

    def hw(x):
        return hb * half(np.clip(x / (L / 2), -1, 1))

    def surf(x, y):
        u = np.clip(x / (L / 2), -1, 1)
        q = np.clip(np.abs(y) / np.maximum(hw(x), 1e-3), 0, 1)
        z = bottom + (sheer(u) - bottom) * prof(q)
        z = z + lap * ((q * strakes) % 1.0) * (q > 0.06) * (1 - 0.6 * q ** 4)                   # each strake laps over the one below
        z = z + 0.013 * (np.abs(((x + seed * 0.07) / rib_pitch) % 1.0 - 0.5) * rib_pitch < 0.021) * (q > 0.0)
        return z + (fields.noise(x, y, 14, 3, seed) - 0.5) * 0.004

    def inside(x, y):
        m = (np.abs(x) <= L / 2) & (np.abs(y) < hw(x) - 0.002)
        return m & ~hole(x, y) if hole is not None else m

    parts = [model.grid((L + 0.06, B + 0.06), surf, inner, res, (0, 0, 0), smooth=70, inside=inside)]
    xs = np.linspace(-L / 2, L / 2, 44)
    for sgn in (-1, 1):
        pts = [(x, sgn * max(hw(x) - 0.012, 0.0), float(sheer(np.clip(x / (L / 2), -1, 1))) + 0.012) for x in xs]
        parts.append(model.tube(pts, 0.021, trim, per=0, sides=6))
    if wat is not None:
        def pool(x, y):
            return level + (fields.noise(x, y, 9, 2, seed + 4) - 0.5) * 0.002

        def wet_in(x, y):
            return inside(x, y) & (surf(x, y) < level)
        parts.append(model.grid((L + 0.06, B + 0.06), pool, wat, 40, (0, 0, 0), smooth=60, inside=wet_in))
    return parts, hw


def thwart(x, wid, z, mat, seed, tilt=0.0):
    return model.board(wid, 0.2, 0.028, mat, seed, (x, 0, z), 90 + tilt, 0.003)


def oar(at, rot, length, mat, z=0.0, blade=0.55):
    pts = [(-length * 0.4, 0, z), (length * 0.6, 0, z)]
    return model.group([model.tube(pts, 0.017, mat, per=0, sides=8),
                        model.box((blade, 0.12, 0.014), mat, (length * 0.6 + blade / 2 - 0.05, 0, z - 0.007), bevel=0.004)], at, rot)


def dinghy_hull(L, B, seed, variant, rot, at):
    """A clinker (lapstrake) dinghy, bow to +x, transom to -x."""
    rng = np.random.default_rng(seed)
    colors = ('bottle', 'oxide', 'pewter')
    paint_in = painted(colors[variant % 3], seed, 0.8, 0.8, 0.6, 0.7)
    planks_in = painted(('chalk', 'pewter')[variant % 2], seed + 2, 0.85, 1.0, 0.75, 0.9, 0.3)       # the inside was painted once
    bare = wood(seed + 3, 0.8, 0.9, 0.9, 'silt')
    trim = painted(colors[variant % 3], seed + 3, 0.85, 0.9, 0.5, 0.6)
    wat = water(seed, 0.7, 0.7)

    def half(u):
        return np.where(u < 0, 1.0 - 0.3 * np.abs(u) ** 2.4, np.maximum(1 - np.abs(u) ** 2.3, 0) ** 0.55)

    def sheer(u):
        return 0.30 - 0.08 * np.abs(u) ** 2 + 0.07 * np.maximum(u, 0) ** 2

    def prof(q):
        return q ** 1.7

    hx = rng.uniform(-0.2, 0.3) * L
    hy = rng.choice([-1, 1]) * B * 0.2
    hole = lambda x, y: ((x - hx) / 0.22) ** 2 + ((y - hy) / 0.1) ** 2 < 1
    parts, hw = hull(L, B, seed, half, sheer, prof, 0.07, 5, 0.28, planks_in, trim, wat, 0.115 + 0.05 * (variant % 2), hole)
    # the bottom boards are painted, the strakes above them are bare and green
    bottom_pt = model.grid((L * 0.74, B * 0.34), lambda x, y: 0.071 + 0.0 * x + 0.004 * np.cos(x * 7), paint_in, 36, (-L * 0.07, 0, 0),
                           smooth=60, inside=lambda x, y: (np.abs(y) < 0.16 * (1 - 0.5 * np.abs(x / (L * 0.37)) ** 2)) & (fields.noise(x, y, 6, 3, seed + 9) > 0.18))
    parts.append(bottom_pt)
    for x, z in ((-L * 0.18, 0.2), (L * 0.1, 0.19), (L * 0.31, 0.19)):
        parts.append(thwart(x, 2 * hw(x) - 0.06, z, bare, seed + int(x * 10), rng.normal(0, 1.2)))
    for sgn in (-1, 1):                                                                       # rowlock sockets, a stem ring
        parts.append(model.cylinder(0.022, 0.05, mats.brass(wear=0.7, grime=0.8, seed=seed, space='object'),
                                    (-L * 0.02, sgn * (hw(-L * 0.02) - 0.03), 0.27), segments=10))
    parts.append(model.tube([(L / 2 - 0.06, 0.0, 0.27), (L / 2 - 0.2, 0.0, 0.29)], 0.02, rust(seed, 0.2), per=0, sides=6))
    parts.append(model.box((0.045, 2 * hw(-L / 2) + 0.05, 0.3), trim, (-L / 2 + 0.012, 0, 0), bevel=0.01))                  # the transom
    parts.append(model.cylinder(0.045, 0.1, mats.enamel(color='chalk', wear=0.85, grime=0.9, seed=seed, space='object'),
                                (-L * 0.30, -hy * 0.5, 0.062), 80, segments=14))                                        # the bailer, a tin
    leaves = fields.noise(0, 0, 1)
    for _ in range(9):                                                                         # dead leaves on the boards
        parts.append(model.box((rng.uniform(0.05, 0.1), rng.uniform(0.03, 0.06), 0.003), weed(seed), (rng.uniform(-L * 0.4, L * 0.35), rng.uniform(-0.2, 0.2), 0.09),
                               rng.uniform(0, 360), 0.001, 1))
    g = model.group(parts, (*at, 0), rot)
    g.rotation_euler = (math.radians(5 if variant == 0 else 2), math.radians(-4 if variant == 0 else 1), math.radians(rot))
    return g, rng


@prop
def dinghy(at=(0, 0), rot=0, seed=0, variant=0, w=4.0, h=2.0, **_):
    """4 m footprint: the Chandlery's 3.3 m dinghy, bow to +x, so its hand-placed oar and painter still line up. 3 m: a swamped one."""
    L = 3.3 if w >= 4 else 2.9
    g, rng = dinghy_hull(L, 1.32 if w >= 4 else 1.2, seed, variant, rot, at)
    return g


def net_mat(seed=0, k=0.55):
    """Fishing net: a diamond lattice of dark tarred twine over shadow, pale at the knots, wet."""
    key = f'net|{seed}|{k}'

    def make():
        def b(g):
            u, v = (g.local.x + g.local.y * 0.8) / 0.09, (g.local.x - g.local.y * 0.8) / 0.09
            d = g.vec(((u.frac()) - 0.5).abs(), ((v.frac()) - 0.5).abs(), 0.0)
            line = g.step(d.x.min(d.y), 0.2, 0.1)
            knot = g.step(d.x.max(d.y) * 0.0 + ((u.frac() - 0.5).abs() + (v.frac() - 0.5).abs()), 0.22, 0.1)
            twine = g.mix(shade(PAL['webbing'], k * 1.1), shade(PAL['silt'], 0.9), g.noise(g.p, 20, 4))
            c = g.mix(shade(PAL['soot'], 1.2), twine * (0.85 + knot * 0.5), line.max(knot))
            return Surf(c, line * 0.008 + knot * 0.006, 0.1)
        return mats.custom('net', b, grime=0.6, wet=0.15, seed=seed, space='object')
    return _keyed(key, make)


def float_mat(seed=0):
    return _keyed(f'floats|{seed}', lambda: mats.custom('floats', lambda g: Surf(g.mix(shade(PAL['oxide'], 0.9), shade(PAL['chalk'], 0.5), g.step(g.noise(g.p, 7, 3), 0.6, 0.8)),
                                                                                 g.noise(g.p, 30, 3) * 0.004, 0.3), grime=0.4, wet=0.4, seed=seed, space='object'))


def net_heap(rng, size, seed, at=(0, 0, 0), rot=0, height=0.2, floats=5):
    """A mound of wet net with floats half buried in it."""
    sx, sy = size

    def z(x, y):
        return np.maximum(0, 1 - (x / (sx / 2)) ** 2 - (y / (sy / 2)) ** 2) ** 0.7 * height + model.crumple(x, y, 6, 0.04, seed)
    heap = model.grid((sx + 0.1, sy + 0.1), z, net_mat(seed), 50, at, rot, smooth=80,
                      inside=lambda x, y: (x / (sx / 2)) ** 2 + (y / (sy / 2)) ** 2 < 1.0 - 0.18 * model.crumple(x, y, 3, 1.0, seed + 4))
    out = [heap]
    for _ in range(floats):
        a = rng.uniform(0, 2 * math.pi)
        r = rng.uniform(0.2, 0.8)
        px, py = math.cos(a) * sx / 2 * r, math.sin(a) * sy / 2 * r
        out.append(model.cylinder(0.035, 0.1, float_mat(seed), (at[0] + px, at[1] + py, at[2] + float(z(np.array(px), np.array(py))) - 0.02),
                                  rng.uniform(0, 180), segments=12))
    return out


def punt_hull(L, B, seed, variant, at, rot, level, hole=None):
    rng = np.random.default_rng(seed)
    side = painted(('oxide', 'bottle', 'pewter')[variant % 3], seed, 0.85, 0.9, 0.6, 0.7, 0.4) if variant != 1 else tar(seed, 0.6, 0.5)
    inner = wood(seed + 1, 0.85, 0.9, 0.95)
    trim = tar(seed + 2, 0.6, 0.5)
    wat = water(seed, 0.85, 0.7)
    parts, hw = hull(L, B, seed, lambda u: np.maximum(1 - np.abs(u) ** 7.0, 0) ** 0.33 * (1 - 0.08 * np.abs(u)),
                     lambda u: 0.27 + 0.1 * np.abs(u) ** 3, lambda q: sm(q, 0.78, 0.97) * 0.95 + q * 0.05, 0.04, 3, 0.46, inner, trim, wat, level, hole, lap=0.006)
    for sgn in (-1, 1):                                                                       # the end boards of the raked ends
        parts.append(model.box((0.05, 2 * hw(sgn * L / 2 * 0.98) + 0.05, 0.1), trim, (sgn * L / 2, 0, 0.3 + 0.07), bevel=0.01))
    parts.append(thwart(-0.1, 2 * hw(-0.1) - 0.04, 0.2, wood(seed + 6, 0.7, 0.9, 0.9), seed, rng.normal(0, 1)))
    return parts, hw, rng


@prop
def punt(at=(0, 0), rot=0, seed=0, variant=0, **_):
    """Flat-bottomed, upturned at both ends. v0 with its pole, v1 swamped to the gunwale, v2 with the nets in it."""
    L, B = 3.0, 0.92
    lev = (0.05, 0.2, 0.05)[variant % 3]
    parts, hw, rng = punt_hull(L, B, seed, variant, at, rot, lev)
    tarm = tar(seed + 3, 0.5, 0.3)
    if variant == 0:
        parts.append(model.tube([(-1.65, -0.1, 0.30), (1.7, 0.12, 0.33)], 0.02, wood(seed + 4, 0.5, 0.8, 0.8), per=0, sides=8))       # the pole, lying across the thwart
        parts.append(model.box((0.1, 0.02, 0.05), tarm, (1.69, 0.12, 0.3), 20, 0.004))
        parts.append(model.group([model.tube([(0.0, 0.0, 0.0), (0.15, 0.05, 0.0), (0.2, 0.15, 0.02)], 0.014, rope_mat(seed), per=0, sides=6)], (0.9, 0.06, 0.055), 0))
        parts.append(model.cylinder(0.05, 0.12, mats.enamel(color='oxide', wear=0.9, grime=0.9, seed=seed, space='object'), (-1.0, 0.18, 0.045), segments=14))
    elif variant == 1:
        for _ in range(4):
            parts.append(model.box((rng.uniform(0.15, 0.3), rng.uniform(0.04, 0.08), 0.004), weed(seed), (rng.uniform(-1.0, 1.0), rng.uniform(-0.25, 0.25), lev + 0.004), rng.uniform(0, 360), 0.001, 1))
        parts.append(model.tube([(-1.2, 0.1, lev + 0.01), (-0.5, -0.1, lev + 0.012), (0.3, 0.08, lev + 0.008)], 0.019, wood(seed + 5, 0.9, 0.9, 0.9), per=0, sides=8))     # a thwart that floated off
    else:
        parts += net_heap(rng, (1.5, 0.62), seed, (0.2, 0.0, 0.05), rng.uniform(-8, 8), 0.2, 6)
        for sgn in (-1, 1):
            for k in range(4):
                x = -1.0 + 0.6 * k + sgn * 0.02
                parts.append(model.cylinder(0.03, 0.08, float_mat(seed + k), (x, sgn * (hw(x) - 0.05), 0.2), rng.uniform(0, 90), segments=10))
    return model.group(parts, (*at, 0), rot)


def lantern(at, mat_glass, seed):
    brass = mats.brass(wear=0.6, grime=0.7, seed=seed, space='object')
    parts = [model.cylinder(0.06, 0.03, brass, (0, 0, 0), segments=14),
             model.cylinder(0.045, 0.12, mat_glass, (0, 0, 0.03), segments=14),
             model.cylinder(0.065, 0.025, brass, (0, 0, 0.15), segments=14),
             model.tube([(0, 0, 0.17), (0.02, 0, 0.26), (0.0, 0.0, 0.27), (-0.03, 0, 0.2)], 0.008, brass, per=0, sides=6)]
    for a in range(4):
        parts.append(model.tube([(math.cos(a * 1.571) * 0.052, math.sin(a * 1.571) * 0.052, 0.03), (math.cos(a * 1.571) * 0.052, math.sin(a * 1.571) * 0.052, 0.15)], 0.005, brass, per=0, sides=5))
    return model.group(parts, at, 0)


@prop
def eel_punt(at=(0, 0), rot=0, seed=0, variant=0, w=4.0, h=1.0, **_):
    """The exit. The one boat in Brackwater somebody looks after: bottle green, chalk gunwale, scrubbed boards, a lit lantern, the eel
    basket lashed in, pole shipped and a mooring line to the shore."""
    rng = np.random.default_rng(seed)
    L, B = 4.0, 0.95
    outer = painted('bottle', seed, 0.3, 0.35, 0.3, 0.2, 1.0)
    inner = wood(seed + 1, 0.3, 0.45, 0.4, 'silt')
    trim = painted('chalk', seed + 2, 0.35, 0.4, 0.3, 0.3, 0.55)
    wat = water(seed, 0.25, 0.8)

    def half(u):
        return np.where(u < 0, 1.0 - 0.34 * np.abs(u) ** 2.2, np.maximum(1 - np.abs(u) ** 2.4, 0) ** 0.55)
    parts, hw = hull(L, B, seed, half, lambda u: 0.3 - 0.06 * np.abs(u) ** 2 + 0.09 * np.maximum(u, 0) ** 3, lambda q: sm(q, 0.7, 0.97) * 0.9 + q * 0.1,
                     0.05, 4, 0.5, inner, trim, wat, 0.058, lap=0.007)
    for x, z in ((-0.55, 0.21), (0.7, 0.21)):
        parts.append(thwart(x, 2 * hw(x) - 0.05, z, wood(seed + 7, 0.2, 0.35, 0.3, 'plank'), seed + int(x * 9), rng.normal(0, 0.6)))
    parts.append(model.box((0.05, 2 * hw(-L / 2) + 0.05, 0.3), outer, (-L / 2 + 0.01, 0, 0.0), bevel=0.012))                 # the transom
    parts.append(model.tube([(-L * 0.37, -0.22, 0.12), (L * 0.46, -0.25, 0.1)], 0.017, wood(seed + 8, 0.25, 0.3, 0.3), per=0, sides=8))   # the pole on the boards
    parts.append(model.cylinder(0.02, 0.05, mats.brass(wear=0.4, grime=0.5, seed=seed, space='object'), (L / 2 - 0.18, 0, 0.3), segments=10))
    glass = mats.custom('lanternlit', lambda g: Surf(g.mix(shade(PAL['lamp'], 0.8), shade(PAL['chalk'], 0.7), g.noise(g.p, 40, 2) * 0.6), 0.0, 0.5, emit=0.0), space='object')
    parts.append(lantern((-L * 0.4, 0.16, 0.058), glass, seed))
    warm = mats.custom('warmpatch', lambda g: Surf(g.mix(shade(PAL['lamp'], 0.5), shade(PAL['plank'], 1.2), g.noise(g.p, 9, 3)), 0.0, 0.5), space='object')
    parts.append(model.cylinder(0.3, 0.004, warm, (-L * 0.4, 0.16, 0.066), segments=24, bevel=0.0015))                          # light spilt on the boards
    bask = wicker(seed, 0.5, 0.6, 0.0)
    prof = [(0, 0), (0.15, 0), (0.18, 0.06), (0.19, 0.26), (0.15, 0.3), (0.0, 0.3)]
    parts.append(model.lathe(prof, bask, (-L * 0.24, -0.14, 0.055), segments=32, smooth=30))                                   # the eel basket
    parts.append(model.cylinder(0.16, 0.025, wicker(seed + 2, 0.3, 0.3, 0.1), (-L * 0.24, -0.14, 0.355), segments=28))
    parts.append(model.tube([(-L * 0.24 - 0.14, -0.14, 0.3), (-L * 0.24 + 0.14, -0.14, 0.3)], 0.012, rope_mat(seed, 0.2), per=0, sides=6))
    parts.append(model.group([model.tube([(math.cos(t) * r, math.sin(t) * r, 0.02 + 0.006 * k) for t in np.linspace(0, 2 * math.pi, 16)] if False else
                                         [(math.cos(t) * (0.1 + 0.025 * k), math.sin(t) * (0.1 + 0.025 * k), 0.01 + 0.01 * k) for t in np.linspace(0, 2 * math.pi, 18)],
                                         0.014, rope_mat(seed + k, 0.2), per=0, sides=6) for k in range(3) for r in (0,)], (L * 0.28, 0.08, 0.055), 0))   # coiled painter
    mooring = [(L / 2 - 0.12, 0.0, 0.29), (L / 2 + 0.3, 0.35, 0.06), (L / 2 + 0.8, 0.5, 0.015), (L / 2 + 1.3, 0.35, 0.01), (L / 2 + 1.9, 0.5, 0.02)]
    parts.append(model.tube(mooring, 0.018, rope_mat(seed + 5, 0.4), per=8, sides=6))
    return model.group(parts, (*at, 0), rot)


@prop
def hull_upturned(at=(0, 0), rot=0, seed=0, variant=0, w=4.0, h=2.0, **_):
    """A boat keel up on two trestles: tarred planks lapping down from the keel, a plank gone to show the ribs inside."""
    rng = np.random.default_rng(seed)
    L, B = 3.9, 1.5
    kind = seed % 3
    side = mats.custom('hullbottom', lambda g: blend_paint(g, kind), wear=0.55, grime=0.55, wet=0.25, seed=seed, space='object', edge=0.012)
    hb = B / 2
    ox, ow = rng.uniform(-0.8, 0.8), 0.52 + rng.uniform(-0.05, 0.05)
    strakes = 7
    sgn_hole = rng.choice([-1, 1])

    def half(u):
        return np.where(u < 0, 1.0 - 0.22 * np.abs(u) ** 2.6, np.maximum(1 - np.abs(u) ** 2.2, 0) ** 0.5)

    def q_of(x, y):
        u = np.clip(x / (L / 2), -1, 1)
        return np.clip(np.abs(y) / np.maximum(hb * half(u), 1e-3), 0, 1)

    def top(x, y):
        u = np.clip(x / (L / 2), -1, 1)
        q = q_of(x, y)
        z = 0.3 + (0.66 - 0.18 * np.abs(u) ** 2 + 0.06 * np.maximum(u, 0)) * np.maximum(1 - q ** 2.1, 0) ** 0.55
        z = z + 0.03 * (((q * strakes) % 1.0) ** 0.6) * (q > 0.04) + (fields.noise(x, y, 11, 3, seed) - 0.5) * 0.006
        return z

    def hole(x, y):
        return (np.abs(x - ox) < 0.55) & (np.abs(y * sgn_hole / np.maximum(hb * half(np.clip(x / (L / 2), -1, 1)), 1e-3) - ow) < 0.075)

    def inside(x, y):
        return (np.abs(x) <= L / 2) & (np.abs(y) < hb * half(np.clip(x / (L / 2), -1, 1)) - 0.002) & ~hole(x, y)
    parts = [model.grid((L + 0.06, B + 0.06), top, side, 56, (0, 0, 0), smooth=70, inside=inside)]
    dark = mats.custom('interior', lambda g: Surf(shade(PAL['soot'], 1.5) * (0.7 + g.noise(g.p, 12, 4) * 0.6), 0.0, 0.2), grime=0.6, wet=0.5, space='object')
    parts.append(model.grid((1.2, B + 0.06), lambda x, y: top(x + ox, y) - 0.09, dark, 40, (ox, 0, 0), smooth=60,
                            inside=lambda x, y: hole(x + ox, y) & (np.abs(y) < hb * half(np.clip((x + ox) / (L / 2), -1, 1)))))
    keel = model.board(L - 0.2, 0.09, 0.07, tar(seed, 0.7, 0.3), seed, (0, 0, 0.93), 0, 0.002)
    parts.append(keel)
    ribw = wood(seed + 4, 0.7, 0.9, 0.9)
    for sgn in (-1, 1):
        for x in np.arange(-L / 2 + 0.5, L / 2 - 0.4, 0.34):
            if abs(x - ox) < 0.6:
                pts = [(x, sgn * hb * float(half(np.array(x / (L / 2)))) * qq, float(top(np.array(x), np.array(sgn * hb * float(half(np.array(x / (L / 2)))) * qq))) - 0.1) for qq in np.linspace(0.12, 0.96, 6)]
                parts.append(model.tube(pts, 0.025, ribw, per=0, sides=6))
        parts.append(model.tube([(-L / 2 + 0.2, sgn * hb * 0.55, 0.45), (0, sgn * hb * 0.97, 0.32), (L / 2 - 0.5, sgn * hb * 0.5, 0.36)], 0.028, tar(seed + 3, 0.6, 0.3), per=6, sides=6))
    parts.append(model.box((0.06, 0.5, 0.45), tar(seed + 2, 0.6, 0.3), (-L / 2 + 0.03, 0, 0.3), bevel=0.01))
    tw = wood(seed + 9, 0.5, 0.9, 0.9)
    for tx in (-L * 0.26, L * 0.22):                                                          # the trestles
        parts.append(model.box((0.11, 1.95, 0.09), tw, (tx, 0, 0.2), rng.normal(0, 2), 0.01))
        for sgn in (-1, 1):
            parts.append(model.tube([(tx - 0.02, sgn * 0.8, 0.22), (tx + 0.04, sgn * 0.95, 0.0)], 0.035, tw, per=0, sides=6))
            parts.append(model.box((0.5, 0.1, 0.06), tw, (tx + 0.02, sgn * 0.96, 0.0), rng.normal(0, 4), 0.01))
    for _ in range(3):                                                                        # shavings, tar drips, a paint pot
        parts.append(model.box((rng.uniform(0.1, 0.2), 0.03, 0.004), wood(seed + 11, 0.6, 0.6, 0.6), (rng.uniform(-1.5, 1.5), rng.choice([-1, 1]) * rng.uniform(0.95, 1.1), 0.004), rng.uniform(0, 180), 0.001, 1))
    return model.group(parts, (*at, 0), rot)


def blend_paint(g, kind):
    """Tar over everything, with a band of old antifoul at the water line (oxide or green) or none."""
    n, fib = g.noise(g.p, 11, 5), g.noise(g.p * (2.0, 40.0, 40.0), 1.0, 4)
    tarc = g.mix(shade(PAL['soot'], 1.9), shade(PAL['rust_dark'], 1.0), g.noise(g.p, 3, 5) * 0.55 + fib * 0.2)
    band = g.step(g.local.z, 0.52, 0.36)
    if kind == 0:
        base = shade(PAL['oxide'], 0.7)
    elif kind == 1:
        base = shade(PAL['bottle'], 1.1)
    else:
        base = shade(PAL['pewter'], 0.5)
        band = band * 0.0
    paint = g.mix(shade(base, 0.8), shade(base, 1.2), n)
    c = g.mix(tarc, paint, band * g.step(g.noise(g.p, 4, 5), 0.2, 0.55))
    crack = g.step(g.noise(g.warp(g.p, 14, 0.04), 22, 3), 0.8, 0.9)
    c = g.mix(c, shade(PAL['plank'], 0.8), crack * 0.45)
    row = (g.local.z / 0.075).floor()                                                    # every strake is its own plank, tarred on its own day
    butt = ((g.local.x / 1.3 + g.rand(row) * 3.0).frac() - 0.5).abs()
    seam = g.step(((g.local.z / 0.075).frac() - 0.5).abs(), 0.42, 0.5).max(g.step(butt, 0.49, 0.497))
    c = c * (0.68 + g.rand(row) * 0.7)
    c = g.mix(c, shade(PAL['soot'], 0.9), seam * 0.75)
    return Surf(c, fib * 0.003 - crack * 0.003 - seam * 0.004, 0.5 + n * 0.2 - crack * 0.35 - seam * 0.3, under=shade(PAL['plank'], 1.0), under_gloss=0.12)


@prop
def anchor(at=(0, 0), rot=0, seed=0, variant=0, **_):
    """An admiralty anchor lying on the mud, rust-scaled, one fluke sunk. Flat: 1.2 m long."""
    m = rust(seed, 0.05, 0.3)
    parts = [model.tube([(-0.55, 0, 0.06), (0.4, 0, 0.055)], 0.032, m, per=0, sides=10),                          # shank
             model.tube([(-0.62, 0, 0.065), (-0.6, 0.0, 0.14), (-0.5, 0.0, 0.13), (-0.5, 0.0, 0.07)], 0.02, m, per=6, sides=8),   # ring
             model.tube([(-0.5, -0.36, 0.07), (-0.52, 0, 0.1), (-0.5, 0.36, 0.07)], 0.024, m, per=0, sides=8)]       # stock
    for sgn in (-1, 1):
        arm = [(0.42, 0, 0.05), (0.48, sgn * 0.12, 0.04), (0.5, sgn * 0.26, 0.04), (0.42, sgn * 0.38, 0.045)]
        parts.append(model.tube(arm, 0.03, m, per=8, sides=8))
        fl = model.loft([(0.4, sgn * 0.33, 0.04), (0.28, sgn * 0.42, 0.04)], [(0.02, 0.1), (0.015, 0.04)], m, 8)
        parts.append(fl)
    parts.append(model.tube([(-0.5, 0.02, 0.06), (-0.4, -0.3, 0.02), (-0.15, -0.5, 0.03), (0.15, -0.55, 0.03)], 0.015, m, per=8, sides=6))   # a length of cable
    return model.group(parts, (*at, 0), rot)


def endgrain(seed=0, wet=1.0):
    """Round timber: fibre down the sides, rings and radial shakes on the cut top."""
    key = f'endgrain|{seed}|{wet}'

    def make():
        def b(g):
            side = mats.planks.surf(g, board=None, axis='x', color='rust_dark')
            rr = (g.local.x * g.local.x + g.local.y * g.local.y) ** 0.5
            ang = g.math('ARCTAN2', g.local.y, g.local.x)
            ring = ((rr * 52.0 + g.noise(g.p, 4, 3) * 2.0).frac() - 0.5).abs()
            shake = g.step(g.noise(g.p * (1.0, 1.0, 1.0) * 0.0 + g.vec(ang * 2.0, rr * 3.0, 0.0), 6, 3), 0.7, 0.8)
            c = g.mix(shade(PAL['silt'], 0.55), shade(PAL['silt'], 0.95), g.step(ring, 0.1, 0.4))
            c = g.mix(c, shade(PAL['soot'], 1.2), shake * 0.7 + g.step(rr, 0.04, 0.0) * 0.6)
            top = Surf(c, g.step(ring, 0.1, 0.4) * 0.004 - shake * 0.01, 0.2)
            return mats.blend(g, side, top, g.step(g.up, 0.78, 0.92))
        return mats.custom('endgrain', b, wear=0.5, grime=0.7, wet=wet, seed=seed, space='object', edge=0.012)
    return _keyed(key, make)


def pile(r, h, mat, seed, jag=0.12, taper=0.9):
    rng = np.random.default_rng(seed)
    zz = np.linspace(0, h, 14)
    rr = r * (taper + (1 - taper) * (1 - zz / h)) * (1 + 0.04 * rng.normal(size=14))
    prof = [(0, 0)] + [(float(a), float(b)) for a, b in zip(rr, zz)] + [(float(rr[-1]) * 0.7, h + 0.005), (0, h + 0.01)]
    ob = model.lathe(prof, mat, segments=22, smooth=45)

    def chew(v):
        top = v[:, 2] > h * 0.85
        n = fields.noise(v[top, 0] + seed, v[top, 1], 7, 3, seed)
        v[top, 2] -= (n - 0.4) * jag * (1 + (v[top, 2] - h * 0.85) / (h * 0.15 + 1e-6))
        v[:, 0] += (fields.noise(v[:, 2], 0 * v[:, 2], 3, 2, seed + 1) - 0.5) * r * 0.25
        return v
    return model.deform(ob, chew)


@prop
def pier_stump(at=(0, 0), rot=0, seed=0, variant=0, **_):
    """What is left of a landing stage: three or four piles chewed off at different heights, one rotten plank still nailed across two
    of them, an iron strap, weed at the waterline and a rope end. 2 x 1 m."""
    rng = np.random.default_rng(seed)
    wd = endgrain(seed, 1.0)
    straps = rust(seed + 1, 0.0, 0.5)
    n = 3 + int(rng.integers(0, 2))
    xs = np.linspace(-0.8, 0.8, n) + rng.normal(0, 0.1, n)
    parts, tops = [], []
    for i, x in enumerate(xs):
        y = rng.normal(0, 0.12) + (0.12 if i % 2 else -0.12)
        h = rng.uniform(0.35, 1.0)
        r = rng.uniform(0.15, 0.21)
        p = pile(r, h, wd, seed + i, rng.uniform(0.1, 0.2))
        p.location = (x, y, 0.0)
        p.rotation_euler = (math.radians(rng.normal(0, 3)), math.radians(rng.normal(0, 3)), 0)
        parts.append(p)
        tops.append((x, y, h))
        parts.append(model.cylinder(r * 1.03, 0.04, straps, (x, y, h * rng.uniform(0.35, 0.6)), segments=18, bevel=0.01))
        parts.append(streamers(rng, (x, y), 4, 0.55, weed(seed + i), 0.03, r + 0.1))
    a, b = tops[0], tops[1]
    zz = min(a[2], b[2]) - 0.08
    ln = math.hypot(b[0] - a[0], b[1] - a[1]) + 0.35
    ang = math.degrees(math.atan2(b[1] - a[1], b[0] - a[0]))
    parts.append(model.board(ln, 0.22, 0.05, wood(seed + 5, 0.9, 0.9, 0.9), seed + 3, ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2, zz), ang, 0.01))      # the last plank
    parts.append(model.nails([((a[0]), a[1]), (b[0], b[1])], straps, 0.012, zz + 0.05))
    parts.append(model.tube([(xs[-1] + 0.1, 0.0, 0.3), (xs[-1] + 0.5, 0.2, 0.05), (xs[-1] + 0.9, 0.1, 0.02)], 0.018, rope_mat(seed, 0.8), per=6, sides=6))
    return model.group(parts, (*at, 0), rot)


def mud(size, seed, height=0.2, res=36, at=(0, 0, 0), rot=0):
    """A bank of mud with a ragged edge, for things that sank into the shore."""
    sx, sy = size
    sil = mats.silt(wet=0.95, seed=seed, space='object')

    def z(x, y):
        return np.maximum(0, 1 - (x / (sx / 2)) ** 2 - (y / (sy / 2)) ** 2) ** 0.6 * height + (fields.noise(x, y, 5, 3, seed) - 0.5) * 0.03

    def inside(x, y):
        return (x / (sx / 2)) ** 2 + (y / (sy / 2)) ** 2 < 1.0 - 0.3 * fields.noise(x, y, 2.5, 3, seed + 2)
    return model.grid((sx + 0.1, sy + 0.1), z, sil, res, at, rot, smooth=70, inside=inside)


@prop
def wreck_ribs(at=(0, 0), rot=0, seed=0, variant=0, w=7.0, h=3.0, **_):
    """The bare oak of an old hull sunk in the mud: a keel, the stem and sternpost, the frames standing at every height they broke at, a few strakes
    still fastened low down, weed on every rib. 7 x 3 m."""
    rng = np.random.default_rng(seed)
    oak = wood(seed, 1.0, 0.9, 0.95, 'rust_dark')
    blk = tar(seed + 1, 0.8, 0.5)
    parts = [mud((6.6, 2.7), seed, 0.17, 34)]
    L = 6.4
    parts.append(model.board(L, 0.2, 0.18, oak, seed + 2, (0, 0.02, 0.03), 1.0, 0.012))
    parts.append(model.board(L - 0.6, 0.1, 0.14, blk, seed + 3, (0.1, 0.01, 0.2), 1.0, 0.005))                       # the keelson on top of it
    parts.append(model.board(1.5, 0.17, 0.15, oak, seed + 4, (L / 2 - 0.2, 0, 0.35), 0, 0.01, 0.006))
    parts[-1].rotation_euler = (0, math.radians(-58), 0)
    parts.append(model.board(1.2, 0.17, 0.15, oak, seed + 5, (-L / 2 + 0.2, 0, 0.35), 0, 0.01, 0.006))
    parts[-1].rotation_euler = (0, math.radians(62), 0)
    pitch = 0.4
    xs = np.arange(-2.7, 2.75, pitch) + rng.normal(0, 0.03, 14)
    for i, x in enumerate(xs):
        u = x / 3.3
        R = 1.25 * math.sqrt(max(1 - u * u, 0.02)) + 0.1
        H = 1.45 * (1 - 0.4 * u * u)
        tmax = float(rng.choice([0.5, 0.8, 1.1, 1.35, 1.48], p=[0.15, 0.25, 0.25, 0.2, 0.15])) if rng.random() > 0.12 else 0.0
        if tmax <= 0.2:
            parts.append(streamers(rng, (x, rng.normal(0, 0.1)), 3, 0.35, weed(seed + i), 0.2, 0.15))
            continue
        for sgn in (-1, 1):
            tm = tmax * rng.uniform(0.7, 1.0)
            pts = [(x, sgn * R * math.sin(t), 0.12 + H * (1 - math.cos(t)) * 0.8) for t in np.linspace(0.08, tm, 8)]
            parts.append(model.loft(pts, [(0.06, 0.085)] * len(pts), oak, 6))
            if tm > 0.9:
                parts.append(streamers(rng, (pts[-1][0], pts[-1][1]), 4, 0.5, weed(seed + i + 40), pts[-1][2], 0.05))
    for sgn in (-1, 1):                                                                           # the strakes that stayed on, low down
        for t in (0.55, 0.9):
            for i in range(len(xs) - 1):
                if rng.random() < 0.8:
                    continue
                x0, x1 = xs[i], xs[i + 1]
                xm = (x0 + x1) / 2
                u = xm / 3.3
                R = 1.25 * math.sqrt(max(1 - u * u, 0.02)) + 0.1
                H = 1.45 * (1 - 0.4 * u * u)
                parts.append(model.box((x1 - x0 - 0.02, 0.26, 0.04), oak if rng.random() < 0.6 else blk,
                                       (xm, sgn * R * math.sin(t) * 0.97, 0.12 + H * (1 - math.cos(t)) * 0.8 - 0.01),
                                       (-sgn * math.degrees(t) * 0.7, 0, rng.normal(0, 1.5)), 0.008))
    for _ in range(8):                                                                           # bolt heads and a clinker nail line
        parts.append(model.cylinder(0.02, 0.012, rust(seed, 0.0, 0.4), (rng.uniform(-3, 3), rng.normal(0, 0.1), 0.215), segments=8))
    sh = model.scatter([model.pebble(0.028, mats.custom('shell', lambda g: Surf(g.mix(shade(PAL['chalk'], 0.45), shade(PAL['silt'], 0.9), g.noise(g.p, 40, 3)), 0.0, 0.3), grime=0.5, space='object'), seed + j) for j in range(2)],
                       model.points_in((-3, -1.2, 3, 1.2), 14, None, seed, 0.1), seed + 3, (0.7, 1.6), 360, 0)
    if sh:
        parts.append(sh)
    return model.group(parts, (*at, 0), rot)


# -- the Eel Huts --------------------------------------------------------------------------------------------------------


def eel_skin_mat(seed=0):
    return _keyed(f'eelskin|{seed}', lambda: mats.custom('eelskin', lambda g: Surf(
        g.mix(g.mix(shade(PAL['soot'], 1.7), shade(PAL['sedge'], 0.5), g.noise(g.p, 9, 4)), shade(PAL['oilskin'], 0.55), g.step(g.noise(g.p, 22, 3), 0.62, 0.8) * 0.7),
        g.noise(g.p, 60, 2) * 0.003, 0.7), grime=0.2, wet=0.5, seed=seed, space='object'))


def smoked_mat(seed=0):
    """Split smoked eel hung to dry: strips of golden-brown flesh, each its own tone, oily and drawn."""
    def b(g):
        strip = g.rand((g.local.x / 0.058).floor())
        c = g.mix(shade(PAL['rust_light'], 0.34), shade(PAL['oxide'], 0.42), strip)
        c = g.mix(c, shade(PAL['oilskin'], 0.5), g.step(g.noise(g.p, 12, 4), 0.65, 0.9) * 0.5)
        c = c * (0.75 + 0.3 * g.step(((g.local.x / 0.058).frac() - 0.5).abs(), 0.5, 0.3))
        return Surf(c, ((g.local.x / 0.058).frac() * 0.0) + g.noise(g.p, 40, 2) * 0.004, 0.42 + strip * 0.15)
    return _keyed(f'smoked|{seed}', lambda: mats.custom('smoked', b, grime=0.2, wet=0.3, seed=seed, space='object'))


def char(seed=0, wear=0.5):
    """Smoke-blackened timber, checked into scales like burnt wood."""
    key = f'char|{seed}|{wear}'

    def make():
        def b(g):
            d = g.cells(g.warp(g.p, 10, 0.05), 11)
            scale = g.step(d, 0.07, 0.2)
            n = g.noise(g.p, 3, 5)
            c = g.mix(shade(PAL['soot'], 0.8), shade(PAL['soot'], 1.8), scale * 0.5 + n * 0.4)
            c = g.mix(c, shade(PAL['rust_dark'], 0.9), g.step(g.noise(g.p, 7, 4), 0.7, 0.95) * 0.5)
            return Surf(c, scale * 0.006, 0.18 + scale * 0.2, under=shade(PAL['plank'], 0.9), under_gloss=0.1)
        return mats.custom('char', b, wear=wear, grime=0.3, wet=0.1, seed=seed, space='object', edge=0.015)
    return _keyed(key, make)


def lead(seed=0):
    """Sheet lead: soft, dull grey, creased and pitted white."""
    return _keyed(f'lead|{seed}', lambda: mats.custom('lead', lambda g: Surf(
        g.mix(shade(PAL['pewter'], 0.42), shade(PAL['chalk'], 0.5), g.step(g.noise(g.p, 5, 5), 0.65, 0.95) * 0.7) * (0.85 + g.noise(g.p, 40, 3) * 0.3),
        g.noise(g.p, 14, 4) * 0.008 + mats.folds(g, 4, 0.02), 0.28, 0.4), wear=0.2, grime=0.5, wet=0.4, seed=seed, space='object', edge=0.02))


def pot(at, rot, seed, mat, length=0.8, r=0.17):
    """A wicker eel pot lying on its side: a closed dome at one end, a funnel pushed in at the other, hoops lashed round it."""
    z = [0.0, 0.04, 0.12, 0.22, 0.45, length - 0.15, length - 0.06, length, length - 0.03, length - 0.28, length - 0.45]
    rr = [0.0, r * 0.45, r * 0.9, r, r * 1.02, r * 0.98, r * 0.9, r * 0.62, r * 0.44, r * 0.2, 0.0]
    body = model.lathe(list(zip(rr, z)), mat, segments=28, smooth=40)
    parts = [body]
    cord = rope_mat(seed + 3, 0.3)
    for zh in (0.22, 0.45, length - 0.15):
        parts.append(model.tube([(math.cos(t) * (r * 1.03 if zh != 0.45 else r * 1.05), math.sin(t) * (r * 1.03 if zh != 0.45 else r * 1.05), zh) for t in np.linspace(0, 2 * math.pi, 18)]
                                + [(r * 1.03, 0, zh)], 0.011, cord, per=0, sides=5))
    return model.group(parts, at, rot)


@prop
def eel_traps(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=1.1, **_):
    """A stack of wicker eel pots with the funnels showing, a coil of cord, a stone to sink one, a rag of weed."""
    rng = np.random.default_rng(seed)
    n = 3 if height < 1.2 else 4
    parts = []
    base = float(rng.uniform(0, 360))
    r = 0.16
    for i in range(2):                                                                         # the bottom layer
        yaw = base + rng.normal(0, 14) + (i * 20)
        parts.append(pot((rng.normal(0, 0.03) - 0.03 * (-1) ** i, (i - 0.5) * 0.36, r * 1.02), (90, 0, yaw), seed + i, wicker(seed + i, 0.5 + 0.3 * rng.random(), 0.5, rng.uniform(0, 0.15)),
                         rng.uniform(0.72, 0.86), r))
    if n >= 3:
        parts.append(pot((rng.normal(0, 0.04), 0.0, r * 2.4), (90, 0, base + rng.normal(0, 12)), seed + 5, wicker(seed + 5, 0.6, 0.5, 0.1), 0.82, r))
    if n >= 4:
        parts.append(pot((rng.normal(0, 0.08), rng.normal(0, 0.06), r * 3.7), (90, 0, base + 90 + rng.normal(0, 8)), seed + 6, wicker(seed + 6, 0.7, 0.4, 0.05), 0.7, r * 0.95))
    # offset the pots so their middles, not their ends, are on the tile
    for p in parts:
        pass
    parts.append(model.group([model.tube([(math.cos(t) * (0.1 + 0.013 * k), math.sin(t) * (0.1 + 0.013 * k), 0.012 + 0.014 * k) for t in np.linspace(0, 2 * math.pi, 16)], 0.014, rope_mat(seed + 2, 0.4), per=0, sides=6)
                              for k in range(3)], (0.34, -0.28, 0.0), 0))
    parts.append(model.group([model.cylinder(0.09, 0.1, mats.concrete(crack=0.3, stain=0.6, grime=0.7, wear=0.8, wet=0.6, seed=seed, space='object'), (0, 0, 0), segments=10)], (-0.36, 0.3, 0.0), 0))
    parts.append(streamers(rng, (0.1, 0.38), 3, 0.35, weed(seed), 0.02, 0.08))
    g = model.group(parts, (*at, 0), rot)
    return g


@prop
def smoke_box(at=(0, 0), rot=0, seed=0, variant=0, **_):
    """A smoker made of old planks and burnt black: brick footing, iron straps, the lid propped crooked over the hot dark inside,
    a stovepipe with a rain cap, soot thrown across the lid."""
    rng = np.random.default_rng(seed)
    ch = char(seed)
    brick = mats.brick(coursed=False, wear=0.55, grime=0.6, seed=seed, space='object')
    parts = [model.box((0.95, 0.95, 0.09), stone(seed, 0.7, 0.6, 0.3), (0, 0, 0), bevel=0.02)]
    for sx in (-1, 1):
        for sy in (-1, 1):
            parts.append(model.box((0.2, 0.1, 0.07), brick, (sx * 0.36, sy * 0.36, 0.09), rng.normal(0, 8) + (0 if sx * sy > 0 else 90), 0.008))
    parts.append(model.box((0.78, 0.78, 1.0), ch, (0, 0, 0.16), bevel=0.012))
    inner = mats.custom('smokeinside', lambda g: Surf(shade(PAL['soot'], 1.2) * (0.6 + g.noise(g.p, 12, 4) * 0.7), 0.0, 0.25), space='object')
    parts.append(model.box((0.7, 0.7, 0.01), inner, (0, 0, 1.15), bevel=0.0))
    for k in range(3):                                                                           # a hanging eel and the rack bars
        parts.append(model.box((0.7, 0.03, 0.03), ch, (0, -0.2 + 0.2 * k, 1.12), 0, 0.004))
    off = rng.uniform(0.04, 0.1)
    for k, (yy, dx, a) in enumerate(((-0.27, 0.0, 0), (-0.09, 0.0, 0), (0.09, off, rng.normal(0, 3) + 6), (0.27, 0.0, 0))):
        parts.append(model.board(0.84, 0.18, 0.035, ch, seed + k, (dx, yy, 1.17), a, 0.006))
    for z in (0.35, 0.9):
        parts.append(model.box((0.82, 0.82, 0.04), rust(seed + 2, 0.0, 0.5), (0, 0, z), bevel=0.01))
    parts.append(model.cylinder(0.075, 0.28, rust(seed + 3, 0.05, 0.5), (-0.25, -0.22, 1.18), segments=16))
    parts.append(model.cylinder(0.13, 0.03, rust(seed + 3, 0.05, 0.5), (-0.25, -0.22, 1.46), segments=18, bevel=0.01))
    parts.append(model.box((0.22, 0.014, 0.012), rust(seed + 3), (-0.25, -0.22, 1.43), 20))
    soot = mats.custom('sootfan', lambda g: Surf(shade(PAL['soot'], 0.9) * (0.7 + g.noise(g.p, 20, 3) * 0.5), 0.0, 0.1), space='object')
    parts.append(model.cylinder(0.2, 0.003, soot, (-0.25, -0.22, 1.208), segments=24, bevel=0.0008))
    parts.append(model.box((0.1, 0.06, 0.05), rust(seed + 4, 0.0, 0.7), (0.43, 0.0, 0.55), bevel=0.008))                         # the door latch
    parts.append(model.group([model.tube([(0.0, 0.0, 0.0), (0.12, -0.05, 0.0), (0.2, 0.05, 0.0)], 0.014, rope_mat(seed), per=0, sides=6)], (0.45, 0.3, 0.012), 0))
    return model.group(parts, (*at, 0), rot)


@prop
def smoke_rack(at=(0, 0), rot=0, seed=0, variant=0, w=3.0, h=1.0, **_):
    """Two pole frames carrying rails, and over every rail a curtain of split eels, brown, glistening, some gone, a few blown off on the ground."""
    rng = np.random.default_rng(seed)
    pole = wood(seed, 0.6, 0.9, 0.9)
    parts = []
    L = w - 0.3
    for sx in (-1, 1):
        x = sx * L / 2
        for sy in (-1, 1):
            lean = rng.normal(0, 0.03)
            parts.append(model.tube([(x + lean, sy * 0.38, 0.0), (x * 0.99 + lean, sy * 0.22, 1.35), (x + lean * 2, sy * 0.1, 1.55)], 0.04, pole, per=0, sides=7))
        parts.append(model.tube([(x, -0.38, 0.5), (x + rng.normal(0, 0.03), 0.38, 0.52)], 0.025, pole, per=0, sides=6))
    for k, (y, z) in enumerate(((-0.2, 1.3), (0.2, 1.3), (0.0, 1.5))):
        parts.append(model.tube([(-L / 2 - 0.12, y + rng.normal(0, 0.01), z), (0.0, y, z + rng.normal(0, 0.02)), (L / 2 + 0.12, y + rng.normal(0, 0.01), z)], 0.024, pole, per=6, sides=7))
    skin = eel_skin_mat(seed)
    curt = smoked_mat(seed)
    for k, (y, z) in enumerate(((-0.2, 1.3), (0.2, 1.3), (0.0, 1.5))):
        ph = rng.uniform(0, 6.28)

        def curtain(x, yy, z=z, y=y, ph=ph):
            d = yy - y
            hang = np.where(np.abs(d) < 0.03, 0.04, 0.04 - (np.abs(d) - 0.03) * 3.2)
            return z + hang + 0.012 * np.sin(x * 2 * math.pi / 0.062 + ph + yy * 12) * (np.abs(d) > 0.03)

        def inside(x, yy, y=y, k=k):
            gap = fields.noise(x, yy * 0, 1.7, 3, seed + k) < 0.3 + 0.12 * (np.abs(x) > L / 2 - 0.3)
            ragged = np.abs(yy - y) < 0.2 + (fields.noise(x * 9, yy * 0, 3, 3, seed + k + 9) - 0.5) * 0.16 - 0.04 * ((x * 5) % 1.0)
            return ragged & ~gap
        parts.append(model.grid((L - 0.1, 0.52), lambda x, yy, f=curtain, y=y: f(x, yy + y), curt, 48, (0, y, 0), smooth=45,
                                inside=lambda x, yy, f=inside, y=y: f(x, yy + y)))
    for _ in range(5):                                                                        # fallen eels
        x, y = rng.uniform(-L / 2, L / 2), rng.choice([-1, 1]) * rng.uniform(0.35, 0.55)
        pts = [(x + i * 0.07, y + 0.05 * math.sin(i * 1.3 + x), 0.02) for i in range(7)]
        parts.append(model.loft(pts, [(0.012, 0.02)] * 7, skin, 6))
    parts.append(model.group([model.box((0.5, 0.35, 0.18), char(seed + 6), (0, 0, 0), 0, 0.02)], (0.2, 0.3 if False else -0.58, 0.0), 0))  # the fire bucket
    return model.group(parts, (*at, 0), rot)


@prop
def eel_tank(at=(0, 0), rot=0, seed=0, variant=0, **_):
    """A lead-lined tank with a tarred timber frame, the lid half slid off and the water inside black and moving, with eels in it."""
    rng = np.random.default_rng(seed)
    tarw = tar(seed, 0.6, 0.4)
    pb = lead(seed)
    parts = []
    W, D, H = 1.92, 0.92, 0.82
    parts.append(model.box((W, D, H), tarw, (0, 0, 0), bevel=0.02))
    for sx in (-1, 1):
        parts.append(model.box((0.1, D + 0.04, 0.04), rust(seed + 1, 0.0, 0.4), (sx * W * 0.3, 0, H * 0.45), bevel=0.01))
    for sy in (-1, 1):                                                                        # the lead rim: a rolled lip round the opening
        parts.append(model.box((W, 0.1, 0.04), pb, (0, sy * (D / 2 - 0.05), H), bevel=0.012))
    for sx in (-1, 1):
        parts.append(model.box((0.1, D - 0.2, 0.04), pb, (sx * (W / 2 - 0.05), 0, H), bevel=0.012))
    wat = water(seed, 0.3, 0.55)
    inner = (W - 0.22, D - 0.22)
    pool = model.grid(inner, lambda x, y: H - 0.02 + 0.006 * np.sin(x * 14 + y * 9) * 0.0 + (fields.noise(x, y, 8, 2, seed) - 0.5) * 0.006, wat, 40, (0, 0, 0), smooth=60)
    parts.append(pool)
    skin = eel_skin_mat(seed + 3)
    for k in range(5):
        x0, y0 = rng.uniform(-0.55, 0.55), rng.uniform(-0.2, 0.2)
        a = rng.uniform(0, 6.28)
        pts = []
        for i in range(10):
            a += rng.normal(0, 0.55)
            pts.append((x0 + i * 0.1 * math.cos(a) * 0.0 + 0.09 * i * math.cos(a) * 0.5, y0 + 0.09 * i * math.sin(a) * 0.5, H - 0.03))
            x0, y0 = pts[-1][0] if abs(pts[-1][0]) < 0.8 else 0.0, pts[-1][1] if abs(pts[-1][1]) < 0.3 else 0.0
        parts.append(model.loft(pts, [(0.014, 0.022)] * len(pts), skin, 6))
    lid = wood(seed + 5, 0.7, 0.9, 0.9)
    for k in range(3):                                                                         # the lid, pushed to one end
        parts.append(model.board(D + 0.08, 0.26, 0.035, lid, seed + k, (W / 2 - 0.2 - 0.27 * k + rng.normal(0, 0.01), rng.normal(0, 0.03), H + 0.05), 90 + rng.normal(0, 2.5), 0.005))
    parts.append(model.cylinder(0.08, 0.1, stone(seed, 0.6, 0.5, 0.6), (W / 2 - 0.2, 0.1, H + 0.085), segments=10))
    hoop = model.tube([(-0.3, -0.5, H + 0.02), (-0.25, -0.35, H + 0.2), (0.0, -0.2, H + 0.25), (0.25, -0.15, H + 0.18)], 0.012, rust(seed + 2, 0.1), per=0, sides=6)
    parts.append(hoop)                                                                        # the dip net on the rim
    parts.append(model.grid((0.26, 0.26), lambda x, y: H + 0.17 - 0.08 * ((x / 0.13) ** 2 + (y / 0.13) ** 2), net_mat(seed), 36, (0.27, -0.13, 0), smooth=60,
                            inside=lambda x, y: x * x + y * y < 0.0169))
    for _ in range(5):                                                                         # drips down the tarred side
        parts.append(model.box((rng.uniform(0.05, 0.1), rng.uniform(0.18, 0.4), 0.003), wat, (rng.uniform(-W / 2, W / 2), -D / 2 - 0.22, 0.003), 0, 0.001, 1))
    return model.group(parts, (*at, 0), rot)


@prop
def tar_pot(at=(0, 0), rot=0, seed=0, variant=0, **_):
    """A cast-iron cauldron of boiling tar on three bricks over a dead fire, a tar brush across the rim, a tin of it beside, black drips."""
    rng = np.random.default_rng(seed)
    iron_m = rust(seed, 0.05, 0.4)
    brick = mats.brick(coursed=False, wear=0.55, grime=0.7, seed=seed, space='object')
    parts = []
    ash = mats.custom('ash', lambda g: Surf(g.mix(shade(PAL['soot'], 1.1), shade(PAL['pewter'], 0.4), g.noise(g.p, 15, 4)), g.noise(g.p, 30, 3) * 0.01, 0.1), grime=0.2, space='object')
    parts.append(model.cylinder(0.45, 0.025, ash, (0, 0, 0), segments=24, bevel=0.01))
    for k in range(3):
        a = k * 2.094 + rng.normal(0, 0.3)
        parts.append(model.box((0.24, 0.11, 0.18), brick, (math.cos(a) * 0.27, math.sin(a) * 0.27, 0.02), math.degrees(a) + 90 + rng.normal(0, 8), 0.01))
        parts.append(model.box((0.22, 0.1, 0.07), brick, (math.cos(a) * 0.27, math.sin(a) * 0.27, 0.2), math.degrees(a) + 90 + rng.normal(0, 10), 0.01))
    prof = [(0, 0.2), (0.15, 0.2), (0.28, 0.32), (0.34, 0.5), (0.34, 0.62), (0.37, 0.64), (0.36, 0.665), (0.33, 0.655), (0.3, 0.64), (0.3, 0.52), (0.0, 0.5)]
    parts.append(model.lathe(prof, iron_m, segments=36, smooth=40))
    tarb = mats.custom('boiltar', lambda g: Surf(g.mix(shade(PAL['soot'], 0.9), shade(PAL['soot'], 1.8), g.noise(g.p, 14, 4)) * 1.0, g.noise(g.p, 25, 3) * 0.004, 0.95), space='object')
    parts.append(model.cylinder(0.3, 0.01, tarb, (0, 0, 0.57), segments=32, bevel=0.002))
    for _ in range(4):                                                                         # bubbles
        parts.append(model.cylinder(rng.uniform(0.02, 0.04), 0.012, tarb, (rng.uniform(-0.2, 0.2), rng.uniform(-0.2, 0.2), 0.575), segments=10, bevel=0.005))
    parts.append(model.tube([(-0.36, 0, 0.58), (-0.33, 0, 0.85), (0.0, 0, 0.95), (0.33, 0, 0.85), (0.36, 0, 0.58)], 0.014, iron_m, per=8, sides=6))     # the bail
    stick = wood(seed + 2, 0.8, 0.8, 0.9)
    parts.append(model.group([model.tube([(-0.4, 0, 0.0), (0.7, 0, 0.0)], 0.018, stick, per=0, sides=7),
                              model.box((0.2, 0.1, 0.045), tar(seed + 3, 0.1, 0.1), (0.7, 0, -0.022), bevel=0.01)], (0.26, 0.55, 0.05), 20 + rng.normal(0, 8)))
    tin = mats.painted_steel(color='steel', rust=0.6, fade=0.5, wear=0.6, grime=0.8, seed=seed, space='object')
    parts.append(model.cylinder(0.1, 0.17, tin, (-0.55, -0.35, 0.0), segments=18))
    parts.append(model.cylinder(0.082, 0.005, tarb, (-0.55, -0.35, 0.168), segments=18, bevel=0.001))
    blob = tar(seed + 4, 0.0, 0.0)
    for _ in range(6):
        parts.append(model.cylinder(rng.uniform(0.04, 0.14), 0.006, tarb, (rng.normal(0.3, 0.25), rng.normal(0.3, 0.22), 0.0), segments=14, bevel=0.002))
    for k in range(3):                                                                         # drips running down the pot
        a = rng.uniform(0, 6.28)
        parts.append(model.box((0.03, 0.18, 0.004), tarb, (math.cos(a) * 0.43, math.sin(a) * 0.43, 0.004), math.degrees(a), 0.001, 1))
    return model.group(parts, (*at, 0), rot)


@prop
def eel_skins(at=(0, 0), rot=0, seed=0, variant=0, **_):
    """Flat: a pile of stripped eel skins laid out to dry on a scrap of sacking, long dark ribbons, a knife."""
    rng = np.random.default_rng(seed)
    sk = eel_skin_mat(seed)
    sack = mats.canvas(wear=0.7, grime=0.8, wet=0.4, seed=seed, space='object')
    parts = [model.grid((1.05, 0.65), lambda x, y: 0.006 + model.crumple(x, y, 5, 0.01, seed), sack, 30, (0, 0, 0), smooth=70,
                        inside=lambda x, y: (x / 0.52) ** 4 + (y / 0.32) ** 4 < 1.0 - 0.3 * fields.noise(x, y, 4, 2, seed + 2))]
    for k in range(16):
        x, y = rng.uniform(-0.4, 0.3), rng.uniform(-0.25, 0.25)
        a = rng.normal(0, 0.5)
        pts = []
        for i in range(9):
            pts.append((x, y, 0.012 + 0.003 * k + 0.004 * math.sin(i)))
            a += rng.normal(0, 0.3)
            x, y = x + math.cos(a) * 0.1, y + math.sin(a) * 0.1
        parts.append(model.loft(pts, [(0.004, 0.022)] * len(pts), sk, 6))
    parts.append(model.box((0.22, 0.03, 0.01), rust(seed + 1, 0.1, 0.5), (0.3, -0.24, 0.0), 24, 0.004))
    parts.append(model.box((0.12, 0.03, 0.02), wood(seed + 2, 0.6, 0.8, 0.8), (0.42, -0.2, 0.0), 24, 0.006))
    return model.group(parts, (*at, 0), rot)


def net_curtain(L, hang, seed, y, z, ropemat, nm, float_every=0.5):
    """A net thrown over a rail: a lattice sheet that rides the rail and falls away both sides, ragged along its lower edge."""
    def curtain(x, yy):
        d = np.abs(yy - y)
        sag = 0.06 * np.sin(x * 1.3 + seed) + (fields.noise(x, yy * 0, 2, 3, seed) - 0.5) * 0.12
        return z + 0.03 - np.maximum(d - 0.025, 0) * 3.2 - np.maximum(0, d - 0.025) ** 2 * 1.4 + sag * 0.0 + model.crumple(x, yy, 7, 0.02, seed)

    def mesh(x, yy):
        u, v = (x + yy * 0.8) / 0.095, (x - yy * 0.8) / 0.095
        edge = np.abs(yy - y) < hang * (0.62 + (fields.noise(x * 1.0, yy * 0 + 3, 4.0, 3, seed + 1) - 0.4) * 0.5 - 0.1 * np.sin(x * 2.1 + seed))
        tear = (fields.noise(x * 1.0, yy, 2.6, 3, seed + 6) > 0.72) & (np.abs(yy - y) > 0.05)
        return edge & ~tear
    return model.grid((L, 1.1), lambda x, yy: curtain(x, yy + y), nm, 70, (0, y, 0), smooth=45, inside=lambda x, yy: mesh(x, yy + y))


@prop
def net_rack(at=(0, 0), rot=0, seed=0, variant=0, w=5.0, h=1.0, height=0.2, **_):
    """A drying fence of crooked posts and rails with nets hung and thrown over it, floats along the head rope, lead sinkers, tears. Real height 1.8 m."""
    rng = np.random.default_rng(seed)
    pole = wood(seed, 0.5, 0.9, 0.85, 'silt')
    nm = net_mat(seed)
    parts = []
    n = max(3, round(w / 1.6) + 1)
    xs = np.linspace(-w / 2 + 0.15, w / 2 - 0.15, n) + rng.normal(0, 0.12, n)
    for i, x in enumerate(xs):
        y = rng.normal(0, 0.05)
        top = rng.uniform(1.65, 1.95)
        lean = rng.normal(0, 0.04)
        parts.append(model.tube([(x, y, 0.0), (x + lean * 0.5, y + lean, top * 0.6), (x + lean, y + lean * 2, top)], 0.075, pole, per=0, sides=7))
        parts.append(model.tube([(x + lean, y + lean * 2, top - 0.1), (x + lean + 0.1, y + lean * 2 + 0.12, top + 0.02)], 0.025, pole, per=0, sides=6))      # the fork
        parts.append(model.box((0.28, 0.28, 0.03), mats.concrete(crack=0.5, stain=0.7, grime=0.6, wear=0.7, wet=0.4, seed=seed + i, space='object'), (x, y, 0.0), bevel=0.01))
        parts.append(model.cylinder(0.12, 0.04, mats.silt(wet=0.7, seed=seed + i, space='object'), (x, y, 0.0), segments=12))
    heads = (1.62, 1.5)
    ys = (-0.12, 0.12)
    for k, (z, y) in enumerate(zip(heads, ys)):
        z0 = z + rng.normal(0, 0.03)
        parts.append(model.tube([(xs[0] - 0.1, y, z0 + 0.05), (0, y + rng.normal(0, 0.02), z0 - 0.04 * (k == 0)), (xs[-1] + 0.1, y, z0 + 0.02)], 0.022, pole, per=6, sides=6))
    a, b = xs[0] + 0.1, xs[-1] - 0.1
    parts.append(net_curtain(b - a, 0.7, seed, 0.12, 1.5, None, nm))
    parts[-1].location.x = (a + b) / 2
    parts.append(net_curtain((b - a) * 0.55, 0.6, seed + 3, -0.12, 1.62, None, nm))
    parts[-1].location.x = a + (b - a) * 0.3 + rng.normal(0, 0.1)
    fm = float_mat(seed)
    for x in np.arange(a + 0.2, b, 0.42):
        parts.append(model.cylinder(0.04, 0.12, fm, (x + rng.normal(0, 0.03), 0.12 + rng.normal(0, 0.03), 1.5), rng.uniform(0, 80), segments=10))
    leadm = lead(seed)
    for x in rng.uniform(a, b, 6):
        parts.append(model.cylinder(0.02, 0.05, leadm, (x, 0.12 + rng.uniform(-0.36, 0.36), 1.3), segments=8))
    for _ in range(3):
        x = rng.uniform(a, b)
        parts += net_heap(rng, (0.55, 0.4), seed + int(x * 10), (x, rng.choice([-1, 1]) * 0.55, 0.0), rng.uniform(0, 360), 0.08, 1)      # net that fell off
    return model.group(parts, (*at, 0), rot)


# -- the ferry ---------------------------------------------------------------------------------------------------------------


def deck_mat(seed, wet=0.6, wear=0.9, grime=0.9, axis='y', board=0.2):
    return mats.planks(board=board, axis=axis, color='silt', wear=wear, grime=grime, wet=wet, seed=seed, space='object', edge=0.01)


def ramp(L, W, seed, mat, torn=0.0):
    """A hinged car ramp: boards across, two runners underneath, a lifting chain eye on each side. Built from the hinge out along +x."""
    rng = np.random.default_rng(seed)
    nb = int(L / 0.2)
    parts = []
    for i in range(nb):
        if rng.random() < torn:
            continue
        parts.append(model.box((0.19, W, 0.06), wood(seed + i, 0.7, 0.9, 0.9, 'silt', 'y'), (0.1 + i * 0.2, rng.normal(0, 0.015), 0.0), rng.normal(0, 0.8), 0.006))
    for sy in (-1, 1):
        parts.append(model.box((L, 0.12, 0.14), rust(seed + 3, 0.0, 0.5), (L / 2, sy * (W / 2 - 0.08), -0.1), 0, 0.01))
        parts.append(model.box((0.12, 0.12, 0.1), rust(seed + 4, 0.0, 0.5), (L - 0.08, sy * (W / 2 - 0.08), 0.02), 0, 0.01))
    parts.append(model.box((0.1, W, 0.08), rust(seed + 5, 0.0, 0.4), (0.0, 0, 0.0), 0, 0.01))
    return model.group(parts, (0, 0, 0), 0)


@prop
def ferry(at=(0, 0), rot=0, seed=0, variant=0, w=9.0, h=5.0, **_):
    """The beached chain ferry, the biggest model on the map. Long axis along +x: a plank car deck some boards of which have rotted
    through, a hull of rusted plate with holes in it, bulwarks, a raised ramp at -x and a dropped one at +x, the wheelhouse with its
    flat roof peeled back and the skylight smashed, the chain drum, the chain itself running off into the mud at both ends, a tarp
    over crates, rope, bollards, a weed line round the waterline and a slight list. 9 x 5 m."""
    rng = np.random.default_rng(seed)
    HL, HW, DZ = 6.2, 4.3, 0.8
    parts = []
    # the mud it lies in
    parts.append(mud((9.3, 5.3), seed + 9, 0.14, 40))
    plate = iron('bottle', seed, 0.8, 0.9, 0.7, 0.8, 0.3)
    plate_b = iron('bottle', seed + 7, 0.6, 0.8, 0.6, 0.9, 0.25)
    bare = rust(seed + 2, 0.0, 0.6)
    dark = _keyed('ferryhold', lambda: mats.custom('ferryhold', lambda g: Surf(shade(PAL['soot'], 1.0) * (0.6 + g.noise(g.p, 6, 4) * 0.6), 0.0, 0.45), grime=0.5, wet=0.8, seed=seed, space='object'))
    # the hold: dark water under the deck with the cross beams showing
    parts.append(model.grid((HL - 0.2, HW - 0.2), lambda x, y: 0.2 + (fields.noise(x, y, 3, 2, seed) - 0.5) * 0.02, water(seed, 0.5, 0.5), 28, (0, 0, 0)))
    for i in range(7):
        x = -2.7 + i * 0.9
        parts.append(model.box((0.18, HW - 0.3, 0.2), wood(seed + i, 0.9, 0.9, 0.9, 'silt', 'y'), (x + rng.normal(0, 0.02), 0, DZ - 0.28), 0, 0.012))
    # the deck: boards across the hull, missing in runs where the water got at them
    dm = deck_mat(seed)
    nb = int(round(HL / 0.2))

    def deck_z(x, y):
        return DZ + (fields.noise(x, y, 5, 3, seed + 4) - 0.5) * 0.04 - (np.abs(y) > 1.9) * 0.0 + 0.012 * np.sin(np.floor((x + HL / 2) / 0.2) * 7.3)

    def deck_in(x, y):
        bi = np.floor((x + HL / 2) / 0.2 + 1e-6)
        rr = (np.sin(bi * 12.9898 + seed * 3.7) * 43758.5453) % 1.0
        rr2 = (np.sin(bi * 78.233 + seed * 1.3) * 12345.678) % 1.0
        gone = (fields.noise(x * 0.2 + rr * 8, y, 1.0, 3, seed + 11) > 0.72 - 0.15 * rr2) & (rr > 0.45)
        left = (x > -0.4 - 0.2 * rr2) & (x < 0.5) & (y > -1.0)                                  # the drum pit keeps its boards off
        return ~gone | left
    parts.append(model.grid((HL, HW - 0.35), deck_z, dm, 5, (0, 0, 0), smooth=30, inside=deck_in))
    # hull plate and bulwark
    for sy in (-1, 1):
        x = -HL / 2
        i = 0
        while x < HL / 2 - 0.05:
            ln = min(rng.uniform(0.9, 1.5), HL / 2 - x)
            top = 1.35 + rng.normal(0, 0.03) if rng.random() > 0.22 else rng.uniform(0.7, 1.0)
            if rng.random() < 0.1:
                top = 0.35
            m = plate if rng.random() < 0.7 else plate_b
            parts.append(model.box((ln - 0.015, 0.11, top), m, (x + ln / 2, sy * (HW / 2 - 0.05) + rng.normal(0, 0.012), 0.0), rng.normal(0, 0.5), 0.012))
            if top > 1.1:                                                                       # the rolled top edge
                parts.append(model.box((ln - 0.015, 0.2, 0.06), bare, (x + ln / 2, sy * (HW / 2 - 0.1), top), 0, 0.02))
            x += ln
            i += 1
        parts.append(model.nails([(xx, sy * (HW / 2 - 0.1)) for xx in np.arange(-HL / 2 + 0.2, HL / 2, 0.22)], rust(seed + 9, 0.0, 0.5), 0.018, 1.41))
        parts.append(model.box((HL, 0.1, 0.14), bare, (0, sy * (HW / 2 - 0.22), DZ - 0.12), 0, 0.01))        # deck stringer
    for sx in (-1, 1):                                                                           # the end bulkheads, low, with the chain gap
        for sy in (-1, 1):
            parts.append(model.box((0.12, HW / 2 - 0.55, 0.55), plate, (sx * (HL / 2 - 0.05), sy * (HW / 4 + 0.28), 0.0), 0, 0.012))
    # holes through the plate: dark patches with torn lips
    for sy in (-1, 1):
        for _ in range(2):
            hx = rng.uniform(-2.6, 2.6)
            parts.append(model.box((rng.uniform(0.3, 0.6), 0.02, rng.uniform(0.2, 0.35)), dark, (hx, sy * (HW / 2 + 0.002), rng.uniform(0.25, 0.7)), rng.normal(0, 8), 0.0))
    # ramps
    lowered = ramp(1.4, HW - 0.6, seed + 20, None, 0.12)
    lowered.location = (HL / 2, 0, DZ)
    lowered.rotation_euler = (0, math.radians(27.0), 0)
    parts.append(lowered)
    raised = ramp(1.4, HW - 0.6, seed + 30, None, 0.05)
    raised.location = (-HL / 2, 0, DZ)
    raised.rotation_euler = (0, math.radians(64.0), math.radians(180.0))
    parts.append(raised)
    for sy in (-1, 1):                                                                           # the slack chains holding the raised ramp
        parts += chain_path([(-HL / 2 - 0.25, sy * (HW / 2 - 0.5), 1.8), (-HL / 2 + 0.3, sy * (HW / 2 - 0.45), 1.3), (-HL / 2 + 0.4, sy * (HW / 2 - 0.5), 1.45)], 0.1, bare, seed, 0.011)
    # the wheelhouse
    wx0, wx1, wy0, wy1 = -2.55, -0.2, 0.55, 2.0
    wall_h = 1.9
    wc = painted('bottle', seed + 40, 0.9, 0.9, 0.4, 0.6, 0.55)
    cx, cy, ww, wd = (wx0 + wx1) / 2, (wy0 + wy1) / 2, wx1 - wx0, wy1 - wy0
    t = 0.09
    walls = [((ww, t), (cx, wy0 + t / 2), wall_h, None), ((ww, t), (cx, wy1 - t / 2), wall_h, None),
             ((t, wd - 2 * t), (wx0 + t / 2, cy), wall_h, None), ((t, wd - 2 * t), (wx1 - t / 2, cy), wall_h, None)]
    for (sz, pos, hh, _) in walls:
        parts.append(model.box((sz[0], sz[1], hh), wc, (pos[0], pos[1], DZ), 0, 0.012))
    # a dark door and the broken window on the side you see, as black quads on the wall tops are invisible from above, so show the roof
    roof_z = DZ + wall_h + 0.05
    sky = (cx + 0.35, cy - 0.1, 0.9, 0.62)                                                      # centre x, y, size x, y

    def roof_z_fn(x, y):
        return roof_z + 0.05 * (1 - ((x / (ww / 2 + 0.2)) ** 2)) * 0.0 - 0.05 * np.exp(-(((x - 0.1) / 0.8) ** 2 + ((y) / 0.5) ** 2)) + (fields.noise(x, y, 3, 3, seed + 41) - 0.5) * 0.03

    def roof_in(x, y):
        xx, yy = x + cx, y + cy
        hole = (np.abs(xx - sky[0]) < sky[2] / 2) & (np.abs(yy - sky[1]) < sky[3] / 2)
        peel = (xx - (wx1 + 0.15) > -0.0) & False
        corner = ((xx - wx0 - 0.15) + (yy - wy1 + 0.15) * 0.0 < 0.55 - 0.9 * np.maximum(0, (yy - (wy1 - 0.9)))) & (yy > wy1 - 0.9) & (xx < wx0 + 0.75)
        edge = fields.noise(xx * 1.0, yy, 5, 3, seed + 43) > 0.9
        return ~hole & ~corner & ~edge
    rm = _keyed(f'ferryroof|{seed}', lambda: mats.custom('ferryroof', lambda g: Surf(
        g.mix(shade(PAL['tarmac'], 0.8), shade(PAL['pewter'], 0.45), g.step(g.noise(g.p, 3, 5), 0.55, 0.9) * 0.55) * (0.75 + g.noise(g.p, 26, 3) * 0.5)
        + g.step(g.noise(g.p, 9, 4), 0.62, 0.9) * 0.0, g.noise(g.p, 24, 3) * 0.006 - g.step((g.local.y * 1.5).frac(), 0.9, 0.97) * 0.006, 0.42, under=shade(PAL['rust_dark'], 0.6)), grime=0.5, wet=0.5, seed=seed, space='object'))
    parts.append(model.grid((ww + 0.45, wd + 0.45), lambda x, y: roof_z_fn(x + cx, y + cy), rm, 20, (cx, cy, 0), inside=roof_in))
    for sy in (-1, 1):                                                                           # the upstand round the roof
        parts.append(model.box((ww + 0.4, 0.07, 0.12), bare, (cx, cy + sy * (wd / 2 + 0.2), roof_z), 0, 0.012))
    parts.append(model.box((0.07, wd + 0.4, 0.12), bare, (wx1 + 0.2, cy, roof_z), 0, 0.012))
    # inside the peeled corner and the skylight: dark room, rafters
    parts.append(model.box((ww, wd, 0.02), dark, (cx, cy, roof_z - 0.3), 0, 0.0))
    for k in range(5):
        parts.append(model.box((0.07, wd + 0.2, 0.1), wood(seed + k, 0.8, 0.9, 0.9, 'silt', 'y'), (wx0 + 0.3 + k * 0.5, cy, roof_z - 0.12), 0, 0.01))
    gl = mats.glass(dirt=0.6, seed=seed, space='object') if hasattr(mats, 'glass') else None
    gm = _keyed('ferryglass', lambda: mats.custom('ferryglass', lambda g: Surf(g.mix(shade(PAL['eel'], 0.7), shade(PAL['pewter'], 0.55), g.noise(g.p, 3, 4)), 0.0, 0.1, 0.0), grime=0.1, wet=0.3, seed=seed, space='object'))
    for poly in model.shatter((sky[0] - sky[2] / 2 - 0.1, sky[1] - sky[3] / 2 - 0.1, sky[0] + sky[2] / 2 + 0.1, sky[1] + sky[3] / 2 + 0.1), 11, seed + 3, 0.03)[:8]:
        c = np.mean(poly, axis=0)
        if rng.random() < 0.55:
            parts.append(model.slab([(p[0], p[1]) for p in poly], gm, roof_z + 0.0, roof_z + 0.012, 0.002))
        else:
            parts.append(model.slab([(p[0], p[1]) for p in poly], gm, roof_z - 0.25, roof_z - 0.24, 0.002))
    parts.append(model.cylinder(0.075, 0.9, bare, (wx1 - 0.35, wy0 + 0.35, roof_z), segments=14))                # the stovepipe
    parts.append(model.cylinder(0.13, 0.04, bare, (wx1 - 0.35, wy0 + 0.35, roof_z + 0.88), segments=16))
    # the chain drum, the gear and the hand wheel
    drum = rust(seed + 50, 0.0, 0.7)
    for sy in (-1, 1):
        d = model.cylinder(0.3, 0.12, drum, (0.15, sy * 0.28, DZ + 0.36), 0, segments=28, bevel=0.01)
        d.rotation_euler = (math.radians(90), 0, 0)
        parts.append(d)
    ax = model.cylinder(0.06, 0.95, bare, (0.15, 0, DZ + 0.36), segments=12)
    ax.rotation_euler = (math.radians(90), 0, 0)
    ax.location = (0.15, -0.475, DZ + 0.36)
    parts.append(ax)
    gear = model.cylinder(0.45, 0.06, iron('painted' if False else 'bottle', seed + 52, 0.7, 0.8), (0.15, 0.62, DZ + 0.36), segments=40, bevel=0.01)
    gear.rotation_euler = (math.radians(90), 0, 0)
    parts.append(gear)
    parts.append(model.cylinder(0.18, 0.06, bare, (0.15, 0.66, DZ + 0.36), segments=16, bevel=0.01))
    parts[-1].rotation_euler = (math.radians(90), 0, 0)
    for sy in (-1, 1):
        parts.append(model.box((0.1, 0.1, 0.8), rust(seed + 53, 0.0, 0.6), (0.15 - 0.28, sy * 0.74, DZ), 0, 0.01))     # frame legs
        parts.append(model.box((0.1, 0.1, 0.8), rust(seed + 53, 0.0, 0.6), (0.15 + 0.28, sy * 0.74, DZ), 0, 0.01))
    parts.append(model.tube([(0.15, 0.7, DZ + 0.36), (0.55, 1.05, DZ + 0.62)], 0.022, bare, per=0, sides=7))          # the hand crank
    parts.append(model.cylinder(0.03, 0.24, wood(seed, 0.2, 0.8, 0.5, 'plank', 'x'), (0.55, 1.05, DZ + 0.55), segments=8))
    # the chain, off both ends into the mud
    cm = rust(seed + 60, 0.0, 0.85)
    parts += chain_path([(-HL / 2 - 1.5, 0.35, 0.03), (-HL / 2 - 0.4, 0.15, 0.08), (-HL / 2 + 0.2, 0.0, DZ + 0.12), (-0.1, 0.0, DZ + 0.12), (0.15, 0.0, DZ + 0.66)], 0.13, cm, seed, 0.014)
    parts += chain_path([(0.15, 0.0, DZ + 0.06), (HL / 2 - 0.1, 0.0, DZ + 0.12), (HL / 2 + 0.7, -0.1, DZ - 0.55), (HL / 2 + 1.4, 0.3, 0.04), (HL / 2 + 2.0, 0.45, 0.03)], 0.13, cm, seed + 1, 0.014)
    for sx in (-1, 1):                                                                           # fairleads
        parts.append(model.box((0.3, 0.38, 0.2), rust(seed + 61, 0.0, 0.6), (sx * (HL / 2 - 0.2), 0, DZ), 0, 0.02))
    # bollards, crates, the tarp, a coil of rope
    for sx in (-1, 1):
        for sy in (-1, 1):
            parts.append(model.cylinder(0.09, 0.34, rust(seed + 62, 0.0, 0.6), (sx * (HL / 2 - 0.45), sy * (HW / 2 - 0.5), DZ), segments=14))
            parts.append(model.cylinder(0.13, 0.05, rust(seed + 62, 0.0, 0.6), (sx * (HL / 2 - 0.45), sy * (HW / 2 - 0.5), DZ + 0.32), segments=14, bevel=0.015))
    crate_w = wood(seed + 70, 0.5, 0.9, 0.9, 'silt', 'x')
    parts.append(model.box((0.95, 0.85, 0.55), crate_w, (1.95, -1.25, DZ), 6, 0.015))
    parts.append(model.box((0.7, 0.6, 0.4), crate_w, (1.9, -1.25, DZ + 0.55), 20, 0.015))
    tx, ty = 1.95, -1.25

    def under(x, y):
        a = np.where((np.abs(x + 0.05) < 0.5) & (np.abs(y) < 0.44), 0.55, 0.0)
        b = np.where((np.abs(x) < 0.36) & (np.abs(y) < 0.32), 0.95, 0.0)
        return np.maximum(a, b)
    parts.append(model.drape((1.7, 1.5), under, mats.canvas(wear=0.7, grime=0.8, wet=0.5, seed=seed, space='object'), 0.04, 3.5, 40, seed + 71, 0.16, (tx, ty, DZ), 14))
    cm_rope = rope_mat(seed, 0.7)
    for k in range(4):
        parts.append(model.tube([(math.cos(t) * (0.24 + 0.03 * k), math.sin(t) * (0.24 + 0.03 * k) * 0.9, 0.0) for t in np.linspace(0, 2 * math.pi, 18)] + [(0.24 + 0.03 * k, 0, 0)],
                                0.03, cm_rope, per=0, sides=6, at=(2.35, 1.35, DZ + 0.03 + 0.05 * k)))
    # a bucket and a gas can for the story
    parts.append(model.cylinder(0.14, 0.26, iron('bottle', seed + 80, 0.7, 0.8, 0.5, 0.8, 0.3), (-0.6, -1.5, DZ), segments=18))
    parts.append(model.cylinder(0.12, 0.004, water(seed, 0.3, 0.5), (-0.6, -1.5, DZ + 0.23), segments=18, bevel=0.001))
    # the weed line and the mud lip
    for sy in (-1, 1):
        for x in np.linspace(-HL / 2, HL / 2, 14):
            parts.append(streamers(rng, (x + rng.normal(0, 0.15), sy * (HW / 2 + 0.12)), 2, 0.6, weed(seed + int(x * 10)), 0.25, 0.08))
    for sx in (-1, 1):
        parts.append(streamers(rng, (sx * (HL / 2 + 0.4), rng.normal(0, 0.8)), 4, 0.7, weed(seed + 3), 0.1, 0.5))
    g = model.group(parts, (*at, 0), rot)
    g.rotation_euler = (math.radians(1.4), math.radians(-0.9), math.radians(rot))
    return g
