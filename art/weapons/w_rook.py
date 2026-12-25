"""Rook-12: pump shotgun. Two tubes side by side, a fat timber pump, a paddle butt with a brass disc.

    bash tools/heavy.sh blender bash art/blender.sh art/weapons/w_rook.py [sprite] [icon]
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import kit as K  # noqa: E402
from lib import mats, model  # noqa: E402
from lib.mats import PAL  # noqa: E402
from lib.nodes import hexc  # noqa: E402

PAL.setdefault('gun_hull', hexc('#8E3B2C'))

BARREL = (-0.024, 0.075)         # y, z of the upper tube, on the right
TUBE = (0.024, 0.018)            # the magazine tube below it, on the left: from above a dark gap shows between the two


def build():
    body, trim, metal, dark = K.paint('gun_bottle', 6), K.brass(), K.steel(), K.dark()
    bright = K.brass_hi(4)
    ob = []
    # receiver: a slab with the ejection slot on the right and a brass loading gate under it
    plan = [(-0.125, -0.030), (0.100, -0.030), (0.118, -0.024), (0.118, 0.024), (0.100, 0.030), (-0.125, 0.030)]
    ob.append(K.plate(plan, 0.012, 0.084, body, 0.008))
    ob.append(model.box((0.060, 0.012, 0.022), dark, at=(0.030, -0.0285, 0.060), bevel=0.003))
    ob.append(model.box((0.090, 0.006, 0.034), bright, at=(0.030, -0.033, 0.016), bevel=0.002))      # loading gate
    ob += [model.cylinder(0.0045, 0.006, trim, at=(x, -0.0325, 0.04), rot=(90, 0, 0), bevel=0.001, segments=12) for x in (-0.004, 0.064)]
    ob += K.rivets([(-0.100, s * 0.0215) for s in (1, -1)] + [(0.070, s * 0.0215) for s in (1, -1)], 0.0835, trim)
    # the two tubes, clamped by brass hoops, with the shorter one capped
    ob.append(K.bar(0.110, 0.690, BARREL[0], BARREL[1], 0.0210, metal))
    ob.append(K.bar(0.110, 0.690, TUBE[0], TUBE[1], 0.0190, metal))
    ob.append(K.bar(0.682, 0.702, BARREL[0], BARREL[1], 0.0170, dark))
    ob.append(model.box((0.034, 0.078, 0.108), trim, at=(0.668, 0, -0.006), bevel=0.009, segments=3))       # one brass yoke ties both tubes at the muzzle
    ob += K.rivets([(0.668, s * 0.0305) for s in (1, -1)], 0.1015, trim)
    for x in (0.455, 0.545):
        ob.append(K.hoop(x, 0.016, 0.0525, 0.000, 0.104, trim))
    ob.append(model.box((0.012, 0.014, 0.014), trim, at=(0.655, BARREL[0], 0.1015), bevel=0.003))          # bead
    # the pump: a fat timber grip sliding on the tubes, grooved, wide enough to show timber either side of the fist
    ob.append(model.box((0.270, 0.125, 0.064), K.timber('gun_timber', 'x', 11), at=(0.275, 0, 0.002), bevel=0.028, segments=4))
    ob += [model.box((0.011, 0.131, 0.069), K.cord(), at=(0.200 + i * 0.026, 0, 0.0015), bevel=0.004, segments=2) for i in range(6)]       # cord wound between the two brass hoops
    ob.append(model.box((0.020, 0.090, 0.040), trim, at=(0.152, 0, 0.012), bevel=0.005))
    ob.append(model.box((0.020, 0.090, 0.040), trim, at=(0.398, 0, 0.012), bevel=0.005))
    # paddle butt: a spade of timber with a brass disc let into it
    paddle = [(-0.125, -0.024), (-0.190, -0.021), (-0.235, -0.036), (-0.275, -0.065), (-0.305, -0.055), (-0.305, 0.055),
              (-0.275, 0.065), (-0.235, 0.036), (-0.190, 0.021), (-0.125, 0.024)]
    ob.append(K.plate(paddle, 0.016, 0.060, K.timber('gun_timber', 'x', 13), 0.011))
    ob.append(model.lathe([(0.027, 0), (0.040, 0), (0.040, 0.004), (0.036, 0.0055), (0.027, 0.0055)], trim, at=(-0.262, 0, 0.0598), segments=36))      # a brass ring round an opening through the butt
    ob.append(model.cylinder(0.028, 0.002, K.dark(), at=(-0.262, 0, 0.0612), bevel=0.0004, segments=36))
    ob.append(model.box((0.010, 0.118, 0.050), trim, at=(-0.309, 0, 0.012), bevel=0.003))
    ob.append(model.box((0.024, 0.052, 0.030), trim, at=(-0.124, 0, 0.022), bevel=0.005))
    # the neck of the paddle is the grip: no pistol grip under it
    ob.append(model.box((0.100, 0.046, 0.094), K.timber('gun_timber', 'x', 5), at=(-0.075, 0, 0.002), bevel=0.018, segments=3))
    ob += K.trigger(0.040)
    return ob


def shell():
    """A 12 gauge hull lying flat: red plastic, brass head. Built bigger than life, so it can be seen."""
    s = 2.0
    hull = mats.polymer(color='gun_hull', wear=0.4, grime=0.35, edge=0.004)
    ob = [model.cylinder(0.0105 * s, 0.050 * s, hull, at=(0, 0.0, 0), rot=(-90, 0, 0), bevel=0.001, segments=32)]
    ob[0].location = (0, 0.012 * s, 0.0105 * s)
    head = model.cylinder(0.0112 * s, 0.020 * s, K.brass(3), at=(0, 0, 0), rot=(-90, 0, 0), bevel=0.0012, segments=32)
    head.location = (0, 0.0, 0.0112 * s)
    cap = model.cylinder(0.0042 * s, 0.002 * s, K.dark(), at=(0, 0, 0), rot=(-90, 0, 0), bevel=0.0004, segments=16)
    cap.location = (0, -0.0004, 0.0112 * s)
    crimp = model.cylinder(0.0092 * s, 0.003 * s, K.dark(), at=(0, 0, 0), rot=(-90, 0, 0), bevel=0.001, segments=24)
    crimp.location = (0, 0.0625 * s, 0.0105 * s)
    return ob + [head, cap, crimp]


if __name__ == '__main__':
    K.main('w_rook', build, dict(muzzle=(0.700, BARREL[0]), eject=(0.040, -0.034), foregrip=K.FORE, stock=(-0.30, 0)), cells=(4, 1),
           mag=shell, attach=False, tilt=58)
