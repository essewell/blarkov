"""What worn gear shares. The pieces are in gear_*.py, for example gear_starter.py. One model gives the sprites and the icon.

Gear is rigid and rides on the wearer's chest or head anchor, so a piece is one function that returns its objects:

    armor, rigs and packs    in chest space: the origin is the middle of the chest, 1.25 m up, +x front, +y left
    helmets and caps         in head space: the origin is the middle of the head. A bare head is drawn under them

It has to fit everybody, so build on BODY, which is as wide as the widest coat. What the player sees is the top of the
shoulders, the pouches in front of the chest and the pack behind; arms, gun and head are drawn over it.
"""
import math
import sys
from pathlib import Path

import bpy
import numpy as np
from mathutils import Matrix

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import figure as F  # noqa: E402
import outfits as O  # noqa: E402
import people as P  # noqa: E402
from lib import mats, model, render  # noqa: E402

BODY = O.WADER_RINGS                            # the shape to dress. F.grown(BODY, 0.02) is 2 cm further out


def garment(by, z0, z1, mat, seed=1, folds=0.01):
    """A shell over the body between two heights, `by` metres out from it."""
    zs = [q[0] for q in BODY]
    at = lambda z, k: float(np.interp(z, zs, [q[k] for q in BODY]))
    rings = [(z, at(z, 1) + by, at(z, 2) + by, at(z, 3) + by, at(z, 4)) for z in sorted({z0, z1, *(z for z in zs if z0 < z < z1)})]
    return F.cloth(F.shell(rings, mat), folds, seed), rings


def neck(mat, r=0.02):
    """Collar and the dark gap round the neck. Everything that closes round the neck needs it, or the head melts in."""
    return [F.loop(0.104, 0.114, 0.182, r, mat, 12, tilt=0.008), O.neck_gap(0.178)]


def pouch(at, size, mat, flap=None, turn=0.0, web=None, pop=None):
    """A pouch standing out from the chest. `at` is the middle of its base; it faces `turn` degrees from the front.
    From above you see its lid, so the lid has the detail: an edge, a pull strap and a brass popper."""
    d, w, h = size
    ob = [model.box((d, w, h), mat, bevel=0.012, segments=3), model.box((d * 1.12, w * 1.08, 0.022), flap or mat, at=(0.004, 0, h - 0.012), bevel=0.008, segments=3),
          model.box((d * 1.16, w * 0.3, 0.008), web or mats.webbing(color='strap_dark'), at=(0.005, 0, h + 0.008), bevel=0.002)]
    ob.append(model.cylinder(0.009, 0.006, pop or mats.brass(edge=0.004), at=(d * 0.36, 0, h + 0.014), bevel=0.002, segments=14))
    return model.group(ob, at=at, rot=(0, 0, turn))


def icon(item, build, cells):
    """The piece as it lies in the inventory: three quarters from the front, a pack from behind, a hat from above."""
    look = {'h': (0, 42, 38), 'b': (0, -14, 152)}.get(item[0], (0, 16, 24))
    stand = np.array([[0, 1, 0], [0, 0, 1], [1, 0, 0]]) @ F.turn(*look)            # front to the camera, up is up
    O.ICON_HOLE = True
    try:
        model.group([model.group(build())], rot=[math.degrees(a) for a in Matrix(stand.tolist()).to_euler()])
    finally:
        O.ICON_HOLE = False
    bpy.context.view_layer.update()                                                # render.icon reads matrix_world
    render.icon(item, cells, exposure=0.6)


def main(pieces, cells):
    """pieces: {item id: builder}, cells: {item id: (columns, rows) of the icon}. Ids starting with h_ are helmets.
    Command line: item ids, or all of them; and `sprite` or `icon` for only one of the two."""
    args = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    only = {'sprite', 'icon'} & set(args) or {'sprite', 'icon'}
    for item in [a for a in args if a not in ('sprite', 'icon')] or pieces:
        if 'sprite' in only:
            render.reset()
            hat = item.startswith('h_')
            P.views(f'gear/{item}', pieces[item], head=hat, contact=0.35 if hat else 0.25, height=1.8 if hat else P.SPRITE_H)
        if 'icon' in only:
            render.reset(samples=16)
            icon(item, pieces[item], cells[item])
