"""Things that are touched, opened, searched, healed, turned and rung: doors, containers, items, meds, straps, the sluice, the bell.

Every sound here is a short sequence of contacts. A contact is a hard click (the part that touches), a body resonance (what it
touches: a panel, a lid, a drawer) and sometimes friction (a hinge, a zip, cloth). The primitives below make those three things
and the cues only decide what touches what, in which order, how hard and how long it takes; every number that a person would
never repeat exactly is drawn from the cue's own rng, so variations really differ in timing and pitch, not only in noise.
"""
import numpy as np

from ..lib import core, env, filt, room, synth
from ..lib.core import SR, n_, t_, white
from . import cue


# --- primitives ---------------------------------------------------------------------------------------------------------------

class Snd(np.ndarray):
    """A sound whose + pads the shorter operand with silence, so layers of different lengths can simply be added."""

    def __add__(self, o):
        a, b = np.asarray(self), np.asarray(o)
        out = np.zeros(max(len(a), len(b)))
        out[:len(a)] += a
        out[:len(b)] += b
        return out.view(Snd)
    __radd__ = __add__


def _s(x):
    return np.asarray(x).view(Snd)


def _c(x):
    """A contact (click, strike, knock): peak 1, so a layer gain of 0.5 means half as loud as the full strike."""
    x = np.asarray(x)
    return (x / (np.abs(x).max() + 1e-12)).view(Snd)


def _t(x, rms=0.22):
    """A texture (creak, rustle, scrape, water): level set by RMS over the part that sounds, so it can be balanced against contacts."""
    x = np.asarray(x)
    a = np.abs(x)
    act = a > a.max() * 0.08
    return (x * (rms / (np.sqrt(np.mean(x[act] ** 2)) + 1e-12))).view(Snd)


def buf(dur):
    return np.zeros(n_(dur))


def put(b, x, t=0.0, g=1.0):
    core.mix_into(b, x, t, g)
    return b


def bn(rng, n, lo, hi, order=2):
    return _s(filt.bp(white(rng, n), lo, min(hi, 20000.0), order))


def tick(rng, lo, hi, tau, dur=None):
    """A tiny hard contact: band noise with a near-instant attack and a very fast decay."""
    n = n_(dur or max(0.004, tau * 9))
    return _c(bn(rng, n, lo, hi, 1) * env.exp_env(n, tau, 0.00012))


def ping(rng, f, decay, partials=((1.0, 1.0), (2.76, 0.5), (5.4, 0.3), (8.9, 0.15)), jitter=0.004, dur=None):
    """A small thing struck that rings: glass, brass tag, key, spoon. Inharmonic partials, the upper ones dying sooner."""
    n = n_(dur or decay * 5)
    fr = [f * r * (1 + jitter * rng.standard_normal()) for r, _ in partials]
    am = [a * (0.7 + 0.6 * rng.random()) for _, a in partials]
    dc = [decay / (1.0 + 0.55 * k) for k in range(len(partials))]
    return _c(synth.modal(n, fr, am, dc) + tick(rng, f * 2, f * 8, 0.0008) * 0.35)


def hit(rng, lo, hi, dur, decay, count=10, stretch=1.35, click=0.35, jitter=0.01):
    """Something hard and metallic struck once: stiff-bar modes between lo and hi plus the click of the strike."""
    n = n_(dur)
    return _c(synth.strike(n, lo, hi, rng, count, decay, stretch, jitter) + click * synth.click(n, rng, hi * 0.7, 0.0007))


def knock(rng, f0, dur, damp=1.0, ratios=(1.0, 1.59, 2.14, 2.65, 3.6), body=0.5):
    """A hollow or wooden body struck: low modes with moderate damping, a short contact tick on top."""
    n = n_(dur)
    k = 1 + 0.04 * rng.standard_normal()
    fr = [f0 * r * k * (1 + 0.02 * rng.standard_normal()) for r in ratios]
    am = [1.0 / (1 + 0.5 * i) for i in range(len(ratios))]
    dc = [0.09 * damp / (1 + 0.45 * i) for i in range(len(ratios))]
    x = synth.modal(n, fr, am, dc)
    return _c(x + tick(rng, f0 * 3, f0 * 14, 0.0014, dur) * body * 0.7 if body else x)


def thud(rng, f, dur, tau=0.05):
    n = n_(dur)
    return _c(synth.thump(n, f * 1.4, f, tau) + bn(rng, n, f * 0.8, f * 5, 1) * env.exp_env(n, tau * 0.35, 0.002) * 0.25)


def creak(rng, dur, f0, f1, formants, q=10.0, rough=0.35, swell=0.4, attack=0.12):
    """Stick-slip friction: a hinge, a rusted spindle, a nail leaving wood. Irregular slips (the rate glides f0 to f1) ring a few
    resonances (formants: [(Hz, gain)]); the bow pressure wanders, so the pitch and loudness never settle into a tone."""
    n = n_(dur)
    t = np.arange(n) / SR
    glide = t / dur
    glide = glide * glide * (3 - 2 * glide)
    wob = env.smooth_random(rng, n, 6.0, 1.0, periodic=False) - 0.5
    rate = (f0 + (f1 - f0) * glide) * (1.0 + 1.1 * rough * wob)
    ph = np.cumsum(np.maximum(rate, 5.0)) / SR
    idx = np.nonzero(np.diff(np.floor(ph)) > 0)[0] + 1
    imp = np.zeros(n)
    imp[idx] = rng.uniform(0.35, 1.0, len(idx)) * np.where(rng.random(len(idx)) < 0.15, -1.0, 1.0)
    y = sum(g * filt.resonator(imp, f * (1 + 0.01 * rng.standard_normal()), q) for f, g in formants)
    y = filt.lp(y, max(f for f, _ in formants) * 2.0, 2)     # a band-pass has skirts; a hinge does not squeal at 10 kHz
    pressure = 0.25 + 0.75 * env.smooth_random(rng, n, 3.0, 1.8, periodic=False)
    shape = np.minimum(1.0, t / (attack * dur)) * np.minimum(1.0, (dur - t) / (swell * dur)) ** 0.8
    return _t(y * pressure * np.clip(shape, 0, 1))


