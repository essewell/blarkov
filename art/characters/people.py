"""Poses, and rendering of everything a person is made of.

    bash tools/heavy.sh blender bash art/blender.sh art/characters/people.py parts runner        torso, head and over of a look
    bash tools/heavy.sh blender bash art/blender.sh art/characters/people.py heads wader_c       only the heads of some looks, or all
    bash tools/heavy.sh blender bash art/blender.sh art/characters/people.py arms runner aim     arms and hands of a family
    bash tools/heavy.sh blender bash art/blender.sh art/characters/people.py legs runner walk
    bash tools/heavy.sh blender bash art/blender.sh art/characters/people.py falls runner        arms and legs of the deaths

Leave the last word out for all of them; `parts` takes several looks, `player` too. ART_OUT=some/dir writes somewhere else than art/sprites.

Sprites (docs/ARCHITECTURE.md says how the game stacks them):
    legs/<family>/<gait>            arms/<family>/<anim>       hands/<family>/<anim>, only where a gun is held
    torso/<look>/<view>             head/<look>/<view>         gear/<item>/<view>, from gear_*.py
    over/<look>/<view>              worn over the arms: the player's painted bar, the rivals' yokes, the Lockkeeper's cape
    kit/<family>/<item>/<view>      drawn instead of gear/<item> on that family, from gear_rival.py
    legs|arms/<family>/back|front|side#00..17                  deaths
Views: up, lean (bent forward) and back|front|side#00..08, the stages of a fall. Stage k goes with death frame 2k.

Arms frames carry anchors [x, y, degrees] in tiles from the middle of the person, +y down, degrees clockwise:
    chest    where the torso, armor, rig and pack go          head      where the head or helmet goes
    grip     where the weapon's pivot goes                    support   the front hand
    mag      a magazine or shell in the left hand. From the first to the last frame that has it, the gun is empty
"""
import math
import os
import sys
from dataclasses import fields, replace
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import figure as F  # noqa: E402
import outfits as O  # noqa: E402
from lib import mats, model, render  # noqa: E402

OUT = Path(os.environ.get('ART_OUT', render.SPRITES))
SPRITE_H = 1.7
FORE = 0.27                     # every long gun has its front hand this far ahead of the grip
MAG = (0.12, 0.06)              # and its magazine well here,
HOLD = 0.115                    # with the left hand this far from the magazine's mouth
UP, LEAN = 4.0, 24.0            # torso pitch of the two standing views
LOOK_DOWN = 38.0                # head pitch of the `lean` view
FALL_FRAMES, STAGES = 18, 9
FISTS = {'rgrip': ('fist', 0.0), 'lgrip': ('fist', 0.0)}


def smooth(t):
    t = min(1, max(0, t))
    return t * t * (3 - 2 * t)


def keys(t, ks, ease=smooth):
    """Interpolate a list of (time, vector) keys."""
    t = min(max(t, ks[0][0]), ks[-1][0])
    for (t0, a), (t1, b) in zip(ks, ks[1:]):
        if t <= t1:
            k = ease((t - t0) / (t1 - t0 + 1e-9))
            return np.array(a, float) * (1 - k) + np.array(b, float) * k
    return np.array(ks[-1][1], float)


def mix(a, b, k):
    """The pose between two poses."""
    out = {}
    for f in fields(F.Pose):
        x, y = getattr(a, f.name), getattr(b, f.name)
        if isinstance(x, float):
            out[f.name] = x * (1 - k) + y * k
        elif f.name in ('rgrip', 'lgrip'):
            out[f.name] = ((x if k < 0.5 else y)[0], x[1] * (1 - k) + y[1] * k)
        elif isinstance(x, tuple) and isinstance(y, tuple):
            out[f.name] = tuple(p * (1 - k) + q * k for p, q in zip(x, y))
        else:
            out[f.name] = x if k < 0.5 else y
    return F.Pose(**out)


# -- poses -----------------------------------------------------------------------------------------------------------


def held(gun, z, x, y):
    """World point for a spot on the gun, given in the gun's own x and y."""
    p = F.turn(yaw=gun[2]) @ np.array([x, y, 0.0])
    return (gun[0] + p[0], gun[1] + p[1], z)


