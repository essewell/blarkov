"""The way in: every outside door as it shows from above, where a roof used to cover wall, door and step with one plain edge.

The eave is cut back over the door in a trimmed notch, so the leaf in the wall line shows. Two pale piers flank it, a worn pale
step lies under it and a trodden path of what the building is made of leads there. Piers stand inside the solid wall tiles; all
that lies on a tile people walk on is flat, so collision and sight stay what they were and nothing can hide a person at a door.

    dress(m, G, win)     the worn ground, before the ground material is made
    solid(m, win)        piers, step, path (ground layer)
    trim(m, win)         boards or coping round the notch (roof layer)
    cut(m, area, albedo) the notch itself, in the finished roof picture

Local axes of a door: u along the wall, v outward from the wall's centre line. The tile ends at v = 0.5, the eave at v = 0.85.
"""
import math

import numpy as np

from lib import mats, model
from lib.mats import PAL, Surf
from lib.nodes import shade

import buildings
import mapdata as md

W = dict(space='world')
SIDE = 0.68             # the notch reaches this far past the doorway on both sides
IN, OUT = -0.30, 1.2    # and from just behind the wall to clear of the gutter
REACH = 3.4             # how far from the wall anything here can lie
PIER = 0.5


def openings(m):
    """Outside doors: [{'x', 'y' (middle, in the wall line), 'out': (dx, dy), 'len': tiles, 'style', 'tile' (what lies in front), 'seed'}]."""
    if hasattr(m, '_openings'):
        return m._openings
    out, done = [], set()
    for (x, y), d in sorted(m.doors.items()):
        roof = m.roof_at(x, y)
        if (x, y) in done or not roof:
            continue
        ew = d['wall'] == 'ew'
        side = next((s for s in (((0, 1), (0, -1)) if ew else ((1, 0), (-1, 0))) if not m.roof_at(x + s[0], y + s[1])), None)
        if side is None:
            continue
        n, step = 1, (1, 0) if ew else (0, 1)
        while (x + step[0] * n, y + step[1] * n) in m.doors:
            done.add((x + step[0] * n, y + step[1] * n))
            n += 1
        out.append({'x': x + (n / 2 if ew else 0.5), 'y': y + (0.5 if ew else n / 2), 'out': side, 'len': n, 'style': kind(roof['name']),
                    'tile': m.tile(x + side[0], y + side[1]), 'seed': md.seed_at(x, y, 31)})
    m._openings = out
    return out


def kind(name):
    n = (name or '').lower()
    return next((k for k in ('hut', 'chandlery', 'cannery', 'store', 'pump') if k in n), 'hostel')


def box(o):
    """Game rectangle of everything here that belongs to one door."""
    dx, dy = o['out']
    a = o['len'] / 2 + 1.1
    x0, x1 = sorted((o['x'] - dx * 0.5, o['x'] + dx * REACH))
    y0, y1 = sorted((o['y'] - dy * 0.5, o['y'] + dy * REACH))
    return (x0, y0 - a, x1, y1 + a) if dx else (x0 - a, y0, x1 + a, y1)


def touching(m, win):
    return [o for o in openings(m) if box(o)[0] < win[2] and box(o)[2] > win[0] and box(o)[1] < win[3] and box(o)[3] > win[1]]


def _at(o, u, v):
    dx, dy = o['out']
    return o['x'] + dx * v - dy * u, o['y'] + dy * v + dx * u


def _group(o, parts):
    dx, dy = o['out']
    return model.group(parts, (*md.bpoint(o['x'], o['y']), 0), math.degrees(math.atan2(-dy, dx)) - 90)


def dress(m, G, win):
    F = G.F
    for o in touching(m, win):
        if o['tile'] == 'g':                                                    # a footbridge ends at the door
            continue
        half = o['len'] / 2
        end = _at(o, 0.25, REACH - 0.6)
        F.line('trail', [_at(o, 0, 0.6), _at(o, 0.05, 1.8), end], 2 * half + 0.5, 0.95, 0.6, 0.6, o['seed'])
        F.line('dust', [_at(o, 0, 0.6), _at(o, -0.05, 1.6), end], 2 * half + 0.1, 0.5, 0.9, 0.9, o['seed'] + 1)
        F.ellipse('tracks', *_at(o, 0.05, 1.1), 0.35, 0.35, 0, 0.5, 0.8, 0.7, o['seed'] + 2)


