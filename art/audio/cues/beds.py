"""Beds: looping ambience, stereo, built periodic so the loop has no seam."""
import numpy as np

from ..lib import core, env, filt, loop, synth
from ..lib.core import n_
from . import cue

LOOP_S = 24.0


@cue("bed.wind.open", "bed.wind", variations=1)
def wind_open(rng, i):
    """Open estuary wind: steady low body, gusts that lift the mid and high bands together, thin whistles on the stronger ones."""
    x = synth.wind(rng, n_(LOOP_S), strength=0.7, whistle=0.9, gust_rate=0.1)
    return loop.circular(lambda a: filt.hp(a, 22, 2), x)
