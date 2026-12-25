"""Guns: four layers (mechanism, crack, body, tail), three places (near outdoors, far, indoors), four variations each.

The layers follow what a real shot does, in order: the hammer falls (a few ms before), the bullet leaves with a supersonic
N-wave crack and the muzzle blast, the chest-felt thump of the pressure wave rings in the body and the stock, the bolt
carrier slams back, and the room or the river hands the sound back: highs die first, low rolls last.
Everything is noise, modes and delays; no recordings.
"""
from dataclasses import dataclass, field

import numpy as np

from ..lib import core, env, filt, room, synth
from ..lib.core import SR, n_, white
from . import cue


@dataclass
class Gun:
    name: str
    crack_tau_ms: float          # how long the supersonic crack lasts
    crack_hp: float              # its lower edge
    crack_level: float = 1.0
    rings: list = field(default_factory=list)       # (freq, amp, tau_s) muzzle device or frame ringing
    blast_lp: float = 1500.0     # muzzle blast noise upper edge
    blast_tau_ms: float = 12.0
    blast_level: float = 0.7
    thump: tuple = (150, 92, 0.048)   # body: start Hz, end Hz, tau s
    thump_level: float = 0.8
    carrier_ms: float = 19.0     # bolt carrier or slide strikes its stop this long after the shot
    carrier_band: tuple = (700, 3200)
    carrier_level: float = 0.45
    rattle: int = 3
    stock: tuple = (210, 0.15, 0.03)  # Hz, level, tau of the wood or frame thock
    tail_scale: float = 1.0      # the bigger the gun, the longer and fuller the tail
    slap: float = 1.0            # strength of echoes off the far shore
    ir_length: float = 1.0
    boom: float = 0.0            # extra low blast for the shotgun
    sig: str = ""                # what only this gun does (see dry_shot): wire | cloud | jacket | twang | cheeks | scope


GUNS = {
    # Tern: the smallest. Thin, flat "pap" with almost no body, slide ticking home at once.
    "tern": Gun("tern", 1.1, 900, 0.6, [(2900, 0.04, 0.03), (5200, 0.025, 0.02)], 1300, 8, 0.7, (240, 150, 0.022), 0.3, 12,
                (900, 4200), 0.55, 1, (330, 0.06, 0.015), 0.7, 0.8),
    # Adder: a loose open-bolt SMG. The bolt slams, the wire stock rattles and rings, the sound is all mid and mechanism.
    "adder": Gun("adder", 1.3, 1000, 0.8, [(650, 0.09, 0.07), (1450, 0.06, 0.05), (3600, 0.03, 0.035)], 1400, 10, 0.7, (180, 108, 0.04),
                 0.6, 8, (500, 2800), 1.0, 5, (180, 0.1, 0.03), 0.85, 0.9, sig="wire"),
    # Rook: not a crack but a boom. Wide pellet cloud and gas, huge body, no mechanism worth hearing, a long low tail.
    "rook": Gun("rook", 2.4, 250, 0.35, [], 800, 32, 1.35, (125, 55, 0.11), 1.35, 30, (300, 1800), 0.2, 1, (130, 0.3, 0.06),
                1.9, 1.1, 1.1, 1.3, sig="cloud"),
    # Harrier: a short barrel in a brass slotted jacket. The jacket rings and chatters on every shot.
    "harrier": Gun("harrier", 1.5, 1100, 1.0, [(2900, 0.07, 0.010), (4700, 0.055, 0.008), (7200, 0.04, 0.005)], 1300, 14, 0.85,
                   (170, 95, 0.055), 0.95, 19, (700, 3200), 0.55, 3, (240, 0.3, 0.05), 1.1, 1.0, sig="jacket"),
    # Kestrel: light and bright. A hard thin crack, little body, and the buffer spring twanging after.
    "kestrel": Gun("kestrel", 1.1, 2000, 1.1, [(1300, 0.04, 0.03), (2600, 0.03, 0.02)], 2300, 7, 0.45, (170, 115, 0.028), 0.3, 16,
                   (1100, 4200), 0.3, 2, (280, 0.05, 0.02), 0.7, 0.9, sig="twang"),
    # Boar: heavy and round. Low crack, a thick dull blast, the timber cheeks and heavy carrier answering with a woody thump.
    "boar": Gun("boar", 1.9, 800, 1.25, [(1900, 0.05, 0.02)], 1250, 20, 0.95, (120, 66, 0.07), 0.95, 22, (260, 1500), 0.9, 4,
                (150, 0.34, 0.07), 0.95, 1.0, 1.0, 0.0, sig="cheeks"),
    # Heron: long barrel, the loudest and cleanest crack, a big low report, scope and bipod ringing, a tail that rolls over the river.
    "heron": Gun("heron", 2.1, 1000, 1.35, [(1500, 0.05, 0.03)], 1300, 16, 0.75, (105, 62, 0.085), 0.95, 26, (500, 2800), 0.4, 1,
                 (170, 0.1, 0.04), 1.6, 1.8, 1.4, 0.3, sig="scope"),
}

