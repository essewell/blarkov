"""The hideout: one room in a lock cottage at night, seen from the front. Lit by one lamp (group 'lamp') and by the sky in
the window (group 'window'), rendered apart so the app can tint the window light with the raid's mood and let the lamp
flicker. The stove's fire is a third light, 'fire'. Each station is a picture per level, laid over the empty room.

    bash art/blender.sh art/ui/hideout.py            all
    bash art/blender.sh art/ui/hideout.py radio      one station again
    bash art/blender.sh art/ui/hideout.py look 1 2   quick view with every station at the given levels
    $PY art/ui/finish.py hideout
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from clutter import *  # noqa: E402,F401,F403

W, H = 2560, 1440                               # 16:9. Phones crop it to the middle band, never the sides
BACK, SIDE, TOP, FRONT = 2.0, 3.3, 2.55, -5.2
WIN = (-1.62, -0.22, 1.04, 2.14)                 # window opening x0, x1, z0, z1
GLOW = (0, .06, .62, 1)                          # how far the stove's fire reaches
CAM, LOOK, WIDTH = (0.0, -4.7, 1.58), (0.0, 2.0, 1.25), 7.75
LAMP = (.02, .5, 1.62)

# Where each station changes the picture, in 0..1 of the picture (x0, y0, x1, y1), y down. Generous: finish.py trims.
AREA = {'stove': (.0, .10, .262, .84), 'bench': (.15, .22, .52, .84), 'radio': (.48, .13, .72, .57),
        'strongbox': (.48, .48, .74, .86), 'shelves': (.65, .10, 1, .88)}


def _sooty(s):
    s.color = s.color * (.62, .66, .66)
    return s


def room():
    lime = mats.custom('lime', damp(lambda g: mats.limewash.surf(g, flake=.42)), wear=.2, grime=.5, space='world', edge=.03)
    floor = mats.planks(board=.17, axis='y', space='world', wear=.3, grime=.45, wet=.25, color='plank')
    ceiling = mats.planks(board=.14, axis='x', space='world', grime=.6, color='darkwood')
    dark = m('darkwood')
    x0, x1, z0, z1 = WIN
    xm, mid, deep = (x0 + x1) / 2, (BACK + FRONT) / 2, BACK - FRONT
    for a, b, lo, hi in ((-SIDE - .3, x0, 0, TOP), (x1, SIDE + .3, 0, TOP), (x0, x1, 0, z0), (x0, x1, z1, TOP)):
        model.box((b - a, .34, hi - lo), lime, ((a + b) / 2, BACK + .17, lo), bevel=0)
    for s in (-1, 1):
        model.box((.3, deep + .4, TOP), lime, (s * (SIDE + .15), mid, 0), bevel=0)
    model.box((2 * SIDE + .6, .3, TOP), lime, (0, FRONT - .15, 0), bevel=0)
    model.box((2 * SIDE + .6, deep + .8, .1), floor, (0, mid, -.1), bevel=0)
    model.box((2 * SIDE + .6, deep + .8, .1), ceiling, (0, mid, TOP), bevel=0)
    for x in (-2.35, -.8, .75, 2.3):
        model.wrinkle(model.box((deep, .17, .2), dark, (x, mid, TOP - .2), 90, bevel=.015), .008, 3, int(x * 10) % 50, 0)
    model.box((2 * SIDE, .035, .13), m('bottle'), (0, BACK - .018, 0), bevel=.01)
    model.box((2 * SIDE, .03, .07), dark, (0, BACK - .015, TOP - .27), bevel=.01)

    # Window: deep reveal, painted frame, six panes, a sill with things on it.
    fr = mats.painted_steel(color='chalk', rust=.05, wear=.5, edge=.012, fade=.7)
    yy = BACK + .2
    model.box((x1 - x0 + .16, .36, .045), m('wood'), (xm, BACK + .06, z0 - .045), bevel=.01)
    for x in (x0 + .03, x1 - .03):
        model.box((.06, .07, z1 - z0), fr, (x, yy, z0), bevel=.006)
    for z in (z0, z1 - .06):
        model.box((x1 - x0, .07, .06), fr, (xm, yy, z), bevel=.006)
    for i in (1, 2):
        model.box((.028, .045, z1 - z0), fr, (x0 + (x1 - x0) * i / 3, yy, z0), bevel=.005)
    model.box((x1 - x0, .045, .028), fr, (xm, yy, (z0 + z1) / 2 + .06), bevel=.005)
    pane = model.box((x1 - x0, .004, z1 - z0), glass(.03, (.86, .92, .9)), (xm, yy, z0), bevel=0)
    pane.visible_shadow = pane.visible_diffuse = False
    bottle((x0 + .16, BACK + .06, z0), .035, .24)
    bottle((x0 + .25, BACK + .1, z0), .028, .17)
    tin((x1 - .16, BACK + .07, z0), .045, .1, 'chalkenamel', False)

    hurricane(LAMP, 1.0, watts=130, glow=36)
    i, zz = 0, LAMP[2] + .43
    while zz < TOP - .02:                                   # chain up to the ceiling
        a = i % 2 * math.pi / 2
        model.tube([(LAMP[0] + math.cos(a) * math.cos(q) * .009, LAMP[1] + math.sin(a) * math.cos(q) * .009, zz + math.sin(q) * .02)
                    for q in np.linspace(0, 2 * math.pi, 10)], .0028, m('iron'), sides=6, per=2)
        i, zz = i + 1, zz + .034

    # Left wall: a net, an oar. Right wall: the way out, coats beside it.
    rag((-SIDE + .02, -.1, 1.95), 1.3, .95, 'net', 3, 'right')
    for k, zc in enumerate((1.75, 1.5, 1.3)):
        model.tube([(-SIDE + .06 + .03 * k, -.8 + .2 * j, zc + .14 * math.sin(j * 1.3 + k)) for j in range(8)], .006, m('net'), sides=8)
    bar((-SIDE + .12, .9, 0), (-SIDE + .05, 1.25, 2.2), .02, m('wood'))
    model.box((.02, .15, .62), m('wood'), (-SIDE + .07, 1.27, 1.75), (4, 0, 0), bevel=.008)
    for j in range(6):
        panel(.15, 2.0, .04, m('bottle'), (SIDE, .15 + j * .155, 0), 'left')
    for z in (.35, 1.65):
        model.box((.03, .93, .08), m('iron'), (SIDE - .055, .54, z), bevel=.006)
    ball(.028, m('brass'), (SIDE - .08, .2, 1.02))
    for y, c, h in ((1.32, 'cloth', 1.05), (1.62, 'sack', .85)):
        rag((SIDE - .05, y, 1.85), .42, h, c, int(y * 10), 'left')
        bar((SIDE, y, 1.87), (SIDE - .1, y, 1.9), .012, m('brass'))
    model.drape((2.3, 1.15), lambda x, y: x * 0, mats.wool(color='oxide', rib=.05), .012, 3, at=(.05, .1, .012), rot=3, seed=4)
    coil((-2.75, -.55, 0), .24, 6, .02, seed=2)

    # Bricks against fire, and a stone to stand on: part of the room at every level.
    panel(1.1, 1.5, .05, mats.custom('sooty', lambda g: _sooty(mats.brick.surf(g, coursed=True)), grime=.6), (-2.55, BACK, 0))
    model.box((1.16, .8, .07), mats.concrete(crack=.5), (-2.55, 1.62, 0), bevel=.02)


def grate(x, y, z, w, h, bars, watts, glow):
    for i in range(bars):
        panel(w / bars * .6, h, .006, emission('grate', hexc('#FF8A3C'), glow), (x + (i - (bars - 1) / 2) * w / bars, y, z))
    light('POINT', (x, y - .24, z), watts, hexc('#FF8A3C'), .07, group='fire')


def flue(x, y, z, r=.065):
    model.cylinder(r, TOP - z, m('iron'), (x, y, z), segments=40)
    for h in (z + .02, (z + TOP) / 2, TOP - .06):
        model.cylinder(r + .012, .035, m('iron'), (x, y, h), segments=40)


def stove(level):
    x, y = -2.5, 1.6
    if level == 0:                                          # a bucket with holes in it, cold, and a stopped flue
        model.lathe([(0, 0), (.13, 0), (.17, .3), (.18, .3), (.18, .315), (.165, .315), (.155, .2), (0, .2)], mats.rusted_steel(), (x, y, .07))
        for i in range(5):
            bar((x - .1 + i * .04, y + .03 * (i % 2), .27), (x + .1 - i * .05, y - .05 + .03 * i, .43 + .02 * i), .012, m('crate'), 8)
        model.cylinder(.1, .02, m('iron'), (x, BACK, 1.86), (90, 0, 0))
        model.tube([(x - .03, BACK - .02, 1.86), (x, BACK - .05, 1.86), (x + .03, BACK - .02, 1.86)], .006, m('iron'), sides=8)
        return
    if level == 1:                                          # a pot-bellied stove
        model.lathe([(0, .16), (.15, .16), (.17, .19), (.15, .23), (.2, .32), (.23, .42), (.22, .53), (.16, .63), (.15, .66),
                     (.19, .68), (.19, .71), (0, .72)], m('blackiron'), (x, y, .07))
        for a in np.radians((45, 135, 225, 315)):
            c, s = math.cos(a), math.sin(a)
            model.tube([(x + c * .14, y + s * .14, .25), (x + c * .2, y + s * .2, .16), (x + c * .2, y + s * .2, .07)], .018, m('iron'))
        panel(.17, .13, .02, m('blackiron'), (x, y - .2, .42))
        grate(x, y - .222, .447, .145, .075, 4, 7, 7)
        flue(x, y + .02, .78)
        kettle((x - .02, y - .06, .79))
        sack((x + .43, y + .1, 0), (.26, .2, .3), 5)
        return
    wide, tall, body = (.72, .78, 'blackiron') if level == 2 else (1.0, .84, 'enamel')
    x = -2.47
    model.box((wide, .5, tall - .12), m(body), (x, y + .08, .12), bevel=.02)
    model.box((wide + .05, .56, .045), m('iron'), (x, y + .07, tall - .02), bevel=.012)
    for sx in (-1, 1):
        for sy in (-.12, .28):
            model.box((.05, .05, .08), m('iron'), (x + sx * (wide / 2 - .05), y + sy, .06), bevel=.01)
    fx = x - wide * .24                                     # fire door on the left, oven on the right
    panel(wide * .36, .22, .025, m('blackiron'), (fx, y - .17, .47))
    grate(fx, y - .197, .515, .18, .13, 6, 11 + 4 * level, 8)
    panel(wide * .42, .4, .025, m(body), (x + wide * .23, y - .17, .22))
    panel(wide * .36, .2, .02, m(body), (fx, y - .17, .2))
    bar((x + wide * .08, y - .225, .66), (x + wide * .38, y - .225, .66), .009, m('brass'))
    flue(x + .02, y + .2, tall + .02, .07)
    top = tall + .025
    model.lathe([(0, 0), (.13, 0), (.14, .02), (.14, .17), (.15, .18), (.135, .185), (.13, .16), (0, .165)], m('steel'), (fx - .02, y + .02, top))
    kettle((x + wide * .27, y - .02, top), 1.05, 'steel' if level == 2 else 'chalkenamel')
    if level == 2:
        bar((x - .4, 1.5, 1.95), (x + .4, 1.5, 1.95), .007, m('iron'))
        rag((x + .24, 1.5, 1.95), .3, .4, 'cloth', 2)
        return
    model.box((1.02, .2, .025), m('iron'), (x, BACK - .14, 1.35), bevel=.006)                       # warming shelf
    bar((x - .5, BACK - .24, 1.4), (x + .5, BACK - .24, 1.4), .007, m('brass'))
    ball(.09, mats.leather(color='rust_light', wear=.6), (x - .28, BACK - .16, 1.425), .62).scale = (1.5, 1, 1)
    tin((x + .18, BACK - .15, 1.375), .05, .13, 'oxide')
    tin((x + .32, BACK - .15, 1.375), .045, .1, 'chalkenamel')
    bar((x - .5, y - .235, tall - .02), (x + .5, y - .235, tall - .02), .011, m('brass'))
    rag((x + .3, y - .24, tall - .015), .24, .34, 'cloth', 8)
    bar((x - .58, 1.45, 2.05), (x + .58, 1.45, 2.05), .008, m('iron'))
    for i in range(5):                                      # eels drying, clear of the flue
        xx, ln = x - .52 + i * .1, .42 + .06 * math.sin(i * 2)
        model.loft([(xx, 1.45, 2.05), (xx + .012, 1.44, 2.05 - ln * .3), (xx - .012, 1.44, 2.05 - ln * .7), (xx + .01, 1.45, 2.05 - ln)],
                   [.007, .021, .018, .004], mats.leather(color='soot', wear=.2), sides=12)
    for i, r in enumerate((.09, .075)):
        px = x + .28 + i * .22
        model.cylinder(r, .03, m('brass'), (px, 1.46, 1.72 - r), (90, 0, 0))
        bar((px, 1.45, 1.72), (px, 1.45, 2.04), .009, m('iron'))


def bench(level):
    x0, x1, y, top = -1.75, -.12, 1.62, .86
    xm = (x0 + x1) / 2
    if level == 0:                                          # planks on two boxes
        for i, x in enumerate((x0 + .3, x1 - .32)):
            crate((.4, .36, .58), (x, y + .05, 0), (3, -5)[i], 5, i * 7)
        for j in range(3):
            model.board(x1 - x0 - .06, .17, .03, m('wood'), 60 + j, (xm, y - .1 + j * .18, .58), (0, .3, -1 + j))
        bar((-1.15, 1.5, .625), (-.88, 1.55, .625), .012, m('wood'))
        model.box((.035, .11, .035), m('iron'), (-1.15, 1.5, .615), 10, bevel=.004)
        return
    for j in range(4):
        model.board(x1 - x0, .16, .055, m('wood'), 70 + j, (xm, 1.38 + .165 * j, top - .055))
    for x in (x0 + .08, x1 - .08):
        for yy in (1.38, 1.86):
            model.box((.085, .085, top - .055), m('wood'), (x, yy, 0), bevel=.008)
        model.box((.06, .5, .07), m('wood'), (x, y, .16), bevel=.006)
    model.box((x1 - x0 - .1, .035, .1), m('wood'), (xm, 1.345, top - .16), bevel=.006)
    model.box((x1 - x0 - .16, .42, .025), m('crate'), (xm, y, .2), bevel=.004)
    vx = x1 - .28                                           # the vice
    model.box((.12, .1, .08), m('iron'), (vx, 1.4, top), bevel=.012)
    for yy in (1.33, 1.27):
        model.box((.13, .035, .09), m('iron'), (vx, yy, top + .035), bevel=.008)
    bar((vx, 1.33, top + .055), (vx, 1.17, top + .055), .014, m('steel'))
    bar((vx - .09, 1.18, top + .055), (vx + .09, 1.18, top + .055), .007, m('steel'))
    if level < 3:                                           # a tin of files
        tin((x0 + .15, 1.7, top), .055, .15, 'oxide', False)
        for i in range(4):
            bar((x0 + .13 + i * .012, 1.7, top + .02), (x0 + .1 + i * .035, 1.72, top + .26 + .02 * (i % 2)), .007, m(('wood', 'steel', 'wood', 'brass')[i]))
    goods(x0 + (.16 if level == 1 else .62), x1 - .16, 1.46, .225, 5, .55 if level == 1 else 1, .26)
    if level == 1:
        bar((-1.1, 1.42, top + .012), (-.78, 1.5, top + .012), .011, m('wood'))
        model.box((.03, .1, .03), m('steel'), (-1.1, 1.42, top), 14, bevel=.004)
        return
    for i in range(3):                                      # drawers under the left end
        model.box((.42, .4, .17), m('darkwood'), (x0 + .36, 1.58, .27 + i * .185), bevel=.006)
        panel(.39, .15, .014, m('wood'), (x0 + .36, 1.375, .28 + i * .185))
        panel(.09, .022, .016, m('brass'), (x0 + .36, 1.36, .35 + i * .185))
    px = -1.05                                              # the loading press, with a tray of cases
    for zz, h in ((top, .03), (top + .32, .05)):
        model.box((.16, .12, h), m('oxide'), (px, 1.6, zz), bevel=.008)
    for s in (-1, 1):
        bar((px + s * .05, 1.6, top + .02), (px + s * .05, 1.6, top + .34), .013, m('steel'))
    model.cylinder(.022, .1, m('brass'), (px, 1.6, top + .37))
    bar((px + .08, 1.56, top + .1), (px + .25, 1.38, top + .36), .009, m('steel'))
    ball(.022, m('oxide'), (px + .25, 1.38, top + .36))
    model.box((.19, .1, .012), m('wood'), (px + .265, 1.745, top), bevel=.003)
    for i in range(18):
        model.cylinder(.009, .05, m('brass'), (px + .2 + (i % 6) * .026, 1.72 + (i // 6) * .026, top + .012), segments=16)
    if level == 2:
        return
    lx = -.62                                               # a small lathe
    model.box((.46, .1, .05), m('bottle'), (lx + .02, 1.52, top + .06), bevel=.01)
    for x in (lx - .16, lx + .2):
        model.box((.06, .12, .07), m('bottle'), (x, 1.52, top), bevel=.01)
    model.box((.1, .12, .15), m('bottle'), (lx - .15, 1.52, top + .1), bevel=.02)
    model.box((.06, .1, .13), m('bottle'), (lx + .2, 1.52, top + .1), bevel=.015)
    model.cylinder(.055, .03, m('steel'), (lx - .1, 1.52, top + .19), (0, 90, 0))
    bar((lx - .08, 1.52, top + .19), (lx + .16, 1.52, top + .19), .02, m('steel'))
    model.lathe([(.075, 0), (.09, 0), (.09, .025), (.075, .025), (.075, 0)], m('iron'), (lx - .24, 1.52, top + .19), (0, 90, 0))
    for a in range(4):
        c, s = math.cos(a * math.pi / 4) * .08, math.sin(a * math.pi / 4) * .08
        bar((lx - .23, 1.52 + c, top + .19 + s), (lx - .23, 1.52 - c, top + .19 - s), .005, m('iron'))
    ax = x0 + .3                                            # a plate vest on a stand
    bar((ax, 1.72, top), (ax, 1.72, top + .3), .014, m('wood'))
    v = model.loft([(ax, 1.72, top + z) for z in (.12, .2, .36, .46, .53)],
                   [(.075, .13), (.085, .15), (.09, .165), (.08, .15), (.05, .07)], mats.canvas(color='webbing'), sides=28)
    model.wrinkle(v, .008, 9, 3)
    panel(.21, .22, .03, m('steel'), (ax, 1.64, top + .2), bevel=.012)
    for i in range(3):
        panel(.055, .075, .03, m('cloth'), (ax - .07 + i * .07, 1.625, top + .115), bevel=.008)


def dial(x, y, z, r):
    model.cylinder(r + .01, .02, m('brass'), (x, y, z), (90, 0, 0))
    model.cylinder(r, .004, emission('dial', hexc('#FFC98A'), 2.6), (x, y - .02, z), (90, 0, 0), bevel=.001)
    bar((x, y - .026, z), (x + r * .6, y - .026, z + r * .55), .0025, m('dark'), 8)


def radio(level):
    x, z, d = .72, 1.1, .36
    model.box((1.02, d, .032), m('wood'), (x, BACK - d / 2, z - .032), bevel=.006)
    for s in (-.4, .4):
        bar((x + s, BACK - .02, z - .26), (x + s, BACK - d + .06, z - .03), .013, m('iron'), square=True)
        bar((x + s, BACK - .02, z - .27), (x + s, BACK - .02, z - .03), .013, m('iron'), square=True)
    if level == 0:                                          # cut wires and one dead earphone
        for i in range(3):
            model.tube([(x + .1 + i * .03, BACK, 1.6 + i * .03), (x + .12 + i * .05, BACK - .08, 1.56), (x + .06 + i * .07, BACK - .1, 1.42 - i * .04)],
                       .0045, m(('red', 'dark', 'brass')[i]), sides=8)
        model.cylinder(.045, .03, m('dark'), (x - .2, BACK - .2, z))
        model.tube([(x - .2, BACK - .2, z + .03), (x - .08, BACK - .25, z + .01), (x + .05, BACK - .16, z + .008)], .004, m('dark'), sides=8)
        return
    rx, f = x - .22 if level > 1 else x, BACK - .29         # the receiver
    model.box((.46, .24, .29), m('darkwood'), (rx, BACK - .17, z), bevel=.014)
    panel(.42, .25, .008, m('bottle'), (rx, f, z + .02))
    model.cylinder(.085, .012, m('sack'), (rx - .1, f - .004, z + .145), (90, 0, 0))
    for i in range(5):
        bar((rx - .1 + (i - 2) * .034, f - .02, z + .07), (rx - .1 + (i - 2) * .034, f - .02, z + .22), .004, m('brass'), 8)
    dial(rx + .105, f - .006, z + .185, .05)
    for i in range(3):
        model.cylinder(.016, .022, m('dark'), (rx + .04 + i * .062, f - .006, z + .07), (90, 0, 0), segments=24)
    light('POINT', (rx + .1, f - .16, z + .18), 1.2, hexc('#FFC98A'), .04)
    model.tube([(rx - .15, BACK - .12, z + .29), (rx - .2, BACK - .04, z + .5), (rx - .16, BACK - .02, TOP - .3)], .004, m('dark'), sides=8)
    if level == 1:
        return
    cx = x + .26                                            # chart recorder and a loop aerial
    model.box((.38, .24, .06), m('darkwood'), (cx, BACK - .17, z), bevel=.008)
    model.cylinder(.075, .2, m('paper'), (cx - .12, BACK - .17, z + .145), (0, 90, 0), bevel=.002)
    for s in (-.13, .08):
        model.cylinder(.08, .012, m('brass'), (cx + s, BACK - .17, z + .145), (0, 90, 0))
    bar((cx + .14, BACK - .27, z + .05), (cx - .02, BACK - .27, z + .19), .003, m('brass'), 8)
    model.box((.05, .05, .1), m('brass'), (cx + .15, BACK - .2, z + .06), bevel=.006)
    ax, az = x + .1, 1.92
    for k in range(3):
        model.tube([(a, BACK - .12 - k * .01, b) for a, b in arc(ax, az, .155 + k * .012, 0, 360, 9)], .0035, m('brass'), sides=8, per=1)
    for a, b in ((.185, 0), (0, .185)):
        bar((ax - a, BACK - .11, az - b), (ax + a, BACK - .11, az + b), .009, m('wood'))
    bar((ax, BACK - .11, az - .185), (ax, BACK - .11, z + .1), .01, m('wood'))
    if level == 2:
        return
    model.box((.4, .2, .16), m('bottle'), (rx, BACK - .15, z + .292), bevel=.012)                    # a second set, a barometer, headphones
    dial(rx - .1, BACK - .255, z + .375, .045)
    dial(rx + .02, BACK - .255, z + .375, .045)
    for i in range(3):
        ball(.009, emission('pilot', hexc('#FFB765'), 6), (rx + .1 + i * .035, BACK - .262, z + .4))
        model.cylinder(.011, .022, m('dark'), (rx + .1 + i * .035, BACK - .25, z + .35), (90, 0, 0), segments=24)
    model.cylinder(.09, .035, m('brass'), (x + .43, BACK, 1.78), (90, 0, 0))
    model.cylinder(.074, .006, m('paper'), (x + .43, BACK - .034, 1.78), (90, 0, 0), bevel=.001)
    bar((x + .43, BACK - .042, 1.78), (x + .39, BACK - .042, 1.83), .003, m('dark'), 8)
    hx = x - .46
    model.tube([(a, BACK - .05, b) for a, b in arc(hx, 1.62, .068, -5, 185, 9)], .007, m('dark'), per=3)
    for s in (-1, 1):
        model.cylinder(.034, .028, m('dark'), (hx + s * .068 - .014, BACK - .05, 1.6), (0, 90, 0))
    model.box((.13, .1, .012), m('wood'), (x + .02, BACK - .32, z), bevel=.003)
    bar((x - .03, BACK - .32, z + .028), (x + .07, BACK - .32, z + .032), .005, m('brass'), 8)
    ball(.013, m('dark'), (x + .07, BACK - .32, z + .04), .6)


def strongbox(level):
    x, y = .75, 1.68
    if level == 0:                                          # a cash tin on a stool
        model.box((.36, .28, .035), m('wood'), (x, y, .3), bevel=.008)
        for sx in (-1, 1):
            for sy in (-1, 1):
                bar((x + sx * .17, y + sy * .12, 0), (x + sx * .13, y + sy * .09, .3), .016, m('wood'))
        model.box((.22, .15, .09), m('dark'), (x, y - .01, .335), 6, bevel=.008)
        model.box((.225, .155, .025), m('oxide'), (x, y - .01, .41), 6, bevel=.008)
        model.tube([(x - .035, y - .02, .435), (x, y - .02, .46), (x + .035, y - .02, .435)], .004, m('brass'), sides=8)
        return
    if level == 1:                                          # an ironbound chest
        w, d, h = .62, .38, .27

        def curve(grow, length, mat, off):
            ob = model.slab([(math.cos(t) * (d / 2 + grow), math.sin(t) * (.13 + grow)) for t in np.linspace(0, math.pi, 13)], mat, 0, length, .003)
            ob.rotation_euler, ob.location = (math.radians(90), 0, math.radians(90)), (x + off, y, h + .008)
        model.box((w, d, h), m('wood'), (x, y, 0), bevel=.01)
        curve(0, w, m('wood'), -w / 2)
        for s in (-.22, 0, .22):
            curve(.009, .045, m('iron'), s - .022)
            model.box((.045, .012, h), m('iron'), (x + s, y - d / 2 - .004, 0), bevel=.002)
        panel(.1, .12, .016, m('brass'), (x, y - d / 2 - .008, h - .07))
        model.box((w + .012, .012, .02), m('iron'), (x, y - d / 2 - .002, h - .012), bevel=.002)
        return
    w, d, h, body = (.52, .44, .56, m('steel')) if level == 2 else (.72, .48, .8, m('enamel'))
    model.box((w, d, h), body, (x, y, .05), bevel=.02, segments=4)
    f = y - d / 2
    for s in (-1, 1):
        model.cylinder(.035, .05, m('iron'), (x + s * (w / 2 - .07), f + .07, 0))
    panel(w - .09, h - .09, .03, body, (x + .005, f, .095), bevel=.012)
    for z in (.18, h - .1):
        bar((x - w / 2 + .03, f - .03, z), (x - w / 2 + .03, f - .03, z + .09), .016, m('iron'))
    if level == 2:
        panel(.09, .09, .02, m('brass'), (x + .06, f - .03, .32))
        model.cylinder(.02, .03, m('dark'), (x + .06, f - .05, .365), (90, 0, 0))
        bar((x + .14, f - .06, .36), (x + .14, f - .06, .26), .012, m('brass'))
        return
    cx, cz = x + .04, .05 + h * .52                         # a brass wheel, and chalk lines on the enamel
    for a, b in arc(cx, cz, .125, 17, 305, 5):
        bar((cx, f - .07, cz), (cx + (a - cx) * .8, f - .07, cz + (b - cz) * .8), .008, m('brass'))
        ball(.017, m('brass'), (a, f - .07, b))
    model.tube([(a, f - .07, b) for a, b in arc(cx, cz, .1, 0, 360)], .0095, m('brass'), per=3)
    model.cylinder(.035, .05, m('brass'), (cx, f - .03, cz), (90, 0, 0))
    for z in (.14, .72):
        panel(w - .15, .018, .003, m('chalkenamel'), (x + .005, f - .03, z), bevel=.001)
    panel(.16, .05, .005, m('brass'), (x + .005, f - .03, .645), bevel=.002)
    tin((x - .2, y - .02, .85), .04, .09, 'galv', False)
    books((x + .02, y - .02, .85), 4, 9)


def shelves(level):
    y0, y1 = 1.52, 1.98
    if level == 0:
        crate((.55, .42, .38), (1.95, 1.7, 0), 4, 4, 3)
        crate((.42, .34, .28), (1.93, 1.72, .39), -7, 3, 6)
        sack((2.45, 1.68, 0), (.36, .3, .46), 2)
    elif level == 1:
        rack(1.6, 2.42, y0, y1, (.22, .72, 1.2), 1.62, 11, .8)
        crate((.38, .36, .3), (2.68, 1.68, 0), -6, 3, 6)
    elif level == 2:
        rack(1.56, 2.22, y0, y1, (.2, .62, 1.02, 1.42), 1.86, 12, .95)
        rack(2.28, 2.94, y0, y1, (.2, .62, 1.02, 1.42), 1.86, 13, .95)
    else:
        rack(1.56, 2.22, y0, y1, (.2, .56, .9, 1.24, 1.58, 1.92), 2.24, 15, 1.0, 'darkwood')
        rack(2.28, 2.94, y0, y1, (.2, .56, .9, 1.24, 1.58, 1.92), 2.24, 18, 1.0, 'darkwood')
        drawers(.56, .3, .3, (1.89, y0 + .13, 1.242), 4, 2)
        drawers(.56, .3, .3, (2.61, y0 + .13, .902), 4, 2)
        for i, px in enumerate((1.7, 2.1, 2.5, 2.85)):      # rope and spare lamps hung off the front
            if i % 2:
                hurricane((px, y0 - .1, 1.6 + .02 * i), .62, lit=False, seed=i)
            else:
                coil((px, y0 - .02, 1.74 - .45 * (i // 2)), .1, 4, .012, upright=True, seed=i)


STATIONS = {'stove': stove, 'bench': bench, 'radio': radio, 'strongbox': strongbox, 'shelves': shelves}
ANCHOR = {'stove': (-2.5, 1.5, 1.0), 'bench': (-.95, 1.4, .95), 'radio': (.7, 1.8, 1.3), 'strongbox': (.75, 1.5, .5), 'shelves': (2.2, 1.6, 1.1)}


def main(argv):
    start(W, H)
    fresh()
    camera(CAM, LOOK, WIDTH, shift=(0, -.024))
    x0, x1, z0, z1 = WIN
    light('AREA', ((x0 + x1) / 2 - .5, BACK + 1.3, 2.5), 520, (1, 1, 1), 1.8, ((x0 + x1) / 2 + .35, 0, .3), 'window')
    light('AREA', (0, FRONT + .5, 2.3), 5, hexc('#C9D2D4'), 3.0, (0, 2, .9), 'lamp')       # what the unseen half of the room returns
    room()
    for n, fn in STATIONS.items():
        for lv in range(4):
            tag(f'{n}{lv}', fn, lv)

    def both(name, tags, box=None):
        for w in ('lamp', 'window'):
            show(tags)
            lights_on(w)
            world(hexc('#A9B9C4'), .6 if w == 'window' else 0)
            shot(f'hideout/{name}_{w}', box)

    if argv and argv[0] == 'look':
        for lv in argv[1:]:
            both(f'look{lv}', {f'{n}{lv}' for n in STATIONS})
        return
    if not argv:
        both('room', {f'{n}0' for n in STATIONS})
    for n in [a for a in argv if a in STATIONS] or ([] if argv else STATIONS):
        for lv in (1, 2, 3):
            both(f'{n}{lv}', {f'{k}0' for k in STATIONS if k != n} | {f'{n}{lv}'}, AREA[n])
    for lv in (1, 2, 3) if set(argv or ['fire']) & {'fire', 'stove'} else ():
        for w in ('lamp', 'fire'):
            show({f'stove{lv}', 'bench2', 'radio1', 'strongbox1', 'shelves1'})      # what most people have, so shadows fall right
            lights_on(w)
            world()
            shot(f'hideout/fire{lv}_{w}', GLOW)
    win = project((x0, BACK + .2, z1)) + project((x1, BACK + .2, z0))
    (RAW / 'hideout/meta.json').write_text(json.dumps({
        'area': AREA, 'glow': GLOW, 'anchor': {k: project(v) for k, v in ANCHOR.items()}, 'lamp': project((*LAMP[:2], LAMP[2] + .15)), 'window': win}))


main(sys.argv[sys.argv.index('--') + 1:])
