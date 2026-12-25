"""Props of both houses of the Seamen's Hostel and the yard between them.

Kinds to build: bunk, bed_single, locker, bedding_heap, floor_litter, strewn_papers, desk, med_cupboard, wash_trough,
bath_tub, broken_tiles, mess_table, stove, range, smashed_crockery, wash_copper, mangle, clothes_horse, linen_shelf,
privy, coal_bunker, coal_spill, bicycle_rack, water_butt, washing_line, garden_bed.
How a builder looks is in areas/__init__.py. Look at yours with art/map/show.py hostel.
"""
import math  # noqa: F401

import numpy as np  # noqa: F401

from lib import fields, mats, model  # noqa: F401
from lib.mats import PAL, Surf  # noqa: F401
from lib.nodes import shade  # noqa: F401

PROPS = {}
