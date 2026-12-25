"""Body armor from light to heavy: police vest, plate carrier, assault plates. Each one adds visible bulk from above:
the vest hugs the body, the carrier stands 5 cm off the chest and back on stiff pockets, the assault plates stack steel
over the shoulders, belly and sides. The soft vest is in gear_starter.py.

    bash tools/heavy.sh blender bash art/blender.sh art/characters/gear_armor.py [ar_police] [ar_carrier] [ar_heavy] [sprite] [icon]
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


def pull(at, mat, long=0.03):
    """A zip or buckle pull: ring and tab, lying flat."""
    return [model.box((long, 0.012, 0.006), mat, at=at, bevel=0.002), model.cylinder(0.008, 0.005, mat, at=(at[0] + long * 0.5, at[1], at[2]), bevel=0.002, segments=14)]


def ar_police():
    """River Authority harbour police vest: smooth dark cloth over stiff front and back panels, a signal band round the
    waist, a brass badge on the left, zip front, high collar, buckled side straps."""
    cloth = mats.canvas(color='police_cloth', wear=0.2, grime=0.2, seed=4)
    panel = mats.canvas(color='police_cloth', wear=0.35, grime=0.3, seed=9)
    band, web, bind = mats.webbing(color='police_band', wear=0.45, grime=0.4), mats.webbing(color='webbing', wear=0.4), mats.webbing(color='strap_dark', wear=0.3)
    brass = mats.brass(edge=0.004)
    zs = [q[0] for q in G.BODY]
    swell = lambda z: 0.030 + 0.006 * math.sin(math.pi * np.clip((z + 0.3) / 0.46, 0, 1))
    rings = [(z, *(float(np.interp(z, zs, [q[k] for q in G.BODY])) + swell(z) for k in (1, 2, 3)), float(np.interp(z, zs, [q[4] for q in G.BODY])))
             for z in np.linspace(-0.31, 0.165, 40)]
    flat = rings
    ob = [F.cloth(F.shell(rings, cloth, 72), 0.005, 8, False), F.strap(flat, [(-0.305, p) for p in np.linspace(0, 360, 41)], 0.03, bind, 0.0, 0.006, 2)]
    for phi0 in (0, 180):                                                                  # stiff panels under the cloth
        p, _ = K.plate(flat, -0.2, 0.10, lambda t: 38 - 8 * max(0, t - 0.75) / 0.25 * 1.2, 0.0, 0.016, panel, phi0=phi0)
        ob.append(p)
    ob.append(F.strap(flat, [(-0.215, p) for p in np.linspace(0, 360, 41)], 0.034, band, 0.004, 0.005, 2))
    ob.append(F.strap(flat, [(-0.215 + 0.019, p) for p in np.linspace(0, 360, 41)], 0.004, bind, 0.007, 0.003, 2))
    ob.append(F.strap(flat, [(-0.215 - 0.019, p) for p in np.linspace(0, 360, 41)], 0.004, bind, 0.007, 0.003, 2))
    ob.append(F.strap(flat, [(z, 6) for z in (-0.28, -0.1, 0.06, 0.12)], 0.016, bind, 0.004, 0.006, 3))                 # zip tape
    ob.append(model.box((0.014, 0.01, 0.006), brass, at=tuple(F.on_ring(flat, 0.115, 6, 0.01)), rot=(0, 78, 6), bevel=0.002))
    for s in (1, -1):
        for z in (-0.12, -0.255):
            ob.append(F.strap(flat, [(z, s * p) for p in (52, 72, 92, 112, 130)], 0.03, web, 0.004, 0.007))
            ob.append(model.box((0.034, 0.012, 0.034), brass, at=tuple(F.on_ring(flat, z - 0.017, s * 58, 0.008)), rot=(0, 0, s * -28), bevel=0.003))
    ob += K.armholes(flat, bind, G.O.hole_mat())
    ob.append(F.strap(flat, [(0.095, p) for p in np.linspace(138, 222, 11)], 0.034, band, 0.006, 0.005, 4))              # chalk band over the back yoke: seen from above it says police
    x, y, z = F.on_ring(flat, 0.045, 30, 0.012)                                          # badge: brass ring, bottle enamel, brass pin
    n = (math.cos(math.radians(30)), math.sin(math.radians(30)), 0.2)
    ob.append(model.group([model.cylinder(0.026, 0.006, brass, bevel=0.002, segments=20), model.cylinder(0.017, 0.009, mats.enamel(color='bottle', wear=0.2, edge=0.003), bevel=0.001, segments=20),
                           model.cylinder(0.006, 0.012, brass, bevel=0.002, segments=10)], at=(x, y, z), rot=K.tilt(n)))
    ob.append(F.strap(flat, [(0.07, -30), (0.07, -22), (0.07, -14)], 0.012, bind, 0.012, 0.004, 3))                    # name tape, just a dark bar
    ob.append(model.cylinder(0.02, 0.014, bind, at=tuple(F.on_ring(flat, 0.085, 180, 0.004)), rot=(0, 0, 0), bevel=0.004))   # back handle seat
    ob.append(model.tube([F.on_ring(flat, 0.115, p, 0.012 + 0.025 * math.sin(math.radians(p - 160) * 4.5)) for p in np.linspace(160, 200, 7)], 0.006, web, sides=6, per=4))
    return ob + G.neck(cloth, 0.03)


def ar_carrier():
    """Plate carrier: stiff canvas pockets for plates front and back, standing off the body, a cummerbund, padded yokes,
    cord ladders for pouches, three magazine pouches."""
    canvas = mats.canvas(color='carrier_canvas', wear=0.4, grime=0.1, seed=5)
    pocket = mats.canvas(color='carrier_plate', wear=0.45, grime=0.1, seed=15)
    web, dark = mats.webbing(color='webbing', wear=0.5), mats.webbing(color='strap_dark', wear=0.4)
    cord = mats.rope(color='sedge_dry', wear=0.3)
    brass = mats.brass(edge=0.004)
    body, flat = F.grown(G.BODY, 0.024), F.grown(G.BODY, 0.03)
    wrap = lambda z: [(z, p) for p in np.linspace(0, 360, 49)]
    ob = [F.strap(body, wrap(-0.225), 0.17, canvas, 0.0, 0.016, 2)]                                           # cummerbund
    for z in (-0.275, -0.17):
        ob.append(F.strap(body, wrap(z), 0.018, dark, 0.014, 0.004, 2))
    shield = lambda t: 50 - 14 * max(0.0, (t - 0.72) / 0.28) ** 1.5
    for phi0 in (0, 180):
        p, grid = K.plate(body, -0.19, 0.125, shield, 0.012, 0.046, pocket, phi0=phi0)
        ob.append(p)
        for u in (0.06, 0.94):                                                                                  # sewn edge
            ob.append(model.tube([grid(t, u)[0] for t in np.linspace(0.08, 0.76, 8)], 0.004, dark, sides=6, per=3))
        ob.append(model.tube([grid(0.985, u)[0] for u in np.linspace(0.1, 0.9, 8)], 0.0045, dark, sides=6, per=3))
        if phi0 == 0:
            for r, t in enumerate((0.9, 0.76, 0.62)):                                                          # cord ladder: loops of cord with a gap behind
                for c in range(7):
                    u = 0.2 + c * 0.1
                    a, n = grid(t, u)
                    b, _ = grid(t, u + 0.055)
                    ob.append(model.tube([a + n * 0.002, (a + b) / 2 + n * 0.007, b + n * 0.002], 0.0045, cord if r % 2 else web, sides=6, per=2))
        else:
            ob.append(model.tube([F.on_ring(body, 0.14, p, 0.02 + 0.026 * math.sin(math.radians(p - 160) * 4.5)) for p in np.linspace(160, 200, 7)], 0.007, web, sides=6, per=4))
    for p in (-34, 0, 34):                                                                                      # magazine pouches over the lower front
        x, y, _ = F.on_ring(body, -0.12, p, 0.058)
        ob.append(G.pouch((x, y, -0.185), (0.056, 0.078, 0.115), canvas, flap=pocket, turn=math.degrees(math.atan2(y, x)) * 0.8))
    for s in (1, -1):
        ob.append(F.strap(body, [(0.0, s * 22), (0.10, s * 30), (0.163, s * 62), (0.178, s * 90), (0.163, s * 118), (0.10, s * 150), (0.0, s * 158)], 0.066, canvas, 0.02, 0.026, 6))
        ob.append(F.strap(body, [(0.0, s * 22), (0.10, s * 30), (0.163, s * 62), (0.178, s * 90), (0.163, s * 118), (0.10, s * 150), (0.0, s * 158)], 0.028, web, 0.043, 0.006, 6))
        ob.append(model.box((0.03, 0.036, 0.012), brass, at=tuple(F.on_ring(body, 0.06, s * 30, 0.042)), rot=(0, 34, s * 8), bevel=0.003))
        for z in (-0.19, -0.26):                                                                               # side release buckles of the cummerbund
            ob.append(model.box((0.036, 0.014, 0.034), brass, at=tuple(F.on_ring(body, z, s * 78, 0.014)), rot=(0, 0, s * -12), bevel=0.003))
        ob.append(F.strap(body, [(-0.225, s * p) for p in (60, 80, 100)], 0.02, web, 0.018, 0.005, 3))
    return ob + G.neck(canvas, 0.024)


def ar_heavy():
    """Assault plates: steel plates riveted on a canvas coat, from a lock keeper's workshop. Chest plate with a ridge,
    overlapping belly lames, side plates, a stack of shoulder lames, a raised gorget. Everything steel is chipped
    bottle paint with bare edges."""
    paint = mats.painted_steel(color='heavy_paint', wear=0.85, grime=0.4, rust=0.18, fade=0.3, seed=3, edge=0.01)
    paint2 = mats.painted_steel(color='heavy_paint', wear=0.9, grime=0.45, rust=0.28, fade=0.35, seed=8, edge=0.01)
    steel = mats.gunmetal(color='pewter', wear=0.7, grime=0.4, seed=2, edge=0.006)
    under = mats.canvas(color='strap_dark', wear=0.5, grime=0.4, seed=7)
    hide, brass = mats.leather(color='heavy_trim', wear=0.45), mats.brass(edge=0.004)
    coat, body, flat = F.grown(G.BODY, 0.018), F.grown(G.BODY, 0.03), F.grown(G.BODY, 0.04)
    ob = [F.cloth(F.shell([r for r in coat if r[0] > -0.33], under, 72), 0.006, 7, False), F.strap(body, [(-0.33, p) for p in np.linspace(0, 360, 41)], 0.03, hide, 0.0, 0.008, 2)]
    rv = []
    shield = lambda t: 42 - 12 * max(0.0, (t - 0.7) / 0.3) ** 1.4 - 6 * max(0.0, (0.3 - t) / 0.3)
    for phi0 in (0, 180):
        p, grid = K.plate(body, -0.15, 0.128, shield, 0.018, 0.062, paint, phi0=phi0, rows=22, cols=28, bevel=0.1)
        ob.append(p)
        ob.append(model.tube([grid(t, 0.5)[0] + grid(t, 0.5)[1] * 0.004 for t in np.linspace(0.04, 0.96, 12)], 0.008, steel, sides=8, per=3))      # ridge
        for t in (0.1, 0.35, 0.6, 0.85):
            for u in (0.09, 0.91):
                rv.append(grid(t, u))
    for k, z in enumerate((-0.185, -0.235, -0.285)):
        ob.append(F.strap(body, [(z, p) for p in np.linspace(-72, 72, 21)], 0.062, paint2 if k % 2 else paint, 0.02 + 0.003 * k, 0.024, 2))
        ob.append(F.strap(body, [(z, p) for p in np.linspace(108, 252, 21)], 0.062, paint2 if k % 2 else paint, 0.02 + 0.003 * k, 0.024, 2))
        for p in (-60, -30, 30, 60):
            rv.append((F.on_ring(body, z + 0.015, p, 0.046 + 0.003 * k), F.unit(F.on_ring(body, z, p, 1) - F.on_ring(body, z, p, 0))))
    for s in (1, -1):
        p, grid = K.plate(body, -0.19, 0.02, lambda t: 21, 0.018, 0.05, paint2, phi0=s * 90, rows=14, cols=14, bevel=0.14)
        ob.append(p)
        for t, u in ((0.12, 0.2), (0.12, 0.8), (0.88, 0.2), (0.88, 0.8)):
            rv.append(grid(t, u))
        ob.append(F.strap(body, [(-0.305, s * p) for p in (74, 90, 106)], 0.02, hide, 0.018, 0.008, 3))
        for k in range(4):                                                                                      # shoulder lames: inboard to outboard, each lower and further out
            y = 0.085 + 0.052 * k
            zz = float(np.interp(y, [0.085, 0.13, 0.19, 0.228], [0.19, 0.172, 0.142, 0.1]))
            lame = model.group([F.pad(0.095 - 0.004 * k, 0.036, 0.02 + 0.004 * (k == 3), paint2 if k % 2 else paint, 4.6)], at=(0.0, s * y, zz - 0.004), rot=(s * -(8 + 11 * k), 0, 0))
            ob.append(lame)
            rv.append((np.array([0.0, s * y, zz + 0.028 + 0.004 * k]), np.array([0.0, s * 0.3, 1.0])))
        ob.append(F.strap(body, [(0.07, s * 40), (0.15, s * 58), (0.178, s * 90), (0.15, s * 122), (0.07, s * 140)], 0.026, hide, 0.034, 0.012, 6))
    ob.append(K.rivets(rv, brass))
    ob.append(model.lathe([(0.099, 0.168), (0.135, 0.162), (0.168, 0.158), (0.182, 0.166), (0.178, 0.178), (0.15, 0.2), (0.1, 0.205)], paint, segments=48))   # gorget
    ob.append(F.loop(0.15, 0.158, 0.2, 0.008, steel, 10))
    tag = model.box((0.05, 0.018, 0.004), brass, at=tuple(F.on_ring(body, 0.105, -2, 0.071)), rot=(0, 78, 0), bevel=0.001)   # tally plate
    return ob + [tag, G.O.neck_gap(0.19)]


PIECES = {'ar_police': ar_police, 'ar_carrier': ar_carrier, 'ar_heavy': ar_heavy}
CELLS = {'ar_police': (3, 3), 'ar_carrier': (3, 3), 'ar_heavy': (3, 3)}

if __name__ == '__main__':
    K.main(PIECES, CELLS)
