"""Terrain for one window of the map: soft class fields, decals, the ground shader, the heightfield, grass, rubble, trunks.

Everything that is random is keyed on a position (a lattice cell, a tile), never on the chunk, so two chunks that both see
a blade of grass or a stone draw the same one and the seam between them vanishes.
"""
import math

import numpy as np

import bpy  # noqa: F401  (this module only runs inside Blender)
from lib import fields, foliage, mats, model
from lib.fields import noise
from lib.mats import PAL, Surf
from lib.nodes import shade

import fieldset
import mapdata as md
from fieldset import Fields, smooth

RES = 32            # field pixels per tile (3 cm). Fine enough for a 64 px per tile bake
MARGIN = 2.0        # tiles of world built past the rendered chunk, for occlusion and for things that cross the seam
TERRAIN_SEED = 7


# -- helpers ----------------------------------------------------------------------------------------------------------


def lattice(bounds, density, seed):
    """Stratified points (one per cell of 1/sqrt(density) metres) over Blender-space bounds, and five per-point random
    numbers. The same cell gives the same point in every chunk."""
    x0, y0, x1, y1 = bounds
    cell = 1.0 / math.sqrt(density)
    I, J = np.meshgrid(np.arange(math.floor(x0 / cell), math.ceil(x1 / cell)),
                       np.arange(math.floor(y0 / cell), math.ceil(y1 / cell)))
    I, J = I.ravel(), J.ravel()
    u, v = fields._lattice(I, J, seed * 7 + 1), fields._lattice(I, J, seed * 7 + 2)
    P = np.column_stack([(I + u) * cell, (J + v) * cell])
    R = np.column_stack([fields._lattice(I, J, seed * 7 + 3 + k) for k in range(5)])
    keep = (P[:, 0] >= x0) & (P[:, 0] < x1) & (P[:, 1] >= y0) & (P[:, 1] < y1)
    return P[keep], R[keep]


def window_for(chunk, margin=MARGIN):
    x0, y0, x1, y1 = chunk
    return x0 - margin, y0 - margin, x1 + margin, y1 + margin


def mask(name, arr, win):
    gx0, gy0 = win[0], win[1]
    return fields.Mask(name, lambda x, yb: md.sample(arr, x, -yb, gx0, gy0, RES), md.blender_area(*win), ppm=RES)


# -- the bundle of fields a window shares -------------------------------------------------------------------------------


