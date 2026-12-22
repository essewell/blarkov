"""Make quick stand-in art, so the renderer can be worked on before the real art exists. Never packed into the app.

    python tools/stand-in-assets.py [--sprites DIR ...]     writes art-build/stand-in (git-ignored)

Real sprites win: art/sprites first, then each --sprites folder (another worktree's art/sprites, read only), then a stand-in
for every name that is still missing. Then, to use them in a debug build:

    bash tools/emu.sh adb push art-build/stand-in/. /sdcard/Android/data/<package>/files/dev-assets/
    bash tools/emu.sh adb shell chmod -R 777 /sdcard/Android/data/<package>/files/dev-assets/{map,sprites}     (or the app may not read them)
"""
import argparse
import importlib.util
import json
import math
import re
import shutil
from pathlib import Path

import numpy as np
from PIL import Image
from scipy import ndimage

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'art-build' / 'stand-in'
SRC = ROOT / 'art-build' / 'stand-in-sprites'
TILES, PPT = 8, 64
SP = 128                        # sprite pixels per tile
rng = np.random.default_rng(4)


def noise_sheet(n=512, base=8):
    out = np.zeros((n, n))
    w, c = 1.0, base
    while c < n:
        g = rng.random((c, c)) - 0.5
        out += w * ndimage.zoom(np.tile(g, (3, 3)), n / c, order=3, mode='grid-wrap', grid_mode=True)[n:2 * n, n:2 * n]
        w, c = w * 0.6, c * 2
    return out / np.abs(out).max()


NOISE = [noise_sheet() for _ in range(3)]


def noise(x, y, period, k=0):
    """-1..1 at world tiles x, y; the pattern repeats every `period` tiles."""
    s = NOISE[k].shape[0] / period
    return ndimage.map_coordinates(NOISE[k], [y * s, x * s], order=1, mode='grid-wrap')


def surface(h, gloss, ppt, strength=1.0):
    """Surface image from a height field in tiles."""
    gy, gx = np.gradient(h * ppt)
    gx, gy = -gx * strength, -gy * strength
    n = np.sqrt(1 + gx * gx + gy * gy)
    return np.dstack([gx / n * 127 + 128, gy / n * 127 + 128, np.broadcast_to(gloss, h.shape) * 255, np.zeros_like(h)])


def u8(a):
    return np.clip(a + 0.5, 0, 255).astype(np.uint8)


def hexc(s):
    return np.array([int(s[i:i + 2], 16) for i in (0, 2, 4)], float)


# -- map ---------------------------------------------------------------------------------------------------------------

CLASS = {'GRASS': 0, 'TREE': 0, 'BUSH': 0, 'FENCE': 0, 'DIRT': 1, 'GRAVEL': 2, 'ROAD': 3, 'CONCRETE': 4, 'CRATE': 4, 'DOOR': 4, 'WALL': 4,
         'WINDOW': 4, 'WALL_WOOD': 5, 'WOOD_FLOOR': 5, 'BRIDGE': 5, 'WATER': 6, 'CONTAINER': 2}
COLOR = [hexc(c) for c in ('5f6645', '5a5042', '77736a', '46494b', '7b7c78', '6f5c46', '39423c')]
GLOSS = [0.12, 0.3, 0.15, 0.34, 0.26, 0.24, 0.5]
PROP = {'crate': '6e5a40', 'freight_box': '5b3c30', 'shelving': '5e4f3c', 'hand_pump': '7c3a2a', 'barrel': '2f5246', 'lamp_post': '3a3f42', 'bollard': '8b8e88',
        'rope_coil': 'a08d62', 'net_pile': '4c5b52', 'sack_stack': '9a8c6c'}
WALLISH = {'WALL', 'WALL_WOOD', 'WINDOW', 'DOOR'}


