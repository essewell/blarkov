"""The wordmark and the launcher icon.

The sign: BLARKOV as an Authority nameplate. The letters are drawn here, stroke by stroke, not taken from a font: narrow,
square-shouldered, cut on one pen width. The river has been through it: a waterline crosses every letter at one height,
below it the glass is dull and stained.

The icon: a hurricane lamp going under, still burning. One waterline, warm above, green below.

    bash art/blender.sh art/ui/sign.py
    $PY art/ui/finish.py wordmark icon
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from clutter import *  # noqa: E402,F401,F403

P, HI = .17, 1.0                                      # pen width, letter height

# Each glyph: its width, its outline, and its holes, in a cell one unit high. Shoulders are cut corners, as on a stencil.
GLYPHS = {
    'B': (.56, [(0, 0), (.43, 0), (.56, .13), (.56, .41), (.472, .505), (.53, .57), (.53, .87), (.40, 1), (0, 1)],
          [(.17, .17), (.335, .17), (.39, .225), (.39, .36), (.335, .415), (.17, .415)], [(.17, .585), (.305, .585), (.36, .64), (.36, .775), (.305, .83), (.17, .83)]),
    'L': (.47, [(0, 0), (.47, 0), (.47, P), (P, P), (P, 1), (0, 1)]),
    'A': (.62, [(0, 0), (.167, 0), (.215, .2), (.405, .2), (.453, 0), (.62, 0), (.405, 1), (.215, 1)], [(.243, .35), (.377, .35), (.318, .84), (.302, .84)]),
    'R': (.57, [(0, 0), (P, 0), (P, .39), (.222, .39), (.388, 0), (.575, 0), (.405, .405), (.56, .55), (.56, .87), (.43, 1), (0, 1)],
          [(.17, .56), (.335, .56), (.39, .615), (.39, .775), (.335, .83), (.17, .83)]),
    'K': (.59, [(0, 0), (P, 0), (P, .3), (.225, .4), (.4, 0), (.59, 0), (.345, .55), (.575, 1), (.385, 1), (P, .58), (P, 1), (0, 1)]),
    'O': (.56, [(0, .13), (.13, 0), (.43, 0), (.56, .13), (.56, .87), (.43, 1), (.13, 1), (0, .87)],
          [(.17, .225), (.225, .17), (.335, .17), (.39, .225), (.39, .775), (.335, .83), (.225, .83), (.17, .775)]),
    'V': (.6, [(.21, 0), (.39, 0), (.6, 1), (.427, 1), (.3, .24), (.173, 1), (0, 1)]),
}
KERN = {'LA': -.03, 'AR': .0, 'OV': -.035, 'KO': -.02, 'RK': .0}
LINE = .30                                            # where the water stood


def curve_solid(polys, mat, z, h, bevel, at=(0, 0)):
    """Filled outlines with holes, extruded, with a rounded lip like fired glass."""
    cu = bpy.data.curves.new('letters', 'CURVE')
    cu.dimensions, cu.fill_mode, cu.extrude, cu.bevel_depth, cu.bevel_resolution = '2D', 'BOTH', max(h / 2 - bevel, .0001), bevel, 4
    cu.offset = -bevel
    for poly in polys:
        sp = cu.splines.new('POLY')
        sp.points.add(len(poly) - 1)
        for pt, (x, y) in zip(sp.points, poly):
            pt.co = (x + at[0], y + at[1], 0, 1)
        sp.use_cyclic_u = True
    ob = bpy.data.objects.new('letters', cu)
    bpy.context.scene.collection.objects.link(ob)
    ob.location.z = z + h / 2
    cu.materials.append(mat)
    return ob


def river_stain(build, line, seed=0):
    """Below the old waterline the enamel has gone matt and brown, with a crust where the surface stood."""
    def surf(g):
        s = build(g)
        y = g.world.y + (g.noise(g.p, 1.6, 3) - .5) * .06
        under = g.step(y, line + .012, line - .012)
        crust = g.step(y, line - .045, line - .004) * g.step(y, line + .016, line + .003)
        run = g.noise(g.p * (9.0, .8, 1.0), 1.0, 4)
        c = g.mix(s.color, s.color * g.mix((.36, .40, .33), (.62, .60, .47), run), under)
        s.color = g.mix(c, shade(PAL['silt'], .75), crust * .85)
        s.gloss = g.mix(s.gloss, .42, under)
        return s
    return surf


def chipped(color, scale, amount, rust=.5):
    """Vitreous enamel with chips that go through to rusted plate."""
    def surf(g):
        s = mats.enamel.surf(g, color=color)
        n = g.noise(g.p, scale, 5, .62)
        chip = g.step(n, 1 - amount, 1 - amount + .012)
        halo = g.step(n, 1 - amount - .05, 1 - amount + .01)
        c = g.mix(s.color, s.color * (.72, .52, .36), halo * rust)
        s.color = g.mix(c, g.mix(shade(PAL['soot'], 1.3), shade(PAL['oxide'], .7), g.noise(g.p, scale * 3, 4)), chip)
        s.gloss = g.mix(s.gloss, .15, chip)
        s.h = s.h - chip * .008
        return s
    return surf


def wordmark():
    start(2000, 620, 5)
    fresh()
    x, solids, gap = 0.0, [], .115
    word = 'BLARKOV'
    for i, ch in enumerate(word):
        w, *outlines = GLYPHS[ch]
        solids.append((outlines, x))
        x += w + gap + KERN.get(word[i:i + 2], 0)
    total = x - gap
    mx, my = .30, .235                                                                      # margins of the plate
    x0, y0, x1, y1 = -mx, -my, total + mx, HI + my
    green = mats.custom('plate', river_stain(chipped(shade(PAL['bottle'], 1.12), 1.7, .272), LINE), edge=.05, wear=.35, space='object')
    chalk = mats.custom('letter', river_stain(chipped(shade(PAL['chalk'], .86), 2.6, .262), LINE), edge=.03, wear=.3, space='object')

    def octagon(a, b, c, d, k):
        return [(a, b + k), (a + k, b), (c - k, b), (c, b + k), (c, d - k), (c - k, d), (a + k, d), (a, d - k)]
    model.slab(octagon(x0, y0, x1, y1, .11), green, -.05, .02, .02)
    model.slab(octagon(x0 - .02, y0 - .02, x1 + .02, y1 + .02, .12), m('iron'), -.07, -.045, .008)
    curve_solid([octagon(x0 + .075, y0 + .075, x1 - .075, y1 - .075, .085), octagon(x0 + .098, y0 + .098, x1 - .098, y1 - .098, .077)], chalk, .018, .012, .003)
    for outlines, dx in solids:
        curve_solid(outlines, chalk, .016, .042, .014, (dx, 0))
    for px in (x0 + .175, x1 - .175):
        for py in (y0 + .175, y1 - .175):
            model.lathe([(0, .0), (.052, 0), (.05, .018), (.034, .034), (0, .038)], m('iron'), (px, py, .02), segments=36)
            model.box((.066, .012, .006), m('dark'), (px, py, .054), 30 + 70 * (px > 1), bevel=.001)
            ln = .30 if py > .5 else .13
            streak = model.grid((.05, ln), lambda x, y: x * 0, _streak(), 8, (px, py - .02 - ln / 2, .0208))
            streak.visible_shadow = False
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    cam = camera((cx, cy, 9), (cx, cy, 0), (x1 - x0) * 1.035)
    cam.rotation_euler = (0, 0, 0)
    world(hexc('#7C8A92'), .30)
    light('AREA', (cx - 2.4, cy + 2.6, 2.6), 265, hexc('#FFF1DC'), 1.3, (cx - .4, cy, 0), size_y=.5)
    light('AREA', (cx + 3.0, cy - 1.8, 2.2), 60, hexc('#8FB0B8'), 1.6, (cx + .5, cy, 0))
    lights_on('lamp')
    shot('sign/wordmark')


def _streak():
    """Rust that has run from a bolt."""
    mt = bpy.data.materials.new('streak')
    nt = mt.node_tree
    nt.nodes.clear()
    co, sep = nt.nodes.new('ShaderNodeTexCoord'), nt.nodes.new('ShaderNodeSeparateXYZ')
    nt.links.new(co.outputs['Generated'], sep.inputs[0])
    grad = nt.nodes.new('ShaderNodeMath')
    grad.operation, grad.inputs[1].default_value = 'POWER', 1.8
    nt.links.new(sep.outputs['Y'], grad.inputs[0])
    side = nt.nodes.new('ShaderNodeMath')                                                  # soft at the sides
    side.operation, side.inputs[1].default_value = 'PINGPONG', .5
    nt.links.new(sep.outputs['X'], side.inputs[0])
    mul = nt.nodes.new('ShaderNodeMath')
    mul.operation = 'MULTIPLY'
    nt.links.new(grad.outputs[0], mul.inputs[0])
    nt.links.new(side.outputs[0], mul.inputs[1])
    d, t, mx = (nt.nodes.new(k) for k in ('ShaderNodeBsdfDiffuse', 'ShaderNodeBsdfTransparent', 'ShaderNodeMixShader'))
    d.inputs[0].default_value = (*shade(PAL['oxide'], .6), 1)
    nt.links.new(mul.outputs[0], mx.inputs[0])
    nt.links.new(t.outputs[0], mx.inputs[1])
    nt.links.new(d.outputs[0], mx.inputs[2])
    nt.links.new(mx.outputs[0], nt.nodes.new('ShaderNodeOutputMaterial').inputs[0])
    return mt


def icon():
    """The lamp alone on clear film, seen straight on. finish.py puts it in the water."""
    start(1024, 1024, 6)
    fresh()
    cam = camera((0, -6, .2), (0, 0, .2), .56)
    cam.rotation_euler = (math.radians(90), 0, 0)
    x, y, z, s = 0, 0, 0, 1.0
    met = mats.painted_steel(color='brass', rust=.12, wear=.5, edge=.008)
    turn = lambda prof, mat: model.lathe([(r * s, h * s) for r, h in prof], mat, (x, y, z), segments=96)
    # stouter than the lamp in the room: every part has to survive at 48 dp
    turn([(0, .01), (.108, .01), (.116, .02), (.116, .068), (.105, .082), (.066, .094), (.058, .106), (0, .108)], met)
    turn([(0, .27), (.066, .27), (.082, .278), (.082, .292), (.054, .31), (.05, .332), (.064, .338), (.064, .348), (.028, .366), (0, .368)], met)
    for sd in (-1, 1):
        model.tube([(sd * .1, 0, .06), (sd * .132, 0, .125), (sd * .134, 0, .225), (sd * .108, 0, .3), (sd * .055, 0, .322)], .0125, met, sides=16)
    model.tube([(a, .0, b) for a, b in arc(0, .315, .092, 6, 174, 15)], .0075, met, sides=12, per=3)
    glow = emission('globe', hexc('#FFA040'), 1.25)
    nt = glow.node_tree                                                                     # hot in the middle, orange at the rim
    e, lw, mix = next(n for n in nt.nodes if n.type == 'EMISSION'), nt.nodes.new('ShaderNodeLayerWeight'), nt.nodes.new('ShaderNodeMix')
    mix.data_type = 'RGBA'
    lw.inputs[0].default_value = .42
    mix.inputs[6].default_value, mix.inputs[7].default_value = (*hexc('#FFC46E'), 1), (*hexc('#D9661C'), 1)
    nt.links.new(lw.outputs['Facing'], mix.inputs[0])
    nt.links.new(mix.outputs[2], e.inputs[0])
    curve = lambda pts: [tuple(q[:2]) for q in model.smooth_path(pts, 10)]
    globe = turn(curve([(.052, .104), (.074, .135), (.082, .175), (.076, .215), (.06, .25), (.052, .272)]), glow)
    globe.visible_shadow = False
    turn(curve([(.0, .118), (.014, .122), (.0205, .142), (.016, .168), (.006, .198), (.0, .222)]), emission('flame', hexc('#FFE9C2'), 9)).location.y = -.12
    light('POINT', (0, -.13, .19), 5, hexc('#FFC993'), .05)
    light('AREA', (-1.2, -1.6, 1.5), 28, hexc('#FFE9CF'), .8, (0, 0, .2))
    light('AREA', (1.2, .7, .9), 20, hexc('#8FB0B8'), .5, (0, 0, .2))
    world(hexc('#7C8A92'), .25)
    lights_on('lamp')
    shot('sign/lamp')


names = [a for a in sys.argv if a in ('wordmark', 'icon')] or ['wordmark', 'icon']
for n in names:
    globals()[n]()
