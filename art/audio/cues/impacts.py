"""What bullets and bodies do when they arrive: impacts on seven surfaces, ricochets, near misses, hits on flesh and armor,
people falling, and the rig settling after.

Each sound is a few layers that each have a reason to exist: the snap of a bullet stopping, the thing it hit answering in its own
modes (slab, board, plate, ground), the debris or spray it throws, and for bodies the soft mass, the wet slap and the cloth. Highs die
first and every random choice comes from the given rng, so variations differ the way real hits do (which pebble, which board).
"""
import numpy as np

from ..lib import core, env, filt, synth
from ..lib.core import SR, n_, white
from ..lib.gunparts import cloth, jit, place, tap, thud
from . import cue


def burst(rng, dur, lo, hi, tau, attack=0.0003, order=1):
    """Band-limited noise with a fast exponential decay: the stuff impacts are mostly made of."""
    n = n_(dur)
    return filt.bp(white(rng, n), lo, min(hi, SR * 0.45), order) * env.exp_env(n, tau, attack)


def _end(x, tail=0.03, floor_db=-62.0):
    a = np.abs(x)
    keep = np.nonzero(a > a.max() * 10 ** (floor_db / 20))[0]
    end = min(len(x), int(keep[-1]) + n_(tail)) if len(keep) else len(x)
    return core.fade(x[:end], 0, 30)


def _sum(a, b):
    """a + b for arrays of different length (the longer one sets the length)."""
    if len(a) < len(b):
        a, b = b, a
    a = a.copy()
    a[:len(b)] += b
    return a


def _sprinkle(rng, out, count, t0, t1, make, gain, decay_gain=0.5):
    """count small sounds at random times in t0..t1, later ones softer."""
    for _ in range(count):
        t = t0 + (t1 - t0) * rng.random() ** 1.3
        place(out, [(make(), t, gain * (1 - decay_gain * (t - t0) / max(t1 - t0, 1e-6)) * (0.4 + 0.6 * rng.random()))])


# ── impacts ─────────────────────────────────────────────────────────────────────────────────────────────────────

def _snap(rng, level=1.0):
    """The sound of a supersonic bullet stopping dead: a click under a millisecond with a hard edge."""
    n = n_(0.004)
    x = filt.hp(white(rng, n), 2500, 2) * env.exp_env(n, 0.0004, 0.00003)
    return x * level / (np.abs(x).max() + 1e-9)


def impact_concrete(rng, i):
    out = np.zeros(n_(0.5))
    place(out, [(_snap(rng), 0.0, 0.9)])
    k = 1 + 0.08 * rng.standard_normal()
    # the stone itself: a hard crack and a brief mid body, then the slab answering low and dull
    place(out, [(burst(rng, 0.03, 2200, 9500, 0.0022, 0.00008), 0.0003, 1.0), (burst(rng, 0.05, 500, 2800, 0.007), 0.0006, 0.75),
                (synth.modal(n_(0.18), [170 * k, 330 * k, 520 * k], [1, 0.5, 0.25], [0.035, 0.022, 0.014], rng, 0.01), 0.001, 0.45)])
    # chips and dust thrown out: a dozen tiny ticks over a tenth of a second and a hiss of grit
    _sprinkle(rng, out, 5 + int(rng.integers(0, 5)), 0.012, 0.17, lambda: synth.strike(n_(0.03), 2800, 8000, rng, 5, 0.004), 0.28)
    gn = n_(0.2)
    place(out, [(synth.grains(rng, gn, 1200, 3500, 11000, 0.0003, 0.0018, 0.5) * env.exp_env(gn, 0.05, 0.004), 0.01, 0.35)])
    return _end(out)


