"""Ammunition and loot. Lit from the top left and tilted by build.py (25 degrees for flat things, 40 for things that stand).

Every model sits on z = 0 with the camera straight above; +y is north. Silhouette first: at 44 px a one-cell icon has to
read as a different shape from every other, so the shapes here are exaggerated a little and the colours are kept apart.
"""
from parts import *  # noqa: F401,F403

PAL['note'] = shade(PAL['sedge'], 1.35)
PAL['copper'] = tuple(a * 0.7 + b * 0.3 for a, b in zip(PAL['oxide'], PAL['brass']))
PAL['paper'] = shade(PAL['chalk'], 0.75)
PAL['pcb'] = shade(PAL['bottle'], 0.85)
PAL.setdefault('manila', shade(PAL['sedge_dry'], 1.25))
PAL['bakelite'] = shade(PAL['rust_dark'], 0.8)
PAL['tea'] = shade(PAL['oxide'], 1.1)
PAL['cord'] = shade(PAL['sedge_dry'], 0.8)


def _taper(path, vals):
    """Radii along a smoothed path from a few key values. A value may be a (up, side) pair."""
    v = np.asarray(vals, float)
    t = np.linspace(0, 1, len(path))
    k = np.linspace(0, 1, len(v))
    return np.stack([np.interp(t, k, v[:, j]) for j in range(v.shape[1])], 1) if v.ndim == 2 else np.interp(t, k, v)


def _loop(cx, cy, z, rx, ry, thick, mat, n=24, sides=8):
    """A closed wire loop lying flat, centred on cx, cy."""
    return ring([(cx + rx * math.cos(a), cy + ry * math.sin(a), z) for a in np.linspace(0, 2 * math.pi, n, endpoint=False)],
                thick, mat, closed=True, sides=sides)


# ---- ammunition: five rounds in a fan, a colour ring at the case mouth for the calibre, black tip for armour piercing ----

def _round(x, y, ang, length, d, bullet_len, case_mat, tip_mat, rim=False, shell=False, z=0.0, ring_mat=None):
    r = d / 2
    lc = length - bullet_len
    body = [(0, 0), (r * 0.94, 0), (r * (1.18 if rim else 1.0), 0.0015), (r * (1.18 if rim else 1.0), 0.004), (r, 0.006)]
    if shell:
        body += [(r, lc), (r * 0.98, lc + 0.003), (0, lc + 0.003)]
    else:
        body += [(r, lc * 0.78), (r * 0.82, lc * 0.92), (r * 0.78, lc), (0, lc)]
    parts = [model.lathe(body, case_mat, segments=28)]
    if shell:
        parts.append(model.lathe([(0, 0), (r * 1.02, 0), (r * 1.02, 0.014), (r * 0.98, 0.016), (0, 0.016)], BRASS(), segments=28))
    if ring_mat is not None and not shell:
        a0 = lc * 0.80
        parts.append(model.lathe([(r * 0.8, a0), (r * 1.04, a0), (r * 1.04, a0 + lc * 0.1), (r * 0.8, a0 + lc * 0.1)], ring_mat, segments=28))
    tip = [(r * 0.78, lc), (r * 0.8, lc + bullet_len * 0.4), (r * 0.55, lc + bullet_len * 0.82), (r * 0.12, length), (0, length)] if not shell else \
          [(r * 0.9, lc), (r * 0.9, lc + bullet_len * 0.7), (r * 0.5, lc + bullet_len), (0, lc + bullet_len)]
    parts.append(model.lathe([(0, lc)] + tip, tip_mat, segments=28))
    model.group(parts, at=(x, y, z + r), rot=(0, 90, ang))     # lathe axis z -> x, then spin about z


def _rounds(length, d, bullet_len, case_mat, tip_mat, rim=False, shell=False, ring_mat=None, layout='stagger'):
    """Every calibre lies its own way, so that two stacks differ by shape before they differ by colour: 9 mm loose and tumbled, 5.45 in a fan,
    5.56 in a clip, 7.62 two fat ones, 7.62R one large rimmed round. Shells (12 gauge) keep the staggered four."""
    g = d * 1.25
    hx = -length / 2
    lay = {
        'stagger': [(dx * length + hx, dy, a) for dx, dy, a in ((-0.1, -g * 1.7, 11), (0.12, -g * 0.55, -5), (-0.08, g * 0.6, 7), (0.1, g * 1.75, -13))],
        'loose': [(hx - 0.004, -0.021, 31), (hx + 0.006, -0.002, -22), (hx - 0.008, 0.013, 84), (hx + 0.004, 0.027, -48)],
        'fan': [(hx - 0.010, y, a) for y, a in ((-0.010, -28), (-0.0035, -10), (0.0035, 8), (0.010, 26))],
        'clip': [(hx, y * g * 1.12, 0.0) for y in (-1, 0, 1)],
        'pair': [(hx, y, a) for y, a in ((-d * 0.62, 3), (d * 0.62, -3))],
        'one': [(hx, 0.0, 12)],
    }[layout]
    for x, y, a in lay:
        _round(x, y, a, length, d, bullet_len, case_mat, tip_mat, rim, shell, 0.0, ring_mat)
    if layout == 'clip':
        poly(rect(hx + length * 0.22, -g * 1.9, hx + length * 0.22 + 0.007, g * 1.9), _steel(), d * 0.9, d + 0.0045, 0.0012)           # the stripper clip across the cases


def _brass(): return BRASS(wear=0.3, grime=0.35)


def _steel(): return mats.painted_steel(color='steel', rust=0.0, wear=0.2, edge=0.002)


def _tip(kind):
    return {'fmj': mats.brass(wear=0.2, edge=0.002, seed=5), 'ap': mats.gunmetal(color='soot', wear=0.1, edge=0.002),
            'r': mats.painted_steel(color='oxide', rust=0.0, wear=0.2, edge=0.002)}[kind]


def _band(color):
    return mats.enamel(color=color, wear=0.1, edge=0.0005)


def a_9_fmj(): _rounds(0.029, 0.0099, 0.0115, _brass(), _tip('fmj'), ring_mat=_band('chalk'), layout='loose')
def a_9_ap(): _rounds(0.029, 0.0099, 0.0115, _brass(), _tip('ap'), ring_mat=_band('oxide'), layout='loose')
def a_545_fmj(): _rounds(0.056, 0.0105, 0.026, _steel(), _tip('fmj'), ring_mat=_band('bottle'), layout='fan')
def a_545_ap(): _rounds(0.056, 0.0105, 0.026, _steel(), _tip('ap'), ring_mat=_band('oxide'), layout='fan')
def a_556_fmj(): _rounds(0.057, 0.0095, 0.025, _brass(), _tip('fmj'), ring_mat=_band('sedge'), layout='clip')
def a_556_ap(): _rounds(0.057, 0.0095, 0.025, _brass(), _tip('ap'), ring_mat=_band('oxide'), layout='clip')
def a_762_fmj(): _rounds(0.056, 0.0113, 0.026, _steel(), _tip('fmj'), ring_mat=_band('plank'), layout='pair')
def a_762r(): _rounds(0.077, 0.0125, 0.03, _brass(), _tip('ap'), rim=True, ring_mat=_band('chalk'), layout='one')
def a_12_buck(): _rounds(0.07, 0.0205, 0.0, mats.painted_steel(color='oxide', rust=0.0, wear=0.1, edge=0.002), _tip('r'), shell=True)
def a_12_slug(): _rounds(0.07, 0.0205, 0.0, mats.painted_steel(color='bottle', rust=0.0, wear=0.1, edge=0.002), _tip('fmj'), shell=True)


# ---- loot kept from the first set ---------------------------------------------------------------------------------------

