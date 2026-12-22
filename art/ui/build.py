"""Textures for the enamel kit: lit flat slabs from the same renderer as the icons, then made tileable.
Run: bash art/blender.sh art/ui/build.py ; then $PY art/ui/tile.py"""
import os
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'icons'))
from parts import *  # noqa: E402,F401,F403

OUT = Path(os.environ.get('UI_OUT', Path(__file__).resolve().parent / 'raw'))
S = int(os.environ.get('ICON_SAMPLES', 96))


def slab(name, mk, size=1.5, cells=(3, 3), tilt=0.0):
    render.reset()
    mat = mk()
    poly(rect(-size / 2, -size / 2, size / 2, size / 2), mat, 0.0, 0.02, 0.0)
    render.icon(name, cells, tilt=tilt, fill=1.0, cell_px=128, samples=S, out=OUT, exposure=0.7)


slab('enamel', lambda: mats.enamel(color='bottle', wear=0.0, edge=0.0, seed=3))
slab('steel', lambda: mats.painted_steel(color='steel', rust=0.05, wear=0.25, edge=0.0, seed=4, fade=0.5))
slab('brass', lambda: mats.brass(wear=0.3, edge=0.0, seed=2))
slab('oxide', lambda: mats.enamel(color='oxide', wear=0.0, edge=0.0, seed=5))
render.reset()
cyl(0.2, 0.05, mats.painted_steel(color='soot', rust=0.1, wear=0.5, edge=0.02), (0, 0, 0), 'z', bevel=0.02, segments=48)
model.lathe([(0, 0.05), (0.15, 0.05), (0.14, 0.09), (0.1, 0.115), (0.05, 0.125), (0, 0.127)], mats.painted_steel(color='soot', rust=0.0, wear=0.6, edge=0.01, seed=3), segments=48)
render.icon('fixing', (1, 1), tilt=0.0, fill=0.9, cell_px=128, samples=S, out=OUT, exposure=0.8)
