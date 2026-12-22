"""A stand-in figure under a tarp's edge: checks lofts, cloth folds, animation, anchors and icons. Not game art.

    art/blender.sh art/samples/figure.py          writes art-build/sprites/sample/*
"""
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lib import mats, model, render  # noqa: E402

OUT = render.SCRATCH / 'sprites'
render.reset()

# Faces east. A person seen from above is shoulders 0.52 wide, head in front of their middle.
coat, wool = mats.oilskin(), mats.wool()
body = model.loft([(0, -0.25, 1.38), (0, -0.14, 1.43), (0, 0, 1.45), (0, 0.14, 1.43), (0, 0.25, 1.38)],
                  [(0.09, 0.10), (0.11, 0.14), (0.11, 0.155), (0.11, 0.14), (0.09, 0.10)], coat, sides=24)
model.wrinkle(body, 0.012, 8, 1)
arms = []
for s in (-1, 1):
    arm = model.loft(model.smooth_path([(0, s * 0.25, 1.38), (0.10, s * 0.30, 1.2), (0.27, s * 0.17, 1.17), (0.36, s * 0.07, 1.2)], 5),
                     0.062, coat, sides=16)
    model.wrinkle(arm, 0.010, 11, 2 + s)
    hand = model.loft([(0.36, s * 0.07, 1.2), (0.41, s * 0.045, 1.21), (0.45, s * 0.02, 1.2)], [0.036, 0.042, 0.03], mats.skin(), sides=12)
    arms += [arm, hand]
head = model.lathe([(0, 0), (0.09, 0.02), (0.105, 0.09), (0.09, 0.16), (0.05, 0.195), (0, 0.205)], wool, (0.045, 0, 1.5), segments=48)
face = model.loft([(0.10, 0, 1.52), (0.155, 0, 1.53)], [0.06, 0.035], mats.skin(), sides=16)
strap = model.tube([(-0.13, -0.10, 1.53), (0, 0.02, 1.565), (0.13, 0.15, 1.51)], 0.014, mats.webbing())
rig = model.group([body, *arms, head, face, strap])


def breathe(i, t):
    s = 1 + 0.02 * math.sin(2 * math.pi * t)
    rig.scale = (s, s, 1)
    rig.rotation_euler = (0, 0, math.radians(2.5 * math.sin(2 * math.pi * t)))


render.anim('sample/figure', 4, breathe, fps=8, height=1.7, contact=0, anchors={'hand': (0.42, 0.0)}, out=OUT)

render.clear()
load = lambda x, y: 0.5 * ((abs(x) < 0.42) & (abs(y) < 0.3)) + 0.3 * ((abs(x - 0.55) < 0.16) & (abs(y + 0.1) < 0.2))
model.drape((1.7, 1.2), load, mats.canvas(), folds=0.035, seed=4)
render.floor()
render.sprite('sample/tarp', height=0.5, out=OUT)

render.clear()
tin = [model.lathe([(0, 0), (0.05, 0), (0.052, 0.004), (0.05, 0.008), (0.05, 0.102), (0.052, 0.106), (0.05, 0.11), (0.046, 0.107), (0, 0.107)],
                   mats.enamel(), segments=96),
       model.tube([(0.05, 0, 0.085), (0.085, 0, 0.08), (0.085, 0, 0.035), (0.05, 0, 0.03)], 0.006, mats.brass())]
render.icon('sample_tin', (1, 1), tilt=55, turn=-20, out=render.SCRATCH / 'icons')