def _pale(seed, tone=0.66, dirt=0.75):
    """Whitewash or bleached stone, walked and rained on for years: pale where boots and rain keep it clean, silt in the pores, moss in the corners."""
    def build(g):
        c = g.mix(shade(PAL['chalk'], tone * 0.66), shade(PAL['chalk'], tone), g.step(g.noise(g.warp(g.p, 3, 0.1), 3.2, 6, 0.65), 0.3, 0.7))
        c = g.mix(c, shade(PAL['silt'], 1.0), g.step(g.noise(g.p, 2.3, 6, 0.65), 0.42, 0.72) * dirt)
        c = g.mix(c, shade(PAL['sedge'], 0.62), g.step(g.noise(g.p, 5.1, 6, 0.7), 0.55, 0.72) * dirt * 0.55)
        crack = g.step(g.noise(g.warp(g.p, 6, 0.06), 13, 5), 0.6, 0.68)
        c = g.mix(c, shade(PAL['silt'], 0.5), crack * dirt * 0.8)
        c = c * (0.84 + 0.24 * g.part)
        return Surf(c, g.noise(g.p, 30, 3) * 0.006 - crack * 0.006, 0.16, under=shade(PAL['pewter'], 0.7))
    return mats.custom('door_pale', build, wear=0.55, grime=0.5, seed=seed % 7, **W)


def _bleached(seed):
    """Boards the rain has washed grey, a step lighter than any roof or wall of wood."""
    def build(g):
        s = mats.planks.surf(g, board=None)
        grey = g.mix(shade(PAL['oilskin'], 0.85), shade(PAL['pewter'], 1.15), g.noise(g.p, 3.0, 4))
        s.color = g.mix(s.color, grey * (0.72 + 0.5 * g.noise(g.p, 16, 5)), 0.72) * (0.8 + 0.3 * g.part)
        return s
    return mats.custom('door_boards', build, wear=0.6, grime=0.5, seed=seed % 5, **W)


def _flags(rng, half, mat, v0, v1, thick=0.05):
    """Flagstones sunk in the ground, two abreast, no two alike, further apart as they lead away."""
    parts, v = [], v0
    while v < v1:
        L = rng.uniform(0.38, 0.62)
        fade = (v - v0) / (v1 - v0)
        cut = rng.uniform(-0.18, 0.18)
        for a, b in ((-half - 0.12, cut), (cut, half + 0.12)):
            if rng.random() < 0.45 * fade ** 2:
                continue
            j = lambda: rng.normal(0, 0.03)
            g = 0.025 + 0.03 * fade
            pts = [(a + g + j(), v + g + j()), (b - g + j(), v + g + j()), (b - g + j(), v + L - g + j()), (a + g + j(), v + L - g + j())]
            parts.append(model.slab(pts, mat, 0.0, thick + rng.normal(0, 0.006), 0.012, rot=rng.normal(0, 1.5)))
        v += L
    return parts


