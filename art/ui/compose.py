"""Put the cut layers back together the way the app draws them, to check seams and moods without a phone.

    $PY art/ui/compose.py hideout 3,1,2,0,3 rain    stations in the order stove,bench,radio,strongbox,shelves
    $PY art/ui/compose.py title                     writes art-build/ui/compose.png (2424x1080)
"""
import json
import sys

import numpy as np
from PIL import Image

from finish import OUT, RAW

W, H = 2560, 1440
# How strongly, and in what colour, the window lights the room. The app uses the same numbers: ui/HideoutScene.kt or docs/SCREENS.md.
MOOD = {'lowtide': ('#C9C4AC', .75), 'rain': ('#9FB0B8', .55), 'fret': ('#B9C6C6', .8), 'lastlight': ('#FF9E5E', .8), 'deadwater': ('#7F9BC8', .4)}


ORDER = ('bench', 'stove', 'radio', 'strongbox', 'shelves')           # what is drawn first


def img(path):
    return np.asarray(Image.open(path).convert('RGBA'), np.float32) / 255


def over(dst, src, at, shift=(0, 0)):
    x, y = round(at[0] * W) + shift[0], round(at[1] * H) + shift[1]
    h, w = src.shape[:2]
    x0, y0, x1, y1 = max(x, 0), max(y, 0), min(x + w, W), min(y + h, H)
    s = src[y0 - y:y1 - y, x0 - x:x1 - x]
    d = dst[y0:y1, x0:x1]
    d[..., :3] = s[..., :3] * s[..., 3:] + d[..., :3] * (1 - s[..., 3:])


def hideout(levels, mood):
    d = OUT / 'hideout'
    meta = json.loads((d / 'hideout.json').read_text())
    x, y, w, h = meta['window']
    pic = np.zeros((H, W, 3), np.float32)
    v = Image.open(OUT / f'window_{mood}.webp').convert('RGB')
    ww, hh = round(w * W), round(h * H)
    k = max(ww / v.width, hh / v.height)
    v = v.resize((round(v.width * k) + 1, round(v.height * k) + 1), Image.LANCZOS)
    ox, oy = (v.width - ww) // 2, (v.height - hh) // 2
    pic[round(y * H):round(y * H) + hh, round(x * W):round(x * W) + ww] = np.asarray(v, np.float32)[oy:oy + hh, ox:ox + ww] / 255
    glow = np.zeros_like(pic)
    over(pic, img(d / 'room.webp'), (0, 0))
    over(glow, img(d / 'room_w.webp'), (0, 0))
    for n, lv in sorted(zip(('stove', 'bench', 'radio', 'strongbox', 'shelves'), levels), key=lambda q: ORDER.index(q[0])):
        if lv:
            over(pic, img(d / f'{n}{lv}.webp'), meta['at'][f'{n}{lv}'])
            over(glow, img(d / f'{n}{lv}_w.webp'), meta['at'][f'{n}{lv}'])
    c, a = MOOD[mood]
    tint = np.array([int(c[i:i + 2], 16) for i in (1, 3, 5)]) / 255 * a
    pic = pic + glow * tint
    if levels[0]:                                                     # firelight, added
        f = img(d / f'fire{levels[0]}.webp')[..., :3]
        x, y = (round(v * s) for v, s in zip(meta['at'][f'fire{levels[0]}'], (W, H)))
        pic[y:y + f.shape[0], x:x + f.shape[1]] += f
    return pic


def title(shift=0):
    at = json.loads((OUT / 'title.json').read_text())
    pic = img(OUT / 'title_far.webp')[..., :3].copy()
    over(pic, img(OUT / 'title_hall.webp'), at['hall'], (-shift, 0))
    mist = np.asarray(Image.open(OUT / 'mist.webp').convert('RGBA').resize((W, 330)), np.float32) / 255
    mist[..., :3] = np.array([0xA9, 0xA8, 0x90]) / 255
    mist[..., 3] *= .5
    over(pic, mist, (0, .46))
    over(pic, img(OUT / 'title_front.webp'), at['front'], (-3 * shift, 0))
    return pic


def phone(pic, w=2424, h=1080, bias=.5):
    """Fill the screen, cropping only top and bottom."""
    im = Image.fromarray((pic.clip(0, 1) * 255).astype(np.uint8))
    k = max(w / W, h / H)
    im = im.resize((round(W * k), round(H * k)), Image.LANCZOS)
    x, y = (im.width - w) // 2, round((im.height - h) * bias)
    return im.crop((x, y, x + w, y + h))


if __name__ == '__main__':
    a = sys.argv[1:]
    pic = title(int(a[1]) if len(a) > 1 else 0) if a[0] == 'title' else hideout([int(v) for v in a[1].split(',')], a[2])
    phone(pic).save(RAW / 'compose.png')
