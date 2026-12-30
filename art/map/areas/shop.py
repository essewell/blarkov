"""The Chandlery's shop counter. Plank-built, a till on it, the drawer pulled out. Customers stood on the -y side, the clerk on the +y side."""
import math

import numpy as np

from lib import model, mats
from lib.mats import PAL, Surf
from lib.nodes import shade

PROPS = {}


def counter(at=(0, 0), rot=0, seed=0, variant=0, w=2.2, h=0.8, height=1.0, **_):
    """variant 0 is the long run with the till; variant 1 is the return, a lift-up flap at its end and nothing on it but a ledger-stained top."""
    rng = np.random.default_rng(seed + variant * 7)
    h = min(h, 1.0) * 0.82                                                                              # the map gives it a whole tile; the counter is shallower
    top_wood = mats.worn_wood(wear=0.85, grime=0.9, wet=0.1, seed=seed % 4, space='object', edge=0.012)
    front = mats.planks(board=0.16, axis='y', color='plank', wear=0.8, grime=0.85, seed=seed % 5, space='object')
    kick = mats.worn_wood(wear=0.9, grime=1.0, seed=(seed + 1) % 4, space='object')
    zt = height - 0.04
    parts = [model.box((w, h, zt - 0.1), front, (0, 0, 0.1), 0, 0.012),                                   # the carcase
             model.box((w + 0.04, h + 0.05, 0.05), top_wood, (0, 0, zt - 0.015), 0, 0.012),               # the top, worn pale where arms rest, black at the back
             model.box((w - 0.04, 0.03, 0.1), kick, (0, -h / 2 + 0.02, 0.0), 0, 0.006)]
    for k in range(int(w / 0.55)):                                                                      # panel battens on the customer side
        parts.append(model.box((0.035, 0.012, zt - 0.26), kick, (-w / 2 + 0.3 + k * 0.55, -h / 2 - 0.004, 0.16), 0, 0.004))
    if variant == 0:
        steel = mats.painted_steel(color='steel', rust=0.55, fade=0.7, wear=0.75, grime=0.7, seed=seed, space='object')
        brass = mats.brass(wear=0.8, grime=0.8, seed=seed, space='object')
        tx = w / 2 - 0.45
        parts.append(model.box((0.42, 0.34, 0.2), steel, (tx, 0.02, zt + 0.035), 0, 0.012))                # the till
        parts.append(model.box((0.36, 0.1, 0.1), brass, (tx, -0.12, zt + 0.23), 0, 0.01))                  # keys and the bell of it
        parts.append(model.box((0.36, 0.2, 0.05), steel, (tx, -0.32, zt + 0.05), 0, 0.006))                # the drawer, pulled out toward the customer
        for _ in range(7):
            parts.append(model.cylinder(0.012, 0.003, brass, (tx + rng.normal(0, 0.08), -0.32 + rng.normal(0, 0.05), zt + 0.095), 0, 0.001, 10))
        for k in range(4):                                                                              # coins on the counter and a tin of nails
            parts.append(model.cylinder(0.012, 0.003, brass, (rng.uniform(-w / 2 + 0.2, tx - 0.4), rng.uniform(-0.2, 0.2), zt + 0.035), 0, 0.001, 10))
        parts.append(model.cylinder(0.07, 0.08, steel, (-0.3, 0.1, zt + 0.035), segments=14))
        parts.append(model.box((0.28, 0.2, 0.02), mats.canvas(color='webbing', wear=0.7, grime=0.8, seed=seed, space='object'), (-0.8, -0.05, zt + 0.035), 8, 0.004))
    else:
        dark = mats.worn_wood(wear=0.9, grime=1.0, seed=(seed + 3) % 4, space='object')
        parts.append(model.box((0.5, h + 0.02, 0.03), dark, (w / 2 - 0.35, 0, zt + 0.035), 0, 0.006))      # a flap, hinged, propped up on one end
    return model.group(parts, (*at, 0), rot)


PROPS['counter'] = counter
