"""The place itself: wind in three kinds of street, water against piles and shingle, rain by surface and roof, room tone, mains
hum, a bell buoy, and the one-shots that come and go on top (gulls, rope, chain, a gun far off, a ripple of firing from the
creek, the power coming on).

Beds are stereo loops built periodic: noise is shaped in the frequency domain (so it repeats exactly), slow controls are
periodic, events are added with wrap-around, and every filter is run round the circle (loop.circular). Every random choice
comes from the rng given, so a build is repeatable. Levels are by LUFS per group; the engine's mood table (art/audio/moods.py)
sets how much of each is heard.
"""
import numpy as np

from ..lib import core, env, filt, instr, loop, room, synth
from ..lib.core import SR, n_, t_, white
from ..lib.score import music_ir, reverb
from . import cue
from .guns import GUNS, dry_shot

LOOP = 20.0


# ----------------------------------------------------------------------------------------------- helpers

def wrap_add(dst, src, at_sec, gain=1.0):
    """Add src into dst at at_sec, running off the end back onto the start, so events never leave a hole at the loop seam."""
    n = dst.shape[-1]
    m = min(src.shape[-1], n)
    i = n_(at_sec) % n
    first = min(m, n - i)
    dst[..., i:i + first] += src[..., :first] * gain
    if first < m:
        dst[..., :m - first] += src[..., first:m] * gain


def pan_gains(pan):
    return np.sqrt(0.5 * (1 - pan)), np.sqrt(0.5 * (1 + pan))


def to_pair(x, pan):
    l, r = pan_gains(pan)
    return np.stack([x * l, x * r])


def circ(fn, x):
    return loop.circular(fn, x)


def stereo_noise(rng, n, gain_fn, corr=0.3):
    """Two periodic noises of one spectrum, correlated by corr."""
    common = core.shaped_noise(rng, n, gain_fn)
    a, b = core.shaped_noise(rng, n, gain_fn), core.shaped_noise(rng, n, gain_fn)
    k = np.sqrt(max(corr, 0.0))
    return np.stack([k * common + np.sqrt(1 - corr) * a, k * common + np.sqrt(1 - corr) * b])


def thin_lows(x):
    """A phone speaker plays nothing under about 200 Hz, so a bed that keeps most of its energy there only muddies what it can play."""
    return circ(lambda a: filt.low_shelf(filt.hp(a, 90, 2), 200, -6.0), x)


def band_gain(lo, hi, slope=3.0):
    return lambda f: (1.0 / (1.0 + (lo / f) ** slope)) * (1.0 / (1.0 + (f / hi) ** slope))


def slow(rng, n, rate, depth=1.0):
    """A periodic control wandering round 0.5 (0..1), changing over about 1/rate seconds."""
    return env.smooth_random(rng, n, rate, depth)


def squeak(rng, dur, f_res=600.0, r0=60.0, r1=140.0, q=18.0, swell=0.5):
    """Stick and slip: one rope on wood, one door on its hinge. A train of impulses whose rate slides from r0 to r1 Hz, each
    exciting a resonance at f_res, shaped by a slow swell. Irregular, so it grates rather than whistles."""
    n = n_(dur)
    t = np.linspace(0, 1, n)
    rate = r0 + (r1 - r0) * (t + 0.15 * np.sin(2 * np.pi * rng.uniform(0.8, 2.0) * t))
    phase = np.cumsum(rate) / SR
    idx = np.nonzero(np.diff(np.floor(phase)) > 0)[0]
    imp = np.zeros(n)
    imp[idx] = 1.0 + 0.35 * rng.standard_normal(len(idx))
    y = filt.resonator(imp, f_res, q) + 0.5 * filt.resonator(imp, f_res * 1.52, q * 0.7)
    y = filt.lp(y, 2600.0, 2)
    sw = np.sin(np.pi * np.clip(t / max(swell, 1e-3), 0, 1) * 0.5) ** 2 * np.sin(np.pi * t) ** 0.7
    rasp = filt.bp(white(rng, n), f_res * 0.7, f_res * 3.0, 1) * 0.04
    return (y + rasp) * sw / (np.abs(y).max() + 1e-12)


def ping(rng, dur, f, level=1.0, decay=0.03):
    n = n_(dur)
    return level * np.exp(-t_(n) / decay) * np.sin(2 * np.pi * f * t_(n)) * np.minimum(1, t_(n) / 0.0008)


def drop(rng, f=None, level=1.0, big=False):
    """A falling drop landing in water: a click and then the air bubble it carries down, ringing at 3.26 / r and climbing."""
    r = rng.uniform(0.0025, 0.005) if big else rng.uniform(0.0011, 0.0029)
    f = f or 3.26 / r
    m = n_(min(0.18, 160.0 / f))
    t = np.arange(m) / SR
    fr = f * (1 + 0.45 * t * f / 18.0)
    b = np.exp(-t * (f / 30.0 + 18)) * np.sin(2 * np.pi * np.cumsum(fr) / SR) * np.minimum(1, t / 0.0004)
    c = filt.hp(white(rng, m), 1800, 1) * np.exp(-t / 0.0008) * 0.25
    return level * (b + c)


# ----------------------------------------------------------------------------------------------- wind

