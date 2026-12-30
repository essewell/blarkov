"""Stack a person's layers the way the game does and light them on real ground. Needs numpy, scipy, Pillow, not Blender.

    python art/characters/sheet.py -o art-build/crowd.png runner:ready:3 wader:aim@walk5 keeper:heal
    python art/characters/sheet.py --mood deadwater --zoom 3 --gear rig_chest,bag_sling runner:reload:9
    python art/characters/sheet.py --check        is every frame of every person, piece of gear and gun there?

One person per LOOK[:ANIM[:FRAME]][@GAIT[FRAME]]. ANIM back, front or side is a death. `player` is a runner with the mark.
ART_OUT adds a folder that is searched before art/sprites, for sprites still being worked on.

stack() is the reference for the drawing order: ActorRenderer.kt does the same.
"""
import argparse
import math
import os
import re
import sys
from pathlib import Path

import numpy as np
from PIL import Image

ART = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ART))
import preview  # noqa: E402

SCALE = 1.45                    # people are drawn this much larger than life
ROOTS = [Path(p) for p in (os.environ.get('ART_OUT'), ART / 'sprites') if p]
CHUNKS = ART.parent / 'app/src/main/assets/map'
# look -> (arms and hands, legs, head under a helmet). Same table as LOOKS in outfits.py, which needs Blender.
LOOKS = {'runner': ('runner', 'runner', 'runner_bare'),
         'rival': ('rival', 'runner', 'rival_bare'), 'rival_b': ('rival', 'runner', 'rival_bare'), 'wader': ('wader', 'wader', 'wader_bare'),
         'wader_b': ('wader', 'wader', 'wader_bare'), 'wader_c': ('wader', 'wader', 'wader_bare'), 'keeper': ('keeper', 'guard', 'wader_bare'),
         'lockkeeper': ('keeper', 'keeper', 'wader_bare')}
PISTOLS = ('w_p9',)              # holstered, so not drawn, when both hands are busy
LEANING = ('breathless', 'heal', 'loot')
GUN = {'ready': 8, 'aim': 1, 'raise': 6, 'sprint': 12, 'reload': 24, 'reload_shell': 14, 'hit': 6, 'pistol_ready': 8, 'pistol_aim': 1, 'pistol_raise': 6,
       'pistol_sprint': 12, 'reload_pistol': 18, 'pistol_hit': 6, 'breathless': 16}
FREE = {'empty': 8, 'empty_sprint': 12, 'surrender': 8, 'heal': 20, 'loot': 16}
FALLS = {'back': 18, 'front': 18, 'side': 18}
LEGS = {'idle': 1, 'walk': 16, 'sprint': 12, 'crouch': 16, 'crouch_idle': 1, **FALLS}
VIEWS = {'up': 1, 'lean': 1, 'back': 9, 'front': 9, 'side': 9}
SLUNG = (-0.12, -0.13, 104.0)     # a long gun that is not in hand hangs here on the chest anchor
_cache = {}


def find(name):
    """Path of a sprite, or None."""
    return next((str(r / name) for r in ROOTS if (r / f'{name}.json').exists()), None)


def frame(name, i):
    """Frame i of an animation, wrapped round, or the single sprite."""
    n = 0
    while find(f'{name}#{n:02d}'):
        n += 1
    return find(f'{name}#{i % n:02d}') if n else find(name)


def side(path):
    if path not in _cache:
        _cache[path] = preview.load(path)[2]
    return _cache[path]


