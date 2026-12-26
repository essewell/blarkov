"""Material library for the art bible palette.

Every material is a function returning a bpy material, with the same common parameters:

    wear   0..1  chips and rubbing on convex edges, shows what is underneath
    grime  0..1  dirt gathered in corners, under things and near the ground
    wet    0..1  darker, glossier, smoother; above 0.6 the low spots become puddles
    seed         a different patch of the same material
    edge         metres a worn edge reaches in. Keep it below the thickness of the part, or the whole face wears
    space        'object' (props, moves with the thing) or 'world' (ground, buildings: seamless)

`concrete.surf(g, ...)` gives the bare layer, so grounds can stack several with `blend` and `custom`.
Lengths are metres and 1 tile is 1 m, so a detail must be about 0.02 or larger to be seen at 64 px per tile.
"""
from dataclasses import dataclass, replace
import functools

import bpy

from .nodes import Graph, hexc, shade

PAL = {k: hexc(v) for k, v in dict(
    silt='#6E675A', sedge='#6B7350', sedge_dry='#9A8F62', eel='#2F4441', pewter='#8B9293',
    tarmac='#4A4D4E', oxide='#8A4B35', plank='#7A6650', bottle='#1F4A40', chalk='#E4E6DF',
    lamp='#FFB765', signal='#D8D23A', arterial='#9E1B1E', steel='#5C6163', soot='#2B2D2C',
    oilskin='#A59A78', wool='#6F706B', canvas='#7F7960', webbing='#5A5B4A', skin='#A07A67',
    rubber='#33373A', leather='#5E4636', gunmetal='#464B50', polymer='#3A3D3C', brass='#94804F',
    rust_dark='#4E3429', rust_light='#93694C').items()}


@dataclass
class Surf:
    """One layer of matter. h is height in metres and only drives shading, not the mesh."""
    color: object
    h: object = 0.0
    gloss: object = 0.2
    metal: object = 0.0
    emit: object = 0.0
    under: object = None       # color shown where edges are worn through
    under_gloss: float = 0.35


def blend(g, a, b, f):
    """b over a where f is 1."""
    m = lambda n: g.mix(getattr(a, n), getattr(b, n), f)
    return Surf(m('color'), m('h'), m('gloss'), m('metal'), m('emit'),
                g.mix(a.under or a.color, b.under or b.color, f), a.under_gloss)


def _finish(g, s, wear, grime, wet, edge):
    color, h, gloss, metal = s.color, s.h, s.gloss, s.metal
    if wear > 0:
        convex = 1.0 - g.ao(edge, inside=True, local=True)
        near = g.step(convex, 0.03, 0.2)
        ragged = g.noise(g.p, 17, 5, 0.65)
        chip = near * g.step(ragged + near * 0.15, 1.05 - wear, 1.2 - wear)          # paint gone in patches
        chip = chip.max(near * g.step(g.noise(g.p, 4, 4), 0.25, 0.8) * min(0.6, wear))   # and rubbed thin in places
        color = g.mix(color, s.under or PAL['pewter'], chip)
        gloss = g.mix(gloss, s.under_gloss, chip)
        h = h - chip * 0.0015
    if grime > 0:
        corner = 1.0 - g.ao(0.09)
        patch = g.noise(g.p, 3.1, 5, 0.6)
        dirt = (corner * 2.2 * (0.5 + patch * 0.8)).clamp() * min(1.0, grime * 1.6)
        dirt = dirt.max(g.step(patch, 0.4, 0.95) * grime * 0.6)
        color = g.mix(color, g.mix(shade(PAL['silt'], 0.42), shade(PAL['silt'], 0.7), patch), dirt)
        gloss = g.mix(gloss, 0.12, dirt * 0.8)
        metal = g.mix(metal, 0.0, dirt)
    if wet > 0:
        pool = g.step(g.noise(g.p, 1.3, 4, 0.5), 0.93 - wet * 0.6, 1.05 - wet * 0.6) if wet > 0.6 else 0.0
        damp = (g.noise(g.p, 2.3, 3) * 0.6 + wet).clamp() * wet
        color = color * (1.0 - damp * 0.38)
        gloss = g.mix(gloss, 0.78, damp)
        if wet > 0.6:
            pool = pool * g.step(g.up, 0.9, 0.98)
            color = g.mix(color, PAL['eel'], pool * 0.45)
            gloss = g.mix(gloss, 0.97, pool)
            h = h * (1.0 - pool)
    return replace(s, color=color, h=h, gloss=gloss, metal=metal)


