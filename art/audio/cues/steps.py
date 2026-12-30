"""Footsteps and the gear that jingles with them.

A step is two contacts, heel then forefoot (sprinting reverses the order and squeezes it). Each contact is a surface model:
the ground's own low resonance, the hard click of the sole, and grit or squelch or splash, filtered by how softly the foot lands.
The gear layer is separate so the engine can mix three loads over any surface: cloth, straps and buckles, a loaded pack.
"""
from dataclasses import dataclass

import numpy as np

from ..lib import core, env, filt, synth
from ..lib.core import n_, white
from . import cue

SURFACES = ["mud", "grass", "gravel", "concrete", "timber", "metal", "shallow_water"]
GAITS = ["creep", "walk", "sprint"]
LOADS = ["light", "medium", "heavy"]


@dataclass
class Gait:
    dt: float          # heel to forefoot, seconds
    heel: float
    toe: float
    gain: float
    soft: float        # 1 = full brightness, lower = softer landing
    length: float


GAIT = {"creep": Gait(0.15, 0.55, 0.35, 0.45, 0.55, 0.5), "walk": Gait(0.085, 1.0, 0.55, 1.0, 0.9, 0.42),
        "sprint": Gait(0.03, 0.55, 1.0, 1.55, 1.0, 0.34)}


def _concrete(rng, level, soft):
    n = n_(0.16)
    k = 1 + 0.07 * rng.standard_normal()
    thud = synth.modal(n, [140 * k, 235 * k, 360 * k], [1.0, 0.4, 0.2], [0.022, 0.014, 0.01], rng, 0.01)
    click = synth.click(n, rng, 5500, 0.0018 + 0.0008 * rng.random()) * 0.4
    sole = synth.strike(n, 900, 3200, rng, 6, 0.006) * 0.25
    gn = n_(0.06)
    grit = np.pad(synth.grains(rng, gn, 500 * (0.5 + rng.random()), 2500, 9000, 0.0003, 0.002, 0.45) * env.exp_env(gn, 0.012), (0, n - gn)) * 0.4
    wet = filt.bp(white(rng, n), 3000, 9000, 1) * env.exp_env(n, 0.005, 0.0004) * (0.1 if rng.random() < 0.5 else 0.03)
    knock = filt.bp(white(rng, n), 300, 1400, 1) * env.exp_env(n, 0.009, 0.0003) * 0.9
    return thud * 0.38 + knock * soft + (click + sole + grit + wet) * soft ** 1.3


def _timber(rng, level, soft):
    n = n_(0.3)
    k = 1 + 0.05 * rng.standard_normal()
    boards = synth.modal(n, [92 * k, 158 * k, 241 * k, 388 * k], [1.0, 0.7, 0.45, 0.25], [0.09, 0.07, 0.05, 0.03], rng, 0.01)
    knock = filt.bp(white(rng, n), 700, 2600, 1) * env.exp_env(n, 0.008, 0.0004) * 1.0
    # the heel on a plank: a dry mid-range clack from the board's own bending modes, which a phone speaker can play
    plank = synth.modal(n_(0.12), [520 * k, 790 * k, 1180 * k, 1650 * k], [1.0, 0.8, 0.5, 0.3], [0.03, 0.022, 0.016, 0.01], rng, 0.01)
    creak = 0.0
    if rng.random() < 0.3:
        creak = filt.bp(white(rng, n), 300, 700, 2) * env.exp_env(n, 0.06, 0.01) * 0.12 * (1 + np.sin(2 * np.pi * rng.uniform(40, 90) * core.t_(n)))
    return boards * 0.8 + np.pad(plank, (0, n - len(plank))) * 0.55 * soft + (knock + creak) * soft


def _metal(rng, level, soft):
    n = n_(0.4)
    plate = synth.strike(n, 400, 5200, rng, 14, 0.09, 1.3, 0.004) * 0.7
    thud = synth.thump(n, 130, 85, 0.03) * 0.35
    click = synth.click(n, rng, 7000, 0.0008) * 0.6
    return plate * (0.4 + 0.6 * soft) + thud + click * soft


def _gravel(rng, level, soft):
    n = n_(0.22)
    crunch = synth.grains(rng, n, 1500 * (0.7 + 0.6 * rng.random()), 1200, 7500, 0.0006, 0.005, 0.8)
    crunch *= np.minimum(1, core.t_(n) / 0.004) * env.exp_env(n, 0.07)
    thud = synth.thump(n, 90, 60, 0.03) * 0.3
    return crunch * (0.5 + 0.5 * soft) * 0.8 + thud


def _mud(rng, level, soft):
    n = n_(0.3)
    thud = synth.thump(n, 70, 48, 0.05) * 0.8
    sq = filt.bp(white(rng, n), 120, 650, 2) * env.exp_env(n, 0.04, 0.002)
    suck = np.pad(synth.bubbles(rng, n_(0.25), 22, 0.004, 0.014, 0.7), (0, n - n_(0.25)))
    m = n_(0.12)
    lift = np.zeros(n)  # sucking release as the foot comes up
    lift[n_(0.12):n_(0.12) + m] = filt.bp(white(rng, m), 200, 900, 2) * np.sin(np.linspace(0, np.pi, m)) ** 2 * 0.3
    # the sole sinking in and the water pushed out round it: a wet squelch with real mid-range, not only the low thud
    squelch = filt.bp(white(rng, n), 450, 2000, 2) * env.exp_env(n, 0.035, 0.003) * (1 + 0.6 * np.sin(2 * np.pi * rng.uniform(55, 95) * core.t_(n)))
    pops = np.pad(synth.bubbles(rng, n_(0.2), 30, 0.002, 0.007, 0.8), (0, n - n_(0.2))) * 0.5
    return thud + sq * 0.6 + suck * 0.8 + lift + squelch * 0.55 + pops