def impact_mud(rng, i):
    out = np.zeros(n_(0.45))
    place(out, [(_snap(rng), 0.0, 0.18)])
    # a wet thump with no highs at all: ground takes the bullet and sits down on it
    k = 1 + 0.1 * rng.standard_normal()
    place(out, [(synth.thump(n_(0.25), 150 * k, 78 * k, 0.04 * (1 + 0.15 * rng.standard_normal()), 0.02), 0.0006, 1.0),
                (burst(rng, 0.09, 180, 1400, 0.016, 0.0016, 2), 0.0008, 0.9)])
    # clods thrown up land a moment later, each a soft low pat; a squelch rises through the hole
    _sprinkle(rng, out, 3 + int(rng.integers(0, 3)), 0.05, 0.3, lambda: thud(rng, 150 + 120 * rng.random(), 0.012, 0.08, 0.25), 0.3)
    bub = filt.lp(synth.bubbles(rng, n_(0.3), 14, 0.004, 0.012, 0.5), 900, 2)
    place(out, [(bub, 0.02, 0.5)])
    return _end(filt.lp(out, 3500, 2))


def impact_grass(rng, i):
    out = np.zeros(n_(0.4))
    place(out, [(_snap(rng), 0.0, 0.2)])
    # drier than mud: a short dull thump and a puff of stalks and soil, brighter but soft
    k = 1 + 0.1 * rng.standard_normal()
    place(out, [(synth.thump(n_(0.15), 200 * k, 105 * k, 0.022, 0.015), 0.0006, 0.9),
                (burst(rng, 0.08, 800, 5500, 0.018, 0.0035, 1), 0.001, 0.7), (burst(rng, 0.04, 200, 900, 0.01, 0.001), 0.0008, 0.6)])
    gn = n_(0.2)
    place(out, [(synth.grains(rng, gn, 500, 1500, 6500, 0.0006, 0.004, 0.6) * env.exp_env(gn, 0.06, 0.006), 0.012, 0.35)])
    _sprinkle(rng, out, 2 + int(rng.integers(0, 3)), 0.06, 0.25, lambda: thud(rng, 230, 0.009, 0.05, 0.2), 0.18)
    return _end(filt.lp(out, 7000, 2))


def impact_gravel(rng, i):
    out = np.zeros(n_(0.55))
    place(out, [(_snap(rng), 0.0, 0.6)])
    # stones: a crack, then a spray of stones skittering. Each of the dozen discrete ones is its own little ping.
    place(out, [(burst(rng, 0.025, 1800, 8500, 0.003, 0.0001), 0.0003, 0.8), (burst(rng, 0.06, 400, 2600, 0.01), 0.0006, 0.7),
                (synth.thump(n_(0.12), 190, 110, 0.018, 0.01), 0.001, 0.45)])
    gn = n_(0.3)
    place(out, [(synth.grains(rng, gn, 1100, 1700, 9000, 0.0003, 0.002, 0.7) * env.exp_env(gn, 0.08, 0.002), 0.004, 0.6)])
    _sprinkle(rng, out, 8 + int(rng.integers(0, 6)), 0.01, 0.35, lambda: _sum(synth.strike(n_(0.04), 2200, 7500, rng, 4, 0.006),
                                                                                       0.4 * burst(rng, 0.01, 900, 4000, 0.003)), 0.4)
    return _end(out)


def impact_timber(rng, i):
    out = np.zeros(n_(0.5))
    place(out, [(_snap(rng), 0.0, 0.55)])
    k = 1 + 0.07 * rng.standard_normal()
    # a board: the bullet bites in with a hard woody crack, then the plank sings in its low modes and the framing knocks
    place(out, [(burst(rng, 0.03, 1300, 5600, 0.004, 0.0001, 1), 0.0003, 0.9), (burst(rng, 0.05, 300, 1800, 0.01), 0.0006, 0.9),
                (synth.modal(n_(0.3), [190 * k, 335 * k, 560 * k, 880 * k, 1330 * k], [1, 0.8, 0.55, 0.35, 0.2],
                             [0.07, 0.05, 0.035, 0.022, 0.014], rng, 0.02), 0.0008, 0.7)])
    # splinters: three to six hard little ticks as the far face tears out
    _sprinkle(rng, out, 3 + int(rng.integers(0, 4)), 0.008, 0.12, lambda: burst(rng, 0.012, 2200, 7500, 0.0018, 0.0001, 1), 0.5)
    place(out, [(thud(rng, 100, 0.03, 0.15, 0.3), 0.002, 0.35)])
    return _end(out)


