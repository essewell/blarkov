"""Brackwater as the baker sees it: tiles, building lookups, and the soft terrain fields that every layer of a chunk shares.

Coordinates. The game's y runs DOWN the screen, Blender's runs UP, so a game point (x, y) is the Blender point (x, -y).
Everything in this file works in GAME tiles, with row 0 at the top. Use `blender_area` and `bpoint` at the border.
Needs numpy and lib.fields (for noise), so it runs inside Blender.
"""
import heapq
import json
import math
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[2]
MAP_JSON = ROOT / 'art' / 'map' / 'brackwater.json'
CHUNK = 8                       # tiles per chunk side (docs/ARCHITECTURE.md)
PPT = 64                        # ground and roof pixels per tile

# Ground classes in blend order. The first is what shows through everywhere else.
CLASSES = ('mud', 'gravel', 'conc', 'wood', 'road', 'grass', 'water')
GROUND = {'a': 'grass', 'b': 'mud', 'c': 'road', 'd': 'gravel', 'e': 'conc', 'f': 'wood', 'g': 'wood',
          'h': 'grass', 'i': 'water'}
WALLS = 'lm'                    # tiles that are a wall
SOLID_BUILT = 'lmjq'            # tiles a wall run is made of (walls, windows, doors)


def bpoint(x, y):
    return x, -y


def blender_area(x0, y0, x1, y1):
    """Game tile rectangle to Blender (x0, y0, x1, y1) with y0 < y1."""
    return x0, -y1, x1, -y0


def chunk_area(cx, cy):
    """Game tiles (x0, y0, x1, y1) of chunk cx, cy."""
    return cx * CHUNK, cy * CHUNK, (cx + 1) * CHUNK, (cy + 1) * CHUNK


def seed_at(x, y, salt=0):
    """A stable seed from a tile position, so a thing looks the same whichever chunk draws it."""
    return (int(x) * 7919 + int(y) * 104729 + salt * 1299709) & 0x7FFFFFFF


def box_blur(a, r, times=3):
    """Separable box blur of a 2D array, radius r pixels, `times` passes (3 is close to Gaussian)."""
    r = int(r)
    if r < 1:
        return a
    for _ in range(times):
        for ax in (0, 1):
            pad = [(r + 1, r) if i == ax else (0, 0) for i in (0, 1)]
            c = np.cumsum(np.pad(a, pad, mode='edge'), axis=ax)
            n = a.shape[ax]
            hi = np.take(c, np.arange(2 * r + 1, 2 * r + 1 + n), axis=ax)
            lo = np.take(c, np.arange(0, n), axis=ax)
            a = (hi - lo) / (2 * r + 1)
    return a


WARP_AMP = 0.35        # tiles. MapField.kt (WARP_AMP, warpX, warpY) uses the same numbers: the bank and the water tint must agree


def warp(x, y):
    """Where to look the tile mask up so water edges do not follow the tile grid: a smooth 0.35 tile shift over 4 tile waves."""
    dx = 0.5 * (np.sin(1.1 * x + 1.0 * y + 1.7) + np.sin(-0.6 * x + 1.4 * y + 4.1))
    dy = 0.5 * (np.sin(1.2 * x - 0.9 * y + 0.4) + np.sin(0.5 * x + 1.4 * y + 2.9))
    return x + WARP_AMP * dx, y + WARP_AMP * dy


MAX_SPAN = 12           # the longest run of bridge or fence tiles taken to stand over water (GameMap.kt MAX_SPAN)


def over_water(rows):
    """Water tiles as the renderer sees them (GameMap.wet): the water, and every bridge ('g') or fence ('k') tile in a run, along one axis,
    with water at both ends. The river goes on under a crossing, so it has no round end at every bridge."""
    h, w = len(rows), len(rows[0])
    wet = np.array([[c == 'i' for c in r] for r in rows])

    def bounded(x, y, dx, dy):
        x, y, n = x + dx, y + dy, 0
        while 0 <= x < w and 0 <= y < h and rows[y][x] in 'gk' and n < MAX_SPAN:
            x, y, n = x + dx, y + dy, n + 1
        return n < MAX_SPAN and 0 <= x < w and 0 <= y < h and rows[y][x] == 'i'
    for y in range(h):
        for x in range(w):
            if rows[y][x] in 'gk' and ((bounded(x, y, -1, 0) and bounded(x, y, 1, 0)) or (bounded(x, y, 0, -1) and bounded(x, y, 0, 1))):
                wet[y, x] = True
    return wet


