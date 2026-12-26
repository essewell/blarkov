"""The rig every person in the game is built on. Metres, z up, +x east (the way they face), +y north (their left).

A person on screen is a stack of sprites, not one picture:

    legs    one set per family, turned with the way they walk
    torso   one rigid piece per look, seen from a few angles ("views")
    arms    one set of animations per family. Each frame's anchors say where everything else goes
    hands   the same frames, drawn over the gun
    head    one rigid piece per look, in the same views

Torso, head and all worn gear are rigid, so an animation is drawn once per family and every look and every piece of
gear follows it through the anchors. This file has the bones and shapes, outfits.py the looks, people.py the poses.
"""
import math
import sys
from dataclasses import dataclass
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lib import mats, model  # noqa: E402

CHEST_Z = 1.25                                  # the torso's pivot: middle of the chest of a standing person
SHOULDER = (0.0, 0.205, 0.105)                  # left shoulder joint from there. Mirror y for the right
NECK = (0.03, 0.0, 0.35)                        # middle of the head from there
PAD_AT = (0.004, 0.258, 0.160)                   # middle of a hard shoulder pad from there
PAD_SIZE = (0.098, 0.084, 0.056)                 # half depth, half width, height
SPINE = 0.35                                    # hips to chest
ARM = (0.29, 0.26)
LEG = (0.46, 0.45)


def unit(v):
    v = np.asarray(v, float)
    return v / (np.linalg.norm(v) + 1e-12)


def turn(roll=0.0, pitch=0.0, yaw=0.0):
    """The matrix Blender uses for rotation (roll, pitch, yaw): positive pitch leans forward, positive yaw turns left."""
    a, b, c = (math.radians(q) for q in (roll, pitch, yaw))
    x = np.array([[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]])
    y = np.array([[math.cos(b), 0, math.sin(b)], [0, 1, 0], [-math.sin(b), 0, math.cos(b)]])
    z = np.array([[math.cos(c), -math.sin(c), 0], [math.sin(c), math.cos(c), 0], [0, 0, 1]])
    return z @ y @ x


def two_bone(s, t, l1, l2, pole):
    """Joint position for a limb from s to t with segment lengths l1, l2, bending towards pole. Returns (joint, end)."""
    s, t = np.asarray(s, float), np.asarray(t, float)
    d = t - s
    dist = min(max(np.linalg.norm(d), abs(l1 - l2) + 0.02), (l1 + l2) * 0.998)
    u = unit(d)
    a = (l1 * l1 - l2 * l2 + dist * dist) / (2 * dist)
    h = math.sqrt(max(l1 * l1 - a * a, 0))
    p = np.asarray(pole, float)
    p = unit(p - u * p.dot(u))
    return s + u * a + p * h, s + u * dist


# -- shapes ----------------------------------------------------------------------------------------------------------


def limb(points, radii, mat, sides=18, per=7, crease=0.0, folds=6):
    """Sleeve or leg through points, radius interpolated by position along the path. crease adds cloth rings that
    bunch at the joint in the middle."""
    path = model.smooth_path(points, per)
    k = np.linspace(0, len(radii) - 1, len(path))
    r = np.interp(k, np.arange(len(radii)), radii)
    if crease:
        u = np.linspace(0, 1, len(path))
        r = r * (1 + crease * np.sin(u * folds * 2 * math.pi) * (0.35 + 0.65 * np.exp(-((u - 0.5) / 0.22) ** 2)))
    return model.loft(path, r, mat, sides=sides)


def shell(rings, mat, seg=56, smooth=40, name='shell'):
    """A closed skin through level rings, bottom to top: (z, back, front, half width, squareness[, x shift]).
    Squareness 2 is an ellipse, 4 nearly a rounded box."""
    a = np.linspace(0, 2 * math.pi, seg, endpoint=False)
    c, s = np.cos(a), np.sin(a)
    v = []
    for ring in rings:
        z, back, front, half, e = ring[:5]
        shift = ring[5] if len(ring) > 5 else 0.0
        x = np.sign(c) * np.abs(c) ** (2 / e) * np.where(c > 0, front, back) + shift
        v.append(np.column_stack([x, np.sign(s) * np.abs(s) ** (2 / e) * half, np.full(seg, z)]))
    n = len(rings)
    f = [[i * seg + j, i * seg + (j + 1) % seg, (i + 1) * seg + (j + 1) % seg, (i + 1) * seg + j]
         for i in range(n - 1) for j in range(seg)]
    f += [list(range(seg))[::-1], [(n - 1) * seg + j for j in range(seg)]]
    return model.mesh(np.vstack(v), f, mat, name=name, smooth=smooth)


