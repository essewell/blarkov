"""A parametric person for a straight-down camera. Metres, z up, +x east (the way they face), +y north.

Everything is built in person space with the origin between the feet. Layers are built apart (legs, torso,
hands, gear) so the game can turn them separately; death frames use the whole figure.
"""
import math
import sys
from dataclasses import dataclass, field
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lib import mats, model  # noqa: E402
from lib.mats import PAL  # noqa: E402
from lib.nodes import hexc  # noqa: E402

for k, v in dict(wader_rubber='#7C8269', wader_boot='#454A43', wader_hat='#4F5B52', wader_coat='#8A8469', hessian='#6A583C',
                 runner_cloth='#3C403D', runner_boot='#2B2C2A', runner_glove='#34312D', runner_hair='#2D2A27',
                 rope_tan='#8E7D58', canvas_dark='#4C4F45', vest_blue='#34404A', cap_green='#2E3F37').items():
    PAL.setdefault(k, hexc(v))

UP = np.array([0, 0, 1.0])


def rz(v, deg):
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    return np.array([c * v[0] - s * v[1], s * v[0] + c * v[1], v[2]])


def unit(v):
    v = np.asarray(v, float)
    return v / (np.linalg.norm(v) + 1e-12)


def two_bone(s, t, l1, l2, pole):
    """Joint position for a limb from s to t with segment lengths l1, l2, bending towards pole. Returns (joint, end)."""
    s, t = np.asarray(s, float), np.asarray(t, float)
    d = t - s
    dist = min(np.linalg.norm(d), (l1 + l2) * 0.999)
    u = unit(d)
    a = (l1 * l1 - l2 * l2 + dist * dist) / (2 * dist)
    h = math.sqrt(max(l1 * l1 - a * a, 0))
    p = np.asarray(pole, float)
    p = unit(p - u * p.dot(u))
    return s + u * a + p * h, s + u * dist


def limb(points, radii, mat, sides=14, per=5, crease=0.0):
    """Sleeve or leg through points, radius interpolated by position along the path."""
    path = model.smooth_path(points, per)
    k = np.linspace(0, len(radii) - 1, len(path))
    r = np.interp(k, np.arange(len(radii)), radii)
    if crease:
        u = np.linspace(0, 1, len(path))
        r = r * (1 + crease * np.sin(u * 62) * (0.5 + 0.5 * np.sin(u * math.pi)) ** 2)
    return model.loft(path, r, mat, sides=sides)


@dataclass
class Look:
    """Materials and proportions of one outfit."""
    name: str
    coat: object
    legs: object
    boot: object
    sole: object
    cap: object
    hair: object
    sleeve: object
    cuff: object
    skin: object
    hand: object
    belt: object
    coat_profile: list
    coat_sx: tuple          # x scale at the hem and at the shoulders
    coat_sy: float
    thigh: float
    shin: float
    foot_w: float
    faceted: bool = False
    hat: bool = True
    wrinkle_amp: float = 0.008
    extra: dict = field(default_factory=dict)


def wader_look():
    coat = mats.oilskin(color='wader_coat', wear=0.4, grime=0.35, seed=2)
    return Look(
        'wader', coat, mats.rubber(color='wader_rubber', wear=0.35, grime=0.4), mats.rubber(color='wader_boot', wear=0.5),
        mats.rubber(color='soot', wear=0.2), mats.wool(color='wader_hat', rib=0.02, grime=0.4), mats.wool(color='runner_hair', rib=0), mats.oilskin(color='wader_coat', wear=0.5, grime=0.5, seed=8), mats.rubber(color='wader_boot', wear=0.4),
        mats.skin(), mats.skin(), mats.rope(color='rope_tan'),
        [(0, 0.78), (0.226, 0.78), (0.235, 0.84), (0.232, 0.98), (0.226, 1.12), (0.232, 1.26), (0.222, 1.37), (0.17, 1.43),
         (0.115, 1.455), (0.085, 1.465), (0.072, 1.49), (0, 1.49)],
        (0.62, 0.62), 1.15, 0.092, 0.07, 0.115,
        extra=dict(brace=mats.rubber(color='wader_boot', wear=0.45), collar=mats.oilskin(color='wader_coat', wear=0.5, seed=5)))


