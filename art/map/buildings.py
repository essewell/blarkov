"""Buildings from tile data: walls, windows, door frames and roofs, parametrised by a building type.

A type is a dict of materials and sizes, picked by the roof's name. New buildings in the map get a style from STYLES by
the first matching keyword, or DEFAULT. Walls follow Map.runs(), so any layout the map has is built the same way.
"""
import math

import numpy as np

from lib import fields, mats, model
from lib.mats import PAL, Surf
from lib.nodes import shade

import mapdata as md
import roofs

W = dict(space='world')

STYLES = {
    'north house': dict(wall='brick', face='lime', tint='cold', roof='slate', roof_color='slate', rise=2.3, missing=0.16, plinth=True, wood='plank', window='sash',
                        step='stone', collapse=(22, 23, 26, 27), moss=1.7, tarp=1, soot=0.8, stack_down=True),
    'south house': dict(wall='brick', face='lime', tint='warm', roof='slate', roof_color='slate', rise=2.3, missing=0.05, plinth=True, wood='plank', window='sash', step='stone',
                        moss=0.45, iron_patch=2, stovepipe=True, soot=1.35, stack_down=False),
    'chandlery': dict(wall='brick', face='lime', roof='corrugated', roof_color='rust', rise=0.9, missing=0.05, plinth=True, wood='plank', window='shop', step='stone'),
    'hostel': dict(wall='brick', face='lime', roof='slate', roof_color='slate', rise=2.3, missing=0.08, plinth=True, wood='plank', window='sash', step='stone'),
    'hut': dict(wall='wood', face=None, roof='timber', roof_alt='corrugated', roof_color='rust', rise=0.7, missing=0.12, plinth=False, wood='worn', window='boarded', step='plank'),
    'cannery': dict(wall='block', face=None, roof='flat', roof_color='bitumen', rise=0.0, missing=0.0, plinth=True, wood='plank', window='factory', step='ramp'),
    'store': dict(wall='block', face=None, roof='panel', roof_color='galvanised', rise=0.0, missing=0.0, plinth=True, wood='plank', window='slit', step='ramp'),
    'pump': dict(wall='block', face='lime', roof='slab', roof_color='concrete', rise=0.0, missing=0.0, plinth=True, wood='plank', window='slit', step='slab'),
}
DEFAULT = STYLES['hostel']


def style_for(name):
    n = (name or '').lower()
    for key, st in STYLES.items():
        if key in n:
            return st
    return DEFAULT


def _lime(seed, tint):
    """Limewash by house: the north house is cold, green and wet to the touch; the south house is warm cream gone yellow with smoke."""
    if tint == 'cold':
        def cold(g):
            s = mats.limewash.surf(g, flake=0.6)
            s.color = s.color * g.vec(0.78, 0.96, 0.86) * 0.9
            s.gloss = s.gloss + 0.18
            return s
        return mats.custom('lime_cold', cold, wear=0.55, grime=0.65, wet=0.35, seed=seed, **W)
    if tint == 'warm':
        def warm(g):
            s = mats.limewash.surf(g, flake=0.4)
            s.color = s.color * g.vec(1.1, 0.97, 0.78)
            return s
        return mats.custom('lime_warm', warm, wear=0.5, grime=0.5, seed=seed, **W)
    return mats.limewash(flake=0.55, grime=0.55, wear=0.55, seed=seed, **W)


def _mat(kind, seed=0):
    if kind == 'brick':
        def dull(g):
            s = mats.brick.surf(g)
            s.color = g.mix(s.color * 0.5, shade(PAL['silt'], 0.7), 0.36)                   # tide-stained, not new
            return s
        return mats.custom('brick_dull', dull, wear=0.75, grime=0.95, seed=seed, **W)
    if kind == 'block':
        return mats.concrete(crack=0.5, stain=0.7, grime=0.5, wear=0.6, seed=seed, **W)
    if kind == 'lime':
        return mats.limewash(flake=0.55, grime=0.55, wear=0.55, seed=seed, **W)
    return mats.planks(board=0.2, wear=0.7, grime=0.6, seed=seed, **W)


