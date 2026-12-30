"""The looks: what each kind of person wears. Shapes come from figure.py.

A look is a torso and a head of its own, on the arms, hands and legs of its family. To add one: write torso_x() and
head_x(), list them in TORSOS, HEADS and LOOKS, and render `people.py parts x`.
"""
import math

import numpy as np

import figure as F
from figure import cloth, grown, loop, on_ring, shell, strap
from lib import mats, model
from lib.mats import PAL, Surf
from lib.nodes import hexc, shade

for k, v in dict(
        # waders: light and shapeless
        wader_rubber='#6F7660', wader_boot='#3F443E', wader_coat='#8F8A72', wader_hat='#B79C68', wader_wool='#465852',
        hessian='#9C8762', hessian_pale='#B3A27E', rope_tan='#9C895F', net='#5E6450', cork='#A5794F', beard='#5B5148', beard_grey='#A19D93',
        # runners: dark, hard-edged, with a pale head and tan gloves
        runner_cloth='#3E4442', runner_yoke='#666E65', runner_pad='#5A615D', runner_sleeve='#4F5754', runner_boot='#2B2C2A', runner_glove='#B0A48C', runner_trim='#77735F',
        runner_hood='#A39D88', runner_mask='#2A2C2B', strap_dark='#282A27',
        # rivals, the Runners you meet: black boards over canvas dipped in red lead, the paint that keeps a hull dry
        rival_lead='#735040', rival_board='#2B2E2F', rival_jacket='#343736', rival_glove='#6E6C63', rival_cap='#8F8874',
        # keepers: Authority Bottle
        keeper_coat='#2B4A41', keeper_dark='#22382F', keeper_hat='#47655A', cap_black='#26292A',
        canvas_dark='#4C4F45', vest_blue='#34404A', cap_green='#5F6E5B',
        # the Lockkeeper's crown is a step lighter than the keepers' hats, so the cap stands out from his cape; the runner's hood tail is a step darker than the hood
        lock_crown='#5B7E70', runner_tail='#837E6C').items():
    PAL.setdefault(k, hexc(v))


def runner_family():
    return F.Family(
        'runner', sleeve=mats.canvas(color='runner_sleeve', wear=0.45, grime=0.15, seed=11), cuff=mats.leather(color='strap_dark', wear=0.5, grime=0.2, seed=2),
        hand=mats.leather(color='runner_glove', wear=0.45, grime=0.15), legs=mats.canvas(color='runner_cloth', wear=0.45, grime=0.25, seed=9),
        boot=mats.leather(color='runner_boot', wear=0.6, grime=0.3), sole=mats.rubber(color='soot', wear=0.3), trim=mats.leather(color='runner_trim', wear=0.7, grime=0.3, seed=5),
        arm_r=(0.071, 0.058, 0.044), leg_r=(0.08, 0.062), foot_w=0.102, pads=mats.painted_steel(color='runner_pad', rust=0.2, fade=0.5, wear=0.6, grime=0.2, edge=0.014))


def rival_family():
    """The Runners you meet. Thinner arms than the player's, no shoulder pads and red-lead sleeves: narrow and hard where he is round.
    Only arms and hands are drawn: the legs are the `runner` family's."""
    r = runner_family()
    return F.Family('rival', sleeve=mats.canvas(color='rival_lead', wear=0.4, grime=0.2, seed=11), cuff=r.cuff, hand=mats.leather(color='rival_glove', wear=0.45, grime=0.2),
                    legs=r.legs, boot=r.boot, sole=r.sole, trim=r.trim, arm_r=(0.064, 0.053, 0.042))


def wader_family():
    return F.Family(
        'wader', sleeve=mats.oilskin(color='wader_coat', wear=0.4, grime=0.25, seed=8), cuff=mats.wool(color='wader_wool', rib=0.012), hand=mats.skin(),
        legs=mats.rubber(color='wader_rubber', wear=0.35, grime=0.35), boot=mats.rubber(color='wader_boot', wear=0.5), sole=mats.rubber(color='soot', wear=0.2),
        arm_r=(0.086, 0.076, 0.062), leg_r=(0.1, 0.08), foot_w=0.118)


def keeper_family():
    return F.Family(
        'keeper', sleeve=mats.oilskin(color='keeper_coat', wear=0.45, grime=0.2, seed=8), cuff=mats.brass(wear=0.4, edge=0.006), hand=mats.skin(),
        legs=mats.oilskin(color='keeper_dark', wear=0.4, grime=0.35, seed=3), boot=mats.leather(color='runner_boot', wear=0.6), sole=mats.rubber(color='soot', wear=0.2),
        arm_r=(0.082, 0.07, 0.056), leg_r=(0.09, 0.07), foot_w=0.112, coat=mats.oilskin(color='keeper_coat', wear=0.45, grime=0.35, seed=5))


