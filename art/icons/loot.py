"""Ammunition and loot. Lit from the top left and tilted 25 degrees by build.py."""
from parts import *  # noqa: F401,F403

PAL['note'] = shade(PAL['sedge'], 1.35)
PAL['copper'] = tuple(a * 0.7 + b * 0.3 for a, b in zip(PAL['oxide'], PAL['brass']))
PAL['paper'] = shade(PAL['chalk'], 0.75)
PAL['pcb'] = shade(PAL['bottle'], 0.85)


# ---- ammunition: three rounds lying fanned out ------------------------------

def _round(x, y, ang, length, d, bullet_len, case_mat, tip_mat, rim=False, shell=False, z=0.0):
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
    tip = [(r * 0.78, lc), (r * 0.8, lc + bullet_len * 0.4), (r * 0.55, lc + bullet_len * 0.82), (r * 0.12, length), (0, length)] if not shell else \
          [(r * 0.9, lc), (r * 0.9, lc + bullet_len * 0.7), (r * 0.5, lc + bullet_len), (0, lc + bullet_len)]
    parts.append(model.lathe([(0, lc)] + tip, tip_mat, segments=28))
    model.group(parts, at=(x, y, z + r), rot=(0, 90, ang))     # lathe axis z -> x, then spin about z


def _rounds(length, d, bullet_len, case_mat, tip_mat, rim=False, shell=False):
    for i, (dx, dy, a) in enumerate(((0.0, 0.0, 8), (0.0, d * 1.3, -4), (0.0, -d * 1.3, 14))):
        _round(dx - length / 2, dy, a, length, d, bullet_len, case_mat, tip_mat, rim, shell, z=0.0)


def _brass(): return BRASS(wear=0.3, grime=0.35)


def _tip(kind):
    return {'fmj': mats.brass(wear=0.2, edge=0.002, seed=5), 'ap': mats.gunmetal(color='soot', wear=0.1, edge=0.002),
            'r': mats.painted_steel(color='oxide', rust=0.0, wear=0.2, edge=0.002)}[kind]


def a_9_fmj(): _rounds(0.029, 0.0099, 0.0115, _brass(), _tip('fmj'))
def a_9_ap(): _rounds(0.029, 0.0099, 0.0115, _brass(), _tip('ap'))
def a_545_fmj(): _rounds(0.056, 0.0105, 0.026, mats.painted_steel(color='steel', rust=0.0, wear=0.2, edge=0.002), _tip('fmj'))
def a_545_ap(): _rounds(0.056, 0.0105, 0.026, mats.painted_steel(color='steel', rust=0.0, wear=0.2, edge=0.002), _tip('ap'))
def a_556_fmj(): _rounds(0.057, 0.0095, 0.025, _brass(), _tip('fmj'))
def a_556_ap(): _rounds(0.057, 0.0095, 0.025, _brass(), _tip('ap'))
def a_762_fmj(): _rounds(0.056, 0.0113, 0.026, mats.painted_steel(color='steel', rust=0.0, wear=0.2, edge=0.002), _tip('fmj'))
def a_762r(): _rounds(0.077, 0.0125, 0.03, _brass(), _tip('ap'), rim=True)
def a_12_buck(): _rounds(0.07, 0.0205, 0.0, mats.painted_steel(color='oxide', rust=0.0, wear=0.1, edge=0.002), _tip('r'), shell=True)
def a_12_slug(): _rounds(0.07, 0.0205, 0.0, mats.painted_steel(color='bottle', rust=0.0, wear=0.1, edge=0.002), _tip('fmj'), shell=True)


# ---- loot ----------------------------------------------------------------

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
                     poly([(0.0, 0.0065 * math.cos(t), ) if False else (0.0065 * math.cos(t), 0.0065 * math.sin(t)) for t in np.linspace(0, 2 * math.pi, 6, endpoint=False)], st, 0.0, 0.005, 0.0008, (-0.003, 0, 0))],
                    at=(x, y, 0.008), rot=a)


