"""The first Tern (w_p9), from before the gun kit. Delete this once art/weapons/w_p9.py exists.

    art/blender.sh art/weapons/guns.py
"""
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lib import mats, model, render  # noqa: E402


def seg(a, b, w, t, mat, bevel=0.004):
    """Slanted box between two (x, z) points in the plane of the gun, w wide (y), t thick."""
    (x0, z0), (x1, z1) = a, b
    ln = math.hypot(x1 - x0, z1 - z0)
    ang = math.degrees(math.atan2(x1 - x0, z1 - z0))        # rotation about y that turns +z towards (x1-x0, z1-z0)
    return model.box((t, w, ln), mat, at=(x0, 0, z0), rot=(0, ang, 0), bevel=bevel)


def tern():
    """Stubby squared-off pistol, 0.18 m. Grip over the origin."""
    steel, poly = mats.gunmetal(color='gunmetal', wear=0.55), mats.polymer(wear=0.5, grime=0.3)
    black = mats.gunmetal(color='soot', wear=0.4)
    ob = [model.box((0.2, 0.046, 0.04), steel, at=(0.04, 0, 0.05), bevel=0.008),                    # slide
          model.box((0.17, 0.042, 0.02), poly, at=(0.03, 0, 0.03), bevel=0.006),                     # frame
          model.box((0.02, 0.05, 0.02), black, at=(-0.045, 0, 0.088), bevel=0.003),                 # rear sight
          model.box((0.012, 0.012, 0.014), black, at=(0.133, 0, 0.088), bevel=0.002),               # front sight
          model.box((0.05, 0.01, 0.022), black, at=(0.04, -0.025, 0.065), bevel=0.003),             # ejection port
          model.box((0.028, 0.052, 0.012), black, at=(0.05, 0, 0.092), bevel=0.003),                # top vent
          seg((-0.02, 0.03), (-0.045, -0.085), 0.046, 0.036, poly, 0.007),                           # grip
          seg((-0.047, -0.088), (-0.06, -0.13), 0.04, 0.034, black, 0.005),                          # magazine base
          model.tube([(0.1, 0, 0.03), (0.096, 0, 0.0), (0.04, 0, 0.0), (0.03, 0, 0.03)], 0.005, poly, sides=8, per=4),
          model.box((0.01, 0.01, 0.03), black, at=(0.03, 0, 0.0), bevel=0.001)]
    for i in range(5):
        ob.append(model.box((0.006, 0.05, 0.034), steel, at=(-0.06 + i * 0.0105, 0, 0.052), bevel=0.001))
    return model.group(ob, name='tern')


TERN_ANCHORS = {'muzzle': (0.145, 0.0), 'eject': (0.03, 0.03), 'mag': (-0.05, 0.0), 'grip': (0.0, 0.0)}


def sprite(name, anchors, height):
    render.sprite(name, ppt=128, height=height, anchors=anchors, contact=0.0, edge=0.3)


if __name__ == '__main__':
    render.reset()
    tern()
    sprite('wpn/w_p9', TERN_ANCHORS, 1.2)
