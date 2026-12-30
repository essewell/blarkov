"""Build sounds. Python is the project's private one (see art/README.md).

    python art/audio/build.py gun.harrier.*             # build the cues whose names match (fnmatch), update cues.json
    python art/audio/build.py --list                    # every registered cue and whether its files exist
    python art/audio/build.py gun.harrier.shot.* --png art-build/audio   # also draw spectrograms
    python art/audio/build.py --docs                    # rewrite the generated tables in docs/SOUND.md
    python art/audio/build.py --check                   # verify cues.json against the files on disk and the size budget

Output: app/src/main/assets/audio/<family>/<name>.ogg and app/src/main/assets/audio/cues.json.
"""
import contextlib
import fnmatch
import json
import os
import sys
import time
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from audio import groups  # noqa: E402
from audio.lib import check, core, io, loop, loud  # noqa: E402
from audio.cues import load_all  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets"
OUT = ASSETS / "audio"
BUDGET_MB = 25.0
TAIL_PAD = 512
WEAPON_ALIAS = {"w_p9": "tern", "w_kord": "adder", "w_rook": "rook", "w_vk74": "harrier", "w_kestrel": "kestrel",
                "w_boar": "boar", "w_strelok": "heron"}


def file_for(name, i, count):
    fam = name.split(".")[0]
    stem = name.replace(".", "_")
    return f"audio/{fam}/{stem}_{i}.ogg" if count > 1 else f"audio/{fam}/{stem}.ogg"


def load_manifest():
    p = OUT / "cues.json"
    if p.exists():
        for k in range(10):     # another builder may be replacing the file this instant
            try:
                return json.loads(p.read_text())
            except (json.JSONDecodeError, PermissionError, FileNotFoundError):
                time.sleep(0.15 * (k + 1))
        raise RuntimeError("cues.json stays unreadable; if it is damaged, restore it from git and rebuild")
    return {"version": 1, "sampleRate": core.SR, "cues": {}}


def save_manifest(m):
    m["version"] = 1
    m["sampleRate"] = core.SR
    m["groups"] = groups.as_json()
    m["weaponAlias"] = WEAPON_ALIAS
    m["cues"] = dict(sorted(m["cues"].items()))
    OUT.mkdir(parents=True, exist_ok=True)
    tmp = OUT / f"cues.json.{os.getpid()}.tmp"
    tmp.write_text(json.dumps(m, indent=1, sort_keys=False) + "\n")
    for k in range(10):         # write whole, then swap in: two builders can no longer interleave one file
        try:
            os.replace(tmp, OUT / "cues.json")
            return
        except PermissionError:
            time.sleep(0.15 * (k + 1))
    raise RuntimeError("could not replace cues.json")


@contextlib.contextmanager
def manifest_lock():
    """One builder at a time between reading the manifest and writing it back (a lock file, created exclusively)."""
    lock = OUT / "cues.json.lock"
    OUT.mkdir(parents=True, exist_ok=True)
    for k in range(200):
        try:
            fd = os.open(lock, os.O_CREAT | os.O_EXCL | os.O_WRONLY)
            break
        except FileExistsError:
            if time.time() - lock.stat().st_mtime > 30:     # a builder that died holding it
                lock.unlink(missing_ok=True)
            time.sleep(0.1)
    else:
        raise RuntimeError("cues.json.lock is held")
    try:
        yield
    finally:
        os.close(fd)
        lock.unlink(missing_ok=True)