def rifle(gun, z=1.2, lhand=None, **kw):
    """Both hands on a long gun whose grip is at gun = (x, y, turn)."""
    a = dict(rhand=held(gun, z, 0.0, -0.012), lhand=held(gun, z, FORE, 0.0) if lhand is None else tuple(lhand),
             rgrip=('fist', gun[2]), lgrip=('fist', gun[2]), gun=gun, pitch=UP)
    return F.Pose(**{**a, **kw})


def pistol(gun, z=1.25, lhand=None, **kw):
    a = dict(rhand=held(gun, z, -0.012, -0.012), lhand=held(gun, z - 0.02, 0.012, 0.028) if lhand is None else tuple(lhand),
             rgrip=('fist', gun[2]), lgrip=('fist', gun[2] - 12), gun=gun, pitch=UP, rpole=(-0.3, -0.9, -0.5), lpole=(-0.3, 0.9, -0.5))
    return F.Pose(**{**a, **kw})


def ready(t=0.0):
    s = math.sin(2 * math.pi * t)
    return rifle((0.225 + 0.004 * s, -0.150, 9.0 + 0.6 * s), 1.12, chest=(0.02 + 0.004 * s, 0.0, 1.25), yaw=-15.0 + 0.7 * s, head=(0.012, 0.0, 0.0), head_yaw=-1.0 * s)


def aim():
    return rifle((0.27, -0.150, 0.0), 1.32, chest=(0.035, 0.0, 1.25), yaw=-24.0, head=(-0.035, 0.0, -0.02), head_yaw=-4.0)


def sprint(t):
    s, c = math.sin(2 * math.pi * t), math.cos(2 * math.pi * t)
    return rifle((0.21 + 0.022 * c, -0.150 + 0.012 * s, 38.0 + 5 * s), 1.16, chest=(0.085, 0.014 * s, 1.24), yaw=-6.0 + 8 * c, head=(0.03, -0.006 * s, 0.0),
                 head_yaw=-1.5 * c)


def pistol_ready(t=0.0):
    s = math.sin(2 * math.pi * t)
    return pistol((0.335 + 0.004 * s, -0.045, 6.0), 1.1, chest=(0.02 + 0.004 * s, 0.0, 1.25), yaw=-6.0 + 0.7 * s, head=(0.012, 0.0, 0.0), head_yaw=-1.0 * s)


def pistol_aim():
    return pistol((0.505, -0.052, 0.0), 1.36, chest=(0.03, 0.0, 1.25), yaw=-7.0, head=(-0.02, -0.028, -0.01), head_yaw=-2.0)


def pistol_sprint(t):
    p = empty_sprint(t)
    return replace(p, gun=(p.rhand[0], p.rhand[1] + 0.012, 18.0), rgrip=('fist', 18.0))


def empty(t=0.0):
    s = math.sin(2 * math.pi * t)
    return F.Pose(chest=(0.02 + 0.004 * s, 0.0, 1.25), yaw=-3.0 + 0.7 * s, pitch=UP, rhand=(0.13, -0.315, 0.86), lhand=(0.115, 0.315, 0.86), rpole=(-0.7, -0.5, 0),
                  lpole=(-0.7, 0.5, 0), rgrip=('fist', 14.0), lgrip=('fist', -14.0), head=(0.012, 0.0, 0.0), head_yaw=-2.0 * s)


def empty_sprint(t):
    """Arms pump against the legs: the right hand is forward with the left foot, at frame 0."""
    s, c = math.sin(2 * math.pi * t), math.cos(2 * math.pi * t)
    r, l = 0.5 + 0.5 * c, 0.5 - 0.5 * c
    return F.Pose(chest=(0.085, 0.014 * s, 1.24), yaw=13 * c, pitch=UP, rhand=(-0.13 + 0.50 * r, -0.33 + 0.15 * r, 0.98 + 0.28 * r),
                  lhand=(-0.13 + 0.50 * l, 0.33 - 0.15 * l, 0.98 + 0.28 * l), rpole=(-1, -0.45, -0.3), lpole=(-1, 0.45, -0.3), rgrip=('fist', 12.0), lgrip=('fist', -12.0),
                  head=(0.03, 0.0, 0.0), head_yaw=-1.5 * c)