@cue("bed.wind.street", "bed.wind", variations=1, seconds=LOOP)
def wind_street(rng, i):
    """Wind between buildings: stronger gusts than the open shore, the street's own pipes at about 190 and 520 Hz ringing in them,
    and loose sheet-metal rattling at the strong ones."""
    n = n_(LOOP)
    x = synth.wind(rng, n, strength=0.72, whistle=0.55, gust_rate=0.14)
    x = circ(lambda a: filt.peak_eq(filt.peak_eq(a, 190, 6, 3), 520, 5, 4), x)
    g = env.gust(rng, n, 0.14, 1.8)
    rat = np.zeros((2, n))
    for _ in range(rng.integers(5, 8)):
        c = int(rng.choice(np.argsort(g)[-n // 5:]))      # somewhere in the strongest fifth of the gusts
        pan = rng.uniform(-0.7, 0.7)
        t0 = c / SR
        for k in range(rng.integers(5, 13)):
            hit = synth.strike(n_(0.12), 600, 3800, rng, 8, 0.03)
            wrap_add(rat, to_pair(hit, pan), t0 + 0.03 * k * (1 + 0.5 * rng.random()) + 0.012 * k ** 1.4, 0.16 * 0.82 ** k * (0.6 + 0.8 * g[c]))
    return x + rat * np.abs(x).max()


@cue("bed.wind.fret", "bed.wind", variations=1, seconds=LOOP)
def wind_fret(rng, i):
    """Sea mist: the air is nearly still, what moves is slow and soft, the mist has soaked up everything above a kilohertz, and
    water drips from the rigging now and then."""
    n = n_(LOOP)
    x = synth.wind(rng, n, strength=0.28, whistle=0.0, gust_rate=0.06)
    x = circ(lambda a: filt.lp(a, 1100, 2), x)
    peak = np.abs(x).max()
    rain = np.zeros((2, n))
    for _ in range(rng.poisson(0.35 * LOOP)):
        f = rng.uniform(650, 1700)
        wrap_add(rain, to_pair(ping(rng, 0.25, f, 1.0, rng.uniform(0.014, 0.04)), rng.uniform(-0.8, 0.8)), rng.uniform(0, LOOP), 0.11 * peak * rng.uniform(0.4, 1.0))
    return x + rain


@cue("bed.wind.indoor", "bed.wind", variations=1, seconds=LOOP)
def wind_indoor(rng, i):
    """The wind as heard from inside: only the lows come through the walls, a draught whistles thinly in a gap under the door in
    the strong gusts, and the building takes the load with a creak or two."""
    n = n_(LOOP)
    x = synth.wind(rng, n, strength=0.55, whistle=0.0, gust_rate=0.1)
    x = circ(lambda a: filt.lp(a, 380, 2), x)
    g = env.gust(rng, n, 0.1, 1.8)
    peak = np.abs(x).max()
    for fw, pan, lvl in ((760, -0.3, 0.05), (1210, 0.4, 0.03)):
        src = core.band_noise(rng, n, fw * 0.7, fw * 1.4, 4.0)
        f = np.fft.rfftfreq(n, 1 / SR)
        peaky = np.fft.irfft(np.fft.rfft(src) / (1.0 + ((f - fw) / (fw / 60)) ** 2), n)
        peaky /= np.std(peaky) + 1e-12
        gate = np.clip((g - 0.4) * 2.5, 0, 1) ** 2
        x = x + to_pair(peaky * gate, pan) * lvl * peak
    for _ in range(rng.integers(2, 4)):
        wrap_add(x, to_pair(squeak(rng, rng.uniform(0.5, 1.1), rng.uniform(150, 380), 45, 95, 16), rng.uniform(-0.8, 0.8)), rng.uniform(0, LOOP - 1.5), 0.07 * peak)
    return thin_lows(x)


# ----------------------------------------------------------------------------------------------- water

def _slap(rng, hard):
    """A wave hitting a timber pile: the pile's dull knock, the splash, a handful of bubbles carried down, and a hollow boom
    from the inside of the structure on the strong ones."""
    n = n_(0.5)
    f = rng.uniform(95, 230)
    out = synth.modal(n, [f, f * 2.3, f * 3.4], [1.0, 0.45, 0.2], [0.07 + 0.05 * hard, 0.04, 0.03], rng, 0.01) * 0.9
    sp = filt.bp(white(rng, n), 500, 3500 + 2500 * hard, 1) * np.exp(-t_(n) / (0.04 + 0.05 * hard)) * np.minimum(1, t_(n) / 0.004)
    out += sp * 0.7
    out += synth.bubbles(rng, n, 30 + 40 * hard, 0.0012, 0.005, 0.35) * np.exp(-t_(n) / 0.25)
    if hard > 0.6:
        out += synth.modal(n, [rng.uniform(62, 95)], [0.7], [0.35]) * (hard - 0.5)
    return out * (0.25 + 0.75 * hard)


@cue("bed.water.piles", "bed.water", variations=1, seconds=LOOP)
def water_piles(rng, i):
    """Swell working against old timber piles: a wash that rises and falls on a six-second breath, and on each rise a run of
    slaps of different sizes against the wood, with bubbles gurgling out from between them."""
    n = n_(LOOP)
    sw = slow(rng, n, 0.16, 1.0) ** 2.2
    wash = stereo_noise(rng, n, band_gain(70, 1400, 2.0), 0.25) * (0.05 + sw)
    out = wash * 0.5
    step = SR // 100
    for k in range(0, n, step):
        s = sw[k]
        if rng.random() < 3.6 * s ** 1.4 * 0.01:
            hard = float(np.clip(s * rng.uniform(0.6, 1.5), 0, 1))
            wrap_add(out, to_pair(_slap(rng, hard), rng.uniform(-0.85, 0.85)), k / SR, 0.5 + 0.9 * hard)
    return out


@cue("bed.water.lap", "bed.water", variations=1, seconds=LOOP)
def water_lap(rng, i):
    """Small waves running up a shingle shore: a hiss that blooms as the wave arrives, bubbles in its front, and the pebbles
    rattling down in the backwash. Three waves in the loop, no two the same size."""
    n = n_(LOOP)
    swash = np.zeros(n)
    for k in range(3):
        t0 = (k + 0.25 * rng.standard_normal() * 0.5) * LOOP / 3
        amp = rng.uniform(0.65, 1.0)
        tt = np.arange(n_(8.0)) / SR
        up = np.clip(tt / 1.3, 0, 1) ** 2 * (3 - 2 * np.clip(tt / 1.3, 0, 1)) * np.exp(-np.maximum(tt - 1.3, 0) / 1.8)
        wrap_add(swash[None, :], (up * amp)[None, :], t0)
    back = np.roll(swash, int(0.9 * SR))
    hiss = stereo_noise(rng, n, band_gain(260, 5200, 2.0), 0.15) * (0.03 + swash)
    pebbles = np.stack([synth.grains(rng, n, 380, 1100, 5200, 0.0003, 0.0016, 0.55) for _ in range(2)]) * (0.02 + back) * 0.11
    bub = np.zeros((2, n))
    for k in range(rng.poisson(26)):
        t0 = rng.uniform(0, LOOP)
        s = swash[int(t0 * SR) % n]
        if s > 0.1:
            wrap_add(bub, to_pair(drop(rng, None, 0.5 * s), rng.uniform(-0.8, 0.8)), t0)
    sweep = 0.5 + 0.35 * np.sin(2 * np.pi * (np.arange(n) / n) * 3 + 0.7)   # waves run along the shore, left to right
    out = hiss * np.stack([1 - sweep, sweep]) * 1.6 + pebbles + bub
    return out


@cue("bed.water.river_far", "bed.water", variations=1, seconds=LOOP)
def water_river_far(rng, i):
    """A wide river a long way off: only the broad low roar of it, with no detail, drifting a little over many seconds."""
    n = n_(LOOP)
    bands = [(35, 110, 0.03, 1.0), (110, 330, 0.07, 0.9), (330, 900, 0.12, 0.45)]
    out = np.zeros((2, n))
    for lo, hi, rate, lvl in bands:
        out += stereo_noise(rng, n, band_gain(lo, hi, 2.5), 0.35) * lvl * (0.65 + 0.7 * slow(rng, n, rate, 0.8))
    return circ(lambda a: filt.lp(a, 1100, 2), out)


@cue("bed.water.drain", "bed.water", variations=1, seconds=LOOP)
def water_drain(rng, i):
    """A pipe emptying into a culvert: the trickle as a fine fluttering hiss and a spatter of bubbles, the tube around it adding
    its own tones (a quarter-wave pipe sings at odd multiples of a base), and now and then a bigger glug."""
    n = n_(LOOP)
    hiss = stereo_noise(rng, n, band_gain(1800, 9500, 2.0), 0.1) * (0.5 + 0.9 * slow(rng, n, 7.0, 1.0))
    bub = np.stack([synth.bubbles(rng, n, 70, 0.0009, 0.0042, 0.6) for _ in range(2)])
    glug = np.zeros((2, n))
    for _ in range(rng.poisson(0.65 * LOOP)):
        wrap_add(glug, to_pair(synth.bubbles(rng, n_(0.2), 4, 0.007, 0.013, 1.4), rng.uniform(-0.5, 0.5)), rng.uniform(0, LOOP))
    x = hiss * 0.18 + bub + glug * 0.7
    base = rng.uniform(165, 200)
    x = circ(lambda a: filt.peak_eq(filt.peak_eq(filt.peak_eq(a, base, 8, 9), base * 3, 7, 12), base * 5, 5, 14), x)
    return x


@cue("bed.water.sluice_roar", "bed.water", variations=1, seconds=LOOP)
def water_sluice_roar(rng, i):
    """Water pouring through a sluice gate: a body of low turbulence whose big eddies swell and fall about once a second, a sub
    thud underneath, and spray hissing above. Wide and loud; the engine fades it with distance."""
    n = n_(LOOP)
    body = stereo_noise(rng, n, lambda f: np.where(f < 28, (f / 28) ** 4, 1.0) * f ** -0.55 * (1 / (1 + (f / 2600) ** 3)), 0.2)
    eddy = 0.55 + 0.9 * slow(rng, n, 0.7, 1.2)
    low = stereo_noise(rng, n, band_gain(45, 280, 3.0), 0.5) * eddy
    spray = stereo_noise(rng, n, band_gain(2800, 9500, 2.0), 0.1) * (0.6 + 0.8 * slow(rng, n, 2.2, 1.0))
    sub = stereo_noise(rng, n, band_gain(26, 60, 4.0), 0.8) * (0.5 + 0.9 * slow(rng, n, 0.25, 1.0))
    return body * 4.0 + low * 2.2 + spray * 0.8 + sub * 1.6


# ----------------------------------------------------------------------------------------------- rain

RAIN_LOOP = 16.0


def _grain_stereo(rng, n, rate, lo, hi, tau_lo, tau_hi, level, sigma=0.6):
    return np.stack([synth.grains(rng, n, rate, lo, hi, tau_lo, tau_hi, sigma) for _ in range(2)]) * level


def _sheet(rng, n, level=0.05):
    """The roar of rain far off on everything, which glues the individual drops together."""
    return stereo_noise(rng, n, band_gain(2200, 9000, 2.0), 0.2) * level


def _rain_mud(rng, n):
    x = _grain_stereo(rng, n, 900, 120, 700, 0.004, 0.014, 1.0) + _grain_stereo(rng, n, 300, 800, 2500, 0.001, 0.004, 0.25)
    x += np.stack([synth.bubbles(rng, n, 14, 0.003, 0.009, 0.5) for _ in range(2)])
    return circ(lambda a: filt.lp(a, 3000, 2), x + _sheet(rng, n, 0.02))


def _rain_grass(rng, n):
    x = _grain_stereo(rng, n, 1300, 1800, 7500, 0.0004, 0.0016, 0.7) + _grain_stereo(rng, n, 400, 250, 900, 0.003, 0.01, 0.5)
    return x + _sheet(rng, n, 0.05)


def _rain_concrete(rng, n):
    x = _grain_stereo(rng, n, 2200, 2500, 10000, 0.0003, 0.001, 0.8) + _grain_stereo(rng, n, 500, 900, 3500, 0.0008, 0.003, 0.6)
    film = stereo_noise(rng, n, band_gain(3000, 9000, 2.0), 0.1) * (0.6 + 0.6 * slow(rng, n, 3.0, 1.0)) * 0.12
    return x + film + _sheet(rng, n, 0.05)


def _rain_timber(rng, n):
    x = _grain_stereo(rng, n, 650, 350, 2200, 0.005, 0.02, 1.0) + _grain_stereo(rng, n, 1200, 1800, 8000, 0.0004, 0.0015, 0.4)
    x = circ(lambda a: filt.peak_eq(a, 210, 5, 3), x)
    return x + _sheet(rng, n, 0.03)


def _rain_water(rng, n):
    x = np.stack([synth.bubbles(rng, n, 120, 0.0008, 0.0035, 0.8) for _ in range(2)]) + _grain_stereo(rng, n, 1500, 3000, 9000, 0.0003, 0.001, 0.25)
    x += stereo_noise(rng, n, band_gain(80, 650, 2.0), 0.3) * 0.12
    return x + _sheet(rng, n, 0.04)


def _rain_tin(rng, n):
    """Rain on corrugated iron: every drop rings the sheet, a thousand a second make a hard clatter, a hiss of fine spray over it,
    and the sheets drum under all that, but only just: the top is what tells it from any other roof."""
    out = np.zeros((2, n))
    for _ in range(int(380 * n / SR)):
        hit = synth.strike(n_(0.07), 900, 6500, rng, 8, 0.012)
        wrap_add(out, to_pair(hit, rng.uniform(-0.9, 0.9)), rng.uniform(0, n / SR), 0.5 * np.exp(0.7 * rng.standard_normal()))
    drum = stereo_noise(rng, n, band_gain(120, 420, 3.0), 0.25) * (0.5 + 0.8 * slow(rng, n, 1.6, 1.0)) * 0.5
    return out + _grain_stereo(rng, n, 2600, 3000, 11000, 0.0003, 0.0008, 0.9) + drum


def _rain_roof_timber(rng, n):
    x = _grain_stereo(rng, n, 500, 200, 900, 0.006, 0.02, 1.0) + _grain_stereo(rng, n, 700, 1200, 5000, 0.0005, 0.002, 0.3)
    return x + stereo_noise(rng, n, band_gain(90, 260, 3.0), 0.3) * 0.25 + _sheet(rng, n, 0.02)


def _rain_bitumen(rng, n):
    """Rain on a felted roof over a loft: the drops land on a skin with air behind it, so each is a dull pat, the loft thumps
    under them at its own low resonance, and nothing above two kilohertz."""
    x = _grain_stereo(rng, n, 700, 200, 900, 0.004, 0.012, 1.0) + _grain_stereo(rng, n, 400, 700, 1800, 0.001, 0.003, 0.15)
    loft = stereo_noise(rng, n, band_gain(60, 240, 3.0), 0.3) * (0.4 + 0.8 * slow(rng, n, 2.5, 1.0))
    x = circ(lambda a: filt.lp(filt.peak_eq(a, 125, 7, 3.0), 1500, 2), x + loft * 0.9)
    return thin_lows(x + _sheet(rng, n, 0.004))


def _register_rain():
    kinds = {"mud": _rain_mud, "grass": _rain_grass, "concrete": _rain_concrete, "timber": _rain_timber, "water": _rain_water,
             "roof_tin": _rain_tin, "roof_timber": _rain_roof_timber, "roof_bitumen": _rain_bitumen}
    for name, fn in kinds.items():
        def make(rng, i, fn=fn):
            return fn(rng, n_(RAIN_LOOP))
        cue(f"bed.rain.{name}", "bed.rain", variations=1, seconds=RAIN_LOOP)(make)


_register_rain()


@cue("bed.rain.drip", "bed.rain", variations=1, seconds=RAIN_LOOP, lufs=-40.0)
def rain_drip(rng, i):
    """Indoor drips: a drop every second or so into a puddle in a hard room, each one a click, a rising bubble note, and the
    small room's own ring. Quiet; there is very little else."""
    n = n_(RAIN_LOOP)
    out = np.zeros((2, n))
    t = rng.uniform(0.3, 1.0)
    while t < RAIN_LOOP:
        big = rng.random() < 0.25
        d = drop(rng, None, rng.uniform(0.5, 1.0), big)
        d = np.concatenate([d, np.zeros(n_(0.2) - len(d))]) + synth.modal(n_(0.2), [rng.uniform(150, 260)], [0.12], [0.07])
        wrap_add(out, to_pair(d, rng.uniform(-0.7, 0.7)), t)
        t += rng.uniform(0.45, 2.4)
    ir = room.make_ir("brick", rng, stereo=True)
    ir[:, :8] = 0
    return out + 0.7 * reverb(out, ir, True) * 0.6 + stereo_noise(rng, n, band_gain(60, 500, 2.0), 0.2) * 0.0015


# ----------------------------------------------------------------------------------------------- inside

@cue("bed.int.brick", "bed.int", variations=1, seconds=LOOP)
def int_brick(rng, i):
    """A brick room: the building's air handling and the road far off as a dull low murmur, and the room's own boom at its
    lowest modes (a 5 m room supports 34, 68 and 103 Hz)."""
    n = n_(LOOP)
    x = stereo_noise(rng, n, band_gain(30, 260, 3.0), 0.5) * (0.7 + 0.6 * slow(rng, n, 0.1, 0.8))
    x += stereo_noise(rng, n, band_gain(180, 900, 2.0), 0.2) * 0.35 * (0.6 + 0.8 * slow(rng, n, 0.2, 1.0))
    x = circ(lambda a: filt.peak_eq(filt.peak_eq(filt.peak_eq(a, 34, 6, 8), 68, 5, 10), 103, 4, 12), x)
    return thin_lows(x)


@cue("bed.int.tin", "bed.int", variations=1, seconds=LOOP)
def int_tin(rng, i):
    """Inside a corrugated shed: wind on the sheets sets them very faintly ringing (a bank of narrow resonances at the sheet's
    inharmonic modes), the sun and shade make them tick and ping now and then."""
    n = n_(LOOP)
    f0, a = synth.inharmonic_modes(310.0, 14, 1.18, rng, 0.05)
    drive = stereo_noise(rng, n, band_gain(60, 3500, 2.0), 0.2)
    x = np.zeros((2, n))
    for f, am in zip(f0, a):
        if f < 4800:
            x += circ(lambda s, f=f: filt.resonator(s, f, 50.0), drive) * am * 0.5 * (0.5 + slow(rng, n, rng.uniform(0.05, 0.4), 1.0))
    x += stereo_noise(rng, n, band_gain(40, 300, 3.0), 0.4) * 0.5
    for _ in range(rng.integers(3, 7)):
        p = instr.plate(rng.uniform(280, 520), 1.3, rng, vel=1.0, decay=0.5, hard=0.3, count=14)
        wrap_add(x, to_pair(p, rng.uniform(-0.8, 0.8)), rng.uniform(0, LOOP - 1.5), 0.05 * np.abs(x).max() * rng.uniform(0.3, 1.0))
    return x


@cue("bed.int.timber", "bed.int", variations=1, seconds=LOOP)
def int_timber(rng, i):
    """A timber house: the quiet of boards, a little air moving, a creak as the frame takes the wind, ticks as it settles."""
    n = n_(LOOP)
    x = stereo_noise(rng, n, band_gain(35, 520, 2.5), 0.4) * (0.7 + 0.6 * slow(rng, n, 0.12, 0.8))
    peak = np.abs(x).max()
    for _ in range(rng.integers(2, 4)):
        wrap_add(x, to_pair(squeak(rng, rng.uniform(0.6, 1.5), rng.uniform(120, 420), 40, 100, 14), rng.uniform(-0.8, 0.8)),
                 rng.uniform(0, LOOP - 2.0), 0.14 * peak)
    for _ in range(rng.integers(3, 8)):
        wrap_add(x, to_pair(instr.wood_knock(rng.uniform(180, 520), rng, 1.0), rng.uniform(-0.9, 0.9)), rng.uniform(0, LOOP), 0.05 * peak * rng.uniform(0.4, 1.0))
    return x


@cue("bed.int.stairwell", "bed.int", variations=1, seconds=LOOP)
def int_stairwell(rng, i):
    """A concrete stairwell: air moving up it through a long tube (a comb of echoes between the floors), a hollow boom, and
    drops that come back off the walls two or three times."""
    n = n_(LOOP)
    x = stereo_noise(rng, n, band_gain(40, 700, 2.5), 0.3)
    d = n_(0.113)

    def comb(a):
        y = a.copy()
        for k in range(1, 6):
            y[..., k * d:] += a[..., :a.shape[-1] - k * d] * 0.55 ** k * (-1) ** k
        return filt.lp(y, 900, 2)
    x = circ(comb, x)
    x = circ(lambda a: filt.peak_eq(a, 62, 7, 8), x)
    dry = np.zeros((2, n))
    for _ in range(rng.integers(2, 5)):
        wrap_add(dry, to_pair(drop(rng, None, 1.0, rng.random() < 0.3), rng.uniform(-0.6, 0.6)), rng.uniform(0, LOOP))
    ir = room.make_ir("stairwell", rng, stereo=True)
    ir[:, :8] = 0
    return x * 0.8 + dry * np.abs(x).max() * 0.12 + reverb(dry, ir, True) * np.abs(x).max() * 0.18


# ----------------------------------------------------------------------------------------------- power

@cue("bed.machine.hum_power", "bed.machine", variations=1, seconds=16.0)
def hum_power(rng, i):
    """A transformer on 50 Hz mains: it hums at twice the supply (the iron stretches on both half cycles), the supply itself and
    a few of their harmonics, with the load wandering the level, a low rumble of the generator behind and a faint whine."""
    n = n_(16.0)
    t = t_(n)
    parts = [(50, 0.45), (100, 1.0), (150, 0.4), (200, 0.35), (250, 0.18), (300, 0.14), (400, 0.1), (500, 0.05)]
    out = np.zeros((2, n))
    ph = rng.uniform(0, 6.28, len(parts))            # one phase per partial for both ears: out of phase lows would cancel on a phone's one speaker
    for c in range(2):
        for (f, a), p0 in zip(parts, ph):
            am = 1.0 + 0.12 * (slow(rng, n, 0.12, 1.0) - 0.5) * 2
            out[c] += a * am * np.sin(2 * np.pi * f * t + p0 + (0.25 * rng.standard_normal() if f > 250 else 0.0))
        out[c] += 0.05 * np.sin(2 * np.pi * 1250 * t + rng.uniform(0, 6.28)) * (0.4 + slow(rng, n, 0.3, 1.0))
    out += stereo_noise(rng, n, band_gain(18, 130, 3.0), 0.4) * 0.3
    return out


@cue("bed.machine.lamp_hiss", "bed.machine", variations=1, seconds=16.0)
def lamp_hiss(rng, i):
    """A discharge lamp: a buzz at 100 Hz and its harmonics from the ballast, the thin hiss of the arc, and the arc's flicker
    with the odd longer stumble."""
    n = n_(16.0)
    t = t_(n)
    flick = np.clip(1.0 + 0.5 * (slow(rng, n, 16.0, 1.0) - 0.5) * 2, 0.2, 1.8)
    for _ in range(3):
        c = rng.uniform(1, 15)
        flick *= 1 - 0.45 * np.exp(-((t - c) / 0.07) ** 2)
    out = np.zeros((2, n))
    for c in range(2):
        for f, a in ((100, 1.0), (200, 0.6), (300, 0.5), (400, 0.3), (600, 0.2), (800, 0.12), (1000, 0.07)):
            out[c] += a * np.sin(2 * np.pi * f * t + rng.uniform(0, 6.28))
    out *= flick * 0.35
    out += stereo_noise(rng, n, band_gain(3200, 9500, 2.0), 0.2) * flick * 0.5
    return out


# ----------------------------------------------------------------------------------------------- the bell buoy

@cue("bed.far.buoy", "bed.far", variations=1, seconds=30.0)
def far_buoy(rng, i):
    """A bell buoy heard across the estuary. The swell tips the buoy and its clappers swing against four bells, so it rings in
    runs of one to three strokes with long silences between, never twice alike; low-passed by the distance, the far shore
    giving it back late, and under it only a faint hush of the sea."""
    L = 30.0
    n = n_(L)
    bells = [(440.0, 2.4), (523.3, 2.1), (587.3, 1.8), (698.5, 1.5)]    # A, C, D, F: a D minor ninth-less chord, as buoys are tuned apart
    dry = np.zeros((2, n))
    t = rng.uniform(1.5, 4.0)
    while t < L - 1.0:
        for k in range(int(rng.integers(1, 4))):
            f, dec = bells[int(rng.integers(0, 4))]
            b = instr.bell(f, 4.0, rng, vel=rng.uniform(0.35, 1.0), decay=dec, hard=0.6)
            wrap_add(dry, to_pair(b, rng.uniform(-0.25, 0.25)), t + k * rng.uniform(0.35, 1.1), 1.0)
        t += rng.uniform(6.0, 11.5) if rng.random() > 0.2 else rng.uniform(13, 17)
    dry = circ(lambda a: filt.lp(filt.hp(a, 220, 2), 2400, 2), dry)
    ir = music_ir("estuary", rng, [1.9, 1.3, 0.6, 0.25], 0.3)
    ir = filt.hp(ir, 200, 2)
    wet = reverb(dry, ir, True)
    hush = stereo_noise(rng, n, band_gain(80, 420, 3.0), 0.5) * (0.5 + 0.7 * slow(rng, n, 0.12, 1.0))
    peak = np.abs(dry).max()
    return dry * 0.7 + wet * 0.6 + hush * peak * 0.012


# ----------------------------------------------------------------------------------------------- gulls

def _voice(f_curve, rng, amp_curve, harm=16, tilt=0.9, rough_hz=48.0, rough=0.035, formants=((1700, 8, 1.4), (3100, 6, 1.6), (5200, 4, 1.8)), breath=0.14):
    """A syrinx: a harmonic source at a pitch that follows f_curve (Hz per sample), roughened by a fast wobble and a slower random
    drift in pitch, a second weaker voice a little off for the beating of a bird's two-sided syrinx, noise breathed through it,
    then the throat's formants."""
    n = len(f_curve)
    t = np.arange(n) / SR
    drift = 1.0 + 0.012 * (env.smooth_random(rng, n, 25.0, 1.0, periodic=False) - 0.5) * 2
    wob = 1.0 + rough * np.sin(2 * np.pi * rough_hz * t + rng.uniform(0, 6.28)) + 0.5 * rough * np.sin(2 * np.pi * rough_hz * 1.73 * t)
    out = np.zeros(n)
    for ratio, lvl in ((1.0, 1.0), (1.013 + 0.012 * rng.random(), 0.55)):
        ph = 2 * np.pi * np.cumsum(f_curve * wob * drift * ratio) / SR
        for k in range(1, harm + 1):
            if f_curve.max() * ratio * k > SR * 0.45:
                break
            out += lvl * k ** -tilt * np.sin(k * ph + rng.uniform(0, 6.28))
    out *= amp_curve * (1.0 + 0.2 * (env.smooth_random(rng, n, 60.0, 1.0, periodic=False) - 0.5))
    out += breath * filt.bp(white(rng, n), 1400, 7000, 1) * amp_curve * np.abs(out).max()
    for f, g, q in formants:
        out = filt.peak_eq(out, f, g, q)
    return filt.hp(filt.lp(out, 8200, 2), 450, 2)


def _glide(n, pts):
    """Piecewise smooth curve through (position 0..1, Hz) points."""
    xs, ys = zip(*pts)
    c = np.interp(np.linspace(0, 1, n), xs, ys)
    return filt.onepole_lp(c, 45.0)


def _gull_note(rng, dur, f_lo, f_hi, shape="arch", level=1.0):
    n = n_(dur)
    tt = np.linspace(0, 1, n)
    j = lambda: 1 + 0.07 * rng.standard_normal()     # no two notes the same shape
    if shape == "arch":
        f = _glide(n, [(0, f_lo * 1.1 * j()), (0.22, f_hi * j()), (0.5, f_hi * 0.93 * j()), (0.8, f_lo * 1.25 * j()), (1, f_lo * j())])
    elif shape == "wail":
        f = _glide(n, [(0, f_lo * j()), (0.35, f_hi * j()), (0.6, f_hi * 0.93 * j()), (1, f_lo * 0.9 * j())])
    else:
        f = _glide(n, [(0, f_hi * j()), (1, f_lo * j())])
    amp = np.sin(np.pi * tt) ** 0.55 * np.minimum(1, tt / 0.05) * level
    amp *= 1.0 - 0.22 * (0.5 + 0.5 * np.sin(2 * np.pi * rng.uniform(14, 30) * dur * tt + rng.uniform(0, 6.28)))
    return _voice(f, rng, amp, rough_hz=rng.uniform(40, 80), rough=rng.uniform(0.03, 0.07))


@cue("ani.gull.call", "ani", variations=4)
def gull_call(rng, i):
    """The short laughing call: three to six rising-and-falling notes, each one a little weaker than the last."""
    k = int(rng.integers(3, 8))
    out = np.zeros(n_(0.3 + 0.5 * k + 0.4))
    f_lo, f_hi = rng.uniform(1150, 1550), rng.uniform(1800, 2500)
    fall = rng.uniform(0.94, 0.985)      # the call sinks in pitch and in strength as the bird runs out of breath
    t = 0.05
    for j in range(k):
        dur = rng.uniform(0.14, 0.34) * (1.0 + 0.12 * j)
        note = _gull_note(rng, dur, f_lo * fall ** j, f_hi * fall ** j * (1 + 0.05 * rng.standard_normal()), "arch" if j else "wail", rng.uniform(0.82, 0.92) ** j)
        core.mix_into(out, note, t, 1.0)
        t += dur + rng.uniform(0.08, 0.26) * (1.0 + 0.15 * j)
    return core.fade(out / np.abs(out).max() * 0.9, 0, 40)


@cue("ani.gull.cry", "ani", variations=4)
def gull_cry(rng, i):
    """The long call: one drawn-out, rising wail that breaks into an uneven shake as it falls."""
    d = rng.uniform(1.2, 1.7)
    out = np.zeros(n_(d + 0.3))
    n = n_(d)
    f_lo, f_hi = rng.uniform(1100, 1350), rng.uniform(2200, 2650)
    f = _glide(n, [(0, f_lo), (0.28, f_hi), (0.45, f_hi * 0.97), (0.7, f_hi * 0.82), (1, f_lo * 1.05)])
    tt = np.linspace(0, 1, n)
    amp = np.sin(np.pi * tt) ** 0.5 * np.minimum(1, tt / 0.05)
    shake = 1 + 0.35 * np.clip((tt - 0.45) / 0.2, 0, 1) * np.sin(2 * np.pi * rng.uniform(7, 10) * d * tt)
    x = _voice(f * shake ** 0.1, rng, amp * shake, rough_hz=rng.uniform(35, 55), rough=0.04)
    sub = _voice(f * 0.5, rng, amp * np.clip((tt - 0.4) * 3, 0, 1) * 0.35, harm=6)           # the voice drops an octave for a moment
    x = x + sub[:len(x)]
    core.mix_into(out, x, 0.05)
    return out / np.abs(out).max() * 0.9


@cue("ani.gull.wings", "ani", variations=4)
def gull_wings(rng, i):
    """A gull flapping off or landing: five or six strokes, each a swell of air and a low thud, with feathers rustling."""
    k = int(rng.integers(4, 8))
    rate = rng.uniform(3.8, 5.2)
    out = np.zeros(n_(k / rate + 0.5))
    for j in range(k):
        m = n_(0.26)
        tt = np.arange(m) / SR
        e = np.sin(np.pi * np.clip(tt / 0.26, 0, 1)) ** 2 * (0.7 + 0.3 * rng.random())
        air = filt.bp(white(rng, m), 260, 2200, 2) * e
        feather = filt.bp(white(rng, m), 2800, 7500, 1) * e ** 2 * 0.25
        thud = synth.thump(m, 95, 60, 0.04) * 0.35 * np.exp(-tt / 0.05)
        core.mix_into(out, air + feather + thud, 0.05 + j / rate * (1 + 0.05 * rng.standard_normal()), 1.0 - 0.06 * j)
    return core.fade(out / np.abs(out).max() * 0.8, 20, 120)


# ----------------------------------------------------------------------------------------------- rope and chain

@cue("prop.rope.creak", "prop", variations=3)
def rope_creak(rng, i):
    """A mooring line taking the load: stick and slip in the fibres against the bollard, with a slow swell and a raspy edge."""
    d = rng.uniform(0.9, 1.6)
    return core.fade(squeak(rng, d, rng.uniform(420, 820), rng.uniform(45, 70), rng.uniform(90, 150), 12, 0.5), 40, 40)


@cue("prop.rope.slap", "prop", variations=3)
def rope_slap(rng, i):
    """A wet rope end slapping against a timber and then the water: a whip of air, a thick wet crack on the wood, a smaller second
    flick."""
    out = np.zeros(n_(0.8))
    air = filt.bp(white(rng, n_(0.09)), 900, 4200, 1) * np.hanning(n_(0.09)) * 0.35
    core.mix_into(out, air, 0.0)
    t0 = 0.075
    hit = synth.modal(n_(0.25), [rng.uniform(140, 330), rng.uniform(400, 800)], [1.0, 0.4], [0.035, 0.02], rng, 0.01)
    wet = np.zeros(n_(0.25))
    wet[:n_(0.05)] = filt.bp(white(rng, n_(0.05)), 700, 4500, 1) * np.exp(-t_(n_(0.05)) / 0.012)
    core.mix_into(out, hit + wet * 0.6, t0)
    core.mix_into(out, (hit + wet * 0.6) * 0.3, t0 + rng.uniform(0.09, 0.16))
    return out / np.abs(out).max() * 0.9


def _link_hit(rng, level):
    return synth.strike(n_(0.15), 1400, 5200, rng, 9, 0.035) * level + synth.modal(n_(0.15), [rng.uniform(260, 520)], [0.5 * level], [0.02])


@cue("prop.chain.rattle", "prop", variations=3)
def chain_rattle(rng, i):
    """A length of chain settling after being moved: a flurry of links, quick at first and thinning out like a bouncing ball."""
    out = np.zeros(n_(1.9))
    t, gap, lv = 0.02, 0.012, 1.0
    while t < 1.5 and lv > 0.06:
        core.mix_into(out, _link_hit(rng, lv * rng.uniform(0.5, 1.0)), t)
        t += gap * rng.uniform(0.5, 1.6)
        gap *= 1.0 + rng.uniform(0.04, 0.12)
        lv *= 0.965
    return out / np.abs(out).max() * 0.9


@cue("prop.chain.sway", "prop", variations=3)
def chain_sway(rng, i):
    """A hanging chain swinging on its hook: a slow clink and a heavier clunk each time it swings back, groaning on its hook between."""
    out = np.zeros(n_(4.5))
    period = rng.uniform(1.5, 2.2)
    for k in range(int(3.8 / period) + 1):
        t = 0.1 + k * period * (1 + 0.05 * rng.standard_normal())
        for j in range(rng.integers(2, 5)):
            core.mix_into(out, _link_hit(rng, rng.uniform(0.3, 0.8)), t + j * rng.uniform(0.04, 0.14))
        core.mix_into(out, synth.modal(n_(0.5), [rng.uniform(150, 260), rng.uniform(380, 520)], [0.5, 0.25], [0.18, 0.1], rng, 0.01), t + 0.05, 0.6)
        core.mix_into(out, squeak(rng, rng.uniform(0.4, 0.8), rng.uniform(250, 500), 30, 70, 12, 0.5), t + period * 0.35, 0.35)
    return core.fade(out / np.abs(out).max() * 0.9, 0, 300)


# ----------------------------------------------------------------------------------------------- far gunfire, and power coming on

def _far_shot(gun, rng, distance_m, boom=1.0):
    dry, tail = dry_shot(GUNS[gun], rng, mech_gain=0.0)
    x = filt.air_absorb(dry + tail * 4.0, distance_m)
    x = filt.allpass_chain(x, 1.0, rng)
    x = filt.low_shelf(x, 160, 3.0 * boom)
    return x


def _far_place(x, rng, slap=3.0, tail=3.0, length=1.6):
    ir = room.make_ir("estuary", rng, stereo=False, slap=slap, tail=tail, length=length)
    return room.convolve(x, ir, wet_db=0.0, dry_db=-2.0)


@cue("dist.gun.single", "dist.gun", variations=4, ref_m=150.0)
def dist_single(rng, i):
    """One shot from a long way off: no crack left, only the thump and the sky giving it back."""
    x = _far_place(_far_shot("kestrel", rng, 700.0), rng)
    return core.fade(x[:n_(3.2)], 0, 300)


@cue("dist.gun.burst", "dist.gun", variations=4, ref_m=150.0)
def dist_burst(rng, i):
    """A burst from far away: five to nine shots run together into a stutter of thumps, the later ones weaker."""
    k = int(rng.integers(5, 10))
    sp = rng.uniform(0.085, 0.115)
    out = np.zeros(n_(3.6))
    for j in range(k):
        core.mix_into(out, _far_shot("adder", rng, 800.0), 0.02 + j * sp * (1 + 0.06 * rng.standard_normal()), 0.9 ** j)
    x = _far_place(out, rng)
    return core.fade(x[:n_(3.8)], 0, 300)


@cue("dist.gun.heavy", "dist.gun", variations=4, ref_m=150.0)
def dist_heavy(rng, i):
    """A heavy rifle across the water: a deep, slow thump that you feel, and a long roll off the far bank."""
    x = _far_place(_far_shot("heron", rng, 900.0, boom=1.5), rng, 4.0, 4.0, 1.9)
    return core.fade(x[:n_(4.4)], 0, 400)


@cue("dist.gun.shotgun", "dist.gun", variations=4, ref_m=150.0)
def dist_shotgun(rng, i):
    """A shotgun from far off: one broad soft boom, nothing sharp, and a faint second echo."""
    x = _far_place(_far_shot("rook", rng, 650.0, boom=1.2), rng, 3.2, 3.2, 1.5)
    return core.fade(x[:n_(3.6)], 0, 300)


@cue("ripple.near", "ripple", variations=2, ref_m=250.0)
def ripple_near(rng, i):
    """Firing from the creek, faint and a long way off: pops and thumps in irregular bunches, hardly a sound, for dread."""
    out = np.zeros(n_(7.0))
    t = rng.uniform(0.2, 0.8)
    while t < 5.8:
        for j in range(rng.integers(1, 6)):
            core.mix_into(out, _far_shot(rng.choice(["adder", "kestrel", "tern"]), rng, 1300.0), t + j * rng.uniform(0.09, 0.24), rng.uniform(0.3, 1.0))
        t += rng.uniform(0.9, 2.2)
    return core.fade(_far_place(out, rng, 4.0, 5.0, 1.8)[:n_(7.0)], 100, 600)


@cue("ripple.far", "ripple", variations=2, ref_m=400.0)
def ripple_far(rng, i):
    """The same, still further: a murmur with a few thumps in it."""
    x = ripple_near(rng, i)
    return filt.lp(filt.hp(x, 40, 2), 380, 3) * 0.8


@cue("power.on", "sluice", variations=1)
def power_on(rng, i):
    """The generator takes the load: a relay clacks over and a second contactor follows, the transformer's thump and its hum
    swelling in, filaments ticking and flickering on, a motor winding up through the 50 Hz it will run at."""
    n = n_(5.0)
    out = np.zeros(n)
    core.mix_into(out, synth.strike(n_(0.2), 700, 5200, rng, 10, 0.04) + synth.thump(n_(0.2), 120, 60, 0.03) * 0.8, 0.05, 0.9)
    core.mix_into(out, synth.strike(n_(0.25), 500, 3800, rng, 9, 0.05) + synth.thump(n_(0.25), 100, 50, 0.04), 0.22, 1.0)
    # transformer energises: a thump at 100 Hz then the hum swelling in over a second
    tt = t_(n)
    sw = np.clip((tt - 0.3) / 1.4, 0, 1) ** 1.5
    hum = sum(a * np.sin(2 * np.pi * f * tt) for f, a in ((50, 0.4), (100, 1.0), (150, 0.35), (200, 0.3), (250, 0.15)))
    out += hum * sw * 0.1
    core.mix_into(out, synth.modal(n_(0.5), [100.0, 50.0, 200.0], [0.8, 0.5, 0.3], [0.2, 0.15, 0.1]), 0.28, 0.6)
    # a motor winding up: its fundamental climbs from 8 to 50 Hz and its harmonics with it
    f = 8 + 42 * (1 - np.exp(-(tt - 0.4).clip(0) / 0.9))
    ph = 2 * np.pi * np.cumsum(f) / SR
    mot = sum(a * np.sin(k * ph) for k, a in ((1, 0.6), (2, 0.5), (3, 0.35), (4, 0.2), (6, 0.1))) * np.clip((tt - 0.4) / 0.4, 0, 1) * np.exp(-np.maximum(tt - 3.4, 0) / 0.8)
    out += mot * 0.1
    # filaments and tubes: ticks, a few flickers, then steady
    for k in range(rng.integers(9, 16)):
        t = 0.9 + rng.exponential(0.7) + 0.05 * k
        core.mix_into(out, ping(rng, 0.05, rng.uniform(1800, 4200), 0.12, 0.008), t)
        core.mix_into(out, synth.click(n_(0.01), rng), t, 0.2)
    buzz = sum(a * np.sin(2 * np.pi * f * tt) for f, a in ((100, 1.0), (200, 0.5), (300, 0.4), (500, 0.2)))
    flick = np.clip((tt - 1.4) / 1.2, 0, 1) * (1 - 0.5 * (np.sin(2 * np.pi * 9 * tt) > 0.7) * np.clip(3.2 - tt, 0, 1))
    out += buzz * flick * 0.025
    return core.fade(out / np.abs(out).max() * 0.9, 0, 400)
