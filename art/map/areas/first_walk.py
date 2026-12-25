"""Props of the west road, the Chandlery and its yards, the main road and the Storm Drain: the first ten minutes of the game.

Kinds to build: signpost, milestone, telegraph_pole, bell_post, handcart, hay_cart, lorry, coach, road_barrier,
sandbags, tarp_stack, brazier, lantern, spar_stack, anchor_heap, drain_head, culvert_wing, drain_grating, fallen_block,
drift_wrack, tyre_pile, spilled_load, wire_down, buoy, chain_pile.
How a builder looks is in areas/__init__.py. Look at yours with art/map/show.py first_walk.
"""
import math  # noqa: F401

import numpy as np  # noqa: F401

from lib import fields, mats, model  # noqa: F401
from lib.mats import PAL, Surf  # noqa: F401
from lib.nodes import shade  # noqa: F401

PROPS = {}
