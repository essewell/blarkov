"""Everything that is placed by hand or by the map's prop list: decals, structures, props, and the Chandlery's story.

dress(m, G, win)         soft things: mud flats, tracks, stains. Before the ground material is made.
solid(m, G, win, cx, cy) meshes standing on the ground: walls, props, clutter, the dinghy, reeds.

Collision honesty. The sim blocks only wall tiles and solid props, so decor on a walkable tile must be flat or low
(papers, boots, a blanket, a toppled stool). Bulky things are never invented here; they would lie about where you can walk.
"""
import math

import numpy as np

from lib import foliage, mats, model
from lib.mats import PAL, Surf
from lib.nodes import shade

import areas
import bridges
import buildings
import mapdata as md
import props
from fieldset import smooth

CHANDLERY = (14, 2, 31, 14)         # game tile box of the dressed building and its forecourt
CREEK = [(8.2, 4.6), (10.4, 6.0), (12.0, 7.6), (12.7, 9.4), (12.5, 11.5)]
DINGHY = (12.0, 6.0, -18)           # game x, y, heading in degrees (blender) of the one on the creek
BOLLARD = (14.5, 10.5)


def bp(x, y, z=0.0):
    return x, -y, z


def xy(x, y):
    return x, -y


def near(win, box, pad=0.0):
    return not (box[2] < win[0] - pad or box[0] > win[2] + pad or box[3] < win[1] - pad or box[1] > win[3] + pad)


# -- soft decor ------------------------------------------------------------------------------------------------------


def dress(m, G, win):
    F = G.F
    if near(win, (7, 3, 15, 13)):
        d = np.hypot((F.X - 11.8) / 3.2, (F.Y - 7.0) / 3.3)
        d = d + (G.F.noise(F.X, F.Y, 0.8, 3, 61) - 0.5) * 0.5
        G.boost('mud', smooth(d, 1.05, 0.45) * 14.0)                                # tidal flat behind the Chandlery
        F.line('puddle', CREEK, 0.9, 1.0, 0.5, 0.9, 62)                           # the creek, standing water
        F.line('puddle', [(11.0, 7.0), (12.2, 8.2)], 1.6, 0.9, 0.6, 0.6, 63)
        F.line('tracks', [(10.5, 9.6), (13.0, 10.2), (14.0, 10.6)], 0.5, 0.5, 0.5, 0.8, 64)   # mud dragged onto the concrete
    if near(win, CHANDLERY):
        for x in (17.5, 21.5, 25.5):                                              # fuel and oil round the pumps
            F.disc('oil', x + 0.1, 11.7, 0.9, 0.9, 0.7, 0.7, md.seed_at(x, 11))
            F.disc('oil', x - 0.7, 10.3, 0.35, 0.8, 0.7, 0.7, md.seed_at(x, 10))
        F.line('rut', [(25.8, 12.2), (24.5, 11.0), (21.0, 10.5), (17.2, 10.4), (14.5, 10.9)], 0.22, 0.9, 0.5, 0.6, 71)
        F.line('rut', [(26.2, 12.4), (24.9, 11.3), (21.2, 10.9), (17.4, 10.8), (14.8, 11.3)], 0.22, 0.9, 0.5, 0.6, 72)
        F.line('wear', [(19.5, 9.5), (19.5, 11.6)], 0.7, 0.9, 0.7, 0.9, 73)       # a path worn to the door
        F.line('wear', [(14.2, 10.7), (29.8, 10.7)], 1.1, 0.55, 0.8, 1.0, 74)
        F.prints('tracks', [(23.4, 6.5), (21.4, 7.1), (19.8, 7.9), (19.5, 9.2), (19.6, 10.6), (21.2, 11.5)], 0.78, (0.14, 0.34), 0.95, 5)
        F.prints('tracks', [(19.5, 10.4), (19.5, 8.3), (20.8, 6.3), (22.6, 6.6)], 0.8, (0.14, 0.34), 0.5, 6)   # the way in, older, fainter
        F.disc('tracks', 19.5, 9.5, 0.7, 0.8, 0.6, 0.8, 7)
        F.disc('dust', 20.4, 6.0, 2.8, 0.5, 0.9, 0.9, 8)
        F.disc('dust', 26.5, 6.1, 1.6, 0.6, 0.9, 0.9, 9)
        for i, (px, py, pr) in enumerate(((17.4, 8.1, 0.9), (22.6, 7.9, 0.7), (21.4, 5.7, 0.6), (26.0, 7.8, 0.8), (27.8, 5.6, 0.5), (23.2, 5.2, 0.6))):
            F.disc('oil' if i % 2 else 'dust', px, py, pr, 0.55, 0.9, 0.9, 20 + i)
        F.ellipse('oil', 17.2, 5.6, 0.55, 0.35, 15, 0.8, 0.6, 0.5, 10)             # the file cabinet's spilled ink and oil
        F.line('wear', [(26.0, 4.7), (27.0, 5.5), (27.6, 5.6)], 0.4, 0.8, 0.7, 0.7, 11)   # scraped floor in front of the safe
        F.ellipse('wear', 21.1, 4.8, 1.0, 0.5, 4, 0.6, 0.6, 0.4, 12)              # where someone slept
    if near(win, (14, 2, 31, 4)):
        F.disc('puddle', 18.2, 4.3, 0.28, 0.5, 0.8, 0.9, 75)                         # a leak under the roof