def stack(look, anim='ready', i=0, gait='idle', gi=0, gear=(), gun='w_vk74', legs_turn=0.0):
    """[(sprite path, x, y, degrees)] from the ground up, in metres from the person's middle, facing east."""
    player, look = look == 'player', 'runner' if look == 'player' else look
    fam, leg, bare = LOOKS[look]
    dead = anim in ('back', 'front', 'side')
    arms = frame(f'arms/{fam}/{anim}', i)
    if arms is None:
        raise SystemExit(f'no arms/{fam}/{anim}')
    at = side(arms)['anchors']
    view = f'{anim}#{min(i, 17) // 2:02d}' if dead else 'lean' if anim in LEANING else 'up'
    hat = next((g for g in gear if g.startswith('h_')), None)
    worn = lambda p: next((g for g in gear if g.startswith(p)), None)
    wear = lambda item: f'kit/{fam}/{item}/{view}' if find(f'kit/{fam}/{item}/{view}') else f'gear/{item}/{view}'      # a family may wear an item its own way
    out = [(frame(f'legs/{leg}/{anim}', i), 0, 0, 0) if dead else (frame(f'legs/{leg}/{gait}', gi), 0, 0, legs_turn)]

    def on(name, anchor):
        path = name and find(name)
        if path:
            out.append((path, *anchor))

    order = [f'torso/{look}/{view}'] + [wear(worn(p)) for p in ('bag_', 'ar_', 'rig_')]
    if anim == 'back':                       # flat on his back the pack is under everything, face down it is on top
        order = [order[1], order[0], *order[2:]]
    elif anim == 'front':
        order = [order[0], *order[2:], order[1]]
    for name in order:
        on(name, at['chest'])
    if gun and gun not in PISTOLS and 'grip' not in at:             # both hands are busy: the gun hangs on his back
        c, s = math.cos(math.radians(at['chest'][2])), math.sin(math.radians(at['chest'][2]))
        on(f'wpn/{gun}', (at['chest'][0] + SLUNG[0] * c - SLUNG[1] * s, at['chest'][1] + SLUNG[0] * s + SLUNG[1] * c, at['chest'][2] + SLUNG[2]))
    out.append((arms, 0, 0, 0))
    on(f"over/{'player' if player else look}/{view}", at['chest'])
    if gun and 'grip' in at:
        has = [k for k in range(24) if (p := find(f'arms/{fam}/{anim}#{k:02d}')) and 'mag' in side(p)['anchors']]
        empty = has and has[0] <= i <= has[-1] and find(f'wpn/{gun}_empty')
        on(f'wpn/{gun}_empty' if empty else f'wpn/{gun}', at['grip'])
        if 'mag' in at:
            on(f'mag/{gun}', at['mag'])
    if not dead:
        hands = frame(f'hands/{fam}/{anim}', i)
        if hands:
            out.append((hands, 0, 0, 0))
    on(f'head/{bare if hat else look}/{view}', at['head'])
    if hat:
        on(wear(hat), at['head'])
    return out


def person(scene, x, y, deg=0.0, scale=SCALE, **kw):
    """Draw one person on a preview.Scene at tile (x, y), turned deg clockwise."""
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    for path, px, py, d in stack(**kw):
        scene.add(path, x + (px * c - py * s) * scale, y + (px * s + py * c) * scale, deg + d, scale)


def ground(chunk='2_1'):
    """A baked map chunk, 8 x 8 tiles, as a preview ground."""
    base = ART.parent / 'art-build' / 'chunk' / chunk
    if not Path(f'{base}.a.png').exists():
        base.parent.mkdir(parents=True, exist_ok=True)
        for k in 'as':
            Image.open(CHUNKS / f'ground_{k}' / f'{chunk}.webp').save(f'{base}.{k}.png')
    return str(base)