def guard_family():
    """Only the legs are drawn: the keepers' dark trousers and boots under a bottle-green coat, where waders' pale green legs looked like tubes."""
    k = keeper_family()
    return F.Family('guard', sleeve=k.sleeve, cuff=k.cuff, hand=k.hand, legs=mats.oilskin(color='keeper_dark', wear=0.45, grime=0.3, seed=3), boot=k.boot, sole=k.sole,
                    trim=mats.leather(color='runner_trim', wear=0.7, grime=0.3, seed=5), leg_r=(0.09, 0.07), foot_w=0.112)


FAMILIES = {'runner': runner_family, 'rival': rival_family, 'wader': wader_family, 'keeper': keeper_family, 'guard': guard_family}

# look -> (family for arms and hands, family for legs, head worn under a helmet). The renderer has the same table.
LOOKS = {
    'runner': ('runner', 'runner', 'runner_bare'),
    'rival': ('rival', 'runner', 'rival_bare'),
    'rival_b': ('rival', 'runner', 'rival_bare'),
    'wader': ('wader', 'wader', 'wader_bare'),
    'wader_b': ('wader', 'wader', 'wader_bare'),
    'wader_c': ('wader', 'wader', 'wader_bare'),
    'keeper': ('keeper', 'guard', 'wader_bare'),
    'lockkeeper': ('keeper', 'keeper', 'wader_bare'),
}

# -- torsos ----------------------------------------------------------------------------------------------------------
# Built in chest space: the origin is the chest pivot, 1.25 m above the ground.

RUNNER_RINGS = [(-0.43, 0.15, 0.16, 0.2, 3.0), (-0.30, 0.125, 0.145, 0.18, 3.0), (-0.12, 0.13, 0.155, 0.198, 3.2), (0.02, 0.135, 0.15, 0.215, 3.4),
                (0.09, 0.13, 0.135, 0.222, 3.4), (0.135, 0.112, 0.112, 0.2, 3.2), (0.165, 0.085, 0.085, 0.14, 2.6), (0.185, 0.065, 0.066, 0.085, 2.2)]
WADER_RINGS = [(-0.45, 0.185, 0.2, 0.235, 2.2), (-0.32, 0.155, 0.17, 0.215, 2.2), (-0.24, 0.142, 0.155, 0.20, 2.2), (-0.12, 0.16, 0.172, 0.225, 2.3), (0.02, 0.165, 0.17, 0.235, 2.4),
               (0.09, 0.15, 0.15, 0.228, 2.4), (0.14, 0.12, 0.12, 0.19, 2.3), (0.17, 0.09, 0.09, 0.13, 2.1), (0.19, 0.07, 0.072, 0.085, 2.0)]
KEEPER_RINGS = [(-0.5, 0.225, 0.215, 0.262, 2.4), (-0.30, 0.185, 0.185, 0.24, 2.5), (-0.12, 0.18, 0.185, 0.242, 2.7), (0.02, 0.17, 0.175, 0.25, 2.8),
                (0.09, 0.155, 0.155, 0.245, 2.8), (0.14, 0.125, 0.125, 0.21, 2.6), (0.17, 0.092, 0.092, 0.14, 2.3), (0.19, 0.07, 0.072, 0.085, 2.0)]
CAPE = [(-0.02, 0.185, 0.16, 0.268, 2.2), (0.08, 0.165, 0.145, 0.25, 2.2), (0.135, 0.13, 0.125, 0.205, 2.2), (0.18, 0.085, 0.085, 0.11, 2)]


ICON_HOLE = False                    # set while a piece is drawn for its icon, so its openings read as holes


def hole_mat():
    """What lies in an opening: the dark wool when worn, a flat near-black in an icon, where grey felt discs read as plugs."""
    if ICON_HOLE:
        return mats.custom('hole', lambda g: mats.Surf(hexc('#07090A'), 0.0, 0.97), space='object')
    return mats.wool(color='runner_mask', rib=0, grime=0)


def neck_gap(z=0.165):
    """The dark gap every head sits in, so head and shoulders never melt together."""
    return model.cylinder(0.098, 0.03, hole_mat(), at=(0.005, 0, z), bevel=0.012)


def neck(mat):
    """A stub under the head, so a head that tips over the collar in a fall has something behind it. The head hides it when he stands."""
    return model.loft([(-0.01, 0, -0.08), (-0.025, 0, -0.125), (-0.04, 0, -0.165)], [(0.06, 0.06), (0.064, 0.064), (0.068, 0.068)], mat, sides=16)


def collar(mat, r=0.024, wide=0.0):
    return loop(0.096 + wide, 0.105 + wide, 0.176, r, mat, 12, tilt=0.008)


def rope_belt(rings, z):
    r = mats.rope(color='rope_tan')
    pts = [on_ring(rings, z + 0.01 * math.sin(math.radians(p * 3)), p, 0.02) for p in np.linspace(0, 360, 49)]
    k = on_ring(rings, z, 40, 0.03)
    return [model.rope(pts, 0.017, r), model.tube([k, k + (0.05, 0.01, -0.06), k + (0.055, 0.02, -0.16)], 0.012, r, sides=8, per=4)]


