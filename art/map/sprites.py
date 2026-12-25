"""Sprites for the map: containers (closed and open), doors (closed, open, locked), tree and bush canopies, fixed props.

    art/blender.sh art/map/sprites.py [group|name ...]       groups: box door canopy prop. No arguments renders all.
    $PY tools/pack-sprites.py                                 then pack the atlas

Conventions. Everything is drawn facing east and straight down. Containers are centred on their pivot; open ones show the
lid or drawer toward +y (down the screen), which is the way a player standing in front of them looks. Doors pivot at the
hinge, the leaf lies along +x, and the open pose is swung 90 degrees to +y; the game turns the sprite for ns doors.
"""
import math
import sys
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent)]

from lib import foliage, mats, model, render  # noqa: E402
from lib.mats import PAL, Surf  # noqa: E402
from lib.nodes import shade  # noqa: E402

import props  # noqa: E402

BOX = {}


def box_sprite(fn):
    BOX[fn.__name__.upper()] = fn
    return fn


def _steel(color='steel', rust=0.45, fade=0.5, wear=0.55, grime=0.5, seed=0):
    rust, wear = rust * 0.35, wear * 0.45                       # keep the paint reading as paint, not granite
    return mats.painted_steel(color=color, rust=rust, fade=fade, wear=wear, grime=grime, seed=seed, space='object')


def _lining(color='webbing'):
    return mats.custom('lining', lambda g: Surf(g.mix(shade(PAL[color], 0.5), shade(PAL['soot'], 1.3), g.noise(g.p, 20, 4)),
                                                g.noise(g.p, 90, 2) * 0.004, 0.08), grime=0.5, space='object')


def _lid_open(size, mat, inner, hinge_y, thick=0.03, bevel=0.012):
    """Lid hinged along y = hinge_y, swung back past vertical so that from above it lies beyond the box, inner face up."""
    w, d = size
    lid = model.box((w, d, thick), mat, (0, 0, 0), bevel=bevel)
    face = model.box((w - 0.05, d - 0.05, 0.01), inner, (0, 0, thick - 0.004), bevel=0.003)
    return model.group([lid, face], (0, hinge_y + d / 2 + 0.01, 0.04), 0)


def jacket(open_, look=0):
    """Three coats dropped on the floor: a tarred oilskin, a green canvas coat with a hood, a grey wool greatcoat with a collar."""
    shell = (mats.oilskin(wear=0.7, grime=0.7, seed=1, space='object'), mats.canvas(color='bottle', wear=0.7, grime=0.8, seed=11, space='object'),
             mats.wool(wear=0.7, grime=0.7, seed=12, space='object'))[look]
    lining = _lining(('oxide', 'soot', 'webbing')[look])
    size = ((0.7, 0.72), (0.62, 0.6), (0.78, 0.84))[look]

    def body(x, y):
        return np.maximum(0, 1 - (x / (size[0] * 0.43)) ** 2 - (y / (size[1] * 0.47)) ** 2) ** 0.6 * 0.12 + model.crumple(x, y, 6, 0.03, 2 + look) * 0.8
    parts = [model.grid(size, body, shell, 50, (0, 0, 0.0), smooth=80)]
    sleeve = lambda s, a: model.loft([(s * 0.2, -0.08, 0.06), (s * 0.45, 0.1 * a, 0.05), (s * 0.55, 0.3 * a, 0.045)], [(0.06, 0.08), (0.05, 0.07), (0.045, 0.06)], shell, 12)
    if look == 0:
        parts += [sleeve(-1, 1), sleeve(1, 1)]
    elif look == 1:                                                     # one sleeve out sideways, one folded under; the hood a lump at the neck
        parts += [sleeve(-1, -1.5), model.loft([(0.1, -0.3, 0.06), (0.0, -0.36, 0.1), (-0.12, -0.3, 0.07)], [(0.07, 0.09), (0.09, 0.1), (0.07, 0.09)], shell, 12)]
    else:                                                               # a long coat, sleeves crossed over the chest, a stiff collar standing up
        parts += [sleeve(-1, -0.8), sleeve(1, -0.8), model.box((0.34, 0.07, 0.08), shell, (0.0, -0.36, 0.06), 0, 0.02)]
        parts += [model.cylinder(0.014, 0.02, mats.brass(wear=0.7), (0.0, 0.1 * k - 0.05, 0.12), segments=10) for k in range(3)]
    if open_:
        parts.append(model.grid((0.34, 0.4), lambda x, y: 0.12 + model.crumple(x, y, 8, 0.015, 3), lining, 40, (-0.17, 0.05, 0.0), smooth=80))
        parts.append(model.grid((0.34, 0.4), lambda x, y: 0.13 + model.crumple(x, y, 8, 0.015, 4), lining, 40, (0.17, 0.05, 0.0), smooth=80))
        parts.append(model.cylinder(0.02, 0.025, mats.brass(wear=0.7), (0.0, 0.34, 0.07), segments=10))
    else:
        parts.append(model.box((0.03, 0.55, 0.14), mats.rubber(wear=0.6), (0, 0.02, 0.1), bevel=0.01))
    return parts, 0.15, 0.75


