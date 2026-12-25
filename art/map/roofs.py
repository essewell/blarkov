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


def _frame_mats(seed):
    return dict(
        iron=mats.galvanised(rust=0.55, wear=0.6, grime=0.6, seed=seed % 5, **W),
        steel=mats.rusted_steel(clean=0.1, wear=0.5, grime=0.7, seed=seed % 4, **W),
        wood=mats.worn_wood(wear=0.85, grime=0.7, seed=seed % 3, **W),
        glass=mats.glass(dirt=0.9),
        brick=mats.brick(wear=0.7, grime=0.9, seed=seed % 5, **W),
        conc=mats.concrete(crack=0.6, stain=0.8, grime=0.8, wear=0.7, seed=seed % 5, **W),
        ply=mats.planks(board=None, wear=0.8, grime=0.8, wet=0.4, seed=seed % 4, **W),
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
    return out


def _cowl(rng, at, mat, r=0.17):
    prof = [(0, 0), (r * 0.45, 0), (r * 0.45, 0.35), (r * 1.4, 0.5), (r * 1.1, 0.6), (r * 0.3, 0.62), (0, 0.62)]
    o = model.lathe(prof, mat, at, segments=24, smooth=40)
    return o


def _chimney(P, rng, mat, side, d, t):
    """A brick stack with a lead apron, a cap and two pots, standing on the slope."""
    x, y, z = P.at(side, d, t)
    w, dp = rng.uniform(0.75, 1.0), rng.uniform(0.6, 0.8)
    stack = model.box((w, dp, 1.0), mat['brick'], (x, y, z - 0.25), bevel=0.02)
    cap = model.box((w + 0.12, dp + 0.12, 0.08), mat['brick'], (x, y, z + 0.76), bevel=0.01)
    pots = [model.cylinder(0.11, 0.38, mats.rusted_steel(clean=0.3, seed=int(rng.integers(5)), **W), (x + o, y, z + 0.82), bevel=0.01, segments=14)
            for o in (-w * 0.22, w * 0.22)]
    return [stack, cap] + pots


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
                if rng.random() < st.get('missing', 0.05) * 0.5:
                    continue
                L = hi - lo
                mid = (lo + hi) / 2                                                     # distance down the slope from the ridge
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
    for _ in range(int(P.along / 8) + 1):
        out += _skylight(P, rng, int(rng.integers(2)), rng.uniform(0.8, P.run - 1.0), rng.uniform(-P.along / 2 + 1.5, P.along / 2 - 1.5), kit)
    for _ in range(int(P.along / 6)):
        side, d, t = int(rng.integers(2)), rng.uniform(0.6, P.run - 0.8), rng.uniform(-P.along / 2 + 1, P.along / 2 - 1)
        x, y, z = P.at(side, d, t)
        out.append(_cowl(rng, (x, y, z), kit['steel']))
    return out


# -- slate ------------------------------------------------------------------------------------------------------------


def _slate_mat(seed):
    def build(g):
        k = g.attr('k')
        su, sv = g.attr('su'), g.attr('sv')
        big = g.noise(g.p, 0.9, 5)
        base = g.mix(shade(PAL['steel'], 0.55), shade(PAL['eel'], 1.15), g.noise(g.p, 3, 3) * 0.55)
        base = base * (0.75 + 0.5 * g.noise(g.p, 0.28, 3))                                                         # broad bands of old and weathered slate
        c = g.mix(base * 0.75, base * 1.25, k)
        c = g.mix(c, shade(PAL['pewter'], 0.9), g.step(g.noise(g.p, 18, 4), 0.62, 0.82) * 0.5 * k)                  # silvered, pale lichen
        c = g.mix(c, shade(PAL['sedge'], 0.55), g.step(g.noise(g.p, 4, 5), 0.55, 0.85) * g.step(big, 0.35, 0.7) * 0.7)  # moss runs in patches
        c = g.mix(c, shade(PAL['soot'], 0.8), g.step((su - 0.5).abs(), 0.46, 0.5))                                 # the joint between slates
        c = c * (0.62 + 0.38 * g.step(sv, 0.0, 0.18))                                                              # the shadow under the course above
        return Surf(c, sv * 0.01 - g.step((su - 0.5).abs(), 0.46, 0.5) * 0.006, g.mix(0.28, 0.6, k * g.step(sv, 0.2, 0.0)), 0.0)
    return mats.custom('slate', build, wear=0.0, grime=0.5, wet=0.25, seed=seed, **W)


def slate(bounds, ridge, rise, eave, seed, st):
    rng = np.random.default_rng(seed)
    P = Pitched(bounds, ridge, rise, eave)
    kit = _frame_mats(seed)
    ex, sw = 0.27, 0.30
    slope = math.hypot(P.run, rise)
    rows = int(slope / ex) + 1
    V, F, K, SU, SV = [], [], [], [], []
    # slates go in groups where a gutter failed or a branch fell, and the repair is paler: keep a few damage centres
    hits = [(rng.uniform(-P.along / 2, P.along / 2), rng.uniform(0, slope), rng.uniform(0.5, 1.6)) for _ in range(int(P.along * slope / 28) + 1)]
    newer = [(rng.uniform(-P.along / 2, P.along / 2), rng.uniform(0, slope), rng.uniform(0.8, 2.2)) for _ in range(int(P.along * slope / 40) + 1)]
    for side in (0, 1):
        for r in range(rows):
            h0 = r * ex
            if h0 >= slope:
                break
            h1 = min(h0 + ex + 0.05, slope)
            off = (r % 2) * sw / 2 + rng.uniform(-0.03, 0.03)
            ts = np.arange(-P.along / 2 - off, P.along / 2, sw)
            for t0 in ts:
                near = lambda pts: any(math.hypot(t0 - c[0], h0 - c[1]) < c[2] for c in pts)
                if rng.random() < (0.55 if near(hits) else 0.004):
                    continue
                a, b = t0 + rng.normal(0, 0.004), t0 + sw - 0.006
                a, b = max(a, -P.along / 2), min(b, P.along / 2)
                if b - a < 0.05:
                    continue
                lift = rng.uniform(0.008, 0.02)
                corners = []
                for (hh, tt, zz) in ((h0, a, lift), (h0, b, lift), (h1, b, 0.0), (h1, a, 0.0)):
                    d = (slope - hh) * P.run / slope                         # horizontal distance from the ridge
                    corners.append(P.at(side, d, tt)[:2] + (P.z(d) + zz + 0.002 * rng.normal(),))
                base = len(V)
                V += corners
                e1, e2 = np.subtract(corners[1], corners[0]), np.subtract(corners[2], corners[1])
                F.append([base, base + 1, base + 2, base + 3] if np.cross(e1, e2)[2] > 0 else [base, base + 3, base + 2, base + 1])
                kk = rng.random() if not near(newer) else 0.9 + 0.1 * rng.random()
                K += [kk] * 4
                SU += [0, 1, 1, 0]
                SV += [0, 0, 1, 1]
    out = [model.mesh(np.array(V), F, _slate_mat(seed % 7), name='slates', smooth=None, attrs={'k': K, 'su': SU, 'sv': SV})]
    out += _ridge(P, rng, mats.brick(wear=0.6, grime=0.95, seed=seed % 4, **W), 0.04, 0.02)
    out += _gutters(P, rng, mats.rusted_steel(clean=0.05, wear=0.6, grime=0.8, seed=seed % 3, **W), kit['steel'], breaks=True)
    for _ in range(max(1, int(P.along / 9))):
        out += _skylight(P, rng, int(rng.integers(2)), rng.uniform(0.9, P.run - 1.0), rng.uniform(-P.along / 2 + 2, P.along / 2 - 2), kit, (0.5, 0.8), mono=True)
    n = max(2, int(P.along / 8))
    for i in range(n):
        out += _chimney(P, rng, kit, int(rng.integers(2)), rng.uniform(0.15, 0.7), -P.along / 2 + (i + 0.5) * P.along / n + rng.normal(0, 0.6))
    out += _patches(P, rng, int(P.along * P.run / 40), kit['ply'], kit['iron'], _felt(seed % 5 + 20, moss=0.1))
    return out


# -- timber boards and tar paper ---------------------------------------------------------------------------------------


def timber(bounds, ridge, rise, eave, seed, st):
    rng = np.random.default_rng(seed)
    P = Pitched(bounds, ridge, rise, eave)
    kit = _frame_mats(seed)
    boards = mats.planks(board=None, wear=0.85, grime=0.8, wet=0.35, seed=seed % 5, axis='y' if ridge == 'x' else 'x', **W)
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
    out += _patches(P, rng, 2, kit['ply'], kit['iron'], paper)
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
        pond = g.step(g.noise(g.p, 0.55, 4), 0.55, 0.75)                                          # where water stands the felt is pale and scummed
        c = g.mix(c, shade(PAL['silt'], 0.62), pond * 0.45)
        lime = g.step(g.noise(g.p, 9, 3), 0.78, 0.9) * g.step(g.noise(g.p, 1.3, 3), 0.55, 0.75)    # bird lime
        c = g.mix(c, shade(PAL['chalk'], 0.7), lime * 0.6)
        blister = g.step(g.cells(g.p, 2.3), 0.22, 0.05)
        return Surf(c, seam * 0.012 + blister * 0.02 + mid * 0.01 + fine * 0.003, 0.2 + seam * 0.45 + pond * 0.3 + (1 - big) * 0.1)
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
    felt = _felt(seed % 6, wet=0.7)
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


def panel(bounds, eave, seed, st):
    """Standing-seam metal over a cold store: long panels, a condenser bank, pipe runs, a ladder."""
    rng = np.random.default_rng(seed)
    x0, y0, x1, y1 = bounds
    cx, cy, w, h = (x0 + x1) / 2, (y0 + y1) / 2, x1 - x0, y1 - y0
    kit = _frame_mats(seed)
    out = []
    pw = 1.0
    n = int(w / pw)
    pans = []
    for i in range(n):
        sheet = model.corrugated((h, pw - 0.015), mats.galvanised(rust=0.35, wear=0.5, grime=0.7, seed=int(rng.integers(8)), **W), pitch=0.5,
                                 depth=0.012, sag=0.012, seed=int(rng.integers(1e6)))
        model.place(sheet, (x0 + (i + 0.5) * w / n, cy, eave), (0, 0, 90 + rng.normal(0, 0.1)))
        pans.append(sheet)
    out.append(model.join(pans, 'panels', smooth=70))
    t = 0.2
    out += [model.box((w, t, 0.3), kit['conc'], (cx, y, eave - 0.05), bevel=0.025) for y in (y0 + t / 2, y1 - t / 2)]
    out += [model.box((t, h - 2 * t, 0.3), kit['conc'], (x, cy, eave - 0.05), bevel=0.025) for x in (x0 + t / 2, x1 - t / 2)]
    steel = mats.painted_steel(color='steel', rust=0.4, fade=0.7, wear=0.7, **W)
    px = x0 + w * 0.2
    for i in range(3):                                                                       # condenser bank: box, fan grille, hot pipe
        ux = px + i * 3.4
        out += [model.box((2.8, 2.2, 1.1), steel, (ux, cy - h * 0.2, eave), 0, 0.03)]
        for f in (-0.7, 0.7):
            out += [model.cylinder(0.55, 0.06, kit['steel'], (ux + f, cy - h * 0.2, eave + 1.1), bevel=0.01, segments=28)]
            for a in range(0, 180, 45):
                out.append(model.box((1.05, 0.03, 0.03), kit['steel'], (ux + f, cy - h * 0.2, eave + 1.17), a, 0.004))
        out.append(model.tube([(ux, cy - h * 0.2 + 1.1, eave + 0.5), (ux, cy - 1.0, eave + 0.5), (ux + 6.0, cy - 1.0, eave + 0.5)], 0.06, kit['steel'], sides=8, per=0))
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


def build(r, st, bounds, eave, seed):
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
