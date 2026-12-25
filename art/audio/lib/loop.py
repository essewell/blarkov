"""Loops without a seam, and variations of one sound."""
import numpy as np

from .core import SR, n_


def loop_xfade(x, xfade_s=0.5):
    """Make any texture loop: the last xfade_s seconds are faded into the first ones (equal power for noise-like material),
    and the file is that much shorter. Use for sources that are not periodic by construction (shaped_noise() is)."""
    m = n_(xfade_s)
    n = x.shape[-1]
    if n < 3 * m:
        raise ValueError("source too short for that crossfade")
    k = np.linspace(0, np.pi / 2, m)
    head, tail = x[..., :m], x[..., n - m:]
    mid = tail * np.cos(k) + head * np.sin(k)
    return np.concatenate([mid, x[..., m:n - m]], axis=-1)


def seam_report(x, ms=40):
    """How well a loop joins: the jump across the seam relative to the signal's own sample-to-sample change, and the level
    difference between the last and first ms milliseconds (a loop should be near 0 dB and near 1.0)."""
    m = n_(ms / 1000)
    mono = x if x.ndim == 1 else x.mean(0)
    jump = abs(mono[0] - mono[-1])
    typical = np.median(np.abs(np.diff(mono))) + 1e-12
    a, b = mono[:m], mono[-m:]
    lvl = 20 * np.log10((np.sqrt(np.mean(a ** 2)) + 1e-12) / (np.sqrt(np.mean(b ** 2)) + 1e-12))
    return {"jump_over_typical": float(jump / typical), "head_vs_tail_db": float(lvl)}


def variants(fn, name, count, **kw):
    """Call fn(rng, index) count times with seeds derived from name; returns the list."""
    from .core import rng_for
    return [fn(rng_for(name, i), i, **kw) for i in range(count)]