def v_wires():
    ins = [mats.rubber(color='oxide', wear=0.1, edge=0.004), mats.rubber(color='bottle', wear=0.1, edge=0.004)]
    for k in range(2):
        pts = []
        for t in np.linspace(0, 2 * math.pi * 3.2, 90):
            r = 0.045 - 0.0035 * t / (2 * math.pi) + k * 0.007
            pts.append((r * math.cos(t) - 0.0, r * math.sin(t), 0.008 + 0.008 * (t / 20) + k * 0.004))
        model.tube(pts, 0.0058, ins[k], sides=10, per=0)
    ends = model.smooth_path([(0.044, 0.0, 0.01), (0.075, -0.03, 0.006), (0.1, -0.035, 0.004)], 8)
    model.tube(ends, 0.0058, ins[0], sides=10, per=0)
    cyl(0.0035, 0.014, BRASS(), (0.1, -0.035, 0.004), 'x', bevel=0.001, segments=10)
    model.tube([(0.03, 0.035, 0.03), (0.0, 0.05, 0.034), (-0.03, 0.035, 0.03)], 0.004, mats.rope(wear=0.1), per=6)


def f_canned():
    can = [(0, 0), (0.0375, 0), (0.04, 0.003), (0.04, 0.012), (0.0385, 0.014), (0.0385, 0.082), (0.04, 0.084), (0.04, 0.093), (0.0375, 0.096), (0, 0.096)]
    model.lathe(can, STEEL(wear=0.3, edge=0.003), segments=64)
    lab = model.lathe([(0.0396, 0.017), (0.0396, 0.079)], mats.canvas(color='oxide', wear=0.3, edge=0.004), segments=64) if False else None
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
    case = mats.painted_steel(color='soot', rust=0.3, wear=0.4, edge=0.006)
    model.box((0.24, 0.17, 0.17), case, (0, 0, 0), bevel=0.012)
    bar(-0.1, -0.06, 0.1, 0.0, mats.canvas(color='oxide', wear=0.3, edge=0.003), 0.17, 0.174, 0.001)
    bar(-0.095, -0.012, -0.03, 0.01, mats.canvas(color='chalk', wear=0.3, edge=0.003), 0.172, 0.176, 0.001)
    for sx, m in ((-1, mats.rubber(color='oxide', wear=0.1)), (1, mats.rubber(color='soot', wear=0.1))):
        cyl(0.02, 0.016, m, (sx * 0.075, 0.062, 0.17), 'z', bevel=0.004)
        cyl(0.01, 0.026, BRASS(), (sx * 0.075, 0.062, 0.17), 'z', bevel=0.002, segments=20)
    model.tube([(-0.09, -0.07, 0.17), (-0.07, -0.0, 0.215), (0.07, 0.0, 0.215), (0.09, -0.07, 0.17)], 0.008, mats.webbing(color='olive', wear=0.3), per=6)


def v_fuel():
    can = mats.painted_steel(color='oxide', rust=0.35, wear=0.4, edge=0.006)
    poly([(-0.1, -0.09), (0.1, -0.09), (0.1, 0.04), (0.04, 0.095), (-0.1, 0.095)], can, 0.0, 0.1, 0.012)
    for z in (0.025, 0.075):
        bar(-0.09, -0.08, 0.09, -0.07 + 0.0, can, z, z + 0.005, 0.002)
    poly(rect(-0.05, -0.02, 0.04, 0.05), mats.painted_steel(color='oxide', rust=0.5, wear=0.5, seed=4), 0.1, 0.108, 0.004)
    cyl(0.022, 0.03, GM(), (0.065, 0.05, 0.1), 'z', bevel=0.004)
    cyl(0.013, 0.05, GM(wear=0.3), (0.065, 0.05, 0.13), 'z', bevel=0.003)
    bar(-0.045, -0.015, 0.03, 0.045, mats.canvas(color='chalk', wear=0.35, seed=2, edge=0.002), 0.108, 0.111, 0.001)