def rustle(rng, dur, lo, hi, density=300.0, tau=(0.0004, 0.004), shape="swell", clump=2.0, sigma=0.8):
    """Cloth, paper, bags: many tiny grains, in clumps (the hand moves, stops, moves) under a swell or a decay."""
    n = n_(dur)
    x = synth.grains(rng, n, density, lo, hi, tau[0], tau[1], sigma)
    clumps = env.smooth_random(rng, n, 9.0, 2.0, periodic=False) ** clump
    t = np.arange(n) / SR
    if shape == "swell":
        e = np.sin(np.pi * np.clip(t / dur, 0, 1)) ** 1.2
    elif shape == "decay":
        e = np.exp(-t / (dur / 3.0)) * np.minimum(1.0, t / 0.004)
    else:
        e = np.minimum(1.0, t / 0.01) * np.minimum(1.0, (dur - t) / 0.02)
    return _t(x * clumps * e)


def scrape(rng, dur, f, q=3.0, speed=1.0, rough=1.0):
    """Sliding friction between two hard surfaces: noise through a resonance, pulsing as it grips and lets go."""
    n = n_(dur)
    t = np.arange(n) / SR
    grip = np.clip(env.smooth_random(rng, n, 45 * speed, rough * 2.0, periodic=False) * 1.6 - 0.25, 0, 1)
    x = white(rng, n)
    w = env.smooth_random(rng, n, 3.0, 1.0, periodic=False)   # the resonance drifts between two centres as the grip changes
    y = (1 - w) * filt.resonator(x, f * 0.92, q) + w * filt.resonator(x, f * 1.08, q)
    return _t(y * grip * np.minimum(1.0, t / 0.02) * np.minimum(1.0, (dur - t) / 0.04))


def whoosh(rng, dur, lo=200.0, hi=2200.0, peak=0.45):
    n = n_(dur)
    t = np.arange(n) / SR
    e = np.sin(np.pi * np.clip(t / dur, 0, 1) ** (peak * 2 + 0.2)) ** 2
    return _t(bn(rng, n, lo, hi, 2) * e)


def zipper(rng, dur, r0=220.0, r1=420.0, bright=1.0):
    """A zip pulled: teeth are impulses at a rate that climbs with the pull, ringing small resonances, over a slider hiss."""
    n = n_(dur)
    t = np.arange(n) / SR
    rate = (r0 + (r1 - r0) * np.minimum(1.0, t / dur * 1.6)) * (1 + 0.06 * (env.smooth_random(rng, n, 8.0, 1.0, periodic=False) - 0.5))
    ph = np.cumsum(rate) / SR
    idx = np.nonzero(np.diff(np.floor(ph)) > 0)[0] + 1
    imp = np.zeros(n)
    imp[idx] = rng.uniform(0.5, 1.0, len(idx))
    y = filt.resonator(imp, 3100 * bright, 5) + 0.7 * filt.resonator(imp, 5200 * bright, 7) + 0.5 * filt.resonator(imp, 1700, 4)
    y += bn(rng, n, 1800, 6500, 1) * 0.16 * (0.5 + env.smooth_random(rng, n, 10.0, 1.0, periodic=False))
    return _t(y * np.minimum(1.0, t / 0.012) * np.minimum(1.0, (dur - t) / 0.02))


def rattle(rng, dur, count, lo, hi, tau=0.02, decay=True):
    """Loose small hard things settling: count strikes at random times, each a different small modal hit."""
    out = buf(dur)
    ts = np.sort(rng.uniform(0, dur * 0.85, count))
    if decay:
        ts = dur * 0.85 * (1 - np.sort(rng.random(count)) ** 1.6)[::-1]
        ts = np.sort(ts)
    for k, tt in enumerate(ts):
        g = (rng.uniform(0.4, 1.0)) * (1.0 - 0.6 * tt / dur if decay else 1.0)
        put(out, hit(rng, lo * rng.uniform(0.8, 1.3), hi * rng.uniform(0.8, 1.2), 0.1, tau, 6, 1.3, 0.5), tt, g)
    return _s(out)


def water_roar(rng, dur, f_lo=150.0, f_hi=3000.0, turbulence=0.5):
    n = n_(dur)
    x = core.shaped_noise(rng, n, lambda f: 1.0 / np.sqrt(f) / (1.0 + (f / f_hi) ** 2) / (1.0 + (f_lo / f) ** 2))
    return _t(x * (1.0 - turbulence + turbulence * env.smooth_random(rng, n, 7.0, 2.0, periodic=False) * 1.6))


def wrapped(b, n):
    """Fold the part of b that runs past n back onto the start: a loop whose last event rings into its first."""
    out = b[:n].copy()
    ex = b[n:]
    while len(ex):
        m = min(n, len(ex))
        out[:m] += ex[:m]
        ex = ex[m:]
    return out


def squash(x, crest_db=17.0):
    """Contacts have huge peaks; the file is levelled by its peak, so a single click would leave the body of the sound 25 dB down.
    Soft-clip anything more than crest_db over the RMS of the loud part (a real recording is compressed by the ear and the mic too)."""
    a = np.abs(x)
    loud = a[a > a.max() * 0.05]
    thr = (np.sqrt(np.mean(loud ** 2)) if len(loud) else a.max()) * 10 ** (crest_db / 20)
    return thr * np.tanh(x / thr) if thr < a.max() else x


def finish(x, hp=40.0, fade_ms=25.0, crest_db=17.0):
    live = np.nonzero(np.abs(x) > np.abs(x).max() * 10 ** (-64 / 20))[0]
    x = x[:live[-1] + n_(0.03)] if len(live) else x
    return core.fade(squash(filt.hp(np.asarray(x), hp, 1), crest_db), 0.5, fade_ms)


# --- doors --------------------------------------------------------------------------------------------------------------------

def _latch(rng, metal, soft=1.0):
    """A door latch: the bolt hitting the keeper, and the keeper plate answering."""
    x = hit(rng, 900 if metal else 1500, 4200 if metal else 5200, 0.14, 0.025 if metal else 0.012, 8, 1.35, 0.5)
    x = x + knock(rng, 380 if not metal else 520, 0.12, 0.35, body=0.0) * 0.5
    return x * soft