BOX['JACKET'] = lambda open_: jacket(open_, 0)
BOX['JACKET_V1'] = lambda open_: jacket(open_, 1)
BOX['JACKET_V2'] = lambda open_: jacket(open_, 2)


@box_sprite
def duffle(open_):
    canvas = mats.canvas(color='webbing', wear=0.6, grime=0.7, seed=2, space='object')
    strap = mats.webbing(wear=0.6, grime=0.7, space='object')
    body = model.loft(np.column_stack([np.linspace(-0.42, 0.42, 7), np.zeros(7), np.full(7, 0.18)]),
                      [(0.1, 0.17), (0.17, 0.22), (0.2, 0.235), (0.2, 0.24), (0.2, 0.235), (0.17, 0.22), (0.1, 0.17)], canvas, 20)
    parts = [body, model.tube([(-0.2, -0.23, 0.12), (-0.2, 0.0, 0.4), (-0.2, 0.23, 0.12)], 0.012, strap, per=6),
             model.tube([(0.2, -0.23, 0.12), (0.2, 0.0, 0.4), (0.2, 0.23, 0.12)], 0.012, strap, per=6)]
    if open_:
        parts.append(model.loft([(0.45, 0.0, 0.18), (0.62, 0.0, 0.1)], [(0.14, 0.18), (0.18, 0.2)], _lining('soot'), 14))
        for i, (x, y, z) in enumerate(((0.55, -0.08, 0.2), (0.6, 0.08, 0.17))):
            parts.append(model.box((0.12, 0.09, 0.07), mats.wool(wear=0.6, grime=0.7, space='object'), (x, y, z), 12 * i, 0.01))
    else:
        parts.append(model.cylinder(0.012, 0.04, mats.brass(wear=0.7), (0.42, 0.0, 0.15), 90, 0.002, 10))
    return parts, 0.4, 1.05


@box_sprite
def crate(open_):
    plank = mats.planks(board=0.12, wear=0.7, grime=0.6, seed=3, space='object')
    dark = mats.worn_wood(wear=0.7, grime=0.6, seed=4, space='object')
    w, d, h = 0.9, 0.6, 0.45
    parts = [model.box((w, d, h - 0.04), dark, (0, 0, 0.02), bevel=0.012)]
    for i in range(int((h - 0.06) / 0.11)):
        z = 0.04 + i * 0.11
        for x, y, lx, ly in ((0, d / 2, w, 0.02), (0, -d / 2, w, 0.02), (w / 2, 0, 0.02, d), (-w / 2, 0, 0.02, d)):
            parts.append(model.box((lx + 0.02, ly + (0.01 if lx > ly else 0), 0.095), plank, (x, y, z), bevel=0.005))
    if open_:
        straw = mats.custom('straw', lambda g: Surf(g.mix(shade(PAL['sedge_dry'], 0.7), shade(PAL['silt'], 0.9), g.noise(g.p, 30, 4)),
                                                   g.noise(g.p, 80, 2) * 0.01, 0.1), grime=0.4, space='object')
        parts.append(model.grid((w - 0.06, d - 0.06), lambda x, y: h - 0.07 + model.crumple(x, y, 10, 0.03, 5), straw, 36, (0, 0, 0), smooth=80))
        lid = model.group([model.board(w, 0.14, 0.025, plank, i, (0, -0.21 + 0.14 * i, 0), 0, 0.004) for i in range(3)], (0.08, 0.5, 0.0), 14)
        lid.location = (0.08, d / 2 + 0.2, 0.0)
        parts.append(lid)
    else:
        for i in range(4):
            parts.append(model.board(w - 0.02, d / 4 - 0.008, 0.025, plank, i, (0, -d / 2 + d / 8 + i * d / 4, h - 0.04), 0, 0.004))
        parts += [model.box((0.07, d + 0.02, 0.02), dark, (x, 0, h - 0.016), bevel=0.003) for x in (-w * 0.32, w * 0.32)]
    return parts, h, 1.2


