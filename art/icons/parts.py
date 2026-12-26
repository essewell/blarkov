"""Shared pieces for the item icon models. Guns and flat things lie on their side: the camera looks straight down,
the muzzle points east (+x), the top of the gun is north (+y)."""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lib import fields, mats, model, render  # noqa: E402,F401
from lib.mats import PAL  # noqa: E402,F401
from lib.nodes import shade  # noqa: E402,F401


def rect(x0, y0, x1, y1):
    return [(x0, y0), (x1, y0), (x1, y1), (x0, y1)]


def poly(pts, mat, z0=0.0, z1=0.04, bevel=0.003, at=(0, 0, 0)):
    return model.slab(pts, mat, z0, z1, bevel, at)


def bar(x0, y0, x1, y1, mat, z0=0.0, z1=0.04, bevel=0.003):
    return poly(rect(x0, y0, x1, y1), mat, z0, z1, bevel)


def bez(p0, c, p1, n=14):
    t = np.linspace(0, 1, n)[:, None]
    p0, c, p1 = (np.asarray(v, float) for v in (p0, c, p1))
    return (1 - t) ** 2 * p0 + 2 * (1 - t) * t * c + t ** 2 * p1


def band(path, w0, w1=None):
    """Outline of a stroke of changing width along a 2D path."""
    p = np.asarray(path, float)
    w = np.linspace(w0, w1 if w1 is not None else w0, len(p))
    t = np.gradient(p, axis=0)
    t /= np.linalg.norm(t, axis=1, keepdims=True)
    n = np.column_stack([-t[:, 1], t[:, 0]])
    left, right = p + n * w[:, None] / 2, p - n * w[:, None] / 2
    return [tuple(v) for v in np.vstack([left, right[::-1]])]


def cyl(r, h, mat, at, axis='z', bevel=0.004, segments=40):
    rot = {'z': (0, 0, 0), 'x': (0, 90, 0), 'y': (-90, 0, 0)}[axis]
    return model.cylinder(r, h, mat, at, rot, bevel=bevel, segments=segments)


def sphere(r, mat, at, squash=1.0, segments=48):
    prof = [(0, -r * squash)] + [(r * math.sin(a), -r * squash * math.cos(a)) for a in np.linspace(0.15, math.pi - 0.15, 14)] + [(0, r * squash)]
    return model.lathe(prof, mat, at, segments=segments)


def ring(points, r, mat, closed=False, sides=10):
    """Wire or strap loop through 3D points."""
    pts = list(points) + ([points[0]] if closed else [])
    return model.tube(pts, r, mat, sides=sides, per=8)


# shared materials, built lazily because the scene is reset for every icon
def _m(fn, base, k):
    base.update(k)
    return fn(**base)


def GM(**k): return _m(mats.gunmetal, dict(color='soot', wear=0.18, grime=0.3, edge=0.01), k)
def POLY(**k): return _m(mats.polymer, dict(color='soot', wear=0.12, edge=0.008), k)


PAL['stock'] = shade(PAL['plank'], 0.62)


def WOOD(**k): return _m(mats.worn_wood, dict(color='stock', wear=0.25, edge=0.01), k)
def BRASS(**k): return _m(mats.brass, dict(wear=0.35, edge=0.006), k)
def STEEL(**k): return _m(mats.galvanised, dict(wear=0.3, edge=0.01), k)
