"""Measure built cues from the files on disk (decoded through ffmpeg), so a change can be judged by numbers.

    python art/audio/measure.py "gun.*.shot.near"            # one line per cue: peak, attack, L50, L400, centroid, share below 200 Hz and above 4 kHz
    python art/audio/measure.py "step.*" --spread            # add how far apart the variations are (L50 range)

L50 is the loudest 50 ms in K-weighted LUFS, L400 the loudest 400 ms: what a listener hears as loudness of a short sound.
"""
import fnmatch
import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from audio.lib import io, loud  # noqa: E402
from audio.lib.core import SR  # noqa: E402

ASSETS = Path(__file__).resolve().parents[2] / "app/src/main/assets"


def db(x):
    return 10 * np.log10(x + 1e-12)


def window_lufs(x, sec):
    y = loud._k_weight(x if x.ndim == 1 else x)
    p = (y ** 2) if y.ndim == 1 else (y ** 2).sum(0)
    w = max(1, int(sec * SR))
    c = np.concatenate([[0.0], np.cumsum(np.pad(p, (0, w)))])
    return float(db(((c[w:] - c[:-w]) / w).max()) - 0.691)


def stats(x):
    m = x if x.ndim == 1 else x.mean(0)
    pk = float(20 * np.log10(np.abs(m).max() + 1e-12))
    env = np.sqrt(np.convolve(m ** 2, np.ones(44) / 44, "same"))
    k = int(env.argmax()); e = env[:k + 1]
    a = int(np.where(e >= 0.9 * env[k])[0][0]); b = np.where(e[:a + 1] <= 0.1 * env[k])[0]
    att = (a - (int(b[-1]) if len(b) else 0)) / 44.1
    P = np.abs(np.fft.rfft(m)) ** 2; f = np.fft.rfftfreq(len(m), 1 / SR); T = P.sum() + 1e-18
    return dict(peak=pk, att=att, l50=window_lufs(x, 0.05), l400=window_lufs(x, 0.4), cen=float((P * f).sum() / T),
                lo=float(100 * P[f < 200].sum() / T), hi=float(100 * P[f > 4000].sum() / T), len=len(m) / SR)


def measure_cue(name, c):
    r = [stats(io.read_audio(ASSETS / f)[:, :n] if c["channels"] == 2 else io.read_audio(ASSETS / f)[:n]) for f, n in zip(c["files"], c["samples"])]
    out = {k: float(np.mean([q[k] for q in r])) for k in r[0]}
    out["spread"] = float(np.ptp([q["l50"] for q in r]))
    return out


def main(argv):
    pats = [a for a in argv if not a.startswith("--")] or ["*"]
    m = json.loads((ASSETS / "audio/cues.json").read_text())["cues"]
    print("%-34s %6s %5s %6s %6s %6s %4s %4s %5s" % ("cue", "peak", "att", "L50", "L400", "cen", "lo%", "hi%", "sprd"))
    for n, c in m.items():
        if any(fnmatch.fnmatch(n, p) for p in pats):
            s = measure_cue(n, c)
            print("%-34s %6.1f %5.1f %6.1f %6.1f %6.0f %4.0f %4.0f %5.1f" % (n, s["peak"], s["att"], s["l50"], s["l400"], s["cen"], s["lo"], s["hi"], s["spread"]))


if __name__ == "__main__":
    main(sys.argv[1:])
