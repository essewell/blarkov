"""Wordless voices, breath and the heart.

A source-filter model, kept irregular on purpose so nobody sounds like a synthesiser:
- source: a raised-cosine glottal pulse train whose pitch wanders (slow drift, tremor, cycle-to-cycle jitter), whose cycles differ
  in size (shimmer), whose closing edge sharpens with effort (tilt) and which falls into creak (alternating cycles, 40 to 70 Hz) when tired;
  plus aspiration noise that is strongest while the folds are open;
- filter: five formant resonators whose centres glide between vowels, scaled by the speaker's tract length, with nasal blending
  (wider, lower, and a notch).
Barks are curves over time (pitch, vowel, loudness, air, tension, creak, nasality) laid over this one engine. Nothing here is a
word: Waders, Runners and the Lockkeeper are told apart by pitch, tract length, breathiness, roughness and pace.
"""
from dataclasses import dataclass

import numpy as np
from scipy import signal

from ..lib import core, env, filt, loop
from ..lib.core import SR, n_, white
from . import cue

BYPASS = 0.9
HOP = 128  # formant filters change every 128 samples (about 2.9 ms)

VOWELS = {  # F1, F2, F3 for an average adult male, Hz (Peterson and Barney, rounded)
    "a": (730, 1090, 2440), "e": (530, 1840, 2480), "i": (310, 2200, 2900), "o": (500, 850, 2400), "u": (330, 870, 2240),
    "@": (500, 1500, 2500), "ae": (660, 1720, 2410), "O": (590, 880, 2540), "I": (400, 1900, 2550), "V": (640, 1190, 2390),
    "n": (260, 1150, 2250),   # nasal murmur: low F1, weak broad F2
    "h": (620, 1650, 2750),   # breath through an open mouth and throat
    "in": (480, 1750, 3050),  # breath drawn in: narrower throat, higher
}
BW = np.array([75.0, 95.0, 140.0, 200.0, 260.0])


@dataclass
class Spk:
    f0: float            # resting pitch Hz
    tract: float         # formant scale: 0.82 long tract (deep) .. 1.18 short
    breath: float        # constant air leaking through the folds, 0..1
    jitter: float        # cycle to cycle pitch irregularity, fraction (0.004 healthy, 0.02 hoarse)
    fry: float           # tendency to fall into creak, 0..1
    nasal: float         # constant nasality, 0..1
    tense: float         # resting tension, 0..1 (bright, tight) vs lax (dull, loose)
    pace: float          # duration scale
    tremor: float = 0.0  # 5 to 7 Hz pitch tremor depth (age, fear)


SPK = {
    "wader_a": Spk(104, 0.97, 0.35, 0.018, 0.55, 0.20, 0.30, 1.10, 0.006),   # old, gruff, worn through
    "wader_b": Spk(128, 1.00, 0.22, 0.013, 0.20, 0.55, 0.50, 1.00, 0.004),   # nasal, cracked on the top
    "wader_c": Spk(205, 1.17, 0.40, 0.012, 0.25, 0.18, 0.35, 1.05, 0.005),   # thin and tired, higher
    "runner_a": Spk(118, 1.00, 0.08, 0.007, 0.05, 0.10, 0.78, 0.82),         # tight, clipped
    "runner_b": Spk(92, 0.92, 0.10, 0.008, 0.10, 0.08, 0.68, 0.90),          # deep, controlled
    "keeper": Spk(66, 0.80, 0.30, 0.022, 0.70, 0.12, 0.55, 1.35, 0.003),     # very low, slow
    "player": Spk(112, 0.99, 0.12, 0.009, 0.10, 0.08, 0.70, 0.90),
}


def _curve(pts, n, smooth_ms=12.0):
    """Control curve through (seconds, value) points at audio rate, smoothed so nothing steps."""
    if not isinstance(pts, (list, tuple)):
        return np.full(n, float(pts))
    t = np.array([p[0] for p in pts], float)
    v = np.array([p[1] for p in pts], float)
    x = np.interp(np.arange(n) / SR, t, v)
    m = max(1, int(smooth_ms * SR / 1000))
    if m > 1:
        k = np.hanning(2 * m + 1); k /= k.sum()
        x = np.convolve(np.pad(x, m, mode="edge"), k, mode="valid")
    return x


