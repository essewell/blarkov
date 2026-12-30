"""Roof coverings with their furniture: corrugated iron, slate, timber boards, bitumen felt, standing-seam panels and slab.

Every cover is laid in courses that break their own grid (sheets lapped at their own heights, slates in broken bond, boards
of unequal length), and each carries what a real roof carries: gutters and down pipes, ridge caps, skylights, vents, chimney
stacks, plant, patches of ply, felt and new iron. All random numbers come from the roof's seed, so a roof looks the same in
every chunk that draws it. The roof layer is lit by the renderer, so nothing here bakes light.
"""
import math

import numpy as np

import bpy  # noqa: F401  (this module only runs inside Blender)
from mathutils import Matrix

from lib import fields, mats, model
from lib.mats import PAL, Surf
from lib.nodes import shade

W = dict(space='world')
GUTTER_Z = 0.05          # a gutter hangs this far below the eave line
RIDGE_PIECE = 1.8        # metres of ridge cap per piece


class Pitched:
    """Geometry of a two-slope roof over Blender-space bounds. d is the horizontal distance from the ridge, t along it."""

    def __init__(self, bounds, ridge, rise, eave):
        self.x0, self.y0, self.x1, self.y1 = bounds
        self.cx, self.cy = (self.x0 + self.x1) / 2, (self.y0 + self.y1) / 2
        self.w, self.h = self.x1 - self.x0, self.y1 - self.y0
        self.ridge, self.rise, self.eave = ridge, rise, eave
        self.run = self.h / 2 if ridge == 'x' else self.w / 2
        self.along = self.w if ridge == 'x' else self.h
        self.pitch = math.degrees(math.atan2(rise, self.run))

    def z(self, d):
        return self.eave + self.rise * (1.0 - min(abs(d) / self.run, 1.0))

    def at(self, side, d, t):
        sgn = 1 if side == 0 else -1
        if self.ridge == 'x':
            return self.cx + t, self.cy + sgn * d, self.z(d)
        return self.cx + sgn * d, self.cy + t, self.z(d)

    def tilt(self, side):
        sgn = 1 if side == 0 else -1
        return (-sgn * self.pitch, 0, 0) if self.ridge == 'x' else (0, sgn * self.pitch, 0)

    def lay(self, obj, side, d, t, lift=0.0):
        """Put an object that was built flat (x along the ridge, y up the slope) onto the slope: turned first, then tilted."""
        x, y, z = self.at(side, d, t)
        rx, ry, _ = self.tilt(side)
        obj.location = (x, y, z + lift)
        obj.rotation_mode = 'ZXY'
        obj.rotation_euler = (math.radians(rx), math.radians(ry), math.radians(90 if self.ridge == 'y' else 0))
        return obj

    def box_on(self, mat, side, d, t, across, up, height, lift=0.0, bevel=0.008):
        """A box lying on the slope: `across` along the ridge, `up` up the slope."""
        return self.lay(model.box((across, up, height), mat, bevel=bevel), side, d, t, lift)


def _sooty_brick(seed, dark=0.5):
    """Roof brick under years of smoke: the ridge and stacks must not be the most saturated thing on the roof."""
    def build(g):
        b = mats.brick.surf(g)
        b.color = g.mix(b.color * dark * 0.8, shade(PAL['soot'], 0.9), 0.55)
        return b
    return mats.custom('brick_sooty', build, wear=0.7, grime=0.95, seed=seed % 5, **W)


def _ply(seed):
    """Roof repairs are plywood that has been out two winters: grey, water-stained, delaminating at the edges, not new board."""
    def build(g):
        s = mats.planks.surf(g, board=None)
        grey = g.mix(shade(PAL['pewter'], 0.62), shade(PAL['silt'], 0.6), g.noise(g.p, 2.5, 3))
        s.color = g.mix(s.color, grey * (0.6 + 0.3 * g.noise(g.p, 20, 4)), 0.88)
        s.color = g.mix(s.color, shade(PAL['soot'], 0.9), g.step(g.noise(g.p, 1.8, 4), 0.55, 0.8) * 0.5)                # water stains
        s.gloss = g.mix(s.gloss, 0.45, 0.4)
        return s
    return mats.custom('ply_old', build, wear=0.12, grime=0.9, wet=0.5, seed=seed % 4, **W)


def _frame_mats(seed):
    return dict(
        iron=mats.galvanised(rust=0.55, wear=0.6, grime=0.6, seed=seed % 5, **W),
        steel=mats.rusted_steel(clean=0.1, wear=0.5, grime=0.7, seed=seed % 4, **W),
        wood=mats.worn_wood(wear=0.85, grime=0.7, seed=seed % 3, **W),
        glass=mats.glass(dirt=0.9),
        brick=_sooty_brick(seed),
        conc=mats.concrete(crack=0.6, stain=0.8, grime=0.8, wear=0.7, seed=seed % 5, **W),
        ply=_ply(seed),
    )


# -- shared furniture -------------------------------------------------------------------------------------------------


def _gutters(P, rng, mat_iron, mat_steel, sides=(0, 1), breaks=True):
    """A gutter along each eave, sagging a little and broken in places, with a down pipe at one end."""
    out = []
    for side in sides:
        d = P.run + 0.07
        n = max(3, int(P.along / 0.5))
        ts = np.linspace(-P.along / 2, P.along / 2, n)
        sag = np.sin(np.linspace(0, math.pi, n)) * rng.uniform(0.0, 0.03) + np.cumsum(rng.normal(0, 0.002, n))
        pts = np.array([P.at(side, d, t)[:2] for t in ts])
        z = P.eave - GUTTER_Z - sag
        cut = [(rng.uniform(0.2, 0.8) * n, rng.uniform(0.25, 0.9) / (P.along / n)) for _ in range(int(rng.integers(0, 3)) if breaks else 0)]
        gap = np.zeros(n, bool)
        for c, wdt in cut:
            gap |= np.abs(np.arange(n) - c) < wdt / 2
        start = 0
        for i in range(n + 1):
            if i == n or gap[i]:
                if i - start >= 3:
                    seg = np.column_stack([pts[start:i], z[start:i]])
                    out.append(model.tube(seg, 0.08, mat_iron, sides=8, per=0))
                start = i + 1
        for t in (ts[0] + 0.25, ts[-1] - 0.25):                                                  # collars and a down pipe at each end
            x, y = P.at(side, d, t)[:2]
            if rng.random() < 0.7:
                out.append(model.tube([(x, y, P.eave - GUTTER_Z), (x, y, 0.1)], 0.045, mat_steel, sides=8, per=0))
    return out