def build_walls(m, win):
    """Every wall, window and door frame whose run touches the window `win` (game tiles)."""
    x0, y0, x1, y1 = win
    out = []
    for ax, ay, bx, by, t, orient in m.runs('lmjq'):
        if max(ax, bx) + 0.5 < x0 or min(ax, bx) - 0.5 > x1 or max(ay, by) + 0.5 < y0 or min(ay, by) - 0.5 > y1:
            continue
        if t in 'lm' and orient == 'h':
            ax, bx = _flush(m, ax, bx, int(ay))
        room = m.roof_at(int(min(ax, bx)), int(min(ay, by)))
        st = style_for(room['name'] if room else None)
        seed = md.seed_at(min(ax, bx) * 2, min(ay, by) * 2, 1)
        a, b = md.bpoint(ax, ay), md.bpoint(bx, by)
        if t == 'l':
            brick = _mat(st['wall'], seed % 7)
            if st['wall'] == 'wood':
                out += _timber_wall(a, b, seed)
                continue
            face = _lime(seed % 5, st.get('tint')) if st['face'] else None
            core = mats.concrete(crack=0, grime=0.7, **W)
            plinth = mats.concrete(crack=0.5, stain=0.8, grime=0.7, wear=0.7, **W) if st['plinth'] else None
            exposed = room is None                          # a yard wall has no roof to keep the weather off it
            out += model.wall(a, b, brick, face=face, plinth=plinth, core=core, broken=0.3 + 0.3 * (seed % 5) / 4 if exposed else 0.0,
                              seed=seed, brick=(0.225, 0.105) if st['wall'] == 'brick' else (0.4, 0.2))
            out += _coping(a, b, seed) if st['wall'] == 'brick' else _mortar_cap(a, b, seed)
            if exposed:
                out += _rubble(a, b, seed, brick)
        elif t == 'm':
            out += _timber_wall(a, b, seed)
        elif t == 'j':
            out += _window(a, b, st, seed)
        elif t == 'q':
            out += _door_frame(a, b, st, seed)
    return out


def _span(a, b):
    a, b = np.array(a, float), np.array(b, float)
    return (a + b) / 2, float(np.linalg.norm(b - a)), float(np.degrees(np.arctan2(b[1] - a[1], b[0] - a[0])))


def _flush(m, ax, bx, y):
    """A horizontal run ends flush with the outer face of a wall that runs north-south at its end instead of sticking out past it."""
    gap = 0.5 - 0.225
    walls = 'lmjq'

    def vertical(x):
        return any(m.tile(x, yy) in walls and m.tile(x - 1, yy) not in walls and m.tile(x + 1, yy) not in walls for yy in (y - 1, y + 1))
    return ax + (gap if vertical(int(ax)) else 0.0), bx - (gap if vertical(int(bx) - 1) else 0.0)


def _stone(seed, dark=0.5):
    """Old coping or mortar: dark, stained with soot streaks and moss, not pale slab."""
    def build(g):
        c = g.mix(shade(PAL['pewter'], dark), shade(PAL['soot'], 1.5), g.noise(g.p, 3.0, 4))
        c = g.mix(c, shade(PAL['soot'], 0.7), g.step(g.noise(g.p, 1.2, 3), 0.55, 0.8) * 0.75)
        c = g.mix(c, shade(PAL['sedge'], 0.42), g.step(g.noise(g.p, 5, 5), 0.52, 0.78) * 0.7)
        return Surf(c, g.noise(g.p, 40, 3) * 0.006, 0.14)
    return mats.custom('old_stone', build, wear=0.55, grime=0.75, seed=seed, **W)