def kit_belt(rings, z=-0.31):
    """Wide webbing belt with a brass buckle, and the jacket's front seam: what you see of him once he is down."""
    web, brass = mats.webbing(color='strap_dark', wear=0.4), mats.brass(edge=0.006)
    ob = [strap(rings, [(z, p) for p in np.linspace(a, a + 180, 19)], 0.052, web, 0.012, 0.008, 2) for a in (0, 180)]
    ob.append(model.box((0.014, 0.06, 0.05), brass, at=tuple(on_ring(rings, z, 0, 0.018) - (0, 0, 0.025)), bevel=0.004))
    ob.append(strap(rings, [(z + 0.03, 0), (-0.1, 0), (0.05, 0)], 0.022, web, 0.008, 0.005))
    return ob


def back_seams(rings, z_top, z_hem, mat):
    """What a bent back shows: a seam down the middle, and a vent at the hem that opens when he stoops."""
    return [strap(rings, [(z, 180) for z in np.linspace(z_top, z_hem + 0.07, 8)], 0.011, mat, 0.004, 0.004, 3),
            strap(rings, [(z, 180) for z in np.linspace(z_hem + 0.07, z_hem + 0.005, 4)], 0.034, mat, 0.0035, 0.005, 3)]


def torso_runner():
    jacket = mats.canvas(color='runner_cloth', wear=0.45, grime=0.12, seed=3)
    web, brass = mats.webbing(color='strap_dark', wear=0.4), mats.brass(edge=0.006)
    ob = [cloth(shell(RUNNER_RINGS, jacket, 40, 30), 0.012, 3)]
    ob.append(shell(grown(RUNNER_RINGS, 0.008, 0.05, 0.17, 0.004), mats.canvas(color='runner_yoke', wear=0.5, grime=0.1, seed=6), 40, 30))
    ob.append(collar(mats.canvas(color='runner_cloth', wear=0.6, grime=0, seed=8), 0.021))
    for s in (1, -1):
        ob.append(strap(RUNNER_RINGS, [(-0.2, s * 35), (0.02, s * 42), (0.12, s * 58), (0.15, s * 90), (0.12, s * 122), (-0.1, s * 150)], 0.034, web, 0.014))
        ob.append(model.box((0.026, 0.044, 0.01), brass, at=tuple(on_ring(RUNNER_RINGS, 0.105, s * 50, 0.02)), rot=(0, 35, s * 20), bevel=0.003))
    ob.append(model.box((0.07, 0.11, 0.05), jacket, at=(-0.135, 0, 0.03), rot=(0, -20, 0), bevel=0.016))       # radio between the blades
    ob += back_seams(RUNNER_RINGS, 0.04, -0.43, mats.webbing(color='strap_dark', wear=0.5))
    return ob + kit_belt(RUNNER_RINGS) + [neck_gap()]


def torso_rival():
    jacket = mats.canvas(color='rival_jacket', wear=0.45, grime=0.12, seed=33)
    ob = [cloth(shell(RUNNER_RINGS, jacket, 40, 30), 0.012, 43), collar(mats.canvas(color='rival_lead', wear=0.5, grime=0.1, seed=8), 0.019)]
    ob += back_seams(RUNNER_RINGS, 0.04, -0.43, mats.webbing(color='strap_dark', wear=0.5))
    return ob + kit_belt(RUNNER_RINGS) + [neck_gap()]


def board(size, at, rot=0, seed=3):
    """A square-cornered board of tarred steel, its paint worn through along the edge."""
    return model.box(size, mats.painted_steel(color='rival_board', rust=0.06, fade=0.3, wear=0.75, grime=0.15, seed=seed, edge=0.008), at=at, rot=rot, bevel=0.006, segments=2)


def bolts(points, r=0.009):
    return [model.cylinder(r, 0.008, mats.gunmetal(color='pewter', wear=0.7, edge=0.004), at=p, bevel=0.002, segments=6) for p in points]


def over_rival():
    """The square yoke every rival wears over vest and arms: a board across the blades and one on each shoulder."""
    web = mats.webbing(color='strap_dark', wear=0.4)
    ob = [board((0.115, 0.42, 0.024), (-0.158, 0, 0.158), (0, -4, 0))] + bolts([(-0.185, s * 0.18, 0.18) for s in (1, -1)] + [(-0.185, 0, 0.18)])
    for s in (1, -1):
        ob.append(board((0.215, 0.088, 0.022), (0.01, s * 0.166, 0.166), (s * -7, 4, 0), 5 + s))
        ob += bolts([(0.09, s * 0.166, 0.182)])
        ob.append(model.box((0.03, 0.094, 0.008), web, at=(0.045, s * 0.166, 0.186), rot=(s * -7, 4, 0), bevel=0.002))
    return ob