def deck_tile(rows, wet):
    """Tiles the water must not climb over (MapField.isDeck): a bridge ('g'), a fence ('k') that stands in the water, or a fence that touches a bridge."""
    h, w = len(rows), len(rows[0])
    deck = np.zeros((h, w), dtype=bool)
    for y in range(h):
        for x in range(w):
            c = rows[y][x]
            if c == 'g':
                deck[y, x] = True
            elif c == 'k':
                near = any(rows[yy][xx] == 'g' for yy in range(max(0, y - 1), min(h, y + 2)) for xx in range(max(0, x - 1), min(w, x + 2)))
                deck[y, x] = bool(wet[y, x]) or near
    return deck


def fat_water(water_tile):
    """Water tiles that belong to a body at least three tiles across somewhere: its interior (every neighbour water) grown by two
    tiles, so a bump on a pond goes with the pond. Ditches are one tile wide, have no interior, and so are never in it."""
    p = np.pad(water_tile, 1, mode='edge')
    h, w = water_tile.shape
    inner = np.ones_like(water_tile)
    for dy in (0, 1, 2):
        for dx in (0, 1, 2):
            inner = inner & p[dy:dy + h, dx:dx + w]
    q = np.pad(inner, 2, mode='constant')
    grown = np.zeros_like(inner)
    for dy in range(5):
        for dx in range(5):
            grown = grown | q[dy:dy + h, dx:dx + w]
    return grown & water_tile


def water_mask(water_tile, x, y, res, deck=None):
    """The water as the renderer paints it (MapField.kt waterMask): the tile mask looked up through warp(), blurred, cut back to a
    clean edge and blurred again. Ditches use a small blur so a one tile cut stays a ditch; ponds, the basin and the river use a
    wide one, which turns their two and three tile steps into long diagonals. x, y are tile coordinates of a pixel grid at `res` per tile."""
    h, w = water_tile.shape
    wx, wy = warp(x, y)
    ix, iy = np.clip(np.floor(wx).astype(int), 0, w - 1), np.clip(np.floor(wy).astype(int), 0, h - 1)
    fat = fat_water(water_tile)

    def cut(a, lo, hi):
        t = np.clip((a - lo) / (hi - lo), 0, 1)
        return t * t * (3 - 2 * t)
    thin = box_blur((water_tile & ~fat)[iy, ix].astype(np.float32), round(6 / 16 * res), 2)
    wide = box_blur(fat[iy, ix].astype(np.float32), round(14 / 16 * res), 2)
    a = np.maximum(cut(thin, 0.3, 0.7), cut(wide, 0.38, 0.62))
    a = box_blur(a.astype(np.float32), round(4 / 16 * res), 2)
    if deck is not None:                                                   # the river runs on under a bridge, but the deck is cut off along a straight edge
        a = a * (1 - box_blur(deck[iy, ix].astype(np.float32), max(1, round(1 / 16 * res)), 2))
    return a