def v_watch():
    gold = BRASS(wear=0.15, seed=2)
    ringp = [(0.032 * math.cos(a), 0.032 * math.sin(a), 0.01) for a in np.linspace(0, 2 * math.pi, 40, endpoint=False)]
    cyl(0.033, 0.014, gold, (0, 0, 0), 'z', bevel=0.004, segments=48)
    cyl(0.026, 0.004, mats.canvas(color='chalk', wear=0.1, edge=0.002), (0, 0, 0.0135), 'z', bevel=0.001, segments=48)
    cyl(0.003, 0.008, gold, (0, 0, 0.016), 'z', bevel=0.001, segments=12)
    bar(-0.0015, 0.0, 0.0015, 0.021, GM(), 0.0175, 0.019, 0.0003)
    bar(0.0, -0.0015, 0.015, 0.0015, GM(), 0.0175, 0.019, 0.0003)
    for k in range(12):
        a = k * math.pi / 6
        bar(-0.0012, 0.0225, 0.0012, 0.0245 + (0.003 if k % 3 == 0 else 0), GM(), 0.0135, 0.015, 0.0003) if False else None
    strap = mats.canvas(color='leather', wear=0.4, edge=0.003)
    poly([(-0.02, 0.03), (0.02, 0.03), (0.024, 0.11), (0.0, 0.118), (-0.024, 0.11)], strap, 0.0, 0.007, 0.002)
    poly([(-0.02, -0.03), (0.02, -0.03), (0.024, -0.1), (0.0, -0.106), (-0.024, -0.1)], strap, 0.0, 0.007, 0.002)
    cyl(0.0022, 0.004, BRASS(), (0.0, -0.076, 0.007), 'z', bevel=0.0005, segments=10)
    cyl(0.0022, 0.004, BRASS(), (0.0, -0.062, 0.007), 'z', bevel=0.0005, segments=10)
    cyl(0.0046, 0.01, gold, (0.037, 0.0, 0.004), 'x', bevel=0.001, segments=14)


def v_chain():
    gold = BRASS(wear=0.12, seed=3)
    pts = bez((-0.1, -0.02), (0.0, 0.1), (0.1, -0.02), 12)
    for i, (x, y) in enumerate(pts):
        t = np.gradient(pts, axis=0)[i]
        a = math.atan2(t[1], t[0])
        z = 0.0055 if i % 2 == 0 else 0.0
        ov = [(0.0125 * math.cos(u), 0.0075 * math.sin(u)) for u in np.linspace(0, 2 * math.pi, 16, endpoint=False)]
        loop = [(px * math.cos(a) - py * math.sin(a) + x, px * math.sin(a) + py * math.cos(a) + y, 0.005 + (0.0 if i % 2 == 0 else 0.0)) for px, py in ov]
        ring(loop, 0.0033, gold, closed=True, sides=8)
    cyl(0.011, 0.006, gold, (0.1, -0.02, 0.0), 'z', bevel=0.0015, segments=24)


def v_board():
    pcb = mats.enamel(color='pcb', wear=0.15, edge=0.002)
    model.box((0.1, 0.07, 0.0045), pcb, (0, 0, 0), bevel=0.0008)
    chip = GM(wear=0.1, edge=0.002)
    for (x, y, w, h) in ((-0.02, 0.01, 0.026, 0.026), (0.022, 0.014, 0.018, 0.012), (0.022, -0.012, 0.018, 0.012), (-0.03, -0.022, 0.014, 0.01)):
        model.box((w, h, 0.003), chip, (x, y, 0.0045), bevel=0.0006)
    for i in range(7):
        bar(-0.04 + i * 0.012, -0.0355, -0.036 + i * 0.012, -0.03, BRASS(wear=0.1), 0.0045, 0.0052, 0.0002)
    for i in range(4):
        cyl(0.0035, 0.008, mats.rubber(color='soot'), (0.038, -0.02 + i * 0.012, 0.0045) if False else (-0.042 + i * 0.0, 0.024 - i * 0.0, 0.0045), 'z', bevel=0.0008, segments=14) if False else None
    for i in range(3):
        cyl(0.0042, 0.009, mats.painted_steel(color='steel', rust=0, wear=0.1), (-0.04 + i * 0.011, 0.025, 0.0045), 'z', bevel=0.001, segments=14)
    for i in range(10):
        bar(-0.01 + i * 0.0014 if False else 0.002 * i - 0.02, 0.0, 0.002 * i - 0.0185, 0.01 + 0.0, mats.canvas(color='brass', wear=0.1), 0.0045, 0.0049, 0.0001) if False else None
    for i in range(5):
        bar(0.0, -0.01 - i * 0.0, 0.03, -0.0085, mats.canvas(color='brass', wear=0.1), 0.0045, 0.0049, 0.0001) if False else None
    for (x, y) in ((-0.045, 0.03), (0.045, 0.03), (-0.045, -0.03), (0.045, -0.03)):
        cyl(0.0035, 0.002, BRASS(), (x, y, 0.0045), 'z', bevel=0.0004, segments=14)