# -- small hand-made things ---------------------------------------------------------------------------------------------


def _paper(rng, at, n=1, area=(0.4, 0.4), tone=1.0):
    paper = mats.custom('paper', lambda g: Surf(g.mix(shade(PAL['chalk'], 0.52 * tone), shade(PAL['silt'], 1.15), g.noise(g.p, 18, 4)),
                                                g.noise(g.p, 50, 2) * 0.002, 0.18), grime=0.4, wet=0.2, space='object', seed=int(rng.integers(9)))
    out = []
    for _ in range(n):
        x, y = at[0] + rng.uniform(-area[0], area[0]), at[1] + rng.uniform(-area[1], area[1])
        out.append(model.box((rng.uniform(0.18, 0.24), rng.uniform(0.24, 0.30), 0.004), paper, bp(x, y, 0.001 + rng.uniform(0, 0.004)),
                             rng.uniform(0, 360), 0.0015, 1))
    return out


def _boots(at, rot):
    leather = mats.leather(wear=0.8, grime=0.8, wet=0.4, space='object')
    out = []
    for s, dy in ((0, 0.11), (1, -0.11)):
        sole = model.box((0.30, 0.1, 0.03), mats.rubber(wear=0.7, grime=0.8), (0, 0, 0), bevel=0.01)
        shaft = model.loft([(-0.1, 0, 0.1), (-0.07, 0, 0.26)], [(0.06, 0.05), (0.065, 0.055)], leather, 10)
        toe = model.loft([(-0.12, 0, 0.06), (0.1, 0, 0.045)], [(0.05, 0.05), (0.035, 0.045)], leather, 10)
        out.append(model.group([sole, shaft, toe], (0, dy + (0.06 if s else 0), 0), 0))
    return model.group(out, bp(*at), rot)


def _mug_kettle(at):
    tin = mats.enamel(color='chalk', wear=0.7, grime=0.7, space='object')
    black = mats.painted_steel(color='steel', rust=0.5, fade=0.4, wear=0.8, grime=0.7, space='object')
    mug = model.cylinder(0.045, 0.09, tin, (0.0, 0.0, 0.0), segments=14)
    kettle = model.lathe([(0, 0), (0.1, 0), (0.12, 0.05), (0.1, 0.16), (0.05, 0.2), (0, 0.21)], black, (0.35, 0.1, 0.07), segments=18)
    stove = model.cylinder(0.08, 0.07, mats.brass(wear=0.6, grime=0.6), (0.35, 0.1, 0.0), segments=14)
    spout = model.tube([(0.44, 0.1, 0.19), (0.52, 0.1, 0.22)], 0.015, black, per=0)
    return model.group([mug, stove, kettle, spout], bp(*at), 0)


def _stool_over(at, rot):
    wood = mats.worn_wood(wear=0.8, grime=0.7, space='object')
    seat = model.cylinder(0.15, 0.035, wood, (0, 0, 0.18), segments=18)
    legs = [model.tube([(math.cos(a) * 0.08, math.sin(a) * 0.08, 0.2), (math.cos(a) * 0.15, math.sin(a) * 0.15, 0.0)], 0.014, wood, per=0)
            for a in (0.4, 2.5, 4.6)]
    g = model.group([seat] + legs, (0, 0, 0), 0)
    g.rotation_euler = (math.radians(78), 0, 0)
    g.location = (0, 0, 0.17)
    return model.group([g], bp(*at), rot)


