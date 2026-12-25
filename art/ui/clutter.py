"""Small things people keep: used by the hideout and the traders' places of work."""
from stage import *  # noqa: F401,F403

PAL.update(darkwood=shade(PAL['plank'], .45), linen=shade(PAL['chalk'], .62), wet_oilskin=shade(PAL['oilskin'], .5), dusk=shade(PAL['tarmac'], .55))
_made = {}


def paper_mat(color='#D2C8AA'):
    c = hexc(color)
    return mats.custom('paper', lambda g: Surf(g.mix(shade(c, .72), c, g.noise(g.p, 6, 4)) * (.8 + g.part * .3), 0.0, .15))


RECIPES = {
    'iron': lambda: mats.painted_steel(color='soot', rust=0.3, wear=0.5, edge=0.012),
    'blackiron': lambda: mats.painted_steel(color='soot', rust=0.05, wear=0.35, edge=0.012),
    'steel': lambda: mats.painted_steel(color='steel', rust=0.25, wear=0.5, edge=0.01),
    'galv': lambda: mats.galvanised(wear=0.3, edge=0.01),
    'bottle': lambda: mats.painted_steel(color='bottle', rust=0.18, wear=0.6, edge=0.012),
    'enamel': lambda: mats.enamel(color=shade(PAL['bottle'], 1.25), wear=0.5, edge=0.012),
    'chalkenamel': lambda: mats.enamel(color=shade(PAL['chalk'], 0.72), wear=0.5, edge=0.01),
    'oxide': lambda: mats.painted_steel(color='oxide', rust=0.3, wear=0.5, edge=0.01),
    'pewter': lambda: mats.painted_steel(color='pewter', rust=0.25, wear=0.5, edge=0.01),
    'brass': lambda: mats.brass(wear=0.5, edge=0.006),
    'wood': lambda: mats.worn_wood(axis='x', color='plank', wear=0.4, edge=0.01),
    'darkwood': lambda: mats.worn_wood(axis='x', color='darkwood', wear=0.3, edge=0.01),
    'crate': lambda: mats.planks(board=None, axis='x', wear=0.5, grime=0.4),
    'paper': paper_mat,
    'cloth': lambda: mats.canvas(color='canvas'),
    'sack': lambda: mats.canvas(color='silt', grime=0.4),
    'red': lambda: mats.canvas(color='oxide'),
    'linen': lambda: mats.canvas(color='linen', grime=.2),
    'rope': lambda: mats.rope(),
    'leather': lambda: mats.leather(),
    'net': lambda: mats.rope(color='bottle'),
    'dark': lambda: mats.polymer(color='soot', wear=0.1),
    'bottleglass': lambda: mats.glass(dirt=0.2),
    'rubber': lambda: mats.rubber(),
}


def damp(base, line=.62, rough=.07):
    """An old flood line: everything below it is stained, with a pale salt edge."""
    def build(g):
        s = base(g)
        z = g.world.z + (g.noise(g.p, 2.2, 4) - .5) * rough
        under = g.step(z, line + rough * .3, line - rough * .4)
        salt = g.step(z, line - rough * .7, line) * g.step(z, line + rough * .5, line + rough * .07)
        c = g.mix(s.color, s.color * g.mix((.42, .47, .43), (.7, .72, .66), g.noise(g.p, 5, 5)), under)
        s.color = g.mix(c, shade(PAL['chalk'], .62), salt * g.noise(g.p, 9, 4) * .8)
        s.gloss = g.mix(s.gloss, .45, under)
        return s
    return build


def fresh():
    """Forget the shared materials. Call after start(), which empties the scene."""
    _made.clear()


def m(name):
    """A shared material by name, made once per scene."""
    if name not in _made:
        _made[name] = RECIPES[name]()
    return _made[name]


def crate(size, at, rot=0, slats=4, seed=0):
    """Slatted freight box. at is the middle of its base."""
    w, d, h = size
    k, sh = m('crate'), h / slats
    parts = [model.box((w - .02, d - .02, h - .01), m('darkwood'), (0, 0, .004), bevel=.002)]
    for i in range(slats):
        for y in (-d / 2, d / 2):
            parts.append(model.board(w, .012, sh - .01, k, seed + i, (0, y, i * sh)))
        for x in (-w / 2, w / 2):
            parts.append(model.board(d, .012, sh - .01, k, seed + i + 9, (x, 0, i * sh), 90))
    for x in (-w / 2 + .02, w / 2 - .02):
        parts.append(model.box((.035, .014, h), k, (x, -d / 2 - .01, 0), bevel=.002))
    for i in range(3):
        parts.append(model.board(w, d / 3 - .008, .012, k, seed + 20 + i, (0, (i - 1) * d / 3, h - .006)))
    return model.group(parts, at, rot)


