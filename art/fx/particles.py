"""Particles: smoke, dust, splinters, sparks, splash, breath.

    $PY art/fx/particles.py [name ...]      writes art/sprites/fx/*, no Blender needed

Animations are `<name>#NN` frames with fps and loop in the sidecar. Each frame carries a dome of height, so the sun
and the lamps shade it; smoke is a grey, not a white. Sparks are emissive. Everything is centred on its pivot.
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from kit import Canvas, blur, disc, ellipse, fbm, finish, smoothstep  # noqa: E402


def solid(c, rgb):
    return np.broadcast_to(np.asarray(rgb, np.float32), c.shape + (3,)).copy()


def cloud(c, seed, r, soft=0.5, detail=0.5, centre=(0.0, 0.0)):
    """A billowy puff of radius r, 0..1 density."""
    n = fbm(c.shape, c.px * r * 0.7, 4, seed)
    d = np.hypot(c.x - centre[0], c.y - centre[1]) / max(r, 1e-4)
    d = d + (n - 0.5) * detail * 1.4
    return np.clip(1 - smoothstep(1 - soft, 1.0, d), 0, 1).astype(np.float32)


def smoke(frames=12):
    c = Canvas(1.6, 1.6, 64)
    for i in range(frames):
        t = i / (frames - 1)
        r = 0.15 + 0.6 * math.sqrt(t)
        a = cloud(c, 7, r, 0.7, 0.8, (0.08 * t, 0.0)) * max(1 - t, 0.05) ** 0.9 * 0.85
        a = np.maximum(a, cloud(c, 9, r * 0.6, 0.7, 0.8, (0.2 * t, -0.1 * t)) * max(1 - t, 0.05) ** 1.2 * 0.7)
        col = solid(c, (0.5, 0.49, 0.46)) * (0.75 + 0.4 * fbm(c.shape, 30, 3, 11 + i))[..., None]
        finish(f'fx/smoke#{i:02d}', c, col, a, blur(a, 4) * 0.5, 0.0 * a, extra={'fps': 14, 'loop': False}, quiet=True)
    print('fx/smoke:', frames)


def dust(frames=10):
    c = Canvas(1.0, 1.0, 64)
    for i in range(frames):
        t = i / (frames - 1)
        r = 0.08 + 0.34 * math.sqrt(t)
        a = cloud(c, 21, r, 0.75, 0.9) * max(1 - t, 0.05) ** 1.1 * 0.6
        col = solid(c, (0.52, 0.45, 0.35)) * (0.8 + 0.3 * fbm(c.shape, 20, 3, 31 + i))[..., None]
        finish(f'fx/dust#{i:02d}', c, col, a, blur(a, 3) * 0.3, 0.0 * a, extra={'fps': 16, 'loop': False}, quiet=True)
    print('fx/dust:', frames)


def splinter(i):
    rng = np.random.default_rng(700 + i)
    c = Canvas(0.2, 0.2, 128)
    cov = c.zeros()
    h = c.zeros()
    col = solid(c, (0.5, 0.4, 0.27))
    for k in range(3 + i % 2):
        a = rng.uniform(0, 6.28)
        l, w = rng.uniform(0.04, 0.09), rng.uniform(0.004, 0.009)
        x, y = rng.uniform(-0.05, 0.05), rng.uniform(-0.05, 0.05)
        ca, sa = math.cos(a), math.sin(a)
        u, v = (c.x - x) * ca + (c.y - y) * sa, -(c.x - x) * sa + (c.y - y) * ca
        taper = np.clip(1 - np.abs(u) / (l / 2), 0, 1)
        m = ((np.abs(v) < w * taper ** 0.5) & (np.abs(u) < l / 2)).astype(np.float32)
        cov = np.maximum(cov, m)
        h = np.maximum(h, m * w * 0.6)
        col = np.where(m[..., None] > 0, col * 0 + np.array([0.52, 0.42, 0.28]) * rng.uniform(0.8, 1.15), col)
    cov = blur(cov, 1.2)
    finish(f'fx/splinter_{i}', c, col, np.clip(cov, 0, 1), blur(h, 1.5), 0.1 * np.ones(c.shape, np.float32))


def spark(frames=6):
    c = Canvas(0.6, 0.6, 128)
    rng = np.random.default_rng(800)
    angs = rng.uniform(0, 2 * math.pi, 9)
    dist = rng.uniform(0.12, 0.28, 9)
    for i in range(frames):
        t = i / (frames - 1)
        a = c.zeros()
        for ang, d in zip(angs, dist):
            tip = d * (0.35 + 0.65 * t)
            tail = max(tip - 0.07 * (1 - 0.5 * t), 0.0)
            for s in np.linspace(tail, tip, 9):
                a = np.maximum(a, disc(c, s * math.cos(ang), s * math.sin(ang), 0.0035 * (0.4 + 0.6 * (s - tail) / max(tip - tail, 1e-3)), 0.0015))
        a = a * max(1 - t ** 2, 0.08)
        core = blur(a, 1.2)
        col = solid(c, (1.0, 0.72, 0.32)) * 0.8
        finish(f'fx/spark#{i:02d}', c, col, np.clip(core * 1.4, 0, 1), c.zeros(), 0.0 * a, emit=np.clip(core * 1.6, 0, 1),
               extra={'fps': 24, 'loop': False}, quiet=True)
    print('fx/spark:', frames)


def splash(frames=10):
    c = Canvas(1.2, 1.2, 64)
    rng = np.random.default_rng(900)
    n = 12
    angs = np.sort(rng.uniform(0, 2 * math.pi, n))
    spd = rng.uniform(0.7, 1.2, n)
    r = np.hypot(c.x, c.y)
    for i in range(frames):
        t = i / (frames - 1)
        ring_r = 0.08 + 0.42 * math.sqrt(t)
        ring = np.exp(-((r - ring_r) / (0.022 + 0.02 * t)) ** 2) * max(1 - t, 0.06) ** 0.8
        ring2 = np.exp(-((r - ring_r * 0.62) / 0.018) ** 2) * max(1 - t, 0.06) * 0.6
        drops = c.zeros()
        for ang, sp in zip(angs, spd):
            d = (0.06 + 0.38 * sp * math.sqrt(t))
            drops = np.maximum(drops, disc(c, d * math.cos(ang), d * math.sin(ang), 0.016 * (1 - t * 0.6), 0.003) * max(1 - t, 0.08) ** 0.6)
        core = disc(c, 0, 0, 0.16 * (1 - t) ** 0.5, 0.04) * (1 - t) * 0.8 + disc(c, 0, 0, 0.03, 0.01) * 0.05
        a = np.clip(ring * 0.75 + ring2 + drops * 0.85 + core, 0, 1)
        col = solid(c, (0.62, 0.7, 0.72))
        h = blur(ring * 0.012 + drops * 0.01 + core * 0.02, 1.5)
        finish(f'fx/splash#{i:02d}', c, col, a * 0.85, h, 0.95 * np.ones(c.shape, np.float32), extra={'fps': 18, 'loop': False}, quiet=True)
    print('fx/splash:', frames)


def breath(frames=10):
    """Cold breath: a small soft puff that rises from the mouth toward +x and thins out."""
    c = Canvas(0.7, 0.5, 64)
    for i in range(frames):
        t = i / (frames - 1)
        r = 0.05 + 0.13 * math.sqrt(t)
        a = cloud(c, 5, r, 0.8, 0.7, (-0.1 + 0.28 * t, 0.0)) * max(math.sin(math.pi * min(t * 1.05, 1.0)), 0.08) ** 0.8 * 0.5
        col = solid(c, (0.72, 0.76, 0.78))
        finish(f'fx/breath#{i:02d}', c, col, a, blur(a, 2) * 0.1, 0.0 * a, extra={'fps': 12, 'loop': False}, quiet=True)
    print('fx/breath:', frames)


if __name__ == '__main__':
    want = set(sys.argv[1:]) or {'smoke', 'dust', 'splinter', 'spark', 'splash', 'breath'}
    if 'smoke' in want:
        smoke()
    if 'dust' in want:
        dust()
    if 'splinter' in want:
        for k in range(4):
            splinter(k)
    if 'spark' in want:
        spark()
    if 'splash' in want:
        splash()
    if 'breath' in want:
        breath()