def _panel(rng, metal, force=1.0):
    """The door leaf itself ringing when something stops it."""
    if metal:
        return hit(rng, 120, 3600, 0.8, 0.28, 16, 1.3, 0.25) * 0.9 * force + thud(rng, 65, 0.25) * 0.5 * force
    return (knock(rng, 92 * rng.uniform(0.92, 1.1), 0.4, 1.0, (1.0, 1.62, 2.5, 3.3, 4.7), body=0.5) * 0.9 + thud(rng, 58, 0.2, 0.05) * 0.4) * force


def door(metal, action, rng, i):
    b = buf(2.0)
    f_lo, f_hi = (170, 330) if metal else (70, 150)
    forms = ([(780, 1.0), (1650, 0.8), (3100, 0.5)] if metal else [(310, 1.0), (720, 0.7), (1300, 0.4)])
    if action == "open":
        put(b, _latch(rng, metal, 0.8), 0.0)
        d = rng.uniform(0.55, 1.0) * (1.15 if metal else 1.0)
        put(b, creak(rng, d, f_lo * rng.uniform(0.9, 1.1), f_hi * rng.uniform(0.9, 1.2), forms, 14 if metal else 9, 0.4, 0.35, 0.1), 0.06, 0.8)
        put(b, whoosh(rng, d * 0.8, 150, 1500), 0.1, 0.12)
        put(b, _panel(rng, metal, 0.4), 0.06 + d, 0.8)
    elif action == "close":
        sw = rng.uniform(0.25, 0.4)
        put(b, whoosh(rng, sw, 180, 2400, 0.7), 0.0, 0.25)
        put(b, creak(rng, sw * 0.8, f_hi * 1.2, f_hi * 1.5, forms, 10, 0.5, 0.5, 0.05), 0.0, 0.25 if not metal else 0.35)
        put(b, _panel(rng, metal, 1.0), sw, 1.0)
        put(b, _latch(rng, metal, 0.9), sw + 0.004, 0.8)
        put(b, rattle(rng, 0.25, 4, 1200, 4500, 0.012), sw + 0.03, 0.2)
    elif action == "unlock":
        put(b, rattle(rng, 0.18, 3, 2800, 8000, 0.04, decay=False), 0.0, 0.25)       # keys swinging on the ring
        k = int(rng.integers(5, 9))
        t0 = 0.17
        for j in range(k):                                                          # pins lifting one by one
            put(b, tick(rng, 2200, 6500, 0.0012 + 0.0004 * rng.random()), t0, 0.25 + 0.55 * j / k)
            t0 += rng.uniform(0.012, 0.03)
        put(b, scrape(rng, 0.13, 2400, 5, 1.5), t0, 0.2)
        t0 += 0.14
        put(b, hit(rng, 500, 2600, 0.3, 0.06, 8, 1.4, 0.6) * 0.9 + knock(rng, 150 if metal else 190, 0.2, 0.5, body=0.0) * 0.7, t0, 1.0)  # bolt clunk
        put(b, scrape(rng, 0.09, 1600, 4, 2.0), t0 + 0.01, 0.15)
        put(b, tick(rng, 3000, 8000, 0.002), t0 + 0.21, 0.35)                       # spring settling
    else:  # rattle: a locked handle shaken
        k = int(rng.integers(3, 6))
        t0 = 0.0
        for j in range(k):
            g = 1.0 - 0.13 * j + 0.1 * rng.standard_normal()
            put(b, _latch(rng, metal, 0.9), t0, max(g, 0.3))
            put(b, knock(rng, 600 if metal else 800, 0.1, 0.3, body=0.0) * 0.4, t0 + 0.012, max(g, 0.3))
            put(b, _panel(rng, metal, 0.12), t0, max(g, 0.3))
            t0 += rng.uniform(0.07, 0.19) * (1.0 + 0.1 * j)
        put(b, rattle(rng, 0.3, 5, 1500, 5000, 0.015), t0, 0.15)
    return finish(b)


# --- containers ---------------------------------------------------------------------------------------------------------------

def _snap(rng, size=1.0, plastic=False):
    """A spring clasp or buckle snapping: two quick contacts a few ms apart."""
    if plastic:
        a = hit(rng, 1600, 6500, 0.07, 0.008, 6, 1.25, 0.8) + knock(rng, 700, 0.07, 0.3, body=0.0) * 0.3
    else:
        a = hit(rng, 1100 / size, 6000, 0.12, 0.02, 9, 1.35, 0.6)
    out = buf(0.14)
    put(out, a, 0.0)
    put(out, hit(rng, 1700 / size, 7000, 0.09, 0.012, 6, 1.3, 0.5), 0.009 + 0.004 * rng.random(), 0.65)
    return out


def _lid(rng, mass, material):
    """A lid falling or being laid: body resonance of the whole box. mass: 0.4 light plastic .. 2 big wooden crate."""
    f = {"plastic": 210, "wood": 120, "metal": 170, "cloth": 90}[material] / mass ** 0.5
    if material == "cloth":
        return thud(rng, 85, 0.18, 0.04) * 0.4 + bn(rng, n_(0.14), 300, 1800, 1) * env.exp_env(n_(0.14), 0.03, 0.004) * 0.6
    if material == "metal":
        return hit(rng, 200, 4200, 0.6, 0.22 * mass, 14, 1.3, 0.3) * 0.8 + thud(rng, f * 0.45, 0.2) * 0.5
    return knock(rng, f, 0.35, 0.5 * mass ** 0.3, (1.0, 1.7, 2.4, 3.3), 0.6) + thud(rng, f * 0.4, 0.2, 0.05) * 0.5