def bake_map():
    m = json.loads((ROOT / 'art/map/brackwater.json').read_text())
    names = {e['code']: e['tile'] for e in m['tileLegend']}
    grid = [[names[c] for c in row] for row in m['tiles']]
    W, H = m['width'], m['height']
    at = lambda x, y: grid[y][x] if 0 <= x < W and 0 <= y < H else 'WALL'
    roofed = lambda x, y: any(r['x'] <= x < r['x'] + r['w'] and r['y'] <= y < r['y'] + r['h'] for r in m['roofs'])
    out = OUT / 'map'
    for layer in ('ground_a', 'ground_s', 'roof_a', 'roof_s'):
        (out / layer).mkdir(parents=True, exist_ok=True)
    P = 2                                               # tiles of margin, so edges blend across chunks
    n = (TILES + 2 * P) * PPT
    for cy in range(math.ceil(H / TILES)):
        for cx in range(math.ceil(W / TILES)):
            x0, y0 = cx * TILES - P, cy * TILES - P
            ax = (np.arange(n) + 0.5) / PPT
            X, Y = np.meshgrid(x0 + ax, y0 + ax)
            # ground classes, edges wandering a little outdoors and straight indoors
            wob = 0.32
            jx, jy = X + noise(X, Y, 7) * wob, Y + noise(X, Y, 7, 1) * wob
            ins = np.array([[roofed(x0 + i, y0 + j) for i in range(TILES + 2 * P)] for j in range(TILES + 2 * P)])
            inside = np.repeat(np.repeat(ins, PPT, 0), PPT, 1)
            tx, ty = np.where(inside, X, jx), np.where(inside, Y, jy)
            cls = np.array([[CLASS[at(x0 - 1 + i, y0 - 1 + j)] for i in range(TILES + 2 * P + 2)] for j in range(TILES + 2 * P + 2)])
            c = cls[np.clip(np.floor(ty - y0 + 1).astype(int), 0, cls.shape[0] - 1), np.clip(np.floor(tx - x0 + 1).astype(int), 0, cls.shape[1] - 1)]
            fine, mid, big = noise(X, Y, 3, 2), noise(X, Y, 11), noise(X, Y, 37, 1)
            a = np.zeros((n, n, 3))
            g = np.zeros((n, n))
            h = np.zeros((n, n))
            for k in range(7):
                w = ndimage.gaussian_filter((c == k).astype(float), 3.0)[..., None]
                shade = 1 + 0.22 * fine + 0.16 * mid + 0.12 * big
                kh = fine * (0.028 if k in (0, 2) else 0.012)
                kg = np.full((n, n), GLOSS[k])
                if k == 0:
                    shade = shade * (0.8 + 0.4 * (noise(X * 3, Y, 2, 1) > 0))
                if k == 4:                              # slabs
                    d = np.minimum(np.abs((X / 2 + 0.25) % 1 - 0.5), np.abs((Y / 2 + 0.25) % 1 - 0.5)) * 2
                    joint = np.clip(1 - d / 0.03, 0, 1)
                    shade, kh = shade * (1 - 0.35 * joint), kh - 0.02 * joint
                    kg = kg + 0.45 * np.clip((mid + big * 0.7 - 0.25) * 4, 0, 1)
                if k == 3:
                    kg = kg + 0.45 * np.clip((mid + big - 0.3) * 4, 0, 1)
                if k == 1:
                    kg = kg + 0.45 * np.clip((big + mid * 0.5 - 0.2) * 4, 0, 1)
                if k == 5:                              # boards run east to west
                    b = (Y * 5) % 1
                    joint = np.clip(1 - np.minimum(b, 1 - b) / 0.07, 0, 1)
                    shade = shade * (0.88 + 0.24 * np.modf(np.abs(np.sin(np.floor(Y * 5) * 12.9)) * 43.7)[0]) * (1 - 0.5 * joint)
                    kh = kh - 0.015 * joint
                a += w * COLOR[k] * shade[..., None]
                g += w[..., 0] * kg
                h += w[..., 0] * kh

            def block(mask, top, color, gloss, round_px=3):
                """A solid thing: covers the ground, darkens it at its foot."""
                nonlocal a, g, h
                foot = np.clip(1 - ndimage.distance_transform_edt(~mask) / 7, 0, 1) * ~mask
                a = a * (1 - 0.3 * foot[..., None])
                t = (0.85 + 0.3 * (fine * 0.5 + 0.5))[..., None]
                a = np.where(mask[..., None], color * t, a)
                g = np.where(mask, gloss, g)
                bevel = np.clip(ndimage.distance_transform_edt(mask) / (round_px + 2), 0, 1)
                h = np.where(mask, 0.05 * bevel + 0.004 * fine, h)

            pad = 0.275
            for j in range(TILES + 2 * P):
                for i in range(TILES + 2 * P):
                    x, y, t = x0 + i, y0 + j, at(x0 + i, y0 + j)
                    lx, ly = X - x, Y - y
                    cell = (lx >= 0) & (lx < 1) & (ly >= 0) & (ly < 1)
                    if t in ('WALL', 'WALL_WOOD', 'WINDOW') and 0 <= x < W and 0 <= y < H:
                        e, w, s, no = (at(*p) in WALLISH for p in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)))
                        band_x = (ly > pad) & (ly < 1 - pad) & (lx > (0 if w else pad)) & (lx < (1 if e else 1 - pad))
                        band_y = (lx > pad) & (lx < 1 - pad) & (ly > (0 if no else pad)) & (ly < (1 if s else 1 - pad))
                        mk = cell & ((band_x if e or w or not (s or no) else False) | (band_y if s or no else False))
                        if t == 'WINDOW':
                            block(mk, 1.0, hexc('6f8286'), 0.8)
                        else:
                            block(mk, 3.0, hexc('77604f') if t == 'WALL' else hexc('6b5843'), 0.15)
                    elif t == 'TREE':
                        block(cell & (np.hypot(lx - .5, ly - .5) < 0.17), 3, hexc('4a4034'), 0.1)
                    elif t == 'FENCE':
                        rail = np.abs(ly - .5) < 0.03 if at(x + 1, y) == 'FENCE' or at(x - 1, y) == 'FENCE' else np.abs(lx - .5) < 0.03
                        block(cell & (rail | (np.maximum(np.abs(lx - .5), np.abs(ly - .5)) < 0.06)), 1.8, hexc('8b9293'), 0.5, 1)
            for p in m['props']:
                if not (x0 - 5 < p['x'] < x0 + n / PPT + 5 and y0 - 5 < p['y'] < y0 + n / PPT + 5):
                    continue
                cs, sn = math.cos(p['rot']), math.sin(p['rot'])
                dx, dy = X - p['x'], Y - p['y']
                u, v = dx * cs + dy * sn, -dx * sn + dy * cs
                rnd = p['kind'] in ('barrel', 'lamp_post', 'bollard', 'rope_coil', 'hand_pump')
                mk = (u / p['w']) ** 2 + (v / p['h']) ** 2 < 0.2 if rnd else (np.abs(u) < p['w'] * .45) & (np.abs(v) < p['h'] * .45)
                if mk.any():
                    block(mk, p['height'], hexc(PROP.get(p['kind'], '8b8e88')), 0.35, 6)
            s = surface(h, np.clip(g, 0, 1), PPT, 0.9)
            cut = slice(P * PPT, (P + TILES) * PPT)
            Image.fromarray(u8(a[cut, cut])).save(out / 'ground_a' / f'{cx}_{cy}.webp', quality=88)
            Image.fromarray(u8(s[cut, cut, :3])).save(out / 'ground_s' / f'{cx}_{cy}.webp', quality=88)
            X, Y = X[cut, cut], Y[cut, cut]
            ra, rh = np.zeros(X.shape + (4,)), np.zeros(X.shape)
            for r in m['roofs']:
                e = 0.2
                mk = (X > r['x'] - e) & (X < r['x'] + r['w'] + e) & (Y > r['y'] - e) & (Y < r['y'] + r['h'] + e)
                if not mk.any():
                    continue
                mid_y = r['y'] + r['h'] / 2
                rib = np.sin(X * 2 * math.pi * 4)
                rh = np.where(mk, -np.abs(Y - mid_y) * 0.35 + rib * 0.012 + noise(X, Y, 3, 2) * 0.004, rh)
                rust = np.clip(noise(X * 2, Y, 5) * 2 - 0.4, 0, 1)[..., None]
                col = (hexc('7d8688') * (1 - rust) + hexc('8a4b35') * rust) * (1 + 0.12 * noise(X, Y, 9, 1))[..., None]
                ra = np.where(mk[..., None], np.dstack([col, np.full(X.shape, 255.0)]), ra)
            if ra[..., 3].any():
                Image.fromarray(u8(ra)).save(out / 'roof_a' / f'{cx}_{cy}.webp', quality=88, exact=True)
                Image.fromarray(u8(surface(rh, 0.42, PPT)[..., :3])).save(out / 'roof_s' / f'{cx}_{cy}.webp', quality=88)
        print('row', cy, flush=True)


