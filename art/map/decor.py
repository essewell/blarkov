"""Everything that is placed by hand or by the map's prop list: decals, structures, props, and the Chandlery's story.

dress(m, G, win)         soft things: mud flats, tracks, stains. Before the ground material is made.
solid(m, G, win, cx, cy) meshes standing on the ground: walls, props, clutter, the dinghy, reeds.

Collision honesty. The sim blocks only wall tiles and solid props, so decor on a walkable tile must be flat or low
(papers, boots, a blanket, a toppled stool). Bulky things are never invented here; they would lie about where you can walk.
"""
import math

import numpy as np

from lib import foliage, mats, model
from lib.mats import PAL, Surf
from lib.nodes import shade

import areas
import bridges
import buildings
import mapdata as md
import props
from fieldset import smooth

CHANDLERY = (14, 2, 31, 14)         # game tile box of the dressed building and its forecourt
CREEK = [(8.2, 4.6), (10.4, 6.0), (12.0, 7.6), (12.7, 9.4), (12.5, 11.5)]
DINGHY = (12.0, 6.0, -18)           # game x, y, heading in degrees (blender) of the one on the creek
BOLLARD = (14.5, 10.5)


def bp(x, y, z=0.0):
    return x, -y, z


def xy(x, y):
    return x, -y


def near(win, box, pad=0.0):
    return not (box[2] < win[0] - pad or box[0] > win[2] + pad or box[3] < win[1] - pad or box[1] > win[3] + pad)


# -- soft decor ------------------------------------------------------------------------------------------------------


def dress(m, G, win):
    F = G.F
    if near(win, (7, 3, 15, 13)):
        d = np.hypot((F.X - 11.8) / 3.2, (F.Y - 7.0) / 3.3)
        d = d + (G.F.noise(F.X, F.Y, 0.8, 3, 61) - 0.5) * 0.5
        G.boost('mud', smooth(d, 1.05, 0.45) * 14.0)                                # tidal flat behind the Chandlery
        F.line('puddle', CREEK, 0.9, 1.0, 0.5, 0.9, 62)                           # the creek, standing water
        F.line('puddle', [(11.0, 7.0), (12.2, 8.2)], 1.6, 0.9, 0.6, 0.6, 63)
        F.line('tracks', [(10.5, 9.6), (13.0, 10.2), (14.0, 10.6)], 0.5, 0.5, 0.5, 0.8, 64)   # mud dragged onto the concrete
    if near(win, CHANDLERY):
        for x in (17.5, 21.5, 25.5):                                              # fuel and oil round the pumps
            F.disc('oil', x + 0.1, 11.7, 0.9, 0.9, 0.7, 0.7, md.seed_at(x, 11))
            F.disc('oil', x - 0.7, 10.3, 0.35, 0.8, 0.7, 0.7, md.seed_at(x, 10))
        F.line('rut', [(25.8, 12.2), (24.5, 11.0), (21.0, 10.5), (17.2, 10.4), (14.5, 10.9)], 0.22, 0.9, 0.5, 0.6, 71)
        F.line('rut', [(26.2, 12.4), (24.9, 11.3), (21.2, 10.9), (17.4, 10.8), (14.8, 11.3)], 0.22, 0.9, 0.5, 0.6, 72)
        F.line('wear', [(19.5, 9.5), (19.5, 11.6)], 0.7, 0.9, 0.7, 0.9, 73)       # a path worn to the door
        F.line('wear', [(14.2, 10.7), (29.8, 10.7)], 1.1, 0.55, 0.8, 1.0, 74)
        F.prints('tracks', [(23.4, 6.5), (21.4, 7.1), (19.8, 7.9), (19.5, 9.2), (19.6, 10.6), (21.2, 11.5)], 0.78, (0.14, 0.34), 0.95, 5)
        F.prints('tracks', [(19.5, 10.4), (19.5, 8.3), (20.8, 6.3), (22.6, 6.6)], 0.8, (0.14, 0.34), 0.5, 6)   # the way in, older, fainter
        F.disc('tracks', 19.5, 9.5, 0.7, 0.8, 0.6, 0.8, 7)
        F.disc('dust', 20.4, 6.0, 2.8, 0.5, 0.9, 0.9, 8)
        F.disc('dust', 26.5, 6.1, 1.6, 0.6, 0.9, 0.9, 9)
        for i, (px, py, pr) in enumerate(((17.4, 8.1, 0.9), (22.6, 7.9, 0.7), (21.4, 5.7, 0.6), (26.0, 7.8, 0.8), (27.8, 5.6, 0.5), (23.2, 5.2, 0.6))):
            F.disc('oil' if i % 2 else 'dust', px, py, pr, 0.55, 0.9, 0.9, 20 + i)
        F.ellipse('oil', 17.2, 5.6, 0.55, 0.35, 15, 0.8, 0.6, 0.5, 10)             # the file cabinet's spilled ink and oil
        F.line('wear', [(26.0, 4.7), (27.0, 5.5), (27.6, 5.6)], 0.4, 0.8, 0.7, 0.7, 11)   # scraped floor in front of the safe
        F.ellipse('wear', 21.1, 4.8, 1.0, 0.5, 4, 0.6, 0.6, 0.4, 12)              # where someone slept
    if near(win, (14, 2, 31, 4)):
        F.disc('puddle', 18.2, 4.3, 0.28, 0.5, 0.8, 0.9, 75)                         # a leak under the roof
    for e in m.extracts:
        a = _exit(m, e)
        if near(win, (a['p'][0] - 2, a['p'][1] - 2, a['p'][0] + 2, a['p'][1] + 2)):
            _exit_paint(F, a)
    for (dx, dy), o in m.doors.items():                                                 # a threshold worn down by every foot that ever crossed it
        if near(win, (dx - 1, dy - 1, dx + 2, dy + 2)):
            ns = o.get('wall') == 'ns'
            F.ellipse('wear', dx + 0.5, dy + 0.5, 0.85 if ns else 0.38, 0.38 if ns else 0.85, 0, 0.85, 0.6, 0.4, md.seed_at(dx, dy, 15))
            F.ellipse('tracks', dx + 0.5 + (0.9 if ns else 0.0), dy + 0.5 + (0.0 if ns else 0.9), 0.6, 0.45, 0, 0.45, 0.7, 0.5, md.seed_at(dx, dy, 16))
    _rooms(m, F, win)
    _halls(m, F, win)
    _quay(m, F, win)
    _contact(m, F, win)


