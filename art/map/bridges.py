"""Timber crossings, built from the map's 'g' tiles: decks of loose boards on stringers and pile caps, kerbs, bearing sills.

build(m, win) returns nothing; it makes meshes. Each deck is a few merged meshes (one per board material), with every board
loose so the material varies it. Rails stay with the area files (bridge_rail); the kerb here is the edge beam they stand on.
"""
import math

import numpy as np

from lib import mats, model

import mapdata as md

DECK_TOP = 0.30
BOARD = 0.17                            # a board's width along the way
GAP = 0.02
BOARD_T = 0.06
STRINGER = (0.12, 0.24)                 # z range
CAP = (0.0, 0.12)
KERB_T = 0.12


class _Boxes:
    """Accumulates axis-aligned (but jittered) boxes as one numpy mesh."""

    def __init__(self):
        self.v, self.f, self.n = [], [], 0

    def add(self, cx, cy, z0, sx, sy, sz, yaw=0.0, lift=0.0, tilt=0.0):
        hx, hy = sx / 2, sy / 2
        cs = np.array([[-hx, -hy], [hx, -hy], [hx, hy], [-hx, hy]])
        c, s = math.cos(yaw), math.sin(yaw)
        cs = cs @ np.array([[c, s], [-s, c]])
        lo = np.array([z0 + lift] * 4)
        hi = np.array([z0 + lift + sz] * 4) + np.array([-tilt, -tilt, tilt, tilt])
        v = np.vstack([np.column_stack([cs[:, 0] + cx, cs[:, 1] + cy, lo]), np.column_stack([cs[:, 0] + cx, cs[:, 1] + cy, hi])])
        b = self.n
        self.v.append(v)
        self.f += [(b, b + 3, b + 2, b + 1), (b + 4, b + 5, b + 6, b + 7), (b, b + 1, b + 5, b + 4), (b + 1, b + 2, b + 6, b + 5),
                   (b + 2, b + 3, b + 7, b + 6), (b + 3, b, b + 4, b + 7)]
        self.n += 8

    def mesh(self, mat, name):
        if not self.n:
            return None
        return model.mesh(np.vstack(self.v), self.f, mat, name=name, smooth=0)


def _deck_mats(axis, seed):
    """Weathered grey, brown, tarred and fresh repair boards, tuned dark and wet: a deck that has stood in the weather for years.
    axis is the grain direction of the boards."""
    from lib.mats import PAL
    from lib.nodes import shade

    def make(name, tone, mix, grime, wet, k):
        def build(g):
            s = mats.planks.surf(g, board=None, axis=axis)
            grey = g.mix(shade(PAL['pewter'], 0.55), shade(PAL['soot'], 1.2), g.noise(g.p, 6, 3))
            s.color = g.mix(s.color * tone, grey, mix)
            # green slime in the gaps between the damp boards, rust weeping from the nails
            s.color = g.mix(s.color, shade(PAL['sedge'], 0.35), g.step(g.noise(g.p, 5, 4), 0.62, 0.9) * 0.45 * wet)
            return s
        return mats.custom(name, build, wear=0.85, grime=grime, wet=wet, seed=(seed + k) % 5, space='world')
    return [make('bridge_grey', 0.62, 0.45, 0.8, 0.25, 0), make('bridge_brown', 0.55, 0.15, 0.75, 0.3, 1),
            make('bridge_tar', 0.32, 0.25, 0.95, 0.6, 2), make('bridge_new', 0.95, 0.12, 0.45, 0.05, 3)]


def build(m, win):
    x0, y0, x1, y1 = win
    for i, b in enumerate(m.bridges()):
        if b['x1'] + 0.6 < x0 or b['x0'] - 0.6 > x1 or b['y1'] + 0.6 < y0 or b['y0'] - 0.6 > y1:
            continue
        if b['n'] <= 3 or min(b['x1'] - b['x0'], b['y1'] - b['y0']) <= 1:
            _plank(b, md.seed_at(b['x0'] * 3, b['y0'] * 3, 5))
        else:
            _deck(m, b, md.seed_at(b['x0'] * 3, b['y0'] * 3, 5))


