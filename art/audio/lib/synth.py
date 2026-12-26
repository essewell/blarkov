"""Sound generators: modal banks, struck things, strings (Karplus-Strong and bowed waveguide), bubbles, wind, grains."""
import numpy as np
from scipy import signal

from .core import SR, n_, t_, white, band_noise
from . import filt, env


def modal(n, freqs, amps, decays, rng=None, jitter=0.0):
    """Sum of damped sinusoids: how a struck bar, plate, bell or box rings. decays are the 1/e times in seconds.
    jitter is the relative random detune of each mode (real objects are never exact)."""
    t = t_(n)
    out = np.zeros(n)
    for f, a, d in zip(freqs, amps, decays):
        if rng is not None and jitter:
            f *= 1.0 + jitter * rng.standard_normal()
        if f >= SR * 0.48:
            continue
        out += a * np.exp(-t / d) * np.sin(2 * np.pi * f * t)
    return out


def inharmonic_modes(f0, count, stretch, rng, spread=0.04):
    """Mode frequencies of a stiff bar or plate: f0 * k^stretch with irregular spacing. Returns freqs, relative amps."""
    ks = np.arange(1, count + 1)
    f = f0 * ks ** stretch * (1 + spread * rng.standard_normal(count))
    a = 1.0 / ks ** 0.8 * (0.5 + rng.random(count))
    return f, a / a.max()


def strike(n, f_lo, f_hi, rng, count=12, decay=0.05, stretch=1.35, jitter=0.01):
    """A short tap of something hard and metal-ish: stiff-bar modes between f_lo and f_hi, higher modes dying sooner."""
    f0 = rng.uniform(f_lo, f_hi) / count ** (stretch * 0.6)
    fr, a = inharmonic_modes(f0, count, stretch, rng)
    keep = (fr > f_lo * 0.5) & (fr < f_hi * 1.5)
    fr, a = fr[keep], a[keep]
    dec = decay * (0.4 + rng.random(len(fr))) * (2000.0 / np.maximum(fr, 200.0)) ** 0.35
    return modal(n, fr, a, dec, rng, jitter)


def click(n, rng, bright=6000.0, tau=0.0006):
    """Broadband tick: a noise grain with a very fast decay, high-passed so it does not thump."""
    return filt.hp(white(rng, n) * env.exp_env(n, tau), bright * 0.25, 1)


def thump(n, f0, f_end, tau, drop_tau=0.02):
    """Low body: a sine whose pitch falls from f0 to f_end, decaying with tau."""
    t = t_(n)
    f = f_end + (f0 - f_end) * np.exp(-t / drop_tau)
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / tau)


def band_decay_noise(rng, n, bands):
    """Noise whose frequency bands each decay on their own clock: bands = [(lo_hz, hi_hz, rt60_s, level), ...].
    This is how a real tail behaves: highs die first."""
    out = np.zeros(n)
    for lo, hi, rt, lvl in bands:
        out += lvl * band_noise(rng, n, lo, hi) * env.rt60_env(n, rt)
    return out


def karplus(f0, dur, rng, damping=0.5, brightness=0.9, excite=None):
    """Plucked or struck string: a delay line with a low-pass in the loop. damping 0..1 (1 dies fastest)."""
    n = n_(dur)
    d = SR / f0 - 0.5
    N = int(d)
    frac = d - N
    exc = excite if excite is not None else filt.lp(white(rng, N + 2), 800 + 12000 * brightness, 1)
    x = np.zeros(n)
    m = min(len(exc), n)
    x[:m] = exc[:m] * np.hanning(len(exc))[:m] ** 0.3
    g = 1.0 - 0.012 * (0.2 + damping * 4)
    a = np.zeros(N + 3)
    a[0] = 1.0
    a[N] -= g * 0.5 * (1 - frac)
    a[N + 1] -= g * 0.5
    a[N + 2] -= g * 0.5 * frac
    y = signal.lfilter([1.0], a, x)
    return y / (np.abs(y).max() + 1e-12)