# -- halls, quay and the dirt under heavy things ----------------------------------------------------------------------------


def _arc(F, name, hinge, r, a0, a1, seed, width=0.07, strength=0.75):
    """The scrape a door leaves on the floor as it swings."""
    t = np.radians(np.linspace(a0, a1, 9))
    F.line(name, [(hinge[0] + r * np.cos(q), hinge[1] + r * np.sin(q)) for q in t], width, strength, 0.5, 0.5, seed)


def _bow(a, b, bend, n=5):
    """Points from a to b, bowed sideways by `bend` metres in the middle, so a rut is never ruled."""
    a, b = np.array(a, float), np.array(b, float)
    d = b - a
    nrm = np.array([-d[1], d[0]]) / max(np.hypot(*d), 1e-6)
    return [tuple(a + d * t + nrm * bend * math.sin(math.pi * t)) for t in np.linspace(0, 1, n)]


def _halls(m, F, win):
    """The big floors are empty: give them the marks of what is done there. Gutters, trolley ruts, a meltwater fan, an oil path,
    door arcs, a dirty skirting."""
    if near(win, (64, 21, 82, 35)):                                                  # the Cannery
        for off in (-0.33, 0.33):
            F.line('rut', _bow((64.6, 27.5 + off), (80.4, 28.5 + off), 0.5), 0.2, 0.6, 0.6, 0.9, 301)
            F.line('rut', _bow((72.4 + off, 33.8), (72.4 + off, 29.2), 0.2), 0.18, 0.6, 0.6, 0.9, 302)
        F.line('ink', [(66.0, 31.45), (80.4, 31.45)], 0.15, 0.85, 0.3, 0.4, 303)                      # the gutter
        F.line('wear', [(66.0, 31.2), (80.4, 31.2)], 0.4, 0.5, 0.8, 0.5, 304)
        for x in (68.5, 74.0, 79.0):
            F.ellipse('puddle', x, 31.45, 0.5, 0.2, 0, 0.9, 0.6, 0.4, 305 + int(x))
        F.line('oil', _bow((69.5, 29.0), (72.5, 33.6), 0.6), 0.34, 0.8, 0.6, 0.5, 310)               # a trail of fish oil from the line to the south door
        F.disc('oil', 69.5, 28.8, 0.8, 0.8, 0.6, 0.5, 311)
        _arc(F, 'wear', (64.0, 27.0), 1.0, 0, 90, 312)
        _arc(F, 'wear', (81.0, 29.0), 1.0, 90, 180, 313)
        _arc(F, 'wear', (72.0, 34.0), 1.0, 180, 270, 314)
        F.line('dust', [(65.4, 26.0), (65.4, 33.4)], 0.5, 0.5, 0.8, 0.6, 315)
    if near(win, (88, 21, 106, 35)):                                                 # the Cold Store
        for i, (x, y, rx, ry) in enumerate(((93.0, 27.6, 1.3, 0.8), (94.6, 29.0, 1.0, 0.6), (96.0, 30.5, 0.8, 0.45), (92.2, 29.0, 0.6, 0.35))):
            F.ellipse('puddle', x, y, rx, ry, 25, 0.95, 0.6, 0.5, 320 + i)                         # meltwater fanning out from under the rack
        F.line('puddle', _bow((93.0, 27.6), (96.5, 32.6), 0.3), 0.22, 0.8, 0.6, 0.5, 325)
        F.line('wear', _bow((88.6, 30.5), (92.7, 33.8), 0.6), 0.9, 0.6, 0.8, 0.5, 326)               # the trolley road, west door to south doors
        for off in (-0.3, 0.3):
            F.line('rut', _bow((88.6, 30.5 + off), (92.7 + off, 33.8), 0.6), 0.16, 0.8, 0.5, 0.5, 327)
        F.line('ink', [(90.2, 32.45), (104.6, 32.45)], 0.14, 0.8, 0.3, 0.4, 328)
        _arc(F, 'wear', (88.0, 30.0), 1.0, 0, 90, 329)
        _arc(F, 'wear', (92.0, 34.0), 1.0, 180, 270, 330)
        _arc(F, 'wear', (98.0, 25.0), 1.0, 90, 180, 331)
        F.disc('dust', 103.2, 30.8, 1.4, 0.45, 0.9, 0.9, 332)
    if near(win, (90, 57, 102, 65)):                                                 # the Pump House
        F.line('oil', _bow((94.6, 61.2), (95.4, 57.6), 0.4), 0.3, 0.8, 0.6, 0.5, 340)               # from the engine to the north door
        F.line('oil', _bow((93.6, 62.4), (90.6, 61.6), 0.3), 0.2, 0.7, 0.6, 0.5, 341)
        F.line('wear', [(95.4, 58.0), (95.3, 61.0), (93.4, 62.6)], 0.8, 0.55, 0.8, 0.5, 342)
        _arc(F, 'wear', (95.0, 57.0), 1.0, 0, 90, 343)
        _arc(F, 'wear', (90.0, 61.0), 1.0, 270, 360, 344)
        F.ellipse('puddle', 99.0, 63.8, 0.8, 0.4, 5, 0.9, 0.6, 0.5, 345)
        F.line('ink', [(91.0, 64.0), (101.0, 64.0)], 0.1, 0.55, 0.3, 0.5, 346)
    for hx, hy, kind in ((40, 52, 'smoke'), (40, 58, 'nets'), (28, 61, 'skins'), (20, 70, 'boat')):             # each hut is for something
        if not near(win, (hx - 1, hy - 1, hx + 7, hy + 9)):
            continue
        cx, cy = hx + 2.5, hy + 2.0
        if kind == 'smoke':                                                          # soot under the vent, a black streak out of the door
            F.disc('ink', cx, cy - 0.3, 1.0, 0.8, 0.6, 0.5, 380)
            F.line('ink', [(cx, cy + 0.5), (cx + 0.2, hy + 5.6)], 0.35, 0.5, 0.7, 0.6, 381)
            F.disc('wear', cx, hy + 3.4, 0.9, 0.6, 0.8, 0.6, 382)
        elif kind == 'nets':                                                         # mud and dry fibre where the nets are dragged in
            F.line('tracks', [(cx - 0.4, hy + 3.2), (cx + 0.3, hy + 5.8), (cx + 0.6, hy + 7.0)], 0.6, 0.6, 0.7, 0.7, 383)
            F.disc('dust', cx, cy, 1.2, 0.5, 0.8, 0.9, 384)
        elif kind == 'skins':                                                        # brine runs and a wet rust-brown stain from the skins
            F.ellipse('rust', cx + 0.4, cy + 0.2, 1.1, 0.7, 20, 0.7, 0.7, 0.6, 385)
            F.ellipse('puddle', cx + 0.2, hy + 4.7, 0.8, 0.35, 0, 0.9, 0.6, 0.5, 386)
        else:                                                                        # a boat shed: tar and shavings, a skid track down to the water
            F.disc('oil', cx - 0.5, cy + 0.2, 0.8, 0.8, 0.6, 0.6, 387)
            F.disc('dust', cx + 0.7, cy - 0.1, 1.1, 0.5, 0.8, 0.9, 388)
            F.line('rut', [(cx - 0.3, hy + 3.2), (cx - 0.1, hy + 6.5)], 0.18, 0.8, 0.5, 0.4, 389)
            F.line('rut', [(cx + 0.3, hy + 3.2), (cx + 0.5, hy + 6.5)], 0.18, 0.8, 0.5, 0.4, 390)
    for pr in m.props:                                                                  # each floor has its own ground
        if not near(win, (pr['x'] - 4, pr['y'] - 4, pr['x'] + 4, pr['y'] + 4)):
            continue
        sd = md.seed_at(pr['x'] * 3, pr['y'] * 3, 18)
        if pr['kind'] == 'pump_engine':                                                 # oil-black round the engine, a slick that runs to the drain
            F.disc('oil', pr['x'], pr['y'], 2.4, 0.95, 0.7, 0.7, sd)
            F.disc('ink', pr['x'], pr['y'], 1.5, 0.8, 0.6, 0.6, sd + 1)
            F.line('oil', _bow((pr['x'], pr['y'] + 0.8), (pr['x'] + 2.6, pr['y'] + 2.6), 0.3), 0.3, 0.8, 0.6, 0.6, sd + 2)
        elif pr['kind'] in ('cold_rack', 'ice_stack'):                                  # frost bloom: pale rime on the slab, then wet where it thaws
            F.disc('dust', pr['x'], pr['y'], max(pr['w'], pr['h']) * 0.5 + 1.1, 0.7, 0.9, 0.9, sd)
    if near(win, (64, 21, 82, 35)):                                                  # the Cannery floor: scaled and wet, black along the line
        F.line('ink', [(65.0, 28.0), (80.2, 28.6)], 1.7, 0.45, 0.7, 0.7, 390)
        F.line('tracks', [(65.0, 28.2), (80.0, 28.4)], 1.2, 0.7, 0.8, 0.7, 391)
        F.line('puddle', _bow((66.0, 27.2), (79.5, 29.9), 0.25), 0.5, 0.6, 0.7, 0.6, 392)
    if near(win, (6, 22, 34, 36)):                                                    # north corridor: plaster come down, a water run along the skirting
        rr = np.random.default_rng(393)
        for x in sorted(rr.uniform(8, 30, 6)):
            F.ellipse('dust', x, 29.0 + rr.normal(0, 0.25), rr.uniform(0.35, 0.8), rr.uniform(0.25, 0.5), rr.uniform(0, 180), 0.9, 0.7, 0.6, int(rr.integers(1e6)))
        F.line('puddle', _bow((9.0, 29.45), (22.0, 29.75), 0.2), 0.14, 0.9, 0.5, 0.5, 394)
        F.line('ink', _bow((9.0, 29.5), (22.5, 29.8), 0.2), 0.45, 0.4, 0.7, 0.6, 395)
    if near(win, (8, 44, 34, 58)):                                                    # south corridor: a runner down the middle, door to door
        F.line('rug', [(8.6, 51.0), (29.8, 51.0)], 0.95, 1.0, 0.2, 0.2, 396)
    if near(win, (6, 22, 34, 36)) or near(win, (8, 44, 34, 58)):                        # hostel corridors: a worn walk down the middle, mud at each door
        for cy, rows in ((29.0, ((27.6, (8, 13, 18, 23, 28)), (30.4, (9, 14, 19, 24, 29)))),
                         (51.0, ((49.6, (10, 15, 20, 25, 30)), (52.4, (11, 16, 21, 26, 31))))):
            F.line('wear', _bow((7.2, cy), (30.8, cy), 0.15, 8), 0.7, 0.55, 0.85, 0.6, 350 + int(cy))
            for k, (dy, xs) in enumerate(rows):
                for x in xs:
                    F.disc('tracks', x + 0.5, dy, 0.6, 0.6, 0.6, 0.7, 360 + x + int(cy) * 3 + k)