def _ridge(P, rng, mat, missing=0.0, lift=0.0):
    """Ridge cap in pieces that do not quite line up."""
    out = []
    n = max(1, round(P.along / RIDGE_PIECE))
    L = P.along / n
    for i in range(n):
        if rng.random() < missing:
            continue
        t0 = -P.along / 2 + i * L
        x = np.linspace(t0 - 0.05, t0 + L + 0.05, 6)
        z = np.full(6, P.eave + P.rise + 0.02 + lift + rng.normal(0, 0.006))
        path = np.column_stack([x, x * 0, z])
        piece = model.loft(path, np.tile([0.05, 0.15], (6, 1)), mat, 12)
        a = rng.normal(0, 0.8)
        if P.ridge == 'x':
            model.place(piece, (P.cx, P.cy + rng.normal(0, 0.012), 0), a)
        else:
            model.place(piece, (P.cx + rng.normal(0, 0.012), P.cy, 0), 90 + a)
        out.append(piece)
    return out


_SIGN = None          # side, d, across, up of the roof name being painted on this roof: nothing else may be set over it


def _clear_of_sign(pick, size):
    """A rooflight spot from `pick()` that does not fall on the painted name, redrawn a few times and then moved to the other slope."""
    side, d, t = pick()
    for _ in range(12):
        if _SIGN is None or side != _SIGN[0] or abs(d - _SIGN[1]) > (_SIGN[3] + size[1]) / 2 + 0.5 or abs(t) > (_SIGN[2] + size[0]) / 2 + 0.5:
            return side, d, t
        side, d, t = pick()
    return 1 - _SIGN[0], d, t


def _skylight(P, rng, side, d, t, mat, size=(0.7, 1.1), mono=False):
    """A rooflight in a timber or steel curb: glass gone green, a wire mat under it, one pane cracked."""
    sa, su = size
    parts = [P.box_on(mat['steel'] if mono else mat['wood'], side, d, t, sa + 0.12, su + 0.12, 0.09, 0.0, 0.01),
             P.box_on(mat['glass'], side, d, t, sa, su, 0.03, 0.085, 0.003)]
    for k in range(1, 3):
        parts.append(P.box_on(mat['steel'], side, d + (k - 1.5) * su / 3, t, sa, 0.025, 0.02, 0.11, 0.003))
    return parts


def _patches(P, rng, count, mat_ply, mat_iron, mat_felt):
    """Repairs laid over the cover: ply sheets with nails, felt, a few new sheets of iron."""
    out = []
    for _ in range(count):
        side = int(rng.integers(2))
        d = rng.uniform(0.5, P.run - 0.6)
        t = rng.uniform(-P.along / 2 + 0.7, P.along / 2 - 0.7)
        kind = rng.choice(('ply', 'felt', 'iron'), p=(0.4, 0.3, 0.3))
        m = {'ply': mat_ply, 'felt': mat_felt, 'iron': mat_iron}[kind]
        a, u = (1.2, 0.6) if kind == 'ply' else (rng.uniform(0.5, 1.1), rng.uniform(0.5, 1.4))
        p = P.box_on(m, side, d, t, a, u, 0.018, 0.012 + rng.uniform(0, 0.01), 0.004)
        out.append(p)
        if kind == 'ply' and rng.random() < 0.7:                                       # a corner lifted by the wind, a tin on it
            lift = P.box_on(m, side, d + u * 0.35, t + a * 0.4, a * 0.3, u * 0.3, 0.015, 0.05, 0.003)
            lift.rotation_euler.x += math.radians(rng.uniform(8, 18))
            out.append(lift)
    return out


def _cowl(rng, at, mat, r=0.17):
    prof = [(0, 0), (r * 0.45, 0), (r * 0.45, 0.35), (r * 1.4, 0.5), (r * 1.1, 0.6), (r * 0.3, 0.62), (0, 0.62)]
    o = model.lathe(prof, mat, at, segments=24, smooth=40)
    return o


def _chimney(P, rng, mat, side, d, t, w=None, pots=2, collapsed=False):
    """A brick stack with a lead apron, a cap and its pots, standing on the slope. A collapsed one is a stump and a scatter of bricks."""
    x, y, z = P.at(side, d, t)
    w = w or rng.uniform(0.75, 1.0)
    dp = w * rng.uniform(0.7, 0.85)
    if collapsed:
        out = [model.box((w, dp, 0.55), mat['brick'], (x, y, z - 0.25), bevel=0.02)]
        for _ in range(7):
            out.append(model.box((0.225, 0.105, 0.075), mat['brick'], (x + rng.normal(0, 0.5), y + rng.normal(0, 0.45), z + 0.31 + rng.uniform(0, 0.04)),
                                 rot=rng.uniform(0, 180), bevel=0.008))
        return out
    stack = model.box((w, dp, 1.0), mat['brick'], (x, y, z - 0.25), bevel=0.02)
    cap = model.box((w + 0.12, dp + 0.12, 0.08), mat['brick'], (x, y, z + 0.76), bevel=0.01)
    offs = np.linspace(-w * 0.22, w * 0.22, pots) if pots > 1 else [0.0]
    pot = [model.cylinder(rng.uniform(0.09, 0.13), rng.uniform(0.25, 0.45), mats.rusted_steel(clean=0.3, seed=int(rng.integers(5)), **W),
                          (x + o, y, z + 0.82), bevel=0.01, segments=14) for o in offs]
    return [stack, cap] + pot


# -- corrugated iron --------------------------------------------------------------------------------------------------


def _sheet_mat(seed, axis, rust, color=None, soot=0.25):
    def surf(g, axis=axis, rust=rust, color=color):
        s = mats.corrugated.surf(g, axis=axis, rust=rust, modelled=True, color=color)
        s.color = g.mix(s.color * 0.62, shade(PAL['silt'], 0.7), soot)
        return s
    return mats.custom('roof_sheet', surf, wear=0.55, grime=0.8, seed=seed, **W)