def v_intel():
    man = mats.canvas(color='manila', wear=0.4, edge=0.003)
    model.box((0.2, 0.14, 0.012), mats.canvas(color='chalk', wear=0.3, edge=0.002), (0.0, 0.0, 0.0), bevel=0.001)
    for i in range(3):
        bar(-0.09, -0.06, 0.09, 0.06, mats.canvas(color='paper', wear=0.2, edge=0.002, seed=i), 0.012 + i * 0.001, 0.0128 + i * 0.001, 0.0003) if False else None
    poly([(-0.105, -0.075), (0.105, -0.075), (0.105, 0.065), (0.04, 0.065), (0.03, 0.082), (-0.04, 0.082), (-0.05, 0.065), (-0.105, 0.065)], man, 0.012, 0.02, 0.002)
    bar(0.03, -0.075, 0.05, 0.065, mats.canvas(color='oxide', wear=0.3, edge=0.002), 0.02, 0.0215, 0.0008)
    cyl(0.009, 0.003, mats.canvas(color='chalk', wear=0.2), (0.04, 0.0, 0.0205), 'z', bevel=0.0005, segments=20)
    model.tube([(0.04, 0.0, 0.0225), (0.0, 0.0, 0.0225), (-0.06, 0.0, 0.0225)], 0.0015, mats.rope(wear=0.1), per=0)
    bar(-0.095, -0.065, 0.095, -0.059, mats.canvas(color='chalk', wear=0.3, edge=0.001), 0.0, 0.011, 0.0005)


def v_crypto():
    al = mats.galvanised(wear=0.15, edge=0.004, rust=0.02)
    model.box((0.032, 0.064, 0.011), al, (0, 0, 0), bevel=0.004)
    bar(-0.012, 0.064, 0.012, 0.084, BRASS(wear=0.2), 0.0, 0.0035, 0.0006)
    bar(-0.0145, 0.0625, 0.0145, 0.066, GM(), 0.0, 0.007, 0.001)
    bar(-0.012, -0.02, 0.012, 0.016, mats.glass(dirt=0.1), 0.011, 0.0118, 0.0003)
    bar(-0.012, -0.056, 0.012, -0.036, mats.enamel(color='bottle', wear=0.1, edge=0.002), 0.011, 0.0122, 0.0004)
    ring([(0.0, -0.064, 0.005), (0.012, -0.08, 0.005), (0.0, -0.092, 0.005), (-0.012, -0.08, 0.005)], 0.0017, STEEL(), closed=True, sides=6)


def v_gpu():
    pcb = mats.enamel(color='pcb', wear=0.15, edge=0.002)
    model.box((0.28, 0.11, 0.003), pcb, (0.0, 0.0, 0.0), bevel=0.0006)
    shroud = mats.polymer(color='soot', wear=0.15, edge=0.004)
    poly([(-0.12, -0.05), (0.14, -0.05), (0.145, 0.045), (-0.12, 0.052), (-0.13, 0.0)], shroud, 0.003, 0.03, 0.006)
    for cx in (-0.045, 0.06):
        cyl(0.037, 0.002, GM(), (cx, 0.0, 0.03), 'z', bevel=0.0006, segments=48)
        cyl(0.007, 0.006, mats.enamel(color='bottle', wear=0.1, edge=0.001), (cx, 0.0, 0.03), 'z', bevel=0.001, segments=16)
        for k in range(9):
            a = k * 2 * math.pi / 9
            poly([(0.006 * math.cos(a), 0.006 * math.sin(a)), (0.034 * math.cos(a + 0.35), 0.034 * math.sin(a + 0.35)),
                  (0.036 * math.cos(a + 0.55), 0.036 * math.sin(a + 0.55)), (0.012 * math.cos(a + 0.5), 0.012 * math.sin(a + 0.5))],
                 mats.polymer(color='soot', wear=0.05), 0.0305, 0.0345, 0.0008, (cx, 0.0, 0))
    bar(-0.14, -0.056, -0.13, 0.056, STEEL(), 0.0, 0.05, 0.002)                                  # bracket
    for i in range(3):
        bar(-0.155, -0.035 + i * 0.026, -0.14, -0.015 + i * 0.026, GM(), 0.01, 0.026, 0.002)
    for i in range(10):
        bar(0.02 + i * 0.011 - 0.1, -0.06, 0.026 + i * 0.011 - 0.1, -0.052, BRASS(wear=0.1), 0.0, 0.004, 0.0005) if False else None
    bar(-0.06, -0.058, 0.1, -0.05, BRASS(wear=0.1), 0.0, 0.0035, 0.0006)
    for sx in (0.06, 0.1):
        model.tube([(sx, 0.05, 0.02), (sx, 0.062, 0.02)], 0.004, mats.rubber(color='oxide'), per=0) if False else None