def distance(mask, res):
    """Distance in tiles from every pixel to the nearest True pixel of `mask` (res pixels per tile), by a chamfer sweep.
    Accurate to about 4%, which is plenty for shore bands. Pixels far from any True one get a large number."""
    big = 1e4
    d = np.where(mask, 0.0, big).astype(np.float64)
    h, w = d.shape
    ix = np.arange(w, dtype=np.float64)
    r2 = math.sqrt(2.0)

    def along(row, step):
        # propagate the minimum along the row: row[x] = min(row[x], row[x - 1] + 1)
        e = row - ix * step
        return np.minimum.accumulate(e) + ix * step

    for y in range(h):                                                  # top to bottom, left to right and back
        if y:
            up = d[y - 1]
            d[y] = np.minimum(d[y], up + 1)
            d[y, 1:] = np.minimum(d[y, 1:], up[:-1] + r2)
            d[y, :-1] = np.minimum(d[y, :-1], up[1:] + r2)
        d[y] = along(d[y], 1.0)
        d[y] = along(d[y][::-1], 1.0)[::-1]
    for y in range(h - 2, -1, -1):                                      # bottom to top
        dn = d[y + 1]
        d[y] = np.minimum(d[y], dn + 1)
        d[y, 1:] = np.minimum(d[y, 1:], dn[:-1] + r2)
        d[y, :-1] = np.minimum(d[y, :-1], dn[1:] + r2)
        d[y] = along(d[y], 1.0)
        d[y] = along(d[y][::-1], 1.0)[::-1]
    return (d / res).astype(np.float32)


def sample(arr, x, y, x0, y0, res):
    """Bilinear lookup in a field whose top-left is game (x0, y0) and which has `res` pixels per tile."""
    fx, fy = (np.asarray(x, float) - x0) * res - 0.5, (np.asarray(y, float) - y0) * res - 0.5
    h, w = arr.shape
    fx, fy = np.clip(fx, 0, w - 1), np.clip(fy, 0, h - 1)
    ix, iy = np.minimum(fx.astype(int), w - 2), np.minimum(fy.astype(int), h - 2)
    tx, ty = fx - ix, fy - iy
    return ((arr[iy, ix] * (1 - tx) + arr[iy, ix + 1] * tx) * (1 - ty) +
            (arr[iy + 1, ix] * (1 - tx) + arr[iy + 1, ix + 1] * tx) * ty)