def money():
    note = mats.canvas(color='note', wear=0.3, edge=0.002)
    for i, (dx, dy, a) in enumerate(((0.0, 0.0, 0), (0.004, 0.003, 3), (-0.003, 0.006, -2), (0.002, 0.009, 4))):
        poly(rect(-0.07, -0.035, 0.07, 0.035), note, i * 0.006, i * 0.006 + 0.0055, 0.0008, (dx, dy, 0))
    bar(-0.012, -0.04, 0.02, 0.04, mats.canvas(color='bottle', wear=0.2, edge=0.004), 0.0, 0.03, 0.001)
    bar(-0.01, -0.043, 0.0, 0.043, mats.canvas(color='chalk', wear=0.1, edge=0.003), 0.012, 0.014, 0.001)


def v_cigs():
    pack = mats.canvas(color='chalk', wear=0.25, edge=0.004)
    model.box((0.056, 0.092, 0.022), pack, (0, 0, 0), bevel=0.003)
    bar(-0.028, -0.012, 0.028, 0.02, mats.painted_steel(color='bottle', rust=0, wear=0.3, edge=0.003), 0.022, 0.0235, 0.0008)
    bar(-0.028, 0.034, 0.028, 0.046, mats.canvas(color='brass', wear=0.3), 0.022, 0.0235, 0.0008)
    for i in range(3):
        cyl(0.0042, 0.03, mats.canvas(color='chalk', wear=0.1), (-0.014 + i * 0.012, 0.046 + 0.0, 0.012), 'y', bevel=0.001, segments=12)
        cyl(0.0043, 0.008, mats.canvas(color='oxide', wear=0.1), (-0.014 + i * 0.012, 0.07, 0.012), 'y', bevel=0.001, segments=12)


def v_bolts():
    box = mats.planks(board=None, wear=0.35, edge=0.006, color='plank')
    for sx in (-1, 1):
        bar(sx * 0.05 - 0.003, -0.035, sx * 0.05 + 0.003, 0.035, box, 0.0, 0.04, 0.001)
    bar(-0.05, -0.038, 0.05, -0.032, box, 0.0, 0.04, 0.001)
    bar(-0.05, 0.032, 0.05, 0.038, box, 0.0, 0.04, 0.001)
    bar(-0.05, -0.035, 0.05, 0.035, mats.painted_steel(color='soot', rust=0.3, wear=0.2, edge=0.004), 0.0, 0.004, 0.001)
    rng = np.random.default_rng(3)
    for i in range(9):
        x, y, a = rng.uniform(-0.036, 0.036), rng.uniform(-0.02, 0.02), rng.uniform(0, 180)
        st = mats.painted_steel(color='steel', rust=0.4, wear=0.3, edge=0.002, seed=i)
        model.group([cyl(0.0035, 0.034, st, (0, 0, 0), 'x', bevel=0.0008, segments=12),
                     poly([(0.0065 * math.cos(t), 0.0065 * math.sin(t)) for t in np.linspace(0, 2 * math.pi, 6, endpoint=False)], st, 0.0, 0.005, 0.0008, (-0.003, 0, 0))],
                    at=(x, y, 0.008), rot=a)


def f_canned():
    can = [(0, 0), (0.0375, 0), (0.04, 0.003), (0.04, 0.012), (0.0385, 0.014), (0.0385, 0.082), (0.04, 0.084), (0.04, 0.093), (0.0375, 0.096), (0, 0.096)]
    model.lathe(can, STEEL(wear=0.3, edge=0.003), segments=64)
    model.lathe([(0.0385, 0.016), (0.0405, 0.016), (0.0405, 0.078), (0.0385, 0.078)], mats.canvas(color='oxide', wear=0.35, edge=0.003), segments=64)
    model.lathe([(0.0405, 0.044), (0.0407, 0.044), (0.0407, 0.056), (0.0405, 0.056)], mats.canvas(color='chalk', wear=0.2), segments=64)
    ring([(0.016 * math.cos(a) + 0.01, 0.016 * math.sin(a), 0.098) for a in np.linspace(0, 2 * math.pi, 14, endpoint=False)], 0.0022, STEEL(), closed=True, sides=6)


def f_water():
    glass = mats.glass(dirt=0.15)
    prof = [(0, 0), (0.03, 0), (0.034, 0.006), (0.034, 0.12), (0.03, 0.15), (0.013, 0.178), (0.013, 0.188), (0, 0.188)]
    model.group([model.lathe(prof, glass, segments=48),
                 model.lathe([(0.0125, 0.18), (0.016, 0.18), (0.016, 0.2), (0.0125, 0.2), (0, 0.2)], mats.painted_steel(color='bottle', rust=0, wear=0.3, edge=0.002), segments=32),
                 model.lathe([(0.0344, 0.05), (0.0354, 0.05), (0.0354, 0.1), (0.0344, 0.1)], mats.canvas(color='chalk', wear=0.2, edge=0.002), segments=48),
                 model.lathe([(0.0, 0.0), (0.0312, 0.0), (0.0312, 0.12), (0.0, 0.12)], mats.custom('water', lambda g: mats.Surf(shade(PAL['eel'], 1.3), 0.0, 0.9)), segments=48)],
                rot=(-90, 0, 0), at=(0, -0.1, 0.034))


def v_battery():
    case = mats.painted_steel(color='steel', rust=0.2, wear=0.4, edge=0.006)
    model.box((0.24, 0.17, 0.17), case, (0, 0, 0), bevel=0.012)
    for k in range(6):                                                                       # cell ribs down the front, and a label between them
        model.box((0.010, 0.008, 0.15), mats.painted_steel(color='soot', rust=0.1, wear=0.3, edge=0.003), (-0.1 + k * 0.04, -0.0855, 0.01), bevel=0.003)
    model.box((0.11, 0.004, 0.07), mats.canvas(color='chalk', wear=0.35, grime=0.3, edge=0.002), (0.0, -0.092, 0.06), bevel=0.001)
    model.box((0.11, 0.0045, 0.018), mats.canvas(color='oxide', wear=0.3, edge=0.002), (0.0, -0.0925, 0.13), bevel=0.001)
    bar(-0.1, -0.06, 0.1, 0.0, mats.canvas(color='oxide', wear=0.3, edge=0.003), 0.17, 0.174, 0.001)
    bar(-0.095, -0.012, -0.03, 0.01, mats.canvas(color='chalk', wear=0.3, edge=0.003), 0.172, 0.176, 0.001)
    for sx, m in ((-1, mats.rubber(color='oxide', wear=0.1)), (1, mats.rubber(color='soot', wear=0.1))):
        cyl(0.02, 0.016, m, (sx * 0.075, 0.062, 0.17), 'z', bevel=0.004)
        cyl(0.01, 0.026, BRASS(), (sx * 0.075, 0.062, 0.17), 'z', bevel=0.002, segments=20)
    model.tube([(-0.09, -0.07, 0.17), (-0.07, -0.0, 0.215), (0.07, 0.0, 0.215), (0.09, -0.07, 0.17)], 0.008, mats.webbing(color='olive', wear=0.3), per=6)


