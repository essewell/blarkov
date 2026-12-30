"""Small mechanical parts that guns, cases and gear are made of: a hard tap, a sliding scrape, a ratchet, loose rounds, cloth.

Every part is physical in outline: a tap is a few stiff-bar modes ringing, a scrape is friction noise whose brightness follows
the speed and whose roughness is stick-slip, a ratchet is taps at a changing rate, loose rounds are taps at random times with
falling strength. Sizes are in "size" units where 1.0 is a rifle receiver; a bigger part rings lower and longer.
"""
import numpy as np

from . import core, env, filt, synth
from .core import SR, n_, white


def tap(rng, size=1.0, hard=1.0, decay=0.02, f_lo=900.0, f_hi=6500.0, modes=9, dur=None):
    """One hit of metal on metal. size < 1 is a small part (rings high), hard 0..1 sets how much of the highs it keeps."""
    dur = dur or min(0.18, decay * 6 + 0.01)
    f_lo, f_hi = f_lo / size ** 0.5, f_hi * (0.55 + 0.45 * hard) / size ** 0.3
    x = synth.strike(n_(dur), f_lo, max(f_hi, f_lo * 1.6), rng, modes, decay * size ** 0.4)
    x = x + 0.5 * synth.click(n_(dur), rng, 5000 * hard + 1500, 0.0007)
    return x / (np.abs(x).max() + 1e-9)


def thud(rng, f=110.0, tau=0.03, dur=0.18, drop=0.35):
    """Low knock of a heavy thing against a heavy thing, pitch falling a little as it settles."""
    k = 1 + 0.06 * rng.standard_normal()
    return synth.thump(n_(dur), f * k, f * k * (1 - drop), tau * (1 + 0.1 * rng.standard_normal()), 0.012)


def scrape(rng, dur, f_lo=1200.0, f_hi=7000.0, rough=0.6, profile=None, body_f=None, level=1.0):
    """Metal sliding on metal. Friction noise whose brightness and loudness follow the speed profile (default: a hump), roughened
    by stick-slip, with the part's own resonance ringing a little (body_f)."""
    n = n_(dur)
    t = np.linspace(0, 1, n)
    sp = profile(t) if profile else np.sin(np.pi * t) ** 0.8
    sp = np.clip(sp, 0, 1)
    raw = white(rng, n)
    dark = filt.bp(raw, f_lo * 0.5, f_lo * 2.2, 2)
    bright = filt.bp(raw, f_lo, f_hi, 2)
    mix = dark * (1 - sp) + bright * sp
    slip = 1.0 + rough * (env.smooth_random(rng, n, 180.0 + 220.0 * rng.random(), 1.0, periodic=False) - 0.5) * 4.0
    slip = np.clip(slip, 0.1, 2.5)
    # stick-slip also shows as a faint pitch, from the sliding speed over the surface's lay
    out = mix * slip * sp ** 1.3
    if body_f:
        ring = filt.resonator(white(rng, n) * sp ** 2 * 0.3, body_f * (1 + 0.03 * rng.standard_normal()), 14)
        out = out + ring * 0.9
    return out * level / (np.abs(out).max() + 1e-9)


def ratchet(rng, dur, hz0, hz1, size=0.6, level=1.0, hard=0.8):
    """Teeth of a sear or a catch going past: taps whose rate changes from hz0 to hz1 over dur, each a little different."""
    out = np.zeros(n_(dur))
    t = 0.0
    while t < dur - 0.004:
        rate = hz0 + (hz1 - hz0) * (t / dur)
        c = tap(rng, size * (1 + 0.1 * rng.standard_normal()), hard, 0.004, 1500, 6000, 5, 0.03)
        core.mix_into(out, c, t, level * (0.6 + 0.4 * rng.random()))
        t += (1.0 / rate) * (1 + 0.12 * rng.standard_normal())
    return out


def loose_rounds(rng, dur, count, size=0.35, level=1.0, hollow=0.0):
    """Cartridges shifting in a magazine: small brass taps at random times, each softer than the last. hollow adds the tin
    drum or box they knock inside."""
    out = np.zeros(n_(dur))
    for k in range(count):
        at = dur * (rng.random() ** 1.4) * 0.9
        c = tap(rng, size * (0.8 + 0.5 * rng.random()), 0.5, 0.009, 2200, 7500, 6, 0.04)
        core.mix_into(out, c, at, level * (1.0 - 0.6 * at / dur) * (0.4 + 0.6 * rng.random()))
    if hollow:
        n = len(out)
        box = filt.resonator(out, 620 * (1 + 0.05 * rng.standard_normal()), 7) * hollow
        out = out + box
    return out


def cloth(rng, dur, lo=250.0, hi=2800.0, level=1.0, shape=None, grain=0.5):
    """Hand, glove, sling and coat: band-limited noise with a slow irregular envelope, roughened so it is not a hiss."""
    n = n_(dur)
    t = np.linspace(0, 1, n)
    e = shape(t) if shape else np.sin(np.pi * t) ** 1.2
    x = filt.bp(white(rng, n), lo, hi, 1)
    rough = np.clip(1 + grain * (env.smooth_random(rng, n, 60 + 90 * rng.random(), 1.0, periodic=False) - 0.5) * 4, 0.2, 2.5)
    out = x * e * rough
    return out * level / (np.abs(out).max() + 1e-9)


def air_puff(rng, dur=0.03, f=900.0, level=1.0):
    """The little puff of air from a magazine leaving a well or a bolt closing on a cushion."""
    n = n_(dur)
    x = filt.bp(white(rng, n), f * 0.5, f * 2.0, 1) * env.exp_env(n, dur / 3, 0.002)
    return x * level / (np.abs(x).max() + 1e-9)


def place(dst, parts):
    """Mix a list of (array, time_s, gain) into dst."""
    for arr, at, g in parts:
        # a part that was cut to a fixed length may still be ringing at its end: fade the last few ms so it cannot click
        ms = min(8.0, 1000.0 * arr.shape[-1] / SR * 0.3)
        core.mix_into(dst, core.fade(arr, 0, ms) if ms > 0.5 else arr, at, g)
    return dst


def jit(rng, x, rel=0.05):
    return x * (1.0 + rel * rng.standard_normal())
