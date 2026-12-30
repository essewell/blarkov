"""Instruments for the music: a bowed string (the waveguide in synth.bowed plus a body), a harmonium (free reeds on a bellows),
and struck metal (bell, plate, pipe) from modal banks. Every function returns a mono float array and uses only the rng it is given.

None of it is a recording. What makes it read as played rather than switched on is the irregularity: pitch that wanders and
scoops, bow speed that changes, bow changes inside long notes, reeds that speak late and flat, a bellows that sags, bell modes that
beat because no real bell is perfectly round.
"""
import numpy as np

from . import env, filt, synth
from .core import SR, n_, t_, white

NOTE = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}


def hz(name):
    """'D3' -> 146.83, 'Bb2', 'C#4'. A4 = 440 Hz, equal temperament."""
    if not isinstance(name, str):
        return float(name)                       # a frequency in Hz, for a plate that has to be tuned by its second mode
    p = NOTE[name[0]]
    i = 1
    while i < len(name) and name[i] in "#b":
        p += 1 if name[i] == "#" else -1
        i += 1
    octave = int(name[i:])
    return 440.0 * 2.0 ** ((p + 12 * (octave + 1) - 69) / 12.0)


def varispeed(x, ratio):
    """Read x at a changing speed (ratio 1 = unchanged, 1.0058 = 10 cents sharp). Output has len(ratio) samples."""
    pos = np.cumsum(ratio) - ratio[0]
    return np.interp(pos, np.arange(len(x)), x, right=0.0)


def _cents(c):
    return 2.0 ** (c / 1200.0)


# ---------------------------------------------------------------- bowed strings

_BODIES = {
    # (centre Hz, gain dB, Q): the air resonance and top plate of a cello, a bigger and duller box for the bass
    "cello": [(98, 5, 4), (190, 3, 5), (265, 5, 5), (410, 3, 6), (560, 3, 6), (800, -2, 3), (2300, 4, 2.5)],
    "bass": [(62, 6, 5), (105, 4, 5), (170, 5, 5), (260, 3, 6), (380, 2, 5), (1500, -4, 2)],
}


def _lock(x, f0, attack, total):
    """How much of the steady part is a clean harmonic series on f0 (1 = a pure periodic tone, 0 = noise), and the pitch the
    waveguide actually made, by autocorrelation."""
    seg = x[n_(min(attack + 0.3, total * 0.25)):n_(min(attack + 1.3, total * 0.9))]
    if len(seg) < 4096:
        return 1.0, f0
    seg = seg - seg.mean()
    sp = np.abs(np.fft.rfft(seg * np.hanning(len(seg)))) ** 2
    fr = np.fft.rfftfreq(len(seg), 1 / SR)
    harm = sum(sp[np.abs(fr - f0 * k) < f0 * 0.04].sum() for k in range(1, 6))
    ac = np.fft.irfft(np.abs(np.fft.rfft(seg, 2 * len(seg))) ** 2)[:len(seg)]
    lo, hi = int(SR / f0 * 0.9), int(SR / f0 * 1.1)
    k = lo + int(np.argmax(ac[lo:hi]))
    if 1 <= k < len(ac) - 1:
        a0, a1, a2 = ac[k - 1], ac[k], ac[k + 1]
        k = k + 0.5 * (a0 - a2) / (a0 - 2 * a1 + a2 + 1e-18)
    return float(harm / (sp.sum() + 1e-18)), float(SR / k)


