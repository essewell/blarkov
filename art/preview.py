"""Light a sprite or a piece of ground from its two images, the way the game will.

    python art/preview.py prop/oil_drum                         one sheet: 3 lights at in-game size, then 2.5x
    python art/preview.py prop/oil_drum --light 1.2,-0.8,1.0 --rot 30 --mood lastlight -o out.png
    python art/preview.py --ground art-build/ground/test prop/oil_drum@1.5,2 prop/crate@2.6,1.4,20

Positions are tiles, +x right, +y down. --light is x,y[,height] from the middle of the picture, repeatable.
Sprites are art/sprites names or paths without an extension. name@x,y[,degrees] places one on the ground.
This needs only numpy, scipy and Pillow, not Blender.
"""
import argparse
import json
import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter
from scipy import ndimage

ROOT = Path(__file__).resolve().parents[1]
GAME_PPT = 83                      # a Pixel 10 shows 13 tiles on 1080 px
# Art bible section 6: sky color, sky strength, key color, key strength, direction the key comes FROM (x, y down), height
MOODS = {
    'lowtide': ('#7C8A92', 0.62, '#FFE3BC', 0.75, (1, 1), 0.55),
    'rain': ('#6E7F88', 0.58, '#B9C6CC', 0.25, (0, -1), 1.0),
    'fret': ('#98A3A4', 0.72, '#000000', 0.0, (0, -1), 1.0),
    'lastlight': ('#4A5A70', 0.42, '#FF9E5E', 0.6, (-1, 0), 0.32),
    'deadwater': ('#2C3A4E', 0.34, '#8FA6C8', 0.18, (-1, -1), 0.6),
}
LAMP = '#FFB765'
# The moods are display values. These bring them to linear light so that mid grey albedo stays mid grey on screen.
SKY_GAIN, KEY_GAIN, LAMP_GAIN = 2.6, 1.7, 2.2


def lin(c):
    c = np.asarray(c, float)
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


def hexlin(h):
    return lin([int(h[i:i + 2], 16) / 255 for i in (1, 3, 5)])


def film(x):
    """Gentle filmic curve, then sRGB, with the lifted black of the art bible."""
    x = np.maximum(x, 0)
    x = np.where(x < 0.6, x, 0.6 + 0.4 * (1 - np.exp(-(x - 0.6) / 0.4)))
    s = np.where(x <= 0.0031308, x * 12.92, 1.055 * np.power(x, 1 / 2.4) - 0.055)
    return np.maximum(s, np.array([0x0B, 0x0F, 0x10]) / 255)


def load(name):
    """(albedo rgba, surface rgba, sidecar) as 0..1 arrays. Sidecar is None for ground."""
    base = Path(name) if Path(str(name) + '.a.png').exists() else ROOT / 'art' / 'sprites' / name
    a, s = (np.asarray(Image.open(f'{base}.{k}.png').convert('RGBA'), float) / 255 for k in 'as')
    j = Path(f'{base}.json')
    return a, s, json.loads(j.read_text()) if j.exists() else None