def box(kind, action, rng, i):
    b = buf(2.4)
    op = action == "open"
    if kind == "jacket":          # pockets: zip, flap, a pocket button
        if op:
            put(b, zipper(rng, rng.uniform(0.22, 0.34), 260, 380), 0.0, 0.6)
            put(b, rustle(rng, 0.4, 700, 5500, 380, shape="swell"), 0.1, 0.75)
            put(b, tick(rng, 2000, 7000, 0.002), 0.05, 0.4)
        else:
            put(b, rustle(rng, 0.3, 700, 5000, 300, shape="decay"), 0.0, 0.6)
            put(b, zipper(rng, rng.uniform(0.2, 0.3), 380, 250), 0.12, 0.55)
            put(b, _snap(rng, 0.6, True), 0.4, 0.5)
    elif kind == "duffle":        # long canvas zip and heavy canvas
        d = rng.uniform(0.6, 0.85)
        if op:
            put(b, zipper(rng, d, 190, 330, 0.9), 0.0, 0.8)
            put(b, rustle(rng, 0.55, 300, 3200, 220, shape="swell"), 0.25, 0.8)
            put(b, thud(rng, 80, 0.2, 0.04), d, 0.35)
        else:
            put(b, thud(rng, 80, 0.2, 0.04), 0.0, 0.5)
            put(b, rustle(rng, 0.35, 300, 3000, 200, shape="decay"), 0.02, 0.6)
            put(b, zipper(rng, d, 330, 190, 0.9), 0.3, 0.8)
    elif kind == "crate":         # wood: nails squeal as the lid is levered, a dry crack, the lid knocked aside
        if op:
            put(b, creak(rng, rng.uniform(0.35, 0.55), 1500, 2400, [(1900, 1.0), (3300, 0.6), (900, 0.5)], 18, 0.55, 0.3, 0.08), 0.0, 0.7)
            put(b, hit(rng, 600, 3600, 0.1, 0.012, 7, 1.3, 1.0), 0.45, 0.9)       # the crack
            put(b, _lid(rng, 1.7, "wood"), 0.5, 0.9)
            put(b, rattle(rng, 0.4, 4, 400, 1500, 0.03), 0.6, 0.25)
        else:
            put(b, _lid(rng, 1.7, "wood"), 0.0, 1.0)
            put(b, hit(rng, 700, 3200, 0.08, 0.01, 6, 1.3, 1.0), 0.0, 0.5)
            put(b, tick(rng, 900, 2500, 0.004), 0.08, 0.4)
    elif kind == "weapon_box":    # big plastic hard case, two latches, a seal
        if op:
            put(b, _snap(rng, 1.3), 0.0, 1.0)
            put(b, _snap(rng, 1.3), 0.11 + 0.03 * rng.random(), 0.9)
            put(b, creak(rng, 0.3, 380, 520, [(950, 1.0), (1800, 0.5)], 14, 0.35, 0.4, 0.1), 0.3, 0.25)
            put(b, bn(rng, n_(0.22), 1500, 7000, 1) * env.exp_env(n_(0.22), 0.06, 0.01), 0.3, 0.14)    # the seal letting go
            put(b, _lid(rng, 1.3, "plastic"), 0.62, 0.55)
        else:
            put(b, _lid(rng, 1.3, "plastic"), 0.0, 1.0)
            put(b, bn(rng, n_(0.1), 1500, 6000, 1) * env.exp_env(n_(0.1), 0.03, 0.005), 0.01, 0.15)
            put(b, _snap(rng, 1.3), 0.22, 0.9)
            put(b, _snap(rng, 1.3), 0.34 + 0.03 * rng.random(), 0.9)
    elif kind == "med_case":      # small plastic case with vials inside
        if op:
            put(b, _snap(rng, 0.5, True), 0.0, 0.8)
            put(b, _snap(rng, 0.5, True), 0.08 + 0.02 * rng.random(), 0.7)
            put(b, _lid(rng, 0.45, "plastic"), 0.3, 0.45)
            put(b, rattle(rng, 0.45, 6, 3000, 9000, 0.03), 0.28, 0.35)         # vials and blister strips
            put(b, ping(rng, 3300, 0.08), 0.34, 0.2)
        else:
            put(b, rattle(rng, 0.2, 3, 3000, 9000, 0.02), 0.0, 0.2)
            put(b, _lid(rng, 0.45, "plastic"), 0.08, 0.7)
            put(b, _snap(rng, 0.5, True), 0.22, 0.8)
            put(b, _snap(rng, 0.5, True), 0.3 + 0.02 * rng.random(), 0.7)
    elif kind == "toolbox":       # steel box, latch pop, tools shifting in a tray
        if op:
            put(b, _snap(rng, 1.0), 0.0, 1.0)
            put(b, _lid(rng, 0.9, "metal"), 0.12, 0.8)
            put(b, rattle(rng, 0.6, 9, 800, 6500, 0.05), 0.12, 0.7)
            put(b, scrape(rng, 0.25, 2200, 4, 1.2), 0.5, 0.25)
        else:
            put(b, scrape(rng, 0.22, 2200, 4, 1.2), 0.0, 0.25)
            put(b, _lid(rng, 0.9, "metal"), 0.28, 1.0)
            put(b, rattle(rng, 0.3, 5, 800, 6500, 0.05), 0.3, 0.45)
            put(b, _snap(rng, 1.0), 0.42, 0.9)
    elif kind == "file_cabinet":  # steel drawer rolling on rails
        d = rng.uniform(0.35, 0.55)
        if op:
            put(b, _snap(rng, 1.1), 0.0, 0.7)
            put(b, scrape(rng, d, 1400, 2.5, 0.8, 0.6), 0.03, 0.55)
            put(b, bn(rng, n_(d), 80, 380, 1) * env.exp_env(n_(d), d * 0.8, 0.05), 0.03, 0.45)     # wheel rumble
            put(b, hit(rng, 300, 3000, 0.5, 0.15, 12, 1.3, 0.7), 0.03 + d, 1.0)                      # drawer hits its stop
            put(b, rattle(rng, 0.5, 6, 500, 4500, 0.05), 0.04 + d, 0.4)
        else:
            put(b, scrape(rng, d * 0.7, 1400, 2.5, 0.9, 0.6), 0.0, 0.55)
            put(b, bn(rng, n_(d), 80, 380, 1) * env.exp_env(n_(d), d * 0.5, 0.01), 0.0, 0.5)
            put(b, hit(rng, 250, 3400, 0.6, 0.18, 14, 1.3, 0.7), d * 0.7, 1.0)
            put(b, thud(rng, 70, 0.2), d * 0.7, 0.5)
            put(b, _snap(rng, 1.1), d * 0.7 + 0.03, 0.6)
    elif kind == "pc":            # a computer case: side panel slides, fan stirs, screws shift
        if op:
            put(b, _snap(rng, 0.8), 0.0, 0.7)
            put(b, scrape(rng, 0.4, 3200, 3, 0.8, 0.7), 0.08, 0.4)
            put(b, hit(rng, 500, 5200, 0.25, 0.05, 10, 1.3, 0.5), 0.5, 0.6)
            put(b, rattle(rng, 0.4, 5, 2500, 8000, 0.03), 0.5, 0.2)
            put(b, bn(rng, n_(0.5), 300, 1800, 2) * env.exp_env(n_(0.5), 0.2, 0.04), 0.45, 0.06)  # fan coasting
        else:
            put(b, scrape(rng, 0.35, 3200, 3, 0.8, 0.7), 0.0, 0.4)
            put(b, hit(rng, 500, 5200, 0.25, 0.05, 10, 1.3, 0.5), 0.36, 0.8)
            put(b, _snap(rng, 0.8), 0.42, 0.8)
    else:                         # safe: lever, bolts, a very heavy door
        if op:
            put(b, hit(rng, 300, 3500, 0.5, 0.1, 10, 1.4, 0.6), 0.0, 0.7)
            for j in range(3):                                                         # bolts drawing back
                put(b, hit(rng, 180, 2600, 0.5, 0.14, 12, 1.4, 0.5) + thud(rng, 55, 0.2) * 0.7, 0.18 + 0.15 * j + 0.02 * rng.random(), 0.9 - 0.1 * j)
            put(b, creak(rng, 0.9, 35, 60, [(150, 1.0), (330, 0.7), (680, 0.4)], 10, 0.4, 0.4, 0.1), 0.75, 0.55)
            put(b, thud(rng, 48, 0.4, 0.1), 1.6, 0.5)
        else:
            put(b, creak(rng, 0.5, 60, 38, [(150, 1.0), (330, 0.7)], 10, 0.4, 0.4, 0.1), 0.0, 0.4)
            put(b, thud(rng, 45, 0.5, 0.1), 0.5, 1.0)
            put(b, hit(rng, 120, 2400, 0.7, 0.25, 14, 1.35, 0.3), 0.5, 0.8)
            for j in range(3):
                put(b, hit(rng, 180, 2600, 0.5, 0.14, 12, 1.4, 0.5) + thud(rng, 55, 0.2) * 0.7, 0.75 + 0.14 * j + 0.02 * rng.random(), 0.9 - 0.1 * j)
            put(b, hit(rng, 300, 3500, 0.5, 0.1, 10, 1.4, 0.6), 1.3, 0.6)
    return finish(b)