# -- sprites -----------------------------------------------------------------------------------------------------------

class Pic:
    """Blobs and boxes stacked into a height field, w x h tiles, pivot at (px, py)."""

    def __init__(self, w, h, px, py):
        self.n = (round(h * SP), round(w * SP))
        self.X, self.Y = np.meshgrid((np.arange(self.n[1]) + .5) / SP - px, (np.arange(self.n[0]) + .5) / SP - py)
        self.p = (px * SP, py * SP)
        self.a, self.h, self.k, self.g = np.zeros(self.n + (3,)), np.zeros(self.n), np.zeros(self.n), np.zeros(self.n)
        self.f = noise(self.X + 9, self.Y + 4, 1.3, 2)

    def put(self, d, color, z, gloss, edge=0.06):
        """d: signed distance in tiles, negative inside. Rounded over `edge`."""
        m = np.clip(0.5 - d * SP, 0, 1)
        t = np.clip(-d / edge, 0, 1)
        self.a = self.a * (1 - m[..., None]) + hexc(color) * (1 + 0.18 * self.f)[..., None] * (0.72 + 0.28 * t)[..., None] * m[..., None]
        self.h = np.where(m > 0.5, z + edge * np.sqrt(np.clip(1 - (1 - t) ** 2, 0, 1)) + 0.003 * self.f, self.h)
        self.k = np.maximum(self.k, m)
        self.g = self.g * (1 - m) + gloss * m
        return self

    def oval(self, x, y, rx, ry, color, z=0, gloss=0.2, edge=0.1, a=0.0):
        c, s = math.cos(a), math.sin(a)
        u, v = (self.X - x) * c + (self.Y - y) * s, -(self.X - x) * s + (self.Y - y) * c
        return self.put((np.hypot(u / rx, v / ry) - 1) * min(rx, ry), color, z, gloss, min(edge, rx, ry))

    def box(self, x, y, w, h, color, z=0, gloss=0.2, edge=0.03, r=0.02, a=0.0):
        c, s = math.cos(a), math.sin(a)
        u, v = (self.X - x) * c + (self.Y - y) * s, -(self.X - x) * s + (self.Y - y) * c
        qx, qy = np.abs(u) - w / 2 + r, np.abs(v) - h / 2 + r
        return self.put(np.hypot(np.maximum(qx, 0), np.maximum(qy, 0)) + np.minimum(np.maximum(qx, qy), 0) - r, color, z, gloss, edge)

    def save(self, name, height, anchors=None, **extra):
        f = SRC / name
        if Path(f'{f}.json').exists():
            return
        f.parent.mkdir(parents=True, exist_ok=True)
        Image.fromarray(u8(np.dstack([self.a / np.maximum(self.k, 1e-3)[..., None] * (self.k > 0)[..., None], self.k * 255]))).save(f'{f}.a.png')
        Image.fromarray(u8(surface(self.h, self.g, SP, 0.8))).save(f'{f}.s.png')
        Path(f'{f}.json').write_text(json.dumps({'name': name, 'w': self.n[1], 'h': self.n[0], 'px': self.p[0], 'py': self.p[1], 'ppt': SP, 'height': height,
                                                 'anchors': anchors or {}, **extra}))