def corrugated(bounds, ridge, rise, eave, seed, st):
    rng = np.random.default_rng(seed)
    P = Pitched(bounds, ridge, rise, eave)
    ax = 'y' if ridge == 'x' else 'x'
    kit = _frame_mats(seed)
    pal = [(_sheet_mat(seed % 9, ax, 0.85), 0.5), (_sheet_mat(seed % 9 + 9, ax, 0.55), 0.3), (_sheet_mat(seed % 9 + 18, ax, 0.2, soot=0.1), 0.12),
           (_sheet_mat(seed % 9 + 27, ax, 0.5, color='bottle', soot=0.35), 0.04)]
    weights = np.array([p[1] for p in pal]) / sum(p[1] for p in pal)
    parts = []
    for side in (0, 1):
        turn = Matrix.Translation((P.cx, P.cy, eave)) @ Matrix.Rotation(math.radians(180 * side + (90 if ridge == 'x' else 0)), 4, 'Z')
        slope = math.hypot(P.run, rise)
        t = -P.along / 2
        while t < P.along / 2 - 0.05:
            sw = min(rng.uniform(0.74, 0.9), P.along / 2 - t + 0.04)
            split = rng.uniform(0.35, 0.65) * slope
            for lo, hi in ((0.0, split + 0.08), (split - 0.08, slope)):
                L = hi - lo
                mid = (lo + hi) / 2                                                     # distance down the slope from the ridge
                if rng.random() < st.get('missing', 0.05) * 0.5:
                    # a sheet gone: dark boards under it, a lip of torn, curled iron left along the edge of the hole
                    dd = slope - mid
                    for piece, size, off, tilt, mat in (
                            ('hole', (L, sw + 0.04, 0.012), 0.0, 0.0, kit['wood']),
                            ('lip', (rng.uniform(0.05, 0.1), sw + 0.04, 0.012), L / 2 * rng.choice((-1, 1)), rng.uniform(4, 14), pal[0][0])):
                        o = model.box(size, mat, bevel=0.003)
                        o.rotation_mode = 'XYZ'
                        model.place(o, ((dd + off) * P.run / slope, t + sw / 2, rise - (dd + off) * rise / slope + (0.0 if piece == 'lip' else -0.025)),
                                    (0, P.pitch + tilt, 0))
                        bpy.context.view_layer.update()
                        o.matrix_world = turn @ o.matrix_world
                        parts.append(o)
                    continue
                s = model.corrugated((L, sw + 0.06), pal[int(rng.choice(len(pal), p=weights))][0],
                                     seed=int(rng.integers(1e6)))
                dd = slope - mid
                model.place(s, (dd * P.run / slope, t + sw / 2 + rng.normal(0, 0.008), rise - dd * rise / slope + (0.012 if lo else 0.0)),
                            (0, P.pitch + rng.normal(0, 0.3), rng.normal(0, 0.5)))
                bpy.context.view_layer.update()
                s.matrix_world = turn @ s.matrix_world
                parts.append(s)
            t += sw
    out = [model.join(parts, 'roof', smooth=80)]
    out += _ridge(P, rng, kit['iron'], st.get('missing', 0.05))
    out += _gutters(P, rng, kit['iron'], kit['steel'])
    out += _patches(P, rng, int(P.along * P.run / 14) + 1, kit['ply'], mats.galvanised(rust=0.05, wear=0.3, seed=1, **W), _felt(seed % 5 + 20, moss=0.1))
    def spot():
        return int(rng.integers(2)), rng.uniform(0.8, P.run - 1.0), rng.uniform(-P.along / 2 + 1.5, P.along / 2 - 1.5)
    for _ in range(int(P.along / 8) + 1):
        out += _skylight(P, rng, *_clear_of_sign(spot, (0.7, 1.1)), kit)
    for _ in range(int(P.along / 6)):
        side, d, t = int(rng.integers(2)), rng.uniform(0.6, P.run - 0.8), rng.uniform(-P.along / 2 + 1, P.along / 2 - 1)
        x, y, z = P.at(side, d, t)
        out.append(_cowl(rng, (x, y, z), kit['steel']))
    return out


# -- slate ------------------------------------------------------------------------------------------------------------


def _slate_mat(seed, moss=1.0):
    def build(g):
        k = g.attr('k')
        su, sv = g.attr('su'), g.attr('sv')
        damp, north, soot = g.attr('damp'), g.attr('north'), g.attr('soot')
        big = g.noise(g.p, 0.9, 5)
        base = g.mix(shade(PAL['steel'], 0.55), shade(PAL['eel'], 1.15), g.noise(g.p, 3, 3) * 0.85)
        base = base * (0.66 + 0.7 * g.noise(g.p, 0.28, 3)) * (0.72 + 0.56 * g.noise(g.p, 0.11, 2))               # bands of old slate, and a drift over 8 m
        base = g.mix(base, shade(PAL['oxide'], 0.5), g.step(g.noise(g.p, 1.6, 3), 0.68, 0.82) * 0.55)             # a run of newer slate from another quarry, warmer
        base = base * (1.0 - 0.38 * damp)                                                                         # eaves stay wet
        c = g.mix(base * 0.6, base * 1.4, k)
        c = g.mix(c, shade(PAL['pewter'], 0.9), g.step(g.noise(g.p, 18, 4), 0.62, 0.82) * 0.5 * k)                  # silvered, pale lichen
        c = g.mix(c, shade(PAL['sedge'], 0.55), g.step(g.noise(g.p, 4, 5), 0.55 - 0.25 * north - 0.15 * (moss - 1.0), 0.85 - 0.2 * north - 0.1 * (moss - 1.0)) * g.step(big, 0.35 - 0.2 * north - 0.1 * (moss - 1.0), 0.7) * min(1.0, 0.7 * moss))  # moss runs in patches, thickest on the north slope
        c = g.mix(c, shade(PAL['soot'], 0.7), soot * g.step(g.noise(g.p, 6, 3), 0.25, 0.7) * 0.8)                   # soot downwind of a chimney
        c = g.mix(c, shade(PAL['soot'], 0.8), g.step((su - 0.5).abs(), 0.46, 0.5))                                 # the joint between slates
        c = c * (0.62 + 0.38 * g.step(sv, 0.0, 0.18))                                                              # the shadow under the course above
        return Surf(c, sv * 0.01 - g.step((su - 0.5).abs(), 0.46, 0.5) * 0.006, g.mix(0.28, 0.6, k * g.step(sv, 0.2, 0.0)) + damp * 0.25, 0.0)
    return mats.custom(f'slate_{moss:g}', build, wear=0.0, grime=0.5, wet=0.25, seed=seed, **W)


def _slate_under(seed):
    """Dark grey roofing felt, seen through a missing slate."""
    def build(g):
        c = shade(PAL['steel'], 0.26) * (0.8 + 0.4 * g.noise(g.p, 12, 3))
        return Surf(c, 0.0, 0.2)
    return mats.custom('slate_under', build, wear=0.0, grime=0.5, wet=0.3, seed=seed % 5, **W)


def _roof_tarp(seed):
    def build(g):
        c = g.mix(shade(PAL['eel'], 1.5), shade(PAL['pewter'], 0.5), g.noise(g.p, 1.6, 3)) * (0.78 + 0.35 * g.noise(g.p, 28, 3))
        c = g.mix(c, shade(PAL['sedge'], 0.4), g.step(g.noise(g.p, 3, 4), 0.62, 0.8) * 0.5)
        return Surf(c, g.noise(g.p, 40, 2) * 0.004, 0.32)
    return mats.custom('roof_tarp', build, wear=0.25, grime=0.8, wet=0.5, seed=seed % 5, **W)


def _timber_dark(seed):
    """Old roof timber, wet and nearly black: battens and rafters seen through a hole."""
    return mats.worn_wood(wear=0.9, grime=0.95, wet=0.5, seed=seed % 3, **W)