def _rooms(m, F, win):
    """One identity shape in every hostel room, two tiles or more across. The north house is cold, green and wet: leaks, mould along
    the back wall, fallen plaster, silt that came in with the tide, and one room that has come down altogether. The south house
    is lived in: rugs, and sooted hearths."""
    plan = (('north', 7, (23, 31), (('leak', 'mould', 'plaster', 'fallen', 'silt'), ('mould', 'leak', 'silt', 'plaster', 'leak'))),
            ('south', 9, (45, 53), (('rug', 'hearth', 'rug', 'rug', 'hearth'), ('hearth', 'rug', 'rug', 'hearth', 'rug'))))
    for house, x0, rows, kinds in plan:
        if not near(win, (x0, rows[0], x0 + 25, rows[1] + 4)):
            continue
        for row, y0 in enumerate(rows):
            for i, kind in enumerate(kinds[row]):
                rx = x0 + 5 * i
                cx, cy = rx + 2.0, y0 + 2.0
                s = md.seed_at(rx, y0, 17)
                if kind == 'leak':
                    F.ellipse('puddle', cx, cy, 1.3, 0.55, 15, 0.95, 0.6, 0.5, s)
                    F.disc('ink', cx, cy, 1.7, 0.5, 0.8, 0.6, s + 1)
                elif kind == 'mould':
                    F.ellipse('ink', cx, y0 + 0.5, 1.7, 0.5, 0, 0.6, 0.7, 0.6, s)
                    F.ellipse('ink', cx + 0.9, y0 + 1.1, 0.6, 0.5, 0, 0.35, 0.7, 0.6, s + 1)
                elif kind == 'plaster':
                    F.ellipse('dust', cx, cy, 1.5, 1.0, 20, 0.75, 0.7, 0.6, s)
                elif kind == 'silt':
                    F.ellipse('tracks', cx, cy + 0.5, 1.6, 0.9, 5, 0.8, 0.7, 0.6, s)
                elif kind == 'fallen':                                              # the ceiling is on the floor and the sky is in the room
                    F.ellipse('dust', cx, cy, 1.9, 1.7, 0, 0.85, 0.6, 0.5, s)
                    F.ellipse('litter', cx, cy - 0.2, 1.7, 1.4, 0, 0.8, 0.6, 0.5, s + 1)
                    F.ellipse('puddle', cx - 0.2, cy + 0.4, 1.3, 0.8, 10, 0.95, 0.6, 0.5, s + 2)
                elif kind == 'rug':
                    F.line('rug', [(cx - 0.8, cy + 0.2), (cx + 0.8, cy + 0.2)], 1.35, 1.0, 0.1, 0.1, s)
                else:                                                                 # hearth: soot fanned up the wall, ash on the floor
                    F.ellipse('ink', cx, y0 + 0.7, 1.4, 0.7, 0, 0.7, 0.7, 0.6, s)
                    F.disc('dust', cx, y0 + 1.3, 0.7, 0.5, 0.8, 0.7, s + 1)