def impact_metal(rng, i):
    out = np.zeros(n_(0.6))
    place(out, [(_snap(rng), 0.0, 0.8)])
    k = 1 + 0.06 * rng.standard_normal()
    # a plate struck a hard blow: a flat clank at once, then inharmonic modes ringing, the highest going first, and a dull "bong"
    # of the sheet as a whole. The bullet's own deformation leaves a short crack above it all.
    place(out, [(burst(rng, 0.012, 3000, 10500, 0.0014, 0.00005), 0.0002, 0.6),
                (synth.strike(n_(0.55), 500 * k, 7500, rng, 16, 0.065, 1.28, 0.004), 0.0003, 0.95),
                (synth.modal(n_(0.5), [270 * k, 410 * k], [1, 0.55], [0.08, 0.055], rng, 0.01), 0.0006, 0.35),
                (burst(rng, 0.03, 700, 3200, 0.006), 0.0004, 0.5)])
    return _end(out, 0.05, -66.0)


def impact_water(rng, i):
    out = np.zeros(n_(0.65))
    place(out, [(_snap(rng), 0.0, 0.15)])
    # entry: a slap, a column of water, bubbles climbing in pitch as they rise, drops falling back
    place(out, [(burst(rng, 0.08, 700, 7500, 0.02, 0.0015), 0.0004, 0.75), (burst(rng, 0.05, 150, 800, 0.016, 0.001), 0.001, 0.5)])
    place(out, [(synth.bubbles(rng, n_(0.3), 38, 0.0012, 0.0055, 0.55), 0.012, 0.8)])
    _sprinkle(rng, out, 8 + int(rng.integers(0, 6)), 0.08, 0.5,
              lambda: synth.modal(n_(0.03), [2200 + 2600 * rng.random()], [1.0], [0.007]) * np.minimum(1, core.t_(n_(0.03)) / 0.0005), 0.35)
    gn = n_(0.35)
    place(out, [(synth.grains(rng, gn, 600, 2000, 8000, 0.0004, 0.003, 0.5) * env.exp_env(gn, 0.1, 0.004), 0.02, 0.25)])
    return _end(out)


IMPACT = {"concrete": impact_concrete, "mud": impact_mud, "grass": impact_grass, "gravel": impact_gravel, "timber": impact_timber,
          "metal": impact_metal, "shallow_water": impact_water}
# dB under the group's peak level: a bullet in mud is far quieter than one on steel, though both are normalised to a peak
IMPACT_TRIM = {"concrete": 0.0, "mud": -6.0, "grass": -5.0, "gravel": -2.0, "timber": -2.0, "metal": 0.0, "shallow_water": -3.0}


# ── ricochets ───────────────────────────────────────────────────────────────────────────────────────────────────

def whine(rng, dur, f_start, f_end, tau_glide, depth=0.6, tumble=(22, 38), level=1.0):
    """A ricochet: the bullet leaves tumbling and the ear hears its rotation as a warble on a falling tone that is mostly noise.
    Narrow noise centred on a gliding carrier, plus a faint tone and its harmonic."""
    n = n_(dur)
    t = core.t_(n)
    f = f_end + (f_start - f_end) * np.exp(-t / tau_glide)
    ph = 2 * np.pi * np.cumsum(f) / SR
    nz = filt.lp(white(rng, n), 260, 2)
    nz /= (np.std(nz) + 1e-12)
    tone = 0.45 * np.sin(ph) + 0.12 * np.sin(2 * ph + 0.7)
    car = (nz * 1.4 * np.cos(ph)) + tone
    tr = rng.uniform(*tumble) * (1 - 0.35 * t / dur)
    trem = 1 - depth * (0.5 + 0.5 * np.sin(2 * np.pi * np.cumsum(tr) / SR + rng.uniform(0, 6.28))) ** 1.3
    e = np.minimum(1.0, t / 0.006) * np.exp(-t / (dur * 0.34)) * (1 - 0.0 * t)
    return car * trem * e * level / (np.abs(car).max() + 1e-9)


