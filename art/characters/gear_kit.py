"""Parts the gear files share (gear_armor.py, gear_head.py, gear_carry.py): plates that follow the body, rivets, armholes.

All of it is in chest space, like gear.py: the origin is the middle of the chest, +x front, +y left, z up."""
import math
import sys
from pathlib import Path

import bpy
import numpy as np
from mathutils import Matrix

sys.path.insert(0, str(Path(__file__).resolve().parent))
import figure as F  # noqa: E402
import gear as G  # noqa: E402
from lib import mats, model, render  # noqa: E402
from lib.nodes import hexc  # noqa: E402

mats.PAL.update(
    police_cloth=hexc('#2D4649'), police_band=hexc('#B5B4A4'), carrier_canvas=hexc('#5E5B3E'), carrier_plate=hexc('#76714F'),
    heavy_paint=hexc('#4C5654'), heavy_trim=hexc('#4A3626'), helm_paint=hexc('#65705A'), helm_heavy=hexc('#6F7673'),
    rig_cloth=hexc('#59503B'), pack_green=hexc('#4D5638'), pack_oxide=hexc('#5A4B3E'), pack_lid=hexc('#583C2B'), roll_wool=hexc('#6F6A5C'))


def tilt(n):
    """Euler degrees that stand a model's +z along the direction n."""
    n = F.unit(n)
    return (0.0, math.degrees(math.acos(float(np.clip(n[2], -1, 1)))), math.degrees(math.atan2(n[1], n[0])))


def rivets(points, mat, r=0.0075, h=0.008):
    """Domed rivet heads at [(point, outward direction)], merged into one object."""
    return model.join([model.cylinder(r, h, mat, at=tuple(p), rot=tilt(n), bevel=r * 0.6, segments=10) for p, n in points], 'rivets')


def plate(rings, z0, z1, span, out, thick, mat, phi0=0.0, rows=18, cols=26, bevel=0.14, seed=3):
    """A stiff plate lying on the body between two heights. span(t) is the half width in degrees of the body's angle at
    t = 0 (bottom) to 1 (top), so a chest plate can be cut like a shield. `out` is the gap to the body, `thick` how
    tall the plate stands over that, rounded at its edges. Returns (object, grid) where grid(t, u) gives the point on
    the plate's top and its outward direction, for rivets and straps."""
    t = np.linspace(0, 1, rows)[:, None] * np.ones((1, cols))
    u = np.ones((rows, 1)) * np.linspace(0, 1, cols)[None, :]
    z = z0 + (z1 - z0) * t
    half = np.vectorize(span)(t[:, 0])[:, None]
    phi = phi0 + half * (2 * u - 1)
    base = np.array([[F.on_ring(rings, z[i, j], phi[i, j]) for j in range(cols)] for i in range(rows)])
    du, dt = np.gradient(base, axis=1), np.gradient(base, axis=0)
    n = np.cross(du, dt)
    n /= np.linalg.norm(n, axis=2, keepdims=True) + 1e-9
    flip = np.sign((n * (base * (1, 1, 0) + (0, 0, 0.3))).sum(2, keepdims=True))
    n *= np.where(flip == 0, 1, flip)
    d = np.minimum.reduce([t, 1 - t, u, 1 - u]) / bevel
    prof = 0.25 + 0.75 * np.sqrt(np.clip(d, 0, 1) * (2 - np.clip(d, 0, 1)))
    top = base + n * (out + thick * prof[..., None])
    low = base + n * (out * 0.5)
    v = np.concatenate([top.reshape(-1, 3), low.reshape(-1, 3)])
    ix = lambda i, j: i * cols + j
    faces = [[ix(i, j), ix(i + 1, j), ix(i + 1, j + 1), ix(i, j + 1)] for i in range(rows - 1) for j in range(cols - 1)]
    off = rows * cols
    ring = [(0, j) for j in range(cols)] + [(i, cols - 1) for i in range(1, rows)] + [(rows - 1, j) for j in range(cols - 2, -1, -1)] + [(i, 0) for i in range(rows - 2, 0, -1)]
    for k, (i, j) in enumerate(ring):
        i2, j2 = ring[(k + 1) % len(ring)]
        faces.append([ix(i, j), ix(i2, j2), off + ix(i2, j2), off + ix(i, j)])
    ob = model.mesh(v, faces, mat, smooth=40, name='plate')
    model.wrinkle(ob, 0.0016, 22, seed, 0)

    def grid(a, b):
        i, j = a * (rows - 1), b * (cols - 1)
        i0, j0 = min(int(i), rows - 2), min(int(j), cols - 2)
        fi, fj = i - i0, j - j0
        lerp = lambda arr: (arr[i0, j0] * (1 - fi) * (1 - fj) + arr[i0 + 1, j0] * fi * (1 - fj) + arr[i0, j0 + 1] * (1 - fi) * fj + arr[i0 + 1, j0 + 1] * fi * fj)
        return lerp(top) + lerp(n) * 0.003, F.unit(lerp(n))
    return ob, grid


def armholes(flat, bind, dark, z=0.035, tall=0.088, wide=34):
    """The dark opening and binding where a sleeve leaves a vest that covers the whole shoulder. The opening's middle sits
    on the body, not at the mean of its rim, which lies inside the curve and would be covered by cloth."""
    n = 32
    ob = []
    for s in (1, -1):
        rim = lambda k: [F.on_ring(flat, z + tall * k * math.cos(t), s * 90 + wide * k * math.sin(t), 0.009) for t in np.linspace(0, 2 * math.pi, n + 1)[:-1]]
        hole, mid = rim(1.0), rim(0.5)
        centre = F.on_ring(flat, z, s * 90, 0.010)
        verts = [centre, *mid, *hole]
        faces = [[0, i + 1, (i + 1) % n + 1] for i in range(n)] + [[i + 1, i + 1 + n, (i + 1) % n + 1 + n, (i + 1) % n + 1] for i in range(n)]
        ob.append(model.mesh(verts, [f[::s] for f in faces], dark))
        ob.append(model.loft([*hole, hole[0]], 0.009, bind, sides=8))
    return ob


def seam(rings, route, mat, r=0.0045, out=0.004):
    """A raised stitched seam or piping along a route of (z, phi)."""
    return model.tube([F.on_ring(rings, z, p, out) for z, p in route], r, mat, sides=6, per=5)


ICON = False                       # true while a model is drawn for its icon: no straps hanging in the air round a pack
LOOK = {'h': (0, 48, 28), 'b': (0, -14, 152)}      # how an icon is turned: a helmet from above and in front, a pack from behind


def icon(item, build, cells, out=None):
    """gear.icon with a better turn for helmets, and ICON set while the model is built."""
    global ICON
    ICON = G.O.ICON_HOLE = True
    try:
        stand = np.array([[0, 1, 0], [0, 0, 1], [1, 0, 0]]) @ F.turn(*LOOK.get(item[0], (0, 16, 24)))
        model.group([model.group(build())], rot=[math.degrees(a) for a in Matrix(stand.tolist()).to_euler()])
        bpy.context.view_layer.update()
        render.icon(item, cells, exposure=0.6, **({'out': out} if out else {}))
    finally:
        ICON = G.O.ICON_HOLE = False


def main(pieces, cells):
    G.icon = icon
    G.main(pieces, cells)