def v_watch():
    gold = BRASS(wear=0.15, seed=2)
    cyl(0.033, 0.014, gold, (0, 0, 0), 'z', bevel=0.004, segments=48)
    cyl(0.026, 0.004, mats.canvas(color='chalk', wear=0.1, edge=0.002), (0, 0, 0.0135), 'z', bevel=0.001, segments=48)
    cyl(0.003, 0.008, gold, (0, 0, 0.016), 'z', bevel=0.001, segments=12)
    bar(-0.0015, 0.0, 0.0015, 0.021, GM(), 0.0175, 0.019, 0.0003)
    bar(0.0, -0.0015, 0.015, 0.0015, GM(), 0.0175, 0.019, 0.0003)
    strap = mats.canvas(color='leather', wear=0.4, edge=0.003)
    poly([(-0.02, 0.03), (0.02, 0.03), (0.024, 0.11), (0.0, 0.118), (-0.024, 0.11)], strap, 0.0, 0.007, 0.002)
    poly([(-0.02, -0.03), (0.02, -0.03), (0.024, -0.1), (0.0, -0.106), (-0.024, -0.1)], strap, 0.0, 0.007, 0.002)
    cyl(0.0022, 0.004, BRASS(), (0.0, -0.076, 0.007), 'z', bevel=0.0005, segments=10)
    cyl(0.0022, 0.004, BRASS(), (0.0, -0.062, 0.007), 'z', bevel=0.0005, segments=10)
    cyl(0.0046, 0.01, gold, (0.037, 0.0, 0.004), 'x', bevel=0.001, segments=14)


def v_intel():
    man = mats.canvas(color='manila', wear=0.4, edge=0.003)
    model.box((0.2, 0.14, 0.012), mats.canvas(color='chalk', wear=0.3, edge=0.002), (0.0, 0.0, 0.0), bevel=0.001)
    poly([(-0.105, -0.075), (0.105, -0.075), (0.105, 0.065), (0.04, 0.065), (0.03, 0.082), (-0.04, 0.082), (-0.05, 0.065), (-0.105, 0.065)], man, 0.012, 0.02, 0.002)
    bar(0.03, -0.075, 0.05, 0.065, mats.canvas(color='oxide', wear=0.3, edge=0.002), 0.02, 0.0215, 0.0008)
    cyl(0.009, 0.003, mats.canvas(color='chalk', wear=0.2), (0.04, 0.0, 0.0205), 'z', bevel=0.0005, segments=20)
    model.tube([(0.04, 0.0, 0.0225), (0.0, 0.0, 0.0225), (-0.06, 0.0, 0.0225)], 0.0015, mats.rope(wear=0.1), per=0)
    bar(-0.095, -0.065, 0.095, -0.059, mats.canvas(color='chalk', wear=0.3, edge=0.001), 0.0, 0.011, 0.0005)




# ---- redone: things that were weak --------------------------------------------------------------------------------------

def v_wires():
    """A reel of copper wire on a bakelite spool, the loose end cocked off to one side."""
    bake = mats.polymer(color='bakelite', wear=0.3, grime=0.4, edge=0.003)
    cu = mats.custom('copper', lambda g: mats.Surf(g.mix(shade(PAL['copper'], 0.8), shade(PAL['copper'], 1.35), g.noise(g.p, 70, 3)),
                                                   g.noise(g.p, 160, 2) * 0.0015, 0.55, 0.8), space='object')
    spool = [model.lathe([(0, 0), (0.062, 0), (0.064, 0.004), (0.064, 0.010), (0.062, 0.012), (0.03, 0.012), (0.03, 0.045), (0.062, 0.045),
                          (0.064, 0.047), (0.064, 0.053), (0.062, 0.057), (0.0, 0.057)], bake, segments=56),
             model.lathe([(0.03, 0.012), (0.056, 0.012), (0.058, 0.02), (0.058, 0.037), (0.056, 0.045), (0.03, 0.045)], cu, segments=56)]
    for k in range(5):                                           # windings you can count
        z = 0.0155 + k * 0.0058
        spool.append(model.lathe([(0.056, z), (0.0592, z + 0.0006), (0.0592, z + 0.0032), (0.056, z + 0.0038)], cu, segments=56))
    spool.append(cyl(0.009, 0.012, BRASS(wear=0.2), (0.0, 0.0, 0.057), 'z', bevel=0.002, segments=20))
    model.group(spool, at=(0.0, 0.0, 0.064), rot=(-90, 0, 0))                      # lying on its side, axis north
    end = model.smooth_path([(0.058, 0.0, 0.1), (0.09, -0.01, 0.1), (0.1, -0.03, 0.05), (0.11, -0.05, 0.012), (0.145, -0.04, 0.004), (0.15, -0.0, 0.004)], 8)
    model.tube(end, 0.0036, cu, sides=8, per=0)
    cyl(0.004, 0.012, mats.rubber(color='oxide', wear=0.1), (0.152, 0.0, 0.004), 'x', bevel=0.001, segments=10)


def v_chain():
    """Heavy gold chain lying in two loose loops, a locket at one end."""
    gold = BRASS(wear=0.12, seed=3, color='brass')
    path = model.smooth_path([(-0.09, 0.0, 0.006), (-0.07, 0.07, 0.006), (0.0, 0.085, 0.006), (0.06, 0.05, 0.011), (0.03, -0.01, 0.014),
                              (-0.03, -0.05, 0.01), (0.03, -0.085, 0.006), (0.09, -0.06, 0.006), (0.1, -0.01, 0.006)], 14)
    pts = np.asarray(path)
    seg = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(pts, axis=0), axis=1))])
    step = 0.0135
    for i, s in enumerate(np.arange(0.0, seg[-1] - step, step)):
        a = np.array([np.interp(s, seg, pts[:, k]) for k in range(3)])
        b = np.array([np.interp(s + 0.001, seg, pts[:, k]) for k in range(3)])
        t = (b - a) / (np.linalg.norm(b - a) + 1e-9)
        side = np.array([-t[1], t[0], 0.0])
        up = np.array([0.0, 0.0, 1.0])
        w = side if i % 2 == 0 else up                           # links alternate flat and on edge
        loop = [tuple(a + t * 0.0115 * math.cos(u) + w * 0.0085 * math.sin(u) + (up * 0.0085 if i % 2 else 0)) for u in np.linspace(0, 2 * math.pi, 14, endpoint=False)]
        ring(loop, 0.0036, gold, closed=True, sides=7)
    e = pts[-1]
    cyl(0.026, 0.012, gold, (e[0] + 0.02, e[1] - 0.03, 0.0), 'z', bevel=0.004, segments=40)
    cyl(0.019, 0.003, mats.enamel(color='bottle', wear=0.3, edge=0.001), (e[0] + 0.02, e[1] - 0.03, 0.012), 'z', bevel=0.0008, segments=32)


def v_fuel():
    """Authority jerrycan: flat sided, a three-bar handle, pressed ribs and a chained cap."""
    can = mats.painted_steel(color='oxide', rust=0.3, wear=0.45, grime=0.5, edge=0.006)
    rib = mats.painted_steel(color='oxide', rust=0.5, wear=0.6, grime=0.6, edge=0.003, seed=3)
    w, d, h = 0.3, 0.13, 0.34
    body = poly([(-w / 2, 0.0), (w / 2, 0.0), (w / 2, h - 0.065), (w / 2 - 0.05, h), (-w / 2 + 0.07, h), (-w / 2, h - 0.04)], can, -d / 2, d / 2, 0.02)
    body.rotation_euler = (math.radians(90), 0, 0)               # profile drawn in x, z, extruded along y
    y = -d / 2 - 0.002
    for sx in (-1, 1):                                           # pressed X on the broad face
        model.tube([(-w * 0.36, y, 0.055), (w * 0.36, y, h - 0.085)] if sx > 0 else [(-w * 0.36, y, h - 0.085), (w * 0.36, y, 0.055)],
                   0.0045, rib, sides=6, per=0)
    model.box((w * 0.85, 0.004, 0.012), rib, (0.0, y, h * 0.5 - 0.006), bevel=0.002)
    model.box((w * 0.45, 0.004, 0.05), mats.canvas(color='chalk', wear=0.7, grime=0.6, seed=2, edge=0.002), (-0.02, y - 0.001, h * 0.5 + 0.03), bevel=0.001)
    steel = mats.painted_steel(color='oxide', rust=0.35, wear=0.6, grime=0.5, edge=0.003, seed=7)
    for x in (-0.105, -0.015, 0.075):                              # three-bar handle, standing clear of the body so the light passes under it
        model.box((0.014, 0.05, 0.13), steel, (x, 0.0, h - 0.01), bevel=0.003)
    model.box((0.2, 0.05, 0.012), steel, (-0.015, 0.0, h + 0.108), bevel=0.003)
    cap = BRASS(wear=0.25, grime=0.3, seed=5)
    cyl(0.039, 0.036, mats.painted_steel(color='oxide', rust=0.2, wear=0.4), (0.1, 0.0, h - 0.045), 'z', bevel=0.004)
    cyl(0.0315, 0.03, cap, (0.1, 0.0, h - 0.012), 'z', bevel=0.004, segments=24)
    model.tube([(0.1, 0.031, h - 0.006), (0.13, 0.05, h - 0.06), (0.13, 0.06, h - 0.12)], 0.004, mats.galvanised(rust=0.4), per=6)


