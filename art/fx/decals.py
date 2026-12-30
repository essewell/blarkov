"""Ground decals: blood, pools, casings, scorch, bullet holes per surface, boot prints wet and muddy.

    $PY art/fx/decals.py [name ...]        writes art/sprites/decal/*, no Blender needed

All lie flat and face east (a print's toe points +x), the game turns them. Heights are in metres and only make the
normals. Albedo stays inside the art bible's 12 to 80 percent brightness.
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import kit  # noqa: E402
from kit import Canvas, blur, disc, ellipse, fbm, finish, over, smoothstep  # noqa: E402

BLOOD = np.array([0.36, 0.045, 0.05], np.float32)
BLOOD_DRY = np.array([0.2, 0.05, 0.045], np.float32)
BRASS = np.array([0.55, 0.45, 0.2], np.float32)
SOOT = np.array([0.1, 0.1, 0.095], np.float32)
MUD = np.array([0.26, 0.19, 0.13], np.float32)
WET = np.array([0.1, 0.11, 0.11], np.float32)


def solid(c, rgb):
    return np.broadcast_to(np.asarray(rgb, np.float32), c.shape + (3,)).copy()


def blob_field(c, rng, centre, r, n, spread, rmin, rmax):
    """Union of n round drops scattered around centre. Returns coverage 0..1."""
    cov = c.zeros()
    for _ in range(n):
        a = rng.uniform(0, 2 * math.pi)
        d = abs(rng.normal(0, spread))
        rr = rng.uniform(rmin, rmax) * (1 - min(d / (spread * 3), 0.8))
        cov = np.maximum(cov, disc(c, centre[0] + d * math.cos(a), centre[1] + d * math.sin(a), rr, 0.002))
    return cov


def blood(i):
    rng = np.random.default_rng(100 + i)
    c = Canvas(0.7, 0.7, 64)
    ang = rng.uniform(0, 2 * math.pi)
    cov = blob_field(c, rng, (0, 0), 0.1, 6, 0.04, 0.03, 0.06)
    for k in range(34):                                           # spray thrown one way, each drop a little stretched
        a = ang + rng.normal(0, 0.55)
        d = rng.uniform(0.04, 0.3) ** 1.2 + 0.03
        x, y = d * math.cos(a), d * math.sin(a)
        r = rng.uniform(0.006, 0.026) * (1.3 - d * 2)
        cov = np.maximum(cov, ellipse(c, x, y, r * (1 + d * 3), r, a, 0.0025))
    for k in range(rng.integers(2, 5)):                            # a few runs
        a = ang + rng.normal(0, 0.4)
        l = rng.uniform(0.1, 0.25)
        cov = np.maximum(cov, ellipse(c, math.cos(a) * l / 2, math.sin(a) * l / 2, l / 2, rng.uniform(0.005, 0.012), a, 0.003))
    cov = np.clip(cov * (0.75 + 0.3 * fbm(c.shape, 24, 3, i)), 0, 1)
    thick = blur(cov, 3)
    col = solid(c, BLOOD) * (0.7 + 0.5 * thick[..., None]) + (BLOOD_DRY - BLOOD) * (1 - thick[..., None]) * 0.5
    alpha = np.clip(cov * 0.92, 0, 1)
    finish(f'decal/blood_{i}', c, col, alpha, thick * 0.0015, 0.78 * np.ones(c.shape, np.float32))


def pool(i):
    rng = np.random.default_rng(200 + i)
    c = Canvas(1.0, 1.0, 64)
    r0 = (0.2, 0.27)[i % 2]
    th = np.arctan2(c.y, c.x)
    rad = r0 * (1 + 0.13 * np.sin(2 * th + rng.uniform(0, 6)) + 0.08 * np.sin(3 * th + rng.uniform(0, 6)) + 0.03 * np.sin(5 * th + rng.uniform(0, 6)))
    cov = 1 - smoothstep(rad - 0.006, rad + 0.006, np.hypot(c.x, c.y))
    for k in range(5):                                             # drops thrown off the edge
        a = rng.uniform(0, 6.28)
        cov = np.maximum(cov, disc(c, math.cos(a) * (r0 + 0.1), math.sin(a) * (r0 + 0.1), rng.uniform(0.01, 0.025), 0.003))
    inner = blur(cov, 7)
    col = solid(c, BLOOD_DRY) + (BLOOD - BLOOD_DRY) * (inner[..., None] ** 2) * 0.8
    col *= (0.82 + 0.3 * fbm(c.shape, 30, 3, i + 5))[..., None]
    finish(f'decal/pool_{i}', c, col, cov * 0.94, inner * 0.004, (0.9 * np.ones(c.shape)).astype(np.float32))


def casing(i, shell=False):
    rng = np.random.default_rng(300 + i)
    c = Canvas(0.12, 0.12, 128)
    L, R = (0.07, 0.0105) if shell else (0.05, 0.0045)
    if i == 2 and not shell:
        L, R = 0.04, 0.0055
    ang = rng.uniform(0, 2 * math.pi)
    ca, sa = math.cos(ang), math.sin(ang)
    u = c.x * ca + c.y * sa
    v = -c.x * sa + c.y * ca
    body = (np.abs(u) < L / 2) & (np.abs(v) < R)
    mask = (smoothstep(R + 0.0012, R - 0.0012, np.abs(v)) * smoothstep(L / 2 + 0.0008, L / 2 - 0.0008, np.abs(u))).astype(np.float32)
    prof = np.sqrt(np.clip(1 - (v / R) ** 2, 0, 1)) * R * mask
    col = solid(c, (0.66, 0.1, 0.08) if shell else BRASS)
    if shell:                                                     # red hull, brass head
        head = smoothstep(-L / 2 + 0.018, -L / 2 + 0.016, u)
        col = col * (1 - head[..., None]) + solid(c, BRASS) * head[..., None]
        col *= 0.65
    col = col * (0.75 + 0.35 * np.clip(1 - np.abs(v / R), 0, 1)[..., None])
    rim = smoothstep(-L / 2 + 0.003, -L / 2, u) * mask                   # the rim at the base is wider
    prof = prof * (1 + 0.25 * rim)
    finish(f'decal/casing_{"shell" if shell else i}', c, col, mask, prof, 0.8 * mask)


def scorch(i):
    rng = np.random.default_rng(400 + i)
    c = Canvas(1.0, 1.0, 64)
    th = np.arctan2(c.y, c.x)
    r = np.hypot(c.x, c.y)
    ray = 0.5 + 0.5 * np.sin(th * rng.integers(9, 15) + rng.uniform(0, 6)) * np.sin(th * 3.1 + 1)
    reach = (0.28 + 0.13 * ray) * (0.7 + 0.6 * fbm(c.shape, 40, 3, 400 + i))
    a = np.clip(1 - r / reach, 0, 1) ** 0.8
    a = np.clip(a * 1.2, 0, 1) * (0.55 + 0.45 * fbm(c.shape, 10, 4, i))
    a = np.where(r < 0.045, 0.95, a)
    col = solid(c, SOOT) * (0.8 + 0.5 * fbm(c.shape, 14, 3, i + 9))[..., None]
    finish(f'decal/scorch_{i}', c, col, np.clip(a, 0, 0.9), -0.002 * a, 0.12 * np.ones(c.shape, np.float32))


def hole(surface, i):
    rng = np.random.default_rng(500 + i + sum(map(ord, surface)) % 97)
    c = Canvas(0.24, 0.24, 128)
    r = np.hypot(c.x, c.y)
    th = np.arctan2(c.y, c.x)
    rough = 1 + 0.07 * np.sin(th * 5 + rng.uniform(0, 6)) + 0.04 * np.sin(th * 3 + rng.uniform(0, 6)) + 0.04 * fbm(c.shape, 6, 3, i + 77)
    rr = r / rough
    h = c.zeros()
    if surface == 'concrete':
        pit = 1 - smoothstep(0.012, 0.016, rr)
        chip = (1 - smoothstep(0.03, 0.07, rr)) * (0.6 + 0.4 * fbm(c.shape, 8, 3, i))
        col = solid(c, (0.46, 0.45, 0.42)) * (0.9 + 0.3 * fbm(c.shape, 5, 3, i + 2))[..., None]
        col = col * (1 - pit[..., None] * 0.92)
        a = np.clip(chip * 0.9 + pit, 0, 1) * (1 - smoothstep(0.065, 0.095, rr))
        h = -0.012 * pit - 0.004 * chip + 0.002 * smoothstep(0.03, 0.05, rr) * (1 - smoothstep(0.05, 0.09, rr))
        gloss = 0.1
    elif surface == 'timber':
        pit = 1 - smoothstep(0.01, 0.014, rr)
        splint = (1 - smoothstep(0.02, 0.055, rr)) * (0.5 + 0.5 * np.abs(np.sin(th * 5 + rng.uniform(0, 6))))
        col = solid(c, (0.5, 0.4, 0.28)) * (0.85 + 0.3 * fbm(c.shape, 6, 3, i + 4))[..., None]
        col = col * (1 - pit[..., None] * 0.9)
        a = np.clip(splint + pit, 0, 1) * (1 - smoothstep(0.045, 0.07, rr))
        h = -0.01 * pit + 0.004 * splint
        gloss = 0.15
    elif surface == 'metal':
        pit = 1 - smoothstep(0.009, 0.012, rr)
        dent = 1 - smoothstep(0.012, 0.045, rr)
        col = solid(c, (0.62, 0.63, 0.62)) * (0.8 + 0.3 * fbm(c.shape, 5, 3, i + 6))[..., None]
        col = col * (1 - pit[..., None] * 0.9)
        a = np.clip(dent * 0.5 + pit, 0, 1) * (1 - smoothstep(0.04, 0.06, rr))
        h = -0.006 * dent - 0.006 * pit + 0.003 * np.exp(-((rr - 0.026) / 0.008) ** 2)
        gloss = 0.7
    else:                                                          # earth: a puff of thrown soil round a small pit
        pit = 1 - smoothstep(0.012, 0.02, rr)
        ring = np.exp(-((rr - 0.035) / 0.018) ** 2) * (0.6 + 0.4 * fbm(c.shape, 6, 3, i))
        col = solid(c, (0.3, 0.23, 0.17)) * (0.8 + 0.35 * fbm(c.shape, 4, 3, i + 1))[..., None]
        col = col * (1 - pit[..., None] * 0.7)
        a = np.clip(ring + pit, 0, 1) * (1 - smoothstep(0.06, 0.095, rr))
        h = -0.01 * pit + 0.008 * ring
        gloss = 0.05
    finish(f'decal/hole_{surface}_{i}', c, col, a.astype(np.float32), h.astype(np.float32), gloss * np.ones(c.shape, np.float32))


def foot(kind, side):
    """A boot sole, toe toward +x. side l or r mirrors it. Tread: heel block, shank, forefoot lugs."""
    rng = np.random.default_rng(600 + (side == 'r'))
    c = Canvas(0.36, 0.2, 128)
    x, y = c.x, c.y * (1 if side == 'l' else -1)
    sole_w = 0.052 - 0.01 * smoothstep(-0.03, 0.0, x) * smoothstep(0.06, 0.0, x) + 0.008 * smoothstep(0.02, 0.12, x)
    shape = np.where(x > 0.07, np.sqrt(np.clip(1 - ((x - 0.07) / 0.1) ** 2, 0, 1)) * sole_w, sole_w)
    ytoe = y - 0.006 * np.sin(x * 14) - 0.01 * smoothstep(-0.1, -0.16, x) * 0                  # a slight bend
    heel_end = -0.13
    inside = (np.abs(ytoe) < shape) & (x > heel_end) & (x < 0.17)
    sole = np.where(x < heel_end + 0.02, np.sqrt(np.clip(1 - ((x - (heel_end + 0.02)) / 0.02) ** 2, 0, 1)) * sole_w[...] * 0.9 + 0.0, 1.0)
    inside = inside & (np.abs(ytoe) < shape * np.clip(sole, 0, 1))
    shank = (x > -0.06) & (x < -0.01)
    tread = c.zeros()
    lug_f = (np.sin(x * 2 * math.pi / 0.036) > -0.15) & (x > 0.02)                              # forefoot bars
    lug_h = (np.sin(x * 2 * math.pi / 0.042) > -0.2) & (x < -0.07)                               # heel bars
    pat = np.where(shank, 0.15, np.where(x > 0.0, lug_f, lug_h)).astype(np.float32)
    mid = (np.abs(ytoe) < 0.007) * 0.5
    pat = np.clip(pat + mid, 0, 1)
    m = inside.astype(np.float32)
    m = blur(m, 1.2)
    if kind == 'wet':
        a = m * (0.62 - 0.3 * pat) * (0.7 + 0.4 * fbm(c.shape, 9, 3, 1))
        col = solid(c, WET)
        gloss = 0.95 * np.ones(c.shape, np.float32)
        h = m * (0.0006 * pat)
    else:
        a = m * (0.3 + 0.62 * pat) * (0.7 + 0.4 * fbm(c.shape, 7, 3, 2))
        col = solid(c, MUD) * (0.8 + 0.4 * pat[..., None])
        gloss = 0.2 * np.ones(c.shape, np.float32)
        h = m * (0.004 * pat + 0.001) * (0.6 + 0.6 * fbm(c.shape, 5, 3, 3))
    finish(f'decal/foot_{kind}_{side}', c, col, np.clip(a, 0, 0.92), h, gloss)


def everything():
    for i in range(4):
        blood(i)
    for i in range(2):
        pool(i)
    for i in range(3):
        casing(i)
    casing(0, shell=True)
    for i in range(2):
        scorch(i)
    for s in ('concrete', 'timber', 'metal', 'earth'):
        for i in range(2):
            hole(s, i)
    for k in ('wet', 'mud'):
        for sd in ('l', 'r'):
            foot(k, sd)


if __name__ == '__main__':
    everything()