def _bedroll(at, rot, seed=3):
    """A mattress of green canvas with a wool blanket flung back off it, and a rolled coat for a pillow. Low: 0.12 m."""
    canvas = mats.canvas(color='webbing', wear=0.7, grime=0.8, seed=seed, space='object')
    wool = mats.custom('blanket', lambda g: Surf(g.mix(shade(PAL['wool'], 0.7), shade(PAL['silt'], 0.8),
                                                     g.step(((g.local.y * 7.0 + g.noise(g.p, 6, 3)).frac() - 0.5).abs(), 0.2, 0.3) * 0.6),
                                                  g.noise(g.p, 120, 2) * 0.004, 0.1), wear=0.3, grime=0.6, space='object', seed=seed)
    mattress = model.grid((1.9, 0.72), lambda x, y: np.maximum(0, 1 - (y / 0.36) ** 6) * np.maximum(0, 1 - (x / 0.95) ** 10) * 0.07 +
                          model.crumple(x, y, 8, 0.01, seed) * 0.6, canvas, 50, (0, 0, 0), smooth=80)
    blanket = model.grid((1.2, 0.8), lambda x, y: (np.maximum(0, 1 - (y / 0.4) ** 6) * 0.055 + 0.06 +
                                                  model.crumple(x, y, 4, 0.055, seed + 2)) * np.maximum(0, 1 - ((x - 0.2) / 0.6) ** 8) +
                         0.02 * smooth(x, 0.1, 0.6), wool, 60, (-0.2, 0.1, 0.0), 9, smooth=80)
    coat = model.loft([(0.72, 0.0, 0.1), (0.86, -0.03, 0.1)], [(0.075, 0.17), (0.07, 0.15)], mats.oilskin(wear=0.6, grime=0.7, space='object'), 14)
    return model.group([mattress, blanket, coat], bp(*at), rot)


def _rug(at, rot, size=(1.9, 1.2)):
    """Worn kilim: a flat wool rug with a border, very low. It lies on a walkable tile, so it must stay flat."""
    def build(g):
        u, v = g.local.x / size[0] + 0.5, g.local.y / size[1] + 0.5
        edge = g.step(g.vec(u - 0.5, v - 0.5, 0).abs().max(0) if False else (u - 0.5).abs().max((v - 0.5).abs()), 0.38, 0.4)
        band = g.step(((u * 5.0).frac() - 0.5).abs(), 0.22, 0.34)
        c = g.mix(shade(PAL['silt'], 0.62), shade(PAL['oxide'], 0.34), band * 0.6)
        c = g.mix(c, shade(PAL['eel'], 0.8), edge * 0.4)
        c = g.mix(c, shade(PAL['silt'], 0.7), g.step(g.noise(g.p, 9, 4), 0.45, 0.85) * 0.5)
        return Surf(c, g.noise(g.p, 150, 2) * 0.004, 0.08)
    rug = mats.custom('rug', build, wear=0.2, grime=0.7, space='object', seed=2)
    sheet = model.grid(size, lambda x, y: 0.012 + model.crumple(x, y, 3, 0.012, 5) + 0.01 * smooth(np.abs(x) / size[0] * 2, 0.8, 1.0), rug, 36,
                       (0, 0, 0), smooth=80)
    return model.group([sheet], bp(*at), rot)


def _chart(at, rot):
    paper = mats.custom('chart', lambda g: Surf(g.mix(shade(PAL['oilskin'], 0.8), shade(PAL['silt'], 1.1), g.noise(g.p, 8, 4)),
                                                g.noise(g.p, 60, 2) * 0.002, 0.2), grime=0.5, wet=0.2, space='object')
    sheet = model.grid((0.95, 0.65), lambda x, y: 0.004 + model.crumple(x, y, 4, 0.012, 9) + 0.02 * smooth(x, 0.2, 0.48), paper, 40, (0, 0, 0), smooth=80)
    weight = model.cylinder(0.04, 0.05, mats.brass(wear=0.7, grime=0.7), (-0.32, 0.18, 0.006), segments=12)
    return model.group([sheet, weight], bp(*at), rot)


def _coins(rng, at, n=9):
    brass = mats.brass(wear=0.7, grime=0.8)
    return [model.cylinder(0.012, 0.003, brass, bp(at[0] + rng.normal(0, 0.12), at[1] + rng.normal(0, 0.1), 0.001), rng.uniform(0, 90), 0.001, 12)
            for _ in range(n)]


def _jerrycan(at, rot):
    steel = mats.painted_steel(color='oxide', rust=0.6, fade=0.5, wear=0.7, grime=0.7, space='object')
    body = model.box((0.34, 0.16, 0.30), steel, (0, 0, 0), bevel=0.02)
    cap = model.cylinder(0.03, 0.04, steel, (0.1, 0.0, 0.3), segments=10)
    handle = model.box((0.1, 0.035, 0.05), steel, (-0.08, 0, 0.3), bevel=0.01)
    return model.group([body, cap, handle], bp(*at), rot)


