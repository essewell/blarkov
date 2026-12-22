"""Armor, helmets, rigs, bags, meds and keys. Lit from the top left and tilted 25 degrees by build.py."""
from parts import *  # noqa: F401,F403

PAL['police'] = shade(PAL['eel'], 0.7)
PAL['manila'] = shade(PAL['sedge_dry'], 1.25)
PAL['olive'] = shade(PAL['webbing'], 1.15)


def _mirror(half):
    return half + [(-x, y) for x, y in reversed(half)]


def _vest_outline(w=0.22, top=0.25, bottom=-0.25, neck=0.075, drop=0.045):
    arm = bez((w * 0.78, top), (w * 0.95, top - 0.07), (w * 0.93, 0.0), 7)
    half = ([(0.0, top - drop - 0.03)] + [tuple(p) for p in bez((neck, top - 0.0), (neck * 0.6, top - drop), (0.0, top - drop - 0.03), 6)[::-1]][::-1])
    half = [(0.0, bottom), (w, bottom), (w + 0.015, bottom + 0.09), (w + 0.01, -0.02)] + [tuple(p) for p in arm[::-1]] + \
           [(neck + 0.0, top)] + [tuple(p) for p in bez((neck, top), (neck * 0.55, top - drop * 0.6), (0.0, top - drop), 6)]
    left = [(-x, y) for x, y in reversed(half)]
    return half + left[:-1] if False else half + [(-x, y) for x, y in reversed(half)]


def vest(fabric, plate=None, pouches=False, molle=False, badge=False, stripe=False, heavy=False):
    out = _vest_outline(w=0.24 if heavy else 0.22, top=0.27 if heavy else 0.25)
    poly(out, fabric, 0.0, 0.028, 0.012)
    # side adjustment bands and cummerbund seam
    web = mats.webbing(color='olive', wear=0.3, edge=0.01)
    for sx in (-1, 1):
        bar(sx * 0.17 - 0.02, -0.17, sx * 0.17 + 0.02, -0.02, web, 0.026, 0.036, 0.003)
        bar(sx * 0.17 - 0.02, -0.14, sx * 0.17 + 0.02, -0.12, GM(), 0.034, 0.04, 0.001)          # buckles
    for sx in (-1, 1):                                                                           # shoulder pads
        poly(rect(sx * 0.07, 0.2, sx * 0.17, 0.255) if sx > 0 else rect(sx * 0.17, 0.2, sx * 0.07, 0.255), fabric, 0.026, 0.045, 0.01)
    if plate:
        poly([(-0.145, -0.2), (0.145, -0.2), (0.15, 0.06), (0.1, 0.16), (-0.1, 0.16), (-0.15, 0.06)], plate, 0.026, 0.05, 0.01)
    if molle:
        for row in range(5):
            for sx in (-1, 1):
                for k in range(3):
                    x = sx * (0.045 + k * 0.034)
                    bar(x - 0.014, -0.16 + row * 0.05, x + 0.014, -0.152 + row * 0.05, web, 0.05, 0.057, 0.001)
    if pouches:
        for i, x in enumerate((-0.095, 0.0, 0.095)):
            box_ = model.box((0.075, 0.07, 0.04), mats.canvas(color='olive', wear=0.3, edge=0.008), (x, -0.13, 0.05), bevel=0.012)
            bar(x - 0.035, -0.12, x + 0.035, -0.108, web, 0.088, 0.095, 0.002)
    if stripe:
        bar(-0.2, -0.065, 0.2, -0.045, mats.canvas(color='chalk', wear=0.3, edge=0.004), 0.027, 0.034, 0.002)
    if badge:
        cyl(0.022, 0.006, BRASS(), (-0.09, 0.09, 0.027), 'z', bevel=0.002)
        cyl(0.012, 0.007, mats.enamel(wear=0.2, edge=0.003), (-0.09, 0.09, 0.032), 'z', bevel=0.001)


def ar_soft():
    vest(mats.wool(color='wool', wear=0.3, edge=0.01), plate=None, stripe=False)
    bar(0.04, -0.02, 0.15, 0.04, mats.canvas(color='chalk', wear=0.4, edge=0.004), 0.027, 0.033, 0.002)    # sewn-in label


def ar_police():
    vest(mats.wool(color='police', wear=0.2, edge=0.01), badge=True, stripe=True)