def tin(at, r=.05, h=.12, mat='galv', lid=True):
    model.lathe([(0, 0), (r, 0), (r, .006), (r * .96, .01), (r * .96, h - .01), (r, h - .006), (r, h), (0, h)], m(mat), at, segments=40)
    if lid:
        model.cylinder(r * .8, .012, m(mat), (at[0], at[1], at[2] + h), bevel=.004, segments=32)


def bottle(at, r=.032, h=.2, mat='bottleglass'):
    return model.lathe([(0, 0), (r, 0), (r, h * .55), (r * .85, h * .68), (r * .32, h * .78), (r * .3, h * .95),
                        (r * .4, h), (0, h)], m(mat), at, segments=28)


def books(at, n=4, seed=0, rot=0):
    rng = np.random.default_rng(seed)
    out, x = [], 0.0
    for _ in range(n):
        t, h, d = rng.uniform(.02, .045), rng.uniform(.17, .25), rng.uniform(.13, .17)
        c = m(('oxide', 'bottle', 'leather', 'steel', 'darkwood')[rng.integers(0, 5)])
        out.append(model.box((t, d, h), c, (x + t / 2, 0, 0), (0, rng.uniform(-3, 3), 0), bevel=.004))
        x += t + .004
    return model.group(out, at, rot)


def coil(at, r=.12, turns=4, thick=.012, mat='rope', upright=False, seed=0):
    rng = np.random.default_rng(seed)
    a = np.linspace(0, turns * 2 * math.pi, turns * 24)
    rr = r * (1 + .06 * np.sin(a * .7 + seed)) + rng.normal(0, .002, len(a))
    p = np.column_stack([np.cos(a) * rr, np.sin(a) * rr, np.linspace(0, turns * thick * 1.3, len(a)) + thick])
    if upright:
        p = np.column_stack([p[:, 0], -p[:, 2], p[:, 1]])
    return model.rope(p + np.asarray(at), thick, m(mat), strands=3)


def sack(at, size=(.34, .26, .5), seed=0, mat='sack'):
    w, d, h = size
    z = np.linspace(0, 1, 9)
    rad = np.array([.55, .95, 1.0, .98, .92, .84, .7, .34, .42])
    ob = model.loft(np.column_stack([np.sin(z * 3 + seed) * .02, np.zeros(9), z * h]),
                    np.column_stack([rad * d / 2, rad * w / 2]), m(mat), sides=28)
    ob.location = at
    model.wrinkle(ob, .018, 6.0, seed)
    return ob


def rag(at, w, h, mat='cloth', seed=0, face='front'):
    """Cloth hanging from its top edge, which is centred on at."""
    n = 40
    x, z = np.meshgrid(np.linspace(-.5, .5, n), np.linspace(0, 1, n))
    fold = np.sin(x * 17 + seed + np.sin(z * 3) * .8) * .018 * (.3 + z) + (fields.noise(x + seed, z, 3, 3, seed) - .5) * .05 * z
    vx = x * w * (1 - .12 * z) + (fields.noise(x, z + seed, 2, 2, seed) - .5) * .04
    v = np.stack([vx, -.02 - np.abs(fold) - fold * .3, -z * h * (1 + .05 * np.sin(x * 9 + seed))], -1).reshape(-1, 3)
    i = (np.arange(n - 1)[:, None] * n + np.arange(n - 1)).ravel()
    return model.mesh(v, np.stack([i, i + 1, i + n + 1, i + n], -1), m(mat), at,
                      {'front': 0, 'right': 90, 'left': -90}[face], smooth=80)


def drawers(w, h, d, at, cols, rows, body='bottle', front='steel', label=True):
    """A bank of small drawers with brass pulls. at is the middle of its base, front to -y."""
    x, y, z = at
    model.box((w, d, h), m(body), at, bevel=.006)
    cw, ch = (w - .02) / cols, (h - .02) / rows
    for i in range(cols):
        for j in range(rows):
            a = (x - w / 2 + .01 + cw * (i + .5), y - d / 2, z + .012 + j * ch)
            panel(cw - .008, ch - .008, .012, m(front), a, bevel=.004)
            if label:
                panel(cw * .5, ch * .24, .004, m('paper'), (a[0], a[1] - .012, a[2] + ch * .5), bevel=.001)
            ball(min(.011, ch * .08), m('brass'), (a[0], a[1] - .018, a[2] + ch * .24))