def string_note(f0, dur, rng, vel=0.55, attack=0.3, release=0.6, vib_cents=0.0, vib_delay=0.8, vib_hz=5.0, body="cello",
                bow_changes=True, scoop=1.0, bright=1.0):
    """One bowed note, sounding for dur seconds and ringing off for release more. vel 0..1 sets bow speed and pressure and, with
    them, how bright and how scratchy it is. vib_cents is the depth of vibrato (0: none, a bass or a drone should have none)."""
    total = dur + release
    sr_int = 11025 if f0 < 200 else (22050 if f0 < 400 else 44100)       # enough samples in the string loop to tune it finely
    raw = None
    for attempt in range(8):
        cand = synth.bowed(f0, total, rng, pressure=0.16 + 0.24 * vel + 0.025 * attempt, speed=0.06 + 0.12 * vel,
                           swell=(max(attack, 0.02), max(release, 0.05)), sr_int=sr_int)
        lock, f_real = _lock(cand, f0, attack, total)
        if raw is None or lock > best:
            raw, best, f_meas = cand, lock, f_real
        if lock > 0.45:
            break
    n = len(raw)
    t = t_(n)
    cents = 6.0 * (env.smooth_random(rng, n, 0.6, 1.0, periodic=False) - 0.5)          # the left hand never holds a pitch still
    cents += 1200.0 * np.log2(f0 / f_meas)                                              # the waveguide's delays are whole samples: tune it
    cents += scoop * 14.0 * np.exp(-t / 0.07) * (0.6 + 0.8 * rng.random()) * -1.0        # bow catches a little flat, then settles
    if vib_cents > 0:
        ramp = np.clip((t - vib_delay) / 1.2, 0, 1)
        cents += vib_cents * ramp * np.sin(2 * np.pi * vib_hz * (1 + 0.06 * rng.standard_normal()) * t + rng.uniform(0, 6.28))
    y = varispeed(raw, _cents(cents))
    amp = np.ones(n)
    if bow_changes and dur > 4.5:
        for tc in np.arange(rng.uniform(2.6, 4.0), dur - 1.5, rng.uniform(3.4, 5.2)):
            amp *= 1.0 - 0.28 * np.exp(-((t - tc) / 0.09) ** 2)                          # the bow turns round: a dip and a rasp
            rasp = 0.05 * filt.bp(white(rng, n_(0.2)), f0 * 2, f0 * 12, 1) * np.hanning(n_(0.2))
            seg = y[n_(tc):n_(tc) + len(rasp)]
            seg += rasp[:len(seg)]
    y = y * amp
    y = filt.lp(y, (900 + 3800 * vel) * bright, 2)
    for f, g, q in _BODIES[body]:
        y = filt.peak_eq(y, f, g, q)
    y = filt.hp(y, max(20.0, f0 * 0.6), 2)
    return y / (np.abs(y).max() + 1e-12) * (0.25 + 0.75 * vel ** 1.3)


# ---------------------------------------------------------------- harmonium

def _reed_table(f, rng, size=4096):
    """One cycle of a free reed: a thin, buzzy spectrum (strong odd harmonics, a reedy hump near 1 kHz where the reed cell
    and the wooden pallet box speak), band-limited for the note so it never aliases."""
    kmax = max(2, int(SR * 0.42 / f))
    k = np.arange(1, kmax + 1)
    a = k ** -1.0 * (1.0 + 0.45 * (k % 2)) * (1.0 + 1.6 * np.exp(-((k * f - 900.0) / 420.0) ** 2))
    a *= np.exp(-(k * f / 5200.0) ** 2)
    a *= 1.0 + 0.12 * rng.standard_normal(len(k))
    ph = rng.uniform(0, 6.2832, len(k))
    x = np.arange(size) / size * 2 * np.pi
    tab = np.zeros(size)
    for kk, aa, pp in zip(k, a, ph):
        tab += aa * np.sin(kk * x + pp)
    return tab / (np.abs(tab).max() + 1e-12)


def _osc(table, f_inst):
    """Wavetable oscillator whose instantaneous frequency in Hz is the array f_inst."""
    ph = (np.cumsum(f_inst) / SR) % 1.0
    size = len(table)
    pos = ph * size
    i = pos.astype(int)
    fr = pos - i
    return table[i] * (1 - fr) + table[(i + 1) % size] * fr


