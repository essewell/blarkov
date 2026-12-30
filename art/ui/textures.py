"""Flat materials for plates, trays and papers. Every field is made in the frequency domain, so the tiles have no seam, and
all slow variation is kept under 2%, so the eye finds no repeat. Wear belongs to a plate's corners: see chips().

    $PY art/ui/textures.py            writes app/src/main/res/drawable-nodpi/ui_*.webp and art-build/ui/textures.png
"""
from pathlib import Path

import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / 'app/src/main/res/drawable-nodpi'
rng = np.random.default_rng(11)


def rgb(h):
    return np.array([int(h[i:i + 2], 16) for i in (1, 3, 5)], float)


def band(h, w, long, short=0.0, stretch=1.0):
    """Seamless noise with wavelengths between short and long pixels, mean 0, deviation 1. stretch > 1 draws it out along x, < 1 along y."""
    fy, fx = np.fft.fftfreq(h)[:, None], np.fft.fftfreq(w)[None] * stretch
    f = np.hypot(fx, fy)
    keep = np.exp(-(f * short) ** 2) * (1 - np.exp(-(f * long) ** 2)) / np.maximum(f, 1 / max(h, w)) ** .7
    n = np.fft.ifft2(np.fft.fft2(rng.normal(size=(h, w))) * keep).real
    return (n - n.mean()) / n.std()


def slope(z, dx=1.0, dy=1.0):
    """Light from the upper left on a seamless height field."""
    return (np.roll(z, 1, 1) - np.roll(z, -1, 1)) * dx + (np.roll(z, 1, 0) - np.roll(z, -1, 0)) * dy


def lines(h, w, n, length, angle, wide=.7):
    """Thin scratches that wrap round the edges."""
    a = np.zeros((h, w))
    for _ in range(n):
        x, y, ln = rng.uniform(0, w), rng.uniform(0, h), rng.uniform(.3, 1) * length
        t, k = np.radians(rng.normal(*angle)), rng.uniform(.3, 1)
        s = np.arange(0, ln, .7)
        np.maximum.at(a, ((y + np.sin(t) * s).astype(int) % h, (x + np.cos(t) * s).astype(int) % w), k * np.sin(np.pi * s / ln) ** .5)
    return gaussian_filter(a, wide, mode='wrap')


def save(name, a, quality=90):
    im = Image.fromarray(np.round(a.clip(0, 255)).astype(np.uint8))
    im.save(RES / f'ui_{name}.webp', quality=quality, method=6)
    print(f'ui_{name}: {im.size[0]}x{im.size[1]} {(RES / f"ui_{name}.webp").stat().st_size // 1024} KB')
    return im.convert('RGB') if a.shape[-1] == 3 else im


def enamel(color):
    n = 768
    peel = gaussian_filter(rng.normal(size=(n, n)), 4.2, mode='wrap')                # orange peel: only its slopes catch light
    k = 1 + slope(peel / peel.std()) * .016 + band(n, n, 420, 60) * .010 + band(n, n, 300, 30, .12) * .008
    pin = np.zeros((n, n))
    pin[rng.integers(0, n, 46), rng.integers(0, n, 46)] = 1                          # pinholes from the firing
    k = k - gaussian_filter(pin, .8, mode='wrap') * .9
    return color * k[..., None] + np.maximum(slope(peel / peel.std()) - 1.1, 0)[..., None] * 6


def steel():
    n = 768
    k = 1 + band(n, n, 40, 2, 22) * .035 + band(n, n, 60, 6) * .022 + band(n, n, 400, 60) * .012
    s = lines(n, n, 90, 190, (4, 9)) - lines(n, n, 60, 130, (88, 20))
    rust = np.clip(band(n, n, 30, 3) - 2.35, 0, 1)[..., None]
    a = rgb('#3B4244') * k[..., None] + s[..., None] * 16
    return a * (1 - rust * .7) + rgb('#6A3F2C') * rust * .7


def brass():
    h, w = 256, 512
    k = 1 + band(h, w, 9, 1, 40) * .024 + band(h, w, 240, 70) * .012                # a fine brushed line: a coarse one, or a dark fleck, reads as pine
    a = rgb('#AE8F4B') * k[..., None] + lines(h, w, 50, 90, (3, 12))[..., None] * 14
    dull = np.clip(band(h, w, 200, 50) * .5, 0, 1)[..., None] * .16
    return a * (1 - dull) + rgb('#6F6A45') * dull


def timber():
    h, w, rows = 640, 1024, 4                                                       # four boards, dark enough to lay plates on
    a = np.zeros((h, w, 3))
    bh = h // rows
    for i in range(rows):
        y = np.arange(bh)[:, None] / bh
        drift = band(bh * 2, w, 1400, 200, 2.5)[:bh] * .05
        ring = np.sin((y * rng.uniform(5, 8) + drift * 9 + rng.uniform(0, 6)) * 6.28)
        fine = band(bh * 2, w, 60, 2, 34)[:bh]
        k = (rng.uniform(.88, 1.08) - .98) * 1.7 + .98                              # no two boards from the same tree
        k = k * (1 + ring * .05 + fine * .085 - np.clip(fine - 1.5, 0, 2) * .16)
        e = np.minimum(y * bh, (1 - y) * bh)
        k = k * np.clip(.25 + e / 3.0, 0, 1) + np.exp(-((y * bh - 3.5) / 1.4) ** 2) * .16
        x, end = np.arange(w)[None], (190, 700, 420, 930)[i]                          # where this board butts the next, a nail either side
        k = k * np.clip(.2 + np.abs(x - end) / 3.0, 0, 1) + np.exp(-((x - end - 3.5) / 1.4) ** 2) * .12
        for nx in (end - 26, end + 26):
            for ny in (34, bh - 34):
                d = np.hypot(x - nx, y * bh - ny)
                k = k * (1 - .75 * np.clip(6.5 - d, 0, 1)) + np.exp(-(((x - nx + 2) ** 2 + (y * bh - ny + 2) ** 2) / 5)) * .3 - np.exp(-((x - nx - 7) / 16) ** 2 - ((y * bh - ny) / 5) ** 2) * .1
        a[i * bh:(i + 1) * bh] = rgb('#453A2E') * k[..., None]
    return a


