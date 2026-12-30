"""Corner of a building and its yard: walls whole and broken, both roofs, reeds, a tree crown. Checks the builders.

    art/blender.sh art/samples/building.py          writes art-build/ground/building.a.png and .s.png
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lib import foliage, mats, model, render  # noqa: E402

render.reset()
W = dict(space='world')
model.box((14, 12, 0.1), mats.silt(**W), (5, 4, -0.1))
model.box((4.0, 3.0, 0.03), mats.planks(axis='x', **W), (2.0, 1.5, 0))
model.box((4.0, 3.0, 0.03), mats.tarmac(wet=0.8, **W), (8.0, 1.5, 0))
lime, brick, block = mats.limewash(flake=0.5, **W), mats.brick(**W), mats.concrete(**W)
mortar = mats.concrete(crack=0, grime=0.7, **W)
model.wall((0, 0), (4, 0), brick, face=lime, plinth=block, core=mortar, seed=1)
model.wall((0, 0), (0, 3), brick, face=lime, plinth=block, core=mortar, seed=2)
model.wall((0, 3), (1.4, 3), brick, face=lime, plinth=block, core=mortar, seed=3)          # a door between these two
model.wall((2.4, 3), (4, 3), brick, face=lime, plinth=block, core=mortar, broken=0.7, seed=4)
model.wall((5.2, 0), (5.2, 3), block, brick=(0.44, 0.2), core=mortar, broken=0.5, seed=5)
pts = model.points_in((2.2, 2.4, 4.2, 3.7), 60, None, 3)
lump = mats.brick(wear=0.8, grime=0.6)
model.scatter([model.board(0.19 - 0.04 * s, 0.10, 0.06, lump, s) for s in range(4)], pts, 1, (0.5, 1.0), tilt=20)
model.scatter([model.pebble(0.02, mortar, s) for s in range(4)], model.points_in((2.0, 2.3, 4.4, 3.9), 90, None, 5), 2, (0.4, 1.4))
model.roof((0, 4.5, 4, 7.6), mats.corrugated(modelled=True, rust=0.5, axis='y'), rise=0.7, missing=0.06, trim=mats.galvanised(rust=0.4), seed=2)
model.roof((0, 4.5, 4, 7.6), mats.planks(board=0.3), kind='flat', eave=2.6)
model.roof((4.7, 4.5, 7.4, 7.6), mats.bitumen(**W), kind='flat', trim=mats.concrete(**W))
foliage.reeds([(8.0, 7.0), (8.4, 7.2), (8.2, 6.6), (8.8, 7.0)], mats.reeds())
model.group(foliage.canopy(1.1, mats.blade(dry=0.25), mats.planks(board=None, color='rust_dark')), (8.6, 4.9, 0))
render.ground(render.SCRATCH / 'ground' / 'building', (-0.5, -0.5, 10, 8))
