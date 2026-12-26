"""Meds and keys. Lit from the top left and tilted 25 degrees by build.py.

Armor, helmets, rigs and packs are modelled once, worn, in art/characters/gear_*.py, and that model draws the icon too."""
from parts import *  # noqa: F401,F403

PAL['manila'] = shade(PAL['sedge_dry'], 1.25)
PAL['olive'] = shade(PAL['webbing'], 1.15)            # loot.py has webbing in it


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
    """An open roll: steel on white linen inside a leather case, so it reads as a tray of tools and not a brown bundle."""
    leather = mats.canvas(color='leather', wear=0.35, edge=0.01)
    linen = mats.canvas(color='chalk', wear=0.12, grime=0.1, edge=0.004)
    model.box((0.23, 0.15, 0.03), leather, (0, 0, 0), bevel=0.012)
    bar(-0.105, -0.062, 0.105, 0.062, linen, 0.03, 0.038, 0.003)
    bar(-0.105, -0.062, 0.105, -0.046, mats.canvas(color='bottle', wear=0.2, edge=0.003), 0.038, 0.0405, 0.001)      # a hemmed edge in bottle thread
    for sx in (-0.046, 0.046):                                                                                        # the roll's ties, hanging loose
        bar(sx - 0.007, -0.088, sx + 0.007, -0.062, mats.canvas(color='leather', wear=0.5, seed=4), 0.015, 0.024, 0.002)
    steel, brass = STEEL(), BRASS()
    poly([(-0.07, 0.034), (0.02, 0.040), (0.02, 0.046), (-0.07, 0.040)], steel, 0.038, 0.046, 0.001)              # scalpel: brass handle, steel blade
    bar(-0.095, 0.034, -0.07, 0.045, brass, 0.038, 0.049, 0.002)
    poly([(0.02, 0.038), (0.075, 0.046), (0.02, 0.050)], steel, 0.038, 0.044, 0.0008)
    poly([(-0.06, 0.004), (0.07, 0.018), (0.07, 0.024), (-0.06, 0.010)], steel, 0.038, 0.047, 0.001)           # scissors: two blades crossing, two rings
    poly([(-0.06, 0.018), (0.07, 0.002), (0.07, 0.008), (-0.06, 0.024)], steel, 0.040, 0.049, 0.001)
    for dy in (0.007, 0.021):
        ring([(-0.083 + 0.017 * math.cos(a), dy + 0.0125 * math.sin(a), 0.044) for a in np.linspace(0, 2 * math.pi, 14, endpoint=False)], 0.0028, steel, closed=True, sides=8)
    poly([(-0.09, -0.022), (0.085, -0.016), (0.085, -0.010), (-0.09, -0.016)], steel, 0.038, 0.046, 0.001)      # forceps: two long arms meeting at a tip
    poly([(-0.09, -0.012), (0.085, -0.016), (0.085, -0.010), (-0.09, -0.006)], steel, 0.040, 0.048, 0.001)
    cyl(0.011, 0.012, mats.canvas(color='oxide', wear=0.15, edge=0.002), (0.0, -0.044, 0.038), 'z', bevel=0.003, segments=32)      # a cake of waxed thread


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
    'm_bandage': (m_bandage, (1, 1), 25, 0), 'm_kit': (m_kit, (1, 2), 25, 0), 'm_surgery': (m_surgery, (2, 1), 25, 0),
    'k_dorm104': (k_dorm104, (1, 1), 25, -40), 'k_dorm212': (k_dorm212, (1, 1), 25, -40), 'k_office': (k_office, (1, 1), 25, -40),
    'k_station': (k_station, (1, 1), 25, -40),
}