def goods(x0, x1, y, z, seed=0, density=1.0, high=.3):
    """A shelf row of believable things between x0 and x1, standing on z, fronts near y."""
    rng = np.random.default_rng(seed)
    x = x0 + .02
    while x < x1 - .06:
        k = rng.choice(['tin', 'tins', 'bottle', 'books', 'box', 'coil', 'drawer'], p=[.2, .15, .13, .13, .2, .08, .11])
        room = x1 - x
        if rng.random() > density:
            x += rng.uniform(.08, .2)
        elif k == 'tins' and room > .09:
            r = .037
            n = min(4, int(room / (2 * r + .004)))
            for i in range(n):
                for j in range(rng.integers(1, 3) if high > .24 else 1):
                    tin((x + r + i * (2 * r + .004), y + r + rng.uniform(0, .02), z + j * .102), r, .1, 'galv', False)
            x += n * (2 * r + .004) + .02
        elif k == 'bottle':
            for _ in range(min(3, int(room / .075))):
                bottle((x + .035, y + .04 + rng.uniform(0, .05), z), .032, min(high * .85, rng.uniform(.18, .26)))
                x += .073
        elif k == 'books' and room > .2:
            n = int(rng.integers(3, 6))
            books((x, y + .1, z), n, int(rng.integers(0, 999)))
            x += n * .037 + .03
        elif k == 'box' and room > .16:
            w, h = min(room - .02, rng.uniform(.16, .3)), min(high * .8, rng.uniform(.1, .22))
            crate((w, .22, h), (x + w / 2, y + .12, z), rng.uniform(-4, 4), max(1, int(h / .06)), int(rng.integers(0, 99)))
            x += w + .025
        elif k == 'coil' and room > .24:
            coil((x + .11, y + .13, z), .09, 5, .011, seed=int(rng.integers(0, 9)))
            x += .24
        elif k == 'drawer' and room > .22:
            drawers(.2, min(high * .8, .2), .22, (x + .1, y + .11, z), 1, 2, 'steel', 'pewter')
            x += .22
        else:
            r = rng.uniform(.04, .06)
            tin((x + r, y + r, z), r, min(high * .75, rng.uniform(.1, .2)), rng.choice(['galv', 'oxide', 'bottle', 'pewter', 'chalkenamel']))
            x += 2 * r + .015


def rack(x0, x1, y0, y1, heights, top, seed=0, fill=1.0, mat='wood'):
    """Timber shelving between x0 and x1 with boards at heights and posts to top, filled with goods."""
    k, xs = m(mat), (x0 + x1) / 2
    for x in (x0, x1):
        for y in (y0 + .02, y1 - .03):
            model.box((.045, .045, top), k, (x, y, 0), bevel=.004)
    for i, h in enumerate(heights):
        for j in range(3):
            model.board(x1 - x0 + .06, (y1 - y0) / 3 - .006, .022, k, seed + i * 3 + j, (xs, y0 + (y1 - y0) * (j + .5) / 3, h - .022))
        model.box((x1 - x0, .018, .04), k, (xs, y0 + .012, h - .058), bevel=.002)
        nxt = heights[i + 1] if i + 1 < len(heights) else top + .08
        goods(x0 + .03, x1 - .03, y0 + .03, h, seed * 31 + i, fill, nxt - h - .05)


def kettle(at, s=1.0, mat='iron'):
    x, y, z = at
    model.lathe([(0, 0), (.085 * s, 0), (.1 * s, .02 * s), (.095 * s, .08 * s), (.06 * s, .12 * s), (0, .125 * s)], m(mat), at)
    ball(.012 * s, m('brass'), (x, y, z + .135 * s))
    model.tube([(x + .085 * s, y, z + .05 * s), (x + .13 * s, y, z + .08 * s), (x + .15 * s, y, z + .12 * s)], .013 * s, m(mat))
    model.tube([(x + math.cos(a) * .08 * s, y, z + (.1 + math.sin(a) * .11) * s) for a in np.linspace(.2, math.pi - .2, 9)],
               .006 * s, m('brass'), per=3)