def _output(g, s, bump):
    """The render reads only AOVs. The BSDF exists for lit renders (item icons, checks)."""
    normal = g.call('ShaderNodeBump', {}, {'Strength': 1.0, 'Distance': 1.0, 'Height': s.h * bump}, 'Normal') \
        if not isinstance(s.h, (int, float)) else g.normal
    for name, value in (('albedo', s.color), ('nrm', normal), ('mat', g.vec(s.gloss, s.emit, g.ao(0.4, samples=8)))):
        n = g.new('ShaderNodeOutputAOV')
        n.aov_name = name
        g.link(value, n.inputs['Color'])
    rough = 1.0 - s.gloss
    if not isinstance(rough, (int, float)):
        rough = rough.max(0.12)
    b = g.new('ShaderNodeBsdfPrincipled')
    for k, v in {'Base Color': s.color, 'Metallic': s.metal, 'Roughness': rough, 'Normal': normal,
                 'Emission Color': s.color, 'Emission Strength': s.emit}.items():
        g.link(v, b.inputs[k])
    out = g.new('ShaderNodeOutputMaterial')
    g.nt.links.new(b.outputs[0], out.inputs[0])


def custom(name, build, wear=0.0, grime=0.0, wet=0.0, seed=0, space='object', edge=0.02, bump=1.0):
    """Make a material from build(g) -> Surf. Use for layered grounds and one-off paint jobs."""
    mat = bpy.data.materials.new(name)
    g = Graph(mat, space, seed)
    _output(g, _finish(g, build(g), wear, grime, wet, edge), bump)
    return mat


def _material(**defaults):
    def wrap(fn):
        @functools.wraps(fn)
        def make(wear=defaults.get('wear', 0.3), grime=defaults.get('grime', 0.3), wet=defaults.get('wet', 0.0),
                 seed=0, space='object', edge=defaults.get('edge', 0.04), bump=1.0, **kw):
            key = f'{fn.__name__}|{wear}|{grime}|{wet}|{seed}|{space}|{edge}|{bump}|{sorted(kw.items())!r}'
            old = next((m for m in bpy.data.materials if m.get('key') == key), None)
            if old:
                return old
            m = custom(fn.__name__, lambda g: fn(g, **kw), wear, grime, wet, seed, space, edge, bump)
            m['key'] = key
            return m
        make.surf = fn
        LIBRARY[fn.__name__] = make
        return make
    return wrap


LIBRARY = {}

# -- shared recipes ----------------------------------------------------------


def cracks(g, scale, width=0.02, warp=0.35):
    """1 on thin wandering cracks, 0 elsewhere. width is in metres."""
    p = g.warp(g.p, scale * 2.0, warp / scale)
    d = g.cells(p, scale, 'DISTANCE_TO_EDGE')
    gate = g.step(g.noise(g.p, scale * 0.8, 2), 0.35, 0.6)
    return g.step(d, width * scale, 0.0) * gate


def _tone(g, c, amount=0.25, scale=1.7, detail=5):
    """Uneven tone, so no area is one flat value."""
    return g.mix(shade(c, 1 - amount), shade(c, 1 + amount), g.noise(g.p, scale, detail, 0.62))


def _rust(g, amount, scale=5.0):
    """(mask, color) of rust eating in from edges and corners. amount 0..1."""
    m = g.noise(g.warp(g.p, 6, 0.06), scale, 7, 0.68)
    near = 1.0 - g.ao(0.06, inside=True, local=True)
    mask = g.step(m + near * 0.3, 1.0 - amount * 0.75, 1.1 - amount * 0.75)
    c = g.mix(PAL['rust_dark'], shade(PAL['oxide'], 0.85), g.noise(g.p, 9, 6, 0.65))
    return mask, g.mix(c, PAL['rust_light'], g.step(g.noise(g.p, 27, 4), 0.4, 0.95) * 0.75)


# -- ground --------------------------------------------------------------------