def solid(m, win):
    for o in touching(m, win):
        rng = np.random.default_rng(o['seed'])
        half, st, s = o['len'] / 2, o['style'], o['seed']
        pale, stone = _pale(s), _pale(s + 3, 0.56, 0.9)
        steel = mats.rusted_steel(clean=0.15, wear=0.7, grime=0.8, seed=s % 3, **W)
        out = 0.5 if o['tile'] == 'g' else 1.0                                   # the step ends where the footbridge begins
        parts = []
        for k in (-1, 1):                                                       # piers, inside the wall tiles
            u = k * (half + 0.06 + PIER / 2)
            if st == 'hut':
                parts += [model.box((0.2, 0.2, 3.1), pale, (k * (half + 0.14), 0.36, 0), rng.normal(0, 3), 0.015),
                          model.box((0.34, 0.3, 3.0), _bleached(s), (k * (half + 0.4), 0.3, 0), rng.normal(0, 2), 0.012)]
                continue
            parts.append(model.box((PIER, 0.52, 3.05), pale, (u, 0.23, 0), 0, 0.03))
            parts.append(model.box((PIER - 0.14, 0.36, 0.07), {'chandlery': mats.painted_steel(color='bottle', rust=0.2, fade=0.4, wear=0.5, **W),
                                                                'cannery': steel, 'store': steel}.get(st, stone), (u, 0.23, 3.05), 0, 0.015))
        if st == 'hut':                                                          # two bleached planks for a step, duckboards out over the mud
            for k in range(3):
                parts.append(model.box((2 * half + 0.5 + rng.normal(0, 0.05), 0.2, 0.07), _bleached(s + k), (rng.normal(0, 0.03), 0.42 + 0.22 * k, 0.05), rng.normal(0, 1.2), 0.01))
            v = 1.12
            while v < 2.5:
                parts.append(model.box((0.95 + rng.normal(0, 0.06), 0.15, 0.05), _bleached(s + int(v * 10)), (rng.normal(0, 0.03) + 0.05 * v, v, 0.04), rng.normal(0, 2.5), 0.008))
                v += rng.uniform(0.18, 0.23) + (0.2 if rng.random() < 0.12 else 0.0)
        elif st in ('cannery', 'store'):                                          # a trolley ramp, its edges limed so a man can find them in the dark
            parts.append(model.box((2 * half + 0.9, out - 0.02, 0.09), stone, (0, out / 2 + 0.12, 0), 0, 0.03))
            parts += [model.box((0.12, out - 0.1, 0.012), pale, (k * (half + 0.33), out / 2 + 0.12, 0.09), 0, 0.004) for k in (-1, 1)]
            parts.append(model.box((2 * half + 0.8, 0.13, 0.012), pale, (0, out + 0.02, 0.09), 0, 0.004))
            parts.append(model.box((2 * half - 0.06, 0.09, 0.02), steel, (0, 0.3, 0.09), 0, 0.005))
        else:                                                                     # a stone step, dished, with a mat on it
            parts.append(model.box((2 * half + 0.5, out - 0.08, 0.14), pale, (0, out / 2 + 0.1, 0), 0, 0.035))
            if out > 0.6:
                mat = mats.custom('door_mat', lambda g: Surf(g.mix(shade(PAL['rust_dark'], 0.6), shade(PAL['silt'], 0.6), g.noise(g.p, 40, 3)), g.noise(g.p, 60, 2) * 0.01, 0.06), grime=0.5, **W)
                parts.append(model.box((0.68, 0.36, 0.02), mat, (rng.normal(0, 0.03), 0.72, 0.14), rng.normal(0, 3), 0.008))
        if st != 'hut' and out > 0.6 and o['tile'] != 'e':
            parts += _flags(rng, half, stone, out + 0.22, REACH - 0.5)
        _group(o, parts)


def trim(m, win):
    for o in touching(m, win):
        half, st, s = o['len'] / 2 + SIDE, o['style'], o['seed']
        rng = np.random.default_rng(s + 1)
        face = _bleached(s) if st == 'hut' else _pale(s + 5, 0.6, 0.85)
        dark = mats.worn_wood(wear=0.3, grime=0.95, wet=0.4, seed=s % 3, **W)
        w, z, eave = 0.15, 8.0, 0.9                                              # above every ridge: seen from straight overhead the height does not show
        depth = eave - IN
        parts = []
        for k in (-1, 1):
            parts += [model.box((w + 0.09, depth + 0.02, 0.03), dark, (k * (half + w / 2), (eave + IN) / 2, z), 0, 0.004),
                      model.box((w, depth + w * 0.9, 0.06), face, (k * (half + w / 2), (eave + IN - w) / 2, z + 0.04), rng.normal(0, 0.5), 0.012)]
        parts += [model.box((2 * half + 0.05, w + 0.09, 0.03), dark, (0, IN - w / 2, z), 0, 0.004),
                  model.box((2 * half + 2 * w, w, 0.06), face, (0, IN - w / 2, z + 0.06), rng.normal(0, 0.3), 0.012)]
        _group(o, parts)


def cut(m, area, albedo):
    """Takes the roof away over every door: alpha 0 inside the notch, a one pixel soft edge. `albedo` is the chunk's picture, changed in place."""
    x0, y0, _, _ = area
    h, w = albedo.shape[:2]
    X, Y = np.meshgrid(x0 + (np.arange(w) + 0.5) / md.PPT, y0 + (np.arange(h) + 0.5) / md.PPT)
    for o in touching(m, area):
        dx, dy = o['out']
        rx, ry = X - o['x'], Y - o['y']
        u, v = rx * -dy + ry * dx, rx * dx + ry * dy
        inside = np.minimum(np.minimum(o['len'] / 2 + SIDE - 0.03 - np.abs(u), v - IN), OUT - v)
        albedo[..., 3] *= 1 - np.clip(inside * md.PPT + 0.5, 0, 1)