# --- searching and what comes out ---------------------------------------------------------------------------------------------

def search_rustle(material, rng, i):
    d = rng.uniform(0.22, 0.36)
    if material == "cloth":
        x = rustle(rng, d, 600, 4800, 350, shape="swell") + tick(rng, 500, 1800, 0.01) * 0.2
    elif material == "metal":
        x = buf(d)
        for _ in range(int(rng.integers(3, 6))):
            put(x, hit(rng, 1200, 7500, 0.08, 0.02, 6, 1.3, 0.5), rng.uniform(0, d * 0.8), rng.uniform(0.3, 1.0))
        put(x, scrape(rng, d * 0.7, 3000, 3, 1.5), 0.0, 0.18)
    elif material == "paper":
        x = rustle(rng, d, 2500, 10500, 1100, (0.0002, 0.0018), "swell", 2.4, 1.0)
    else:
        x = scrape(rng, d, 900, 2, 0.8, 0.9) * 0.9 + rustle(rng, d, 400, 2500, 90, (0.001, 0.006), "swell") * 0.4
        put(x, knock(rng, 220 * rng.uniform(0.8, 1.3), 0.15, 0.5), rng.uniform(0.0, d * 0.7), 0.35)
    return core.fade(finish(x, 60.0, 30.0), 0, 40)


def search_reveal(tier, rng, i):
    b = buf(1.4)
    if tier == "common":
        put(b, tick(rng, 700, 2600, 0.006, 0.05), 0.0, 1.0)
        put(b, rustle(rng, 0.08, 800, 4000, 200, shape="decay"), 0.0, 0.3)
    elif tier == "uncommon":
        put(b, tick(rng, 1200, 4500, 0.004, 0.05), 0.0, 1.0)
        put(b, ping(rng, 3100 * rng.uniform(0.9, 1.15), 0.05, dur=0.2), 0.004, 0.2)
        put(b, rustle(rng, 0.1, 1000, 5000, 260, shape="decay"), 0.0, 0.25)
    elif tier == "rare":
        put(b, tick(rng, 1500, 6000, 0.004, 0.05), 0.0, 0.7)
        f = rng.uniform(1900, 2500)
        put(b, ping(rng, f, 0.22, ((1.0, 1.0), (2.41, 0.6), (3.97, 0.4), (6.1, 0.2), (8.6, 0.1)), 0.003, 1.2), 0.012, 0.55)
        put(b, ping(rng, f * 1.5 * (1 + 0.01 * rng.standard_normal()), 0.12, ((1.0, 1.0), (2.7, 0.4)), 0.003, 0.5), 0.07, 0.3)
    else:  # key: a ring of metal that has just been lifted
        put(b, hit(rng, 2500, 9500, 0.12, 0.03, 8, 1.3, 0.6), 0.0, 0.8)
        put(b, ping(rng, rng.uniform(2800, 3400), 0.1, ((1.0, 1.0), (2.33, 0.7), (4.1, 0.4), (6.3, 0.25)), 0.004, 0.6), 0.003, 0.6)
        put(b, hit(rng, 3000, 10000, 0.1, 0.022, 7, 1.3, 0.5), 0.07 + 0.03 * rng.random(), 0.65)
        put(b, ping(rng, rng.uniform(3300, 4100), 0.08, ((1.0, 1.0), (2.33, 0.6), (4.1, 0.3)), 0.004, 0.4), 0.075, 0.4)
        put(b, rattle(rng, 0.25, 3, 3500, 9500, 0.03), 0.12, 0.35)
    return finish(b, 120.0, 40.0)


# --- items --------------------------------------------------------------------------------------------------------------------

