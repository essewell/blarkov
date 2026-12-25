"""Fixed props of the map, one builder per kind in the map JSON. Each takes (at, rot, seed, **size) in Blender metres
and degrees, builds the thing standing on z = 0 and returns the group. The baker uses them inside ground chunks, and
sprites.py renders the same builders as prop/<kind> sprites, so a prop looks the same wherever it appears.
"""
import math

import numpy as np

from lib import fields, mats, model
from lib.mats import PAL, Surf
from lib.nodes import shade


def _paint(name, color, rust=0.4, fade=0.5, wear=0.5, seed=0):
    return mats.painted_steel(color=color, rust=rust, fade=fade, wear=wear, seed=seed, space='object')


def barrel(at=(0, 0), rot=0, seed=0, **_):
    """Oil drum. Hand dressed variants live in art/props/yard.py; this one is lighter, for use in chunks."""
    rng = np.random.default_rng(seed)
    color = ('oxide', 'bottle', 'steel')[seed % 3]
    r, h = 0.29, 0.86
    prof = [(0, 0), (r - 0.02, 0), (r, 0.02), (r, 0.3), (r + 0.012, 0.31), (r, 0.33), (r, 0.55), (r + 0.012, 0.57), (r, 0.59),
            (r, h - 0.03), (r + 0.008, h - 0.012), (r - 0.012, h), (r - 0.02, h - 0.03), (0.0, h - 0.03)]
    body = model.lathe(prof, _paint('drum', color, 0.5, 0.6, 0.5, seed), segments=40, smooth=30)
    lid = model.cylinder(0.05, 0.02, mats.galvanised(rust=0.5), (0.13, 0.08, h - 0.035), segments=14)
    return model.group([body, lid], (*at, 0), rot + rng.uniform(0, 360))


def crate(at=(0, 0), rot=0, seed=0, w=1.0, h=1.0, height=1.0, **_):
    """Slatted shipping crate, 1 m high. w and h are the footprint."""
    rng = np.random.default_rng(seed)
    plank = mats.planks(board=0.12, wear=0.6, grime=0.4, seed=seed, space='object')
    dark = mats.worn_wood(wear=0.7, grime=0.5, seed=seed + 1)
    ww, hh = max(0.5, w - 0.06), max(0.5, h - 0.06)
    parts = [model.box((ww, hh, height - 0.06), dark, (0, 0, 0.03), bevel=0.01)]
    for i in range(int((height - 0.06) / 0.16)):                                  # side slats stand proud of the frame
        z = 0.03 + 0.16 * i + 0.02
        for sx, sy, lx, ly in ((0, hh / 2, ww, 0.025), (0, -hh / 2, ww, 0.025), (ww / 2, 0, 0.025, hh), (-ww / 2, 0, 0.025, hh)):
            parts.append(model.box((lx + 0.02, ly + (0.01 if lx > ly else 0), 0.13), plank, (sx, sy, z), bevel=0.006))
    n = max(2, round(ww / 0.15))
    for i in range(n):                                                              # lid boards, a little uneven
        y = -hh / 2 + hh * (i + 0.5) / n
        parts.append(model.board(ww + 0.02, hh / n - 0.008, 0.03, plank, seed + i, (0, y, height - 0.05), rng.normal(0, 1.2), 0.005))
    for sx in (-ww * 0.35, ww * 0.35):
        parts.append(model.box((0.07, hh + 0.02, 0.025), dark, (sx, 0, height - 0.02), bevel=0.004))
    return model.group(parts, (*at, 0), rot)


