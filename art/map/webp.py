"""Turn baked chunk PNGs into the shipped assets.

    python art/map/webp.py [bakedir]        default art-build/map

Writes app/src/main/assets/map/<layer>/<cx>_<cy>.webp (lossy, quality 88) and map/meta.json from art/map/brackwater.json.
Layers: ground_a, ground_s (opaque), roof_a (straight alpha = roof coverage), roof_s (alpha always 255, coverage comes from roof_a).
Needs Pillow with WebP. Output depends only on the inputs.
"""
import json
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
SRC = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / 'art-build' / 'map'
OUT = ROOT / 'app' / 'src' / 'main' / 'assets' / 'map'
QUALITY = 88


def main():
    data = json.loads((ROOT / 'art' / 'map' / 'brackwater.json').read_text())
    baked = {}
    for layer, kind in (('ground_a', 'ground/*.a.png'), ('ground_s', 'ground/*.s.png'), ('roof_a', 'roof/*.a.png'), ('roof_s', 'roof/*.s.png')):
        for f in sorted(SRC.glob(kind)):
            cx, cy = (int(v) for v in f.name.split('.')[0].split('_'))
            dst = OUT / layer / f'{cx}_{cy}.webp'
            dst.parent.mkdir(parents=True, exist_ok=True)
            im = Image.open(f)
            im = im.convert('RGBA' if layer.startswith('roof') else 'RGB')
            im.save(dst, 'WEBP', quality=QUALITY, method=6, exact=True)    # exact keeps colour under transparent pixels
            baked.setdefault(layer, []).append([cx, cy])
    meta = {
        'format': 1,
        'name': data['name'],
        'width': data['width'], 'height': data['height'],
        'chunk': 8, 'ppt': 64,
        'baked': {k: sorted(v) for k, v in baked.items()},
        'roofs': [{'id': r['id'], 'name': r['name'], 'x': r['x'], 'y': r['y'], 'w': r['w'], 'h': r['h']} for r in data['roofs']],
        'lights': data['lights'],
        'occluders': [{'x0': o['x0'], 'y0': o['y0'], 'x1': o['x1'], 'y1': o['y1'], 'height': o['height'], 'kind': o['kind']}
                      for o in data['occluders']],
        'waterMask': None,
    }
    (OUT / 'meta.json').write_text(json.dumps(meta, indent=1, sort_keys=True) + '\n', newline='\n')
    print({k: len(v) for k, v in baked.items()}, 'meta.json written')


main()