def rico(surface):
    def fn(rng, i):
        out = np.zeros(n_(0.75))
        base = IMPACT[surface](rng, i)[:n_(0.35)]
        place(out, [(base, 0.0, 0.75)])
        if surface == "concrete":
            w = whine(rng, 0.42, 4200 + 700 * rng.random(), 1500, 0.1, 0.55, (24, 40), 0.9)
        elif surface == "metal":
            w = whine(rng, 0.62, 3800 + 900 * rng.random(), 1250, 0.16, 0.45, (18, 30), 1.0)
            w = w + 0.25 * synth.modal(n_(0.62), [2350 + 200 * rng.random(), 3900], [1, 0.5], [0.12, 0.07], rng, 0.01)
        else:
            w = whine(rng, 0.3, 3300 + 600 * rng.random(), 1700, 0.07, 0.7, (28, 46), 0.55)
        place(out, [(w, 0.006 + 0.006 * rng.random(), 0.95)])
        return _end(out)
    return fn


# ── near misses ────────────────────────────────────────────────────────────────────────────────────────────────

_WHIZ_BANDS = [(600, 1500), (1500, 3000), (3000, 6000), (6000, 12000)]


def _pass_band(rng, dur, lo, hi, tc, width, shift, level=1.0):
    """Noise in one band whose loudness peaks at tc+shift: a bullet passing swells and fades like 1/distance (Lorentzian)."""
    n = n_(dur)
    t = core.t_(n)
    u = t - tc - shift
    amp = np.exp(-np.abs(u) / np.where(u < 0, width * 0.7, width * 1.4))    # quick to arrive, a little slower to go
    return filt.bp(white(rng, n), lo, hi, 2) * amp * level


def _snap_crack(rng, level=1.0):
    """The passing N-wave: positive then negative pressure, a crack with no source because the muzzle is far away."""
    n = n_(0.006)
    x = filt.hp(white(rng, n), 2000, 2) * env.exp_env(n, 0.0007, 0.00002)
    tp = core.t_(n)
    x = x / (np.abs(x).max() + 1e-9) + 1.2 * (np.exp(-((tp - 0.00015) / 0.00007) ** 2) - 0.7 * np.exp(-((tp - 0.0005) / 0.00015) ** 2))
    return x * level / (np.abs(x).max() + 1e-9)


def whiz(kind):
    def fn(rng, i):
        dur = 0.24
        out = np.zeros(n_(dur))
        if kind == "rifle":
            tc, w = 0.05 * jit(rng, 1.0, 0.1), 0.018
            bands = [(lo, hi, s, l) for (lo, hi), s, l in zip(_WHIZ_BANDS, [0.03, 0.01, -0.01, -0.025], [0.5, 0.9, 1.0, 0.6])]
            snap = 1.0
        elif kind == "pistol":
            tc, w = 0.06 * jit(rng, 1.0, 0.1), 0.03
            bands = [(lo, hi, s, l) for (lo, hi), s, l in zip(_WHIZ_BANDS[:3], [0.045, 0.02, 0.0], [0.5, 1.0, 0.5])]
            snap = 0.0
        else:  # shell: many pellets, each its own small pass, so it frays into a rush
            tc, w = 0.06, 0.03
            bands = []
            snap = 0.35
        if kind == "shell":
            for _ in range(9):
                tcp = tc + 0.045 * (rng.random() - 0.3)
                for (lo, hi), s, l in zip(_WHIZ_BANDS[:3], [0.02, 0.005, -0.012], [0.5, 1.0, 0.7]):
                    place(out, [(_pass_band(rng, dur, lo, hi, tcp, 0.012, s, 1.0), 0.0, 0.18 * l)])
                place(out, [(_snap_crack(rng, 0.5), max(0.0, tcp - 0.002), 0.18 * rng.random())])
        else:
            for lo, hi, s, l in bands:
                place(out, [(_pass_band(rng, dur, lo, hi, tc, w, s, 1.0), 0.0, 0.55 * l)])
            # air whipped behind it: a breath in the low mids that peaks just after the pass
            place(out, [(_pass_band(rng, dur, 250, 800, tc, w * 1.6, 0.03, 1.0), 0.0, 0.3)])
        if snap:
            place(out, [(_snap_crack(rng, 1.0), tc - 0.004, snap)])
        return _end(out)
    return fn