def surrender(t):
    s = math.sin(2 * math.pi * t)
    return F.Pose(chest=(-0.005, 0.006 * s, 1.25), yaw=2.0 * s, pitch=UP, rhand=(0.13 + 0.006 * s, -0.365, 1.72), lhand=(0.13 - 0.006 * s, 0.365, 1.72), rpole=(-0.3, -1, -0.4),
                  lpole=(-0.3, 1, -0.4), rgrip=('open', -28.0 + 2 * s), lgrip=('open', 28.0 + 2 * s), head=(-0.01, 0, 0), head_yaw=3.0 * s)


def breathless(t):
    """Spent: bent over a hand on the knee, the gun hanging, swaying."""
    s, b = math.sin(2 * math.pi * t), math.sin(4 * math.pi * t)
    return F.Pose(chest=(0.13 + 0.012 * b, 0.028 * s, 1.1 + 0.02 * b), yaw=-8.0 + 7 * s, pitch=LEAN, rhand=(0.25 + 0.01 * s, -0.285 + 0.02 * s, 0.8), lhand=(0.33, 0.205 + 0.01 * s, 0.72),
                  rpole=(-0.5, -1, 0.1), lpole=(-0.3, 1, 0.2), rgrip=('fist', -24.0 + 4 * s), lgrip=('open', -18.0), gun=(0.25 + 0.01 * s, -0.273 + 0.02 * s, -24.0 + 4 * s),
                  head=(-0.055 + 0.012 * b, 0.0, -0.02), head_yaw=5 * s)


def heal(t):
    """The right hand winds a bandage round the left forearm."""
    a = 2 * math.pi * t
    return F.Pose(chest=(0.0, 0.0, 1.22), yaw=-10.0 + 2 * math.sin(a), pitch=LEAN, lhand=(0.50, -0.05, 1.05), rhand=(0.42 + 0.045 * math.cos(a), 0.05 + 0.085 * math.sin(a), 1.14 + 0.05 * math.cos(a)),
                  rpole=(-0.3, -1, -0.1), lpole=(0.1, 1, -0.2), rgrip=('fist', 64.0 + 14 * math.sin(a)), lgrip=('fist', -30.0), held='roll', head=(-0.055, 0.0, -0.01), head_yaw=3 * math.sin(a))


def loot(t):
    """Both hands in a box, one after the other."""
    s, c = math.sin(2 * math.pi * t), math.cos(2 * math.pi * t)
    return F.Pose(chest=(0.13, 0.0, 1.12), yaw=8 * s, pitch=LEAN, rhand=(0.53 + 0.08 * s, -0.125 + 0.035 * c, 0.85), lhand=(0.53 - 0.08 * s, 0.125 + 0.035 * c, 0.85), rpole=(-0.4, -1, 0.1),
                  lpole=(-0.4, 1, 0.1), rgrip=('open', 12.0 + 16 * c), lgrip=('open', -12.0 + 16 * c), head=(-0.055, 0.0, -0.05), head_yaw=8 * s)


def bell(t):
    """The Lockkeeper swings a handbell over his head."""
    s, late = math.sin(2 * math.pi * t), math.sin(2 * math.pi * t - 0.7)
    return F.Pose(chest=(0.02, -0.015 * s, 1.25), yaw=6.0 + 6 * s, pitch=UP, rhand=(0.34, -0.27 + 0.13 * s, 1.75), lhand=(0.16, 0.30, 0.95), rpole=(-0.3, -1, 0.1), lpole=(-0.7, 0.5, 0),
                  rgrip=('fist', 10.0 + 38 * late), lgrip=('fist', -14.0), held='bell', head=(0.0, 0.01, 0.0), head_yaw=-4.0 * s)


def flinch(base, i):
    k = (0.7, 1.0, 0.75, 0.45, 0.2, 0.06)[i]
    g = base.gun
    gun = (g[0] - 0.075 * k, g[1] + 0.05 * k, g[2] + 15 * k)
    z = base.rhand[2] + 0.05 * k
    build = rifle if base.gun[0] < 0.3 else pistol
    return build(gun, z, chest=(base.chest[0] - 0.06 * k, 0.018 * k, 1.25), yaw=base.yaw + 26 * k, head=(base.head[0] - 0.035 * k, base.head[1] + 0.02 * k, 0.0), head_yaw=16.0 * k)