def freight_box(at=(0, 0), rot=0, seed=0, w=5.0, h=2.0, height=2.6, **_):
    """Corrugated shipping container, painted. w along x, h along y before rotation."""
    color = ('oxide', 'bottle', 'steel', 'bottle', 'oxide')[seed % 5]
    paint = mats.corrugated(modelled=False, color=color, rust=0.5, axis='y', seed=seed, wear=0.5, grime=0.5, space='object')
    rim = _paint('rim', color, 0.5, 0.5, 0.6, seed)
    body = model.box((w, h, height - 0.08), paint, (0, 0, 0.04), bevel=0.02)
    roof = model.box((w - 0.04, h - 0.04, 0.05), mats.corrugated(modelled=False, color=color, rust=0.7, axis='x', seed=seed + 2,
                                                                 wear=0.6, grime=0.6, space='object'), (0, 0, height - 0.06), bevel=0.01)
    parts = [body, roof]
    for sx in (-1, 1):                                                                # top rails and corner posts
        parts.append(model.box((w + 0.02, 0.1, 0.1), rim, (0, sx * (h / 2 - 0.04), height - 0.1), bevel=0.012))
        for sy in (-1, 1):
            parts.append(model.box((0.15, 0.15, height), rim, (sy * (w / 2 - 0.05), sx * (h / 2 - 0.05), 0), bevel=0.012))
    return model.group(parts, (*at, 0), rot)


def hand_pump(at=(0, 0), rot=0, seed=0, **_):
    """A fuel pump on a concrete island: pumps stand on 'crate' tiles in the map, so the island is the tile. No two alike:
    one stands whole, one has been hit and leans with its hose dragged out across the slab, one has lost its glass and has a
    bucket under a dropped nozzle."""
    v = seed % 3
    base = mats.concrete(crack=0.5, stain=0.8, grime=0.6, wear=0.6, seed=seed, space='object')
    paint = _paint('pump', ('oxide', 'bottle', 'steel')[v], 0.55 + 0.1 * v, 0.65, 0.6, seed)
    body = _paint('pumpb', 'steel', 0.45, 0.5, 0.5, seed + 1)
    glass = mats.glass(dirt=0.8)
    rubber = mats.rubber(wear=0.4 + 0.2 * v, grime=0.5)
    top = [model.box((0.5, 0.34, 0.9), paint, (0, 0, 0.12), bevel=0.02), model.box((0.46, 0.30, 0.06), body, (0, 0, 1.02), bevel=0.012)]
    if v != 2:
        top.append(model.box((0.24, 0.02, 0.2), glass, (0, 0.17, 0.62), bevel=0.004))
    top.append(model.tube([(0.0, 0, 0.9), (0.18, 0, 1.18), (0.36, 0, 1.12), (0.32, 0, 0.85) if v != 2 else (0.34, 0, 0.5)], 0.018, rubber, per=6))
    parts = [model.box((0.95, 0.95, 0.12), base, (0, 0, 0), bevel=0.03)]
    if v == 1:
        parts.append(model.group(top, (0, 0, 0), (0, 9, 4)))
        parts.append(model.tube([(0.30, 0, 0.88), (0.5, 0.25, 0.3), (0.62, 0.7, 0.13), (0.1, 0.9, 0.13), (-0.3, 0.6, 0.13)], 0.022, rubber, per=8))
        parts.append(model.cylinder(0.025, 0.14, body, (-0.3, 0.6, 0.13), (0, 90, 70), segments=10))
    elif v == 2:
        parts += top
        parts.append(model.tube([(0.34, 0, 0.5), (0.42, 0.15, 0.3), (0.5, 0.3, 0.14)], 0.022, rubber, per=8))
        parts.append(model.cylinder(0.025, 0.14, body, (0.5, 0.3, 0.14), 40, segments=10))
        parts.append(model.cylinder(0.14, 0.3, _paint('bucket', 'steel', 0.7, 0.7, 0.6, seed + 2), (0.55, 0.38, 0.12), segments=18))
    else:
        parts += top
        parts.append(model.tube([(0.30, 0, 0.88), (0.45, 0.2, 0.5), (0.4, 0.32, 0.14), (0.15, 0.4, 0.13)], 0.022, mats.rubber(wear=0.6, grime=0.5), per=8))
        parts.append(model.cylinder(0.025, 0.14, body, (0.15, 0.4, 0.13), 90, segments=10))
    return model.group(parts, (*at, 0), rot)


def bollard(at=(0, 0), rot=0, seed=0, **_):
    paint = _paint('bollard', 'steel', 0.6, 0.5, 0.7, seed)
    body = model.lathe([(0, 0), (0.15, 0), (0.15, 0.04), (0.1, 0.1), (0.1, 0.5), (0.13, 0.54), (0.13, 0.62), (0.09, 0.66), (0, 0.67)],
                       paint, segments=24)
    return model.group([body], (*at, 0), rot)