def v_board():
    """Relay board: bakelite panel, three brass-wound relays, porcelain standoffs, a fuse."""
    bake = mats.polymer(color='bakelite', wear=0.25, grime=0.3, edge=0.002)
    model.box((0.12, 0.09, 0.006), bake, (0, 0, 0), bevel=0.0012)
    brass = BRASS(wear=0.15)
    for i, x in enumerate((-0.036, 0.0, 0.036)):
        core = model.lathe([(0, 0), (0.013, 0), (0.013, 0.004), (0.0105, 0.005), (0.0105, 0.036), (0.013, 0.037), (0.013, 0.04), (0, 0.04)],
                           mats.rubber(color='soot', wear=0.2, edge=0.0012), segments=24)
        wind = model.lathe([(0.0105, 0.006), (0.0128, 0.007), (0.0128, 0.034), (0.0105, 0.035)],
                           mats.custom('winding', lambda g: mats.Surf(g.mix(shade(PAL['copper'], 0.7), shade(PAL['copper'], 1.3), g.noise(g.p, 120, 2)), 0.0, 0.5, 0.8), space='object'), segments=24)
        model.group([core, wind], at=(x, -0.02, 0.019), rot=(-90, 0, 0))
        model.box((0.026, 0.016, 0.004), brass, (x, 0.02, 0.006), bevel=0.0008)               # armature
        bar(x - 0.002, 0.0, x + 0.002, 0.02, brass, 0.01, 0.0125, 0.0006)
        for dx in (-0.01, 0.01):
            cyl(0.0042, 0.012, mats.enamel(color='chalk', wear=0.2, edge=0.001), (x + dx, 0.034, 0.006), 'z', bevel=0.0012, segments=14)
            cyl(0.0028, 0.005, brass, (x + dx, 0.034, 0.018), 'z', bevel=0.0007, segments=12)
    for x in (-0.05, 0.05):
        cyl(0.004, 0.004, brass, (x, -0.041, 0.006), 'z', bevel=0.001, segments=14)
    model.cylinder(0.005, 0.03, mats.glass(dirt=0.1), (-0.015, -0.038, 0.012), (0, 90, 0), segments=14)
    for sx, c in ((-0.04, 'oxide'), (0.045, 'bottle')):                                       # two bits of flex
        model.tube([(sx, 0.034, 0.02), (sx + 0.012, 0.043, 0.026), (sx + 0.03, 0.04, 0.012), (sx + 0.03, 0.052, 0.008)], 0.0021,
                   mats.rubber(color=c, wear=0.1), sides=7, per=6)


# ---- the ten new items (CONTENT.md section 3) -------------------------------------------------------------------------

def k_lock():
    """The Lockkeeper's sluice key: black iron, a tee bow, a stamped brass tag on a short chain."""
    iron = mats.gunmetal(color='pewter', wear=0.8, grime=0.55, edge=0.006)
    bar(-0.085, -0.05, -0.062, 0.05, iron, 0.0, 0.02, 0.005)                        # tee bar
    bar(-0.062, -0.012, 0.09, 0.012, iron, 0.0, 0.02, 0.005)                         # fat shaft
    cyl(0.018, 0.026, iron, (-0.052, 0.0, 0.0), 'z', bevel=0.005, segments=24)       # collar
    for x0, x1, y1 in ((0.04, 0.052, 0.045), (0.06, 0.07, 0.036), (0.078, 0.092, 0.045)):
        bar(x0, -y1, x1, -0.01, iron, 0.0, 0.02, 0.003)
    bar(0.03, 0.01, 0.05, 0.03, iron, 0.0, 0.02, 0.003)
    brass = BRASS(wear=0.3, seed=4)
    poly([(-0.025 + 1.5 * (x + 0.025), 0.05 + 1.5 * (y - 0.05)) for x, y in ((-0.04, 0.025), (-0.01, 0.025), (-0.0, 0.05), (-0.01, 0.075), (-0.04, 0.075), (-0.05, 0.05))],
         brass, 0.0, 0.006, 0.002, (0.0, 0.0, 0.003))                                  # the tag, one and a half times its old size
    cyl(0.0045, 0.008, mats.rubber(color='soot'), (-0.025, 0.05, 0.009), 'z', bevel=0.001, segments=12)
    model.tube([(-0.06, 0.012, 0.012), (-0.052, 0.022, 0.008), (-0.048, 0.04, 0.006)], 0.0022, mats.galvanised(wear=0.2), per=6)


def _book(w, d, t, cover, spine, corners=None, name='book'):
    """A closed book lying flat. Returns the top z of the covers."""
    pages = mats.canvas(color='chalk', wear=0.3, grime=0.5, edge=0.002)
    model.box((w, d, 0.004), cover, (0, 0, 0), bevel=0.0015)
    model.box((w - 0.012, d - 0.01, t - 0.008), pages, (0.003, 0, 0.004), bevel=0.001)
    model.box((w, d, 0.004), cover, (0, 0, t - 0.004), bevel=0.0015)
    model.box((0.012, d, t), spine, (-w / 2 + 0.003, 0, 0), bevel=0.004)
    for i in range(1, 6):                                                           # leaves along the fore edge
        bar(-w / 2 + 0.012, -d / 2 + 0.002, w / 2 - 0.006, -d / 2 + 0.0027, mats.canvas(color='soot', wear=0.5, edge=0.0005), 0.004 + i * (t - 0.012) / 6, 0.0044 + i * (t - 0.012) / 6, 0.0001)
    if corners:
        for sx in (-1, 1):
            for sy in (-1, 1):
                model.box((0.024, 0.024, t + 0.003), corners, (sx * (w / 2 - 0.009), sy * (d / 2 - 0.009), -0.0015), bevel=0.004)
    return t


