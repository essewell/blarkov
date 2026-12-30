"""Props of the Freight Quay, the railway and the Gantry Stair.

Kinds built here: freight_box, crate, quay_crane, gantry_beam, gantry_stair, gantry_leg, wagon, rail_track, buffer_stop,
sleeper_stack, signal_post, cable_spool, pallet_stack, pipe_stack, oil_tank, barrel_rack, water_tower.
freight_box and crate replace the plain ones of props.py. How a builder looks is in areas/__init__.py.
Look at them with art/map/show.py freight.

Everything is seen from straight above, so the work is in the top surface: its relief (the game lights the normals), its
stains, and what lies on it. Sides only show where they stand proud of the top.
"""
import math

import numpy as np

from lib import fields, mats, model
from lib.mats import PAL, Surf
from lib.nodes import hexc, shade

PROPS = {}

# -- shared ---------------------------------------------------------------------------------------------------------

PAINTS = {                                    # container and wagon livery, sun-bleached; saturation stays under 40%
    'red': hexc('#7A4435'), 'green': hexc('#2C5A4D'), 'blue': hexc('#3F5864'), 'ochre': hexc('#8E7A45'),
    'grey': hexc('#7C8283'), 'brown': hexc('#5E4438'), 'cream': hexc('#A8A592'), 'slate': hexc('#4A5557'),
}
LIVERY = list(PAINTS)
_labels = {}


def _label(text, size):
    """Stencil mask, made once per scene: render.reset() wipes the images, so a mask from an earlier chunk is dead."""
    k = (text, size)
    if k in _labels:
        try:
            _labels[k].img.name
        except ReferenceError:
            del _labels[k]
    if k not in _labels:
        _labels[k] = fields.label(text, size)
    return _labels[k]


def _rng(seed):
    return np.random.default_rng(int(seed) & 0x7FFFFFFF)


def _rot(a, deg=0.0):
    """Turn (x, y) pairs about the origin."""
    a, c, s = np.asarray(a, float), math.cos(math.radians(deg)), math.sin(math.radians(deg))
    return np.column_stack([a[:, 0] * c - a[:, 1] * s, a[:, 0] * s + a[:, 1] * c])


def _steel(color='steel', rust=0.5, fade=0.5, wear=0.5, grime=0.5, seed=0, wet=0.0):
    return mats.painted_steel(color=color, rust=rust, fade=fade, wear=wear, grime=grime, wet=wet, seed=seed, space='object')


def _iron(rust=0.7, seed=0, wet=0.0):
    return mats.rusted_steel(clean=1.0 - rust, wear=0.5, grime=0.5, wet=wet, seed=seed, space='object', edge=0.02)


def _tar_wood(seed=0, wet=0.2, age=0.6):
    """Creosoted timber: nearly black, shiny where wet, silvered and split where the tar has gone."""
    def build(g):
        s = mats.worn_wood.surf(g, color='plank')
        crack = g.step(g.noise(g.p * (6.0, 90.0, 40.0), 1.0, 3), 0.62, 0.8) * age
        gone = g.step(g.noise(g.warp(g.p, 3, 0.1), 2.4, 5), 0.55, 0.9) * age
        tar = g.mix(shade(PAL['soot'], 0.9), shade(PAL['rust_dark'], 0.55), g.noise(g.p, 5, 3))
        c = g.mix(s.color * 0.4, tar, 1.0 - gone * 0.8)
        c = g.mix(c, shade(PAL['soot'], 0.45), crack)
        return Surf(c, s.h * 1.3 - crack * 0.004, g.mix(0.42, 0.18, gone), under=shade(PAL['plank'], 1.1), under_gloss=0.15)
    return mats.custom('tarwood', build, wear=0.4, grime=0.4, wet=wet, seed=seed, edge=0.015)


def _weathered(seed=0, wet=0.1, grime=0.5, board=None):
    return mats.planks(board=board, wear=0.55, grime=grime, wet=wet, seed=seed, space='object') if board else \
        mats.worn_wood(wear=0.6, grime=grime, wet=wet, seed=seed, space='object')


def _dark(surf_fn, k, **kw):
    """A material with its albedo darkened: interiors that never see the sky."""
    def build(g):
        s = surf_fn(g)
        s.color = s.color * k
        s.gloss = s.gloss * 0.8
        return s
    return mats.custom('dark', build, **kw)


def _pave(w, h, seed, mat=None, z=0.004, wet=0.2):
    """A flat patch of ground colour under a prop, to hold stains and puddles. Outline ragged, so it never reads as a card."""
    mat = mat or mats.concrete(crack=0.5, stain=0.9, grime=0.6, wet=wet, seed=seed, space='world')
    return model.grid((w, h), lambda x, y: 0.0 * x + z + (fields.noise(x, y, 5, 3, seed) - 0.5) * 0.004, mat, 24, (0, 0, 0))


def _bolts(points, mat, r=0.02, z=0.0, seed=0):
    return model.nails(points, mat, r=r, z=z, seed=seed)


def _crinkle(x, y, amp, seed, scale=6.0):
    """Hammered, wrinkled sheet: shallow ridges, no flat areas."""
    return model.crumple(x, y, scale, amp, seed) - amp * 0.25


def _attr(ob, size, res, name, fn):
    """A per-vertex number on a model.grid, readable in its material with g.attr(name). Same layout as model.grid."""
    w, h = size
    nx, ny = max(2, round(w * res)) + 1, max(2, round(h * res)) + 1
    x, y = np.meshgrid(np.linspace(-w / 2, w / 2, nx), np.linspace(-h / 2, h / 2, ny))
    ob.data.attributes.new(name, 'FLOAT', 'POINT').data.foreach_set('value', np.asarray(fn(x, y), np.float32).ravel())
    return ob


# -- freight box ----------------------------------------------------------------------------------------------------

OWNERS = ('BWQ', 'R.A.', 'EEL', 'SLK', 'TIDE', 'LCK')


def _box_paint(base, patch, text, seed, rust, fade, wear, wet, ink=0.8, patch_at=None, splash=0.5):
    """Roof paint: sun-faded livery, a replaced panel in another colour, stencilled letters, gull droppings,
    rain streaks and standing water wherever the mesh has sunk (object-space z below zero)."""
    big, small = _label(text, 0.30), _label(f'N{seed % 90 + 10}', 0.16)
    px, py, pw, ph = patch_at

    def build(g):
        s = mats.painted_steel.surf(g, base, rust=rust, fade=fade)
        u, v = g.local.x, g.local.y
        c = s.color
        slab = g.step((u - px).abs() + g.noise(g.p, 21, 3) * 0.05, pw, pw - 0.015) * \
            g.step((v - py).abs() + g.noise(g.p, 25, 3) * 0.04, ph, ph - 0.015)
        pc = mats.painted_steel.surf(g, patch, rust=rust * 0.4, fade=fade * 0.5)
        c = g.mix(c, pc.color, slab)
        seam = g.step(((u - px).abs() - pw).abs(), 0.012, 0.004) * g.step((v - py).abs(), ph + 0.02, ph - 0.03)
        c = g.mix(c, shade(PAL['soot'], 0.7), seam * 0.7)
        bleach = g.step(g.noise(g.p, 0.8, 3), 0.45, 0.9) * 0.45 + g.step(g.noise(g.p, 6, 4), 0.55, 0.95) * 0.12
        c = g.mix(c, shade(PAL['chalk'], 0.55), bleach.clamp() * 0.35)
        wornink = g.step(g.noise(g.p, 11, 5, 0.65), 0.3, 0.62) * ink
        paint = (big.at(g, 0.2, 0.1, 0) + small.at(g, -1.6, -0.5, 0)).clamp() * wornink
        c = g.mix(c, shade(PAL['chalk'], 0.66), paint)
        streak = g.step(g.noise(g.p * (1.5, 14.0, 1.0), 1.0, 5, 0.7), 0.6, 0.95)
        c = g.mix(c, shade(PAL['rust_dark'], 1.1), streak * rust * 0.45)
        drop = g.step(g.cells(g.p, 2.2), 0.14, 0.05) * g.step(g.cell_id(g.p, 2.2), 1.0 - splash * 0.25, 1.02 - splash * 0.25)
        c = g.mix(c, shade(PAL['chalk'], 0.78), drop * 0.8)
        moss = g.step(g.noise(g.warp(g.p, 5, 0.08), 3.5, 5, 0.65), 0.62, 0.9) * g.step(((u / 0.17) + 0.25).frac(), 0.5, 0.0)
        c = g.mix(c, g.mix(shade(PAL['sedge'], 0.5), shade(PAL['sedge'], 0.8), g.noise(g.p, 30, 3)), moss * 0.55)
        grime = g.step(g.noise(g.p * (1.0, 1.0, 1.0), 1.7, 6), 0.5, 0.9) * 0.4
        c = g.mix(c, shade(PAL['silt'], 0.5), grime)
        c = c * (0.82 + g.noise(g.p, 0.45, 2) * 0.36)
        pool = g.step(g.attr('dent') + (g.noise(g.p, 14, 4) - 0.5) * 0.009, 0.011, 0.016)
        c = g.mix(c, shade(PAL['eel'], 0.7), pool * 0.75)
        gloss = g.mix(s.gloss, 0.96, pool)
        return Surf(c, s.h * (1.0 - pool), gloss, s.metal * (1.0 - pool), under=s.under, under_gloss=s.under_gloss)
    return mats.custom('boxpaint', build, wear=wear, grime=0.5, wet=wet, seed=seed, edge=0.025)


def _dent_depth(dents):
    def dent(x, y):
        out = 0.0 * x
        for (cx, cy, rx, ry, dp) in dents:
            out = np.maximum(out, dp * np.exp((-((x - cx) / rx) ** 2 - ((y - cy) / ry) ** 2) * 1.6))
        return out
    return dent


def _roof_z(w, h, pitch, depth, dents, seed):
    """Trapezoid corrugation across the length (ribs run along y), sagging a hair mid-span, dented where a hook or a
    dropped load has been."""
    def z(x, y):
        wave = np.clip(np.sin(x / pitch * 2 * math.pi) * 1.7, -1, 1) * depth
        sag = -0.012 * np.cos(np.clip(x / (w / 2), -1, 1) * math.pi / 2) * np.cos(np.clip(y / (h / 2), -1, 1) * math.pi / 2)
        out = wave + sag
        for (cx, cy, rx, ry, dp) in dents:
            q = ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2
            bowl = np.exp(-q * 1.6) - 0.12 * np.exp(-q * 0.4)
            out = out - dp * bowl * (1 - 0.5 * np.abs(wave / depth)) + 0.004 * _crinkle(x * 3, y * 3, 1.0, seed + 3) * np.exp(-q)
        return out
    return z


def _corner_casting(at, rot, rim, hole):
    return [model.box((0.20, 0.18, 0.06), rim, at, rot, bevel=0.02),
            model.box((0.10, 0.05, 0.02), hole, (at[0], at[1], at[2] + 0.055), rot, bevel=0.012)]


def _clamp_hook_marks(parts, rng, w, h, mat):
    for _ in range(int(rng.integers(0, 3))):                                   # a dropped strap or chain across the roof
        x = rng.uniform(-w / 2 + 0.6, w / 2 - 0.6)
        ys = h / 2 - 0.2
        parts.append(model.tube([(x, -ys, 0.1), (x + rng.normal(0, 0.3), -0.2, 0.06), (x + rng.normal(0, 0.4), 0.3, 0.05),
                                 (x + rng.normal(0, 0.3), ys, 0.1)], 0.018, mat, per=6, sides=6))