def paper():
    n = 768
    fibre = lines(n, n, 900, 26, (0, 90), .6) - lines(n, n, 900, 26, (0, 90), .6)
    k = 1 + band(n, n, 14, 1.5) * .010 + slope(band(n, n, 9, 2)) * .010 + band(n, n, 420, 70) * .006
    a = rgb('#CFC7AE') * k[..., None] + fibre[..., None] * 9
    fox = np.zeros((n, n))
    for _ in range(9):
        fox[rng.integers(0, n), rng.integers(0, n)] = rng.uniform(.4, 1)
    fox = gaussian_filter(fox, 2.4, mode='wrap') * 36
    return a - fox[..., None] * (rgb('#CFC7AE') - rgb('#A98A5C')) * .5


def cloth():
    n = 512
    y, x = np.mgrid[0:n, 0:n]
    twill = np.sin((x + y) * 2 * np.pi / 8) * .5 + np.sin((x - y * 3) * 2 * np.pi / 8) * .25
    k = 1 + twill * .10 + band(n, n, 8, 1) * .05 + band(n, n, 60, 12) * .025
    return rgb('#2B3533') * k[..., None]


def chips():
    """Four corners where the enamel has flaked down to steel. Drawn for the top left, turned by the app. 96 px is 24 dp."""
    n, up = 96, 4
    sheet = np.zeros((n, n * 4, 4))
    y, x = np.mgrid[0:n * up, 0:n * up] / up
    for i in range(4):
        wob = band(n * up * 2, n * up * 2, 420, 80)[:n * up, :n * up]
        fine = band(n * up * 2, n * up * 2, 150, 30)[:n * up, :n * up]
        rx, ry = ((88, 46), (44, 70), (62, 36), (40, 40))[i]
        d = np.hypot(x / rx, y / ry) * 1.0 + np.minimum(x / rx, y / ry) * 1.5 + wob * .13 + fine * .07
        core = np.clip((1.0 - d) * 14, 0, 1)                                          # bare metal
        ground = np.clip((1.16 - d) * 12, 0, 1)                                       # dark ground coat round it
        stain = np.clip((1.75 - d) / .75, 0, 1) ** 2 * .42                            # rust bleeding under the glass
        metal = rgb('#4A4D4E') * (.72 + .16 * fine[..., None].clip(-1.5, 1.5)) + np.clip(fine - .7, 0, 1)[..., None] * (rgb('#8A4B35') - rgb('#4A4D4E')) * .8
        edge = np.clip(sum(np.gradient(gaussian_filter(core, 2))) * -9, 0, 1)                     # the lip of the glass catches light
        c = rgb('#5E3526') * np.ones((n * up, n * up, 1))
        a = stain
        for col, al in ((rgb('#15191A'), ground), (metal, core), (rgb('#AFC0B8'), edge * .55)):
            o = al + a * (1 - al)
            c = (col * al[..., None] + c * (a * (1 - al))[..., None]) / np.maximum(o, 1e-4)[..., None]
            a = o
        px = np.dstack([c * a[..., None], a * 255]).reshape(n, up, n, up, 4).mean((1, 3))
        px[..., :3] /= np.maximum(px[..., 3:] / 255, 1e-3)
        sheet[:, i * n:(i + 1) * n] = px
    return sheet


if __name__ == '__main__':
    made = {n: save(n, f(), q) for n, f, q in (
        ('enamel', lambda: enamel(rgb('#1F4A40')), 88), ('oxide', lambda: enamel(rgb('#8A4B35')), 88), ('steel', steel, 86), ('brass', brass, 88),
        ('timber', timber, 82), ('paper', paper, 84), ('cloth', cloth, 78), ('chips', chips, 92))}
    Image.open(ROOT / 'art/ui/raw/fixing.png').save(RES / 'ui_fixing.webp', lossless=True)
    # Contact sheet: each texture over three tiles each way, at phone density, to look for a repeat.
    W, H = 2424, 1080
    sheet = Image.new('RGB', (W, H))
    for i, n in enumerate(('enamel', 'steel', 'timber', 'paper', 'cloth', 'oxide', 'brass')):
        cell = Image.new('RGB', (W // 4, H // 2)) if i > 1 else Image.new('RGB', (W // 2, H // 2))
        t = made[n]
        for yy in range(0, cell.size[1], t.size[1]):
            for xx in range(0, cell.size[0], t.size[0]):
                cell.paste(t, (xx, yy))
        pos = ((0, 0), (W // 2, 0))[i] if i < 2 else ((i - 2) * W // 4 if i < 6 else 3 * W // 4, H // 2)
        if n == 'brass':
            cell = cell.crop((0, 0, W // 4, 120))
        sheet.paste(cell, pos)
    c = made['chips']
    for k in range(4):
        sheet.paste(c.crop((k * 96, 0, k * 96 + 96, 96)), (20 + k * 130, 20), c.crop((k * 96, 0, k * 96 + 96, 96)))
    sheet.save(ROOT / 'art-build/ui/textures.png')