def item(material, action, rng, i):
    b = buf(1.1)
    if action == "pick":
        if material == "metal":
            put(b, scrape(rng, 0.12, 3500, 3, 1.5), 0.0, 0.3)
            put(b, hit(rng, 1200, 6500, 0.14, 0.03, 8, 1.35, 0.5), 0.03, 0.55)
        elif material == "cloth":
            put(b, rustle(rng, rng.uniform(0.18, 0.28), 500, 4200, 320, shape="swell"), 0.0, 0.9)
        elif material == "paper":
            put(b, rustle(rng, rng.uniform(0.16, 0.25), 2500, 10000, 900, (0.0002, 0.002), "swell", 2.2, 1.0), 0.0, 0.8)
        elif material == "plastic":
            put(b, hit(rng, 1500, 7000, 0.08, 0.01, 6, 1.25, 0.8), 0.0, 0.6)
            put(b, rustle(rng, 0.12, 1500, 6000, 400, shape="decay"), 0.0, 0.3)
        elif material == "glass":
            put(b, tick(rng, 2500, 9000, 0.0015), 0.0, 0.4)
            put(b, ping(rng, rng.uniform(2800, 3900), 0.06, dur=0.3), 0.003, 0.35)
            put(b, scrape(rng, 0.1, 4200, 5, 1.5), 0.0, 0.1)
        elif material == "wood":
            put(b, scrape(rng, 0.14, 900, 2.5, 1.0), 0.0, 0.5)
            put(b, knock(rng, 260 * rng.uniform(0.85, 1.2), 0.12, 0.5), 0.05, 0.5)
        else:  # ammo: a box or loose rounds lifted, brass shifting
            put(b, rattle(rng, 0.25, 5, 3200, 9000, 0.03), 0.0, 0.55)
            put(b, knock(rng, 320, 0.1, 0.4), 0.0, 0.3)
        put(b, rustle(rng, 0.14, 500, 2500, 120, shape="swell"), 0.0, 0.12)   # the hand
    else:
        if material == "metal":
            put(b, hit(rng, 300, 6500, 0.55, 0.2, 14, 1.3, 0.6), 0.0, 1.0)
            put(b, thud(rng, 90, 0.15), 0.0, 0.3)
            put(b, hit(rng, 500, 6500, 0.3, 0.1, 10, 1.3, 0.5), 0.1 + 0.05 * rng.random(), 0.45)
        elif material == "cloth":
            put(b, thud(rng, 75, 0.2, 0.04), 0.0, 0.5)
            put(b, rustle(rng, 0.2, 400, 3000, 260, shape="decay"), 0.0, 0.55)
        elif material == "paper":
            put(b, rustle(rng, 0.3, 2000, 9500, 700, (0.0003, 0.003), "decay", 1.5, 1.0), 0.0, 0.7)
            put(b, thud(rng, 150, 0.1, 0.02), 0.12 + 0.08 * rng.random(), 0.2)
        elif material == "plastic":
            put(b, knock(rng, 480 * rng.uniform(0.8, 1.2), 0.2, 0.35, (1.0, 1.9, 2.8, 4.1)), 0.0, 0.9)
            put(b, tick(rng, 1500, 6000, 0.002), 0.0, 0.5)
            put(b, hit(rng, 1200, 5000, 0.08, 0.01, 6, 1.3, 0.6), 0.09 + 0.05 * rng.random(), 0.3)
        elif material == "glass":
            put(b, ping(rng, rng.uniform(2400, 3200), 0.3, ((1.0, 1.0), (2.32, 0.7), (4.25, 0.5), (6.7, 0.3), (9.4, 0.15)), 0.004, 1.0), 0.0, 0.9)
            put(b, tick(rng, 2000, 8000, 0.002), 0.0, 0.6)
            put(b, ping(rng, rng.uniform(3200, 3800), 0.12, dur=0.4), 0.1 + 0.05 * rng.random(), 0.3)
        elif material == "wood":
            put(b, knock(rng, 190 * rng.uniform(0.85, 1.2), 0.3, 0.7), 0.0, 1.0)
            put(b, thud(rng, 70, 0.15), 0.0, 0.3)
            put(b, knock(rng, 240 * rng.uniform(0.85, 1.2), 0.15, 0.5), 0.12 + 0.04 * rng.random(), 0.3)
        else:  # ammo spills a little and rolls
            put(b, rattle(rng, 0.6, 9, 3000, 9500, 0.04), 0.0, 0.8)
            put(b, knock(rng, 330, 0.12, 0.3), 0.0, 0.35)
    return finish(b, 50.0, 30.0)


def strap(rng, i):
    """A webbing strap pulled through its buckle, the buckle clinking, a bag settling on the shoulder."""
    b = buf(0.9)
    d = rng.uniform(0.18, 0.3)
    put(b, scrape(rng, d, 1500, 1.2, 1.0, 1.4) * 0.5 + rustle(rng, d, 600, 3500, 300, shape="swell") * 0.6, 0.0, 0.9)
    put(b, hit(rng, 1800, 7000, 0.1, 0.025, 7, 1.3, 0.6), d * 0.7, 0.6)
    put(b, thud(rng, 80, 0.2, 0.05), d + 0.04, 0.55)
    put(b, rustle(rng, 0.2, 400, 2500, 200, shape="decay"), d + 0.04, 0.35)
    return finish(b, 40.0, 40.0)


# --- medicine (loops are periodic: events that run past the end are folded onto the start) ----------------------------------------