# ── bodies ───────────────────────────────────────────────────────────────────────────────────────────────────────

def _flesh(rng, f0, f1, tau, level=1.0, wet=1.0, bright=1.0):
    """The soft mass of a body taking a blow: a low thump, a wet slap of skin and cloth, and a muffled squelch. Most of the
    character is in the mids (200 to 1100 Hz), which a phone speaker can play; the thump under it is felt more than heard."""
    n = n_(0.3)
    out = np.zeros(n)
    j = lambda: 0.002 * rng.random()
    place(out, [(synth.thump(n, f0 * (1 + 0.12 * rng.standard_normal()), f1 * (1 + 0.1 * rng.standard_normal()), tau * (1 + 0.12 * rng.standard_normal()), 0.015), 0.0, 0.8 * level),
                (burst(rng, 0.05, 700, 4200 * bright, 0.007, 0.0006), j(), 0.7 * wet * bright),
                (burst(rng, 0.09, 200, 1100, 0.022 * (1 + 0.2 * rng.standard_normal()), 0.003), 0.002 + j(), 0.95 * wet),
                (synth.modal(n_(0.08), [rng.uniform(260, 520)], [1.0], [0.02]), j(), 0.25 * wet),
                (cloth(rng, 0.05, 300, 2800, 1.0), j(), 0.22)])
    return out


def hit_thorax(rng, i):
    out = np.zeros(n_(0.35))
    place(out, [(_snap(rng), 0.0, 0.25), (_flesh(rng, 170, 90, 0.045, 1.0, 1.0, 0.8), 0.0004, 1.0)])
    place(out, [(synth.modal(n_(0.15), [330 * (1 + 0.1 * rng.standard_normal()), 640], [1, 0.4], [0.03, 0.02]), 0.001, 0.12)])   # the rib cage
    place(out, [(burst(rng, 0.07, 150, 700, 0.025, 0.01), 0.03, 0.2)])   # air forced out
    return _end(out)


def hit_stomach(rng, i):
    out = np.zeros(n_(0.4))
    place(out, [(_snap(rng), 0.0, 0.15), (_flesh(rng, 125, 70, 0.06, 1.0, 1.3, 0.55), 0.0004, 1.0)])
    place(out, [(burst(rng, 0.12, 80, 450, 0.04, 0.012), 0.015, 0.35)])   # a deep, soft rush
    return _end(filt.lp(out, 4800, 2))


def hit_limb(rng, i):
    out = np.zeros(n_(0.3))
    place(out, [(_snap(rng), 0.0, 0.4), (_flesh(rng, 250, 150, 0.028, 0.8, 0.9, 1.1), 0.0004, 1.0)])
    place(out, [(synth.strike(n_(0.05), 1200, 4200, rng, 5, 0.01), 0.0007, 0.35)])   # bone, a short dull tick
    return _end(out)


def hit_head(rng, i):
    out = np.zeros(n_(0.4))
    k = 1 + 0.07 * rng.standard_normal()
    # a skull is a thin hard shell: a sharp crack that rings briefly in 1 to 4 kHz modes over a short, dull thump
    place(out, [(_snap(rng), 0.0, 0.7), (burst(rng, 0.02, 1800, 8000, 0.0025, 0.00008), 0.0003, 0.9),
                (synth.modal(n_(0.1), [1250 * k, 2050 * k, 3150 * k, 4300 * k], [1, 0.8, 0.5, 0.3], [0.014, 0.011, 0.008, 0.006], rng, 0.02), 0.0004, 0.65),
                (_flesh(rng, 210, 130, 0.02, 0.5, 1.2, 0.9), 0.0006, 0.9)])
    return _end(out)


BODY_HIT = {"head": hit_head, "thorax": hit_thorax, "stomach": hit_stomach, "limb": hit_limb}


