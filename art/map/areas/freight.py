"""Props of the Freight Quay, the railway and the Gantry Stair.

Kinds to build: freight_box, crate, quay_crane, gantry_beam, gantry_stair, gantry_leg, wagon, rail_track, buffer_stop,
sleeper_stack, signal_post, cable_spool, pallet_stack, pipe_stack, oil_tank, barrel_rack, water_tower.
How a builder looks is in areas/__init__.py. Look at yours with art/map/show.py freight.
"""
import math  # noqa: F401

import numpy as np  # noqa: F401

from lib import fields, mats, model  # noqa: F401
from lib.mats import PAL, Surf  # noqa: F401
from lib.nodes import shade  # noqa: F401

PROPS = {}
