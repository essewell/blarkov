"""Turn baked chunk PNGs into the shipped assets.

    python art/map/webp.py [bakedir]        default art-build/map

Writes app/src/main/assets/map/<layer>/<cx>_<cy>.webp (lossy, quality 88) and map/meta.json from art/map/brackwater.json.
A part export is fine: chunks that are not in bakedir stay as they were shipped.
Layers: ground_a, ground_s (opaque), roof_a (straight alpha = roof coverage), roof_s (alpha always 255, coverage comes from roof_a).
Needs Pillow with WebP. Output depends only on the inputs.

Refuses to export a chunk that was baked from older scripts or map data than there are now: run `art/blender.sh art/map/bake.py --keys`
first (it writes keys.json beside the bakes), then bake what it names, so no chunk of a fresh map shows a seam against an old one.
"""
import json
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
SRC = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / 'art-build' / 'map'
OUT = ROOT / 'app' / 'src' / 'main' / 'assets' / 'map'
QUALITY = 88


def stale(src):
    """Chunks whose .key is not the key they have now, or a note that keys.json is missing or older than the scripts."""
    keys_file = src / 'keys.json'
    if not keys_file.exists():
        return ['no keys.json: run art/blender.sh art/map/bake.py --keys']
    scripts = [f for d in (ROOT / 'art' / 'map', ROOT / 'art' / 'lib') for f in d.glob('*.py')]
    if any(f.stat().st_mtime > keys_file.stat().st_mtime for f in scripts):
        return ['keys.json is older than the scripts: run art/blender.sh art/map/bake.py --keys again']
    keys = json.loads(keys_file.read_text())
    out = []
    for f in sorted((src / 'ground').glob('*.s.png')):
        name = f.name.split('.')[0]
        mark = f.with_name(name + '.key')
        if name not in keys or not mark.exists() or mark.read_text() != keys[name]:
            out.append(name)
    return [f'chunk {n} is not baked from the current scripts' for n in out]


def main():
    bad = stale(SRC)
    if bad:
        sys.exit('webp.py: refusing to export.\n  ' + '\n  '.join(bad[:30]) + (f'\n  ... and {len(bad) - 30} more' if len(bad) > 30 else ''))
    data = json.loads((ROOT / 'art' / 'map' / 'brackwater.json').read_text())
    baked = {}
    for layer, kind in (('ground_a', 'ground/*.a.png'), ('ground_s', 'ground/*.s.png'), ('roof_a', 'roof/*.a.png'), ('roof_s', 'roof/*.s.png')):
        for f in sorted(SRC.glob(kind)):
            dst = OUT / layer / (f.name.split('.')[0] + '.webp')
            dst.parent.mkdir(parents=True, exist_ok=True)
            im = Image.open(f)
            im = im.convert('RGBA' if layer.startswith('roof') else 'RGB')
            im.save(dst, 'WEBP', quality=QUALITY, method=6, exact=True)    # exact keeps colour under transparent pixels
        baked[layer] = [[int(v) for v in f.stem.split('_')] for f in (OUT / layer).glob('*.webp')]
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
