"""Heron: the longest gun. Thin barrel with a folded bipod, a brass telescope hung off to the left on brackets, a
skeleton stock of rods and a wire cheek rest.

    bash tools/heavy.sh blender bash art/blender.sh art/weapons/w_strelok.py [sprite] [icon]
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

PAL.setdefault('gun_leather', hexc('#6B4B2F'))
SCOPE_Y, SCOPE_Z = 0.063, 0.104
SX = 0.080                       # the scope sits this far forward of where it was, so the bell clears the head


def build():
    body, trim, metal, dark = K.paint('gun_bottle', 9), K.brass(), K.steel(4), K.dark()
    leather = mats.leather(color='gun_leather', wear=0.5, grime=0.4, edge=0.004)
    ob = []
    # slim receiver with a charging knob on the right
    ob.append(K.plate([(-0.105, -0.021), (0.080, -0.021), (0.100, -0.026), (0.200, -0.026), (0.200, 0.026), (0.100, 0.026), (0.080, 0.021), (-0.105, 0.021)], 0.012, 0.070, body, 0.007))
    ob.append(model.box((0.100, 0.034, 0.010), metal, at=(0.040, 0, 0.070), bevel=0.003))
    ob.append(model.cylinder(0.0055, 0.034, metal, at=(0.030, -0.021, 0.052), rot=(90, 0, 0), bevel=0.001, segments=14))
    ob.append(model.cylinder(0.0115, 0.014, trim, at=(0.030, -0.055, 0.052), rot=(90, 0, 0), bevel=0.003, segments=20))
    ob += K.rivets([(-0.082, s * 0.0155) for s in (1, -1)] + [(0.176, s * 0.0195) for s in (1, -1)], 0.0695, trim)
    # long thin barrel, a bipod block with the legs folded forward along it, a brass hider
    ob.append(model.box((0.060, 0.058, 0.042), metal, at=(0.215, 0, 0.026), bevel=0.006))
    ob.append(K.bar(0.200, 0.880, 0, 0.049, 0.0105, metal))
    ob.append(K.bar(0.250, 0.420, 0, 0.049, 0.0165, dark))
    ob.append(model.box((0.034, 0.074, 0.030), trim, at=(0.455, 0, 0.034), bevel=0.005))
    for s in (1, -1):
        ob.append(model.box((0.300, 0.0105, 0.0105), metal, at=(0.600, s * 0.0345, 0.0425), bevel=0.0025))
        ob.append(model.box((0.014, 0.0145, 0.016), trim, at=(0.464, s * 0.0345, 0.0375), bevel=0.003))
        ob.append(model.cylinder(0.0085, 0.018, trim, at=(0.752, s * 0.0345, 0.0425), rot=(0, 90, 0), bevel=0.003, segments=14))
    ob.append(K.bar(0.822, 0.905, 0, 0.049, 0.0165, trim))
    ob += [model.box((0.012, 0.040, 0.0045), dark, at=(0.842 + i * 0.020, 0, 0.0598), bevel=0.001) for i in range(3)]
    ob.append(model.box((0.008, 0.008, 0.018), trim, at=(0.78, 0, 0.056), bevel=0.0015))        # foresight
    # telescope on two brackets, to the left of the gun
    ob.append(K.bar(-0.020 + SX, 0.250 + SX, SCOPE_Y, SCOPE_Z, 0.0165, trim))
    ob.append(K.bar(-0.062 + SX, -0.018 + SX, SCOPE_Y, SCOPE_Z, 0.0225, K.brass(5)))                       # eyepiece
    ob.append(model.lathe([(0, 0), (0.0245, 0), (0.0245, 0.004), (0.0225, 0.007), (0, 0.007)], dark, at=(-0.0635 + SX, SCOPE_Y, SCOPE_Z), rot=(0, -90, 0), segments=28))
    ob.append(K.bar(0.236 + SX, 0.318 + SX, SCOPE_Y, SCOPE_Z, 0.034, K.brass(7)))                          # objective bell
    ob.append(K.bar(0.316 + SX, 0.332 + SX, SCOPE_Y, SCOPE_Z, 0.0355, leather))                            # leather cap, shut
    ob.append(model.box((0.010, 0.012, 0.026), leather, at=(0.322 + SX, SCOPE_Y + 0.0355, SCOPE_Z - 0.013), bevel=0.003))   # its strap
    for x in (0.020 + SX, 0.185 + SX):
        ob.append(model.box((0.026, 0.084, 0.012), trim, at=(x, 0.028, 0.072), bevel=0.003))
        ob.append(model.box((0.020, 0.020, 0.024), trim, at=(x, SCOPE_Y, 0.074), bevel=0.004))
    ob.append(model.cylinder(0.0105, 0.020, trim, at=(0.105 + SX, SCOPE_Y, SCOPE_Z + 0.014), bevel=0.003, segments=20))            # elevation turret
    ob.append(model.cylinder(0.0095, 0.018, trim, at=(0.105 + SX, SCOPE_Y + 0.016, SCOPE_Z), rot=(-90, 0, 0), bevel=0.003, segments=20))   # windage turret
    # skeleton stock: two rods opening out to a hoop, a timber cheek pad, and a wire cheek rest
    for s in (1, -1):
        ob.append(model.tube([(-0.105, s * 0.012, 0.050), (-0.160, s * 0.016, 0.046), (-0.300, s * 0.033, 0.032)], 0.0095, metal, sides=10, per=0))
        ob.append(model.tube([(-0.110, s * 0.010, 0.020), (-0.200, s * 0.018, 0.024), (-0.300, s * 0.033, 0.032)], 0.0080, metal, sides=10, per=0))
    ob.append(model.box((0.016, 0.092, 0.048), trim, at=(-0.308, 0, 0.012), bevel=0.004))
    ob.append(model.box((0.090, 0.028, 0.022), K.timber('gun_oxide', 'x', 5), at=(-0.185, 0, 0.056), bevel=0.007))
    ob.append(model.tube([(-0.100, 0.019, 0.086), (-0.150, 0.026, 0.092), (-0.250, 0.026, 0.092), (-0.262, 0, 0.092),
                          (-0.250, -0.026, 0.092), (-0.150, -0.026, 0.092), (-0.100, -0.019, 0.086)], 0.0062, trim, sides=8, per=3))
    ob += [K.grip(K.timber('gun_timber', 'z', 10), x=-0.034, lean=20, long=0.116)] + K.trigger(0.048)
    return ob


def mag():
    """Ten-round box, a little curved, with a brass foot."""
    a = np.linspace(0, 0.22, 8)
    r = 0.34
    path = np.column_stack([r * (1 - np.cos(a)), r * np.sin(a), np.zeros(8)])
    ob = [K.swept(path, 0.052, 0.036, K.pale(2))]
    for k in (2, 5):
        ob.append(K.swept(path[k:k + 2], 0.055, 0.039, K.steel(6)))
    ob.append(K.strap(path, 3, 0.057, 0.041))
    ob.append(K.foot(path, 0.026, 0.060, 0.042))
    return ob


if __name__ == '__main__':
    K.main('w_strelok', build, dict(muzzle=(0.905, 0), eject=(0.10, -0.030), foregrip=K.FORE, stock=(-0.308, 0)), cells=(5, 2), mag=mag,
           mag_at=(0.070, 0, 0.012), mag_rot=(-90, 8, 0), tilt=56)
