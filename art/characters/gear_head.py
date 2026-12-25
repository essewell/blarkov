"""Helmets: combat helmet and heavy helmet. The ballistic cap is in gear_starter.py. Head space: the origin is the middle of
the head, +x is the way he looks. From above the combat helmet is an oval pot with a lashed cover, the heavy helmet is
bigger all round, with a brow plate, a neck guard and a fin along the crown.

    bash tools/heavy.sh blender bash art/blender.sh art/characters/gear_head.py [h_combat] [h_heavy] [sprite] [icon]
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import figure as F  # noqa: E402
import gear as G  # noqa: E402
import gear_kit as K  # noqa: E402
from lib import mats, model  # noqa: E402


def crown(rings):
    """Height of a dome's top over (x, y), from its own rings."""
    q = np.array([[*r, 0.0][:6] for r in rings], float)
    z, back, front, half = q[:, 0], q[:, 1], q[:, 2], q[:, 3]

    def at(x, y):
        k = np.interp(x, front[::-1], z[::-1]) if x >= 0 else np.interp(-x, back[::-1], z[::-1])
        j = np.interp(abs(y), half[::-1], z[::-1])
        return float(min(k, j) if abs(x) > 1e-6 or abs(y) > 1e-6 else z[-1])
    return at


def over(rings, a, b, out, steps=11):
    """A path over the dome from a to b (x, y) pairs, lying on its surface and pushed out."""
    top = crown(rings)
    return [(x, y, top(x, y) + out) for x, y in zip(np.linspace(a[0], b[0], steps), np.linspace(a[1], b[1], steps))]


def h_combat():
    """Combat helmet: an olive painted pot with a bolted comb, side rails, a short peak and a neck lip, ear straps and a
    goggle band. Rag strips tied over it break the outline from above."""
    paint = mats.painted_steel(color='helm_paint', wear=0.8, grime=0.35, rust=0.15, fade=0.3, seed=5, edge=0.006)
    steel = mats.gunmetal(color='pewter', wear=0.7, grime=0.35, seed=4, edge=0.005)
    web, brass, hide = mats.webbing(color='strap_dark', wear=0.3), mats.brass(edge=0.004), mats.leather(wear=0.3)
    rags = [mats.canvas(color=c, wear=0.5, grime=0.3, seed=11 + i) for i, c in enumerate(('sedge', 'sedge_dry', 'webbing'))]
    dome = [(-0.045, 0.150, 0.142, 0.132, 2.4), (-0.02, 0.152, 0.145, 0.134, 2.4), (0.03, 0.148, 0.14, 0.132, 2.4), (0.08, 0.130, 0.122, 0.118, 2.5),
            (0.12, 0.098, 0.092, 0.088, 2.4), (0.145, 0.052, 0.05, 0.05, 2.2), (0.158, 0.014, 0.014, 0.014, 2)]
    top = crown(dome)
    ob = [F.cloth(F.shell(dome, paint, 56), 0.003, 3, False), F.loop(0.153, 0.137, -0.045, (0.014, 0.007), paint, 10)]
    comb = [(x, 0.0, top(x, 0) + 0.002) for x in np.linspace(-0.15, 0.15, 15)]
    ob.append(model.loft(comb, [(0.015, 0.012)] * 15, paint, sides=8))                                                       # comb
    for x in (-0.09, -0.03, 0.03, 0.09):
        ob.append(model.cylinder(0.011, 0.007, brass, at=(x, 0, top(x, 0) + 0.0135), bevel=0.003, segments=12))
    for s in (1, -1):
        ob.append(model.box((0.13, 0.022, 0.034), steel, at=(0.0, s * 0.136, -0.012), bevel=0.007))                      # side rail
        ob.append(model.tube(over(dome, (0.0, s * 0.02), (0.0, s * 0.13), 0.006, 9), 0.0055, web, sides=6, per=3))       # strap over the crown
        ob.append(model.tube([(0.0, s * 0.14, -0.04), (0.02, s * 0.152, -0.1), (0.06, s * 0.13, -0.15), (0.09, s * 0.1, -0.16)], 0.008, hide, sides=6, per=4))   # ear strap
    ob.append(model.box((0.065, 0.2, 0.014), paint, at=(0.1, 0, 0.012), rot=(0, 8, 0), bevel=0.005))                     # peak
    ob.append(model.box((0.05, 0.17, 0.012), paint, at=(-0.145, 0, -0.04), rot=(0, -10, 0), bevel=0.005))               # neck lip
    ob.append(F.strap(dome, [(0.06, p) for p in np.linspace(0, 360, 41)], 0.026, web, 0.004, 0.005, 2))                  # goggle band
    ob.append(model.box((0.03, 0.036, 0.012), brass, at=tuple(F.on_ring(dome, 0.06, 28, 0.008)), rot=(0, 0, 28), bevel=0.003))
    for k, (x, y, a, ln) in enumerate(((0.075, 0.07, 30, 0.095), (-0.07, -0.05, -20, 0.11), (-0.02, 0.1, 80, 0.09), (0.035, -0.09, -70, 0.1), (-0.12, 0.05, 140, 0.085),
                                       (0.1, -0.03, 8, 0.07), (-0.05, 0.0, 95, 0.075))):                                    # rag strips
        ob.append(model.box((ln, 0.024, 0.004), rags[k % 3], at=(x, y, top(x, y) + 0.012), rot=(0, 7, a), bevel=0.001))
    return ob