def reload_long(t):
    """Old magazine out to the left and away, new one from the chest, home, slap, back to the front hand."""
    w = math.sin(math.pi * t)
    gun = (0.225 + 0.05 * min(1, 2.5 * w), -0.150 + 0.01 * w, 9.0 + 6 * w)
    z = 1.16
    at = lambda x, y: held(gun, z, x, y)
    well, out, pouch = at(MAG[0] + 0.01, MAG[1] + HOLD), at(MAG[0] + 0.06, MAG[1] + 0.255), (0.235, 0.215, 1.05)
    ks = [(0.0, at(FORE, 0)), (0.13, well), (0.2, well), (0.32, out), (0.44, pouch), (0.52, pouch), (0.64, out), (0.76, well), (0.80, at(MAG[0] + 0.02, MAG[1] + 0.155)), (0.85, well), (0.97, at(FORE, 0))]
    turns = [(0.0, (gun[2],)), (0.13, (gun[2] - 62,)), (0.85, (gun[2] - 62,)), (0.97, (gun[2],))]
    h, d = keys(t, ks), float(keys(t, turns)[0])
    p = rifle(gun, z, h, chest=(0.02 - 0.015 * w, 0.0, 1.25), yaw=-14.0 - 4 * w, lgrip=('fist', d), head=(0.012 - 0.02 * w, 0.012 * w, 0.0), head_yaw=13.0 * w, lpole=(-0.5, 0.9, -0.5))
    if 0.18 <= t < 0.42 or 0.5 <= t < 0.78:
        turn = float(keys(t, [(0.18, (gun[2],)), (0.32, (gun[2] - 30,)), (0.5, (gun[2] - 38,)), (0.76, (gun[2],))])[0])
        g = F.turn(yaw=turn) @ np.array([0.01, HOLD, 0.0])
        p.mag = (h[0] - g[0], h[1] - g[1], turn)
    return p


def reload_shell(t):
    """One shell from the belt into the port."""
    w = math.sin(math.pi * t)
    gun = (0.215, -0.145, 14.0)
    z = 1.16
    port, pouch = held(gun, z, 0.10, 0.045), (0.17, 0.225, 1.0)
    h = keys(t, [(0.0, port), (0.34, pouch), (0.44, pouch), (0.76, held(gun, z, 0.09, 0.10)), (0.92, port), (1.0, port)])
    p = rifle(gun, z, h, chest=(0.03, 0.0, 1.25), yaw=-15.0 - 3 * w, lgrip=('fist', -40.0), head=(0.02, 0.01, 0.0), head_yaw=12.0)
    if 0.42 <= t < 0.9:
        p.mag = (h[0] + 0.03, h[1] - 0.016, 14.0)
    return p


def reload_pistol(t):
    w = math.sin(math.pi * t)
    gun = (0.335 - 0.03 * w, -0.05, 6.0 + 14 * w)
    z, pouch = 1.18, (0.13, 0.17, 1.05)
    on, below = held(gun, z - 0.02, 0.012, 0.028), held(gun, z - 0.05, -0.05, 0.085)
    h = keys(t, [(0.0, on), (0.2, below), (0.42, pouch), (0.52, pouch), (0.74, below), (0.84, on), (1.0, on)])
    p = pistol(gun, z, h, chest=(0.02, 0.0, 1.25), yaw=-8.0 - 3 * w, lgrip=('fist', gun[2] - 12 + 30 * w), head=(0.02, 0.0, 0.0), head_yaw=9.0 * w)
    if 0.5 <= t < 0.8:
        p.mag = (h[0] + 0.01, h[1] - 0.012, gun[2] + 40 * (0.8 - t) / 0.3)
    return p


# name: (frames, frames per second, loops, pose of frame i, gun held)
ANIMS = {
    'ready': (8, 8, True, lambda i: ready(i / 8), True),
    'aim': (1, 0, False, lambda i: aim(), True),
    'raise': (6, 30, False, lambda i: mix(sprint(0.0), ready(), smooth((i + 1) / 6.5)), True),
    'sprint': (12, 30, True, lambda i: sprint(i / 12), True),
    'reload': (24, 30, False, lambda i: reload_long(i / 23), True),
    'reload_shell': (14, 30, True, lambda i: reload_shell(i / 14), True),
    'hit': (6, 30, False, lambda i: flinch(ready(), i), True),
    'pistol_ready': (8, 8, True, lambda i: pistol_ready(i / 8), True),
    'pistol_aim': (1, 0, False, lambda i: pistol_aim(), True),
    'pistol_raise': (6, 30, False, lambda i: mix(pistol_sprint(0.0), pistol_ready(), smooth((i + 1) / 6.5)), True),
    'pistol_sprint': (12, 30, True, lambda i: pistol_sprint(i / 12), True),
    'reload_pistol': (18, 30, False, lambda i: reload_pistol(i / 17), True),
    'pistol_hit': (6, 30, False, lambda i: flinch(pistol_ready(), i), True),
    'empty': (8, 8, True, lambda i: empty(i / 8), False),
    'empty_sprint': (12, 30, True, lambda i: empty_sprint(i / 12), False),
    'surrender': (8, 8, True, lambda i: surrender(i / 8), False),
    'breathless': (16, 12, True, lambda i: breathless(i / 16), True),
    'heal': (20, 30, True, lambda i: heal(i / 20), False),
    'loot': (16, 24, True, lambda i: loot(i / 16), False),
}
BELL = {'bell': (16, 30, True, lambda i: bell(i / 16), False)}