def _med_events(kind, rng, length):
    b = buf(length + 1.6)
    if kind == "bandage":
        k = int(length / 0.8)
        for j in range(k):
            t = (j + 0.2 * rng.random()) * length / k
            put(b, rustle(rng, 0.28, 1500, 7000, 500, (0.0003, 0.003), "swell", 1.0, 0.7), t, 0.6)   # adhesive tape peeling
            put(b, rustle(rng, 0.35, 300, 2800, 220, shape="swell"), t + 0.1, 0.7)
        for j in range(int(length / 1.3)):
            put(b, thud(rng, 110, 0.06, 0.012), rng.uniform(0, length), 0.15)
    elif kind == "kit":
        k = int(length / 0.55)
        for j in range(k):
            t = (j + 0.4 * rng.random()) * length / k
            c = rng.integers(0, 4)
            if c == 0:
                put(b, rustle(rng, 0.3, 3000, 9500, 600, (0.0003, 0.002), "swell", 2.0, 1.0), t, 0.55)     # foil
            elif c == 1:
                put(b, hit(rng, 1800, 6500, 0.08, 0.01, 6, 1.25, 0.9), t, 0.5)                              # plastic snap
            elif c == 2:
                put(b, ping(rng, rng.uniform(2200, 3400), 0.05, dur=0.2), t, 0.35)                            # vial
                put(b, tick(rng, 1500, 6000, 0.002), t, 0.3)
            else:
                put(b, scrape(rng, 0.18, 2600, 3, 1.0), t, 0.3)                                              # tin lid
    else:  # surgery
        k = int(length / 0.45)
        for j in range(k):
            t = (j + 0.5 * rng.random()) * length / k
            c = rng.integers(0, 5)
            if c == 0:
                put(b, hit(rng, 2200, 8500, 0.2, 0.05, 9, 1.35, 0.5), t, 0.5)                                # instrument on the tray
                put(b, ping(rng, rng.uniform(3000, 4500), 0.1, dur=0.35), t + 0.002, 0.25)
            elif c == 1:
                put(b, hit(rng, 3000, 9000, 0.09, 0.02, 7, 1.3, 0.7), t, 0.55)                               # scissors: one snip,
                put(b, hit(rng, 2800, 8500, 0.07, 0.015, 6, 1.3, 0.6), t + 0.055, 0.35)                      # and the blades closing
            elif c == 2:
                put(b, scrape(rng, 0.26, 4800, 6, 2.0, 0.5) * 0.8, t, 0.3)                                   # thread drawn through
            elif c == 3:
                put(b, tick(rng, 1500, 5000, 0.003), t, 0.4)
                put(b, rustle(rng, 0.25, 400, 2500, 180, shape="swell"), t, 0.4)                             # cloth
            else:
                put(b, ping(rng, rng.uniform(3500, 5200), 0.04, dur=0.2), t, 0.3)
                put(b, hit(rng, 1500, 6500, 0.1, 0.02, 7, 1.3, 0.5), t, 0.3)
    return b


def med_loop(kind, rng, i):
    length = {"bandage": 2.5, "kit": 4.0, "surgery": 7.0}[kind]
    x = wrapped(_med_events(kind, rng, length), n_(length))
    return filt.hp(x, 50, 1)


def med_done(kind, rng, i):
    b = buf(1.2)
    if kind == "bandage":
        put(b, rustle(rng, 0.22, 1500, 7000, 500, (0.0003, 0.003), "swell", 1.0, 0.7), 0.0, 0.6)
        put(b, thud(rng, 115, 0.08, 0.015), 0.28, 0.35)
        put(b, rustle(rng, 0.18, 300, 2600, 200, shape="decay"), 0.28, 0.5)
    elif kind == "kit":
        put(b, rustle(rng, 0.2, 3000, 9500, 500, (0.0003, 0.002), "decay"), 0.0, 0.4)
        put(b, _snap(rng, 0.6, True), 0.22, 0.8)
        put(b, rattle(rng, 0.3, 4, 3000, 8500, 0.03), 0.3, 0.3)
    else:
        put(b, hit(rng, 2200, 8500, 0.3, 0.07, 9, 1.35, 0.5), 0.0, 0.5)
        put(b, hit(rng, 3000, 9000, 0.09, 0.02, 7, 1.3, 0.7), 0.3 + 0.05 * rng.random(), 0.55)   # last snip
        put(b, bn(rng, n_(0.7), 350, 2600, 2) * np.sin(np.linspace(0, np.pi, n_(0.7))) ** 2, 0.5, 0.09)  # a long breath out
    return finish(b, 60.0, 50.0)


def med_cancel(rng, i):
    b = buf(1.0)
    put(b, rattle(rng, 0.4, 8, 1200, 8500, 0.05), 0.0, 0.8)
    put(b, rustle(rng, 0.3, 300, 3000, 250, shape="decay"), 0.0, 0.7)
    put(b, thud(rng, 100, 0.15, 0.03), 0.05, 0.5)
    return finish(b, 60.0, 40.0)


# --- sluice, power, bell ---------------------------------------------------------------------------------------------------------

def wheel_turn(rng, i):
    """A rusted iron handwheel on a threaded spindle: low groans in stick-slip, a pawl clicking round, now and then a squeal."""
    d = rng.uniform(2.2, 2.8)
    b = buf(d + 0.3)
    put(b, creak(rng, d, 45, 80, [(130, 1.0), (310, 0.8), (720, 0.5), (1400, 0.3)], 8, 0.5, 0.2, 0.15), 0.0, 0.9)
    t = 0.0
    while t < d:                                                      # the pawl, a click every wheel step
        put(b, hit(rng, 700, 4500, 0.1, 0.018, 7, 1.35, 0.8) + knock(rng, 420, 0.1, 0.35, body=0.0) * 0.4, t, 0.6 * rng.uniform(0.7, 1.0))
        t += rng.uniform(0.22, 0.31)
    for _ in range(int(rng.integers(1, 3))):                          # a squeal where the rust lets go
        ts = rng.uniform(0.2, d - 0.5)
        put(b, creak(rng, rng.uniform(0.2, 0.4), 900, 1300, [(2400, 1.0), (3800, 0.5)], 22, 0.5, 0.4, 0.2), ts, 0.28)
    put(b, thud(rng, 55, 0.3, 0.08) * env.smooth_random(rng, n_(0.3), 5.0, 1.0, periodic=False), 0.0, 0.2)
    return finish(b, 30.0, 80.0)


def wheel_done(rng, i):
    b = buf(1.8)
    put(b, hit(rng, 120, 3000, 1.2, 0.35, 16, 1.3, 0.5), 0.0, 1.0)
    put(b, thud(rng, 50, 0.5, 0.1), 0.0, 0.9)
    put(b, rattle(rng, 0.8, 10, 600, 5000, 0.06), 0.05, 0.4)         # play in the wheel and the chain taking up
    put(b, creak(rng, 0.35, 50, 36, [(130, 1.0), (330, 0.6)], 8, 0.4, 0.3, 0.1), 0.1, 0.25)
    return finish(b, 30.0, 120.0)


