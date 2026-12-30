"""Measure a sound and draw it. We cannot listen, so every claim about a sound is a number or a picture from here.

    python art/audio/check.py file.ogg [file2.ogg ...] [--png out_dir]
"""
import sys
from pathlib import Path

import numpy as np
from scipy import signal

from .core import SR, n_
from . import filt, loud

OCT = [125, 250, 500, 1000, 2000, 4000, 8000]


def _mono(x):
    return x if x.ndim == 1 else x.mean(0)


def centroid_over_time(x, edges_ms=(0, 5, 20, 80, 250, 700, 2000, 10000)):
    """Spectral centroid in Hz inside consecutive windows; None where the window is silent (-70 dB under the peak)."""
    m = _mono(x)
    peak_pow = np.max(np.abs(m)) ** 2 + 1e-18
    out = []
    for a, b in zip(edges_ms[:-1], edges_ms[1:]):
        s, e = n_(a / 1000), min(len(m), n_(b / 1000))
        if e - s < 64:
            continue
        seg = m[s:e] * np.hanning(e - s)
        if np.mean(m[s:e] ** 2) < peak_pow * 1e-7:
            out.append((a, b, None)); continue
        sp = np.abs(np.fft.rfft(seg, max(1024, 1 << int(np.ceil(np.log2(e - s)))))) ** 2
        f = np.fft.rfftfreq(max(1024, 1 << int(np.ceil(np.log2(e - s)))), 1 / SR)
        out.append((a, b, float((sp * f).sum() / (sp.sum() + 1e-18))))
    return out


def band_decay(x, drop_db=20.0):
    """Per octave band: milliseconds from the band's energy peak until it is drop_db lower (None: never falls that far)."""
    m = _mono(x)
    res = {}
    for fc in OCT:
        b = filt.bp(m, fc / 1.414, min(fc * 1.414, SR * 0.45), 2)
        e = np.convolve(b ** 2, np.ones(n_(0.004)) / n_(0.004), 'same')
        k = int(np.argmax(e))
        tail = 10 * np.log10(e[k:] / (e[k] + 1e-18) + 1e-18)
        idx = np.nonzero(tail < -drop_db)[0]
        res[fc] = float(idx[0] / SR * 1000) if len(idx) else None
    return res


def balance(x, t0_ms=0, t1_ms=60):
    """Energy per octave band inside a time window, in dB relative to the strongest band. Shows whether the sound is all
    thump or all hiss. (Reference for a close rifle shot: roughly flat 125 Hz to 2 kHz, falling about 6 dB per octave above.)"""
    m = _mono(x)[n_(t0_ms / 1000):n_(t1_ms / 1000)]
    e = {fc: float(np.sum(filt.bp(m, fc / 1.414, min(fc * 1.414, SR * 0.45), 2) ** 2)) for fc in [63] + OCT + [16000]}
    top = max(e.values()) + 1e-18
    return {fc: round(10 * np.log10(v / top + 1e-12), 1) for fc, v in e.items()}


def _attack_ms(env, pk):
    """Length of the final rise to the peak: from the last moment the 4-sample envelope was under 20% of the peak. Hammer
    clicks or other quiet precursors before the main event do not count; a gun crack should be well under 1 ms."""
    pi = int(np.argmax(env))
    below = np.nonzero(env[:pi + 1] < 0.2 * pk)[0]
    start = below[-1] if len(below) else 0
    return (pi - start) * 4 / SR * 1000