DRY_LEN = 2.4


def _jit(rng, x, rel):
    return x * (1.0 + rel * rng.standard_normal())


def dry_shot(g: Gun, rng, t0=0.004, mech_gain=1.0):
    """The shot with no place around it. Returns the summed layers (mech, crack, body) and the blast tail separately."""
    n = n_(DRY_LEN)
    mech = np.zeros(n); crack = np.zeros(n); body = np.zeros(n)

    # mechanism: hammer falls ~3.5 ms early, carrier slams, loose parts rattle, stock answers the recoil
    core.mix_into(mech, synth.strike(n_(0.03), 1500, 7000, rng, 9, 0.006), t0 - 0.0035 + 0.0004 * rng.standard_normal(), 0.35)
    cms = _jit(rng, g.carrier_ms, 0.06) / 1000
    core.mix_into(mech, synth.strike(n_(0.08), *g.carrier_band, rng, 10, 0.02), t0 + cms, g.carrier_level * (1 + 0.15 * rng.standard_normal()))
    for k in range(g.rattle):
        core.mix_into(mech, synth.strike(n_(0.04), 1200, 6000, rng, 8, 0.008), t0 + cms + 0.012 * (k + 1) * (1 + 0.2 * rng.random()),
                      g.carrier_level * 0.4 ** (k + 1))
    sf, sl, st = g.stock
    core.mix_into(mech, synth.modal(n_(0.2), [sf * (1 + 0.04 * rng.standard_normal()), sf * 2.3, sf * 3.7], [1, 0.5, 0.3],
                                    [st, st * 0.7, st * 0.5]), t0 + 0.003, sl)

    # crack: broadband, under a millisecond to start, N-wave shaped by a tiny delayed negative copy
    m = n_(0.03)
    c = white(rng, m) * env.exp_env(m, g.crack_tau_ms / 1000 * (1 + 0.08 * rng.standard_normal()), attack_s=0.00004)
    c = filt.hp(c, g.crack_hp, 2)
    c = c - 0.55 * np.concatenate([np.zeros(8), c[:-8]])
    c2 = filt.bp(white(rng, m), 1800, 9500, 1) * env.exp_env(m, 0.0045)
    c = c + 0.45 * c2
    for f, a, tau in g.rings:
        c += synth.modal(m, [f * (1 + 0.01 * rng.standard_normal())], [a * 3], [tau])
    c = c / (np.abs(c).max() + 1e-9)
    tp = np.arange(n_(0.0015)) / core.SR
    c[:len(tp)] += 1.1 * (np.exp(-((tp - 0.00012) / 0.00006) ** 2) - 0.6 * np.exp(-((tp - 0.00042) / 0.00012) ** 2))  # the N-wave itself
    core.mix_into(crack, c, t0, g.crack_level * 2.2)

    # body: blast noise, thump with falling pitch, a second weaker mode
    b = filt.bp(white(rng, n_(0.2)), 180, g.blast_lp * 1.8, 2) * env.exp_env(n_(0.2), g.blast_tau_ms / 1000, 0.0004)
    f0, f1, tau = g.thump
    k = 1 + 0.05 * rng.standard_normal()
    th = synth.thump(n_(0.45), f0 * k, f1 * k, tau * (1 + 0.06 * rng.standard_normal()))
    th += 0.35 * synth.thump(n_(0.45), f0 * 1.9 * k, f1 * 1.7 * k, tau * 0.5)
    core.mix_into(body, b / (np.abs(b).max() + 1e-9), t0 + 0.0003, g.blast_level * 1.5)
    core.mix_into(body, th, t0 + 0.0008, g.thump_level * 0.45)
    if g.boom:
        bm = filt.lp(white(rng, n_(0.5)), 320, 2) * env.exp_env(n_(0.5), 0.12, 0.003)
        core.mix_into(body, bm / np.abs(bm).max(), t0 + 0.002, g.boom)

    _signature(g, rng, t0, mech, crack, body)

    # tail: the diffuse sound that stays when the discrete parts are gone; highs first to go
    ts = g.tail_scale
    tail = synth.band_decay_noise(rng, n, [(70, 300, 1.3 * ts, 1.0), (300, 1200, 0.8 * ts, 0.8), (1200, 4500, 0.35 * ts, 0.4),
                                           (4500, 12000, 0.12 * ts, 0.18)])
    tail *= np.minimum(1.0, core.t_(n) / 0.03) * env.exp_env(n, 0.5 * ts)
    tail = np.concatenate([np.zeros(n_(t0 + 0.012)), tail])[:n]
    tail /= np.sqrt(np.mean(tail[:n_(0.3)] ** 2)) + 1e-12
    return mech * mech_gain + crack + body, tail * 0.012


