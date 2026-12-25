"""Props of the Cannery, the Cold Store and the Tally Office: a working plant that stopped mid-shift.

Kinds: vat, boiler, chimney, gutting_table, conveyor, seaming_press, fish_crates, tin_stack, scattered_tins, fish_spill,
floor_drain, cold_rack, hook_rail, ice_stack, compressor, condenser, frost_melt, tally_desk, ledger_shelf, plan_chest.
How a builder looks is in areas/__init__.py. Look at yours with art/map/show.py works.

The camera is straight overhead, so only top faces carry the picture: every prop gets a top that says what it is (a rim, a
fly-press bar, a fan guard, a lattice of tin ends) and its walls only matter for the slope they give the light.
"""
import math

import bpy
import numpy as np

from lib import fields, mats, model
from lib.mats import PAL, Surf
from lib.nodes import shade

PROPS = {}


# -- materials -----------------------------------------------------------------------------------------------------------


def _mat(name, build, **kw):
    """A cached custom material, found again by name and arguments."""
    key = f'works|{name}|{sorted(kw.items())!r}'
    old = next((m for m in bpy.data.materials if m.get('key') == key), None)
    if old:
        return old
    m = mats.custom(name, build, **kw)
    m['key'] = key
    return m


def _frost(g):
    n, f = g.noise(g.p, 7, 5, 0.6), g.noise(g.p, 55, 3)
    c = g.mix(shade(PAL['chalk'], 0.5), shade(PAL['pewter'], 1.0), n * 0.55 + f * 0.35)
    return Surf(c, f * 0.004 + n * 0.003, 0.32, under=PAL['pewter'], under_gloss=0.3)


_BASES = {
    'galv': lambda g, k: mats.galvanised.surf(g, rust=k.get('rust', 0.1)),
    'paint': lambda g, k: mats.painted_steel.surf(g, k.get('color', 'steel'), k.get('rust', 0.4), 0.5),
    'wood': lambda g, k: mats.planks.surf(g, 0.12, 'x'),
    'canvas': lambda g, k: mats.canvas.surf(g, 'canvas'),
    'rust': lambda g, k: mats.rusted_steel.surf(g, 0.15),
}


def frosted(base='galv', amount=0.7, wear=0.3, grime=0.35, wet=0.0, seed=0, **kw):
    """Cold store steel and boards: the base material with rime on every face that looks up."""
    def build(g):
        s = _BASES[base](g, kw)
        top = g.step(g.up, 0.6, 0.96)
        m = (top * g.step(g.noise(g.p, 6, 5, 0.6) + amount * 0.55, 0.55, 0.95)).clamp()
        return mats.blend(g, s, _frost(g), m)
    return _mat(f'frost_{base}_{amount}_{sorted(kw.items())!r}', build, wear=wear, grime=grime, wet=wet, seed=seed, edge=0.02)


def brine(seed=0):
    def build(g):
        n = g.noise(g.p, 3, 5)
        c = g.mix(shade(PAL['eel'], 0.5), shade(PAL['silt'], 0.5), n)
        scum = g.step(g.noise(g.warp(g.p, 9, 0.09), 11, 6, 0.62), 0.6, 0.78)
        crust = g.mix(shade(PAL['chalk'], 0.42), shade(PAL['sedge_dry'], 0.7), g.noise(g.p, 22, 4))
        c = g.mix(c, crust, scum * 0.75)
        return Surf(c, scum * 0.004 + g.noise(g.p, 14, 3) * 0.002, g.mix(0.94, 0.25, scum))
    return _mat('brine', build, seed=seed, space='object')


def vat_floor(seed=0):
    """Bottom of a drained vat: pitted rust, a salt-crusted middle and the dark ring where the brine stood."""
    def build(g):
        x, y = g.local.x, g.local.y
        r = (x * x + y * y) ** 0.5 + (g.noise(g.p, 5, 3) - 0.5) * 0.08
        rust = g.mix(PAL['rust_dark'], shade(PAL['oxide'], 0.85), g.noise(g.p, 9, 6, 0.65))
        rust = g.mix(rust, PAL['rust_light'], g.step(g.noise(g.p, 27, 4), 0.55, 0.95) * 0.6)
        salt = g.mix(shade(PAL['silt'], 1.0), shade(PAL['chalk'], 0.55), g.noise(g.p, 16, 4))
        crust = g.step(r, 0.52, 0.4) * g.step(g.noise(g.p, 6, 5), 0.25, 0.6)
        ring = g.step((r - 0.55).abs(), 0.075, 0.03)
        c = g.mix(rust, salt, crust * 0.85)
        c = g.mix(c, shade(PAL['soot'], 1.2), ring * 0.9)
        sludge = g.step(r, 0.2, 0.0) * g.step(g.noise(g.p, 8, 4), 0.35, 0.7)
        c = g.mix(c, shade(PAL['soot'], 0.8), sludge * 0.8)
        return Surf(c, crust * 0.006 + g.noise(g.p, 20, 4) * 0.004, g.mix(0.2, 0.85, sludge), under=PAL['pewter'])
    return _mat('vat_floor', build, seed=seed, wear=0.0, grime=0.3, space='object')


def ice(seed=0):
    def build(g):
        n, core = g.noise(g.p, 9, 5), g.noise(g.warp(g.p, 4, 0.2), 3.5, 5, 0.6)
        c = g.mix(shade(PAL['pewter'], 0.7), shade(PAL['chalk'], 0.55), core)
        c = g.mix(c, shade(PAL['eel'], 1.7), g.step(n, 0.55, 0.9) * 0.3)             # clear ice goes green-blue
        c = g.mix(c, shade(PAL['silt'], 0.9), g.step(g.noise(g.p, 2.2, 5), 0.6, 0.95) * 0.35)  # dirt in the water
        return Surf(c, core * 0.004 + n * 0.002, g.mix(0.9, 0.5, core), under=shade(PAL['chalk'], 0.7), under_gloss=0.5)
    return _mat('ice', build, seed=seed, wear=0.5, grime=0.2, wet=0.35, edge=0.03)


def sawdust(seed=0):
    def build(g):
        n, f = g.noise(g.p, 8, 4), g.noise(g.p, 70, 3)
        c = g.mix(shade(PAL['plank'], 0.8), shade(PAL['oilskin'], 0.85), n * 0.6 + f * 0.4)
        c = g.mix(c, shade(PAL['silt'], 0.55), g.step(g.noise(g.p, 4, 5), 0.6, 0.95) * 0.7)     # soaked in meltwater
        return Surf(c, f * 0.01 + n * 0.006, 0.08)
    return _mat('sawdust', build, seed=seed)


def tinplate(seed=0):
    def build(g):
        k = g.part
        n = g.noise(g.p, 30, 3)
        c = g.mix(shade(PAL['pewter'], 0.34), shade(PAL['pewter'], 0.72), n * 0.5 + k * 0.5)
        pit = g.step(g.noise(g.p, 40, 4) + k * 0.35, 1.0, 1.3)
        c = g.mix(c, shade(PAL['oxide'], 0.85), pit * 0.75)
        return Surf(c, n * 0.001, g.mix(0.6, 0.2, pit), 0.7, under=shade(PAL['pewter'], 1.2), under_gloss=0.5)
    return _mat('tinplate', build, seed=seed, wear=0.4, grime=0.3, edge=0.01)


def cardboard(tone=0.5, seed=0):
    """Damp brown carton board: darker where it has taken the wet, with printed marks gone to ghosts."""
    def build(g):
        c = g.mix(shade(PAL['silt'], tone * 0.8), shade(PAL['oilskin'], tone * 0.55), g.noise(g.p, 9, 4))
        c = g.mix(c, shade(PAL['soot'], 1.5), g.step(g.noise(g.p, 3, 5), 0.55, 0.9) * 0.55)
        stripe = g.step((g.noise(g.p, 40, 2) - 0.5).abs(), 0.01, 0.0)
        c = g.mix(c, shade(PAL['soot'], 1.3), stripe * 0.25)
        return Surf(c, g.noise(g.p, 90, 2) * 0.002, 0.18)
    return _mat(f'card{tone}', build, seed=seed, grime=0.5, wet=0.3)


def muslin_mat(frost=0.4, seed=0):
    """Wrapped fish and carcass cloth: grey-white, damp, stained brown where it has bled through, rimed on top."""
    def build(g):
        n = g.noise(g.p, 14, 4)
        c = g.mix(shade(PAL['chalk'], 0.55), shade(PAL['pewter'], 0.9), n)
        c = g.mix(c, shade(PAL['rust_dark'], 0.9), g.step(g.noise(g.p, 4, 5), 0.66, 0.9) * 0.5)
        c = g.mix(c, shade(PAL['chalk'], 0.75), g.step(g.up, 0.6, 0.95) * g.step(g.noise(g.p, 9, 4), 0.3, 0.7) * frost)
        return Surf(c, g.noise(g.p, 70, 2) * 0.003, 0.2)
    return _mat(f'muslin{frost}', build, seed=seed, grime=0.4, wet=0.2)


def slat_wood(seed=0):
    """Timber that has been wet every day for years: grey-brown, black at the grain and the joints, never orange."""
    def build(g):
        n, f = g.noise(g.p, 8, 4), g.noise(g.p, 60, 2)
        c = g.mix(shade(PAL['plank'], 0.5), shade(PAL['silt'], 0.62), n)
        c = g.mix(c, shade(PAL['soot'], 1.4), g.step(g.noise(g.p, 3, 5), 0.5, 0.85) * 0.5)
        c = c * (0.85 + f * 0.3)
        return Surf(c, f * 0.003, 0.3)
    return _mat('slat_wood', build, seed=seed, wear=0.5, grime=0.8, wet=0.5)


def apron_mat(seed=0):
    def build(g):
        c = g.mix(shade(PAL['sedge'], 0.4), shade(PAL['soot'], 1.6), g.noise(g.p, 6, 4))
        c = g.mix(c, shade(PAL['silt'], 0.6), g.step(g.noise(g.p, 12, 4), 0.62, 0.9) * 0.6)
        return Surf(c, 0.0, 0.45)
    return _mat('apron', build, seed=seed, grime=0.5, wet=0.5)


def soot(seed=0):
    def build(g):
        n = g.noise(g.p, 12, 5)
        c = g.mix(shade(PAL['soot'], 0.5), shade(PAL['soot'], 1.1), n)
        c = g.mix(c, shade(PAL['rust_dark'], 0.8), g.step(g.noise(g.p, 3, 4), 0.6, 0.95) * 0.5)
        return Surf(c, n * 0.01, 0.1)
    return _mat('soot', build, seed=seed)


def paper(tone=0.55, seed=0):
    def build(g):
        c = g.mix(shade(PAL['chalk'], tone * 0.9), shade(PAL['oilskin'], tone * 1.05), g.noise(g.p, 6, 4))
        c = g.mix(c, shade(PAL['silt'], 0.8), g.step(g.noise(g.p, 2.5, 5), 0.6, 0.95) * 0.5)
        return Surf(c, g.noise(g.p, 70, 2) * 0.0015, 0.12)
    return _mat(f'paper{tone}', build, seed=seed, grime=0.3, wet=0.15)


def fish_skin(seed=0):
    """Back and belly across the local y of a loft lying along x. Never join fish: the pattern needs each one's own frame."""
    def build(g):
        x, y = g.local.x, g.local.y
        back = g.step(y, -0.01, 0.04)
        bars = g.step(((x * 58 + g.noise(g.p, 18, 3) * 2.5).sin() * 0.5 + 0.5), 0.45, 0.62) * g.step(y, 0.0, 0.04)
        c = g.mix(shade(PAL['pewter'], 1.1), shade(PAL['chalk'], 0.7), g.noise(g.p, 40, 3))
        c = g.mix(c, shade(PAL['eel'], 1.5), back * 0.85)
        c = g.mix(c, shade(PAL['soot'], 1.0), bars * 0.55)
        return Surf(c, g.noise(g.p, 150, 2) * 0.001, 0.82, 0.2, under=PAL['pewter'])
    return _mat('fish_skin', build, seed=seed, wear=0.0, grime=0.15, wet=0.4)


def wet_film(tone=0.75, tint='eel', seed=0, frost=False):
    """A thin wet patch on the floor: darker than the concrete, glossy, with a low frost-white rim where it dips under the floor."""
    def build(g):
        z = g.local.z
        c = mats.concrete.surf(g, crack=0.2, stain=0.6).color
        c = g.mix(shade(PAL[tint], 0.9), c * tone, g.noise(g.p, 3, 4) * 0.5 + 0.2)
        rim = g.step(z, 0.0035, 0.0005)
        if frost:
            c = g.mix(c, shade(PAL['chalk'], 0.6), rim * g.step(g.noise(g.p, 40, 3), 0.35, 0.7) * 0.8)
        else:
            c = g.mix(c, shade(PAL['soot'], 1.1), rim * 0.45)
        c = c * g.mix(1.0, 0.8, g.step(g.noise(g.p, 2.2, 4), 0.55, 0.8))
        return Surf(c, g.noise(g.p, 10, 3) * 0.003, g.mix(0.9, 0.3, rim))
    return _mat(f'wet_film_{tint}_{tone}_{frost}', build, seed=seed, space='object')


# -- small shared parts ----------------------------------------------------------------------------------------------------


def _out(parts, at, rot, loose=(), smooth=35):
    """One mesh for the joinable parts, plus whatever needs its own object space (fish, lettering)."""
    parts = [p for p in parts if p is not None]
    return model.group([model.join(parts, smooth=smooth)] + [p for p in loose if p is not None], (*at, 0), rot)


def _cyl(r, length, mat, at, axis='x', **kw):
    """A cylinder lying along x or y, centred on at."""
    kw.setdefault('segments', 28)
    if axis == 'x':
        return model.cylinder(r, length, mat, (at[0] - length / 2, at[1], at[2]), (0, 90, 0), **kw)
    return model.cylinder(r, length, mat, (at[0], at[1] - length / 2, at[2]), (-90, 0, 0), **kw)