def harmonium(freqs, dur, rng, vel=0.6, attack=0.18, release=0.28, ranks=(1.0, 0.5, 2.0), sag=0.0, stagger=0.03, celeste=1.5,
              pump_hz=0.28):
    """A chord on a reed organ. freqs are the pitches; each sounds on every rank (1.0 = as written, 0.5 an octave down, 2.0 up)
    with a second, slightly detuned reed (celeste: Hz of beating) so the chord shimmers. The bellows are pumped by a foot, so the
    pressure for the whole chord wobbles together; sag > 0 lets the pressure die away (pitch and level drop) over the note.
    stagger spreads the entries of the notes in the chord: two hands are never exactly together."""
    total = dur + release
    n = n_(total)
    t = t_(n)
    pump = 1.0 + 0.055 * np.sin(2 * np.pi * pump_hz * t + rng.uniform(0, 6.28)) + 0.03 * (env.smooth_random(rng, n, 0.9, 1.0, periodic=False) - 0.5)
    press = pump * (1.0 - sag * np.clip(t / max(total, 1e-3), 0, 1) ** 1.6)
    out = np.zeros(n)
    for fi, f in enumerate(freqs):
        delay = rng.uniform(0, stagger)
        low = 1.0 if f > 140 else 1.6
        a_t = attack * low * (0.8 + 0.5 * rng.random())
        tt = np.maximum(t - delay, 0)
        e_on = np.clip(tt / a_t, 0, 1) ** 1.5 * (t >= delay)
        e_off = np.where(t < dur, 1.0, np.exp(-(t - dur) / (release / 4.0)))
        e = e_on * e_off
        # a reed speaks flat and rises as the air catches it
        speak = 1.0 - 0.012 * np.exp(-tt / (0.05 + a_t * 0.5)) + 0.0008 * (np.minimum(1, tt / a_t) - 1)
        v = np.zeros(n)
        for rk in ranks:
            f_r = f * rk
            if f_r > 3000:
                continue
            for det in (0.0, celeste * (0.6 + 0.8 * rng.random())):
                inst = (f_r + det * rk) * speak * (1.0 + 0.0035 * (press - 1.0)) * (1 + 0.0003 * rng.standard_normal())
                v += _osc(_reed_table(f_r, rng), inst) * {0.5: 0.7, 1.0: 1.0, 2.0: 0.55}.get(rk, 0.8) * (1.0 if det == 0 else 0.7)
        out += v * e * press ** 1.5 * (0.7 + 0.6 * rng.random()) / np.sqrt(len(freqs))
    # the box: air in the bellows and wood speaking, the hiss of the leaky valves
    air = filt.bp(white(rng, n), 900, 3800, 1) * 0.018 * np.clip(t / 0.2, 0, 1) * np.where(t < dur, 1.0, np.exp(-(t - dur) / 0.1)) * press
    out = out + air * np.abs(out).max()
    thud = synth.modal(n_(0.12), [78 * (1 + 0.1 * rng.standard_normal()), 144], [1.0, 0.5], [0.025, 0.018]) * 0.06
    out[:len(thud)] += thud * np.abs(out).max() * vel
    tk = n_(dur)                                                           # keys come up: a soft tick of felt
    kt = synth.click(n_(0.02), rng, 3000, 0.002) * 0.03 * np.abs(out).max()
    seg = out[tk:tk + len(kt)]
    seg += kt[:len(seg)]
    for f, g, q in [(210, 3, 3), (520, 4, 3), (1100, 4, 2.5), (2700, -3, 2)]:
        out = filt.peak_eq(out, f, g, q)
    out = filt.lp(out, 4600, 2)
    return out / (np.abs(out).max() + 1e-12) * (0.2 + 0.8 * vel)


# ---------------------------------------------------------------- struck metal

BELL_RATIOS = [0.5, 1.0, 1.2, 1.5, 2.0, 2.5, 3.0, 4.0, 5.2, 6.4]       # hum, prime, minor tierce, quint, nominal, then the tuned upper partials
BELL_AMPS = [0.7, 1.0, 0.6, 0.5, 0.55, 0.12, 0.25, 0.14, 0.08, 0.05]


