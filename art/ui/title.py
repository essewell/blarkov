"""The title picture: Brackwater at slack water. The drowned pump house, a moored punt, one Wader with a lamp.
Three pictures, each with the next thing added, so finish.py can cut layers that keep their own reflections.
The same river, from the cottage, is what the hideout window shows in each mood.

    bash art/blender.sh art/ui/title.py            the title layers
    bash art/blender.sh art/ui/title.py windows    five window views
    $PY art/ui/finish.py title windows
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from people import *  # noqa: E402,F401,F403

W, H = 2560, 1440
CAM = (0, 0, 2.15)

# zenith, horizon, glow colour, glow amount, glow heading (degrees from ahead, right is plus), fog distance in metres, cloud
SKY = {
    'title': ('#1B2A33', '#A9A890', '#E8C58E', 1.5, -30, 420, .6),
    'lowtide': ('#5C6E78', '#C9C4AC', '#FFE3BC', .8, 30, 170, .45),
    'rain': ('#434F55', '#77858A', '#8A979B', .1, 0, 80, .8),
    'fret': ('#8C9899', '#A7B0AF', '#A7B0AF', 0, 0, 26, .1),
    'lastlight': ('#26324A', '#9A6448', '#FF9E5E', 1.1, 12, 190, .6),
    'deadwater': ('#0C131E', '#26364A', '#8FA6C8', .5, -14, 150, .5),
}


def sky(mood):
    zen, hor, glow, amount, heading, _, cloud = SKY[mood]
    w = bpy.context.scene.world
    nt = w.node_tree
    nt.nodes.clear()
    n = lambda k, **p: _set(nt.nodes.new(k), p)
    link = nt.links.new
    co = n('ShaderNodeTexCoord')
    sep = n('ShaderNodeSeparateXYZ')
    link(co.outputs['Generated'], sep.inputs[0])
    ramp = n('ShaderNodeValToRGB')
    link(sep.outputs['Z'], ramp.inputs[0])
    z, h = hexc(zen), hexc(hor)
    mid = tuple(a * .55 + b * .45 for a, b in zip(z, h))
    ramp.color_ramp.elements[0].position, ramp.color_ramp.elements[0].color = 0.0, (*h, 1)
    ramp.color_ramp.elements[1].position, ramp.color_ramp.elements[1].color = .55, (*z, 1)
    e = ramp.color_ramp.elements.new(.13)
    e.color = (*mid, 1)
    # long flat clouds
    mp = n('ShaderNodeMapping')
    mp.inputs['Scale'].default_value = (2.2, 2.2, 17)
    link(co.outputs['Generated'], mp.inputs[0])
    no = n('ShaderNodeTexNoise')
    no.inputs['Scale'].default_value, no.inputs['Detail'].default_value = 1.6, 6
    link(mp.outputs[0], no.inputs[0])
    cl = n('ShaderNodeMapRange')
    cl.inputs[1].default_value, cl.inputs[2].default_value, cl.inputs[3].default_value, cl.inputs[4].default_value = .42, .72, 1, 1 - .5 * cloud
    link(no.outputs[0], cl.inputs[0])
    mul = n('ShaderNodeVectorMath', operation='SCALE')
    link(ramp.outputs[0], mul.inputs[0])
    link(cl.outputs[0], mul.inputs['Scale'])
    # afterglow, low and wide
    a = math.radians(heading)
    dot = n('ShaderNodeVectorMath', operation='DOT_PRODUCT')
    dot.inputs[1].default_value = (math.sin(a), math.cos(a), .03)
    link(co.outputs['Generated'], dot.inputs[0])
    pw = n('ShaderNodeMath', operation='POWER')
    mx = n('ShaderNodeMath', operation='MAXIMUM')
    mx.inputs[1].default_value = 0
    link(dot.outputs['Value'], mx.inputs[0])
    link(mx.outputs[0], pw.inputs[0])
    pw.inputs[1].default_value = 14
    low = n('ShaderNodeMapRange')
    low.inputs[1].default_value, low.inputs[2].default_value, low.inputs[3].default_value, low.inputs[4].default_value = 0, .3, amount, 0
    link(sep.outputs['Z'], low.inputs[0])
    ga = n('ShaderNodeMath', operation='MULTIPLY')
    link(pw.outputs[0], ga.inputs[0])
    link(low.outputs[0], ga.inputs[1])
    gl = n('ShaderNodeVectorMath', operation='SCALE')
    gl.inputs[0].default_value = hexc(glow)
    link(ga.outputs[0], gl.inputs['Scale'])
    add = n('ShaderNodeVectorMath', operation='ADD')
    link(mul.outputs[0], add.inputs[0])
    link(gl.outputs[0], add.inputs[1])
    bg = n('ShaderNodeBackground')
    link(add.outputs[0], bg.inputs[0])
    link(bg.outputs[0], n('ShaderNodeOutputWorld').inputs[0])


def _set(node, props):
    for k, v in props.items():
        setattr(node, k, v)
    return node


def fog(mood, cam=CAM):
    """Every material fades to the colour of the horizon with distance. By position, so reflections fade as well."""
    _, hor, _, _, _, dist, _ = SKY[mood]
    for m_ in bpy.data.materials:
        nt = m_.node_tree
        out = next((n for n in nt.nodes if n.type == 'OUTPUT_MATERIAL'), None)
        if out is None or not out.inputs[0].links:
            continue
        src = out.inputs[0].links[0].from_socket
        if m_.get('fogged'):
            src = out.inputs[0].links[0].from_node.inputs[1].links[0].from_socket
        g = nt.nodes.new('ShaderNodeNewGeometry')
        d = nt.nodes.new('ShaderNodeVectorMath')
        d.operation = 'DISTANCE'
        d.inputs[1].default_value = cam
        k = nt.nodes.new('ShaderNodeMath')
        k.operation = 'MULTIPLY'
        k.inputs[1].default_value = -1 / dist
        e = nt.nodes.new('ShaderNodeMath')
        e.operation = 'EXPONENT'
        inv = nt.nodes.new('ShaderNodeMath')
        inv.operation = 'SUBTRACT'
        inv.inputs[0].default_value = 1
        em = nt.nodes.new('ShaderNodeEmission')
        em.inputs[0].default_value = (*(c * .7 for c in hexc(hor)), 1)
        mix = nt.nodes.new('ShaderNodeMixShader')
        for a, b in ((g.outputs['Position'], d.inputs[0]), (d.outputs['Value'], k.inputs[0]), (k.outputs[0], e.inputs[0]),
                     (e.outputs[0], inv.inputs[1]), (inv.outputs[0], mix.inputs[0]), (src, mix.inputs[1]), (em.outputs[0], mix.inputs[2]),
                     (mix.outputs[0], out.inputs[0])):
            nt.links.new(a, b)
        m_['fogged'] = True


def water(rain=False):
    """Slack water: a mirror with a breath on it."""
    m_ = bpy.data.materials.new('river')
    nt = m_.node_tree
    nt.nodes.clear()
    geo = nt.nodes.new('ShaderNodeNewGeometry')
    mp = nt.nodes.new('ShaderNodeMapping')
    mp.inputs['Scale'].default_value = (.55, 1.5, 1)
    nt.links.new(geo.outputs['Position'], mp.inputs[0])
    n1 = nt.nodes.new('ShaderNodeTexNoise')
    n1.inputs['Scale'].default_value, n1.inputs['Detail'].default_value = (3.0, 5) if rain else (.7, 2)
    nt.links.new(mp.outputs[0], n1.inputs[0])
    patch = nt.nodes.new('ShaderNodeTexNoise')                # cat's paws: some water is rougher
    patch.inputs['Scale'].default_value = .035
    mp2 = nt.nodes.new('ShaderNodeMapping')
    mp2.inputs['Scale'].default_value = (.35, 1.6, 1)
    nt.links.new(geo.outputs['Position'], mp2.inputs[0])
    nt.links.new(mp2.outputs[0], patch.inputs[0])
    rg = nt.nodes.new('ShaderNodeMapRange')
    for i, v in zip((1, 2, 3, 4), (.45, .68, .012 if not rain else .12, .09 if not rain else .2)):
        rg.inputs[i].default_value = v
    nt.links.new(patch.outputs[0], rg.inputs[0])
    bp = nt.nodes.new('ShaderNodeBump')
    bp.inputs['Strength'].default_value, bp.inputs['Distance'].default_value = 1, .05 if rain else .006
    nt.links.new(n1.outputs[0], bp.inputs['Height'])
    b = nt.nodes.new('ShaderNodeBsdfPrincipled')
    b.inputs['Base Color'].default_value = (.012, .02, .018, 1)
    b.inputs['IOR'].default_value = 1.33
    b.inputs['Specular IOR Level'].default_value = .9
    nt.links.new(rg.outputs[0], b.inputs['Roughness'])
    nt.links.new(bp.outputs[0], b.inputs['Normal'])
    nt.links.new(b.outputs[0], nt.nodes.new('ShaderNodeOutputMaterial').inputs[0])
    model.box((1400, 1400, .5), m_, (0, 600, -.5), bevel=0)


def bare_tree(at, h, seed, mat):
    rng = np.random.default_rng(seed)

    def limb(p, d, ln, r, depth):
        q = [np.array(p)]
        for _ in range(4):
            d = d + rng.normal(0, .16, 3) + (0, 0, .04)
            d = d / np.linalg.norm(d)
            q.append(q[-1] + d * ln / 4)
        model.loft(q, [r, r * .85, r * .7, r * .55, r * .3 if depth else .02], mat, sides=7)
        if depth:
            for i in range(rng.integers(3, 6)):
                a = rng.uniform(0, 2 * math.pi)
                nd = d * .55 + np.array([math.cos(a), math.sin(a), rng.uniform(.1, .5)]) * .75
                limb(q[rng.integers(2, 5)], nd / np.linalg.norm(nd), ln * rng.uniform(.45, .7), r * .45, depth - 1)
    limb(at, np.array([0., 0., 1.]), h * .5, h * .035, 3)


def far_bank():
    """A low line of willows, a drowned village and pylons walking away into the haze."""
    earth = mats.silt()
    rng = np.random.default_rng(5)
    dark = mats.custom('scrub', lambda g: Surf(g.mix(shade(PAL['eel'], .5), shade(PAL['sedge'], .8), g.noise(g.p, .7, 4)), 0, .05))
    for x0, x1, y, h, seed in ((-260, -20, 205, 5, 1), (-60, 240, 260, 6.5, 2), (120, 330, 190, 5.5, 3)):
        n = 260
        x = np.linspace(x0, x1, n)
        end = np.minimum(1, np.minimum(x - x0, x1 - x) / 25)
        top = (.8 + h * fields.noise(x, x * 0, .07, 5, seed) ** 1.6 * 1.9 + 1.2 * fields.noise(x, x * 0, .8, 3, seed + 4)) * end
        pts = [(a, b) for a, b in zip(x, top)] + [(x1, -.4), (x0, -.4)]
        model.slab(pts, dark, 0, 6, 0, (0, y, 0), (90, 0, 0))
        model.box((x1 - x0, 8, .5), earth, ((x0 + x1) / 2, y - 6, -.25), bevel=.1)
    for i in range(7):
        bare_tree((rng.uniform(-150, 160), rng.uniform(165, 230), 0), rng.uniform(9, 15), i, dark)
    brick, slate = mats.brick(coursed=True), mats.concrete()
    for x, y, w, h in ((-92, 175, 9, 4.2), (-80, 180, 7, 3.4), (-67, 178, 10, 4.8), (-52, 186, 7, 3.4), (100, 185, 10, 4.5), (112, 190, 7, 3.5)):
        model.box((w, 7, h), brick, (x, y, 0), bevel=0)
        model.slab([(-w / 2 - .3, h), (w / 2 + .3, h), (w / 2 - .6, h + 2.6), (-w / 2 + .6, h + 2.6)], slate, -3.8, 3.8, 0, (x, y, 0), (90, 0, 0))
        model.box((.9, .9, 2), brick, (x + w * .3, y, h + 1.6), bevel=0)
    model.box((4.6, 4.6, 15), brick, (-108, 190, 0), bevel=0)                          # the drowned church
    model.cylinder(2.9, 7.5, slate, (-108, 190, 15), segments=4, bevel=0).data.transform(Matrix.Rotation(math.radians(45), 4, 'Z'))
    iron = m('iron')
    for x, y, h in ((-34, 150, 27), (-58, 235, 27), (-14, 330, 27)):
        for sx in (-1, 1):
            for sy in (-1, 1):
                bar((x + sx * 2.4, y + sy * 2.4, 0), (x + sx * .35, y + sy * .35, h), .13, iron, 6)
        for k in range(7):
            z0, z1 = h * k / 7, h * (k + 1) / 7
            a, b = 2.4 - 2.05 * k / 7, 2.4 - 2.05 * (k + 1) / 7
            bar((x - a, y - a, z0), (x + b, y - b, z1), .08, iron, 6)
            bar((x + a, y - a, z0), (x - b, y - b, z1), .08, iron, 6)
        for z, s in ((h * .7, 5.2), (h * .86, 3.8)):
            bar((x - s, y, z), (x + s, y, z), .12, iron, 6)
            for sx in (-1, 1):
                bar((x + sx * s, y, z), (x + sx * .4, y, z + 1.6), .08, iron, 6)
                bar((x + sx * s, y, z), (x + sx * s, y, z - 1.1), .1, iron, 6)


def pump_house(at=(18.5, 80, 0), rot=-14):
    """Engine hall of 1905, a chimney, and the gantry over the sluice. Half its plinth is under water."""
    wall = mats.custom('brickwork', damp(lambda g: mats.brick.surf(g, coursed=True, length=.45, course=.15), 2.3, .25), wear=.2, grime=.5)
    stone = mats.concrete(crack=.3, stain=.9)
    slate = mats.custom('slate', lambda g: Surf(g.mix(shade(PAL['tarmac'], .55), shade(PAL['pewter'], .5), g.noise(g.p * (3.0, 1.0, 1.0), 1.2, 4)), 0, .35))
    dark = mats.polymer(color='soot')
    lit = emission('window', hexc('#FFB765'), .55)
    parts = []
    add = parts.append

    def stand(points, mat, y, thick, x=0.0, z=0.0):
        add(model.slab(points, mat, 0, thick, .01, (x, y, z), (90, 0, 0)))

    L, D, EV, RIDGE = 25.0, 11.0, 7.4, 11.2
    add(model.box((L, D, EV), wall, (0, 0, 0), bevel=.02))
    add(model.box((L + .7, D + .7, 1.0), stone, (0, 0, -.3), bevel=.08))
    add(model.box((L + .5, D + .5, .45), stone, (0, 0, EV - .1), bevel=.08))
    for s in (-1, 1):                                                                   # gables with a round window, coped in stone
        g = model.slab([(-D / 2, EV), (D / 2, EV), (0, RIDGE)], wall, -.25, .25, .01)
        g.rotation_euler, g.location = (math.radians(90), 0, math.radians(90)), (s * (L / 2 - .25), 0, 0)
        add(g)
        for t in (-1, 1):
            add(bar((s * (L / 2 - .2), t * (D / 2 + .3), EV + .1), (s * (L / 2 - .2), 0, RIDGE + .3), .22, stone, square=True))
    a = math.atan2(RIDGE - EV, D / 2)
    for t in (-1, 1):
        r = model.box((L - .4, math.hypot(D / 2, RIDGE - EV) + .7, .16), slate, bevel=.01)
        r.rotation_euler = (t * -a, 0, 0)
        r.location = (0, t * D / 4 * 1.05, (EV + RIDGE) / 2 + .05)
        add(r)
    add(model.box((L * .5, 2.2, 1.5), dark, (0, 0, RIDGE - .7), bevel=.02))             # louvred lantern on the ridge
    for i in range(14):
        add(model.box((.1, 2.4, 1.4), slate, (-L * .24 + i * L * .48 / 13, 0, RIDGE - .65), bevel=.01))
    add(model.box((L * .52, 2.9, .22), slate, (0, 0, RIDGE + .8), bevel=.05))
    bays = 5
    bw = L / bays
    for i in range(bays + 1):
        add(model.box((.75, .4, EV), wall, (-L / 2 + i * bw, -D / 2 - .2, 0), bevel=.02))
    for i in range(bays):
        x = -L / 2 + (i + .5) * bw
        half, sill, spring = 1.25, 2.5, 5.1
        curve = [(math.cos(q) * half, spring + math.sin(q) * half) for q in np.linspace(0, math.pi, 13)]
        ring = [(math.cos(q) * (half + .35), spring + math.sin(q) * (half + .35)) for q in np.linspace(0, math.pi, 13)]
        stand(curve + [(-half, sill), (half, sill)], lit if i == 1 else dark, -D / 2 - .02, .05, x)
        stand(ring + curve[::-1], stone, -D / 2 - .02, .16, x)
        add(model.box((half * 2 + .6, .35, .22), stone, (x, -D / 2 - .1, sill - .22), bevel=.02))
        for k in (-.42, .42):
            add(bar((x + k, -D / 2 - .1, sill), (x + k, -D / 2 - .1, spring + 1.15), .045, stone, 6))
        for k in range(1, 5):
            add(bar((x - half, -D / 2 - .1, sill + k * .7), (x + half, -D / 2 - .1, sill + k * .7), .04, stone, 6))
    cx, cy = L / 2 - 3.5, D / 2 + 3                                                     # the chimney
    add(model.lathe([(0, 0), (1.5, 0), (1.35, 6), (1.1, 6.1), (.74, 17.2), (.98, 17.4), (1.02, 18.1), (.82, 18.3), (.8, 18.9), (.6, 18.9), (.6, 18), (0, 18)],
                    wall, (cx, cy, 0), segments=40, smooth=25))
    iron = m('iron')                                                                    # gantry over three gates, to the left
    x0, x1, yy = -L / 2 - 13, -L / 2 - .5, -D / 2 + 1.5
    for i in range(4):
        x = x0 + (x1 - x0) * i / 3
        add(model.box((1.0, 3.2, 3.0), stone, (x, yy, -.4), bevel=.06))
        for s in (-1, 1):
            add(bar((x, yy + s * 1.1, 2.6), (x, yy + s * .9, 7.2), .13, iron, square=True))
        add(bar((x, yy - 1.1, 7.1), (x, yy + 1.1, 7.1), .12, iron, square=True))
    for s in (-1, 1):
        add(bar((x0 - .6, yy + s, 7.2), (x1 + .4, yy + s, 7.2), .2, iron, square=True))
        for z in (7.7, 8.2):
            add(bar((x0 - .6, yy + s * 1.1, z), (x1 + .4, yy + s * 1.1, z), .035, iron, 6))
    for i in range(15):
        x = x0 - .6 + (x1 - x0 + 1) * i / 14
        for s in (-1, 1):
            add(bar((x, yy + s * 1.1, 7.2), (x, yy + s * 1.1, 8.2), .035, iron, 6))
    for i, lift in enumerate((.2, 2.1, .5)):
        x = x0 + (x1 - x0) * (i + .5) / 3
        add(model.box((3.0, .25, 3.0), m('oxide'), (x, yy, lift), bevel=.02))
        for z in (.6, 1.5, 2.4):
            add(model.box((3.0, .42, .16), m('oxide'), (x, yy, lift + z), bevel=.02))
        for s in (-.8, .8):
            add(bar((x + s, yy, lift + 3), (x + s, yy, 7.6), .07, iron, 8))
        add(model.box((1.6, .8, .7), m('bottle'), (x, yy, 7.3), bevel=.05))
    model.group(parts, at, rot)
    c = Matrix.Rotation(math.radians(rot), 4, 'Z') @ V((-L / 2 + 1.5 * bw, -D / 2 - 1.5, 4.5))
    light('AREA', V(at) + c, 120, hexc('#FFB765'), 2, V(at) + c + V((0, -5, -2))).visible_glossy = False


def reeds(points, seed, mat, h=(1.3, 2.2), each=34):
    """A clump of reeds at each point: tapered blades bent by last week's wind, some with seed heads."""
    rng = np.random.default_rng(seed)
    v, f = [], []
    for px, py in points:
        for _ in range(each):
            x, y = px + rng.normal(0, .22), py + rng.normal(0, .22)
            ln, a, lean, w = rng.uniform(*h), rng.uniform(0, 6.28), rng.uniform(.05, .55), rng.uniform(.006, .014)
            a = a * .4 + .3
            b = len(v)
            head = rng.random() < .22
            for k, t in enumerate((0, .3, .55, .78, 1)):
                r = (w * (1 - t * .7)) if not (head and t > .7) else w * 2.4 * (1.02 - t) * 4
                cx, cy, cz = x + math.cos(a) * lean * t * t * ln, y + math.sin(a) * lean * t * t * ln, ln * t * (1 - .12 * lean * t) - .05
                v += [(cx - r, cy, cz), (cx + r, cy, cz)]
                if k:
                    f.append((b + 2 * k - 2, b + 2 * k - 1, b + 2 * k + 1, b + 2 * k))
    return model.mesh(np.array(v), np.array(f), mat, smooth=60)


