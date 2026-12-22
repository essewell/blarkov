"""Render the people: legs, torso and hands layers, gear, and deaths.

    art/blender.sh art/characters/people.py torso wader aim        one animation of one faction (torso + hands)
    art/blender.sh art/characters/people.py legs wader walk
    art/blender.sh art/characters/people.py gear
    art/blender.sh art/characters/people.py death wader back

Torso frames carry anchors in tiles from the pivot (the middle of the person, game axes +y down):
grip      where the weapon's pivot (its rear hand) goes
support   the front hand on the weapon
head      centre of the head, where a helmet goes
chest     centre of the upper body, which moves when they lean
"""
import json
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import bpy  # noqa: E402
import figure as F  # noqa: E402
from lib import mats, model, render  # noqa: E402

GUN = json.loads((render.SPRITES / 'wpn' / 'w_vk74.json').read_text())
FORE = np.array([GUN['anchors']['foregrip'][0], -GUN['anchors']['foregrip'][1], 0.0])     # model axes: +y north
MAG = np.array([GUN['anchors']['mag'][0], -GUN['anchors']['mag'][1], 0.0])
SPRITE_H = 1.7


def meshes(objs):
    """All mesh objects under these (groups are empties)."""
    out = []
    for o in objs:
        if o.type == 'MESH':
            out.append(o)
        out += meshes(list(o.children))
    return out


def vis(objs, on):
    for o in meshes(objs):
        o.hide_render = not on


def smooth(t):
    t = min(1, max(0, t))
    return t * t * (3 - 2 * t)


def keys(t, ks):
    """Interpolate a list of (time, vector) keys smoothly. Times 0..1."""
    t = min(max(t, ks[0][0]), ks[-1][0])
    for (t0, a), (t1, b) in zip(ks, ks[1:]):
        if t <= t1:
            k = smooth((t - t0) / (t1 - t0 + 1e-9))
            return np.array(a, float) * (1 - k) + np.array(b, float) * k
    return np.array(ks[-1][1], float)


def mag_obj(mat, steel):
    segs = []
    pts = [(0.0, 0.0), (0.012, -0.065), (0.04, -0.125), (0.085, -0.165)]
    for (x0, z0), (x1, z1) in zip(pts, pts[1:]):
        ln = math.hypot(x1 - x0, z1 - z0)
        segs.append(model.box((0.036, 0.044, ln), mat, at=(x0, 0, z0), rot=(0, 180 - math.degrees(math.atan2(x1 - x0, -(z1 - z0))), 0), bevel=0.006))
    return segs


# -- poses -----------------------------------------------------------------------------------------------------------


def two_hand_pose(gp, yaw, head, head_rot, shift=(0, 0, 0), breath=0.0, lhand=None, lhand_dir=(1, 0, 0), **kw):
    """Pose holding the Harrier with its pivot at gp. The support hand goes to the foregrip unless lhand is given."""
    gp = np.array(gp, float)
    rhand = gp + (0.005, -0.012, 0.0)
    lh = gp + FORE + (0.0, 0.0, -0.005) if lhand is None else np.array(lhand, float)
    return F.Pose(yaw=yaw, shift=shift, breath=breath, head=head, head_rot=head_rot, rhand=tuple(rhand), lhand=tuple(lh),
                  lhand_dir=lhand_dir, **kw), gp


