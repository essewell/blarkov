"""The gun kit: how Drowned Mile guns are made, and how one model becomes the sprite in the hand and the icon.

Every gun has its own file, art/weapons/<item id>.py, with build() and a call to kit.main(). w_vk74.py is the pattern.

The style, from docs/CONTENT.md section 8: machines from a lock keeper's workshop, not firearms. Cast and folded steel
in Bottle or Pewter paint, chipped to bright metal on the edges, brass where a hand or heat goes, dark timber, waxed
cord. Shapes are wide and flat, because the player looks straight down on them: a gun is seen by its plan, so give
the plan a story (holes, rings, hoops, offsets) and keep everything thicker than 0.02 m. No real gun may be recognised.

Metres, facing east, z up, +y is the shooter's LEFT. The rear hand is at the origin.
    front hand    FORE = (0.27, 0) on every long gun. A pistol has both hands at the origin
    magazine      build it with its mouth at the origin, reaching to +y at least 0.13, held at (0, 0.115). `at` says where it sits on
                  the gun: the reload brings it to WELL = (0.12, 0.05), so keep a side magazine's mouth there
    length        butt no further back than -0.30; heights only matter to the shading, the top is about z = 0.12
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lib import mats, model, render  # noqa: E402
from lib.mats import PAL  # noqa: E402
from lib.nodes import hexc  # noqa: E402

for k, v in dict(gun_bottle='#2B5347', gun_pewter='#6E7678', gun_oxide='#673524', gun_timber='#4C3A2B', gun_dark='#2F3334', gun_brass='#84693A', gun_cord='#9C8A62', gun_pale='#A3A69E', gun_brass_hi='#B99B52').items():
    PAL.setdefault(k, hexc(v))

FORE = (0.27, 0.0)
WELL = (0.12, 0.05)

# -- materials -------------------------------------------------------------------------------------------------------

paint = lambda color='gun_bottle', seed=0: mats.painted_steel(color=color, wear=0.8, grime=0.35, rust=0.12, fade=0.25, seed=seed, edge=0.0075)
steel = lambda seed=0: mats.gunmetal(color='gun_pewter', wear=0.7, grime=0.4, seed=seed, edge=0.006)
dark = lambda seed=0: mats.gunmetal(color='gun_dark', wear=0.45, grime=0.2, seed=seed, edge=0.005)
brass = lambda seed=0: mats.brass(color='gun_brass', wear=0.6, grime=0.55, seed=seed, edge=0.006)
timber = lambda color='gun_timber', axis='x', seed=0: mats.worn_wood(color=color, axis=axis, wear=0.45, grime=0.25, seed=seed, edge=0.008)
pale = lambda seed=0: mats.gunmetal(color='gun_pale', wear=0.5, grime=0.2, seed=seed, edge=0.006)
brass_hi = lambda seed=0: mats.brass(color='gun_brass_hi', wear=0.25, grime=0.15, seed=seed, edge=0.006)
cord = lambda: mats.rope(color='gun_cord', wear=0.2, grime=0.35)

# -- parts -----------------------------------------------------------------------------------------------------------


def plate(points, z0, z1, mat, bevel=0.006):
    """Flat casting from its plan, points in order round it."""
    return model.slab(points, mat, z0=z0, z1=z1, bevel=bevel)


def rivets(points, z, mat=None, r=0.0065):
    """Domed heads that stand proud, so they catch the light from above."""
    return [model.lathe([(0, 0), (r, 0), (r * 0.8, r * 0.55), (0, r * 0.75)], mat or brass(), at=(x, y, z), segments=14) for x, y in points]


def bar(x0, x1, y, z, r, mat, bevel=0.004):
    """Round bar or barrel along the gun."""
    return model.cylinder(r, x1 - x0, mat, at=(x0, y, z), rot=(0, 90, 0), bevel=min(bevel, r * 0.4), segments=32)


def hoop(x, wide, half, z0, z1, mat, thick=0.007):
    """One flat band of plate folded over the barrel, open underneath."""
    c = 0.017                                                     # the fold at each shoulder
    line = [(half, z0), (half, z1 - c), (half - c * 0.35, z1 - c * 0.35), (half - c, z1)]
    line += [(-y, z) for y, z in reversed(line)]
    out = np.array(line)
    inner = np.array([(y - math.copysign(thick, y), min(z, z1 - thick)) for y, z in line])
    loop, m = np.vstack([out, inner[::-1]]), 2 * len(line)
    v = np.vstack([np.column_stack([np.full(m, q), loop]) for q in (x, x + 0.0025, x + wide - 0.0025, x + wide)])
    v[:m, 1:] = v[:m, 1:] * 0.94 + loop.mean(0) * 0.06            # eased edges, so wear has something to rub
    v[3 * m:, 1:] = v[3 * m:, 1:] * 0.94 + loop.mean(0) * 0.06
    f = [[i * m + j, i * m + (j + 1) % m, (i + 1) * m + (j + 1) % m, (i + 1) * m + j] for i in range(3) for j in range(m)]
    k = m - 1
    for r, flip in ((0, 1), (3 * m, -1)):
        f += [[r + q for q in (j, j + 1, k - j - 1, k - j)][::-flip] for j in range(len(line) - 1)]
    return model.mesh(v, f, mat, smooth=25, name='hoop')


def jacket(x0, x1, half, z0, z1, hoops=6, mat=None, cover=0.7):
    """Wide slotted barrel jacket: folded bands on two side rails and a spine, with the barrel dark in the slots.
    cover is how much of the length is metal."""
    mat = mat or brass()
    ln, mid = x1 - x0, (x0 + x1) / 2
    ob = [model.box((ln, half * 1.6, (z1 - z0) * 0.5), dark(), at=(mid, 0, z0 - 0.002), bevel=0.004), bar(x0, x1, 0, (z0 + z1) / 2, 0.0155, steel())]
    step = ln / hoops
    ob += [hoop(x0 + step * (k + (1 - cover) / 2), step * cover, half, z0, z1, mat) for k in range(hoops)]
    ob += [model.box((ln, 0.008, 0.02), mat, at=(mid, s * (half - 0.004), z0), bevel=0.002) for s in (1, -1)]
    return ob + [model.box((ln, 0.017, 0.007), mat, at=(mid, 0, z1 - 0.0045), bevel=0.002)] + rivets([(x0 + step * (k + 0.5), 0) for k in range(hoops)], z1 + 0.0018, steel(), 0.0055)


def swept(path, wide, tall, mat, taper=1.0):
    """A square-edged box bent along a flat path: magazines. wide lies in the plane of the path."""
    p = np.asarray(path, float)
    t = np.gradient(p, axis=0)
    t /= np.linalg.norm(t, axis=1, keepdims=True)
    n = np.column_stack([-t[:, 1], t[:, 0], 0 * t[:, 0]])
    c = min(wide, tall) * 0.16                                    # chamfer
    prof = [(-wide / 2 + c, -tall / 2), (wide / 2 - c, -tall / 2), (wide / 2, -tall / 2 + c), (wide / 2, tall / 2 - c),
            (wide / 2 - c, tall / 2), (-wide / 2 + c, tall / 2), (-wide / 2, tall / 2 - c), (-wide / 2, -tall / 2 + c)]
    k = np.linspace(1, taper, len(p))[:, None]
    v = np.stack([p + n * a * k + (0, 0, b) for a, b in prof], 1).reshape(-1, 3)
    f = [[i * 8 + j, i * 8 + (j + 1) % 8, i * 8 + 8 + (j + 1) % 8, i * 8 + 8 + j] for i in range(len(p) - 1) for j in range(8)]
    f += [list(range(8))[::-1], [len(v) - 8 + j for j in range(8)]]
    return model.mesh(v, f, mat, smooth=25, name='swept')


def foot(path, length, wide, tall, mat=None):
    """Brass foot closing the end of a magazine path: the last `length` metres of it, a little proud of the body."""
    p = np.asarray(path, float)
    s = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
    k = int(np.searchsorted(s, s[-1] - length))
    u = p[-1] - p[-2]
    u /= np.linalg.norm(u)
    return swept(np.vstack([p[max(k - 1, 0):], [p[-1] + u * 0.008]]), wide, tall, mat or brass())


def strap(path, k, wide, tall, mat=None):
    """Brass band round a magazine, one path step wide."""
    return swept(np.asarray(path)[k:k + 2], wide, tall, mat or brass())


def wound(a, b, r, core, cord_r=0.0055):
    """Waxed cord wound tight round a rod from a to b."""
    a, b = np.array(a, float), np.array(b, float)
    ln = np.linalg.norm(b - a)
    u = (b - a) / ln
    side = np.cross(u, (0, 0, 1.0))
    side /= np.linalg.norm(side)
    up = np.cross(side, u)
    turns = int(ln / (cord_r * 2.05))
    t = np.linspace(0, turns, turns * 14 + 1)
    pts = a + np.outer(t * cord_r * 2.05, u) + r * (np.outer(np.cos(t * 2 * math.pi), side) + np.outer(np.sin(t * 2 * math.pi), up))
    return [model.loft([a - u * 0.012, b + u * 0.012], r, core, sides=16), model.loft(pts, cord_r, cord(), sides=7)]


def ring(cx, cy, rx, ry, z, wide, tall, mat, arc=(0, 2 * math.pi)):
    """An open oval lying flat, square in section like bent timber: butts, guards, sling loops. arc cuts a piece of it."""
    t = np.linspace(*arc, 65)
    return swept(np.column_stack([cx + rx * np.cos(t), cy + ry * np.sin(t), np.full(65, z)]), wide, tall, mat)


def grip(mat, x=0.0, lean=18, long=0.11):
    """Pistol grip hanging under the origin."""
    return model.box((0.042, 0.036, long), mat, at=(x - 0.006, 0, 0.03), rot=(0, 180 + lean, 0), bevel=0.011, segments=3)


def trigger(x=0.045, mat=None):
    mat = mat or brass()
    return [model.tube([(x + 0.045, 0, 0.02), (x + 0.04, 0, -0.032), (x - 0.02, 0, -0.034), (x - 0.03, 0, 0.018)], 0.0055, mat, sides=8, per=5),
            model.tube([(x + 0.006, 0, 0.02), (x + 0.012, 0, -0.004), (x + 0.004, 0, -0.024)], 0.0045, dark(), sides=8, per=4)]


# -- rendering -------------------------------------------------------------------------------------------------------


def main(item, build, anchors, cells, mag=None, mag_at=(*WELL, 0.05), mag_rot=0, tilt=48, turn=0, reserved=False, attach=True):
    """build() and mag() return lists of objects. Writes wpn/<item>, wpn/<item>_empty and mag/<item> when there is a
    magazine, and the icon <item>.png of `cells`.

    anchors   model (x, y): muzzle and eject are needed. They are flipped to the game's axes here
    tilt      how far the icon looks from the side: 90 is a pure side view, 0 the view in the game
    attach    False for a loose magazine that is never seen in the gun (a shotgun shell): the gun and its _empty twin are the same
    """
    if not {'muzzle', 'eject'} <= set(anchors):
        raise ValueError(f'{item}: anchors need muzzle and eject')
    args = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    points = {k: (round(x, 4), round(-y, 4)) for k, (x, y) in anchors.items()}

    def scene(with_mag):
        ob = list(build())
        if with_mag and mag and attach:
            ob.append(model.group(mag(), at=mag_at, rot=mag_rot))
        return model.group(ob, name=item)

    if not args or 'sprite' in args:
        render.reset()
        for name, full in ((item, True), (f'{item}_empty', False)) if mag else ((item, True),):
            scene(full)
            render.sprite(f'wpn/{name}', height=1.25, anchors=points, contact=0.25, edge=0.3, reserved=reserved)
            render.clear()
        if mag:
            model.group(mag())
            render.sprite(f'mag/{item}', height=1.2, contact=0.2, edge=0.3, reserved=reserved)
            render.clear()
    if not args or 'icon' in args:
        render.reset(samples=16)
        scene(True)
        render.icon(item, cells, tilt=tilt, turn=turn, exposure=0.62)