def h_heavy():
    """Heavy helmet: deep riveted pot, brow plate with an eye slit, a fin along the crown, cheek plates and a neck guard of
    lames. Bigger than the head needs: from above it is the widest thing on a person's shoulders."""
    paint = mats.painted_steel(color='helm_heavy', wear=0.9, grime=0.45, rust=0.3, fade=0.35, seed=6, edge=0.008)
    paint2 = mats.painted_steel(color='helm_heavy', wear=0.95, grime=0.5, rust=0.4, fade=0.4, seed=13, edge=0.008)
    steel = mats.gunmetal(color='pewter', wear=0.7, grime=0.4, seed=7, edge=0.006)
    hide, brass = mats.leather(color='heavy_trim', wear=0.4), mats.brass(edge=0.004)
    dark = mats.wool(color='runner_mask', rib=0, grime=0)
    dome = [(-0.06, 0.158, 0.148, 0.145, 2.5), (-0.03, 0.162, 0.150, 0.147, 2.5), (0.03, 0.156, 0.146, 0.144, 2.5), (0.09, 0.134, 0.125, 0.122, 2.6),
            (0.14, 0.092, 0.085, 0.083, 2.5), (0.17, 0.048, 0.046, 0.046, 2.3), (0.183, 0.015, 0.015, 0.015, 2)]
    ob = [F.cloth(F.shell(dome, paint, 60), 0.004, 3, False), F.loop(0.158, 0.147, -0.06, (0.016, 0.009), steel, 10)]
    rv = []
    top = crown(dome)
    fin = [(x, 0.0, top(x, 0) + 0.003) for x in np.linspace(-0.15, 0.16, 13)]
    ob.append(model.loft(fin, [(0.026, 0.008)] * 13, steel, sides=8))                                                       # fin
    rv += [(np.array([x, 0, top(x, 0) + 0.03]), np.array([0, 0, 1.0])) for x in (-0.1, -0.03, 0.04, 0.11)]
    brow = model.box((0.07, 0.23, 0.05), paint2, at=(0.105, 0, -0.04), rot=(0, 10, 0), bevel=0.012, segments=3)
    ob += [brow, model.box((0.012, 0.15, 0.016), dark, at=(0.174, 0, -0.02), rot=(0, 10, 0), bevel=0.002)]                  # slit is dark, in the face of the brow
    for s in (1, -1):
        ob.append(model.box((0.14, 0.016, 0.1), paint2, at=(0.01, s * 0.143, -0.14), rot=(s * -10, 0, 0), bevel=0.01, segments=3))   # cheek plate
        ob.append(model.cylinder(0.013, 0.01, brass, at=(0.05, s * 0.154, -0.065), rot=(s * -90, 0, 0), bevel=0.004, segments=12))
        for z, k in ((-0.04, 0), (0.0, 1)):
            rv += [(F.on_ring(dome, z, p, 0.006), F.unit(F.on_ring(dome, z, p, 1) - F.on_ring(dome, z, p, 0))) for p in (s * 22, s * 48, s * 72, s * 98, s * 124, s * 150)]
    for k, z in enumerate((-0.07, -0.11)):                                                                                   # neck guard: lames, each lower and further back
        ob.append(F.strap(dome, [(z, p) for p in np.linspace(118, 242, 17)], 0.05, paint2 if k else paint, 0.012 + 0.022 * k, 0.014, 2))
    ob.append(F.strap(dome, [(-0.015, p) for p in np.linspace(0, 360, 49)], 0.03, hide, 0.0, 0.01, 2))
    ob.append(F.strap(dome, [(0.075, p) for p in np.linspace(0, 360, 49)], 0.032, paint2, 0.006, 0.012, 2))             # riveted hoop between the two halves
    rv += [(F.on_ring(dome, 0.075, p, 0.018), F.unit(F.on_ring(dome, 0.075, p, 1) - F.on_ring(dome, 0.075, p, 0))) for p in range(10, 360, 20)]
    ob.append(model.box((0.036, 0.05, 0.012), brass, at=tuple(F.on_ring(dome, 0.12, 0, 0.0)), rot=(0, 55, 0), bevel=0.003))
    ob.append(K.rivets(rv, brass, 0.0075, 0.007))
    return ob


PIECES = {'h_combat': h_combat, 'h_heavy': h_heavy}
CELLS = {'h_combat': (2, 2), 'h_heavy': (2, 2)}

if __name__ == '__main__':
    K.main(PIECES, CELLS)
