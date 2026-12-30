"""A few numbers that say what a gun shot is like apart from its pitch, to check that seven guns are seven guns.

timbre: octave balance of the first 40 ms with its mean removed (shape of the spectrum, not its level), 125 Hz to 8 kHz.
low: how much of the first 100 ms is below 250 Hz, in dB (a boom against a snap).
tail: milliseconds from the peak until a 20 ms smoothed envelope has fallen 30 dB.
ring: how peaky the 1.5 to 9 kHz spectrum is between 8 and 80 ms (a ringing jacket or stock against plain noise), in dB.
attack_mech: relative level of the 700 to 3200 Hz band 8 to 40 ms after the crack against the first 8 ms (how much mechanism there is).
"""
import numpy as np
from scipy import signal

from .core import SR, n_
from . import filt
from .check import _mono

BANDS = [125, 250, 500, 1000, 2000, 4000, 8000]


def features(x):
    m = _mono(x)
    pk = int(np.argmax(np.abs(m)))
    m = m[max(0, pk - n_(0.002)):]

    def band_e(seg, lo, hi):
        return float(np.sum(filt.bp(seg, lo, min(hi, SR * 0.45), 2) ** 2) + 1e-18)

    s40 = m[:n_(0.04)]
    bal = np.array([10 * np.log10(band_e(s40, f / 1.414, f * 1.414)) for f in BANDS])
    s100 = m[:n_(0.1)]
    low = 10 * np.log10(band_e(s100, 30, 250) / (band_e(s100, 30, 16000)))
    env = np.sqrt(np.convolve(m ** 2, np.ones(n_(0.02)) / n_(0.02), "same"))
    k = int(np.argmax(env))
    below = np.nonzero(env[k:] < env[k] * 10 ** (-30 / 20))[0]
    tail = float(below[0] / SR * 1000) if len(below) else len(m) / SR * 1000
    seg = m[n_(0.008):n_(0.08)]
    f, p = signal.welch(seg, SR, nperseg=1024)
    sel = (f > 1500) & (f < 9000)
    ring = 10 * np.log10(np.max(p[sel]) / (np.median(p[sel]) + 1e-18))
    mech = 10 * np.log10(band_e(m[n_(0.008):n_(0.04)], 700, 3200) / band_e(m[:n_(0.008)], 700, 3200))
    return {"timbre": bal - bal.mean(), "low": float(low), "tail": tail, "ring": float(ring), "mech": float(mech)}


def distance(a, b):
    """Rough 'how different do these sound' in units where about 1 means a listener would hear it without trying: 3 dB of timbre
    shape, 4 dB of boominess, a third more or less tail, 4 dB of ringing, 5 dB of mechanism."""
    t = float(np.sqrt(np.mean((a["timbre"] - b["timbre"]) ** 2))) / 3.0
    parts = [t, abs(a["low"] - b["low"]) / 4.0, abs(np.log(a["tail"] / b["tail"])) / np.log(1.33),
             abs(a["ring"] - b["ring"]) / 4.0, abs(a["mech"] - b["mech"]) / 5.0]
    return float(np.sqrt(sum(p * p for p in parts))), parts