def ar_carrier():
    vest(mats.canvas(color='olive', wear=0.4, edge=0.01), plate=mats.canvas(color='olive', wear=0.3, edge=0.008), pouches=True, molle=True)


def ar_heavy():
    vest(mats.canvas(color='webbing', wear=0.3, edge=0.01), plate=GM(wear=0.3, seed=3), pouches=True, molle=False, heavy=True)
    poly([(-0.07, -0.25), (0.07, -0.25), (0.06, -0.33), (-0.06, -0.33)], mats.canvas(color='webbing', wear=0.3), 0.0, 0.03, 0.01)  # groin flap
    for sx in (-1, 1):                                                                                  # side plates
        poly(rect(sx * 0.2 - 0.03, -0.17, sx * 0.2 + 0.03, 0.0), GM(wear=0.3, seed=5), 0.028, 0.05, 0.008)
    for i in range(3):
        cyl(0.006, 0.01, BRASS(), (-0.05 + i * 0.05, 0.12, 0.05), 'z', bevel=0.001, segments=16)


def _helmet(shell, trim, kind):
    s = {'cap': 0.9, 'combat': 1.0, 'heavy': 1.1}[kind]
    if kind == 'cap':
        prof = [(0, 0.02), (0.16, 0.02), (0.18, 0.04), (0.17, 0.08), (0.14, 0.13), (0.08, 0.16), (0, 0.17)]
    else:
        prof = [(0, 0.0), (0.2, 0.0), (0.215, 0.015), (0.205, 0.05), (0.18, 0.12), (0.12, 0.175), (0.05, 0.195), (0, 0.2)]
    parts = [model.lathe(prof, shell, segments=64)]
    if kind == 'cap':
        parts.append(poly([(0.12, -0.12), (0.12, 0.12), (0.27, 0.1), (0.3, 0.0), (0.27, -0.1)], shell, 0.0, 0.012, 0.004))   # brim
        parts.append(cyl(0.012, 0.012, BRASS(), (0.0, 0.0, 0.17), 'z', bevel=0.002))
    else:
        parts.append(model.lathe([(0.205, 0.0), (0.222, 0.0), (0.225, 0.014), (0.21, 0.02)], trim, segments=64))
        for sy in (-1, 1):
            parts.append(bar(-0.07, sy * 0.202 - 0.006, 0.07, sy * 0.202 + 0.006, GM(), 0.04, 0.09, 0.004))   # side rail
        parts.append(bar(0.17, -0.045, 0.24, 0.045, GM(), 0.03, 0.045, 0.004))                                # front mount
    if kind == 'heavy':
        parts.append(model.lathe([(0.21, 0.02), (0.235, 0.025), (0.24, 0.1), (0.22, 0.135), (0.2, 0.1)], shell, segments=64))
        parts.append(poly([(0.18, -0.13), (0.3, -0.1), (0.31, 0.1), (0.18, 0.13)], GM(wear=0.3, seed=7), 0.0, 0.016, 0.004))  # visor
        for sy in (-1, 1):
            parts.append(poly([(-0.1, sy * 0.19), (0.04, sy * 0.19), (0.05, sy * 0.25), (-0.1, sy * 0.25)], shell, 0.0, 0.018, 0.006))
    strap = mats.leather(wear=0.3)
    parts.append(model.tube([(-0.1, 0.19, 0.01), (-0.04, 0.215, -0.04), (0.06, 0.2, -0.04)], 0.007, strap, per=0))
    parts.append(model.tube([(-0.1, -0.19, 0.01), (-0.04, -0.215, -0.04), (0.06, -0.2, -0.04)], 0.007, strap, per=0))
    return parts


def _lay(parts, pitch=-58):
    model.group(parts, rot=(pitch, 0, 0))


def h_cap():
    _lay(_helmet(mats.wool(color='wool', wear=0.3, edge=0.01), mats.leather(), 'cap'))


def h_combat():
    _lay(_helmet(mats.painted_steel(color='olive', rust=0.12, wear=0.3, edge=0.01), mats.rubber(wear=0.1, edge=0.004), 'combat'))


def h_heavy():
    _lay(_helmet(mats.painted_steel(color='steel', rust=0.1, wear=0.35, edge=0.01), mats.rubber(wear=0.1, edge=0.004), 'heavy'))


# ---- rigs and bags ---------------------------------------------------------

