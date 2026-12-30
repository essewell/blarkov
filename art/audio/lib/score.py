"""A small score player: events (who plays what, when, how hard) rendered through the instruments into stereo buses, humanised,
folded so a loop has no seam, and put in a room.

An event is a dict: {"inst": "cello" | "bass" | "reed" | "bell" | "plate" | "pipe" | "knock", "t": seconds, "p": pitch name or list of
names, "dur": seconds, "d": dynamics 0..1, plus instrument options}. Score builders (cues/music.py) make lists of events with
Clock helpers; render() turns them into audio. The same list gives the pitch content for the key test, so the harmony in the code
is the harmony in the file.
"""
import numpy as np

from . import filt, instr, room
from .core import SR, n_, rng_for

DYN_RANGE_DB = 18.0          # from d = 0 to d = 1


class Clock:
    def __init__(self, bpm, beats_per_bar=4):
        self.beat = 60.0 / bpm
        self.bpb = beats_per_bar
        self.bar = self.beat * beats_per_bar

    def t(self, bar, beat=0.0):
        """Seconds at bar number (1-based) and beat within it."""
        return ((bar - 1) * self.bpb + beat) * self.beat

    def beats(self, b):
        return b * self.beat


def _pan(x, pan):
    l, r = np.sqrt(0.5 * (1 - pan)), np.sqrt(0.5 * (1 + pan))
    out = np.stack([x * l, x * r])
    d = int(abs(pan) * 0.0004 * SR)                     # the far ear hears it a little later
    if d:
        far = 0 if pan > 0 else 1
        out[far] = np.concatenate([np.zeros(d), out[far][:-d]])
    return out


class Piece:
    """Buses 'str', 'reed', 'metal' as stereo arrays of length+tail samples. loop=True folds the tail onto the start."""

    def __init__(self, length_s, loop, tail_s):
        self.L = n_(length_s)
        self.n = self.L + n_(tail_s)
        self.loop = loop
        self.bus = {k: np.zeros((2, self.n)) for k in ("str", "reed", "metal")}

    def put(self, bus, x, t, pan=0.0, gain=1.0):
        i = n_(max(t, 0.0))
        if i >= self.n:
            return
        y = _pan(x, pan) * gain
        end = min(self.n, i + y.shape[1])
        y = y[:, :end - i]
        if i + x.shape[0] > self.n:                      # cut by the end of the buffer: fade so it does not click
            m = min(y.shape[1], n_(0.4))
            y[:, -m:] *= np.linspace(1, 0, m) ** 2
        self.bus[bus][:, i:end] += y

    def fold(self, x):
        if self.loop:
            tail = x[:, self.L:]
            x = x[:, :self.L].copy()
            x[:, :tail.shape[1]] += tail
            return x
        return x


def music_ir(kind, rng, rts=None, wet_energy=0.0, pre_ms=18.0):
    """A room for music: the synthesized room of that kind (early reflections and its own tail) plus, if rts is given, a longer and
    softer diffuse tail behind it, with a pre-delay. Wet only (direct impulse removed). Returns (2, n)."""
    ir = room.make_ir(kind, rng, stereo=True)
    ir[:, :8] = 0.0
    if rts:
        n = n_(max(rts) * 1.1)
        extra = np.stack([room._tail(rng, n, rts, wet_energy) for _ in range(2)])
        extra *= np.minimum(1, np.arange(n) / (0.08 * SR))
        pre = n_(pre_ms / 1000)
        extra = np.concatenate([np.zeros((2, pre)), extra], axis=1)
        m = max(ir.shape[1], extra.shape[1])
        out = np.zeros((2, m))
        out[:, :ir.shape[1]] += ir
        out[:, :extra.shape[1]] += extra
        ir = out
    return ir


def reverb(x, ir, circular):
    """Stereo in, stereo out. circular: the reverb wraps round the end of the loop (FFT convolution on exactly the loop length)."""
    n = x.shape[1]
    if circular:
        ir = ir[:, :n]
        m = n
        X = np.fft.rfft(x, m, axis=1)
        H = np.fft.rfft(ir, m, axis=1)
        return np.stack([np.fft.irfft(X[0] * H[0] + X[1] * H[1] * 0.35, m), np.fft.irfft(X[1] * H[1] + X[0] * H[0] * 0.35, m)])
    from scipy import signal
    l = signal.fftconvolve(x[0], ir[0])[:n] + 0.35 * signal.fftconvolve(x[1], ir[0])[:n]
    r = signal.fftconvolve(x[1], ir[1])[:n] + 0.35 * signal.fftconvolve(x[0], ir[1])[:n]
    return np.stack([l, r])


def _gain(d):
    return 10 ** (-DYN_RANGE_DB * (1.0 - d) / 20.0)