def punt(at, rot):
    tar = mats.worn_wood(axis='x', color='darkwood', wear=.5, grime=.4, edge=.03)
    L, n = 6.2, 25
    v, f = [], []
    for i in range(n):
        t = i / (n - 1) * 2 - 1
        half = .52 * (1 - .28 * abs(t) ** 2.4)
        top, bot = .36 + .16 * t * t, -.16 + .44 * abs(t) ** 5
        x = t * L / 2
        inner = half - .05
        fl = min(bot + .06, top - .03)
        v += [(x, -half * .9, bot), (x, half * .9, bot), (x, half, top), (x, inner, top), (x, inner * .9, fl), (x, -inner * .9, fl), (x, -inner, top), (x, -half, top)]
        if i:
            a, b = (i - 1) * 8, i * 8
            f += [(a + k, a + (k + 1) % 8, b + (k + 1) % 8, b + k) for k in range(8)]
    parts = [model.mesh(np.array(v), np.array(f), tar, smooth=30)]
    for t in (-.93, .93):
        parts.append(model.box((.5, .84, .05), m('wood'), (t * L / 2, 0, .47), bevel=.01))
    for t in (-.45, .3):
        parts.append(model.box((.22, .96, .04), m('wood'), (t * L / 2, 0, .3), bevel=.01))
    parts.append(crate((.6, .42, .34), (-1.9, .02, -.06), 6, 4, 3))
    parts.append(sack((-2.35, .1, .0), (.4, .34, .5), 4))
    parts.append(coil((2.35, .05, .02), .2, 5, .018, seed=3))
    return model.group(parts, at, rot)


