"""Adder: short box submachine gun. Pewter box, oxide lid with round holes, a wire stock folded along the right side,
a tap-handle grip under a perforated shroud.

    bash tools/heavy.sh blender bash art/blender.sh art/weapons/w_kord.py [sprite] [icon]
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import kit as K  # noqa: E402
from lib import model  # noqa: E402


def build():
    body, lid, trim, metal, dark = K.paint('gun_pewter', 4), K.paint('gun_oxide', 8), K.brass(), K.steel(), K.dark()
    ob = []
    # receiver: a plain box, wider than it looks, with a lid on top
    plan = [(-0.118, -0.036), (0.150, -0.036), (0.150, 0.036), (-0.118, 0.036)]
    ob.append(K.plate(plan, 0.010, 0.066, body, 0.008))
    lidp = [(-0.104, -0.030), (0.136, -0.030), (0.136, 0.030), (-0.104, 0.030)]
    ob.append(K.plate(lidp, 0.066, 0.080, lid, 0.006))
    # round holes in the lid, ringed in brass, so the top reads as a row of eyes
    for i in range(5):
        x = -0.082 + i * 0.047
        ob.append(model.lathe([(0.0125, 0), (0.0125, 0.0025), (0.0085, 0.0033), (0.0085, 0)], trim, at=(x, 0, 0.0795), segments=24))
        ob.append(model.cylinder(0.0087, 0.0018, dark, at=(x, 0, 0.0802), bevel=0.0006, segments=20))
    ob += K.rivets([(x, s * 0.0255) for x in (-0.100, 0.132) for s in (1, -1)], 0.0795, trim, 0.0062)
    # rear plate with the hinge of the stock
    ob.append(model.box((0.014, 0.080, 0.054), metal, at=(-0.124, 0, 0.012), bevel=0.004))
    # perforated shroud round the barrel: two columns of holes seen from above
    ob.append(model.cylinder(0.0285, 0.190, metal, at=(0.150, 0, 0.040), rot=(0, 90, 0), bevel=0.004, segments=36))
    for i in range(6):
        for s in (1, -1):
            ob.append(model.cylinder(0.0075, 0.0045, dark, at=(0.172 + i * 0.027, s * 0.0155, 0.0615), bevel=0.0005, segments=14))
    ob.append(model.cylinder(0.0315, 0.012, trim, at=(0.335, 0, 0.040), rot=(0, 90, 0), bevel=0.003, segments=36))
    ob.append(model.cylinder(0.0135, 0.034, dark, at=(0.340, 0, 0.040), rot=(0, 90, 0), bevel=0.002, segments=24))
    ob.append(model.box((0.014, 0.014, 0.016), trim, at=(0.318, 0, 0.0675), bevel=0.003))                 # foresight
    # tap-handle grip: a stalk under the shroud ending in a four-armed brass wheel
    ob.append(model.cylinder(0.0105, 0.075, metal, at=(0.262, 0, -0.030), bevel=0.003, segments=20))
    for k in range(2):
        ob.append(model.box((0.088, 0.017, 0.016), trim, at=(0.262, 0, -0.050), rot=(0, 0, 90 * k), bevel=0.0045))
    ob.append(model.cylinder(0.014, 0.020, trim, at=(0.262, 0, -0.064), bevel=0.004, segments=20))
    # wire stock folded forward along the right: two rods joined by a plate at the front, hinged at the back
    hinge, tip = -0.112, 0.150
    for y in (-0.052, -0.084):
        ob.append(model.tube([(hinge, y, 0.034), (tip - 0.014, y, 0.034), (tip, y, 0.034)], 0.0078, metal, sides=10, per=0))
    ob.append(model.tube([(hinge, -0.036, 0.034), (hinge, -0.052, 0.034)], 0.0078, metal, sides=10, per=0))
    ob.append(model.box((0.016, 0.050, 0.044), trim, at=(tip + 0.008, -0.068, 0.012), bevel=0.005))
    ob.append(model.cylinder(0.0105, 0.020, trim, at=(hinge, -0.036, 0.034), rot=(90, 0, 0), bevel=0.002, segments=16))
    # underneath: pistol grip behind the magazine, trigger and guard
    ob.append(K.grip(K.timber('gun_timber', 'z', 3), x=-0.030, lean=14, long=0.112))
    ob += K.trigger(0.050)
    return ob


def mag():
    """Straight box of folded steel: pressed ribs and a brass foot."""
    path = np.array([[0, 0, 0], [0, 0.10, 0], [0, 0.20, 0]])
    ob = [K.swept(path, 0.044, 0.030, K.pale(5))]
    for y in (0.035, 0.07, 0.14):
        ob.append(K.swept(np.array([[0, y, 0], [0, y + 0.010, 0]]), 0.047, 0.033, K.steel(8)))
    ob.append(K.swept(np.array([[0, 0.100, 0], [0, 0.112, 0]]), 0.049, 0.035, K.brass(2)))
    ob.append(K.swept(np.array([[0, 0.172, 0], [0, 0.210, 0]]), 0.052, 0.037, K.brass()))
    return ob


if __name__ == '__main__':
    K.main('w_kord', build, dict(muzzle=(0.358, 0), eject=(0.062, -0.034), foregrip=K.FORE, stock=(-0.12, -0.078)), cells=(3, 2), mag=mag,
           mag_at=(0.082, 0, 0.012), mag_rot=(-90, 0, 0), tilt=62)
