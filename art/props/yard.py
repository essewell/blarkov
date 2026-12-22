"""Yard props: oil drums, a wooden crate, a coil of rope on a pallet.

    art/blender.sh art/props/yard.py [name ...]
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lib import fields, mats, model, render  # noqa: E402
from lib.mats import PAL, Surf  # noqa: E402
from lib.nodes import shade  # noqa: E402


def _drum_paint(color, seed, side=False):
    """Painted steel with rust pooled inside the lip, a chalk band and a stencil."""
    text = fields.label('RA7', 0.075)

    def build(g):
        s = mats.painted_steel.surf(g, color, rust=0.6 if side else 0.38, fade=0.6)
        r2 = g.local.x * g.local.x + g.local.y * g.local.y
        worn = g.step(g.noise(g.p, 13, 5, 0.7), 0.12, 0.36)
        if not side:
            paint = text.at(g, -0.045, -0.015, 24) * worn
            s.color = g.mix(s.color, shade(PAL['chalk'], 0.62), paint)
            ring = g.step(r2, 0.044, 0.072)                                   # water stands against the lip
            rot = g.step(g.noise(g.warp(g.p, 8, 0.05), 7, 6, 0.7) + ring * 0.6, 0.84, 1.08)
            c = g.mix(PAL['rust_dark'], shade(PAL['oxide'], 0.75), g.noise(g.p, 24, 4))
            s.color = g.mix(s.color, c, rot)
            tide = g.noise(g.warp(g.p, 4, 0.05), 5, 5, 0.6)                    # dried puddle rings and dust
            s.color = g.mix(s.color, shade(PAL['silt'], 0.7), g.step((tide - 0.55).abs(), 0.05, 0.0) * 0.4)
            s.color = g.mix(s.color, shade(PAL['silt'], 0.9), g.step(tide, 0.5, 0.9) * 0.45)
            s.gloss = g.mix(s.gloss, 0.16, rot)
            s.h = s.h + rot * g.noise(g.p, 40, 3) * 0.003
        return s
    return mats.custom(f'drum{seed}', build, wear=0.55, grime=0.3, seed=seed, edge=0.035)


def drum_parts(color='bottle', seed=1, side=False):
    paint = _drum_paint(color, seed, side)
    r, h = 0.29, 0.88
    prof = [(0, 0), (r - 0.02, 0), (r, 0.02), (r, 0.27)]
    prof += [(r + 0.012, 0.285), (r + 0.012, 0.30), (r, 0.315), (r, 0.56), (r + 0.012, 0.575), (r + 0.012, 0.59), (r, 0.605)]
    prof += [(r, h - 0.03), (r + 0.009, h - 0.02), (r + 0.010, h - 0.006), (r + 0.004, h), (r - 0.006, h - 0.001),
             (r - 0.011, h - 0.008), (r - 0.013, h - 0.03), (r - 0.022, h - 0.036)]                    # rolled lip, sunk lid
    prof += [(0.215, h - 0.036), (0.205, h - 0.027), (0.190, h - 0.027), (0.180, h - 0.036), (0.05, h - 0.033), (0, h - 0.032)]
    body = model.lathe(prof, paint, segments=112, smooth=30)

    def dent(v):
        for a, z, deep, wide in ((2.2, h, 0.030, 0.10), (4.4, h - 0.1, 0.017, 0.12), (0.5, 0.45, 0.02, 0.18)):
            p = np.array([math.cos(a) * r, math.sin(a) * r, z])
            k = np.exp(-((v - p) ** 2).sum(1) / (2 * wide ** 2 / 4))
            v[:, 0] -= math.cos(a) * deep * k
            v[:, 1] -= math.sin(a) * deep * k
        top = v[:, 2] > h - 0.04
        inner = np.hypot(v[:, 0], v[:, 1]) < 0.26
        v[:, 2] += np.where(top & inner, (fields.noise(v[:, 0], v[:, 1], 6, 2, seed) - 0.6) * 0.045, 0)
        return v
    model.deform(body, dent)
    steel, brass = mats.galvanised(rust=0.45, wear=0.4), mats.brass(grime=0.5)
    zl = h - 0.034
    parts = [body]
    for x, y, rr, m in ((0.0, 0.135, 0.040, steel), (0.0, -0.165, 0.021, brass)):
        parts.append(model.cylinder(rr * 1.35, 0.010, paint, (x, y, zl), segments=32, bevel=0.004))
        parts.append(model.lathe([(0, 0), (rr, 0), (rr, 0.014), (rr * 0.86, 0.019), (rr * 0.6, 0.019), (rr * 0.55, 0.010), (0, 0.010)],
                                 m, (x, y, zl + 0.008), segments=32))
        parts.append(model.box((rr * 1.15, rr * 0.28, 0.010), m, (x, y, zl + 0.018), 35, bevel=0.002))     # wrench bar
    return parts, h


def oil_drum():
    parts, h = drum_parts()
    render.floor()
    render.sprite('prop/oil_drum', height=h)


def oil_drum_side():
    parts, h = drum_parts(tuple(v * 0.75 + d * 0.1 for v, d in zip(PAL['oxide'], PAL['silt'])), 4, side=True)
    model.group([model.group(parts, (0, 0, -h / 2), 50)], (0, 0, 0.30), (0, 90, 0))         # rolled, then laid along x
    render.floor()
    render.sprite('prop/oil_drum_side', height=0.6)


def crate():
    w, d, h = 0.92, 0.70, 0.62
    text = fields.label('RA 14', 0.14)
    mark = fields.label('BRACKWATER', 0.07)

    def stencilled(g):
        s = mats.planks.surf(g, board=None)
        worn = g.step(g.noise(g.p, 11, 6, 0.7), 0.1, 0.35)
        ink = (text.at(g, 0.0, 0.055).max(mark.at(g, 0.0, -0.115))) * worn
        s.color = g.mix(s.color, shade(PAL['soot'], 0.9), ink * 0.9)
        return s
    # Boards are joined into one object, so the stencil runs across them in the crate's own space.
    lid = mats.custom('crate_lid', stencilled, wear=0.45, grime=0.4, seed=2, edge=0.014)
    dark = mats.planks(board=None, wear=0.45, grime=0.5, seed=5)
    iron = mats.rusted_steel(clean=0.35, wear=0.4)
    rng = np.random.default_rng(6)
    model.box((w - 0.06, d - 0.06, h - 0.05), mats.rubber(wear=0, grime=1), bevel=0)                  # dark inside
    n, boards = 6, []
    bw = (d - 0.02) / n
    for i in range(n):
        cut = 0.10 if i == 4 else 0.0                                                                # one board is short
        boards.append(model.board(w - cut - rng.uniform(0, 0.012), bw - 0.010, 0.022, lid, seed=i,
                                  at=(-cut / 2, -d / 2 + 0.01 + bw * (i + 0.5), h - 0.045 + rng.normal(0, 0.0025)),
                                  rot=(0, 0, rng.normal(0, 0.35)), warp=0.006))
    model.join(boards, 'lid')
    frame = [model.board(d, 0.085, 0.024, dark, seed=20 + i, at=(x, 0, h - 0.022), rot=90, warp=0.003)
             for i, x in enumerate((-w / 2 + 0.055, w / 2 - 0.055))]
    for i, y in enumerate((-d / 2 - 0.004, d / 2 + 0.004)):                                           # side boards show past the lid
        frame.append(model.board(w + 0.02, 0.022, h - 0.04, dark, seed=30 + i, at=(0, y, 0), warp=0.003))
    for i, x in enumerate((-w / 2 - 0.004, w / 2 + 0.004)):
        frame.append(model.board(d, 0.022, h - 0.06, dark, seed=40 + i, at=(x, 0, 0), rot=90, warp=0.003))
    model.join(frame, 'frame')
    for sx in (-1, 1):
        for sy in (-1, 1):                                                                           # corner irons
            x, y = sx * (w / 2 - 0.035), sy * (d / 2 - 0.035)
            model.slab([(0, 0), (-0.10, 0), (-0.10, -0.035), (-0.035, -0.035), (-0.035, -0.10), (0, -0.10)], iron, 0, 0.006, 0.002,
                       (sx * (w / 2 + 0.012), sy * (d / 2 + 0.012), h + 0.002)).scale = (sx, sy, 1)
            model.nails([(x + sx * 0.012, y - sy * 0.03, h + 0.007), (x - sx * 0.03, y + sy * 0.012, h + 0.007)], iron, 0.008)
    pts = [(sx * (w / 2 - 0.055) + rng.normal(0, 0.006), -d / 2 + 0.01 + bw * (i + q), h + 0.001)
           for sx in (-1, 1) for i in range(1, n - 1) for q in (0.3, 0.7)]
    model.nails(pts, iron, 0.0065)
    render.floor()
    render.sprite('prop/crate', height=h)


def pallet(seed=3):
    """1.2 x 0.8 pallet, top at 0.14. Returns nothing: it is built round the origin."""
    wood, low = mats.planks(board=None, wear=0.55, grime=0.4, seed=seed), mats.planks(board=None, wear=0.2, grime=0.7, seed=9)
    rng = np.random.default_rng(seed)
    base = [model.board(1.2, 0.09, 0.02, low, 50 + i, (0, y, 0)) for i, y in enumerate((-0.35, 0, 0.35))]
    base += [model.box((0.13, 0.09, 0.08), low, (x, y, 0.02), bevel=0.008) for x in (-0.53, 0, 0.53) for y in (-0.35, 0, 0.35)]
    base += [model.board(0.8, 0.10, 0.02, low, 60 + i, (x, 0, 0.10), 90) for i, x in enumerate((-0.53, 0, 0.53))]
    model.join(base, 'pallet_base')
    widths = [0.145, 0.10, 0.10, 0.145, 0.10, 0.10, 0.145]
    x, deck, heads = -0.6, [], []
    gap = (1.2 - sum(widths)) / (len(widths) - 1)
    for i, w in enumerate(widths):
        c = x + w / 2
        short = 0.17 if i == 5 else 0.0                                                              # a snapped board
        deck.append(model.board(0.8 - short, w, 0.022, wood, 70 + i, (c, -short / 2, 0.12 + rng.normal(0, 0.002)),
                                90 + rng.normal(0, 0.5), warp=0.006))
        heads += [(c + q * w * 0.28, y + rng.normal(0, 0.006), 0.143) for y in (-0.35, 0, 0.35) if y < 0.4 - short
                  for q in (-1, 1)]
        x += w + gap
    model.join(deck, 'pallet_deck')
    model.nails(heads, mats.rusted_steel(clean=0.2), 0.007)


def rope_coil():
    pallet()
    hemp = mats.rope()
    r, z0 = 0.021, 0.142 + 0.021
    pts = []
    rng = np.random.default_rng(8)
    layers = [np.arange(0.13, 0.335, r * 1.95), np.arange(0.315, 0.15, -r * 1.95), np.arange(0.17, 0.30, r * 1.95)]
    for k, radii in enumerate(layers):
        z = z0 + k * r * 1.75
        for j, q in enumerate(radii):
            a = np.linspace(0, 2 * math.pi, 72, endpoint=False)
            ease = a / (2 * math.pi)                                         # drift outward to meet the next turn
            step = (radii[1] - radii[0]) * ease if j < len(radii) - 1 else 0 * ease
            wob = 1 + 0.018 * np.sin(a * 2 + k * 2 + j) + 0.012 * np.sin(a * 3 + j * 1.7)
            sag = (fields.noise(np.cos(a) * 2 + k * 5, np.sin(a) * 2 + j, 1.0, 2, 4) - 0.5) * 0.012
            pts.append(np.column_stack([np.cos(a) * (q + step) * wob * 1.03, np.sin(a) * (q + step) * wob * 0.97, z + sag]))
    # The loose end slides off the coil and across the boards.
    end = pts[-1][-1]
    tail = model.smooth_path([end, (0.33, -0.10, z0 + 0.055), (0.40, -0.24, z0 + 0.004), (0.32, -0.335, z0), (0.12, -0.345, z0),
                              (-0.10, -0.355, z0 + 0.004), (-0.33, -0.30, z0), (-0.45, -0.345, z0)], 14)
    body = np.vstack(pts + [tail[1:]])
    keep = np.r_[True, np.linalg.norm(np.diff(body, axis=0), axis=1) > 1e-3]
    model.rope(body[keep], r, hemp, sides=8)
    model.lathe([(0, 0), (r * 1.12, 0), (r * 1.12, 0.05), (0, 0.05)], mats.canvas(color='chalk', wear=0, grime=0.5),
                (-0.475, -0.355, z0), (0, 90, 23), segments=20)                                      # whipped end
    render.floor()
    render.sprite('prop/rope_pallet', height=0.24)


PROPS = {f.__name__: f for f in (oil_drum, oil_drum_side, crate, rope_coil)}

if __name__ == '__main__':
    names = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    for name in names or PROPS:
        render.reset()
        PROPS[name]()
