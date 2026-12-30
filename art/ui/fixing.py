"""The bolt that holds plates, rendered like an item icon.
Run: bash art/blender.sh art/ui/fixing.py ; then $PY art/ui/textures.py"""
import os
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'icons'))
from parts import *  # noqa: E402,F401,F403

OUT = Path(os.environ.get('UI_OUT', Path(__file__).resolve().parent / 'raw'))
S = int(os.environ.get('ICON_SAMPLES', 96))

render.reset()
cyl(0.2, 0.05, mats.painted_steel(color='soot', rust=0.1, wear=0.5, edge=0.02), (0, 0, 0), 'z', bevel=0.02, segments=48)
model.lathe([(0, 0.05), (0.15, 0.05), (0.14, 0.09), (0.1, 0.115), (0.05, 0.125), (0, 0.127)], mats.painted_steel(color='soot', rust=0.0, wear=0.6, edge=0.01, seed=3), segments=48)
render.icon('fixing', (1, 1), tilt=0.0, fill=0.9, cell_px=128, samples=S, out=OUT, exposure=0.8)