def over_rival_b():
    """The other yoke: a wide plate on the left shoulder only, a strap of red lead across the back board."""
    lead, web = mats.painted_steel(color='rival_lead', rust=0.2, fade=0.4, wear=0.6, grime=0.2, seed=8, edge=0.006), mats.webbing(color='strap_dark', wear=0.4)
    ob = [board((0.10, 0.40, 0.024), (-0.155, 0, 0.158), (0, -4, 0), 9), model.box((0.036, 0.404, 0.008), lead, at=(-0.155, 0, 0.180), rot=(0, -4, 0), bevel=0.002)]
    ob += [board((0.20, 0.135, 0.022), (0.005, 0.190, 0.164), (-9, 4, 0), 11), board((0.185, 0.06, 0.02), (0.005, -0.152, 0.17), (6, 4, 0), 12)]
    ob += bolts([(x, y, 0.182 if y < 0.2 else 0.176) for x in (-0.07, 0.08) for y in (0.145, 0.235)])
    return ob + [model.box((0.03, 0.07, 0.008), web, at=(0.04, -0.152, 0.19), rot=(6, 4, 0), bevel=0.002)]


def torso_wader():
    brace = mats.rubber(color='wader_boot', wear=0.45)
    ob = [cloth(shell(WADER_RINGS, mats.oilskin(color='wader_coat', wear=0.4, grime=0.2, seed=2)), 0.022, 3)]
    ob.append(cloth(shell(CAPE, mats.oilskin(color='wader_coat', wear=0.55, grime=0.1, seed=7)), 0.012, 9))          # storm cape
    for s in (1, -1):
        ob.append(strap(WADER_RINGS, [(-0.2, s * 32), (0.03, s * 40), (0.07, s * 48)], 0.026, brace, 0.02))
    ob.append(collar(mats.oilskin(color='wader_coat', wear=0.6, grime=0, seed=5), 0.026))
    return ob + rope_belt(WADER_RINGS, -0.24) + [neck_gap()]


def torso_wader_b():
    """Ribbed jumper under a sacking vest, satchel strap across."""
    ob = [cloth(shell(WADER_RINGS, mats.wool(color='wader_wool', rib=0.028)), 0.014, 5)]
    vest = shell([(-0.42, 0.21, 0.215, 0.2, 2.8), (-0.12, 0.19, 0.2, 0.198, 2.8), (0.03, 0.18, 0.185, 0.195, 2.8), (0.12, 0.15, 0.145, 0.178, 2.6),
                  (0.165, 0.11, 0.1, 0.13, 2.3), (0.18, 0.09, 0.09, 0.1, 2)], mats.canvas(color='hessian', wear=0.5, grime=0.3, seed=21), 48)
    ob.append(cloth(vest, 0.024, 31))
    ob.append(collar(mats.wool(color='wader_wool', rib=0.02), 0.024))
    route = [(-0.2, -35), (0.03, -10), (0.12, 40), (0.14, 88), (0.1, 130), (-0.1, 170)]
    ob.append(strap(WADER_RINGS, route, 0.04, mats.leather(wear=0.5), 0.032))
    return ob + rope_belt(grown(WADER_RINGS, 0.02), -0.2) + [neck_gap()]


def torso_wader_c():
    """A net thrown over the shoulders, with its cork floats still on."""
    ob = [cloth(shell(WADER_RINGS, mats.oilskin(color='wader_coat', wear=0.5, grime=0.45, seed=31)), 0.022, 41)]
    over, cord = grown(WADER_RINGS, 0.016), mats.rope(color='net', wear=0.1)
    zs, step = (-0.32, -0.1, 0.03, 0.1, 0.155), 10.0
    for row, (za, zb) in enumerate(zip(zs, zs[1:])):
        for i in range(18):
            p = i * 20 + (row % 2) * step
            for q in (step, -step):
                pts = [on_ring(over, za + (zb - za) * k, p + q * k, 0.006) for k in (0, 0.5, 1)]
                ob.append(model.tube(pts, 0.0045, cord, sides=5, per=3))
    for i, p in enumerate((28, 72, 118, 160, 205, 250, 300, 338)):
        ob.append(model.cylinder(0.024, 0.05, mats.worn_wood(color='cork', wear=0.4, edge=0.01), at=tuple(on_ring(over, 0.045 - 0.02 * (i % 2), p, 0.016)),
                                 rot=(90, 0, p), bevel=0.01, segments=20))
    ob.append(collar(mats.canvas(color='hessian', wear=0.3), 0.02))
    return ob + [neck_gap()]


def torso_keeper():
    ob = [cloth(shell(WADER_RINGS, mats.oilskin(color='keeper_coat', wear=0.45, grime=0.15, seed=2)), 0.02, 13)]
    ob.append(cloth(shell(CAPE, mats.oilskin(color='keeper_coat', wear=0.6, grime=0.05, seed=7)), 0.012, 19))
    hem = [on_ring(CAPE, -0.005, p, 0.006) for p in np.linspace(0, 360, 61)]
    ob.append(model.loft(hem, 0.009, mats.webbing(color='pewter', wear=0.3), sides=8))                   # pale piping: Authority issue
    ob.append(model.cylinder(0.02, 0.012, mats.brass(edge=0.008, wear=0.5), at=(0.115, 0, 0.13), rot=(0, 40, 0)))
    ob.append(collar(mats.oilskin(color='keeper_dark', wear=0.4, grime=0), 0.022))
    return ob + [neck_gap()]


