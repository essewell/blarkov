"""Stencil glyphs for keys, stations, weather and marks: cut-out shapes with the bridges a real stencil needs.

    $PY art/ui/glyphs.py         writes res/drawable-nodpi/glyph_<name>.webp and art-build/ui/glyphs.png

White on clear, 128 px, on a 24 unit grid with 2 units of air; tint them in the app. Show at 20 to 48 dp.
"""
import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / 'app/src/main/res/drawable-nodpi'
S = 48                                              # pixels per unit while drawing
BRIDGE = 1.15                                       # width of a stencil bridge


class Cut:
    def __init__(self):
        self.im = Image.new('L', (24 * S, 24 * S))
        self.d = ImageDraw.Draw(self.im)

    def poly(self, *p, on=1):
        self.d.polygon([(x * S, y * S) for x, y in p], fill=255 * on)
        return self

    def box(self, x0, y0, x1, y1, r=0, on=1):
        self.d.rounded_rectangle((x0 * S, y0 * S, x1 * S, y1 * S), r * S, fill=255 * on)
        return self

    def disc(self, x, y, r, ry=None, on=1):
        ry = ry or r
        self.d.ellipse(((x - r) * S, (y - ry) * S, (x + r) * S, (y + ry) * S), fill=255 * on)
        return self

    def ring(self, x, y, r, w):
        return self.disc(x, y, r).disc(x, y, r - w, on=0)

    def bar(self, x0, y0, x1, y1, w=2.0, on=1):
        """A straight stroke with square ends."""
        n = math.hypot(x1 - x0, y1 - y0)
        a, b = -(y1 - y0) / n * w / 2, (x1 - x0) / n * w / 2
        return self.poly((x0 + a, y0 + b), (x1 + a, y1 + b), (x1 - a, y1 - b), (x0 - a, y0 - b), on=on)

    def cut(self, x0, y0, x1, y1, w=BRIDGE):
        return self.bar(x0, y0, x1, y1, w, on=0)

    def arc(self, x, y, r, a0, a1, w=2.0):
        """Degrees clockwise from three o'clock."""
        self.d.arc(((x - r) * S, (y - r) * S, (x + r) * S, (y + r) * S), a0, a1, fill=255, width=round(w * S))
        return self

    def head(self, x, y, deg, k=3.2):
        """Arrow head with its point at x, y."""
        a = math.radians(deg)
        q = lambda f, s: (x - math.cos(a) * f - math.sin(a) * s, y - math.sin(a) * f + math.cos(a) * s)
        return self.poly((x, y), q(k * 1.05, k), q(k * 1.05, -k))


def wave(g, y, amp=.9, x0=2, x1=22, w=1.8, n=2.5):
    pts = [(x0 + (x1 - x0) * i / 60, y + math.sin(i / 60 * n * 2 * math.pi) * amp) for i in range(61)]
    return g.poly(*[(x, v - w / 2) for x, v in pts], *[(x, v + w / 2) for x, v in reversed(pts)])


def person(g, crouch):
    if crouch:
        return (g.disc(14.6, 7.2, 2.5).poly((10.4, 10.4), (15.2, 10.4), (17.6, 14.2), (15.7, 15.4), (13.7, 12.9), (12.2, 16), (6.4, 15.4), (7, 12.6))
                .bar(11.6, 15, 16.2, 17.4, 2.5).bar(15.3, 16.6, 14.6, 21.6, 2.4).box(13.4, 19.8, 18, 21.8).bar(7.4, 14.6, 6.8, 21.8, 2.6).box(5.5, 19.8, 9.8, 21.8)
                .cut(3, 17.6, 20, 18.6, .9))
    return (g.disc(12, 4.6, 2.6).poly((8.2, 8.2), (15.8, 8.2), (17.4, 15), (15.3, 15.4), (14.6, 12), (14.8, 21.8), (12.6, 21.8), (12.3, 15.6), (11.7, 15.6), (11.4, 21.8), (9.2, 21.8), (9.4, 12), (8.7, 15.4), (6.6, 15))
            .cut(4, 14.1, 20, 14.1, .9))