@_material(wear=0, grime=0.2, wet=0.35)
def silt(g, stones=0.5):
    big, mid, fine = g.noise(g.p, 1.1, 4), g.noise(g.warp(g.p, 3, 0.12), 4.5, 5), g.noise(g.p, 21, 4)
    c = g.mix(shade(PAL['silt'], 0.62), shade(PAL['silt'], 1.18), big * 0.55 + mid * 0.45)
    c = c * (0.82 + fine * 0.34)
    q, k = g.warp(g.p, 16, 0.03), g.cell_id(g.warp(g.p, 16, 0.03), 15)
    st = g.step(g.cells(q, 15), 0.36, 0.22) * g.step(k, 1.0 - stones * 0.3, 1.02 - stones * 0.3)
    c = g.mix(c, g.mix(shade(PAL['silt'], 0.6), shade(PAL['silt'], 1.5), g.rand(k)), st * 0.8)
    return Surf(c, mid * 0.035 + fine * 0.007 + st * 0.012, 0.28 + (1 - mid) * 0.3)


@_material(wear=0, grime=0.0)
def sedge(g):
    """Thatch and roots under the blades. Real grass comes from foliage.grass on top."""
    streak = g.noise(g.p * (1, 1, 1), 26, 5, 0.7, 1.6)
    big = g.noise(g.p, 1.4, 4)
    c = g.mix(shade(PAL['sedge'], 0.42), shade(PAL['sedge'], 0.85), streak)
    c = g.mix(c, shade(PAL['sedge_dry'], 0.6), g.step(big, 0.45, 0.95) * 0.6)
    return Surf(c, streak * 0.02 + g.noise(g.p, 5, 3) * 0.04, 0.1)


@_material(wear=0, grime=0)
def blade(g, base='sedge', tip='sedge_dry', dry=0.35, dark=1.0):
    """Grass and reed blades. The mesh carries 't': 0 at the root, 1 at the tip. dark scales the whole leaf."""
    t = g.attr('t')
    k = g.part
    c = g.mix(shade(PAL[base], 0.42), shade(PAL[base], 1.15), t)
    c = c * (0.72 + g.rand(k) * 0.56) * dark
    yellow = (g.step(k, 1.0 - dry * 1.15, 1.02 - dry * 1.15) * 0.85 + g.step(t, 0.55, 1.0) * dry * 0.8).clamp()
    return Surf(g.mix(c, PAL[tip] if isinstance(tip, str) else tip, yellow * g.step(t, 0.0, 0.5)), 0.0, 0.22)


@_material(wear=0, grime=0)
def reeds(g, dry=0.75):
    return blade.surf(g, 'sedge', 'sedge_dry', dry)


@_material(wear=0, grime=0.35)
def tarmac(g, crack=0.6, age=0.5):
    stone = g.cell_id(g.p, 34)
    d = g.cells(g.p, 34)
    big, mid = g.noise(g.p, 0.9, 5), g.noise(g.p, 3.7, 5)
    c = g.mix(shade(PAL['tarmac'], 0.78), shade(PAL['tarmac'], 1.3), big * 0.6 + mid * 0.4)
    c = g.mix(c, g.mix(shade(PAL['tarmac'], 0.55), PAL['pewter'], stone), 0.12 + 0.3 * age * mid)
    k = cracks(g, 1.6, 0.016) * crack
    k = k.max(cracks(g, 6.0, 0.010) * g.step(big, 0.6, 0.85) * crack)
    c = g.mix(c, shade(PAL['soot'], 0.65), k)
    oil = g.step(g.noise(g.p, 1.9, 3), 0.8, 1.0)
    c = c * (1.0 - oil * 0.4)
    return Surf(c, (1 - d) * 0.006 + mid * 0.012 - k * 0.012, 0.22 + oil * 0.4 + stone * 0.08)


@_material(wear=0, grime=0.25)
def gravel(g, size=0.045):
    s = 1.0 / size
    p = g.warp(g.p, s * 0.5, size * 0.25)
    d, k = g.cells(p, s, 'DISTANCE_TO_EDGE'), g.cell_id(p, s)
    c = g.mix(shade(PAL['silt'], 0.65), shade(PAL['pewter'], 0.8), k)
    c = g.mix(c, shade(PAL['oxide'], 0.8), g.step(k, 0.9, 0.93) * 0.4)
    c = c * (0.75 + g.noise(g.p, 1.7, 4) * 0.35 + g.noise(g.p, 40, 3) * 0.2)
    c = g.mix(shade(PAL['silt'], 0.32), c, g.step(d, 0.0, 0.14))
    return Surf(c, g.step(d, 0.0, 0.3) * size * (0.25 + k * 0.3), 0.18 + k * 0.2)