def on_ring(rings, z, phi, out=0.0):
    """Point on a shell at height z and angle phi (degrees, 0 is front, 90 is the left side), pushed out by `out`."""
    q = np.array([[*r, 0.0][:6] for r in rings], float)
    b, f, h, e, sh = (np.interp(z, q[:, 0], q[:, i]) for i in range(1, 6))
    c, s = math.cos(math.radians(phi)), math.sin(math.radians(phi))
    r = f if c > 0 else b
    p = np.array([math.copysign(abs(c) ** (2 / e), c) * r + sh, math.copysign(abs(s) ** (2 / e), s) * h, z])
    return p + unit([c / (r + 1e-6), s / (h + 1e-6), 9.0 if z > 0.05 else 1.0]) * out


def ribbon(pts, width, mat, thick=0.006, up=None):
    """A flat strip along a path. It lies on a body centred on the z axis unless `up` gives its face direction."""
    pts = np.asarray(pts, float)
    t = np.gradient(pts, axis=0)
    t /= np.linalg.norm(t, axis=1, keepdims=True) + 1e-9
    nrm = np.tile(np.asarray(up, float), (len(pts), 1)) if up is not None else pts * (1, 1, 0) + (0, 0, 0.12)
    side = np.cross(t, nrm)
    side /= np.linalg.norm(side, axis=1, keepdims=True) + 1e-9
    n = np.cross(side, t)
    quad = [(-width / 2, -0.004), (-width / 2 * 0.86, thick), (width / 2 * 0.86, thick), (width / 2, -0.004)]
    v = np.stack([pts + side * a + n * b for a, b in quad], 1).reshape(-1, 3)
    f = [[i * 4 + j, i * 4 + (j + 1) % 4, i * 4 + 4 + (j + 1) % 4, i * 4 + 4 + j] for i in range(len(pts) - 1) for j in range(4)]
    f += [[0, 1, 2, 3], [len(v) - 1, len(v) - 2, len(v) - 3, len(v) - 4]]
    return model.mesh(v, f, mat, smooth=30, name='ribbon')


def strap(rings, route, width, mat, out=0.006, thick=0.006, per=9):
    """Flat webbing over a shell through [(z, phi), ...]."""
    return ribbon(model.smooth_path([on_ring(rings, z, phi, out) for z, phi in route], per), width, mat, thick)


def grown(rings, by, z0=-9, z1=9, lift=0.0):
    """The part of a shell between two heights, pushed out: the next garment, or armor, over the first."""
    return [(z + lift, b + by, f + by, h + by, *r) for z, b, f, h, *r in rings if z0 <= z <= z1]


def cloth(ob, amp, seed, fine=True):
    """Press folds into a garment."""
    model.wrinkle(ob, amp, 5.5, seed, 2)
    if fine:
        model.wrinkle(ob, amp * 0.35, 16, seed + 6, 0)
    return ob


def loop(rx, ry, z, r, mat, sides=10, n=48, tilt=0.0, x=0.0):
    """A ring of piping, a collar, a hat band. tilt raises the front by that many metres."""
    t = np.linspace(0, 2 * math.pi, n + 1)
    pts = np.column_stack([rx * np.cos(t) + x, ry * np.sin(t), z + tilt * np.cos(t)])
    return model.loft(pts, [r] * len(pts) if isinstance(r, tuple) else r, mat, sides=sides)


def pad(a, b, h, mat, square=3.2):
    """Hard plate with rounded shoulders: half sizes a (x) and b (y), h high, its base at z = 0."""
    prof = [(h * q, (1 - q ** 2.2) ** (1 / 2.2)) for q in np.linspace(0, 0.97, 8)]
    return shell([(-0.012, a, a, b, square)] + [(z, a * k, a * k, b * k, square) for z, k in prof], mat, 40, 35)


def pad_height(a, b, h, square=3.2):
    """Height of pad() over (x, y), for paint and fittings on it."""
    return lambda x, y: h * (1 - np.clip(np.abs(x / a) ** square + np.abs(y / b) ** square, 0, 1) ** (2.2 / square)) ** (1 / 2.2)