def wader(at, rot=0):
    """A person seen from behind and to the side: long coat with a shoulder cape, sou'wester, a lamp held out over the
    water, the punt pole in the other hand."""
    coat, boots, glove = mats.oilskin(color='wet_oilskin', wet=.15), mats.rubber(wet=.4), m('leather')
    parts = []
    for s in (-1, 1):
        parts.append(model.loft([(s * .12, .03, 0), (s * .12, .0, .09), (s * .125, 0, .3), (s * .12, 0, .75)], [(.13, .07), (.078, .072), (.09, .085), (.11, .1)], boots, sides=20))
    parts.append(robe([(0, 0, .36, .33, .27, 1), (0, 0, .6, .29, .235, .8), (0, 0, .88, .225, .175, .35), (0, 0, 1.02, .2, .15, .1), (0, 0, 1.2, .23, .15, .1),
                       (0, -.01, 1.38, .22, .13, 0), (0, -.015, 1.47, .1, .09, 0)], coat, 8, 2))
    parts.append(robe([(.02, -.01, 1.09, .325, .235, .8), (.015, -.01, 1.24, .29, .2, .5), (0, -.012, 1.38, .225, .15, .15), (0, -.015, 1.46, .13, .1, 0), (0, -.01, 1.53, .085, .085, 0)], coat, 7, 5))
    parts.append(robe([(0, 0, 1.44, .1, .1, .1), (0, .0, 1.53, .098, .105, .1), (0, .005, 1.57, .09, .1, 0)], coat, 5, 1))           # collar up
    parts.append(ball(.095, m('dark'), (0, .012, 1.6), 1.15))
    parts.append(brim_hat((0, .01, 1.62), coat, .102, .07, (-4, 3, 0), .045, .075, .125))
    parts.append(sleeve([(.22, .02, 1.33), (.36, .1, 1.17), (.47, .25, 1.12), (.55, .38, 1.17)], [.1, .088, .074, .064], coat, 1))
    parts += hand((.555, .39, 1.175), (.35, .75, .1), (.1, -.2, 1), glove, 1, .95)
    parts.append(sleeve([(-.22, 0, 1.33), (-.36, .02, 1.17), (-.46, .1, 1.1), (-.51, .19, 1.2)], [.1, .088, .074, .064], coat, 4))
    parts += hand((-.52, .2, 1.22), (-.1, .3, .9), (-.9, -.3, 0), glove, -1, .95)
    parts.append(bar((-.6, .24, -.75), (-.5, .24, 3.1), .02, m('wood')))
    parts.append(model.box((.24, .1, .22), m('sack'), (-.24, -.17, .74), (8, 0, 20), bevel=.04, segments=4))
    parts.append(model.tube([(-.26, -.2, .95), (-.12, -.19, 1.2), (.08, -.17, 1.4), (.17, -.02, 1.46)], .014, m('leather'), sides=8))
    parts += hurricane((.6, .47, .745), 1.0, lit=True, glow=60)
    return model.group(parts, at, rot)


