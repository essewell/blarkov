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
    ob.append(model.box((0.220, 0.128, 0.034), wood(9), at=(0.272, 0, 0.044), bevel=0.014, segments=3))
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
    # butt: a solid wedge of timber with a brass plate
    butt = [(-0.125, -0.036), (-0.200, -0.040), (-0.315, -0.058), (-0.315, 0.058), (-0.200, 0.040), (-0.125, 0.036)]
    ob.append(K.plate(butt, 0.014, 0.080, K.timber('gun_timber', 'x', 7), 0.014))
    ob.append(model.box((0.014, 0.122, 0.082), trim, at=(-0.322, 0, 0.012), bevel=0.004))
    ob.append(model.lathe([(0, 0), (0.016, 0), (0.016, 0.003), (0.012, 0.0045), (0, 0.0045)], trim, at=(-0.215, 0, 0.0795), segments=24))
    # belly of dark timber under the receiver, in front of the magazine, and a heavy grip
    ob.append(model.box((0.092, 0.072, 0.036), K.timber('gun_oxide', 'x', 4), at=(0.138, 0, -0.022), bevel=0.012, segments=3))
    ob += [K.grip(K.timber('gun_timber', 'z', 8), x=-0.042, lean=18, long=0.116)] + K.trigger(0.040)
    return ob


def mag():
    """Heavy curved box with pressed ribs, a brass strap and a brass foot."""
    a = np.linspace(0, 1.75, 18)
    r = 0.140
    path = np.column_stack([r * (1 - np.cos(a)), r * np.sin(a), np.zeros(18)])
    ob = [K.swept(path, 0.062, 0.044, K.steel(3))]
    for k in (2, 4, 6, 8, 10, 12, 14):
        ob.append(K.swept(path[k:k + 2], 0.066, 0.048, K.steel(7)))
    ob.append(K.swept(path[8:10], 0.068, 0.050, K.brass(2)))
    ob.append(K.swept(path[-2:] + (path[-1] - path[-2]) * 0.5, 0.076, 0.054, K.brass()))
    return ob


if __name__ == '__main__':
    K.main('w_boar', build, dict(muzzle=(0.640, 0), eject=(0.060, -0.062), foregrip=K.FORE, stock=(-0.322, 0)), cells=(4, 2), mag=mag,
           mag_at=(0.052, 0, 0.008), mag_rot=(-90, 2, 0), tilt=56)