@box_sprite
def weapon_box(open_):
    steel = _steel('bottle', 0.4, 0.6, 0.6, 0.6, 5)
    latch = mats.galvanised(rust=0.5)
    foam = _lining('soot')
    w, d, h = 1.0, 0.36, 0.2
    parts = [model.box((w, d, h), steel, (0, 0, 0), bevel=0.02)]
    for x in (-0.3, 0.3):
        parts.append(model.box((0.05, 0.02, 0.05), latch, (x, d / 2 + 0.005, h - 0.1), bevel=0.004))
    parts.append(model.box((0.18, 0.045, 0.03), latch, (0, -d / 2 - 0.01, h - 0.05), bevel=0.01))
    if open_:
        parts.append(model.box((w - 0.06, d - 0.06, 0.02), foam, (0, 0, h - 0.015), bevel=0.004))
        parts.append(_lid_open((w, d), steel, foam, d / 2, 0.035, 0.02))
    else:
        parts.append(model.box((w + 0.01, d + 0.01, 0.03), steel, (0, 0, h), bevel=0.018))
    return parts, 0.25, 1.1


@box_sprite
def med_case(open_):
    shell = mats.enamel(color='chalk', wear=0.65, grime=0.7, seed=6, space='object')
    cross = mats.enamel(color='bottle', wear=0.6, grime=0.6, seed=7, space='object')
    inner = _lining('eel')
    w, d, h = 0.5, 0.36, 0.2
    parts = [model.box((w, d, h), shell, (0, 0, 0), bevel=0.025)]
    if open_:
        parts.append(model.box((w - 0.05, d - 0.05, 0.02), inner, (0, 0, h - 0.02), bevel=0.004))
        for i, x in enumerate((-0.14, 0.0, 0.14)):
            parts.append(model.cylinder(0.025, 0.07, mats.glass(dirt=0.5), (x, 0.0, h - 0.01), segments=10))
        parts.append(_lid_open((w, d), shell, cross, d / 2, 0.04, 0.025))
    else:
        parts.append(model.box((w + 0.01, d + 0.01, 0.04), shell, (0, 0, h), bevel=0.025))
        parts.append(model.box((0.17, 0.05, 0.008), cross, (0, 0, h + 0.04), bevel=0.002))
        parts.append(model.box((0.05, 0.17, 0.008), cross, (0, 0, h + 0.04), bevel=0.002))
    return parts, 0.25, 0.75


@box_sprite
def toolbox(open_):
    steel = _steel('oxide', 0.5, 0.65, 0.6, 0.6, 8)
    grey = mats.galvanised(rust=0.4)
    inner = _lining('soot')
    w, d, h = 0.6, 0.26, 0.2
    parts = [model.box((w, d, h), steel, (0, 0, 0), bevel=0.02)]
    if open_:
        parts.append(model.box((w - 0.04, d - 0.04, 0.02), inner, (0, 0, h - 0.02), bevel=0.003))
        parts.append(model.tube([(-0.2, -0.05, h), (0.18, -0.06, h + 0.01)], 0.012, grey, per=0))                   # spanners
        parts.append(model.tube([(-0.18, 0.05, h), (0.2, 0.07, h + 0.01)], 0.011, grey, per=0))
        parts.append(model.box((0.1, 0.05, 0.05), mats.rubber(wear=0.6), (0.1, 0.0, h), 20, 0.008))
        parts.append(_lid_open((w, d), steel, steel, d / 2, 0.03, 0.02))
    else:
        parts.append(model.box((w + 0.01, d + 0.01, 0.025), steel, (0, 0, h), bevel=0.015))
        parts.append(model.tube([(-0.12, 0, h + 0.02), (-0.1, 0, h + 0.12), (0.1, 0, h + 0.12), (0.12, 0, h + 0.02)], 0.012, grey, per=4))
    return parts, 0.25, 0.7


