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


def band_levels(x, a, b):
    """Octave-band power (dB) of a stereo window, summed over the channels."""
    seg = x[:, int(a * SR):int(b * SR)]
    n = seg.shape[1]
    if n < 1024:
        return [-120.0] * len(BANDS)
    win = np.hanning(n)
    spec = sum(np.abs(np.fft.rfft(c * win)) ** 2 for c in seg) / (win ** 2).sum()
    f = np.fft.rfftfreq(n, 1 / SR)
    return [float(db(spec[(f >= lo) & (f < hi)].sum() / n)) for lo, hi in BANDS]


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
            le = band_levels(ev, lo, hi)
            lb = band_levels(bg, lo, hi)
            # the bands where the event has energy within 15 dB of its strongest
            top = max(le)
            margins = [le[i] - lb[i] for i in range(len(BANDS)) if le[i] > top - 15]
            seg_e = ev[:, int(lo * SR):int(hi * SR)]
            seg_b = bg[:, int(lo * SR):int(hi * SR)]
            whole = db((seg_e ** 2).sum(0).mean()) - db((seg_b ** 2).sum(0).mean())
            best = max(margins)
            verdict = "stands out" if best >= 6 else ("easy to miss" if best >= 3 else "MASKED")
            detail.append((name, e["label"], whole, best, verdict))
    print()
    print("| Scene | Event | Whole signal over background (dB) | Best octave band over background (dB) | Verdict |")
    print("|---|---|---|---|---|")
    for n, l, w, b, v in detail:
        print(f"| {n} | {l} | {w:+.1f} | {b:+.1f} | {v} |")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "art-build/audio-scenes")