def _vowel_tracks(pts, n, tract):
    """Formant frequencies per hop frame (nframes, 3), from vowel names or triples at times."""
    nfr = n // HOP + 1
    centres = (np.arange(nfr) * HOP + HOP / 2) / SR
    out = np.zeros((nfr, 3))
    t = np.array([p[0] for p in pts], float)
    tr = np.array([VOWELS[p[1]] if isinstance(p[1], str) else p[1] for p in pts], float)
    for k in range(3):
        v = np.interp(centres, t, tr[:, k])
        w = 5
        v = np.convolve(np.pad(v, w, mode="edge"), np.hanning(2 * w + 1) / np.hanning(2 * w + 1).sum(), mode="valid")
        out[:, k] = v * tract
    return out


def _glottal(rng, f0, tense, fry, jitter, tremor, amp_shimmer=0.05, os=4):
    """Differentiated glottal flow: a smooth rise, then a quick fall that ends in an abrupt closure (the sharp edge is what
    carries a voice's highs; a smoother pulse sounds muffled and gives a steep spectrum). Built at os times the sample rate and
    decimated so the closing edge does not alias. Returns the excitation and the open-phase gate that modulates aspiration."""
    n = len(f0)
    t = np.arange(n) / SR
    drift = env.smooth_random(rng, n, 2.0, 1.0, periodic=False) - 0.5
    f = f0 * (1.0 + 0.035 * drift + tremor * np.sin(2 * np.pi * rng.uniform(5.0, 6.8) * t + rng.uniform(0, 6.28)))
    for _ in range(2):  # per-cycle jitter: constant over a cycle, so the cycle index comes from the phase before it
        phase = np.cumsum(f) / SR
        cyc = np.floor(phase).astype(int)
        jr = rng.standard_normal(cyc[-1] + 3)
        f = f * (1.0 + (jitter + 0.05 * fry) * jr[cyc])
    shim_c = rng.standard_normal(int(np.cumsum(f)[-1] / SR) + 4)
    up = lambda a: np.interp(np.arange(n * os) / os, np.arange(n), a)
    fo, fryo, tenso = up(f), up(fry), up(tense)
    phase = np.cumsum(fo) / (SR * os)
    cyc = np.floor(phase).astype(int)
    ph = phase - cyc
    shim = 1.0 + amp_shimmer * (1 + 4 * fryo) * shim_c[np.minimum(cyc, len(shim_c) - 1)]
    alt = 1.0 - 0.55 * fryo * (cyc % 2)                       # creak: every second cycle smaller
    Tn = 0.36 - 0.29 * np.clip(tenso, 0, 1)                   # fall time: shorter = sharper closure = brighter
    Tp = np.minimum(0.60 - 0.12 * np.clip(tenso, 0, 1), 1.0 - Tn - 0.02)
    rise = ph < Tp
    fall = (ph >= Tp) & (ph < Tp + Tn)
    ex = np.where(rise, (np.pi / (2 * Tp)) * np.sin(np.pi * ph / Tp), 0.0)
    ex = np.where(fall, -(np.pi / (2 * Tn)) * np.sin(np.pi * (ph - Tp) / (2 * Tn)), ex)
    gate = np.where(rise, 0.5 * (1 - np.cos(np.pi * ph / Tp)), np.where(fall, np.cos(np.pi * (ph - Tp) / (2 * Tn)), 0.0))
    if np.max(fry) > 0.05:  # creak also gets a small second pulse shortly after the main one
        ph2 = (ph * 2.0) % 1.0
        ex = ex + fryo * 0.35 * np.where(ph > 0.5, (np.pi / 1.2) * np.sin(np.pi * np.clip(ph2 / 0.6, 0, 1)) * (ph2 < 0.6), 0.0) * (cyc % 2 == 0)
    ex = ex * shim * alt * Tn ** 0.5
    ex = signal.resample_poly(ex, 1, os)[:n]
    gate = gate[::os][:n]
    return ex, gate


def _cascade(x, F, nasal_mix, tract, wide=1.0):
    """Five formant resonators in series, retuned every HOP samples. F is (nframes, 3) for F1..F3; F4 and F5 are fixed."""
    n = len(x)
    nfr = F.shape[0]
    y = x
    for k in range(5):
        out = np.empty(n)
        zi = np.zeros(2)
        for fi in range(nfr):
            s, e = fi * HOP, min(n, (fi + 1) * HOP)
            if s >= n:
                break
            fc = F[fi, k] if k < 3 else (3350.0 if k == 3 else 4100.0) * tract
            bw = BW[k] * wide * (1.0 + 1.6 * nasal_mix[min(s, n - 1)] if k < 2 else 1.0)
            fc = min(fc, SR * 0.45)
            c = -np.exp(-2 * np.pi * bw / SR)
            b = 2 * np.exp(-np.pi * bw / SR) * np.cos(2 * np.pi * fc / SR)
            a = 1.0 - b - c
            out[s:e], zi = signal.lfilter([a], [1.0, -b, -c], y[s:e], zi=zi)
        y = out
    return y