@box_sprite
def file_cabinet(open_):
    steel = _steel('steel', 0.5, 0.7, 0.55, 0.6, 9)
    dark = _lining('soot')
    paper = mats.custom('papers', lambda g: Surf(g.mix(shade(PAL['chalk'], 0.5), shade(PAL['silt'], 1.1), g.noise(g.p, 25, 4)),
                                                0.0, 0.15), grime=0.4, space='object')
    w, d, h = 0.6, 0.46, 1.3
    parts = [model.box((w, d, h), steel, (0, 0, 0), bevel=0.02)]
    for z in (0.1, 0.4, 0.7, 1.0):
        parts.append(model.box((0.18, 0.02, 0.025), mats.galvanised(rust=0.4), (0, d / 2 + 0.01, z + 0.1), bevel=0.005))
    if open_:
        parts.append(model.box((w - 0.06, 0.38, 0.22), steel, (0, d / 2 + 0.17, 0.55), bevel=0.012))
        parts.append(model.box((w - 0.12, 0.32, 0.005), paper, (0, d / 2 + 0.17, 0.78), bevel=0.001))
        for i in range(4):
            parts.append(model.box((0.2, 0.28, 0.003), paper, (-0.13 + i * 0.09, d / 2 + 0.12, 0.775 + 0.003 * i), 8 * i - 12, 0.0008))
    return parts, 1.3, 0.8


@box_sprite
def pc(open_):
    beige = mats.polymer(color='wool', wear=0.6, grime=0.8, seed=10, space='object')
    black = mats.polymer(wear=0.6, grime=0.7, seed=11, space='object')
    desk = mats.worn_wood(wear=0.7, grime=0.7, seed=12, space='object')
    screen = mats.custom('crt', lambda g: Surf(shade(PAL['eel'], 0.7), 0.0, 0.8, emit=0.0 if not open_ else 0.0), space='object')
    parts = [model.box((1.0, 0.56, 0.72), desk, (0, 0, 0), bevel=0.015)]
    parts.append(model.box((0.38, 0.34, 0.32), beige, (-0.22, -0.06, 0.72), bevel=0.02))
    parts.append(model.box((0.30, 0.18, 0.2), beige, (-0.22, 0.04, 1.04), bevel=0.02))
    parts.append(model.box((0.26, 0.012, 0.15), screen, (-0.22, 0.14, 1.06), bevel=0.003))
    parts.append(model.box((0.4, 0.14, 0.03), beige, (-0.2, 0.18, 0.72), bevel=0.01))        # keyboard
    parts.append(model.box((0.2, 0.42, 0.46), beige, (0.3, -0.02, 0.72), bevel=0.015))       # tower
    if open_:
        parts.append(model.box((0.01, 0.4, 0.42), black, (0.395, -0.02, 0.74), bevel=0.002))
        parts.append(model.group([model.box((0.2, 0.4, 0.01), beige, (0, 0, 0), bevel=0.002)], (0.52, 0.2, 0.72), 55))
        parts.append(model.box((0.12, 0.1, 0.01), mats.custom('board', lambda g: Surf(shade(PAL['bottle'], 0.8), 0.0, 0.4), space='object'),
                               (0.28, 0.0, 0.74), bevel=0.002))
    return parts, 1.2, 1.0


@box_sprite
def safe(open_):
    steel = _steel('gunmetal', 0.3, 0.7, 0.55, 0.6, 13)
    brass = mats.brass(wear=0.7, grime=0.6)
    inner = _lining('soot')
    w, d, h = 0.6, 0.55, 0.7
    parts = [model.box((w, d, h), steel, (0, 0, 0), bevel=0.025)]
    if open_:
        parts.append(model.box((w - 0.12, d - 0.12, 0.01), inner, (0, 0, h - 0.01), bevel=0.003))
        door = model.group([model.box((w - 0.04, 0.09, h - 0.06), steel, (0, 0, 0), bevel=0.02),
                            model.cylinder(0.06, 0.02, brass, (0, 0.045, 0.3), 0, 0.005, 20)], (-w / 2 + 0.02, d / 2 + 0.01, 0.03), 0)
        door.rotation_euler = (0, 0, math.radians(-100))
        parts.append(door)
    else:
        parts.append(model.cylinder(0.07, 0.015, brass, (0.0, d / 2, 0.45), 0, 0.004, 24))
        parts.append(model.box((0.18, 0.025, 0.03), brass, (0.0, d / 2 + 0.005, 0.28), bevel=0.006))
    return parts, 0.7, 0.8