def play(piece, events, name, jitter=1.0):
    """Render every event into the piece's buses. jitter scales the human timing error (1 = a careful player)."""
    for k, e in enumerate(events):
        rng = rng_for(name, 1000 + k)
        inst = e["inst"]
        d = e.get("d", 0.5)
        pan = e.get("pan", {"cello": -0.22, "bass": 0.0, "reed": 0.28, "bell": -0.1, "plate": 0.12, "pipe": 0.35, "knock": -0.3}[inst])
        sig = {"cello": 0.035, "bass": 0.05, "reed": 0.03, "bell": 0.012, "plate": 0.01, "pipe": 0.01, "knock": 0.008}[inst] * jitter
        t = e["t"] + sig * rng.standard_normal()
        dur = e.get("dur", 1.0) * (1.0 + 0.03 * jitter * rng.standard_normal())
        opts = {kk: v for kk, v in e.items() if kk not in ("inst", "t", "p", "dur", "d", "pan", "gain", "send")}
        g = e.get("gain", 1.0) * (0.6 if inst == "bass" else 1.0)     # the drone is felt more than heard
        if inst in ("cello", "bass"):
            f0 = instr.hz(e["p"])
            x = instr.string_note(f0, dur, rng, vel=opts.pop("vel", 0.2 + 0.7 * d), body="bass" if inst == "bass" else "cello",
                                  **{kk: v for kk, v in opts.items() if kk in ("attack", "release", "vib_cents", "vib_delay", "vib_hz", "bow_changes", "scoop", "bright")})
            piece.put("str", x, t, pan, g * _gain(d))
        elif inst == "reed":
            ps = e["p"] if isinstance(e["p"], (list, tuple)) else [e["p"]]
            x = instr.harmonium([instr.hz(p) for p in ps], dur, rng, vel=opts.pop("vel", 0.25 + 0.6 * d),
                                **{kk: v for kk, v in opts.items() if kk in ("attack", "release", "ranks", "sag", "stagger", "celeste", "pump_hz")})
            piece.put("reed", x, t, pan, g * _gain(d))
        elif inst == "bell":
            x = instr.bell(instr.hz(e["p"]), dur, rng, vel=0.4 + 0.6 * d, decay=opts.get("decay", 6.0), hard=opts.get("hard", 0.3 + 0.5 * d))
            piece.put("metal", x, t, pan, g * _gain(d))
        elif inst == "plate":
            x = instr.plate(instr.hz(e["p"]), dur, rng, vel=0.4 + 0.6 * d, decay=opts.get("decay", 2.2), hard=opts.get("hard", 0.3 + 0.5 * d))
            piece.put("metal", x, t, pan, g * _gain(d))
        elif inst == "pipe":
            x = instr.pipe(instr.hz(e["p"]), dur, rng, vel=0.4 + 0.6 * d, decay=opts.get("decay", 3.5), hard=opts.get("hard", 0.5 + 0.4 * d))
            piece.put("metal", x, t, pan, g * _gain(d))
        elif inst == "knock":
            x = instr.wood_knock(instr.hz(e["p"]), rng, vel=0.4 + 0.6 * d)
            piece.put("metal", x, t, pan, g * _gain(d))
        else:
            raise ValueError(inst)


def mix(piece, sends, dry_db=0.0):
    """sends: {bus: (ir, wet_db, dry_db)}. Folds loops, convolves each bus with its room and sums. Returns stereo (2, L or n)."""
    out = None
    for bus, (ir, wet_db, d_db) in sends.items():
        x = piece.fold(piece.bus[bus])
        wet = reverb(x, ir, piece.loop)
        y = x * 10 ** (d_db / 20.0) + wet * 10 ** (wet_db / 20.0)
        out = y if out is None else out + y
    return out


def pitch_classes(events):
    """Duration x dynamics weighted pitch-class histogram of the score (12 values, C = 0), from the events themselves."""
    h = np.zeros(12)
    for e in events:
        if e["inst"] in ("knock",):
            continue
        ps = e["p"] if isinstance(e["p"], (list, tuple)) else [e["p"]]
        for p in ps:
            pc = int(round(12 * np.log2(instr.hz(p) / 440.0) + 9)) % 12
            h[pc] += e.get("dur", 1.0) * (0.3 + e.get("d", 0.5))
    return h / (h.sum() + 1e-12)


def chroma_of_audio(x, lo=60.0, hi=2000.0):
    """Pitch-class energy of an audio signal (mono or stereo), 12 values with C = 0, from long FFT frames."""
    m = x if x.ndim == 1 else x.mean(0)
    h = np.zeros(12)
    N = 1 << 16
    win = np.hanning(N)
    f = np.fft.rfftfreq(N, 1 / SR)
    sel = (f >= lo) & (f <= hi)
    pcs = (np.round(12 * np.log2(f[sel] / 440.0) + 9).astype(int)) % 12
    for s in range(0, max(1, len(m) - N), N // 2):
        seg = m[s:s + N]
        if len(seg) < N:
            break
        sp = np.abs(np.fft.rfft(seg * win)) ** 2
        np.add.at(h, pcs, sp[sel])
    return h / (h.sum() + 1e-18)