def plate(mat):
    """A shoulder plate with its fittings: a rolled rim, a leather strap across the back of it with a rivet at each end."""
    a, b, h = PAD_SIZE
    top = pad_height(a, b, h)
    leather, brass = mats.leather(color='strap_dark', wear=0.6), mats.brass(edge=0.004, wear=0.6)
    t = np.linspace(0, 2 * math.pi, 49)
    c, s = np.cos(t), np.sin(t)
    rim = np.column_stack([a * 0.985 * np.sign(c) * np.abs(c) ** (2 / 3.2), b * 0.985 * np.sign(s) * np.abs(s) ** (2 / 3.2), np.full(49, 0.004)])
    ob = [pad(a, b, h, mat), model.loft(rim, [0.0085] * 49, leather, sides=8),
          model.grid((0.026, b * 1.9), lambda x, y: top(x - 0.03, y) + 0.003, leather, 80, at=(-0.03, 0, 0))]
    ob += [model.cylinder(0.007, 0.006, brass, at=(-0.03, y, top(-0.03, y) + 0.003), bevel=0.002, segments=12) for y in (b * 0.55, -b * 0.55)]
    return ob


def on_shoulder(ob, side):
    """Put something built round the origin on a shoulder pad's place, in chest space."""
    return model.place(ob, (PAD_AT[0], side * PAD_AT[1], PAD_AT[2]), (side * -16, 0, 0))


# -- what looks share ------------------------------------------------------------------------------------------------


@dataclass
class Family:
    """Limbs and hands of one group of looks."""
    name: str
    sleeve: object
    cuff: object
    hand: object
    legs: object
    boot: object
    sole: object
    arm_r: tuple = (0.074, 0.062, 0.05)      # sleeve radius at shoulder, elbow, wrist
    leg_r: tuple = (0.092, 0.074)
    foot_w: float = 0.108
    pads: object = None                      # material of hard shoulder and elbow pads
    coat: object = None                      # a skirt to the ground over the legs
    trim: object = None                      # a worn toe cap and a band round the boot top, where the boot would vanish into the trousers


@dataclass
class Pose:
    """One frame of the upper body, aiming east. Everything else follows from it."""
    chest: tuple = (0.03, 0.0, CHEST_Z)
    yaw: float = -16.0                       # torso turn. Negative brings the left shoulder forward
    pitch: float = 0.0
    roll: float = 0.0
    head: tuple = (0.0, 0.0, 0.0)            # offset from where the neck puts it
    head_yaw: float = 0.0                    # where he looks, from the aim
    rhand: tuple = (0.2, -0.13, 1.25)        # what the hand holds or touches
    lhand: tuple = (0.45, -0.1, 1.25)
    rpole: tuple = (-0.5, -0.9, -0.7)        # where the elbow goes
    lpole: tuple = (-0.1, 0.9, -0.7)
    rgrip: tuple = ('fist', 0.0)             # ('fist' or 'open', direction in degrees)
    lgrip: tuple = ('fist', 0.0)
    gun: tuple = None                        # (x, y, turn) of the gun's grip
    mag: tuple = None                        # (x, y, turn) of a magazine or shells in the left hand
    held: str = None                         # something modelled into the hands layer: 'roll' or 'bell'

    def matrix(self):
        return turn(self.roll, self.pitch, self.yaw)

    def at(self, local):
        return np.array(self.chest, float) + self.matrix() @ np.array(local, float)

    def head_at(self):
        return self.at(NECK) + np.array(self.head, float)


# -- arms and hands --------------------------------------------------------------------------------------------------


def build_arms(fam, pose):
    """Returns (arms, hands): the arms lie under the gun, the hands over it."""
    arms, hands = [], []
    for side, tgt, pole, (kind, deg) in ((-1, pose.rhand, pose.rpole, pose.rgrip), (1, pose.lhand, pose.lpole, pose.lgrip)):
        s = pose.at((SHOULDER[0], side * SHOULDER[1], SHOULDER[2]))
        hand, wrist = build_hand(fam, tgt, deg, side, kind)
        hands += hand
        elbow, w = two_bone(s, wrist, *ARM, pole)
        u = unit(w - elbow)
        r0, r1, r2 = fam.arm_r
        path = [s, s + (elbow - s) * 0.55, elbow, elbow + (w - elbow) * 0.5, w - u * 0.035]
        sleeve = limb(path, [r0, r0 * 0.97, r1 * 1.08, r1 * 0.95, r2 * 1.06], fam.sleeve, 20, 7, 0.07)
        arms.append(model.wrinkle(sleeve, 0.010, 9, 3 + side, 1))
        arms.append(model.loft([w - u * 0.055, w - u * 0.005], [r2 * 1.12, r2 * 1.04], fam.cuff, sides=18))
        if fam.pads is not None:
            band = model.box((PAD_SIZE[0] * 2.02, 0.014, 0.01), mats.webbing(color='strap_dark'), at=(0, side * -0.056, 0.012), bevel=0.003)
            whole = model.group([*plate(fam.pads), band])
            if max(abs(pose.pitch), abs(pose.roll)) > 45:      # on the ground the plate rests on the sleeve, level, instead of turning with the chest into the floor
                out = pose.matrix() @ np.array([0.0, side * 0.03, 0.0])
                arms.append(model.place(whole, tuple(s + out + (0, 0, r0 * 0.8)), (0, 0, pose.yaw)))
            else:
                arms.append(model.group([on_shoulder(whole, side)], at=tuple(pose.chest), rot=(pose.roll, pose.pitch, pose.yaw)))
            cap = pad(0.05, 0.04, 0.026, fam.pads, 2.6)
            arms.append(model.place(cap, elbow + (0, 0, r1 * 1.02), (0, 0, math.degrees(math.atan2(u[1], u[0])))))
    return arms, hands


