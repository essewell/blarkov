"""Painted fields: decals, stains, paths and puddles as numpy arrays over a tile rectangle, in GAME coordinates.

A Fields object holds named 0..1 layers. The same arrays feed the ground shader (as masks), the heightfield (puddles sink)
and the scatter (litter only where there is litter), so everything agrees on where things are.
"""
import numpy as np

import mapdata as md


def smooth(x, lo, hi):
    t = np.clip((np.asarray(x, float) - lo) / (hi - lo), 0, 1)
    return t * t * (3 - 2 * t)


class Fields:
    def __init__(self, win, res, noise):
        self.win, self.res, self.noise = win, res, noise
        x0, y0, x1, y1 = win
        self.w, self.h = round((x1 - x0) * res), round((y1 - y0) * res)
        self.X, self.Y = np.meshgrid(x0 + (np.arange(self.w) + 0.5) / res, y0 + (np.arange(self.h) + 0.5) / res)
        self.layers = {}

    def get(self, name):
        if name not in self.layers:
            self.layers[name] = np.zeros((self.h, self.w), np.float32)
        return self.layers[name]

    def put(self, name, a, mode='max'):
        cur = self.get(name)
        a = np.clip(a, 0, 1).astype(np.float32)
        self.layers[name] = np.maximum(cur, a) if mode == 'max' else np.clip(cur + a, 0, 1)

    def at(self, name, x, y):
        """Value of a layer at game points (for scatter)."""
        return md.sample(self.get(name), x, y, self.win[0], self.win[1], self.res)

    # -- painters -----------------------------------------------------------------
    def disc(self, name, x, y, r, strength=1.0, soft=0.6, rough=0.0, seed=0, mode='max'):
        """A soft round patch. soft is the share of the radius the edge is spread over, rough breaks the edge up."""
        d = np.hypot(self.X - x, self.Y - y)
        if rough:
            d = d + (self.noise(self.X, self.Y, 1.0 / max(r, 0.2) * 2.2, 3, seed) - 0.5) * r * rough
        self.put(name, smooth(d, r, r * (1 - soft)) * strength, mode)

    def ellipse(self, name, x, y, rx, ry, turn=0.0, strength=1.0, soft=0.5, rough=0.0, seed=0, mode='max'):
        c, s = np.cos(np.radians(turn)), np.sin(np.radians(turn))
        dx, dy = self.X - x, self.Y - y
        u, v = (dx * c + dy * s) / rx, (-dx * s + dy * c) / ry
        d = np.hypot(u, v)
        if rough:
            d = d + (self.noise(self.X, self.Y, 2.0 / max(min(rx, ry), 0.15), 3, seed) - 0.5) * rough
        self.put(name, smooth(d, 1.0, 1.0 - soft) * strength, mode)

    def dist_to_path(self, pts, reach=None):
        """Distance in tiles to a polyline. With `reach`, pixels further than that from every segment only get a large number,
        and each segment only touches the pixels near it, so a long path over a small window stays cheap."""
        best = np.full(self.X.shape, 1e9)
        x0, y0 = self.win[0], self.win[1]
        pad = 3.0 if reach is None else reach
        for (ax, ay), (bx, by) in zip(pts, pts[1:]):
            i0, i1 = int((min(ax, bx) - pad - x0) * self.res), int((max(ax, bx) + pad - x0) * self.res) + 1
            j0, j1 = int((min(ay, by) - pad - y0) * self.res), int((max(ay, by) + pad - y0) * self.res) + 1
            i0, i1, j0, j1 = max(i0, 0), min(i1, self.w), max(j0, 0), min(j1, self.h)
            if i0 >= i1 or j0 >= j1:
                continue
            X, Y = self.X[j0:j1, i0:i1], self.Y[j0:j1, i0:i1]
            dx, dy = bx - ax, by - ay
            L2 = max(dx * dx + dy * dy, 1e-9)
            t = np.clip(((X - ax) * dx + (Y - ay) * dy) / L2, 0, 1)
            best[j0:j1, i0:i1] = np.minimum(best[j0:j1, i0:i1], np.hypot(X - ax - t * dx, Y - ay - t * dy))
        return best

    def line(self, name, pts, width, strength=1.0, soft=0.4, rough=0.0, seed=0, mode='max'):
        d = self.dist_to_path(pts, width * (1.0 + rough) + 0.5)
        if rough:
            d = d + (self.noise(self.X, self.Y, 6, 3, seed) - 0.5) * width * rough
        self.put(name, smooth(d, width / 2, width / 2 * (1 - soft)) * strength, mode)

    def prints(self, name, pts, step=0.75, size=(0.13, 0.32), strength=0.9, seed=0, drift=0.05):
        """Boot prints along a path, left and right alternately, each fading as the mud wears off."""
        rng = np.random.default_rng(seed)
        pts = np.asarray(pts, float)
        seg = np.hypot(*np.diff(pts, axis=0).T)
        total = seg.sum()
        n = int(total / step)
        for i in range(n):
            s = (i + 0.5) * step
            k = np.searchsorted(np.cumsum(seg), s)
            k = min(k, len(seg) - 1)
            t = (s - (np.cumsum(seg)[k] - seg[k])) / seg[k]
            p = pts[k] + (pts[k + 1] - pts[k]) * t
            d = (pts[k + 1] - pts[k]) / seg[k]
            side = 1 if i % 2 else -1
            q = p + np.array([-d[1], d[0]]) * 0.11 * side + rng.normal(0, drift, 2)
            ang = np.degrees(np.arctan2(d[1], d[0])) + rng.normal(0, 8)
            fade = 1.0 - 0.75 * i / max(n, 1)
            self.ellipse(name, q[0], q[1], size[1] / 2, size[0] / 2, ang, strength * fade * rng.uniform(0.6, 1.0), 0.35,
                         0.12, int(rng.integers(1e6)))

    def mask_args(self, name):
        return self.get(name)