def slate(bounds, ridge, rise, eave, seed, st):
    rng = np.random.default_rng(seed)
    P = Pitched(bounds, ridge, rise, eave)
    kit = _frame_mats(seed)
    ex, sw = 0.27, 0.30
    slope = math.hypot(P.run, rise)
    rows = int(slope / ex) + 1
    # slates go in groups where a gutter failed or a branch fell, and the repair is paler. Each hole is one ragged area with
    # nothing left in the middle, a rim of slipped and broken slates, battens and rafters bare, a dark underlay below.
    hits = [dict(t=rng.uniform(-P.along / 2, P.along / 2), h=rng.uniform(0.4, slope - 0.4), r=rng.uniform(0.7, 1.7), ph=rng.uniform(0, 6.3),
                 tear=rng.random() < 0.5, side=int(rng.integers(2))) for _ in range(int(P.along * slope / 28) + 1)]
    if _SIGN is not None:                                                        # a hole, and the tarp over it, must not cover the roof's painted name
        for c in hits:
            if c['side'] == _SIGN[0] and abs(c['h'] - slope / 2) < _SIGN[3] / 2 + c['r'] * 1.3 and abs(c['t']) < _SIGN[2] / 2 + c['r'] * 1.3:
                c['side'] = 1 - _SIGN[0]
    if st.get('collapse') and ridge == 'x':                                      # one room whose ceiling and roof have come in: a big hole, bare to the sky
        gx0, gy0, gx1, gy1 = st['collapse']
        dy = -(gy0 + gy1) / 2 - P.cy
        hits.append(dict(t=(gx0 + gx1) / 2 - P.cx, h=slope - abs(dy) * slope / P.run, r=max(gx1 - gx0, gy1 - gy0) * 0.62, ph=1.3, tear=True, side=0 if dy > 0 else 1))
    newer = [(rng.uniform(-P.along / 2, P.along / 2), rng.uniform(0, slope), rng.uniform(0.8, 2.2)) for _ in range(int(P.along * slope / 40) + 1)]
    n_st = max(2, int(P.along / 8))                                              # the stacks are chosen once: the soot and the brick agree
    stacks = [dict(side=int(rng.integers(2)), d=rng.uniform(0.15, 0.7), t=-P.along / 2 + (i + 0.5) * P.along / n_st + rng.normal(0, 0.6),
                   w=rng.uniform(0.6, 1.1), pots=int(rng.integers(1, 4))) for i in range(n_st)]
    stacks[int(rng.integers(n_st))]['collapsed'] = bool(st.get('stack_down', True)) and n_st > 2
    for c in stacks:
        c['h'] = slope - c['d'] * slope / P.run                                  # height up the slope, as the slates are laid

    def soot_at(side, t, h):
        """Soot streams down-slope from each stack on its own side and thins smoothly; none below a stack's own height by a fixed edge."""
        v = 0.0
        for c in stacks:
            if c['side'] != side:
                continue
            below = c['h'] - h
            fall = math.exp(-below / 3.0) if below > 0 else math.exp(-(below / 0.6) ** 2)
            v = max(v, math.exp(-((t - c['t']) / (0.9 + 0.35 * max(below, 0.0))) ** 2) * fall)
        return v * st.get('soot', 1.0)

    def q(c, t, h):
        """Distance to a hole's centre as a share of its ragged radius: under 1 is inside."""
        ang = math.atan2(h - c['h'], t - c['t'])
        rr = c['r'] * (0.82 + 0.22 * math.sin(2 * ang + c['ph']) + 0.12 * math.sin(5 * ang + 2 * c['ph']))
        return math.hypot(t - c['t'], h - c['h']) / rr

    def sag(side, t, h):
        return sum(0.08 * math.exp(-(q(c, t, h) / 1.5) ** 2) for c in hits if c['side'] == side)

    def at(side, t, h, lift=0.0):
        d = (slope - h) * P.run / slope                                       # horizontal distance from the ridge
        x, y, z = P.at(side, d, t)
        return x, y, P.z(d) + lift - sag(side, t, h)

    cover = dict(V=[], F=[], K=[], SU=[], SV=[], D=[], N=[], S=[])
    under = dict(V=[], F=[])
    batten = dict(V=[], F=[])
    rafter = dict(V=[], F=[])

    def quad(buf, corners):
        base = len(buf['V'])
        buf['V'] += corners
        e1, e2 = np.subtract(corners[1], corners[0]), np.subtract(corners[2], corners[1])
        buf['F'].append([base, base + 1, base + 2, base + 3] if np.cross(e1, e2)[2] > 0 else [base, base + 3, base + 2, base + 1])
    for side in (0, 1):
        north = 1.0 if (side == 0 and ridge == 'x') or (ridge == 'y' and side == 1) else 0.0      # Blender +y is north
        for r in range(rows):
            h0 = r * ex
            if h0 >= slope:
                break
            h1 = min(h0 + ex + 0.05, slope)
            off = (r % 2) * sw / 2 + rng.uniform(-0.03, 0.03)
            ts = np.arange(-P.along / 2 - off, P.along / 2, sw)
            for t0 in ts:
                qm = min([q(c, t0 + sw / 2, h0 + ex / 2) for c in hits if c['side'] == side] + [9.0])
                if qm < 0.62 or rng.random() < (0.82 * (1.12 - qm) / 0.5 if qm < 1.12 else 0.004):
                    continue
                a, b = t0 + rng.normal(0, 0.004), t0 + sw - 0.006
                a, b = max(a, -P.along / 2), min(b, P.along / 2)
                if b - a < 0.05:
                    continue
                lift = rng.uniform(0.008, 0.02)
                top = h1
                slip = 0.0
                if qm < 1.3 and rng.random() < 0.35:                         # slipped down its nails, or snapped off short
                    slip = rng.uniform(0.04, 0.12)
                    lift += 0.015
                if qm < 1.2 and rng.random() < 0.25:
                    top = h0 + ex * rng.uniform(0.35, 0.8)
                    a, b = a + rng.uniform(0, 0.05), b - rng.uniform(0, 0.12)
                corners = [at(side, tt, hh, zz + 0.002 * rng.normal()) for (hh, tt, zz) in
                           ((h0 - slip, a, lift), (h0 - slip, b, lift), (top - slip, b, 0.0), (top - slip, a, 0.0))]
                quad(cover, corners)
                kk = rng.random() if not any(math.hypot(t0 - c[0], h0 - c[1]) < c[2] for c in newer) else 0.9 + 0.1 * rng.random()
                cover['K'] += [kk] * 4
                cover['SU'] += [0, 1, 1, 0]
                cover['SV'] += [0, 0, 1, 1]
                cover['D'] += [max(0.0, 1.0 - h0 / 1.0)] * 4                  # damp at the eave
                cover['N'] += [north] * 4
                cover['S'] += [soot_at(side, t0 + sw / 2, h0 + ex / 2)] * 4
        for c in (c for c in hits if c['side'] == side):                     # bare roof inside every hole of this slope
            n0, n1 = int((c['t'] - c['r'] * 1.4) / 0.1), int((c['t'] + c['r'] * 1.4) / 0.1)
            m0, m1 = int(max(0.0, c['h'] - c['r'] * 1.4) / 0.1), int(min(slope, c['h'] + c['r'] * 1.4) / 0.1)
            torn = 0.3 + 0.2 * c['r'] if c['tear'] else 0.0
            for i in range(n0, n1):
                for j in range(m0, m1):
                    t, h = (i + 0.5) * 0.1, (j + 0.5) * 0.1
                    if abs(t) > P.along / 2 - 0.05 or q(c, t, h) > 1.1 or q(c, t, h) < torn * 0.55:
                        continue
                    quad(under, [at(side, t - 0.05, h - 0.05, -0.035), at(side, t + 0.05, h - 0.05, -0.035),
                                 at(side, t + 0.05, h + 0.05, -0.035), at(side, t - 0.05, h + 0.05, -0.035)])
            if True:
                k = math.ceil(max(0.0, c['h'] - c['r'] * 1.4) / ex)
                while k * ex < min(slope, c['h'] + c['r'] * 1.4):         # battens every 0.27 m, across the slope
                    h = k * ex + 0.03
                    for tt in np.arange(c['t'] - c['r'] * 1.2, c['t'] + c['r'] * 1.2, 0.5):
                        if abs(tt) < P.along / 2 - 0.3 and q(c, tt + 0.25, h) < 1.0:
                            quad(batten, [at(side, tt, h - 0.025, -0.012), at(side, tt + 0.5, h - 0.025, -0.012),
                                          at(side, tt + 0.5, h + 0.025, -0.012), at(side, tt, h + 0.025, -0.012)])
                    k += 1
                tt = math.ceil((c['t'] - c['r'] * 1.4) / 0.5) * 0.5
                while tt < c['t'] + c['r'] * 1.4:                           # rafters every 0.5 m, up the slope, under the underlay
                    for h in np.arange(max(0.0, c['h'] - c['r'] * 1.2), min(slope, c['h'] + c['r'] * 1.2), 0.5):
                        if abs(tt) < P.along / 2 - 0.1 and q(c, tt, h + 0.25) < 1.0 and q(c, tt, h + 0.25) < torn * 0.7:
                            quad(rafter, [at(side, tt - 0.04, h, -0.075), at(side, tt + 0.04, h, -0.075),
                                          at(side, tt + 0.04, h + 0.5, -0.075), at(side, tt - 0.04, h + 0.5, -0.075)])
                    tt += 0.5
    # A grey underlay under the whole slope: a missing slate shows it, not the black of the room below. The cores of torn holes stay open.
    backing = dict(V=[], F=[])
    for side in (0, 1):
        for i in range(int(P.along / 0.5)):
            for j in range(int(slope / 0.5) + 1):
                t, h = -P.along / 2 + (i + 0.5) * 0.5, min(slope, (j + 0.5) * 0.5)
                if any(c['tear'] and c['side'] == side and q(c, t, h) < (0.3 + 0.2 * c['r']) * 0.55 for c in hits):
                    continue
                quad(backing, [at(side, t - 0.25, max(h - 0.25, 0.0), -0.1), at(side, t + 0.25, max(h - 0.25, 0.0), -0.1),
                               at(side, t + 0.25, min(h + 0.25, slope), -0.1), at(side, t - 0.25, min(h + 0.25, slope), -0.1)])
    out = [model.mesh(np.array(backing['V']), backing['F'], _slate_under(seed), name='slate_under', smooth=None)]
    out += [model.mesh(np.array(cover['V']), cover['F'], _slate_mat(seed % 7, st.get('moss', 1.0)), name='slates', smooth=None,
                      attrs={'k': cover['K'], 'su': cover['SU'], 'sv': cover['SV'], 'damp': cover['D'], 'north': cover['N'], 'soot': cover['S']})]
    if under['F']:
        out.append(model.mesh(np.array(under['V']), under['F'], _felt(seed % 5 + 40, wet=0.8, moss=0.0), name='underlay', smooth=None))
    if batten['F']:
        out.append(model.mesh(np.array(batten['V']), batten['F'], _timber_dark(seed), name='battens', smooth=None))
    if rafter['F']:
        out.append(model.mesh(np.array(rafter['V']), rafter['F'], _timber_dark(seed + 1), name='rafters', smooth=None))
    out += _ridge(P, rng, _sooty_brick(seed + 1, 0.42), 0.04, 0.02)
    out += _gutters(P, rng, mats.rusted_steel(clean=0.05, wear=0.6, grime=0.8, seed=seed % 3, **W), kit['steel'], breaks=True)
    def spot():
        return int(rng.integers(2)), rng.uniform(0.9, P.run - 1.0), rng.uniform(-P.along / 2 + 2, P.along / 2 - 2)
    for _ in range(max(1, int(P.along / 9))):
        out += _skylight(P, rng, *_clear_of_sign(spot, (0.5, 0.8)), kit, (0.5, 0.8), mono=True)
    for c in stacks:
        out += _chimney(P, rng, kit, c['side'], c['d'], c['t'], c['w'], c['pots'], c.get('collapsed', False))
    live = [c for c in stacks if not c.get('collapsed')]
    if st.get('stovepipe') and live:                                             # a flue pushed up one stack: someone still burns wood here
        c = live[0]
        x, y, z = P.at(c['side'], c['d'], c['t'])
        out.append(model.tube([(x + 0.1, y, z + 0.8), (x + 0.1, y, z + 1.7), (x + 0.16, y + 0.03, z + 2.3)], 0.07, kit['steel'], sides=10, per=2))
        out.append(model.lathe([(0, 0), (0.17, 0), (0.05, 0.12), (0, 0.13)], kit['steel'], (x + 0.16, y + 0.03, z + 2.36), segments=16, smooth=40))
    spare = hits[:int(st.get('tarp', 0)) + int(st.get('iron_patch', 0))]
    for k, c in enumerate(spare):
        d = max(0.2, (slope - c['h']) * P.run / slope)
        if k < int(st.get('tarp', 0)):                                           # a tarp roped over the worst hole, sagging into it
            out.append(P.box_on(_roof_tarp(seed + k), c['side'], d, c['t'], c['r'] * 2.6, c['r'] * 2.4, 0.02, 0.07, 0.01))
            for u in (-0.9, 0.0, 0.9):
                out.append(P.box_on(kit['wood'], c['side'], d + u * c['r'] * 0.45, c['t'], c['r'] * 2.7, 0.07, 0.05, 0.11, 0.01))
        else:                                                                    # sheets of iron nailed over it, a different grey each
            for j in range(2):
                out.append(P.box_on(mats.rusted_steel(clean=0.25 - 0.15 * j, wear=0.6, grime=0.95, seed=(seed + j) % 4, **W), c['side'], d + (j - 0.5) * 0.8, c['t'] + rng.normal(0, 0.3),
                                    rng.uniform(1.0, 1.6), rng.uniform(1.4, 2.0), 0.02, 0.06, 0.004))
    out += _patches(P, rng, int(P.along * P.run / 40), kit['ply'], kit['steel'], _felt(seed % 5 + 20, moss=0.1))
    return out


