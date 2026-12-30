"""Loudness (BS.1770 style K-weighting), true peak and a look-ahead limiter."""
import numpy as np
from scipy import signal
from scipy.ndimage import minimum_filter1d, uniform_filter1d

from .core import SR


def _k_weight(x):
    # pre-filter (high shelf, +4 dB at 1.68 kHz) and RLB high-pass (38 Hz), designed for any sample rate
    f0, g, q = 1681.974450955533, 3.999843853973347, 0.7071752369554196
    K = np.tan(np.pi * f0 / SR); Vh = 10 ** (g / 20); Vb = Vh ** 0.4996667741545416
    a0 = 1 + K / q + K * K
    b = [(Vh + Vb * K / q + K * K) / a0, 2 * (K * K - Vh) / a0, (Vh - Vb * K / q + K * K) / a0]
    a = [1, 2 * (K * K - 1) / a0, (1 - K / q + K * K) / a0]
    x = signal.lfilter(b, a, x, axis=-1)
    f0, q = 38.13547087602444, 0.5003270373238773
    K = np.tan(np.pi * f0 / SR)
    a = [1, 2 * (K * K - 1) / (1 + K / q + K * K), (1 - K / q + K * K) / (1 + K / q + K * K)]
    return signal.lfilter([1, -2, 1], a, x, axis=-1)


def lufs(x):
    """Integrated loudness, gated only at -70 LUFS (the files are short; relative gating would eat the point of them)."""
    y = _k_weight(x)
    y = y[None] if y.ndim == 1 else y
    m = 0.4 * SR; hop = int(0.1 * SR)
    if y.shape[-1] < m:
        z = np.sum(np.mean(y ** 2, axis=-1))
        return float(-0.691 + 10 * np.log10(z + 1e-12))
    blocks = []
    for s in range(0, y.shape[-1] - int(m) + 1, hop):
        blocks.append(np.sum(np.mean(y[:, s:s + int(m)] ** 2, axis=-1)))
    blocks = np.array(blocks)
    loud = -0.691 + 10 * np.log10(blocks + 1e-12)
    keep = blocks[loud > -70] if np.any(loud > -70) else blocks
    return float(-0.691 + 10 * np.log10(keep.mean() + 1e-12))


def true_peak_db(x):
    up = signal.resample_poly(x, 4, 1, axis=-1)
    return float(20 * np.log10(np.abs(up).max() + 1e-12))


def limit(x, ceiling_db=-1.0, lookahead_ms=2.0, release_ms=40.0):
    """Look-ahead limiter: gain falls before a peak arrives and recovers slowly. Then a final check on the true peak."""
    if true_peak_db(x) <= ceiling_db:
        return x
    c = 10 ** (ceiling_db / 20)
    la = max(2, int(SR * lookahead_ms / 1000))
    mono = np.abs(x).max(axis=0) if x.ndim == 2 else np.abs(x)
    g = np.minimum(1.0, c / (mono + 1e-12))
    g = uniform_filter1d(minimum_filter1d(g, size=2 * la + 1), size=la)
    k = 1.0 - np.exp(-1.0 / (SR * release_ms / 1000))
    out = g.tolist()
    prev = 1.0
    for i, gi in enumerate(out):  # recover slowly after a reduction
        prev = min(gi, prev + (1.0 - prev) * k)
        out[i] = prev
    y = x * np.array(out)
    tp = true_peak_db(y)
    return y * 10 ** ((ceiling_db - tp) / 20) if tp > ceiling_db else y


def normalise(x, mode, level, ceiling_db=-1.0):
    """mode 'lufs': scale to that integrated loudness, then limit to the ceiling. mode 'peak': scale the true peak to level dB.
    Returns (y, gain_db, limited_db) where limited_db is how much the limiter took off the highest peak."""
    if mode == "peak":
        tp = true_peak_db(x)
        y = x * 10 ** ((level - tp) / 20)
        return y, level - tp, 0.0
    g = level - lufs(x)
    y = x * 10 ** (g / 20)
    before = true_peak_db(y)
    y = limit(y, ceiling_db)
    return y, g, max(0.0, before - true_peak_db(y))