def _coping(a, b, seed, top=3.0):
    """Stone coping along a brick wall: slabs of unequal length with hairline joints. Where it has gone, two to four
    slabs together, the bed of broken mortar shows instead of clean brick."""
    mid, length, ang = _span(a, b)
    rng = np.random.default_rng(seed + 5)
    cap, bed = _stone(seed % 5, 0.48), _stone(seed % 3 + 7, 0.62)
    d = np.array([math.cos(math.radians(ang)), math.sin(math.radians(ang))])
    slabs, u = [], -length / 2
    while u < length / 2 - 0.05:
        L = min(rng.uniform(0.7, 1.3), length / 2 - u)
        slabs.append((u, L))
        u += L
    gone = np.zeros(len(slabs), bool)
    for i, (u, L) in enumerate(slabs):                                       # coping goes only at the ends of a run: corners and doors
        if min(u + length / 2, length / 2 - u - L) < 1.6 and rng.random() < 0.55:
            gone[i] = True
    parts = []
    for i, ((u, L), lost) in enumerate(zip(slabs, gone)):
        if L <= 0.15:
            continue
        edge = not lost and ((i > 0 and gone[i - 1]) or (i + 1 < len(slabs) and gone[i + 1]))      # the slab beside a gap has snapped
        if edge:
            L, u = L * rng.uniform(0.55, 0.8), u + (0 if i + 1 < len(slabs) and gone[i + 1] else slabs[i][1] * 0.3)
        c = mid + d * (u + L / 2)
        if lost:
            seg = int(rng.integers(0, 10 ** 6))
            parts.append(model.grid((L, 0.44), lambda x, y, s=seg: 0.035 * fields.noise(x + c[0], y + c[1], 7.0, 3, s) + 0.012,
                                    bed, 28, (c[0], c[1], top - 0.04), ang))
        else:
            parts.append(model.box((L - rng.uniform(0.003, 0.012), rng.uniform(0.5, 0.54), rng.uniform(0.05, 0.09)), cap,
                                   (c[0] + rng.normal(0, 0.003), c[1] + rng.normal(0, 0.01), top - 0.01),
                                   ang + rng.normal(0, 0.4) + (rng.choice((-4, 4)) if edge else 0.0), 0.012))
    return [model.join(parts, 'coping')] if parts else []


def _mortar_cap(a, b, seed, top=3.0):
    """A block wall is capped with one rough bed of mortar. It has broken away in one or two places a wall, and there the
    blocks show nearly as dark as the mortar: pale blocks every tile or two read as misplaced tiles."""
    mid, length, ang = _span(a, b)
    bed, blocks = _stone(seed % 4 + 3, 0.62), _stone(seed % 4 + 9, 0.5)

    def gone(x, y):
        return fields.noise(x + mid[0], y + mid[1], 0.6, 3, seed) > 0.72

    def z(x, y):
        return np.where(gone(x, y), -0.12, 0.03 + 0.025 * fields.noise(x + mid[0], y + mid[1], 9.0, 3, seed + 1))
    out = [model.grid((length, 0.45), z, bed, 28, (mid[0], mid[1], top), ang)]
    out.append(model.grid((length, 0.45), lambda x, y: 0.004 + 0.02 * fields.noise(x + mid[0], y + mid[1], 14.0, 3, seed + 2), blocks, 28,
                          (mid[0], mid[1], top), ang, inside=gone))
    return out


def _rubble(a, b, seed, mat):
    """What fell off an unroofed wall lies along its foot."""
    mid, length, ang = _span(a, b)
    rng = np.random.default_rng(seed + 11)
    n = int(length * 6)
    if not n:
        return []
    d = np.array([math.cos(math.radians(ang)), math.sin(math.radians(ang))])
    nrm = np.array([-d[1], d[0]])
    u, v = rng.uniform(-length / 2, length / 2, n), rng.choice((-1, 1), n) * (0.3 + rng.exponential(0.12, n))
    p = mid + d * u[:, None] + nrm * v[:, None]
    obj = model.scatter([model.pebble(0.06, mat, s) for s in range(4)], np.column_stack([p, np.full(n, 0.02)]), seed, (0.5, 1.7), tilt=10, name='rubble')
    return [obj] if obj else []


