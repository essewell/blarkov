"""Buildings from tile data: walls, windows, door frames and roofs, parametrised by a building type.

A type is a dict of materials and sizes, picked by the roof's name. New buildings in the map get a style from STYLES by
the first matching keyword, or DEFAULT. Walls follow Map.runs(), so any layout the map has is built the same way.
"""
import numpy as np

from lib import mats, model
from lib.mats import PAL
from lib.nodes import shade

import mapdata as md

W = dict(space='world')

STYLES = {
    'chandlery': dict(wall='brick', face='lime', roof='corrugated', roof_color='rust', rise=0.9, missing=0.05, plinth=True, wood='plank'),
    'hostel': dict(wall='brick', face='lime', roof='corrugated', roof_color='bottle', rise=1.1, missing=0.08, plinth=True, wood='plank'),
    'hut': dict(wall='wood', face=None, roof='corrugated', roof_color='rust', rise=0.6, missing=0.12, plinth=False, wood='worn'),
    'cannery': dict(wall='block', face=None, roof='flat', roof_color='bitumen', rise=0.0, missing=0.0, plinth=True, wood='plank'),
    'store': dict(wall='block', face=None, roof='flat', roof_color='bitumen', rise=0.0, missing=0.0, plinth=True, wood='plank'),
    'pump': dict(wall='block', face='lime', roof='flat', roof_color='bitumen', rise=0.0, missing=0.0, plinth=True, wood='plank'),
}
DEFAULT = STYLES['hostel']


def style_for(name):
    n = (name or '').lower()
    for key, st in STYLES.items():
        if key in n:
            return st
    return DEFAULT


def _mat(kind, seed=0):
    if kind == 'brick':
        def dull(g):
            s = mats.brick.surf(g)
            s.color = g.mix(s.color * 0.62, shade(PAL['silt'], 0.8), 0.28)                  # tide-stained, not new
            return s
        return mats.custom('brick_dull', dull, wear=0.75, grime=0.95, seed=seed, **W)
    if kind == 'block':
        return mats.concrete(crack=0.5, stain=0.7, grime=0.5, wear=0.6, seed=seed, **W)
    if kind == 'lime':
        return mats.limewash(flake=0.55, grime=0.55, wear=0.55, seed=seed, **W)
    return mats.planks(board=0.2, wear=0.7, grime=0.6, seed=seed, **W)


def build_walls(m, win):
    """Every wall, window and door frame whose run touches the window `win` (game tiles)."""
    x0, y0, x1, y1 = win
    out = []
    for ax, ay, bx, by, t, orient in m.runs('lmjq'):
        if max(ax, bx) + 0.5 < x0 or min(ax, bx) - 0.5 > x1 or max(ay, by) + 0.5 < y0 or min(ay, by) - 0.5 > y1:
            continue
        room = m.roof_at(int(min(ax, bx)), int(min(ay, by)))
        st = style_for(room['name'] if room else None)
        seed = md.seed_at(min(ax, bx) * 2, min(ay, by) * 2, 1)
        a, b = md.bpoint(ax, ay), md.bpoint(bx, by)
        if t == 'l':
            brick = _mat(st['wall'], seed % 7)
            if st['wall'] == 'wood':
                out += _timber_wall(a, b, seed)
                continue
            face = _mat('lime', seed % 5) if st['face'] else None
            core = mats.concrete(crack=0, grime=0.7, **W)
            plinth = mats.concrete(crack=0.5, stain=0.8, grime=0.7, wear=0.7, **W) if st['plinth'] else None
            out += model.wall(a, b, brick, face=face, plinth=plinth, core=core, broken=0.0, seed=seed,
                              brick=(0.225, 0.105) if st['wall'] == 'brick' else (0.4, 0.2))
        elif t == 'm':
            out += _timber_wall(a, b, seed)
        elif t == 'j':
            out += _window(a, b, st, seed)
        elif t == 'q':
            out += _door_frame(a, b, st, seed)
    return out


def _span(a, b):
    a, b = np.array(a, float), np.array(b, float)
    return (a + b) / 2, float(np.linalg.norm(b - a)), float(np.degrees(np.arctan2(b[1] - a[1], b[0] - a[0])))