@box_sprite
def loose(open_):
    """Things dropped on the floor. Open: spread out, as if rummaged through."""
    rng = np.random.default_rng(21)
    tin = _steel('steel', 0.5, 0.85, 0.6, 0.6, 14)
    rag = mats.oilskin(wear=0.7, grime=0.9, seed=3, space='object')
    paper = mats.custom('scrap', lambda g: Surf(shade(PAL['chalk'], 0.45), 0.0, 0.15), grime=0.5, space='object')
    k = 1.6 if open_ else 1.0
    parts = [model.grid((0.6 * k, 0.4 * k), lambda x, y: np.maximum(0, 1 - (x / (0.28 * k)) ** 2 - (y / (0.18 * k)) ** 2) ** 0.7 * 0.05 +
                        model.crumple(x, y, 6, 0.02, 3), rag, 40, (0.0, 0.0, 0.0), 10, smooth=80, inside=lambda x, y: (x / (0.3 * k)) ** 2 + (y / (0.2 * k)) ** 2 < 1.0 - 0.2 * model.crumple(x, y, 3, 1.0, 6))]
    for i in range(4 if not open_ else 5):
        x, y = rng.uniform(-0.28, 0.28) * k, rng.uniform(-0.2, 0.2) * k
        t = model.cylinder(0.04, 0.09, tin, (x, y, 0.0), rng.uniform(0, 360), 0.004, 12)
        if rng.random() < 0.5:
            t.rotation_euler = (math.radians(90), 0, rng.uniform(0, 6.28))
            t.location.z = 0.04
        parts.append(t)
    for i in range(3):
        parts.append(model.box((0.16, 0.2, 0.004), paper, (rng.uniform(-0.3, 0.3) * k, rng.uniform(-0.25, 0.25) * k, 0.0), rng.uniform(0, 360), 0.001))
    return parts, 0.12, 0.9


def render_box(kind, open_):
    render.reset()
    parts, height, span = BOX[kind](open_)
    render.floor(0.0)
    name = f'box/{kind}' + ('_open' if open_ else '')
    render.sprite(name, ppt=128, height=height, anchors={'center': (0.0, 0.0)}, contact=0.3)


# -- doors ---------------------------------------------------------------------------------------------------------------------


def _door(kind, state):
    """Leaf of 0.92 m by 0.06 m, 2.0 m high, hinged at the origin, lying along +x. state closed | open | locked."""
    render.reset()
    if kind == 'wood':
        leaf = mats.planks(board=0.14, axis='y', wear=0.7, grime=0.6, seed=2, space='object')
        brace = mats.worn_wood(wear=0.7, grime=0.7, seed=3, space='object')
        parts = [model.box((0.92, 0.06, 1.98), leaf, (0.46, 0, 0.0), bevel=0.01)]
        for z in (0.25, 1.65):
            parts.append(model.box((0.88, 0.075, 0.12), brace, (0.46, 0.0, z), bevel=0.008))
        parts.append(model.box((0.1, 0.07, 1.98), brace, (0.05, 0, 0), bevel=0.006))
    else:
        leaf = _steel('steel', 0.45, 0.7, 0.6, 0.6, 5)
        parts = [model.box((0.92, 0.06, 1.98), leaf, (0.46, 0, 0.0), bevel=0.01)]
        for z in (0.3, 1.0, 1.7):
            parts.append(model.box((0.9, 0.07, 0.06), mats.galvanised(rust=0.4), (0.46, 0.0, z), bevel=0.006))
    hinge = mats.galvanised(rust=0.7)
    for z in (0.3, 1.6):
        parts.append(model.cylinder(0.025, 0.12, hinge, (0.02, 0, z), segments=10))
    parts.append(model.box((0.12, 0.02, 0.04), mats.brass(wear=0.7), (0.82, 0.04, 1.0), bevel=0.006))                   # handle plate
    if state == 'locked':
        steel = mats.galvanised(rust=0.5)
        parts.append(model.box((0.42, 0.014, 0.2), steel, (0.7, 0.04, 0.95), bevel=0.004))                              # hasp plate
        parts.append(model.box((0.12, 0.06, 0.15), mats.brass(wear=0.5, grime=0.5), (0.84, 0.07, 0.8), bevel=0.015))      # padlock
        parts.append(model.tube([(0.84, 0.06, 0.96), (0.84, 0.06, 1.02), (0.88, 0.06, 1.02), (0.88, 0.06, 0.96)], 0.008, steel, per=2))
    if state == 'open':
        g = model.group(parts, (0, 0, 0), 90)
    else:
        g = model.group(parts, (0, 0, 0), 0)
    render.floor(0.0)
    render.sprite(f'door/{kind}_{state}', ppt=128, height=2.0, pivot=(0, 0), contact=0.2, edge=0.3,
                  anchors={'hinge': (0.0, 0.0), 'center': (0.46, 0.0) if state != 'open' else (0.0, 0.46)})