def phonate(rng, spk, dur, f0=1.0, vowel=((0, "a"),), amp=1.0, air=0.0, tense=None, fry=None, nasal=None, tail=0.05, air_gate=False):
    """One utterance. f0 is a curve in multiples of the speaker's pitch. amp: voiced loudness. air: extra aspiration (absolute).
    tense, fry, nasal: curves 0..1 added to the speaker's own resting values. Returns the signal (length dur + tail)."""
    n = n_(dur + tail)
    f0c = _curve(f0, n) * spk.f0
    ampc = _curve(amp, n, 8.0)
    airc = _curve(air, n, 8.0)
    if air_gate:
        airc = airc * (0.15 + 0.85 * np.clip(ampc, 0.0, 1.0))      # the breath follows the voice instead of hissing through every pause
    tensec = np.clip(_curve(0.0 if tense is None else tense, n, 20.0) + spk.tense, 0, 1)
    fryc = np.clip(_curve(0.0 if fry is None else fry, n, 30.0) + spk.fry * 0.35, 0, 1)
    nasc = np.clip(_curve(0.0 if nasal is None else nasal, n, 20.0) + spk.nasal * 0.5, 0, 1)
    ex, gate = _glottal(rng, np.maximum(f0c, 20.0), tensec, fryc, spk.jitter, spk.tremor)
    noise = white(rng, n)
    noise = np.diff(noise, prepend=0.0) * 0.7 + noise * 0.3           # leaning bright: breath noise rises toward 2 to 4 kHz
    src = ex * ampc * (1.0 - 0.3 * spk.breath) + noise * (airc * 3.6 + spk.breath * 0.45 * ampc * (0.3 + 0.7 * gate))
    F = _vowel_tracks(vowel if len(vowel) > 1 else [(0, vowel[0][1]), (1, vowel[0][1])], n, spk.tract)
    if np.max(nasc) > 0.02:
        nas = np.array([VOWELS["n"]]) * spk.tract
        nm = nasc[np.minimum((np.arange(F.shape[0]) * HOP + HOP // 2), n - 1)][:, None]
        F = F * (1 - 0.6 * nm) + nas * 0.6 * nm
    y = _cascade(src, F, nasc, spk.tract, wide=1.0)
    # a five-pole cascade has nothing left above about 4 kHz, but a real voice keeps a little air and edge up there that grows
    # with effort; this bypass puts it back
    y = y + filt.hp(src, 2500, 1) * (BYPASS * (0.25 + tensec))
    if np.max(nasc) > 0.15:  # the nasal notch near 900 Hz
        y = y - 0.5 * float(np.mean(nasc)) * filt.resonator(y, 900 * spk.tract, 4.0) * 1.2
    # the source and five poles fall away about 10 dB/oct too fast above F1 (F3 came out 38 dB under F1; a real /a/ is about 22)
    y = filt.peak_eq(filt.peak_eq(y, 2400, 10, 0.6), 4200, 8, 0.6)
    y = filt.hp(y, 50, 1)
    return y * 0.02   # the cascade gain is large; the group level is set when built, so only ratios between layers matter


def _n(dur):
    return n_(dur)


def _place(buf, x, t, g=1.0):
    return core.mix_into(buf, x, t, g)


def air_burst(rng, dur, lo, hi, shape="swell", peak=0.5, flutter=0.35, tau=None):
    """A breath or hiss. Noise in a band with a swell or decay envelope and 20 to 45 Hz turbulence flutter."""
    n = n_(dur)
    x = filt.bp(white(rng, n), lo, hi, 2)
    t = np.arange(n) / SR
    if shape == "swell":
        e = np.sin(np.pi * np.clip(t / dur, 0, 1) ** peak) ** 1.5
    elif shape == "decay":
        e = np.exp(-t / (tau or dur / 3)) * np.minimum(1.0, t / 0.004)
    else:
        e = np.minimum(1.0, t / 0.01) * np.minimum(1.0, (dur - t) / 0.03)
    flut = 1.0 - flutter + flutter * env.smooth_random(rng, n, 30.0, 1.6, periodic=False) * 2
    return x * e * flut * 0.2   # so a burst of peak 1 has about the loudness of a voiced vowel at amp 1


def tongue_click(rng, bright=4200.0):
    """Alveolar click: a quick burst, then the mouth cavity popping at about 1.1 kHz."""
    n = n_(0.03)
    b = filt.bp(white(rng, n), bright * 0.6, bright * 1.6, 2) * env.exp_env(n, 0.0025, 0.0003)
    pop = np.sin(2 * np.pi * 1100 * core.t_(n)) * env.exp_env(n, 0.004, 0.0002) * 0.7
    return b + pop


def lip_flap(rng, dur):
    """Pfff: air through loose lips. Noise chopped at 20 to 35 Hz, the rate wandering."""
    n = n_(dur)
    t = np.arange(n) / SR
    rate = rng.uniform(22, 34) * (1.0 + 0.25 * (env.smooth_random(rng, n, 3.0, 1.0, periodic=False) - 0.5))
    ph = 2 * np.pi * np.cumsum(rate) / SR
    chop = np.clip(np.sin(ph) + 0.4, 0, 1) ** 1.3
    x = filt.bp(white(rng, n), 300, 4000, 1) * chop * np.exp(-t / (dur * 0.5)) * np.minimum(1.0, t / 0.01)
    return x


def mouth_noise(rng, dur):
    """Wet clicks of a dry mouth: sparse tiny pops."""
    n = n_(dur)
    out = np.zeros(n)
    for _ in range(rng.integers(1, 4)):
        m = n_(0.006)
        pop = filt.bp(white(rng, m), 900, 3200, 2) * env.exp_env(m, 0.0012, 0.0002)
        _place(out, pop, rng.uniform(0, max(0.001, dur - 0.01)), 0.3 * rng.uniform(0.4, 1.0))
    return out


# --- the nine barks, written once for everybody ---------------------------------------------------------------------------------

def spotted(spk, rng, i):
    """'Hey!': a hard onset of air, a high stressed vowel gliding to a tighter one, pitch up then down."""
    d = 0.46 * spk.pace * rng.uniform(0.88, 1.15)
    pk = rng.uniform(1.55, 1.95)
    v0 = ["ae", "e", "a"][rng.integers(0, 3)]
    y = phonate(rng, spk, d, f0=[(0, 1.15), (0.22 * d, pk), (0.6 * d, pk * 0.9), (d, 1.1)],
                vowel=[(0, v0), (0.55 * d, "e"), (d, "I")],
                amp=[(0, 0), (0.03, 0.55), (0.09, 1.0), (0.75 * d, 0.85), (d, 0.0)],
                air=[(0, 0.55), (0.07, 0.04), (d, 0.02)], tense=[(0, 0.2), (0.2 * d, 0.5), (d, 0.1)],
                fry=[(0, 0), (0.85 * d, 0), (d, 0.5 * spk.fry)])
    out = np.zeros(n_(d + 0.25))
    _place(out, y, 0.0)
    _place(out, air_burst(rng, 0.09, 1200, 6000, "decay", tau=0.025), 0.0, 0.35)
    return out


def heard(spk, rng, i):
    """'Hm?': a little breath in, a nasal murmur that lifts at the end like a question."""
    d = 0.36 * spk.pace * rng.uniform(0.9, 1.15)
    out = np.zeros(n_(d + 0.4))
    _place(out, air_burst(rng, 0.11, 700, 3200, "swell", 0.8) * 0.55, 0.0, 1.0)
    y = phonate(rng, spk, d, f0=[(0, 0.88), (0.5 * d, 0.95), (d, 1.22 + 0.06 * rng.random())],
                vowel=[(0, "n"), (0.6 * d, "@"), (d, "n")], amp=[(0, 0), (0.04, 0.55), (0.8 * d, 0.55), (d, 0)],
                air=0.02, nasal=[(0, 0.7), (d, 0.4)], tense=-0.1)
    _place(out, y, 0.13)
    return out


def lost(spk, rng, i):
    """'Tsk... hhh': a tongue click, then a tired exhale that sags into creak."""
    d = 0.72 * spk.pace * rng.uniform(0.9, 1.15)
    out = np.zeros(n_(d + 0.5))
    _place(out, tongue_click(rng), 0.0, 0.09)
    t0 = 0.11 + 0.06 * rng.random()
    y = phonate(rng, spk, d, f0=[(0, 1.0), (0.4 * d, 0.92), (d, 0.72)], vowel=[(0, "h"), (0.4 * d, "@"), (d, "V")],
                amp=[(0, 0), (0.12 * d, 0.22), (0.5 * d, 0.3), (d, 0)], air=[(0, 0.16), (0.5 * d, 0.1), (d, 0.0)],
                tense=-0.25, fry=[(0, 0), (0.5 * d, 0.2), (d, 0.85)])
    _place(out, y, t0)
    return out


def reloading(spk, rng, i):
    """A short pushed grunt under the breath, the sound of getting a job done: 'nh-hup'."""
    d = 0.3 * spk.pace * rng.uniform(0.9, 1.1)
    out = np.zeros(n_(d + 0.3))
    y = phonate(rng, spk, d, f0=[(0, 0.82), (0.5 * d, 0.88), (d, 0.78)], vowel=[(0, "V"), (0.5 * d, "V"), (d, "O")],
                amp=[(0, 0), (0.025, 0.5), (0.55 * d, 0.45), (0.8 * d, 0.25), (d, 0)], air=[(0, 0.12), (d, 0.03)], tense=0.0,
                fry=[(0, 0.1), (d, 0.5)])
    _place(out, y, 0.0)
    _place(out, air_burst(rng, 0.14, 800, 5000, "decay", tau=0.04), d * 0.7, 0.28)
    return out


def hurt(spk, rng, i):
    """A cry cut short: abrupt start, high and pinched, the pitch breaks downward, ending in air through the teeth."""
    d = 0.52 * spk.pace * rng.uniform(0.9, 1.15)
    pk = rng.uniform(1.5, 1.85)
    out = np.zeros(n_(d + 0.55))
    brk = rng.uniform(0.45, 0.6) * d
    y = phonate(rng, spk, d, f0=[(0, 1.3), (0.15 * d, pk), (brk, pk * 0.95), (brk + 0.025, pk * 0.62), (d, 0.7)],
                vowel=[(0, "ae"), (0.5 * d, "a"), (d, "O")],
                amp=[(0, 0), (0.02, 0.9), (0.7 * d, 0.8), (d, 0)], air=[(0, 0.15), (brk, 0.08), (d, 0.2)],
                tense=[(0, 0.4), (brk, 0.5), (d, -0.1)], fry=[(0, 0), (brk + 0.02, 0.6), (d, 0.8)])
    _place(out, y, 0.0)
    _place(out, air_burst(rng, 0.3, 2400, 7000, "decay", tau=0.1), d * 0.9, 0.3)
    return out


def ally_down(spk, rng, i):
    """A caught breath, then a falling 'oh' that shakes: a person watching someone drop."""
    d = 0.95 * spk.pace * rng.uniform(0.9, 1.1)
    out = np.zeros(n_(d + 0.7))
    _place(out, air_burst(rng, 0.17, 900, 4200, "swell", 0.7) * 0.7, 0.0)
    y = phonate(rng, spk, d, f0=[(0, 1.28), (0.18 * d, 1.34), (d, 0.82)], vowel=[(0, "O"), (0.6 * d, "o"), (d, "u")],
                amp=[(0, 0), (0.06, 0.5), (0.2 * d, 0.7), (0.75 * d, 0.45), (d, 0)], air=[(0, 0.05), (d, 0.1)],
                tense=[(0, 0.3), (d, -0.2)], fry=[(0, 0), (0.7 * d, 0.1), (d, 0.7)])
    _place(out, y, 0.2)
    return out


def searching(spk, rng, i):
    """Tuneless humming through the nose while looking for something: two or three low slides with gaps."""
    k = rng.integers(2, 4)
    dur = 0.0
    segs = []
    for j in range(k):
        dj = rng.uniform(0.2, 0.34) * spk.pace
        segs.append((dur, dj, rng.uniform(0.82, 1.05), rng.uniform(-0.08, 0.1)))
        dur += dj + rng.uniform(0.07, 0.16)
    out = np.zeros(n_(dur + 0.4))
    for t0, dj, base, slope in segs:
        y = phonate(rng, spk, dj, f0=[(0, base), (dj, base * (1 + slope))], vowel=[(0, "n"), (0.5 * dj, "@"), (dj, "n")],
                    amp=[(0, 0), (0.05, 0.4), (0.8 * dj, 0.35), (dj, 0)], air=0.015, nasal=0.8, tense=-0.25,
                    fry=[(0, 0.05), (dj, 0.3)])
        _place(out, y, t0)
    return out


def give_up(spk, rng, i):
    """A long tired sigh with a lip flap at the end: 'hhhh-pfff'."""
    d = 0.8 * spk.pace * rng.uniform(0.9, 1.1)
    out = np.zeros(n_(d + 0.8))
    y = phonate(rng, spk, d, f0=[(0, 0.95), (d, 0.74)], vowel=[(0, "h"), (0.4 * d, "a"), (d, "@")],
                amp=[(0, 0), (0.2 * d, 0.18), (0.55 * d, 0.3), (d, 0)], air=[(0, 0.2), (0.6 * d, 0.14), (d, 0.05)],
                tense=-0.3, fry=[(0, 0.1), (d, 0.8)])
    _place(out, y, 0.0)
    _place(out, lip_flap(rng, 0.28), d * 0.9, 0.07)
    return out


def breathless(spk, rng, i):
    """Panting: three or four quick breaths, the in-breaths rasped, the out-breaths with a little voice."""
    cyc = 0.34 * spk.pace
    k = int(rng.integers(3, 5))
    out = np.zeros(n_(k * cyc + 0.3))
    for j in range(k):
        t0 = j * cyc * rng.uniform(0.96, 1.05)
        _place(out, air_burst(rng, cyc * 0.4, 900, 4200, "swell", 0.8) * 0.55, t0)
        y = phonate(rng, spk, cyc * 0.42, f0=[(0, 0.9), (cyc * 0.42, 0.8)], vowel=[(0, "h"), (cyc * 0.42, "V")],
                    amp=[(0, 0), (0.03, 0.12), (cyc * 0.3, 0.1), (cyc * 0.42, 0)], air=[(0, 0.2), (cyc * 0.42, 0.04)],
                    tense=-0.2, fry=0.3)
        _place(out, y, t0 + cyc * 0.45, 0.8)
    return out


# loudness of each kind under the group's peak level: shouts are the loudest things people do, a sigh is not
TRIM = {"spotted": 0.0, "hurt": -0.5, "ally_down": -3.0, "reloading": -6.0, "heard": -8.0, "lost": -9.0, "searching": -12.0,
        "give_up": -9.0, "breathless": -8.0}
KTRIM = {"spotted": 0.0, "hurt": -1.0, "laugh": -4.0, "death": -2.0}
KINDS = {"spotted": spotted, "heard": heard, "lost": lost, "reloading": reloading, "hurt": hurt, "ally_down": ally_down,
         "searching": searching, "give_up": give_up, "breathless": breathless}


def _finish(x):
    """High-pass, cut the silent tail (the buffers are made generously long) and fade out."""
    x = filt.hp(x, 45, 1)
    live = np.nonzero(np.abs(x) > np.abs(x).max() * 10 ** (-66 / 20))[0]
    x = x[:live[-1] + n_(0.03)] if len(live) else x
    return core.fade(x, 1, 25)


# --- the Lockkeeper's own sounds --------------------------------------------------------------------------------------------------

def _bend(curve, p):
    """A pitch curve [(t, multiple)] moved by the factor p."""
    return [(t, m * p) for t, m in curve]


def keeper_spotted(spk, rng, i):
    """A long low roar: 'HAAH'. Chest voice, creaking at the end, air behind it. Pitch and length differ every time."""
    d = 0.95 * rng.uniform(0.8, 1.2)
    p = rng.uniform(0.92, 1.08)
    out = np.zeros(n_(d + 0.6))
    y = phonate(rng, spk, d, f0=_bend([(0, 1.15), (0.18 * d, 1.5), (0.5 * d, 1.28), (d, 0.85)], p),
                vowel=[(0, "a"), (0.4 * d, "O"), (d, "o")], amp=[(0, 0), (0.05, 0.8), (0.12 * d, 1.0), (0.7 * d, 0.85), (d, 0)],
                air=[(0, 0.4), (0.15, 0.1), (d, 0.06)], tense=[(0, 0.5), (0.5 * d, 0.3), (d, 0.0)],
                fry=[(0, 0.1), (rng.uniform(0.45, 0.75) * d, 0.2), (d, 0.9)], air_gate=True)
    _place(out, y, 0.0)
    return out


def keeper_hurt(spk, rng, i):
    """A short bark of effort and pain, lower than any of the others."""
    d = 0.4 * rng.uniform(0.9, 1.1)
    out = np.zeros(n_(d + 0.4))
    y = phonate(rng, spk, d, f0=[(0, 1.4), (0.2 * d, 1.55), (d, 0.9)], vowel=[(0, "ae"), (0.4 * d, "a"), (d, "O")],
                amp=[(0, 0), (0.02, 1.0), (0.7 * d, 0.7), (d, 0)], air=[(0, 0.3), (d, 0.1)], tense=0.3, fry=[(0, 0.1), (d, 0.8)],
                air_gate=True)
    _place(out, y, 0.0)
    return out


def keeper_laugh(spk, rng, i):
    """Slow, rolling 'huh, huh, huh, hah': chest pushes with air between, pitch sinking a little each time. Three to six pushes, never
    evenly spaced, and the whole laugh sits higher or lower each time."""
    k = int(rng.integers(3, 7))
    p = rng.uniform(0.92, 1.08)
    out = np.zeros(n_(k * 0.45 + 1.0))
    t = 0.03
    for j in range(k):
        dj = rng.uniform(0.16, 0.27)
        base = (1.0 - rng.uniform(0.02, 0.06) * j + 0.04 * rng.standard_normal()) * p
        last = j == k - 1
        dd = dj * (1.6 if last else 1.3)
        y = phonate(rng, spk, dd, f0=[(0, base * 1.1), (0.4 * dj, base * 1.25), (dd, base * 0.9)],
                    vowel=[(0, "h"), (0.1 * dj, "a" if last else "V"), (dd, "@")],
                    amp=[(0, 0), (0.03, 0.9), (0.6 * dj, 0.6), (dd, 0)], air=[(0, 0.35), (0.1 * dj, 0.06), (dj, 0.02)],
                    tense=0.1, fry=[(0, 0.2), (dj, 0.55)], air_gate=True)
        _place(out, y, t, (1.0 if not last else 1.15) * rng.uniform(0.85, 1.1))
        t += rng.uniform(0.2, 0.4) * (1.0 + 0.06 * j)
    return out


def keeper_death(spk, rng, i):
    """A heavy groan that falls into a rattle and a last long breath out."""
    d = 1.9 * rng.uniform(0.8, 1.2)
    p = rng.uniform(0.92, 1.08)
    out = np.zeros(n_(d + 1.0))
    y = phonate(rng, spk, d, f0=_bend([(0, 1.3), (0.15 * d, 1.1), (rng.uniform(0.55, 0.8) * d, 0.7), (d, 0.5)], p),
                vowel=[(0, "O"), (0.5 * d, "o"), (d, "u")],
                amp=[(0, 0), (0.12, 0.8), (0.45 * d, 0.7), (0.85 * d, 0.3), (d, 0)], air=[(0, 0.1), (0.7 * d, 0.14), (d, 0.3)],
                tense=[(0, 0.2), (d, -0.4)], fry=[(0, 0.3), (0.5 * d, 0.7), (d, 1.0)], air_gate=True)
    _place(out, y, 0.0)
    _place(out, air_burst(rng, rng.uniform(0.45, 0.75), 400, 3000, "decay", tau=rng.uniform(0.18, 0.32)), d * rng.uniform(0.8, 0.9), 0.3)
    return out


KEEPER = {"spotted": keeper_spotted, "hurt": keeper_hurt, "laugh": keeper_laugh, "death": keeper_death}


def player_hurt(rng, i):
    """The player's own hurt: a clipped grunt, the breath cut off by the throat shutting."""
    spk = SPK["player"]
    d = rng.uniform(0.2, 0.3)
    out = np.zeros(n_(d + 0.5))
    y = phonate(rng, spk, d, f0=[(0, 1.1), (0.2 * d, rng.uniform(1.35, 1.6)), (d, 1.0)], vowel=[(0, "V"), (0.5 * d, "a"), (d, "V")],
                amp=[(0, 0), (0.015, 1.0), (0.75 * d, 0.7), (d * 0.95, 0.0)], air=[(0, 0.25), (d, 0.02)], tense=[(0, 0.3), (d, 0.5)],
                fry=[(0, 0), (d, 0.3)])
    _place(out, y, 0.0)
    _place(out, air_burst(rng, 0.22, 1000, 5500, "decay", tau=0.07), d + 0.01, 0.3 * rng.uniform(0.6, 1.0))
    return out


# --- breath and the heart (loops: everything that runs past the end is folded back to the start) ---------------------------------

def _wrap(buf, n):
    """Fold anything past n back to the start, so a loop's last breath rings into its first."""
    out = buf[:n].copy()
    ex = buf[n:]
    while len(ex):
        m = min(n, len(ex))
        out[:m] += ex[:m]
        ex = ex[m:]
    return out


def breath_loop(rng, i, kind):
    """kind light: elevated breathing, 2 breaths of about 2.1 s; winded: ragged and quick, 4 breaths of about 1.05 s, voiced rasp."""
    spk = SPK["player"]
    cyc, k = (2.2, 2) if kind == "light" else (1.1, 4)
    n = n_(cyc * k)
    buf = np.zeros(n + n_(2.0))
    for j in range(k):
        c = cyc * rng.uniform(0.93, 1.07)
        t0 = j * cyc
        ins = c * (0.33 if kind == "light" else 0.34)
        ex = c * (0.42 if kind == "light" else 0.4)
        lvl = rng.uniform(0.85, 1.1)
        a = air_burst(rng, ins, 500 if kind == "light" else 700, 3800, "swell", 0.75, 0.4)
        _place(buf, a, t0, (0.5 if kind == "light" else 1.0) * lvl)
        e = air_burst(rng, ex, 350, 2600, "swell", 1.1, 0.3)
        _place(buf, e, t0 + c * 0.42, (0.4 if kind == "light" else 0.75) * lvl)
        if kind == "winded":  # voiced rasp on the way out, and a throat catch between breaths
            y = phonate(rng, spk, ex, f0=[(0, 0.95), (ex, 0.78)], vowel=[(0, "h"), (ex, "V")],
                        amp=[(0, 0), (0.1 * ex, 0.07), (0.6 * ex, 0.09), (ex, 0)], air=[(0, 0.12), (ex, 0.03)], tense=-0.2, fry=0.45)
            _place(buf, y, t0 + c * 0.44, 0.9 * lvl)
            _place(buf, mouth_noise(rng, 0.2), t0 + c * 0.82, 0.8)
    x = _wrap(buf, n)
    return filt.hp(x, 70, 1) * 0.7


def heart_loop(rng, i):
    """Four beats about 0.95 s apart: lub (low, longer) then dub (shorter, a little higher, softer). Heard from inside the head:
    mostly under 200 Hz, with a rounded attack and a faint rush of blood. The engine speeds the file up as health falls."""
    cyc = 0.96
    k = 4
    n = n_(cyc * k)
    buf = np.zeros(n + n_(1.0))
    for j in range(k):
        t0 = 0.04 + j * cyc * rng.uniform(0.99, 1.01)
        v = rng.uniform(0.9, 1.1)
        lub = synth_thump(rng, 58 * rng.uniform(0.95, 1.05), 0.075, 0.016)
        dub = synth_thump(rng, 74 * rng.uniform(0.95, 1.05), 0.055, 0.011)
        _place(buf, lub, t0, 1.0 * v)
        _place(buf, dub, t0 + 0.30 + 0.012 * rng.standard_normal(), 0.62 * v)
        m = n_(0.5)
        rush = filt.bp(white(rng, m), 120, 700, 2) * np.sin(np.linspace(0, np.pi, m)) ** 2
        _place(buf, rush, t0 + 0.02, 0.07)
        # the knock of the valves in the mid range: the only part of a heartbeat a phone speaker can play
        for dt, lv in ((0.004, 0.58), (0.30 + 0.004, 0.38)):
            kn = filt.bp(white(rng, n_(0.08)), 350, 700, 2) * env.exp_env(n_(0.08), 0.016, 0.003)
            _place(buf, kn / (np.abs(kn).max() + 1e-9), t0 + dt, lv * v)
    return loop.circular(lambda y: filt.hp(y, 20, 1), _wrap(buf, n))


def synth_thump(rng, f, tau, attack):
    """One heart sound: a damped sine plus its second harmonic, a rounded attack, a faint chest knock."""
    n = n_(0.45)
    t = np.arange(n) / SR
    fall = f * (1.0 + 0.3 * np.exp(-t / 0.02))
    ph = 2 * np.pi * np.cumsum(fall) / SR
    x = (np.sin(ph) + 0.35 * np.sin(2 * ph + 0.5)) * np.exp(-t / tau) * (1 - np.exp(-t / attack))
    knock = filt.bp(white(rng, n), 90, 380, 2) * np.exp(-t / 0.012) * (1 - np.exp(-t / 0.003)) * 0.25
    return x + knock


def _register():
    for s in ("wader_a", "wader_b", "wader_c", "runner_a", "runner_b"):
        for kind, fn in KINDS.items():
            cue(f"voice.{s}.{kind}", "voice.bark", variations=2, trim_db=TRIM[kind])(
                lambda rng, i, s=s, fn=fn: _finish(fn(SPK[s], rng, i)))
    for kind, fn in KEEPER.items():
        cue(f"voice.keeper.{kind}", "voice.bark", variations=2 if kind == "hurt" else 3, trim_db=KTRIM[kind])(lambda rng, i, fn=fn: _finish(fn(SPK["keeper"], rng, i)))
    cue("body.player.hurt", "voice.player", variations=3)(lambda rng, i: _finish(player_hurt(rng, i)))
    cue("voice.breath.light", "voice.player", variations=1, loop=True)(lambda rng, i: breath_loop(rng, i, "light"))
    cue("voice.breath.winded", "voice.player", variations=1, loop=True)(lambda rng, i: breath_loop(rng, i, "winded"))
    cue("heart.beat", "heart", variations=1, loop=True)(lambda rng, i: heart_loop(rng, i))


_register()