def _timber_wall(a, b, seed):
    mid, length, ang = _span(a, b)
    wood = mats.planks(board=0.16, wear=0.8, grime=0.7, seed=seed % 5, axis='x', **W)
    cap = mats.worn_wood(wear=0.8, grime=0.7, seed=seed % 3, **W)
    posts = [model.box((0.16, 0.5, 3.0), cap, (u, 0, 0), bevel=0.012) for u in np.linspace(-length / 2 + 0.08, length / 2 - 0.08, max(2, round(length / 1.0) + 1))]
    body = model.box((length, 0.4, 2.95), wood, (0, 0, 0), bevel=0.012)
    return [model.group([body] + posts, mid, ang)]


def _window(a, b, st, seed):
    """Low sill wall, a dark timber frame and a pane of dirty glass. From above you see the sill, the frame and the glass."""
    mid, length, ang = _span(a, b)
    sill = mats.concrete(crack=0.7, stain=0.9, grime=0.7, wear=0.8, **W)
    frame = mats.painted_steel(color='bottle', rust=0.5, fade=0.7, wear=0.7, seed=seed % 3, **W)
    glass = mats.glass(dirt=0.85)
    parts = [model.box((length, 0.45, 0.95), sill, (0, 0, 0), bevel=0.02)]
    parts.append(model.box((length - 0.06, 0.1, 1.15), frame, (0, 0, 0.95), bevel=0.01))
    parts.append(model.box((length - 0.16, 0.025, 1.0), glass, (0, 0, 1.0), bevel=0.003))
    for u in np.linspace(-length / 2 + 0.05, length / 2 - 0.05, 3):
        parts.append(model.box((0.05, 0.12, 1.15), frame, (u, 0, 0.95), bevel=0.006))
    parts.append(model.box((length - 0.1, 0.5, 0.04), mats.worn_wood(wear=0.8, grime=0.6, **W), (0, 0, 0.93), bevel=0.01))
    return [model.group(parts, mid, ang)]


def _door_frame(a, b, st, seed):
    """Two jambs and a worn threshold. The leaf is a sprite so it can open."""
    mid, length, ang = _span(a, b)
    wood = mats.worn_wood(wear=0.8, grime=0.7, seed=seed % 3, **W)
    step = mats.concrete(crack=0.8, stain=0.8, grime=0.8, wear=0.9, **W)
    parts = [model.box((length, 0.5, 0.05), step, (0, 0, 0), bevel=0.012)]
    for s in (-1, 1):
        parts.append(model.box((0.13, 0.55, 3.0), wood, (s * (length / 2 - 0.065), 0, 0), bevel=0.01))
    return [model.group(parts, mid, ang)]


def build_roofs(m, win):
    """Roof meshes (a list of objects) for every roof rectangle touching `win`, from the roof's name."""
    x0, y0, x1, y1 = win
    out = []
    for r in m.roofs:
        if r['x'] + r['w'] < x0 or r['x'] > x1 or r['y'] + r['h'] < y0 or r['y'] > y1:
            continue
        st = style_for(r['name'])
        seed = md.seed_at(r['x'], r['y'], 2)
        eave = 0.35
        bx0, by0, bx1, by1 = md.blender_area(r['x'] - eave, r['y'] - eave, r['x'] + r['w'] + eave, r['y'] + r['h'] + eave)
        trim = mats.galvanised(rust=0.45, **W)
        if st['roof'] == 'corrugated':
            ridge = 'x' if r['w'] >= r['h'] else 'y'
            axis = 'y' if ridge == 'x' else 'x'
            def sheet_surf(g, axis=axis, rusty=st['roof_color'] == 'rust', color=st['roof_color']):
                s = mats.corrugated.surf(g, axis=axis, rust=0.75 if rusty else 0.4, modelled=True, color=None if rusty else color)
                s.color = g.mix(s.color * 0.62, shade(PAL['silt'], 0.7), 0.25 if rusty else 0.12)   # sun-faded and sooty
                return s
            sheet = mats.custom('roof_sheet', sheet_surf, wear=0.55, grime=0.8, seed=seed % 9, **W)
            out += model.roof((bx0, by0, bx1, by1), sheet, rise=st['rise'], ridge=ridge, missing=st['missing'], trim=trim,
                              eave=3.0, seed=seed)
        else:
            out += model.roof((bx0, by0, bx1, by1), mats.bitumen(wear=0.5, grime=0.6, **W), kind='flat', trim=mats.concrete(**W),
                              eave=3.0, seed=seed)
    return out
