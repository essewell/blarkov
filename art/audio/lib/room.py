"""Synthetic impulse responses and convolution. No recorded spaces: each IR is early reflections (a few taps, each one dulled
by its bounce) plus a late tail whose bands decay on their own clocks, plus optional ringing modes for metal rooms."""
import numpy as np
from scipy import signal

from .core import SR, n_, t_, band_noise, white
from . import filt, env, synth

_BANDS = [(60, 250), (250, 1000), (1000, 4000), (4000, 12000)]


def _tail(rng, n, rts, energy=0.1):
    """Diffuse tail. energy is the tail's energy relative to the direct sound's (1.0 = equal), so presets mean the same
    thing whatever their length: a dry open place has ~0.01, a tin hall ~1."""
    out = np.zeros(n)
    for (lo, hi), rt in zip(_BANDS, rts):
        out += band_noise(rng, n, lo, hi, 3.0) * env.rt60_env(n, rt) * (1.0 if lo < 4000 else 0.8)
    return out * np.sqrt(energy / (np.sum(out ** 2) + 1e-12))


def _taps(rng, n, taps, dull=0.35, smear=None):
    """taps: [(time_s, gain)]. Each later tap has been through more bounces, so it is duller. Echoes later than 0.12 s come off
    far, uneven surfaces (a shore, a row of sheds), so they arrive as a smear of 10 to 60 ms rather than a single click.
    smear=(seconds, lowpass_hz) makes those late echoes a long soft rumble instead: a distant shore must not sound like a second shot."""
    out = np.zeros(n)
    for k, (ts, g) in enumerate(taps):
        i = n_(ts)
        fc = max(1500.0, 12000.0 * (1 - dull) ** (k * 0.6))
        if ts > 0.12:
            m = n_(min(0.08, 0.01 + 0.07 * ts)) if smear is None else n_(smear[0] * (0.8 + 0.4 * rng.random()))
            if i + m >= n:
                continue
            rise = 0.004 if smear is None else 0.018
            burst = white(rng, m) * np.exp(-np.arange(m) / (m / 3.0)) * np.minimum(1.0, np.arange(m) / (rise * SR))
            burst = filt.lp(burst, fc * 0.5 if smear is None else min(fc * 0.5, smear[1]), 4)
            out[i:i + m] += burst * g / (np.sqrt(np.sum(burst ** 2)) + 1e-12)
        elif i < n - 40:
            pulse = np.zeros(40)
            pulse[0] = g * (1 if rng.random() > 0.5 else -1)
            out[i:i + 40] += filt.lp(pulse, fc, 1)
    return out


def make_ir(kind, rng, stereo=True, slap=1.0, tail=1.0, length=1.0):
    """kind: estuary | street | brick | tin | timber | stairwell. Returns (2, n) or (n,). slap scales the discrete echoes,
    tail the diffuse part, length the duration (long rolls over water need more than 1)."""
    chans = []
    for c in range(2 if stereo else 1):
        if kind == "estuary":
            # open water: tiny ground bounce, a far-shore slap about 0.5 s later, a thin low rumble of distant surfaces
            n = n_(1.8 * length)
            ir = np.zeros(n); ir[0] = 1.0
            ir += _taps(rng, n, [(0.0021 + 0.0003 * c, 0.35), (rng.uniform(0.2, 0.45) * length, 0.10 * slap),
                                 (rng.uniform(0.55, 1.0) * length, 0.055 * slap), (rng.uniform(1.1, 1.4) * length, 0.02 * slap)], dull=0.55, smear=(0.075, 600.0))
            ir += _tail(rng, n, [1.4 * length, 0.8 * length, 0.35, 0.12], 0.012 * tail) * np.minimum(1, t_(n) / 0.12)
        elif kind == "street":
            # 12 m canyon: flutter echo every 2*12/343 = 70 ms, each pass duller
            n = n_(1.6)
            ir = np.zeros(n); ir[0] = 1.0
            period = 24.0 / 343.0
            ir += _taps(rng, n, [(period * (k + 1) * (1 + 0.012 * rng.standard_normal()) + 0.001 * c, 0.5 * 0.62 ** k) for k in range(10)], 0.4)
            ir += _taps(rng, n, [(0.011 + 0.002 * c, 0.3), (0.019, 0.22), (0.033, 0.15)], 0.3)
            ir += _tail(rng, n, [1.5, 1.1, 0.7, 0.3], 0.12) * np.minimum(1, t_(n) / 0.05)
        elif kind == "brick":
            n = n_(1.4)
            ir = np.zeros(n); ir[0] = 1.0
            ir += _taps(rng, n, [(0.007 + 0.0007 * c, 0.5), (0.011, 0.42), (0.016, 0.38), (0.023, 0.3), (0.031, 0.25), (0.042, 0.2)], 0.3)
            ir += _tail(rng, n, [1.15, 0.95, 0.6, 0.28], 0.5) * np.minimum(1, t_(n) / 0.02)
        elif kind == "tin":
            # big corrugated shed: long, bright, metallic; the sheets ring
            n = n_(2.6)
            ir = np.zeros(n); ir[0] = 1.0
            ir += _taps(rng, n, [(0.018, 0.45), (0.027 + 0.001 * c, 0.4), (0.044, 0.33), (0.061, 0.3), (0.089, 0.22)], 0.15)
            ir += _tail(rng, n, [1.7, 2.0, 1.9, 1.1], 1.0) * np.minimum(1, t_(n) / 0.03)
            fm, am = synth.inharmonic_modes(310.0, 18, 1.18, rng, 0.05)
            ir += synth.modal(n, fm, am * 0.012, 0.35 + 0.5 * rng.random(len(fm)), rng, 0.0)
        elif kind == "timber":
            n = n_(0.7)
            ir = np.zeros(n); ir[0] = 1.0
            ir += _taps(rng, n, [(0.0045 + 0.0004 * c, 0.4), (0.0082, 0.32), (0.0121, 0.25), (0.019, 0.18)], 0.5)
            ir += _tail(rng, n, [0.5, 0.38, 0.2, 0.08], 0.2) * np.minimum(1, t_(n) / 0.01)
            ir += synth.modal(n, [118, 186, 252, 331], [0.06, 0.05, 0.04, 0.03], [0.14, 0.11, 0.09, 0.07])
        elif kind == "stairwell":
            n = n_(2.2)
            ir = np.zeros(n); ir[0] = 1.0
            ir += _taps(rng, n, [(0.012, 0.5), (0.02 + 0.001 * c, 0.4), (0.034, 0.35), (0.05, 0.3)], 0.3)
            ir += _tail(rng, n, [2.0, 1.7, 1.1, 0.45], 0.7) * np.minimum(1, t_(n) / 0.04)
        else:
            raise ValueError(kind)
        chans.append(ir)
    return np.stack(chans) if stereo else chans[0]


def convolve(x, ir, wet_db=0.0, dry_db=-120.0, tail_pad=True):
    """Convolve x with ir. x mono -> same channel count as ir (mono ir gives mono). Output is longer by the IR length."""
    wet, dry = 10 ** (wet_db / 20), 10 ** (dry_db / 20)
    n = x.shape[-1] + (ir.shape[-1] if tail_pad else 0)
    if ir.ndim == 1:
        y = signal.fftconvolve(x, ir)[:n] * wet
        y[:x.shape[-1]] += x * dry
        return y
    xs = x if x.ndim == 2 else np.stack([x, x])
    y = np.stack([signal.fftconvolve(xs[c], ir[c])[:n] for c in range(2)]) * wet
    y[:, :xs.shape[-1]] += xs * dry
    return y