def build_hand(fam, at, deg, side, kind):
    """A hand on something at `at` that runs in direction `deg`. side +1 is the left hand. Returns (objects, wrist)."""
    m, parts = fam.hand, []
    if kind == 'fist':                          # palm on the outside, fingers over the top to the far side
        out = side
        parts.append(model.loft([(-0.034, out * 0.034, -0.004), (0.036, out * 0.034, 0.0)], [(0.026, 0.024), (0.026, 0.024)], m, sides=14))
        for k in range(4):
            x = -0.032 + k * 0.0225
            hump = 0.004 * (k in (1, 2))
            parts.append(model.loft([(x, out * 0.036, 0.018), (x, out * 0.012, 0.034 + hump), (x, -out * 0.016, 0.03 + hump), (x, -out * 0.034, 0.012)],
                                    [0.0125, 0.0125, 0.0115, 0.01], m, sides=10))
        parts.append(model.loft([(-0.04, out * 0.03, 0.016), (-0.052, out * 0.006, 0.026), (-0.045, -out * 0.014, 0.03)], [0.014, 0.0125, 0.0105], m, sides=10))
        wrist = (-0.03, out * 0.062, -0.012)
    elif kind == 'open':                        # flat hand, fingers towards deg
        parts.append(model.loft([(-0.035, 0, 0), (0.03, 0, 0)], [(0.017, 0.034), (0.016, 0.042)], m, sides=14))
        for k in range(4):
            y = (k - 1.5) * 0.023
            ln = (0.058, 0.07, 0.066, 0.05)[k if side > 0 else 3 - k]
            parts.append(model.loft([(0.034, y, 0.002), (0.034 + ln * 0.6, y * 1.12, 0.004), (0.034 + ln, y * 1.2, -0.004)], [0.0118, 0.011, 0.0088], m, sides=10))
        parts.append(model.loft([(-0.02, -side * 0.034, 0), (0.012, -side * 0.058, 0.004), (0.04, -side * 0.064, 0.002)], [0.0145, 0.0125, 0.0095], m, sides=10))
        wrist = (-0.062, 0, 0)
    else:
        raise ValueError(kind)
    w = np.array(at, float) + turn(yaw=deg) @ np.array(wrist)
    return [model.group(parts, at=tuple(at), rot=(0, 0, deg), name='hand')], w


# -- legs ------------------------------------------------------------------------------------------------------------

GAITS = {   # frames, metres per full cycle (two steps), stance fraction, lift, hip height, foot spread, knee out
    'idle': dict(frames=1, cycle=0.0, stance=1.0, lift=0.0, hip=0.9, spread=0.13, knee_out=0.15),
    'walk': dict(frames=16, cycle=1.6, stance=0.56, lift=0.13, hip=0.89, spread=0.11, knee_out=0.12),
    'sprint': dict(frames=12, cycle=2.3, stance=0.40, lift=0.26, hip=0.88, spread=0.1, knee_out=0.1),
    'crouch': dict(frames=16, cycle=1.1, stance=0.62, lift=0.07, hip=0.64, spread=0.15, knee_out=0.5),
    'crouch_idle': dict(frames=1, cycle=0.0, stance=1.0, lift=0.0, hip=0.6, spread=0.16, knee_out=0.55),
}