def _buckle(x, y, z, mat=None):
    mat = mat or GM(wear=0.25)
    bar(x - 0.016, y - 0.012, x + 0.016, y + 0.012, mat, z, z + 0.008, 0.002)
    bar(x - 0.008, y - 0.006, x + 0.008, y + 0.006, mats.canvas(color='olive'), z + 0.004, z + 0.01, 0.001)


def _pouch(x, y, w, h, d, fabric, z0=0.02):
    model.box((w, h, d), fabric, (x, y, z0), bevel=min(0.012, d * 0.4))
    bar(x - w / 2 + 0.004, y + h / 2 - 0.02, x + w / 2 - 0.004, y + h / 2 - 0.004, mats.webbing(color='olive', wear=0.3), z0 + d - 0.004, z0 + d + 0.006, 0.002)
    _buckle(x, y + h / 2 - 0.012, z0 + d + 0.004)


def rig(w, h, rows, cols, fabric, extra=False):
    web = mats.webbing(color='olive', wear=0.3, edge=0.01)
    poly(rect(-w / 2, -h / 2, w / 2, h / 2), fabric, 0.0, 0.025, 0.012)
    pw, ph = (w - 0.04) / cols - 0.012, (h * 0.5) / rows
    for r in range(rows):
        for c in range(cols):
            x = -w / 2 + 0.02 + (c + 0.5) * (w - 0.04) / cols
            y = -h / 2 + 0.03 + ph * 0.5 + r * (ph + 0.012)
            _pouch(x, y, pw, ph, 0.032, mats.canvas(color='olive', wear=0.3, edge=0.008))
    for sx in (-1, 1):                                                          # shoulder straps hanging free
        model.tube([(sx * w * 0.32, h / 2 - 0.01, 0.01), (sx * w * 0.36, h / 2 + 0.1, 0.012), (sx * w * 0.2, h / 2 + 0.17, 0.012)], 0.011, web, sides=8, per=8)
    if extra:
        bar(-w / 2 + 0.02, h / 2 - 0.12, w / 2 - 0.02, h / 2 - 0.02, mats.canvas(color='olive', wear=0.4, edge=0.008), 0.024, 0.06, 0.01)
        cyl(0.016, 0.01, GM(), (0.0, h / 2 - 0.07, 0.06), 'z')


def rig_chest():
    rig(0.3, 0.2, 1, 3, mats.canvas(color='webbing', wear=0.4, edge=0.01))


def rig_tac():
    rig(0.4, 0.3, 2, 3, mats.canvas(color='webbing', wear=0.4, edge=0.01), extra=True)


def bag(w, h, d, fabric, flap=0.45, pockets=0, roll=False, straps=2):
    web = mats.webbing(color='olive', wear=0.3, edge=0.01)
    model.box((w, h, d), fabric, (0, 0, 0), bevel=d * 0.38, segments=4)
    fh = h * flap
    poly([(-w / 2 + 0.01, h / 2 - fh), (w / 2 - 0.01, h / 2 - fh), (w / 2 - 0.01, h / 2 - 0.005), (-w / 2 + 0.01, h / 2 - 0.005)], fabric, d * 0.84, d + 0.016, 0.012)
    for sx in (-1, 1):
        bar(sx * w * 0.22 - 0.012, h / 2 - fh - 0.04, sx * w * 0.22 + 0.012, h / 2 - 0.02, web, d + 0.01, d + 0.02, 0.003)
        _buckle(sx * w * 0.22, h / 2 - fh - 0.03, d + 0.018)
    for i in range(pockets):
        pw = w * 0.62 if pockets == 1 else w * 0.4
        px = 0 if pockets == 1 else (-1, 1)[i] * w * 0.22
        model.box((pw, h * 0.32, d * 0.4), fabric, (px, -h * 0.2, d * 0.66), bevel=d * 0.15)
        bar(px - pw / 2 + 0.008, -h * 0.2 + h * 0.13, px + pw / 2 - 0.008, -h * 0.2 + h * 0.152, web, d * 1.0, d * 1.0 + 0.008, 0.002)
    if roll:
        cyl(d * 0.34, w * 0.86, mats.canvas(color='chalk', wear=0.3, edge=0.02), (-w * 0.43, h / 2 + d * 0.3, d * 0.15), 'x', bevel=0.01)
        for sx in (-1, 1):
            bar(sx * w * 0.25 - 0.012, h / 2 - 0.02, sx * w * 0.25 + 0.012, h / 2 + d * 0.65, web, d * 0.1, d * 0.1 + 0.014, 0.003)
    for sx in (-1, 1):                                                                       # shoulder straps lying beside
        for i in range(straps - 1):
            model.tube([(sx * (w / 2 + 0.02), h / 2 - 0.03, 0.01), (sx * (w / 2 + 0.07 + i * 0.02), 0.0, 0.012), (sx * (w / 2 + 0.05), -h / 2 + 0.03, 0.012)], 0.013, web, sides=8, per=8)


