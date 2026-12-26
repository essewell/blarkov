"""What a rival Runner's gear looks like on him: the same items, his way. Helmets are the ordinary ones dipped in red lead,
vests carry a square black board front and back, so bent over or fallen he stays square too, and packs are square black cases and cans bolted to a board, never the round tan pack the player wears.

    bash tools/heavy.sh blender bash art/blender.sh art/characters/gear_rival.py [h_cap] [h_combat] [h_heavy] [ar_soft] [ar_police] [ar_carrier] [ar_heavy] [bag_sling] [bag_day] [bag_raid]

Sprites: kit/rival/<item id>/<view>, drawn instead of gear/<item id>/<view>. An item that has none is drawn as on anyone else.
The icons are the ordinary items'.
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import gear as G  # noqa: E402
import gear_armor as A  # noqa: E402
import gear_head as H  # noqa: E402
import gear_starter as S  # noqa: E402
import outfits as O  # noqa: E402
import people as P  # noqa: E402
from figure import on_ring  # noqa: E402
from lib import mats, model, render  # noqa: E402
from lib.nodes import hexc  # noqa: E402

BACK = -0.222                   # where a case starts: behind the board of the yoke


def case(w, d, h, y=0.0, x=BACK, top=0.125, seed=1):
    """A square case standing on his back, its lid to the sky: seam, two latches and a handle."""
    steel, web = mats.gunmetal(color='pewter', wear=0.7, grime=0.3, edge=0.004), mats.webbing(color='strap_dark', wear=0.4)
    cx = x - d / 2
    ob = [O.board((d, w, h), (cx, y, top - h), 0, seed), O.board((d + 0.012, w + 0.012, 0.022), (cx, y, top - 0.012), 0, seed + 1)]
    ob.append(model.box((0.026, w * 0.36, 0.014), web, at=(cx, y, top + 0.012), bevel=0.004))
    ob += [model.box((0.03, 0.026, 0.012), steel, at=(cx - d / 2, y + s * w * 0.32, top + 0.004), bevel=0.003) for s in (1, -1)]
    return ob


def can(y, x=BACK, w=0.15, d=0.13, h=0.40, top=0.10, seed=1):
    """A square fuel can with its cap and a red-lead cross strap."""
    cx = x - d / 2
    lead = mats.painted_steel(color='rival_lead', rust=0.2, fade=0.4, wear=0.6, seed=seed, edge=0.005)
    return [O.board((d, w, h), (cx, y, top - h), 0, seed), model.cylinder(0.026, 0.03, lead, at=(cx - 0.025, y + 0.03, top - 0.002), bevel=0.005, segments=20),
            model.box((0.02, w * 0.6, 0.018), mats.gunmetal(color='pewter', wear=0.6), at=(cx + 0.03, y, top + 0.004), bevel=0.005)]


def bag_sling():
    return case(0.27, 0.10, 0.30, seed=21)


def bag_day():
    strap = model.box((0.03, 0.36, 0.012), mats.webbing(color='rival_lead', wear=0.4), at=(BACK - 0.05, 0, 0.07), bevel=0.003)
    return can(0.088, seed=31) + can(-0.088, seed=33) + [strap]


def bag_raid():
    return case(0.38, 0.15, 0.46, top=0.14, seed=41) + can(0.10, x=BACK - 0.155, h=0.34, top=0.06, seed=43) + can(-0.10, x=BACK - 0.155, h=0.34, top=0.06, seed=45)


def boarded(vest, off):
    """A vest with boards hung over it, [off] tiles from the body: the thicker the vest, the further."""
    def build():
        back, front = on_ring(G.BODY, -0.05, 180, off)[0], on_ring(G.BODY, -0.05, 0, off)[0]
        ob = vest() + [O.board((0.022, 0.38, 0.36), (back, 0, -0.21), 0, 51), O.board((0.022, 0.32, 0.26), (front, 0, -0.13), 0, 53)]
        for s in (1, -1):
            for x, z in ((back - 0.011, 0.1), (back - 0.011, -0.16), (front + 0.011, 0.09), (front + 0.011, -0.09)):
                ob.append(model.cylinder(0.012, 0.01, mats.gunmetal(color='pewter', wear=0.7, edge=0.004), at=(x, s * 0.13, z), rot=(0, 90, 0), bevel=0.002, segments=6))
        return ob
    return build


PIECES = {'ar_soft': boarded(S.ar_soft, 0.035), 'ar_police': boarded(A.ar_police, 0.045), 'ar_carrier': boarded(A.ar_carrier, 0.07), 'ar_heavy': boarded(A.ar_heavy, 0.09),
          'h_cap': S.h_cap, 'h_combat': H.h_combat, 'h_heavy': H.h_heavy, 'bag_sling': bag_sling, 'bag_day': bag_day, 'bag_raid': bag_raid}

if __name__ == '__main__':
    mats.PAL.update({k: hexc('#80604F') for k in ('cap_felt', 'helm_paint', 'helm_heavy')})      # a step lighter than the sleeves: the head has to stand clear
    args = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    for item in args or PIECES:
        hat = item.startswith('h_')
        render.reset()
        P.views(f'kit/rival/{item}', PIECES[item], head=hat, contact=0.35 if hat else 0.25, height=1.8 if hat else P.SPRITE_H)