def freight_box(at=(0, 0), rot=0, seed=0, variant=0, w=5.0, h=2.0, height=2.6, stack=True, **_):
    """Container: five or more liveries, a mismatched replacement panel, stencilled number, dents holding rainwater,
    rust and gull droppings. One in thirteen has caved in."""
    rng = _rng(variant * 31 + 7)
    names = LIVERY
    base_i = (variant + variant // 7) % len(names)
    patch_i = (base_i + 1 + (variant // 13) % (len(names) - 1)) % len(names)
    base, patch = PAINTS[names[base_i]], PAINTS[names[patch_i]]
    owner = OWNERS[variant % len(OWNERS)]
    text = f'{owner} {1000 + (variant // 5) % 9000}'
    rust = 0.25 + 0.55 * rng.random()
    fade = 0.35 + 0.55 * rng.random()
    px = rng.choice([-1.5, -0.4, 0.9, 1.6]) + rng.normal(0, 0.15)
    paint = _box_paint(base, patch, text, variant % 1000, rust, fade, 0.5 + 0.3 * rng.random(), 0.45 + 0.3 * rng.random(),
                       patch_at=(px, rng.normal(0, 0.1), rng.uniform(0.35, 0.75), h / 2 + 0.2))
    rim = _steel(base, rust=min(1.0, rust + 0.25), fade=fade, wear=0.7, grime=0.6, seed=variant % 97)
    hole = mats.custom('hole', lambda g: Surf(shade(PAL['soot'], 0.55), 0.0, 0.1), space='object')
    collapsed = variant % 13 == 12
    n_dents = int(rng.integers(1, 4))
    dents = [(rng.uniform(-w / 2 + 0.7, w / 2 - 0.7), rng.uniform(-h / 2 + 0.5, h / 2 - 0.5),
              rng.uniform(0.3, 0.6), rng.uniform(0.25, 0.45), rng.uniform(0.018, 0.04)) for _ in range(n_dents)]
    parts = [model.box((w - 0.04, h - 0.04, height - 0.14), rim, (0, 0, 0.0), bevel=0.03)]
    inw, inh = w - 0.34, h - 0.26
    hole_poly, bulge_side = None, 0
    z0 = _roof_z(inw, inh, 0.17, 0.016, dents, variant)
    hole_cut = None
    if collapsed:
        cx, cw = float(rng.choice([-0.6, 0.5])), rng.uniform(1.7, 2.0)
        bulge_side = int(rng.choice([-1, 1]))
        hole_poly = (cx, cw)

        def hole_cut(x, y):
            xl = cx - cw / 2 + (fields.noise(y, 0 * y, 2.1, 3, variant) - 0.5) * 0.7
            xr = cx + cw / 2 + (fields.noise(y, 0 * y, 2.1, 3, variant + 5) - 0.5) * 0.7
            yl = inh / 2 - 0.16 - fields.noise(x, 0 * x, 1.6, 3, variant + 9) * 0.5
            return ~((x > xl) & (x < xr) & (np.abs(y) < yl))
    roof = model.grid((inw, inh), z0, paint, 40, (0, 0, height - 0.055), smooth=60, inside=hole_cut)
    _attr(roof, (inw, inh), 40, 'dent', _dent_depth(dents))
    parts.append(roof)
    for sy in (-1, 1):                                                           # top side rails
        if collapsed and sy == bulge_side:                                       # the other length is the bulged one, below
            parts.append(model.box((cx - cw * 0.95 + w / 2, 0.13, 0.09), rim, ((cx - cw * 0.95 - w / 2) / 2, sy * (h / 2 - 0.075), height - 0.12), bevel=0.02))
            parts.append(model.box((w / 2 - cx - cw * 0.95, 0.13, 0.09), rim, ((cx + cw * 0.95 + w / 2) / 2, sy * (h / 2 - 0.075), height - 0.12), bevel=0.02))
        else:
            parts.append(model.box((w, 0.13, 0.09), rim, (0, sy * (h / 2 - 0.075), height - 0.12), bevel=0.02))
    for sx in (-1, 1):                                                           # end headers
        parts.append(model.box((0.15, h - 0.2, 0.08), rim, (sx * (w / 2 - 0.085), 0, height - 0.12), bevel=0.02))
        for sy in (-1, 1):
            parts += _corner_casting((sx * (w / 2 - 0.12), sy * (h / 2 - 0.11), height - 0.1), 0, rim, hole)
    for sy in (-1, 1):                                                           # lashing rings on the rails, fork pockets
        for x in (-w / 2 + 1.0, w / 2 - 1.0):
            parts.append(model.box((0.2, 0.05, 0.03), hole, (x, sy * (h / 2 - 0.02), height - 0.09), bevel=0.006))
    for sx in (-1, 1):                                                           # door end: locking bars and hinge pins
        for k in range(4):
            parts.append(model.cylinder(0.014, 0.02, _iron(0.6, k), (sx * (w / 2 - 0.20), -0.45 + 0.3 * k, height - 0.11), segments=8))
    if collapsed:
        parts += _collapse(rng, w, h, height, hole_poly, rim, bulge_side, variant)
    else:
        _clamp_hook_marks(parts, rng, inw, inh, _iron(0.8, variant % 7))
    yaw = np.random.default_rng(variant * 13 + 5)                                  # never set down square: 1 to 3 degrees off
    if stack and not collapsed and variant % 6 == 1 and w >= 4.0:                  # a shorter one craned on top of some of them
        up = freight_box((float(yaw.uniform(-0.5, 0.5)), 0.0), float(yaw.uniform(-4, 4)), seed, variant + 3, w=w * 0.62, h=h * 0.96, height=height * 0.9, stack=False)
        up.location.z += height - 0.1
        parts.append(up)
    return model.group(parts, (*at, 0), rot + float(yaw.choice((-1, 1)) * yaw.uniform(1.0, 3.0)))


def _collapse(rng, w, h, height, hole, rim, side, seed):
    """What the hole shows: a dark floor, roof sheets hanging in from both edges, bent bows, spilled stuff, a wall bulged out."""
    cx, cw = hole
    dark = _dark(lambda g: mats.planks.surf(g, board=0.14, color='plank'), 0.42, wear=0.5, grime=0.9, wet=0.4, seed=seed % 5, space='object')
    out = [model.box((w - 0.3, h - 0.3, 0.05), dark, (0, 0, 0.12), bevel=0.01)]
    sheet = mats.corrugated(modelled=True, color=None, rust=0.7, axis='y', seed=seed % 9, wear=0.5, grime=0.8, wet=0.3, space='object')
    for k, (edge, sgn, ln, ang) in enumerate(((cx - cw / 2, 1, 0.75, 38), (cx + cw / 2, -1, 0.6, 30))):     # flaps hanging from the torn edge
        a = math.radians(ang)
        out.append(model.corrugated((ln, h - 0.9), sheet, pitch=0.17, depth=0.016, seed=seed + k,
                                    at=(edge + sgn * 0.5 * ln * math.cos(a), rng.normal(0, 0.06), height - 0.07 - 0.5 * ln * math.sin(a)),
                                    rot=(0, sgn * ang, 0)))
    for k in range(3):                                                                         # bent roof bows
        x = cx + (k - 1) * cw * 0.32 + rng.normal(0, 0.08)
        out.append(model.tube([(x, -h / 2 + 0.2, height - 0.12), (x + 0.05, -0.35, height - 0.55 - 0.3 * k),
                               (x - 0.05, 0.4, height - 0.7 + 0.25 * k), (x, h / 2 - 0.2, height - 0.12)], 0.03, _iron(0.8, k), per=6, sides=6))
    for _ in range(4):                                                                         # spilled sacks
        out.append(model.box((rng.uniform(0.3, 0.55), rng.uniform(0.25, 0.4), 0.14), mats.canvas(wear=0.7, grime=0.9, wet=0.4, seed=int(rng.integers(9)), space='object'),
                             (cx + rng.normal(0, 0.45), rng.uniform(-0.45, 0.45), 0.17), rng.uniform(0, 180), 0.04))
    xs = np.linspace(cx - cw * 0.95, cx + cw * 0.95, 14)                                       # the wall that bulged, its rail kinked out
    bulge = 0.3 * np.exp(-((xs - cx) / (cw * 0.5)) ** 2)
    out.append(model.tube([(x, side * (h / 2 - 0.075 + b), height - 0.12 - b * 0.4) for x, b in zip(xs, bulge)], 0.07, rim, per=0, sides=6))
    return out


# -- crate ----------------------------------------------------------------------------------------------------------

def _crate_paint(color, text, seed, wet, soak):
    art = _label(text, 0.11)

    def build(g):
        s = mats.planks.surf(g, board=0.16, axis='x', color='plank')
        if color is not None:
            p = mats.painted_steel.surf(g, color, rust=0.0, fade=0.85)
            chip = g.step(g.noise(g.p, 14, 5, 0.7), 0.5, 0.8) * 0.5
            s.color = g.mix(p.color * 0.85, s.color, chip)
            s.gloss = g.mix(0.32, s.gloss, chip)
        ink = g.step(g.noise(g.p, 12, 4), 0.2, 0.55)
        s.color = g.mix(s.color, shade(PAL['chalk'] if color is not None else PAL['soot'], 0.7 if color is not None else 1.0),
                        art.at(g, 0.0, 0.0, 0) * ink * 0.9)
        s.color = g.mix(s.color, shade(PAL['soot'], 0.75), g.step(g.noise(g.p, 4, 4), 0.45, 0.9) * soak)
        return s
    return mats.custom('cratepaint', build, wear=0.55, grime=0.5, wet=wet, seed=seed, edge=0.012)


def _lid_boards(rng, ww, hh, thick, z, mat, count, warp, along='x'):
    """Lid boards along x, a little uneven in height and angle, each with its own seed so every one reads as a plank."""
    out, step = [], hh / count
    for i in range(count):
        out.append(model.board(ww, step - 0.012, thick, mat, int(rng.integers(1e6)), (0, -hh / 2 + step * (i + 0.5), z + rng.uniform(0, 0.012)),
                               rng.normal(0, 0.8), warp, 0.006))
    return out


def crate(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=1.0, **_):
    """Timber crate, 1 m. 0 closed and nailed, 1 lid stove in, 2 straw coming out, 3 lashed with rope,
    4 painted and stencilled, 5 sodden and sagging."""
    v = variant % 6
    rng = _rng(seed + v * 13)
    ww, hh = max(0.5, w - 0.07), max(0.5, h - 0.07)
    color = {4: ('oxide', 'bottle', 'steel')[seed % 3]}.get(v)
    text = ('R.A. 14', 'EEL 7', 'BWQ 03', 'SLK/9', 'LCK 22', 'TIDE 6')[(seed // 7) % 6]
    lid = _crate_paint(color, text, seed + v, 0.7 if v == 5 else 0.12, 0.8 if v == 5 else 0.25)
    frame = _weathered(seed + 1, 0.55 if v == 5 else 0.1, 0.7)
    cleat = _weathered(seed + 2, 0.5 if v == 5 else 0.1, 0.8)
    iron = _iron(0.6, seed)
    zl = height - 0.05
    parts = [model.box((ww, hh, height - 0.06), frame, (0, 0, 0.03), bevel=0.012)]
    for i in range(int((height - 0.06) / 0.16)):                                  # side slats stand proud of the frame
        z = 0.03 + 0.16 * i + 0.01
        for sx, sy, lx, ly in ((0, hh / 2, ww, 0.028), (0, -hh / 2, ww, 0.028), (ww / 2, 0, 0.028, hh), (-ww / 2, 0, 0.028, hh)):
            gap = 0.018 + (0.012 if v == 5 else 0.0)
            parts.append(model.box((lx + 0.02, ly + (0.01 if lx > ly else 0), 0.145 - gap), cleat, (sx, sy, z + gap / 2), rng.normal(0, 0.4 if lx > ly else 0), 0.006))
    count = max(5, round(hh / 0.15))
    if v == 1:                                                                    # stove in: planks snapped, a hole, a splinter fan
        boards = _lid_boards(rng, ww, hh, 0.03, zl, lid, count, 0.006)
        gone = {2, 3}
        parts += [b for i, b in enumerate(boards) if i not in gone]
        for i in gone:
            y = -hh / 2 + hh / count * (i + 0.5)
            side = -1 if i == 2 else 1
            parts.append(model.board(ww * 0.42, hh / count - 0.02, 0.03, lid, seed + 40 + i, (side * ww * 0.27, y, height - 0.22), side * 38 + rng.normal(0, 4), 0.006, 0.006))
        inner = mats.custom('inside', lambda g: Surf(shade(PAL['soot'], 0.5), 0.0, 0.1), space='object')
        parts.append(model.box((ww - 0.1, hh - 0.1, 0.02), inner, (0, 0, height * 0.5), bevel=0.0))
        for k in range(5):                                                         # splinters sprung across the lid
            parts.append(model.box((rng.uniform(0.14, 0.3), 0.025, 0.012), lid, (rng.normal(0, 0.16), rng.uniform(-0.2, 0.2), zl + 0.03), rng.uniform(0, 180), 0.003))
    elif v == 2:                                                                  # lid pushed half off, straw bulging
        straw = mats.custom('straw', lambda g: Surf(g.mix(shade(PAL['sedge_dry'], 0.55), shade(PAL['sedge_dry'], 1.1), g.noise(g.p * (1.0, 40.0, 1.0), 30, 3)),
                                                    g.noise(g.p, 70, 2) * 0.01, 0.18), grime=0.4, wet=0.2, space='object', seed=seed)
        parts.append(model.grid((ww - 0.06, hh - 0.06), lambda x, y: 0.97 - 0.02 + model.crumple(x, y, 14, 0.02, seed) + 0.04 * np.maximum(0, 1 - (y / 0.2) ** 2),
                                straw, 36, (0, 0, 0), smooth=70))
        boards = _lid_boards(rng, ww, hh, 0.03, zl, lid, count, 0.005)
        keep = [b for i, b in enumerate(boards) if i < count // 2 - 1]
        parts += keep
        for i in range(count // 2 - 1, count):
            if i >= count // 2 + 1:
                b = model.board(ww, hh / count - 0.012, 0.03, lid, seed + i, (0.18, -hh / 2 + hh / count * (i + 0.5) + 0.06, zl + 0.04 + 0.02 * (i - count // 2)), 6 + rng.normal(0, 2), 0.005, 0.006)
                parts.append(b)
        for _ in range(30):                                                        # straws hanging over the lip
            y = rng.uniform(-0.06, 0.18)
            parts.append(model.tube([(rng.uniform(-ww / 2, ww / 2), y, height - 0.04), (rng.uniform(-ww / 2, ww / 2) * 1.0, y + rng.normal(0, 0.12), height + 0.02)],
                                    0.006, straw, per=0, sides=4))
    else:
        parts += _lid_boards(rng, ww, hh, 0.03, zl, lid, count, 0.004 if v != 5 else 0.011)
    if v != 1:
        for sx in (-ww * 0.33, ww * 0.33):                                         # cleats across the lid, nailed
            cl = model.box((0.07, hh + 0.02, 0.028), cleat, (sx, 0, zl + 0.03), rng.normal(0, 0.5), 0.005)
            parts.append(cl)
            nail_pts = [(sx, y) for y in np.linspace(-hh / 2 + 0.07, hh / 2 - 0.07, count)]
            parts.append(_bolts(nail_pts, iron, 0.009, zl + 0.058, seed))
    if v == 4:                                                                    # diagonal brace, banding
        parts.append(model.board(math.hypot(ww, hh) * 0.82, 0.085, 0.03, cleat, seed, (0, 0, zl + 0.06), 38, 0.003, 0.006))
        for sy in (-hh * 0.4, hh * 0.4):
            parts.append(model.box((ww + 0.02, 0.025, 0.012), iron, (0, sy, zl + 0.056), bevel=0.003))
    if v == 3:                                                                    # rope lashed over and round, knotted on top
        rope = mats.rope(wear=0.6, grime=0.8, wet=0.3, seed=seed, space='object')
        for sx in (-ww * 0.2, ww * 0.2):
            pts = [(sx, -hh / 2 - 0.015, height * 0.5), (sx, -hh / 2 - 0.015, height + 0.005), (sx + rng.normal(0, 0.012), 0.0, height + 0.02),
                   (sx, hh / 2 + 0.015, height + 0.005), (sx, hh / 2 + 0.015, height * 0.5)]
            parts.append(model.rope(pts, 0.016, rope, strands=3, per=6, sides=6))
        parts.append(model.rope([(-ww / 2 - 0.015, ww * 0.0, height - 0.12), (0, -hh / 2 - 0.02, height - 0.12), (ww / 2 + 0.015, 0, height - 0.12), (0, hh / 2 + 0.02, height - 0.12), (-ww / 2 - 0.015, 0, height - 0.12)], 0.016, rope, per=6, sides=6))
        for k in range(2):
            parts.append(model.tube([(0.0, 0.0, height + 0.025), (rng.uniform(0.07, 0.2) * (1 - 2 * k), rng.uniform(0.08, 0.2), height + 0.025 + 0.01 * k)], 0.015, rope, per=0, sides=5))
    if v == 5:                                                                    # waterlogged: a sagged lid with water standing in the low
        pass
    return model.group(parts, (*at, 0), rot)



# -- railway ----------------------------------------------------------------------------------------------------------

WAGON_H = 2.4
GAUGE = 1.1                                    # a narrow line: sleepers are 1.9 m so a van fits the 2 m footprint
SLEEPERS = 12                                  # 8 m / 12 = 0.667 m, so the pitch carries over the joint between two lengths


def _rail_mats(rust, seed):
    head = mats.gunmetal(wear=0.5, grime=0.25, seed=seed, space='object', edge=0.012)
    foot = mats.rusted_steel(clean=1.0 - rust, wear=0.3, grime=0.6, seed=seed, space='object', edge=0.01)
    return head, foot


def rail_track(at=(0, 0), rot=0, seed=0, variant=0, w=8.0, h=1.6, **_):
    """8 m of track: tarred sleepers 0.667 m apart (twelve, so lengths join), spiked tie plates, worn rails with a bolted
    joint at the east end, ballast with a ragged shoulder. variant 1 is the siding: more rust, weeds, wet cribs."""
    rng = _rng(seed)
    siding = variant == 1
    rust = 0.75 if siding else 0.45
    head_m, foot_m = _rail_mats(rust, seed % 11)
    ballast = mats.gravel(size=0.05, grime=0.6, wet=0.5 if siding else 0.25, seed=3, space='world')
    ox = at[0]

    def shoulder(x, y):
        return np.abs(y) < 1.0 + 0.15 * (fields.noise(x + ox, y * 0, 1.6, 3, 5) - 0.5) * 2.0
    bed = model.grid((w + 0.02, 2.4), lambda x, y: 0.045 * (1 - np.clip((np.abs(y) - 0.7) / 0.5, 0, 1) ** 1.5) + (fields.noise(x + ox, y, 9, 3, 2) - 0.5) * 0.02,
                     ballast, 22, (0, 0, 0), smooth=70, inside=shoulder)
    parts = [bed]
    stones = model.points_in((-w / 2, -1.25, w / 2, 1.25), 55, lambda x, y: np.clip((np.abs(y) - 0.85) * 3, 0, 1) * (np.abs(y) < 1.25), seed)
    if len(stones):
        parts.append(model.scatter([model.pebble(0.04, ballast, seed + k, 0.6) for k in range(4)], stones, seed, (0.7, 1.4), name='shoulder'))
    xs = -w / 2 + w / SLEEPERS * (np.arange(SLEEPERS) + 0.5)
    tar = [_tar_wood(seed + k, 0.45 if siding else 0.25, 0.75 if siding else 0.5) for k in range(3)]
    plate = _iron(0.6, seed % 5)
    spikes = []
    for k, x in enumerate(xs):
        if siding and k == int(rng.integers(0, SLEEPERS)):                            # one rotted through and sunk
            parts.append(model.box((0.24, 1.7, 0.07), tar[2], (x, 0.0, 0.0), rng.normal(0, 2), 0.02))
            continue
        L = 1.9 - (0.05 if k % 5 == 0 else 0.0) - 0.1 * rng.random() * (1 if siding else 0)
        parts.append(model.box((0.26, L, 0.15), tar[k % 3], (x + rng.normal(0, 0.012), rng.normal(0, 0.02), 0.01 + rng.uniform(0, 0.015)),
                               rng.normal(0, 1.4), 0.02))
        for sy in (-1, 1):
            py = sy * GAUGE / 2
            parts.append(model.box((0.2, 0.15, 0.012), plate, (x, py, 0.158), rng.normal(0, 1), 0.004))
            for dx, dy in ((-0.065, 0.045), (0.065, -0.045), (-0.065, -0.045), (0.065, 0.045)):
                spikes.append((x + dx, py + dy, 0.17))
    parts.append(_bolts(spikes, plate, 0.011, 0.0, seed))
    for sy in (-1, 1):                                                                 # rails: foot, web, polished head
        y = sy * GAUGE / 2
        parts.append(model.box((w - 0.03, 0.13, 0.022), foot_m, (0, y, 0.17), bevel=0.006))
        parts.append(model.box((w - 0.03, 0.034, 0.09), foot_m, (0, y, 0.19), bevel=0.004))
        parts.append(model.box((w - 0.03, 0.075, 0.045), head_m, (0, y, 0.27), bevel=0.012))
        for dy in (-1, 1):                                                              # fishplates and their bolts at the joint
            parts.append(model.box((0.6, 0.018, 0.075), foot_m, (w / 2 - 0.02, y + dy * 0.03, 0.2), bevel=0.004))
        parts.append(_bolts([(w / 2 - 0.02 + dx, y + 0.042, 0.22) for dx in (-0.2, -0.07, 0.07, 0.2)] +
                            [(w / 2 - 0.02 + dx, y - 0.042, 0.22) for dx in (-0.2, -0.07, 0.07, 0.2)], plate, 0.013, 0.0, seed))
    if siding or variant == 0:
        blade = mats.blade(base='sedge', tip='sedge_dry', dry=0.55 if siding else 0.8, space='object')
        wmask = lambda x, y: np.clip(0.2 + (fields.noise(x + ox, y, 1.3, 3, seed) - 0.35) * (3.0 if siding else 1.5), 0, 1) * (np.abs(y) < 1.1)
        g = foliage_grass((-w / 2, -1.1, w / 2, 1.1), blade, 380 if siding else 110, wmask, 0.28 if siding else 0.16, seed)
        if g is not None:
            parts.append(g)
    return model.group(parts, (*at, 0), rot)


def foliage_grass(bounds, mat, density, mask, height, seed):
    from lib import foliage
    return foliage.grass(bounds, mat, density=density, mask=mask, height=height, seed=seed, clump=3.5)


def _wagon_paint(base, text, seed, rust, wet, boards=None, lap=None):
    """Livery on a wagon: faded paint over planking or sheet, big stencilled number, rust bleeding from every fixing."""
    art = _label(text, 0.26)
    small = _label('TARE 9.1 T', 0.1)

    def build(g):
        s = mats.planks.surf(g, board=boards, color='plank') if boards else mats.painted_steel.surf(g, base, rust=rust, fade=0.7)
        if boards:
            p = mats.painted_steel.surf(g, base, rust=0.0, fade=0.8)
            chip = g.step(g.noise(g.p, 9, 5, 0.7), 0.45, 0.85) * 0.55
            s.color = g.mix(p.color, s.color, chip)
            s.gloss = g.mix(0.3, s.gloss, chip)
        u = g.local.x
        c = s.color
        if lap:
            seam = g.step(((u / lap) + 0.5).frac(), 0.04, 0.0) + g.step(((u / lap) + 0.5).frac(), 0.96, 1.0)
            c = g.mix(c, shade(PAL['soot'], 0.6), seam.clamp() * 0.8)
        wornink = g.step(g.noise(g.p, 11, 5, 0.65), 0.28, 0.6)
        c = g.mix(c, shade(PAL['chalk'], 0.62), (art.at(g, 0.0, 0.5, 0) + small.at(g, 0.0, -0.5, 0)).clamp() * wornink)
        streak = g.step(g.noise(g.p * (1.0, 12.0, 1.0), 1.0, 5, 0.7), 0.6, 0.95)
        c = g.mix(c, shade(PAL['rust_dark'], 1.1), streak * rust * 0.5)
        c = c * (0.7 + g.noise(g.p, 0.5, 2) * 0.5)
        c = g.mix(c, shade(PAL['chalk'], 0.5), g.step(g.noise(g.p, 0.9, 4), 0.5, 0.9) * 0.3)
        c = g.mix(c, shade(PAL['soot'], 0.6), g.step(g.noise(g.p * (1.0, 0.7, 1.0), 2.5, 5, 0.7), 0.6, 0.95) * 0.4)
        moss = g.step(g.noise(g.warp(g.p, 5, 0.08), 3.0, 5, 0.65), 0.66, 0.9)
        c = g.mix(c, shade(PAL['sedge'], 0.55), moss * 0.35)
        return Surf(c, s.h, s.gloss, s.metal, under=s.under, under_gloss=s.under_gloss)
    return mats.custom('wagonpaint', build, wear=0.6, grime=0.55, wet=wet, seed=seed, edge=0.03)


def _chain(points, r, mat, seed=0):
    return model.tube(points, r, mat, per=0, sides=6)


def _link(at, rot, mat, L=0.16, W=0.075, r=0.014):
    """One chain link lying flat: a stadium loop."""
    t = np.linspace(0, 2 * math.pi, 18, endpoint=False)
    pts = [(math.cos(a) * L / 2 if abs(math.cos(a)) < 0.7 else math.copysign(L / 2 * 0.7 + (abs(math.cos(a)) - 0.7) * 0.3 * L, math.cos(a)),
            math.sin(a) * W / 2, 0.0) for a in t]
    pts.append(pts[0])
    return model.group([model.tube(pts, r, mat, per=0, sides=6)], at, rot)


def _buffers_and_couplings(w_body, mat, shaft, seed):
    """Both ends: headstock beam, two sprung buffers with round heads, a draw hook with three links."""
    out = []
    for e in (-1, 1):
        out.append(model.box((0.22, 2.0, 0.2), mat, (e * (w_body / 2 + 0.11), 0, 0.35), bevel=0.02))
        for sy in (-1, 1):
            x0 = e * (w_body / 2 + 0.22)
            out.append(model.cylinder(0.065, 0.2, shaft, (x0, sy * 0.72, 0.5), (0, 90 if e > 0 else -90, 0), segments=12))
            out.append(model.cylinder(0.17, 0.045, mat, (x0 + e * 0.17, sy * 0.72, 0.5), (0, 90 if e > 0 else -90, 0), segments=18))
        out.append(model.box((0.5, 0.06, 0.07), shaft, (e * (w_body / 2 + 0.38), 0, 0.5), bevel=0.01))
        for k in range(3):
            out.append(_link((e * (w_body / 2 + 0.55 + 0.11 * k), 0.0, 0.46 - 0.01 * k), 90 * (k % 2) + 0, shaft))
    return out


def wagon(at=(0, 0), rot=0, seed=0, variant=0, w=6.0, h=2.0, height=2.4, **_):
    """Freight wagon: 0 covered van with the door slid back, 1 open wagon of wet coal or ballast, 2 tank or flat wagon.
    A wagon that is turned a little off the line is derailed: it lies over, the line torn up round it."""
    derail = abs(rot) > 1.0
    v = variant % 3
    rng = _rng(seed + v)
    key = int(round(at[0]))
    base = PAINTS[('red', 'brown', 'grey', 'ochre', 'slate')[(key // 3 + v) % 5]]
    rust = 0.35 + 0.3 * rng.random()
    wet = 0.3 + 0.3 * rng.random()
    bw = 5.6                                                                       # length of the body between the headstocks
    under = _iron(0.8, seed % 7)
    shaft = _steel('steel', 0.5, 0.4, 0.5, 0.6, seed)
    lettering = f'BRK {2000 + key * 37 % 7000}'
    parts = [model.box((bw, h, 0.18), under, (0, 0, 0.38), bevel=0.02)]
    for sy in (-1, 1):                                                              # axle boxes and springs, on the ledge outside the body
        for x in (-1.9, 1.9):
            parts.append(model.box((0.28, 0.1, 0.2), under, (x, sy * (h / 2 - 0.03), 0.3), bevel=0.02))
            parts.append(model.box((0.9, 0.06, 0.045), shaft, (x, sy * (h / 2 - 0.08), 0.52), bevel=0.01))
    parts += _buffers_and_couplings(bw, under, shaft, seed)
    if v == 0:
        parts += _van(rng, bw, h, base, lettering, rust, wet, seed, key)
    elif v == 1:
        parts += _open_wagon(rng, bw, h, base, lettering, rust, wet, seed, key)
    elif key % 2 == 0:
        parts += _tank(rng, bw, h, base, lettering, rust, wet, seed)
    else:
        parts += _flat(rng, bw, h, base, lettering, rust, wet, seed)
    if derail:
        inner = model.group(parts, (0, 0, 0), (-4.5 if seed % 2 else 4.5, 1.8, 0))
        parts = [inner] + _wreckage(rng, bw, h, seed)
    return model.group(parts, (*at, 0), rot)


def _wreckage(rng, bw, h, seed):
    """Where a wagon left the rails: ballast thrown up, a sleeper torn out and snapped, mud ploughed."""
    out = []
    stone = mats.gravel(size=0.05, grime=0.5, wet=0.5, seed=4, space='world')
    pts = model.points_in((-bw / 2 - 1.0, -h / 2 - 0.8, bw / 2 + 1.0, h / 2 + 0.8), 18, None, seed)
    out.append(model.scatter([model.pebble(0.05, stone, seed + k, 0.65) for k in range(4)], pts, seed, (0.6, 1.8), name='thrown'))
    tar = _tar_wood(seed, 0.4, 0.8)
    for k in range(3):
        x = rng.uniform(-bw / 2, bw / 2)
        out.append(model.box((rng.uniform(0.5, 1.8), 0.25, 0.14), tar, (x, rng.choice([-1, 1]) * rng.uniform(1.1, 1.7), 0.02), rng.uniform(-40, 40), 0.02))
    mud = mats.silt(wet=0.7, grime=0.6, seed=seed % 5, space='world')
    for k in range(2):
        y = rng.choice([-1, 1]) * rng.uniform(1.1, 1.5)
        out.append(model.grid((rng.uniform(2.4, 3.4), 0.5), lambda x, yy: 0.012 + model.crumple(x * 3, yy * 3, 4, 0.02, seed + k), mud, 24,
                              (rng.uniform(-1.5, 1.5), y, 0.0), rng.normal(0, 6), smooth=70,
                              inside=lambda x, yy: np.abs(yy) < 0.25 * (1 - (x / 1.8) ** 2) + 0.02))
    return out


def _van(rng, bw, h, base, text, rust, wet, seed, key):
    height = WAGON_H
    """Covered van: arched sheet-steel roof with lapped seams, roof walk, vents, and the side door slid back."""
    roof_paint = _wagon_paint(base, text, seed, rust, wet, None, lap=1.12)
    bwi = h - 0.12
    crown = 0.15
    roof = model.grid((bw, bwi), lambda x, y: crown * (1 - (np.clip(y / (bwi / 2), -1, 1)) ** 2) + 0.012 * model.crumple(x * 2, y * 2, 5, 1.0, seed) -
                      -0.022 * np.cos(x / 0.28 * 2 * math.pi) * 0.5 + 0.0 * x, roof_paint, 48, (0, 0, height - 0.18), smooth=15)
    wall = _steel(base, rust, 0.6, 0.7, 0.7, seed)
    parts = [model.box((bw - 0.04, bwi, height - 0.62), wall, (0, 0, 0.45), bevel=0.03), roof]
    for sy in (-1, 1):                                                               # gutter / eaves rail
        parts.append(model.box((bw, 0.07, 0.06), wall, (0, sy * (bwi / 2 + 0.01), height - 0.2), bevel=0.01))
    for k in range(-2, 3):                                                           # roof bows show as ridges
        parts.append(model.box((0.05, bwi - 0.1, 0.014), wall, (k * 1.12, 0, height - 0.04 + 0.0), bevel=0.004))
    plank = _weathered(seed + 2, wet, 0.7, 0.2)
    for sx in (-1, 1):                                                               # planks of the roof walk with cleats
        parts.append(model.box((1.1, 0.45, 0.028), plank, (sx * 1.9, 0, height - 0.025 + 0.0), bevel=0.006))
    # vents and lookout
    cap = _steel('steel', 0.6, 0.5, 0.6, 0.6, seed + 4)
    for x in (-0.6, 0.7):
        parts.append(model.lathe([(0, 0), (0.13, 0), (0.13, 0.03), (0.07, 0.1), (0.2, 0.17), (0.2, 0.2), (0, 0.22)], cap, (x, rng.normal(0, 0.04), height + 0.06), segments=24))
    parts.append(model.box((0.9, 0.5, 0.05), plank, (-0.1, 0, height + 0.12 - 0.12 + 0.0), bevel=0.005))
    for e in (-1, 1):                                                                # roof ladder rungs by the end
        for k in range(4):
            parts.append(model.cylinder(0.012, 0.3, cap, (e * (bw / 2 - 0.05), -0.15 + 0.1 * k, height - 0.28), (90, 0, 0), segments=6))
    side = int(rng.choice([-1, 1]))                                                  # the door, slid back along its hanger
    door = _weathered(seed + 5, wet, 0.8, 0.14)
    parts.append(model.box((2.4, 0.045, 0.05), cap, (0.9, side * (bwi / 2 + 0.07), height - 0.3), bevel=0.008))
    parts.append(model.box((1.6, 0.07, 1.55), door, (1.2, side * (bwi / 2 + 0.07), 0.55), bevel=0.012))
    for x in (0.5, 1.8):
        parts.append(model.box((0.1, 0.09, 0.08), cap, (x, side * (bwi / 2 + 0.07), height - 0.34), bevel=0.01))
    return parts


def _lump_mat(coal, seed):
    def build(g):
        k = g.cell_id(g.p, 26)
        d = g.cells(g.p, 26)
        if coal:
            c = g.mix(hexc('#1E1C1A'), hexc('#3A3633'), g.noise(g.p, 12, 3) * 0.6 + k * 0.4)
            c = g.mix(c, hexc('#4A4743'), g.step(d, 0.25, 0.0) * g.step(k, 0.7, 0.75) * 0.3)
            return Surf(c, g.step(d, 0.0, 0.3) * 0.04 * (0.3 + k * 0.7), 0.12 + k * 0.12)
        c = g.mix(shade(PAL['silt'], 0.6), shade(PAL['pewter'], 0.8), k)
        c = g.mix(c, shade(PAL['soot'], 0.5), g.step(d, 0.0, 0.12) * 0.6)
        return Surf(c * (0.8 + g.noise(g.p, 3, 3) * 0.4), g.step(d, 0.0, 0.3) * 0.04 * (0.3 + k * 0.7), 0.25 + k * 0.2)
    return mats.custom('coal' if coal else 'ballast', build, wear=0.0, grime=0.2, wet=0.5, seed=seed, edge=0.02)


def _open_wagon(rng, bw, h, base, text, rust, wet, seed, key):
    coal = (key // 2) % 2 == 1
    sides = _wagon_paint(base, text, seed, rust, wet, boards=0.14)
    wall = _steel(base, rust, 0.6, 0.7, 0.7, seed)
    iw, ih = bw - 0.25, h - 0.3
    parts = []
    for sy in (-1, 1):                                                              # side boards, thick, with an angle-iron cap
        parts.append(model.box((bw, 0.1, 0.9), sides, (0, sy * (h / 2 - 0.11), 1.3), bevel=0.012))
        parts.append(model.box((bw + 0.02, 0.08, 0.05), wall, (0, sy * (h / 2 - 0.09), 2.4 - 0.2), bevel=0.012))
    for sx in (-1, 1):
        parts.append(model.box((0.1, h - 0.1, 0.9), sides, (sx * (bw / 2 - 0.08), 0, 1.3), bevel=0.012))
        parts.append(model.box((0.08, h - 0.1, 0.05), wall, (sx * (bw / 2 - 0.08), 0, 2.4 - 0.2), bevel=0.012))
    for x in np.linspace(-bw / 2 + 0.5, bw / 2 - 0.5, 6):                           # stanchion straps, proud of the sides
        for sy in (-1, 1):
            parts.append(model.box((0.1, 0.05, 0.12), wall, (x, sy * (h / 2 - 0.06), 2.2), bevel=0.01))
    lump = _lump_mat(coal, seed % 7)
    lw, lh = iw - 0.1, ih - 0.1

    def heap(x, y):
        edge = np.clip(1 - (np.abs(y) / (lh / 2)) ** 3, 0, 1) * np.clip(1 - (np.abs(x) / (lw / 2)) ** 5, 0, 1)
        ridge = 1 + 0.5 * np.exp(-(x / 1.3) ** 2) + 0.35 * np.exp(-((x + 1.5) / 0.7) ** 2)
        return 2.05 + 0.18 * edge * ridge - 0.03 * (np.abs(y) / lh) + model.crumple(x * 1.5, y * 1.5, 7, 0.07, seed) * edge
    parts.append(model.grid((lw, lh), heap, lump, 34, (0, 0, 0), smooth=45))
    lumps = model.points_in((-lw / 2, -lh / 2, lw / 2, lh / 2), 260, lambda x, y: np.clip(1 - np.abs(y) / lh * 1.5, 0, 1) ** 0.5, seed)
    if len(lumps):
        zs = heap(lumps[:, 0], lumps[:, 1])
        parts.append(model.scatter([model.pebble(0.07, lump, seed + k, 0.7) for k in range(5)], np.column_stack([lumps, zs - 0.01]), seed, (0.5, 1.5), name='lumps'))
    return parts


def _tank(rng, bw, h, base, text, rust, wet, seed):
    paint = _wagon_paint(base, text, seed, rust, wet, None, lap=1.4)
    r = 0.88
    L = bw - 0.5
    prof = [(0, 0), (0.45 * r, 0.04), (0.8 * r, 0.16), (0.97 * r, 0.42), (r, 0.9), (r, L - 0.9), (0.97 * r, L - 0.42), (0.8 * r, L - 0.16), (0.45 * r, L - 0.04), (0, L)]
    shell = model.lathe(prof, paint, (-L / 2, 0, 1.45), (0, 90, 0), segments=64, smooth=50)
    parts = [shell]
    iron = _iron(0.7, seed % 6)
    for k in range(-1, 2):                                                           # riveted ring straps and saddle bands
        x = k * 1.3
        parts.append(model.cylinder(r + 0.012, 0.1, iron, (x - 0.05, 0, 1.45), (0, 90, 0), segments=64))
    for sx in (-1.5, 1.5):
        parts.append(model.box((0.35, h - 0.1, 0.15), iron, (sx, 0, 0.52), bevel=0.02))
    dome = model.lathe([(0, 0), (0.42, 0), (0.42, 0.1), (0.34, 0.22), (0.0, 0.26)], _steel('steel', 0.6, 0.4, 0.6, 0.6, seed), (0.2, 0, 1.45 + r - 0.02), segments=32)
    lid = model.cylinder(0.2, 0.05, iron, (0.2, 0, 1.45 + r + 0.2), segments=20)
    parts += [dome, lid]
    parts.append(_bolts([(0.2 + 0.36 * math.cos(a), 0.36 * math.sin(a), 1.45 + r + 0.1) for a in np.linspace(0, 2 * math.pi, 12, endpoint=False)], iron, 0.015, 0.0, seed))
    plank = _weathered(seed + 3, wet, 0.8, 0.1)
    parts.append(model.box((L - 0.6, 0.4, 0.04), plank, (0, 0, 1.45 + r + 0.0), bevel=0.006))           # catwalk
    for sy in (-0.22, 0.22):
        parts.append(model.tube([(-L / 2 + 0.4, sy, 1.45 + r + 0.45), (L / 2 - 0.4, sy, 1.45 + r + 0.45)], 0.018, iron, per=0, sides=6))
        for x in np.linspace(-L / 2 + 0.4, L / 2 - 0.4, 6):
            parts.append(model.cylinder(0.014, 0.45, iron, (x, sy, 1.45 + r), segments=6))
    drain = model.cylinder(0.05, 0.12, iron, (-1.0, 0.0, 1.45 + r + 0.0), segments=10)
    parts.append(drain)
    return parts


def _flat(rng, bw, h, base, text, rust, wet, seed):
    bed = _wagon_paint(base, text, seed, rust, wet, boards=0.15)
    parts = [model.box((bw - 0.1, h - 0.14, 0.1), bed, (0, 0, 0.95), bevel=0.01)]
    iron = _iron(0.7, seed % 5)
    for sy in (-1, 1):
        for x in np.linspace(-bw / 2 + 0.3, bw / 2 - 0.3, 7):                       # stake pockets and stakes
            parts.append(model.box((0.1, 0.08, 0.5 if rng.random() < 0.8 else 0.12), iron, (x, sy * (h / 2 - 0.07), 1.0), bevel=0.01))
    tar = [_tar_wood(seed + k, 0.4, 0.7) for k in range(3)]
    z = 1.05
    for layer in range(3):                                                           # sleepers chained down
        for k in range(5 - layer % 2):
            parts.append(model.box((bw - 1.0 - rng.uniform(0, 0.6), 0.22, 0.17), tar[k % 3], (rng.normal(0, 0.06), -0.55 + 0.275 * k + (0.14 if layer % 2 else 0), z), rng.normal(0, 0.8), 0.02))
        z += 0.17
    for x in (-1.4, 0.2, 1.5):                                                       # chain binders across the load
        pts = [(x, -h / 2 + 0.1, 1.0), (x + rng.normal(0, 0.04), -0.45, z + 0.02), (x + rng.normal(0, 0.04), 0.45, z + 0.02), (x, h / 2 - 0.1, 1.0)]
        parts.append(model.tube(pts, 0.016, iron, per=4, sides=6))
        parts.append(model.box((0.1, 0.07, 0.05), iron, (x, 0.1, z + 0.02), bevel=0.01))
    return parts


# -- buffer stop, sleeper stack, signal --------------------------------------------------------------------------------

def buffer_stop(at=(0, 0), rot=0, seed=0, variant=0, w=3.0, h=1.0, height=1.2, **_):
    """End of the line, across the track: a timber beam on raking rail struts, a heap of ballast behind, a dead lamp."""
    rng = _rng(seed)
    beam_m = _tar_wood(seed, 0.35, 0.8)
    iron = _iron(0.75, seed % 5)
    rail_m = _steel('steel', 0.7, 0.4, 0.5, 0.6, seed)
    face = _steel(PAINTS[('red', 'ochre')[variant % 2]], 0.6, 0.7, 0.8, 0.5, seed)
    parts = [model.box((w - 0.2, 0.42, 0.4), beam_m, (0, 0.26, 0.55), rng.normal(0, 0.5), 0.03),
             model.box((w - 0.1, 0.1, 0.34), face, (0, 0.04, 0.58), bevel=0.012)]
    for sx in (-1, 1):
        parts.append(model.box((0.5, 0.5, 0.15), beam_m, (sx * (w / 2 - 0.35), 0.2, 0.0), bevel=0.02))
        for k in range(2):                                                          # struts: rails running back to the sleepers
            x = sx * (0.35 + 0.35 * k + 0.45)
            parts.append(model.box((0.075, 0.9, 0.05), rail_m, (x, 0.0, 0.2), (-14 if k else -10, 0, 0), 0.01))
            parts.append(model.box((0.15, 0.04, 0.02), iron, (x, -0.38, 0.18), bevel=0.004))
    parts.append(model.box((1.8 + rng.normal(0, 0.1), 0.24, 0.14), beam_m, (rng.normal(0, 0.1), -0.25, 0.0), rng.normal(0, 2), 0.02))
    parts.append(_bolts([(x, 0.03) for x in np.linspace(-w / 2 + 0.3, w / 2 - 0.3, 7)], iron, 0.02, 0.76, seed))
    ballast = mats.gravel(size=0.05, grime=0.6, wet=0.5, seed=6, space='world')
    mound = model.grid((w - 0.3, 0.5), lambda x, y: 0.28 * np.clip(1 - (np.abs(x) / (w / 2 - 0.15)) ** 3, 0, 1) * np.clip(1 - ((y) / 0.25) ** 2, 0, 1) + model.crumple(x * 2, y * 2, 5, 0.04, seed) * 0.4,
                       ballast, 26, (0, 0.5, 0.0), smooth=70, inside=lambda x, y: (x / (w / 2 - 0.15)) ** 2 + (y / 0.25) ** 2 < 1)
    parts.append(mound)
    pts = model.points_in((-w / 2 + 0.3, 0.25, w / 2 - 0.3, 0.75), 70, None, seed)
    if len(pts):
        parts.append(model.scatter([model.pebble(0.05, ballast, seed + k, 0.6) for k in range(4)], pts, seed, (0.6, 1.4), name='spill'))
    lamp_post = model.cylinder(0.03, 0.55, iron, (w / 2 - 0.25, 0.3, 0.7), segments=8)
    body = model.box((0.2, 0.2, 0.26), iron, (w / 2 - 0.25, 0.3, 1.25 - 0.1), bevel=0.02)
    lens = mats.custom('lens', lambda g: Surf(g.mix(shade(PAL['oxide'], 0.5), shade(PAL['oxide'], 0.9), g.noise(g.p, 20, 3)), 0.0, 0.6), grime=0.5, wet=0.3, space='object', seed=seed)
    parts += [lamp_post, body, model.cylinder(0.07, 0.04, lens, (w / 2 - 0.25, 0.3, 1.38 + 0.0), segments=16),
              model.cylinder(0.11, 0.025, iron, (w / 2 - 0.25, 0.3, 1.41 + 0.04), segments=16)]
    return model.group(parts, (*at, 0), rot)


def sleeper_stack(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=0.9, **_):
    """Tarry sleepers in crossed layers: the top layer lies one way with a few out of true, the layers under peep out the other."""
    rng = _rng(seed + variant)
    tar = [_tar_wood(seed + k, 0.4 + 0.2 * (k % 2), 0.55 + 0.1 * k) for k in range(4)]
    parts = []
    n, z = 6, 0.0
    thick = 0.15
    for layer in range(n):
        along_x = layer % 2 == 0
        count = 4 if along_x else 6
        for k in range(count):
            if along_x:
                L, y = w - 0.12 - rng.uniform(0, 0.15), -h / 2 + 0.12 + (h - 0.24) * (k + 0.5) / count
                parts.append(model.box((L, (h - 0.24) / count - 0.012, thick), tar[(k + layer) % 4], (rng.normal(0, 0.03), y, z), rng.normal(0, 0.8 + layer * 0.15), 0.02))
            else:
                L, x = h - 0.12 - rng.uniform(0, 0.12), -w / 2 + 0.18 + (w - 0.36) * (k + 0.5) / count
                parts.append(model.box((L, (w - 0.36) / count - 0.012, thick), tar[(k + layer) % 4], (x, rng.normal(0, 0.03), z), 90 + rng.normal(0, 1.2), 0.02))
        z += thick
    for k in range(int(rng.integers(1, 3))):                                         # two thrown on top, crooked
        parts.append(model.box((w - 0.3, 0.2, thick), tar[k], (rng.normal(0, 0.1), rng.uniform(-0.25, 0.25), z), rng.uniform(-18, 18), 0.02))
    parts.append(model.box((w * 0.8, 0.04, 0.01), _iron(0.8, seed % 5), (0.0, 0.0, z + 0.15), rng.normal(0, 6), 0.004))     # a strap
    return model.group(parts, (*at, 0), rot)


def signal_post(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=1.4, **_):
    """Semaphore signal, from above: a round post, ladder rails running to the arm, the arm turned across the tile with
    its spectacle plate and a dead lamp, counterweight lever, concrete foot."""
    rng = _rng(seed)
    post = _steel('bottle', 0.6, 0.6, 0.6, 0.6, seed)
    iron = _iron(0.7, seed % 4)
    blade = mats.custom('blade', lambda g: Surf(g.mix(shade(PAL['oxide'], 0.8), shade(PAL['chalk'], 0.6), g.step(((g.local.x / 0.13) + 0.5).frac(), 0.5, 0.52)) * (0.7 + g.noise(g.p, 8, 4) * 0.5),
                                              g.noise(g.p, 60, 2) * 0.004, 0.25, under=PAL['pewter']), wear=0.7, grime=0.7, wet=0.3, space='object', seed=seed, edge=0.012)
    foot = mats.concrete(crack=0.6, stain=0.8, grime=0.7, wet=0.3, seed=seed, space='object')
    arm = 0.0 + rng.normal(0, 5) - 35
    parts = [model.box((0.88, 0.88, 0.12), foot, (0, 0, 0), rng.normal(0, 2), 0.03), model.cylinder(0.09, 1.3, post, (0, 0, 0.1), segments=16)]
    for sy in (-0.1, 0.1):                                                           # ladder rails with rungs
        parts.append(model.tube([(-0.12, sy, 0.15), (-0.12, sy, 1.25)], 0.014, iron, per=0, sides=6))
    for z in np.linspace(0.25, 1.2, 7):
        parts.append(model.cylinder(0.01, 0.2, iron, (-0.12, -0.1, z), (-90, 0, 0), segments=6))
    arm_parts = [model.box((0.82, 0.15, 0.025), blade, (0.28, 0.0, 0.0), bevel=0.006),
                 model.cylinder(0.09, 0.03, post, (0.0, 0.0, -0.02), segments=16),
                 model.box((0.2, 0.2, 0.025), iron, (-0.08, 0.0, 0.0), bevel=0.01),
                 model.cylinder(0.04, 0.04, mats.glass(dirt=0.8), (0.04, 0.0, 0.0), segments=14),
                 model.tube([(-0.1, 0, 0.0), (-0.28, 0.05, -0.12), (-0.3, 0.05, -0.25)], 0.014, iron, per=0, sides=6),
                 model.cylinder(0.07, 0.08, iron, (-0.3, 0.05, -0.32), segments=12),
                 model.box((0.13, 0.11, 0.13), iron, (0.62, 0.12, -0.12), bevel=0.012)]
    parts.append(model.group(arm_parts, (0, 0, 1.34), arm))
    parts.append(model.cylinder(0.12, 0.05, post, (0, 0, 1.38), segments=12))
    parts.append(_bolts([(0.36 * math.cos(a), 0.36 * math.sin(a), 0.12) for a in (0.7, 2.3, 3.9, 5.5)], iron, 0.03, 0.0, seed))
    return model.group(parts, (*at, 0), rot)



# -- cable spool, pallets, pipes, barrels, tank -----------------------------------------------------------------------

def _stripe_mat(color, pitch, seed, rust=0.0, wet=0.3):
    """Wound cable or hoops: ridges across the local z (or y) direction, dirty and wet."""
    def build(g):
        k = ((g.local.z * (1.0 / pitch)) + 0.5).frac()
        ridge = g.step((k - 0.5).abs(), 0.5, 0.1)
        c = g.mix(shade(color, 0.7), shade(color, 1.15), ridge) * (0.8 + g.noise(g.p, 5, 3) * 0.4)
        c = g.mix(c, shade(PAL['rust_dark'], 1.2), g.step(g.noise(g.p, 3, 4), 0.55, 0.9) * rust)
        return Surf(c, ridge * 0.012, 0.3 + ridge * 0.2, 0.0)
    return mats.custom('wound', build, wear=0.4, grime=0.5, wet=wet, seed=seed, edge=0.01)


def cable_spool(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=2.0, height=1.9, **_):
    """Wooden cable drum. Odd variants stand on a flange (a round disc of boards seen from above), even ones lie on their side
    (two flanges with the wound cable between). The 1 m size is a small spool."""
    rng = _rng(seed + variant)
    small = w < 1.5
    size = float(np.random.default_rng(seed * 7 + variant).uniform(0.72, 1.08))          # drums come in sizes
    R = (0.47 if small else 0.95) * size
    thick = (0.045 if small else 0.08) * (0.8 + 0.2 * size)
    L = (0.55 if small else 1.1) * (0.7 + 0.3 * size)
    wood = mats.planks(board=0.16 if not small else 0.1, wear=0.6, grime=0.7, wet=0.3, seed=seed, space='object')
    cable = _stripe_mat(hexc('#1C1B1A'), 0.028 if not small else 0.02, seed, 0.0, 0.5)
    iron = _iron(0.6, seed % 5)
    parts = []
    if variant % 2 == 1:                                                         # standing
        parts.append(model.cylinder(R, thick, wood, (0, 0, 0.0), segments=48))
        parts.append(model.cylinder(R * 0.55, L, cable, (0, 0, thick), segments=48))
        parts.append(model.cylinder(R, thick, wood, (0, 0, thick + L), segments=48))
        parts.append(model.cylinder(R * 0.62, 0.02, _iron(0.3, seed % 3), (0, 0, thick * 2 + L), segments=36, bevel=0.005))
        parts.append(model.cylinder(0.09, 0.03, iron, (0, 0, thick * 2 + L + 0.01), segments=16))
        for k in range(8):
            a = k * math.pi / 4 + 0.2
            parts.append(model.cylinder(0.022, 0.03, iron, (R * 0.62 * math.cos(a) * 0.9, R * 0.62 * math.sin(a) * 0.9, thick * 2 + L + 0.01), segments=8))
        end = model.tube([(R * 0.55, 0, thick + L * 0.6), (R * 0.9, 0.1, thick + L * 0.6), (R * 1.05, 0.5, thick + 0.04)], 0.02 if small else 0.03, cable, per=6, sides=8)
        parts.append(end)
    else:                                                                        # lying, axis along y
        x0 = rng.normal(0, 0.03)
        for sy in (-1, 1):
            parts.append(model.cylinder(R, thick, wood, (x0, (L / 2 if sy > 0 else -L / 2 - thick), R), (-90, 0, 0), segments=48))
        parts.append(model.cylinder(R * 0.58, L, cable, (x0, -L / 2, R), (-90, 0, 0), segments=48))
        for sy in (-1, 1):
            parts.append(model.cylinder(R * 1.005, 0.02, iron, (x0, (L / 2 + thick if sy > 0 else -L / 2 - thick) - (0.02 if sy > 0 else 0), R), (-90, 0, 0), segments=48))
        parts.append(model.tube([(x0 + R * 0.5, L * 0.5, R + R * 0.3), (x0 + R * 1.1, L * 0.7, R * 0.6), (x0 + R * 1.5, L * 0.9, 0.04)], 0.02 if small else 0.03, cable, per=6, sides=8))
    return model.group(parts, (*at, 0), rot)


def pallet_stack(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=1.0, height=1.0, **_):
    """Pallets stacked untidily: each turned a little, some broken, slats grey and wet."""
    rng = _rng(seed + variant)
    parts = []
    z = 0.0
    n = int(rng.integers(5, 7))
    woods = [_weathered(seed + j * 3, 0.5, 0.8, 0.1) for j in range(3)]               # grey-brown boards, each a slightly different age, so the slats read one by one
    gap = mats.custom('pallet_gap', lambda g: Surf(shade(PAL['soot'], 0.5), 0.0, 0.1), space='object')
    for k in range(n):
        wood = woods[k % 3]
        ox, oy, a = rng.normal(0, 0.03), rng.normal(0, 0.03), rng.normal(0, 3.0)
        pal = []
        for sx in (-0.4, 0.0, 0.4):                                              # runners
            pal.append(model.box((0.1, 0.96, 0.08), wood, (sx, 0, 0.0), rng.normal(0, 0.5), 0.01))
        pal.append(model.box((0.94, 0.94, 0.02), gap, (0, 0, 0.065), 0, 0.002))     # dark shows through the gaps between the slats
        for i in range(5):                                                       # top boards
            if rng.random() < 0.06:
                continue
            pal.append(model.board(rng.uniform(0.9, 1.0), 0.14, 0.022, woods[int(rng.integers(3))], seed + k * 9 + i, (rng.normal(0, 0.02), -0.4 + 0.2 * i, 0.08), rng.normal(0, 1.2), 0.003, 0.004))
        parts.append(model.group(pal, (ox, oy, z), a))
        z += 0.14 if k else 0.12
    return model.group(parts, (*at, 0), rot)


def _pipe_mat(seed, rust):
    def build(g):
        s = mats.rusted_steel.surf(g, clean=1.0 - rust)
        tar = g.step(g.noise(g.p, 2.2, 4), 0.35, 0.7)
        s.color = g.mix(s.color, shade(PAL['soot'], 0.7), tar * 0.5)
        s.gloss = g.mix(s.gloss, 0.5, tar * 0.5)
        return s
    return mats.custom('pipe', build, wear=0.5, grime=0.6, wet=0.3, seed=seed, edge=0.01)


def pipe_stack(at=(0, 0), rot=0, seed=0, variant=0, w=4.0, h=1.0, height=1.1, **_):
    """Cast-iron pipes in a pyramid chocked with wedges; every other pipe has its socket at the other end."""
    rng = _rng(seed + int(w))
    r = 0.165
    L = w - 0.25
    parts = []
    rows = [3, 2, 1]
    for ri, n in enumerate(rows):
        z = r + ri * r * 1.74
        for k in range(n):
            y = (k - (n - 1) / 2) * (r * 2 + 0.005)
            flip = (k + ri) % 2
            prof = [(0, 0), (r + 0.03, 0), (r + 0.03, 0.17), (r, 0.22), (r, L), (0, L)]
            lx = -L / 2 + rng.normal(0, 0.05)
            if flip:
                parts.append(model.lathe(prof, _pipe_mat(seed + k * 5 + ri, 0.4 + 0.4 * rng.random()), (lx, y, z), (0, 90, 0), segments=28))
            else:
                parts.append(model.lathe([(a, L - b) for a, b in prof][::-1], _pipe_mat(seed + k * 5 + ri, 0.4 + 0.4 * rng.random()), (lx, y, z), (0, 90, 0), segments=28))
    wood = _tar_wood(seed, 0.3, 0.7)
    for sx in (-L / 2 + 0.3, L / 2 - 0.3):
        for sy in (-1, 1):
            parts.append(model.box((0.12, 0.1, 0.12), wood, (sx, sy * (r * 3 + 0.03), 0.0), sy * 20 + rng.normal(0, 4), 0.01))
        parts.append(model.box((0.1, 1.0, 0.04), wood, (sx, 0, 0.0), 0, 0.006))
    return model.group(parts, (*at, 0), rot)


def _barrel(at, rot, mat, hoop, L=0.85, R=0.29):
    prof = [(0, 0), (R * 0.84, 0), (R * 0.9, 0.03), (R * 0.97, L * 0.18), (R * 1.0, L * 0.5), (R * 0.97, L * 0.82), (R * 0.9, L - 0.03), (R * 0.84, L), (0, L)]
    out = [model.lathe(prof, mat, (0, 0, 0), 0, segments=28)]
    for z in (0.05, L * 0.28, L * 0.72, L - 0.05):
        rr = R * (0.88 + 0.12 * (1 - abs(z - L / 2) / (L / 2)) ** 0.7) + 0.006
        out.append(model.lathe([(0, z), (rr + 0.012, z), (rr + 0.012, z + 0.035), (0, z + 0.035)], hoop, (0, 0, 0), 0, segments=28))
    return model.group(out, at, rot)


def barrel_rack(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=1.2, **_):
    """Barrels on their sides in a timber and angle-iron rack, two tiers: three below, two above."""
    rng = _rng(seed)
    wood = _tar_wood(seed, 0.3, 0.7)
    iron = _iron(0.65, seed % 5)
    parts = [model.box((w - 0.1, 0.12, 0.1), wood, (0, y, 0.0), 0, 0.01) for y in (-0.38, 0.38)]
    for x in (-0.9, 0.0, 0.9):
        parts.append(model.box((0.1, 1.0, 0.06), wood, (x, 0, 0.1), 0, 0.01))
    for sx in (-0.95, 0.95):
        for sy in (-0.45, 0.45):
            parts.append(model.box((0.07, 0.07, 1.0), iron, (sx, sy, 0.0), 0, 0.01))
    for k, x in enumerate((-0.58, 0.0, 0.58)):
        col = [mats.painted_steel(color=PAINTS[('blue', 'green', 'grey', 'brown')[(seed + k) % 4]], rust=0.5, fade=0.7, wear=0.6, grime=0.6, wet=0.3, seed=seed + k, space='object', edge=0.012) for _ in (0,)][0]
        parts.append(_barrel((x, -0.42, 0.16 + 0.29), (-90, 0, 0), col, _iron(0.4, k)))
    for k, x in enumerate((-0.29, 0.29)):
        col = mats.painted_steel(color=PAINTS[('red', 'ochre', 'slate')[(seed + k) % 3]], rust=0.5, fade=0.7, wear=0.6, grime=0.6, wet=0.3, seed=seed + 7 + k, space='object', edge=0.012)
        parts.append(_barrel((x, -0.42 + rng.normal(0, 0.02), 0.16 + 0.29 * 2.45), (-90, 0, 0), col, _iron(0.4, k)))
    for sy in (-0.42, 0.42):
        parts.append(model.box((w - 0.1, 0.06, 0.05), iron, (0, sy, 1.08), 0, 0.008))
    return model.group(parts, (*at, 0), rot)


def oil_tank(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=2.0, **_):
    """Horizontal riveted tank on a cradle: filler dome and hatch on top, a tap at one end with an oil stain spreading below
    it onto the ground, a vent pipe, a gauge."""
    R, L = 0.44, w - 0.3
    paint = _steel(PAINTS['green'], rust=0.55, fade=0.85, wear=0.7, grime=0.9, seed=seed)
    iron = _iron(0.6, seed % 5)
    oilc = mats.custom('oilstain', lambda g: Surf(g.mix(hexc('#3A3633'), hexc('#2A2623'), g.noise(g.p, 9, 3)), 0.0, 0.75), space='object')
    stain = [model.cylinder(r_, 0.004, oilc, (-w / 2 + 0.1 + dx, dy, 0.0), segments=24, bevel=0.002) for r_, dx, dy in ((0.34, 0.0, 0.0), (0.2, 0.3, 0.14), (0.15, 0.15, -0.28))]
    parts = list(stain)
    for sx in (-0.7, 0.7):
        parts.append(model.box((0.2, 1.0, 0.1), iron, (sx, 0, 0.0), 0, 0.012))
        parts.append(model.box((0.08, 0.88, 0.36), iron, (sx, 0, 0.1), 0, 0.01))
    prof = [(0, 0), (R * 0.5, 0.03), (R * 0.88, 0.12), (R, 0.3), (R, L - 0.3), (R * 0.88, L - 0.12), (R * 0.5, L - 0.03), (0, L)]
    parts.append(model.lathe(prof, paint, (-L / 2, 0, 0.62), (0, 90, 0), segments=48))
    for k in range(5):
        parts.append(model.lathe([(0, 0), (R + 0.012, 0), (R + 0.012, 0.04), (0, 0.04)], paint, (-L / 2 + 0.3 + k * (L - 0.6) / 4, 0, 0.62), (0, 90, 0), segments=48))
    parts.append(model.lathe([(0, 0), (0.2, 0), (0.2, 0.08), (0.15, 0.13), (0, 0.13)], paint, (0.1, 0, 0.62 + R - 0.03), segments=24))
    parts.append(model.cylinder(0.11, 0.04, iron, (0.1, 0, 0.62 + R + 0.1), segments=18))
    parts.append(_bolts([(0.1 + 0.17 * math.cos(a), 0.17 * math.sin(a), 0.62 + R + 0.09) for a in np.linspace(0, 6.28, 8, endpoint=False)], iron, 0.01, 0.0, seed))
    parts.append(model.tube([(-0.35, 0.3, 0.62 + R - 0.02), (-0.35, 0.3, 1.7)], 0.03, iron, per=0, sides=8))
    parts.append(model.cylinder(0.07, 0.05, iron, (-0.35, 0.3, 1.7), segments=12))
    parts.append(model.tube([(-w / 2 + 0.2, 0, 0.45), (-w / 2 + 0.06, 0, 0.45), (-w / 2 + 0.06, 0, 0.3)], 0.028, iron, per=0, sides=8))
    parts.append(model.cylinder(0.05, 0.05, iron, (-w / 2 + 0.06, 0, 0.27), segments=10))
    parts.append(_bolts([(-L / 2 + 0.3 + k * 0.26, y, 0.62 + R - 0.01) for k in range(6) for y in (-0.18, 0.18)], iron, 0.008, 0.0, seed))
    return model.group(parts, (*at, 0), rot)



# -- landmarks: crane, water tower, gantry ----------------------------------------------------------------------------

def _lattice(L, wd, ht, bays, mat, r=0.022, at=(0, 0, 0), rot=0):
    """Square-section lattice boom along +x: four chords, zigzag braces on the sides and top, rings between."""
    out = []
    for sy in (-1, 1):
        for sz in (0, 1):
            out.append(model.tube([(0, sy * wd / 2, sz * ht), (L, sy * wd / 2, sz * ht)], r * 1.5, mat, per=0, sides=6))
    for i in range(bays):
        x0, x1 = L * i / bays, L * (i + 1) / bays
        for sy in (-1, 1):
            a, b = ((x0, sy * wd / 2, 0), (x1, sy * wd / 2, ht)) if i % 2 == 0 else ((x0, sy * wd / 2, ht), (x1, sy * wd / 2, 0))
            out.append(model.tube([a, b], r, mat, per=0, sides=5))
        a, b = ((x0, -wd / 2, ht), (x1, wd / 2, ht)) if i % 2 == 0 else ((x0, wd / 2, ht), (x1, -wd / 2, ht))
        out.append(model.tube([a, b], r, mat, per=0, sides=5))
        out.append(model.tube([(x1, -wd / 2, ht), (x1, wd / 2, ht)], r, mat, per=0, sides=5))
    return model.group(out, at, rot)


def quay_crane(at=(0, 0), rot=0, seed=0, variant=0, w=4.0, h=4.0, height=5.0, **_):
    """Portal quay crane laid up for good: four braced legs, a deck with a slewing ring, a cab with its glass gone, the
    jib folded up almost vertical (so it covers only about two metres), cable and hook hanging off the tip."""
    body = _steel(PAINTS['ochre'], 0.55, 0.8, 0.7, 0.8, seed)
    dark = _steel(PAINTS['slate'], 0.6, 0.6, 0.7, 0.8, seed + 1)
    iron = _iron(0.7, seed % 5)
    deck = mats.custom('deck', lambda g: Surf(g.mix(hexc('#4C4A46'), hexc('#3B3935'), g.step(((g.local.x * (1 / 0.09)) + 0.5).frac(), 0.5, 0.45)) * (0.8 + g.noise(g.p, 6, 4) * 0.4),
                                                 g.step(((g.local.x * (1 / 0.09)) + 0.5).frac(), 0.5, 0.45) * 0.012, 0.35),
                       wear=0.7, grime=0.8, wet=0.4, space='object', seed=seed, edge=0.015)
    parts = []
    for sx in (-1, 1):
        for sy in (-1, 1):                                                         # legs: box sections, foot plates, bogie
            x, y = sx * (w / 2 - 0.3), sy * (h / 2 - 0.3)
            parts.append(model.box((0.5, 0.5, 0.12), iron, (x, y, 0.0), 0, 0.02))
            parts.append(model.box((0.3, 0.3, 3.6), body, (x, y, 0.12), 0, 0.02))
            parts.append(model.box((0.4, 0.4, 0.1), dark, (x, y, 3.68), 0, 0.015))
    for z in (0.9, 2.2):                                                           # horizontal ties and X bracing
        for sy in (-1, 1):
            parts.append(model.tube([(-w / 2 + 0.3, sy * (h / 2 - 0.3), z), (w / 2 - 0.3, sy * (h / 2 - 0.3), z)], 0.05, dark, per=0, sides=6))
        for sx in (-1, 1):
            parts.append(model.tube([(sx * (w / 2 - 0.3), -h / 2 + 0.3, z), (sx * (w / 2 - 0.3), h / 2 - 0.3, z)], 0.05, dark, per=0, sides=6))
    for sy in (-1, 1):
        parts.append(model.tube([(-w / 2 + 0.3, sy * (h / 2 - 0.3), 0.9), (w / 2 - 0.3, sy * (h / 2 - 0.3), 2.2)], 0.035, iron, per=0, sides=6))
        parts.append(model.tube([(w / 2 - 0.3, sy * (h / 2 - 0.3), 0.9), (-w / 2 + 0.3, sy * (h / 2 - 0.3), 2.2)], 0.035, iron, per=0, sides=6))
    parts.append(model.box((w - 0.2, h - 0.2, 0.18), body, (0, 0, 3.7), 0, 0.02))                   # portal frame
    for sx in (-1, 1):
        parts.append(model.box((0.35, h - 0.2, 0.22), dark, (sx * (w / 2 - 0.3), 0, 3.85), 0, 0.02))
    parts.append(model.box((w - 1.0, h - 1.0, 0.04), deck, (0, 0, 3.88), 0, 0.01))
    cx, cy = -0.3, 0.0
    parts.append(model.cylinder(1.2, 0.09, iron, (cx, cy, 3.92), segments=48))                     # slewing ring and its teeth
    parts.append(model.cylinder(1.05, 0.1, dark, (cx, cy, 3.98), segments=48))
    parts.append(_bolts([(cx + 1.12 * math.cos(a), cy + 1.12 * math.sin(a), 4.01) for a in np.linspace(0, 6.28, 24, endpoint=False)], iron, 0.03, 0.0, seed))
    parts.append(model.box((1.5, 1.2, 0.28), body, (cx - 0.1, cy, 4.08), 0, 0.03))                  # machinery house
    parts.append(model.box((0.9, 0.8, 0.12), dark, (cx - 0.3, cy, 4.36), 0, 0.02))
    cab = model.box((1.0, 1.0, 1.0), body, (cx + 0.45, 0.85, 4.0), 0, 0.03)                         # cab to the side
    parts.append(cab)
    glass = mats.custom('brokenglass', lambda g: Surf(g.mix(hexc('#1B2423'), hexc('#3A4A48'), g.step(g.cells(g.p, 14), 0.1, 0.0)), 0.0, 0.8), wear=0.5, grime=0.6, wet=0.5, space='object', seed=seed)
    parts.append(model.box((0.92, 0.9, 0.05), glass, (cx + 0.45, 0.85, 5.0 - 0.01), 0, 0.005))
    for k in range(3):                                                                           # cab roof ribs
        parts.append(model.box((0.96, 0.05, 0.04), dark, (cx + 0.45, 0.55 + k * 0.3, 5.0 + 0.01), 0, 0.006))
    parts.append(model.box((0.9, 0.04, 0.45), dark, (cx + 0.45, 1.35, 4.45), 0, 0.006))
    ang = 73
    jib = _lattice(6.6, 0.55, 0.5, 11, iron, at=(cx + 0.9, 0.0, 4.2), rot=(0, -ang, 0))
    parts.append(jib)
    parts.append(model.tube([(cx + 0.9, 0.0, 4.5), (cx + 0.9 - 0.9, 0.0, 5.0)], 0.04, iron, per=0, sides=6))      # backstay frame
    tipx = cx + 0.9 + 6.6 * math.cos(math.radians(ang))
    tipz = 4.2 + 6.6 * math.sin(math.radians(ang))
    cable = mats.rope(wear=0.6, grime=0.8, wet=0.3, seed=seed, space='object')
    parts.append(model.tube([(tipx, 0.0, tipz - 0.2), (tipx + 0.35, 0.0, tipz * 0.6), (tipx + 0.5, 0.0, 4.5)], 0.02, cable, per=8, sides=6))
    parts.append(model.box((0.2, 0.16, 0.22), iron, (tipx + 0.5, 0.0, 4.3), 0, 0.02))
    parts.append(model.tube([(tipx + 0.5, 0, 4.3), (tipx + 0.5, 0.1, 4.15), (tipx + 0.5, 0.1, 4.05)], 0.03, iron, per=6, sides=6))
    for k in range(6):                                                                         # lattice cables down to the machinery
        parts.append(model.tube([(cx + 0.7, 0.0, 4.3), (cx + 0.9 + 0.12 * k * math.cos(math.radians(ang)), 0.0, 4.2 + 0.9 * k * math.sin(math.radians(ang)))], 0.008, cable, per=0, sides=4))
    return model.group(parts, (*at, 0), rot)


def water_tower(at=(0, 0), rot=0, seed=0, variant=0, w=4.0, h=4.0, height=5.0, **_):
    """Riveted round tank on a braced timber-and-iron frame, ladder up the side, a conical lid with a hatch and plated seams,
    a long leak stain running down from a split plate."""
    rng = _rng(seed)
    Rt = 1.75

    def tank_build(g):
        s = mats.painted_steel.surf(g, PAINTS['grey'], rust=0.45, fade=0.8)
        ang = g.math('ARCTAN2', g.local.y, g.local.x)
        rad = (g.local.x ** 2 + g.local.y ** 2) ** 0.5
        k = ((ang * (12 / (2 * math.pi))) + 0.5).frac()
        seam = g.step((k - 0.5).abs(), 0.42, 0.5)
        ring = g.step((((rad * (1 / 0.5)) + 0.5).frac() - 0.5).abs(), 0.43, 0.5)
        c = g.mix(s.color, shade(PAL['soot'], 0.45), (seam + ring).clamp() * 0.85)
        pl = g.cell_id(g.p, 1.2)
        c = c * (0.85 + pl * 0.3)
        leak = g.step(g.noise(g.p * (4.0, 4.0, 1.0), 0.7, 3), 0.4, 0.8) * g.step(g.local.y, -0.3, 0.8)
        c = g.mix(c, shade(PAL['rust_dark'], 1.0), leak * 0.75)
        c = g.mix(c, shade(PAL['soot'], 0.7), g.step(g.noise(g.p * (1.0, 8.0, 1.0), 1.2, 5, 0.7), 0.6, 0.95) * 0.5 * g.step(g.local.y, -0.9, 0.3))
        return Surf(c, s.h + (seam + ring).clamp() * 0.012, s.gloss, s.metal, under=s.under, under_gloss=s.under_gloss)
    tank_m = mats.custom('towertank', tank_build, wear=0.65, grime=0.8, wet=0.5, seed=seed, edge=0.02)
    frame = _steel(PAINTS['slate'], 0.6, 0.6, 0.7, 0.8, seed)
    iron = _iron(0.7, seed % 5)
    parts = []
    for k in range(8):                                                             # legs up to the tank belly, splayed in
        a = k * math.pi / 4 + math.pi / 8
        x0, y0 = 1.75 * math.cos(a), 1.75 * math.sin(a)
        parts.append(model.box((0.28, 0.28, 0.12), iron, (x0, y0, 0.0), math.degrees(a), 0.015))
        parts.append(model.tube([(x0, y0, 0.12), (x0 * 0.94, y0 * 0.94, 2.9)], 0.07, frame, per=0, sides=8))
    for z in (0.9, 1.9):
        ring = [(1.75 * 0.97 * math.cos(a), 1.75 * 0.97 * math.sin(a), z) for a in np.linspace(0, 2 * math.pi, 33)]
        parts.append(model.tube(ring, 0.035, iron, per=0, sides=6))
    for k in range(8):                                                             # diagonal rod bracing
        a0, a1 = k * math.pi / 4 + math.pi / 8, (k + 1) * math.pi / 4 + math.pi / 8
        sg = 1 if k % 2 else -1
        pa = (1.75 * 0.99 * math.cos(a0), 1.75 * 0.99 * math.sin(a0), 0.9 if sg > 0 else 1.9)
        pb = (1.75 * 0.97 * math.cos(a1), 1.75 * 0.97 * math.sin(a1), 1.9 if sg > 0 else 0.9)
        parts.append(model.tube([pa, pb], 0.018, iron, per=0, sides=5))
    parts.append(model.cylinder(Rt, 0.1, iron, (0, 0, 2.9), segments=64))               # tank floor ring
    tank_prof = [(0, 0), (1.6, 0), (1.72, 0.08), (Rt, 0.3), (Rt, 1.45), (Rt * 0.99, 1.6), (Rt * 0.78, 1.75), (Rt * 0.45, 1.9), (0.28, 2.03), (0.22, 2.06), (0.0, 2.08)]
    parts.append(model.lathe(tank_prof, tank_m, (0, 0, 3.0), segments=96, smooth=40))
    for k in range(12):                                                              # lid ribs following the cone
        a = k * math.pi / 6 + 0.13
        prof_pts = [(Rt * 0.99, 4.6), (Rt * 0.78, 4.75), (Rt * 0.45, 4.9), (0.28, 5.03)]
        parts.append(model.tube([(r_ * math.cos(a), r_ * math.sin(a), z_ + 0.02) for r_, z_ in prof_pts], 0.028, iron, per=0, sides=6))
    parts.append(model.lathe([(0, 0), (0.42, 0), (0.42, 0.1), (0.3, 0.2), (0.0, 0.25)], iron, (0.0, 0.0, 5.0), segments=24))
    parts.append(model.cylinder(0.14, 0.06, frame, (0.0, 0.0, 5.22), segments=16))
    rivets = [(Rt * f * math.cos(a), Rt * f * math.sin(a), 3.0 + z) for f, z in ((0.9, 1.65), (0.62, 1.83)) for a in np.linspace(0, 6.28, 36, endpoint=False)]
    parts.append(_bolts(rivets, iron, 0.022, 0.0, seed))
    la = math.radians(rng.uniform(150, 210))                                          # ladder, with its cage hoops, to the tank
    lx, ly = (Rt + 0.12) * math.cos(la), (Rt + 0.12) * math.sin(la)
    for dy in (-0.2, 0.2):
        parts.append(model.tube([(lx - math.sin(la) * dy * -1, ly + math.cos(la) * dy * -1 - 0.0, 0.1), (lx * 0.99, ly * 0.99, 4.7)], 0.025, iron, per=0, sides=6))
    for z in np.linspace(0.3, 4.5, 14):
        parts.append(model.tube([(lx + math.sin(la) * 0.2, ly - math.cos(la) * 0.2, z), (lx - math.sin(la) * 0.2, ly + math.cos(la) * 0.2, z)], 0.014, iron, per=0, sides=5))
    return model.group(parts, (*at, 0), rot)


def gantry_beam(at=(0, 0), rot=0, seed=0, variant=0, w=10.0, h=1.0, height=5.0, **_):
    """The top run of the Gantry Stair frame: a lattice truss seen from above. Two top chords tied by plates every half metre,
    diagonals showing between, a crane rail with its clips down the middle, a grating walk along one side."""
    steel = _steel(PAINTS['slate'], 0.6, 0.7, 0.7, 0.8, seed)
    iron = _iron(0.65, seed % 5)
    railm = mats.gunmetal(wear=0.5, grime=0.3, seed=seed, space='object', edge=0.012)
    grate = mats.custom('grate', lambda g: Surf(g.mix(hexc('#2A2926'), hexc('#4A4743'), g.step(((g.local.x * (1 / 0.07)) + 0.5).frac(), 0.5, 0.42) * g.step(((g.local.y * (1 / 0.07)) + 0.5).frac(), 0.5, 0.42))
                                                  * (0.8 + g.noise(g.p, 6, 3) * 0.4), 0.0, 0.35), wear=0.6, grime=0.8, wet=0.4, space='object', seed=seed, edge=0.01)
    parts = []
    zt, zb = 4.8, 4.0
    for sy in (-0.38, 0.38):
        parts.append(model.box((w, 0.14, 0.16), steel, (0, sy, zt - 0.16), 0, 0.02))
        parts.append(model.box((w, 0.14, 0.14), steel, (0, sy, zb), 0, 0.02))
    bays = int(w / 0.8)
    for i in range(bays):
        x0, x1 = -w / 2 + w * i / bays, -w / 2 + w * (i + 1) / bays
        for sy in (-0.38, 0.38):
            a, b = ((x0, sy, zb + 0.05), (x1, sy, zt - 0.1)) if i % 2 == 0 else ((x0, sy, zt - 0.1), (x1, sy, zb + 0.05))
            parts.append(model.tube([a, b], 0.03, steel, per=0, sides=6))
        parts.append(model.box((0.1, 0.9, 0.1), steel, (x0, 0, zt - 0.13), 0, 0.012))
        a, b = ((x0, -0.38, zb), (x1, 0.38, zb)) if i % 2 == 0 else ((x0, 0.38, zb), (x1, -0.38, zb))
        parts.append(model.tube([a, b], 0.022, iron, per=0, sides=5))
    parts.append(model.box((w, 0.2, 0.05), iron, (0, 0, zt), 0, 0.008))
    parts.append(model.box((w - 0.1, 0.055, 0.09), railm, (0, 0, zt + 0.05), 0, 0.012))
    for x in np.linspace(-w / 2 + 0.2, w / 2 - 0.2, 19):
        parts.append(model.box((0.06, 0.16, 0.025), iron, (x, 0, zt + 0.05), 0, 0.004))
    parts.append(model.box((w - 0.2, 0.28, 0.03), grate, (0, 0.62, zt - 0.1), 0, 0.006))
    for x in np.linspace(-w / 2 + 0.3, w / 2 - 0.3, 6):                              # handrail posts
        parts.append(model.box((0.04, 0.04, 0.5), iron, (x, 0.74, zt - 0.1), 0, 0.005))
    parts.append(model.tube([(-w / 2 + 0.3, 0.74, zt + 0.4), (w / 2 - 0.3, 0.74, zt + 0.4)], 0.02, iron, per=0, sides=6))
    return model.group(parts, (*at, 0), rot)


def gantry_stair(at=(0, 0), rot=0, seed=0, variant=0, w=3.0, h=2.0, height=4.0, **_):
    """Open steel stair of the gantry, climbing toward -x (the map turns it to climb north): two cheek stringers, pressed
    treads with pale worn nosings, handrails, a landing at the top. You see through between the treads."""
    steel = _steel(PAINTS['slate'], 0.55, 0.7, 0.7, 0.8, seed)
    iron = _iron(0.6, seed % 5)
    tread = mats.custom('tread', lambda g: Surf(g.mix(shade(hexc('#3E3C39'), 1.0), hexc('#6C6A63'), g.step(((g.local.x * (1 / 0.25)) + 0.5).frac(), 0.12, 0.0)) * (0.75 + g.noise(g.p, 5, 4) * 0.5)
                                                 * (0.8 + 0.2 * g.step(((g.local.y * (1 / 0.05)) + 0.5).frac(), 0.5, 0.35)),
                                                 g.step(((g.local.y * (1 / 0.05)) + 0.5).frac(), 0.5, 0.35) * 0.008, 0.3),
                        wear=0.7, grime=0.8, wet=0.5, space='object', seed=seed, edge=0.012)
    n = 11
    run = (w - 0.6) / n
    rise = (height - 0.5) / n
    parts = []
    xb = w / 2 - 0.1
    for sy in (-0.55, 0.55):
        ang = math.degrees(math.atan2(rise * n, run * n))
        L = math.hypot(run * n, rise * n)
        cxm, czm = xb - run * n / 2, 0.15 + rise * n / 2
        st = model.box((L, 0.06, 0.3), steel, (0, 0, -0.15), 0, 0.01)
        parts.append(model.group([st], (cxm, sy, czm), (0, ang, 0)))
        parts.append(model.box((0.06, 0.06, 0.9), iron, (xb - 0.05, sy * 1.0, 0.2), 0, 0.008))
    for k in range(n):
        x = xb - run * (k + 0.5)
        z = 0.2 + rise * (k + 1) - 0.04
        parts.append(model.box((run - 0.02, 1.06, 0.045), tread, (x, 0, z), 0, 0.008))
    topx = -w / 2 + 0.3
    parts.append(model.box((0.6, 1.2, 0.05), tread, (topx, 0, 0.2 + rise * n), 0, 0.008))
    for sy in (-0.6, 0.6):                                                           # handrails parallel to the flight
        pts = [(xb, sy, 0.2 + 0.9), (-w / 2 + 0.05, sy, 0.2 + rise * n + 0.9)]
        parts.append(model.tube(pts, 0.022, iron, per=0, sides=6))
        for k in range(0, n + 1, 3):
            x = xb - run * k
            z = 0.2 + rise * k
            parts.append(model.tube([(x, sy, z), (x, sy, z + 0.9)], 0.017, iron, per=0, sides=5))
    return model.group(parts, (*at, 0), rot)


def gantry_leg(at=(0, 0), rot=0, seed=0, variant=0, w=3.0, h=2.0, height=4.0, **_):
    """Braced leg of the gantry frame under its beam: four posts, cross braces, a head plate, and bogie wheels at the foot
    that ride a rail."""
    steel = _steel(PAINTS['slate'], 0.6, 0.7, 0.7, 0.8, seed)
    iron = _iron(0.65, seed % 5)
    railm = mats.gunmetal(wear=0.5, grime=0.3, seed=seed, space='object', edge=0.012)
    parts = [model.box((w - 0.2, 0.3, 0.12), iron, (0, 0, 0.0), 0, 0.02)]
    xs, ys = (-w / 2 + 0.4, w / 2 - 0.4), (-0.55, 0.55)
    for x in xs:
        for y in ys:
            parts.append(model.box((0.28, 0.28, 3.4), steel, (x, y, 0.25), 0, 0.02))
    for sy in ys:
        for z0, z1 in ((0.5, 2.0), (2.0, 3.4)):
            parts.append(model.tube([(xs[0], sy, z0), (xs[1], sy, z1)], 0.03, iron, per=0, sides=6))
            parts.append(model.tube([(xs[1], sy, z0), (xs[0], sy, z1)], 0.03, iron, per=0, sides=6))
    for z in (0.7, 2.0, 3.3):
        for x in xs:
            parts.append(model.tube([(x, ys[0], z), (x, ys[1], z)], 0.035, iron, per=0, sides=6))
    parts.append(model.box((w - 1.0, h - 1.1, 0.14), steel, (0, 0, 3.66), 0, 0.02))
    for x in xs:
        parts.append(model.box((0.46, 1.4, 0.1), iron, (x, 0, 3.66), 0, 0.015))
    parts.append(model.box((w - 0.5, 0.2, 0.06), iron, (0, 0, 3.8), 0, 0.01))
    parts.append(_bolts([(x, y, 3.82) for x in np.linspace(-w / 2 + 0.3, w / 2 - 0.3, 7) for y in (-0.5, 0.5)], iron, 0.025, 0.0, seed))
    for sx in (-1, 1):                                                               # bogies: wheels on a rail running along x
        parts.append(model.box((0.6, 1.5, 0.12), steel, (sx * 0.95, 0, 0.12), 0, 0.02))
        for dx in (-0.2, 0.2):
            for sy in (-1, 1):
                parts.append(model.cylinder(0.14, 0.12, railm, (sx * 0.95 + dx, sy * 0.7 - 0.06, 0.14), (-90, 0, 0), segments=24))
    parts.append(model.box((w - 0.2, 0.08, 0.05), railm, (0, 0.7, 0.0), 0, 0.01))
    parts.append(model.box((w - 0.2, 0.08, 0.05), railm, (0, -0.7, 0.0), 0, 0.01))
    return model.group(parts, (*at, 0), rot)


PROPS.update(freight_box=freight_box, crate=crate, rail_track=rail_track, wagon=wagon, buffer_stop=buffer_stop,
             sleeper_stack=sleeper_stack, signal_post=signal_post, cable_spool=cable_spool, pallet_stack=pallet_stack,
             pipe_stack=pipe_stack, barrel_rack=barrel_rack, oil_tank=oil_tank, quay_crane=quay_crane, water_tower=water_tower,
             gantry_beam=gantry_beam, gantry_stair=gantry_stair, gantry_leg=gantry_leg)