def bag_sling():
    bag(0.22, 0.28, 0.1, mats.canvas(color='canvas', wear=0.4, edge=0.01), flap=0.55)


def bag_day():
    bag(0.3, 0.44, 0.13, mats.canvas(color='olive', wear=0.4, edge=0.01), flap=0.4, pockets=1)


def bag_raid():
    bag(0.4, 0.58, 0.18, mats.canvas(color='webbing', wear=0.4, edge=0.01), flap=0.38, pockets=2, roll=True)


# ---- meds ------------------------------------------------------------------

def m_bandage():
    cloth = mats.wool(color='chalk', wear=0.1, edge=0.004, rib=0.006)
    model.lathe([(0.0, 0.0), (0.03, 0.0), (0.036, 0.004), (0.036, 0.046), (0.03, 0.05), (0.0, 0.05)], cloth, segments=48)
    model.lathe([(0.0, 0.0), (0.012, 0.0), (0.012, 0.05), (0.0, 0.05)], mats.rubber(wear=0), (0, 0, 0.0), segments=20)
    tail = bez((0.034, 0.0), (0.08, -0.05), (0.14, -0.04), 12)
    poly(band(tail, 0.036), cloth, 0.0, 0.004, 0.0015, (0, 0, 0.0))
    poly([(0.0, 0.02), (0.0, 0.03), (0.032, 0.03), (0.032, 0.02)], mats.canvas(color='oxide', wear=0.1), 0.046, 0.052, 0.001) if False else None
    cyl(0.0035, 0.012, BRASS(), (0.145, -0.04, 0.0), 'z', bevel=0.001, segments=12)


def m_kit():
    shell = mats.painted_steel(color='bottle', rust=0.18, wear=0.4, edge=0.008)
    model.box((0.1, 0.17, 0.05), shell, (0, 0, 0), bevel=0.01)
    chalk = mats.canvas(color='chalk', wear=0.2, edge=0.004)
    bar(-0.012, -0.045, 0.012, 0.045, chalk, 0.05, 0.056, 0.001)
    bar(-0.045, -0.012, 0.045, 0.012, chalk, 0.05, 0.056, 0.001)
    model.tube([(-0.035, 0.088, 0.052), (-0.03, 0.115, 0.066), (0.03, 0.115, 0.066), (0.035, 0.088, 0.052)], 0.005, GM(), per=6)
    for sx in (-1, 1):
        bar(sx * 0.03 - 0.008, -0.092, sx * 0.03 + 0.008, -0.07, GM(), 0.02, 0.058, 0.002)


def m_surgery():
    leather = mats.canvas(color='leather', wear=0.35, edge=0.01)
    model.box((0.22, 0.12, 0.03), leather, (0, 0, 0), bevel=0.012)
    poly([(-0.11, -0.06), (0.11, -0.06), (0.11, -0.03), (-0.11, -0.03)], mats.canvas(color='leather', wear=0.4, seed=2), 0.03, 0.036, 0.004)
    for sx in (-0.05, 0.05):
        bar(sx - 0.011, -0.075, sx + 0.011, 0.07, mats.canvas(color='leather', wear=0.5, seed=4), 0.03, 0.04, 0.003)
        bar(sx - 0.012, -0.058, sx + 0.012, -0.046, BRASS(), 0.039, 0.046, 0.002)
    for i in range(4):                                                                     # steel handles at the open end
        cyl(0.004, 0.05, STEEL(), (0.09 + i * 0.0, 0.0, 0.0), 'x') if False else cyl(0.0035, 0.05, STEEL(), (0.1, -0.04 + i * 0.026, 0.044), 'x', bevel=0.001, segments=12)


# ---- keys ------------------------------------------------------------------