class Scene:
    """A little G-buffer: linear albedo, normal xy, gloss, emissive, height."""

    def __init__(self, w, h, ppt, ground=None):
        self.w, self.h, self.ppt = w, h, ppt
        n = (round(h * ppt), round(w * ppt))
        self.albedo = np.empty((*n, 3))
        self.surf = np.zeros((*n, 4))
        self.height = np.zeros(n)
        if ground:
            a, s, _ = load(ground)
            src = a.shape[0] / h
            for img, dst in ((lin(a[..., :3]), self.albedo), (s, self.surf)):
                for c in range(dst.shape[2]):
                    dst[..., c] = _resample(img[..., c], n, src / ppt)
            self.surf[..., :2] = (self.surf[..., :2] * 255 - 128) / 127
            self.surf[..., 3] = 0                                     # ground alpha is unused by the format
        else:                                                         # plain damp concrete with a little life in it
            rng = np.random.default_rng(3)
            k = sum(ndimage.gaussian_filter(rng.normal(size=n), r, mode='wrap') * r for r in (1, 4, 14)) * 0.045
            self.albedo[:] = lin([0.42, 0.42, 0.40]) * (1 + np.clip(k, -.4, .4))[..., None]
            self.surf[..., 2] = 0.25

    def add(self, name, x, y, deg=0.0, scale=1.0):
        a, s, side = load(name)
        if side is None:
            raise SystemExit(f'{name} has no .json sidecar, so it is not a sprite')
        side = {**side, 'ppt': side['ppt'] / scale, 'height': side['height'] * scale}
        t = math.radians(deg)
        c, si = math.cos(t), math.sin(t)
        far = max(math.hypot(px, py) for px in (side['px'], side['w'] - side['px']) for py in (side['py'], side['h'] - side['py'])) / side['ppt'] + 0.05
        n, m = self.height.shape
        box = (slice(max(0, int((y - far) * self.ppt)), min(n, int((y + far) * self.ppt) + 1)),
               slice(max(0, int((x - far) * self.ppt)), min(m, int((x + far) * self.ppt) + 1)))
        if box[0].start >= box[0].stop or box[1].start >= box[1].stop:
            return                                                           # the sprite lies wholly outside the picture
        yy, xx = np.mgrid[box]
        dx, dy = (xx + 0.5) / self.ppt - x, (yy + 0.5) / self.ppt - y
        u = (c * dx + si * dy) * side['ppt'] + side['px'] - 0.5       # +y is down, so positive turns clockwise
        v = (-si * dx + c * dy) * side['ppt'] + side['py'] - 0.5
        blur = max(0.0, side['ppt'] / self.ppt - 1) * 0.45            # stand-in for the GPU's mip filter
        al = a[..., 3]
        take = lambda ch: ndimage.map_coordinates(ndimage.gaussian_filter(ch, blur) if blur else ch, [v, u], order=1, cval=0)
        cover = take(al)
        div = np.maximum(cover, 1e-4)
        rgb = np.stack([take(lin(a[..., i]) * al) / div for i in range(3)], -1)
        nx, ny = (take((s[..., i] * 255 - 128) / 127 * al) / div for i in (0, 1))
        k = cover[..., None]
        self.albedo[box] = self.albedo[box] * (1 - k) + rgb * k
        new = np.stack([c * nx - si * ny, si * nx + c * ny, take(s[..., 2] * al) / div, take(s[..., 3] * al) / div], -1)
        self.surf[box] = self.surf[box] * (1 - k) + new * k
        self.height[box] = np.where(cover > 0.6, np.maximum(self.height[box], side['height']), self.height[box])

    def _shadow(self, to_light, slope, soft):
        """1 where the light arrives. March toward the light over the height map. slope is rise per tile."""
        out = np.ones_like(self.height)
        far = self.height.max() / max(slope, 0.05)
        steps = int(min(far, 6) * self.ppt / 2)
        for i in range(1, steps):
            d = i * 2 / self.ppt
            blocker = ndimage.shift(self.height, (-to_light[1] * d * self.ppt, -to_light[0] * d * self.ppt), order=0)
            out = np.minimum(out, np.where(blocker > self.height + d * slope + 0.02, 0.0, 1.0))
        return ndimage.gaussian_filter(out, soft * self.ppt)

    def light(self, mood='lowtide', lamps=(), interior=False):
        sky, sk, key, kk, frm, rise = MOODS[mood]
        nx, ny, gloss, emit = (self.surf[..., i] for i in range(4))
        nz = np.sqrt(np.clip(1 - nx ** 2 - ny ** 2, 0.02, 1))
        g = np.clip(gloss, 0, 1)
        rough = np.maximum(1 - g, 0.12)
        # Sky: brighter from the north, so shapes read even without a key light.
        amb = hexlin(sky) * sk * SKY_GAIN * (0.72 + 0.28 * nz - 0.22 * ny)[..., None] * (0.75 if interior else 1)
        spec = hexlin(sky) * sk * SKY_GAIN * (g ** 2 * (0.10 + 0.5 * (1 - nz)))[..., None]
        lit = amb

        def bounce(lx, ly, lz):
            dot = np.clip(nx * lx + ny * ly + nz * lz, 0, None)
            hl = np.sqrt(lx ** 2 + ly ** 2 + (lz + 1) ** 2)
            half = np.clip((nx * lx + ny * ly + nz * (lz + 1)) / hl, 0, 1)
            p = 2 / rough ** 4 - 2 + 1e-3
            return dot, half ** np.minimum(p, 600) * np.minimum((p + 8) / 60, 6) * g * dot

        if kk > 0:
            d = np.array([*frm, 0.0]) / np.hypot(*frm)
            l = np.array([d[0], d[1], rise]) / math.hypot(1, rise)
            sh = self._shadow(d, rise, 0.018)
            dot, hi = bounce(*l)
            lit = lit + hexlin(key) * kk * KEY_GAIN * (dot * sh)[..., None]
            spec = spec + hexlin(key) * kk * KEY_GAIN * (hi * sh * 0.35)[..., None]
        yy, xx = np.mgrid[0:self.albedo.shape[0], 0:self.albedo.shape[1]]
        for lamp in lamps:
            x, y, z = (*lamp, 1.2)[:3]
            lx, ly = self.w / 2 + x - (xx + 0.5) / self.ppt, self.h / 2 + y - (yy + 0.5) / self.ppt
            d2 = lx ** 2 + ly ** 2 + z ** 2
            d = np.sqrt(d2)
            dot, hi = bounce(lx / d, ly / d, z / d)
            c = hexlin(LAMP) * LAMP_GAIN * (1 / (1 + d2) * np.clip(1 - d2 / 36, 0, 1))[..., None]
            lit = lit + c * dot[..., None]
            spec = spec + c * (hi * 0.35)[..., None]
        return film(self.albedo * lit + spec + self.albedo * emit[..., None] * 4)