def grey_wood(seed, tar=0.0, board=0.16, axis='x'):
    """Timber gone half grey in the weather. The tarred ones are black along the lower boards and the weather side."""
    def build(g):
        s = mats.planks.surf(g, board=board, axis=axis)
        grey = g.mix(shade(PAL['pewter'], 0.7), shade(PAL['silt'], 0.8), g.noise(g.p, 3, 3))
        s.color = g.mix(s.color, grey * (0.8 + 0.4 * g.noise(g.p, 18, 4)), 0.55)
        if tar:
            s.color = g.mix(s.color, shade(PAL['soot'], 0.55), tar * g.step(g.noise(g.p, 2.2, 3), 0.3, 0.6))
            s.gloss = g.mix(s.gloss, 0.5, tar)
        return s
    return mats.custom('grey_wood', build, wear=0.8, grime=0.7, seed=seed, space='world')


# -- timber boards and tar paper ---------------------------------------------------------------------------------------


def timber(bounds, ridge, rise, eave, seed, st):
    rng = np.random.default_rng(seed)
    P = Pitched(bounds, ridge, rise, eave)
    kit = _frame_mats(seed)
    boards = grey_wood(seed % 5, tar=0.6 if seed % 3 == 0 else 0.0, board=None, axis='y' if ridge == 'x' else 'x')
    paper = _felt(seed % 5 + 30, roll=0.9, axis='y' if ridge == 'x' else 'x', moss=0.1)
    parts = []
    slope = math.hypot(P.run, rise)
    for side in (0, 1):
        t = -P.along / 2
        while t < P.along / 2 - 0.02:
            bw = min(rng.uniform(0.15, 0.24), P.along / 2 - t)
            L = slope + 0.12
            b = model.board(L, bw - 0.01, 0.022, boards, int(rng.integers(1e6)), warp=0.01)
            x, y, z = P.at(side, P.run / 2, t + bw / 2)
            tilt = P.tilt(side)
            b.location = (x, y, z + 0.01 + rng.uniform(0, 0.006))
            b.rotation_mode = 'ZXY'                                                    # turn onto the slope axis first, then tilt
            if ridge == 'x':
                b.rotation_euler = (math.radians(tilt[0]), 0, math.radians(90 + rng.normal(0, 0.8)))
            else:
                b.rotation_euler = (0, math.radians(tilt[1]), math.radians(rng.normal(0, 0.8)))
            parts.append(b)
            t += bw
    out = [model.join(parts, 'boards', smooth=60)]
    for _ in range(int(P.along * P.run / 4) + 1):                                      # tar paper laid in strips, torn
        side = int(rng.integers(2))
        out.append(P.box_on(paper, side, rng.uniform(0.3, P.run - 0.3), rng.uniform(-P.along / 2 + 0.4, P.along / 2 - 0.4),
                            rng.uniform(0.5, 1.1), rng.uniform(0.7, 1.6), 0.012, 0.03, 0.003))
    out += _ridge(P, rng, kit['iron'], 0.0)
    out += _gutters(P, rng, kit['iron'], kit['steel'], breaks=True)
    out += _patches(P, rng, 2, kit['ply'], kit['steel'], paper)
    for _ in range(int(rng.integers(0, 3))):                                           # stones and a tyre keep the paper down
        side = int(rng.integers(2))
        x, y, z = P.at(side, rng.uniform(0.4, P.run - 0.4), rng.uniform(-P.along / 2 + 0.4, P.along / 2 - 0.4))
        out.append(model.cylinder(0.3, 0.11, mats.rubber(wear=0.6, grime=0.8, **W), (x, y, z + 0.03), bevel=0.04, segments=20))
    return out


