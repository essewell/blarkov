"""The Authority's survey of Brackwater, drawn from art/map/brackwater.json. Run it again whenever the map changes:

    $PY art/ui/chart.py          writes assets/ui/chart.webp, assets/ui/chart.json and art-build/ui/chart.png

The app draws what changes (exits, your own pencil marks) on top, with chart.json: a tile at (x, y) is at
(left + x * tile, top + y * tile) in picture pixels.
"""
import json
import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont
from scipy.ndimage import distance_transform_edt, gaussian_filter, zoom

ROOT = Path(__file__).resolve().parents[2]
MAP = json.loads((ROOT / 'art/map/brackwater.json').read_text(encoding='utf8'))
OUT = ROOT / 'app/src/main/assets/ui'
W, H, UP, TILE, LEFT, TOP = 2200, 1600, 2, 18, 110, 80           # final picture; drawn at UP times that
T, OX, OY = TILE * UP, LEFT * UP, TOP * UP
INK, SOFT, BLUE, RED = (38, 44, 44), (104, 101, 84), (60, 98, 106), (138, 75, 53)
rng = np.random.default_rng(31)

name = {t['code']: t['tile'] for t in MAP['tileLegend']}
grid = np.array([[name[c] for c in row] for row in MAP['tiles']])
gh, gw = grid.shape
# the ring of trees that ends the map is not surveyed: whatever lies beside it runs on to the edge of the sheet
grid[0], grid[-1] = grid[1], grid[-2]
grid[:, 0], grid[:, -1] = grid[:, 1], grid[:, -2]


def font(size, wght=700, text=False):
    f = ImageFont.truetype(str(ROOT / f'app/src/main/res/font/sofia_sans_{"semi" if text else "extra"}_condensed.ttf'), round(size * UP))
    f.set_variation_by_axes([wght])
    return f


def field(kinds, soft):
    """Smooth 0..1 field of some tiles, at full drawing size over the map area. 0.5 is the shore."""
    m = np.isin(grid, kinds).astype(np.float32)
    m = np.pad(m, 4, mode='edge')
    f = zoom(m, 4, order=1, grid_mode=True, mode='nearest')
    f = gaussian_filter(f, soft * 4)
    f = zoom(f, T / 4, order=1, grid_mode=True, mode='nearest')
    return f[4 * T:4 * T + gh * T, 4 * T:4 * T + gw * T]


def line(f, level, width):
    """Coverage of the contour of f at level, width in final pixels."""
    gy, gx = np.gradient(f)
    d = np.abs(f - level) / np.maximum(np.hypot(gx, gy), 1e-5)
    return np.clip(width * UP / 2 + .5 - d, 0, 1)


def ink(img, cover, color, k=1.0):
    a = img[OY:OY + gh * T, OX:OX + gw * T]
    a += (np.array(color) / 255 - a) * (cover * k)[..., None]


def px(x, y):
    return OX + x * T, OY + y * T


