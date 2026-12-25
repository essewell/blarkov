"""Filters: Butterworth sections, RBJ biquads, resonators, one-pole smoothers, all-pass decorrelation."""
import numpy as np
from scipy import signal

from .core import SR


def _sos(x, sos):
    return signal.sosfilt(sos, x, axis=-1)


def lp(x, fc, order=2):
    fc = min(fc, SR * 0.49)
    return _sos(x, signal.butter(order, fc, 'low', fs=SR, output='sos'))


def hp(x, fc, order=2):
    return _sos(x, signal.butter(order, max(fc, 1.0), 'high', fs=SR, output='sos'))


def bp(x, lo, hi, order=2):
    hi = min(hi, SR * 0.49)
    return _sos(x, signal.butter(order, [lo, hi], 'band', fs=SR, output='sos'))


def _biquad(x, b, a):
    return signal.lfilter(np.array(b) / a[0], np.array(a) / a[0], x, axis=-1)


def peak_eq(x, f0, gain_db, q=1.0):
    A = 10 ** (gain_db / 40); w = 2 * np.pi * f0 / SR; al = np.sin(w) / (2 * q); c = np.cos(w)
    return _biquad(x, [1 + al * A, -2 * c, 1 - al * A], [1 + al / A, -2 * c, 1 - al / A])


def low_shelf(x, f0, gain_db, s=0.8):
    A = 10 ** (gain_db / 40); w = 2 * np.pi * f0 / SR; c = np.cos(w)
    al = np.sin(w) / 2 * np.sqrt((A + 1 / A) * (1 / s - 1) + 2); k = 2 * np.sqrt(A) * al
    return _biquad(x, [A * ((A + 1) - (A - 1) * c + k), 2 * A * ((A - 1) - (A + 1) * c), A * ((A + 1) - (A - 1) * c - k)],
                   [(A + 1) + (A - 1) * c + k, -2 * ((A - 1) + (A + 1) * c), (A + 1) + (A - 1) * c - k])


def high_shelf(x, f0, gain_db, s=0.8):
    A = 10 ** (gain_db / 40); w = 2 * np.pi * f0 / SR; c = np.cos(w)
    al = np.sin(w) / 2 * np.sqrt((A + 1 / A) * (1 / s - 1) + 2); k = 2 * np.sqrt(A) * al
    return _biquad(x, [A * ((A + 1) + (A - 1) * c + k), -2 * A * ((A - 1) + (A + 1) * c), A * ((A + 1) + (A - 1) * c - k)],
                   [(A + 1) - (A - 1) * c + k, 2 * ((A - 1) - (A + 1) * c), (A + 1) - (A - 1) * c - k])


def resonator(x, f0, q):
    """Two-pole band-pass with unity gain at f0: rings at f0 for about q/(pi f0) seconds."""
    w = 2 * np.pi * f0 / SR; al = np.sin(w) / (2 * q); c = np.cos(w)
    return _biquad(x, [al, 0, -al], [1 + al, -2 * c, 1 - al])


def onepole_lp(x, fc):
    a = np.exp(-2 * np.pi * fc / SR)
    return signal.lfilter([1 - a], [1, -a], x, axis=-1)


def allpass_chain(x, amount, rng=None):
    """A few first-order all-passes with slightly random corner: same loudness, different phase. Used to decorrelate stereo."""
    rng = rng or np.random.default_rng(1)
    y = x
    for _ in range(4):
        fc = float(rng.uniform(300, 3000)); k = np.tan(np.pi * fc / SR)
        a = (k - 1) / (k + 1)
        if amount < 0:
            a = -a
        y = signal.lfilter([a, 1], [1, a], y, axis=-1)
    return y


def air_absorb(x, distance_m):
    """High frequencies fade with distance: a gentle low-pass whose corner falls from 12 kHz at 5 m to 1.2 kHz at 600 m,
    plus a bit of low shelf loss the far end keeps (ground effect)."""
    fc = float(np.clip(14000 * (5.0 / max(distance_m, 5.0)) ** 0.55, 900, 14000))
    return lp(x, fc, order=2)