# -- flat roofs -------------------------------------------------------------------------------------------------------


def _felt(seed, wet=0.0, roll=1.0, axis='x', moss=0.25):
    """Bitumen felt in rolls (lib's bitumen with the moss turned down and bird lime, ponding stains and gravel added)."""
    def build(g):
        v = g.p.y if axis == 'x' else g.p.x
        big, mid, fine = g.noise(g.p, 0.8, 5), g.noise(g.p, 4.2, 6), g.noise(g.p, 28, 4)
        c = g.mix(shade(PAL['tarmac'], 0.55), shade(PAL['tarmac'], 1.3), big * 0.55 + mid * 0.45) * (0.8 + fine * 0.4)
        t = (v + (g.noise(g.p, 2, 4) - 0.5) * 0.07) / roll
        edge = (t.frac() - 0.5).abs() * roll
        seam = g.step(edge, roll / 2 - 0.05, roll / 2 - 0.01) * (0.35 + g.noise(g.p, 5, 4) * 0.65)
        c = c * (0.84 + g.rand(t.floor()) * 0.3)                                                   # every roll a different age
        c = g.mix(c, shade(PAL['soot'], 0.8), seam * 0.85)
        c = g.mix(c, shade(PAL['sedge'], 0.55), g.step(g.noise(g.p, 3, 6), 0.78, 1.0) * moss)
        pond = g.step(g.noise(g.p, 0.2, 3), 0.58, 0.8) * (0.6 + 0.4 * g.noise(g.p, 3, 3))      # two or three soft puddles to a roof, dark with a pale scum at the rim
        c = g.mix(c, shade(PAL['soot'], 0.5), pond * 0.55)
        c = g.mix(c, shade(PAL['silt'], 0.7), g.step(pond, 0.05, 0.25) * (1.0 - g.step(pond, 0.3, 0.5)) * 0.35)
        lime = g.step(g.noise(g.p, 9, 3), 0.78, 0.9) * g.step(g.noise(g.p, 1.3, 3), 0.55, 0.75)    # bird lime
        c = g.mix(c, shade(PAL['chalk'], 0.7), lime * 0.6)
        blister = g.step(g.cells(g.p, 2.3), 0.22, 0.05)
        return Surf(c, seam * 0.012 + blister * 0.02 + mid * 0.01 + fine * 0.003, 0.2 + seam * 0.45 + pond * 0.55 + (1 - big) * 0.1)
    return mats.custom('felt', build, wear=0.4, grime=0.6, wet=wet, seed=seed, **W)


def _deck_z(seed, w, h, cx, cy, sag):
    def z(x, y):
        return (fields.noise(x + cx, y + cy, 0.5, 3, seed) - 0.5) * sag
    return z