def v_scanner():
    body = mats.polymer(color='soot', wear=0.2, edge=0.004)
    poly([(-0.045, -0.05), (0.045, -0.05), (0.052, 0.06), (0.0, 0.085), (-0.052, 0.06)], body, 0.0, 0.026, 0.008)
    poly([(-0.032, -0.0), (0.032, 0.0), (0.036, 0.058), (-0.036, 0.058)], GM(wear=0.05), 0.026, 0.03, 0.002)
    poly([(-0.028, 0.004), (0.028, 0.004), (0.03, 0.054), (-0.03, 0.054)], mats.glass(dirt=0.05), 0.03, 0.0318, 0.001)
    wave = bez((-0.025, 0.03), (-0.01, 0.052), (0.0, 0.03), 8)
    poly(band(np.vstack([wave, bez((0.0, 0.03), (0.006, 0.01), (0.012, 0.03), 5), bez((0.012, 0.03), (0.018, 0.045), (0.025, 0.03), 5)]), 0.003), mats.canvas(color='chalk', wear=0.0), 0.0318, 0.033, 0.0005)
    for i in range(3):
        cyl(0.007, 0.006, mats.enamel(color='bottle', wear=0.1, edge=0.001), (-0.022 + i * 0.022, -0.026, 0.026), 'z', bevel=0.001, segments=20)
    bar(-0.03, -0.045, 0.03, -0.04, BRASS(wear=0.1), 0.026, 0.029, 0.001)
    model.box((0.006, 0.05, 0.016), GM(), (0.0, 0.085, 0.004), bevel=0.002)


LOOT = {
    'a_9_fmj': (a_9_fmj, (1, 1), 0, 0), 'a_9_ap': (a_9_ap, (1, 1), 0, 0), 'a_12_buck': (a_12_buck, (1, 1), 0, 0), 'a_12_slug': (a_12_slug, (1, 1), 0, 0),
    'a_545_fmj': (a_545_fmj, (1, 1), 0, 0), 'a_545_ap': (a_545_ap, (1, 1), 0, 0), 'a_556_fmj': (a_556_fmj, (1, 1), 0, 0),
    'a_556_ap': (a_556_ap, (1, 1), 0, 0), 'a_762_fmj': (a_762_fmj, (1, 1), 0, 0), 'a_762r': (a_762r, (1, 1), 0, 0),
    'money': (money, (1, 1), 25, -25), 'v_cigs': (v_cigs, (1, 1), 25, -30), 'v_bolts': (v_bolts, (1, 1), 25, 0), 'v_wires': (v_wires, (1, 1), 25, 0),
    'f_canned': (f_canned, (1, 1), 40, 0), 'f_water': (f_water, (1, 2), 25, 0), 'v_battery': (v_battery, (2, 2), 40, 0),
    'v_fuel': (v_fuel, (2, 2), 40, 0), 'v_watch': (v_watch, (1, 1), 25, 0), 'v_chain': (v_chain, (1, 1), 25, 0),
    'v_board': (v_board, (1, 1), 25, 0), 'v_intel': (v_intel, (2, 1), 25, 0), 'v_crypto': (v_crypto, (1, 1), 25, 0),
    'v_gpu': (v_gpu, (2, 1), 25, 0), 'v_scanner': (v_scanner, (1, 1), 25, 0),
}
