"""Crop the slab edges, cross-blend so the texture tiles, and write webp into the app's drawables."""
import sys
from pathlib import Path
import numpy as np
from PIL import Image

here = Path(__file__).resolve().parent
res = here.parents[1] / 'app/src/main/res/drawable-nodpi'
res.mkdir(parents=True, exist_ok=True)


def flatten(a, gain):
    from scipy.ndimage import gaussian_filter
    lo = gaussian_filter(a, (a.shape[0] / 8, a.shape[1] / 8, 0), mode='reflect')
    return a.mean((0, 1)) + (a - lo) * gain


def tileable(a):
    h, w = a.shape[:2]
    wx = np.sin(np.linspace(0, np.pi, w)) ** 2
    wy = np.sin(np.linspace(0, np.pi, h)) ** 2
    m = (wy[:, None] * wx[None, :])[..., None]
    return a * m + np.roll(a, (h // 2, w // 2), (0, 1)) * (1 - m)


GAIN = {'enamel': 3.0, 'steel': 2.2, 'brass': 1.0, 'oxide': 3.0}
for n in ('enamel', 'steel', 'brass', 'oxide'):
    im = np.asarray(Image.open(here / 'raw' / f'{n}.png').convert('RGB'), dtype=np.float32)
    h = im.shape[0]
    c = int(h * 0.1)
    im = im[c:h - c, c:h - c]
    im = flatten(im, GAIN[n])
    out = tileable(im).clip(0, 255).astype(np.uint8)
    Image.fromarray(out).save(here / f'{n}.png')
    Image.fromarray(out).save(res / f'ui_{n}.webp', quality=92)
Image.open(here / 'raw' / 'fixing.png').save(res / 'ui_fixing.webp', quality=95, lossless=True)