def _signature(g, rng, t0, mech, crack, body):
    """The things that make this gun this gun and not a re-pitched other one."""
    if g.sig == "wire":
        # an open bolt shuts hard, and a folding wire stock keeps buzzing against its hinge: irregular buzzing ticks for 80 ms
        core.mix_into(mech, synth.strike(n_(0.05), 600, 3200, rng, 9, 0.016), t0 + 0.006, 0.7)
        for k in range(7):
            core.mix_into(mech, synth.strike(n_(0.02), 1400, 5200, rng, 6, 0.004), t0 + 0.02 + 0.011 * k * (1 + 0.35 * rng.random()),
                          0.3 * 0.82 ** k)
    elif g.sig == "cloud":
        # 8 pellets and a wad leave in a cloud: a wide hiss on top of the blast, and a roar of gas behind it
        m = n_(0.09)
        cl = filt.bp(white(rng, m), 600, 7500, 1) * env.exp_env(m, 0.014, 0.0012)
        core.mix_into(crack, cl / np.abs(cl).max(), t0 + 0.0004, 0.55)
        gas = filt.bp(white(rng, n_(0.25)), 70, 700, 2) * env.exp_env(n_(0.25), 0.06, 0.004)
        core.mix_into(body, gas / np.abs(gas).max(), t0 + 0.002, 0.8)
    elif g.sig == "jacket":
        # gas pours through the slots of the brass jacket: a metallic buzz laid over the blast, a comb of short delays
        m = n_(0.07)
        b = filt.hp(white(rng, m), 1800, 2) * env.exp_env(m, 0.012, 0.0004)
        d = [int(SR * x) for x in (0.00021, 0.00043, 0.00067)]
        y = b.copy()
        for k, dd in enumerate(d):
            y[dd:] += (0.7 - 0.15 * k) * b[:-dd] * (-1 if k % 2 else 1)
        core.mix_into(crack, y / np.abs(y).max(), t0 + 0.0006, 0.35)
        core.mix_into(mech, synth.strike(n_(0.05), 1800, 6500, rng, 8, 0.012), t0 + 0.008, 0.3)   # gas piston strikes its stop
    elif g.sig == "twang":
        # the buffer spring: a thin tone that pulses (the coils beating) after the carrier, decaying in ~90 ms
        m = n_(0.2)
        t = core.t_(m)
        f = 175 * (1 + 0.08 * np.sin(2 * np.pi * 38 * t) * np.exp(-t / 0.08)) * (1 + 0.03 * rng.standard_normal())
        ph = 2 * np.pi * np.cumsum(f) / SR
        tw = (np.sin(ph) + 0.55 * np.sin(2.01 * ph + 0.5) + 0.3 * np.sin(3.9 * ph)) * np.exp(-t / 0.075) * np.minimum(1.0, t / 0.002)
        core.mix_into(mech, tw / np.abs(tw).max(), t0 + g.carrier_ms / 1000 + 0.004, 0.4)
    elif g.sig == "cheeks":
        # timber cheeks and a heavy carrier: a woody double knock low down, a second, slower thock as the stock settles
        core.mix_into(mech, synth.modal(n_(0.18), [150, 335 * (1 + 0.04 * rng.standard_normal()), 610], [1, 0.6, 0.3], [0.07, 0.045, 0.03]), t0 + 0.002, 0.5)
        core.mix_into(mech, synth.thump(n_(0.15), 105, 70, 0.05), t0 + g.carrier_ms / 1000, 0.45)
    elif g.sig == "scope":
        # a long, light barrel and a rifle that carries a scope and a folded bipod: both ring faintly, and the bolt clacks late and long
        core.mix_into(mech, synth.modal(n_(0.5), [1180 * (1 + 0.02 * rng.standard_normal()), 2230, 3610], [1, 0.55, 0.3],
                                        [0.13, 0.08, 0.05]), t0 + 0.003, 0.2)
        core.mix_into(mech, synth.strike(n_(0.06), 500, 2600, rng, 9, 0.02), t0 + g.carrier_ms / 1000 + 0.012, 0.4)