def _frame_of(b):
    """(origin, L, W, along): game-tile origin of the deck's corner, its length along travel and its width."""
    if b['along'] == 'x':
        return (b['x0'], b['y0']), b['x1'] - b['x0'], b['y1'] - b['y0']
    return (b['x0'], b['y0']), b['y1'] - b['y0'], b['x1'] - b['x0']


def _xy(b, o, u, v):
    """Blender (x, y) of a point u along and v across the deck."""
    if b['along'] == 'x':
        return o[0] + u, -(o[1] + v)
    return o[0] + v, -(o[1] + u)


def _put(boxes, b, o, u, v, z0, su, sv, sz, **kw):
    """A box centred (u, v) with size su along and sv across."""
    x, y = _xy(b, o, u, v)
    if b['along'] == 'x':
        boxes.add(x, y, z0, su, sv, sz, **kw)
    else:
        boxes.add(x, y, z0, sv, su, sz, **kw)


def _deck(m, b, seed):
    rng = np.random.default_rng(seed)
    o, L, Wd = _frame_of(b)
    axis = 'y' if b['along'] == 'x' else 'x'
    deck_mats = _deck_mats(axis, seed)
    road = Wd >= 4.5 and L >= 6
    timber = mats.worn_wood(wear=0.9, grime=0.95, seed=seed % 3, space='world')
    beams = [_Boxes() for _ in range(2)]          # 0: sub-structure (dark, wet), 1: kerbs and sills
    plank = [_Boxes() for _ in deck_mats]
    over = 0.25                                       # the deck runs a little past the tiles onto the bank
    # pile caps, stringers and the piles under them: seen as the dark edge and the beam ends past the deck
    span = max(1, round(L / 3.0))
    caps = np.linspace(-0.15, L + 0.15, span + 1)
    for u in caps:
        _put(beams[0], b, o, u, Wd / 2, CAP[0], 0.26, Wd + 0.5, CAP[1] - CAP[0], yaw=rng.normal(0, 0.004))
        for v in (-0.12, Wd + 0.12) + tuple(np.arange(1.6, Wd - 0.8, 1.7)):
            _put(beams[0], b, o, u + rng.normal(0, 0.01), v, -0.6, 0.22, 0.22, 0.6 + CAP[0] + 0.03, yaw=rng.normal(0, 0.03))
    n_str = max(3, round(Wd / 1.1) + 1)
    for v in np.linspace(0.12, Wd - 0.12, n_str):
        _put(beams[0], b, o, L / 2, v, STRINGER[0], L + 0.5, 0.15, STRINGER[1] - STRINGER[0], yaw=rng.normal(0, 0.002))
    # boards across the way, split here and there, a few lifted, the odd one gone
    wheel = ([Wd * 0.26, Wd * 0.74] if road else [])
    u = -over + BOARD / 2
    repair = 0
    while u < L + over - BOARD / 2 + 1e-6:
        w = BOARD + rng.uniform(-0.03, 0.05)
        repair = repair - 1 if repair > 0 else (int(rng.integers(3, 7)) if rng.random() < 0.025 else 0)
        end = u < 0.3 or u > L - 0.3
        if rng.random() < (0.012 if road else 0.03) and not end:
            u += w + GAP
            continue
        edges = [-0.05, Wd + 0.05]
        if road:
            edges = [-0.05] + [e for wv in wheel for e in (wv - 0.5, wv + 0.5)] + [Wd + 0.05]
        elif rng.random() < 0.4:
            edges.insert(1, rng.uniform(0.25, 0.75) * Wd)
        for a, c in zip(edges, edges[1:]):
            gap = 0.02 if len(edges) > 2 else 0.0
            vc, vl = (a + c) / 2, c - a - gap
            worn = road and any(abs(vc - wv) < 0.55 for wv in wheel)
            if repair > 0:
                k = 3
            elif worn and rng.random() < 0.7:
                k = 2
            else:
                k = int(rng.choice([0, 0, 1, 1, 2]))
            lift = float(max(0.0, rng.normal(0.004, 0.006)))
            _put(plank[k], b, o, u, vc, DECK_TOP - BOARD_T, w, vl, BOARD_T, yaw=rng.normal(0, 0.006), lift=lift, tilt=rng.normal(0, 0.004))
        u += w + GAP
    # edge beams and bearing sills. Kerbs run the length, a gap left where the rails need none
    for v in (0.06, Wd - 0.06):
        _put(beams[1], b, o, L / 2, v, DECK_TOP, L + 0.5, 0.14, KERB_T, yaw=rng.normal(0, 0.002))
    for u in (-over + 0.1, L + over - 0.1):
        _put(beams[1], b, o, u, Wd / 2, 0.0, 0.26, Wd + 0.4, 0.22)                  # sill on the bank, the deck lands on it
    for bx, name in zip(beams, ('bridge_subs', 'bridge_kerb')):
        bx.mesh(timber, name)
    for k, (pb, mat) in enumerate(zip(plank, deck_mats)):
        pb.mesh(mat, f'bridge_deck{k}')
    _nails(b, o, L, Wd, rng, seed)