# -- deaths ----------------------------------------------------------------------------------------------------------
# Each is a set of tracks over 0..1: chest position, (roll, pitch, yaw), hands, feet and how far the feet have turned over.
G = 0.075                       # thickness of an arm lying on the ground

FALLS = {
    'back': dict(
        chest=[(0, (0.02, 0, 1.25)), (0.16, (-0.05, 0.01, 1.23)), (0.46, (-0.27, 0.02, 0.78)), (0.70, (-0.46, 0.03, 0.19)), (0.82, (-0.47, 0.03, 0.225)), (1, (-0.48, 0.03, 0.17))],
        rot=[(0, (0, UP, -15)), (0.16, (0, -10, 6)), (0.46, (0, -48, 12)), (0.70, (0, -88, 15)), (0.82, (0, -83, 15)), (1, (0, -88, 15))],
        rhand=[(0, (0.17, -0.15, 1.12)), (0.2, (0.14, -0.40, 1.42)), (0.48, (-0.16, -0.66, 1.05)), (0.72, (-0.52, -0.66, G)), (0.84, (-0.55, -0.68, 0.12)), (1, (-0.57, -0.66, G))],
        lhand=[(0, (0.43, -0.10, 1.12)), (0.2, (0.32, 0.30, 1.38)), (0.48, (-0.02, 0.58, 0.9)), (0.76, (-0.16, 0.52, G)), (1, (-0.15, 0.50, G))],
        lfoot=[(0, (0.09, 0.13, 0.085)), (0.46, (0.12, 0.14, 0.085)), (0.70, (0.50, 0.17, 0.24)), (0.84, (0.66, 0.18, 0.10)), (1, (0.67, 0.19, 0.09))],
        rfoot=[(0, (-0.05, -0.13, 0.085)), (0.46, (0.02, -0.15, 0.085)), (0.72, (0.26, -0.20, 0.14)), (1, (0.40, -0.25, 0.09))],
        toes=-62.0, knees=((1, 0.5, 0.6), (0.5, -1.0, 0.9)), head=(4, 20), gun=(0.30, -0.62, -38.0)),
    'front': dict(
        chest=[(0, (0.02, 0, 1.25)), (0.18, (0.05, 0, 1.16)), (0.44, (0.22, -0.01, 0.76)), (0.68, (0.47, -0.02, 0.19)), (0.80, (0.48, -0.02, 0.22)), (1, (0.49, -0.02, 0.165))],
        rot=[(0, (0, UP, -15)), (0.18, (0, 16, -14)), (0.44, (0, 46, -10)), (0.68, (0, 89, -12)), (0.80, (0, 86, -12)), (1, (0, 89, -12))],
        rhand=[(0, (0.17, -0.15, 1.12)), (0.24, (0.28, -0.22, 1.02)), (0.46, (0.56, -0.34, 0.62)), (0.68, (0.80, -0.40, G)), (1, (0.84, -0.39, G))],
        lhand=[(0, (0.43, -0.10, 1.12)), (0.24, (0.34, 0.14, 0.95)), (0.46, (0.42, 0.36, 0.55)), (0.70, (0.36, 0.52, G)), (1, (0.33, 0.52, G))],
        lfoot=[(0, (0.09, 0.13, 0.085)), (0.44, (0.05, 0.14, 0.10)), (0.68, (-0.52, 0.16, 0.20)), (0.84, (-0.68, 0.17, 0.09)), (1, (-0.68, 0.17, 0.09))],
        rfoot=[(0, (-0.05, -0.13, 0.085)), (0.44, (-0.18, -0.14, 0.10)), (0.68, (-0.42, -0.24, 0.14)), (1, (-0.46, -0.30, 0.09))],
        toes=74.0, knees=((1, 0.4, -0.2), (0.6, -1.0, -0.1)), head=(-8, -24), gun=(0.62, 0.36, 28.0)),
    'side': dict(
        chest=[(0, (0.02, 0, 1.25)), (0.18, (0.02, -0.05, 1.18)), (0.46, (0.03, -0.26, 0.72)), (0.70, (0.05, -0.46, 0.235)), (0.82, (0.05, -0.47, 0.265)), (1, (0.05, -0.48, 0.225))],
        rot=[(0, (0, UP, -15)), (0.18, (14, 8, -16)), (0.46, (44, 14, -20)), (0.70, (84, 10, -22)), (0.82, (80, 10, -22)), (1, (84, 10, -22))],
        rhand=[(0, (0.17, -0.15, 1.12)), (0.24, (0.26, -0.36, 1.0)), (0.48, (0.38, -0.60, 0.5)), (0.70, (0.47, -0.66, G)), (1, (0.49, -0.66, G))],
        lhand=[(0, (0.43, -0.10, 1.12)), (0.24, (0.36, 0.06, 1.08)), (0.48, (0.36, -0.14, 0.7)), (0.72, (0.40, -0.33, 0.10)), (1, (0.41, -0.34, G))],
        lfoot=[(0, (0.09, 0.13, 0.085)), (0.46, (0.12, 0.17, 0.085)), (0.72, (0.18, 0.42, 0.20)), (1, (0.20, 0.47, 0.17))],
        rfoot=[(0, (-0.05, -0.13, 0.085)), (0.46, (-0.03, -0.04, 0.085)), (0.72, (-0.06, 0.44, 0.10)), (1, (-0.07, 0.50, 0.09))],
        toes=0.0, knees=((1, 0.1, 0.3), (1, 0.0, 0.1)), head=(4, -14), gun=(0.58, 0.02, -62.0)),
}


