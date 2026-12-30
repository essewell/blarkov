"""Prop builders by kind name, one file per part of the map, so people modelling at the same time never share a file.

A file `areas/<name>.py` defines builders and lists them:

    def bunk(at=(0, 0), rot=0, seed=0, variant=0, w=2.0, h=1.0, height=1.6, **_):
        rng = np.random.default_rng(seed)
        ...
        return model.group(parts, (*at, 0), rot)

    PROPS = {'bunk': bunk}

Units are metres. Build it round 0, 0 standing on z = 0, its length `w` along +x and its depth `h` along y; `rot` (degrees)
and `at` go to model.group. Take every random number from `seed`: a prop on a chunk border is built once for each chunk and
must come out the same, or the seam shows. `variant` is what the map asked for (0..5 unless the map code picks one).

builders() finds the files by itself. An area file may replace a builder from props.py, never one from another area file. A file that fails to import is reported and skipped, so a half-written file never stops
somebody else's bake; `bake.py --strict` refuses to finish while anything is missing.
"""
import importlib
import inspect
from pathlib import Path

import props

BROKEN = {}
_found = None


def builders():
    """{kind: function} from props.py and every area file."""
    global _found
    if _found is None:
        _found = dict(props.BUILDERS)
        for f in sorted(Path(__file__).parent.glob('[!_]*.py')):
            try:
                mine = importlib.import_module(f'areas.{f.stem}').PROPS
            except Exception as e:
                BROKEN[f.name] = repr(e)
                print(f'AREA {f.name} SKIPPED: {e!r}')
                continue
            twice = {k for k in _found.keys() & mine.keys() if _found[k] is not props.BUILDERS.get(k)}    # props.py may be bettered
            if twice:
                raise ValueError(f'{f.name} builds {sorted(twice)}, which another area file already does')
            _found.update(mine)
    return _found


def source(kind):
    """The file a kind is built in, so a chunk can tell when its props have changed."""
    fn = builders().get(kind)
    return Path(inspect.getsourcefile(fn)) if fn else None