def sluice_open(rng, i):
    """A gate winched up against the head of water: chain, iron groans, then the flood grows from a trickle to a roar."""
    d = 8.0
    b = buf(d + 0.5)
    t = np.arange(n_(d + 0.5)) / SR
    put(b, creak(rng, 3.2, 38, 75, [(120, 1.0), (300, 0.7), (700, 0.5), (1500, 0.2)], 8, 0.5, 0.25, 0.2), 0.0, 0.7)
    tt = 0.0
    while tt < 3.0:
        put(b, hit(rng, 900, 6000, 0.18, 0.04, 8, 1.3, 0.8) * rng.uniform(0.5, 1.0), tt, 0.4)           # chain links through the guide
        put(b, scrape(rng, 0.08, 2200, 4, 1.5), tt, 0.12)
        tt += rng.uniform(0.09, 0.2)
    w = water_roar(rng, d + 0.5, 90, 4200, 0.6)
    rise = np.clip((t - 1.0) / 4.0, 0, 1) ** 1.5
    flow = filt.lp(w, 700, 1) * 0.6 + w * 0.5 * rise      # opens up as the gap widens
    bub = synth.bubbles(rng, n_(d + 0.5), 60, 0.002, 0.016, 0.5) * rise
    gush = flow * (0.14 + 0.86 * rise ** 0.8) * np.minimum(1.0, (d + 0.5 - t) / 1.2) ** 0.5
    put(b, gush, 0.0, 1.0)
    put(b, bub, 0.0, 0.25)
    put(b, thud(rng, 38, 1.6, 0.4), 4.4, 0.3)       # the head of water arriving in the channel
    return finish(b, 25.0, 300.0)


_BELL = [  # ratio to the prime, level, ring time (s) at a 700 Hz prime: a bell's partials are not harmonics; the low ones last
    (0.5, 0.5, 5.2), (1.0, 1.0, 4.4), (1.19, 0.75, 3.4), (1.5, 0.55, 2.8), (2.0, 0.75, 2.3), (2.51, 0.35, 1.7), (2.67, 0.4, 1.5),
    (3.01, 0.3, 1.2), (4.1, 0.25, 0.8), (5.33, 0.16, 0.55), (6.8, 0.1, 0.35),
]


def _bell_stroke(rng, prime, dur, strength=1.0, size=1.0):
    """One stroke of the clapper: every partial is a pair of modes a fraction of a hertz apart (the bell is never perfectly round),
    which makes it beat slowly; the highest partials flash and die in a fifth of a second."""
    n = n_(dur)
    t = np.arange(n) / SR
    out = np.zeros(n)
    for r, a, rt in _BELL:
        f = prime * r * (1 + 0.0015 * rng.standard_normal())
        if f > 17000:
            continue
        beat = rng.uniform(0.25, 2.4) * (f / 700.0) ** 0.5
        dec = rt * size / 6.9 * (1.0 + 0.2 * rng.standard_normal() * 0.3)
        pa = rng.uniform(0, 6.28)
        pair = np.sin(2 * np.pi * f * t + pa) + (0.8 + 0.2 * rng.random()) * np.sin(2 * np.pi * (f + beat) * t + pa + rng.uniform(0, 6.28))
        out += a * pair * np.exp(-t / dec)
    clap = bn(rng, n, 2500, 9000, 1) * env.exp_env(n, 0.0035, 0.0001) * 0.5   # the clapper's own knock
    return strength * (out + clap) * np.minimum(1.0, t / 0.0004)


def bell_hand(rng, i):
    """A hand bell rung by someone in a hurry: five or six strokes, the swing uneven, each stroke ringing into the next."""
    prime = 640.0 * rng.uniform(0.96, 1.05)
    k = 5 + i
    gaps = rng.uniform(0.34, 0.56, k) * (1.0 - 0.015 * np.arange(k))
    starts = np.concatenate([[0.0], np.cumsum(gaps)])[:k]
    b = buf(starts[-1] + 7.5)
    for j, ts in enumerate(starts):
        st = (0.75 + 0.25 * (j % 2)) * rng.uniform(0.85, 1.1)
        put(b, _bell_stroke(rng, prime * (1 + 0.003 * rng.standard_normal()), 7.5, st), ts, 1.0)
    return finish(b, 90.0, 400.0)


def bell_far(rng, i):
    """The same bell from across the water: highs gone, the lowest partials left, the estuary's slap behind it."""
    x = bell_hand(rng, i)
    x = filt.lp(x, 1500, 2)
    ir = room.make_ir("estuary", rng, stereo=False, slap=2.0, tail=1.5, length=1.4)
    ir[:8] = 0.0
    wet = room.convolve(x, ir, 0.0, -120.0)
    y = wet * 1.8
    y[:len(x)] += x * 0.8
    return finish(y, 80.0, 500.0)


def _register():
    for kind in ("timber", "metal"):
        for action in ("open", "close", "unlock", "rattle"):
            cue(f"door.{action}.{kind}", "door", variations=3)(lambda rng, i, m=kind == "metal", a=action: door(m, a, rng, i))
    for kind in ("jacket", "duffle", "crate", "weapon_box", "med_case", "toolbox", "file_cabinet", "pc", "safe"):
        for action in ("open", "close"):
            cue(f"box.{action}.{kind}", "box", variations=2)(lambda rng, i, k=kind, a=action: box(k, a, rng, i))
    for m in ("cloth", "metal", "paper", "wood"):
        cue(f"search.rustle.{m}", "search", variations=4)(lambda rng, i, m=m: search_rustle(m, rng, i))
    for tier in ("common", "uncommon", "rare", "key"):
        cue(f"search.reveal.{tier}", "search", variations=3)(lambda rng, i, t=tier: search_reveal(t, rng, i))
    for m in ("metal", "cloth", "paper", "plastic", "glass", "wood", "ammo"):
        for a in ("pick", "drop"):
            cue(f"item.{a}.{m}", "item", variations=3)(lambda rng, i, m=m, a=a: item(m, a, rng, i))
    cue("gear.strap", "gear", variations=3)(strap)
    for kind in ("bandage", "kit", "surgery"):
        cue(f"med.{kind}.loop", "med", variations=2, loop=True)(lambda rng, i, k=kind: med_loop(k, rng, i))
        cue(f"med.{kind}.done", "med", variations=2)(lambda rng, i, k=kind: med_done(k, rng, i))
    cue("med.cancel", "med", variations=2)(med_cancel)
    cue("sluice.wheel.turn", "sluice", variations=2)(wheel_turn)
    cue("sluice.wheel.done", "sluice", variations=2)(wheel_done)
    cue("sluice.open", "sluice", variations=1)(sluice_open)
    cue("bell.hand", "bell", variations=2)(bell_hand)
    cue("bell.hand.far", "bell", variations=2)(bell_far)


_register()