LAMP_AT = (-0.245, 0.13, -0.25)                  # the lantern's flame, in chest space


def lantern():
    """Lit storm lantern on the belt. The renderer puts a light at the torso's `lamp` anchor."""
    glass = mats.custom('lamp_glass', lambda g: Surf(shade(PAL['lamp'], 0.6), 0.0, 0.8, emit=0.45))
    flame = mats.custom('lamp_flame', lambda g: Surf(PAL['lamp'], 0.0, 0.8, emit=1.7))
    brass = mats.brass(edge=0.006, wear=0.6)
    x, y, z = LAMP_AT[0], LAMP_AT[1], LAMP_AT[2] - 0.08
    ob = [model.cylinder(0.052, 0.03, brass, at=(x, y, z)), model.cylinder(0.046, 0.09, glass, at=(x, y, z + 0.03)),
          model.cylinder(0.0475, 0.034, flame, at=(x, y, z + 0.058)),
          model.lathe([(0.03, 0.0), (0.05, 0.0), (0.05, 0.012), (0.03, 0.012)], brass, (x, y, z + 0.12)), model.cylinder(0.018, 0.04, brass, at=(x, y, z + 0.12))]
    ob += [model.box((0.008, 0.008, 0.092), brass, at=(x + 0.0475 * math.cos(a), y + 0.0475 * math.sin(a), z + 0.075), rot=(0, 0, math.degrees(a)), bevel=0.002)
           for a in (math.radians(q) for q in (30, 150, 270))]
    ob.append(model.tube([(x, y - 0.05, z + 0.1), (x, y - 0.03, z + 0.2), (x, y + 0.03, z + 0.2), (x, y + 0.05, z + 0.1)], 0.005, brass, per=6))
    return ob


def torso_lockkeeper():
    brass = mats.brass(edge=0.008, wear=0.6)
    ob = [cloth(shell(KEEPER_RINGS, mats.oilskin(color='keeper_coat', wear=0.4, grime=0.15, seed=22), 60), 0.018, 23)]
    for s in (1, -1):
        for z in (0.06, -0.04, -0.14, -0.24):
            ob.append(model.cylinder(0.014, 0.01, brass, at=tuple(on_ring(KEEPER_RINGS, z, s * 24, 0.004)), rot=(0, 78, s * 24)))
    for a, b in ((8, 172), (-172, -8)):                                                    # belt, broken where the buttons are
        ob.append(strap(KEEPER_RINGS, [(-0.27, p) for p in np.linspace(a, b, 15)], 0.05, mats.leather(color='cap_black', wear=0.5), 0.012, 0.01, 3))
    return ob + lantern() + [neck_gap()]


def over_lockkeeper():
    """The greatcoat's cape, bound in brass, over both shoulders and the arms."""
    dark, brass = mats.oilskin(color='keeper_dark', wear=0.55, grime=0.05, seed=4), mats.brass(edge=0.008, wear=0.6)
    cape = [(-0.02, 0.205, 0.10, 0.325, 2.5), (0.05, 0.195, 0.105, 0.318, 2.5), (0.11, 0.17, 0.115, 0.285, 2.5), (0.155, 0.13, 0.115, 0.205, 2.3), (0.185, 0.09, 0.085, 0.115, 2)]
    ob = [cloth(shell(cape, dark, 64), 0.016, 29)]
    ob.append(model.loft([on_ring(cape, -0.01, p, 0.006) for p in np.linspace(0, 360, 73)], 0.016, brass, sides=8))
    for s in (1, -1):
        ob.append(model.box((0.080, 0.136, 0.018), brass, at=(-0.01, s * 0.225, 0.140), rot=(s * -30, 0, 0), bevel=0.008))        # shoulder boards
        ob.append(model.box((0.046, 0.098, 0.008), dark, at=(-0.01, s * 0.233, 0.156), rot=(s * -30, 0, 0), bevel=0.003))
    ob.append(collar(mats.wool(color='beard_grey', rib=0), 0.028, 0.006))
    return ob + [neck_gap(0.172)]


TORSOS = {'runner': torso_runner, 'rival': torso_rival, 'rival_b': torso_rival, 'wader': torso_wader, 'wader_b': torso_wader_b, 'wader_c': torso_wader_c,
          'keeper': torso_keeper, 'lockkeeper': torso_lockkeeper}

# -- heads -----------------------------------------------------------------------------------------------------------
# Built in head space: the origin is the middle of the head, +x is where the nose points. Under a helmet the look's bare
# head is drawn instead, so a helmet has to cover 0.115 back and front and 0.105 to each side.

