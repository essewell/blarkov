"""Cue registry. A cue is a function (rng, variation_index) -> numpy array, registered with its name, group and variation count.

    @cue("gun.harrier.shot.near", "gun.shot", variations=4, ref_m=8)
    def harrier_near(rng, i): ...

Names are dotted, lower case, and never change once the engine uses them. Extra keyword arguments are stored in cues.json
untouched (ref_m: distance in tiles at which the file is at its recorded loudness; trim_db: baked-in offset from the group level).
"""
CUES = {}


def cue(name, group, variations=1, **meta):
    def deco(fn):
        if name in CUES:
            raise ValueError(f"duplicate cue {name}")
        CUES[name] = dict(fn=fn, group=group, variations=variations, meta=meta)
        return fn
    return deco


def load_all():
    from . import guns, steps, beds, rooms  # noqa: F401  (importing registers the cues)
    import importlib
    for m in ("voices", "foley", "ui", "place", "music"):  # people, things in hand, interface; a module that does not exist yet is skipped
        try:
            importlib.import_module(f"{__name__}.{m}")
        except ModuleNotFoundError as e:
            if e.name != f"{__name__}.{m}":
                raise
    return CUES