def _ring(r, tube, mat, at, n=28, sides=8):
    pts = [(at[0] + math.cos(a) * r, at[1] + math.sin(a) * r, at[2]) for a in np.linspace(0, 2 * math.pi, n, endpoint=False)]
    return model.tube(pts + pts[:1], tube, mat, sides=sides, per=0)


def _wheel(r, tube, spokes, mat, at, rot=0.0, hub=0.045):
    """A hand wheel lying flat: rim, hub and spokes."""
    parts = [_ring(r, tube, mat, at), model.cylinder(hub, tube * 3.2, mat, (at[0], at[1], at[2] - tube * 1.1), segments=14)]
    for k in range(spokes):
        a = rot + k * 2 * math.pi / spokes
        parts.append(model.box((r, tube * 1.3, tube * 1.2), mat, (at[0] + math.cos(a) * r / 2, at[1] + math.sin(a) * r / 2, at[2] - tube * 0.5),
                               math.degrees(a), 0.002, 1))
    return parts


def _gauge(at, r, brass, face, rot=0.0, z=0.0):
    needle = model.box((r * 1.35, 0.006, 0.004), shade_mat('soot'), (at[0], at[1], z + 0.036), rot, 0.001, 1)
    return [model.cylinder(r, 0.032, brass, (at[0], at[1], z), segments=18),
            model.cylinder(r * 0.8, 0.006, face, (at[0], at[1], z + 0.03), segments=18, bevel=0.001), needle]


def shade_mat(kind):
    return {'soot': soot(), 'brass': mats.brass(wear=0.5, grime=0.5), 'chalk': mats.enamel(color='chalk', wear=0.6, grime=0.6)}[kind]


def _bolts(points, r=0.011, z=0.0, seed=0, color='steel'):
    return model.nails(points, mats.painted_steel(color=color, rust=0.5, fade=0.7, wear=0.5, grime=0.4, space='object'), r, z, abs(int(seed)))


def _ring_pts(r, n, z=0.0, phase=0.0):
    return [(math.cos(phase + 2 * math.pi * i / n) * r, math.sin(phase + 2 * math.pi * i / n) * r, z) for i in range(n)]


# -- cannery line ---------------------------------------------------------------------------------------------------------


def vat(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=2.0, height=1.6, **_):
    """Riveted steam vat on a concrete plinth: a round tank with a rim flange, a steam ring on brackets and a valve at the corner.
    variant 0 closed lid, 1 open with scummy brine and a paddle across it, 2 drained with a rust ring on the floor."""
    rng = np.random.default_rng(seed)
    v = variant % 3
    color = ('bottle', 'oxide', 'steel')[seed % 3]
    steel = mats.painted_steel(color=color, rust=0.35 + 0.1 * v, fade=0.5, wear=0.55, grime=0.5, wet=0.2, seed=seed % 4)
    dark = mats.rusted_steel(clean=0.1, wear=0.3, grime=0.5, seed=seed % 3)
    plinth = mats.concrete(crack=0.7, stain=0.8, grime=0.7, wear=0.6, seed=seed % 5)
    brass = mats.brass(wear=0.5, grime=0.6)
    parts = [model.box((1.92, 1.92, 0.12), plinth, (0, 0, 0), bevel=0.03)]
    top = 1.45
    prof = [(0, 0.12), (0.8, 0.12), (0.82, 0.18), (0.8, 0.22), (0.8, top - 0.08), (0.83, top - 0.06), (0.83, top - 0.02), (0.8, top - 0.01),
            (0.87, top + 0.01), (0.88, top + 0.04), (0.84, top + 0.06), (0.74, top + 0.06)]
    if v == 0:
        prof += [(0, top + 0.06)]
    else:
        prof += [(0.72, top + 0.03), (0.72, 0.32), (0, 0.32)]
    parts.append(model.lathe(prof, steel, (0, 0, 0), 0, segments=56, smooth=40))
    for a in np.linspace(0, 2 * math.pi, 5, endpoint=False) + rng.uniform(0, 1):          # lugs the plinth bolts to
        parts.append(model.box((0.14, 0.1, 0.05), dark, (math.cos(a) * 0.85, math.sin(a) * 0.85, 0.12), math.degrees(a), 0.008, 1))
    n = 36
    parts.append(_bolts(_ring_pts(0.82, n, top + 0.063, rng.uniform(0, 1)), 0.017, seed=seed))
    if v == 0:                                                                                # dome lid, hatch, vent
        lid = [(0, top + 0.06), (0.86, top + 0.06), (0.88, top + 0.09), (0.84, top + 0.14), (0.62, top + 0.22), (0.3, top + 0.27), (0, top + 0.28)]
        parts.append(model.lathe(lid, steel, (0, 0, 0), 0, segments=56, smooth=40))
        for k in range(8):                                                                    # lid plates, bolted and seamed along the dome
            a = k * math.pi / 4 + 0.2
            seam = [(math.cos(a) * r, math.sin(a) * r, top + 0.06 + (0.22 - 0.06) * (1 - (r / 0.86) ** 2) ** 0.7 + 0.012) for r in np.linspace(0.12, 0.84, 9)]
            parts.append(model.tube(seam, 0.011, dark, sides=5, per=0))
            parts.append(_bolts([(p[0], p[1], p[2]) for p in seam[2::2]], 0.014, seed=seed + k))
        parts.append(_ring(0.3, 0.016, dark, (0, 0, top + 0.268), n=24, sides=6))
        parts.append(model.box((0.42, 0.34, 0.07), steel, (0.28, 0.18, top + 0.23), 14, 0.012))
        parts.append(model.tube([(0.1, 0.18, top + 0.3), (0.1, 0.18, top + 0.36), (0.46, 0.18, top + 0.36), (0.46, 0.18, top + 0.3)], 0.014, dark, per=0))
        parts.append(model.cylinder(0.065, 0.3, dark, (-0.38, -0.3, top + 0.2), segments=16))
        parts.append(model.cylinder(0.1, 0.02, dark, (-0.38, -0.3, top + 0.5), segments=16))
        for s in (-1, 1):
            parts.append(model.box((0.08, 0.06, 0.05), dark, (0.62, 0.18 + s * 0.14, top + 0.17), 14, 0.008, 1))
    elif v == 1:                                                                              # brine, a paddle left across it
        parts.append(model.cylinder(0.72, 0.01, brine(seed % 3), (0, 0, 1.12), segments=48, bevel=0.002))
        wood = mats.worn_wood(wear=0.7, grime=0.7, wet=0.5, seed=seed % 4)
        shaft_a = math.radians(rng.uniform(20, 70))
        c, s = math.cos(shaft_a), math.sin(shaft_a)
        parts.append(model.box((1.9, 0.07, 0.07), wood, (0, 0, top + 0.1), math.degrees(shaft_a), 0.015))
        for t in (-0.55, 0.55):                                                                # the blades lie in the brine
            parts.append(model.box((0.5, 0.2, 0.025), wood, (c * t * 0.85, s * t * 0.85, 1.13), math.degrees(shaft_a) + 90, 0.01))
        parts.append(model.box((0.12, 0.12, 0.2), dark, (c * 0.9, s * 0.9, top + 0.05), math.degrees(shaft_a), 0.01))
        parts.append(model.cylinder(0.08, 0.04, brass, (c * 0.9, s * 0.9, top + 0.25), segments=16))
        for a in (0.3, 1.8, 3.4):                                                              # a few things floating in it
            r = rng.uniform(0.2, 0.55)
            parts.append(model.box((0.12, 0.05, 0.012), wood, (math.cos(a) * r, math.sin(a) * r, 1.125), math.degrees(a * 3), 0.003, 1))
    else:
        parts.append(model.cylinder(0.71, 0.012, vat_floor(seed % 3), (0, 0, 0.3), segments=48, bevel=0.002))
        parts.append(model.cylinder(0.09, 0.03, brass, (0.0, 0.0, 0.31), segments=14))
        parts += _wheel(0.07, 0.012, 3, dark, (0, 0, 0.36), rng.uniform(0, 3))
        for _ in range(3):                                                                    # flakes and a bone-dry fish
            a, r = rng.uniform(0, 6.28), rng.uniform(0.25, 0.6)
            parts.append(model.box((rng.uniform(0.04, 0.12), rng.uniform(0.03, 0.06), 0.008), dark, (math.cos(a) * r, math.sin(a) * r, 0.31),
                                   rng.uniform(0, 180), 0.002, 1))
    # steam ring on brackets round the outside, and the feed running to the corner valve
    ring_r, ring_z = 0.93, top - 0.12
    parts.append(_ring(ring_r, 0.028, dark, (0, 0, ring_z), n=40, sides=8))
    for a in np.linspace(0, 2 * math.pi, 4, endpoint=False) + 0.7:
        parts.append(model.box((0.1, 0.05, 0.04), steel, (math.cos(a) * 0.87, math.sin(a) * 0.87, ring_z - 0.03), math.degrees(a), 0.006, 1))
    fa = math.radians(45)
    corner = (0.84, 0.84)
    parts.append(model.tube([(math.cos(fa) * ring_r, math.sin(fa) * ring_r, ring_z), (*corner, ring_z), (*corner, 0.7), (*corner, 0.14)], 0.032, dark,
                            per=0))
    parts.append(model.cylinder(0.055, 0.12, brass, (*corner, 0.62), segments=14))
    parts += _wheel(0.085, 0.011, 4, mats.painted_steel(color='oxide', rust=0.3, fade=0.5, wear=0.7, grime=0.5), (*corner, 0.78), rng.uniform(0, 1.5))
    return _out(parts, at, rot)


def boiler(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=1.7, **_):
    """Horizontal fire-tube boiler in a brick setting: canvas lagging in steel bands, steam dome with gauge and lever valve, a
    flue stack at the smokebox end and the firebox hood at the other, lagged steam main running out west."""
    rng = np.random.default_rng(seed)
    lag = mats.canvas(color='webbing', wear=0.5, grime=0.7, wet=0.25, seed=seed % 3)
    band = mats.painted_steel(color='steel', rust=0.7, fade=0.6, wear=0.6, grime=0.5, seed=seed % 3)
    paint = mats.painted_steel(color=('bottle', 'oxide')[variant % 2], rust=0.4, fade=0.5, wear=0.6, grime=0.5, seed=seed % 3)
    dark = mats.rusted_steel(clean=0.1, wear=0.3, grime=0.5)
    brick = mats.brick(coursed=True, wear=0.5, grime=0.6, seed=seed % 3, space='world')
    brass = mats.brass(wear=0.5, grime=0.6)
    face = mats.enamel(color='chalk', wear=0.6, grime=0.7)
    zc, R = 0.78, 0.36
    parts = [model.box((1.92, 0.9, 0.3), brick, (0, 0, 0), bevel=0.02)]
    for x in (-0.55, 0.45):                                                                     # brick cradles
        parts.append(model.box((0.3, 0.7, 0.2), brick, (x, 0, 0.3), bevel=0.02))
    parts.append(_cyl(R, 1.5, lag, (-0.1, 0, zc), segments=36))
    for x in np.linspace(-0.78, 0.55, 7) + rng.normal(0, 0.01, 7):                                 # lagging bands
        parts.append(_cyl(R + 0.012, 0.034, band, (x, 0, zc), segments=36, bevel=0.004))
    parts.append(_cyl(R + 0.03, 0.05, paint, (0.68, 0, zc), segments=36))                       # front plate
    parts.append(_cyl(R + 0.03, 0.05, paint, (-0.88, 0, zc), segments=36))                      # smokebox
    parts.append(_cyl(R * 0.82, 0.12, dark, (-0.95, 0, zc), segments=32))
    parts.append(model.box((0.5, 0.74, 0.5), paint, (0.82, 0, 0.5), bevel=0.02))                 # firebox hood, a door each side of the top plate
    parts.append(model.box((0.2, 0.5, 0.03), dark, (0.88, 0, 0.995), bevel=0.006, rot=0))
    for s in (-1, 1):
        parts.append(model.box((0.08, 0.05, 0.05), dark, (0.62, s * 0.3, 0.98), 0, 0.008, 1))
    parts.append(model.cylinder(0.2, 0.2, paint, (-0.12, 0, zc + R - 0.02), segments=28))              # steam dome
    parts.append(model.lathe([(0, 0), (0.21, 0), (0.2, 0.03), (0.1, 0.12), (0, 0.14)], paint, (-0.12, 0, zc + R + 0.16), 0, segments=28))
    parts.append(_bolts([(-0.12 + p[0], p[1], zc + R + 0.005) for p in _ring_pts(0.205, 14)], 0.011))
    parts.append(model.cylinder(0.045, 0.14, brass, (-0.12, 0, zc + R + 0.28), segments=14))        # safety valve with a lever and a weight
    parts.append(model.box((0.5, 0.03, 0.02), dark, (-0.12 + 0.22, 0, zc + R + 0.4), 0, 0.004, 1))
    parts.append(model.cylinder(0.05, 0.06, dark, (-0.12 + 0.43, 0, zc + R + 0.34), segments=12))
    parts += _gauge((0.12, -0.14), 0.07, brass, face, rng.uniform(-2.5, 0.5), z=zc + R)
    parts += _gauge((0.28, 0.16), 0.045, brass, face, rng.uniform(0.5, 3), z=zc + R)
    parts.append(model.tube([(0.1, -0.14, zc + R + 0.03), (0.08, -0.04, zc + R + 0.05), (-0.06, -0.01, zc + R + 0.05)], 0.008, brass, per=0, sides=6))
    for s in (1,):                                                                               # water gauge glass beside the hood
        parts.append(model.cylinder(0.028, 0.28, mats.glass(dirt=0.7), (0.62, s * 0.34, 0.74), segments=10))
        parts.append(model.cylinder(0.045, 0.04, brass, (0.62, s * 0.34, 1.02), segments=10))
    parts.append(model.cylinder(0.12, 0.8, dark, (-0.92, 0.13, 0.88), segments=24))                 # the flue stack, rain-cap on top
    parts.append(model.lathe([(0, 0), (0.17, 0), (0.14, 0.04), (0.05, 0.08), (0, 0.08)], dark, (-0.92, 0.13, 1.66), 0, segments=24))
    parts.append(model.tube([(-0.95, -0.1, zc + 0.18), (-0.99, -0.22, zc + 0.3), (-0.8, -0.32, zc + 0.37), (-0.2, -0.38, zc + 0.3)], 0.04, lag, per=0, sides=10))
    parts.append(model.tube([(-0.5, 0.0, zc + R + 0.01), (-0.55, 0.14, zc + R + 0.14), (-0.98, 0.2, 1.1)], 0.045, lag, per=8, sides=10))  # steam main west
    for x, y, z in ((-0.73, 0.175, 1.0), (-0.9, 0.195, 1.08)):
        parts.append(model.cylinder(0.052, 0.03, band, (x, y, z), segments=10))
    parts.append(model.cylinder(0.075, 0.04, dark, (-0.98, 0.2, 1.1), (0, -90, 0), segments=14))        # flange where it leaves
    parts.append(_bolts([(-0.985, 0.2 + math.cos(a) * 0.06, 1.1 + math.sin(a) * 0.06) for a in np.linspace(0, 6.28, 6, endpoint=False)], 0.01))
    return _out(parts, at, rot)


