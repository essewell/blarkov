"""Boar: the heaviest rifle. The widest body, timber cheeks on both sides held by brass straps, a big slotted muzzle
block, a heavy curved magazine and a belly of dark timber.

    bash tools/heavy.sh blender bash art/blender.sh art/weapons/w_boar.py [sprite] [icon]
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import kit as K  # noqa: E402
from lib import model  # noqa: E402


def build():
    core, trim, metal, dark = K.paint('gun_dark', 12), K.brass(), K.steel(5), K.dark()
    wood = lambda s=0: K.timber('gun_timber', 'x', s)
    ob = []
    # steel core of the receiver and a ribbed dust cover
    ob.append(K.plate([(-0.125, -0.040), (0.170, -0.040), (0.170, 0.040), (-0.125, 0.040)], 0.012, 0.072, core, 0.008))
    ob.append(K.plate([(-0.100, -0.030), (0.120, -0.030), (0.140, -0.022), (0.140, 0.022), (0.120, 0.030), (-0.100, 0.030)], 0.072, 0.084, core, 0.005))
    ob += [model.box((0.010, 0.062, 0.008), metal, at=(-0.080 + i * 0.044, 0, 0.0835), bevel=0.002) for i in range(5)]
    # timber cheeks on both sides, running on into the handguard
    for s in (1, -1):
        ob.append(model.box((0.392, 0.020, 0.066), wood(2 + s), at=(0.085, s * 0.054, 0.012), bevel=0.011, segments=3))
    ob.append(model.box((0.220, 0.096, 0.030), K.timber('gun_oxide', 'x', 4), at=(0.272, 0, 0.034), bevel=0.014, segments=3))
    ob.append(model.box((0.036, 0.020, 0.018), dark, at=(0.060, -0.062, 0.060), bevel=0.003))        # ejection port
    ob.append(model.box((0.034, 0.004, 0.006), trim, at=(0.060, -0.0645, 0.060), bevel=0.001))
    # three brass straps over the lot, and their rivets
    for x in (-0.040, 0.205, 0.360):
        ob.append(K.hoop(x, 0.022, 0.0665, 0.012, 0.086 if x < 0.2 else 0.078, trim))
    ob += K.rivets([(x + 0.011, s * 0.050) for x in (-0.040, 0.205, 0.360) for s in (1, -1)], 0.0788, trim, 0.0068)
    # barrel and the big slotted muzzle block
    ob.append(K.bar(0.380, 0.580, 0, 0.050, 0.0155, metal))
    ob.append(K.plate([(0.540, -0.046), (0.640, -0.040), (0.640, 0.040), (0.540, 0.046)], 0.018, 0.082, K.paint('gun_dark', 14), 0.008))
    for i in range(3):
        ob.append(model.box((0.016, 0.092, 0.030), dark, at=(0.558 + i * 0.030, 0, 0.034), bevel=0.003))
    ob.append(model.box((0.012, 0.052, 0.012), trim, at=(0.640, 0, 0.056), bevel=0.003))
    ob.append(model.box((0.012, 0.012, 0.016), trim, at=(0.525, 0, 0.090), bevel=0.0025))          # foresight
    # a carrying hoop of bent rod over the handguard
    ob.append(model.tube([(0.215, 0, 0.082), (0.222, 0, 0.128), (0.330, 0, 0.128), (0.337, 0, 0.082)], 0.0075, metal, sides=10, per=5))
    ob.append(model.cylinder(0.011, 0.100, K.timber('gun_oxide', 'x', 1), at=(0.2775, 0, 0.1235), rot=(0, 90, 0), bevel=0.003, segments=16))
    # butt: a short keg of lathed timber, two brass hoops and a flat brass end
    keg = [(0, 0), (0.050, 0), (0.058, 0.035), (0.0615, 0.085), (0.058, 0.135), (0.050, 0.170), (0, 0.170)]
    ob.append(model.lathe(keg, K.timber('gun_timber', 'x', 7), at=(-0.295, 0, 0.032), rot=(0, 90, 0), segments=40))
    ob += [model.lathe([(0.044, 0), (0.0625, 0), (0.0625, 0.013), (0.044, 0.013)], trim, at=(-0.295 + h, 0, 0.032), rot=(0, 90, 0), segments=40) for h in (0.030, 0.127)]
    ob.append(model.cylinder(0.050, 0.010, trim, at=(-0.300, 0, 0.032), rot=(0, 90, 0), bevel=0.003, segments=32))
    ob.append(model.box((0.060, 0.050, 0.042), K.timber('gun_timber', 'x', 7), at=(-0.140, 0, 0.034), bevel=0.012))
    # one belly of dark timber from the grip to the front strap, with the magazine let into it
    ob.append(model.box((0.420, 0.100, 0.040), K.timber('gun_oxide', 'x', 4), at=(0.160, 0, -0.020), bevel=0.016, segments=3))
    ob += [K.grip(K.timber('gun_timber', 'z', 8), x=-0.042, lean=18, long=0.116)] + K.trigger(0.040)
    return ob


def mag():
    """A smooth, fat half-moon case that sweeps back under the belly, one brass strap, a round brass boss."""
    a = np.linspace(0, 1.5, 16)
    r = 0.140
    path = np.column_stack([-r * (1 - np.cos(a)), r * np.sin(a), np.zeros(16)])
    ob = [K.swept(path, 0.085, 0.056, K.pale(3))]
    ob.append(K.strap(path, 7, 0.089, 0.060))
    ob.append(K.foot(path, 0.030, 0.092, 0.062))
    cx, cy = path[10, :2]
    ob.append(model.cylinder(0.017, 0.006, K.brass(2), at=(cx, cy, 0.030), bevel=0.002, segments=24))
    return ob


if __name__ == '__main__':
    K.main('w_boar', build, dict(muzzle=(0.640, 0), eject=(0.060, -0.062), foregrip=K.FORE, stock=(-0.300, 0)), cells=(4, 2), mag=mag,
           mag_at=(0.135, 0, 0.012), mag_rot=(-90, 2, 0), tilt=56)