def foot_track(g, phase):
    """Foot position (x, z lift) and pitch in degrees for a foot at phase 0..1 of the cycle. Stance moves backwards at
    ground speed, so the planted foot does not slide."""
    f, half = g['stance'], g['cycle'] * g['stance'] / 2
    if phase < f:
        u = phase / f
        x = half - 2 * half * u
        pitch = -14 + 14 * (u / 0.45) if u < 0.45 else 30 * ((u - 0.45) / 0.55) ** 1.5
        return x, 0.0, pitch
    v = (phase - f) / (1 - f)
    e = 0.5 - 0.5 * math.cos(math.pi * min(1, v * 1.08))
    x = -half + 2 * half * e
    return x, g['lift'] * math.sin(math.pi * v) ** 0.8, 30 - 44 * v ** 0.7


def boot(fam, ankle, rot):
    w, r = fam.foot_w, fam.leg_r[1]
    shaft = model.cylinder(r * 0.98, 0.15, fam.boot, at=(0, 0, 0.0), bevel=0.012)
    body = model.box((0.285, w, 0.085), fam.boot, at=(0.065, 0, -0.085), bevel=0.03, segments=3)
    toe = model.box((0.08, w * 0.96, 0.056), fam.trim or fam.boot, at=(0.185, 0, -0.077), bevel=0.022, segments=3)
    sole = model.box((0.30, w + 0.014, 0.026), fam.sole, at=(0.06, 0, -0.108), bevel=0.01)
    lace = model.box((0.075, 0.03, 0.012), fam.sole, at=(0.1, 0, -0.004), rot=(0, 14, 0), bevel=0.004)
    parts = [shaft, body, toe, sole, lace]
    if fam.trim:
        parts.append(model.cylinder(r * 1.04, 0.03, fam.trim, at=(0, 0, 0.065), bevel=0.01))
    return model.group(parts, at=tuple(ankle), rot=rot)


def build_leg(fam, hip, ankle, pole, foot_rot):
    knee, ankle = two_bone(hip, ankle, *LEG, pole)
    a, b = fam.leg_r
    path = [hip, (hip + knee) / 2, knee, (knee + ankle) / 2, ankle]
    leg = limb(path, [a, a * 0.98, b * 1.22, b * 1.15, b * 1.05], fam.legs, 18, 7, 0.05, 5)
    return [model.wrinkle(leg, 0.012, 8, 5, 1), boot(fam, ankle, foot_rot)]


def build_legs(fam, gait, i):
    g = GAITS[gait]
    out, feet = [], []
    low = gait.startswith('crouch')
    for side, off in ((1, 0.0), (-1, 0.5)):                      # +y is the left foot
        if g['frames'] == 1:
            x, lift, pitch = (0.09 if side > 0 else -0.05), 0.0, 0.0
        else:
            x, lift, pitch = foot_track(g, ((i / g['frames']) + off) % 1.0)
        hip = np.array([0.0, side * 0.095, g['hip']])
        ankle = np.array([x, side * g['spread'], 0.085 + lift])
        feet.append(ankle)
        out += build_leg(fam, hip, ankle, (1.0, side * g['knee_out'], 0.0 if low else 0.15), (0, pitch, side * (16 if low else 9)))
    if fam.coat is not None:
        out.append(skirt(fam, feet, i / g['frames'], 0.93 if not low else 0.66))
    return out


def skirt(fam, feet, t, top):
    """A greatcoat below the belt: it hangs to the ankles, and each step pushes it out."""
    m = 72
    a = np.linspace(0, 2 * math.pi, m, endpoint=False)
    push = np.zeros(m)
    for f in feet:
        push += np.clip(np.cos(a - math.atan2(f[1], f[0])), 0, 1) ** 2 * abs(f[0]) * 0.36
    rows = []
    for k in np.linspace(0, 1, 9):                               # belt to hem
        fold = 0.014 * k * np.sin(a * 9 + math.sin(2 * math.pi * t) * 0.7) + 0.008 * k * np.sin(a * 17 + 1)
        r = 0.205 + 0.075 * k ** 1.2 + push * k ** 1.3 + fold
        vent = 1 - 0.16 * k * np.exp(-(np.angle(np.exp(1j * (a - math.pi))) / 0.12) ** 2)
        rows.append(np.column_stack([r * np.cos(a) * 0.95 * vent, r * np.sin(a), np.full(m, top - k * (top - 0.13))]))
    f = [[i * m + j, (i + 1) * m + j, (i + 1) * m + (j + 1) % m, i * m + (j + 1) % m] for i in range(8) for j in range(m)] + [list(range(m))]
    return model.mesh(np.vstack(rows), f, fam.coat, smooth=50, name='skirt')
