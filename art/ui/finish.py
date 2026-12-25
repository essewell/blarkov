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
    at = {'hall': layer(hall, changed(hall, far), OUT / 'title_hall.webp'), 'front': layer(front, changed(front, hall, .02, .05, 1.6), OUT / 'title_front.webp', 86)}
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
def traders():
    for n in ('gravik', 'mira', 'broker'):
        c = load(f'traders/{n}')[..., :3]
        if n == 'broker':                                                       # his wall falls away into the dark, he does not
            y, x = np.mgrid[0:c.shape[0], 0:c.shape[1]] / np.array(c.shape[:2])[:, None, None]
            c = c * (.16 + .84 * np.clip((y - .02) / .5, 0, 1) ** 1.3)[..., None]
        im = grade(bloom(c), 1.1, .9)
        save(im, OUT / f'trader_{n}.webp', 86)


@target
def hideout():
    """room.webp, <station><level>.webp by lamp light, and the same names with _w: what the window adds (draw with
    BlendMode.Plus, tinted by the mood). fire<level>.webp is the stove's light, also added. The panes are holes. hideout.json says where everything goes."""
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
    x0, y0, x1, y1 = meta['glow']
    for lv in (1, 2, 3):
        a, b = load(f'hideout/fire{lv}_lamp')[..., :3], load(f'hideout/fire{lv}_fire')[..., :3]
        f = np.clip(grade(bloom(a + b, k=h / 1080), 1.05, .88) - grade(bloom(a, k=h / 1080), 1.05, .88), 0, 1)
        ph, pw = f.shape[:2]
        f = f * np.clip(np.arange(pw)[::-1] / (pw * .2), 0, 1)[None, :, None] * np.clip(np.arange(ph) / 60, 0, 1)[:, None, None]
        save(f, OUT / f'hideout/fire{lv}.webp', 76)
        at[f'fire{lv}'] = [x0, y0, round(pw / w, 5), round(ph / h, 5)]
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


@target
def wordmark():
    c = load('sign/wordmark')
    a = c[..., 3:].clip(0, 1)
    save(np.dstack([grade(c[..., :3] / np.maximum(a, 1e-3), 1.0, .92), a]), OUT / 'wordmark.webp', 88)


@target
def icon():
    """Adaptive launcher icon, 108 dp at 4x. The background is the dark with a warm glow in it; the foreground is the lamp and
    the water, so they never slide apart when a launcher moves the layers."""
    n, up = 432, 2
    N = n * up
    y, x = np.mgrid[0:N, 0:N] / N
    c = load('sign/lamp')
    a = c[..., 3].clip(0, 1)
    rgb = grade(bloom(c[..., :3] / np.maximum(a, 1e-3)[..., None], .05, 1.6), 1.15, 1.0)
    lamp = Image.fromarray(np.round(np.dstack([rgb, a]) * 255).astype(np.uint8))
    size = round(N * .80)                                                                       # the lamp fills the 66 dp safe circle
    lamp = np.asarray(lamp.resize((size, size), Image.LANCZOS), np.float32) / 255
    art = np.zeros((N, N, 4), np.float32)
    ox, oy = (N - size) // 2, round(N * .09)
    art[oy:oy + size, ox:ox + size] = lamp
    level = .605 + .011 * np.sin(x * 2 * np.pi * 2.1 + .6)
    under = np.clip((y - level) * N / 1.5, 0, 1)[..., None]
    # below the line everything is bent a little, greener and darker
    depth = np.clip((y - level) / (1 - level), 0, 1)
    xs = np.clip(np.arange(N)[None] + np.round(2.5 * np.sin(y * 2 * np.pi * 13) * up).astype(int), 0, N - 1)
    bent = art[np.arange(N)[:, None], xs]
    water = np.array([0x27, 0x72, 0x62]) / 255
    deep = np.array([0x0D, 0x33, 0x2E]) / 255
    body = water * (1 - depth[..., None]) + deep * depth[..., None]
    shine = np.exp(-((x - .5) / .16) ** 2) * np.exp(-depth * 2.6) * (.55 + .45 * np.sin(y * 2 * np.pi * 30 + 2 * np.sin(x * 40)))
    body = body + shine[..., None] * np.array([1, .66, .3]) * .42
    k = bent[..., 3:] * .62
    low = body * (1 - k) + bent[..., :3] * np.array([.62, .84, .66]) * k
    out = np.where(under > 0, low * under + art[..., :3] * (1 - under), art[..., :3])
    alpha = np.maximum(art[..., 3:] * (1 - under), under)
    line = np.exp(-(((y - level) * N - 2 * up) / (2.1 * up)) ** 2)[..., None]                    # the waterline itself, brightest by the lamp
    glow = (.45 + .55 * np.exp(-((x - .5) / .22) ** 2))[..., None]
    out = out * (1 - line * glow) + np.array([0xF4, 0xDF, 0xB4]) / 255 * line * glow
    alpha = np.maximum(alpha, line * glow)
    fg = np.dstack([out, alpha])
    r = np.hypot(x - .5, y - .43)
    halo = np.exp(-(r / .17) ** 2)[..., None] * .75 + np.exp(-(r / .33) ** 2)[..., None] * .20
    bg = np.array([0x12, 0x2A, 0x2E]) / 255 * (1 - .35 * y[..., None]) + halo * np.array([1, .55, .2]) * .7
    res = ROOT / 'app/src/main/res/mipmap-xxxhdpi'
    small = lambda im: im.reshape(n, up, n, up, -1).mean((1, 3))
    premul = small(np.dstack([fg[..., :3] * fg[..., 3:], fg[..., 3:]]))
    fg = np.dstack([premul[..., :3] / np.maximum(premul[..., 3:], 1e-3), premul[..., 3:]])
    bg = small(bg)
    save(fg, res / 'ic_launcher_foreground.webp', 94)
    save(bg, res / 'ic_launcher_background.webp', 92)
    # what launchers make of it: circle, rounded square, then 48 dp and smaller at the size they are seen
    flat = bg * (1 - fg[..., 3:]) + fg[..., :3] * fg[..., 3:]
    view = Image.fromarray((flat[72:360, 72:360] * 255).clip(0, 255).astype(np.uint8))
    sheet = Image.new('RGB', (1010, 320), (200, 204, 206))
    yy, xx = np.mgrid[0:288, 0:288] - 143.5
    for i, m in enumerate((np.hypot(xx, yy) < 144, (np.abs(xx / 144) ** 5 + np.abs(yy / 144) ** 5) < 1)):
        m = Image.fromarray((m * 255).astype(np.uint8))
        sheet.paste(view, (16 + i * 304, 16), m)
        for k, px in enumerate((126, 72, 48)):                                                  # 48 dp on the phone, a settings row, a notification
            sheet.paste(view.resize((px, px), Image.LANCZOS), (630 + k * 140, 16 + i * 150), m.resize((px, px), Image.LANCZOS))
    sheet.save(RAW / 'icon.png')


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
