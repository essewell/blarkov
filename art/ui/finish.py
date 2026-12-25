"""Grade the linear renders of art/ui/*.py and write the app's pictures. Run with the project's Python:

    $PY art/ui/finish.py title hideout          (no names: all)
    $PY art/ui/finish.py --look title/full      only a preview, to art-build/ui/look.png. a+b adds two renders
"""
import argparse
import json
from pathlib import Path

import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter, maximum_filter

ROOT = Path(__file__).resolve().parents[2]
RAW = ROOT / 'art-build/ui'
OUT = ROOT / 'app/src/main/assets/ui'


def load(name):
    return np.load(RAW / f'{name}.npy').astype(np.float32)


def blur(a, r):
    return gaussian_filter(a, (r, r, 0) if a.ndim == 3 else r, mode='nearest')


def bloom(c, amount=0.06, over=1.0, k=None):
    """Lens glow, so a flame reads as light and not as a sticker. k is pixels per 1/1080 of the picture height."""
    hot = np.clip(c - over, 0, 12)
    k = k or c.shape[0] / 1080
    return c + amount * (blur(hot, 6 * k) * 1.2 + blur(hot, 28 * k) + blur(hot, 90 * k) * 0.8)


def grade(c, exposure=1.0, sat=1.0, cold=0.012):
    """Art bible section 6: gentle filmic curve, blacks never below #0B0F10, slightly cold shadows. Linear in, sRGB out."""
    x = np.maximum(c * exposure, 0) * 0.62
    x = np.clip(x * (2.51 * x + 0.03) / (x * (2.43 * x + 0.59) + 0.14), 0, 1)
    y = (x * (0.2126, 0.7152, 0.0722)).sum(-1, keepdims=True)
    x = np.clip(y + (x - y) * sat, 1e-6, 1)
    s = np.where(x <= 0.0031308, x * 12.92, 1.055 * np.power(x, 1 / 2.4) - 0.055)
    lift = np.array([0x0B, 0x0F, 0x10]) / 255
    s = lift + s * (1 - lift)
    return np.clip(s + (1 - s) ** 6 * np.array([-cold * 0.4, cold * 0.2, cold]), 0, 1)


def save(img, path, quality=86):
    path.parent.mkdir(parents=True, exist_ok=True)
    a = np.round(np.clip(img, 0, 1) * 255).astype(np.uint8)
    extra = {'alpha_quality': 90} if a.shape[-1] == 4 else {}
    Image.fromarray(a).save(path, quality=quality, method=6, **extra)
    print(f'{path.relative_to(ROOT).as_posix()}: {a.shape[1]}x{a.shape[0]} {path.stat().st_size // 1024} KB')


TARGETS = {}


def target(fn):
    TARGETS[fn.__name__] = fn
    return fn


def changed(a, b, lo=.012, hi=.04, grow=5):
    """Soft mask of where two graded pictures differ, a little larger than the difference."""
    k = a.shape[0] / 1440
    d = np.abs(a - b).max(-1)
    d = np.clip((blur(d, 1.2 * k) - lo) / (hi - lo), 0, 1)
    d = maximum_filter(d, max(3, int(grow * 2 * k) | 1))
    return np.clip(blur(d, grow * .5 * k) * 1.25 - .06, 0, 1)