def paper():
    h, w = H * UP, W * UP
    def cloud(cells, seed):
        n = np.random.default_rng(seed).normal(size=(cells * 3 // 4 + 3, cells + 3))
        z = zoom(n, (h / (n.shape[0] - 1), w / (n.shape[1] - 1)), order=3)[:h, :w]
        return z / z.std()
    base = np.array([0xCB, 0xC1, 0xA3]) / 255
    k = 1 + cloud(6, 1) * .018 + cloud(22, 2) * .012 + gaussian_filter(rng.normal(size=(h, w)), 1.2) * .05
    a = base * k[..., None]
    y, x = np.mgrid[0:h, 0:w]
    edge = np.minimum.reduce([x, w - x, y, h - y]) / UP + cloud(30, 3) * 12
    a *= (1 - .22 * np.exp(-np.maximum(edge, 0) / 55))[..., None] ** np.array([.9, 1.05, 1.35])       # handled edges
    for fx in (.25, .5, .75):                                                                             # folded to fit a coat
        d = (x - w * fx) / UP
        a *= (1 - .10 * np.exp(-(d / 1.3) ** 2) + .045 * np.exp(-((d - 3) / 2.4) ** 2) - .03 * np.exp(-np.abs(d) / 26))[..., None]
    d = (y - h * .5) / UP
    a *= (1 - .10 * np.exp(-(d / 1.3) ** 2) + .045 * np.exp(-((d - 3) / 2.4) ** 2) - .03 * np.exp(-np.abs(d) / 26))[..., None]
    r = np.hypot(x - w * .83, y - h * .80) / UP                                                          # somebody's mug
    a *= (1 - (.13 * np.exp(-((r - 74 - cloud(16, 5) * 1.2) / 2.6) ** 2) * np.clip(.65 + cloud(9, 6) * .4, 0, 1.2) + .025 * (r < 74)))[..., None] ** np.array([.8, 1, 1.4])
    return a.astype(np.float32)


def halo_text(img, xy, s, f, color, anchor='mm', gap=3.2, spread=1.0):
    """Lettering with the paper left clear round it, as on a printed chart."""
    mask = Image.new('L', (img.shape[1], img.shape[0]))
    ImageDraw.Draw(mask).multiline_text(xy, s, font=f, fill=255, anchor=anchor, align='center', spacing=-2 * UP)
    x0, y0, x1, y1 = mask.getbbox()
    p = round(gap * UP * 3)
    x0, y0, x1, y1 = max(x0 - p, 0), max(y0 - p, 0), min(x1 + p, img.shape[1]), min(y1 + p, img.shape[0])
    m = np.asarray(mask.crop((x0, y0, x1, y1)), np.float32) / 255
    clear = np.clip(gaussian_filter(m, gap * UP * .55) * 4.5 * spread, 0, 1)
    a = img[y0:y1, x0:x1]
    a += (np.array([0xCF, 0xC6, 0xA9]) / 255 - a) * (clear * .88)[..., None]
    a += (np.array(color) / 255 - a) * m[..., None]


def draw():
    img = paper()
    solid = np.isin(grid, ['WATER', 'BRIDGE'])
    # fences beside the bridges stand in the river too
    for y, x in zip(*np.where(grid == 'FENCE')):
        if 0 < y < gh - 1 and (solid[y - 1, x] or solid[y + 1, x]):
            solid[y, x] = True
    keep = grid.copy()
    grid[solid] = 'WATER'
    water = field(['WATER'], .75)
    grid[:] = keep
    ink(img, np.clip((water - .5) * 9 + .5, 0, 1), (150, 172, 164), .62)
    ink(img, np.clip((water - .74) * 7, 0, 1), (120, 152, 150), .38)
    ink(img, np.clip((water - .9) * 9, 0, 1), (96, 134, 138), .30)
    for lv, wd, k in ((.5, 2.6, 1), (.74, 1.0, .75), (.9, .9, .6)):
        ink(img, line(water, lv, wd), INK if lv == .5 else BLUE, k)
    for i in range(1, 6):                                                                                 # shore lines ruled close to the bank
        ink(img, line(water, .5 - i * .075, .8) , BLUE, .42 - i * .06)
    road, track = field(['ROAD'], .35), field(['GRAVEL'], .35)
    land = np.clip((.5 - water) * 12, 0, 1)
    ink(img, np.clip((road - .5) * 8 + .5, 0, 1) * land, (226, 218, 192), .85)
    ink(img, line(road, .5, 1.5) * land, INK, .85)
    dash = (np.add.outer(np.arange(gh * T), np.arange(gw * T)) // (9 * UP)) % 2
    ink(img, line(track, .5, 1.5) * dash * land, INK, .8)
    slab = field(['CONCRETE'], .3)
    ink(img, line(slab, .5, .8), SOFT, .6)

    im = Image.fromarray((img.clip(0, 1) * 255).astype(np.uint8))
    d = ImageDraw.Draw(im)
    U = UP
    # hatched buildings: roofs in outline, rooms inside
    for r in MAP['roofs']:
        x0, y0 = px(r['x'], r['y'])
        x1, y1 = px(r['x'] + r['w'], r['y'] + r['h'])
        d.rectangle((x0, y0, x1, y1), fill=(201, 184, 152))
        for k in range(-int(y1 - y0), int(x1 - x0), 7 * U):
            a, b = max(x0 + k, x0), min(x0 + k + (y1 - y0), x1)
            if b > a:
                d.line((a, y0 + (a - x0 - k), b, y0 + (b - x0 - k)), fill=(164, 143, 112), width=U)
    for y in range(gh):
        for x in range(gw):
            k = grid[y, x]
            if k in ('WALL', 'WALL_WOOD', 'WINDOW'):
                c = px(x + .5, y + .5)
                for dx, dy in ((1, 0), (0, 1)):
                    if x + dx < gw and y + dy < gh and grid[y + dy, x + dx] in ('WALL', 'WALL_WOOD', 'WINDOW'):
                        thin = 'WINDOW' in (k, grid[y + dy, x + dx])
                        d.line((*c, *px(x + dx + .5, y + dy + .5)), fill=INK, width=(2 if thin else 5) * U)
            elif k == 'FENCE':
                x0, y0 = px(x, y + .5)
                if (x and grid[y, x - 1] == 'FENCE') or (x + 1 < gw and grid[y, x + 1] == 'FENCE'):
                    d.line((x0, y0, x0 + T, y0), fill=INK, width=round(1.5 * U))
                    d.line((x0 + T // 2 - 3 * U, y0 - 3 * U, x0 + T // 2 + 3 * U, y0 + 3 * U), fill=INK, width=U)
            elif k == 'BRIDGE':
                x0, y0 = px(x, y)
                d.rectangle((x0, y0, x0 + T, y0 + T), fill=(214, 202, 170))
                for q in (0, .5):
                    d.line((x0 + q * T, y0, x0 + q * T, y0 + T), fill=SOFT, width=U)
            elif k == 'CONTAINER':
                x0, y0 = px(x, y)
                d.rectangle((x0, y0, x0 + T, y0 + T), fill=(176, 160, 130))
    for y in range(gh):                                                                                   # outlines after fills: freight and bridges
        for x in range(gw):
            for kind, wd in (('CONTAINER', 1.5), ('BRIDGE', 2.5)):
                if grid[y, x] != kind:
                    continue
                for dx, dy, e in ((-1, 0, (0, 0, 0, 1)), (1, 0, (1, 0, 1, 1)), (0, -1, (0, 0, 1, 0)), (0, 1, (0, 1, 1, 1))):
                    n = grid[y + dy, x + dx] if 0 <= y + dy < gh and 0 <= x + dx < gw else ''
                    if n != kind and not (kind == 'BRIDGE' and n in ('ROAD', 'GRAVEL')):
                        d.line((*px(x + e[0], y + e[1]), *px(x + e[2], y + e[3])), fill=INK, width=round(wd * U))
    # trees and reeds: a few of each, as symbols
    taken = np.zeros((gh, gw), bool)
    for a in MAP['areas']:
        cy, cx = a['y'] + a['h'] // 2, a['x'] + a['w'] // 2
        taken[max(cy - 3, 0):cy + 4, max(cx - 9, 0):cx + 10] = True
    for y in range(1, gh - 1):
        for x in range(1, gw - 1):
            if taken[y, x] or solid[max(y - 1, 0):y + 2, max(x - 1, 0):x + 2].any():
                continue
            cx, cy = px(x + .5 + rng.uniform(-.2, .2), y + .5 + rng.uniform(-.2, .2))
            if grid[y, x] == 'TREE':
                r = rng.uniform(5.5, 7.5) * U
                d.ellipse((cx - r, cy - r, cx + r, cy + r), outline=SOFT, width=round(1.3 * U))
                d.arc((cx - r + 2 * U, cy - r + 2 * U, cx + r - 2 * U, cy + r - 2 * U), 10, 110, fill=SOFT, width=U)
                d.ellipse((cx - U, cy - U, cx + U, cy + U), fill=SOFT)
            elif grid[y, x] == 'BUSH' or (grid[y, x] == 'GRASS' and rng.random() < .045):
                for a in (-.55, -.2, .2, .55):
                    d.line((cx + a * 4 * U, cy, cx + a * 14 * U, cy - (9 - abs(a) * 5) * U), fill=SOFT, width=U)
                d.line((cx - 7 * U, cy + U, cx + 7 * U, cy + U), fill=SOFT, width=U)
    # soundings down the channel
    deep = distance_transform_edt(solid)
    f = font(13, 600, True)
    for y in range(3, gh - 2, 3):
        if any(a - 1 < y < a + 5 for a in (20.5, 46, 59)):                                                # an arrow is there
            continue
        xs = np.where(solid[y] & (deep[y] >= 1.5) & (grid[y] == 'WATER'))[0]
        if len(xs):
            x = rng.choice(xs)
            v = deep[y, x] * 2.6 + rng.uniform(-.8, 1.6)
            d.text(px(x + .5, y + .5), str(max(2, round(v))), font=f, fill=BLUE, anchor='mm')
    # neat line with a chequered scale, as survey sheets have
    for e, wd in ((0, 2), (12, 1), (18, 3)):
        d.rectangle((OX - e * U, OY - e * U, OX + gw * T + e * U, OY + gh * T + e * U), outline=INK, width=wd * U)
    for i in range(0, gw, 5):
        if i // 5 % 2 == 0:
            for y0 in (OY - 12 * U, OY + gh * T + 1 * U):
                d.rectangle((OX + i * T, y0, OX + min(i + 5, gw) * T, y0 + 11 * U), fill=INK)
    for i in range(0, gh, 5):
        if i // 5 % 2 == 0:
            for x0 in (OX - 12 * U, OX + gw * T + 1 * U):
                d.rectangle((x0, OY + i * T, x0 + 11 * U, OY + min(i + 5, gh) * T), fill=INK)
    g = font(20)
    for i, c in enumerate('ABCDEFGHJKL'):
        for y0 in (OY - 38 * U, OY + gh * T + 38 * U):
            d.text((OX + (i * 10 + 5) * T, y0), c, font=g, fill=INK, anchor='mm')
    for i in range(8):
        for x0 in (OX - 38 * U, OX + gw * T + 38 * U):
            d.text((x0, OY + (i * 10 + 5) * T), str(i + 1), font=g, fill=INK, anchor='mm')
    # which way it runs
    river = lambda y: np.where(solid[int(y)])[0].mean() + .5
    for y0 in (20.5, 46, 59):
        p = [px(river(y0 + k * .5), y0 + k * .5) for k in range(8)]
        d.line((*p[0], *p[-1]), fill=BLUE, width=round(1.6 * U))
        (ax, ay), (bx, by) = p[0], p[-1]
        a = math.atan2(by - ay, bx - ax)
        d.polygon([(bx + math.cos(a) * 9 * U, by + math.sin(a) * 9 * U), (bx + math.cos(a + 2.4) * 8 * U, by + math.sin(a + 2.4) * 8 * U),
                   (bx + math.cos(a - 2.4) * 8 * U, by + math.sin(a - 2.4) * 8 * U)], fill=BLUE)
    rose(d, *px(43.5, 24), 62 * U)
    img = np.asarray(im, np.float32) / 255
    img = img.copy()
    # names
    for a in MAP['areas']:
        s = a['name'].replace(', ', '\n')
        big = 34 if a['w'] * a['h'] > 200 else 30
        cx, cy = px(a['x'] + a['w'] / 2, a['y'] + a['h'] / 2)
        if a['name'] == 'Eel Huts':
            cx, cy = px(20.5, 67.4)
        if a['name'] == 'Freight Quay':
            cx, cy = px(75, 48.4)
        if a['name'] == 'Tally Office':                                                                  # inside the Cold Store: names must not collide
            big = 23
        if a['name'] == 'Cold Store':
            cy = px(0, a['y'] + a['h'] * .74)[1]
            cx = px(a['x'] + a['w'] * .42, 0)[0]
        halo_text(img, (cx, cy), s, font(big, 800), INK)
    cartouche(img)
    out = Image.fromarray((img.clip(0, 1) * 255).round().astype(np.uint8)).resize((W, H), Image.LANCZOS)
    OUT.mkdir(parents=True, exist_ok=True)
    out.save(OUT / 'chart.webp', quality=82, method=6)
    out.save(ROOT / 'art-build/ui/chart.png')
    (OUT / 'chart.json').write_text(json.dumps({
        'size': [W, H], 'tile': TILE, 'left': LEFT, 'top': TOP,
        'exits': {e['id']: [LEFT + (e['x'] + e['w'] / 2) * TILE, TOP + (e['y'] + e['h'] / 2) * TILE] for e in MAP['extracts']}}, indent=1))
    print(f'chart.webp: {W}x{H} {(OUT / "chart.webp").stat().st_size // 1024} KB')


def rose(d, cx, cy, r):
    at = lambda a, q: (cx + math.sin(math.radians(a)) * q, cy - math.cos(math.radians(a)) * q)
    d.ellipse((cx - r * 1.12, cy - r * 1.12, cx + r * 1.12, cy + r * 1.12), fill=(207, 198, 169))
    for q, w in ((1.0, 2), (.9, 1), (.44, 1)):
        d.ellipse((cx - r * q, cy - r * q, cx + r * q, cy + r * q), outline=INK, width=w * UP)
    for a in range(0, 360, 10):
        d.line((*at(a, r * .9), *at(a, r * (1.0 if a % 30 else .82))), fill=INK, width=UP)
    for a, q in [(k * 90 + 45, .62) for k in range(4)] + [(k * 90, .98) for k in range(4)]:
        for s, fill in ((-1, INK), (1, (207, 198, 169))):
            d.polygon([at(a, r * q), at(a + s * 45, r * .17), (cx, cy)], fill=fill, outline=INK, width=UP)
    d.text(at(0, r * 1.02), 'N', font=font(26, 800), fill=INK, anchor='mb', stroke_width=3 * UP, stroke_fill=(207, 198, 169))


def cartouche(img):
    """Title block in the clear ground north of the road, scale bar under it."""
    x0, y0 = px(61.5, 2.4)
    x1, y1 = px(88, 11)
    a = img[int(y0):int(y1), int(x0):int(x1)]
    a += (np.array([0xD2, 0xC9, 0xAD]) / 255 - a) * .93
    im = Image.fromarray((img.clip(0, 1) * 255).astype(np.uint8))
    d = ImageDraw.Draw(im)
    d.rectangle((x0, y0, x1, y1), outline=INK, width=3 * UP)
    d.rectangle((x0 + 6 * UP, y0 + 6 * UP, x1 - 6 * UP, y1 - 6 * UP), outline=INK, width=UP)
    cx = (x0 + x1) / 2
    d.text((cx, y0 + 40 * UP), 'Brackwater', font=font(54, 800), fill=INK, anchor='mm')
    d.text((cx, y0 + 78 * UP), 'The river works and the freight quay', font=font(18, 600, True), fill=INK, anchor='mm')
    d.text((cx, y0 + 99 * UP), 'Water Authority, sheet 7. Depths in feet at slack water.', font=font(15, 500, True), fill=SOFT, anchor='mm')
    bx, by, step = cx - 10 * T, y0 + 122 * UP, 5 * T                                                      # a tile is a metre
    for i in range(4):
        d.rectangle((bx + i * step, by, bx + (i + 1) * step, by + 7 * UP), fill=INK if i % 2 == 0 else None, outline=INK, width=UP)
    f = font(14, 600, True)
    for i in range(5):
        d.text((bx + i * step, by + 17 * UP), f'{i * 5}' + (' m' if i == 4 else ''), font=f, fill=INK, anchor='mm')
    img[:] = np.asarray(im, np.float32) / 255


if __name__ == '__main__':
    draw()