@_material(wear=0, grime=0, wet=0)
def water_edge(g, depth=0.5):
    """Shallow water over silt. depth 0 is the wet line, 1 is deep Eel. May be a socket."""
    mud = silt.surf(g)
    ripple = g.noise(g.warp(g.p, 2.5, 0.2), 7, 3)
    foam = g.step(g.noise(g.warp(g.p, 5, 0.1), 12, 5), 0.72, 0.9)
    d = depth
    c = g.mix(mud.color * 0.62, PAL['eel'], g.step(d, 0.05, 0.75) if not isinstance(d, (int, float)) else min(1, d * 1.2))
    if not isinstance(d, (int, float)):
        c = g.mix(c, shade(PAL['chalk'], 0.55), foam * g.step(d, 0.02, 0.09) * g.step(d, 0.2, 0.1) * 0.7)
    return Surf(c, ripple * 0.02 + mud.h * 0.15, 0.93)


# -- masonry -------------------------------------------------------------------


@_material(wear=0.4, grime=0.4, edge=0.06)
def concrete(g, crack=0.4, stain=0.5):
    big, mid = g.noise(g.p, 1.2, 5, 0.6), g.noise(g.p, 5.5, 6, 0.65)
    base = tuple(p * 0.7 + s * 0.5 for p, s in zip(PAL['pewter'], PAL['silt']))         # cement is warmer than steel
    c = g.mix(shade(base, 0.6), shade(base, 1.15), big * 0.5 + mid * 0.5)
    c = g.mix(c, shade(PAL['silt'], 0.95), g.step(g.noise(g.warp(g.p, 2, 0.15), 1.3, 7, 0.65), 0.25, 0.8) * stain)
    pit = g.step(g.cells(g.p, 17), 0.16, 0.06) * g.step(g.cell_id(g.p, 17), 0.45, 0.5)
    k = cracks(g, 1.3, 0.012) * crack
    c = g.mix(c, shade(PAL['silt'], 0.33), k.max(pit * 0.7))
    speck = g.cell_id(g.p, 40)
    c = c * (0.9 + speck * 0.2)
    c = c * (0.86 + g.part * 0.24)
    return Surf(c, mid * 0.012 - pit * 0.006 - k * 0.012 + g.noise(g.p, 30, 3) * 0.003, 0.18 + big * 0.1,
                under=shade(PAL['pewter'], 1.45), under_gloss=0.12)


@_material(wear=0.45, grime=0.35, edge=0.04)
def brick(g, coursed=False, length=0.225, course=0.075, axis='x'):
    """coursed=False: for modelled bricks, varied per piece. coursed=True: a pattern on a flat face."""
    base, h = g.part, 0.0
    joint = 0.0
    if coursed:
        u, v = (g.p.x, g.p.y) if axis == 'x' else (g.p.y, g.p.x)
        row = (v / course).floor()
        u = u / length + row * 0.5
        base = g.rand(g.vec(u.floor(), row, 3.0))
        jx, jy = (u.frac() - 0.5).abs() * length, ((v / course).frac() - 0.5).abs() * course
        wob = (g.noise(g.p, 25, 3) - 0.5) * 0.008
        joint = g.step(jx + wob, length / 2 - 0.013, length / 2 - 0.005)
        joint = joint.max(g.step(jy + wob, course / 2 - 0.013, course / 2 - 0.005))
        h = joint * -0.012
    c = g.mix(shade(PAL['oxide'], 0.5), shade(PAL['oxide'], 1.0), base)
    c = g.mix(c, shade(PAL['soot'], 1.1), g.step(g.rand(base + 0.37), 0.84, 0.9) * 0.6)   # overburnt headers
    c = g.mix(c, shade(PAL['silt'], 1.1), g.step(g.rand(base + 0.71), 0.86, 0.9) * 0.4)
    grain = g.noise(g.p, 32, 5, 0.7)
    c = c * (0.76 + grain * 0.44)
    c = g.mix(c, shade(PAL['chalk'], 0.55), g.step(g.noise(g.p, 6, 5), 0.5, 1.0) * 0.45)   # salts and dust
    if coursed:
        c = g.mix(c, shade(PAL['silt'], 1.05), joint)
    return Surf(c, grain * 0.006 + h, 0.14, under=shade(PAL['rust_light'], 1.2), under_gloss=0.1)