def pose_for(anim, i, n):
    t = i / n
    s = math.sin(2 * math.pi * t)
    if anim == 'aim':
        return two_hand_pose((0.2, -0.095, 1.3), -28, (0.05, -0.075, 1.64), (14, 4, 0), lhand_dir=(1, 0.0, -0.05))
    if anim == 'ready':
        return two_hand_pose((0.15 + 0.004 * s, -0.135, 1.17 + 0.006 * s), -20, (0.035, -0.045, 1.645 + 0.004 * s), (4, 4, -3 * s),
                             breath=0.5 + 0.5 * s)
    if anim == 'hit':
        k = [0, 1, 0.8, 0.45, 0.2, 0.05][i]
        gp = (0.15 - 0.07 * k, -0.12 + 0.04 * k, 1.2 + 0.05 * k)
        return two_hand_pose(gp, -22 + 26 * k, (0.035 - 0.07 * k, -0.04 + 0.04 * k, 1.645 + 0.01 * k), (4 - 18 * k, -4 - 14 * k, 18 * k),
                             shift=(-0.045 * k, 0.015 * k, 0))
    if anim == 'reload':
        base = np.array([0.16, -0.12, 1.2])
        pouch = np.array([0.2, 0.06, 1.08])
        mw = base + MAG + (0.0, 0.035, -0.07)
        ks = [(0.0, base + FORE), (0.12, mw + (0, 0, 0.02)), (0.22, mw + (0.0, 0.02, -0.12)), (0.4, pouch + (0.0, 0.03, 0.0)),
              (0.5, pouch), (0.62, mw + (0.0, 0.03, -0.12)), (0.76, mw + (0, 0, -0.01)), (0.8, mw + (0, 0, 0.02)), (1.0, base + FORE)]
        lh = keys(t, ks)
        held = 'old' if 0.12 <= t < 0.4 else 'new' if 0.5 <= t < 0.8 else None
        pose, gp = two_hand_pose(base + (0, 0, 0.012 * math.sin(math.pi * min(t / 0.12, 1))), -22 - 4 * math.sin(math.pi * t), (0.045, -0.06, 1.64),
                                 (8, 6 + 8 * math.sin(math.pi * t), -6 * math.sin(math.pi * t)), lhand=lh, lhand_dir=(1, 0.2, -0.3))
        pose.held = (held,)
        return pose, gp
    if anim == 'heal':
        th = 2 * math.pi * t
        lh = (0.33, 0.12, 1.15)
        rh = (0.33 + 0.045 * math.cos(th), 0.115 - 0.05 + 0.06 * math.sin(th), 1.17 + 0.02 * math.sin(2 * th))
        p = F.Pose(yaw=-24, shift=(0.04, 0.0, -0.025), breath=0.5 + 0.5 * s, head=(0.11, -0.01, 1.6),
                   head_rot=(2, 24, 10), rhand=rh, lhand=lh, rpole=(-0.2, -0.6, -0.8), lpole=(-0.2, 0.7, -0.8),
                   rhand_dir=(0.2, 1, -0.3), lhand_dir=(0.3, -1, -0.2), squash=0.985)
        p.held = ('roll',)
        return p, np.array([0.2, -0.1, 1.2])
    if anim == 'loot':
        th = 2 * math.pi * t
        p = F.Pose(yaw=-22, shift=(0.11, 0.0, -0.12), breath=0.5 + 0.5 * s, head=(0.27, -0.01 + 0.02 * s, 1.5),
                   head_rot=(0, 30, 6 * s), rhand=(0.58 + 0.07 * math.sin(th), -0.12 + 0.03 * math.cos(th), 0.86 + 0.03 * math.cos(th)),
                   lhand=(0.58 - 0.07 * math.sin(th), 0.15 - 0.03 * math.cos(th), 0.86 - 0.03 * math.cos(th)), rpole=(-0.2, -0.6, -0.5),
                   lpole=(-0.2, 0.6, -0.5), rhand_dir=(1, 0.1, -0.7), lhand_dir=(1, -0.1, -0.7), squash=0.93)
        return p, np.array([0.2, -0.1, 1.0])
    raise ValueError(anim)


ANIMS = {'ready': 8, 'aim': 1, 'reload': 24, 'heal': 20, 'loot': 16, 'hit': 6}


def build_layers(look, pose, gp):
    """Layers in drawing order: torso (coat), arms (sleeves), then the gun, then hands (and what they hold), head."""
    body, arms_o, head, joints = F.build_torso(look, pose)
    arms, hands = list(arms_o), []
    for name, d, side in (('r', pose.rhand_dir, -1), ('l', pose.lhand_dir, 1)):
        s, e, w = joints[name]
        hands.append(F.build_hand(look, w, d, e, side, 0.75))
    blk = mats.gunmetal(color='soot', wear=0.35)
    for h in pose.held:
        if h in ('old', 'new'):
            hands.append(model.group(mag_obj(blk, blk), at=tuple(joints['l'][2] + np.array([0.03, 0.0, 0.0]))))
        elif h == 'roll':
            w = joints['r'][2]
            hands.append(model.cylinder(0.032, 0.07, mats.canvas(color='chalk', wear=0.2, grime=0.3, seed=2),
                                       at=tuple(w + np.array([0.05, 0, -0.035])), rot=(90, 0, 0)))
    return {'torso': body, 'arms': arms, 'hands': hands, 'head': head}, joints