def flat(bounds, eave, seed, st, kind='bitumen'):
    rng = np.random.default_rng(seed)
    x0, y0, x1, y1 = bounds
    cx, cy, w, h = (x0 + x1) / 2, (y0 + y1) / 2, x1 - x0, y1 - y0
    kit = _frame_mats(seed)
    felt = _felt(seed % 6, wet=0.55)
    out = [model.grid((w, h), _deck_z(seed, w, h, cx, cy, 0.09), felt, 12, (cx, cy, eave))]
    t, up = 0.2, 0.3
    trim = kit['conc']
    out += [model.box((w, t, up), trim, (cx, y, eave - 0.05), bevel=0.025) for y in (y0 + t / 2, y1 - t / 2)]
    out += [model.box((t, h - 2 * t, up), trim, (x, cy, eave - 0.05), bevel=0.025) for x in (x0 + t / 2, x1 - t / 2)]
    dark = _felt(seed % 3 + 10, roll=1.5, moss=0.0)
    for _ in range(int(w * h / 30)):                                                        # darker repairs, laid in rolls
        a, b = rng.uniform(0.7, 2.4), rng.uniform(0.7, 1.4)
        px, py = rng.uniform(x0 + 1.2, x1 - 1.2), rng.uniform(y0 + 1.2, y1 - 1.2)
        out.append(model.box((a, b, 0.02), dark, (px, py, eave + 0.04), rng.normal(0, 1.5), 0.004))
    if kind == 'bitumen':
        for _ in range(max(1, int(w * h / 90))):                                            # rooflight lanterns
            px, py = rng.uniform(x0 + 2, x1 - 2), rng.uniform(y0 + 2, y1 - 2)
            lw, lh = rng.uniform(1.4, 2.4), rng.uniform(0.9, 1.3)
            out += [model.box((lw + 0.16, lh + 0.16, 0.18), kit['steel'], (px, py, eave + 0.03), 0, 0.012),
                    model.box((lw, lh, 0.05), kit['glass'], (px, py, eave + 0.2), 0, 0.004)]
            for u in np.linspace(-lw / 2 + 0.2, lw / 2 - 0.2, 4):
                out.append(model.box((0.03, lh, 0.04), kit['steel'], (px + u, py, eave + 0.24), 0, 0.004))
    for _ in range(max(2, int(w * h / 50))):                                                # vent pipes and cowls
        px, py = rng.uniform(x0 + 0.8, x1 - 0.8), rng.uniform(y0 + 0.8, y1 - 0.8)
        if rng.random() < 0.5:
            out.append(model.tube([(px, py, eave), (px, py, eave + rng.uniform(0.5, 0.9))], 0.05, kit['steel'], sides=8, per=0))
        else:
            out.append(_cowl(rng, (px, py, eave + 0.03), kit['iron'], 0.14))
    for _ in range(4):                                                                       # scuppers: stained runs at the low edge
        px = rng.uniform(x0 + 1, x1 - 1)
        out.append(model.box((0.35, 0.34, 0.08), kit['steel'], (px, y1 - 0.15 if rng.random() < 0.5 else y0 + 0.15, eave - 0.02), 0, 0.01))
    return out, (cx, cy, w, h, kit, rng)


def _panel_mat(seed, age, x0, pw, y0, y1, fans):
    """Galvanised panel: rust gathers at the standing seams, along the eave and in tapering streaks under each fan, not as boxes laid on top."""
    def build(g):
        s = mats.galvanised.surf(g, rust=0.05 + 0.4 * age)
        u = ((g.world.x - x0) / pw).frac()
        seam = g.step((u - 0.5).abs(), 0.4, 0.49)
        edge = (g.world.y - y0).abs().min((g.world.y - y1).abs())
        eaves = 1.0 - g.step(edge, 0.2, 1.7)
        ragged = g.step(g.noise(g.p, 5, 4), 0.3, 0.7)
        run = seam * ragged * (0.35 + 0.65 * age) + eaves * ragged * (0.5 + 0.5 * age)
        for fx, fy, ln in fans:                                      # a streak widens under the fan, then thins out and breaks up
            t = (g.world.y - fy) / ln
            inside = g.step(t, 0.0, 0.04) * (1.0 - g.step(t, 0.55, 1.0))
            wide = 0.2 * (1.0 - t.clamp() * 0.75)
            col = 1.0 - g.step((g.world.x - fx + (g.noise(g.p, 3, 3) - 0.5) * 0.12).abs(), wide * 0.5, wide)
            run = run.max(inside * col * g.step(g.noise(g.vec(g.p.x * 9.0, g.p.y * 1.4, 0.0), 1.0, 4), 0.25, 0.6))
        _, rc = mats._rust(g, 0.55)
        s.color = g.mix(s.color, rc * 0.8, run.clamp() * 0.85)
        tone = g.rand(((g.world.x - x0) / pw).floor())                                       # each panel its own shade, as if hung in different years
        grime = g.step(g.noise(g.vec(g.p.x * 2.5, g.p.y * 0.18, 0.0), 1.0, 4), 0.45, 0.8)    # long dark water streaks down the run
        s.color = s.color * (0.82 + 0.26 * tone) * (1.0 - 0.28 * grime * (0.4 + age))
        s.gloss = g.mix(s.gloss, 0.12, run.clamp())
        return s
    return mats.custom('panel_roof', build, wear=0.3 + 0.2 * age, grime=0.4 + 0.3 * age, seed=seed, **W)