def _nails(b, o, L, Wd, rng, seed):
    """Nail heads in lines along the stringers: dots on every board, a few missing or sunk."""
    iron = mats.rusted_steel(clean=0.0, space='world', wear=0.7, grime=0.7)
    pts = []
    n_str = max(3, round(Wd / 1.1) + 1)
    for v in np.linspace(0.12, Wd - 0.12, n_str):
        for u in np.arange(0.1, L, BOARD + GAP + 0.01):
            if rng.random() < 0.88:
                x, y = _xy(b, o, u + rng.normal(0, 0.01), v + rng.normal(0, 0.01))
                pts.append((x, y, DECK_TOP + 0.002))
    if pts:
        model.nails(pts, iron, r=0.009, seed=seed)


def _plank(b, seed):
    """Boards laid along the way over a ditch, on two bearers. A crossing, not a structure: every board its own grey, one gone, one snapped."""
    rng = np.random.default_rng(seed)
    o, L, Wd = _frame_of(b)
    greys = [mats.planks(board=None, wear=0.95, grime=0.9, wet=0.3 + 0.1 * k, seed=(seed + k) % 4, space='world', axis='x' if b['along'] == 'x' else 'y')
             for k in range(3)]
    old = mats.worn_wood(wear=0.95, grime=0.95, seed=seed % 3, space='world')
    tops = [_Boxes() for _ in greys]
    top, sub = _Boxes(), _Boxes()
    pad = 0.45                                         # the planks reach onto the banks
    z = 0.12
    for u in (0.08, L - 0.08):
        _put(sub, b, o, u, Wd / 2, 0.0, 0.2, Wd + 0.3, 0.12)
    n = max(2, round(Wd / 0.24))
    wv = Wd / n
    gone = int(rng.integers(n)) if n > 3 else -1
    snapped = int(rng.integers(n))
    for i in range(n):
        if i == gone:
            continue
        ln = L + 2 * pad + rng.uniform(-0.08, 0.12)
        box = tops[(i + int(rng.integers(3))) % 3]
        if i == snapped:                               # broken across the middle: one half sunk into the ditch
            half = ln * 0.45
            _put(box, b, o, L / 2 - ln * 0.27, (i + 0.5) * wv, z, half, wv - GAP, 0.07, yaw=rng.normal(0, 0.02), tilt=rng.normal(0, 0.006))
            _put(box, b, o, L / 2 + ln * 0.27, (i + 0.5) * wv, z - 0.16, half, wv - GAP, 0.07, yaw=rng.normal(0, 0.05), tilt=0.12)
            continue
        _put(box, b, o, L / 2 + rng.normal(0, 0.03), (i + 0.5) * wv, z, ln, wv - GAP - rng.uniform(0, 0.02), 0.07,
             yaw=rng.normal(0, 0.012), lift=float(max(0.0, rng.normal(0.0, 0.01))), tilt=rng.normal(0, 0.006))
    for t, mt in zip(tops, greys):
        t.mesh(mt, 'plank_bridge')
    sub.mesh(old, 'plank_bearers')