def dinghy(at=(0, 0), rot=0, seed=0, variant=0, **_):
    """A clinker dinghy aground on the mud, a little over on its side: planked bowl, gunwale, three thwarts, a bailer."""
    hull_m = mats.planks(board=0.1, axis='x', color=('bottle', 'oxide')[variant % 2], wear=0.7, grime=0.8, wet=0.35, space='object', seed=4)
    inner_m = mats.worn_wood(wear=0.7, grime=0.9, wet=0.4, seed=6, space='object')
    trim = mats.worn_wood(wear=0.8, grime=0.8, seed=5, space='object')
    L = 1.65

    def half(x):
        u = np.clip(x / L, -1, 1)
        return 0.66 * np.maximum(1 - u ** 2, 0) ** 0.6 * (1 - 0.45 * np.maximum(u, 0)) + 0.02

    def bowl(x, y):
        q = np.clip(np.abs(y) / half(x), 0, 1)
        sheer = 0.34 - 0.1 * np.abs(np.clip(x / L, -1, 1)) ** 2 + 0.07 * np.maximum(x / L, 0)       # the bow lifts
        return 0.1 + (sheer - 0.1) * smooth(q, 0.35, 1.0)

    hull = model.grid((2 * L + 0.1, 1.5), bowl, hull_m, 44, (0, 0, 0), smooth=70, inside=lambda x, y: np.abs(y) < half(x))
    parts = [hull]
    xs = np.linspace(-L + 0.02, L - 0.02, 26)
    for sgn in (-1, 1):
        parts.append(model.tube([(x, sgn * half(x), bowl(x, sgn * half(x) * 0.999) + 0.01) for x in xs], 0.022, trim, per=0, sides=6))
    for x in (-0.75, 0.0, 0.7):
        parts.append(model.box((0.2, 2 * half(x) - 0.04, 0.035), inner_m, (x, 0, float(bowl(x, 0.0)) + 0.1), bevel=0.008))
    parts.append(model.cylinder(0.07, 0.08, mats.enamel(color='chalk', wear=0.8, grime=0.9), (-1.05, 0.1, 0.1), segments=12))
    hull_g = model.group(parts, (*at, 0), rot)
    hull_g.rotation_euler = (math.radians(6), math.radians(-5), math.radians(rot))
    return hull_g


props.BUILDERS['dinghy'] = dinghy


def _dinghy_gear(at, heading):
    """The oar on the mud beside the creek's dinghy, and its painter running to the bollard on the forecourt."""
    L = 1.65
    trim = mats.worn_wood(wear=0.8, grime=0.8, seed=5, space='object')
    oar = model.group([model.tube([(-0.7, 0, 0.02), (1.3, 0, 0.02)], 0.017, trim, per=0),
                       model.box((0.55, 0.13, 0.015), trim, (1.25, 0, 0.0), bevel=0.004)], bp(at[0] + 0.3, at[1] + 1.35), heading + 14)
    c, s_ = math.cos(math.radians(heading)), math.sin(math.radians(heading))
    stern = (at[0] - L * c, at[1] + L * s_)
    rope = model.tube([(stern[0], -stern[1], 0.2), (stern[0] - 0.9, -stern[1] - 0.6, 0.03), (stern[0] + 1.6, -stern[1] - 1.3, 0.02),
                       (BOLLARD[0] - 1.0, -BOLLARD[1] + 0.7, 0.02), (BOLLARD[0], -BOLLARD[1], 0.12)], 0.016,
                      mats.rope(wear=0.7, grime=0.9, wet=0.6, space='object'), per=8, sides=6)
    return [oar, rope]


# -- the placer ----------------------------------------------------------------------------------------------------------


def _shelf_pose(p):
    """Game shelving prop to (centre blender xy, rotation deg, length, clip) for a shelf standing in the 0.275 m strip beside its wall."""
    face = round(math.degrees(p['rot']) / 90) % 4          # game rot radians, y down: 0 east, 1 south, 2 west, 3 north
    depth = 0.275
    x, y, h = p['x'], p['y'], p['h']                       # w is the depth, h the length
    shift = 0.225 + depth / 2
    if face == 0:
        gx, gy, length, blender_rot = x + shift, y, h, -90
    elif face == 2:
        gx, gy, length, blender_rot = x - shift, y, h, 90
    elif face == 1:
        gx, gy, length, blender_rot = x, y + shift, h, 180
    else:
        gx, gy, length, blender_rot = x, y - shift, h, 0
    return gx, gy, blender_rot, length, depth


