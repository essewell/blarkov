"""Every material on a slab with a raised block and a ball, as one ground picture. Labels are printed in order.

    blender -b --factory-startup -P art/samples/swatches.py -- [ppt] [name ...]
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lib import foliage, mats, model, render  # noqa: E402

args = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
ppt = int(args[0]) if args else 128
names = args[1:] or list(mats.LIBRARY)
COLS = 6 if len(names) > 6 else len(names)

render.reset(samples=8)
back = mats.tarmac(space='world', crack=0)
rows = -(-len(names) // COLS)
model.box((COLS * 1.2 + 2, rows * 1.2 + 2, 0.2), back, (COLS * 0.6, -rows * 0.6, -0.2))
for i, n in enumerate(names):
    x, y = (i % COLS + 0.5) * 1.2, -(i // COLS + 0.5) * 1.2
    kw = {'coursed': True} if n == 'brick' else {}
    m = mats.LIBRARY[n](seed=i, **kw)
    if n in ('blade', 'reeds'):
        model.box((1.1, 1.1, 0.02), mats.sedge(), (x, y, 0))
        if n == 'blade':
            foliage.grass((x - .5, y - .5, x + .5, y + .5), m)
        else:
            foliage.reeds([(x - .2, y), (x + .25, y + .2), (x + .1, y - .3)], m, height=0.6)
        continue
    model.box((1.1, 1.1, 0.06), m, (x, y, 0), bevel=0.015)
    model.box((0.4, 0.26, 0.2), m, (x - 0.22, y - 0.28, 0.06), 12, bevel=0.015)
    model.lathe([(0, 0), (0.2, 0.0), (0.19, 0.08), (0.14, 0.15), (0.07, 0.185), (0, 0.19)], m, (x + 0.27, y - 0.27, 0.06), smooth=60)
    print(f'{i // COLS},{i % COLS} {n}')
render.ground(render.SCRATCH / 'swatches', (0, -rows * 1.2, COLS * 1.2, 0), ppt)
