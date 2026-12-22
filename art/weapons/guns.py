"""Original gun models: the Harrier (w_vk74) and the Tern (w_p9).

    art/blender.sh art/weapons/guns.py [harrier] [tern] [icons]

Both are built facing east with the pistol grip over the origin, so the sprite pivot is where the rear hand goes.
Sprite sources go to art/sprites/wpn, icons to art/icons. Anchors use the game's axes (+y down), in tiles.
"""
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lib import mats, model, render  # noqa: E402
from lib.mats import PAL  # noqa: E402
from lib.nodes import hexc  # noqa: E402

PAL.setdefault('wood_dark', hexc('#4B3A2E'))
PAL.setdefault('olive_poly', hexc('#464A3E'))
PAL.setdefault('red_poly', hexc('#7B4A39'))


def seg(a, b, w, t, mat, bevel=0.004):
    """Slanted box between two (x, z) points in the plane of the gun, w wide (y), t thick."""
    (x0, z0), (x1, z1) = a, b
    ln = math.hypot(x1 - x0, z1 - z0)
    ang = math.degrees(math.atan2(x1 - x0, z1 - z0))        # rotation about y that turns +z towards (x1-x0, z1-z0)
    return model.box((t, w, ln), mat, at=(x0, 0, z0), rot=(0, ang, 0), bevel=bevel)


def harrier(with_mag=True):
    """Curved-magazine carbine, 0.81 m. Pistol grip at the origin, receiver axis at z = 0.06."""
    steel, poly = mats.gunmetal(wear=0.5), mats.polymer(color='red_poly', wear=0.45, grime=0.35)
    black, rub = mats.gunmetal(color='soot', wear=0.35), mats.rubber(wear=0.4)
    ob = []
    # receiver: a slab-sided box with a rail on top and the ejection port cut on the right
    ob.append(model.box((0.25, 0.08, 0.075), steel, at=(0.0, 0, 0.02), bevel=0.01))
    ob.append(model.box((0.10, 0.07, 0.05), poly, at=(-0.20, 0, 0.026), bevel=0.012))               # stock wrist
    ob.append(model.box((0.46, 0.028, 0.012), black, at=(0.07, 0, 0.095), bevel=0.003))             # top rail
    for i in range(14):                                                                              # rail slots
        ob.append(model.box((0.008, 0.032, 0.008), steel, at=(-0.13 + i * 0.027, 0, 0.102), bevel=0.002))
    ob.append(model.box((0.07, 0.01, 0.034), black, at=(0.02, -0.042, 0.045), bevel=0.003))          # ejection port
    ob.append(model.cylinder(0.011, 0.05, steel, at=(0.045, -0.04, 0.06), rot=(90, 0, 0)))           # bolt handle stem
    ob.append(model.cylinder(0.016, 0.02, black, at=(0.045, -0.088, 0.06), rot=(90, 0, 0), bevel=0.005))
    ob.append(model.box((0.03, 0.04, 0.03), black, at=(-0.075, 0, 0.098), bevel=0.004))              # rear sight block
    ob.append(model.box((0.02, 0.026, 0.018), steel, at=(-0.075, 0, 0.126), bevel=0.003))
    # handguard: ribbed polymer, with a gas tube above the barrel
    ob.append(model.box((0.24, 0.092, 0.058), poly, at=(0.255, 0, 0.026), bevel=0.016))
    for i in range(6):
        ob.append(model.box((0.012, 0.096, 0.052), rub, at=(0.165 + i * 0.037, 0, 0.026), bevel=0.003))
    ob.append(model.cylinder(0.011, 0.22, steel, at=(0.2, 0, 0.088), rot=(0, 90, 0)))
    # barrel, front sight hood and a slotted muzzle brake
    ob.append(model.cylinder(0.011, 0.14, steel, at=(0.37, 0, 0.05), rot=(0, 90, 0)))
    ob.append(model.box((0.03, 0.032, 0.06), steel, at=(0.39, 0, 0.05), bevel=0.005))
    ob.append(model.tube([(0.42, 0.0, 0.1), (0.42, 0.0, 0.135)], 0.017, steel, sides=14, per=0))
    ob.append(model.cylinder(0.019, 0.062, black, at=(0.47, 0, 0.056), rot=(0, 90, 0), bevel=0.004))
    for k in range(3):
        for s in (-1, 1):
            ob.append(model.box((0.007, 0.012, 0.03), steel, at=(0.485 + k * 0.012, s * 0.017, 0.056), bevel=0.001))
    # stock: tapered polymer with a cheek riser and a rubber pad
    ob.append(model.slab([(-0.22, -0.034), (-0.31, -0.05), (-0.31, 0.05), (-0.22, 0.034)], poly,
                         z0=-0.03, z1=0.075, bevel=0.012))
    ob.append(model.box((0.1, 0.06, 0.03), poly, at=(-0.24, 0, 0.07), bevel=0.01))
    ob.append(model.box((0.014, 0.104, 0.125), rub, at=(-0.318, 0, -0.04), bevel=0.006))
    # grip, trigger guard
    ob.append(seg((-0.01, 0.0), (-0.055, -0.125), 0.04, 0.036, poly, 0.008))
    ob.append(model.box((0.1, 0.012, 0.008), steel, at=(0.045, 0.0, -0.002), bevel=0.002))
    ob.append(model.tube([(0.1, 0, 0.0), (0.095, 0, -0.04), (0.04, 0, -0.045), (0.035, 0, 0.0)], 0.0055, steel, sides=8, per=4))
    mag = []
    if with_mag:                                                                                     # banana magazine
        pts = [(0.075, 0.0), (0.082, -0.07), (0.1, -0.135), (0.13, -0.19), (0.17, -0.225)]
        for a, b in zip(pts, pts[1:]):
            mag.append(seg(a, b, 0.044, 0.036, black, 0.006))
        mag.append(model.box((0.04, 0.047, 0.01), steel, at=(0.17, 0, -0.232), bevel=0.003))
    return model.group(ob + mag, name='harrier'), mag


HARRIER_ANCHORS = {            # game axes: +y down, and the right-hand side of the shooter is +y
    'muzzle': (0.535, 0.0), 'eject': (0.03, 0.04), 'mag': (0.1, 0.0), 'foregrip': (0.26, 0.0),
    'stock': (-0.325, 0.0), 'grip': (0.0, 0.0),
}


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


def side_view(grp):
    """Turn the gun onto its right side so an icon camera looking down sees its profile, top of the gun up."""
    grp.rotation_euler = (math.radians(-90), 0, 0)


def main(which):
    if 'harrier' in which:
        render.reset()
        g, mag = harrier()
        sprite('wpn/w_vk74', HARRIER_ANCHORS, 1.2)
    if 'tern' in which:
        render.reset()
        tern()
        sprite('wpn/w_p9', TERN_ANCHORS, 1.2)
    if 'icons' in which:
        render.reset(samples=16)
        harrier()
        render.icon('w_vk74', (4, 2), tilt=90)
        render.clear()
        tern()
        render.icon('w_p9', (2, 1), tilt=90)


if __name__ == '__main__':
    args = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    main(args or ['harrier', 'tern', 'icons'])