def measure(x):
    m = _mono(x)
    pk = float(np.abs(x).max())
    rms = float(np.sqrt(np.mean(x ** 2)))
    env = np.maximum.reduce([np.abs(m[i::4][:len(m) // 4]) for i in range(4)]) if len(m) >= 8 else np.abs(m)
    onset = int(np.argmax(env >= 0.01 * pk)) * 4  # -40 dB
    peak_i = int(np.argmax(np.abs(m)))
    first = m[:n_(0.1)]
    return {
        "dur_s": round(x.shape[-1] / SR, 3), "ch": 1 if x.ndim == 1 else 2,
        "peak_db": round(20 * np.log10(pk + 1e-12), 2), "tp_db": round(loud.true_peak_db(x), 2),
        "rms_db": round(20 * np.log10(rms + 1e-12), 2), "lufs": round(loud.lufs(x), 2),
        "crest_db": round(20 * np.log10(pk / (rms + 1e-12)), 1),
        "crest100_db": round(20 * np.log10(np.abs(first).max() / (np.sqrt(np.mean(first ** 2)) + 1e-12)), 1),
        "lead_ms": round(onset / SR * 1000, 2), "peak_at_ms": round(peak_i / SR * 1000, 2),
        "attack_ms": round(_attack_ms(env, pk), 2),
    }


def variation_spread(arrs):
    """How different the variations really are: mean over pairs of (1 - peak normalised cross-correlation within +-3 ms) and
    mean absolute log-spectrum difference in dB. A set of near copies shows ~0 and ~0."""
    ms = [_mono(a) for a in arrs]
    n = min(len(m) for m in ms)
    ms = [m[:n] for m in ms]
    cc, sd = [], []
    S = [signal.spectrogram(m, SR, nperseg=1024, noverlap=768)[2] for m in ms]
    for i in range(len(ms)):
        for j in range(i + 1, len(ms)):
            a, b = ms[i], ms[j]
            full = signal.fftconvolve(a, b[::-1], 'full')
            c0 = len(b) - 1
            w = full[c0 - n_(0.003):c0 + n_(0.003) + 1]
            cc.append(1.0 - float(np.abs(w).max() / (np.linalg.norm(a) * np.linalg.norm(b) + 1e-12)))
            la, lb = 10 * np.log10(S[i] + 1e-14), 10 * np.log10(S[j] + 1e-14)
            sd.append(float(np.mean(np.abs(la - lb))))
    return {"wave_diff": round(float(np.mean(cc)), 3), "spec_diff_db": round(float(np.mean(sd)), 2)}


_STOPS = [(0, (0, 0, 4)), (0.15, (40, 11, 84)), (0.35, (101, 21, 110)), (0.55, (200, 60, 70)), (0.75, (245, 125, 21)),
          (0.9, (250, 193, 39)), (1.0, (252, 255, 164))]


def _cmap(v):
    xs = [s[0] for s in _STOPS]
    return np.stack([np.interp(v, xs, [s[1][c] for s in _STOPS]) for c in range(3)], -1).astype(np.uint8)


def spectrogram_png(x, path, dyn_db=80.0, width=1100, nperseg=512, fmin=40.0, fmax=20000.0, title=""):
    """Waveform on top, log-frequency spectrogram below (colour = dB under the loudest point)."""
    from PIL import Image, ImageDraw
    m = _mono(x)
    dur = len(m) / SR
    hop = max(16, int(len(m) / width))
    f, t, S = signal.spectrogram(m, SR, nperseg=nperseg, noverlap=max(0, nperseg - hop), scaling='spectrum', mode='magnitude')
    H = 420
    fl = np.geomspace(fmin, fmax, H)
    idx = np.clip(np.searchsorted(f, fl), 0, len(f) - 1)
    Sd = 20 * np.log10(S[idx] + 1e-9)
    Sd = np.clip((Sd - (Sd.max() - dyn_db)) / dyn_db, 0, 1)[::-1]
    img = _cmap(Sd)
    img = np.array(Image.fromarray(img).resize((width, H), Image.BILINEAR))
    wave_h = 90
    wv = np.zeros((wave_h, width, 3), np.uint8)
    cols = np.array_split(m, width)
    pk = np.abs(m).max() + 1e-12
    for i, c in enumerate(cols):
        if len(c):
            a, b = int((0.5 - 0.48 * c.max() / pk) * wave_h), int((0.5 - 0.48 * c.min() / pk) * wave_h)
            wv[a:max(a + 1, b) + 1, i] = (120, 200, 230)
    wv[wave_h // 2, :] = np.maximum(wv[wave_h // 2, :], (40, 40, 40))
    canvas = np.concatenate([wv, img], 0)
    im = Image.fromarray(canvas)
    d = ImageDraw.Draw(im)
    for fr in (100, 1000, 10000):
        y = wave_h + H - 1 - int(np.log(fr / fmin) / np.log(fmax / fmin) * (H - 1))
        d.line([(0, y), (width, y)], fill=(90, 90, 90)); d.text((3, y - 11), f"{fr // 1000}k" if fr >= 1000 else str(fr), fill=(255, 255, 255))
    step = next(s for s in (0.05, 0.1, 0.2, 0.5, 1, 2, 5, 10) if dur / s <= 14)
    k = 0.0
    while k < dur:
        xx = int(k / dur * width)
        d.line([(xx, wave_h), (xx, wave_h + H)], fill=(70, 70, 70)); d.text((xx + 2, wave_h + H - 12), f"{k:g}s", fill=(255, 255, 255))
        k += step
    d.text((width - 300, 2), title, fill=(255, 255, 255))
    Path(path).parent.mkdir(parents=True, exist_ok=True)
    im.save(path)


def print_report(name, x):
    ms = measure(x)
    print(f"{name}: " + "  ".join(f"{k}={v}" for k, v in ms.items()))
    print("   centroid Hz by window ms: " + "  ".join(f"{a}-{b}:{'-' if c is None else int(c)}" for a, b, c in centroid_over_time(x)))
    print("   balance dB 0-60 ms: " + "  ".join(f"{k}:{v}" for k, v in balance(x).items()))
    print("   -20 dB time ms by octave: " + "  ".join(f"{k}:{'-' if v is None else int(v)}" for k, v in band_decay(x).items()))


def main(argv):
    from .io import read_audio
    out = Path("art-build/audio")
    crop = None
    files = []
    i = 0
    while i < len(argv):
        if argv[i] == "--png":
            out = Path(argv[i + 1]); i += 2
        elif argv[i] == "--crop":  # milliseconds, e.g. --crop 0,60 draws only that part
            crop = tuple(float(v) for v in argv[i + 1].split(",")); i += 2
        else:
            files.append(argv[i]); i += 1
    for fpath in files:
        x = read_audio(fpath)
        print_report(Path(fpath).name, x)
        xc = x if crop is None else x[..., n_(crop[0] / 1000):n_(crop[1] / 1000)]
        spectrogram_png(xc, out / (Path(fpath).stem + ("" if crop is None else "_crop") + ".png"), title=Path(fpath).name,
                        nperseg=512 if crop is None else (128 if crop[1] - crop[0] < 300 else 2048))
