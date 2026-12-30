"""Measures the raid scenes that SoundRenderTest renders (gradlew testDebugUnitTest -Pblarkov.soundRender=art-build/audio-scenes).

    python art/audio/scene_report.py art-build/audio-scenes

Per scene: loudness (integrated, loudest 3 s), true peak, clipped samples, voices stolen. Per event: how far it stands out of the
background it has to be heard over, from the "events" and "bg" renders (events alone, beds + music + gulls alone) inside the
event's own window: in the whole signal and in the octave band where the event is strongest. A sound that is not 6 dB over the
background in its strongest band is easy to miss; under 3 dB it is masked.
"""
import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from audio.lib import loud  # noqa: E402

SR = 44100
BANDS = [(125, 250), (250, 500), (500, 1000), (1000, 2000), (2000, 4000), (4000, 8000)]


def read_wav(path):
    d = np.frombuffer(Path(path).read_bytes()[44:], dtype="<i2").astype(np.float64) / 32768.0
    return d.reshape(-1, 2).T


def db(x):
    return 10 * np.log10(x + 1e-12)


def band_frames(x, a, b):
    """Octave-band power (dB) of each 46 ms frame of a stereo window, summed over the channels: shape (frames, bands)."""
    seg = x[:, int(a * SR):int(b * SR)]
    n, hop = 2048, 1024
    win = np.hanning(n)
    f = np.fft.rfftfreq(n, 1 / SR)
    masks = [(f >= lo) & (f < hi) for lo, hi in BANDS]
    rows = []
    for s0 in range(0, max(1, seg.shape[1] - n + 1), hop):
        fr = seg[:, s0:s0 + n]
        if fr.shape[1] < n:
            break
        spec = sum(np.abs(np.fft.rfft(c * win)) ** 2 for c in fr) / (win ** 2).sum()
        rows.append([db(spec[m].sum() / n) for m in masks])
    return np.array(rows) if rows else np.full((1, len(BANDS)), -120.0)


def short_term_max(x, sec=3.0):
    y = loud._k_weight(x)
    p = (y ** 2).sum(0)
    w = int(sec * SR)
    c = np.concatenate([[0.0], np.cumsum(p)])
    return float(db(((c[w:] - c[:-w]) / w).max()) - 0.691)


def main(folder):
    folder = Path(folder)
    print("| Scene | Integrated LUFS | Loudest 3 s | Peak dBFS | Clipped | Stolen | Dropped | Most voices |")
    print("|---|---|---|---|---|---|---|---|")
    detail = []
    for js in sorted(folder.glob("*.json")):
        meta = json.loads(js.read_text())
        name = meta["scene"]
        full, bg, ev = (read_wav(folder / f"{name}.{t}.wav") for t in ("full", "bg", "events"))
        pk = 20 * np.log10(np.abs(full).max() + 1e-12)
        print(f"| {name} | {loud.lufs(full):.1f} | {short_term_max(full):.1f} | {pk:.1f} | {meta['clipped']} | {meta['stolen']} | {meta['dropped']} | {meta['maxVoices']} |")
        if meta["skipped"]:
            print(f"|  | not decoded: {', '.join(meta['skipped'])} | | | | | | |")
        for e in meta["events"]:
            lo, hi = e["from"], e["to"]
            fe = band_frames(ev, lo, hi)
            fb = band_frames(bg, lo, hi)
            # the event at its loudest frame against the background's average, band by band, for the bands the event really uses
            le = fe.max(0)
            lb = db(np.mean(10 ** (fb / 10), axis=0))
            top = le.max()
            margins = [le[i] - lb[i] for i in range(len(BANDS)) if le[i] > top - 15]
            whole = 10 * np.log10((10 ** (fe / 10)).sum(1).max() + 1e-12) - 10 * np.log10((10 ** (fb / 10)).sum(1).mean() + 1e-12)
            best = max(margins)
            verdict = "stands out" if best >= 6 else ("easy to miss" if best >= 3 else "MASKED")
            detail.append((name, e["label"], whole, best, verdict))
    print()
    print("| Scene | Event | Loudest frame over background average (dB) | Best octave band over background (dB) | Verdict |")
    print("|---|---|---|---|---|")
    for n, l, w, b, v in detail:
        print(f"| {n} | {l} | {w:+.1f} | {b:+.1f} | {v} |")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "art-build/audio-scenes")