def _resample(ch, shape, ratio):
    if ratio > 1:
        ch = ndimage.gaussian_filter(ch, (ratio - 1) * 0.5)
    im = Image.fromarray(ch.astype(np.float32))
    return np.asarray(im.resize((shape[1], shape[0]), Image.BICUBIC))


def to_image(x):
    return Image.fromarray((np.clip(x, 0, 1) * 255 + 0.5).astype(np.uint8))


def numbers(text, least, most):
    v = tuple(float(q) for q in text.split(','))
    if not least <= len(v) <= most:
        raise argparse.ArgumentTypeError(f'{text!r}: expected {least} to {most} numbers')
    return v


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('sprites', nargs='*')
    ap.add_argument('--ground', help='ground pair, path without .a.png')
    ap.add_argument('--ground-ppt', type=float, default=64)
    ap.add_argument('--light', type=lambda t: numbers(t, 2, 3), action='append', default=[], help='lamp at x,y[,height]')
    ap.add_argument('--rot', type=float, help='degrees clockwise')
    ap.add_argument('--mood', choices=MOODS, default='lowtide')
    ap.add_argument('--ppt', type=float, default=GAME_PPT, help='pixels per tile, default is in-game size')
    ap.add_argument('--zoom', type=int, default=1, help='enlarge the result')
    ap.add_argument('-o', '--out', default=str(ROOT / 'art-build' / 'preview.png'))
    a = ap.parse_args()
    if not a.sprites and not a.ground:
        ap.error('give a sprite or --ground')
    out = Path(a.out)
    out.parent.mkdir(parents=True, exist_ok=True)

    if a.ground or any('@' in s for s in a.sprites):
        w, h = 6.0, 6.0
        if a.ground:
            im = load(a.ground)[0]
            w, h = im.shape[1] / a.ground_ppt, im.shape[0] / a.ground_ppt
        sc = Scene(w, h, a.ppt, a.ground)
        for s in a.sprites:
            name, _, at = s.partition('@')
            sc.add(name, *(numbers(at, 2, 3) if at else (w / 2, h / 2, a.rot or 0)))
        img = to_image(sc.light(a.mood, a.light))
    else:
        rows = []
        for s in a.sprites:
            side = load(s)[2]
            size = max(1.6, max(side['w'], side['h']) / side['ppt'] * 1.7 + 0.4)
            looks = [(a.mood, a.light)] if a.rot is not None or a.light else \
                [('lowtide', []), ('rain', []), ('deadwater', [(0.7, -0.5, 0.8)])]
            for ppt in ([a.ppt] if a.zoom > 1 else [a.ppt, a.ppt * 2.5]):
                for mood, lamps in looks:
                    row = []
                    for deg in ([a.rot or 0] if a.rot is not None or a.light else (0, 60, 150, 250) if ppt == a.ppt else (0, 215)):
                        sc = Scene(size, size, ppt)
                        sc.add(s, size / 2, size / 2, deg)
                        row.append(sc.light(mood, lamps))
                    rows.append(np.concatenate(row, 1))
        w = max(r.shape[1] for r in rows)
        img = to_image(np.concatenate([np.pad(r, ((0, 4), (0, w - r.shape[1]), (0, 0)), constant_values=0.1) for r in rows], 0))
    if a.zoom > 1:
        img = img.resize((img.width * a.zoom, img.height * a.zoom), Image.LANCZOS)
    img.save(out)
    print(out, img.size)


if __name__ == '__main__':
    main()
