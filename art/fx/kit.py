"""Painting kit for decals and particles. Pure numpy, scipy and Pillow: no Blender, so a whole set takes seconds.

Everything is painted at SS times the final size, then reduced, so edges are clean and a normal map made from a
height field is smooth. A sprite is described by arrays shaped (H, W): sRGB colour, alpha, height in metres, gloss
and emissive. `finish` turns them into the pair of images and the sidecar of docs/ARCHITECTURE.md ("Sprite atlas format"):
albedo is straight alpha, surface is R = normal x, G = normal y (image y runs down), B = gloss, A = emissive.

Decals lie on the ground and are drawn facing east, the game turns them. Particles are lit from their height field too,
so smoke and dust take the colour of the sky and of a lamp.
"""
import json
import math
from pathlib import Path

import numpy as np
from PIL import Image
from scipy import ndimage

ROOT = Path(__file__).resolve().parents[2]
SPRITES = ROOT / 'art' / 'sprites'
SS = 4


class Canvas:
    """A w x h metre rectangle at ppt pixels per metre (times SS). x, y are metres from the middle, y DOWN like the image."""

    def __init__(self, w, h, ppt):
        self.ppt = ppt
        self.W, self.H = round(w * ppt) * SS, round(h * ppt) * SS
        self.px = ppt * SS
        yy, xx = np.mgrid[0:self.H, 0:self.W]
        self.x = (xx + 0.5 - self.W / 2) / self.px
        self.y = (yy + 0.5 - self.H / 2) / self.px
        self.shape = (self.H, self.W)

    def zeros(self):
        return np.zeros(self.shape, np.float32)

    def blank(self):
        """colour, alpha, height, gloss, emissive"""
        return np.zeros(self.shape + (3,), np.float32), self.zeros(), self.zeros(), self.zeros(), self.zeros()


def smoothstep(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def fbm(shape, scale, octaves=4, seed=0, rough=0.5):
    """Value noise, 0..1. scale is the size of the biggest feature in pixels."""
    rng = np.random.default_rng(seed)
    H, W = shape
    out, amp, tot = np.zeros(shape, np.float32), 1.0, 0.0
    for o in range(octaves):
        step = max(2.0, scale / 2 ** o)
        gh, gw = int(H / step) + 4, int(W / step) + 4
        g = rng.random((gh, gw)).astype(np.float32)
        yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
        z = ndimage.map_coordinates(g, [yy / step + 1, xx / step + 1], order=3, mode='nearest')
        out += z * amp
        tot += amp
        amp *= rough
    return np.clip(out / tot, 0, 1)


def blur(a, sigma):
    return ndimage.gaussian_filter(a, sigma)


def disc(c, cx, cy, r, soft=0.003):
    """Soft disc as a 0..1 mask."""
    d = np.hypot(c.x - cx, c.y - cy)
    return 1 - smoothstep(r - soft, r + soft, d)


def ellipse(c, cx, cy, rx, ry, ang, soft=0.003):
    ca, sa = math.cos(ang), math.sin(ang)
    u = ((c.x - cx) * ca + (c.y - cy) * sa) / rx
    v = (-(c.x - cx) * sa + (c.y - cy) * ca) / ry
    d = np.hypot(u, v)
    return 1 - smoothstep(1 - soft / min(rx, ry), 1 + soft / min(rx, ry), d)


def over(color, alpha, new_color, new_alpha):
    """Paint new_color with new_alpha over (color, alpha). Straight alpha throughout."""
    a = new_alpha + alpha * (1 - new_alpha)
    k = np.where(a > 1e-5, new_alpha / np.maximum(a, 1e-5), 0)[..., None]
    return color * (1 - k) + new_color * k, a


def _down(a):
    """Box filter reduction by SS on the first two axes."""
    H, W = a.shape[:2]
    return a.reshape(H // SS, SS, W // SS, SS, *a.shape[2:]).mean((1, 3))


def finish(name, c, color, alpha, height, gloss, emit=None, height_m=0.0, bump=1.0, anchors=None, extra=None, out=SPRITES, quiet=False):
    """Write <name>.a.png, <name>.s.png and <name>.json. height is in metres, only its slope matters."""
    emit = np.zeros_like(alpha) if emit is None else emit
    gy, gx = np.gradient(height * bump, 1 / c.px)
    n = np.stack([-gx, -gy, np.ones_like(gx)], -1)
    n /= np.linalg.norm(n, axis=-1, keepdims=True)
    a = np.clip(alpha, 0, 1)
    w = _down(a)
    wd = np.maximum(w, 1e-6)[..., None]
    col = _down(color * a[..., None]) / wd
    nxy = _down(n[..., :2] * a[..., None]) / wd
    gl = (_down(gloss * a) / wd[..., 0])[..., None]
    em = (_down(emit * a) / wd[..., 0])[..., None]
    A = np.concatenate([np.clip(col, 0, 1), w[..., None]], -1)
    S = np.concatenate([np.clip(nxy * 127 + 128, 0, 255) / 255, np.clip(gl, 0, 1), np.clip(em, 0, 1)], -1)
    S = np.where(w[..., None] > 1e-3, S, np.array([128 / 255, 128 / 255, 0, 0]))
    on = np.argwhere(w > 1 / 255)
    if not len(on):
        raise ValueError(f'{name}: empty')
    (y0, x0), (y1, x1) = np.maximum(on.min(0) - 1, 0), on.max(0) + 2
    A, S = A[y0:y1, x0:x1], S[y0:y1, x0:x1]
    h, wd_ = A.shape[:2]
    side = {'name': name, 'w': int(wd_), 'h': int(h), 'px': float(c.W // SS / 2 - x0), 'py': float(c.H // SS / 2 - y0),
            'ppt': c.ppt, 'height': height_m, 'anchors': {k: list(v) for k, v in (anchors or {}).items()}, **(extra or {})}
    base = Path(out) / name
    base.parent.mkdir(parents=True, exist_ok=True)
    for suffix, img in ((base.name + '.a.png', A), (base.name + '.s.png', S)):
        Image.fromarray(np.round(img * 255).astype(np.uint8), 'RGBA').save(base.with_name(suffix), optimize=True)
    base.with_name(base.name + '.json').write_text(json.dumps(side, indent=1) + '\n', newline='\n')
    if not quiet:
        print(f'{name}: {wd_}x{h}')
    return side


def anim(name, frames, draw, fps=12, loop=False, **kw):
    """Write name#00, name#01...  draw(i, t) -> arrays for `finish` as a tuple (canvas, color, alpha, height, gloss, emit)."""
    for i in range(frames):
        c, *arrs = draw(i, i / max(1, frames - 1))
        finish(f'{name}#{i:02d}', c, *arrs, extra={'fps': fps, 'loop': loop}, **kw)