def _grass(rng, level, soft):
    n = n_(0.25)
    swish = filt.bp(white(rng, n), 700, 3800, 1) * env.exp_env(n, 0.07, 0.02) * 1.6
    blades = filt.lp(synth.grains(rng, n, 300, 1800, 5000, 0.0006, 0.004, 0.5), 6500, 2) * 0.7
    thud = synth.thump(n, 90, 55, 0.035) * 0.5
    return swish + blades * env.exp_env(n, 0.08) + thud


def _water(rng, level, soft):
    n = n_(0.5)
    splash = filt.bp(white(rng, n), 800, 9000, 1) * env.exp_env(n, 0.05, 0.002) * 0.6
    sl = filt.bp(white(rng, n), 100, 500, 2) * env.exp_env(n, 0.14, 0.01) * 0.5
    bub = synth.bubbles(rng, n, 45, 0.0015, 0.01, 0.9)
    drops = synth.grains(rng, n, 120, 1500, 8000, 0.0006, 0.004, 0.6) * env.exp_env(n, 0.2) * 0.4
    return splash + sl + bub + drops


_CONTACT = {"concrete": _concrete, "timber": _timber, "metal": _metal, "gravel": _gravel, "mud": _mud, "grass": _grass,
            "shallow_water": _water}


def step(surface, gait, rng, i):
    g = GAIT[gait]
    n = n_(g.length + 0.15)
    out = np.zeros(n)
    jit = 1 + 0.08 * rng.standard_normal()
    heel = _CONTACT[surface](rng, g.heel, g.soft)
    toe = _CONTACT[surface](rng, g.toe, g.soft * 0.9)
    if gait != "sprint":
        toe = filt.lp(toe, 2400 + 3000 * g.soft, 1)  # the forefoot lands flatter and duller
    core.mix_into(out, heel, 0.0, g.heel * (1 + 0.1 * rng.standard_normal()))
    core.mix_into(out, toe, g.dt * jit, g.toe * (1 + 0.1 * rng.standard_normal()))
    if gait == "sprint":
        push = synth.grains(rng, n_(0.08), 420, 1500, 7000, 0.0005, 0.003, 0.5) * env.exp_env(n_(0.08), 0.02)
        core.mix_into(out, push, g.dt + 0.02, 0.2)
    if g.soft < 0.7:
        out = filt.lp(out, 1800 + 3000 * g.soft, 2)
    out = filt.hp(out, 30, 1) * g.gain
    return core.fade(out, 0, 25)


def gear(load, gait, rng, i):
    """Cloth, straps, buckles and pack, timed to a step. Light is only cloth; medium adds strap creak and a buckle; heavy adds
    magazines knocking, canvas flap and the pack settling on the shoulders."""
    g = GAIT[gait]
    n = n_(g.length + 0.25)
    out = np.zeros(n)
    amp = {"creep": 0.5, "walk": 1.0, "sprint": 1.6}[gait]
    # cloth: oilskin and wool brushing, a swell around the step
    m = n_(0.18)
    cloth = filt.bp(white(rng, m), 900, 5200, 1) * np.sin(np.linspace(0, np.pi, m)) ** 2
    core.mix_into(out, cloth, 0.0, 0.5 * amp)
    if load != "light":
        for k in range(1 if load == "medium" else 2):
            m2 = n_(0.12)
            creak = filt.bp(white(rng, m2), 500, 1400, 3) * np.sin(np.linspace(0, np.pi, m2)) ** 2 * (1 + 0.5 * np.sin(2 * np.pi * rng.uniform(60, 110) * core.t_(m2)))
            core.mix_into(out, creak, rng.uniform(0.0, 0.1), 0.35 * amp)
        for k in range(rng.integers(1, 3) if load == "medium" else rng.integers(2, 5)):
            core.mix_into(out, synth.strike(n_(0.12), 2500, 9000, rng, 7, 0.03), rng.uniform(0.0, g.length), 0.16 * amp * rng.uniform(0.6, 1.2))
    if load == "heavy":
        core.mix_into(out, synth.thump(n_(0.2), 95, 62, 0.045), 0.012, 0.5 * amp)
        flap = filt.bp(white(rng, n_(0.1)), 250, 1100, 2) * env.exp_env(n_(0.1), 0.03, 0.004)
        core.mix_into(out, flap, g.dt * 0.6, 0.5 * amp)
    return core.fade(filt.hp(out, 60, 1), 2, 40)


def _register():
    for s in SURFACES:
        for gt in GAITS:
            cue(f"step.{s}.{gt}", "step", variations=6, trim_db={"creep": -8.0, "walk": 0.0, "sprint": 3.0}[gt])(lambda rng, i, s=s, gt=gt: step(s, gt, rng, i))
    for ld in LOADS:
        for gt in GAITS:
            cue(f"gear.step.{ld}.{gt}", "gear", variations=4,
                trim_db={"creep": -5.0, "walk": 0.0, "sprint": 3.0}[gt] + {"light": -6.0, "medium": -2.0, "heavy": 0.0}[ld])(lambda rng, i, ld=ld, gt=gt: gear(ld, gt, rng, i))


_register()