@_material(wear=0.4, grime=0.5)
def limewash(g, flake=0.4):
    big, mid = g.noise(g.p, 1.4, 5), g.noise(g.warp(g.p, 5, 0.08), 5, 6, 0.65)
    c = g.mix(shade(PAL['chalk'], 0.42), shade(PAL['chalk'], 0.8), big * 0.5 + mid * 0.5)
    c = g.mix(c, PAL['silt'], g.step(g.noise(g.p, 2.2, 6), 0.5, 1.0) * 0.45)
    off = g.step(mid * 0.7 + big * 0.3, 1.0 - flake * 0.7, 1.03 - flake * 0.7)
    c = g.mix(c, g.mix(PAL['pewter'], PAL['silt'], g.noise(g.p, 9, 4)), off)
    return Surf(c, off * -0.007 + mid * 0.004, 0.16, under=shade(PAL['silt'], 1.2))


# -- timber --------------------------------------------------------------------


def _timber(g, color, board, axis, polish=0.0):
    u, v = (g.p.x, g.p.y) if axis == 'x' else (g.p.y, g.p.x)
    gap, nail = 0.0, 0.0
    k = g.part
    if board:
        row = (v / board).floor()
        u = u + g.rand(row) * 2.4
        plank = (u / 2.4).floor()
        k = g.rand(g.vec(row, plank, 1.0))
        across = ((v / board).frac() - 0.5).abs() * board
        along = ((u / 2.4).frac() - 0.5).abs() * 2.4
        gap = g.step(across, board / 2 - 0.012, board / 2 - 0.004).max(g.step(along, 1.188, 1.196))
        nx, ny = 1.2 - along - 0.045, across - board * 0.27
        nail = g.step(nx * nx + ny * ny, 0.00016, 0.00006)
    q = g.vec(u * 1.0, v * 1.0 + k * 7.0, g.p.z + k * 3.0)
    wavy = g.warp(q, 1.6, 0.05)
    fibre = g.noise(wavy * (2.2, 34.0, 34.0), 1.0, 5, 0.62)
    ring = g.noise(wavy * (0.7, 11.0, 11.0), 1.0, 3, 0.5, 0.4)
    c = g.mix(shade(color, 0.55), shade(color, 1.3), fibre * 0.6 + ring * 0.4)
    c = c * (0.72 + k * 0.5)
    c = g.mix(c, PAL['pewter'], g.step(g.rand(k + 0.3), 0.3, 1.0) * g.noise(q, 3, 4) * (0.7 - 0.7 * polish))     # silvered by weather
    split = g.step(fibre, 0.2, 0.05) * (1.0 - polish)
    c = g.mix(c, shade(PAL['soot'], 0.8), (split * 0.6).max(gap) if board else split * 0.6)
    if board:
        c = g.mix(c, shade(PAL['rust_dark'], 0.7), nail)
    h = fibre * 0.007 * (1 - polish * 0.8) + ring * 0.004
    if board:
        h = h - gap * 0.02 + k * 0.004
    return Surf(c, h, 0.16 + polish * 0.45 + fibre * 0.08, under=shade(color, 1.75), under_gloss=0.15)


@_material(wear=0.4, grime=0.35, edge=0.015)
def planks(g, board=0.15, axis='x', color='plank'):
    """board=0.15 draws a boarded floor on a flat face. board=None is for modelled boards."""
    return _timber(g, PAL[color], board, axis)


@_material(wear=0.35, grime=0.15, edge=0.025)
def worn_wood(g, axis='x', color='plank'):
    """Handled, oiled wood: gun furniture, tool handles, counters."""
    return _timber(g, PAL[color], None, axis, polish=0.8)


# -- metal ---------------------------------------------------------------------


@_material(wear=0.2, grime=0.3)
def rusted_steel(g, clean=0.2):
    m, rust = _rust(g, 1.0 - clean)
    big, flake = g.noise(g.p, 2.1, 5), g.noise(g.p, 11, 6, 0.7)
    c = g.mix(shade(PAL['steel'], 0.7), rust * (0.62 + big * 0.7), m)
    c = g.mix(c, shade(PAL['soot'], 0.9), g.step(flake, 0.3, 0.05) * 0.6)
    return Surf(c, flake * 0.010 + m * 0.004, g.mix(0.5, 0.14, m), g.mix(0.8, 0.0, m), under=PAL['steel'], under_gloss=0.5)