HOOD = [(-0.13, 0.075, 0.075, 0.08, 2.2), (-0.08, 0.108, 0.098, 0.1, 2.2), (-0.02, 0.125, 0.112, 0.112, 2.2), (0.04, 0.122, 0.11, 0.112, 2.2),
        (0.09, 0.1, 0.088, 0.094, 2.2), (0.12, 0.066, 0.056, 0.062, 2.1), (0.135, 0.02, 0.016, 0.02, 2)]


def face(skin, beard):
    ob = [shell([(-0.12, 0.05, 0.075, 0.05, 2.2), (-0.07, 0.085, 0.1, 0.078, 2.2), (0.0, 0.1, 0.106, 0.086, 2.2), (0.06, 0.098, 0.098, 0.085, 2.2),
                 (0.105, 0.07, 0.065, 0.062, 2.1), (0.125, 0.02, 0.02, 0.02, 2)], skin, 44)]
    ob.append(model.loft([(0.09, 0, 0.012), (0.122, 0, -0.012), (0.138, 0, -0.03)], [0.012, 0.018, 0.015], skin, sides=12))
    for s in (1, -1):
        ob.append(model.box((0.036, 0.02, 0.055), skin, at=(-0.005, s * 0.088, -0.03), rot=(0, 0, s * 14), bevel=0.009))
    b = shell([(-0.15, 0.005, 0.10, 0.045, 2.2), (-0.11, 0.02, 0.135, 0.078, 2.2), (-0.06, 0.05, 0.128, 0.092, 2.2), (-0.03, 0.05, 0.106, 0.089, 2.2)], beard, 40)
    return ob + [model.wrinkle(b, 0.012, 22, 5, 1), neck(skin)]


def goggles(x=0.112, z=0.012, spread=0.052, r=0.045):
    """Two round lenses in brass on the brow: they catch the sky, and they always point where he looks."""
    brass, rubber = mats.brass(edge=0.005, wear=0.6, grime=0.1), mats.rubber(color='soot', wear=0.2)
    lens = mats.custom('lens', lambda g: Surf(shade(PAL['eel'], 1.9), 0.0, 0.97))
    ob = []
    for s in (1, -1):
        rot = (0, 46, s * 18)
        ob.append(model.cylinder(r, 0.034, brass, at=(x, s * spread, z), rot=rot, bevel=0.006, segments=28))
        ob.append(model.cylinder(r * 0.74, 0.0375, lens, at=(x, s * spread, z), rot=rot, bevel=0.004, segments=28))
    ob.append(model.box((0.03, 0.03, 0.02), rubber, at=(x + 0.012, 0, z + 0.004), rot=(0, 46, 0), bevel=0.006))
    ob.append(F.ribbon([on_ring(HOOD, z + 0.015, p, 0.004) for p in np.linspace(35, 325, 34)], 0.036, mats.webbing(color='strap_dark', wear=0.3), 0.008))
    return ob


def head_runner():
    """Weathered hood with a stiff peak and a seam along the crown, goggles, dark mask."""
    hood = mats.canvas(color='runner_hood', wear=0.45, grime=0.05, seed=4)
    ob = [cloth(shell(HOOD, hood, 48), 0.01, 7, False)]
    crown = [(0.1, 0, 0.082), (0.06, 0, 0.12), (0.0, 0, 0.139), (-0.06, 0, 0.128), (-0.105, 0, 0.085), (-0.13, 0, 0.02)]
    ob.append(model.tube(crown, 0.0075, mats.canvas(color='runner_hood', wear=0.8, grime=0, seed=9), sides=8))
    ob.append(model.loft([(-0.09, 0, 0.0), (-0.12, 0, -0.025), (-0.145, 0, -0.06)], [(0.06, 0.075), (0.05, 0.06), (0.04, 0.045)],
                         mats.canvas(color='runner_tail', wear=0.5, grime=0.1, seed=4), sides=16))    # its blunt tail hangs behind
    ob.append(shell([(0.062, 0.05, 0.036, 0.092, 2.4, 0.095), (0.080, 0.045, 0.026, 0.080, 2.4, 0.09)], hood, 36))                                      # peak
    mask = shell([(-0.12, 0.05, 0.11, 0.06, 2.2), (-0.06, 0.05, 0.132, 0.078, 2.2), (-0.01, 0.05, 0.12, 0.08, 2.2)], mats.wool(color='runner_mask', rib=0, grime=0.1), 32)
    return ob + goggles() + [mask, neck(mats.wool(color='runner_mask', rib=0, grime=0.1))]


