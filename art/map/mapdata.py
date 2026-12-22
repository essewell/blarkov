"""Brackwater as the baker sees it: tiles, building lookups, and the soft terrain fields that every layer of a chunk shares.

Coordinates. The game's y runs DOWN the screen, Blender's runs UP, so a game point (x, y) is the Blender point (x, -y).
Everything in this file works in GAME tiles, with row 0 at the top. Use `blender_area` and `bpoint` at the border.
Needs numpy and lib.fields (for noise), so it runs inside Blender.
"""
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