# -- canopies --------------------------------------------------------------------------------------------------------------------


TREES = ('alder', 'alder', 'alder', 'willow', 'willow', 'thorn', 'thorn', 'bare')    # one kind per canopy/tree_N
BUSHES = ('bramble', 'sedge', 'bramble', 'sedge')
REEDS = ('reed', 'reed', 'reed', 'reed')


def _canopy(kind, i):
    render.reset()
    seed = 40 + i * 7
    bark = mats.worn_wood(wear=0.9, grime=1.0, seed=i, space='object', color='soot')
    if kind == 'tree':
        what = TREES[i]
        radius = (1.9, 2.2, 1.7, 2.3, 2.0, 1.8, 2.1, 2.0)[i]
        cool = what == 'willow'
        leaf = mats.blade(base='sedge', tip='pewter' if cool else 'sedge_dry', dry=0.12 if cool else (0.1, 0.2)[i % 2] , dark=0.8, seed=i)
        inner = mats.blade(base='sedge', tip='sedge', dry=0.0, dark=0.5, seed=i + 9)
        objs = foliage.crown(what, radius, 3.6 + 0.3 * (i % 3), leaf, inner, bark, seed)
        height = 5.0
    else:
        what = (BUSHES if kind == 'bush' else REEDS)[i]
        radius = (0.8, 0.7, 0.75, 0.85)[i]
        dead = what == 'reed'
        leaf = mats.blade(base='eel' if what == 'bramble' else 'sedge', tip='silt' if dead else 'sedge_dry', dry=0.9 if dead else 0.3,
                          dark=0.85, seed=i + 5)
        objs = foliage.bramble(what, radius, leaf, bark, seed)
        height = 1.0
    render.floor(0.0)
    render.sprite(f'canopy/{kind}_{i}', ppt=64, height=height, contact=0.0, edge=0.2, anchors={'trunk': (0.0, 0.0)})


# -- fixed props -------------------------------------------------------------------------------------------------------------------

PROP_SPRITES = {
    'barrel': (0.86, {}), 'hand_pump': (1.35, {}), 'freight_box': (2.6, dict(w=5.0, h=2.0)), 'bollard': (0.67, {}), 'lamp_post': (3.8, {}),
    'rope_coil': (0.15, {}), 'net_pile': (0.3, {}), 'sack_stack': (0.6, {}),
}


def _prop(kind):
    render.reset()
    height, kw = PROP_SPRITES[kind]
    props.BUILDERS[kind]((0, 0), 0, 1, **kw)
    render.floor(0.0)
    render.sprite(f'prop/{kind}', ppt=128, height=height, contact=0.3 if kind != 'lamp_post' else 0.0, anchors={'center': (0.0, 0.0)})


def main():
    argv = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    want = set(argv) or {'box', 'door', 'canopy', 'prop'}
    if 'box' in want or any(a.startswith('box/') for a in want):
        for kind in BOX:
            for o in (False, True):
                if 'box' in want or f'box/{kind}' + ('_open' if o else '') in want:
                    render_box(kind, o)
    if 'door' in want:
        for kind in ('wood', 'steel'):
            for state in ('closed', 'open', 'locked'):
                _door(kind, state)
    for kind, names in (('tree', TREES), ('bush', BUSHES), ('reed', REEDS)):
        for i in range(len(names)):
            if 'canopy' in want or f'canopy/{kind}_{i}' in want:
                _canopy(kind, i)
    for kind in PROP_SPRITES:
        if 'prop' in want or f'prop/{kind}' in want:
            _prop(kind)


main()
