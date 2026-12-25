"""Spent cases, one sprite per calibre: fx/case_9, case_12, case_545, case_556, case_762, case_762r.

    bash tools/heavy.sh blender bash art/blender.sh art/weapons/cases.py [calibre ...]

Lying on their side, head to the west, pivot in the middle, one of each, for the renderer to spin and throw. Built SCALE times life size
because a real 9 mm case is 2 px long at the size of the game: a case you can see is worth more than a correct one.
The Eastern calibres (5.45 and 7.62x39) are lacquered Bottle steel, the others brass; the 12 gauge hull is red plastic with a brass head.
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import kit as K  # noqa: E402
from lib import mats, model, render  # noqa: E402
from lib.mats import PAL  # noqa: E402
from lib.nodes import hexc  # noqa: E402

PAL.setdefault('gun_hull', hexc('#8E3B2C'))
SCALE = 1.9
PPT = 384
mm = 0.001 * SCALE

# length, rim radius, body radius at the head and at the shoulder, neck radius, shoulder start and end (fractions), rim thickness
CASES = {
    'case_9': dict(L=19.2, rim=5.0, body=4.9, top=4.4, neck=4.4, sh=(1.0, 1.0), rt=1.1, mat='brass'),
    'case_545': dict(L=39.8, rim=5.0, body=4.8, top=4.0, neck=2.9, sh=(0.68, 0.76), rt=1.4, mat='steel'),
    'case_556': dict(L=44.7, rim=4.7, body=4.7, top=4.0, neck=3.2, sh=(0.72, 0.80), rt=1.2, mat='brass'),
    'case_762': dict(L=38.7, rim=5.7, body=5.5, top=4.5, neck=4.0, sh=(0.66, 0.76), rt=1.5, mat='steel'),
    'case_762r': dict(L=53.5, rim=7.3, body=6.0, top=5.2, neck=4.2, sh=(0.64, 0.74), rt=1.6, mat='brass'),
    'case_12': dict(L=70.0, rim=10.9, body=10.4, top=10.3, neck=10.1, sh=(1.0, 1.0), rt=1.5, mat='hull'),
}


def build(c):
    L = c['L']
    r = lambda v: v * mm
    z = lambda v: v * mm
    sh0, sh1 = c['sh']
    prof = [(0, 0), (r(c['rim'] - 0.6), 0), (r(c['rim']), z(0.5)), (r(c['rim']), z(c['rt'])), (r(c['body'] - 0.9), z(c['rt'])),
            (r(c['body'] - 0.9), z(c['rt'] + 0.9)), (r(c['body']), z(c['rt'] + 1.4)), (r(c['body']), z(0.0 + 3)),
            (r(c['top']), z(L * sh0)), (r(c['neck']), z(L * sh1)), (r(c['neck']), z(L)), (r(c['neck'] - 0.55), z(L)),
            (r(c['neck'] - 0.55), z(L - 5)), (0, z(L - 5))]
    prof = [(a, b) for a, b in prof]
    kind = c['mat']
    if kind == 'brass':
        mat = mats.brass(color='gun_brass', wear=0.55, grime=0.7, seed=3, edge=0.004)
    elif kind == 'steel':
        mat = mats.painted_steel(color='gun_bottle', wear=0.3, grime=0.4, rust=0.06, fade=0.1, seed=5, edge=0.004)
    else:
        mat = mats.polymer(color='gun_hull', wear=0.2, grime=0.45, edge=0.004)
    ob = [model.lathe(prof, mat, rot=(0, 90, 0), segments=40)]
    if kind == 'hull':                                           # brass head, taller than a rifle's, and the open mouth
        ob.append(model.cylinder(r(c['rim']), z(15), mats.brass(color='gun_brass', wear=0.6, grime=0.7, seed=4, edge=0.004), rot=(0, 90, 0), bevel=0.0012, segments=40))
    else:
        ob.append(model.cylinder(r(2.0), z(0.6), mats.gunmetal(color='gun_pewter', wear=0.7, grime=0.5, seed=2, edge=0.003), at=(-0.0003, 0, 0), rot=(0, 90, 0), bevel=0.0003, segments=20))
    return ob


if __name__ == '__main__':
    args = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    for name, c in CASES.items():
        if args and name.split('_', 1)[1] not in args:
            continue
        render.reset()
        for o in build(c):
            o.location.z += c['rim'] * mm                         # lying on the ground on its side
        render.sprite(f'fx/{name}', ppt=PPT, height=0.02, contact=0.0, edge=0.25, pivot=(c['L'] * mm / 2, 0))
        render.clear()
