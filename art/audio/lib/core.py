"""Basics shared by every sound script: sample rate, seeded randomness, noise, mixing, fades.

Everything is float64 numpy in the range -1..1. Mono is shape (n,), stereo is (2, n).
"""
import zlib
import numpy as np

SR = 44100


def rng_for(name, i=0):
    """Same cue and variation number always give the same sound, on any machine."""
    return np.random.default_rng(zlib.crc32(f"{name}#{i}".encode()))


def n_(sec):
    return int(round(sec * SR))


def t_(n):
    return np.arange(n) / SR


def db(x):
    return 10.0 ** (x / 20.0)


def to_db(x):
    return 20.0 * np.log10(max(float(x), 1e-12))


def white(rng, n):
    return rng.standard_normal(n)


def shaped_noise(rng, n, gain_fn, rms=1.0):
    """Noise whose spectrum is gain_fn(freq_hz). Built in the frequency domain, so it is exactly periodic in n samples:
    a loop of it has no seam. gain_fn gets an array of frequencies and returns amplitudes."""
    f = np.fft.rfftfreq(n, 1.0 / SR)
    spec = (rng.standard_normal(len(f)) + 1j * rng.standard_normal(len(f))) * gain_fn(np.maximum(f, 1e-3))
    spec[0] = 0.0
    x = np.fft.irfft(spec, n)
    return x * (rms / (np.sqrt(np.mean(x ** 2)) + 1e-12))


def pink(rng, n):
    return shaped_noise(rng, n, lambda f: 1.0 / np.sqrt(f))


def brown(rng, n):
    return shaped_noise(rng, n, lambda f: 1.0 / f)


def band_noise(rng, n, lo, hi, order_slope=4.0):
    """Periodic noise limited to lo..hi Hz with smooth skirts (about order_slope octaves of 6 dB per octave)."""
    def g(f):
        a = 1.0 / (1.0 + (lo / f) ** order_slope) if lo > 0 else 1.0
        b = 1.0 / (1.0 + (f / hi) ** order_slope) if hi > 0 else 1.0
        return a * b
    return shaped_noise(rng, n, g)


def mix_into(dst, src, at_sec=0.0, gain=1.0):
    """Add src into dst starting at at_sec (dst is not grown; what falls past the end is dropped)."""
    i = int(round(at_sec * SR))
    if i >= dst.shape[-1] or i + src.shape[-1] <= 0:
        return dst
    s0 = max(0, -i)
    e = min(src.shape[-1], dst.shape[-1] - i)
    dst[..., i + s0:i + e] += src[..., s0:e] * gain
    return dst


def silence(sec, ch=1):
    n = n_(sec)
    return np.zeros(n) if ch == 1 else np.zeros((ch, n))


def fade(x, in_ms=0.0, out_ms=0.0):
    x = x.copy()
    n = x.shape[-1]
    a, b = min(n, n_(in_ms / 1000)), min(n, n_(out_ms / 1000))
    if a > 1:
        x[..., :a] *= np.sin(np.linspace(0, np.pi / 2, a)) ** 2
    if b > 1:
        x[..., n - b:] *= np.cos(np.linspace(0, np.pi / 2, b)) ** 2
    return x


def delay(x, sec):
    d = n_(sec)
    out = np.zeros_like(x)
    if d < x.shape[-1]:
        out[..., d:] = x[..., :x.shape[-1] - d]
    return out


def to_stereo(x, width=0.0, rng=None, pan=0.0):
    """Mono to stereo. width > 0 adds a short decorrelating delay and tone difference so it does not collapse to the middle."""
    if x.ndim == 2:
        return x
    l, r = x * np.sqrt(0.5 * (1 - pan)), x * np.sqrt(0.5 * (1 + pan))
    if width > 0:
        from .filt import allpass_chain
        l, r = allpass_chain(l, width, rng), allpass_chain(r, -width, rng)
    return np.stack([l, r])


def soft_clip(x, drive=1.0):
    return np.tanh(x * drive) / np.tanh(drive)


def saturate_asym(x, drive=1.0, bias=0.1):
    """Valve-ish asymmetric saturation: adds even harmonics. Bias is removed again."""
    y = np.tanh(x * drive + bias) - np.tanh(bias)
    return y / (np.abs(y).max() + 1e-12) * np.abs(x).max()
