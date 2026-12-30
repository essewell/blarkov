"""Kestrel: thin straight rifle. A girder frame with round holes, a rail marked like a ruler, an open frame stock and a
small canted drum.

    bash tools/heavy.sh blender bash art/blender.sh art/weapons/w_kestrel.py [sprite] [icon]
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import kit as K  # noqa: E402
from lib import model  # noqa: E402
from lib.mats import PAL  # noqa: E402
from lib.nodes import hexc  # noqa: E402

PAL.setdefault('gun_chalk', hexc('#B3B7AF'))


def build():
    metal, dark, trim = K.steel(2), K.dark(), K.brass()
    pale = K.paint('gun_chalk', 7)
    ob = []
    # girder: a dark core under a wide top plate, pale chords down the sides. The ringed holes are in the plate, because
    # that is the face the player sees
    x0, x1, n = -0.100, 0.290, 6
    mid = (x0 + x1) / 2
    ob.append(model.box((x1 - x0, 0.062, 0.064), dark, at=(mid, 0, 0.004), bevel=0.004))
    post = (x1 - x0) / n
    for s in (1, -1):
        ob.append(model.box((x1 - x0, 0.007, 0.060), pale, at=(mid, s * 0.034, 0.004), bevel=0.0025))
    ob.append(model.box((x1 - x0, 0.090, 0.010), pale, at=(mid, 0, 0.068), bevel=0.004))             # top plate, z 0.063 to 0.073
    for k in range(n):
        cx = x0 + post * (k + 0.5)
        ob.append(model.lathe([(0.0195, 0), (0.0195, 0.0004), (0.0245, 0.0016), (0.0245, 0.0046), (0.0195, 0.0046)], trim, at=(cx, -0.0175, 0.0775), segments=28))
        ob.append(model.cylinder(0.0198, 0.0014, dark, at=(cx, -0.0175, 0.0778), bevel=0.0003, segments=28))
    # the rail: a ruler on the left edge, with a dark tick every 24 mm and a long one every fifth
    ob.append(model.box((0.520, 0.030, 0.008), pale, at=(0.160, 0.0225, 0.078), bevel=0.0025))
    for i in range(22):
        ob.append(model.box((0.0035, 0.026 if i % 5 == 0 else 0.015, 0.0035), dark, at=(-0.092 + i * 0.024, 0.0225, 0.0855), bevel=0.0006))
    ob.append(model.box((0.034, 0.036, 0.016), trim, at=(0.222, 0.0225, 0.082), bevel=0.004))       # slider
    ob.append(model.lathe([(0.0125, 0), (0.0125, 0.020), (0.0085, 0.020), (0.0085, 0)], trim, at=(-0.060, -0.012, 0.078), segments=24))   # rear sight ring
    ob.append(model.box((0.010, 0.012, 0.018), trim, at=(0.420, -0.012, 0.078), bevel=0.002))       # front post
    # thin barrel in a slim sleeve, clamped, with a forked muzzle
    ob.append(K.bar(0.285, 0.440, 0, 0.044, 0.021, dark))
    ob.append(K.bar(0.435, 0.620, 0, 0.044, 0.0135, metal))
    for x in (0.300, 0.420):
        ob.append(K.bar(x, x + 0.016, 0, 0.044, 0.0245, trim))
    ob.append(K.bar(0.585, 0.640, 0, 0.044, 0.0175, dark))
    ob += [model.box((0.034, 0.0045, 0.030), metal, at=(0.612, s * 0.0135, 0.030), bevel=0.0012) for s in (1, -1)]
    # open frame stock: two diverging rails and a crossbar, so you can see the ground through it
    for s in (1, -1):
        ob.append(model.box((0.212, 0.018, 0.034), pale, at=(-0.208, s * 0.0350, 0.026), rot=(0, 0, -s * 5.5), bevel=0.004))
    ob.append(model.box((0.012, 0.012, 0.012), trim, at=(-0.215, 0.0, 0.0), bevel=0.001))
    ob.append(model.box((0.014, 0.112, 0.046), trim, at=(-0.318, 0, 0.012), bevel=0.004))
    ob.append(model.box((0.012, 0.085, 0.020), metal, at=(-0.215, 0, 0.040), bevel=0.003))
    ob.append(model.box((0.056, 0.022, 0.016), K.timber('gun_oxide', 'x', 3), at=(-0.178, 0, 0.060), bevel=0.006))   # cheek pad
    ob.append(model.box((0.020, 0.044, 0.046), pale, at=(-0.112, 0, 0.010), bevel=0.004))
    ob += [K.grip(K.timber('gun_timber', 'z', 6), x=-0.028, lean=20, long=0.116)] + K.trigger(0.052)
    return ob


def mag():
    """A small drum on a short neck: it sits canted under the frame."""
    rr = 0.066
    ob = [K.swept(np.array([[0, 0, 0], [0, 0.030, 0], [0, 0.060, 0]]), 0.034, 0.030, K.brass(5))]
    drum = model.lathe([(0, -0.019), (rr - 0.006, -0.019), (rr, -0.0135), (rr, 0.0135), (rr - 0.006, 0.019), (0, 0.019)], K.pale(1), at=(0, 0.060 + rr - 0.008, 0), segments=40)
    ob.append(drum)
    ob.append(model.lathe([(0, 0.0185), (rr * 0.62, 0.0185), (rr * 0.62, 0.0225), (0, 0.0225)], K.brass(), at=(0, 0.060 + rr - 0.008, 0), segments=32))
    ob += [model.box((0.012, 0.0105, 0.026), K.dark(), at=(rr * 0.80 * math.cos(a), 0.060 + rr - 0.008 + rr * 0.80 * math.sin(a), 0.0), rot=(0, 0, math.degrees(a) - 90), bevel=0.002)
           for a in np.linspace(0, 2 * math.pi, 7)[:-1]]
    return ob


if __name__ == '__main__':
    K.main('w_kestrel', build, dict(muzzle=(0.640, 0), eject=(0.100, -0.026), foregrip=K.FORE, stock=(-0.318, 0)), cells=(4, 2), mag=mag,
           mag_at=(0.070, 0, 0.012), mag_rot=(-90, -60, 0), tilt=56)
