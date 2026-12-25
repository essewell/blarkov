"""Guns: four layers (mechanism, crack, body, tail), three places (near outdoors, far, indoors), four variations each.

The layers follow what a real shot does, in order: the hammer falls (a few ms before), the bullet leaves with a supersonic
N-wave crack and the muzzle blast, the chest-felt thump of the pressure wave rings in the body and the stock, the bolt
carrier slams back, and the room or the river hands the sound back: highs die first, low rolls last.
Everything is noise, modes and delays; no recordings.
"""
from dataclasses import dataclass, field

import numpy as np

from ..lib import core, env, filt, room, synth
from ..lib.core import n_, white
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


GUNS = {
    "tern": Gun("tern", 1.4, 900, 0.95, [], 1200, 9, 0.6, (200, 120, 0.032), 0.55, 21, (500, 2800), 0.5, 1, (250, 0.1, 0.02),
                0.75, 0.8),
    "adder": Gun("adder", 1.3, 1000, 1.0, [(1800, 0.05, 0.04), (3600, 0.03, 0.035)], 1400, 10, 0.65, (180, 105, 0.038), 0.7, 14,
                 (400, 2600), 0.5, 4, (180, 0.12, 0.03), 0.9, 0.9),
    "rook": Gun("rook", 2.6, 300, 0.7, [], 1800, 22, 1.15, (130, 62, 0.09), 1.0, 30, (300, 1800), 0.3, 1, (140, 0.2, 0.05),
                1.3, 1.1, 1.0, 0.5),
    "harrier": Gun("harrier", 1.5, 1200, 1.0, [(2900, 0.09, 0.012), (4700, 0.07, 0.009), (7200, 0.05, 0.006)], 1500, 12, 0.7,
                   (150, 92, 0.048), 0.8, 19, (700, 3200), 0.45, 3, (210, 0.15, 0.03), 1.0, 1.0),
    "kestrel": Gun("kestrel", 1.3, 1500, 1.0, [(1300, 0.04, 0.03), (2600, 0.03, 0.02)], 1600, 10, 0.6, (140, 88, 0.04), 0.7, 17,
                   (900, 3600), 0.4, 3, (260, 0.08, 0.022), 0.95, 1.0),
    "boar": Gun("boar", 1.9, 800, 1.05, [(1900, 0.07, 0.02)], 1100, 16, 0.9, (120, 70, 0.07), 0.95, 22, (300, 2000), 0.5, 3,
                (150, 0.22, 0.05), 1.15, 1.1),
    "heron": Gun("heron", 1.7, 1000, 1.15, [(1500, 0.05, 0.03)], 1300, 14, 0.8, (110, 65, 0.08), 0.9, 26, (500, 2800), 0.4, 1,
                 (170, 0.1, 0.04), 1.5, 1.7, 1.4),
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

    # tail: the diffuse sound that stays when the discrete parts are gone; highs first to go
    ts = g.tail_scale
    tail = synth.band_decay_noise(rng, n, [(70, 300, 1.3 * ts, 1.0), (300, 1200, 0.8 * ts, 0.8), (1200, 4500, 0.35 * ts, 0.4),
                                           (4500, 12000, 0.12 * ts, 0.18)])
    tail *= np.minimum(1.0, core.t_(n) / 0.03) * env.exp_env(n, 0.5 * ts)
    tail = np.concatenate([np.zeros(n_(t0 + 0.012)), tail])[:n]
    tail /= np.sqrt(np.mean(tail[:n_(0.3)] ** 2)) + 1e-12
    return mech * mech_gain + crack + body, tail * 0.012


def _wrap(g, rng, place):
    n = n_(DRY_LEN)
    if place == "near":
        dry, tail = dry_shot(g, rng)
        ir = room.make_ir("estuary", rng, stereo=False, slap=g.slap, tail=g.tail_scale, length=g.ir_length)
        out = room.convolve(dry, ir, wet_db=-1.5, dry_db=0.0)[:n] + tail * 1.0
    elif place == "far":
        # about 90 m: no mechanism, highs soaked up by the air, the crack smeared, echoes now as loud as the direct sound
        dry, tail = dry_shot(g, rng, mech_gain=0.03)
        d = filt.air_absorb(dry, 90.0)
        d = filt.allpass_chain(d, 1.0, rng) * 0.9
        d = filt.high_shelf(d, 1500, -5)
        ir = room.make_ir("estuary", rng, stereo=False, slap=g.slap * 2.8, tail=g.tail_scale * 3.0, length=g.ir_length * 1.25)
        out = room.convolve(d, ir, wet_db=0.0, dry_db=-2.0)[:n] + filt.lp(tail, 2200, 2) * 2.0
        out = filt.hp(out, 45, 2)
    elif place == "indoor":
        dry, tail = dry_shot(g, rng)
        dry = filt.peak_eq(dry, 135, 4.0, 1.2)
        ir = room.make_ir("brick", rng, stereo=False)
        out = room.convolve(dry, ir, wet_db=0.5, dry_db=-1.0)[:n] + filt.lp(tail, 5000, 2) * 0.6
    else:
        raise ValueError(place)
    # trim trailing silence below -70 dB and fade the very end
    env_ = np.abs(out)
    keep = np.nonzero(env_ > env_.max() * 10 ** (-65 / 20))[0]
    end = min(n, int(keep[-1]) + n_(0.05)) if len(keep) else n
    return core.fade(out[:end], 0, 60)


def _register():
    refs = {"near": 8.0, "far": 80.0, "indoor": 6.0}
    for name, g in GUNS.items():
        for place in ("near", "far", "indoor"):
            def make(rng, i, g=g, place=place):
                return _wrap(g, rng, place)
            cue(f"gun.{name}.shot.{place}", "gun.shot", variations=4, ref_m=refs[place])(make)


_register()