def panel(bounds, eave, seed, st):
    """Standing-seam metal over a cold store: long panels, a condenser bank, pipe runs, a ladder."""
    rng = np.random.default_rng(seed)
    x0, y0, x1, y1 = bounds
    cx, cy, w, h = (x0 + x1) / 2, (y0 + y1) / 2, x1 - x0, y1 - y0
    kit = _frame_mats(seed)
    out = []
    pw = 1.0
    n = int(w / pw)
    px = x0 + w * 0.2
    fy = cy - h * 0.2 + 1.2
    fans = [(px + i * 3.4 + f, fy, rng.uniform(2.2, 4.0)) for i in range(3) for f in (-0.7, 0.7)]
    tiers = [_panel_mat(seed % 7 + k * 7, a, x0, w / n, y0, y1, fans) for k, a in enumerate((0.1, 0.25, 0.4))]
    pans = []
    for i in range(n):
        age = rng.random() ** 1.5 * 0.45                                                    # no panel past about 45% rust: old, not eaten through
        sheet = model.corrugated((h, pw - 0.015), tiers[min(2, int(age / 0.15))], pitch=0.5,
                                 depth=0.012, sag=0.012, seed=int(rng.integers(1e6)))
        model.place(sheet, (x0 + (i + 0.5) * w / n, cy, eave), (0, 0, 90 + rng.normal(0, 0.1)))
        pans.append(sheet)
    out.append(model.join(pans, 'panels', smooth=70))
    t = 0.2
    out += [model.box((w, t, 0.3), kit['conc'], (cx, y, eave - 0.05), bevel=0.025) for y in (y0 + t / 2, y1 - t / 2)]
    out += [model.box((t, h - 2 * t, 0.3), kit['conc'], (x, cy, eave - 0.05), bevel=0.025) for x in (x0 + t / 2, x1 - t / 2)]
    steel = mats.painted_steel(color='steel', rust=0.4, fade=0.7, wear=0.7, **W)
    dark = mats.rusted_steel(clean=0.0, wear=0.9, grime=1.0, seed=3, **W)
    tarp = _felt(seed % 5 + 30, wet=0.7, moss=0.05)
    uy = cy - h * 0.2
    for i in range(3):                                                                       # condenser bank: three in three different states
        ux = px + i * 3.4
        if i == 1:                                                                           # lid off, propped against the side, the coil showing
            out += [model.box((2.8, 2.2, 0.8), steel, (ux, uy, eave), 0, 0.03),
                    model.box((2.5, 1.9, 0.05), dark, (ux, uy, eave + 0.8), 0, 0.01)]
            lid = model.box((2.8, 2.2, 0.04), steel, bevel=0.01)
            model.place(lid, (ux + 0.2, uy - 1.7, eave + 0.55), (62, 0, 7))
            out.append(lid)
        else:
            turn = 11 if i == 2 else 0
            out += [model.box((2.8, 2.2, 1.1), steel, (ux, uy, eave), turn, 0.03)]
        for k, f in enumerate((-0.7, 0.7)):
            if i == 0 and k == 0:                                                            # fan gone: a black hole and a bent grille ring
                out += [model.cylinder(0.5, 0.02, dark, (ux + f, uy, eave + 1.1), bevel=0.005, segments=24)]
                continue
            if i == 1:
                continue
            c, sn = math.cos(math.radians(turn if i == 2 else 0)), math.sin(math.radians(turn if i == 2 else 0))
            fx, fyy = ux + f * c, uy + f * sn
            out += [model.cylinder(0.55, 0.06, kit['steel'], (fx, fyy, eave + 1.1), bevel=0.01, segments=28)]
            for a in range(0, 180, 45):
                out.append(model.box((1.05, 0.03, 0.03), kit['steel'], (fx, fyy, eave + 1.17), a + turn, 0.004))
        if i == 2:
            out.append(model.box((2.2, 1.7, 0.03), tarp, (ux, uy, eave + 1.16), 11, 0.01))
        mid = (ux + 3.0, cy - 1.0, eave + 0.5 - 0.14)                                        # the long run sags between its brackets
        out.append(model.tube([(ux, uy + 1.1, eave + 0.5), (ux, cy - 1.0, eave + 0.5), (ux + 1.5, cy - 1.0, eave + 0.45), mid, (ux + 4.5, cy - 1.0, eave + 0.42),
                               (ux + 6.0, cy - 1.0, eave + 0.5)], 0.06, kit['steel'], sides=8, per=2))
        out.append(model.cylinder(0.1, 0.16, kit['iron'], (ux + 3.0, cy - 1.0, eave + 0.37), bevel=0.01, segments=12))
    for _ in range(3):
        qx, qy = rng.uniform(x0 + 2, x1 - 2), rng.uniform(cy + 1, y1 - 1)
        out.append(_cowl(rng, (qx, qy, eave), kit['iron'], 0.16))
    return out


def slab(bounds, eave, seed, st):
    """A cast roof: concrete with a hatch, a vent stack, a ladder cage, and stains from the parapet."""
    out, (cx, cy, w, h, kit, rng) = flat(bounds, eave, seed, st, kind='slab')
    out.append(model.box((1.2, 1.2, 0.35), kit['conc'], (cx - w * 0.2, cy, eave), 0, 0.02))
    out.append(model.box((1.0, 1.0, 0.04), kit['steel'], (cx - w * 0.2, cy, eave + 0.35), 0, 0.01))
    out.append(model.tube([(cx + w * 0.25, cy, eave), (cx + w * 0.25, cy, eave + 1.1)], 0.08, kit['steel'], sides=10, per=0))
    return out


# One landmark per building: its name painted large on the roof, white on a dark board, so no two big roofs look alike from above.
SIGNS = (('north house', 'HOSTEL N', 'oxide'), ('south house', 'HOSTEL S', 'steel'), ('chandlery', 'CHANDLERY', 'bottle'),
         ('cannery', 'CANNERY', 'oxide'), ('cold store', 'COLD STORE', 'eel'), ('pump', 'PUMP', 'oxide'))


def _sign_mat(text, size, ground):
    art = fields.label(text, size)

    def build(g):
        ink = art.at(g)
        c = g.mix(shade(PAL[ground], 0.6), shade(PAL['chalk'], 0.85), ink)
        return Surf(c, ink * 0.002, 0.3)
    return mats.custom('roof_sign', build, wear=0.55, grime=0.7, wet=0.2, seed=3, space='object')


def _sign(r, bounds, ridge, rise, eave, seed):
    name = (r['name'] or '').lower()
    hit = next((t for key, *t in SIGNS if key in name), None)
    if not hit:
        return []
    text, ground = hit
    x0, y0, x1, y1 = bounds
    P = Pitched(bounds, ridge, rise, eave)
    width = min(0.62 * P.along, 11.0) if len(text) > 4 else min(0.5 * P.along, 5.0)
    size = width * 6 / (len(text) * 5.7 + 2)
    mat = _sign_mat(text, size, ground)
    across, up = width + 0.5, size * 1.5 + 0.3
    if rise > 0.0:
        side = seed % 2
        d = P.run * 0.5
        global _SIGN
        _SIGN = (side, d, across, up)
        return [P.box_on(mat, side, d, 0.0, across, up, 0.03, 0.05, 0.01)]
    # flat roofs: low in the picture, clear of the plant that stands in the middle
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    return [model.box((across, up, 0.04), mat, (cx, cy + (y1 - y0) * 0.22, eave + 0.1), 0, 0.01)]


def build(r, st, bounds, eave, seed):
    global _SIGN
    _SIGN = None
    return _sign(r, bounds, 'x' if r['w'] >= r['h'] else 'y', st.get('rise', 0.0), eave, seed) + _cover(r, st, bounds, eave, seed)


def _cover(r, st, bounds, eave, seed):
    kind = st['roof']
    ridge = 'x' if r['w'] >= r['h'] else 'y'
    if kind == 'corrugated':
        return corrugated(bounds, ridge, st['rise'], eave, seed, st)
    if kind == 'slate':
        return slate(bounds, ridge, st['rise'], eave, seed, st)
    if kind == 'timber':
        return timber(bounds, ridge, st['rise'], eave, seed, st)
    if kind == 'panel':
        return panel(bounds, eave, seed, st)
    if kind == 'slab':
        return slab(bounds, eave, seed, st)
    return flat(bounds, eave, seed, st)[0]