LOOKS = {'wader': ('a39a72', '6b5a40', '7a5f45'), 'runner': ('3d4644', '2b3033', '555d58')}


def body(look, twist=0.0, lean=0.0, arms=((0.2, 0.1), (0.46, 0.1))):
    coat, hat, trim = LOOKS[look]
    p = Pic(1.3, 1.1, 0.5, 0.55)
    p.oval(-0.02 + lean, 0, 0.17, 0.30, coat, 0, 0.2, 0.12, twist)
    for (hx, hy), side in zip(arms, (1, -1)):
        sx, sy = lean, side * 0.22
        ex, ey = (sx + hx) / 2 + 0.02, (sy + hy) / 2 + side * 0.07
        for (x1, y1), (x2, y2) in (((sx, sy), (ex, ey)), ((ex, ey), (hx, hy))):
            p.oval((x1 + x2) / 2, (y1 + y2) / 2, math.hypot(x2 - x1, y2 - y1) / 2 + 0.05, 0.062, coat, 0.03, 0.2, 0.06, math.atan2(y2 - y1, x2 - x1))
        p.oval(hx, hy, 0.045, 0.04, 'b58a6c', 0.06, 0.3)
    p.oval(0.06 + lean, 0.05, 0.105, 0.095, hat, 0.15, 0.25, 0.09)
    p.oval(-0.12 + lean, -0.16, 0.05, 0.11, trim, 0.06, 0.2)
    return p


