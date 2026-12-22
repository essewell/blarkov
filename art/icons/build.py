"""Render item icons: art/blender.sh art/icons/build.py [item id ...]   -> art/icons/<id>.png (committed), see art/README.md

ICON_SAMPLES=24 renders a quick draft. After rendering run tools/pack-sprites.py to make assets/icons/*.webp."""
import os
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bpy  # noqa: E402
from parts import render  # noqa: E402
from guns import GUNS  # noqa: E402

ITEMS = {}                    # item id -> (builder, cells, tilt, turn)
for k, (fn, cells) in GUNS.items():
    ITEMS[k] = (fn, cells, 0, 0)
try:
    from gear import GEAR
    ITEMS.update(GEAR)
    from loot import LOOT
    ITEMS.update(LOOT)
except ImportError as e:
    print('skipping', e)

if __name__ == '__main__':
    names = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    samples = int(os.environ.get('ICON_SAMPLES', 128))
    for name in names or ITEMS:
        fn, cells, tilt, turn = ITEMS[name]
        render.reset()
        fn()
        bpy.context.view_layer.update()      # render.icon reads matrix_world, which is stale for new objects
        render.icon(name, cells, tilt=tilt, turn=turn, samples=samples, exposure=float(os.environ.get('ICON_EXPOSURE', 0.62)),
                    out=Path(os.environ['ICON_OUT']) if 'ICON_OUT' in os.environ else render.ICONS)
