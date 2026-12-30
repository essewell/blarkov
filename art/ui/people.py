"""Clothed figures for the interface pictures. They are told by shape, cloth and hands; faces stay under a brim or turned away."""
from clutter import *  # noqa: F401,F403


def robe(rows, mat, folds=9, seed=0, n=144, per=9, crease=.35):
    """A garment as a stack of ovals. rows: (x, y, z, half width, half depth, fold depth 0..1), top or bottom first.
    Folds hang: they start where the cloth is free and deepen to the hem, never evenly spaced."""
    rows = np.array(rows, float)
    k = len(rows)
    t = np.linspace(0, k - 1, (k - 1) * per + 1)
    pts = np.array(model.smooth_path([tuple(r[:3]) for r in rows], per))
    if len(pts) != len(t):
        pts = np.column_stack([np.interp(t, np.arange(k), rows[:, i]) for i in range(3)])
    rx, ry, fd = (np.interp(t, np.arange(k), rows[:, i]) for i in (3, 4, 5))
    for a in (rx, ry, fd):                                   # round the corners of the profile
        a[1:-1] = (a[:-2] + 2 * a[1:-1] + a[2:]) / 4
    th = np.linspace(0, 2 * math.pi, n, endpoint=False)
    T, Z = np.meshgrid(th, pts[:, 2])
    wander = (fields.noise(np.cos(T) * 1.2 + seed, np.sin(T) * 1.2 + Z * .8, 1.1, 3, seed) - .5) * 5
    wave = np.cos(T * folds + wander + seed)
    wave = np.sign(wave) * np.abs(wave) ** .8
    fine = (fields.noise(T * 2 + seed, Z * 9, 1.6, 3, seed + 3) - .5) * crease
    r = 1 + fd[:, None] * (.16 * wave + .10 * np.cos(T * folds * .5 + 1.7 * wander)) + fine * .09
    v = np.stack([pts[:, 0:1] + np.cos(T) * rx[:, None] * r, pts[:, 1:2] + np.sin(T) * ry[:, None] * r, Z + 0 * T], -1).reshape(-1, 3)
    m_, i = len(pts), np.arange((len(pts) - 1) * n)
    j = i // n * n + (i % n + 1) % n
    faces = [list(q) for q in np.stack([i, j, j + n, i + n], -1)] + [list(range(n)), list(range((m_ - 1) * n, m_ * n))]
    if rows[0][2] > rows[-1][2]:
        faces = [f[::-1] for f in faces]
    ob = model.mesh(v, faces, mat, smooth=70)
    ob.data.update()
    return ob


def sleeve(pts, radii, mat, seed=0, bunch=.09, per=16):
    """An arm in cloth. The cloth bunches into rings where the arm bends and at the cuff."""
    p = np.array(model.smooth_path(pts, per))
    s = np.linspace(0, 1, len(p))
    d = np.diff(p, axis=0)
    d = d / np.linalg.norm(d, axis=1, keepdims=True)
    bend = np.zeros(len(p))
    bend[1:-1] = np.arccos(np.clip((d[1:] * d[:-1]).sum(1), -1, 1))
    bend = np.convolve(bend, np.hanning(9) / 4, 'same')
    bend = np.maximum(bend / (bend.max() + 1e-6), (s > .72) * .8)
    r = np.interp(s, np.linspace(0, 1, len(radii)), radii)
    rng = np.random.default_rng(seed)
    ring = np.convolve(rng.normal(size=len(p) + 40), np.hanning(7), 'same')[20:-20]       # uneven, like cloth, not like a hose
    ring = np.clip(ring / ring.std(), -1.8, 1.8) * .75
    r = r * (1 + bunch * (.25 + bend) * ring)
    ob = model.loft([tuple(q) for q in p], [(a, a * .93) for a in r], mat, sides=30)
    return model.wrinkle(ob, .012, 13, seed) or ob


def hand(wrist, toward, up, mat, side=1, curl=.5, s=1.0, spread=.12, thumb=.6):
    """A gloved hand from the wrist. toward: along the fingers. up: the back of the hand. side: 1 right, -1 left.
    curl 0 is flat, 1 is a fist."""
    f = V(toward).normalized()
    u = V(up)
    u = (u - f * u.dot(f)).normalized()
    r = f.cross(u) * side
    w = V(wrist)
    at = lambda a, b, c: w + (f * a + r * b + u * c) * s
    parts = [model.loft([at(-.02, 0, 0), at(.015, 0, .002), at(.05, .002, .006), at(.085, .002, .004), at(.102, .002, -.004)],
                        [(.03 * s, .027 * s), (.034 * s, .026 * s), (.044 * s, .025 * s), (.044 * s, .021 * s), (.036 * s, .014 * s)], mat, sides=20)]
    for i, (b, ln) in enumerate(((-.033, .072), (-.011, .082), (.012, .077), (.033, .06))):
        a0 = (b / .033) * spread
        q, ang, p = [at(.088, b, .0)], curl * .5, [.092, b, .0]
        for seg, cut in ((.45, 1.0), (.32, 1.25), (.23, 1.0)):
            ang += curl * cut * .62
            p = [p[0] + math.cos(ang) * ln * seg, p[1] + math.sin(a0) * ln * seg * math.cos(ang), p[2] - math.sin(ang) * ln * seg]
            q.append(at(*p))
        parts.append(model.loft(q, [.0128 * s, .0122 * s, .0112 * s, .0085 * s], mat, sides=12))
    k = thumb
    parts.append(model.loft([at(.012, -.03, -.004), at(.045, -.056, -.012 - k * .012), at(.078, -.062 + k * .02, -.02 - k * .03), at(.1, -.056 + k * .035, -.026 - k * .04)],
                            [.017 * s, .0165 * s, .0135 * s, .009 * s], mat, sides=12))
    return parts


def brim_hat(at, mat, r=.1, brim=.09, tilt=(0, 0, 0), droop=.035, back=.05, crown=.11):
    """Sou'wester: a soft dome with a brim that is long at the back."""
    n, th = 72, np.linspace(0, 2 * math.pi, 72, endpoint=False)
    prof = [(0.02, crown), (.55, crown * .93), (.86, crown * .66), (1.0, crown * .25), (1.03, 0)]
    v = []
    for a, z in prof:
        for t in th:
            v.append((math.cos(t) * r * .92 * a, math.sin(t) * r * 1.1 * a, z + .003 * math.cos(6 * t) * (a > .3)))
    for q in (.35, .7, 1.0, .97):
        for t in th:
            ln = brim + back * max(0, -math.sin(t)) ** 1.5
            rr = 1.03 * r + ln * q
            wob = .006 * math.cos(3 * t + 1) * q
            v.append((math.cos(t) * rr * .95, math.sin(t) * (rr + r * .07), -droop * q ** 1.4 * (1 + .9 * max(0, -math.sin(t))) + wob - (.006 if q == .97 else 0)))
    m_ = len(v) // n
    i = np.arange((m_ - 1) * n)
    j = i // n * n + (i % n + 1) % n
    faces = [list(q)[::-1] for q in np.stack([i, j, j + n, i + n], -1)] + [list(range(n))]
    return model.mesh(np.array(v), faces, mat, at, tilt, smooth=70)