def _quay(m, F, win):
    """The Freight Quay is an even scatter on bare concrete. Paint the lanes the forklifts keep to, and what they leave."""
    if not near(win, (62, 37, 108, 55)):
        return
    rng = np.random.default_rng(401)
    for y in (38.6, 44.4, 51.6):                                                   # painted lane lines, broken and worn
        for x0, x1 in ((62.0, 83.0), (86.0, 108.0)):
            x = x0 + rng.uniform(0, 1.5)
            while x < x1:
                L = rng.uniform(1.8, 3.0)
                if rng.random() > 0.4:                                                # most dashes are worn right off the concrete
                    x += L + rng.uniform(1.0, 1.8)
                    continue
                a = x + rng.uniform(0.0, L * 0.4)                                     # and the survivors are scuffed short
                F.line('chalk', [(a, y + rng.normal(0, 0.03)), (min(x + L * rng.uniform(0.5, 1.0), x1), y + rng.normal(0, 0.03))], 0.1, 0.8, 0.3, 0.6, int(rng.integers(1e6)))
                x += L + rng.uniform(1.0, 1.8)
    for y in (42.4, 48.6):                                                         # forklift ruts between the stacks, where the same wheels pass
        for off in (-0.45, 0.45):
            F.line('rut', _bow((62.5, y + off), (83.5, y + off + rng.normal(0, 0.15)), 0.35, 8), 0.16, 0.9, 0.5, 0.5, int(rng.integers(1e6)))
            F.line('rut', _bow((86.5, y + off), (107.5, y + off), 0.3, 8), 0.16, 0.9, 0.5, 0.5, int(rng.integers(1e6)))
    for y in range(37, 55):                                                        # rust runs below every container, and a shadow of grime
        for x in range(62, 108):
            if m.tile(x, y) == 'p' and m.tile(x, y + 1) != 'p':
                r2 = np.random.default_rng(md.seed_at(x, y, 12))
                if r2.random() < 0.6:
                    F.ellipse('rust', x + r2.uniform(0.2, 0.8), y + 1.5, 0.22, 0.7, 90, 0.9, 0.7, 0.6, int(r2.integers(1e6)))
                F.line('ink', [(x, y + 1.05), (x + 1, y + 1.05)], 0.16, 0.45, 0.6, 0.5, int(r2.integers(1e6)))


def _contact(m, F, win):
    """Dark dirt where heavy things stand: dust and oil gather round the foot of anything over a metre that cannot be moved."""
    for p in m.props:
        if not p['solid'] or max(p['w'], p['h']) < 1.2 or p['kind'] in ('lamp_post', 'freight_box', 'punt', 'eel_punt', 'toll_arch', 'sluice_gate', 'drain_head'):
            continue
        if not near(win, (p['x'] - 3, p['y'] - 3, p['x'] + 3, p['y'] + 3)):
            continue
        F.ellipse('ink', p['x'], p['y'], p['w'] / 2 + 0.28, p['h'] / 2 + 0.28, math.degrees(p['rot']), 0.34, 0.8, 0.5, md.seed_at(p['x'] * 2, p['y'] * 2, 14))


# -- the way out -------------------------------------------------------------------------------------------------------


def _exit(m, e):
    """Where an extraction's mark goes: on the inner edge of its rectangle, pointing at the map edge it leads out through."""
    cx, cy = e['x'] + e['w'] / 2, e['y'] + e['h'] / 2
    d = min(((-1, 0, cx), (1, 0, m.w - cx), (0, -1, cy), (0, 1, m.h - cy)), key=lambda t: t[2])[:2]
    depth = e['w'] if d[0] else e['h']
    p = (cx - d[0] * max(depth / 2 - 0.9, 0.0), cy - d[1] * max(depth / 2 - 0.9, 0.0))
    for _ in range(16):                                                       # a mark under a jetty is unreadable: back it onto land
        fx = sorted((p[0] - d[0] * 1.5 - d[1] * 0.5, p[0] + d[0] * 0.8 + d[1] * 0.5))
        fy = sorted((p[1] - d[1] * 1.5 - d[0] * 0.5, p[1] + d[1] * 0.8 + d[0] * 0.5))
        if not any(b['x0'] < fx[1] and b['x1'] > fx[0] and b['y0'] < fy[1] and b['y1'] > fy[0] for b in m.bridges()):
            break
        p = (p[0] - d[0] * 0.25, p[1] - d[1] * 0.25)
    return dict(p=p, d=d, n=(-d[1], d[0]), lat=(e['h'] if d[0] else e['w']), depth=depth, c=(cx, cy), seed=md.seed_at(e['x'], e['y'], 11))