def souwester(mat, band):
    """Oilskin storm hat: short in front, long behind, so the brim itself says which way he looks."""
    m, rows = 64, []
    a = np.linspace(0, 2 * math.pi, m, endpoint=False)
    for k in np.linspace(0, 1, 7):                                                         # brim: from the crown outwards and down
        reach = 0.108 + k * (0.052 - 0.062 * np.cos(a) + 0.012 * np.cos(2 * a))
        droop = 0.04 - k ** 1.4 * (0.045 - 0.03 * np.cos(a)) + 0.006 * np.sin(a * 5) * k
        rows.append(np.column_stack([reach * np.cos(a) * 1.04, reach * np.sin(a) * 0.98, droop]))
    v = np.vstack(rows)
    n = len(v)
    v = np.vstack([v, v - (0, 0, 0.008)])
    f = [[i * m + j, (i + 1) * m + j, (i + 1) * m + (j + 1) % m, i * m + (j + 1) % m] for i in range(6) for j in range(m)]
    f += [[q + n for q in reversed(p)] for p in f] + [[6 * m + j, 6 * m + j + n, 6 * m + (j + 1) % m + n, 6 * m + (j + 1) % m] for j in range(m)]
    ob = [model.mesh(v, f, mat, smooth=50, name='brim')]
    crown = shell([(0.02, 0.118, 0.11, 0.106, 2.1), (0.06, 0.116, 0.108, 0.104, 2.1), (0.1, 0.1, 0.09, 0.09, 2.1), (0.13, 0.064, 0.056, 0.058, 2), (0.142, 0.02, 0.02, 0.02, 2)], mat, 48)
    ob.append(cloth(crown, 0.008, 5, False))
    for p in (90, 210, 330):                                                               # welted seams meeting on the crown
        c, s = math.cos(math.radians(p)), math.sin(math.radians(p))
        ob.append(model.tube([(0.113 * c, 0.104 * s, 0.05), (0.09 * c, 0.086 * s, 0.108), (0.05 * c, 0.047 * s, 0.138), (0, 0, 0.147)], 0.0055, mat, sides=8))
    return ob + [loop(0.113, 0.107, 0.038, 0.0085, band, 8)]


def head_wader():
    return face(mats.skin(), mats.wool(color='beard', rib=0)) + souwester(mats.oilskin(color='wader_hat', wear=0.5, grime=0.1, seed=3), mats.rope(color='rope_tan'))


def head_wader_b():
    """Wool cap with a bobble, ears and nose showing."""
    ob = face(mats.skin(), mats.wool(color='beard', rib=0))
    ob.append(shell([(0.03, 0.112, 0.098, 0.1, 2.1), (0.07, 0.112, 0.094, 0.098, 2.1), (0.11, 0.092, 0.074, 0.08, 2.1), (0.142, 0.056, 0.042, 0.048, 2),
                     (0.152, 0.02, 0.016, 0.02, 2)], mats.wool(color='wader_wool', rib=0.017), 48))
    ob.append(loop(0.112, 0.104, 0.044, (0.024, 0.013), mats.wool(color='wader_wool', rib=0.012, seed=3), 12, tilt=-0.012, x=-0.004))
    pom = model.lathe([(0, -0.03), (0.022, -0.02), (0.031, 0.0), (0.022, 0.02), (0, 0.03)], mats.wool(color='rope_tan', rib=0), at=(-0.015, 0, 0.165), segments=20)
    return ob + [model.wrinkle(pom, 0.012, 40, 2, 1)]


def head_wader_c():
    """A flour sack with the corners still on it and two cut eyes."""
    sack, dark = mats.canvas(color='hessian_pale', wear=0.4, grime=0.2, seed=12), mats.wool(color='runner_mask', rib=0, grime=0)
    body = [(-0.14, 0.09, 0.09, 0.092, 2.4), (-0.08, 0.116, 0.112, 0.108, 2.4), (0.0, 0.122, 0.118, 0.116, 2.5), (0.06, 0.118, 0.11, 0.116, 2.8), (0.105, 0.09, 0.08, 0.108, 3.2),
            (0.13, 0.05, 0.04, 0.095, 3.2), (0.138, 0.012, 0.01, 0.06, 2.6)]
    ob = [cloth(shell(body, sack), 0.016, 8)]
    ears = {1: [(-0.015, 0.07, 0.105), (-0.03, 0.112, 0.105), (-0.012, 0.125, 0.07)],              # folded down over the cheek
            -1: [(-0.015, -0.07, 0.105), (-0.05, -0.112, 0.105), (-0.09, -0.13, 0.08)]}           # turned back
    for s, ear in ears.items():
        ob.append(cloth(model.loft(ear, [(0.03, 0.045), (0.027, 0.038), (0.022, 0.03)], sack, sides=14), 0.006, 4))
        ob.append(model.cylinder(0.021, 0.02, dark, at=(0.094, s * 0.042, 0.035), rot=(0, 62, s * 18), bevel=0.004, segments=20))
    t = np.linspace(0, 2 * math.pi, 41)
    ob.append(model.rope(np.column_stack([0.118 * np.cos(t), 0.114 * np.sin(t), np.full(41, -0.1)]), 0.014, mats.rope(color='rope_tan')))
    return ob


def head_keeper():
    ob = face(mats.skin(), mats.wool(color='beard', rib=0)) + souwester(mats.oilskin(color='keeper_hat', wear=0.55, grime=0.05, seed=3), mats.brass(wear=0.5, edge=0.006))
    return ob + [model.cylinder(0.022, 0.012, mats.brass(wear=0.6, edge=0.006), at=(0.1, 0, 0.07), rot=(0, 72, 0))]


