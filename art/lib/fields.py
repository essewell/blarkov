"""Noise and masks in numpy, so the mesh, the scatter and the shader can agree on where things are."""
import math

import bpy
import numpy as np


def _lattice(ix, iy, seed):
    h = (ix.astype(np.int64) * 374761393 + iy.astype(np.int64) * 668265263 + int(seed) * 1442695041) & 0xFFFFFFFF
    h = ((h ^ (h >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((h ^ (h >> 16)) & 0xFFFFFFFF) / 4294967295.0


def noise(x, y, scale=1.0, octaves=4, seed=0, rough=0.5):
    """Fractal value noise, 0..1. x and y are arrays in metres, scale is features per metre."""
    x, y = np.asarray(x, float) * scale, np.asarray(y, float) * scale
    total, amp, norm = 0.0, 1.0, 0.0
    for o in range(octaves):
        ix, iy = np.floor(x), np.floor(y)
        fx, fy = x - ix, y - iy
        fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
        s = seed + o * 101
        a, b = _lattice(ix, iy, s), _lattice(ix + 1, iy, s)
        c, d = _lattice(ix, iy + 1, s), _lattice(ix + 1, iy + 1, s)
        total = total + amp * ((a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy)
        norm += amp
        amp *= rough
        x, y = x * 2.03 + 5.3, y * 2.03 + 1.7
    return total / norm


def smooth(x, lo, hi):
    """Smoothstep. lo may be larger than hi to invert it."""
    t = np.clip((np.asarray(x, float) - lo) / (hi - lo), 0, 1)
    return t * t * (3 - 2 * t)


class Mask:
    """A 0..1 field over a rectangle, usable from numpy (mask(x, y)) and from a shader (mask.node(g)).

    fn takes arrays x, y in world metres. bounds is (x0, y0, x1, y1).
    """

    def __init__(self, name, fn, bounds, ppm=32):
        self.fn, self.bounds = fn, bounds
        x0, y0, x1, y1 = bounds
        w, h = max(2, round((x1 - x0) * ppm)), max(2, round((y1 - y0) * ppm))
        x = x0 + (np.arange(w) + 0.5) / w * (x1 - x0)
        y = y0 + (np.arange(h) + 0.5) / h * (y1 - y0)
        v = np.clip(fn(*np.meshgrid(x, y)), 0, 1).astype(np.float32)
        self.img = bpy.data.images.new(name, w, h, float_buffer=True, is_data=True)
        px = np.ones((h, w, 4), np.float32)
        px[..., :3] = v[..., None]
        self.img.pixels.foreach_set(px.ravel())
        self.img.pack()

    def __call__(self, x, y):
        return np.clip(self.fn(x, y), 0, 1)

    def at(self, g, x=0.0, y=0.0, turn=0.0):
        """Float socket with the mask laid on the top view of the material's own space, centred at (x, y), turned
        by degrees. 0 outside the bounds. For lettering and painted marks."""
        c, s = math.cos(math.radians(turn)), math.sin(math.radians(turn))
        dx, dy = g.local.x - x, g.local.y - y
        return self._sample(g, g.vec(dx * c + dy * s, dy * c - dx * s))

    def _sample(self, g, p):
        x0, y0, x1, y1 = self.bounds
        return g.image(self.img, (p - (x0, y0, 0.0)) / (x1 - x0, y1 - y0, 1.0))

    def node(self, g, ragged=0.0):
        """Float socket in world space, whatever space the material uses. ragged adds fine broken edges."""
        v = self._sample(g, g.world)
        return (v + (g.noise(g.p, 14, 5, 0.65) - 0.5) * ragged).clamp() if ragged else v


# Authority stencil letters: strokes 'x1y1x2y2' on a grid 4 wide and 6 tall, y up.
_STENCIL = {
    'A': '0004 0416 1636 3644 4440 1333', 'B': '0006 0636 3645 4544 0333 4241 4130 3000',
    'C': '4536 3616 1605 0501 0110 1030 3041', 'D': '0006 0626 2644 4442 4220 2000', 'E': '0006 0646 0333 0040',
    'F': '0006 0646 0333', 'G': '4536 3616 1605 0501 0110 1030 3042 4222', 'H': '0006 4046 0343', 'I': '2026',
    'J': '4641 4130 3010 1001', 'K': '0006 0346 1440', 'L': '0006 0040', 'M': '0006 0623 2346 4640',
    'N': '0006 0640 4046', 'O': '0501 0110 1030 3041 4145 4536 3616 1605', 'P': '0006 0636 3645 4544 4433 3303',
    'Q': '0501 0110 1030 3041 4145 4536 3616 1605 2240', 'R': '0006 0636 3645 4544 4433 3303 2340',
    'S': '4536 3616 1605 0504 0442 4241 4130 3010 1001', 'T': '2026 0646', 'U': '0601 0110 1030 3041 4146',
    'V': '0620 2046', 'W': '0610 1024 2430 3046', 'X': '0046 0640', 'Y': '0623 2346 2320', 'Z': '0646 4600 0040',
    '0': '0501 0110 1030 3041 4145 4536 3616 1605', '1': '0526 2620', '2': '0516 1636 3645 4544 4400 0040',
    '3': '0646 4623 2333 3342 4241 4130 3010 1001', '4': '3036 3602 0242', '5': '4606 0603 0333 3342 4241 4130 3000',
    '6': '3616 1604 0401 0110 1030 3041 4142 4233 3303', '7': '0646 4610',
    '8': '1636 3645 4544 4433 3313 1304 0405 0516 1302 0201 0110 1030 3041 4142 4233',
    '9': '1030 3042 4245 4536 3616 1605 0504 0413 1343', '-': '0333', '.': '1010', '/': '0046', ' ': '',
}


def lettering(text, size, bridge=0.3, weight=0.42):
    """Stencil text as a function for Mask: letters size metres tall, centred on (0, 0), reading along +x.
    bridge is the gap where the stencil holds together, in grid units."""
    text = text.upper()
    unknown = sorted(set(text) - set(_STENCIL))
    if unknown:
        raise ValueError(f'no stencil letter for {unknown}')
    unit, step = size / 6, 5.7
    left = -(len(text) * step - 1.7) / 2

    def fn(x, y):
        px, py = np.asarray(x, float) / unit, np.asarray(y, float) / unit + 3
        best = np.full(np.broadcast(px, py).shape, 9.0)
        for i, ch in enumerate(text):
            for s in _STENCIL[ch].split():
                a, b = np.array([int(s[0]), int(s[1])], float), np.array([int(s[2]), int(s[3])], float)
                a[0] += left + i * step
                b[0] += left + i * step
                d = b - a
                n = np.linalg.norm(d)
                cut = bridge / n if n > 2.5 else 0.0                 # only long strokes are bridged, in the middle
                t = np.clip(((px - a[0]) * d[0] + (py - a[1]) * d[1]) / max(n * n, 1e-9), 0, 1)
                q = np.hypot(px - a[0] - t * d[0], py - a[1] - t * d[1])
                if cut:
                    q = np.where(np.abs(t - 0.5) < cut / 2, 9.0, q)
                best = np.minimum(best, q)
        return smooth(best, weight + 0.12, weight - 0.12)
    return fn


def label(text, size):
    """A ready Mask with stencil text, and the material snippet to use it in object space:

        art = fields.label('R.A. 14', 0.12)
        chalk = art.at(g, x, y, turn)      # 0..1 paint, in the object's own top view
    """
    w = (len(text) * 5.7 + 2) * size / 6
    return Mask('label', lettering(text, size), (-w / 2, -size * 0.75, w / 2, size * 0.75), ppm=max(64, 60 / size))
