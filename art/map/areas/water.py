"""Props of the Eel Huts, the boats, the bridges, the Pump House, the Toll Arch, the Sluice Gate and the Eelman's Punt.

Kinds to build: eel_traps, smoke_box, smoke_rack, eel_tank, tar_pot, eel_skins, net_rack, hull_upturned, dinghy, punt,
eel_punt, anchor, pier_stump, ferry, wreck_ribs, bridge_rail, chain_fence, toll_arch, toll_booth, toll_boom,
sluice_gate, pump_engine, switchboard, strong_shelf, transformer, oil_leak.
How a builder looks is in areas/__init__.py. Look at yours with art/map/show.py water.
"""
import math  # noqa: F401

import numpy as np  # noqa: F401

from lib import fields, mats, model  # noqa: F401
from lib.mats import PAL, Surf  # noqa: F401
from lib.nodes import shade  # noqa: F401

PROPS = {}