def runner_look():
    coat = mats.canvas(color='runner_cloth', wear=0.35, grime=0.25, seed=3)
    return Look(
        'runner', coat, mats.canvas(color='runner_cloth', wear=0.45, grime=0.3, seed=9), mats.leather(color='runner_boot', wear=0.55),
        mats.rubber(color='soot', wear=0.3), mats.wool(color='runner_hair', rib=0), mats.wool(color='runner_hair', rib=0), mats.canvas(color='runner_cloth', wear=0.4, grime=0.3, seed=11), mats.leather(color='runner_glove', wear=0.5), mats.skin(),
        mats.leather(color='runner_glove', wear=0.5), mats.webbing(color='webbing'),
        [(0, 0.82), (0.215, 0.82), (0.215, 0.9), (0.205, 1.02), (0.195, 1.16), (0.205, 1.27), (0.2, 1.36), (0.16, 1.425),
         (0.112, 1.452), (0.082, 1.46), (0.07, 1.485), (0, 1.485)],
        (0.7, 0.6), 1.2, 0.075, 0.06, 0.105, faceted=True, hat=False, wrinkle_amp=0.008,
        extra=dict(band=mats.canvas(color='chalk', wear=0.45, grime=0.3, seed=4), collar=mats.canvas(color='runner_cloth', seed=6)))


# -- legs ------------------------------------------------------------------------------------------------------------

