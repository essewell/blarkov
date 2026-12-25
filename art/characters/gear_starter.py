"""Starter gear: soft vest, cap, chest rig and sling bag.

    bash tools/heavy.sh blender bash art/blender.sh art/characters/gear_starter.py [ar_soft] [h_cap] [rig_chest] [bag_sling] [sprite] [icon]
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import gear as G  # noqa: E402
import figure as F  # noqa: E402
from lib import mats, model  # noqa: E402
from lib.nodes import hexc  # noqa: E402

# The cap is much lighter than the vest: a head has to stand clear of the shoulders whatever is worn together.
mats.PAL.update(cap_felt=hexc('#8E8C80'), vest_wool=hexc('#4F5350'))


def ar_soft():
    """Quilted wool vest: padded channels, buttoned down the front, bound at the armholes, buckled at the sides."""
    wool, web, bind = mats.wool(color='vest_wool', rib=0, grime=0.2), mats.webbing(color='webbing', wear=0.4), mats.webbing(color='strap_dark', wear=0.3)
    step = 0.053
    puff = lambda z: 0.010 + 0.013 * abs(math.sin(math.pi * (z + 0.30) / step)) ** 0.6
    rings = [(z, *(float(np.interp(z, [q[0] for q in G.BODY], [q[k] for q in G.BODY])) + puff(z) * (k < 4) for k in (1, 2, 3, 4))) for z in np.linspace(-0.30, 0.165, 62)]
    flat = F.grown(G.BODY, 0.024)
    ob = [F.cloth(F.shell(rings, wool, 72), 0.004, 4, False), F.strap(flat, [(-0.298, p) for p in np.linspace(0, 360, 41)], 0.03, bind, 0.0, 0.006, 2)]
    ob.append(F.strap(flat, [(z, 10) for z in (-0.29, -0.15, 0.0, 0.08, 0.12)], 0.036, wool, 0.004, 0.012))
    ob += [model.cylinder(0.011, 0.007, mats.brass(edge=0.004), at=tuple(F.on_ring(flat, z, 10, 0.014)), rot=(0, 80, 10), bevel=0.002, segments=18) for z in (-0.24, -0.15, -0.06, 0.03)]
    for s in (1, -1):
        hole = [F.on_ring(flat, 0.035 + 0.088 * math.cos(t), s * 90 + 34 * math.sin(t), 0.004) for t in np.linspace(0, 2 * math.pi, 33)[:-1]]
        ob.append(model.mesh([np.mean(hole, 0), *hole], [[0, i + 1, (i + 1) % 32 + 1][::s] for i in range(32)], mats.wool(color='runner_mask', rib=0, grime=0)))
        ob.append(model.loft([*hole, hole[0]], 0.009, bind, sides=8))
        ob.append(F.strap(flat, [(0.05, s * 50), (0.125, s * 66), (0.15, s * 90), (0.125, s * 114), (0.05, s * 130)], 0.058, wool, 0.008, 0.012))
        ob.append(model.box((0.03, 0.05, 0.012), mats.brass(edge=0.006), at=tuple(F.on_ring(flat, 0.10, s * 56, 0.016)), rot=(0, 30, s * 24), bevel=0.003))
        for z in (-0.13, -0.22):
            ob.append(F.strap(flat, [(z, s * p) for p in (50, 70, 90, 110, 130)], 0.03, web, 0.003, 0.007))
            ob.append(model.box((0.034, 0.012, 0.034), mats.brass(edge=0.005), at=tuple(F.on_ring(flat, z - 0.017, s * 58, 0.006)), rot=(0, 0, s * -28), bevel=0.003))
    ob.append(F.strap(flat, [(-0.02, 28), (-0.02, 40), (-0.02, 50)], 0.034, mats.canvas(color='chalk', wear=0.4, grime=0.4), 0.004, 0.005))
    return ob + G.neck(wool, 0.022)


def h_cap():
    """Padded grey cap: eight stitched panels, a button, a short stiff peak and ear flaps tied up over the top."""
    felt, seam = mats.wool(color='cap_felt', rib=0, grime=0.15), mats.webbing(color='strap_dark', wear=0.2)
    dome = [(0.015, 0.128, 0.122, 0.120, 2.1), (0.06, 0.130, 0.122, 0.121, 2.1), (0.10, 0.108, 0.10, 0.102, 2.1), (0.128, 0.07, 0.064, 0.066, 2), (0.14, 0.02, 0.02, 0.02, 2)]
    ob = [F.cloth(F.shell(dome, felt), 0.008, 3, False), F.loop(0.127, 0.121, 0.022, (0.016, 0.008), mats.leather(wear=0.2), 10)]
    for p in range(0, 360, 45):
        ob.append(model.tube([*(F.on_ring(dome, z, p, 0.001) for z in (0.03, 0.065, 0.10, 0.125)), (0, 0, 0.142)], 0.0045, seam, sides=6, per=4))
    ob.append(model.lathe([(0, 0), (0.014, 0), (0.011, 0.009), (0, 0.012)], mats.brass(), at=(0, 0, 0.14), segments=16))
    ob.append(F.shell([(0.004, 0.0, 0.082, 0.098, 2.3, 0.094), (0.018, 0.0, 0.076, 0.092, 2.3, 0.09)], mats.leather(color='leather', wear=0.2), 44))
    for s in (1, -1):
        flap = [F.on_ring(dome, z, s * 90, 0.010) for z in (0.02, 0.06, 0.10)]
        ob.append(F.cloth(F.ribbon(flap, 0.085, felt, 0.012), 0.004, 8 + s, False))
    return ob


def rig_chest():
    """Canvas apron with three magazine pouches, on braces crossed at the back."""
    canvas, web = mats.canvas(color='canvas', wear=0.5, grime=0.3, seed=6), mats.webbing(color='webbing', wear=0.4)
    rings = F.grown(G.BODY, 0.03)
    ob = [F.strap(rings, [(-0.08, p) for p in np.linspace(-72, 72, 15)], 0.19, canvas, 0.0, 0.012, 2)]
    for i, p in enumerate((-37, 0, 37)):
        x, y, _ = F.on_ring(rings, -0.08, p, 0.034)
        ob.append(G.pouch((x, y, -0.15), (0.066, 0.098, 0.15), canvas, turn=math.degrees(math.atan2(y, x)) * 0.8))
    for s in (1, -1):
        ob.append(F.strap(rings, [(0.0, s * 34), (0.10, s * 52), (0.155, s * 90), (0.10, s * 128), (-0.02, s * 172), (-0.1, s * 196)], 0.040, web, 0.006, 0.008))
        ob.append(model.box((0.03, 0.048, 0.012), mats.brass(edge=0.006), at=tuple(F.on_ring(rings, 0.10, s * 52, 0.014)), rot=(0, 30, s * 24), bevel=0.003))
        ob.append(F.strap(rings, [(-0.08, s * p) for p in (70, 100, 130, 160, 182)], 0.036, web, 0.0, 0.006))
    return ob


def bag_sling():
    """Canvas satchel worn high on the back, two leather straps over the flap."""
    canvas, hide = mats.canvas(color='rope_tan', wear=0.5, grime=0.3, seed=12), mats.leather(wear=0.25)
    bag = F.shell([(-0.30, 0.085, 0.06, 0.15, 3.0), (-0.27, 0.10, 0.07, 0.17, 3.2), (-0.05, 0.105, 0.07, 0.172, 3.2), (0.05, 0.09, 0.07, 0.165, 3.0), (0.085, 0.05, 0.05, 0.14, 2.6)], canvas, 48)
    flap = F.shell([(0.0, 0.118, 0.07, 0.180, 3.2), (0.055, 0.105, 0.072, 0.175, 3.0), (0.092, 0.062, 0.056, 0.15, 2.6)], canvas, 48)
    ob = [F.cloth(bag, 0.014, 5), F.cloth(flap, 0.010, 9)]
    for y in (0.075, -0.075):
        ob.append(F.ribbon(model.smooth_path([(0.05, y, 0.092), (-0.03, y, 0.102), (-0.10, y, 0.072), (-0.128, y, 0.0), (-0.125, y, -0.12)], 6), 0.028, hide, 0.007, up=(-0.4, 0, 1)))
        ob.append(model.box((0.014, 0.04, 0.034), mats.brass(edge=0.005), at=(-0.128, y, -0.05), bevel=0.003))
    ob = [model.group(ob, at=(-0.245, 0, -0.02))]
    rings = F.grown(G.BODY, 0.034)
    route = [(0.02, 160), (0.12, 118), (0.158, 88), (0.11, 52), (-0.02, 20), (-0.15, -12), (-0.22, -60), (-0.2, -120), (-0.12, -165)]
    ob.append(F.strap(rings, route, 0.044, mats.webbing(color='webbing', wear=0.45), 0.006, 0.009))
    return ob


if __name__ == '__main__':
    G.main({'ar_soft': ar_soft, 'h_cap': h_cap, 'rig_chest': rig_chest, 'bag_sling': bag_sling},
           {'ar_soft': (3, 3), 'h_cap': (2, 2), 'rig_chest': (2, 2), 'bag_sling': (2, 2)})