@_material(wear=0.5, grime=0.35, edge=0.04)
def painted_steel(g, color='bottle', rust=0.35, fade=0.4):
    base = PAL[color] if isinstance(color, str) else color
    big, mid = g.noise(g.p, 1.6, 5), g.noise(g.p, 7, 6, 0.65)
    c = g.mix(base, tuple(v * 0.75 + d * 0.35 for v, d in zip(base, PAL['silt'])), (big * 0.7 + mid * 0.3) * fade)
    c = c * (0.86 + mid * 0.28)
    m, rc = _rust(g, rust)
    halo = g.step(g.noise(g.warp(g.p, 6, 0.06), 5.0, 7, 0.68), 0.8 - rust * 0.75, 1.1 - rust * 0.75)
    c = g.mix(c, shade(PAL['oxide'], 0.8), halo * 0.35)
    scratch = g.step(g.noise(g.p * (3.0, 60.0, 3.0), 1.0, 2, 0.5, 0.6), 0.86, 0.93) * 0.5
    c = g.mix(c, PAL['pewter'], scratch * 0.6)
    c = g.mix(c, rc, m)
    return Surf(c, mid * 0.002 - m * 0.003 + m * g.noise(g.p, 25, 4) * 0.005, g.mix(0.46, 0.14, m), m * 0.0,
                under=g.mix(PAL['pewter'], PAL['rust_dark'], g.noise(g.p, 9, 3)), under_gloss=0.5)


@_material(wear=0.4, grime=0.2, edge=0.04)
def enamel(g, color='bottle'):
    base = PAL[color] if isinstance(color, str) else color
    peel = g.noise(g.p, 26, 2)
    c = g.mix(base, shade(base, 1.25), g.noise(g.p, 1.3, 4))
    spot = g.cells(g.warp(g.p, 14, 0.05), 3.2)
    chip = g.step(spot, 0.11, 0.09) * g.step(g.cell_id(g.p, 3.2), 0.6, 0.62)
    halo = g.step(spot, 0.2, 0.09) * g.step(g.cell_id(g.p, 3.2), 0.6, 0.62)
    c = g.mix(c, shade(PAL['oxide'], 0.8), halo * 0.6)
    c = g.mix(c, shade(PAL['soot'], 1.1), chip)
    return Surf(c, peel * 0.0012 - chip * 0.004, g.mix(0.86, 0.3, chip), under=shade(PAL['soot'], 1.2), under_gloss=0.4)


@_material(wear=0.2, grime=0.35)
def galvanised(g, rust=0.12):
    k = g.cell_id(g.warp(g.p, 14, 0.04), 13)
    big = g.noise(g.p, 1.5, 5)
    c = g.mix(shade(PAL['pewter'], 0.66), shade(PAL['pewter'], 1.15), k * 0.45 + big * 0.55)
    c = g.mix(c, shade(PAL['chalk'], 0.55), g.step(g.noise(g.p, 4, 5), 0.68, 1.0) * 0.4)       # white rust
    m, rc = _rust(g, rust)
    c = g.mix(c, rc, m)
    return Surf(c, g.noise(g.p, 3, 3) * 0.006, g.mix(0.45 + k * 0.2, 0.15, m), 0.6, under=PAL['pewter'], under_gloss=0.6)


@_material(wear=0.1, grime=0.4)
def corrugated(g, pitch=0.1, axis='x', color=None, rust=0.4, sheet=0.9, modelled=False):
    """Ribs run along axis. modelled=True when the mesh already has the wave (model.corrugated)."""
    u, v = (g.p.x, g.p.y) if axis == 'x' else (g.p.y, g.p.x)
    s = painted_steel.surf(g, color, rust=0.0) if color else galvanised.surf(g, rust=0.0)
    k = g.part if modelled else g.rand((v / sheet).floor())
    c = s.color * (0.75 + k * 0.42)
    # Rust runs down the ribs, so stretch it that way.
    streak = g.noise(g.vec(u * 1.3, v * 9.0, k * 9.0), 1.0, 6, 0.66)
    m = g.step(streak * 0.75 + g.noise(g.p, 1.1, 4) * 0.35 + k * 0.15, 1.08 - rust * 0.7, 1.32 - rust * 0.7)
    _, rc = _rust(g, 0.5)
    c = g.mix(c, rc, m)
    h = s.h
    if not modelled:
        wave = (v * (6.28318 / pitch)).sin()
        c = c * (0.9 + wave * 0.1)
        lap = g.step((v / sheet).frac(), 0.02, 0.0) * 0.8
        c = g.mix(c, PAL['soot'], lap)
        h = h + wave * pitch * 0.12
    return Surf(c, h, g.mix(s.gloss, 0.12, m), 0.5, under=s.under, under_gloss=0.4)


