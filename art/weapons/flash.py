"""Muzzle flashes: fx/flash_<class>_<0..2>, four classes, three each. Pure numpy, no Blender.

    $PY art/weapons/flash.py [pistol rifle shotgun long]

pistol  Tern and Adder    rifle  Harrier, Kestrel and Boar    shotgun  Rook-12    long  Heron
Facing east with the pivot ON the muzzle, so the renderer puts it at the `muzzle` anchor and turns it with the aim.
The picture is the flash itself: hot white core, yellow body, orange rim, with the Lamp warmth. The surface sprite's
alpha is the emissive (1 in the core, less at the rim), the normal is flat. It is meant to be drawn additively, for a
frame or three, and to light the ground as a point light of Lamp colour: the pictures carry no light of their own.
"""
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
OUT = Path(__import__('os').environ.get('ART_OUT') or ROOT / 'art' / 'sprites')
PPT = 128

# lobes: (angle in degrees from the muzzle direction, length in tiles, half width in degrees, strength)
CLASSES = {
    'pistol': dict(core=0.020, lobes=[(0, 0.150, 22, 1), (0, 0.075, 55, 1), (62, 0.060, 20, 1), (-62, 0.060, 20, 1), (180, 0.022, 50, 1)], spikes=5),
    'rifle': dict(core=0.026, lobes=[(0, 0.300, 11, 1), (0, 0.130, 40, 1), (90, 0.095, 17, 1), (-90, 0.095, 17, 1), (38, 0.110, 14, 1),
                                      (-38, 0.110, 14, 1), (180, 0.030, 40, 1)], spikes=6),
    'shotgun': dict(core=0.036, lobes=[(0, 0.360, 27, 1), (0, 0.200, 55, 1), (50, 0.200, 22, 1), (-50, 0.200, 22, 1), (95, 0.100, 24, 1),
                                        (-95, 0.100, 24, 1), (180, 0.050, 50, 1)], spikes=9),
    'long': dict(core=0.030, lobes=[(0, 0.480, 7, 1), (0, 0.200, 30, 1), (90, 0.215, 13, 1), (-90, 0.215, 13, 1), (122, 0.105, 12, 1),
                                     (-122, 0.105, 12, 1), (180, 0.034, 40, 1)], spikes=4),
}
HOT, MID, RIM = np.array([1.0, 0.97, 0.80]), np.array([1.0, 0.74, 0.34]), np.array([0.93, 0.42, 0.14])   # Lamp #FFB765 sits in MID


def radius(theta, cls, rng, k):
    """How far the flash reaches in each direction. Each variant (k) wobbles the lengths and the ragged edge differently."""
    c = CLASSES[cls]
    r = np.zeros_like(theta)
    for ang, ln, w, s in c['lobes']:
        ln *= 1 + 0.16 * (rng.random() - 0.5) * 2
        d = (theta - np.radians(ang) + np.pi) % (2 * np.pi) - np.pi
        r = np.maximum(r, ln * s * np.exp(-(d / np.radians(w)) ** 2))
    for _ in range(c['spikes']):                                              # thin tongues the edge throws out
        a = rng.uniform(-1.75, 1.75)
        d = (theta - a + np.pi) % (2 * np.pi) - np.pi
        ln = c['lobes'][0][1] * rng.uniform(0.35, 0.7) * np.cos(a * 0.55) ** 2
        r = np.maximum(r, ln * np.exp(-(d / np.radians(rng.uniform(5, 10))) ** 2))
    ragged = sum(rng.uniform(0.04, 0.11) / n * np.cos(n * theta + rng.uniform(0, 6.3)) for n in range(2, 12))
    return r * (1 + ragged) + c['core']


def make(cls, k):
    rng = np.random.default_rng(hash((cls, k)) % 2 ** 32 if False else sum(map(ord, cls)) * 7 + k * 101)
    c = CLASSES[cls]
    reach = max(l for _, l, _, _ in c['lobes']) * 1.25
    pad = 4
    n = int(reach * PPT) + pad
    xs = np.arange(-n, n + 1) / PPT
    X, Y = np.meshgrid(xs, xs)
    theta, rr = np.arctan2(Y, X), np.hypot(X, Y)
    R = radius(theta, cls, rng, k)
    t = np.clip(1 - rr / np.maximum(R, 1e-4), 0, 1)                       # 1 at the muzzle, 0 at the edge
    I = t ** 0.55
    I = np.maximum(I, np.clip(1 - rr / (c['core'] * 2.2), 0, 1) ** 1.5)    # a round hot core on the muzzle
    base = RIM + (MID - RIM) * (np.clip(I * 1.1, 0, 1) ** 1.6)[..., None]
    hot = (np.clip(t * 1.35, 0, 1) ** 2.2)[..., None]                    # white where the gas is thickest
    col = base + (HOT - base) * hot
    a = np.clip(I * 2.6, 0, 1) ** 0.8
    emissive = np.clip(0.25 + I * 0.95, 0, 1) * (a > 0.02)
    alb = np.dstack([col, a])
    surf = np.dstack([np.full_like(a, 128 / 255), np.full_like(a, 128 / 255), np.zeros_like(a), emissive * (a > 0.02) * np.clip(a * 3, 0, 1)])
    surf[a <= 0.004] = (128 / 255, 128 / 255, 0, 0)
    ys, xs_ = np.nonzero(a > 0.012)
    y0, y1, x0, x1 = max(ys.min() - 1, 0), ys.max() + 2, max(xs_.min() - 1, 0), xs_.max() + 2
    alb, surf = alb[y0:y1, x0:x1], surf[y0:y1, x0:x1]
    name = f'fx/flash_{cls}_{k}'
    side = {'name': name, 'w': alb.shape[1], 'h': alb.shape[0], 'px': float(n - x0), 'py': float(n - y0), 'ppt': PPT, 'height': 0.0, 'anchors': {}}
    return name, alb, surf, side


def save(name, alb, surf, side):
    for suffix, img in (('a', alb), ('s', surf)):
        p = OUT / f'{name}.{suffix}.png'
        p.parent.mkdir(parents=True, exist_ok=True)
        Image.fromarray(np.round(np.clip(img, 0, 1) * 255).astype(np.uint8), 'RGBA').save(p, optimize=True)
    (OUT / f'{name}.json').write_text(json.dumps(side, indent=1) + '\n', newline='\n')
    print(f'sprite {name}: {side["w"]}x{side["h"]} pivot {side["px"]:g},{side["py"]:g}')


if __name__ == '__main__':
    for cls in sys.argv[1:] or CLASSES:
        for k in range(3):
            save(*make(cls, k))