def _prop(m, p, rng_seed):
    k = p['kind']
    if k == 'shelving':
        gx, gy, rot, length, depth = _shelf_pose(p)
        return props.shelving(xy(gx, gy), rot, rng_seed, length, depth, p.get('height', 2.2))
    x, y = p['x'], p['y']
    rot = 0 if k == 'hand_pump' else -math.degrees(p['rot'])
    fn = areas.builders().get(k)
    if fn:
        return fn(xy(x, y), rot, rng_seed, variant=p['variant'], w=p['w'], h=p['h'], height=p['height'])
    if not p['solid']:                                          # nobody has modelled it yet: a plain block of the right size, or nothing
        return None
    return model.group([model.box((p['w'] * 0.92, p['h'] * 0.92, p['height']), mats.canvas(color='webbing', space='object'), bevel=0.03)], (*xy(x, y), 0), rot)


def props_in(m, win):
    """The map's props that reach into a tile rectangle."""
    return [p for p in m.props if near(win, (p['x'] - 0.5, p['y'] - 0.5, p['x'] + 0.5, p['y'] + 0.5), 2.2 + max(p['w'], p['h']) / 2)]


def solid(m, G, win, cx, cy):
    rng = np.random.default_rng(md.seed_at(cx, cy, 77))
    buildings.build_walls(m, win)
    bridges.build(m, win)
    for p in props_in(m, win):
        _prop(m, p, md.seed_at(p['x'] * 2, p['y'] * 2, 3))
    if near(win, (7, 3, 15, 13), 1.0):
        _dinghy_gear((DINGHY[0], DINGHY[1]), DINGHY[2])
        pts = []
        r2 = np.random.default_rng(5)
        for t in np.linspace(0, 1, 26):
            i = min(int(t * (len(CREEK) - 1)), len(CREEK) - 2)
            u = t * (len(CREEK) - 1) - i
            px, py = CREEK[i][0] + (CREEK[i + 1][0] - CREEK[i][0]) * u, CREEK[i][1] + (CREEK[i + 1][1] - CREEK[i][1]) * u
            for s in (-1, 1):
                pts.append((px + r2.normal(0, 0.25), -(py + s * r2.uniform(0.7, 1.6))))
        pts = [q for q in pts if win[0] < q[0] < win[2] and win[1] < -q[1] < win[3]]
        if pts:
            foliage.reeds(pts, mats.reeds(dry=0.6), each=20, height=1.35, spread=0.14, seed=4)
    if near(win, (14, 2, 31, 14)):
        _chandlery_story(rng)


def _chandlery_story(rng):
    """Someone slept here, and someone left in a hurry."""
    _rug((19.3, 6.5), 8)
    _bedroll((19.9, 4.72), 0, 3)
    _boots((21.15, 4.75), 25)                                       # kicked off by the bed, one on its side
    _mug_kettle((18.55, 4.62))
    _chart((21.1, 7.15), -12)
    _stool_over((20.35, 6.25), 40)
    for o in _paper(rng, (17.3, 5.5), 15, (0.7, 0.6)):               # the file cabinet, emptied in a hurry
        pass
    _paper(rng, (17.9, 6.8), 5, (0.5, 0.3), 0.8)
    _paper(rng, (21.0, 7.6), 4, (0.5, 0.3), 0.9)
    tins = mats.painted_steel(color='steel', rust=0.5, fade=0.9, wear=0.6, grime=0.6, space='object')
    for i in range(6):                                              # spilled tins from the west shelf
        t = model.cylinder(0.04, 0.1, tins, bp(16.35 + rng.uniform(0, 0.8), 6.6 + rng.uniform(0, 0.7), 0.0),
                           rng.uniform(0, 360), 0.004, 12)
        if i % 2:
            t.rotation_euler = (math.radians(90), 0, rng.uniform(0, 6.28))
            t.location.z = 0.04
    _jerrycan((17.9, 10.85), 25)
    _jerrycan((18.3, 11.0), 100)
    # back room
    _stool_over((26.1, 6.9), -30)
    _boots((26.6, 7.3), 200)
    _paper(rng, (26.2, 5.2), 8, (0.5, 0.35))
    _coins(rng, (26.9, 5.8), 11)
    tin = mats.enamel(color='chalk', wear=0.8, grime=0.8, space='object')
    model.box((0.2, 0.14, 0.05), tin, bp(26.75, 5.75, 0.0), 30, 0.008)
    _chart((26.5, 6.5), 150)