def stage_time(k):
    return min(1.0, (2 * k + 1) / (FALL_FRAMES - 1))


def fall_turn(kind, k):
    """(roll, pitch, yaw) of the torso at stage k, and of the head."""
    t = stage_time(k)
    roll, pitch, yaw = keys(t, FALLS[kind]['rot'])
    tip, side = FALLS[kind]['head']
    e = smooth(t * 1.3)
    return (roll, pitch, yaw), (roll * 0.92, pitch + tip * e, yaw + side * e)


def fall_pose(kind, i):
    f, t = FALLS[kind], i / (FALL_FRAMES - 1)
    (roll, pitch, yaw), (_, _, hy) = fall_turn(kind, i // 2)
    r, l = keys(t, f['rhand']), keys(t, f['lhand'])
    chest = tuple(keys(t, f['chest']))
    out = lambda h, s: math.degrees(math.atan2(h[1] - chest[1], h[0] - chest[0])) if t > 0.3 else 0.0
    g0, k = ready().gun, smooth(t * 1.7)
    kind_ = 'open' if t > 0.22 else 'fist'
    drop = tuple(a * (1 - k) + b * k for a, b in zip(g0, f['gun']))
    low = t > 0.5
    # the head sinks towards the chest as he goes limp, so the neck is not a stalk
    sink = -0.045 * smooth(t * 1.3) * (F.turn(float(roll), float(pitch), float(yaw)) @ np.array([0.0, 0.0, 1.0]))
    return F.Pose(chest=chest, roll=float(roll), pitch=float(pitch), yaw=float(yaw), rhand=tuple(r), lhand=tuple(l), rgrip=(kind_, out(r, -1)), lgrip=(kind_, out(l, 1)),
                  rpole=(-0.3, -1, 0.15 if low else -0.5), lpole=(-0.3, 1, 0.15 if low else -0.5), gun=drop, head=tuple(sink), head_yaw=float(hy))


def fall_legs(fam, kind, i):
    f, t = FALLS[kind], i / (FALL_FRAMES - 1)
    p = fall_pose(kind, i)
    out, feet = [], []
    for side, name, knee in ((1, 'lfoot', f['knees'][0]), (-1, 'rfoot', f['knees'][1])):
        hip = p.at((0, side * 0.09, -F.SPINE))
        foot = keys(t, f[name])
        feet.append(foot)
        k = smooth((t - 0.42) / 0.35)
        roll = float(keys(t, f['rot'])[0]) * k
        out += F.build_leg(fam, hip, foot, tuple(np.array((1.0, side * 0.15, 0.15)) * (1 - k) + np.array(knee) * k), (roll, f['toes'] * k, side * (9 + 14 * k)))
    if fam.coat is not None:                                    # the greatcoat follows the legs down
        a, b = p.at((0, 0, -F.SPINE + 0.05)), np.mean(feet, 0)
        path = np.array([a, a * 0.62 + b * 0.38, a * 0.3 + b * 0.7, a * 0.06 + b * 0.94])
        path[:, 2] = np.maximum(path[:, 2], 0.13)
        w = 1 + 0.35 * smooth(t)
        coat = model.loft(model.smooth_path(path, 6), [(0.2 - 0.07 * smooth(t), (0.215 + 0.06 * q) * w) for q in np.linspace(0, 1, 19)], fam.coat, sides=40)
        out.append(model.wrinkle(coat, 0.03, 5, 9, 1))
    return out


# -- rendering -------------------------------------------------------------------------------------------------------


def flat(p, deg=0.0):
    """A model point as an anchor: game axes, degrees clockwise."""
    return [round(float(p[0]), 4), round(float(-p[1]), 4), round(float(-deg), 1)]


def anchors_of(pose):
    a = {'chest': flat(pose.chest, pose.yaw), 'head': flat(pose.head_at(), pose.head_yaw), 'support': flat(pose.lhand, pose.lgrip[1])}
    if pose.gun:
        a['grip'] = flat(pose.gun, pose.gun[2])
    if pose.mag:
        a['mag'] = flat(pose.mag, pose.mag[2])
    return a


def in_hand(what, pose):
    """Things modelled into the hands: a roll of bandage, the Lockkeeper's bell."""
    if what == 'roll':
        linen = mats.canvas(color='chalk', wear=0.1, grime=0.25, seed=2)
        l, d = np.array(pose.lhand), F.unit(np.array(pose.lhand) - (0.06, 0.24, 1.1))
        wrap = [model.loft([l - d * (0.09 + 0.03 * k), l - d * (0.125 + 0.03 * k)], 0.068, linen, sides=20) for k in range(3)]
        r = np.array(pose.rhand)
        return wrap + [model.cylinder(0.034, 0.07, linen, at=tuple(r + (0.0, 0.0, 0.03)), rot=(90, 0, pose.rgrip[1]), bevel=0.01),
                       F.ribbon([r + (0, 0.01, 0.03), (r + l - d * 0.12) / 2 + (0, 0, 0.05), l - d * 0.12 + (0, 0, 0.06)], 0.05, linen, 0.004, up=(0, 0, 1))]
    if what == 'bell':
        brass, wood = mats.brass(wear=0.6, edge=0.006), mats.worn_wood(wear=0.5, edge=0.01)
        body = [(0.0, 0.0), (0.03, 0.0), (0.04, 0.02), (0.052, 0.07), (0.066, 0.1), (0.09, 0.125), (0.088, 0.132), (0.0, 0.11)]
        parts = [model.lathe(body, brass, (0.075, 0, 0), (0, 90, 0)), model.cylinder(0.017, 0.12, wood, at=(-0.045, 0, 0), rot=(0, 90, 0)),
                 model.cylinder(0.02, 0.03, mats.gunmetal(color='soot'), at=(0.185, 0, 0), rot=(0, 90, 0), bevel=0.01)]
        return [model.group(parts, at=tuple(pose.rhand), rot=(0, 0, pose.rgrip[1]))]
    raise ValueError(what)


def shoot(name, i, n, fps, loop, **kw):
    extra = {'fps': fps, 'loop': loop} if n > 1 else None
    render.sprite(name + (f'#{i:02d}' if n > 1 else ''), out=OUT, extra=extra, **kw)
    render.clear()


def arms(fam, names):
    anims = {**ANIMS, **(BELL if fam.name == 'keeper' else {})}
    for name in names or anims:
        n, fps, loop, pose_of, gun = anims[name]
        for i in range(n):
            pose = pose_of(i)
            a = anchors_of(pose)
            under, over = F.build_arms(fam, pose)
            if pose.held:
                over += in_hand(pose.held, pose)
            if gun:                                  # the gun lies between the arms and the hands
                hide(over, True)
                extra = {'fps': fps, 'loop': loop} if n > 1 else None
                render.sprite(f'arms/{fam.name}/{name}' + (f'#{i:02d}' if n > 1 else ''), out=OUT, height=SPRITE_H, anchors=a, contact=0.22, extra=extra)
                hide(over, False), hide(under, True)
                shoot(f'hands/{fam.name}/{name}', i, n, fps, loop, height=SPRITE_H, contact=0.22)
            else:
                shoot(f'arms/{fam.name}/{name}', i, n, fps, loop, height=SPRITE_H, anchors=a, contact=0.22)


def hide(objs, on):
    for o in objs:
        if o.type == 'MESH':
            o.hide_render = on
        hide(list(o.children), on)


def legs(fam, names):
    for name in names or F.GAITS:
        g = F.GAITS[name]
        for i in range(g['frames']):
            F.build_legs(fam, name, i)
            render.floor()
            extra = {'fps': 30, 'loop': True, 'cycle_dist': g['cycle']} if g['frames'] > 1 else None
            render.sprite(f'legs/{fam.name}/{name}' + (f'#{i:02d}' if g['frames'] > 1 else ''), out=OUT, height=1.0, contact=0.28, extra=extra)
            render.clear()


def falls(fam, names):
    for kind in names or FALLS:
        for i in range(FALL_FRAMES):
            pose = fall_pose(kind, i)
            tall = max(0.25, pose.chest[2] + 0.3)
            if fam.name != 'guard':                                  # the guard borrows the keeper's arms and only has legs of its own
                F.build_arms(fam, pose)
                shoot(f'arms/{fam.name}/{kind}', i, FALL_FRAMES, 30, False, height=tall, anchors=anchors_of(pose), contact=0.28)
            if fam.name == 'rival':                                  # and the rival only has arms
                continue
            fall_legs(fam, kind, i)
            render.floor()
            shoot(f'legs/{fam.name}/{kind}', i, FALL_FRAMES, 30, False, height=max(0.2, tall - 0.5), contact=0.28)


def views(name, build, head=False, anchors=None, contact=0.25, height=SPRITE_H):
    """Render a rigid piece (torso, head or gear) in every view. build() returns its objects round the chest pivot,
    or round the middle of the head for a head or helmet."""
    def one(view, i, n, rot, tall):
        g = model.group(build(), rot=rot)
        a = {k: flat(F.turn(*rot) @ np.array(p)) for k, p in (anchors or {}).items()}
        shoot(f'{name}/{view}', i, n, 15, False, height=tall, anchors=a, contact=contact)

    one('up', 0, 1, (0, 0 if head else UP, 0), height)
    one('lean', 0, 1, (0, LOOK_DOWN if head else LEAN, 0), height - 0.25)
    for kind in FALLS:
        for k in range(STAGES):
            body, skull = fall_turn(kind, k)
            roll, pitch, _ = skull if head else body
            one(kind, k, STAGES, (roll, pitch, 0), max(0.35, height * (1 - stage_time(k))))


def parts(look):
    if look in O.TORSOS:
        views(f'torso/{look}', O.TORSOS[look], contact=0.2, anchors={'lamp': O.LAMP_AT} if look == 'lockkeeper' else None)
    if look in O.HEADS:
        views(f'head/{look}', O.HEADS[look], head=True, contact=0.35)
    if look in O.OVERS:
        views(f'over/{look}', O.OVERS[look], contact=0 if look == 'player' else 0.25)


def main(args):
    if not args or args[0] not in ('parts', 'heads', 'arms', 'legs', 'falls'):
        raise SystemExit(__doc__)
    kind, who, names = args[0], args[1:2], args[2:]
    render.reset()
    if kind == 'parts':
        for look in who + names or [*O.HEADS, 'player']:
            parts(look)
    elif kind == 'heads':
        for look in who + names or O.HEADS:
            views(f'head/{look}', O.HEADS[look], head=True, contact=0.35)
    else:
        fam = O.FAMILIES[who[0]]()
        {'arms': arms, 'legs': legs, 'falls': falls}[kind](fam, names)


if __name__ == '__main__':
    main(sys.argv[sys.argv.index('--') + 1:])