def bell(f0, dur, rng, vel=0.7, decay=6.0, hard=0.5, ratios=None):
    """A cast bell tuned so its prime is f0 and its tierce is a minor third above it: every bell is in a minor key. Each mode is
    two close frequencies (the bell is not quite round) so it beats and shimmers. decay is the 1/e time of the prime in seconds;
    higher modes die sooner. hard 0..1 is how hard the clapper or hammer is (more upper partials and a click)."""
    n = n_(dur)
    t = t_(n)
    out = np.zeros(n)
    rs = ratios or BELL_RATIOS
    for k, (r, a) in enumerate(zip(rs, BELL_AMPS)):
        f = f0 * r * (1 + 0.0015 * rng.standard_normal())
        if f > SR * 0.45:
            continue
        d = decay * (0.35 + 0.65 / (1 + 0.55 * k)) * (0.8 + 0.4 * rng.random())
        split = rng.uniform(0.15, 0.9) * (1 + 0.6 * r) ** 0.7
        a_k = a * (hard + (1 - hard) * 0.5 ** k) ** 0.6 * (1 + 0.2 * rng.standard_normal())
        out += a_k * np.exp(-t / d) * (np.sin(2 * np.pi * f * t + rng.uniform(0, 6.28)) + 0.8 * np.sin(2 * np.pi * (f + split) * t + rng.uniform(0, 6.28))) * 0.55
    m = n_(0.03)
    clack = white(rng, m) * np.exp(-np.arange(m) / (SR * (0.0015 + 0.002 * (1 - hard))))
    out[:m] += filt.bp(clack, 400, 2200 + 5500 * hard, 1) * (0.25 + 0.6 * hard)
    out *= np.minimum(1.0, t / 0.0012)
    return out / (np.abs(out).max() + 1e-12) * vel


def plate(f0, dur, rng, vel=0.7, decay=2.2, hard=0.6, count=34):
    """A sheet of steel struck: dense, irregular modes (a plate's modes are not harmonic at all) with decays that shorten with
    frequency; the low ones give weight, the cloud of upper ones the shimmer. Sounds like a sluice gate or a tank wall."""
    n = n_(dur)
    f, a = synth.inharmonic_modes(f0, count, 1.55, rng, 0.06)
    a = a * (0.3 + hard) ** (np.arange(count) * 0.07)
    d = decay * (0.3 + rng.random(count) * 0.7) * (f0 * 4.0 / np.maximum(f, f0)) ** 0.5
    out = synth.modal(n, f, a, d, rng, 0.002)
    m = n_(0.025)
    out[:m] += filt.bp(white(rng, m), 150, 1800 + 4000 * hard, 1) * np.exp(-np.arange(m) / (SR * 0.004)) * (0.3 + hard)
    out *= np.minimum(1.0, t_(n) / 0.0008)
    return out / (np.abs(out).max() + 1e-12) * vel


def pipe(f0, dur, rng, vel=0.7, decay=3.5, hard=0.8):
    """A steel bar or pipe: stiff-bar partials (1, 2.76, 5.40, 8.93, 13.3 times the base) ring for a long time."""
    n = n_(dur)
    ratios = np.array([1.0, 2.756, 5.404, 8.933, 13.34, 18.64])
    amps = np.array([1.0, 0.7, 0.45, 0.25, 0.12, 0.06]) * hard ** np.arange(6) ** 0.5
    d = decay * (1.0 / (1 + 0.9 * np.arange(6))) * (0.9 + 0.2 * rng.random(6))
    out = synth.modal(n, f0 * ratios * (1 + 0.001 * rng.standard_normal(6)), amps, d, rng, 0.0)
    m = n_(0.02)
    out[:m] += filt.hp(white(rng, m), 1200, 1) * np.exp(-np.arange(m) / (SR * 0.0025)) * (0.2 + 0.4 * hard)
    return out / (np.abs(out).max() + 1e-12) * vel


def wood_knock(f0, rng, vel=0.7):
    """A knock on a hollow timber: a couple of dull modes and a tap; for ticks in tense music."""
    n = n_(0.35)
    out = synth.modal(n, [f0, f0 * 2.4, f0 * 3.9], [1.0, 0.45, 0.25], [0.06, 0.035, 0.02], rng, 0.01)
    m = n_(0.012)
    out[:m] += filt.bp(white(rng, m), 400, 3000, 1) * np.exp(-np.arange(m) / (SR * 0.002)) * 0.5
    return out / (np.abs(out).max() + 1e-12) * vel