G = {
    # keys in the raid
    'fire': lambda g: g.box(2, 10, 8.4, 14).poly((9.8, 10.6), (22, 12), (9.8, 13.4)).poly((10, 8.9), (18.4, 3), (13.2, 9.7)).poly((10, 15.1), (18.4, 21), (13.2, 14.3)).cut(5.4, 9, 5.4, 15),
    'stand': lambda g: person(g, False),
    'crouch': lambda g: person(g, True),
    'reload': lambda g: g.poly((3.4, 3), (10.6, 3), (11.2, 11), (14, 20), (6.6, 21.8), (4, 12)).cut(2, 6.2, 12, 6.2).bar(18.4, 9, 18.4, 21, 2.6).head(18.4, 2.6, 270, 4),
    'swap': lambda g: g.bar(3, 8, 17.6, 8, 2.4).head(21.6, 8, 0, 4).bar(21, 16, 6.4, 16, 2.4).head(2.4, 16, 180, 4).cut(9, 5, 9, 11).cut(15, 13, 15, 19),
    'mode_single': lambda g: g.box(9.4, 10.6, 14.6, 21).poly((9.4, 9.4), (14.6, 9.4), (13.8, 5.6), (12, 2.6), (10.2, 5.6)).cut(8, 18.2, 16, 18.2, .9),
    'mode_auto': lambda g: [g.box(x - 2.2, 10.6, x + 2.2, 21).poly((x - 2.2, 9.4), (x + 2.2, 9.4), (x + 1.5, 5.6), (x, 2.6), (x - 1.5, 5.6)) for x in (5, 12, 19)] and g.cut(1, 18.2, 23, 18.2, .9),
    'heal': lambda g: g.poly((14.8, 2.4), (21.6, 9.2), (9.2, 21.6), (2.4, 14.8)).cut(7.4, 9.3, 14.7, 16.6, .95).cut(9.3, 7.4, 16.6, 14.7, .0001).cut(9.8, 6.9, 17.1, 14.2, .95).disc(12, 12, 1.0, on=0),
    'bag': lambda g: g.box(5, 6.4, 19, 21.6, 2.6).arc(12, 6.4, 4.2, 180, 360, 1.8).box(8, 4.2, 9.2, 7, on=0).box(14.8, 4.2, 16, 7, on=0).cut(5, 11.6, 19, 11.6).box(8, 14.4, 16, 19, .6, on=0).box(9.2, 15.6, 14.8, 17.8, .3).box(2.4, 12.6, 4, 19.6, .7).box(20, 12.6, 21.6, 19.6, .7),
    'open': lambda g: g.poly((3, 12), (21, 12), (21, 21), (3, 21)).poly((3.2, 9.6), (19.4, 3), (20.5, 5.8), (4.4, 12.2 - 1.3)).cut(12, 11, 12, 22).box(7, 15.4, 9, 17.4, on=0).box(15, 15.4, 17, 17.4, on=0),
    'lockbox': lambda g: g.box(2.6, 7, 21.4, 20.6, 1).arc(12, 7, 4, 180, 360, 2).cut(2, 11, 9, 11).cut(15, 11, 22, 11).disc(12, 13, 1.9, on=0).poly((11.2, 13), (12.8, 13), (13.4, 17.6), (10.6, 17.6), on=0),
    'chart': lambda g: g.poly((2.6, 5.4), (8, 3), (8, 18.8), (2.6, 21.2)).poly((9.2, 3), (14.8, 5.4), (14.8, 21.2), (9.2, 18.8)).poly((16, 5.4), (21.4, 3), (21.4, 18.8), (16, 21.2)).bar(4, 14.6, 8, 11.4, 1.1, on=0).bar(9.2, 11.2, 14.8, 14.2, 1.1, on=0).bar(16, 13.8, 20, 9, 1.1, on=0),
    'pause': lambda g: g.box(5, 3.4, 10, 20.6).box(14, 3.4, 19, 20.6),
    'turn': lambda g: g.arc(12, 12.6, 8.6, 200, 480, 2.4).head(3.2, 5.6, 115 + 180, .001).poly((1.8, 4.6), (10, 6), (4.2, 12)).cut(19, 17, 23, 20),
    'close': lambda g: g.bar(4.4, 4.4, 19.6, 19.6, 3.2).bar(19.6, 4.4, 4.4, 19.6, 3.2).cut(12.6, 15.6, 15.6, 12.6).cut(8.4, 11.4, 11.4, 8.4),
    'back': lambda g: g.bar(8, 12, 21.6, 12, 3).head(2.4, 12, 180, 6.4).cut(15.6, 9, 15.6, 15),
    'take': lambda g: g.bar(12, 8, 12, 15.4, 3).head(12, 2, 270, 5.4).box(3, 14.6, 5.4, 21.4).box(18.6, 14.6, 21, 21.4).box(6.6, 19, 17.4, 21.4),
    'drop': lambda g: g.bar(12, 2.4, 12, 9.4, 3).head(12, 15.6, 90, 5.4).box(2.4, 19, 11, 21.4).box(13, 19, 21.6, 21.4),
    'door': lambda g: g.poly((4, 2.6), (14, 2.6), (14, 4.8), (6.2, 4.8), (6.2, 21.4), (4, 21.4)).poly((8, 6.2), (19, 3.4), (19, 21.8), (8, 20)).disc(10.6, 13.2, 1, on=0),
    'use': lambda g: g.box(6, 11, 17.6, 21.4, 1.6).box(6.6, 3, 8.8, 9.6, .8).box(9.8, 2.2, 12, 9.6, .8).box(13, 3, 15.2, 9.6, .8).poly((18.6, 18), (18.6, 11.6), (21.6, 9.6), (22.4, 11.4), (20.4, 17)).cut(6, 14, 14, 14, .9),
    # the five stations
    'shelves': lambda g: g.box(2.6, 2.6, 4.8, 21.4).box(19.2, 2.6, 21.4, 21.4).box(6, 9, 18, 11).box(6, 17, 18, 19).box(6.6, 4, 11, 8).box(12.6, 5, 14.4, 8).box(15.4, 3.6, 17.2, 8).box(7.4, 12.2, 9.6, 16).box(11, 13, 17, 16),
    'strongbox': lambda g: g.box(2.6, 3, 21.4, 19.4, .8).box(4.6, 20.2, 8, 22).box(16, 20.2, 19.4, 22).disc(12, 11.2, 5.4, on=0).ring(12, 11.2, 4.4, 1.5).bar(12, 6, 12, 16.4, 1.2).bar(6.8, 11.2, 17.2, 11.2, 1.2).cut(18.6, 3, 18.6, 8, .9).cut(18.6, 14.4, 18.6, 19.4, .9),
    'bench': lambda g: g.box(2, 11.4, 22, 14).box(4, 15.2, 6.6, 22).box(17.4, 15.2, 20, 22).box(7.8, 17.4, 16.2, 19).bar(9.6, 9.2, 17.6, 4.4, 1.7).poly((6.4, 5.6), (10, 3.2), (13, 7.6), (9.4, 10)).cut(9.7, 10.4, 13.9, 7.4, .8),
    'stove': lambda g: g.box(3.6, 8, 20.4, 19.4, .8).box(5, 20.4, 7.6, 22).box(16.4, 20.4, 19, 22).box(14, 1.8, 17, 6.8).box(2.6, 5.4, 12.8, 6.8).box(6, 10.6, 14.6, 16.8, on=0).poly((8, 16.8), (7.6, 14), (9.4, 14.6), (10.2, 11.4), (12.4, 14), (13, 13.2), (13, 16.8)).disc(17.4, 11.6, 1, on=0).disc(17.4, 15.4, 1, on=0),
    'radio': lambda g: g.box(2.4, 8.4, 21.6, 20.8, 1).bar(6, 7.4, 17.4, 2.4, 1.6).disc(16, 14.6, 3.7, on=0).disc(16, 14.6, 2.5).bar(16, 14.6, 18, 12.4, .8, on=0).box(5, 11.4, 10.4, 12.7, on=0).box(5, 14, 10.4, 15.3, on=0).box(5, 16.6, 10.4, 17.9, on=0),
    # weather and tide
    'lowtide': lambda g: wave(g, 19.6).box(5, 3, 8, 16.6).cut(4, 7, 9, 7).cut(4, 11.4, 9, 11.4).bar(15.4, 3, 15.4, 9.6, 2.4).head(15.4, 15.6, 90, 4.6),
    'rain': lambda g: [g.bar(x + 2.2, 3, x - .4, 10.4, 1.9).bar(x - 1.3, 12.8, x - 2.6, 16.4, 1.9) for x in (7, 13, 19)] and wave(g, 20.2, .8),
    'fret': lambda g: g.box(2, 4.4, 13, 6.8).box(15, 4.4, 20, 6.8).box(5, 9.4, 9, 11.8).box(11, 9.4, 22, 11.8).box(2, 14.4, 15, 16.8).box(17, 14.4, 21, 16.8).box(6, 19.4, 18, 21.4),
    'lastlight': lambda g: g.disc(12, 14, 6).box(2, 14, 22, 24, on=0).box(2, 15.4, 22, 17.6).box(6, 19.2, 18, 21).cut(12, 7, 12, 18, .9).bar(12, 2, 12, 5.6, 2).bar(3.6, 5.4, 6.2, 8, 2).bar(20.4, 5.4, 17.8, 8, 2),
    'deadwater': lambda g: g.disc(11, 8.4, 6.4).disc(14.4, 6.6, 5.6, on=0).box(2, 17, 22, 19).box(6, 20.4, 18, 22),
    # places and marks
    'exit': lambda g: g.poly((3, 21.4), (3, 9), (5.6, 4.6), (12, 2.4), (18.4, 4.6), (21, 9), (21, 21.4)).poly((6, 21.4), (6, 10), (8, 6.8), (12, 5.4), (16, 6.8), (18, 10), (18, 21.4), on=0).bar(12, 15, 12, 21.4, 2.6).head(12, 9, 270, 4.2).cut(2, 14, 6, 14).cut(18, 14, 22, 14),
    'shut': lambda g: g.poly((3, 21.4), (3, 9), (5.6, 4.6), (12, 2.4), (18.4, 4.6), (21, 9), (21, 21.4)).poly((5.4, 21.4), (5.4, 10), (7.6, 6.4), (12, 5), (16.4, 6.4), (18.6, 10), (18.6, 21.4), on=0).box(6.6, 9, 8.6, 21.4).box(11, 6.4, 13, 21.4).box(15.4, 9, 17.4, 21.4).box(5.4, 13.6, 18.6, 15.6),
    'wheel': lambda g: g.ring(12, 12, 9.8, 2.4).disc(12, 12, 2.8) and [g.bar(12 + 3.6 * math.cos(a), 12 + 3.6 * math.sin(a), 12 + 8.4 * math.cos(a), 12 + 8.4 * math.sin(a), 2) for a in (math.radians(k * 72 - 90) for k in range(5))] and [g.cut(12 + 7 * math.cos(a), 12 + 7 * math.sin(a), 12 + 10.6 * math.cos(a), 12 + 10.6 * math.sin(a), .9) for a in (math.radians(k * 72 - 54) for k in range(5))],
    'punt': lambda g: g.poly((1.8, 12), (22.2, 12), (18, 17), (6, 17)).cut(12, 11, 12, 18).bar(16.8, 10.8, 14.6, 1.8, 1.4) and wave(g, 20.4, .7, w=1.6),
    'key': lambda g: g.ring(7.6, 12, 5.4, 2.4).box(14, 10.8, 22, 13.2).box(17, 13.2, 18.8, 16.4).box(20.2, 13.2, 22, 17.4),
    'marks': lambda g: g.ring(12, 12, 9.8, 1.8).cut(12, 1, 12, 5).cut(12, 19, 12, 23).poly((7, 16.4), (7, 7.6), (9.2, 7.6), (12, 11.6), (14.8, 7.6), (17, 7.6), (17, 16.4), (14.8, 16.4), (14.8, 11.2), (12, 15), (9.2, 11.2), (9.2, 16.4)),
    'weight': lambda g: g.poly((5.4, 8.6), (18.6, 8.6), (21.4, 21.4), (2.6, 21.4)).arc(12, 7.6, 5, 180, 360, 2).cut(2, 12.4, 22, 12.4),
    'clock': lambda g: g.ring(12, 12, 9.8, 2.2).bar(12, 12.9, 12, 6, 1.9).bar(11.4, 12, 16.6, 14.8, 1.9).cut(1, 12, 5, 12).cut(19, 12, 23, 12),
    'seal': lambda g: g.poly(*[(12 + r * math.cos(a), 12 + r * math.sin(a)) for a, r in ((math.radians(k * 20 + 7), 9.6 + .5 * math.sin(k * 2.3) + .35 * math.cos(k * 4.1)) for k in range(18))]).disc(12, 12, 6.8, on=0).disc(12, 12, 5.7).bar(7.4, 9.6, 16.6, 9.6, 1.1, on=0).bar(6.4, 12.4, 17.6, 12.4, 1.1, on=0).bar(8, 15.2, 16, 15.2, 1.1, on=0),
    'bleed': lambda g: g.disc(12, 14.6, 6.6).poly((6.2, 11.6), (12, 2), (17.8, 11.6)).arc(12, 14.6, 4.6, 60, 130, 0.01).cut(8.4, 15, 11.6, 18.4, 1.3),
    'fracture': lambda g: g.disc(5, 16.6, 2.8).disc(7.6, 19.2, 2.8).disc(16.4, 4.8, 2.8).disc(19, 7.4, 2.8).bar(6.6, 17.4, 17.4, 6.6, 3.6).cut(9, 8, 11.4, 11.4, 1.3).cut(11.2, 11, 13, 12.6, 1.3).cut(12.6, 12.4, 15, 15.6, 1.3),
    'task': lambda g: g.poly((4.4, 2.6), (15.4, 2.6), (19.6, 6.8), (19.6, 21.4), (4.4, 21.4)).poly((15.4, 2.6), (19.6, 6.8), (15.4, 6.8), on=0).box(7.4, 10, 16.6, 11.4, on=0).box(7.4, 13.4, 16.6, 14.8, on=0).box(7.4, 16.8, 12.6, 18.2, on=0),
    'done': lambda g: g.bar(3, 12.4, 9.8, 19.2, 3.2).bar(8.6, 19.2, 21.4, 5.4, 3.2).cut(12.8, 12, 15.6, 14.6),
    'warning': lambda g: g.poly((12, 2.4), (22.4, 21.4), (1.6, 21.4)).poly((10.6, 8.4), (13.4, 8.4), (12.8, 15.4), (11.2, 15.4), on=0).disc(12, 18, 1.3, on=0),
    'settings': lambda g: g.box(3, 5, 21, 7).box(3, 11, 21, 13).box(3, 17, 21, 19).box(12.6, 2.6, 18.4, 9.4, on=0).box(13.8, 2.8, 17.2, 9.2).box(4.6, 8.6, 10.4, 15.4, on=0).box(5.8, 8.8, 9.2, 15.2).box(14.6, 14.6, 20.4, 21.4, on=0).box(15.8, 14.8, 19.2, 21.2),
}


