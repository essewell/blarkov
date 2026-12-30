"""Harrier: carbine with its curved magazine out of the left side. The reference for every other gun.

    bash tools/heavy.sh blender bash art/blender.sh art/weapons/w_vk74.py [sprite] [icon]
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import kit as K  # noqa: E402
from lib import model  # noqa: E402


def build():
    body, trim, metal = K.paint('gun_bottle', 3), K.brass(), K.steel()
    ob = []
    # receiver: one flat casting, waisted at the grip, with a raised lid held by brass rivets
    plan = [(-0.105, -0.026), (-0.075, -0.043), (0.045, -0.043), (0.065, -0.052), (0.185, -0.052), (0.2, -0.040),
            (0.2, 0.040), (0.185, 0.052), (0.065, 0.052), (0.045, 0.043), (-0.075, 0.043), (-0.105, 0.026)]
    ob.append(K.plate(plan, 0.012, 0.066, body, 0.008))
    lid = [(-0.072, -0.029), (0.05, -0.029), (0.07, -0.037), (0.178, -0.037), (0.178, 0.037), (0.07, 0.037), (0.05, 0.029), (-0.072, 0.029)]
    ob.append(K.plate(lid, 0.06, 0.077, body, 0.006))
    ob += K.rivets([(-0.058, s * 0.0195) for s in (1, -1)] + [(0.165, s * 0.027) for s in (1, -1)] + [(0.082, s * 0.027) for s in (1, -1)], 0.0765, trim)
    # magazine housing on the left, ejection port and bolt on the right
    ob.append(model.box((0.068, 0.026, 0.050), metal, at=(0.12, 0.056, 0.016), bevel=0.006))
    ob.append(model.box((0.066, 0.014, 0.012), K.dark(), at=(0.115, -0.050, 0.060), bevel=0.003))
    ob.append(model.cylinder(0.009, 0.036, metal, at=(0.075, -0.045, 0.048), rot=(90, 0, 0), segments=20))
    ob.append(model.lathe([(0, 0), (0.013, 0), (0.017, 0.009), (0.013, 0.019), (0, 0.021)], trim, at=(0.075, -0.078, 0.048), rot=(90, 0, 0), segments=24))
    # a tally plate and the rivets of the seam on the right side, where the icon looks
    ob.append(model.box((0.052, 0.004, 0.020), K.steel(9), at=(-0.012, -0.0445, 0.028), bevel=0.0015))
    ob += [model.lathe([(0, 0), (0.0058, 0), (0.0046, 0.0032), (0, 0.0044)], trim, at=(x, y, 0.022), rot=(90, 0, 0), segments=14)
           for x, y in ((-0.066, -0.043), (-0.05, -0.043), (0.028, -0.043), (0.172, -0.052), (0.094, -0.052))]
    # short barrel in its wide slotted brass jacket
    ob += K.jacket(0.2, 0.425, 0.044, 0.014, 0.076, 5, trim)
    ob.append(model.box((0.02, 0.098, 0.066), metal, at=(0.205, 0, 0.012), bevel=0.006))
    ob.append(K.plate([(0.42, -0.046), (0.446, -0.030), (0.446, 0.030), (0.42, 0.046)], 0.012, 0.076, metal, 0.007))
    ob += [K.bar(0.44, 0.505, 0, 0.044, 0.0185, metal), K.bar(0.482, 0.512, 0, 0.044, 0.026, K.dark())]
    # carrying bar, wound with waxed cord, on two brass posts
    for x in (-0.045, 0.145):
        ob.append(model.box((0.02, 0.02, 0.05), trim, at=(x, 0, 0.074), bevel=0.005))
    ob += K.wound((-0.030, 0, 0.122), (0.130, 0, 0.122), 0.0125, K.timber())
    # ring butt: a bent hoop of red timber on a steel tang, brass at the shoulder
    ob.append(K.plate([(-0.15, -0.017), (-0.095, -0.028), (-0.095, 0.028), (-0.15, 0.017)], 0.018, 0.062, metal, 0.006))
    ob.append(K.ring(-0.205, 0, 0.068, 0.054, 0.040, 0.027, 0.046, K.timber('gun_oxide', seed=2)))
    ob.append(K.ring(-0.205, 0, 0.0688, 0.0548, 0.040, 0.031, 0.051, trim, (math.pi * 0.78, math.pi * 1.22)))
    ob.append(model.box((0.03, 0.044, 0.056), trim, at=(-0.142, 0, 0.012), bevel=0.006))
    # underneath, for the icon
    ob += [K.grip(K.timber('gun_timber', 'z'))] + K.trigger()
    ob.append(model.box((0.07, 0.034, 0.03), K.timber(), at=(0.285, 0, -0.012), bevel=0.01))
    return ob


def mag():
    """Curved box of folded steel, ribbed, with a brass foot."""
    a = np.linspace(0, 0.62, 12)
    r = 0.26
    path = np.column_stack([r * (1 - np.cos(a)), r * np.sin(a), np.zeros(12)])
    ob = [K.swept(path, 0.066, 0.040, K.pale(4))]
    for k in (2, 4, 7):                                          # pressed ribs
        ob.append(K.swept(path[k:k + 2], 0.069, 0.043, K.steel(7)))
    ob.append(K.strap(path, 5, 0.071, 0.045))
    ob.append(K.foot(path, 0.035, 0.075, 0.048))
    return ob


if __name__ == '__main__':
    K.main('w_vk74', build, dict(muzzle=(0.512, 0), eject=(0.115, -0.055), foregrip=K.FORE, stock=(-0.285, 0)), cells=(4, 2), mag=mag, mag_at=(0.12, 0.062, 0.042))
