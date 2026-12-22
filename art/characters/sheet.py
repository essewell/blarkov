"""Stack character layers the way the game will and light them, for contact sheets. Needs numpy, scipy, Pillow.

    python art/characters/sheet.py --frames "legs/walk#{:02d}@0-15:2" --torso wader/aim ...   (see main)

A figure is built from the atlas sources: legs, torso, gear, weapon, hands, helmet. Layers sit on anchors the
way the renderer places them (weapon pivot on the torso's grip anchor, helmet on its head anchor), so what you see
here is what the game draws.
"""
import argparse
import json
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image

ART = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ART))
import preview  # noqa: E402

SPR = ART / 'sprites'
PPT = 128
SHOW_PPT = 64 * 1.45          # what the phone draws: 64 px per tile, people at 1.45x


def load(name):
    a, s, side = preview.load(name)
    return a, s, side


def compose(layers, pad=0.9):
    """layers: [(sprite name, (x, y) tile offset of its pivot, game axes)]. Returns (albedo, surf, sidecar) at 128 ppt."""
    items = [(load(n), o) for n, o in layers]
    x0 = min(o[0] - s['px'] / PPT for (_, _, s), o in items) - 0.05
    y0 = min(o[1] - s['py'] / PPT for (_, _, s), o in items) - 0.05
    x1 = max(o[0] + (s['w'] - s['px']) / PPT for (_, _, s), o in items) + 0.05
    y1 = max(o[1] + (s['h'] - s['py']) / PPT for (_, _, s), o in items) + 0.05
    w, h = round((x1 - x0) * PPT), round((y1 - y0) * PPT)
    ca, cs = np.zeros((h, w, 4)), np.zeros((h, w, 4))
    cs[..., :2] = 128 / 255
    for (a, s, side), o in items:
        ox, oy = round((o[0] - x0) * PPT - side['px']), round((o[1] - y0) * PPT - side['py'])
        sl = (slice(oy, oy + a.shape[0]), slice(ox, ox + a.shape[1]))
        k = a[..., 3:4]
        for dst, src in ((ca, a), (cs, s)):
            dst[sl][..., :3] = dst[sl][..., :3] * (1 - k) + src[..., :3] * k
            if dst is cs:
                dst[sl][..., 3:] = dst[sl][..., 3:] * (1 - k) + src[..., 3:] * k
        ca[sl][..., 3:] = k + ca[sl][..., 3:] * (1 - k)
    return ca, cs, {'w': w, 'h': h, 'px': -x0 * PPT, 'py': -y0 * PPT, 'ppt': PPT, 'height': 0.35, 'anchors': {}}


def save_temp(name, ca, cs, side):
    base = ART.parent / 'art-build' / 'sheet' / name
    base.parent.mkdir(parents=True, exist_ok=True)
    for k, img in (('a', ca), ('s', cs)):
        Image.fromarray((np.clip(img, 0, 1) * 255 + 0.5).astype(np.uint8)).save(f'{base}.{k}.png')
    Path(f'{base}.json').write_text(json.dumps(side))
    return base


def render(layers, ppt=SHOW_PPT, mood='lowtide', deg=0.0, size=2.2, lamps=()):
    ca, cs, side = compose(layers)
    base = save_temp('tmp', ca, cs, side)
    sc = preview.Scene(size, size, ppt)
    sc.add(str(base), size / 2, size / 2, deg)
    return sc.light(mood, lamps)


def sidecar(name):
    return json.loads((SPR / (name + '.json')).read_text())


def person(faction='wader', anim='aim', frame=None, gear=(), weapon='wpn/w_vk74', hands=True, legs=None):
    """Layer list for one standing frame. frame: index in the torso animation (or None for a single frame)."""
    t = f'torso/{faction}/{anim}' + (f'#{frame:02d}' if frame is not None else '')
    ts = sidecar(t)
    L = []
    if legs:
        L.append((legs, (0, 0)))
    L.append((t, (0, 0)))
    for g in gear:
        if not g.startswith('gear/h_'):
            L.append((g, (0, 0)))
    suffix = f'#{frame:02d}' if frame is not None else ''
    L.append((f'arms/{faction}/{anim}{suffix}', (0, 0)))
    if weapon:
        L.append((weapon, tuple(ts['anchors']['grip'])))
    L.append((f'hands/{faction}/{anim}{suffix}', (0, 0)))
    L.append((f'head/{faction}/{anim}{suffix}', (0, 0)))
    for g in gear:
        if g.startswith('gear/h_'):
            L.append((g, tuple(ts['anchors']['head'])))
    return L


def row(imgs, gap=4):
    h = max(i.shape[0] for i in imgs)
    return np.concatenate([np.pad(i, ((0, h - i.shape[0]), (0, gap), (0, 0)), constant_values=0.1) for i in imgs], 1)


def save(img, path, zoom=1):
    im = preview.to_image(img)
    if zoom > 1:
        im = im.resize((im.width * zoom, im.height * zoom), Image.LANCZOS)
    Path(path).parent.mkdir(parents=True, exist_ok=True)
    im.save(path)
    print(path, im.size)