@_material(wear=0.1, grime=0.4)
def bitumen(g, roll=1.0, axis='x'):
    v = g.p.y if axis == 'x' else g.p.x
    big, mid, fine = g.noise(g.p, 0.8, 5), g.noise(g.p, 4.2, 6), g.noise(g.p, 28, 4)
    c = g.mix(shade(PAL['tarmac'], 0.6), shade(PAL['tarmac'], 1.35), big * 0.55 + mid * 0.45)
    c = c * (0.8 + fine * 0.4)
    # Felt is laid in rolls: each lap is a ridge with a line of shiny squeezed-out tar.
    t = (v + (g.noise(g.p, 2, 4) - 0.5) * 0.07) / roll
    edge = (t.frac() - 0.5).abs() * roll
    seam = g.step(edge, roll / 2 - 0.05, roll / 2 - 0.01) * (0.35 + g.noise(g.p, 5, 4) * 0.65)
    c = c * (0.86 + g.rand(t.floor()) * 0.28)
    c = g.mix(c, shade(PAL['soot'], 0.8), seam * 0.85)
    c = g.mix(c, shade(PAL['sedge'], 0.6), g.step(g.noise(g.p, 3, 6), 0.7, 1.0) * 0.5)            # moss
    blister = g.step(g.cells(g.p, 2.3), 0.22, 0.05)
    return Surf(c, seam * 0.012 + blister * 0.02 + mid * 0.01 + fine * 0.003, 0.2 + seam * 0.45 + (1 - big) * 0.15)


@_material(wear=0.35, grime=0.12, edge=0.02)
def gunmetal(g, color='gunmetal'):
    fine = g.noise(g.p * (4, 60, 60), 1.0, 3)
    c = g.mix(shade(PAL[color], 0.75), shade(PAL[color], 1.2), g.noise(g.p, 6, 4) * 0.7 + fine * 0.3)
    return Surf(c, fine * 0.0006, 0.55 + fine * 0.12, 0.85, under=shade(PAL['pewter'], 1.1), under_gloss=0.75)


@_material(wear=0.4, grime=0.3, edge=0.025)
def brass(g, color='brass'):
    n = g.noise(g.p, 8, 5)
    c = g.mix(shade(PAL[color], 0.6), shade(PAL[color], 1.15), n)
    c = g.mix(c, shade(PAL['bottle'], 1.8), g.step(g.noise(g.p, 14, 5), 0.72, 1.0) * 0.4)
    return Surf(c, n * 0.001, 0.62, 0.9, under=shade(PAL[color], 1.6), under_gloss=0.8)


@_material(wear=0, grime=0.35)
def glass(g, dirt=0.35):
    n = g.noise(g.p, 2.5, 6)
    c = g.mix(shade(PAL['eel'], 0.9), shade(PAL['pewter'], 0.6), n * 0.5)
    c = g.mix(c, PAL['silt'], g.step(n, 0.5, 1.0) * dirt)
    return Surf(c, 0.0, g.mix(0.96, 0.4, g.step(n, 0.55, 1.0) * dirt))


# -- cloth, skin, kit ------------------------------------------------------------


def folds(g, scale=6.0, depth=0.02, axis=(1.0, 1.0, 1.0)):
    """Soft creases for shading. Big folds should be in the mesh: see model.drape."""
    n = g.noise(g.warp(g.p * axis, scale * 0.4, 0.3 / scale), scale, 2, 0.4, 0.8)
    return (1.0 - (n * 2.0 - 1.0).abs()) * depth


@_material(wear=0.3, grime=0.3, edge=0.04)
def oilskin(g, color='oilskin'):
    f, n = folds(g, 7, 1.0), g.noise(g.p, 3, 5)
    c = _tone(g, PAL[color], 0.2, 3.0)
    c = g.mix(c, shade(PAL[color], 0.5), g.step(f, 0.45, 0.0) * 0.5)
    c = g.mix(c, shade(PAL[color], 1.45), g.step(f, 0.8, 1.0) * 0.5)          # cracked, rubbed creases
    return Surf(c, f * 0.010, 0.52 + n * 0.16, under=shade(PAL[color], 1.4), under_gloss=0.2)