def check():
    """Names of missing frames and anchors, given what has been started. A look, family or gun nobody began is listed once."""
    bad = []

    def need(base, anims, anchors=()):
        if not any((r / base).is_dir() for r in ROOTS):
            return bad.append(f'{base}/ not rendered')
        for anim, n in anims.items():
            for i in range(n):
                name = f'{base}/{anim}' + (f'#{i:02d}' if n > 1 else '')
                path = find(name)
                if not path:
                    bad.append(name)
                elif not set(anchors) <= set(side(path)['anchors']):
                    bad.append(f'{name} lacks one of {anchors}')

    for fam in sorted({v[0] for v in LOOKS.values()}):
        need(f'arms/{fam}', {**GUN, **FALLS}, ('chest', 'head', 'support', 'grip'))
        need(f'arms/{fam}', {**FREE, **({'bell': 16} if fam == 'keeper' else {})}, ('chest', 'head'))
        need(f'hands/{fam}', GUN)
    for leg in sorted({v[1] for v in LOOKS.values()}):
        need(f'legs/{leg}', LEGS)
    for look in LOOKS:
        need(f'torso/{look}', VIEWS)
    for look in {*LOOKS, *(v[2] for v in LOOKS.values())}:
        need(f'head/{look}', VIEWS)
    for name in ('over/player', 'over/lockkeeper', 'over/rival', 'over/rival_b', *(f'{g}/{d.name}' for g in ('gear', 'kit/rival') for d in sorted((ART / 'sprites' / g).iterdir()) if d.is_dir())):
        need(name, VIEWS)
    for f in sorted((ART / 'sprites/wpn').glob('*.json')):
        if not {'muzzle', 'eject'} <= set(side(str(f.with_suffix('')))['anchors']):
            bad.append(f'wpn/{f.stem} needs muzzle and eject')
    return bad


def parse(text):
    m = re.fullmatch(r'(\w+?)(?::(\w+)(?::(\d+))?)?(?:@([a-z_]+)(\d*))?', text)
    if not m:
        raise SystemExit(f'cannot read {text!r}')
    look, anim, i, gait, gi = m.groups()
    return dict(look=look, anim=anim or 'ready', i=int(i or 0), gait=gait or 'idle', gi=int(gi or 0))


def crowd(people, mood='lowtide', chunk='2_1', ppt=preview.GAME_PPT, degs=None, cols=4, cell=1.9, lamps=()):
    """People in rows on a piece of the map. ppt 83 is the size on the phone."""
    rows = math.ceil(len(people) / cols)
    w = max(8.0, cols * cell)
    sc = preview.Scene(w, w, ppt, ground(chunk))
    for k, p in enumerate(people):
        person(sc, (k % cols + 0.5) * cell, (k // cols + 0.5) * cell, 0 if degs is None else degs[k % len(degs)], **p)
    img = sc.light(mood, lamps)
    return img[:round(rows * cell * ppt), :round(cols * cell * ppt)]


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('people', nargs='*')
    ap.add_argument('--check', action='store_true')
    ap.add_argument('-o', '--out', default=str(ART.parent / 'art-build' / 'crowd.png'))
    ap.add_argument('--mood', choices=preview.MOODS, nargs='+', default=['lowtide'])
    ap.add_argument('--ground', default='2_1', help='map chunk, column_row')
    ap.add_argument('--gear', default='', help='item ids, comma separated')
    ap.add_argument('--gun', default='w_vk74')
    ap.add_argument('--zoom', type=float, default=1, help='1 is the size on the phone')
    ap.add_argument('--turn', default='0', help='degrees clockwise, comma separated')
    ap.add_argument('--cols', type=int, default=4)
    ap.add_argument('--cell', type=float, default=1.9)
    a = ap.parse_args()
    if a.check:
        bad = check()
        print('\n'.join(bad) or 'all there')
        raise SystemExit(bool(bad))
    people = [{**parse(p), 'gear': tuple(filter(None, a.gear.split(','))), 'gun': a.gun} for p in a.people]
    imgs = [crowd(people, m, a.ground, preview.GAME_PPT * a.zoom, [float(t) for t in a.turn.split(',')], a.cols, a.cell) for m in a.mood]
    img = preview.to_image(np.concatenate(imgs, 0))
    Path(a.out).parent.mkdir(parents=True, exist_ok=True)
    img.save(a.out)
    print(a.out, img.size)


if __name__ == '__main__':
    main()