def _timber_wall(a, b, seed):
    """A hut wall: grey boards, and posts at uneven intervals of 0.7 to 1.5 m, each its own thickness, a few out of true."""
    mid, length, ang = _span(a, b)
    rng = np.random.default_rng(seed + 3)
    wood = roofs.grey_wood(seed % 5, tar=0.8 if seed % 3 == 0 else 0.0)
    cap = mats.worn_wood(wear=0.8, grime=0.7, seed=seed % 3, **W)
    us, u = [-length / 2 + 0.08], -length / 2 + 0.08
    while u < length / 2 - 0.08:
        u = min(u + rng.uniform(0.7, 1.5), length / 2 - 0.08)
        us.append(u)
    if len(us) > 2 and us[-1] - us[-2] < 0.5:
        us.pop(-2)
    posts = [model.box((rng.uniform(0.12, 0.2), rng.uniform(0.44, 0.54), 3.0 + rng.normal(0, 0.06)), cap, (q, rng.normal(0, 0.012), 0), rng.normal(0, 2.0), 0.012) for q in us]
    body = model.box((length, 0.4, 2.95), wood, (0, 0, 0), bevel=0.012)
    return [model.group([body] + posts, mid, ang)]


def _window(a, b, st, seed):
    """From above a window is a low sill in the wall's line with a frame and glass in it. Each kind of building glazes differently."""
    mid, length, ang = _span(a, b)
    rng = np.random.default_rng(seed)
    kind = st.get('window', 'sash')
    sill = mats.concrete(crack=0.7, stain=0.9, grime=0.7, wear=0.8, **W)
    frame = mats.painted_steel(color='bottle', rust=0.5, fade=0.7, wear=0.7, seed=seed % 3, **W)
    timber = mats.worn_wood(wear=0.8, grime=0.6, seed=seed % 4, **W)
    glass = mats.glass(dirt=0.85)
    steel = mats.rusted_steel(clean=0.1, wear=0.5, grime=0.8, seed=seed % 3, **W)
    parts = [model.box((length, 0.45, 0.95), sill, (0, 0, 0), bevel=0.02)]
    if kind != 'boarded' and rng.random() < 0.5:                       # broken glass on the sill and the floor below
        for _ in range(int(rng.integers(4, 9))):
            sz = rng.uniform(0.03, 0.09)
            parts.append(model.box((sz, sz * rng.uniform(0.4, 1.0), 0.004), glass, (rng.uniform(-length / 2 + 0.05, length / 2 - 0.05), rng.uniform(-0.3, 0.3), 0.95),
                                   rng.uniform(0, 360), 0.001))
    if kind == 'slit':                                                  # a barred slot in a thick wall: dark glass, three bars
        parts.append(model.box((length - 0.3, 0.14, 0.04), glass, (0, 0, 1.0), bevel=0.003))
        parts += [model.box((0.03, 0.3, 0.03), steel, (u, 0, 1.0), bevel=0.004) for u in np.linspace(-length / 2 + 0.25, length / 2 - 0.25, 4)]
        parts.append(model.box((length, 0.08, 0.35), sill, (0, 0.18, 0.95), bevel=0.01))
        return [model.group(parts, mid, ang)]
    if kind == 'boarded':                                               # shutters nailed across: boards of unequal length and a gap of dark
        parts.append(model.box((length - 0.1, 0.12, 0.05), glass, (0, 0, 1.0), bevel=0.003))
        for i in range(int(rng.integers(2, 4))):
            u = rng.uniform(-length / 2 + 0.2, length / 2 - 0.2)
            parts.append(model.box((rng.uniform(0.3, 0.55), 0.12, 0.035), timber, (u, rng.normal(0, 0.03), 1.04 + 0.04 * i), rng.normal(0, 8), 0.005))
        return [model.group(parts, mid, ang)]
    if kind == 'factory':                                               # steel-framed lights in a grid, wired glass, a vent pane propped open
        n = max(3, round(length / 0.33))
        parts.append(model.box((length - 0.05, 0.1, 0.03), glass, (0, 0, 1.0), bevel=0.003))
        parts += [model.box((0.035, 0.14, 0.12), steel, (u, 0, 1.0), bevel=0.004) for u in np.linspace(-length / 2 + 0.03, length / 2 - 0.03, n + 1)]
        parts.append(model.box((length, 0.06, 0.1), steel, (0, 0.04, 1.0), bevel=0.004))
        if rng.random() < 0.5:
            parts.append(model.box((length / n, 0.2, 0.025), glass, (rng.choice((-1, 1)) * length * 0.25, 0.12, 1.1), 0, 0.003))
        return [model.group(parts, mid, ang)]
    parts.append(model.box((length - 0.06, 0.1, 1.15), frame if kind == 'shop' else timber, (0, 0, 0.95), bevel=0.01))
    parts.append(model.box((length - 0.16, 0.025, 1.0), glass, (0, 0, 1.0), bevel=0.003))
    for u in np.linspace(-length / 2 + 0.05, length / 2 - 0.05, 3 if kind == 'shop' else 4):
        parts.append(model.box((0.05, 0.12, 1.15), frame if kind == 'shop' else timber, (u, 0, 0.95), bevel=0.006))
    parts.append(model.box((length - 0.1, 0.5, 0.04), timber, (0, 0, 0.93), bevel=0.01))
    return [model.group(parts, mid, ang)]