class Ground:
    """All the soft information about the earth in a window. Build it, let the decor add to it, then call finish()."""

    def __init__(self, m, win, seed=TERRAIN_SEED):
        self.m, self.win, self.seed = m, win, seed
        self.F = Fields(win, RES, noise)
        self.cls = m.class_fields(win, RES, noise, seed)
        self.indoor = np.zeros((self.F.h, self.F.w), np.float32)
        self.deck = np.zeros((self.F.h, self.F.w), np.float32)           # 1 under a timber crossing
        self._water()
        self._standard()
        self._trails()

    # water ---------------------------------------------------------------------------------------------------------------
    def _water(self):
        """The renderer paints water from the tile map looked up through a gentle warp and rounded off (render/MapField.kt, same
        formula as md.water_mask), and tints the baked picture with it. Everything here uses that same mask, so the bank we draw sits where the water will be, and
        what the baked picture holds is the bed, the current and the shore, which the renderer leaves alone."""
        m, F, win = self.m, self.F, self.win
        ix = np.clip(np.floor(F.X).astype(int), 0, m.w - 1)
        iy = np.clip(np.floor(F.Y).astype(int), 0, m.h - 1)
        rt = md.water_mask(m.water_tile, F.X, F.Y, RES)
        mv = md.box_blur(m.moving_tile[iy, ix].astype(np.float32), round(5 / 16 * RES), 2)       # 1 in the river's current, 0 in ponds and ditches
        under = np.zeros_like(rt)
        x0, y0 = win[0], win[1]
        for b in m.bridges():
            if b['x1'] < win[0] - 1 or b['x0'] > win[2] + 1 or b['y1'] < win[1] - 1 or b['y0'] > win[3] + 1:
                continue
            rect = (F.X >= b['x0']) & (F.X < b['x1']) & (F.Y >= b['y0']) & (F.Y < b['y1'])
            if b['along'] == 'x':
                a = m.water_tile[min(max(b['y0'] - 1, 0), m.h - 1), ix] | m.water_tile[min(b['y1'], m.h - 1), ix]
            else:
                a = m.water_tile[iy, min(max(b['x0'] - 1, 0), m.w - 1)] | m.water_tile[iy, min(b['x1'], m.w - 1)]
            under = np.maximum(under, np.where(rect & a, 1.0, 0.0))
            self.deck = np.maximum(self.deck, rect.astype(np.float32))
        under = md.box_blur(under.astype(np.float32), 6, 2) * (md.box_blur(self.deck, 2, 1) > 0.5)
        rt = np.maximum(rt, under)
        nz = noise(F.X, F.Y, 1.1, 4, self.seed + 81)
        wr = smooth(rt + (nz - 0.5) * 0.45, 0.32, 0.52).astype(np.float32)
        # bridges stand over water or silt, never over plank floor
        self.cls['mud'] = self.cls['mud'] + self.cls['wood'] * self.deck
        self.cls['wood'] = self.cls['wood'] * (1 - self.deck)
        keep = sum(v for k, v in self.cls.items() if k != 'water')
        for k in self.cls:
            self.cls[k] = self.cls[k] / np.maximum(keep, 1e-6) * (1 - wr)
        self.cls['water'] = wr
        self.rt = rt
        # distances to the water from the land and to the land from the water, in tiles
        self.dw = md.distance(rt > 0.5, RES)
        self.di = md.distance(rt <= 0.5, RES)
        bank = 1.0 - wr
        nz2 = noise(F.X, F.Y, 0.9, 3, self.seed + 82)
        F.put('water_depth', np.clip(rt + (noise(F.X, F.Y, 1.7, 3, self.seed + 83) - 0.5) * 0.3 * smooth(rt, 0.3, 0.8), 0, 1))
        # current streaks run along the long axis of the water, bent round with the banks
        fl = m.flow_field()
        fx = md.sample(fl[..., 0], F.X, F.Y, 0.0, 0.0, 1)
        fy = md.sample(fl[..., 1], F.X, F.Y, 0.0, 0.0, 1)
        n_ = np.maximum(np.hypot(fx, fy), 1e-6)
        fx, fy = fx / n_, fy / n_
        u, v = F.X * fx + F.Y * fy, -F.X * fy + F.Y * fx
        cur = noise(u * 0.16, v, 4.2, 4, self.seed + 90)
        cur2 = noise(u * 0.07, v, 1.5, 3, self.seed + 91)
        F.put('current', np.clip(0.5 + (cur - 0.5) * 1.6 + (cur2 - 0.5) * 0.9, 0, 1) * smooth(rt, 0.1, 0.4))
        shore = 1.0 - smooth(self.di, 0.12, 0.75)
        foam = smooth(noise(u * 0.22, v, 5.5, 4, self.seed + 92), 0.58, 0.78) * shore
        foam = foam * (0.2 + 0.8 * smooth(cur, 0.45, 0.8))                  # foam only where the water moves
        foam = np.maximum(foam, smooth(cur, 0.8, 0.95) * 0.25 * smooth(rt, 0.5, 0.9))
        F.put('foam', foam * smooth(rt, 0.15, 0.5) * smooth(mv, 0.4, 0.9))   # standing water gets none
        F.put('still', (1.0 - smooth(mv, 0.3, 0.8)) * smooth(rt, 0.3, 0.7))
        # the bank: a damp band of wet mud, the tide line of wrack, lobes of silt rippled in the shape of the shore
        F.put('wetbank', bank * (1 - smooth(self.dw, 0.05, 1.0 + 1.2 * nz2)))
        td = self.dw + (noise(F.X, F.Y, 2.2, 3, self.seed + 84) - 0.5) * 0.7
        wrack = noise(F.X, F.Y, 5.5, 3, self.seed + 85)
        F.put('tide', bank * np.maximum(smooth(np.abs(td - 1.45), 0.2, 0.05), 0.6 * smooth(np.abs(td - 0.8), 0.14, 0.04)) * smooth(wrack, 0.38, 0.62))
        lobe = smooth(noise(F.X, F.Y, 0.5, 3, self.seed + 86), 0.5, 0.7) * smooth(self.dw, 3.0, 0.3) * bank
        pat = 0.5 + 0.5 * np.sin(2 * math.pi * (self.dw * 4.2 + (noise(F.X, F.Y, 0.8, 3, self.seed + 87) - 0.5) * 1.8))
        F.put('ripple', lobe * pat)
        F.put('silt_lobe', lobe)
        # a bank of 0.4 to 0.6 tile: a wet black lip of mud at the edge, the water darkened under the overhang on the side the light
        # comes from (light from the north west), and a darker fringe of rank grass hanging over it
        sd = md.box_blur((self.dw - self.di).astype(np.float32), 4, 1)
        gy, gx = np.gradient(sd)
        facing = (-gx - gy) / (np.hypot(gx, gy) * 1.414 + 1e-6)
        F.put('undercut', smooth(facing, 0.15, 0.75) * (1 - smooth(np.abs(sd), 0.15, 0.55)))
        tongue = 0.3 + 0.7 * smooth(noise(F.X, F.Y, 1.2, 3, self.seed + 88), 0.32, 0.6)                   # silt tongues and reeds break the lip
        F.put('mudlip', bank * (1 - smooth(self.dw + (nz2 - 0.5) * 0.45, 0.1, 0.5)) * tongue)
        F.put('overhang', bank * smooth(self.dw + (nz2 - 0.5) * 0.4, 0.4, 0.7) * (1 - smooth(self.dw, 0.9, 1.4)))

    def _trails(self):
        """Wear from feet: bare compacted earth on the desire lines between doors, exits and spawns, and polished floor indoors."""
        m, F, win = self.m, self.F, self.win
        near = lambda pts, pad: any(win[0] - pad < p[0] < win[2] + pad and win[1] - pad < p[1] < win[3] + pad for p in pts)
        for i, t in enumerate(m.trails()):
            if near(t['pts'], 1.5):
                F.line('trail', t['pts'], 0.38 + 0.2 * t['weight'], 1.0, 0.55, 0.9, 400 + i, 'max')
        for i, t in enumerate(m.indoor_trails()):
            if near(t, 1.0):
                F.line('wear', t, 0.8, 0.6, 0.8, 0.8, 600 + i, 'max')
        g = self.cls
        # only earth shows a trail: grass is worn bare, mud is packed, gravel is scuffed; hard ground just gets polished
        ground = np.clip(g['grass'] + g['mud'] + g['gravel'] * 0.6, 0, 1) * (1 - self.indoor)
        F.layers['trail'] = F.get('trail') * ground

    # standard, map-driven decals ---------------------------------------------------------------------------------------
    def _standard(self):
        m, F, win = self.m, self.F, self.win
        x0, y0, x1, y1 = win
        ix = np.clip(np.floor(F.X).astype(int), 0, m.w - 1)
        iy = np.clip(np.floor(F.Y).astype(int), 0, m.h - 1)
        # indoors by tile, then blurred a little so the edge sits on the wall rather than a pixel boundary
        tile_in = np.zeros((m.h, m.w), np.float32)
        for r in m.roofs:
            tile_in[r['y']:r['y'] + r['h'], r['x']:r['x'] + r['w']] = 1
        for y in range(m.h):
            for x in range(m.w):
                if m.tile(x, y) in md.WALLS + 'j':
                    tile_in[y, x] = 0
        self.indoor = md.box_blur(tile_in[iy, ix], 3, 1).astype(np.float32)
        # road paint and ruts: centre line of every road band that is 3 to 6 tiles wide
        cx, cy = self._road_centres(x0, y0, x1, y1)
        self.road_centre = (cx, cy)
        road = self.cls['road']
        n = noise(F.X, F.Y, 7.0, 3, self.seed + 31)
        paint = np.zeros_like(road)
        rut = np.zeros_like(road)
        # East-west bands
        if cy is not None:
            lane = np.nan_to_num(cy[np.clip(np.floor(F.X).astype(int) - int(x0), 0, len(cy) - 1)], nan=-99)
            have = (lane > -90).astype(np.float32)
            d = np.abs(F.Y - lane)
            dash = smooth(np.abs(((F.X / 3.6) % 1.0) - 0.4), 0.30, 0.22)
            centre = smooth(d, 0.075, 0.045) * dash
            edge = smooth(np.abs(d - 1.78), 0.07, 0.04)
            wear = smooth(noise(F.X, F.Y, 9.0, 4, self.seed + 33), 0.38, 0.72)
            paint = np.maximum(paint, (centre * 0.9 + edge * 0.55) * wear * have * road)
            ruts = np.maximum(smooth(np.abs(d - 0.7), 0.24, 0.1), smooth(np.abs(d - 1.3), 0.2, 0.08))
            rut = np.maximum(rut, ruts * have * smooth(n, 0.25, 0.7) * road)
        # North-south bands
        if cx is not None:
            lane = np.nan_to_num(cx[np.clip(np.floor(F.Y).astype(int) - int(y0), 0, len(cx) - 1)], nan=-99)
            have = (lane > -90).astype(np.float32)
            d = np.abs(F.X - lane)
            dash = smooth(np.abs(((F.Y / 3.6) % 1.0) - 0.4), 0.30, 0.22)
            centre = smooth(d, 0.075, 0.045) * dash
            edge = smooth(np.abs(d - 1.28), 0.07, 0.04)
            wear = smooth(noise(F.X, F.Y, 9.0, 4, self.seed + 34), 0.38, 0.72)
            paint = np.maximum(paint, (centre * 0.9 + edge * 0.55) * wear * have * road)
            ruts = np.maximum(smooth(np.abs(d - 0.5), 0.2, 0.08), smooth(np.abs(d - 0.95), 0.2, 0.08))
            rut = np.maximum(rut, ruts * have * smooth(n, 0.25, 0.7) * road)
        F.put('chalk', paint)
        F.put('rut', rut * 0.8)
        # patches of newer tarmac on the road
        patch = smooth(noise(F.X, F.Y, 0.33, 2, self.seed + 36), 0.64, 0.7) * smooth(noise(F.X, F.Y, 2.5, 2, self.seed + 37), 0.3, 0.45)
        F.put('patch', patch * road)
        self._road_damage(road)
        self._grass_tone()
        self._rails()
        # puddles stand where it is not grass, not indoors, and the ground is low
        # Few and large: broad low ground, pulled into ruts and slab joints, with anything narrower than 0.4 tile opened away.
        joint = np.maximum(smooth(np.abs(((F.X + 0.0) / 3.0) % 1.0 - 0.5), 0.47, 0.495), smooth(np.abs(((F.Y + 0.0) / 3.0) % 1.0 - 0.5), 0.47, 0.495))
        low = noise(F.X, F.Y, 0.25, 3, self.seed + 21) + rut * 0.3 + joint * 0.06 * smooth(noise(F.X, F.Y, 0.5, 2, self.seed + 23), 0.5, 0.7) \
            + noise(F.X, F.Y, 1.3, 2, self.seed + 22) * 0.06
        outdoor = 1.0 - self.indoor
        hard = np.clip(1.0 - self.cls['grass'] * 1.2, 0, 1) * (1 - self.cls['water'])
        raw = smooth(low, 0.85, 0.9) * outdoor * hard
        open_ = smooth(md.box_blur(raw.astype(np.float32), round(0.2 * RES), 2), 0.4, 0.6)
        F.put('puddle', np.maximum(open_ * raw, self.pot_water))
        # leaf litter and dark earth under trees and bushes
        for ty in range(max(0, int(y0) - 1), min(m.h, int(y1) + 2)):
            for tx in range(max(0, int(x0) - 1), min(m.w, int(x1) + 2)):
                t = m.tile(tx, ty)
                if t == 'n':
                    F.disc('litter', tx + 0.5, ty + 0.5, 1.35, 0.9, 0.8, 0.5, md.seed_at(tx, ty, 3))
                    F.disc('ringdark', tx + 0.5, ty + 0.5, 0.62, 1.0, 0.6, 0.35, md.seed_at(tx, ty, 6))      # dark contact ring round the root flare
                elif t == 'h':
                    F.disc('litter', tx + 0.5, ty + 0.5, 0.95, 0.65, 0.8, 0.5, md.seed_at(tx, ty, 4))
        # crumbling tarmac edge: a ragged lip where the road meets anything else
        r = md.box_blur(self.cls['road'], 6, 2)
        F.put('lip', np.clip(4 * r * (1 - r), 0, 1) * smooth(noise(F.X, F.Y, 6, 4, self.seed + 40), 0.3, 0.6))

    def _cells(self, size, salt, chance):
        """Deterministic features, one per `size`-tile cell at most, placed by cell so every chunk agrees: (cx, cy, rng) per feature."""
        x0, y0, x1, y1 = self.win
        for j in range(int(math.floor(y0 / size)) - 1, int(math.ceil(y1 / size)) + 1):
            for i in range(int(math.floor(x0 / size)) - 1, int(math.ceil(x1 / size)) + 1):
                r = np.random.default_rng(md.seed_at(i * 5 + salt, j * 5 + salt, salt))
                if r.random() < chance:
                    yield (i + r.random()) * size, (j + r.random()) * size, r

    def _road_damage(self, road):
        """Utility cuts (rectangles of newer, darker tarmac with a crack round them) and potholes with a crumbled rim."""
        F, m = self.F, self.m
        hard = np.clip(self.cls['road'] + self.cls['conc'] * 0.5, 0, 1) * (1 - self.indoor)
        cut, cutedge, pot, rim = (np.zeros_like(road) for _ in range(4))
        for cx, cy, r in self._cells(5, 90, 0.5):
            hw, hh = r.uniform(0.35, 1.3), r.uniform(0.25, 0.75)
            if r.random() < 0.5:
                hw, hh = hh, hw
            sk = r.normal(0, 0.03)
            x, y = F.X - cx, F.Y - cy
            d = np.maximum(np.abs(x + sk * y) / hw, np.abs(y) / hh)
            wob = (noise(F.X, F.Y, 7.0, 2, self.seed + 91) - 0.5) * 0.05
            cut = np.maximum(cut, smooth(d + wob, 1.0, 0.94))
            cutedge = np.maximum(cutedge, smooth(np.abs(d + wob - 1.0), 0.06, 0.015) * smooth(noise(F.X, F.Y, 12.0, 3, self.seed + 92), 0.3, 0.55))
        loose = smooth(noise(F.X, F.Y, 14.0, 3, self.seed + 94), 0.58, 0.72)        # the rim survives in patches, about a third of it
        fill = np.zeros_like(road)
        for cx, cy, r in self._cells(3, 70, 0.33):
            # two to four overlapping lobes strung out along a wheel track, some of them full of water
            track = r.uniform(0, math.pi)
            lobes = int(r.integers(2, 5))
            wet = r.random() < 0.55
            n = np.full_like(road, 9.0)
            for k in range(lobes):
                off = (k - (lobes - 1) / 2) * r.uniform(0.35, 0.6)
                lx, ly = cx + math.cos(track) * off + r.normal(0, 0.08), cy + math.sin(track) * off + r.normal(0, 0.08)
                a, b = r.uniform(0.15, 0.4), r.uniform(0.12, 0.3)
                ang = track + r.normal(0, 0.5)
                x, y = F.X - lx, F.Y - ly
                u, v = (x * math.cos(ang) + y * math.sin(ang)) / a, (-x * math.sin(ang) + y * math.cos(ang)) / b
                n = np.minimum(n, np.hypot(u, v) + (noise(F.X, F.Y, 9.0, 3, self.seed + 93) - 0.5) * 0.5)
            pot = np.maximum(pot, smooth(n, 1.0, 0.72))
            rim = np.maximum(rim, smooth(np.abs(n - 1.12), 0.3, 0.06) * (1 - smooth(n, 0.95, 0.7)) * loose)
            if wet:
                fill = np.maximum(fill, smooth(n, 0.8, 0.5))
        self.pot_water = fill * hard
        F.put('cut', cut * hard)
        F.put('cutedge', cutedge * hard)
        F.put('pothole', pot * hard)
        F.put('rim', rim * hard)
        # tyre tracks along the road bands: two pale-then-dark polished lines that begin and end as vehicles did
        self.damage = pot * hard

    def _grass_tone(self):
        """Long tussock and short mown patches, dead straw, lush green where it is wet: fields the blades and the soil colour share."""
        F, m = self.F, self.m
        # 6 to 10 tile areas: every screen has one pale straw field and one dark rank one, with the small tussock still on top
        big = noise(F.X, F.Y, 0.13, 3, self.seed + 195)
        tuss = noise(F.X, F.Y, 0.55, 3, self.seed + 95) * 0.45 + big * 0.55
        mow = smooth(noise(F.X, F.Y, 0.11, 2, self.seed + 96), 0.5, 0.64) * (1 - smooth(self.dw, 1.0, 3.5))        # mown flat, but never at the water
        F.put('lush', smooth(noise(F.X, F.Y, 0.7, 3, self.seed + 97), 0.45, 0.7) * 0.35 + smooth(noise(F.X, F.Y, 0.1, 2, self.seed + 197), 0.55, 0.3) * 0.5
              + (1 - smooth(self.dw, 0.5, 2.5)) * 0.7)
        F.put('dead', np.clip(smooth(noise(F.X, F.Y, 0.12, 3, self.seed + 98), 0.5, 0.64) + smooth(noise(F.X, F.Y, 0.9, 3, self.seed + 198), 0.62, 0.8) * 0.3, 0, 1)
              * (1 - smooth(self.dw, 0.2, 2.0)))
        F.put('length', np.clip(0.3 + tuss * 1.0 - mow * 0.6 + (1 - smooth(self.dw, 0.4, 2.0)) * 0.4, 0.1, 1.5))

    def _rails(self):
        """A ballast and oil band under every rail_track, wider than the track, ragged at the shoulder."""
        F = self.F
        x0, y0, x1, y1 = self.win
        for p in self.m.props:
            if p['kind'] != 'rail_track' or p['x'] + p['w'] / 2 < x0 - 2 or p['x'] - p['w'] / 2 > x1 + 2 or abs(p['y'] - (y0 + y1) / 2) > (y1 - y0) / 2 + 3:
                continue
            a = math.radians(p['rot'])
            dx, dy = math.cos(a) * p['w'] / 2, math.sin(a) * p['w'] / 2
            F.line('ballast', [(p['x'] - dx, p['y'] - dy), (p['x'] + dx, p['y'] + dy)], 2.7, 1.0, 0.5, 0.35, md.seed_at(p['x'], p['y'], 8))
            F.line('oil', [(p['x'] - dx, p['y'] - dy), (p['x'] + dx, p['y'] + dy)], 1.0, 0.45, 0.8, 0.9, md.seed_at(p['x'], p['y'], 9))

    def _road_centres(self, x0, y0, x1, y1):
        """Per tile column the centre y of an east-west road band, per tile row the centre x of a north-south band
        (nan where there is none). Bands of 3 to 6 tiles only, so junctions and wide yards get no centre line."""
        m = self.m
        ncol, nrow = int(math.ceil(x1)) - int(x0) + 1, int(math.ceil(y1)) - int(y0) + 1
        cy, cx = np.full(ncol, np.nan), np.full(nrow, np.nan)
        for i in range(ncol):
            x = int(x0) + i
            if not 0 <= x < m.w:
                continue
            for run in _runs([m.tile(x, y) == 'c' for y in range(m.h)]):
                if 3 <= run[1] - run[0] <= 6:
                    cy[i] = (run[0] + run[1]) / 2
        for j in range(nrow):
            y = int(y0) + j
            if not 0 <= y < m.h:
                continue
            for run in _runs([m.tile(x, y) == 'c' for x in range(m.w)]):
                if 3 <= run[1] - run[0] <= 6:
                    cx[j] = (run[0] + run[1]) / 2
        return (cx if np.isfinite(cx).any() else None), (cy if np.isfinite(cy).any() else None)

    # -- finishing ---------------------------------------------------------------------------------------------------
    def boost(self, cls_name, arr):
        """Make a class stronger over a region (a mud flat, a dirt track). Call before finish()."""
        self.cls[cls_name] = np.clip(self.cls[cls_name] + arr, 0, 1.5)

    def finish(self):
        """Renormalise, make the shader masks and return the material."""
        total = sum(self.cls.values())
        self.cls = {k: v / np.maximum(total, 1e-6) for k, v in self.cls.items()}
        seq = self.m.sequential(self.cls)
        win, F = self.win, self.F
        self.masks = {k: mask('c_' + k, seq[k], win) for k in md.CLASSES[1:]}
        for name in ('chalk', 'rut', 'patch', 'puddle', 'litter', 'lip', 'oil', 'tracks', 'wear', 'dust', 'ink', 'water_depth', 'current', 'foam',
                     'wetbank', 'tide', 'ripple', 'trail', 'silt_lobe', 'cut', 'cutedge', 'pothole', 'rim', 'lush', 'dead', 'length', 'ballast', 'undercut', 'mudlip', 'overhang', 'ringdark', 'exitmark', 'rust', 'rug', 'still'):
            self.masks[name] = mask('f_' + name, F.get(name), win)
        self.masks['indoor'] = mask('f_indoor', self.indoor, win)
        self.masks['seam'] = mask('f_seam', np.clip(4 * md.box_blur(self.cls['grass'], 8, 2) * (1 - md.box_blur(self.cls['grass'], 8, 2)), 0, 1), win)
        return self.material()

    # -- the shader --------------------------------------------------------------------------------------------------
    def material(self):
        M = self.masks

        def build(g):
            node = lambda k, rag=0.0: M[k].node(g, rag)

            def edgy(k, wide=0.55, lo=0.34, hi=0.66, scale=11):
                """A class mask with a torn edge: threshold the soft field against noise, so no edge is a smooth gradient."""
                f = node(k)
                return g.step(f + (g.noise(g.p, scale, 5, 0.65) - 0.5) * wide + (g.noise(g.p, scale * 3.1, 3) - 0.5) * 0.25, lo, hi)
            mud = mats.silt.surf(g, stones=0.6)
            mud = Surf(mud.color * 0.86, mud.h, mud.gloss + 0.18)                           # tidal mud stays damp
            s = mud
            gravel = mats.gravel.surf(g, size=0.04)
            s = mats.blend(g, s, gravel, edgy('gravel'))
            bal = Surf(g.mix(shade(PAL['pewter'], 0.55), shade(PAL['soot'], 1.5), g.noise(g.p, 24, 4)) * g.mix(g.vec(1, 1, 1), g.vec(0.62, 0.66, 0.7), node('oil')),
                       gravel.h * 1.6, gravel.gloss)
            s = mats.blend(g, s, bal, g.step(node('ballast', 0.4), 0.3, 0.7))
            # concrete: slab joints every 3 m, dust and boot wear indoors
            conc = mats.concrete.surf(g, crack=0.55, stain=0.65)
            wob = (g.noise(g.p, 0.9, 3) - 0.5) * 0.35
            jx = (((g.world.x + wob) * (1 / 3.0) + 0.17).frac() - 0.5).abs()
            jy = (((g.world.y + wob * 1.3) * (1 / 3.0) + 0.41).frac() - 0.5).abs()
            gaps = g.step(g.noise(g.p, 1.4, 3), 0.34, 0.5)                                   # joints stop and start
            joint = g.step(jx, 0.486, 0.4975).max(g.step(jy, 0.486, 0.4975)) * gaps * (1.0 - node('indoor'))
            stain = g.step(g.noise(g.p, 0.55, 4), 0.45, 0.8)                                 # big damp patches on the slabs
            conc.color = g.mix(conc.color, conc.color * 0.7, stain * 0.55)
            conc.gloss = g.mix(conc.gloss, 0.45, stain * 0.5)
            conc.color = g.mix(conc.color, shade(PAL['soot'], 0.9), joint * 0.75)
            conc.h = conc.h - joint * 0.006
            s = mats.blend(g, s, conc, edgy('conc', 0.5, 0.36, 0.62))
            wood = mats.planks.surf(g, board=0.15)
            s = mats.blend(g, s, wood, edgy('wood', 0.3, 0.4, 0.55, 9))
            road = mats.tarmac.surf(g, crack=0.75, age=0.65)
            patch = node('patch')
            newer = Surf(road.color * 0.78, road.h + 0.004, road.gloss + 0.08)
            road = mats.blend(g, road, newer, patch * g.step(g.noise(g.p, 3, 3), 0.2, 0.5))
            cutm = Surf(road.color * g.mix(g.vec(0.62, 0.62, 0.64), g.vec(0.8, 0.78, 0.76), g.noise(g.p, 5, 3)), g.noise(g.p, 70, 2) * 0.004 + 0.004, road.gloss + 0.05)
            road = mats.blend(g, road, cutm, node('cut'))
            road.color = g.mix(road.color, shade(PAL['soot'], 0.55), node('cutedge') * 0.85)
            road.h = road.h - node('cutedge') * 0.004
            pit = node('pothole', 0.25)
            road.color = g.mix(road.color, shade(PAL['soot'], 0.5) * g.mix(g.vec(1, 1, 1), g.vec(0.7, 0.8, 0.85), g.noise(g.p, 18, 3)), g.step(pit, 0.15, 0.6) * 0.85)
            road.color = g.mix(road.color, shade(PAL['pewter'], 0.95), node('rim') * 0.55 * (1.0 - g.step(pit, 0.3, 0.6)))
            road.gloss = g.mix(road.gloss, 0.8, g.step(pit, 0.3, 0.8))
            road.h = road.h - g.step(pit, 0.15, 0.7) * 0.03 + node('rim') * 0.006
            s = mats.blend(g, s, road, edgy('road', 0.6, 0.4, 0.58, 14))
            # the crumbling lip of the tarmac: grit, silt, broken edge
            lip = node('lip') * node('road') * (1.0 - node('conc'))
            grit = Surf(g.mix(shade(PAL['silt'], 0.8), shade(PAL['pewter'], 0.7), g.noise(g.p, 30, 3)), g.noise(g.p, 40, 3) * 0.02,
                        0.15)
            s = mats.blend(g, s, grit, (lip * 1.3).clamp())
            turf = mats.sedge.surf(g)
            turf.color = g.mix(turf.color, shade(PAL['sedge'], 0.5) * g.vec(0.8, 1.0, 0.8), node('lush') * 0.45)
            turf.color = g.mix(turf.color, shade(PAL['sedge_dry'], 0.95), node('dead') * 0.75)
            s = mats.blend(g, s, turf, edgy('grass', 0.9, 0.4, 0.58, 7))
            s = mats.blend(g, s, self._bed(g, node), node('water', 0.0))
            # three steps of value outdoors: road and wet mud darkest, grass in the middle, dry silt and worn slab lightest, with
            # tone drifting over 6 to 12 tiles so no field is one flat colour
            out = 1.0 - node('indoor')
            drift = 0.82 + 0.36 * g.noise(g.p, 0.11, 3) + (g.noise(g.p, 0.07, 2) - 0.5) * 0.24
            s.color = s.color * (1.0 + (drift - 1.0) * out * (1.0 - node('water')))
            s.color = s.color * (1.0 - node('road') * 0.2 * out) * (1.0 + node('conc') * 0.1 * out)
            s.color = s.color * (1.0 + g.step(g.noise(g.p, 0.2, 3), 0.55, 0.8) * (1.0 - node('road')) * (1.0 - node('grass')) * (1.0 - node('conc')) * 0.12 * out)
            # trodden earth: grass worn through, mud packed hard
            soil = Surf(g.mix(shade(PAL['silt'], 0.78), shade(PAL['silt'], 1.05), g.noise(g.p, 21, 4)), g.noise(g.p, 36, 3) * 0.01, 0.16)
            tr = node('trail', 0.55)
            s = mats.blend(g, s, soil, g.step(tr, 0.22, 0.5))
            s.color = g.mix(s.color, s.color * 0.8, g.step(tr, 0.5, 0.9) * g.step(g.noise(g.p, 12, 4), 0.4, 0.8) * 0.5)     # darker where the soil is packed
            # the shore: damp mud, silt lobes combed into ripples, the line the tide left
            lobe = node('silt_lobe') * (1.0 - node('water'))
            s.color = g.mix(s.color, g.mix(shade(PAL['silt'], 0.62), shade(PAL['silt'], 0.95), g.noise(g.p, 15, 4)), g.step(lobe, 0.25, 0.7) * 0.7)
            rip = node('ripple')
            s.color = s.color * (1.0 - (1.0 - g.step(rip, 0.25, 0.8)) * node('silt_lobe') * 0.22)
            s.h = s.h + rip * node('silt_lobe') * 0.012
            wetb = node('wetbank', 0.35) * (1.0 - node('water'))
            s.color = g.mix(s.color, s.color * g.vec(0.5, 0.56, 0.56), g.step(wetb, 0.12, 0.7) * 0.85)
            s.gloss = g.mix(s.gloss, 0.86, g.step(wetb, 0.1, 0.6))
            s.color = g.mix(s.color, shade(PAL['soot'], 0.7) * g.vec(0.9, 1.0, 1.0), g.step(node('mudlip', 0.4), 0.25, 0.7) * 0.85)      # the wet black lip
            s.gloss = g.mix(s.gloss, 0.92, g.step(node('mudlip', 0.4), 0.3, 0.7))
            s.color = s.color * (1.0 - node('undercut') * 0.5)
            s.color = g.mix(s.color, shade(PAL['sedge'], 0.36), g.step(node('overhang', 0.5), 0.3, 0.7) * (1.0 - node('road')) * 0.5)
            wrack = node('tide', 0.45) * g.step(g.noise(g.p, 40, 3), 0.3, 0.6)
            s.color = g.mix(s.color, g.mix(shade(PAL['rust_dark'], 0.55), shade(PAL['sedge_dry'], 0.5), g.noise(g.p, 26, 3)), wrack * 0.85)
            s.h = s.h + wrack * 0.008
            # moss and growth where grass is near hard ground
            near = node('seam')
            moss = g.step(near + (g.noise(g.p, 9, 5, 0.7) - 0.5) * 0.9, 0.35, 0.7) * (1.0 - node('grass')) * (1.0 - node('indoor'))
            s = mats.blend(g, s, Surf(g.mix(shade(PAL['sedge'], 0.42), shade(PAL['sedge'], 0.8), g.noise(g.p, 22, 4)),
                                       g.noise(g.p, 30, 3) * 0.012, 0.1), moss * 0.7)
            # decals, painted over the whole mix
            litter = node('litter', 0.5) * g.step(g.noise(g.p, 16, 4), 0.3, 0.62)
            s.color = g.mix(s.color, g.mix(shade(PAL['rust_dark'], 0.6), shade(PAL['sedge'], 0.55), g.noise(g.p, 25, 3)), litter * 0.8)
            s.color = s.color * (1.0 - node('ringdark', 0.3) * 0.62)
            s.color = g.mix(s.color, shade(PAL['soot'], 0.8), node('rut') * 0.5)
            s.gloss = g.mix(s.gloss, 0.5, node('rut') * 0.6)
            s.color = g.mix(s.color, shade(PAL['soot'], 0.55), node('oil') * 0.85)
            s.gloss = g.mix(s.gloss, 0.62, node('oil'))
            s.color = g.mix(s.color, shade(PAL['silt'], 0.5), node('tracks') * 0.8)               # mud from boots
            s.gloss = g.mix(s.gloss, 0.5, node('tracks') * 0.6)
            s.color = g.mix(s.color, g.mix(shade(PAL['rust_dark'], 0.95), shade(PAL['oxide'], 0.8), g.noise(g.p, 9, 3)), node('rust', 0.4) * g.step(g.noise(g.p, 5, 4), 0.25, 0.5) * 0.75)
            s.color = g.mix(s.color, shade(PAL['pewter'], 1.12), node('wear') * 0.45)
            s.gloss = g.mix(s.gloss, 0.4, node('wear') * 0.6)
            s.color = g.mix(s.color, shade(PAL['chalk'], 0.62), node('dust') * 0.55)
            rug = g.step(node('rug', 0.15), 0.3, 0.5)                                                       # a worn woven rug, bands across it
            band = g.step((g.p.x * 5.0 + g.p.y * 1.5).sin() * 0.5 + 0.5, 0.35, 0.65)
            rugc = g.mix(g.mix(shade(PAL['oxide'], 0.55), shade(PAL['bottle'], 0.55), g.noise(g.p, 1.2, 2)), shade(PAL['chalk'], 0.45), band * 0.4) * (0.7 + 0.5 * g.noise(g.p, 30, 3))
            s.color = g.mix(s.color, rugc, rug * 0.92)
            s.gloss = g.mix(s.gloss, 0.08, rug)
            sig = node('exitmark', 0.3) * g.step(g.noise(g.p, 14, 5), 0.18, 0.42)                       # Signal yellow, worn through in places
            s.color = g.mix(s.color, shade(PAL['signal'], 0.72) * (0.8 + 0.4 * g.noise(g.p, 40, 3)), g.step(sig, 0.3, 0.55) * 0.95)
            paint = node('chalk', 0.4) * g.step(g.noise(g.p, 18, 5), 0.2, 0.5)
            s.color = g.mix(s.color, shade(PAL['chalk'], 0.82), paint * 0.9)
            s.h = s.h - paint * 0.0008
            # a puddle is a black mirror with a crisp, irregular shore and a damp ring outside it
            puddle = node('puddle', 0.35)
            ring = g.step(puddle, 0.0, 0.05) * (1.0 - g.step(puddle, 0.14, 0.2)) * (0.5 + 0.5 * g.step(g.noise(g.p, 7, 3), 0.2, 0.5))
            s.color = g.mix(s.color, s.color * 0.62, ring)
            s.gloss = g.mix(s.gloss, 0.7, ring)
            wet = g.step(puddle, 0.16, 0.24)
            s.color = g.mix(s.color, shade(PAL['soot'], 0.45) * g.vec(0.9, 1.0, 1.0), wet * 0.93)
            s.gloss = g.mix(s.gloss, 1.0, wet)
            s.h = s.h * (1.0 - wet)
            ink = node('ink')
            s.color = g.mix(s.color, shade(PAL['soot'], 1.3), ink * 0.7)
            return s
        return mats.custom('ground', build, wear=0.0, grime=0.16, wet=0.0, seed=2, space='world', edge=0.02, bump=1.0)

    def _bed(self, g, node):
        """What lies under the water: silt on the shelf, dark Eel where it is deep, weed streaming with the current and
        foam where the bank slows it. The renderer tints this with the river colour, so keep it dark and let the current show."""
        d, cur, foam = node('water_depth'), node('current'), node('foam')
        silt = mats.silt.surf(g, stones=0.0)
        bed = g.mix(silt.color * 0.55, shade(PAL['eel'], 0.95), 0.35)
        deep = g.mix(shade(PAL['eel'], 1.12), shade(PAL['eel'], 0.62), g.step(d, 0.4, 1.0))
        c = g.mix(deep, bed, (1.0 - g.step(d, 0.22, 0.85)) * 0.9)
        c = c * (0.62 + cur * 0.85)                                                      # dark and light streaks along the flow
        weed = g.step(cur, 0.3, 0.1) * (1.0 - g.step(d, 0.35, 0.95))
        c = g.mix(c, shade(PAL['sedge'], 0.4), weed * 0.6)
        sky = g.step(cur, 0.72, 0.95) * g.step(d, 0.3, 0.75)
        c = g.mix(c, shade(PAL['pewter'], 0.6), sky * 0.4)
        c = g.mix(c, shade(PAL['chalk'], 0.62), foam * 0.85)
        still = node('still')                                                            # ponds and ditches: weed, drowned leaves, an oil film
        scum = g.step(g.noise(g.p, 1.3, 4), 0.5, 0.72) * still
        c = g.mix(c, g.mix(shade(PAL['sedge'], 0.55), shade(PAL['sedge_dry'], 0.5), g.noise(g.p, 9, 3)), scum * 0.7)
        c = g.mix(c, shade(PAL['rust_dark'], 0.5), g.step(g.noise(g.p, 14, 4), 0.62, 0.78) * still * 0.6)
        c = g.mix(c, shade(PAL['soot'], 0.6) * g.vec(0.9, 1.0, 1.15), g.step(g.noise(g.p, 0.7, 3), 0.58, 0.75) * still * 0.5)
        ripple = g.noise(g.warp(g.p, 2.5, 0.2), 9, 3)
        return Surf(c, ripple * 0.012 + silt.h * 0.1, 0.94)

    # -- the earth itself --------------------------------------------------------------------------------------------------
    def height(self, x, yb):
        """Ground height at Blender (x, yb)."""
        gx, gy = x, -yb
        W = {k: md.sample(self.cls[k], gx, gy, self.win[0], self.win[1], RES) for k in ('mud', 'gravel', 'grass', 'wood', 'water')}
        p = md.sample(self.F.get('puddle'), gx, gy, self.win[0], self.win[1], RES)
        lip = md.sample(self.F.get('lip'), gx, gy, self.win[0], self.win[1], RES)
        n1, n2 = noise(x, yb, 1.3, 3, 71), noise(x, yb, 9.0, 2, 72)
        z = (W['mud'] * (-0.014 + (n1 - 0.5) * 0.03) + W['gravel'] * (0.012 + (n2 - 0.5) * 0.012) +
             W['grass'] * (0.028 + (n1 - 0.5) * 0.05) + W['wood'] * 0.012 + W['water'] * -0.11)
        tr = md.sample(self.F.get('trail'), gx, gy, self.win[0], self.win[1], RES)
        lobe = md.sample(self.F.get('silt_lobe'), gx, gy, self.win[0], self.win[1], RES)
        z = z - p * 0.007 + lip * (n2 - 0.6) * 0.02 - tr * 0.012 + lobe * 0.012 - md.sample(self.damage, gx, gy, self.win[0], self.win[1], RES) * 0.03
        return z

    def earth(self, mat):
        x0, y0, x1, y1 = md.blender_area(*self.win)
        w, h = x1 - x0, y1 - y0
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        return model.grid((w, h), lambda x, y: self.height(x + cx, y + cy), mat, 24, (cx, cy, 0), name='earth')

    # -- things that grow or lie on it ---------------------------------------------------------------------------------------
    def grass(self, mat_main, mat_dry, density=900):
        bounds = md.blender_area(*self.win)
        P, R = lattice(bounds, density, 11)
        gx, gy = P[:, 0], -P[:, 1]
        g = md.sample(self.cls['grass'], gx, gy, self.win[0], self.win[1], RES) * (1 - md.sample(self.indoor, gx, gy, self.win[0], self.win[1], RES))
        g = g * (1 - smooth(md.sample(self.F.get('trail'), gx, gy, self.win[0], self.win[1], RES), 0.15, 0.5))
        g = g * (1 - 0.85 * smooth(md.sample(self.F.get('litter'), gx, gy, self.win[0], self.win[1], RES), 0.25, 0.7))      # bare earth under trees and bushes
        k = noise(P[:, 0], P[:, 1], 4.5, 2, 12)
        keep = R[:, 4] < smooth(g, 0.12, 0.95) * (0.55 + 0.45 * smooth(k, 0.25, 0.6))
        # the seam zone: sparse grass pushing into concrete and road
        P, R, g, k = P[keep], R[keep], g[keep], k[keep]
        n = len(P)
        if not n:
            return
        rng = np.random.default_rng(md.seed_at(self.win[0], self.win[1]))
        big = noise(P[:, 0], P[:, 1], 0.7, 2, 13)
        head = math.radians(20) + (R[:, 0] - 0.5) * 3.8 + (big - 0.5) * 3
        tall = 0.2 * (0.4 + 0.9 * k) * (0.45 + 0.55 * g) * (0.6 + 0.8 * R[:, 1])
        tall = tall * md.sample(self.F.get('length'), gx[keep], gy[keep], self.win[0], self.win[1], RES) / 0.7
        z = self.height(P[:, 0], P[:, 1]) - 0.012
        lean = np.clip(1.2 + (R[:, 3] - 0.5) * 0.9, 0.2, 1.75)
        dry = R[:, 2] < 0.12 + 0.55 * md.sample(self.F.get('dead'), gx[keep], gy[keep], self.win[0], self.win[1], RES)
        for sel, mat in ((~dry, mat_main), (dry, mat_dry)):
            if sel.any():
                foliage.blades(np.column_stack([P[sel], z[sel]]), head[sel], tall[sel] * (1.5 if mat is mat_dry else 1.0),
                               0.013 * (0.7 + 0.7 * R[sel, 2]), lean[sel], mat, rng, 4, 'grass')

    def weeds(self, mat, density=500):
        """Tufts in the seams: where the grass field is thin but there is some, and along the slab joints."""
        bounds = md.blender_area(*self.win)
        P, R = lattice(bounds, density, 23)
        gx, gy = P[:, 0], -P[:, 1]
        sm = lambda a: md.sample(a, gx, gy, self.win[0], self.win[1], RES)
        near = sm(md.box_blur(self.cls['grass'], 14, 2))
        hard = (sm(self.cls['conc']) + sm(self.cls['road']) * 0.6)
        jx = np.abs(((P[:, 0] / 3.0 + 0.17) % 1.0) - 0.5)
        jy = np.abs(((gy / 3.0 + 0.41) % 1.0) - 0.5)
        joint = np.maximum(smooth(jx, 0.46, 0.497), smooth(jy, 0.46, 0.497))
        prob = hard * (near * 0.9 + 0.25 * joint) * (1 - sm(self.indoor) * 0.8) * (0.2 + 0.8 * joint) * 1.8
        keep = R[:, 4] < np.clip(prob, 0, 0.9)
        P, R = P[keep], R[keep]
        n = len(P)
        if not n:
            return
        rng = np.random.default_rng(md.seed_at(self.win[0], self.win[1], 2))
        z = self.height(P[:, 0], P[:, 1]) + 0.004
        foliage.blades(np.column_stack([P, z]), (R[:, 0] - 0.5) * 6.28, 0.07 + 0.12 * R[:, 1], 0.011 + 0.006 * R[:, 2],
                       np.clip(0.7 + R[:, 3], 0.3, 1.6), mat, rng, 3, 'weeds')

    def rubble(self, bits, density=22):
        """Stones and crumbs along every seam: tarmac against grass, concrete against mud."""
        bounds = md.blender_area(*self.win)
        P, R = lattice(bounds, density, 31)
        gx, gy = P[:, 0], -P[:, 1]
        sm = lambda a: md.sample(a, gx, gy, self.win[0], self.win[1], RES)
        lip = sm(self.F.get('lip'))
        seam = sm(md.box_blur(self.cls['grass'], 10, 2))
        wall = np.zeros_like(lip)
        prob = np.clip(lip * 0.8 + 3.5 * seam * (1 - seam) * 0.3 * (sm(self.cls['conc']) + 0.2), 0, 1) * (1 - sm(self.indoor))
        keep = R[:, 4] < prob * 0.9
        P, R = P[keep], R[keep]
        if not len(P):
            return
        z = self.height(P[:, 0], P[:, 1]) + 0.004
        sizes = np.where(R[:, 0] < 0.2, 0.034, 0.014)
        for size in (0.034, 0.014):
            sel = np.isclose(sizes, size)
            if sel.any():
                model.scatter([model.pebble(size, bits, s) for s in range(4)], np.column_stack([P[sel], z[sel]]), int(R[sel, 1][0] * 1e6),
                              (0.5, 1.3), tilt=8, name='rubble')

    def leaves(self, mat, density=9):
        bounds = md.blender_area(*self.win)
        P, R = lattice(bounds, density, 41)
        gx, gy = P[:, 0], -P[:, 1]
        lit = md.sample(self.F.get('litter'), gx, gy, self.win[0], self.win[1], RES)
        keep = (R[:, 4] < lit * 0.9) & (md.sample(self.indoor, gx, gy, self.win[0], self.win[1], RES) < 0.5)
        P, R = P[keep], R[keep]
        n = len(P)
        if not n:
            return
        rng = np.random.default_rng(md.seed_at(self.win[0], self.win[1], 5))
        z = self.height(P[:, 0], P[:, 1]) + 0.012
        foliage.blades(np.column_stack([P, z]), R[:, 0] * 6.28, 0.05 + 0.03 * R[:, 1], 0.022 + 0.016 * R[:, 2],
                       np.full(n, 1.5), mat, rng, 3, 'leaves')

    def trunks(self, bark=None):
        """The trunk and root flare under every tree tile in the window. The crown is a canopy sprite."""
        x0, y0, x1, y1 = self.win
        # Seen from above a trunk is a small disc: dark bark made it read as a hole, so it is paler, with grey lichen and moss.
        bark = mats.custom('bark', lambda g: Surf(
            g.mix(g.mix(shade(PAL['rust_dark'], 0.75), shade(PAL['pewter'], 0.5), g.noise(g.p, 24, 5)),
                  shade(PAL['sedge'], 0.6), g.step(g.noise(g.p, 9, 4), 0.5, 0.75) * 0.6),
            g.noise(g.p, 34, 4) * 0.012, 0.08), space='world', grime=0.2, seed=5)
        objs = []
        for ty in range(max(0, int(y0)), min(self.m.h, int(y1) + 1)):
            for tx in range(max(0, int(x0)), min(self.m.w, int(x1) + 1)):
                if self.m.tile(tx, ty) != 'n':
                    continue
                rng = np.random.default_rng(md.seed_at(tx, ty, 9))
                cx, cy = tx + 0.5 + rng.normal(0, 0.08), -(ty + 0.5 + rng.normal(0, 0.08))
                r = rng.uniform(0.24, 0.34)
                z0 = float(self.height(np.array([cx]), np.array([cy]))[0]) - 0.03
                prof = [(0, z0), (r * 1.75, z0), (r * 1.45, z0 + 0.1), (r * 1.15, z0 + 0.35), (r * 0.9, z0 + 1.0), (r * 0.8, z0 + 2.0),
                        (0, z0 + 2.0)]
                t = model.lathe(prof, bark, (cx, cy, 0), rng.uniform(0, 360), segments=18, smooth=60)
                for k in range(rng.integers(4, 7)):
                    a = rng.uniform(0, 2 * math.pi)
                    L = rng.uniform(0.3, 0.6)
                    tube = model.tube([(math.cos(a) * r * 0.5, math.sin(a) * r * 0.5, z0 + 0.22),
                                       (math.cos(a) * (r + L * 0.5), math.sin(a) * (r + L * 0.5) + rng.normal(0, 0.05), z0 + 0.06),
                                       (math.cos(a) * (r + L), math.sin(a) * (r + L), z0 - 0.01)], r * 0.22, bark, sides=7, per=5,
                                      at=(cx, cy, 0))
                    objs.append(tube)
                objs.append(t)
        return objs


def _runs(flags):
    """Runs of True in a list as (start, end_exclusive)."""
    out, start = [], None
    for i, f in enumerate(list(flags) + [False]):
        if f and start is None:
            start = i
        elif not f and start is not None:
            out.append((start, i))
            start = None
    return out