def _exit_paint(F, a):
    """Two hand-painted bars across the way and an arrow along it, worn Signal yellow: the same mark at every exit."""
    rng = np.random.default_rng(a['seed'])
    (px, py), (dx, dy), (nx, ny) = a['p'], a['d'], a['n']

    def at(u, v):
        return px + dx * u + nx * v + rng.normal(0, 0.025), py + dy * u + ny * v + rng.normal(0, 0.025)
    for k in range(2):
        u = -0.95 - 0.42 * k
        F.line('exitmark', [at(u, -0.42), at(u, 0.42)], 0.13, 1.0, 0.25, 0.35, a['seed'] + k)
    F.line('exitmark', [at(-0.5, 0.0), at(0.6, 0.0)], 0.14, 1.0, 0.25, 0.35, a['seed'] + 2)
    for s in (-1, 1):
        F.line('exitmark', [at(0.6, 0.0), at(0.18, s * 0.34)], 0.14, 1.0, 0.25, 0.35, a['seed'] + 3 + s)


def _exit_lamp(m, a):
    """One lamp beside the mark, its head leaning over the way out."""
    (px, py), (dx, dy), (nx, ny) = a['p'], a['d'], a['n']
    side = min(a['lat'] / 2 - 0.35, 2.2)
    lx, ly = px + nx * side - dx * 0.6, py + ny * side - dy * 0.6
    if any(q['kind'] == 'lamp_post' and math.hypot(q['x'] - lx, q['y'] - ly) < 3.0 for q in m.props):      # a lamp already stands there
        return None
    aim = math.degrees(math.atan2(-(py - ly), px - lx)) - 90
    return props.lamp_post(xy(lx, ly), aim, a['seed'], lit=True)


# -- small hand-made things ---------------------------------------------------------------------------------------------


def _paper(rng, at, n=1, area=(0.4, 0.4), tone=1.0):
    paper = mats.custom('paper', lambda g: Surf(g.mix(shade(PAL['chalk'], 0.52 * tone), shade(PAL['silt'], 1.15), g.noise(g.p, 18, 4)),
                                                g.noise(g.p, 50, 2) * 0.002, 0.18), grime=0.4, wet=0.2, space='object', seed=int(rng.integers(9)))
    out = []
    for _ in range(n):
        x, y = at[0] + rng.uniform(-area[0], area[0]), at[1] + rng.uniform(-area[1], area[1])
        out.append(model.box((rng.uniform(0.18, 0.24), rng.uniform(0.24, 0.30), 0.004), paper, bp(x, y, 0.001 + rng.uniform(0, 0.004)),
                             rng.uniform(0, 360), 0.0015, 1))
    return out


def _boots(at, rot):
    leather = mats.leather(wear=0.8, grime=0.8, wet=0.4, space='object')
    out = []
    for s, dy in ((0, 0.11), (1, -0.11)):
        sole = model.box((0.30, 0.1, 0.03), mats.rubber(wear=0.7, grime=0.8), (0, 0, 0), bevel=0.01)
        shaft = model.loft([(-0.1, 0, 0.1), (-0.07, 0, 0.26)], [(0.06, 0.05), (0.065, 0.055)], leather, 10)
        toe = model.loft([(-0.12, 0, 0.06), (0.1, 0, 0.045)], [(0.05, 0.05), (0.035, 0.045)], leather, 10)
        out.append(model.group([sole, shaft, toe], (0, dy + (0.06 if s else 0), 0), 0))
    return model.group(out, bp(*at), rot)


def _mug_kettle(at):
    tin = mats.enamel(color='chalk', wear=0.7, grime=0.7, space='object')
    black = mats.painted_steel(color='steel', rust=0.5, fade=0.4, wear=0.8, grime=0.7, space='object')
    mug = model.cylinder(0.045, 0.09, tin, (0.0, 0.0, 0.0), segments=14)
    kettle = model.lathe([(0, 0), (0.1, 0), (0.12, 0.05), (0.1, 0.16), (0.05, 0.2), (0, 0.21)], black, (0.35, 0.1, 0.07), segments=18)
    stove = model.cylinder(0.08, 0.07, mats.brass(wear=0.6, grime=0.6), (0.35, 0.1, 0.0), segments=14)
    spout = model.tube([(0.44, 0.1, 0.19), (0.52, 0.1, 0.22)], 0.015, black, per=0)
    return model.group([mug, stove, kettle, spout], bp(*at), 0)


def _stool_over(at, rot):
    wood = mats.worn_wood(wear=0.8, grime=0.7, space='object')
    seat = model.cylinder(0.15, 0.035, wood, (0, 0, 0.18), segments=18)
    legs = [model.tube([(math.cos(a) * 0.08, math.sin(a) * 0.08, 0.2), (math.cos(a) * 0.15, math.sin(a) * 0.15, 0.0)], 0.014, wood, per=0)
            for a in (0.4, 2.5, 4.6)]
    g = model.group([seat] + legs, (0, 0, 0), 0)
    g.rotation_euler = (math.radians(78), 0, 0)
    g.location = (0, 0, 0.17)
    return model.group([g], bp(*at), rot)