def _door_frame(a, b, st, seed):
    """Two jambs and a worn threshold, shaped by what the building is. The leaf is a sprite so it can open."""
    mid, length, ang = _span(a, b)
    rng = np.random.default_rng(seed)
    wood = mats.worn_wood(wear=0.8, grime=0.7, seed=seed % 3, **W)
    step = mats.concrete(crack=0.8, stain=0.8, grime=0.8, wear=0.9, seed=seed % 5, **W)
    kind = st.get('step', 'slab')
    parts = []
    if kind == 'stone':                                                 # a worn stone step, dished in the middle, one corner chipped
        parts.append(model.box((length + 0.2, 0.9, 0.16), step, (0, 0, 0), 0, 0.03))
        parts.append(model.box((length - 0.1, 0.45, 0.03), mats.concrete(crack=0.2, stain=0.9, grime=0.9, wear=1.0, **W), (0, rng.normal(0, 0.03), 0.16), 0, 0.01))
    elif kind == 'ramp':                                                # a concrete lip for trolleys and a steel kick plate
        parts.append(model.box((length + 0.4, 1.2, 0.07), step, (0, 0, 0), 0, 0.03))
        parts.append(model.box((length, 0.1, 0.02), mats.rusted_steel(clean=0.15, wear=0.8, grime=0.8, **W), (0, 0, 0.07), 0, 0.005))
    elif kind == 'plank':                                               # two planks laid in the mud
        for k in (-1, 1):
            parts.append(model.box((length * 0.9, 0.3, 0.05), wood, (rng.normal(0, 0.04), 0.2 * k, 0), rng.normal(0, 2.5), 0.006))
    else:
        parts.append(model.box((length, 0.5, 0.05), step, (0, 0, 0), bevel=0.012))
    for s in (-1, 1):
        parts.append(model.box((0.13, 0.55, 3.0), wood, (s * (length / 2 - 0.065), 0, 0), bevel=0.01))
    return [model.group(parts, mid, ang)]


def build_roofs(m, win):
    """Roof meshes (a list of objects) for every roof rectangle touching `win`, from the roof's name."""
    x0, y0, x1, y1 = win
    out = []
    for r in m.roofs:
        if r['x'] + r['w'] < x0 or r['x'] > x1 or r['y'] + r['h'] < y0 or r['y'] > y1:
            continue
        st = style_for(r['name'])
        seed = md.seed_at(r['x'], r['y'], 2)
        if st.get('roof_alt') and seed % 2:                                  # huts were roofed with whatever came to hand
            st = {**st, 'roof': st['roof_alt']}
        eave = 0.35
        bounds = md.blender_area(r['x'] - eave, r['y'] - eave, r['x'] + r['w'] + eave, r['y'] + r['h'] + eave)
        out += roofs.build(r, st, bounds, 3.0, seed)
    return out