def build_cue(name, spec, manifest, png_dir=None, verbose=True):
    gname = spec["group"]
    bus, prio, mx, (mode, level), q = groups.G[gname]
    meta = dict(spec["meta"])
    level = meta.pop("lufs", level) if mode == "lufs" else meta.pop("peak_db", level)
    trim = meta.pop("trim_db", 0.0)
    loops = gname in groups.LOOPS or meta.get("loop", False)
    files, arrs, stats = [], [], []
    for i in range(spec["variations"]):
        rng = core.rng_for(name, i)
        x = np.asarray(spec["fn"](rng, i), dtype=np.float64)
        if gname in groups.STEREO and x.ndim == 1:
            x = core.to_stereo(x, 1.0, rng)
        x = x - (x.mean(axis=-1, keepdims=True) if loops else 0) * 0  # DC is removed by the high-pass in the cue, not here
        y, gain, lim = loud.normalise(x, mode, level)
        y = y * core.db(trim)
        rel = file_for(name, i, spec["variations"])
        # The OGG decoder may return up to 128 samples more or fewer than were written, so the manifest states the true length
        # (`samples`) and the engine cuts to it. A loop is written with a little of its own continuation so it is never short.
        written = np.concatenate([y, y[..., :TAIL_PAD]], axis=-1) if loops else y
        size = io.write_ogg(ASSETS / rel, written, q)
        back = io.read_audio(ASSETS / rel)
        m = check.measure(y)
        m["bytes"] = size
        m["limited_db"] = round(lim, 2)
        m["samples"] = int(y.shape[-1])
        m["gain_db"] = round(float(gain + trim), 2)
        m["decode_samples_diff"] = int(back.shape[-1] - written.shape[-1])
        if back.shape[-1] < y.shape[-1] and loops:
            raise RuntimeError(f"{name}#{i}: decoded loop is shorter than its source")
        if loops:
            m["seam"] = loop.seam_report(back[..., :y.shape[-1]])
        files.append(rel); arrs.append(y); stats.append(m)
        if png_dir:
            check.spectrogram_png(y, Path(png_dir) / f"{name}_{i}.png", title=f"{name} #{i}")
    if verbose:
        print(f"== {name}  ({len(files)} file{'s' if len(files) > 1 else ''}, {sum(s['bytes'] for s in stats) / 1024:.0f} KB)")
        check.print_report(f"{name}#0", arrs[0])
        s0 = stats[0]
        print("   " + "  ".join(f"{k}={v}" for k, v in s0.items() if k in ("tp_db", "lufs", "limited_db", "decode_samples_diff", "seam")))
        if len(arrs) > 1:
            print("   variation spread:", check.variation_spread(arrs))
    entry = {"group": gname, "files": files, "loop": bool(loops), "channels": stats[0]["ch"],
             "samples": [s["samples"] for s in stats],
             "peakDb": round(float(np.mean([s["tp_db"] for s in stats])), 1), "lufs": round(float(np.mean([s["lufs"] for s in stats])), 1),
             "gainDb": round(float(np.mean([s["gain_db"] for s in stats])), 1)}
    entry.update(meta)
    manifest["cues"][name] = entry
    return sum(s["bytes"] for s in stats)


def total_mb(manifest):
    return sum((ASSETS / f).stat().st_size for c in manifest["cues"].values() for f in c["files"] if (ASSETS / f).exists()) / 1e6


def cmd_check():
    m = load_manifest()
    bad = 0
    for name, c in m["cues"].items():
        if c["group"] not in m["groups"]:
            print("unknown group", name, c["group"]); bad += 1
        for f in c["files"]:
            if not (ASSETS / f).exists():
                print("missing file", name, f); bad += 1
    mb = total_mb(m)
    print(f"{len(m['cues'])} cues, {sum(len(c['files']) for c in m['cues'].values())} files, {mb:.2f} MB of {BUDGET_MB:.0f} MB budget")
    if mb > BUDGET_MB:
        print("OVER BUDGET"); bad += 1
    sys.exit(1 if bad else 0)


def main(argv):
    png = None
    pats = []
    flags = set()
    i = 0
    while i < len(argv):
        a = argv[i]
        if a == "--png":
            png = argv[i + 1]; i += 2; continue
        if a.startswith("--"):
            flags.add(a)
        else:
            pats.append(a)
        i += 1
    cues = load_all()
    manifest = load_manifest()
    if "--check" in flags:
        cmd_check()
    if "--list" in flags:
        for n, s in cues.items():
            have = n in manifest["cues"]
            print(f"{'built  ' if have else 'not yet'} {n}  [{s['group']}] x{s['variations']}")
        return
    if "--docs" in flags:
        from audio import plan
        plan.write_docs(ROOT / "docs/SOUND.md", manifest, cues)
        return
    if not pats:
        print(__doc__); return
    todo = [n for n in cues if any(fnmatch.fnmatch(n, p) for p in pats)]
    if not todo:
        print("no cue matches", pats); sys.exit(2)
    total = 0
    for n in todo:
        total += build_cue(n, cues[n], manifest, png)
        # Several agents build into one worktree: merge into what is on disk now instead of overwriting it with a stale copy.
        with manifest_lock():
            fresh = load_manifest()
            fresh["cues"][n] = manifest["cues"][n]
            save_manifest(fresh)
        manifest = fresh
    print(f"built {len(todo)} cues, {total / 1024:.0f} KB; all cues now {total_mb(manifest):.2f} MB")


if __name__ == "__main__":
    main(sys.argv[1:])