def bowed(f0, dur, rng, pressure=0.25, speed=0.12, vib_hz=5.0, vib_depth=0.004, swell=(0.4, 0.8), sr_int=11025, bow_pos=0.13):
    """Bowed string waveguide (after Smith): the string is two delay loops meeting at the bow, which sticks and slips through
    a nonlinear friction curve; the bridge end loses highs. Run at a lower internal rate (11 kHz is plenty for low strings)
    and upsampled. The slow swell in and out and the bow noise are what make it sound drawn rather than switched on."""
    n = int(dur * sr_int)
    L = sr_int / f0 - 0.9                      # the loss filter adds about a sample of delay
    Lb = max(3, int(round(L * bow_pos))); Lr = max(3, int(round(L - Lb)))
    bufR = np.zeros(Lr); bufN = np.zeros(Lb)
    ir = ib = 0
    t = np.arange(n) / sr_int
    ev = np.clip(np.minimum(t / swell[0], (dur - t) / swell[1]), 0, 1) ** 1.2
    vib = 1.0 + vib_depth * np.sin(2 * np.pi * vib_hz * t) * np.minimum(1, t / 1.2)
    noise = rng.standard_normal(n) * 0.012
    out = np.zeros(n)
    lpz = 0.0
    for i in range(n):
        vsr = bufR[ir]
        lpz += 0.6 * (vsr - lpz)
        vsr = -0.997 * lpz                     # bridge: inverted, duller
        vsl = -0.998 * bufN[ib]                # nut: inverted
        dv = speed * ev[i] * vib[i] - (vsl + vsr) + noise[i]
        f = (abs(dv) * (3.0 + 20.0 * pressure * ev[i]) + 0.75) ** -4.0
        dvo = dv * min(f, 1.0)
        bufR[ir] = vsl + dvo
        bufN[ib] = vsr + dvo
        ir += 1
        if ir == Lr:
            ir = 0
        ib += 1
        if ib == Lb:
            ib = 0
        out[i] = vsr
    out -= out.mean()
    out /= (np.abs(out).max() + 1e-12)
    return signal.resample_poly(out, SR, sr_int)[:n_(dur)]


def bowed_additive(f0, dur, rng, harmonics=24, tilt=1.1, vib_hz=5.2, vib_depth=0.006, swell=(0.5, 0.9), bow_noise=0.03, body=None):
    """The cheap, controllable way to a drawn string tone: harmonic series with a 1/k^tilt roll-off, slow drift, bow noise,
    then body resonances. bowed() is the physical model; this one is quick enough for minutes of music."""
    n = n_(dur)
    t = t_(n)
    ev = np.clip(np.minimum(t / swell[0], (dur - t) / swell[1]), 0, 1) ** 1.3
    vib = 1 + vib_depth * np.sin(2 * np.pi * vib_hz * t + rng.uniform(0, 6.28)) * np.minimum(1, t / 1.5)
    drift = env.smooth_random(rng, n, 0.7, 0.4, periodic=False) - 0.5
    phase = 2 * np.pi * np.cumsum(f0 * vib * (1 + 0.002 * drift)) / SR
    out = np.zeros(n)
    for k in range(1, harmonics + 1):
        if f0 * k > SR * 0.45:
            break
        out += (1.0 / k ** tilt) * (1.0 + 0.1 * rng.standard_normal()) * np.sin(k * phase + rng.uniform(0, 6.28))
    out *= ev
    bn = filt.bp(white(rng, n), f0 * 2, f0 * 14, 1) * ev * bow_noise * (1 + 3 * np.abs(np.sin(2 * np.pi * f0 * 0.5 * t)))
    out = out + bn * np.abs(out).max()
    for f, g, q in (body or [(95, 5, 3), (190, 3, 4), (280, 6, 5), (430, 3, 5), (560, 4, 6), (900, -2, 3)]):
        out = filt.peak_eq(out, f, g, q)
    return out / (np.abs(out).max() + 1e-12)