def chimney(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=2.0, height=5.0, **_):
    """Square brick stack seen from above: the battered faces step in towards a corbelled cap round a soot-black flue; iron bands
    stand out as rings, a ladder runs up one face, the north-east corner of the cap has fallen and bricks lie round the foot."""
    rng = np.random.default_rng(seed)
    brick = _mat('stack_brick', _stack_brick, wear=0.3, grime=0.6, wet=0.2, seed=2, space='object')
    iron = mats.painted_steel(color='steel', rust=0.85, fade=0.7, wear=0.5, grime=0.6, seed=3)
    foot = mats.concrete(crack=0.8, stain=0.8, grime=0.8, wear=0.7, seed=4)
    bricks = mats.brick(coursed=False, wear=0.5, grime=0.5, seed=seed % 3)
    parts = [model.box((2.0, 2.0, 0.34), foot, (0, 0, 0), bevel=0.03)]
    base, topw, z0, z1 = 1.84, 1.14, 0.34, 4.55
    n = 22                                                                                         # a stepped batter, so every step shows from above
    zs = np.linspace(z0, z1, n + 1)
    for i in range(n):
        s = base + (topw - base) * (i + 0.5) / n
        parts.append(model.box((s, s, zs[i + 1] - zs[i] + 0.002), brick, (0, 0, zs[i]), 0, 0.006, 1))
    ss = lambda z: base + (topw - base) * (z - z0) / (z1 - z0)                                      # noqa: E731
    for z in (0.9, 1.9, 2.9, 3.8, 4.3):                                                             # iron bands, with a lug at the corners
        s = ss(z) + 0.07
        parts.append(model.box((s, s, 0.05), iron, (0, 0, z), 0, 0.01))
        for sx in (-1, 1):
            for sy in (-1, 1):
                parts.append(model.box((0.1, 0.1, 0.08), iron, (sx * s / 2, sy * s / 2, z - 0.015), 0, 0.012, 1))
    for size, hh, z in ((1.5, 0.08, 4.56), (1.36, 0.1, 4.64)):                                      # corbelled cap
        parts.append(model.box((size, size, hh), brick, (0, 0, z), 0, 0.012))
    top, mouth = 4.88, 0.68
    parts.append(model.box((mouth + 0.12, mouth + 0.12, 0.05), soot(), (0, 0, 4.2), 0, 0.0, 1))
    parts.append(model.box((mouth, mouth, 0.02), soot(), (0, 0, 4.4), 0, 0.0, 1))
    # the top course has lost its north-east corner: four strips round the flue, two of them short, and the bricks that came down
    m2 = mouth / 2
    parts.append(model.box((1.26, 0.63 - m2, 0.12), brick, (0, -(0.63 + m2) / 2, 4.76), 0, 0.012))
    parts.append(model.box((0.63 - m2, 2 * m2, 0.12), brick, (-(0.63 + m2) / 2, 0, 4.76), 0, 0.012))
    parts.append(model.box(((0.1 + 0.63), 0.63 - m2, 0.12), brick, (-0.265, (0.63 + m2) / 2, 4.76), 0, 0.012))
    parts.append(model.box((0.63 - m2, 0.1 + m2, 0.12), brick, ((0.63 + m2) / 2, (0.1 - m2) / 2, 4.76), 0, 0.012))
    for sx, sy in ((-1, -1), (1, -1), (-1, 1)):                                                      # a lining course just inside the flue
        parts.append(model.box((0.1, 0.1, 0.03), soot(), (sx * (m2 + 0.02), sy * (m2 + 0.02), 4.85), 45, 0.004, 1))
    for k in range(5):                                                                                # loose on the corbel below
        parts.append(model.box((0.215, 0.1, 0.065), bricks, (0.38 + rng.uniform(0, 0.2), 0.3 + rng.uniform(0, 0.3), 4.74 + 0.0),
                               rng.uniform(0, 180), 0.007, 1))
    for k in range(16):                                                                               # and on the ground round the foot
        a = rng.uniform(0, 2 * math.pi)
        r = rng.uniform(1.12, 1.7)
        x, y = math.cos(a) * r, math.sin(a) * r
        if max(abs(x), abs(y)) > 1.02:
            parts.append(model.box((0.215, 0.1, 0.065), bricks, (x, y, 0.0), rng.uniform(0, 180), 0.007, 1))
    for k in range(4):                                                                                # half bricks on the footing
        parts.append(model.box((0.12, 0.1, 0.065), bricks, (rng.uniform(-0.9, 0.9), rng.choice([-0.96, 0.96]), 0.34), rng.uniform(0, 180), 0.007, 1))
    # ladder up the south face: two rails and rungs, following the batter
    for sx in (-0.2, 0.2):
        pts = [(sx, -(ss(z) / 2 + 0.05), z) for z in (0.34, 4.5)]
        parts.append(model.tube(pts, 0.015, iron, sides=6, per=0))
    for z in np.arange(0.6, 4.5, 0.32):
        parts.append(model.box((0.42, 0.03, 0.025), iron, (0, -(ss(z) / 2 + 0.06), z), 0, 0.004, 1))
    parts.append(model.tube([(-0.55, 0.55, 4.9), (-0.55, 0.55, 5.35)], 0.012, mats.brass(wear=0.7, grime=0.8), sides=6, per=0))
    return _out(parts, at, rot)


def _stack_brick(g):
    """Soot-streaked brick for the stack: seen on the faces' slope from above, so colour and streaks matter, not courses."""
    base = g.rand((g.p.z / 0.075).floor())
    n, s = g.noise(g.p, 4, 5), g.noise(g.p * (14.0, 14.0, 0.7), 1.0, 4, 0.6)
    c = g.mix(shade(PAL['oxide'], 0.55), shade(PAL['oxide'], 1.0), base * 0.6 + n * 0.4)
    c = g.mix(c, shade(PAL['soot'], 1.3), g.step(s, 0.5, 0.9) * 0.55 * g.step(g.p.z, 1.0, 4.5))      # soot runs down from the top
    c = g.mix(c, shade(PAL['chalk'], 0.55), g.step(g.noise(g.p, 3, 5), 0.62, 0.9) * 0.45)            # salts and guano
    return Surf(c, n * 0.01, 0.12)



# -- fish, tins and what the line makes of them ------------------------------------------------------------------------------------------


def _fish(length, mat, at, rot, rng, eye=True, fat=1.0):
    """A mackerel lying on its side along x: a loft with a fan tail, in its own group so the skin keeps its own axes."""
    u = np.linspace(0, 1, 10)
    depth = np.array([0.30, 0.72, 0.98, 1.0, 0.82, 0.55, 0.32, 0.2, 0.27, 0.62]) * length * 0.11 * fat
    thick = depth * np.array([0.8, 0.85, 0.9, 0.9, 0.85, 0.8, 0.7, 0.6, 0.35, 0.2])
    path = [(length * (t - 0.5), 0, 0) for t in u]
    body = model.loft(path, np.column_stack([thick, depth]), mat, sides=10, smooth=60, name='fish')
    parts = [body]
    if eye:
        parts.append(model.cylinder(0.008, 0.006, shade_mat('soot'), (-length * 0.4, depth[1] * 0.35, thick[1] * 0.88), segments=8, bevel=0.002))
    return model.group(parts, (at[0], at[1], at[2]), (rng.uniform(-6, 6), rng.uniform(-6, 6), rot), name='fish')


def _bundle(length, mat, at, rot, rng, r=0.085):
    """A fish wrapped in muslin and tied at both ends, lying along its own x."""
    u = np.linspace(0, 1, 9)
    rad = np.array([0.18, 0.7, 0.95, 1.0, 1.0, 0.96, 0.85, 0.55, 0.16]) * r
    path = [(length * (t - 0.5), 0, r * 0.9) for t in u]
    body = model.loft(path, np.column_stack([rad, rad * 0.9]), mat, sides=10, smooth=60, name='bundle')
    return model.group([body], at, (rng.uniform(-4, 4), rng.uniform(-4, 4), rot), name='bundle')


def _tin_obj(mat, lying=False, segments=14):
    p = [(0, 0), (0.036, 0), (0.04, 0.004), (0.04, 0.092), (0.043, 0.094), (0.043, 0.1), (0.036, 0.102), (0.034, 0.096), (0, 0.096)]
    if lying:
        return model.lathe(p, mat, (0, 0.048, 0.043), (90, 0, 0), segments=segments)
    return model.lathe(p, mat, (0, 0, 0), 0, segments=segments)


def _tins(points, seed, lying=False, tilt=0.0, spin=360):
    return model.scatter([_tin_obj(tinplate(seed % 3), lying) for _ in range(2)], points, seed, (0.97, 1.03), spin, tilt, name='tins', smooth=40)


def _hose_coil(at, mat, turns=3, r0=0.12, tube=0.022):
    out = []
    for k in range(turns):
        out.append(_ring(r0 + k * tube * 1.9, tube, mat, (at[0], at[1], at[2] + tube), n=24, sides=7))
    return out