def v_tidebook():
    """The Lockkeeper's ledger: Bottle oilcloth, brass corners, a strap and clasp, a tide curve on the label."""
    cover = mats.canvas(color='bottle', wear=0.45, grime=0.5, edge=0.003)
    spine = mats.leather(color='leather', wear=0.5, edge=0.004)
    t = _book(0.15, 0.24, 0.042, cover, spine, BRASS(wear=0.25, seed=2))
    label = mats.canvas(color='chalk', wear=0.3, edge=0.002)
    poly(rect(-0.04, 0.045, 0.045, 0.1), label, t, t + 0.0016, 0.0005)
    ink = mats.canvas(color='soot', wear=0.2)
    wave = bez((-0.034, 0.07), (-0.02, 0.098), (-0.006, 0.07), 8)
    wave = np.vstack([wave, bez((-0.006, 0.07), (0.01, 0.042), (0.026, 0.07), 8), bez((0.026, 0.07), (0.034, 0.088), (0.04, 0.076), 6)])
    poly(band(wave, 0.004), ink, t + 0.0016, t + 0.0022, 0.0002)
    bar(-0.034, 0.052, 0.04, 0.054, ink, t + 0.0016, t + 0.0021, 0.0002)
    strap = mats.leather(color='leather', wear=0.4, seed=3, edge=0.003)                # strap across the middle, clasp on the cover
    bar(-0.075, -0.03, 0.075, -0.004, strap, t, t + 0.004, 0.0012)
    model.box((0.03, 0.04, 0.006), BRASS(wear=0.2), (0.048, -0.017, t + 0.001), bevel=0.0015)
    cyl(0.0045, 0.004, GM(), (0.048, -0.017, t + 0.007), 'z', bevel=0.001, segments=12)
    ribbon = mats.canvas(color='oxide', wear=0.2, edge=0.0015)
    poly([(0.0, -0.12), (0.01, -0.12), (0.012, -0.152), (0.005, -0.146), (-0.002, -0.152)], ribbon, 0.012, 0.0145, 0.0006)


def v_ledger():
    """Tally ledger: red cloth boards, a canvas spine, slips of paper sticking out and a pencil on a cord."""
    cover = mats.canvas(color='oxide', wear=0.5, grime=0.55, edge=0.003)
    spine = mats.canvas(color='canvas', wear=0.5, edge=0.004)
    t = _book(0.16, 0.235, 0.05, cover, spine, None)
    paper = mats.canvas(color='chalk', wear=0.35, grime=0.4, edge=0.0015)
    ink = mats.canvas(color='soot', wear=0.2)
    for i, (x, y, a, l) in enumerate(((0.03, 0.12, 6, 0.05), (-0.01, 0.122, -4, 0.042), (0.06, 0.118, 11, 0.04))):  # slips between leaves
        model.box((0.028, l, 0.0013), paper, (x, y - 0.014, t * 0.55 + i * 0.0025), a, 0.0004)
    lab = mats.canvas(color='chalk', wear=0.3, edge=0.002)
    poly(rect(-0.05, -0.08, 0.05, -0.03), lab, t, t + 0.0016, 0.0005)
    for k in range(3):                                                                # ruled columns
        bar(-0.045, -0.07 + k * 0.012, 0.045, -0.0685 + k * 0.012, ink, t + 0.0016, t + 0.002, 0.0001)
    for x in (-0.02, 0.02):
        bar(x, -0.078, x + 0.0016, -0.032, ink, t + 0.0016, t + 0.002, 0.0001)
    bar(-0.06, 0.02, 0.06, 0.048, mats.canvas(color='canvas', wear=0.6, seed=2, edge=0.003), t, t + 0.0035, 0.001)     # tape across the front
    pen = model.cylinder(0.0045, 0.12, mats.painted_steel(color='bottle', rust=0, wear=0.4, edge=0.0015), (0, 0, 0), (0, 90, 0), segments=12)
    tip = model.cylinder(0.0028, 0.015, mats.canvas(color='plank'), (0.12, 0, 0), (0, 90, 0), segments=10)
    model.group([pen, tip], at=(-0.06, -0.01, t + 0.005 + 0.0045), rot=(0, 0, 18))
    model.tube([(0.065, -0.1, t + 0.003), (0.07, -0.13, 0.018), (0.04, -0.15, 0.006)], 0.0018, mats.rope(wear=0.1), per=8)


def v_bell():
    """Brass handbell standing on its lip, turned wooden handle, leather loop."""
    brass = BRASS(wear=0.25, grime=0.3, seed=6)
    shell = model.lathe([(0.008, 0.064), (0.02, 0.06), (0.034, 0.04), (0.047, 0.014), (0.052, 0.0), (0.0585, 0.0), (0.0575, 0.005), (0.0505, 0.018),
                         (0.0365, 0.046), (0.0225, 0.067), (0.0125, 0.077), (0.0, 0.0785)], brass, segments=48, smooth=40)
    lip = model.lathe([(0.0505, 0.0), (0.0595, 0.0), (0.0605, 0.004), (0.0595, 0.011), (0.0505, 0.011)], BRASS(wear=0.1, seed=7), segments=48)
    wood = mats.worn_wood(color='stock', wear=0.35, edge=0.004)
    handle = model.lathe([(0, 0.07), (0.013, 0.075), (0.0115, 0.092), (0.0072, 0.108), (0.0074, 0.126), (0.0118, 0.143), (0.0128, 0.165),
                          (0.009, 0.175), (0.0, 0.178)], wood, segments=24)
    cap = model.lathe([(0.0125, 0.075), (0.0165, 0.078), (0.0165, 0.088), (0.0125, 0.09)], BRASS(wear=0.2), segments=24)
    loop = model.tube([(0.0, 0.0, 0.175), (0.016, 0.0, 0.2), (0.0, 0.0, 0.22), (-0.016, 0.0, 0.2), (0.0, 0.0, 0.175)], 0.0036, mats.leather(wear=0.4), per=8)
    clap = sphere(0.012, GM(wear=0.2), (0, 0, 0.018))
    rod = cyl(0.0022, 0.05, GM(), (0, 0, 0.018), 'z', bevel=0.0005, segments=8)
    model.group([shell, lip, handle, cap, loop, clap, rod], at=(0.0, 0.0, 0.0))                                  # standing on its lip, so it fills the cell


def v_eelskins():
    """A rolled bundle of eel skins: glossy, olive grey, tied with two turns of cord, ragged at the ends."""
    sheen = tuple(a * 0.55 + b * 0.45 for a, b in zip(PAL['sedge'], PAL['brass']))                                # bronze green
    skin = mats.custom('eelskin', lambda g: mats.Surf(g.mix(g.mix(shade(PAL['silt'], 0.62), shade(PAL['eel'], 1.6), g.noise(g.p * (6, 40, 40), 1.0, 3)), sheen,
                                                             g.noise(g.p * (3, 18, 18), 1.0, 2)), g.noise(g.p, 90, 2) * 0.0008, 0.78), wear=0.1, grime=0.2, space='object')
    belly = mats.custom('eelbelly', lambda g: mats.Surf(g.mix(shade(PAL['pewter'], 0.7), shade(PAL['silt'], 0.9), g.noise(g.p, 20, 3)), 0.0, 0.5),
                        grime=0.5, space='object')
    cord = mats.rope(color='chalk', wear=0.1, grime=0.25)
    for k, (dy, dz, r) in enumerate(((-0.026, 0.0, 0.03), (0.026, 0.0, 0.03), (0.0, 0.03, 0.032), (0.0, -0.002, 0.026))):
        path = [(-0.15, dy * 0.5, 0.034 + dz), (-0.05, dy, 0.042 + dz), (0.05, dy * 0.95, 0.04 + dz), (0.115, dy * 1.3, 0.036 + dz)]
        p = model.smooth_path(path, 6)
        model.loft(p, _taper(p, [r * 0.7, r, r * 1.1, r]), skin if k != 3 else belly, 14)             # the head ends taper to a point
    for x in (-0.055, 0.045):
        loop = [(x + 0.0035 * math.sin(a * 0.5), 0.062 * math.cos(a), 0.04 + 0.066 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 22, endpoint=False)]
        ring(loop, 0.0064, cord, closed=True, sides=8)
    model.tube([(0.045, -0.065, 0.045), (0.06, -0.09, 0.02), (0.085, -0.095, 0.006), (0.11, -0.085, 0.006)], 0.006, cord, per=6)
    for sy, ex, w in ((2.6, 0.15, 0.9), (1.0, 0.2, 0.8), (-0.6, 0.17, 0.85), (-2.2, 0.14, 0.9)):                                       # tails of skin, tapering out of one end
        p = model.smooth_path([(0.10, 0.010 * sy, 0.045), (ex - 0.0, 0.035 * sy, 0.022), (ex + 0.06, 0.075 * sy + 0.02 * (sy > 0) - 0.01 * (sy < 0), 0.006)], 8)
        model.loft(p, _taper(p, [(0.012 * w + 0.004, 0.026 * w), (0.009 * w, 0.022 * w), (0.0015, 0.004)]), skin, 10)