def hit_armor(rng, i):
    out = np.zeros(n_(0.5))
    k = 1 + 0.08 * rng.standard_normal()
    steel = rng.random() < 0.5   # half the plates are steel and ring, half are ceramic and shatter and thud
    # a plate stopping a round: a hard crack, the plate's own bright ring, spalling fragments hissing off, the carrier absorbing the rest
    place(out, [(_snap(rng), 0.0, 0.8), (burst(rng, 0.02, 2000, 9500, 0.002, 0.00006), 0.0003, 0.9),
                (synth.modal(n_(0.35), [2350 * k, 3820 * k, 5600 * k, 7400 * k], [1, 0.75, 0.5, 0.3],
                             [0.07 if steel else 0.022, 0.05 if steel else 0.016, 0.03 if steel else 0.011, 0.02 if steel else 0.008], rng, 0.015), 0.0004, 0.6),
                (synth.thump(n_(0.2), 135 * k, 70, 0.04, 0.012), 0.0006, 0.95),
                (burst(rng, 0.06, 250, 1900, 0.014, 0.002), 0.001, 0.6), (cloth(rng, 0.06, 200, 2600, 1.0), 0.0, 0.2)])
    gn = n_(0.12)
    place(out, [(synth.grains(rng, gn, 900 if not steel else 300, 3000, 10500, 0.0002, 0.0012, 0.5) * env.exp_env(gn, 0.04), 0.004, 0.35)])
    if steel:
        place(out, [(synth.strike(n_(0.3), 800, 5500, rng, 12, 0.08, 1.25, 0.004), 0.0004, 0.35)])
    return _end(out)


# ── falling ────────────────────────────────────────────────────────────────────────────────────────────────────

_SURF_FALL = {"soft": dict(lp=1300, slap=0.25, ring=0.0, damp=1.4), "hard": dict(lp=9000, slap=1.0, ring=1.0, damp=0.8),
              "wet": dict(lp=3500, slap=0.4, ring=0.0, damp=1.2)}


def _contact(rng, surf, weight, at, out, size=1.0):
    """One part of a body arriving on the ground: a thump, and what the ground adds: a slap on hard, a mud pat, a splash."""
    s = _SURF_FALL[surf]
    f0 = 150 * size ** -0.4 / s["damp"] ** 0.5
    place(out, [(synth.thump(n_(0.3), f0 * (1 + 0.07 * rng.standard_normal()), f0 * 0.55, 0.06 * s["damp"] * size ** 0.5, 0.02), at, 1.0 * weight),
                (burst(rng, 0.05, 250, 1600, 0.01 * s["damp"], 0.001), at, 0.45 * weight)])
    if surf == "hard":
        place(out, [(burst(rng, 0.03, 900, 6500, 0.004, 0.0002), at, 0.6 * weight * s["slap"]),
                    (synth.modal(n_(0.2), [420 * (1 + 0.1 * rng.random()), 1250], [1, 0.4], [0.05, 0.03]), at, 0.12 * weight)])
    elif surf == "wet":
        place(out, [(burst(rng, 0.25, 500, 6500, 0.08, 0.004), at, 0.5 * weight),
                    (synth.bubbles(rng, n_(0.35), 30, 0.0015, 0.007, 0.4), at + 0.02, 0.6 * weight)])
    else:
        place(out, [(burst(rng, 0.08, 150, 900, 0.03, 0.004), at, 0.3 * weight)])