def main():
    RES.mkdir(parents=True, exist_ok=True)
    cell, cols = 132, 11
    rows = -(-len(G) // cols)
    sheet = Image.new('RGB', (cell * cols, (cell + 60) * rows), '#1F4A40')
    d = ImageDraw.Draw(sheet)
    f = ImageFont.truetype(str(ROOT / 'app/src/main/res/font/sofia_sans_semi_condensed.ttf'), 18)
    for i, (n, make) in enumerate(G.items()):
        g = Cut()
        make(g)
        a = g.im.resize((128, 128), Image.LANCZOS)
        assert a.getbbox(), n
        im = Image.new('RGBA', (128, 128), (255, 255, 255, 0))
        im.putalpha(a)
        im.save(RES / f'glyph_{n}.webp', lossless=True, method=6)
        x, y = i % cols * cell, i // cols * (cell + 60)
        for size, dx, dy in ((84, 6, 8), (42, 88, 50)):             # 32 dp and 16 dp on a phone
            m = a.resize((size, size), Image.LANCZOS)
            sheet.paste((228, 230, 223), (x + dx, y + dy), m)
        d.text((x + 8, y + 104), n, font=f, fill='#B9C0BC')
    sheet.save(ROOT / 'art-build/ui/glyphs.png')
    print(len(G), 'glyphs', sum(p.stat().st_size for p in RES.glob('glyph_*')) // 1024, 'KB')


if __name__ == '__main__':
    main()
