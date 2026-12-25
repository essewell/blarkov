"""Tern: stubby pistol with a wide square slide and a brass cocking ring standing off the back.

    bash tools/heavy.sh blender bash art/blender.sh art/weapons/w_p9.py [sprite] [icon]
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

PAL.setdefault('gun_cork', hexc('#8A6C4A'))


def build():
    body, trim, metal, dark = K.paint('gun_bottle', 5), K.brass(), K.steel(), K.dark()
    ob = []
    # bare pewter frame, wider than the slide so a rim of it shows all round
    frame = [(-0.066, -0.039), (0.138, -0.039), (0.158, -0.046), (0.158, 0.046), (0.138, 0.039), (-0.066, 0.039),
             (-0.078, 0.026), (-0.078, -0.026)]
    ob.append(K.plate(frame, 0.012, 0.040, metal, 0.006))
    # the slide: one square block in Bottle, chipped to steel
    slide = [(-0.074, -0.034), (0.130, -0.034), (0.148, -0.040), (0.148, 0.040), (0.130, 0.034), (-0.074, 0.034)]
    ob.append(K.plate(slide, 0.036, 0.076, body, 0.007))
    ob.append(model.box((0.050, 0.070, 0.012), body, at=(-0.046, 0, 0.074), bevel=0.005))        # raised rear shoulder
    # cross grooves where the hand pulls it back
    ob += [model.box((0.006, 0.072, 0.005), dark, at=(-0.068 + i * 0.0105, 0, 0.0745), bevel=0.0012) for i in range(5)]
    # ejection port on the right, with brass showing in it
    ob.append(model.box((0.058, 0.010, 0.026), dark, at=(0.040, -0.0335, 0.044), bevel=0.003))
    ob.append(model.box((0.050, 0.004, 0.010), trim, at=(0.042, -0.0365, 0.0475), bevel=0.0015))
    # a round window through the top of the slide: the chamber, seen from above
    ob.append(model.lathe([(0, 0), (0.0145, 0), (0.0145, 0.003), (0.0115, 0.0042), (0, 0.0042)], trim, at=(0.034, 0.0, 0.0758), segments=28))
    ob.append(model.cylinder(0.0098, 0.0044, dark, at=(0.034, 0, 0.0765), bevel=0.0008, segments=24))
    # brass collar and short barrel at the muzzle
    ob.append(model.cylinder(0.019, 0.032, trim, at=(0.138, 0, 0.056), rot=(0, 90, 0), bevel=0.003))
    ob.append(model.cylinder(0.0085, 0.030, dark, at=(0.158, 0, 0.056), rot=(0, 90, 0), bevel=0.002, segments=24))
    ob.append(model.box((0.012, 0.012, 0.014), trim, at=(0.132, 0, 0.076), bevel=0.0025))     # foresight
    # brass cocking ring on a post, standing off the back
    ob.append(model.cylinder(0.0075, 0.030, trim, at=(-0.074, 0, 0.044), bevel=0.002, segments=18))
    ob.append(K.ring(-0.102, 0, 0.028, 0.027, 0.062, 0.011, 0.012, trim))
    # hammer spur of the frame, tucked behind the ring
    ob.append(model.box((0.016, 0.022, 0.016), metal, at=(-0.076, 0, 0.040), bevel=0.004))
    ob += K.rivets([(0.10, s * 0.0265) for s in (1, -1)] + [(-0.04, s * 0.0265) for s in (1, -1)], 0.0765, trim, 0.0058)
    # cork grip with a ring for the lanyard, and a trigger ring of bent rod
    ob.append(K.grip(K.timber('gun_cork', 'z', 4), x=0.0, lean=16, long=0.128))
    ob.append(model.box((0.046, 0.060, 0.014), metal, at=(-0.034, 0, -0.080), rot=(0, 16, 0), bevel=0.005))
    a = np.linspace(0, 2 * math.pi, 28)
    ob.append(model.tube([(0.058 + 0.033 * math.cos(t), 0, -0.010 + 0.033 * math.sin(t)) for t in a[:-1]] + [(0.058 + 0.033, 0, -0.010)], 0.0052, trim, sides=8, per=0))
    ob.append(model.tube([(0.052, 0, 0.012), (0.056, 0, -0.008), (0.046, 0, -0.022)], 0.0048, dark, sides=8, per=4))
    return ob


def mag():
    """Stick magazine of folded steel with a brass foot. Lying flat: it stands in the grip."""
    path = np.array([[0, 0, 0], [0, 0.07, 0], [0, 0.13, 0]])
    ob = [K.swept(path, 0.031, 0.024, K.steel(6))]
    ob.append(K.swept(np.array([[0, 0.03, 0], [0, 0.054, 0]]), 0.0335, 0.0265, K.steel(2)))
    ob.append(K.swept(np.array([[0, 0.126, 0], [0, 0.140, 0]]), 0.040, 0.030, K.brass()))
    return ob


if __name__ == '__main__':
    K.main('w_p9', build, dict(muzzle=(0.175, 0), eject=(0.042, -0.040)), cells=(2, 1), mag=mag,
           mag_at=(-0.030, 0, 0.028), mag_rot=(-90, 16, 0), tilt=62)
