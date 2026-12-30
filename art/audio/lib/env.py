"""Envelopes and slow control signals."""
import numpy as np

from .core import SR, n_, t_


def exp_env(n, tau_s, attack_s=0.0):
    t = t_(n)
    e = np.exp(-t / tau_s)
    if attack_s > 0:
        e *= np.minimum(1.0, t / attack_s)
    return e


def rt60_env(n, rt60):
    """Decays 60 dB in rt60 seconds."""
    return 10.0 ** (-3.0 * t_(n) / rt60)


def adsr(n, a, d, s, r, hold=None):
    """Times in seconds, s is a level. Release starts r seconds before the end (or after hold)."""
    e = np.zeros(n)
    na, nd, nr = n_(a), n_(d), n_(r)
    end = n - nr if hold is None else min(n - nr, n_(hold))
    for i, (lo, hi, v0, v1) in enumerate([(0, na, 0, 1), (na, na + nd, 1, s)]):
        hi = min(hi, n)
        if hi > lo:
            e[lo:hi] = np.linspace(v0, v1, hi - lo, endpoint=False)
    e[na + nd:max(na + nd, end)] = s
    if end < n:
        e[end:] = np.linspace(s, 0, n - end)
    return e


def smooth_random(rng, n, rate_hz, depth=1.0, periodic=True):
    """Slowly wandering control signal in about 0..1 (mean 0.5), changing on a time scale of 1/rate_hz seconds.
    Periodic over n samples when periodic=True, so loops stay seamless."""
    f = np.fft.rfftfreq(n, 1.0 / SR)
    spec = (rng.standard_normal(len(f)) + 1j * rng.standard_normal(len(f))) * np.exp(-(f / max(rate_hz, 1e-3)) ** 2)
    spec[0] = 0
    x = np.fft.irfft(spec, n)
    x /= (np.std(x) + 1e-12)
    return np.clip(0.5 + 0.25 * depth * x, 0.0, 1.0)


def gust(rng, n, rate_hz=0.12, sharp=1.8):
    """Wind-like swells: mostly low with occasional surges. 0..1."""
    return smooth_random(rng, n, rate_hz, depth=2.4) ** sharp
