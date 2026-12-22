"""4 x 4 tile ground sample: sedge creeping over broken concrete. Shows how the pieces of the library work together.

    art/blender.sh art/samples/ground.py          writes art-build/ground/sample.a.png and .s.png
"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lib import fields, foliage, mats, model, render  # noqa: E402
from lib.fields import noise, smooth  # noqa: E402

AREA = (0, 0, 4, 4)
WIDE = (-0.8, -0.8, 4.8, 4.8)           # everything is built past the edge, so the crop has no seams
SEED = 11

render.reset()

# -- where things are. One function each, shared by the mesh, the scatter and the shader ---------------------------


def creep(x, y):
    """0 open concrete, 1 deep grass. Comes in from the north-west, in tongues."""
    d = (x - y + 1.9) / 3.4 + (noise(x, y, 0.9, 4, SEED) - 0.5) * 1.5
    return smooth(d, 0.5, 0.08)


pieces = []
for bx, by in ((-0.8, -0.8), (2.1, -0.8), (-0.8, 2.0), (2.1, 2.0)):               # four cast bays, each broken its own way
    b = (bx, by, bx + 2.84, by + 2.74)
    pieces += model.shatter(b, {(2.1, -0.8): 4, (-0.8, 2.0): 16}.get((bx, by), 13), SEED + len(pieces), gap=0.035)
cuts = np.concatenate([np.linspace(p, q, 14)[:, None, :] for poly in pieces
                       for p, q in zip(np.array(poly), np.roll(np.array(poly), -1, 0))], 1).reshape(-1, 2)


def seams(x, y):
    """Plants follow the cracks: strongest beside them, and only where the grass is near."""
    p, out = np.column_stack([np.ravel(x), np.ravel(y)]), []
    for i in range(0, len(p), 4000):
        q = p[i:i + 4000]
        out.append(np.sqrt(((q[:, None] - cuts[None]) ** 2).sum(-1).min(1)))
    d = np.concatenate(out).reshape(np.shape(x)) if out else np.zeros(np.shape(x))
    return smooth(d, 0.10, 0.01) * smooth(noise(x, y, 0.8, 3, SEED + 5) + creep(x, y) * 0.5, 0.45, 0.75)


green = fields.Mask('green', lambda x, y: np.maximum(creep(x, y), seams(x, y) * 0.75), WIDE, 32)


# -- earth -------------------------------------------------------------------------------------------------------------
def earth(g):
    f = green.node(g, 0.5)
    s = mats.blend(g, mats.silt.surf(g, stones=0.9), mats.gravel.surf(g, size=0.04), g.step(g.noise(g.p, 2, 4), 0.5, 0.8))
    return mats.blend(g, s, mats.sedge.surf(g), f)


def lie(x, y):
    """Height of the earth: it has built up under the grass and washed out under bare slabs."""
    return -0.035 + 0.075 * creep(x, y) + (noise(x, y, 3, 3, SEED + 1) - 0.5) * 0.03


mid = 2.0
model.grid((5.6, 5.6), lambda x, y: lie(x + mid, y + mid), mats.custom('earth', earth, grime=0.2, wet=0.35, space='world'), 24, (mid, mid))


# -- slabs --------------------------------------------------------------------------------------------------------------
def slab_paint(g):
    """Concrete that greens and stains toward the grass."""
    s = mats.concrete.surf(g, crack=0.7, stain=0.8)
    f = green.node(g, 0.9)
    moss = g.step(f + (g.noise(g.p, 9, 6, 0.7) - 0.5) * 0.7, 0.2, 0.75)
    return mats.blend(g, s, mats.Surf(g.mix(mats.PAL['silt'], mats.shade(mats.PAL['sedge'], 0.55), g.noise(g.p, 12, 5)),
                                      g.noise(g.p, 25, 4) * 0.008, 0.1), moss * 0.85)


rng = np.random.default_rng(SEED)
stuff = mats.custom('slab', slab_paint, wear=0.6, grime=0.45, wet=0.62, space='world', edge=0.05, seed=3)
slabs = []
for i, poly in enumerate(pieces):
    c = np.mean(poly, 0)
    k = float(creep(*c))
    if k > 0.9 or (k > 0.45 and rng.random() < 0.3):
        continue                                                                         # swallowed
    poly = [tuple(np.array(p) - c) for p in model.roughen(poly, 0.009, 0.06, i)]
    slabs.append(model.slab(poly, stuff, -0.14, 0.0, 0.012, (*c, 0.018 + rng.normal(0, 0.011) - 0.03 * k),
                            (rng.normal(0, 0.9), rng.normal(0, 0.9), rng.normal(0, 0.5))))
model.join(slabs, 'slabs')

# -- rubble, grit, leaves ----------------------------------------------------------------------------------------------
crumbs = lambda x, y: np.clip(seams(x, y) * 0.9 + smooth(noise(x, y, 1.3, 3, SEED + 9), 0.6, 0.8) * 0.35, 0, 1)
bits = mats.concrete(crack=0, grime=0.5, space='world')
for size, many, seed in ((0.034, 75, 1), (0.014, 520, 2)):
    p = model.points_in(WIDE, many, crumbs, seed, min_gap=size)
    model.scatter([model.pebble(size, bits, s) for s in range(4)], np.column_stack([p, np.full(len(p), 0.016)]), seed, (0.5, 1.3), tilt=8)
leaf = mats.blade(base='sedge_dry', tip='rust_light', dry=0.8)
p = model.points_in(WIDE, 7, None, 4)
n = len(p)
foliage.blades(np.column_stack([p, np.full(n, 0.03)]), rng.uniform(0, 6.3, n), rng.uniform(0.04, 0.075, n), rng.uniform(0.022, 0.04, n),
               np.full(n, 1.5), leaf, rng, 3, 'leaves')

# -- grass -----------------------------------------------------------------------------------------------------------------
root = lambda x, y: np.maximum(lie(x, y), 0.0) - 0.01
foliage.grass(WIDE, mats.blade(dry=0.35), 2100, creep, 0.21, 0.013, seed=5, ground=root)
foliage.grass(WIDE, mats.blade(dry=0.55, seed=2), 1500, lambda x, y: seams(x, y) * 0.8, 0.12, 0.011, seed=6, ground=root)
foliage.grass(WIDE, mats.blade(base='sedge_dry', dry=0.9, seed=3), 130, lambda x, y: smooth(creep(x, y), 0.5, 1), 0.36, 0.014, seed=7, ground=root)

render.ground(render.SCRATCH / 'ground' / 'sample', AREA)