def _key(bow, tag, tag_mat, shaft=0.085, teeth=3):
    brass = BRASS()
    if bow == 'round':
        pts = [(0.03 * math.cos(a), 0.03 * math.sin(a), 0.006) for a in np.linspace(0, 2 * math.pi, 16, endpoint=False)]
        ring(pts, 0.0065, brass, closed=True)
    elif bow == 'trefoil':
        for k in range(3):
            a = k * 2 * math.pi / 3 + math.pi / 2
            c = (0.018 * math.cos(a), 0.018 * math.sin(a))
            ring([(c[0] + 0.015 * math.cos(t), c[1] + 0.015 * math.sin(t), 0.006) for t in np.linspace(0, 2 * math.pi, 12, endpoint=False)], 0.0058, brass, closed=True)
    else:
        ring([(-0.026, -0.026, 0.006), (0.026, -0.026, 0.006), (0.026, 0.026, 0.006), (-0.026, 0.026, 0.006)], 0.0065, brass, closed=True)
    bar(0.03, -0.007, 0.03 + shaft, 0.007, brass, 0.0, 0.012, 0.003)
    for i in range(teeth):
        bar(0.03 + shaft - 0.012 - i * 0.017, -0.019, 0.03 + shaft - 0.003 - i * 0.017, -0.006, brass, 0.0, 0.012, 0.002)
    bar(0.03 + shaft - 0.002, -0.007, 0.03 + shaft + 0.004, 0.007, brass, 0.0, 0.012, 0.003)
    # the fob hangs off the bow on a cord
    model.tube([(-0.03, 0.0, 0.008), (-0.05, 0.02, 0.004), (-0.07, 0.028, 0.004)], 0.0028, mats.rope(wear=0.1), per=8)
    tag()


def k_dorm104():     # Purser's key: round bow, round bottle-green enamel tag
    _key('round', lambda: (cyl(0.028, 0.006, mats.enamel(wear=0.4, edge=0.004), (-0.1, 0.03, 0.0), 'z', bevel=0.002),
                           cyl(0.007, 0.008, BRASS(), (-0.1, 0.048, 0.0), 'z', bevel=0.001, segments=16)), None)


def k_dorm212():     # Matron's key: trefoil bow, hexagonal oxide tag
    hexa = [(0.03 * math.cos(a), 0.03 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 6, endpoint=False)]
    _key('trefoil', lambda: poly(hexa, mats.painted_steel(color='oxide', rust=0.1, wear=0.4, edge=0.004), 0.0, 0.006, 0.002, (-0.1, 0.03, 0)), None, teeth=4)


def k_office():      # Tally Office key: square bow, chalk card tag
    _key('square', lambda: poly(rect(-0.14, 0.0, -0.065, 0.05), mats.canvas(color='chalk', wear=0.3, edge=0.004), 0.0, 0.004, 0.0015), None, shaft=0.07, teeth=2)


def k_station():     # back room key: round bow, long wooden float as a tag
    _key('round', lambda: poly([(-0.17, 0.018), (-0.075, 0.025), (-0.065, 0.045), (-0.17, 0.05)], WOOD(), 0.0, 0.01, 0.004), None, shaft=0.1, teeth=3)


GEAR = {
    'ar_soft': (ar_soft, (3, 3), 25, 0), 'ar_police': (ar_police, (3, 3), 25, 0), 'ar_carrier': (ar_carrier, (3, 3), 25, 0),
    'ar_heavy': (ar_heavy, (3, 3), 25, 0),
    'h_cap': (h_cap, (2, 2), 25, 0), 'h_combat': (h_combat, (2, 2), 25, 0), 'h_heavy': (h_heavy, (2, 2), 25, 0),
    'rig_chest': (rig_chest, (2, 2), 25, 0), 'rig_tac': (rig_tac, (3, 3), 25, 0),
    'bag_sling': (bag_sling, (2, 2), 25, 0), 'bag_day': (bag_day, (3, 3), 25, 0), 'bag_raid': (bag_raid, (4, 4), 25, 0),
    'm_bandage': (m_bandage, (1, 1), 25, 0), 'm_kit': (m_kit, (1, 2), 25, 0), 'm_surgery': (m_surgery, (2, 1), 25, 0),
    'k_dorm104': (k_dorm104, (1, 1), 25, -40), 'k_dorm212': (k_dorm212, (1, 1), 25, -40), 'k_office': (k_office, (1, 1), 25, -40),
    'k_station': (k_station, (1, 1), 25, -40),
}