def _bedroll(at, rot, seed=3):
    """A mattress of green canvas with a wool blanket flung back off it, and a rolled coat for a pillow. Low: 0.12 m."""
    canvas = mats.canvas(color='webbing', wear=0.7, grime=0.8, seed=seed, space='object')
    wool = mats.custom('blanket', lambda g: Surf(g.mix(shade(PAL['wool'], 0.7), shade(PAL['silt'], 0.8),
                                                     g.step(((g.local.y * 7.0 + g.noise(g.p, 6, 3)).frac() - 0.5).abs(), 0.2, 0.3) * 0.6),
                                                  g.noise(g.p, 120, 2) * 0.004, 0.1), wear=0.3, grime=0.6, space='object', seed=seed)
    mattress = model.grid((1.9, 0.72), lambda x, y: np.maximum(0, 1 - (y / 0.36) ** 6) * np.maximum(0, 1 - (x / 0.95) ** 10) * 0.07 +
                          model.crumple(x, y, 8, 0.01, seed) * 0.6, canvas, 50, (0, 0, 0), smooth=80)
    blanket = model.grid((1.2, 0.8), lambda x, y: (np.maximum(0, 1 - (y / 0.4) ** 6) * 0.055 + 0.06 +
                                                  model.crumple(x, y, 4, 0.055, seed + 2)) * np.maximum(0, 1 - ((x - 0.2) / 0.6) ** 8) +
                         0.02 * smooth(x, 0.1, 0.6), wool, 60, (-0.2, 0.1, 0.0), 9, smooth=80)
    coat = model.loft([(0.72, 0.0, 0.1), (0.86, -0.03, 0.1)], [(0.075, 0.17), (0.07, 0.15)], mats.oilskin(wear=0.6, grime=0.7, space='object'), 14)
    return model.group([mattress, blanket, coat], bp(*at), rot)


def _rug(at, rot, size=(1.9, 1.2)):
    """Worn kilim: a flat wool rug with a border, very low. It lies on a walkable tile, so it must stay flat."""
    def build(g):
        u, v = g.local.x / size[0] + 0.5, g.local.y / size[1] + 0.5
        edge = g.step(g.vec(u - 0.5, v - 0.5, 0).abs().max(0) if False else (u - 0.5).abs().max((v - 0.5).abs()), 0.38, 0.4)
        band = g.step(((u * 5.0).frac() - 0.5).abs(), 0.22, 0.34)
        c = g.mix(shade(PAL['silt'], 0.62), shade(PAL['oxide'], 0.34), band * 0.6)
        c = g.mix(c, shade(PAL['eel'], 0.8), edge * 0.4)
        c = g.mix(c, shade(PAL['silt'], 0.7), g.step(g.noise(g.p, 9, 4), 0.45, 0.85) * 0.5)
        return Surf(c, g.noise(g.p, 150, 2) * 0.004, 0.08)
    rug = mats.custom('rug', build, wear=0.2, grime=0.7, space='object', seed=2)
    sheet = model.grid(size, lambda x, y: 0.012 + model.crumple(x, y, 3, 0.012, 5) + 0.01 * smooth(np.abs(x) / size[0] * 2, 0.8, 1.0), rug, 36,
                       (0, 0, 0), smooth=80)
    return model.group([sheet], bp(*at), rot)


def _chart(at, rot):
    paper = mats.custom('chart', lambda g: Surf(g.mix(shade(PAL['oilskin'], 0.8), shade(PAL['silt'], 1.1), g.noise(g.p, 8, 4)),
                                                g.noise(g.p, 60, 2) * 0.002, 0.2), grime=0.5, wet=0.2, space='object')
    sheet = model.grid((0.95, 0.65), lambda x, y: 0.004 + model.crumple(x, y, 4, 0.012, 9) + 0.02 * smooth(x, 0.2, 0.48), paper, 40, (0, 0, 0), smooth=80)
    weight = model.cylinder(0.04, 0.05, mats.brass(wear=0.7, grime=0.7), (-0.32, 0.18, 0.006), segments=12)
    return model.group([sheet, weight], bp(*at), rot)


def _coins(rng, at, n=9):
    brass = mats.brass(wear=0.7, grime=0.8)
    return [model.cylinder(0.012, 0.003, brass, bp(at[0] + rng.normal(0, 0.12), at[1] + rng.normal(0, 0.1), 0.001), rng.uniform(0, 90), 0.001, 12)
            for _ in range(n)]


def _jerrycan(at, rot):
    steel = mats.painted_steel(color='oxide', rust=0.6, fade=0.5, wear=0.7, grime=0.7, space='object')
    body = model.box((0.34, 0.16, 0.30), steel, (0, 0, 0), bevel=0.02)
    cap = model.cylinder(0.03, 0.04, steel, (0.1, 0.0, 0.3), segments=10)
    handle = model.box((0.1, 0.035, 0.05), steel, (-0.08, 0, 0.3), bevel=0.01)
    return model.group([body, cap, handle], bp(*at), rot)


def dinghy(at=(0, 0), rot=0, seed=0, variant=0, **_):
    """A clinker dinghy aground on the mud, a little over on its side: planked bowl, gunwale, three thwarts, a bailer."""
    hull_m = mats.planks(board=0.1, axis='x', color=('bottle', 'oxide')[variant % 2], wear=0.7, grime=0.8, wet=0.35, space='object', seed=4)
    inner_m = mats.worn_wood(wear=0.7, grime=0.9, wet=0.4, seed=6, space='object')
    trim = mats.worn_wood(wear=0.8, grime=0.8, seed=5, space='object')
    L = 1.65

    def half(x):
        u = np.clip(x / L, -1, 1)
        return 0.66 * np.maximum(1 - u ** 2, 0) ** 0.6 * (1 - 0.45 * np.maximum(u, 0)) + 0.02

    def bowl(x, y):
        q = np.clip(np.abs(y) / half(x), 0, 1)
        sheer = 0.34 - 0.1 * np.abs(np.clip(x / L, -1, 1)) ** 2 + 0.07 * np.maximum(x / L, 0)       # the bow lifts
        return 0.1 + (sheer - 0.1) * smooth(q, 0.35, 1.0)

    hull = model.grid((2 * L + 0.1, 1.5), bowl, hull_m, 44, (0, 0, 0), smooth=70, inside=lambda x, y: np.abs(y) < half(x))
    parts = [hull]
    xs = np.linspace(-L + 0.02, L - 0.02, 26)
    for sgn in (-1, 1):
        parts.append(model.tube([(x, sgn * half(x), bowl(x, sgn * half(x) * 0.999) + 0.01) for x in xs], 0.022, trim, per=0, sides=6))
    for x in (-0.75, 0.0, 0.7):
        parts.append(model.box((0.2, 2 * half(x) - 0.04, 0.035), inner_m, (x, 0, float(bowl(x, 0.0)) + 0.1), bevel=0.008))
    parts.append(model.cylinder(0.07, 0.08, mats.enamel(color='chalk', wear=0.8, grime=0.9), (-1.05, 0.1, 0.1), segments=12))
    hull_g = model.group(parts, (*at, 0), rot)
    hull_g.rotation_euler = (math.radians(6), math.radians(-5), math.radians(rot))
    return hull_g


