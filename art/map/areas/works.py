"""Props of the Cannery, the Cold Store and the Tally Office.

Kinds to build: vat, boiler, gutting_table, conveyor, seaming_press, fish_crates, tin_stack, scattered_tins, fish_spill,
floor_drain, chimney, cold_rack, hook_rail, ice_stack, compressor, condenser, frost_melt, tally_desk, ledger_shelf,
plan_chest.
How a builder looks is in areas/__init__.py. Look at yours with art/map/show.py works.
"""
import math  # noqa: F401

import numpy as np  # noqa: F401

from lib import fields, mats, model  # noqa: F401
from lib.mats import PAL, Surf  # noqa: F401
from lib.nodes import shade  # noqa: F401

PROPS = {}
