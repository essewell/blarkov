"""The three traders in their places of work. You know them by shape, hands and tools. No face is ever lit.

    bash art/blender.sh art/ui/traders.py                 all
    bash art/blender.sh art/ui/traders.py mira            one
    $PY art/ui/finish.py traders
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from people import *  # noqa: E402,F401,F403

W, H = 1080, 1200
WARM = hexc('#FFC993')


def walls(mat, back, half=2.2, top=3.0, front=-4.0):
    model.box((half * 2 + 1, .3, top), mat, (0, back + .15, 0), bevel=0)
    for s in (-1, 1):
        model.box((.3, back - front, top), mat, (s * (half + .15), (back + front) / 2, 0), bevel=0)


def gun(at, tilt, kind, seed):
    """A long gun racked on a wall, side on, muzzle to the right. Shapes only: stock, action, barrel."""
    wood, iron = mats.worn_wood(axis='x', color='rust_light' if seed % 2 else 'plank', wear=.4), mats.gunmetal(wear=.4)
    stock = [(-.52, -.05), (-.5, .03), (-.3, .025), (-.2, .03), (.22, .03), (.24, .012), (.2, -.012), (-.1, -.02), (-.2, -.035), (-.27, -.07), (-.31, -.06), (-.3, -.03), (-.36, -.045)]
    parts = [model.slab(stock, wood, -.016, .016, .008, rot=(90, 0, 0))]
    parts.append(bar((-.18, 0, .034), (.62 if kind else .5, 0, .034), .011, iron))
    if kind == 1:
        parts.append(bar((-.05, 0, .012), (.5, 0, .012), .012, iron))
    else:
        parts.append(bar((-.12, -.01, .062), (.14, -.01, .062), .013, iron))
        for x in (-.08, .1):
            parts.append(ball(.018, iron, (x, -.01, .055)))
    parts.append(model.box((.2, .03, .045), iron, (-.12, 0, .005), bevel=.006))
    parts.append(model.tube([(-.2, 0, -.03), (-.17, 0, -.065), (-.12, 0, -.06), (-.1, 0, -.02)], .004, iron, sides=8))
    model.group(parts, at, (0, tilt, 0))


def wool_cap(at, mat, r=.112, tilt=(0, 0, 0)):
    x, y, z = at
    o = [model.lathe([(0, .125), (.045, .121), (.08, .1), (.1, .062), (.107, .03), (.107, .0)], mat, segments=48),
         model.lathe([(.104, .052), (.116, .05), (.119, .03), (.119, .0), (.116, -.018), (.104, -.02)], mat, segments=48)]
    model.group(o, at, tilt).scale = (r / .112, r / .112 * 1.12, r / .112)


def gravik():
    """Quartermaster. A wide back at a bench, everything racked and counted."""
    camera((.55, -2.75, 1.72), (-.02, .3, 1.42), 1.72, shift=(0, .07))
    lime = mats.custom('lime', damp(lambda g: mats.limewash.surf(g, flake=.6)), grime=.6, space='world')
    walls(lime, 1.3)
    for j in range(7):                                                                    # board wall behind the rack
        model.board(4.4, .17, .03, m('darkwood'), 30 + j, (0, 1.27, 1.32 + j * .175), (90, 0, 0))
    for i in range(5):
        z = 1.42 + i * .19
        gun((.42 + .05 * (i % 2), 1.2, z), 0, i % 2, i)
        for x in (.1, .74):
            model.box((.03, .09, .02), m('wood'), (x, 1.21, z - .022), bevel=.004)
    model.box((1.0, .16, .03), m('wood'), (-.78, 1.17, 1.88), bevel=.005)
    for i in range(9):
        model.box((.09, .1, .065), m(('oxide', 'bottle', 'cloth')[i % 3]), (-1.18 + (i % 5) * .105, 1.17, 1.91 + (i // 5) * .067), bevel=.004)
    for x in (-.55, -.42):
        tin((x, 1.17, 1.91), .045, .12, 'galv')
    # bench with a rifle in pieces under his hands, and the lamp beyond it
    for j in range(4):
        model.board(3.4, .2, .06, m('wood'), 50 + j, (0, .42 + j * .205, .92))
    model.box((3.4, .05, .2), m('wood'), (0, .32, .74), bevel=.01)
    hurricane((-.8, .66, .98), 1.0, watts=40, glow=18)
    model.box((.5, .28, .012), m('cloth'), (.22, .52, .98), -8, bevel=.003)
    gun((.26, .56, 1.01), 0, 1, 3)
    for i in range(12):
        model.cylinder(.008, .058, m('brass'), (.58 + (i % 6) * .025, .8 + (i // 6) * .025, .98), segments=14)
    tin((.62, .62, .98), .04, .09, 'oxide', False)
    # the man: shoulders first
    shirt, hide, wool = mats.canvas(color='wool', grime=.4), mats.leather(wear=.6), mats.wool(color='soot', rib=.012)
    robe([(-.05, .06, .3, .27, .2, .7), (-.05, .06, .7, .265, .2, .3), (-.05, .06, .95, .27, .205, .2), (-.05, .05, 1.15, .3, .21, .25), (-.05, .05, 1.34, .335, .2, .12),
          (-.05, .07, 1.47, .30, .165, .05), (-.05, .1, 1.55, .17, .13, 0), (-.05, .12, 1.6, .1, .1, 0)], shirt, 7, 4)
    robe([(-.05, .07, .3, .295, .22, .3), (-.05, .07, .62, .285, .218, .15), (-.05, .065, .93, .282, .216, .05), (-.05, .065, .965, .286, .22, 0)], hide, 5, 2)        # apron, wrapped right round
    model.tube([(-.05 + math.cos(a) * .292, .065 + math.sin(a) * .226, .94) for a in np.linspace(0, 6.283, 17)], .013, hide, sides=8, per=2)
    for s in (-1, 1):                                                                    # straps cross between the shoulder blades
        model.loft([(-.05 + s * .19, -.125, .95), (-.05 + s * .1, -.155, 1.15), (-.05 - s * .06, -.145, 1.33), (-.05 - s * .15, -.075, 1.47), (-.05 - s * .17, .06, 1.535)],
                   [(.007, .034)] * 5, hide, sides=10)
    model.box((.045, .02, .045), m('brass'), (-.05, -.172, 1.21), 0, bevel=.006)
    model.loft([(-.05, -.18, .93), (-.03, -.2, .86), (-.02, -.2, .76)], [(.007, .03)] * 3, hide, sides=10)
    neck = mats.skin(grime=.4)
    model.loft([(-.05, .1, 1.54), (-.045, .13, 1.63), (-.04, .165, 1.7)], [.078, .07, .072], neck, sides=24)
    ball(.1, neck, (-.035, .19, 1.75), 1.22)
    robe([(-.05, .105, 1.5, .14, .13, .5), (-.05, .115, 1.57, .125, .12, .5), (-.05, .12, 1.61, .098, .1, .1)], wool, 6, 8)                                         # muffler
    beard = mats.wool(color='soot', rib=.01)
    ob = ball(.082, beard, (-.03, .245, 1.68), 1.0)
    model.wrinkle(ob, .02, 30, 2)
    for s in (-1, 1):
        ball(.022, neck, (-.035 + s * .1, .19, 1.755), 1.5, 16)
    ball(.099, mats.wool(color='soot', rib=.01), (-.036, .172, 1.735), 1.0)                                       # cropped hair below the cap
    wool_cap((-.035, .19, 1.785), wool, .113, (-20, 0, 0))
    for s, el, wr in ((1, (.36, .2, 1.13), (.26, .47, 1.07)), (-1, (-.47, .2, 1.14), (-.12, .46, 1.07))):
        a = (-.05 + s * .235, .06, 1.43)
        sleeve([a, (-.05 + s * .345, .08, 1.29), el], [.1, .1, .088], shirt, 3 + s, .1)
        model.lathe([(.075, -.03), (.093, -.026), (.095, .02), (.075, .026)], shirt, el, (30, s * 50, 0), segments=32)                                             # rolled cuff
        mid = tuple((p + q) / 2 for p, q in zip(el, wr))
        model.loft([el, mid, wr], [.062, .058, .04], neck, sides=24)
        hand(wr, (-s * .5, .7, -.35), (0, .3, 1), neck, s, .75, 1.18)
    light('AREA', (1.9, -1.4, 2.6), 24, hexc('#9DB2BA'), 1.2, (0, .2, 1.4))
    light('AREA', (1.2, 1.0, 2.7), 26, hexc('#9DB2BA'), .5, (0, .1, 1.5))


def mira():
    """The medic. Head down over the basin, sleeves up, everything boiled and lined up. Her hat hides her."""
    camera((-.35, -2.35, 1.66), (.0, .3, 1.36), 1.4, shift=(0, .13))
    tile = mats.custom('tiles', lambda g: _tiles(g), grime=.5, wear=.1, space='object')
    walls(mats.limewash(space='world', grime=.6), 1.2)
    panel(4.4, 1.62, .03, tile, (0, 1.2, 0))
    model.box((4.4, .05, .04), m('bottle'), (0, 1.18, 1.62), bevel=.01)
    for z, seed in ((1.74, 5), (2.06, 8)):                                               # bottles and tins above the tiles
        model.box((2.6, .17, .025), m('wood'), (0, 1.1, z), bevel=.005)
        rng = np.random.default_rng(seed)
        x = -1.2
        while x < 1.2:
            k = rng.integers(0, 4)
            if k == 0:
                tin((x, 1.1, z + .025), .036, rng.uniform(.09, .15), 'chalkenamel')
                x += .1
            elif k == 1:
                tin((x, 1.1, z + .025), .03, .08, 'galv')
                x += .08
            else:
                bottle((x, 1.1, z + .025), rng.uniform(.024, .034), rng.uniform(.13, .21))
                x += .078
    cloth, coat = m('linen'), mats.oilskin(color='wet_oilskin', wet=.1)
    model.box((2.6, .72, .05), m('wood'), (0, .4, .92), bevel=.01)                       # table with a cloth on it
    model.drape((1.5, .78), lambda x, y: x * 0, cloth, .01, 4, at=(0, .36, .975), rot=0, seed=6)
    cream = mats.enamel(color=shade(PAL['chalk'], .8), wear=.3, edge=.008)
    bx, by, bz = .06, .2, .978
    model.lathe([(0, .004), (.12, .004), (.14, .02), (.19, .085), (.215, .092), (.216, .099), (.185, .092), (.135, .03), (0, .016)], cream, (bx, by, bz), segments=72)
    model.lathe([(.211, .09), (.221, .095), (.211, .101)], m('bottle'), (bx, by, bz), segments=72)
    w = bpy.data.materials.new('basin water')
    b = next(n for n in w.node_tree.nodes if n.type == 'BSDF_PRINCIPLED')
    b.inputs['Base Color'].default_value, b.inputs['Roughness'].default_value = (.16, .1, .085, 1), .06
    model.cylinder(.174, .002, w, (bx, by, bz + .066), segments=64, bevel=0)
    hurricane((-.43, .33, .985), .95, watts=24, glow=16, color='pewter')
    bottle((.44, .42, .985), .038, .22)
    bottle((.53, .37, .985), .03, .16)
    tin((.37, .22, .985), .042, .06, 'chalkenamel', False)
    for i, x in enumerate((.36, .375, .39)):
        bar((x, .22 + .01 * i, 1.0), (x + .03 * (i - 1), .25, 1.14), .0035, m('steel'), 8)
    for i in range(3):                                                                   # rolled bandages
        r = model.lathe([(0, 0), (.028, 0), (.03, .004), (.03, .056), (.028, .06), (0, .06)], cloth, (-.2 + i * .064, .07 + .01 * (i % 2), 1.012), (0, 90, 24), segments=28)
    rag((.62, .02, .975), .3, .34, 'cloth', 3)
    # her: narrow, forward, sou'wester brim over everything
    robe([(0, .72, .7, .2, .15, .3), (0, .72, .95, .19, .145, .3), (0, .71, 1.12, .2, .15, .3), (0, .68, 1.27, .215, .145, .2), (0, .65, 1.37, .19, .13, .05), (0, .62, 1.43, .1, .1, 0)], mats.canvas(color='wool'), 7, 3)
    robe([(0, .70, .7, .185, .165, .5), (0, .70, .98, .165, .16, .35), (0, .675, 1.2, .15, .155, .1), (0, .66, 1.27, .12, .14, 0)], cloth, 6, 9)                      # apron
    robe([(.0, .665, 1.22, .245, .18, .8), (0, .65, 1.32, .215, .155, .4), (0, .63, 1.4, .145, .125, .1), (0, .61, 1.455, .1, .1, 0)], coat, 7, 6)                     # short cape
    robe([(0, .6, 1.4, .105, .11, .4), (0, .58, 1.46, .1, .105, .3), (0, .56, 1.5, .085, .09, 0)], m('cloth'), 5, 2)                                                      # scarf
    skin = mats.skin(grime=.25)
    ball(.088, m('dark'), (0, .53, 1.535), 1.2)
    brim_hat((0, .53, 1.565), coat, .108, .072, (-30, 4, 176), .05, .07, .115)
    for s, el, wr in ((1, (.27, .52, 1.09), (.12, .27, 1.105)), (-1, (-.26, .5, 1.1), (.0, .26, 1.115))):
        sleeve([(s * .185, .66, 1.32), (s * .25, .62, 1.2), el], [.078, .07, .062], mats.canvas(color='wool'), 5 + s, .1)
        model.lathe([(.05, -.02), (.066, -.018), (.068, .02), (.05, .024)], mats.canvas(color='wool'), el, (-40, s * 40, 0), segments=28)
        model.loft([el, tuple((p + q) / 2 + d for p, q, d in zip(el, wr, (0, 0, .004))), wr], [.044, .038, .028], skin, sides=20)
        hand(wr, (-s * .28 + .05, -.6, -.42), (s * .25, -.5, .75), skin, -s, .55, .92)
    model.drape((.2, .15), lambda x, y: .02 * np.cos(x * 9), cloth, .025, 9, at=(.08, .17, 1.055), rot=20, seed=2)                                                       # the rag she is wringing
    light('AREA', (1.5, -1.4, 2.7), 11, hexc('#A9BCC2'), 1.4, (0, .5, 1.3))
    light('AREA', (1.3, .9, 2.0), 7, hexc('#A9BCC2'), .5, (0, .6, 1.45))


def _tiles(g):
    u, v = g.p.x / .15, g.p.y / .15
    e = (u.frac() - .5).abs().max((v.frac() - .5).abs())
    joint = g.step(e, .465, .485)
    t = g.rand(g.vec(u.floor(), v.floor(), 2.0))
    c = g.mix(shade(PAL['chalk'], .42), shade(PAL['chalk'], .56), t)
    c = g.mix(c, shade(PAL['oxide'], .5), g.step(g.noise(g.p, 3, 5), .66, .8) * .5)
    return Surf(g.mix(c, shade(PAL['silt'], .5), joint), joint * -.004 + g.noise(g.p, 9, 2) * .002, g.mix(.8, .1, joint))


def broker():
    """Behind the counter of the toll office. A hat, a pair of gloves, a ledger, and a wall of other people's keys."""
    camera((.1, -2.6, 1.6), (.02, .3, 1.38), 1.45, shift=(0, .13))
    walls(mats.planks(board=.14, axis='y', space='object', color='darkwood', grime=.5), 1.25)
    drawers(3.2, 2.32, .2, (0, 1.16, .5), 14, 11, 'darkwood', 'wood')                      # pigeonholes with labels
    rng = np.random.default_rng(6)
    for i in range(13):                                                                  # keys on hooks along a rail
        x = -1.15 + i * .19
        bar((x, 1.04, 2.0), (x, .99, 2.01), .005, m('brass'), 8)
        ln = rng.uniform(.08, .12)
        model.tube([(a, .995, b) for a, b in arc(x, 1.975, .022, 0, 360, 9)], .0045, m(('brass', 'iron')[i % 2]), sides=8, per=2)
        bar((x, .995, 1.955), (x + .004, .995, 1.955 - ln), .0048, m(('brass', 'iron')[i % 2]), 8)
        model.box((.026, .006, .024), m(('brass', 'iron')[i % 2]), (x + .013, .995, 1.96 - ln), bevel=.001)
    model.box((3.4, .08, .05), m('wood'), (0, 1.03, 2.02), bevel=.008)
    # counter, and the brass rails of the ticket window either side
    for j in range(3):
        model.board(3.4, .22, .06, m('darkwood'), 80 + j, (0, .02 + j * .222, .95))
    model.box((3.4, .05, .95), m('bottle'), (0, -.08, 0), bevel=.01)
    model.box((3.4, .02, .03), m('brass'), (0, -.1, .98), bevel=.004)
    for s in (-1, 1):
        model.box((.07, .07, 1.5), m('darkwood'), (s * .7, -.03, 1.01), bevel=.01)
        for i in range(5):
            bar((s * (.78 + i * .075), -.03, 1.01), (s * (.78 + i * .075), -.03, 2.4), .0085, m('brass'))
        for z in (1.3, 1.9):
            bar((s * .73, -.03, z), (s * 1.3, -.03, z), .007, m('brass'))
    top = 1.01
    # a shaded lamp: light on the book and the hands, none on him
    lx, ly = -.36, .28
    model.lathe([(0, 0), (.075, 0), (.08, .012), (.05, .03), (.014, .05), (.011, .3), (0, .3)], m('brass'), (lx, ly, top), segments=48)
    model.lathe([(.035, .37), (.05, .36), (.125, .285), (.128, .28), (.12, .282), (.045, .352)], mats.enamel(color=shade(PAL['bottle'], 1.4), wear=.3, edge=.006), (lx, ly, top), segments=64)
    ball(.026, emission('bulb', hexc('#FFC27A'), 24), (lx, ly, top + .3)).visible_shadow = False
    light('POINT', (lx, ly, top + .292), 24, WARM, .024)
    for s in (-1, 1):                                                                     # the ledger
        model.box((.22, .3, .018), m('oxide'), (.09 + s * .112, .11, top), (0, 0, -4), bevel=.003)
        leaf = model.grid((.21, .285), lambda x, y: .028 + .012 * np.cos((x * s + .02) * 13), paper_mat(), 24, (.09 + s * .108, .11, top), -4)
        for i in range(11):
            model.box((.16, .0016, .0006), m('dark'), (.09 + s * .108 + .002 * (i % 3), .21 - i * .02, top + .0335 + .001 * (i % 2)), -4, bevel=0)
    for i, (x, y) in enumerate(((.42, .1), (.43, .1), (.424, .104), (.418, .098), (.475, .15), (.47, .148), (.5, .07))):                                                   # marks, stacked
        model.cylinder(.017, .0045, m('brass'), (x, y, top + (i % 4 if i < 4 else i % 2 if i < 6 else 0) * .0048), segments=32, bevel=.001)
    sx = .5                                                                               # small balance
    model.lathe([(0, 0), (.055, 0), (.058, .012), (.012, .025), (.008, .26), (0, .27)], m('brass'), (sx, .36, top), segments=40)
    bar((sx - .13, .36, top + .262), (sx + .13, .36, top + .238), .0055, m('brass'), 10)
    for s, z in ((-1, .262), (1, .238)):
        for a in (0, 2.1, 4.2):
            bar((sx + s * .13, .36, top + z), (sx + s * .13 + math.cos(a) * .045, .36 + math.sin(a) * .045, top + z - .15), .0012, m('brass'), 6)
        model.lathe([(0, 0), (.03, .002), (.05, .014), (.052, .016), (.03, .006), (0, .004)], m('brass'), (sx + s * .13, .36, top + z - .162), segments=36)
    # the man
    coat, glove, felt = mats.canvas(color='dusk'), mats.leather(color='soot', wear=.35), mats.canvas(color='dusk', grime=.1)
    robe([(0, .62, .8, .245, .17, .15), (0, .62, 1.05, .235, .165, .12), (0, .61, 1.25, .25, .16, .1), (0, .6, 1.38, .245, .14, .04), (0, .59, 1.45, .17, .12, 0), (0, .58, 1.5, .1, .1, 0)], coat, 5, 7)
    for s in (-1, 1):                                                                     # turned-up collar and lapels
        model.loft([(s * .03, .43, 1.17), (s * .075, .435, 1.3), (s * .1, .47, 1.42), (s * .1, .53, 1.52)], [(.01, .02), (.011, .042), (.012, .055), (.011, .04)], coat, sides=14)
    robe([(0, .55, 1.4, .095, .1, .4), (0, .55, 1.47, .092, .098, .4), (0, .55, 1.51, .08, .085, 0)], m('cloth'), 5, 4)
    ball(.09, m('dark'), (0, .565, 1.6), 1.25)
    model.lathe([(0, .125), (.055, .128), (.088, .118), (.098, .09), (.104, .02), (.107, .0), (.175, -.004), (.192, .004), (.193, .008), (.175, .004), (.108, .01)], felt, (0, .55, 1.645), (13, -3, 0), segments=72)
    model.lathe([(.101, .012), (.1072, .014), (.1055, .04), (.1, .042)], m('cloth'), (0, .55, 1.645), (13, -3, 0), segments=72)
    sleeve([(-.225, .6, 1.38), (-.33, .52, 1.2), (-.3, .36, 1.08), (-.16, .22, 1.075)], [.088, .078, .068, .052], coat, 2)
    hand((-.15, .21, 1.075), (.7, -.5, -.12), (.1, .1, 1), glove, -1, .25, 1.02)
    sleeve([(.225, .6, 1.38), (.33, .5, 1.21), (.35, .34, 1.09), (.27, .22, 1.085)], [.088, .078, .068, .052], coat, 6)
    hand((.262, .21, 1.09), (-.5, -.62, -.1), (.25, -.1, 1), glove, 1, .7, 1.02)
    bar((.155, .085, 1.045), (.245, .15, 1.21), .0045, m('dark'), 10)                    # pen
    light('AREA', (-1.7, -1.5, 2.6), 14, hexc('#9DB2BA'), 1.2, (0, .4, 1.3))
    light('AREA', (1.15, .8, 2.45), 30, hexc('#9DB2BA'), .4, (.05, .5, 1.55))
    light('AREA', (-.9, .95, 2.6), 12, hexc('#9DB2BA'), .4, (0, .55, 1.55))


WHO = {'gravik': gravik, 'mira': mira, 'broker': broker}
names = [a for a in sys.argv if a in WHO] or list(WHO)
for n in names:
    start(W, H)
    fresh()
    world(hexc('#7C8A92'), .035)
    WHO[n]()
    shot(f'traders/{n}')
