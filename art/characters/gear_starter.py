"""Starter gear: soft vest, cap, chest rig and sling bag.

    bash tools/heavy.sh blender bash art/blender.sh art/characters/gear_starter.py [ar_soft] [h_cap] [rig_chest] [bag_sling]
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import gear as G  # noqa: E402
import figure as F  # noqa: E402
from lib import mats, model  # noqa: E402


def ar_soft():
    """Quilted wool vest, buckled at the sides, with the owner's name tape on the breast."""
    wool, web = mats.wool(color='wool', rib=0.03, grime=0.2), mats.webbing(color='webbing', wear=0.4)
    vest, rings = G.garment(0.016, -0.33, 0.165, wool, 4, 0.014)
    ob = [vest]
    for z in (-0.24, -0.15, -0.06, 0.03, 0.10, 0.145):                       # stitched channels of the quilting
        ob.append(model.loft([F.on_ring(rings, z, p, 0.002) for p in np.linspace(0, 360, 61)], 0.0045, mats.webbing(color='pewter'), sides=6))
    for s in (1, -1):
        ob.append(F.strap(rings, [(0.05, s * 50), (0.125, s * 66), (0.15, s * 90), (0.125, s * 114), (0.05, s * 130)], 0.058, wool, 0.012, 0.012))
        ob.append(model.box((0.03, 0.05, 0.012), mats.brass(edge=0.006), at=tuple(F.on_ring(rings, 0.10, s * 56, 0.022)), rot=(0, 30, s * 24), bevel=0.003))
        ob.append(F.strap(rings, [(-0.2, s * p) for p in (62, 90, 118)], 0.04, web, 0.012, 0.008))
    ob.append(F.strap(rings, [(0.0, -48), (0.0, -24)], 0.036, mats.canvas(color='chalk', wear=0.5), 0.012, 0.005))
    return ob + G.neck(wool, 0.022)


def h_cap():
    """Padded grey cap: eight stitched panels, a button, a short stiff peak and ear flaps tied up over the top."""
    felt, seam = mats.wool(color='wool', rib=0, grime=0.15), mats.webbing(color='pewter', wear=0.2)
    dome = [(0.015, 0.128, 0.122, 0.120, 2.1), (0.06, 0.130, 0.122, 0.121, 2.1), (0.10, 0.108, 0.10, 0.102, 2.1), (0.128, 0.07, 0.064, 0.066, 2), (0.14, 0.02, 0.02, 0.02, 2)]
    ob = [F.cloth(F.shell(dome, felt), 0.008, 3, False), F.loop(0.127, 0.121, 0.022, (0.016, 0.008), mats.leather(wear=0.5), 10)]
    for p in range(0, 360, 45):
        ob.append(model.tube([*(F.on_ring(dome, z, p, 0.001) for z in (0.03, 0.065, 0.10, 0.125)), (0, 0, 0.142)], 0.0045, seam, sides=6, per=4))
    ob.append(model.lathe([(0, 0), (0.014, 0), (0.011, 0.009), (0, 0.012)], mats.brass(), at=(0, 0, 0.14), segments=16))
    ob.append(F.shell([(0.004, 0.0, 0.082, 0.098, 2.3, 0.094), (0.018, 0.0, 0.076, 0.092, 2.3, 0.09)], mats.leather(color='leather', wear=0.5), 44))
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
    canvas, hide = mats.canvas(color='rope_tan', wear=0.5, grime=0.3, seed=12), mats.leather(wear=0.55)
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
    G.main({'ar_soft': ar_soft, 'h_cap': h_cap, 'rig_chest': rig_chest, 'bag_sling': bag_sling})