props.BUILDERS['dinghy'] = dinghy


def _dinghy_gear(at, heading):
    """The oar on the mud beside the creek's dinghy, and its painter running to the bollard on the forecourt."""
    L = 1.65
    trim = mats.worn_wood(wear=0.8, grime=0.8, seed=5, space='object')
    oar = model.group([model.tube([(-0.7, 0, 0.02), (1.3, 0, 0.02)], 0.017, trim, per=0),
                       model.box((0.55, 0.13, 0.015), trim, (1.25, 0, 0.0), bevel=0.004)], bp(at[0] + 0.3, at[1] + 1.35), heading + 14)
    c, s_ = math.cos(math.radians(heading)), math.sin(math.radians(heading))
    stern = (at[0] - L * c, at[1] + L * s_)
    rope = model.tube([(stern[0], -stern[1], 0.2), (stern[0] - 0.9, -stern[1] - 0.6, 0.03), (stern[0] + 1.6, -stern[1] - 1.3, 0.02),
                       (BOLLARD[0] - 1.0, -BOLLARD[1] + 0.7, 0.02), (BOLLARD[0], -BOLLARD[1], 0.12)], 0.016,
                      mats.rope(wear=0.7, grime=0.9, wet=0.6, space='object'), per=8, sides=6)
    return [oar, rope]


# -- the placer ----------------------------------------------------------------------------------------------------------


def _shelf_pose(p):
    """Game shelving prop to (centre blender xy, rotation deg, length, clip) for a shelf standing in the 0.275 m strip beside its wall."""
    face = round(math.degrees(p['rot']) / 90) % 4          # game rot radians, y down: 0 east, 1 south, 2 west, 3 north
    depth = 0.275
    x, y, h = p['x'], p['y'], p['h']                       # w is the depth, h the length
    shift = 0.225 + depth / 2
    if face == 0:
        gx, gy, length, blender_rot = x + shift, y, h, -90
    elif face == 2:
        gx, gy, length, blender_rot = x - shift, y, h, 90
    elif face == 1:
        gx, gy, length, blender_rot = x, y + shift, h, 180
    else:
        gx, gy, length, blender_rot = x, y - shift, h, 0
    return gx, gy, blender_rot, length, depth


def _prop(m, p, rng_seed):
    k = p['kind']
    if k == 'shelving':
        gx, gy, rot, length, depth = _shelf_pose(p)
        return props.shelving(xy(gx, gy), rot, rng_seed, length, depth, p.get('height', 2.2))
    x, y = p['x'], p['y']
    rot = 0 if k == 'hand_pump' else -math.degrees(p['rot'])
    if k == 'hand_pump':                                                                       # no two pumps alike: whole, knocked over, glass gone
        rng_seed = rng_seed - rng_seed % 3 + int((x - 17.5) / 4) % 3
    fn = areas.builders().get(k)
    if fn:
        return fn(xy(x, y), rot, rng_seed, variant=p['variant'], w=p['w'], h=p['h'], height=p['height'])
    if not p['solid']:                                          # nobody has modelled it yet: a plain block of the right size, or nothing
        return None
    return model.group([model.box((p['w'] * 0.92, p['h'] * 0.92, p['height']), mats.canvas(color='webbing', space='object'), bevel=0.03)], (*xy(x, y), 0), rot)


def props_in(m, win):
    """The map's props that reach into a tile rectangle."""
    return [p for p in m.props if near(win, (p['x'] - 0.5, p['y'] - 0.5, p['x'] + 0.5, p['y'] + 0.5), 2.2 + max(p['w'], p['h']) / 2)]


def solid(m, G, win, cx, cy):
    rng = np.random.default_rng(md.seed_at(cx, cy, 77))
    buildings.build_walls(m, win)
    bridges.build(m, win)
    for p in props_in(m, win):
        _prop(m, p, md.seed_at(p['x'] * 2, p['y'] * 2, 3))
    for e in m.extracts:
        a = _exit(m, e)
        if near(win, (a['p'][0] - 4, a['p'][1] - 4, a['p'][0] + 4, a['p'][1] + 4)):
            _exit_lamp(m, a)
    if near(win, (7, 3, 15, 13), 1.0):
        _dinghy_gear((DINGHY[0], DINGHY[1]), DINGHY[2])
        pts = []
        r2 = np.random.default_rng(5)
        for t in np.linspace(0, 1, 26):
            i = min(int(t * (len(CREEK) - 1)), len(CREEK) - 2)
            u = t * (len(CREEK) - 1) - i
            px, py = CREEK[i][0] + (CREEK[i + 1][0] - CREEK[i][0]) * u, CREEK[i][1] + (CREEK[i + 1][1] - CREEK[i][1]) * u
            for s in (-1, 1):
                pts.append((px + r2.normal(0, 0.25), -(py + s * r2.uniform(0.7, 1.6))))
        pts = [q for q in pts if win[0] < q[0] < win[2] and win[1] < -q[1] < win[3]]
        if pts:
            foliage.reeds(pts, mats.reeds(dry=0.6), each=20, height=1.35, spread=0.14, seed=4)
    _reed_beds(m, win)
    if near(win, (14, 2, 31, 14)):
        _chandlery_story(rng)
    if near(win, (8, 44, 34, 58)):
        _south_corridor(rng)
    if near(win, (88, 29, 106, 35)):
        _cold_store_floor(rng)