def lamp_post(at=(0, 0), rot=0, seed=0, lit=False, **_):
    """Seen from above: a thin pole leaning a few degrees away from its concrete foot and a narrow dark shade at the top, with the
    bulb's edge showing under it. Local +y is the way the head leans."""
    rng = np.random.default_rng(seed)
    iron = _paint('lamp', 'soot', 0.12, 0.3, 0.45, seed)
    lean = math.radians(rng.uniform(4, 8))
    top = (rng.normal(0, 0.04), 3.5 * math.sin(lean))
    z = 3.5 * math.cos(lean)
    pole = model.tube([(0, 0, 0.0), (top[0] * 0.3, top[1] * 0.3, z * 0.3), (top[0] * 0.65, top[1] * 0.65, z * 0.65), (*top, z)], 0.05, iron, sides=10, per=6)
    foot = model.box((0.34, 0.34, 0.3), mats.concrete(crack=0.6, grime=0.8, wear=0.7, seed=seed % 5, space='object'), (0, 0, 0), bevel=0.03)
    reach = (top[0], top[1] + 0.3, z + 0.08)
    arm = model.tube([(*top, z - 0.05), (top[0], top[1] + 0.12, z + 0.1), reach], 0.03, iron, sides=8, per=6)
    hood = model.box((0.22, 0.38, 0.06), iron, reach, bevel=0.02)
    glow = mats.custom('lampglow', lambda g: Surf(shade(PAL['lamp'], 1.1 if lit else 0.9), 0.0, 0.4, emit=0.0), space='object')
    lamp = model.cylinder(0.1, 0.05, glow, (reach[0], reach[1] + 0.12, reach[2] - 0.06), bevel=0.01, segments=16)
    return model.group([pole, foot, arm, hood, lamp], (*at, 0), rot)


def rope_coil(at=(0, 0), rot=0, seed=0, **_):
    rope = mats.rope(wear=0.5, grime=0.5, seed=seed, space='object')
    rng = np.random.default_rng(seed)
    turns, parts = 6, []
    for k in range(turns):
        r = 0.18 + 0.032 * k
        pts = [(math.cos(a) * r, math.sin(a) * r, 0.022 + 0.004 * k + rng.normal(0, 0.003)) for a in np.linspace(0, 2 * math.pi, 18)]
        parts.append(model.tube(pts + pts[:1], 0.017, rope, per=0, sides=6))
    tail = model.tube([(0.3, 0.0, 0.03), (0.45, -0.1, 0.02), (0.62, -0.02, 0.018), (0.8, 0.1, 0.018)], 0.017, rope, per=6, sides=6)
    return model.group(parts + [tail], (*at, 0), rot)


def net_pile(at=(0, 0), rot=0, seed=0, **_):
    """A heap of fishing net: a lumpy mound of web, wet and dark."""
    mat = mats.custom('net', lambda g: Surf(g.mix(shade(PAL['webbing'], 0.55), shade(PAL['silt'], 0.8), g.noise(g.p, 20, 4)),
                                            g.noise(g.p, 70, 2) * 0.012, 0.35), wear=0.0, grime=0.5, wet=0.5, space='object', seed=seed)
    float_mat = mats.custom('floats', lambda g: Surf(shade(PAL['oxide'], 0.9), 0.0, 0.3), space='object')

    def z(x, y):
        return np.maximum(0, 1 - (x / 0.45) ** 2 - (y / 0.32) ** 2) ** 0.7 * 0.24 + model.crumple(x, y, 5, 0.04, seed)
    heap = model.grid((1.0, 0.8), z, mat, 50, (0, 0, 0.0), smooth=80, inside=lambda x, y: (x / 0.5) ** 2 + (y / 0.4) ** 2 < 1.0 - 0.15 * model.crumple(x, y, 3, 1.0, 4))
    rng = np.random.default_rng(seed)
    floats = [model.cylinder(0.035, 0.09, float_mat, (rng.uniform(-0.3, 0.3), rng.uniform(-0.2, 0.2), 0.12), rng.uniform(0, 180),
                             segments=12) for _ in range(5)]
    return model.group([heap] + floats, (*at, 0), rot)


