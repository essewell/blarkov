"""Starter gear sprites: ar_soft, h_cap, rig_chest, bag_sling.

    art/blender.sh art/characters/gear.py [ar_soft] [h_cap] [rig_chest] [bag_sling] [icons]

Worn gear is rigid and baked at the torso yaw. Body pieces have their pivot at the torso origin; the cap's is at the head
anchor. Icons are lit from the top left at 128 px per grid cell.
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import figure as F  # noqa: E402,F401  (registers the extra palette colours)
from lib import mats, model, render  # noqa: E402

YAW = -28.0
LOOK = F.wader_look()


def at_yaw(objs, shift=(0, 0, 0)):
    return model.group(objs, at=shift, rot=YAW)


def ar_soft():
    """Soft vest: a snug shell over the coat with shoulder straps and side bands."""
    cloth = mats.canvas(color='vest_blue', wear=0.45, grime=0.4, seed=4)
    web = mats.webbing(color='canvas_dark', wear=0.4)
    sx, sy = 1.0, 1.0
    prof = [(0, 1.0), (0.215, 1.0), (0.245, 1.05), (0.25, 1.2), (0.24, 1.33), (0.2, 1.4), (0.12, 1.42), (0, 1.42)]
    shell = model.lathe(prof, cloth, segments=40)
    model.deform(shell, lambda v: (v.__setitem__((slice(None), 0), v[:, 0] * 0.66), v)[1])
    ob = [shell]
    for side in (1, -1):
        ob.append(model.box((0.07, 0.05, 0.14), cloth, at=(-0.02, side * 0.2, 1.31), rot=(0, 0, 0), bevel=0.012))
        ob.append(model.box((0.19, 0.012, 0.012), web, at=(0.0, side * 0.2, 1.1), bevel=0.002))
    ob.append(model.box((0.05, 0.19, 0.016), web, at=(-0.03, 0, 1.425), bevel=0.003))
    return at_yaw(ob)


def h_cap():
    """Ballistic cap sitting on the head, pivot at the head centre."""
    shell = mats.canvas(color='cap_green', wear=0.5, grime=0.5, seed=9)
    band = mats.webbing(color='canvas_dark', wear=0.5)
    prof = [(0, 0.0), (0.108, 0.0), (0.115, 0.012), (0.11, 0.045), (0.09, 0.085), (0.05, 0.108), (0, 0.115)]
    cap = model.lathe(prof, shell, segments=40)
    ob = [cap, model.cylinder(0.112, 0.012, band, at=(0, 0, 0.004), bevel=0.003)]
    ob.append(model.box((0.07, 0.11, 0.012), shell, at=(0.1, 0, 0.0), rot=(0, 12, 0), bevel=0.004))   # short peak
    return model.group(ob, at=(0.0, 0.0, 0.03), rot=(0, -8, 0))


def rig_chest():
    """Chest rig: three mag pouches across the front and a shoulder strap."""
    cloth = mats.canvas(color='canvas_dark', wear=0.5, grime=0.45, seed=6)
    web = mats.webbing(color='webbing', wear=0.45)
    ob = [model.box((0.07, 0.34, 0.15), cloth, at=(0.19, 0, 1.12), bevel=0.012)]
    for i in (-1, 0, 1):
        ob.append(model.box((0.05, 0.09, 0.13), cloth, at=(0.235, i * 0.105, 1.14), bevel=0.012))
        ob.append(model.box((0.052, 0.07, 0.012), web, at=(0.236, i * 0.105, 1.26), bevel=0.003))
    for side in (1, -1):
        ob.append(model.box((0.3, 0.03, 0.02), web, at=(0.05, side * 0.14, 1.255), bevel=0.004))   # strap over the shoulder
    return at_yaw(ob)


def bag_sling():
    """Sling bag on the back with a diagonal strap."""
    cloth = mats.canvas(color='rope_tan', wear=0.5, grime=0.5, seed=12)
    web = mats.webbing(color='canvas_dark', wear=0.45)
    ob = [model.box((0.16, 0.34, 0.3), cloth, at=(-0.27, 0.02, 1.0), bevel=0.04, segments=3),
          model.box((0.17, 0.3, 0.07), cloth, at=(-0.27, 0.02, 1.28), bevel=0.02),
          model.box((0.5, 0.045, 0.02), web, at=(-0.1, 0.0, 1.33), bevel=0.004)]      # strap across the shoulder
    return at_yaw(ob)


BUILD = {'ar_soft': (ar_soft, (3, 3)), 'h_cap': (h_cap, (2, 2)), 'rig_chest': (rig_chest, (2, 2)),
         'bag_sling': (bag_sling, (2, 2))}


def main(which):
    for item, (build, cells) in BUILD.items():
        if item not in which and 'all' not in which:
            continue
        render.reset()
        build()
        render.sprite(f'gear/{item}', ppt=128, height=1.7 if item != 'h_cap' else 1.8, contact=0, edge=0.2)
        render.clear()
    if 'icons' in which or 'all' in which:
        render.reset(samples=16)
        for item, (build, cells) in BUILD.items():
            render.clear()
            if item == 'h_cap':
                model.place(build(), (0, 0, 0), 0)
            else:
                build()
            render.icon(item, cells, tilt=25)


if __name__ == '__main__':
    args = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    main(args or ['all'])