def _reed_beds(m, win):
    """Standing water does not stop at a ruled line: a ditch ends in a reed bed (unless a bridge or a culvert takes it), a pond is fringed."""
    pts = []
    for b in m.water_bodies():
        if len(b['tiles']) >= 50:
            continue
        xs, ys = [t[0] for t in b['tiles']], [t[1] for t in b['tiles']]
        r = np.random.default_rng(md.seed_at(min(xs), min(ys), 21))
        spots = []
        if max(ys) == min(ys):                                                       # a ditch: both ends, unless something else is there
            y = ys[0]
            for x, dx in ((min(xs), -1), (max(xs), 1)):
                if m.tile(x + dx, y) not in 'gi' and m.tile(x + dx, y + 1) != 'g':
                    spots.append((x + 0.5 + dx * 0.1, y + 0.5, 0.45, 12))
        else:                                                                        # a pond: reeds on a few stretches of the bank
            bank = [(x, y, dx, dy) for x, y in b['tiles'] for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)) if m.tile(x + dx, y + dy) not in 'ig']
            for i in r.permutation(len(bank))[:max(3, len(bank) // 4)]:
                x, y, dx, dy = bank[i]
                spots.append((x + 0.5 + dx * 0.35, y + 0.5 + dy * 0.35, 0.5, 8))
        for cx, cy, sp, n in spots:
            pts += [(cx + r.normal(0, sp), -(cy + r.normal(0, sp * 0.8))) for _ in range(n)]
    pts = [q for q in pts if win[0] < q[0] < win[2] and win[1] < -q[1] < win[3]]
    if pts:
        foliage.reeds(pts, mats.reeds(dry=0.55), each=18, height=1.25, spread=0.14, seed=9)


def _south_corridor(rng):
    """The matron's house: boots left outside the doors in pairs, and bedding folded in a stack where the corridor widens."""
    for i, x in enumerate((11.2, 16.2, 21.2, 26.2, 30.2)):
        _boots((x, 49.95 + (0.0 if i % 2 else 2.15)), 90 * (-1 if i % 2 else 1) + rng.normal(0, 10))
    for k in range(3):
        b = _bedroll((17.6 + k * 0.05, 50.0), 90 + rng.normal(0, 6), 5 + k)
        b.scale = (0.5, 0.5, 1.0)
        b.location.z += 0.05 * k


def _cold_store_floor(rng):
    """Low things only: a rack that went over and lies flat, and the hook rail overhead with its hooks and what is left on them."""
    steel = mats.painted_steel(color='steel', rust=0.55, fade=0.8, wear=0.7, grime=0.7, space='object')
    rack = []
    for sy in (-0.45, 0.45):
        rack.append(model.box((2.7, 0.06, 0.06), steel, (0, sy, 0.0), 0, 0.01))
    for k in range(5):
        rack.append(model.box((0.05, 0.96, 0.05), steel, (-1.2 + 0.6 * k + rng.normal(0, 0.03), rng.normal(0, 0.03), 0.06 + 0.02 * (k % 2)), rng.normal(0, 4), 0.008))
    for k in range(4):
        rack.append(model.box((2.4, 0.5, 0.03), steel, (rng.normal(0, 0.1), -0.25 + 0.17 * k, 0.12 + 0.05 * k), rng.normal(0, 5), 0.006))
    model.group(rack, bp(97.2, 32.9, 0.0), -16)
    rail = mats.rusted_steel(clean=0.1, wear=0.8, grime=0.9, seed=3, space='object')
    model.tube([(90.4, -32.2, 2.5), (104.2, -32.0, 2.5)], 0.03, rail, sides=8, per=0)
    for x in np.arange(90.9, 104.0, 0.55):
        if rng.random() < 0.18:                                                                  # a hook gone from the rail
            continue
        yy = -32.2 + (x - 90.4) * 0.0143
        swing = rng.normal(0, 0.05)
        model.tube([(x, yy, 2.5), (x + swing, yy, 2.2), (x + swing + 0.09, yy, 2.12), (x + swing + 0.1, yy, 2.2)], 0.008, rail, per=3, sides=5)


def _chandlery_story(rng):
    """Someone slept here, and someone left in a hurry."""
    _rug((19.3, 6.5), 8)
    _bedroll((19.9, 4.72), 0, 3)
    _boots((21.15, 4.75), 25)                                       # kicked off by the bed, one on its side
    _mug_kettle((18.55, 4.62))
    _chart((21.1, 7.15), -12)
    _stool_over((20.35, 6.25), 40)
    for o in _paper(rng, (17.3, 5.5), 15, (0.7, 0.6)):               # the file cabinet, emptied in a hurry
        pass
    _paper(rng, (17.9, 6.8), 5, (0.5, 0.3), 0.8)
    _paper(rng, (21.0, 7.6), 4, (0.5, 0.3), 0.9)
    tins = mats.painted_steel(color='steel', rust=0.5, fade=0.9, wear=0.6, grime=0.6, space='object')
    for i in range(6):                                              # spilled tins from the west shelf
        t = model.cylinder(0.04, 0.1, tins, bp(16.35 + rng.uniform(0, 0.8), 6.6 + rng.uniform(0, 0.7), 0.0),
                           rng.uniform(0, 360), 0.004, 12)
        if i % 2:
            t.rotation_euler = (math.radians(90), 0, rng.uniform(0, 6.28))
            t.location.z = 0.04
    _jerrycan((17.9, 10.85), 25)
    _jerrycan((18.3, 11.0), 100)
    # back room
    _stool_over((26.1, 6.9), -30)
    _boots((26.6, 7.3), 200)
    _paper(rng, (26.2, 5.2), 8, (0.5, 0.35))
    _coins(rng, (26.9, 5.8), 11)
    tin = mats.enamel(color='chalk', wear=0.8, grime=0.8, space='object')
    model.box((0.2, 0.14, 0.05), tin, bp(26.75, 5.75, 0.0), 30, 0.008)
    _chart((26.5, 6.5), 150)