class Map:
    def __init__(self, path=MAP_JSON):
        d = json.loads(Path(path).read_text())
        self.raw = d
        self.w, self.h = d['width'], d['height']
        self.rows = d['tiles']
        self.doors = {(o['x'], o['y']): o for o in d['doors']}
        self.containers, self.props, self.lights = d['containers'], d['props'], d['lights']
        self.roofs, self.areas, self.extracts = d['roofs'], d['areas'], d['extracts']
        self.base = self._resolve_base()
        self.water_tile = over_water(self.rows)
        self.deck_tile = deck_tile(self.rows, self.water_tile)
        self.moving_tile = np.zeros_like(self.water_tile)                         # the river and its basin; ponds and ditches stand still
        for b in self.water_bodies():
            xs, ys = [t[0] for t in b['tiles']], [t[1] for t in b['tiles']]
            if len(b['tiles']) >= 50 and max(max(xs) - min(xs), max(ys) - min(ys)) >= 8:
                for x, y in b['tiles']:
                    self.moving_tile[y, x] = True

    # -- tiles ------------------------------------------------------------------
    def tile(self, x, y):
        """Tile letter at (x, y). Outside the map the nearest edge tile continues, so borders have no cliff."""
        return self.rows[min(max(int(y), 0), self.h - 1)][min(max(int(x), 0), self.w - 1)]

    def inside(self, x, y):
        return 0 <= x < self.w and 0 <= y < self.h

    def roof_at(self, x, y):
        """The roof (building) whose rectangle holds tile (x, y), or None."""
        for r in self.roofs:
            if r['x'] <= x < r['x'] + r['w'] and r['y'] <= y < r['y'] + r['h']:
                return r
        return None

    def indoors(self, x, y):
        return self.roof_at(x, y) is not None and self.tile(x, y) not in WALLS + 'j'

    def _resolve_base(self):
        """Ground class index under every tile. Walls stand on concrete, doors on the floor of the room, and the
        remaining structures take the commonest class round them."""
        idx = {k: i for i, k in enumerate(CLASSES)}
        base = np.zeros((self.h, self.w), np.int8)
        loose = []
        for y in range(self.h):
            for x in range(self.w):
                t = self.rows[y][x]
                if t in GROUND:
                    base[y, x] = idx[GROUND[t]]
                elif t in WALLS or t == 'j':
                    base[y, x] = idx['conc']
                else:
                    loose.append((x, y))
        for x, y in loose:                      # q, k, n, o, p
            votes = np.zeros(len(CLASSES))
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, 1), (1, -1), (-1, -1)):
                t = self.tile(x + dx, y + dy)
                if t in GROUND and GROUND[t] != 'water':
                    votes[idx[GROUND[t]]] += 1
            if self.rows[y][x] == 'q':
                votes[idx['road']] = 0
            base[y, x] = int(votes.argmax()) if votes.any() else idx['grass']
        return base

    def runs(self, kinds):
        """Wall pieces for tiles in `kinds`: [(x0, y0, x1, y1, tile)] in tile corner coordinates, as centre lines of
        the 0.45 m wall. Horizontal pieces take whole tiles, vertical ones stop at the face of a horizontal wall so
        corners and T junctions never overlap. Windows and doors carry their own tile letter."""
        is_w = lambda x, y: self.tile(x, y) in kinds and self.inside(x, y)
        horiz = {}
        for y in range(self.h):
            for x in range(self.w):
                if not is_w(x, y):
                    continue
                east, west = is_w(x + 1, y), is_w(x - 1, y)
                north, south = is_w(x, y - 1), is_w(x, y + 1)
                horiz[(x, y)] = east or west or not (north or south)
        out = []
        for y in range(self.h):                                  # horizontal runs, cut where the tile letter changes
            x = 0
            while x < self.w:
                if horiz.get((x, y)):
                    t, e = self.tile(x, y), x
                    while horiz.get((e + 1, y)) and self.tile(e + 1, y) == t:
                        e += 1
                    out.append((x, y + 0.5, e + 1, y + 0.5, t, 'h'))
                    x = e + 1
                else:
                    x += 1
        gap = 0.5 - 0.225
        for x in range(self.w):                                  # vertical runs between the horizontal walls
            y = 0
            while y < self.h:
                if is_w(x, y) and not horiz[(x, y)]:
                    t, e = self.tile(x, y), y
                    while is_w(x, e + 1) and not horiz[(x, e + 1)] and self.tile(x, e + 1) == t:
                        e += 1
                    top = y - (gap if horiz.get((x, y - 1)) else 0)
                    bot = e + 1 + (gap if horiz.get((x, e + 1)) else 0)
                    out.append((x + 0.5, top, x + 0.5, bot, t, 'v'))
                    y = e + 1
                else:
                    y += 1
        return out

    # -- soft fields --------------------------------------------------------------
    def class_fields(self, win, res, noise, seed=0, amp=0.9, soft=0.22):
        """Per ground class, a 0..1 weight over the tile rectangle `win` at `res` pixels per tile. Weights add to 1.
        The edge between two classes wanders (amp, in tiles) and is soft (soft, in tiles), so no terrain ever stops
        on a straight tile edge (art bible section 5). `noise(x, y, scale, octaves, seed)` is lib.fields.noise."""
        x0, y0, x1, y1 = win
        wpx, hpx = round((x1 - x0) * res), round((y1 - y0) * res)
        xs, ys = x0 + (np.arange(wpx) + 0.5) / res, y0 + (np.arange(hpx) + 0.5) / res
        X, Y = np.meshgrid(xs, ys)
        wx = X + (noise(X, Y, 0.6, 3, seed + 3) - 0.5) * amp + (noise(X, Y, 3.1, 2, seed + 5) - 0.5) * 0.25
        wy = Y + (noise(X, Y, 0.6, 3, seed + 4) - 0.5) * amp + (noise(X, Y, 3.1, 2, seed + 6) - 0.5) * 0.25
        ix = np.clip(np.floor(wx).astype(int), 0, self.w - 1)
        iy = np.clip(np.floor(wy).astype(int), 0, self.h - 1)
        cls = self.base[iy, ix]
        f = np.stack([box_blur((cls == k).astype(np.float32), max(1, round(soft * res))) for k in range(len(CLASSES))])
        f = np.clip(f, 0, None)
        f /= np.maximum(f.sum(0), 1e-6)
        return {k: f[i] for i, k in enumerate(CLASSES)}

    def sequential(self, fields):
        """Turn partition weights into 'over' masks for blending in CLASSES order: the first class is the backdrop and
        each later one is laid over what is below it with weight w / (sum of weights so far)."""
        total, out = 0.0, {}
        for k in CLASSES:
            total = total + fields[k]
            out[k] = np.clip(fields[k] / np.maximum(total, 1e-6), 0, 1).astype(np.float32)
        return out

    # -- water --------------------------------------------------------------------------------------------------------
    def water_bodies(self):
        """Connected bodies of WATER tiles: [{'tiles': [(x, y)], 'flow': (fx, fy), 'id': n}] with `flow` the unit direction
        the current runs along the body's long axis (south or east). Cached."""
        if hasattr(self, '_bodies'):
            return self._bodies
        seen, out = set(), []
        for y in range(self.h):
            for x in range(self.w):
                if not self.water_tile[y, x] or (x, y) in seen:
                    continue
                st, tiles = [(x, y)], []
                seen.add((x, y))
                while st:
                    cx, cy = st.pop()
                    tiles.append((cx, cy))
                    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                        q = (cx + dx, cy + dy)
                        if self.inside(*q) and q not in seen and self.water_tile[q[1], q[0]]:
                            seen.add(q)
                            st.append(q)
                pts = np.array(tiles, float) + 0.5
                c = np.cov((pts - pts.mean(0)).T) if len(tiles) > 2 else np.eye(2)
                vals, vecs = np.linalg.eigh(c)
                f = vecs[:, int(np.argmax(vals))]
                if f[1] < -1e-6 or (abs(f[1]) <= 1e-6 and f[0] < 0):
                    f = -f
                out.append({'id': len(out), 'tiles': tiles, 'flow': (float(f[0]), float(f[1]))})
        self._bodies = out
        return out

    def bridges(self):
        """Timber crossings: [{'x0', 'y0', 'x1', 'y1', 'along': 'x'|'y', 'rails': bool}] in tile corner coordinates. A deck takes
        in the fence rows beside it, because the rails stand on the deck's edge beams."""
        if hasattr(self, '_bridges'):
            return self._bridges
        seen, out = set(), []
        for y in range(self.h):
            for x in range(self.w):
                if self.rows[y][x] != 'g' or (x, y) in seen:
                    continue
                st, c = [(x, y)], []
                seen.add((x, y))
                while st:
                    cx, cy = st.pop()
                    c.append((cx, cy))
                    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                        q = (cx + dx, cy + dy)
                        if self.inside(*q) and q not in seen and self.rows[q[1]][q[0]] == 'g':
                            seen.add(q)
                            st.append(q)
                xs, ys = [p[0] for p in c], [p[1] for p in c]
                b = {'x0': min(xs), 'y0': min(ys), 'x1': max(xs) + 1, 'y1': max(ys) + 1}
                b['along'] = 'x' if b['x1'] - b['x0'] > b['y1'] - b['y0'] else 'y'
                if b['x1'] - b['x0'] == b['y1'] - b['y0'] or max(b['x1'] - b['x0'], b['y1'] - b['y0']) <= 3:   # a plank over a ditch crosses the water
                    wx = sum(1 for yy in range(b['y0'], b['y1']) if self.tile(b['x0'] - 1, yy) == 'i' or self.tile(b['x1'], yy) == 'i')
                    wy = sum(1 for xx in range(b['x0'], b['x1']) if self.tile(xx, b['y0'] - 1) == 'i' or self.tile(xx, b['y1']) == 'i')
                    b['along'] = 'y' if wx > wy else 'x'
                b['n'] = len(c)
                if b['along'] == 'x':                    # fence rows north and south of a deck that runs east-west
                    for key, dy in (('y0', -1), ('y1', 0)):
                        row = b['y0'] - 1 if dy == -1 else b['y1']
                        if sum(1 for xx in range(b['x0'], b['x1']) if self.tile(xx, row) == 'k') >= max(1, (b['x1'] - b['x0']) // 2):
                            b[key] += dy if dy == -1 else 1
                else:
                    for key, dx in (('x0', -1), ('x1', 0)):
                        col = b['x0'] - 1 if dx == -1 else b['x1']
                        if sum(1 for yy in range(b['y0'], b['y1']) if self.tile(col, yy) == 'k') >= max(1, (b['y1'] - b['y0']) // 2):
                            b[key] += dx if dx == -1 else 1
                out.append(b)
        self._bridges = out
        return out

    # -- where people walk ----------------------------------------------------------------------------------------------
    def _walk_cost(self):
        cost = {'a': 1.5, 'b': 1.1, 'c': 0.8, 'd': 1.0, 'e': 0.8, 'f': 0.8, 'g': 0.7, 'h': 5.0, 'q': 0.8}
        grid = np.full((self.h, self.w), np.inf)
        for y in range(self.h):
            for x in range(self.w):
                grid[y, x] = cost.get(self.rows[y][x], np.inf)
        for p in self.props:
            if not p['solid']:
                continue
            c, s_ = math.cos(math.radians(p['rot'])), math.sin(math.radians(p['rot']))
            r = max(p['w'], p['h']) / 2 + 1
            for yy in range(int(p['y'] - r), int(p['y'] + r) + 1):
                for xx in range(int(p['x'] - r), int(p['x'] + r) + 1):
                    if not self.inside(xx, yy):
                        continue
                    dx, dy = xx + 0.5 - p['x'], yy + 0.5 - p['y']
                    if abs(dx * c + dy * s_) < p['w'] / 2 + 0.2 and abs(-dx * s_ + dy * c) < p['h'] / 2 + 0.2:
                        grid[yy, xx] = np.inf
        return grid

    def _route(self, grid, start, goal):
        """A* over 8 neighbours, no corner cutting. Returns the tile list or None."""
        def hfun(p):
            return 0.7 * math.hypot(p[0] - goal[0], p[1] - goal[1])
        open_, best, came = [(hfun(start), 0.0, start)], {start: 0.0}, {}
        while open_:
            _, g, cur = heapq.heappop(open_)
            if cur == goal:
                out = [cur]
                while cur in came:
                    cur = came[cur]
                    out.append(cur)
                return out[::-1]
            if g > best.get(cur, 1e9):
                continue
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (1, -1), (-1, 1), (-1, -1)):
                q = (cur[0] + dx, cur[1] + dy)
                if not self.inside(*q) or not np.isfinite(grid[q[1], q[0]]):
                    continue
                if dx and dy and not (np.isfinite(grid[cur[1], q[0]]) and np.isfinite(grid[q[1], cur[0]])):
                    continue
                step = (grid[q[1], q[0]] + grid[cur[1], cur[0]]) / 2 * (1.414 if dx and dy else 1.0)
                if g + step < best.get(q, 1e9):
                    best[q] = g + step
                    came[q] = cur
                    heapq.heappush(open_, (g + step + hfun(q), g + step, q))
        return None

    def trails(self):
        """Where feet have worn the ground: polylines [(x, y)...] in tile coordinates with a `weight` (1 a lone trail, up to 4
        for the busiest). Doors, extracts and spawns are the places people walk between; each is joined to its two nearest
        neighbours by the cheapest walk, so trails follow roads when they can and cut across grass when they must. Cached."""
        if hasattr(self, '_trails'):
            return self._trails
        grid = self._walk_cost()
        nodes = []
        for (x, y), d in self.doors.items():
            sides = ((x, y - 1), (x, y + 1)) if d['wall'] == 'ew' else ((x - 1, y), (x + 1, y))
            for sx, sy in sides:
                if not self.roof_at(sx, sy) and np.isfinite(grid[min(max(sy, 0), self.h - 1), min(max(sx, 0), self.w - 1)]):
                    nodes.append((sx, sy))
        for e in self.extracts:
            nodes.append((int(e['x'] + e['w'] / 2), int(e['y'] + e['h'] / 2)))
        for sx, sy in self.raw['playerSpawns'] + self.raw['pmcSpawns']:
            nodes.append((int(sx), int(sy)))
        nodes = [n for n in dict.fromkeys(nodes) if np.isfinite(grid[n[1], n[0]])]
        edges = set()
        for i, a in enumerate(nodes):
            near = sorted(range(len(nodes)), key=lambda j: math.hypot(nodes[j][0] - a[0], nodes[j][1] - a[1]))[1:4]
            for j in near:
                edges.add((min(i, j), max(i, j)))
        use, routes = np.zeros((self.h, self.w)), []
        for i, j in sorted(edges):
            r = self._route(grid, nodes[i], nodes[j])
            if r:
                routes.append(r)
                for x, y in r:
                    use[y, x] += 1
        out = []
        for r in routes:
            pts = np.array([(x + 0.5, y + 0.5) for x, y in r], float)
            if len(pts) > 2:                                      # round the corners of the tile walk
                for _ in range(2):
                    q = pts[:-1] * 0.75 + pts[1:] * 0.25
                    r_ = pts[:-1] * 0.25 + pts[1:] * 0.75
                    pts = np.concatenate([pts[:1], np.column_stack([q, r_]).reshape(-1, 2), pts[-1:]])
            tiles = [min(max(int(p[0]), 0), self.w - 1) + self.w * min(max(int(p[1]), 0), self.h - 1) for p in pts[::4]]
            traffic = float(np.median([use.ravel()[t] for t in tiles])) if tiles else 1.0
            out.append({'pts': [(float(a), float(b)) for a, b in pts], 'weight': min(4.0, traffic)})
        self._trails = out
        return out

    def flow_field(self):
        """Unit current direction per tile, (h, w, 2), smooth across the map so a bend turns the current gradually. Tiles far from
        any water get south."""
        if hasattr(self, '_flow'):
            return self._flow
        fx, fy = np.zeros((self.h, self.w), np.float32), np.zeros((self.h, self.w), np.float32)
        for b in self.water_bodies():
            for x, y in b['tiles']:
                fx[y, x], fy[y, x] = b['flow']
        fx, fy = box_blur(fx, 2, 3), box_blur(fy, 2, 3)
        n = np.hypot(fx, fy)
        out = np.stack([np.where(n > 1e-4, fx / np.maximum(n, 1e-6), 0.0), np.where(n > 1e-4, fy / np.maximum(n, 1e-6), 1.0)], -1)
        self._flow = out.astype(np.float32)
        return self._flow

    def indoor_trails(self):
        """Wear inside buildings: from each door to the nearest other doors of the same roof, over the floor. [(x, y)...] polylines."""
        if hasattr(self, '_itrails'):
            return self._itrails
        grid = np.full((self.h, self.w), np.inf)
        base = self._walk_cost()
        for r in self.roofs:
            grid[r['y']:r['y'] + r['h'], r['x']:r['x'] + r['w']] = base[r['y']:r['y'] + r['h'], r['x']:r['x'] + r['w']]
        grid[np.isfinite(grid)] = 1.0
        out = []
        for r in self.roofs:
            nodes = []
            for (x, y), d in self.doors.items():
                if not (r['x'] <= x < r['x'] + r['w'] and r['y'] <= y < r['y'] + r['h']):
                    continue
                for sx, sy in (((x, y - 1), (x, y + 1)) if d['wall'] == 'ew' else ((x - 1, y), (x + 1, y))):
                    if self.indoors(sx, sy) and np.isfinite(grid[sy, sx]):
                        nodes.append((sx, sy))
            for i, a in enumerate(nodes):
                for j in sorted(range(len(nodes)), key=lambda k: math.hypot(nodes[k][0] - a[0], nodes[k][1] - a[1]))[1:3]:
                    if i < j or i not in sorted(range(len(nodes)), key=lambda k: math.hypot(nodes[k][0] - nodes[j][0], nodes[k][1] - nodes[j][1]))[1:3]:
                        route = self._route(grid, a, nodes[j])
                        if route and len(route) > 1:
                            out.append([(x + 0.5, y + 0.5) for x, y in route])
        self._itrails = out
        return out