def v_sextant():
    """Brass sextant: a sixth of a circle in an open frame, index arm, telescope, mirror, wooden grip showing underneath."""
    brass = BRASS(wear=0.2, grime=0.2, seed=8)
    dark = BRASS(wear=0.35, grime=0.4, seed=9, color='brass')
    ox, oy, R = -0.07, -0.06, 0.16                                                                                  # pivot and radius
    arc = lambda r, a0, a1, n=24: [(ox + r * math.cos(math.radians(a)), oy + r * math.sin(math.radians(a))) for a in np.linspace(a0, a1, n)]
    a0, a1 = 12, 74
    poly(band(arc(R, a0, a1), 0.011), brass, 0.0, 0.007, 0.0022)
    poly(band(arc(R * 0.66, a0 + 4, a1 - 4, 18), 0.006), dark, 0.0, 0.005, 0.0015)
    for a in (a0, a1):                                                                                              # the two long sides
        poly(band([(ox, oy), (ox + R * math.cos(math.radians(a)), oy + R * math.sin(math.radians(a)))], 0.011), brass, 0.0, 0.007, 0.0022)
    for a in (28, 46, 62):                                                                                          # spars
        poly(band([(ox, oy), (ox + R * math.cos(math.radians(a)), oy + R * math.sin(math.radians(a)))], 0.0055), dark, 0.0, 0.005, 0.0012)
    scale = mats.galvanised(wear=0.1, edge=0.001)
    poly(band(arc(R - 0.0155, a0 + 3, a1 - 3, 30), 0.011), scale, 0.007, 0.0085, 0.0003)
    for i in range(21):                                                                                             # graduations
        a = math.radians(a0 + 4 + i * (a1 - a0 - 8) / 20)
        c, s = math.cos(a), math.sin(a)
        l = 0.011 if i % 5 == 0 else 0.0065
        poly(band([(ox + (R - 0.021) * c, oy + (R - 0.021) * s), (ox + (R - 0.021 + l) * c, oy + (R - 0.021 + l) * s)], 0.0013),
             mats.canvas(color='soot', wear=0.1), 0.0085, 0.0092, 0.0001)
    arm_a = math.radians(40)                                                                                         # index arm
    c, s = math.cos(arm_a), math.sin(arm_a)
    poly(band([(ox - 0.01 * c, oy - 0.01 * s), (ox + (R + 0.008) * c, oy + (R + 0.008) * s)], 0.008), brass, 0.009, 0.015, 0.0025)
    poly(band([(ox + (R - 0.05) * c, oy + (R - 0.05) * s), (ox + (R + 0.004) * c, oy + (R + 0.004) * s)], 0.014), scale, 0.015, 0.0175, 0.0015)
    cyl(0.012, 0.012, brass, (ox, oy, 0.009), 'z', bevel=0.003, segments=24)
    model.box((0.028, 0.02, 0.016), mats.glass(dirt=0.05), (ox + 0.026, oy + 0.044, 0.004), 70, 0.003)            # horizon glass
    model.box((0.022, 0.003, 0.02), GM(color='gunmetal', wear=0.1), (ox + 0.002, oy + 0.0, 0.016), 40, 0.0008)     # index mirror
    scope = model.cylinder(0.0105, 0.1, GM(color='soot', wear=0.2), (0, 0, 0), (0, 90, 0), segments=24)
    ring_a = model.cylinder(0.0125, 0.012, BRASS(wear=0.1), (0.045, 0, 0), (0, 90, 0), segments=24)
    ring_b = model.cylinder(0.0125, 0.012, BRASS(wear=0.1), (0.0, 0, 0), (0, 90, 0), segments=24)
    model.group([scope, ring_a, ring_b], at=(ox + 0.045, oy + 0.11, 0.012), rot=(0, 0, 52))                         # sits above the frame
    cyl(0.006, 0.02, mats.worn_wood(color='stock', wear=0.3), (ox + 0.065, oy + 0.06, -0.003), 'z', bevel=0.002, segments=12)


def v_rope():
    """A coil of hemp rope, whipped ends, bound with a turn of its own tail."""
    hemp = mats.rope(wear=0.15, grime=0.35)
    r = 0.0105
    pts = []
    for k in range(6):                                                                                              # six turns spiralling in
        rad = 0.062 - k * 0.0048
        z = r + k * 0.0042
        for a in np.linspace(0, 2 * math.pi, 40, endpoint=False):
            pts.append((rad * math.cos(a) * (1 + 0.04 * math.sin(a * 2 + k)), rad * math.sin(a) * (1 + 0.03 * math.sin(a * 3)), z + 0.0015 * math.sin(a * 3 + k)))
    pts = np.array(pts)
    tail = model.smooth_path([pts[-1], (0.02, -0.03, 0.03), (0.06, -0.075, 0.012), (0.1, -0.06, r), (0.115, -0.02, r)], 8)
    body = np.vstack([pts, tail[1:]])
    keep = np.r_[True, np.linalg.norm(np.diff(body, axis=0), axis=1) > 1e-3]
    model.rope(body[keep], r, hemp, sides=8)
    model.tube([(-0.055, 0.0, 0.034), (-0.02, 0.016, 0.047), (0.02, 0.016, 0.047), (0.06, 0.0, 0.034)], 0.004, hemp, per=6)
    model.lathe([(0, 0), (r * 1.1, 0), (r * 1.1, 0.03), (0, 0.03)], mats.canvas(color='chalk', wear=0, grime=0.5), (0.117, -0.028, r), (0, 90, 8), segments=16)


def v_lamp():
    """Hurricane lamp: a red font, sooty chimney in a wire cage, brass cap and a bail."""
    font = mats.painted_steel(color='oxide', rust=0.25, wear=0.5, grime=0.5, edge=0.004)
    brass = BRASS(wear=0.3, grime=0.35)
    steel = mats.galvanised(rust=0.45, wear=0.4)
    model.lathe([(0, 0), (0.052, 0), (0.055, 0.006), (0.055, 0.03), (0.046, 0.048), (0.036, 0.054), (0.026, 0.06), (0, 0.06)], font, segments=40)
    model.lathe([(0.026, 0.056), (0.0315, 0.058), (0.0315, 0.066), (0.026, 0.067)], brass, segments=32)
    glass = mats.custom('sooty_glass', lambda g: mats.Surf(g.mix(shade(PAL['eel'], 0.8), shade(PAL['soot'], 1.4), g.step(g.p.z, 0.05, 0.19) * 0.9 + g.noise(g.p, 8, 4) * 0.2), 0.0, 0.9),
                        grime=0.2, space='object')
    model.lathe([(0.022, 0.064), (0.03, 0.082), (0.034, 0.1), (0.03, 0.12), (0.022, 0.14), (0.0185, 0.168), (0.0185, 0.19), (0.0165, 0.19),
                 (0.0165, 0.168), (0.02, 0.14), (0.028, 0.12), (0.032, 0.1), (0.028, 0.082), (0.02, 0.066)], glass, segments=36)
    model.lathe([(0.0, 0.19), (0.04, 0.188), (0.044, 0.196), (0.036, 0.206), (0.016, 0.215), (0.0, 0.216)], brass, segments=32)         # cap
    model.lathe([(0.0, 0.212), (0.012, 0.214), (0.012, 0.226), (0.0, 0.228)], brass, segments=20)
    for a in np.linspace(0, 2 * math.pi, 4, endpoint=False) + 0.4:                                                           # cage wires
        c, s = math.cos(a), math.sin(a)
        model.tube([(0.046 * c, 0.046 * s, 0.05), (0.042 * c, 0.042 * s, 0.1), (0.038 * c, 0.038 * s, 0.15), (0.034 * c, 0.034 * s, 0.19)], 0.0017, steel, per=0, sides=6)
    for z, r in ((0.12, 0.0405), (0.16, 0.0365)):
        ring([(r * math.cos(a), r * math.sin(a), z) for a in np.linspace(0, 2 * math.pi, 20, endpoint=False)], 0.0015, steel, closed=True, sides=5)
    model.tube([(-0.05, 0.0, 0.1), (-0.052, 0.0, 0.16), (-0.02, 0.0, 0.24), (0.02, 0.0, 0.24), (0.052, 0.0, 0.16), (0.05, 0.0, 0.1)], 0.0024, steel, per=8)   # bail
    cyl(0.006, 0.012, brass, (0.0, -0.052, 0.034), 'y', bevel=0.002, segments=14)                                           # wick wheel
    model.box((0.008, 0.02, 0.02), brass, (0.0, -0.056, 0.0245), bevel=0.002)