def head_lockkeeper():
    """Wide peaked cap bound in brass, white beard."""
    brass = mats.brass(edge=0.007, wear=0.6)
    ob = face(mats.skin(), mats.wool(color='beard_grey', rib=0))
    ob.append(shell([(0.03, 0.108, 0.102, 0.1, 2.1), (0.075, 0.112, 0.106, 0.104, 2.1)], mats.oilskin(color='keeper_dark', wear=0.3, grime=0), 48))
    ob.append(loop(0.108, 0.104, 0.045, (0.017, 0.007), brass))
    top = shell([(0.07, 0.112, 0.108, 0.104, 2.1), (0.094, 0.134, 0.126, 0.130, 2.1), (0.112, 0.138, 0.130, 0.134, 2.1), (0.128, 0.118, 0.112, 0.114, 2.1),
                 (0.136, 0.02, 0.02, 0.02, 2)], mats.oilskin(color='lock_crown', wear=0.4, grime=0.05, seed=3))

    def sweep(v):                                                                          # the crown rises in front
        v[:, 2] += np.where(v[:, 2] > 0.085, v[:, 0] * 0.22, 0)
        return v
    ob.append(model.deform(top, sweep))
    ob.append(model.lathe([(0.109, 0), (0.123, 0), (0.123, 0.005), (0.109, 0.005)], brass, at=(0, 0, 0.1285), rot=(0, -12.4, 0), segments=64))      # flat on top, so he reads from above
    ob.append(loop(0.134, 0.133, 0.104, 0.007, brass, 8, 56, 0.029, -0.004))
    ob.append(shell([(0.018, 0.0, 0.112, 0.108, 2.3, 0.128), (0.030, 0.0, 0.106, 0.102, 2.3, 0.124)], mats.rubber(color='cap_black', wear=0.2, grime=0), 48))
    t = np.linspace(-1.4, 1.4, 31)
    ob.append(model.loft(np.column_stack([0.128 + 0.112 * np.cos(t), 0.108 * np.sin(t), np.full(31, 0.025)]), 0.0065, brass, sides=8))
    ob.append(model.lathe([(0, 0), (0.028, 0), (0.024, 0.012), (0, 0.018)], brass, at=(0.062, 0, 0.146), rot=(0, -12.4, 0), segments=12))      # the badge faces the sky
    return ob


def head_runner_bare():
    return [shell(grown(HOOD, -0.014), mats.wool(color='runner_mask', rib=0.016, grime=0.1), 44), neck(mats.wool(color='runner_mask', rib=0.016, grime=0.1))] + goggles(z=-0.008, x=0.106)


def head_rival():
    """Shaven head and a black half mask."""
    skin, mask = mats.skin(), mats.wool(color='runner_mask', rib=0.01, grime=0.1)
    ob = face(skin, mask)
    return ob + [F.ribbon([on_ring(HOOD, 0.0, p, -0.008) for p in np.linspace(0, 360, 41)], 0.03, mats.webbing(color='strap_dark', wear=0.3), 0.006)]


def head_rival_b():
    """A tight pale cap with a red-lead band, over a black neck."""
    return [shell(grown(HOOD, -0.012), mats.wool(color='rival_cap', rib=0.016, grime=0.1), 44), neck(mats.wool(color='runner_mask', rib=0.016, grime=0.1)),
            loop(0.112, 0.102, 0.03, (0.02, 0.008), mats.canvas(color='rival_lead', wear=0.5), 10)] + goggles(z=-0.012, x=0.106)


def head_wader_bare():
    hair = mats.wool(color='beard', rib=0)
    return face(mats.skin(), hair) + [shell([(0.0, 0.106, 0.06, 0.09, 2.2), (0.06, 0.106, 0.088, 0.092, 2.2), (0.11, 0.078, 0.07, 0.07, 2.1), (0.134, 0.02, 0.02, 0.02, 2)], hair, 40)]


HEADS = {'runner': head_runner, 'wader': head_wader, 'wader_b': head_wader_b, 'wader_c': head_wader_c, 'keeper': head_keeper,
         'lockkeeper': head_lockkeeper, 'rival': head_rival, 'rival_b': head_rival_b, 'rival_bare': head_rival, 'runner_bare': head_runner_bare, 'wader_bare': head_wader_bare}


def over_player():
    """The player's painted bar across the right shoulder pad, following its curve."""
    a, _, _ = F.PAD_SIZE
    top = F.pad_height(*F.PAD_SIZE)
    paint = mats.canvas(color='chalk', wear=0.55, grime=0.12, seed=4)
    return [F.on_shoulder(model.grid((a * 1.72, 0.05), lambda x, y: top(x, y) + 0.004, paint, 220), -1)]


# Drawn over the arms, on the chest anchor. `player` is worn on top of the runner look.
OVERS = {'player': over_player, 'rival': over_rival, 'rival_b': over_rival_b, 'lockkeeper': over_lockkeeper}