def sack_stack(at=(0, 0), rot=0, seed=0, **_):
    sack = mats.canvas(wear=0.5, grime=0.6, seed=seed, space='object')
    rng = np.random.default_rng(seed)
    parts = []
    for i, (x, y, z, a) in enumerate(((-0.22, 0, 0, 6), (0.22, 0.02, 0, -4), (0, 0.0, 0.2, 14), (-0.1, 0.0, 0.4, -9))):
        def lump(xx, yy):
            return np.maximum(0, 1 - (xx / 0.34) ** 2 - (yy / 0.22) ** 2) ** 0.55 * 0.22 + model.crumple(xx, yy, 6, 0.012, seed + i)
        parts.append(model.grid((0.72, 0.5), lump, sack, 40, (x, y, z), a, smooth=80, inside=lambda xx, yy: (xx / 0.36) ** 2 + (yy / 0.25) ** 2 < 1.0))
    return model.group(parts, (*at, 0), rot)


def shelving(at=(0, 0), rot=0, seed=0, length=4.0, depth=0.275, height=2.2, goods=True, **_):
    """A run of timber shelves against a wall, `length` along x and `depth` along y. Top view: the top shelf with whatever
    is stacked on it, tins and boxes and rope. Stands on z = 0 with its back at y = -depth / 2."""
    rng = np.random.default_rng(seed)
    wood = mats.worn_wood(wear=0.35, grime=0.45, seed=seed, space='object', edge=0.008)
    dark = mats.worn_wood(wear=0.4, grime=0.5, seed=seed + 3, edge=0.01)
    parts = []
    bays = max(1, round(length / 0.9))
    for i in range(bays + 1):
        x = -length / 2 + length * i / bays
        parts.append(model.box((0.05, depth, height), dark, (x, 0, 0), bevel=0.006))
    for k, z in enumerate(np.linspace(0.25, height, 5)):
        parts.append(model.box((length, depth - 0.01, 0.03), wood, (0, 0, z - 0.03), bevel=0.005))
    if goods:
        tin = mats.painted_steel(color='steel', rust=0.5, fade=0.8, wear=0.5, grime=0.5, seed=seed, space='object')
        box_m = mats.canvas(wear=0.6, grime=0.6, seed=seed + 2, space='object')
        lamp_m = mats.brass(wear=0.5, grime=0.5, seed=seed)
        ropem = mats.rope(wear=0.5, grime=0.5, seed=seed, space='object')
        for z in np.linspace(0.25, height, 5):
            x = -length / 2 + 0.08
            while x < length / 2 - 0.1:
                kind = rng.random()
                gap = rng.uniform(0.05, 0.3)
                if kind < 0.12:                                                        # an empty stretch of shelf
                    x += rng.uniform(0.2, 0.5)
                    continue
                if kind < 0.45:
                    for j in range(rng.integers(2, 5)):
                        parts.append(model.cylinder(0.04, 0.1, tin, (x + 0.085 * j, rng.uniform(-0.04, 0.04), z), segments=12))
                    x += 0.09 * 3 + gap
                elif kind < 0.7:
                    w = rng.uniform(0.14, 0.28)
                    parts.append(model.box((w, depth - 0.06, rng.uniform(0.1, 0.22)), box_m, (x + w / 2, 0, z), rng.normal(0, 4), 0.008))
                    x += w + gap
                elif kind < 0.85:
                    parts.append(model.cylinder(0.075, 0.12, lamp_m, (x + 0.08, 0, z), segments=14))
                    x += 0.18 + gap
                else:
                    parts.append(model.cylinder(0.1, 0.07, ropem, (x + 0.1, 0, z), segments=16))
                    x += 0.22 + gap
    return model.group(parts, (*at, 0), rot)


BUILDERS = {k: v for k, v in dict(barrel=barrel, crate=crate, freight_box=freight_box, hand_pump=hand_pump, bollard=bollard,
                                  lamp_post=lamp_post, rope_coil=rope_coil, net_pile=net_pile, sack_stack=sack_stack).items()}
