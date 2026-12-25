"""Things that carry: the tactical rig and the day and raid packs. The chest rig and sling bag are in gear_starter.py.
The rig stands out from the chest on a stiff panel with a grid of pouches. The day pack is a roll-top sack with bottle
pockets, the raid pack is as wide as the shoulders and half as deep as a person, with a bedroll across the top.

    bash tools/heavy.sh blender bash art/blender.sh art/characters/gear_carry.py [rig_tac] [bag_day] [bag_raid] [sprite] [icon]
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import figure as F  # noqa: E402
import gear as G  # noqa: E402
import gear_kit as K  # noqa: E402
from lib import mats, model  # noqa: E402

YOKE = [(0.0, 22), (0.10, 30), (0.163, 62), (0.178, 90), (0.163, 118), (0.10, 150), (0.0, 158)]      # (z, phi) over a shoulder, as a strap


def shoulders(rings, mat, width, thick, out, web, brass, down=(-0.06, 160), pack=False):
    """Two padded straps over the shoulders from the chest to the back, each with a webbing core and a brass slide."""
    ob = []
    if pack and K.ICON:                  # seen from behind in the icon, the straps would only hang in the air
        return ob
    for s in (1, -1):
        route = [(z, s * p) for z, p in YOKE] + [(down[0], s * down[1])]
        ob.append(F.strap(rings, route, width, mat, out, thick, 6))
        ob.append(F.strap(rings, route, width * 0.42, web, out + thick, 0.006, 6))
        ob.append(model.box((0.03, width * 0.8, 0.012), brass, at=tuple(F.on_ring(rings, 0.06, s * 31, out + thick - 0.004)), rot=(0, 34, s * 8), bevel=0.003))
    return ob


def rig_tac():
    """Tactical rig: a stiff panel on the chest with four magazine pouches over a utility pouch and two small ones, a cummerbund,
    padded shoulder straps, quick-pull cord on every lid."""
    cloth = mats.canvas(color='rig_cloth', wear=0.4, grime=0.12, seed=6)
    lid = mats.canvas(color='rig_cloth', wear=0.5, grime=0.15, seed=26)
    web, dark, cord = mats.webbing(color='webbing', wear=0.45), mats.webbing(color='strap_dark', wear=0.35), mats.rope(color='sedge_dry', wear=0.3)
    brass = mats.brass(edge=0.004)
    body = F.grown(G.BODY, 0.022)
    ob = [F.strap(body, [(-0.235, p) for p in np.linspace(0, 360, 49)], 0.085, cloth, 0.0, 0.014, 2)]                          # cummerbund
    for p0 in (1, -1):
        ob.append(model.box((0.034, 0.04, 0.012), brass, at=tuple(F.on_ring(body, -0.235, p0 * 78, 0.014)), rot=(0, 0, p0 * -12), bevel=0.003))
    panel, grid = K.plate(body, -0.2, 0.115, lambda t: 46 - 10 * max(0.0, (t - 0.8) / 0.2) ** 1.5, 0.01, 0.026, cloth)
    ob.append(panel)
    ob.append(model.tube([grid(t, 0.035)[0] for t in np.linspace(0.06, 0.8, 8)], 0.004, dark, sides=6, per=3))
    ob.append(model.tube([grid(t, 0.965)[0] for t in np.linspace(0.06, 0.8, 8)], 0.004, dark, sides=6, per=3))
    ob += shoulders(body, cloth, 0.058, 0.02, 0.014, web, brass, (-0.1, 168))

    def pouch_at(z, phi, size, tag):
        x, y, _ = F.on_ring(body, z + 0.02, phi, 0.04)
        n = (math.cos(math.radians(phi)), math.sin(math.radians(phi)), 0)
        ob.append(G.pouch((x, y, z), size, cloth, flap=lid, turn=math.degrees(math.atan2(y, x)) * 0.9, web=dark))
        ob.append(model.tube([(x + n[0] * size[0] * 0.5, y + n[1] * size[0] * 0.5, z + size[2] + 0.01), (x + n[0] * size[0] * 0.9, y + n[1] * size[0] * 0.9, z + size[2] - 0.03),
                              (x + n[0] * (size[0] * 1.0 + 0.012), y + n[1] * (size[0] * 1.0 + 0.012), z + size[2] - 0.05)], 0.0035, cord, sides=6, per=3))
        return tag

    for phi in (-30, -10, 10, 30):
        pouch_at(-0.02, phi * 1.0, (0.052, 0.062, 0.1), 'mag')
    pouch_at(-0.175, 26, (0.066, 0.118, 0.085), 'util')
    pouch_at(-0.17, -6, (0.052, 0.056, 0.075), 'small')
    pouch_at(-0.17, -28, (0.052, 0.056, 0.075), 'small')
    at, n = grid(0.93, 0.5)
    ob.append(model.box((0.056, 0.07, 0.006), mats.canvas(color='chalk', wear=0.55, grime=0.5), at=tuple(at), rot=K.tilt(n), bevel=0.001))                       # id patch
    return ob + G.neck(cloth, 0.022)


def sack(shift, rings, mat, seed):
    """A rounded bag standing behind the chest: rings are (z, depth, width, squareness), shift is its middle x."""
    return F.cloth(F.shell([(z, d, d, w, e, shift) for z, d, w, e in rings], mat, 60), 0.012, seed)


def bag_day():
    """Day pack: waxed green roll-top sack, two leather buckle straps over the roll, a bottle pocket on each side with a
    tin flask in it, a top handle, padded shoulder straps."""
    wax = mats.canvas(color='pack_green', wear=0.5, grime=0.2, seed=14)
    roll = mats.canvas(color='pack_green', wear=0.6, grime=0.25, seed=22)
    hide, web, dark = mats.leather(wear=0.35), mats.webbing(color='webbing', wear=0.4), mats.webbing(color='strap_dark', wear=0.4)
    brass, tin = mats.brass(edge=0.004), mats.gunmetal(color='pewter', wear=0.6, grime=0.3, seed=3)
    pad = mats.canvas(color='pack_green', wear=0.4, grime=0.2, seed=5)
    cx = -0.225
    body = sack(cx, [(-0.37, 0.068, 0.12, 3.0), (-0.33, 0.085, 0.142, 3.3), (-0.1, 0.092, 0.152, 3.6), (0.09, 0.088, 0.15, 3.6), (0.15, 0.078, 0.14, 3.2)], wax, 4)
    ob = [body, model.box((0.05, 0.24, 0.44), mats.canvas(color='strap_dark', wear=0.5, grime=0.2, seed=8), at=(-0.155, 0, -0.1), bevel=0.016, segments=3)]       # padded back panel: the pack sits on him
    ob.append(model.cylinder(0.062, 0.31, roll, at=(cx, 0.155, 0.19), rot=(90, 0, 0), bevel=0.02, segments=36))               # roll-top
    for y in (0.1, -0.1):
        ob.append(model.tube([(cx + 0.075, y, 0.12), (cx + 0.07, y, 0.19), (cx, y, 0.258), (cx - 0.07, y, 0.19), (cx - 0.1, y, 0.1), (cx - 0.106, y, -0.03)], 0.013, hide, sides=8, per=5))
        ob.append(model.box((0.03, 0.035, 0.014), brass, at=(cx + 0.07, y, 0.1), rot=(0, -20, 0), bevel=0.003))
    ob.append(model.tube([(cx + 0.08, 0.0, 0.22), (cx + 0.1, 0.0, 0.205), (cx + 0.1, 0.0, 0.175)], 0.0045, hide, sides=6, per=3))
    for s in (1, -1):
        ob.append(model.group([model.cylinder(0.046, 0.25, wax, bevel=0.012, segments=28), model.loft([(0, 0, 0.245), (0, 0, 0.256)], [0.047, 0.047], dark, sides=24),
                               model.cylinder(0.032, 0.05, tin, at=(0.0, 0.0, 0.2), bevel=0.008, segments=20), model.cylinder(0.024, 0.014, brass, at=(0.0, 0.0, 0.25), bevel=0.004, segments=16)],
                              at=(cx - 0.005, s * 0.178, -0.34)))                                                          # bottle pocket with flask
        ob.append(model.tube([(cx - 0.046, s * 0.12, -0.12), (cx - 0.04, s * 0.16, -0.06), (cx - 0.02, s * 0.185, -0.02)], 0.007, dark, sides=6, per=3))
        for z in (-0.04, -0.22):                                                                                          # compression straps round the side
            ob.append(model.tube([(cx + 0.085, s * 0.075, z), (cx + 0.08, s * 0.14, z), (cx + 0.0, s * 0.153, z), (cx - 0.08, s * 0.14, z), (cx - 0.088, s * 0.075, z)], 0.0085, web, sides=6, per=4))
    ob.append(model.box((0.01, 0.16, 0.14), wax, at=(cx - 0.092, 0, -0.22), bevel=0.01))                                  # patch pocket on the back
    ob.append(model.box((0.012, 0.16, 0.02), dark, at=(cx - 0.096, 0, -0.1), bevel=0.004))
    ob += shoulders(F.grown(G.BODY, 0.034), pad, 0.052, 0.022, 0.012, web, brass, pack=True)
    return ob


def bag_raid():
    """Raid pack: wide deep top-loader with a bedroll across the top, a lid under two long buckled straps, a big pouch on each
    side with a tin cup clipped to one, a frame hoop behind, padded shoulder straps and a hip belt."""
    can = mats.canvas(color='pack_oxide', wear=0.5, grime=0.3, seed=18)
    can2 = mats.canvas(color='pack_lid', wear=0.55, grime=0.4, seed=33)
    hide, web, dark = mats.leather(wear=0.4), mats.webbing(color='webbing', wear=0.5), mats.webbing(color='strap_dark', wear=0.45)
    brass, steel = mats.brass(edge=0.004), mats.gunmetal(color='pewter', wear=0.6, grime=0.4, seed=9)
    wool, cord = mats.wool(color='roll_wool', rib=0, grime=0.3), mats.rope(color='sedge_dry', wear=0.3)
    cx = -0.285
    ob = [sack(cx, [(-0.42, 0.105, 0.158, 3.0), (-0.38, 0.13, 0.189, 3.3), (-0.1, 0.145, 0.207, 3.8), (0.12, 0.14, 0.202, 3.8), (0.2, 0.125, 0.180, 3.4)], can, 6)]
    lid = F.shell([(0.12, 0.148, 0.148, 0.213, 3.6, cx), (0.2, 0.14, 0.14, 0.204, 3.6, cx), (0.255, 0.1, 0.1, 0.176, 3.0, cx), (0.272, 0.05, 0.05, 0.123, 2.8, cx)], can2, 56)
    ob.append(F.cloth(lid, 0.01, 12))
    ob.append(model.box((0.05, 0.3, 0.56), mats.canvas(color='strap_dark', wear=0.5, grime=0.2, seed=8), at=(-0.155, 0, -0.14), bevel=0.016, segments=3))        # padded back panel
    ob.append(model.box((0.03, 0.264, 0.19), can2, at=(cx - 0.168, 0, -0.34), bevel=0.012, segments=3))                                                  # outside pocket on the back
    ob.append(model.box((0.034, 0.273, 0.05), can, at=(cx - 0.17, 0, -0.17), bevel=0.012, segments=3))
    ob.append(model.box((0.036, 0.05, 0.012), brass, at=(cx - 0.173, 0, -0.205), bevel=0.003))
    ob.append(model.cylinder(0.075, 0.44, wool, at=(cx - 0.015, 0.22, 0.345), rot=(90, 0, 0), bevel=0.02, segments=36))                                 # bedroll
    for y in (0.207, -0.207, 0.0):
        ob.append(model.cylinder(0.0775, 0.022, dark, at=(cx - 0.015, y + 0.011, 0.345), rot=(90, 0, 0), bevel=0.004, segments=36))
    for y in (-0.123, 0.123):
        ob.append(model.tube([(cx - 0.015, y, 0.425), (cx + 0.07, y, 0.4), (cx + 0.095, y, 0.34), (cx + 0.1, y, 0.22), (cx + 0.142, y, 0.14), (cx + 0.15, y, -0.02), (cx + 0.15, y, -0.2)], 0.0125, hide, sides=8, per=5))
        ob.append(model.tube([(cx - 0.015, y, 0.425), (cx - 0.1, y, 0.375), (cx - 0.1, y, 0.27), (cx - 0.15, y, 0.12), (cx - 0.152, y, -0.1)], 0.0125, hide, sides=8, per=5))
        ob.append(model.box((0.034, 0.04, 0.014), brass, at=(cx + 0.1, y, 0.215), rot=(0, 60, 0), bevel=0.003))
        for z in (-0.3, -0.2):
            ob.append(model.tube([(cx + 0.14, y, z), (cx + 0.15, y + 0.01, z - 0.01)], 0.01, dark, sides=6, per=0))
    ob.append(model.tube([(cx - 0.015, 0.21, 0.345 + 0.075), (cx - 0.015, 0.0, 0.345 + 0.075 + 0.005), (cx - 0.015, -0.21, 0.345 + 0.075)], 0.006, cord, sides=6, per=4))
    for s in (1, -1):
        ob.append(model.group([model.box((0.2, 0.1, 0.2), can2, bevel=0.02, segments=3), model.box((0.215, 0.11, 0.03), can, at=(0, 0, 0.19), bevel=0.01, segments=3),
                               model.box((0.22, 0.034, 0.01), dark, at=(0, 0, 0.222), bevel=0.003), model.cylinder(0.011, 0.007, brass, at=(0.07, 0, 0.223), bevel=0.003, segments=14)],
                              at=(cx + 0.0, s * 0.26, -0.38), rot=(0, 0, 0)))
        ob.append(model.tube([(cx - 0.07, s * 0.176, -0.1), (cx - 0.05, s * 0.22, -0.12), (cx + 0.0, s * 0.246, -0.12)], 0.007, dark, sides=6, per=3))
        for z in (-0.1, 0.05):
            ob.append(model.tube([(cx + 0.14, s * 0.088, z), (cx + 0.13, s * 0.176, z), (cx + 0.0, s * 0.207, z), (cx - 0.13, s * 0.176, z), (cx - 0.14, s * 0.088, z)], 0.0095, web, sides=6, per=4))
    ob.append(model.group([model.cylinder(0.036, 0.09, steel, bevel=0.006, segments=24), model.cylinder(0.027, 0.012, dark, at=(0, 0, 0.088), bevel=0.003, segments=16)],
                          at=(cx + 0.02, -0.325, -0.2), rot=(0, 0, 0)))                                           # tin cup clipped on the right pouch
    ob.append(model.tube([(cx - 0.15, 0.176, -0.38), (cx - 0.16, 0.176, 0.0), (cx - 0.16, 0.106, 0.3), (cx - 0.16, -0.106, 0.3), (cx - 0.16, -0.176, 0.0), (cx - 0.15, -0.176, -0.38)], 0.011, steel, sides=8, per=6))    # frame hoop
    body = F.grown(G.BODY, 0.034)
    ob += shoulders(body, mats.canvas(color='pack_oxide', wear=0.4, grime=0.2, seed=4), 0.07, 0.026, 0.014, web, brass, pack=True)
    if not K.ICON:
        ob.append(F.strap(body, [(-0.3, p) for p in np.linspace(0, 360, 49)], 0.07, mats.canvas(color='pack_oxide', wear=0.4, grime=0.2, seed=4), 0.0, 0.016, 2))    # hip belt
        ob.append(model.box((0.044, 0.07, 0.014), brass, at=tuple(F.on_ring(body, -0.3, 0, 0.018)), rot=(0, 0, 0), bevel=0.004))
    return ob


PIECES = {'rig_tac': rig_tac, 'bag_day': bag_day, 'bag_raid': bag_raid}
CELLS = {'rig_tac': (3, 3), 'bag_day': (3, 3), 'bag_raid': (4, 4)}

if __name__ == '__main__':
    K.main(PIECES, CELLS)