def anchors_of(pose, gp, joints):
    c = lambda p: [round(float(p[0]), 4), round(float(-p[1]), 4)]
    return {'grip': c(gp), 'support': c(joints['l'][2]), 'head': c(pose.head), 'chest': c(pose.shift)}


def torso_anim(look, anim):
    n = ANIMS[anim]
    for i in range(n):
        pose, gp = pose_for(anim, i, n)
        layers, joints = build_layers(look, pose, gp)
        a = anchors_of(pose, gp, joints)
        suffix = f'#{i:02d}' if n > 1 else ''
        extra = {'fps': 30 if anim != 'ready' else 8, 'loop': anim in ('ready', 'heal', 'loot')} if n > 1 else None
        for kind, objs in layers.items():
            for k, o in layers.items():
                vis(o, k == kind)
            render.sprite(f'{kind}/{look.name}/{anim}{suffix}', ppt=128, height=SPRITE_H, anchors=a, contact=0, extra=extra)
        render.clear()


def legs_anim(look, gait):
    n = F.GAITS[gait]['frames']
    for i in range(n):
        objs = F.build_legs(look, gait, i)
        render.floor()
        extra = {'fps': 30, 'loop': True, 'cycle_dist': F.GAITS[gait]['cycle']} if n > 1 else None
        render.sprite(f'legs/{look.name}/{gait}' + (f'#{i:02d}' if n > 1 else ''), ppt=128, height=1.0, contact=0.25, extra=extra)
        render.clear()


DEATHS = {'back': (0, -1), 'front': (0, 1), 'side': (1, 0)}   # fall axis: (x tilt sign for y, y tilt sign for x)
DEATH_FRAMES = 18


def death_anim(look, kind):
    """The whole figure tips about its feet. Frames ease in (slow start, hard landing); the last frame is the body that stays."""
    ax, ay = DEATHS[kind]
    for i in range(DEATH_FRAMES):
        t = i / (DEATH_FRAMES - 1)
        e = t * t * (3 - 2 * t) if t < 1 else 1.0
        e = min(1.0, (t ** 1.6) * 1.15)
        slump = F.Pose(yaw=-10.0 + 25 * e, shift=(-0.05 * e, 0, -0.08 * e), head=(0.02, -0.04, 1.6 - 0.1 * e),
                       head_rot=(0, 10 * (1 - e), 20 * e), rhand=(0.0, -0.42 - 0.1 * e, 1.05 - 0.3 * e),
                       lhand=(0.05, 0.42 + 0.1 * e, 1.05 - 0.3 * e), rpole=(-0.3, -0.5, -0.8), lpole=(-0.3, 0.5, -0.8),
                       rhand_dir=(0, -1, 0), lhand_dir=(0, 1, 0))
        layers, _ = build_layers(look, slump, (0, 0, 0))
        legs = F.build_legs(look, 'idle', 0)
        body = [o for v in layers.values() for o in v] + list(legs)
        # on the ground the sleeves and coat spread: scale the figure a little wider as it lies down
        g = model.group(body, at=(0, 0, 0.0), rot=(0, 0, 0))
        g.rotation_euler = (math.radians(-90 * e * ax), math.radians(90 * e * ay), 0)
        g.location = (0.0, 0.0, 0.0)
        render.floor()
        name = f'death/{look.name}_{kind}'
        extra = {'fps': 30, 'loop': False}
        render.sprite(f'{name}#{i:02d}', ppt=128, height=max(0.2, 1.6 * (1 - e)), contact=0.25, extra=extra)
        if i == DEATH_FRAMES - 1:
            render.sprite(name, ppt=128, height=0.25, contact=0.3)
        render.clear()


def main(args):
    kind = args[0]
    render.reset()
    looks = {'wader': F.wader_look, 'runner': F.runner_look}
    if kind == 'death':
        look = looks[args[1]]()
        for k in (args[2:] or list(DEATHS)):
            death_anim(look, k)
    elif kind in ('torso', 'legs'):
        look = looks[args[1]]()
        what = args[2:] or (list(ANIMS) if kind == 'torso' else list(F.GAITS))
        for w in what:
            (torso_anim if kind == 'torso' else legs_anim)(look, w)
    else:
        raise SystemExit(f'unknown {kind}')


if __name__ == '__main__':
    main(sys.argv[sys.argv.index('--') + 1:])