GAITS = {   # frames, metres per full cycle (two steps), stance fraction, lift, hip height, foot spread, knee out
    'idle': dict(frames=1, cycle=0.0, stance=1.0, lift=0.0, hip=0.9, spread=0.125, knee_out=0.15),
    'walk': dict(frames=16, cycle=1.6, stance=0.56, lift=0.13, hip=0.89, spread=0.105, knee_out=0.12),
    'sprint': dict(frames=12, cycle=2.3, stance=0.40, lift=0.26, hip=0.88, spread=0.095, knee_out=0.1),
    'crouch': dict(frames=16, cycle=1.1, stance=0.62, lift=0.07, hip=0.64, spread=0.15, knee_out=0.5),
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


def build_legs(look, gait, i):
    g = GAITS[gait]
    out = []
    for side, off in ((1, 0.0), (-1, 0.5)):                      # +y is the left foot
        if g['frames'] == 1:
            x, lift, pitch = 0.05 * side, 0.0, 0.0
        else:
            x, lift, pitch = foot_track(g, ((i / g['frames']) + off) % 1.0)
        hip = np.array([0.0, side * 0.095, g['hip']])
        yaw = side * 7 if gait != 'crouch' else side * 14
        ankle = np.array([x, side * g['spread'], 0.085 + lift])
        pole = np.array([1.0, side * g['knee_out'], 0.15 if gait != 'crouch' else 0.0])
        knee, ankle = two_bone(hip, ankle, 0.46, 0.45, pole)
        out.append(limb([hip, knee, ankle], [look.thigh, look.shin * 1.1, look.shin * 0.8], look.legs, 14, 6))
        # the boot: a shaft, a bevelled body and a sole, pitched about the ankle
        shaft = model.cylinder(look.shin * 0.85, 0.14, look.boot, at=(0, 0, 0.0), bevel=0.01)
        body = model.box((0.285, look.foot_w, 0.085), look.boot, at=(0.065, 0, -0.085), bevel=0.028)
        toe = model.box((0.075, look.foot_w * 0.96, 0.05), look.boot, at=(0.19, 0, -0.075), bevel=0.02)
        sole = model.box((0.30, look.foot_w + 0.012, 0.024), look.sole, at=(0.06, 0, -0.108), bevel=0.008)
        heel = model.box((0.07, look.foot_w * 0.95, 0.03), look.sole, at=(-0.055, 0, -0.1), bevel=0.008)
        out.append(model.group([shaft, body, toe, sole, heel], at=tuple(ankle), rot=(0, pitch, yaw)))
    return out


# -- torso -----------------------------------------------------------------------------------------------------------


@dataclass
class Pose:
    yaw: float = -26.0                    # torso turn, degrees. Negative brings the left shoulder forward
    shift: tuple = (0.0, 0.0, 0.0)        # whole upper body offset (lean forward, drop)
    breath: float = 0.0                   # 0..1 chest expansion
    head: tuple = (0.05, -0.08, 1.62)     # head centre, person space
    head_rot: tuple = (12.0, 10.0, 0.0)   # roll, pitch, yaw
    rhand: tuple = (0.2, -0.11, 1.28)     # wrist targets
    lhand: tuple = (0.46, -0.1, 1.28)
    rpole: tuple = (-0.3, -0.35, -1.0)
    lpole: tuple = (-0.1, 0.25, -1.0)
    rhand_dir: tuple = (1, 0, 0)          # where the fingers point
    lhand_dir: tuple = (1, 0, 0)
    held: tuple = ()                      # (hand, object builder) things in hand: filled by the animation
    squash: float = 1.0                   # coat height scale (a crouch or bend)
    twist: float = 0.0                    # coat belly sway


def shoulder_points(pose):
    c = np.array(pose.shift, float)
    return [c + rz((0.0, side * 0.235, 1.375), pose.yaw) for side in (-1, 1)]     # right, left


def build_coat(look, pose):
    sx0, sx1 = look.coat_sx
    prof = np.array(look.coat_profile, float)
    z0, z1 = prof[0, 1], prof[-1, 1]
    sq = pose.squash
    prof[:, 1] = z0 + (prof[:, 1] - z0) * sq if sq != 1 else prof[:, 1]
    breath = 1 + 0.018 * pose.breath
    ob = model.lathe(prof * (breath, 1), look.coat, segments=18 if look.faceted else 56, smooth=None if look.faceted else 35)
    t = np.clip((prof[:, 1].max() - 0) / 1, 0, 1)

    def shape(v):
        k = np.clip((v[:, 2] - 0.8) / 0.6, 0, 1)
        v[:, 0] *= sx0 + (sx1 - sx0) * k
        v[:, 1] *= look.coat_sy
        # the hem swings a little round the body, so it never looks like a bell
        v[:, 1] += (1 - k) * pose.twist * 0.04
        return v
    model.deform(ob, shape)
    model.wrinkle(ob, look.wrinkle_amp * 2.2, 5.5, 3, 1 if look.faceted else 2)
    model.wrinkle(ob, look.wrinkle_amp * 0.6, 17, 9, 0)
    return ob


def coat_ellipse(look, z):
    """Half-depth and half-width of the coat at height z."""
    prof = np.array(look.coat_profile)
    r = float(np.interp(z, prof[1:, 1], prof[1:, 0]))
    k = min(max((z - 0.8) / 0.6, 0), 1)
    return r * (look.coat_sx[0] + (look.coat_sx[1] - look.coat_sx[0]) * k), r * look.coat_sy


def surface_point(look, z, phi, out=0.0):
    """Point on the coat at height z and angle phi (degrees from +x towards +y), pushed out by `out`."""
    rx, ry = coat_ellipse(look, z)
    p = np.array([rx * math.cos(math.radians(phi)), ry * math.sin(math.radians(phi)), z])
    n = unit([math.cos(math.radians(phi)) / rx, math.sin(math.radians(phi)) / ry, 0.4])
    return p + n * out


def strap(look, pose, route, r, mat, out=0.012):
    """Webbing over the coat along [(z, phi), ...], in torso space then turned and moved with the torso."""
    pts = model.smooth_path([surface_point(look, z, phi, out) for z, phi in route], 7)
    pts = np.array([rz(p, pose.yaw) for p in pts]) + np.array(pose.shift)
    return model.loft(pts, np.full(len(pts), r), mat, sides=10)


def build_torso(look, pose):
    """Returns (coat layer, arms layer without hands, head layer, arm joints)."""
    sh = shoulder_points(pose)
    coat = build_coat(look, pose)
    model.place(coat, pose.shift, pose.yaw)
    body = [coat] + outfit_details(look, pose)
    arms, joints = [], {}
    for name, s, tgt, pole in (('r', sh[0], pose.rhand, pose.rpole), ('l', sh[1], pose.lhand, pose.lpole)):
        elbow, wrist = two_bone(s, tgt, 0.30, 0.27, pole)
        joints[name] = (s, elbow, wrist)
        arms.append(limb([s, elbow, wrist - unit(wrist - elbow) * 0.02], [0.074, 0.064, 0.056], look.sleeve, 14, 8, crease=0.09))
        tip = wrist - unit(wrist - elbow) * 0.075
        arms.append(model.loft([tip, wrist + unit(wrist - elbow) * 0.012], [0.062, 0.056], look.cuff, sides=14))
        if look.name == 'runner' and name == 'l':
            arms.append(chalk_band(look, s, elbow))
    return body, arms, build_head(look, pose), joints


def chalk_band(look, s, e):
    a, b = s + (e - s) * 0.12, s + (e - s) * 0.5
    d = unit(b - a)
    path = [a, a + d * 0.025, a + d * 0.05, b]
    seg = model.smooth_path([a, (a + b) / 2 + np.array([0, 0, 0.006]), b], 5)
    return model.loft(seg, 0.0845, look.extra['band'], sides=16)


def build_head(look, pose):
    """Skull with hair, then a knitted cap pushed back (wader) so forehead and nose show from above."""
    hx, hy, hz = pose.head
    parts = []
    squash = lambda sx, sy: (lambda v: v * np.array([sx, sy, 1.0]))
    skull = model.lathe([(0, -0.1), (0.05, -0.09), (0.088, -0.04), (0.1, 0.03), (0.092, 0.09), (0.06, 0.125), (0, 0.135)],
                        look.skin, segments=40)
    model.deform(skull, squash(1.13, 0.93))
    parts.append(skull)
    parts.append(model.loft([(0.06, 0, 0.0), (0.12, 0, -0.022), (0.145, 0, -0.045)], [0.018, 0.03, 0.012], look.skin, sides=12))     # nose
    for s in (-1, 1):
        parts.append(model.box((0.034, 0.02, 0.055), look.skin, at=(-0.01, s * 0.093, -0.045), bevel=0.01))                          # ears
    hair = model.lathe([(0.088, 0.02), (0.104, 0.05), (0.1, 0.095), (0.064, 0.133), (0, 0.145)], look.hair, segments=36)
    model.deform(hair, squash(1.1, 0.935))
    if look.hat:
        parts.append(hair)
        cap = model.lathe([(0.088, 0.0), (0.114, 0.014), (0.12, 0.05), (0.113, 0.1), (0.086, 0.145), (0.04, 0.168), (0, 0.172)],
                          look.cap, segments=44)
        model.deform(cap, squash(1.08, 0.97))
        rim = model.lathe([(0.108, -0.012), (0.128, -0.004), (0.13, 0.036), (0.114, 0.042), (0.104, 0.0)], look.cap, segments=44)
        model.deform(rim, squash(1.07, 0.98))
        hat = model.group([cap, rim], at=(-0.045, 0, 0.016), rot=(0, -12, 0), name='cap')
        parts.append(hat)
    else:
        hair2 = model.lathe([(0.093, 0.0), (0.108, 0.04), (0.101, 0.09), (0.066, 0.133), (0, 0.15)], look.hair, segments=36)
        model.deform(hair2, squash(1.1, 0.95))
        parts.append(hair2)
    g = model.group(parts, at=(hx, hy, hz - 0.02), rot=pose.head_rot, name='head')
    g.scale = (0.93, 0.93, 0.93)
    return [g]


def outfit_details(look, pose):
    """Things that make it this person's: rope belt, sacking and collar for the wader, collar and straps for the runner."""
    out = []
    shift = np.array(pose.shift)
    sx0, sx1 = look.coat_sx
    if look.name == 'wader':
        # rope belt round the waist, knotted on the left
        t = np.linspace(0, 2 * math.pi, 40)
        z = 0.98 + 0.05 * (pose.squash - 1)
        rx, ry = (q + 0.012 for q in coat_ellipse(look, z))
        pts = np.column_stack([rx * np.cos(t), ry * np.sin(t), z + 0.012 * np.sin(t * 3)])
        pts = np.array([rz(p, pose.yaw) for p in pts]) + shift
        out.append(model.rope(pts, 0.018, look.belt, strands=3, per=0))
        knot = rz((0.01, ry, z), pose.yaw) + shift
        out.append(model.tube([knot, knot + rz((0.06, 0.07, -0.12), pose.yaw), knot + rz((0.04, 0.1, -0.2), pose.yaw)], 0.013, look.belt, sides=8, per=4))
        for side in (1, -1):                     # the braces of the waders, over the coat
            out.append(strap(look, pose, [(1.12, side * 28), (1.3, side * 52), (1.4, side * 78), (1.33, side * 112), (1.18, side * 150)],
                             0.011, look.extra['brace'], 0.006))
        # rolled collar
        t = np.linspace(0, 2 * math.pi, 36, endpoint=False)
        col = np.column_stack([0.085 * np.cos(t) * 1.05 - 0.02, 0.095 * np.sin(t), 1.485 + 0.006 * np.sin(t * 2 + 1)])
        col = np.array([rz(p, pose.yaw) for p in col]) + shift
        col = np.vstack([col, col[:1]])
        out.append(model.loft(col, 0.03, look.extra['collar'], sides=12))
    else:
        t = np.linspace(0, 2 * math.pi, 28, endpoint=False)
        col = np.column_stack([0.095 * np.cos(t) * 1.05 - 0.01, 0.105 * np.sin(t), 1.48 + 0.004 * np.sin(t * 2)])
        col = np.array([rz(p, pose.yaw) for p in col]) + shift
        col = np.vstack([col, col[:1]])
        out.append(model.loft(col, 0.034, look.extra['collar'], sides=8))
    return out


# -- hands -----------------------------------------------------------------------------------------------------------


def build_hand(look, wrist, direction, elbow, side, grip=0.7):
    """A hand with the fingers going along direction. Thumb on the inside. side is +1 for the left hand."""
    d = unit(direction)
    yaw = math.degrees(math.atan2(d[1], d[0]))
    pitch = -math.degrees(math.asin(np.clip(d[2], -1, 1)))
    parts = []
    palm = model.loft([(0, 0, 0), (0.05, 0, 0)], [0.034, 0.036], look.hand, sides=12)
    palm.scale = (1, 1.28, 0.72)
    parts.append(palm)
    knuck = model.loft([(0.05, -0.036, 0), (0.05, 0.036, 0)], [0.017, 0.017], look.hand, sides=10)
    parts.append(knuck)
    for k in range(4):                                        # fingers curled round what they hold
        y = (k - 1.5) * 0.019
        parts.append(model.loft([(0.055, y, 0.0), (0.085, y, -0.012 * grip), (0.095, y, -0.03 * grip)], [0.0095, 0.0092, 0.008],
                                look.hand, sides=8))
    thumb = [(0.012, side * -0.03, 0.01), (0.045, side * -0.04, 0.018), (0.075, side * -0.028, 0.02)]
    parts.append(model.loft(thumb, [0.012, 0.011, 0.009], look.hand, sides=8))
    return model.group(parts, at=tuple(wrist), rot=(0, pitch, yaw))