def fall(direction, surf):
    def fn(rng, i):
        out = np.zeros(n_(1.1))
        # a few tenths of a second of cloth and rig rushing as the body goes over, then the first contact
        rush = 0.13 * jit(rng, 1.0, 0.15)
        place(out, [(cloth(rng, rush + 0.1, 150, 2100, 1.0, lambda u: np.clip(u * 1.5, 0, 1) ** 1.2 * (1 - 0.3 * u), 1.0), 0.0, 0.32)])
        t = rush
        if direction == "back":
            # sit, then the whole back, pack and skull last
            _contact(rng, surf, 0.55, t - 0.05, out, 0.8)
            _contact(rng, surf, 1.0, t, out, 1.3)
            _contact(rng, surf, 0.55, t + 0.085 * jit(rng, 1.0, 0.1), out, 0.45)
        elif direction == "front":
            # both knees, then the chest, hands slapping a little before it
            _contact(rng, surf, 0.55, t - 0.07, out, 0.7)
            place(out, [(burst(rng, 0.03, 600, 4000, 0.005, 0.0004), t - 0.02, 0.28 if surf == "hard" else 0.1)])
            _contact(rng, surf, 1.0, t + 0.03, out, 1.2)
            _contact(rng, surf, 0.3, t + 0.11, out, 0.45)
        else:
            # a hip, then the shoulder, then an arm swinging in behind
            _contact(rng, surf, 0.75, t - 0.03, out, 1.0)
            _contact(rng, surf, 0.9, t + 0.05 * jit(rng, 1.0, 0.1), out, 1.0)
            _contact(rng, surf, 0.35, t + 0.14, out, 0.4)
        # a last roll of cloth settling
        place(out, [(cloth(rng, 0.25, 180, 1800, 1.0, lambda u: (1 - u) ** 2 * np.minimum(1, u * 14), 1.0), t + 0.1, 0.12)])
        return _end(filt.lp(out, _SURF_FALL[surf]["lp"], 2), 0.05)
    return fn


def gear(kind):
    def fn(rng, i):
        heavy = kind == "heavy"
        out = np.zeros(n_(0.9 if heavy else 0.5))
        place(out, [(cloth(rng, 0.2 if heavy else 0.14, 160, 1900, 1.0, lambda u: np.sin(np.pi * u) ** 1.4, 1.0), 0.0, 0.5)])
        # buckles and tin: a few small hard parts sliding and knocking
        _sprinkle(rng, out, 7 if heavy else 3, 0.02, 0.5 if heavy else 0.26,
                  lambda: tap(rng, 0.3 + 0.5 * rng.random(), 0.8, 0.014, 1200, 6000, 7), 0.55 if heavy else 0.45)
        if heavy:
            # the pack coming down on top of itself, tins and magazines knocking about inside, then the strap flopping
            place(out, [(thud(rng, 85, 0.06, 0.3, 0.3), 0.05, 0.8), (burst(rng, 0.1, 100, 900, 0.03, 0.003), 0.05, 0.4),
                        (synth.modal(n_(0.25), [380, 690, 1140], [1, 0.6, 0.4], [0.09, 0.06, 0.04], rng, 0.03), 0.06, 0.2)])
            _sprinkle(rng, out, 4, 0.12, 0.6, lambda: synth.strike(n_(0.08), 700, 4200, rng, 8, 0.025), 0.35)
            place(out, [(thud(rng, 130, 0.025, 0.12, 0.2), 0.33 + 0.08 * rng.random(), 0.35)])
        return _end(out, 0.05)
    return fn


def _register():
    for s, f in IMPACT.items():
        cue(f"impact.{s}", "impact", variations=4, trim_db=IMPACT_TRIM[s])(f)
    for s in ("concrete", "metal", "gravel"):
        cue(f"impact.{s}.rico", "impact", variations=3, trim_db=-1.0)(rico(s))
    for k in ("pistol", "rifle", "shell"):
        cue(f"miss.whiz.{k}", "miss", variations=3, trim_db={"pistol": -4.0, "rifle": 0.0, "shell": -2.0}[k])(whiz(k))
    for p, f in BODY_HIT.items():
        cue(f"body.hit.{p}", "body.hit", variations=4, trim_db={"head": 0.0, "thorax": -1.0, "stomach": -3.0, "limb": -2.0}[p])(f)
    cue("body.armor", "body.hit", variations=4, trim_db=0.0)(hit_armor)
    for d in ("back", "front", "side"):
        for s in ("soft", "hard", "wet"):
            cue(f"body.fall.{d}.{s}", "body.fall", variations=3, trim_db={"soft": -3.0, "hard": 0.0, "wet": -1.0}[s])(fall(d, s))
    for k in ("light", "heavy"):
        cue(f"body.gear.{k}", "body.gear", variations=3, trim_db=0.0 if k == "heavy" else -4.0)(gear(k))


_register()