def f_flask():
    """Tea flask: a squat enamel flask, a white cup for a stopper, a brass band, a leather strap."""
    body = mats.enamel(color='bottle', wear=0.5, grime=0.45, edge=0.004)
    cup = mats.enamel(color='chalk', wear=0.45, grime=0.45, edge=0.003)
    model.lathe([(0, 0), (0.038, 0), (0.042, 0.008), (0.043, 0.04), (0.042, 0.1), (0.038, 0.128), (0.03, 0.144), (0.027, 0.15), (0.0, 0.15)], body, segments=44)
    model.lathe([(0.0292, 0.146), (0.0335, 0.15), (0.0335, 0.152), (0.036, 0.158), (0.036, 0.192), (0.0335, 0.196), (0.0, 0.196)], cup, segments=44)
    model.lathe([(0.0358, 0.186), (0.0368, 0.186), (0.0368, 0.194), (0.0358, 0.194)], BRASS(wear=0.2), segments=44)
    model.lathe([(0.0432, 0.052), (0.0445, 0.052), (0.0445, 0.066), (0.0432, 0.066)], mats.enamel(color='oxide', wear=0.3, edge=0.001), segments=44)
    model.lathe([(0.0432, 0.076), (0.0445, 0.076), (0.0445, 0.081), (0.0432, 0.081)], mats.enamel(color='oxide', wear=0.3, edge=0.001), segments=44)
    model.tube([(-0.0415, 0.0, 0.12), (-0.07, 0.0, 0.09), (-0.07, 0.0, 0.05), (-0.044, 0.0, 0.025)], 0.005, mats.leather(wear=0.5), per=8)   # carrying strap
    cyl(0.007, 0.008, BRASS(wear=0.2), (0.0, -0.039, 0.176), 'y', bevel=0.002, segments=12)


def m_splint():
    """Two slats of pale timber on a wad of wool, strapped in three places."""
    wood = mats.worn_wood(color='plank', wear=0.35, grime=0.3, edge=0.003, seed=2)
    wool = mats.wool(color='chalk', wear=0.0, grime=0.5)
    pad = mats.canvas(color='chalk', wear=0.3, grime=0.35, seed=3, edge=0.004)
    for dy, ll in ((-0.026, 0.165), (0.026, 0.155)):
        poly([(-ll / 2, dy - 0.0115), (ll / 2 - 0.02, dy - 0.0105), (ll / 2, dy - 0.004), (ll / 2, dy + 0.004), (ll / 2 - 0.02, dy + 0.0105), (-ll / 2, dy + 0.0115)],
             wood, 0.004, 0.017, 0.003)
    bar(-0.08, -0.03, 0.078, 0.03, wool, 0.0, 0.006, 0.003)
    for x in (-0.055, -0.005, 0.05):
        bar(x - 0.009, -0.043, x + 0.009, 0.043, pad, 0.017, 0.0215, 0.002)
        model.box((0.016, 0.014, 0.004), BRASS(wear=0.2), (x, 0.03, 0.0215), bevel=0.001)
    model.tube([(0.05, -0.043, 0.0215), (0.075, -0.07, 0.008), (0.1, -0.066, 0.003)], 0.0045, pad, per=6)


# ---- the four old valuables in their new meaning -----------------------------------------------------------------------

def v_gpu():
    """Chart recorder: an enamel case, a paper drum, a pen arm and a strip of chart with its trace."""
    case = mats.enamel(color='bottle', wear=0.4, grime=0.45, edge=0.004)
    brass = BRASS(wear=0.2, grime=0.3)
    paper = mats.canvas(color='chalk', wear=0.2, grime=0.35, edge=0.001)
    ink = mats.canvas(color='soot', wear=0.1)
    model.box((0.27, 0.13, 0.05), case, (0.0, 0.0, 0.0), bevel=0.006)
    model.box((0.2, 0.09, 0.012), mats.painted_steel(color='soot', rust=0.0, wear=0.3), (0.025, 0.0, 0.05), bevel=0.003)             # deck
    for sx in (-1, 1):
        for sy in (-1, 1):
            cyl(0.005, 0.004, brass, (sx * 0.12, sy * 0.054, 0.05), 'z', bevel=0.001, segments=12)
    drum = model.cylinder(0.032, 0.098, paper, (0, 0, 0), (-90, 0, 0), segments=40)
    model.group([drum], at=(-0.075, -0.049, 0.062 + 0.032), rot=0)
    for sy in (-1, 1):                                                                                                    # spindle ends
        cyl(0.007, 0.012, brass, (-0.075, sy * 0.06 + (0.0 if sy > 0 else -0.012), 0.094), 'y', bevel=0.002, segments=12)
    strip = poly(rect(-0.075, -0.034, 0.17, 0.034), paper, 0.062, 0.0645, 0.0008)                                         # chart running off the right end
    trace = bez((-0.04, 0.0), (0.0, 0.03), (0.04, 0.0), 10)
    path = np.vstack([trace, bez((0.04, 0.0), (0.08, -0.03), (0.12, 0.01), 10), bez((0.12, 0.01), (0.15, 0.024), (0.17, 0.012), 6)])
    poly(band(path, 0.0034), ink, 0.0645, 0.0652, 0.0002)
    for x in np.arange(-0.03, 0.17, 0.025):                                                                               # chart rulings
        bar(x, -0.034, x + 0.0012, 0.034, mats.canvas(color='pewter', wear=0.2), 0.0645, 0.065, 0.0001)
    arm = model.tube([(0.1, 0.08, 0.08), (0.06, 0.04, 0.078), (0.0, 0.012, 0.075)], 0.0028, brass, per=0, sides=8)
    model.box((0.028, 0.026, 0.026), brass, (0.105, 0.075, 0.045), bevel=0.004)                                          # arm pivot housing
    cyl(0.0045, 0.012, mats.enamel(color='oxide', wear=0.1, edge=0.001), (0.0, 0.012, 0.067), 'z', bevel=0.001, segments=10)