def bubbles(rng, n, rate_hz, r_lo=0.0008, r_hi=0.006, level=1.0):
    """Water bubbles. Minnaert: f = 3.26 / r Hz for a radius r metres; each rings and climbs in pitch as it rises. Poisson times."""
    out = np.zeros(n)
    for _ in range(rng.poisson(rate_hz * n / SR)):
        r = r_lo * (r_hi / r_lo) ** rng.random()
        f = 3.26 / r
        m = n_(min(0.12, 100.0 / f))
        t = np.arange(m) / SR
        fr = f * (1 + 0.6 * t * f / 20.0 * rng.uniform(0.3, 1.0))
        a = level * (r / r_hi) ** 1.3 * np.exp(-t * (f / 25.0 + 20)) * np.minimum(1.0, t / 0.0006)
        at = rng.integers(0, max(1, n - m))
        out[at:at + m] += a * np.sin(2 * np.pi * np.cumsum(fr) / SR)
    return out


def grains(rng, n, rate_hz, lo, hi, tau_lo=0.0004, tau_hi=0.004, level_sigma=0.6):
    """Granular texture: many tiny filtered noise grains at random times with log-normal levels. Gravel, grit, rain, rustle."""
    out = np.zeros(n)
    for _ in range(rng.poisson(rate_hz * n / SR)):
        tau = np.exp(rng.uniform(np.log(tau_lo), np.log(tau_hi)))
        m = max(8, int(tau * SR * 6))
        g = white(rng, m) * np.exp(-np.arange(m) / (tau * SR))
        fc = np.exp(rng.uniform(np.log(lo), np.log(hi)))
        if m > 12:
            g = filt.bp(g, fc * 0.7, min(fc * 1.4, SR * 0.45), 1)
        at = rng.integers(0, max(1, n - m))
        out[at:at + m] += g * np.exp(level_sigma * rng.standard_normal())
    return out


_WIND_BANDS = [  # lo, hi, level, gust exponent (a hard gust pushes the highs more), wobble rate Hz
    (18, 120, 1.0, 1.0, 0.8), (120, 420, 0.8, 1.3, 1.3), (420, 1400, 0.5, 1.7, 2.2),
    (1400, 4200, 0.22, 2.2, 3.5), (4200, 9000, 0.07, 2.8, 5.0),
]


def wind(rng, n, strength=0.6, whistle=0.25, gust_rate=0.11):
    """Wind as the ear gets it: low buffeting rumble, a mid body, high hiss and thin whistles round edges, each band pushed by
    the same gusts with its own lag and wobble. Periodic over n samples. Returns stereo (2, n): the lows are coherent between
    the ears, the highs are not, and the gust swings slowly between left and right. Level is arbitrary; normalise afterwards."""
    gusts = strength * env.gust(rng, n, gust_rate) + (1 - strength) * 0.15
    common = [band_noise(rng, n, lo, hi, 3.0) for lo, hi, *_ in _WIND_BANDS]
    chans = [np.zeros(n), np.zeros(n)]
    for c in range(2):
        for bi, (lo, hi, lvl, ex, wob) in enumerate(_WIND_BANDS):
            k = 0.95 if hi <= 420 else (0.6 if hi <= 1400 else 0.25)
            sig = k * common[bi] + (1 - k * k) ** 0.5 * band_noise(rng, n, lo, hi, 3.0)
            lagged = np.roll(gusts, int(SR * 0.05 * bi))
            wobble = 0.75 + 0.5 * env.smooth_random(rng, n, wob, 1.0)
            chans[c] += sig * lvl * (0.12 + lagged ** ex) * wobble
    f = np.fft.rfftfreq(n, 1 / SR)
    for fw, q, pan in ((680, 40, 0.3), (1130, 55, 0.7), (2250, 70, 0.5)):
        src = band_noise(rng, n, fw * 0.6, fw * 1.6, 4.0)
        peaky = np.fft.irfft(np.fft.rfft(src) / (1.0 + ((f - fw) / (fw / q)) ** 2), n)
        peaky /= (np.std(peaky) + 1e-12)
        gate = np.clip((gusts - 0.45) * 2.4, 0, 1) ** 2 * (1.0 + 0.5 * (env.smooth_random(rng, n, 0.2, 1.0) - 0.5))
        chans[0] += whistle * 0.35 * peaky * gate * (1 - pan) * 2
        chans[1] += whistle * 0.35 * peaky * gate * pan * 2
    out = np.stack(chans)
    sway = 0.5 + 0.36 * (env.smooth_random(rng, n, 0.07, 1.0) - 0.5)
    out[0] *= 2 * sway
    out[1] *= 2 * (1 - sway)
    return out