def gutting_table(at=(0, 0), rot=0, seed=0, variant=0, w=5.0, h=1.0, height=0.9, **_):
    """Long gutting table: a zinc top in a timber lip with a gutter along the south edge and a drain hole, chopping boards, knives,
    a platform scale and a hose. variant 1 is the table after the walk-out: trays overturned, an apron balled up."""
    rng = np.random.default_rng(seed)
    v = variant % 2
    zinc = mats.galvanised(rust=0.25, wear=0.45, grime=0.75, wet=0.55, seed=seed % 4)
    wood = mats.planks(board=None, wear=0.5, grime=0.7, wet=0.5, seed=seed % 4)
    board_m = slat_wood(seed % 3)
    dark = mats.rusted_steel(clean=0.1, wear=0.3, grime=0.6, wet=0.4)
    steel = mats.painted_steel(color='steel', rust=0.5, fade=0.6, wear=0.5, grime=0.5, seed=seed % 3)
    knife = mats.gunmetal(wear=0.6, grime=0.3)
    brass = mats.brass(wear=0.6, grime=0.7)
    L, W, tz = 4.9, 0.9, 0.82
    parts = [model.box((L, W, 0.05), wood, (0, 0, tz), bevel=0.012)]
    gy = -0.28                                                                                      # gutter centreline
    parts.append(model.box((L - 0.1, 0.5 - 0.0, 0.012), zinc, (0, 0.12, tz + 0.05), bevel=0.004))   # sheet north of the gutter
    parts.append(model.box((L - 0.1, 0.12, 0.012), zinc, (0, -0.36, tz + 0.05), bevel=0.004))       # and the narrow one south
    parts.append(model.box((L - 0.1, 0.11, 0.004), mats.rusted_steel(clean=0.0, wear=0.1, grime=1.0, wet=1.0, seed=3), (0, gy + 0.03, tz + 0.052), bevel=0.0, segments=1))   # the gutter floor, below both
    parts.append(model.cylinder(0.035, 0.01, soot(), (2.2, gy + 0.03, tz + 0.052), segments=14, bevel=0.001))   # drain hole
    for sy, ly in ((0.45, 0.04), (-0.45, 0.04)):
        parts.append(model.box((L, ly, 0.075), wood, (0, sy - math.copysign(ly / 2, sy) + math.copysign(0.0, sy), tz + 0.05), bevel=0.008))
    for sx in (-1, 1):
        parts.append(model.box((0.04, W, 0.075), wood, (sx * (L / 2 - 0.02), 0, tz + 0.05), bevel=0.008))
    parts.append(_bolts([(x, 0.4, tz + 0.126) for x in np.linspace(-2.3, 2.3, 24)], 0.007, seed=seed))
    z0 = tz + 0.062
    # chopping boards and what is on them
    loose = []
    xs = [-1.7, -0.45, 0.95, 1.85]
    for i, x in enumerate(xs):
        a = rng.uniform(-10, 10)
        if v == 1 and i == 1:
            continue
        parts.append(model.box((0.55, 0.32, 0.035), board_m, (x, 0.14, z0), a, 0.008))
        for _ in range(7):                                                                              # knife cuts
            cx, cy = x + rng.uniform(-0.22, 0.22), 0.14 + rng.uniform(-0.12, 0.12)
            parts.append(model.box((rng.uniform(0.06, 0.16), 0.004, 0.004), mats.worn_wood(wear=0.2, grime=1.0), (cx, cy, z0 + 0.034), rng.uniform(0, 180),
                                   0.001, 1))
        if v == 0 or i != 1:
            loose.append(_fish(rng.uniform(0.25, 0.33), fish_skin(seed % 3), (x + rng.uniform(-0.1, 0.1), 0.14 + rng.uniform(-0.05, 0.05), z0 + 0.035 + 0.03),
                               rng.uniform(-25, 25), rng))
    glit = mats.galvanised(rust=0.0, wear=0.0, grime=0.1, wet=0.8, seed=5)
    gp = np.array([(rng.uniform(-2.3, 2.3), rng.uniform(-0.3, 0.38), z0 - 0.002) for _ in range(180)])
    parts.append(model.scatter([model.cylinder(0.008, 0.002, glit, (0, 0, 0), segments=6, bevel=0.0005)], gp, seed, (0.6, 1.3), 360, 0, name='scales'))
    for k in range(3 if v == 0 else 1):                                                                  # fish lying straight on the zinc
        loose.append(_fish(rng.uniform(0.22, 0.3), fish_skin((seed + k) % 3), (rng.uniform(-2.2, 2.2), rng.uniform(-0.12, 0.1), z0 + 0.03), rng.uniform(0, 360), rng))
    for k in range(4):                                                                                   # knives
        kx, ky = rng.uniform(-2.2, 2.2), rng.uniform(-0.05, 0.4)
        ka = rng.uniform(0, 360)
        parts.append(model.box((0.2, 0.028, 0.004), knife, (kx, ky, z0 + 0.0), ka, 0.001, 1))
        c, s = math.cos(math.radians(ka)), math.sin(math.radians(ka))
        parts.append(model.box((0.11, 0.024, 0.022), board_m, (kx - c * 0.155, ky - s * 0.155, z0), ka, 0.006, 1))
    # platform scale near the east end, a pail and the hose at the west
    parts.append(model.box((0.34, 0.24, 0.045), steel, (1.35, 0.12, z0), 4, 0.012))
    parts.append(model.cylinder(0.11, 0.025, brass, (1.32, 0.11, z0 + 0.045), segments=22))
    parts.append(model.box((0.05, 0.05, 0.2), steel, (1.5, 0.26, z0 + 0.04), 4, 0.008))
    parts += _gauge((1.5, 0.275), 0.065, brass, shade_mat('chalk'), rng.uniform(-2, 1), z=z0 + 0.24)
    parts.append(model.lathe([(0, 0), (0.12, 0), (0.14, 0.26), (0.145, 0.27), (0.13, 0.27), (0.12, 0.25), (0, 0.04)], zinc, (2.0, 0.1, z0), 0, segments=24))
    parts += _hose_coil((-2.3, 0.15, z0), mats.rubber(wear=0.5, grime=0.7, wet=0.4, seed=1))
    parts.append(model.tube([(-2.05, 0.15, z0 + 0.02), (-1.9, 0.0, z0 + 0.02), (-1.95, -0.2, z0 + 0.015)], 0.018, mats.rubber(wear=0.5, grime=0.7, wet=0.4, seed=1), per=6, sides=7))
    parts.append(model.tube([(-2.35, 0.42, z0), (-2.35, 0.42, z0 + 0.22), (-2.28, 0.34, z0 + 0.26), (-2.2, 0.28, z0 + 0.22)], 0.02, brass, per=6, sides=7))
    if v == 0:
        for t in range(3):                                                                               # fish heads and offal in the gutter
            parts.append(model.box((rng.uniform(0.05, 0.09), 0.035, 0.03), mats.skin(color='skin', wet=0.6, grime=0.4, seed=t), (rng.uniform(-1.5, 1.8), gy + 0.03, z0 - 0.003),
                                   rng.uniform(0, 180), 0.01, 1))
    else:
        tray = mats.galvanised(rust=0.35, wear=0.6, grime=0.7, wet=0.4, seed=1)
        for x, y, tilt, a in ((-0.6, 0.15, (0, 0, 0), 15), (0.2, 0.1, (0, 15, 0), 80), (2.1, 0.18, (0, 0, 0), -30)):
            parts.append(model.box((0.52, 0.36, 0.02), tray, (x, y, z0), (tilt[0], tilt[1], a), 0.006, 1))
        for k in range(2):                                                                               # one lies the right way up, its rim all round
            x, y = -0.1 + 1.35 * k, -0.08 + 0.1 * k
            for sx, sy, lx, ly in ((0, 0.18, 0.5, 0.012), (0, -0.18, 0.5, 0.012), (0.25, 0, 0.012, 0.36), (-0.25, 0, 0.012, 0.36)):
                parts.append(model.box((lx, ly, 0.05), tray, (x + sx, y + sy, z0 + 0.0), 0, 0.004, 1))
            parts.append(model.box((0.49, 0.35, 0.004), tray, (x, y, z0), 0, 0.001, 1))
        apron = model.drape((0.8, 0.7), lambda x, y: 0.09 * np.exp(-((x / 0.22) ** 2 + (y / 0.25) ** 2)), apron_mat(2),
                            folds=0.03, scale=4.0, res=50, seed=seed, corner=0.2, at=(-1.2, 0.0, z0 + 0.0), rot=20)
        parts.append(apron)
        for k in range(2):
            parts.append(model.tube([(-1.5 + k * 0.1, 0.1, z0 + 0.01), (-1.7, -0.2 + k * 0.2, z0 + 0.012), (-1.6, -0.4, z0 + 0.01)], 0.006,
                                    mats.webbing(wear=0.4, grime=0.8), per=6, sides=5))
    return _out(parts, at, rot, loose)