def v_crypto():
    """Punched code cards: a bundle of stiff manila cards with rows of rectangular holes, tied with cord."""
    man = mats.canvas(color='manila', wear=0.35, grime=0.45, edge=0.002)
    hole = mats.canvas(color='soot', wear=0.0, edge=0.0004)
    stripe = mats.canvas(color='oxide', wear=0.2, edge=0.001)
    w, h = 0.1, 0.044
    clip = [(-w / 2, -h / 2), (w / 2 - 0.012, -h / 2), (w / 2, -h / 2 + 0.012), (w / 2, h / 2), (-w / 2, h / 2)]

    def card(x, y, ang, z, seed, holes=True):
        parts = [model.slab(clip, man, 0.0, 0.0018, 0.0004, (0, 0, 0))]
        parts.append(model.slab([(-w / 2, h / 2 - 0.0065), (w / 2, h / 2 - 0.0065), (w / 2, h / 2), (-w / 2, h / 2)], stripe, 0.0018, 0.0021, 0.0001, (0, 0, 0)))
        if holes:
            rng = np.random.default_rng(seed)
            for row in range(3):
                for col in range(24):
                    if rng.random() < 0.5:
                        cx, cy = -w / 2 + 0.006 + col * 0.0038, -0.012 + row * 0.0095
                        parts.append(model.slab(rect(cx - 0.0011, cy - 0.0030, cx + 0.0011, cy + 0.0030), hole, 0.0018, 0.0022, 0.0001, (0, 0, 0)))
        model.group(parts, at=(x, y, z), rot=ang)
    for i in range(7):                                                                                               # the stack
        card(0.0, 0.0, 2 * math.sin(i), i * 0.0019, 40 + i, holes=False)
    for i, (x, y, ang) in enumerate(((0.0, 0.008, -7), (0.004, 0.0, 2), (-0.003, -0.01, 11))):                        # three fanned on top
        card(x, y, ang, 0.0135 + i * 0.0023, i * 5 + 1)
    cord = mats.rope(wear=0.1, grime=0.2)
    for x in (-0.03,):
        model.tube([(x, -0.03, 0.002), (x, -0.03, 0.026), (x, 0.03, 0.026), (x, 0.03, 0.002)], 0.0021, cord, per=4)
    model.tube([(-0.03, 0.03, 0.026), (-0.04, 0.045, 0.022), (-0.058, 0.05, 0.012)], 0.0018, cord, per=6)


def v_scanner():
    """Barometer: a brass-rimmed aneroid dial on a shield of dark timber, a ring to hang it by."""
    wood = mats.worn_wood(color='stock', wear=0.35, grime=0.35, edge=0.004)
    brass = BRASS(wear=0.18, grime=0.25, seed=5)
    dial = mats.canvas(color='chalk', wear=0.25, grime=0.3, edge=0.001)
    ink = mats.canvas(color='soot', wear=0.1)
    sh = [(-0.06, -0.075), (0.06, -0.075), (0.066, -0.02), (0.064, 0.05), (0.04, 0.085), (0.0, 0.1), (-0.04, 0.085), (-0.064, 0.05), (-0.066, -0.02)]
    poly(sh, wood, 0.0, 0.016, 0.005)
    model.lathe([(0.0, 0.016), (0.0455, 0.016), (0.0475, 0.022), (0.0475, 0.03), (0.0435, 0.033), (0.04, 0.033), (0.04, 0.0185), (0.0, 0.0185)], brass, (0, 0.0, 0), segments=48)
    model.lathe([(0.0, 0.0185), (0.04, 0.0185), (0.04, 0.0235), (0.0, 0.0235)], dial, segments=48)
    for i in range(36):                                                                                               # ticks, longer every fifth
        a = math.radians(210 - 240 * i / 35)
        c, s = math.cos(a), math.sin(a)
        l = 0.009 if i % 5 == 0 else 0.0055
        poly(band([(0.0355 * c, 0.0355 * s), ((0.0355 - l) * c, (0.0355 - l) * s)], 0.0012), ink, 0.0235, 0.0242, 0.0001)
    poly(band(bez((-0.015, 0.017), (0.0, 0.013), (0.015, 0.017), 8), 0.0014), mats.canvas(color='oxide', wear=0.1), 0.0235, 0.0241, 0.0001)
    poly(band([(0.0, 0.0), (0.021, 0.022)], 0.0024), mats.canvas(color='soot', wear=0.1), 0.0243, 0.0258, 0.0004)             # needle
    poly(band([(0.0, 0.0), (-0.012, -0.008)], 0.0024), mats.canvas(color='soot', wear=0.1), 0.0243, 0.0258, 0.0004)
    poly(band([(0.0, 0.0), (-0.026, 0.02)], 0.0016), brass, 0.0258, 0.0268, 0.0003)                                              # set hand
    cyl(0.0045, 0.006, brass, (0.0, 0.0, 0.0262), 'z', bevel=0.001, segments=16)
    cyl(0.011, 0.01, brass, (0.0, 0.1, 0.006), 'z', bevel=0.003, segments=20)
    ring([(0.0 + 0.011 * math.cos(a), 0.118 + 0.011 * math.sin(a), 0.012) for a in np.linspace(0, 2 * math.pi, 14, endpoint=False)], 0.0028, brass, closed=True, sides=6)
    for sy in (-0.055,):                                                                                               # brass maker's plate
        poly(rect(-0.022, sy - 0.008, 0.022, sy + 0.008), brass, 0.016, 0.0185, 0.0008)


LOOT = {
    'a_9_fmj': (a_9_fmj, (1, 1), 0, 0), 'a_9_ap': (a_9_ap, (1, 1), 0, 0), 'a_12_buck': (a_12_buck, (1, 1), 0, 0), 'a_12_slug': (a_12_slug, (1, 1), 0, 0),
    'a_545_fmj': (a_545_fmj, (1, 1), 0, 0), 'a_545_ap': (a_545_ap, (1, 1), 0, 0), 'a_556_fmj': (a_556_fmj, (1, 1), 0, 0),
    'a_556_ap': (a_556_ap, (1, 1), 0, 0), 'a_762_fmj': (a_762_fmj, (1, 1), 0, 0), 'a_762r': (a_762r, (1, 1), 0, 0),
    'money': (money, (1, 1), 25, -25), 'v_cigs': (v_cigs, (1, 1), 25, -30), 'v_bolts': (v_bolts, (1, 1), 25, 0), 'v_wires': (v_wires, (1, 1), 25, 0),
    'f_canned': (f_canned, (1, 1), 40, 0), 'f_water': (f_water, (1, 2), 25, 0), 'v_battery': (v_battery, (2, 2), 40, 0),
    'v_fuel': (v_fuel, (2, 2), 25, 28), 'v_watch': (v_watch, (1, 1), 25, 0), 'v_chain': (v_chain, (1, 1), 25, 0),
    'v_board': (v_board, (1, 1), 25, 0), 'v_intel': (v_intel, (2, 1), 25, 0), 'v_crypto': (v_crypto, (1, 1), 25, 0),
    'v_gpu': (v_gpu, (2, 1), 25, 0), 'v_scanner': (v_scanner, (1, 1), 25, 0),
    # new in CONTENT.md section 3
    'k_lock': (k_lock, (1, 1), 25, -40), 'v_tidebook': (v_tidebook, (1, 2), 25, 0), 'v_bell': (v_bell, (1, 1), 38, 0),
    'v_eelskins': (v_eelskins, (1, 1), 25, 0), 'v_ledger': (v_ledger, (1, 2), 25, 0), 'v_sextant': (v_sextant, (1, 1), 25, 0),
    'v_rope': (v_rope, (1, 1), 25, 0), 'v_lamp': (v_lamp, (1, 2), 40, 0), 'f_flask': (f_flask, (1, 1), 40, 0),
    'm_splint': (m_splint, (1, 1), 25, -30),
}