@_material(wear=0.0, grime=0.25)
def wool(g, color='wool', rib=0.03):
    fuzz = g.noise(g.p, 45, 4, 0.75)
    knit = ((g.p.y * (6.283 / rib)).sin() * 0.5 + 0.5) if rib else 0.5
    c = _tone(g, PAL[color], 0.18, 5) * (0.66 + fuzz * 0.42 + knit * 0.2)
    return Surf(c, fuzz * 0.006 + knit * 0.004 + folds(g, 6, 0.012), 0.05)


@_material(wear=0.35, grime=0.35, edge=0.04)
def canvas(g, color='canvas'):
    f = folds(g, 8, 1.0)
    weave = g.noise(g.p * (90, 20, 50), 1.0, 2) * 0.5 + g.noise(g.p * (20, 90, 50), 1.0, 2) * 0.5
    c = _tone(g, PAL[color], 0.22, 4) * (0.82 + weave * 0.36)
    c = g.mix(c, shade(PAL[color], 1.5), g.step(f, 0.86, 1.0) * 0.2)
    c = g.mix(c, shade(PAL[color], 0.55), g.step(g.noise(g.p, 2.2, 6, 0.65), 0.5, 0.85) * 0.5)      # damp and dirt
    return Surf(c, f * 0.005 + weave * 0.002, 0.1, under=shade(PAL[color], 1.5), under_gloss=0.05)


@_material(wear=0.3, grime=0.25, edge=0.025)
def webbing(g, color='webbing', axis='x', rib=0.022):
    v = g.p.x if axis == 'x' else g.p.y
    r = (v * (6.283 / rib)).sin() * 0.5 + 0.5
    c = _tone(g, PAL[color], 0.2, 6) * (0.7 + r * 0.4)
    return Surf(c, r * 0.003, 0.16, under=shade(PAL[color], 1.6), under_gloss=0.1)


@_material(wear=0, grime=0.1)
def skin(g, color='skin'):
    n = g.noise(g.p, 14, 4)
    c = g.mix(shade(PAL[color], 0.75), shade(PAL[color], 1.18), n)
    return Surf(c, g.noise(g.p, 40, 2) * 0.001, 0.32)


@_material(wear=0.25, grime=0.35, edge=0.03)
def rubber(g, color='rubber'):
    n = g.noise(g.p, 6, 5)
    c = g.mix(shade(PAL[color], 0.8), shade(PAL[color], 1.35), n)
    return Surf(c, folds(g, 8, 0.006), 0.38 + n * 0.1, under=shade(PAL['tarmac'], 1.5), under_gloss=0.15)


@_material(wear=0.5, grime=0.25, edge=0.03)
def leather(g, color='leather'):
    d, n = g.cells(g.p, 42, 'DISTANCE_TO_EDGE'), g.noise(g.p, 5, 5)
    c = g.mix(shade(PAL[color], 0.65), shade(PAL[color], 1.3), n)
    return Surf(c, g.step(d, 0.0, 0.2) * 0.002 + folds(g, 9, 0.006), 0.42 + n * 0.15,
                under=shade(PAL[color], 2.1), under_gloss=0.2)


@_material(wear=0.3, grime=0.12, edge=0.02)
def polymer(g, color='polymer'):
    n = g.noise(g.p, 50, 3)
    c = g.mix(shade(PAL[color], 0.85), shade(PAL[color], 1.25), g.noise(g.p, 5, 4))
    return Surf(c, n * 0.0012, 0.3, under=shade(PAL['pewter'], 0.75), under_gloss=0.45)


@_material(wear=0.2, grime=0.45, edge=0.025)
def rope(g, color='sedge_dry'):
    """For model.rope, which twists real strands. The mesh carries 't' along the length."""
    fibre = g.noise(g.p, 48, 4, 0.7)
    c = g.mix(shade(PAL[color], 0.5), shade(PAL[color], 1.15), fibre * 0.6 + g.noise(g.p, 5, 4) * 0.4)
    c = c * (0.8 + g.part * 0.35)
    return Surf(c, fibre * 0.003, 0.1, under=shade(PAL['chalk'], 0.6), under_gloss=0.05)