# soft-clip drive per gun: a thin crack (Kestrel) needs more of it than a boom (Rook) to stand level with it
DRIVE = {"tern": 6.0, "adder": 6.0, "rook": 6.0, "harrier": 8.0, "kestrel": 11.0, "boar": 8.0, "heron": 14.0}


BODY = 0.85    # the saturated body sits under the crack so the crack stays the peak


def _drive(g, x):
    """A 1 ms crack must not set the level of the whole file: soft-clip the dry shot so its body stands up beside the crack.
    Done before the room, so the echoes stay clean rumbles instead of saturating into copies of the shot."""
    k = DRIVE.get(g.name, 4.0)
    pk = np.abs(x).max()
    y = np.tanh(k * x / pk) / np.tanh(k) * BODY
    # the crack itself stays whole: saturating it would stretch its attack from under a millisecond to several
    ip = int(np.argmax(np.abs(x)))
    n = min(len(x), ip + n_(0.0008))
    w = np.ones(n)
    w[ip:] = np.linspace(1.0, 0.0, n - ip)
    y[:n] = x[:n] / pk * w + y[:n] * (1.0 - w)
    return y


def _wrap(g, rng, place):
    n = n_(DRY_LEN)
    if place == "near":
        dry, tail = dry_shot(g, rng)
        dry = _drive(g, dry)
        ir = room.make_ir("estuary", rng, stereo=False, slap=g.slap, tail=g.tail_scale, length=g.ir_length)
        out = room.convolve(dry, ir, wet_db=-1.5, dry_db=0.0)[:n] + tail * 1.0
    elif place == "far":
        # about 90 m: no mechanism, highs soaked up by the air, the crack smeared, echoes now as loud as the direct sound
        dry, tail = dry_shot(g, rng, mech_gain=0.03)
        dry = _drive(g, dry)
        d = filt.air_absorb(dry, 90.0)
        d = filt.allpass_chain(d, 1.0, rng) * 0.9
        d = filt.high_shelf(d, 1500, -5)
        ir = room.make_ir("estuary", rng, stereo=False, slap=g.slap * 1.2, tail=g.tail_scale * 3.0, length=g.ir_length * 1.25)
        out = room.convolve(d, ir, wet_db=0.0, dry_db=-2.0)[:n] + filt.lp(tail, 2200, 2) * 2.0
        out = filt.hp(out, 45, 2)
    elif place == "indoor":
        dry, tail = dry_shot(g, rng)
        dry = _drive(g, dry)
        dry = filt.peak_eq(dry, 135, max(0.0, 4.0 - 3.0 * g.boom), 1.2)   # a room adds boom to a gun; one that is all boom already needs none
        ir = room.make_ir("brick", rng, stereo=False)
        out = room.convolve(dry, ir, wet_db=0.5, dry_db=-1.0)[:n] + filt.lp(tail, 5000, 2) * 0.6
    else:
        raise ValueError(place)
    # trim trailing silence below -70 dB and fade the very end
    env_ = np.abs(out)
    keep = np.nonzero(env_ > env_.max() * 10 ** (-65 / 20))[0]
    end = min(n, int(keep[-1]) + n_(0.05)) if len(keep) else n
    out = out[:end]
    return core.fade(out, 0, 60)


# dB under -1 dBTP, measured so the loudest 50 ms (K-weighted, `python art/audio/measure.py "gun.*.shot.*"`) lands on a loudness
# order of its own: near L50 tern -14, adder -12, kestrel and harrier -10, boar and heron -8, rook -7 LUFS; indoor the same; far 4 dB
# under near (the engine thins them again with distance). Where the target is above what a peak at -1 dBTP can give, it stays at 0.
TRIM = {
    #            near   far    indoor
    "tern": (-5.8, -3.1, -4.9),
    "adder": (-4.8, -3.8, -3.5),
    "rook": (-0.8, -0.8, 0.3),
    "harrier": (-1.9, -2.5, -0.3),
    "kestrel": (-0.4, -1.1, -0.9),
    "boar": (-0.6, -0.1, 0.1),
    "heron": (0.4, -0.1, 0.4),
}


def _register():
    refs = {"near": 8.0, "far": 80.0, "indoor": 6.0}
    for name, g in GUNS.items():
        for place in ("near", "far", "indoor"):
            def make(rng, i, g=g, place=place):
                return _wrap(g, rng, place)
            cue(f"gun.{name}.shot.{place}", "gun.shot", variations=4, ref_m=refs[place], trim_db=TRIM[name][("near", "far", "indoor").index(place)])(make)


_register()


from . import gunmech, impacts  # noqa: E402,F401  (reloads, dry fire, select, spent cases; impacts, misses, bodies; each registers itself)