KEY = {'title': (hexc('#E8C58E'), 1.1, -62, 9), 'lowtide': (hexc('#FFE3BC'), 1.8, -50, 22), 'rain': (hexc('#B9C6CC'), .4, 20, 50), 'fret': (hexc('#A7B0AF'), .2, 0, 70),
       'lastlight': (hexc('#FF9E5E'), 2.0, -70, 8), 'deadwater': (hexc('#8FA6C8'), .35, -60, 35)}         # colour, strength, where from, height


def scene(mood):
    s = start(W, H)
    fresh()
    s.render.film_transparent = False
    sky(mood)
    c, k, a, up = KEY[mood]
    a, up = math.radians(a), math.radians(up)
    light('SUN', (0, 0, 50), k, c, .03, (math.sin(-a) * 40, 40 * math.cos(a), 50 - 40 * math.tan(up)), 'sky')
    water(mood == 'rain')
    far_bank()


def title():
    scene('title')
    camera(CAM, (0, 80, 2.15), 80, shift=(0, .02))
    tag('hall', pump_house)

    def front():
        rng = np.random.default_rng(2)
        dry = mats.reeds(dry=.8)
        punt((-.2, 15.6, .02), 9)
        fig = (.62, 15.75, .02)
        wader(fig, -28)
        c = Matrix.Rotation(math.radians(-28), 4, 'Z') @ V((.6, .47, .9))
        light('POINT', V(fig) + c, 34, hexc('#FFB765'), .035)
        post = m('wood')
        for x, y, h in ((-4.6, 15.9, 1.5), (-5.0, 17.0, 1.1)):
            model.cylinder(.09, h + .5, post, (x, y, -.5), bevel=.02)
        model.tube([(-3.1, 15.2, .5), (-3.7, 15.5, .3), (-4.3, 15.8, .75), (-4.6, 15.85, 1.05)], .016, m('rope'), sides=8)
        model.tube([(-4.6 + math.cos(q) * .105, 15.9 + math.sin(q) * .105, 1.05 + q * .006) for q in np.linspace(0, 19, 60)], .015, m('rope'), sides=8, per=1)
        left = [(rng.uniform(-6.2, -3.0) - .12 * i, 7.2 + rng.uniform(0, 1.8)) for i in range(16)]
        right = [(rng.uniform(4.3, 6.6), 8.5 + rng.uniform(0, 1.6)) for i in range(13)]
        reeds([p for p in left if p[0] < -3.3], 1, dry, (.7, 1.35), 26)
        reeds(right, 2, dry, (.6, 1.2), 22)
    tag('front', front)
    fog('title')
    for name, tags in (('far', ()), ('hall', ('hall',)), ('front', ('hall', 'front'))):
        show(tags)
        lights_on('lamp', 'sky')
        shot(f'title/{name}')


def windows():
    """What the cottage window looks out on: 680x560, camera a little above the water."""
    for mood in list(SKY)[1:]:
        scene(mood)
        bpy.context.scene.render.resolution_x, bpy.context.scene.render.resolution_y = round(720 * SCALE), round(600 * SCALE)
        cam = (-10, 0, 3.2)
        camera(cam, (6, 80, 4.4), 62)
        pump_house((14, 88, 0), -14)
        rng = np.random.default_rng(4)
        reeds([(rng.uniform(-14, -6), rng.uniform(9, 11)) for _ in range(26)], 3, mats.reeds(dry=.7), (.9, 1.7), 24)
        punt((-6.2, 19, .02), 24)
        fog(mood, cam)
        lights_on('sky', *(() if mood in ('lowtide', 'rain') else ('lamp',)))
        shot(f'windows/{mood}')


(windows if 'windows' in sys.argv else title)()
