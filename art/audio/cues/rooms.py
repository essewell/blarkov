"""Impulse responses for the engine's reverb bus. Wet only: the direct impulse is removed, so the engine mixes the dry sound
itself and sends a copy of it to a convolver loaded with one of these. rt60 (seconds) is for the low and mid bands, for the
engine's choice of tail cut-off and for docs."""
from ..lib import room
from . import cue

RT60 = {"estuary": (1.4, 0.8), "street": (1.5, 1.1), "brick": (1.15, 0.95), "tin": (1.7, 2.0), "timber": (0.5, 0.38),
        "stairwell": (2.0, 1.7)}


def _register():
    for kind, rt in RT60.items():
        def fn(rng, i, kind=kind):
            ir = room.make_ir(kind, rng, stereo=True)
            ir[:, :8] = 0.0
            return ir
        cue(f"ir.{kind}", "ir", variations=1, rt60_low=rt[0], rt60_mid=rt[1])(fn)


_register()