def conveyor(at=(0, 0), rot=0, seed=0, variant=0, w=6.0, h=1.0, height=0.9, **_):
    """Slat conveyor: timber and rubber slats on chains between steel rails, tins still standing in two lines, a torn gap where the
    slats hang into the rollers, a jam of tins at the drive end, and the drive housing with its hand wheel."""
    rng = np.random.default_rng(seed)
    steel = mats.painted_steel(color='bottle', rust=0.5, fade=0.6, wear=0.55, grime=0.6, seed=seed % 3)
    dark = mats.rusted_steel(clean=0.1, wear=0.3, grime=0.6)
    chain = mats.rusted_steel(clean=0.3, wear=0.2, grime=0.7, wet=0.3)
    wood = slat_wood(seed % 3)
    rubber = mats.rubber(wear=0.4, grime=0.8, wet=0.3, seed=seed % 3)
    brass = mats.brass(wear=0.6, grime=0.7)
    zb = 0.82
    parts = []
    for sy in (-0.395, 0.395):
        parts.append(model.box((5.9, 0.07, 0.11), steel, (0, sy, 0.7), bevel=0.012))
        parts.append(model.box((5.9, 0.03, 0.03), dark, (0, sy * 0.88, 0.68), bevel=0.004))
        for x in np.linspace(-2.75, 2.75, 5):
            parts.append(model.box((0.06, 0.06, 0.7), steel, (x, sy, 0.0), bevel=0.01))
            parts.append(model.box((0.18, 0.18, 0.02), dark, (x, sy * 1.05, 0.0), bevel=0.006))
            parts.append(_bolts([(x + dx, sy * 1.05 + dy, 0.02) for dx in (-0.06, 0.06) for dy in (-0.06, 0.06)], 0.012, seed=int(x * 7)))
    for x in np.linspace(-2.7, 2.7, 17):                                                                # return rollers under the belt
        parts.append(_cyl(0.03, 0.76, dark, (x, 0, 0.68), 'y', segments=12, bevel=0.004))
    for sy in (-0.35, 0.35):                                                                             # the chains the slats ride on
        pts = [(x, sy, zb - 0.015) for x in np.linspace(-2.9, 2.9, 60)]
        parts.append(model.tube(pts, 0.011, chain, sides=5, per=0))
    tear = (0.55, 1.35)                                                                                  # slats gone here, mostly on the south half
    slats, k = [], 0
    for x in np.arange(-2.88, 2.88, 0.078):
        gone_all = tear[0] < x < tear[1] and rng.random() < 0.6
        if gone_all:
            continue
        slats.append((x, -0.0))
    slat_objs = []
    for mat in (wood, rubber):
        o = model.box((0.065, 0.68, 0.016), mat, (0, 0, 0), 0, 0.003, 1)
        slat_objs.append(o)
    pts = np.array([(x, 0, zb - 0.008) for x, _ in slats])
    belt = model.scatter(slat_objs, pts, seed, (1.0, 1.0), 1.4, 0, name='slats', smooth=40)
    parts.append(belt)
    for x in (0.6, 0.76, 1.3):                                                                           # slats left hanging into the gap
        parts.append(model.box((0.065, 0.3, 0.016), wood, (x, -0.2 + rng.normal(0, 0.04), zb - 0.08), (0, rng.uniform(-35, -10) * (1 if x < 1 else -1), 0), 0.003, 1))
    parts.append(model.box((0.4, 0.2, 0.01), rubber, (0.9, 0.14, zb - 0.06), 12, 0.003, 1))              # torn belt backing
    # tins on the belt: two lines, gaps, some down, a jam at the drive end
    pts, fallen = [], []
    for lane in (-0.17, 0.17):
        x = -2.7
        while x < 1.9:
            x += rng.uniform(0.2, 0.55)
            if tear[0] - 0.1 < x < tear[1] + 0.1:
                x = tear[1] + 0.1
            if rng.random() < 0.15:
                fallen.append((x, lane + rng.normal(0, 0.03), zb + 0.008 + 0.0))
            else:
                pts.append((x, lane + rng.normal(0, 0.025), zb + 0.008))
    for i in range(9):                                                                                    # the jam
        pts.append((2.15 + (i % 3) * 0.1 + rng.normal(0, 0.012), -0.2 + (i // 3) * 0.19 + rng.normal(0, 0.02) + 0.17 * 0, zb + 0.008))
    parts.append(_tins(np.array(pts), seed))
    parts.append(_tins(np.array(fallen).reshape(-1, 3) if fallen else np.zeros((0, 3)), seed + 1, lying=True))
    parts.append(model.box((0.3, 0.55, 0.02), mats.galvanised(rust=0.3, wear=0.6, grime=0.8, wet=0.4, seed=2), (2.45, 0.0, zb - 0.0), 0, 0.006))   # a tray the jam sits in
    # drive housing, hand wheel, idler drum and tensioners
    parts.append(model.box((0.5, 0.78, 0.36), steel, (2.72, 0, 0.5), bevel=0.02))
    parts.append(model.box((0.36, 0.52, 0.04), dark, (2.72, 0, 0.86), bevel=0.008))
    parts += _wheel(0.19, 0.016, 4, dark, (2.72, -0.05, 0.98), rng.uniform(0, 1.5))
    parts.append(model.cylinder(0.02, 0.08, brass, (2.72 + 0.17, -0.05 + 0.0, 0.99), segments=10))
    parts.append(model.cylinder(0.03, 0.2, dark, (2.72, -0.05, 0.86), segments=12))
    parts += _gauge((2.58, 0.24), 0.04, brass, shade_mat('chalk'), 0.5, z=0.86)
    parts.append(_cyl(0.075, 0.76, dark, (-2.97, 0, 0.78), 'y', segments=20, bevel=0.006))
    for sy in (-0.395, 0.395):
        parts.append(model.box((0.2, 0.05, 0.05), dark, (-2.9, sy, 0.76), bevel=0.008))
        parts.append(model.tube([(-3.0, sy, 0.78), (-3.12, sy, 0.78)], 0.012, dark, per=0, sides=6))
    return _out(parts, at, rot)


def _film(w, h, mat, seed, at=(0, 0), rot=0.0, rough=0.5, rise=0.008, res=26):
    """A thin patch lying on the floor with a ragged outline. It dips under the floor at its edge, so the outline is where the
    floor cuts it and the rim is as thin as the film."""
    def edge(x, y):
        return 1 - np.hypot(x / (w / 2), y / (h / 2)) + (fields.noise(x + at[0], y + at[1], 2.4, 4, seed) - 0.5) * rough

    return model.grid((w + 0.1, h + 0.1), lambda x, y: -0.004 + (rise + 0.004) * fields.smooth(edge(x, y), 0.0, 0.5), mat, res, (at[0], at[1], 0.0), rot,
                      smooth=70, inside=lambda x, y: edge(x, y) > -0.15)


def seaming_press(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=1.5, **_):
    """Cast-iron fly press for closing tins: a C-frame arm on a bed, a screw with its balled bar across the top, a tin under the die,
    a stool with the pile of lids, and black oil that has run down the column onto the floor."""
    rng = np.random.default_rng(seed)
    iron = mats.painted_steel(color='steel', rust=0.5, fade=0.7, wear=0.6, grime=0.9, wet=0.55, seed=seed % 3)
    rust = mats.rusted_steel(clean=0.15, wear=0.3, grime=0.7, wet=0.3)
    bright = mats.gunmetal(wear=0.7, grime=0.3)
    wood = mats.planks(board=None, wear=0.5, grime=0.8, wet=0.3, seed=2)
    tinp = tinplate(seed % 3)
    ax = 0.1                                                                                          # x of the screw
    parts = [model.box((1.05, 0.66, 0.12), iron, (-0.3, 0, 0), bevel=0.03)]
    parts.append(_bolts([(-0.3 + sx * 0.44, sy * 0.26, 0.12) for sx in (-1, 1) for sy in (-1, 1)], 0.03, seed=1, color='soot'))
    parts.append(model.box((0.34, 0.3, 1.0), iron, (-0.62, 0, 0.12), bevel=0.04))                       # column
    parts.append(model.box((1.04, 0.27, 0.2), iron, (-0.27, 0, 1.0), bevel=0.04))                       # arm
    parts.append(model.cylinder(0.14, 0.2, iron, (ax, 0, 1.0), segments=24))                            # boss at the end of the arm
    parts.append(model.cylinder(0.065, 0.3, bright, (ax, 0, 1.2), segments=16))                         # the screw
    ang = rng.uniform(25, 65)
    c, s_ = math.cos(math.radians(ang)), math.sin(math.radians(ang))
    parts.append(model.cylinder(0.09, 0.07, iron, (ax, 0, 1.4), segments=18))
    parts.append(model.box((1.15, 0.045, 0.045), iron, (ax, 0, 1.43), ang, 0.01))                       # the bar
    for sg in (-1, 1):
        parts.append(model.lathe([(0, 0), (0.07, 0.01), (0.085, 0.07), (0.07, 0.14), (0, 0.16)], iron,
                                 (ax + sg * 0.575 * c, sg * 0.575 * s_, 1.4), 0, segments=18))
    parts.append(model.cylinder(0.11, 0.035, bright, (ax, 0, 0.12), segments=22))                       # die and anvil
    parts.append(model.cylinder(0.065, 0.1, tinp, (ax, 0.0, 0.155), segments=18))                       # tin waiting to be closed
    parts.append(model.cylinder(0.075, 0.012, tinp, (ax, 0.0, 0.255), segments=18))
    parts.append(model.tube([(-0.62, -0.12, 0.4), (-0.74, -0.4, 0.3), (-0.55, -0.45, 0.04)], 0.02, rust, per=6, sides=6))
    parts.append(model.box((0.3, 0.08, 0.04), iron, (-0.55, -0.46, 0.0), 0, 0.01))                       # treadle on the floor
    parts.append(_film(0.9, 0.6, wet_film(0.45, 'soot', seed=1), seed, (0.0, -0.3), 10, rough=0.7))      # the oil
    parts.append(model.box((0.34, 0.34, 0.34), wood, (0.75, 0.12, 0.0), 12, 0.01))                       # the lid stool
    for k in range(18):                                                                                  # a pile of lids, each a little out of true
        parts.append(model.cylinder(0.052, 0.005, tinp, (0.75 + rng.normal(0, 0.007), 0.12 + rng.normal(0, 0.007), 0.34 + k * 0.0058), segments=16, bevel=0.001))
    pts = np.array([(0.5 + rng.uniform(0, 0.4), -0.4 + rng.uniform(-0.1, 0.1), 0.0) for _ in range(6)])
    parts.append(model.scatter([model.cylinder(0.052, 0.005, tinp, (0, 0, 0), segments=16, bevel=0.001)], pts, seed, (0.97, 1.03), 360, 3, name='lids'))
    return _out(parts, at, rot)


def _fish_box(size, wood, at, rot, rng, fill=None, ice_m=None, loose=None, sawn=None):
    """One slatted fish box (0.6 x 0.4 x 0.28) as parts. Only the top box of a stack is filled."""
    L, D, H = size
    c, s = math.cos(math.radians(rot)), math.sin(math.radians(rot))

    def T(x, y, z=0.0):
        return (at[0] + x * c - y * s, at[1] + x * s + y * c, at[2] + z)

    t = 0.022
    parts = [model.box((L - 0.02, D - 0.02, 0.02), wood, T(0, 0, 0.0), rot, 0.004, 1)]
    for sy in (-1, 1):
        parts.append(model.board(L, t, H, wood, int(rng.integers(1e6)), T(0, sy * (D / 2 - t / 2)), rot + rng.normal(0, 0.4), 0.003, 0.004))
    for sx in (-1, 1):
        parts.append(model.board(D - 2 * t, t, H - 0.02, wood, int(rng.integers(1e6)), T(sx * (L / 2 - t / 2), 0), rot + 90, 0.003, 0.004))
    for sx in (-1, 1):
        for sy in (-1, 1):
            parts.append(model.box((0.04, 0.04, H + 0.012), wood, T(sx * (L / 2 - 0.02), sy * (D / 2 - 0.02)), rot, 0.004, 1))
    for sy in (-1, 1):                                                                              # the handle slot's cleat on the ends
        parts.append(model.box((0.03, 0.14, 0.02), wood, T(sy * 0.0 + (L / 2 - 0.04) * sy, 0, H - 0.03), rot, 0.004, 1))
    if fill == 'ice':
        parts.append(model.box((L - 0.1, D - 0.1, 0.05), ice_m, T(0, 0, H - 0.17), rot, 0.02))
        pts = np.array([(at[0] + rng.uniform(-L / 2 + 0.07, L / 2 - 0.07), at[1] + rng.uniform(-D / 2 + 0.07, D / 2 - 0.07), at[2] + H - 0.12) for _ in range(9)])
        parts.append(model.scatter([model.pebble(0.03, ice_m, int(rng.integers(99)), 0.7) for _ in range(2)], pts, int(rng.integers(999)), (0.7, 1.2), 360, 5, name='chips'))
    elif fill == 'fish':
        parts.append(model.box((L - 0.1, D - 0.1, 0.03), ice_m, T(0, 0, H - 0.16), rot, 0.015))
        for i, (fx, fy) in enumerate(((-0.14, -0.1), (0.14, -0.1), (-0.14, 0.0), (0.14, 0.01), (-0.14, 0.1), (0.14, 0.11))):
            ang = rot + rng.normal(0, 7) + (180 if i % 2 else 0)
            x, y, z = T(fx + rng.normal(0, 0.015), fy + rng.normal(0, 0.01), H - 0.12)
            loose.append(_fish(0.25 + rng.uniform(-0.02, 0.03), sawn, (x, y, z), ang, rng, eye=False))
    elif fill == 'empty':
        parts.append(model.box((L - 0.1, D - 0.1, 0.012), ice_m, T(0, 0, 0.02), rot, 0.004, 1))                 # a scummy film of melt on the boards
    return parts


def fish_crates(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=1.2, **_):
    """Stacks of slatted fish boxes, 0.6 x 0.4 x 0.28, up to four high and a little out of true. The top boxes hold crushed ice, fish
    or just the melt; one slot is empty, with a few fish on the floor."""
    rng = np.random.default_rng(seed)
    cols, rows = max(1, int(w / 0.64)), max(1, int(h / 0.42))
    wood = mats.planks(board=None, wear=0.55, grime=0.65, wet=0.5, seed=seed % 4)
    iced = ice(seed % 3)
    skin = fish_skin(seed % 3)
    film = _mat('box_melt', lambda g: Surf(g.mix(shade(PAL['eel'], 0.7), shade(PAL['silt'], 0.6), g.noise(g.p, 8, 4)), 0.0, 0.9), space='object')
    slots = [(i, j) for j in range(rows) for i in range(cols)]
    empty = slots[int(rng.integers(len(slots)))] if len(slots) > 2 else None
    parts, loose = [], []
    for k, (i, j) in enumerate(slots):
        x = (i - (cols - 1) / 2) * 0.64 + rng.normal(0, 0.012)
        y = (j - (rows - 1) / 2) * 0.42 + rng.normal(0, 0.01)
        if (i, j) == empty:
            for _ in range(3):
                loose.append(_fish(0.24, skin, (x + rng.uniform(-0.2, 0.2), y + rng.uniform(-0.12, 0.12), 0.03), rng.uniform(0, 360), rng, eye=False))
            parts.append(_film(0.6, 0.36, wet_film(0.8, 'eel', 2), seed + k, (x, y), rng.uniform(0, 90), 0.6))
            continue
        n = int(rng.integers(1, 5))
        for lv in range(n):
            top = lv == n - 1
            fill = (None, 'ice', 'fish', 'empty')[1 + (variant + k + lv) % 3] if top else None
            parts += _fish_box((0.6, 0.4, 0.28), wood, (x + rng.normal(0, 0.012), y + rng.normal(0, 0.01), lv * 0.28), rng.normal(0, 2.0), rng, fill, iced if fill != 'empty' else film,
                               loose, skin)
    return _out(parts, at, rot, loose)


def _pallet(wood, rng, at, size=0.98):
    parts = []
    for x in (-0.43, 0.0, 0.43):
        parts.append(model.box((0.1, size, 0.09), wood, (at[0] + x, at[1], 0.0), 0, 0.006))
    for k in range(5):
        parts.append(model.box((size, 0.15, 0.022), wood, (at[0], at[1] - size / 2 + 0.085 + k * 0.2, 0.09), rng.normal(0, 0.5), 0.006))
    return parts


def tin_stack(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=2.2, **_):
    """Pallets of cartons of tins, strapped, up to 2 m. On each the side that took the weight has gone: the cartons stop at about
    half height, the top one torn open, and tins are all over the floor beyond it."""
    rng = np.random.default_rng(seed)
    n = max(1, round(w))
    wood = mats.planks(board=None, wear=0.6, grime=0.8, wet=0.3, seed=seed % 3)
    card = cardboard(0.85, seed % 4)
    strap = mats.painted_steel(color='steel', rust=0.8, fade=0.7, wear=0.5, grime=0.6, seed=2)
    parts = []
    lay_h, layers = 0.19, 10
    for i in range(n):
        px = (i - (n - 1) / 2) * 1.0
        parts += _pallet(wood, rng, (px, 0.0))
        choices = [(1, 0), (-1, 0), (0, 1), (0, -1)]
        if n == 2:
            choices = [(-1, 0), (0, 1), (0, -1)] if i == 0 else [(1, 0), (0, 1), (0, -1)]
        d = choices[int(rng.integers(len(choices)))]
        if n == 1:
            d = choices[(variant + seed) % 4]
        keep = int(rng.integers(3, 5))                                                              # layers left on the collapsed half

        def region(t0, t1, d=d, px=px):
            a, b = (t0, t1) if (d[0] + d[1]) > 0 else (-t1, -t0)
            return ((a + b) / 2 + px, 0.0, b - a, 0.93) if d[0] else (px, (a + b) / 2, 0.93, b - a)

        for lay in range(layers):
            z = 0.112 + lay * lay_h
            for half, (t0, t1), top_lay in (('far', (-0.465, 0.0), layers - 1), ('near', (0.0, 0.465), keep - 1)):
                if lay > top_lay:
                    continue
                cx, cy, sx, sy = region(t0, t1)
                j = rng.normal(0, 0.008, 2)
                parts.append(model.box((sx - 0.006, sy - 0.006, lay_h - 0.006 - (0.0 if lay < top_lay else 0.07)), card, (cx + j[0], cy + j[1], z), rng.normal(0, 0.7), 0.008))
        for half, (t0, t1), top_lay, keepfrac in (('far', (-0.45, -0.02), layers - 1, 0.97), ('near', (0.02, 0.45), keep - 1, 0.55)):
            cx, cy, sx, sy = region(t0, t1)
            zt = 0.112 + top_lay * lay_h + lay_h - 0.07
            pitch = 0.108
            xs = np.arange(-sx / 2 + 0.05, sx / 2 - 0.04, pitch)
            ys = np.arange(-sy / 2 + 0.05, sy / 2 - 0.04, pitch)
            pts = []
            for ri, yy in enumerate(ys):
                for xx in xs + (pitch / 2 if ri % 2 else 0):
                    if xx < sx / 2 - 0.045 and rng.random() < keepfrac:
                        pts.append((cx + xx + rng.normal(0, 0.003), cy + yy + rng.normal(0, 0.003), zt))
            if pts:
                parts.append(_tins(np.array(pts), seed + i * 7 + len(half), tilt=1.5))
        c_far = region(-0.465, 0.0)
        # the straps run over the top of the intact half and down its sides
        for off in (-0.18, 0.18):
            zt = 0.112 + layers * lay_h - 0.07 + 0.003
            if d[0]:
                parts.append(model.box((0.02, 0.95, 0.006), strap, (c_far[0] + off, 0.0, zt), 0, 0.002, 1))
            else:
                parts.append(model.box((0.95, 0.02, 0.006), strap, (px, c_far[1] + off, zt), 0, 0.002, 1))
        # spilled floor: tins and a couple of cartons that came down
        spill = []
        for _ in range(34):
            t = rng.uniform(0.52, 1.05)
            u = rng.uniform(-0.48, 0.48)
            spill.append((px + t * d[0] + u * d[1], t * d[1] + u * d[0], 0.0))
        stand = np.array(spill[:11])
        lie = np.array(spill[11:])
        parts.append(_tins(stand, seed + 31 + i))
        parts.append(_tins(lie, seed + 41 + i, lying=True, tilt=0))
        for k in range(2):
            t, u = 0.6 + 0.4 * k + rng.uniform(0, 0.1), rng.uniform(-0.3, 0.3)
            parts.append(model.box((0.42, 0.3, 0.17), card, (px + t * d[0] + u * d[1], t * d[1] + u * d[0], 0.0), (rng.uniform(-5, 5), rng.uniform(-5, 5), rng.uniform(0, 180)), 0.008))
    return _out(parts, at, rot)


def scattered_tins(at=(0, 0), rot=0, seed=0, variant=0, w=1.6, h=1.2, height=0.1, **_):
    """Tins that rolled when a carton went over: standing ones, lying ones, a crushed one, loose lids and a torn tray."""
    rng = np.random.default_rng(seed)
    card = cardboard(0.8, seed % 3)
    tinp = tinplate(seed % 3)
    parts = [_film(1.3, 0.9, wet_film(0.8, 'eel', 1), seed, (0.0, 0.0), rng.uniform(0, 90), 0.8)]
    parts.append(model.box((0.42, 0.3, 0.03), card, (-0.35, 0.15, 0.0), (rng.uniform(-9, 9), rng.uniform(-9, 9), 25), 0.006))
    for sx, sy, lx, ly in ((0, 0.15, 0.42, 0.012), (0, -0.15, 0.42, 0.012), (0.21, 0, 0.012, 0.3)):
        parts.append(model.box((lx, ly, 0.05), card, (-0.35 + sx * math.cos(math.radians(25)) - sy * math.sin(math.radians(25)),
                                                       0.15 + sx * math.sin(math.radians(25)) + sy * math.cos(math.radians(25)), 0.0), 25, 0.004, 1))
    n_lie, n_stand = 10, 4
    pts = np.array([(-0.2 + k * 0.1 + rng.normal(0, 0.07) + rng.uniform(0, 0.15), (k * 0.13) % 0.8 - 0.4 + rng.normal(0, 0.1), 0.0) for k in range(n_lie)])
    parts.append(_tins(np.clip(pts, [-0.75, -0.55, -1], [0.75, 0.55, 1]), seed, lying=True))
    parts.append(_tins(np.array([(rng.uniform(-0.1, 0.7), rng.uniform(-0.5, 0.5), 0.0) for _ in range(n_stand)]), seed + 2))
    for _ in range(4):
        parts.append(model.cylinder(0.044, 0.003, tinp, (rng.uniform(-0.6, 0.7), rng.uniform(-0.5, 0.5), 0.0), (rng.uniform(-8, 8), rng.uniform(-8, 8), 0), 0.001, 16))
    crushed = model.lathe([(0, 0), (0.036, 0), (0.04, 0.004), (0.04, 0.092), (0.043, 0.094), (0.043, 0.1), (0.036, 0.102), (0.034, 0.096), (0, 0.096)],
                          mats.rusted_steel(clean=0.2, wear=0.2, grime=0.6), (0.45, -0.3, 0.0), (rng.uniform(70, 85), 0, 50), segments=12)
    model.deform(crushed, lambda v: v * np.array([1.0, 1.0, 0.45]) + np.array([0, 0, 0.0]))
    parts.append(crushed)
    return _out(parts, at, rot)


def fish_spill(at=(0, 0), rot=0, seed=0, variant=0, w=2.2, h=1.0, height=0.05, **_):
    """A crate went over: slime and scale glitter smeared across the concrete, fish lying where they stopped, heads and guts."""
    rng = np.random.default_rng(seed)
    skin = fish_skin(seed % 3)
    parts = [_film(w * 0.92, h * 0.88, wet_film(0.7, 'eel', 3), seed, (0.0, 0.0), 0.0, 0.75, res=30)]
    glitter = mats.galvanised(rust=0.0, wear=0.0, grime=0.1, wet=0.8, seed=5)
    pts = []
    while len(pts) < 260:
        x, y = rng.uniform(-w / 2, w / 2), rng.uniform(-h / 2, h / 2)
        if (x / (w * 0.42)) ** 2 + (y / (h * 0.4)) ** 2 < 1 and fields.noise(np.array([x]), np.array([y]), 3.0, 3, seed)[0] > 0.4:
            pts.append((x, y, 0.004))
    parts.append(model.scatter([model.cylinder(0.008, 0.002, glitter, (0, 0, 0), segments=6, bevel=0.0005)], np.array(pts), seed, (0.6, 1.3), 360, 0, name='scales'))
    loose = []
    for k in range(8):
        x = rng.uniform(-w / 2 + 0.25, w / 2 - 0.25)
        y = rng.uniform(-h / 2 + 0.15, h / 2 - 0.15)
        loose.append(_fish(rng.uniform(0.2, 0.32), skin, (x, y, 0.032), rng.uniform(0, 360), rng))
    heads = mats.skin(color='skin', wet=0.7, grime=0.4, seed=1)
    for k in range(5):
        parts.append(model.box((rng.uniform(0.04, 0.07), 0.03, 0.025), heads, (rng.uniform(-w / 2 + 0.2, w / 2 - 0.2), rng.uniform(-h / 2 + 0.1, h / 2 - 0.1), 0.0),
                               rng.uniform(0, 360), 0.008, 1))
    return _out(parts, at, rot, loose)


def floor_drain(at=(0, 0), rot=0, seed=0, variant=0, w=1.0, h=0.4, height=0.02, **_):
    """A cast grating over the floor channel, flush with the concrete: dark slots, a bent bar, silt and a lid caught in it."""
    rng = np.random.default_rng(seed)
    iron = mats.rusted_steel(clean=0.15, wear=0.4, grime=0.8, wet=0.55, seed=seed % 3)
    frame = mats.painted_steel(color='steel', rust=0.7, fade=0.6, wear=0.7, grime=0.7, wet=0.4, seed=seed % 3)
    silt_m = mats.silt(wet=0.6, seed=seed % 3)
    L, D = 0.94, 0.32
    parts = [model.box((L, D, 0.002), soot(), (0, 0, 0.0005), 0, 0.0, 1)]
    for sy in (-1, 1):
        parts.append(model.box((L + 0.06, 0.04, 0.014), frame, (0, sy * (D / 2 + 0.02), 0.0), 0, 0.004, 1))
    for sx in (-1, 1):
        parts.append(model.box((0.04, D, 0.014), frame, (sx * (L / 2 + 0.01), 0, 0.0), 0, 0.004, 1))
    bent = int(rng.integers(8, 18))
    for k in range(20):
        if k == 4:
            continue
        x = -L / 2 + 0.05 + k * (L - 0.1) / 19
        zlift = 0.011 if k == bent else 0.006
        parts.append(model.box((0.018, D, 0.011), iron, (x, 0.0, zlift - 0.006), (0, 0, rng.normal(0, 0.8) + (6 if k == bent else 0)), 0.003, 1))
    for _ in range(3):
        x = rng.uniform(-L / 2 + 0.1, L / 2 - 0.1)
        parts.append(model.box((rng.uniform(0.06, 0.14), 0.05, 0.012), silt_m, (x, rng.uniform(-0.1, 0.1), 0.004), rng.uniform(0, 180), 0.005, 1))
    parts.append(model.cylinder(0.04, 0.003, tinplate(1), (rng.uniform(-0.2, 0.2), 0.05, 0.016), (4, 3, 0), 0.001, 14))
    return _out(parts, at, rot)



# -- cold store -----------------------------------------------------------------------------------------------------------------------


def _sack(at, rot, mat, rng, size=(0.52, 0.3), h=0.13):
    sx, sy = size[0] * 0.55, size[1] * 0.55
    return model.drape(size, lambda x, y: h * np.clip(1 - (x / sx) ** 2 - (y / sy) ** 2, 0, 1) ** 0.5, mat, folds=0.012, scale=6.0, res=30,
                       seed=int(rng.integers(999)), corner=0.1, at=at, rot=rot)


def cold_rack(at=(0, 0), rot=0, seed=0, variant=0, w=4.0, h=1.0, height=2.3, **_):
    """Frosted angle-steel racking, 2.2 m to the top deck. The deck is open slats over a dark shelf below, and carries sacking, wrapped
    fish and a crate, with gaps where things have been taken."""
    rng = np.random.default_rng(seed)
    steel = frosted('paint', 0.3, 0.6, 0.8, 0.2, seed % 3, color='steel', rust=0.8)
    wood = frosted('wood', 0.3, 0.6, 0.9, 0.3, seed % 3)
    sack_m = frosted('canvas', 0.2, 0.4, 0.95, 0.3, seed % 3)
    muslin = muslin_mat(0.5, 1)
    deck = frosted('galv', 0.85, 0.5, 0.9, 0.4, seed % 3, rust=0.45)                                      # steel channel decking, rimed over
    cn = max(2, int(round(w / 1.0)) + 1)
    xs = np.linspace(-w / 2 + 0.04, w / 2 - 0.04, cn)
    hy = h / 2 - 0.04
    parts = []
    for x in xs:
        for sy in (-1, 1):
            parts.append(model.box((0.05, 0.05, 2.15), steel, (x, sy * hy, 0.0), bevel=0.005))
            parts.append(model.box((0.1, 0.1, 0.012), steel, (x, sy * hy, 0.0), bevel=0.003, segments=1))
    for z in (0.55, 1.2, 1.8):
        for sy in (-1, 1):
            parts.append(model.box((w - 0.04, 0.05, 0.07), steel, (0, sy * hy, z), bevel=0.006))
        for x in xs[::2]:
            parts.append(model.box((0.04, h - 0.1, 0.03), steel, (x, 0, z + 0.02), bevel=0.004))
    parts.append(model.box((w - 0.1, h - 0.14, 0.02), frosted('galv', 0.2, 0.5, 1.0, 0.4, 3), (0, 0, 1.78), bevel=0.0, segments=1))      # the dark shelf the slats show through
    zt = 2.12
    for sy in (-1, 1):
        parts.append(model.box((w - 0.02, 0.06, 0.09), steel, (0, sy * hy, zt - 0.02), bevel=0.008))
    n = int((h - 0.14) / 0.14)
    for k in range(n):
        y = -(h - 0.14) / 2 + 0.07 + k * ((h - 0.14) - 0.14) / max(1, n - 1)
        parts.append(model.box((w - 0.08, 0.1, 0.035), deck, (0, y, zt + 0.03), rng.normal(0, 0.3), 0.005))
    ztop = zt + 0.07
    loose = []
    order = list(rng.permutation(['sack', 'fish2', 'sack', 'crate', 'fish', 'sack', 'fish2', 'gap']))
    idx = 0
    x = -w / 2 + 0.35
    while x < w / 2 - 0.3:
        kind = order[idx % len(order)]
        idx += 1
        y = rng.uniform(-0.1, 0.1)
        if kind == 'sack':
            parts.append(_sack((x, y, ztop), rng.uniform(-12, 12), sack_m, rng))
            if rng.random() < 0.5:
                parts.append(_sack((x + rng.uniform(-0.05, 0.05), y + rng.uniform(-0.04, 0.04), ztop + 0.1), rng.uniform(-30, 30), sack_m, rng, (0.45, 0.28), 0.11))
            x += 0.58
        elif kind in ('fish', 'fish2'):
            for j in range(1 + (kind == 'fish2')):
                f = _bundle(0.62, muslin, (x, y + (j - 0.2 * (kind == 'fish2')) * 0.2, ztop + 0.01), 90 + rng.normal(0, 5), rng)
                loose.append(f)
            x += 0.5
        elif kind == 'crate':
            parts += _fish_box((0.6, 0.4, 0.28), wood, (x, y, ztop), rng.normal(0, 4), rng, 'ice', ice(1), loose, fish_skin(1))
            x += 0.72
        else:
            x += 0.5
    return _out(parts, at, rot, loose)


def hook_rail(at=(0, 0), rot=0, seed=0, variant=0, w=4.0, h=1.0, height=2.0, **_):
    """Overhead rail on posts: an I-beam with trolleys, hooks and chain, a carcass wrapped in muslin hanging beside it, and a drip
    tray on the floor beneath with its ice melt."""
    rng = np.random.default_rng(seed)
    steel = frosted('paint', 0.8, 0.5, 0.5, 0.3, seed % 3, color='steel', rust=0.6)
    rustm = mats.rusted_steel(clean=0.2, wear=0.4, grime=0.7, wet=0.4)
    tray = frosted('galv', 0.5, 0.5, 0.8, 0.5, seed % 3)
    muslin = muslin_mat(0.8, 2)
    iced = ice(seed % 3)
    zr = 2.0
    L = w - 0.3
    parts = [model.box((L, 0.13, 0.025), steel, (0, 0, zr), bevel=0.004), model.box((L, 0.13, 0.025), steel, (0, 0, zr - 0.2), bevel=0.004),
             model.box((L, 0.022, 0.2), steel, (0, 0, zr - 0.2), bevel=0.003)]
    for x in (-L / 2 + 0.1, 0.0, L / 2 - 0.1):
        parts.append(model.box((0.08, 0.08, zr - 0.2), steel, (x, 0, 0.0), bevel=0.008))
        parts.append(model.box((0.22, 0.22, 0.015), steel, (x, 0, 0.0), bevel=0.003, segments=1))
        parts.append(model.box((0.07, 0.5, 0.05), steel, (x, 0, zr - 0.25), bevel=0.006))
    parts.append(_bolts([(x, sy * 0.15, zr - 0.2) for x in (-L / 2 + 0.1, 0, L / 2 - 0.1) for sy in (-1, 1)], 0.013, seed=seed))
    parts.append(model.box((L - 0.2, 0.46, 0.04), tray, (0, 0, 0.0), bevel=0.01))                      # drip tray on the floor
    parts.append(model.box((L - 0.26, 0.4, 0.045), mats.galvanised(rust=0.2, wear=0.3, grime=1.0, wet=0.9, seed=2), (0, 0, 0.004), bevel=0.0, segments=1))
    pts = np.array([(rng.uniform(-L / 2 + 0.2, L / 2 - 0.2), rng.uniform(-0.15, 0.15), 0.045) for _ in range(14)])
    parts.append(model.scatter([model.pebble(0.04, iced, 1, 0.5), model.pebble(0.03, iced, 2, 0.4)], pts, seed, (0.6, 1.2), 360, 6, name='melt'))
    loose, n = [], 4 + variant % 3
    xs = np.sort(rng.uniform(-L / 2 + 0.35, L / 2 - 0.35, n))
    for i, x in enumerate(xs):
        parts.append(model.box((0.12, 0.09, 0.05), rustm, (x, 0, zr + 0.025), bevel=0.01))                   # trolley
        for sx in (-1, 1):
            parts.append(model.cylinder(0.03, 0.025, rustm, (x + sx * 0.05, 0.0, zr + 0.052), segments=12))
        parts.append(model.tube([(x, 0, zr - 0.02), (x, 0, zr - 0.3), (x + 0.015, 0, zr - 0.36)], 0.009, rustm, per=4, sides=6))
        hook = [(x + 0.015, 0, zr - 0.36), (x + 0.05, 0, zr - 0.42), (x + 0.03, 0, zr - 0.5), (x - 0.03, 0, zr - 0.46)]
        parts.append(model.tube(hook, 0.007, steel, per=6, sides=6))
        if i in (1, n - 2) or (variant % 2 and i == 0):
            path = [(x, 0.0, zr - 0.45 - 0.1 * k) for k in range(8)]
            rad = np.array([0.04, 0.1, 0.17, 0.2, 0.17, 0.13, 0.08, 0.04]) * 1.05
            body = model.loft(path, np.column_stack([rad * 0.95, rad]), muslin, sides=14, smooth=60, name='carcass')
            body.rotation_euler = (math.radians(rng.normal(0, 4)), math.radians(rng.normal(0, 4)), 0)
            loose.append(body)
            parts.append(model.tube([(x, 0, zr - 0.46), (x, 0, zr - 0.7)], 0.014, rustm, per=2, sides=6))
    return _out(parts, at, rot, loose)


def ice_stack(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=1.2, **_):
    """Blocks of ice in columns of different heights, packed with sawdust, a sacking drape thrown over one end and the melt run
    out across the floor."""
    rng = np.random.default_rng(seed)
    iced = ice(seed % 3)
    saw = sawdust(seed % 3)
    sack_m = frosted('canvas', 0.5, 0.4, 0.8, 0.5, seed % 3)
    bw, bh, bz = 0.5, 0.3, 0.26
    cols, rows = max(1, int(w / (bw + 0.03))), max(1, int(h / (bh + 0.03)))
    parts = [_film(w * 0.95, h * 0.95, wet_film(0.7, 'eel', 5), seed, (0, 0), 0, 0.7)]
    parts.append(_film(w * 1.02, h * 1.02, saw, seed + 1, (0, 0), 0, 0.8, 0.02, 34))
    hts = np.zeros((rows, cols), int)
    for j in range(rows):
        for i in range(cols):
            if rng.random() < 0.15 and cols * rows > 2:
                continue
            hts[j, i] = int(rng.integers(1, 4))
    for j in range(rows):
        for i in range(cols):
            x = (i - (cols - 1) / 2) * (bw + 0.03)
            y = (j - (rows - 1) / 2) * (bh + 0.03)
            for lv in range(hts[j, i]):
                sh = 1 - 0.06 * lv * rng.random()
                parts.append(model.box((bw * sh, bh * sh, bz - 0.01), iced, (x + rng.normal(0, 0.01), y + rng.normal(0, 0.01), 0.025 + lv * bz),
                                       rng.normal(0, 2.5), 0.035 + 0.01 * lv))
            if hts[j, i] and rng.random() < 0.6:                                                           # sawdust packed on the top block
                parts.append(model.box((bw * 0.7, bh * 0.7, 0.012), saw, (x, y, 0.025 + hts[j, i] * bz - 0.01), rng.normal(0, 8), 0.006))
    c0 = (cols - 1) / 2 * (bw + 0.03)
    parts.append(model.drape((0.75, 0.55), lambda x, y: np.clip(0.0 + 0.25 * (hts.max() > 0) * np.exp(-((x / 0.3) ** 2)), 0, 1), sack_m, folds=0.02, scale=5.0, res=40,
                             seed=seed, corner=0.12, at=(c0 * rng.choice([-1, 1]) * 0.6, rng.uniform(-0.1, 0.1), 0.025 + 1 * bz), rot=rng.uniform(-30, 30)))
    return _out(parts, at, rot)


def compressor(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=1.4, **_):
    """Refrigeration set on a channel-steel bed: motor, belt guard and flywheel on the left, a twin-cylinder compressor with finned
    heads in the middle, a lagged separator drum behind and frosted pipe running off the end."""
    rng = np.random.default_rng(seed)
    green = mats.painted_steel(color='bottle', rust=0.4, fade=0.6, wear=0.5, grime=0.7, wet=0.2, seed=seed % 3)
    grey = mats.painted_steel(color='steel', rust=0.4, fade=0.6, wear=0.5, grime=0.6, wet=0.2, seed=seed % 3)
    dark = mats.rusted_steel(clean=0.15, wear=0.3, grime=0.8, wet=0.3)
    fros = frosted('galv', 0.85, 0.4, 0.5, 0.4, 1)
    lag = frosted('canvas', 0.7, 0.4, 0.8, 0.3, 3)
    brass = mats.brass(wear=0.6, grime=0.7)
    parts = [model.box((1.9, 0.78, 0.11), dark, (0, 0, 0.0), bevel=0.012)]
    for sy in (-1, 1):
        parts.append(model.box((1.9, 0.08, 0.16), grey, (0, sy * 0.35, 0.0), bevel=0.012))
    for x in (-0.85, -0.3, 0.3, 0.85):
        parts.append(model.box((0.1, 0.78, 0.06), grey, (x, 0, 0.0), bevel=0.01))
    parts.append(_bolts([(x, sy * 0.35, 0.16) for x in (-0.85, 0.0, 0.85) for sy in (-1, 1)], 0.02, seed=seed, color='soot'))
    parts.append(_cyl(0.19, 0.5, green, (-0.72, -0.08, 0.34), 'x', segments=28, bevel=0.01))                 # motor, finned on top
    for k in range(9):
        parts.append(model.box((0.03, 0.2, 0.025), green, (-0.72 - 0.2 + k * 0.05, -0.08, 0.52), bevel=0.003, segments=1))
    parts.append(model.box((0.16, 0.14, 0.1), grey, (-0.72, -0.08, 0.54), bevel=0.01))                     # terminal box
    parts.append(_cyl(0.025, 0.2, dark, (-0.43, -0.08, 0.34), 'x', segments=12, bevel=0.002))              # shaft
    parts.append(model.box((0.3, 0.48, 0.5), grey, (-0.2, 0.0, 0.11), bevel=0.02))                          # belt guard
    for k in range(9):                                                                                        # slotted guard top
        parts.append(model.box((0.3, 0.018, 0.012), dark, (-0.2, -0.2 + k * 0.05, 0.62), bevel=0.003, segments=1))
    parts.append(model.box((0.38, 0.22, 0.28), green, (0.3, 0.0, 0.11), bevel=0.03))                        # crankcase
    parts.append(model.box((0.24, 0.1, 0.06), dark, (0.3, 0.0, 0.39), bevel=0.01))
    for sy in (-1, 1):                                                                                        # two cylinders, finned
        cx, cy = 0.3, sy * 0.19
        parts.append(model.cylinder(0.1, 0.34, green, (cx, cy, 0.11), segments=28, bevel=0.01))
        for k in range(6):
            parts.append(model.cylinder(0.125, 0.015, green, (cx, cy, 0.17 + k * 0.045), segments=28, bevel=0.003))
        parts.append(model.cylinder(0.11, 0.05, grey, (cx, cy, 0.45), segments=28, bevel=0.01))
        parts.append(_bolts([(cx + 0.085 * math.cos(a), cy + 0.085 * math.sin(a), 0.5) for a in np.linspace(0, 6.28, 7)[:-1]], 0.012, seed=1))
        parts.append(model.tube([(cx, cy, 0.5), (cx, cy + sy * 0.05, 0.62), (0.6, cy + sy * 0.05, 0.62)], 0.022, fros, per=6, sides=8))
    parts += (_gauge((0.3, 0.0), 0.05, brass, shade_mat('chalk'), 0.4, z=0.46))
    parts.append(_cyl(0.17, 1.2, lag, (0.2, 0.46, 0.46), 'x', segments=24, bevel=0.01))                     # separator drum, lagged
    for x in (-0.3, 0.2, 0.7):
        parts.append(model.box((0.03, 0.4, 0.016), steel_band(), (x, 0.46, 0.46 + 0.17), bevel=0.003, segments=1))
    parts.append(model.tube([(0.8, 0.46, 0.46), (0.95, 0.46, 0.46), (0.95, 0.1, 0.46), (0.95, 0.0, 0.08), (0.95, -0.3, 0.08)], 0.03, fros, per=8, sides=8))
    parts.append(_cyl(0.045, 0.1, fros, (0.95, 0.1, 0.46), 'y', segments=14, bevel=0.003))                  # a flange
    parts += _wheel(0.07, 0.012, 4, brass, (0.95, 0.1, 0.53), rng.uniform(0, 1))
    parts.append(_film(0.8, 0.4, wet_film(0.6, 'eel', 2), seed, (0.7, -0.5), 5, 0.6, 0.004, 20))
    return _out(parts, at, rot)


def steel_band():
    return mats.painted_steel(color='steel', rust=0.5, fade=0.6, wear=0.5, grime=0.5, seed=1)


def condenser(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=3.0, height=1.8, **_):
    """Outdoor condenser: a finned coil box on legs with two stopped fans in guarded openings in the top, header pipes along one end,
    rust at the seams and bird mess where the birds sit."""
    rng = np.random.default_rng(seed)
    body = mats.painted_steel(color='steel', rust=0.3, fade=0.8, wear=0.6, grime=0.8, wet=0.35, seed=seed % 3)
    rustm = mats.rusted_steel(clean=0.1, wear=0.4, grime=0.8, wet=0.35)
    fin = mats.galvanised(rust=0.5, wear=0.5, grime=0.9, wet=0.3, seed=seed % 3)
    soot_m = shade_mat('soot')
    chalk = shade_mat('chalk')
    W, D, zt = w - 0.1, h - 0.1, 1.7
    parts = []
    for sx in (-1, 1):
        for sy in (-1, 1):
            parts.append(model.box((0.09, 0.09, 0.45), rustm, (sx * (W / 2 - 0.06), sy * (D / 2 - 0.06), 0.0), bevel=0.008))
    parts.append(model.box((W, D, 0.9), fin, (0, 0, 0.45), bevel=0.02))                                  # coil bank
    for k in range(int(D / 0.04)):                                                                         # fin edges at the sides
        parts.append(model.box((W + 0.01, 0.006, 0.88), rustm, (0, -D / 2 + 0.03 + k * 0.04, 0.46), bevel=0.0, segments=1))
    parts.append(model.box((W + 0.04, D + 0.04, 0.05), body, (0, 0, 1.3), bevel=0.008))                   # top frame
    fy = D / 4
    for sgn in (-1, 1):
        cy = sgn * fy
        r = 0.46
        parts.append(model.box((W - 0.04, D / 2 - 0.04, 0.06), body, (0, cy, 1.34), bevel=0.01))
        parts.append(model.cylinder(r + 0.05, 0.1, body, (0, cy, 1.36), segments=36, bevel=0.01))
        parts.append(model.cylinder(r - 0.02, 0.12, fin, (0, cy, 1.36), segments=36, bevel=0.0))         # the opening, the coil face below
    # re-cut each opening so it reads as a hole: ring collar and a dark well
    for sgn in (-1, 1):
        cy = sgn * fy
        parts.append(_ring(0.46, 0.014, rustm, (0, cy, 1.5), n=40, sides=7))
        parts.append(_ring(0.5, 0.03, rustm, (0, cy, 1.4), n=40, sides=6))
        parts.append(_ring(0.3, 0.008, rustm, (0, cy, 1.48), n=32, sides=6))
        parts.append(_ring(0.15, 0.008, rustm, (0, cy, 1.47), n=24, sides=6))
        a0 = rng.uniform(0, 1)
        for k in range(8):
            a = a0 + k * math.pi / 4
            parts.append(model.tube([(0.04 * math.cos(a), cy + 0.04 * math.sin(a), 1.47), (0.46 * math.cos(a), cy + 0.46 * math.sin(a), 1.5)], 0.006, rustm, per=0, sides=5))
        parts.append(model.cylinder(0.07, 0.05, body, (0, cy, 1.4), segments=20, bevel=0.01))               # hub
        for k in range(4):
            a = 360 / 4 * k + rng.uniform(0, 30)
            if sgn == 1 and k == 2:
                continue                                                                                      # one blade sheared off
            blade = model.box((0.36, 0.1, 0.012), body, (0.0, 0.0, 0.0), (rng.uniform(-14, 14), 0, 0), 0.005, 1)
            blade.location = (0.19 * math.cos(math.radians(a)), cy + 0.19 * math.sin(math.radians(a)), 1.38)
            blade.rotation_euler[2] = math.radians(a)
            parts.append(blade)
    parts.append(model.box((W - 0.06, 0.04, 0.12), rustm, (0, 0, 1.33), bevel=0.006))
    ex = W / 2 + 0.01
    for k in range(3):                                                                                       # headers down one end
        parts.append(_cyl(0.04, D - 0.3, fros_pipe(), (W / 2 - 0.12, 0.0, 0.25 + k * 0.28), 'y', segments=14, bevel=0.003))
    top_pipe = (W / 2 - 0.1, 0.0, 1.41)                                                                      # hot gas line over the top, with flanges
    parts.append(_cyl(0.045, D - 0.4, rustm, top_pipe, 'y', segments=14, bevel=0.003))
    for k in range(4):
        parts.append(model.cylinder(0.07, 0.03, rustm, (top_pipe[0], -D / 2 + 0.3 + k * (D - 0.6) / 3, 1.41), segments=14, bevel=0.003))
    parts += _wheel(0.09, 0.012, 4, rustm, (top_pipe[0], D / 4 + 0.1, 1.52), rot=rng.uniform(0, 1))
    for k in range(11):                                                                                      # bird mess
        x, y = rng.uniform(-W / 2 + 0.15, W / 2 - 0.15), rng.uniform(-D / 2 + 0.15, D / 2 - 0.15)
        parts.append(model.cylinder(rng.uniform(0.04, 0.11), 0.006, chalk, (x, y, 1.357 + 0.0), segments=10, bevel=0.001))
    return _out(parts, at, rot)


def fros_pipe():
    return frosted('galv', 0.9, 0.4, 0.5, 0.6, 2)


def frost_melt(at=(0, 0), rot=0, seed=0, variant=0, w=2.4, h=1.6, height=0.02, **_):
    """The wet film a cold store leaves on its floor under the racks: dark, thin, glossy, white at the rim where it has frozen,
    with a few flakes of ice lying in it."""
    rng = np.random.default_rng(seed)
    parts = [_film(w * 0.94, h * 0.9, wet_film(0.6, 'eel', 4, True), seed, (0, 0), rng.uniform(0, 30), 0.9, 0.005, 30)]
    pts = np.array([(rng.uniform(-w / 2.6, w / 2.6), rng.uniform(-h / 2.6, h / 2.6), 0.0) for _ in range(9)])
    parts.append(model.scatter([model.pebble(0.035, ice(1), 3, 0.35), model.pebble(0.025, ice(1), 4, 0.35)], pts, seed, (0.6, 1.3), 360, 4, name='flakes'))
    return _out(parts, at, rot)


# -- tally office ---------------------------------------------------------------------------------------------------------------------


def tally_desk(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=0.8, **_):
    """The tally clerk's desk: a leather-topped oak table with the adding machine, a spike of dockets, a green-shaded lamp, an ink
    pot, stray paper and a cold mug."""
    rng = np.random.default_rng(seed)
    oak = mats.worn_wood(wear=0.6, grime=0.7, wet=0.1, seed=seed % 4)
    leather = _mat('leather', lambda g: Surf(g.mix(shade(PAL['soot'], 1.3), shade(PAL['oilskin'], 0.28), g.noise(g.p, 6, 5)), g.noise(g.p, 50, 2) * 0.002, 0.3),
                   wear=0.1, grime=0.3, seed=1)
    pap = paper(0.62, 1)
    steel = mats.painted_steel(color='steel', rust=0.4, fade=0.6, wear=0.6, grime=0.6, seed=2)
    dark = shade_mat('soot')
    brass = mats.brass(wear=0.6, grime=0.7)
    glass_green = _mat('lamp_green', lambda g: Surf(g.mix(shade(PAL['sedge'], 0.5), shade(PAL['eel'], 0.7), g.noise(g.p, 5, 3)), 0.0, 0.55), wear=0.3, grime=0.5)
    L, D, tz = 1.9, 0.82, 0.74
    parts = [model.box((L, D, 0.06), oak, (0, 0, tz), bevel=0.014)]
    parts.append(model.box((L - 0.2, D - 0.16, 0.006), leather, (0, 0, tz + 0.06), bevel=0.002, segments=1))
    for sx in (-1, 1):
        parts.append(model.box((0.5, D - 0.1, 0.72), oak, (sx * (L / 2 - 0.27), 0, 0.0), bevel=0.01))
    for k in range(3):
        parts.append(model.box((0.4, 0.012, 0.18), steel, (-(L / 2 - 0.27), D / 2 - 0.05, 0.1 + k * 0.2), bevel=0.003, segments=1))
    z0 = tz + 0.066
    parts.append(model.box((0.34, 0.26, 0.09), steel, (-0.35, 0.1, z0), rng.uniform(-8, 8), 0.012))        # adding machine
    pts = np.array([(-0.46 + 0.05 * i, 0.02 + 0.045 * j, z0 + 0.09) for i in range(6) for j in range(4)])
    parts.append(model.scatter([model.cylinder(0.014, 0.012, mats.rubber(wear=0.5, grime=0.6), (0, 0, 0), segments=10, bevel=0.003)],
                               pts, seed, (0.9, 1.1), 0, 0, name='keys'))
    parts.append(model.box((0.3, 0.05, 0.03), pap, (-0.35, 0.215, z0 + 0.09), 0, 0.003, 1))
    parts.append(model.tube([(-0.35, 0.22, z0 + 0.1), (-0.3, 0.3, z0 + 0.09), (-0.2, 0.36, z0 + 0.0)], 0.003, pap, per=6, sides=4))     # the paper tail
    parts.append(model.box((0.01, 0.01, 0.09), brass, (-0.58, 0.19, z0 + 0.09), bevel=0.0, segments=1))
    parts.append(model.cylinder(0.05, 0.02, dark, (0.3, 0.26, z0), segments=16, bevel=0.003))               # docket spike
    parts.append(model.cylinder(0.004, 0.2, steel, (0.3, 0.26, z0 + 0.02), segments=6, bevel=0.0005))
    for k in range(9):
        parts.append(model.box((0.1, 0.07, 0.003), pap, (0.3, 0.26, z0 + 0.025 + k * 0.004), rng.uniform(0, 90), 0.0005, 1))
    parts.append(model.cylinder(0.075, 0.025, brass, (0.75, 0.0, z0), segments=20, bevel=0.004))             # lamp base, stem, shade
    parts.append(model.cylinder(0.013, 0.34, brass, (0.75, 0.0, z0 + 0.025), segments=10, bevel=0.002))
    parts.append(model.lathe([(0.0, 0.0), (0.09, 0.0), (0.16, -0.08), (0.17, -0.09), (0.15, -0.09), (0.0, 0.0)], glass_green, (0.75, 0.0, z0 + 0.4), (8, 0, 0), segments=28))
    parts.append(model.lathe([(0.0, 0.0), (0.04, 0.0), (0.045, 0.05), (0.03, 0.065), (0.0, 0.065)], mats.rubber(wear=0.5, grime=0.6),
                             (0.15, -0.28, z0), 0, segments=16))
    parts.append(model.cylinder(0.04, 0.09, mats.gunmetal(wear=0.6, grime=0.8), (0.45, -0.25, z0), segments=16, bevel=0.004))
    for k in range(7):                                                                                        # paper and receipts
        parts.append(model.box((rng.uniform(0.2, 0.3), rng.uniform(0.15, 0.22), 0.002), pap,
                               (rng.uniform(-0.5, 0.2), rng.uniform(-0.3, -0.05), z0 + k * 0.0025), rng.uniform(-40, 40), 0.0004, 1))
    parts.append(model.box((0.17, 0.007, 0.007), mats.worn_wood(wear=0.3, grime=0.3, seed=5), (0.55, 0.05, z0 + 0.004), 20, 0.002, 1))
    return _out(parts, at, rot)


def ledger_shelf(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=1.7, **_):
    """A freestanding open shelf unit 0.46 m deep, ledgers lying along its top, some swept onto the floor on both sides. Reads
    the same from either long side."""
    rng = np.random.default_rng(seed)
    oak = mats.worn_wood(wear=0.65, grime=0.8, wet=0.05, seed=seed % 4)
    dark = shade_mat('soot')
    cover = _mat('ledger_cover', lambda g: Surf(g.mix(shade(PAL['soot'], 1.7), shade(PAL['rust_dark'], 0.55), g.noise(g.p, 5, 4)), g.noise(g.p, 60, 2) * 0.002, 0.25),
                 wear=0.7, grime=0.7)
    pap = paper(0.6, 2)
    L, D = 1.9, 0.46
    parts = [model.box((L, D, 0.05), oak, (0, 0, 1.62), bevel=0.01)]                                       # top
    for sx in (-1, 1):
        parts.append(model.box((0.04, D, 1.64), oak, (sx * (L / 2 - 0.02), 0, 0.0), bevel=0.006))
    parts.append(model.box((L, 0.02, 1.64), oak, (0, 0, 0.0), bevel=0.004))                                 # the back, down the middle
    for z in (0.35, 0.75, 1.15):
        parts.append(model.box((L - 0.08, D - 0.02, 0.03), oak, (0, 0, z), bevel=0.006))
    zt = 1.67
    x = -L / 2 + 0.2
    while x < L / 2 - 0.25:
        n = int(rng.integers(1, 5))
        a = rng.uniform(-6, 6)
        for k in range(n):
            parts.append(model.box((0.32, 0.23, 0.055), cover, (x + rng.normal(0, 0.008), rng.normal(0, 0.012), zt + k * 0.056), a + rng.normal(0, 1.5), 0.01))
        x += 0.38 + rng.uniform(0, 0.08)
    for k in range(int(rng.integers(5, 8))):                                                                 # swept to the floor
        side = rng.choice([-1, 1])
        x, y = rng.uniform(-L / 2 + 0.1, L / 2 + 0.2), side * rng.uniform(0.34, 0.6)
        a = rng.uniform(0, 360)
        if rng.random() < 0.35:                                                                                # open, pages fanned
            parts.append(model.box((0.3, 0.23, 0.02), cover, (x, y, 0.0), a, 0.006))
            parts.append(model.box((0.28, 0.21, 0.012), pap, (x, y, 0.02), a + 3, 0.002, 1))
            parts.append(model.box((0.3, 0.23, 0.02), cover, (x + 0.2 * math.cos(math.radians(a + 90)), y + 0.2 * math.sin(math.radians(a + 90)), 0.0), a + 12, 0.006))
        else:
            parts.append(model.box((0.32, 0.23, 0.055), cover, (x, y, 0.0), (rng.uniform(-3, 3), rng.uniform(-3, 3), a), 0.01))
    return _out(parts, at, rot)


def _chart(seed):
    """A harbour chart seen from above: pale paper, a hatched coast, soundings contours, a graticule and a compass rose ring."""
    def build(g):
        x, y = g.local.x, g.local.y
        p = g.vec(x * 0.7 + 3.1, y * 0.7 + 1.7, 0.0)
        n = g.noise(g.warp(p, 2.0, 0.15), 1.1, 5, 0.55)
        land = g.step(n, 0.46, 0.5)
        cont = g.step(((n * 11.0).frac() - 0.5).abs(), 0.04, 0.01) * (1 - land)
        shore = g.step((n - 0.48).abs(), 0.014, 0.004)
        grat = g.step(((x * 7.0).frac() - 0.5).abs(), 0.489, 0.495) + g.step(((y * 7.0).frac() - 0.5).abs(), 0.489, 0.495)
        paper_c = g.mix(shade(PAL['chalk'], 0.62), shade(PAL['oilskin'], 0.78), g.noise(g.p, 4, 4))
        sea = g.mix(paper_c, shade(PAL['eel'], 1.1), 0.25)
        c = g.mix(sea, g.mix(shade(PAL['silt'], 0.95), paper_c, 0.35), land)
        ink = shade(PAL['soot'], 1.2)
        c = g.mix(c, ink, (cont * 0.5 + shore * 0.85 + grat.clamp() * 0.35).clamp())
        c = g.mix(c, shade(PAL['rust_dark'], 0.8), g.step(g.noise(g.p, 3, 5), 0.62, 0.9) * 0.35)           # foxing and rings from cups
        return Surf(c, g.noise(g.p, 60, 2) * 0.001, 0.15)
    return _mat('chart', build, seed=seed, grime=0.35, wet=0.1, space='object')


def plan_chest(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=0.9, **_):
    """A shallow-drawer plan chest. A harbour chart is spread across the top held down with brass weights, a couple of drawers pulled
    half open with charts curling out of them."""
    rng = np.random.default_rng(seed)
    oak = mats.worn_wood(wear=0.6, grime=0.75, wet=0.05, seed=seed % 4)
    steel = mats.painted_steel(color='steel', rust=0.4, fade=0.6, wear=0.6, grime=0.6, seed=2)
    brass = mats.brass(wear=0.6, grime=0.7)
    pap = paper(0.6, 3)
    L, D, tz = 1.88, 0.92, 0.84
    parts = [model.box((L, D, 0.84), oak, (0, 0, 0.0), bevel=0.012), model.box((L + 0.04, D + 0.04, 0.045), oak, (0, 0, tz), bevel=0.012)]
    z0 = tz + 0.045
    parts.append(model.box((1.5, 0.78, 0.004), _chart(seed), (rng.uniform(-0.06, 0.06), rng.uniform(-0.03, 0.03), z0), rng.normal(0, 2), 0.0015, 1))
    for k in range(5):                                                                                       # drawer fronts hang over the near long side
        z = 0.04 + k * 0.16
        sy = D / 2
        out = [0.0, 0.0, 0.22, 0.0, 0.1][k] if k in (2, 4) else 0.0
        parts.append(model.box((L - 0.08, 0.02, 0.14), oak, (0, sy + out, z), bevel=0.004))
        if out:
            parts.append(model.box((L - 0.1, out + 0.0, 0.012), oak, (0, sy + out / 2 - 0.01, z - 0.0), bevel=0.0, segments=1))
            parts.append(model.box((0.6, out * 0.9, 0.012), pap, (rng.uniform(-0.4, 0.4), sy + out / 2, z + 0.02), rng.normal(0, 3), 0.001, 1))
        parts.append(model.box((0.18, 0.018, 0.025), brass, (0, sy + out + 0.015, z + 0.055), bevel=0.004))
    for sx, sy in ((-1, 1), (1, 1), (-1, -1), (1, -1)):                                                      # brass weights holding down the corners
        parts.append(model.cylinder(0.035, 0.03, brass, (sx * 0.66, sy * 0.3, z0 + 0.004), segments=18, bevel=0.005))
    parts.append(model.box((0.35, 0.025, 0.006), steel, (0.1, -0.1, z0 + 0.005), 25, 0.002, 1))               # dividers lying on it
    parts.append(model.box((0.28, 0.02, 0.01), brass, (-0.3, 0.16, z0 + 0.005), -40, 0.003, 1))
    return _out(parts, at, rot)


PROPS.update(vat=vat, boiler=boiler, chimney=chimney, gutting_table=gutting_table, conveyor=conveyor, seaming_press=seaming_press,
             fish_crates=fish_crates, tin_stack=tin_stack, scattered_tins=scattered_tins, fish_spill=fish_spill, floor_drain=floor_drain,
             cold_rack=cold_rack, hook_rail=hook_rail, ice_stack=ice_stack, compressor=compressor, condenser=condenser, frost_melt=frost_melt,
             tally_desk=tally_desk, ledger_shelf=ledger_shelf, plan_chest=plan_chest)