def cut(mask, step=8, floor=.02):
    """Bounding box of a mask as (x0, y0, x1, y1), on a grid so halved sizes stay whole."""
    ys, xs = np.where(mask > floor)
    h, w = mask.shape
    return max(xs.min() // step * step, 0), max(ys.min() // step * step, 0), min(-(-(xs.max() + 1) // step) * step, w), min(-(-(ys.max() + 1) // step) * step, h)


def layer(img, mask, path, quality=84):
    """Save a picture cut out by its mask. Returns where it goes, in 0..1 of the whole picture: x, y, w, h."""
    x0, y0, x1, y1 = cut(mask)
    save(np.dstack([img, mask])[y0:y1, x0:x1], path, quality)
    h, w = mask.shape
    return [round(v, 5) for v in (x0 / w, y0 / h, (x1 - x0) / w, (y1 - y0) / h)]


@target
def title():
    far, hall, front = (grade(bloom(load(f'title/{n}')[..., :3], .07), 1.0, .92) for n in ('far', 'hall', 'front'))
    save(far, OUT / 'title_far.webp', 84)
    at = {'hall': layer(hall, changed(hall, far), OUT / 'title_hall.webp'), 'front': layer(front, changed(front, hall), OUT / 'title_front.webp', 86)}
    # mist: long soft banks that repeat sideways, white with alpha so the app can tint it
    w, h = 1024, 224
    rng = np.random.default_rng(7)
    f = np.fft.fft2(rng.normal(size=(h, w)))
    fy, fx = np.fft.fftfreq(h)[:, None] * h, np.fft.fftfreq(w)[None] * w
    n = np.fft.ifft2(f / (1 + (fx / 2.2) ** 2 + (fy / 3.0) ** 2) ** 1.15).real
    n = (n - n.min()) / (n.max() - n.min())
    y = np.linspace(0, 1, h)[:, None]
    a = np.clip((n - .3) * 1.7, 0, 1) * np.sin(np.pi * y) ** 1.6
    save(np.dstack([np.ones((h, w, 3)), a]), OUT / 'mist.webp', 80)
    (OUT / 'title.json').write_text(json.dumps(at, indent=1))


@target
def windows():
    rng = np.random.default_rng(3)
    for mood in ('lowtide', 'rain', 'fret', 'lastlight', 'deadwater'):
        im = grade(bloom(load(f'windows/{mood}')[..., :3]), 1.0, .9)
        if mood == 'rain':                                                      # streaks and drops on the pane
            h, w = im.shape[:2]
            pane = np.zeros((h, w))
            for _ in range(70):
                x, y, ln = rng.uniform(0, w), rng.uniform(-60, h), rng.uniform(20, 170)
                for t in np.arange(0, ln):
                    xx = int(x + np.sin(t * .09 + x) * 1.6)
                    if 0 <= int(y + t) < h and 0 <= xx < w:
                        pane[int(y + t), xx] = .35 + .65 * t / ln
            for _ in range(420):
                pane[rng.integers(0, h), rng.integers(0, w)] = 1.6
            pane = blur(pane, 1.3)
            gy, gx = np.gradient(blur(pane, .8))
            yy, xx = np.mgrid[0:h, 0:w]
            im = im[np.clip(yy + gy * 160, 0, h - 1).astype(int), np.clip(xx + gx * 160, 0, w - 1).astype(int)]
            im = np.clip(im + (pane * .16 - np.clip(gy, 0, 1) * .5)[..., None], 0, 1)
        save(im, OUT / f'window_{mood}.webp', 82)


@target
def hideout():
    """room.webp, <station><level>.webp by lamp light, and the same names with _w: what the window adds (draw with
    BlendMode.Plus, tinted by the mood). The panes are holes. hideout.json says where everything goes."""
    meta = json.loads((RAW / 'hideout/meta.json').read_text())

    def lit(name, k=None):
        a, b = load(f'hideout/{name}_lamp'), load(f'hideout/{name}_window')
        lamp = grade(bloom(a[..., :3], k=k), 1.05, .88)
        both = grade(bloom(a[..., :3] + b[..., :3], k=k), 1.05, .88)
        return lamp, np.clip(both - lamp, 0, 1), np.clip(a[..., 3], 0, 1)

    lamp, win, alpha = lit('room')
    h, w = alpha.shape
    save(np.dstack([lamp, alpha]), OUT / 'hideout/room.webp', 84)
    save(win * alpha[..., None], OUT / 'hideout/room_w.webp', 76)
    at = {}
    for n, (x0, y0, x1, y1) in meta['area'].items():
        for lv in (1, 2, 3):
            l2, w2, a2 = lit(f'{n}{lv}', h / 1080)
            ph, pw = a2.shape
            ox, oy = round(x0 * w), round(y0 * h)
            ox, oy = min(ox, w - pw), min(oy, h - ph)
            box = np.s_[oy:oy + ph, ox:ox + pw]
            m = np.maximum(changed(l2, lamp[box]), changed(w2, win[box]))
            edge = np.minimum.reduce([np.minimum(np.arange(pw) + (0 if ox else 99), np.arange(pw)[::-1] + (0 if ox + pw < w else 99))[None].repeat(ph, 0),
                                      np.minimum(np.arange(ph) + (0 if oy else 99), np.arange(ph)[::-1] + (0 if oy + ph < h else 99))[:, None].repeat(pw, 1)])
            m = m * np.clip(edge / 24, 0, 1)
            m = m * np.where(alpha[box] < .9, np.maximum(a2, 0), 1)
            x, y, cw, ch = layer(l2, m, OUT / f'hideout/{n}{lv}.webp')
            bx = cut(m)
            save(np.dstack([w2, m])[bx[1]:bx[3], bx[0]:bx[2]], OUT / f'hideout/{n}{lv}_w.webp', 72)
            at[f'{n}{lv}'] = [round(v, 5) for v in ((ox + x * pw) / w, (oy + y * ph) / h, cw * pw / w, ch * ph / h)]
    wx0, wy0, wx1, wy1 = meta['window']
    (OUT / 'hideout/hideout.json').write_text(json.dumps({
        'size': [w, h], 'window': [wx0, wy0, round(wx1 - wx0, 4), round(wy1 - wy0, 4)], 'lamp': meta['lamp'], 'anchor': meta['anchor'], 'at': at}, indent=1))


if __name__ == '__main__':
    p = argparse.ArgumentParser()
    p.add_argument('names', nargs='*')
    p.add_argument('--look')
    p.add_argument('--exposure', type=float, default=1.0)
    p.add_argument('-o', default=str(RAW / 'look.png'))
    o = p.parse_args()
    if o.look:
        im = sum(load(n) for n in o.look.split('+'))[..., :3]
        Image.fromarray((grade(bloom(im), o.exposure) * 255).astype(np.uint8)).save(o.o)
    else:
        for n in o.names or TARGETS:
            TARGETS[n]()