def sprites():
    grip = {'grip': [0.2, 0.095], 'support': [0.46, 0.095], 'head': [0.07, 0.085], 'chest': [0, 0]}
    for look, (coat, hat, trim) in LOOKS.items():
        for anim in ('ready', 'aim', 'reload', 'heal', 'loot', 'hit'):
            real = SRC / 'torso' / look / (anim + '.json')
            if real.exists() or real.with_name(anim + '#00.json').exists():
                continue
            if anim == 'aim' or not (SRC / 'torso' / look / 'aim.json').exists():
                body(look, -0.45 if anim != 'heal' else 0).save(f'torso/{look}/{anim}', 1.4, grip)
            else:                                       # reuse the one real pose there is
                for layer in ('torso', 'hands'):
                    for e in ('.a.png', '.s.png', '.json'):
                        src = SRC / layer / look / ('aim' + e)
                        if src.exists():
                            shutil.copy(src, src.with_name(anim + e))
        for gait, n, cyc in (('idle', 1, 0.0), ('walk', 16, 1.6), ('sprint', 12, 2.3), ('crouch', 16, 1.1)):
            if (SRC / 'legs' / look / (gait + ('#00' if n > 1 else '') + '.json')).exists():
                continue
            for i in range(n):
                p = Pic(1.9, 0.7, 0.95, 0.35)
                for side, off in ((-1, 0.0), (1, 0.5)):
                    ph = (i / n + off) % 1
                    half = cyc * 0.55 / 2
                    x = half - 2 * half * ph / 0.55 if ph < 0.55 else -half * math.cos(math.pi * (ph - 0.55) / 0.45)
                    y = side * 0.11
                    p.oval(x / 2, y, abs(x) / 2 + 0.09, 0.075, trim, 0, 0.15, 0.07)
                    p.box(x + 0.07, y, 0.27, 0.105, '2c2a26', 0.0, 0.35, 0.03, 0.05)
                p.save(f'legs/{look}/{gait}' + (f'#{i:02d}' if n > 1 else ''), 0.7, **({'fps': 30, 'loop': True} if n > 1 else {}))
        for fall, s in (('back', -1), ('front', 1), ('side', -1)):
            p = Pic(2.0, 1.3, 1.0, 0.65)
            for side in (-1, 1):
                p.oval(-s * 0.42, side * (0.11 + 0.05 * (fall == 'back')), 0.36, 0.08, trim, 0, 0.15, 0.07, side * -s * 0.2)
                p.box(-s * 0.78, side * 0.2, 0.24, 0.11, '2c2a26', 0, 0.35, 0.03, 0.05)
                p.oval(s * 0.2, side * 0.34, 0.24, 0.06, coat, 0, 0.2, 0.05, side * s * (0.9 if fall == 'back' else -0.4))
            p.oval(s * 0.12, 0, 0.30, 0.23, coat, 0.02, 0.2, 0.14)
            p.oval(s * 0.48, 0.03, 0.105, 0.1, 'b58a6c' if fall == 'back' else hat, 0.05, 0.25, 0.09)
            if not (SRC / 'death' / look / f'{fall}#00.json').exists():
                p.save(f'death/{look}/{fall}', 0.3)
    ids = re.findall(r'ItemDef\("([a-z]+_[a-z0-9_]+)".*?Category\.(\w+)', (ROOT / 'app/src/main/java/com/blarkov/game/core/Items.kt').read_text())
    for i, cat in ids:
        if cat == 'ARMOR':
            Pic(0.8, 0.8, .4, .4).box(-0.03, 0, 0.26, 0.40, '4c544a', 0, 0.25, 0.06, 0.08, -0.4).save(f'gear/{i}', 1.45)
        elif cat == 'HELMET':
            Pic(0.4, 0.4, .2, .2).oval(0, 0, 0.125, 0.115, '55604f', 0, 0.35, 0.1).save(f'gear/{i}', 1.75)
        elif cat == 'RIG':
            p = Pic(0.8, 0.8, .4, .4)
            for y in (-0.12, 0, 0.12):
                p.box(0.12, y, 0.09, 0.1, '665c45', 0, 0.2, 0.03, 0.02)
            p.save(f'gear/{i}', 1.45)
        elif cat == 'BACKPACK':
            Pic(0.9, 0.8, .55, .4).box(-0.25, 0, 0.24, 0.40, '5a5844', 0, 0.2, 0.09, 0.08).save(f'gear/{i}', 1.5)
        elif cat == 'WEAPON':
            L = 0.75
            p = Pic(1.2, 0.3, 0.4, 0.15).box(0.1, 0, L, 0.05, '33363a', 0, 0.5, 0.02).box(-0.2, 0, 0.2, 0.07, '6b4a33', 0.01, 0.3, 0.03)
            p.save(f'wpn/{i}', 1.4, {'muzzle': [0.475, 0], 'eject': [0.05, 0.03], 'foregrip': [0.28, 0], 'grip': [0, 0]})
    boxes = {'JACKET': (0.6, 0.55, '6b6148'), 'DUFFLE': (0.8, 0.45, '4d5a4a'), 'CRATE': (0.85, 0.6, '7a6650'), 'WEAPON_BOX': (0.95, 0.5, '4b5542'),
             'MED_CASE': (0.55, 0.45, 'c9ccc4'), 'TOOLBOX': (0.6, 0.35, '8a4b35'), 'FILE_CABINET': (0.6, 0.6, '7b8480'), 'PC': (0.6, 0.6, '4d5456'),
             'SAFE': (0.65, 0.6, '565d60'), 'LOOSE': (0.45, 0.35, '8d8468'), 'GROUND': (0.5, 0.4, '8b7a5c')}
    for k, (w, h, c) in boxes.items():
        for opened in (False, True):
            p = Pic(1.2, 1.2, .6, .6).box(0, 0, w, h, c, 0, 0.35, 0.04, 0.03)
            if opened:
                p.box(0, 0, w - 0.12, h - 0.12, '1d1f1e', -0.1, 0.1, 0.02).box(0, -h / 2 - 0.07, w, 0.12, c, 0.05, 0.35, 0.02)
            else:
                p.box(0, 0, w * 0.9, 0.03, '2e302e', 0.03, 0.3, 0.01)
            p.save(f'box/{k}' + ('_open' if opened else ''), 0.6)
    p = Pic(1.1, 0.24, 0.05, 0.12).box(0.47, 0, 0.94, 0.085, '66523d', 0, 0.25, 0.02, 0.01).box(0.86, 0, 0.05, 0.16, '8b9293', 0.02, 0.7, 0.02)
    p.save('door/timber', 2.1)
    p = Pic(1.1, 0.24, 0.05, 0.12).box(0.47, 0, 0.94, 0.1, '4e5a58', 0, 0.45, 0.02, 0.01).box(0.86, 0, 0.05, 0.16, '8b9293', 0.02, 0.7, 0.02)
    p.save('door/steel', 2.1)
    p = Pic(1, 1, .5, .5).oval(0, 0, 0.36, 0.36, '8a4b35', 0, 0.45, 0.05).oval(0, 0, 0.28, 0.28, '2a2d2c', -0.08, 0.2, 0.03)
    for i in range(3):
        p.box(0, 0, 0.62, 0.05, '8a4b35', 0.0, 0.45, 0.02, 0.01, i * math.pi / 3)
    p.save('prop/sluice_wheel', 1.1)
    for kind, r, n, height in (('tree', 1.3, 90, 4.2), ('bush', 0.62, 40, 0.8)):
        for v in range(2):
            p = Pic(r * 2.4, r * 2.4, r * 1.2, r * 1.2)
            for i in range(n):
                d, a = r * 0.85 * math.sqrt(1 - i / n) * rng.uniform(0.75, 1.1), rng.uniform(0, 6.28)
                c = ('4a5236', '555c3b', '616642', '6e7048')[min(3, int(i / n * 4))]
                p.oval(d * math.cos(a), d * math.sin(a), r * rng.uniform(.13, .26), r * rng.uniform(.10, .18), c, i / n * r * 0.5, 0.16, 0.08, a + rng.uniform(-1, 1))
            p.save(f'canopy/{kind}_{v}', height)


if __name__ == '__main__':
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--sprites', nargs='*', default=[], type=Path)
    ap.add_argument('--no-map', action='store_true')
    opt = ap.parse_args()
    shutil.rmtree(SRC, ignore_errors=True)
    for d in [*reversed(opt.sprites), ROOT / 'art' / 'sprites']:
        shutil.copytree(d, SRC, dirs_exist_ok=True)
    sprites()
    spec = importlib.util.spec_from_file_location('pack_sprites', ROOT / 'tools' / 'pack-sprites.py')
    pack = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(pack)
    atlas = pack.pack(SRC, OUT / 'sprites')
    print(len(atlas['sprites']), 'sprites')
    if not opt.no_map:
        bake_map()
