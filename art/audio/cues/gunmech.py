"""What a gun does with its hands on it: magazine out, magazine in, charge, pump, shell in, dry fire, swapping to it, and the
spent case hitting the ground.

Each gun is a row of numbers (size of its parts, how hard they are, how its magazine seats, how long its stroke is) fed to the same
few beats, plus a handful of things only that gun does: the Harrier's rope-wrapped bar, the Kestrel's hollow drum, the Boar's
timber cheeks, the Heron's long bolt. The beats are separate files because the engine times each to the reload animation.
"""
from dataclasses import dataclass

import numpy as np

from ..lib import core, env, filt, synth
from ..lib.core import n_, white
from ..lib.gunparts import air_puff, cloth, jit, loose_rounds, place, ratchet, scrape, tap, thud
from . import cue


@dataclass
class Mech:
    size: float                  # 1.0 is a rifle receiver; smaller parts ring higher
    hard: float                  # 0..1, how much of the highs a hit keeps
    mag: str                     # stick | curved | drum | box
    mag_slide: float             # seconds a magazine takes to slide
    rounds: int                  # cartridges that knock about in it
    hollow: float                # 0..1, how much a tin drum or box resonates around them
    seat: str                    # push (straight in, one clack) | rock (hook then rock, two clacks)
    charge: str                  # slide | handle | bolt
    stroke: float                # seconds of the pull back
    teeth: float                 # ratchet rate while pulling (Hz); 0 = smooth
    body_f: float                # Hz of the frame or the stock that answers every knock
    heft: float                  # how much low knock comes with each hit
    scrape_f: tuple = (1200, 6500)


M = {
    "tern": Mech(0.55, 1.0, "stick", 0.07, 3, 0.2, "push", "slide", 0.075, 90, 1900, 0.35, (1500, 8000)),
    "adder": Mech(0.8, 0.9, "stick", 0.10, 7, 0.15, "push", "handle", 0.10, 70, 1400, 0.6, (1100, 6500)),
    "rook": Mech(1.2, 0.7, "stick", 0.1, 0, 0.0, "push", "handle", 0.12, 40, 340, 0.9, (500, 4200)),
    "harrier": Mech(1.0, 0.85, "curved", 0.14, 9, 0.3, "rock", "handle", 0.15, 55, 1050, 0.75, (900, 6000)),
    "kestrel": Mech(0.9, 0.95, "drum", 0.11, 12, 0.85, "push", "handle", 0.12, 80, 1600, 0.5, (1400, 7500)),
    "boar": Mech(1.4, 0.6, "curved", 0.17, 8, 0.25, "rock", "handle", 0.19, 38, 520, 1.1, (700, 4800)),
    "heron": Mech(1.15, 0.9, "box", 0.12, 5, 0.35, "push", "bolt", 0.22, 0, 760, 0.8, (1000, 7000)),
}

_BIG = {"harrier", "boar", "kestrel", "heron"}


def _scale(g):
    return M[g].size


def _end(x, tail=0.04):
    """Cut trailing silence and fade."""
    a = np.abs(x)
    keep = np.nonzero(a > a.max() * 10 ** (-60 / 20))[0]
    end = min(len(x), int(keep[-1]) + n_(tail)) if len(keep) else len(x)
    return core.fade(x[:end], 0, 25)


def _body(m, rng, g_hit, at, out):
    """Frame or stock answering a knock: a low knock and a damped ring."""
    place(out, [(thud(rng, 90 + 90 / m.size, 0.022, 0.15), at, 0.55 * m.heft * g_hit),
                (synth.modal(n_(0.12), [m.body_f * (1 + 0.03 * rng.standard_normal()), m.body_f * 2.4], [1, 0.4], [0.03, 0.016]), at, 0.25 * g_hit)])


def mag_out(g):
    m = M[g]

    def fn(rng, i):
        out = np.zeros(n_(0.55))
        s = jit(rng, 1.0, 0.06)
        slide = m.mag_slide * s
        if m.mag in ("drum", "box", "curved", "stick"):
            pass
        # a hand closes on the grip and the thumb finds the release
        place(out, [(cloth(rng, 0.07, 300, 2400, 1.0), 0.0, 0.22)])
        t_rel = 0.045 * s
        place(out, [(tap(rng, m.size * 0.7, m.hard, 0.012, 1100, 5200), t_rel, 0.8)])
        _body(m, rng, 0.45, t_rel, out)
        # the magazine runs out of the well, picking up speed once it is past the catch
        t_sl = t_rel + 0.03
        sc = scrape(rng, slide, m.scrape_f[0], m.scrape_f[1], 0.7, lambda t: t ** 0.9 * 0.9 + 0.1, m.body_f * 0.5, 0.6)
        place(out, [(sc, t_sl, 0.55)])
        place(out, [(loose_rounds(rng, slide + 0.1, m.rounds, 0.3 * m.size ** 0.3, 1.0, m.hollow), t_sl, 0.45 if m.rounds else 0.0)])
        t_free = t_sl + slide
        # clear of the well: a pop of air, a last tick of the lips, and the weight in the hand
        place(out, [(air_puff(rng, 0.03, 700 / m.size, 1.0), t_free - 0.004, 0.25),
                    (tap(rng, m.size * 0.9, m.hard * 0.6, 0.01), t_free, 0.55)])
        if m.mag == "drum":   # a drum swings: a hollow tin knock as it leaves
            place(out, [(synth.modal(n_(0.14), [480, 1010, 1730], [1, 0.5, 0.3], [0.05, 0.03, 0.02], rng, 0.01), t_free, 0.35)])
        if g == "heron":      # the long box comes out clean, with a brass lip ring
            place(out, [(synth.modal(n_(0.2), [2350, 3900], [1, 0.4], [0.08, 0.05], rng, 0.01), t_free, 0.15)])
        return _end(out)
    return fn


def mag_in(g):
    m = M[g]

    def fn(rng, i):
        out = np.zeros(n_(0.6))
        s = jit(rng, 1.0, 0.06)
        slide = m.mag_slide * 0.7 * s
        place(out, [(cloth(rng, 0.08, 300, 2400, 1.0), 0.0, 0.22)])
        # the new magazine finds the well and slides home, slowing as the lips grip
        t0 = 0.05 * s
        sc = scrape(rng, slide, m.scrape_f[0], m.scrape_f[1], 0.55, lambda t: 0.85 - 0.6 * t ** 2, m.body_f * 0.5, 0.5)
        place(out, [(sc, t0, 0.45)])
        if m.rounds:
            place(out, [(loose_rounds(rng, slide, max(2, m.rounds // 2), 0.28, 1.0, m.hollow), t0, 0.3)])
        t_seat = t0 + slide
        if m.seat == "rock":
            # front hook, a beat, then the rear of the magazine rocks up and the catch bites
            place(out, [(tap(rng, m.size * 0.6, m.hard, 0.008), t_seat - 0.07, 0.55)])
            _body(m, rng, 0.4, t_seat - 0.07, out)
            t_seat += 0.012
        place(out, [(tap(rng, m.size * 1.0, m.hard, 0.016, 900, 5500), t_seat, 1.0),
                    (tap(rng, m.size * 0.5, m.hard, 0.006, 1800, 7000), t_seat + 0.011 * (1 + 0.2 * rng.random()), 0.65)])
        _body(m, rng, 1.0, t_seat, out)
        if m.rounds:
            place(out, [(loose_rounds(rng, 0.1, max(2, m.rounds // 3), 0.3, 1.0, m.hollow), t_seat + 0.01, 0.4)])
        if m.mag == "drum":
            place(out, [(synth.modal(n_(0.15), [480, 1010, 1730], [1, 0.5, 0.3], [0.06, 0.035, 0.02], rng, 0.01), t_seat, 0.4)])
        return _end(out)
    return fn


def charge(g):
    m = M[g]

    def fn(rng, i):
        out = np.zeros(n_(0.8))
        s = jit(rng, 1.0, 0.07)
        back = m.stroke * s
        place(out, [(cloth(rng, 0.06, 300, 2200, 1.0), 0.0, 0.22)])
        t0 = 0.04
        # the pull back: friction rising then easing, a spring and sear teeth
        prof = (lambda t: np.sin(np.pi * t ** 0.7) * 0.9 + 0.1) if m.charge != "bolt" else (lambda t: 0.45 + 0.4 * np.sin(np.pi * t))
        sc = scrape(rng, back, m.scrape_f[0] * 0.8, m.scrape_f[1], 0.7 if m.charge != "bolt" else 0.25, prof, m.body_f * 0.6, 0.7)
        place(out, [(sc, t0, 0.6)])
        if m.teeth:
            place(out, [(ratchet(rng, back, m.teeth * 1.3, m.teeth * 0.7, m.size * 0.6, 1.0, m.hard), t0, 0.5)])
        t_back = t0 + back
        if g == "tern":
            place(out, [(synth.modal(n_(0.1), [3100, 5200], [1, 0.4], [0.04, 0.02], rng, 0.01), t_back - 0.02, 0.1)])   # slide spring sings
        if g == "kestrel" or g == "adder":
            # a return spring winding: a thin, quick metallic buzz
            place(out, [(ratchet(rng, back, 160, 110, 0.35, 1.0, 0.9), t0, 0.15)])
        # the back stop, then a breath of nothing while the hand lets go
        place(out, [(tap(rng, m.size * 1.15, m.hard, 0.02, 700, 5000), t_back, 0.7)])
        _body(m, rng, 0.8, t_back, out)
        hold = (0.05 if m.charge != "bolt" else 0.07) * (1 + 0.2 * rng.random())
        t_fw = t_back + hold
        # forward: a fast short slide, then the big hit when it strips a round and locks
        fw = scrape(rng, 0.045, m.scrape_f[0], m.scrape_f[1], 0.4, lambda t: 0.4 + 0.6 * t ** 1.5, m.body_f * 0.6, 0.55)
        place(out, [(fw, t_fw, 0.5)])
        t_slam = t_fw + 0.045
        place(out, [(tap(rng, m.size * 1.2, m.hard, 0.024, 700, 5200), t_slam, 1.1),
                    (tap(rng, m.size * 0.7, m.hard, 0.01, 1500, 7000), t_slam + 0.006, 0.6)])
        _body(m, rng, 1.2, t_slam, out)
        place(out, [(synth.modal(n_(0.35), [m.body_f * 1.8, m.body_f * 3.1], [1, 0.5], [0.09 * m.size, 0.05 * m.size], rng, 0.01), t_slam, 0.18)])
        if m.charge == "bolt":     # a bolt turns down into its lugs: a second, lower click
            place(out, [(tap(rng, m.size * 0.9, m.hard, 0.012, 600, 3500), t_slam + 0.07, 0.8),
                        (synth.modal(n_(0.4), [2050, 3300], [1, 0.45], [0.16, 0.1], rng, 0.01), t_slam, 0.12)])
        if g in ("adder", "harrier", "boar"):
            place(out, [(loose_rounds(rng, 0.09, 3, 0.4, 1.0, 0.0), t_slam + 0.01, 0.35)])   # loose parts settle
        return _end(out)
    return fn


def rook_shell_in(rng, i):
    out = np.zeros(n_(0.35))
    place(out, [(cloth(rng, 0.05, 300, 2400, 1.0), 0.0, 0.2)])
    t0 = 0.035 * jit(rng, 1.0, 0.1)
    # the shell's brass head meets the loading gate, then the hull slides under the carrier and the shell stop catches it
    place(out, [(tap(rng, 0.7, 0.75, 0.014, 1500, 5000), t0, 0.7),
                (thud(rng, 330, 0.011, 0.07), t0 + 0.002, 0.45)])
    place(out, [(scrape(rng, 0.055, 700, 3500, 0.5, lambda t: 0.6 + 0.3 * t, 260, 0.5), t0 + 0.012, 0.35)])
    t_stop = t0 + 0.07
    place(out, [(tap(rng, 0.45, 0.8, 0.007, 1700, 6000), t_stop, 0.8), (thud(rng, 210, 0.016, 0.09), t_stop, 0.5)])
    place(out, [(synth.modal(n_(0.18), [430, 910, 1320], [1, 0.5, 0.3], [0.06, 0.04, 0.03], rng, 0.01), t_stop, 0.22)])   # the tube
    return _end(out)


def rook_pump(rng, i):
    m = M["rook"]
    out = np.zeros(n_(0.85))
    place(out, [(cloth(rng, 0.07, 200, 1800, 1.0), 0.0, 0.25)])
    t0 = 0.04
    back = 0.11 * jit(rng, 1.0, 0.08)
    # wood slides on steel: lower and rougher than a rifle's scrape, with the action bars clicking past the shell stop
    place(out, [(scrape(rng, back, 450, 3600, 0.85, lambda t: 0.5 + 0.5 * np.sin(np.pi * t), 240, 0.8), t0, 0.7),
                (ratchet(rng, back, 55, 38, 0.8, 1.0, 0.5), t0, 0.35)])
    t_back = t0 + back
    place(out, [(tap(rng, 1.35, 0.7, 0.03, 600, 4200), t_back, 0.85), (thud(rng, 110, 0.04, 0.2), t_back, 0.8)])
    place(out, [(synth.modal(n_(0.35), [250, 520, 880, 1330], [1, 0.8, 0.5, 0.3], [0.07, 0.05, 0.035, 0.025], rng, 0.01), t_back, 0.2)])  # twin tubes
    # the empty hull flicks out of the port: its own sound is the case cue; here only the carrier lifting
    place(out, [(tap(rng, 0.6, 0.7, 0.008, 1300, 5500), t_back + 0.04, 0.45)])
    t_fw = t_back + 0.075 * jit(rng, 1.0, 0.1)
    fw = 0.095 * jit(rng, 1.0, 0.08)
    place(out, [(scrape(rng, fw, 500, 3800, 0.8, lambda t: 0.3 + 0.7 * t ** 1.4, 260, 0.8), t_fw, 0.7)])
    t_slam = t_fw + fw
    place(out, [(tap(rng, 1.45, 0.85, 0.032, 550, 4800), t_slam, 1.1), (thud(rng, 100, 0.05, 0.22), t_slam, 1.0),
                (tap(rng, 0.7, 0.8, 0.01, 1400, 6000), t_slam + 0.012, 0.6)])      # lock-up
    place(out, [(synth.modal(n_(0.45), [250, 520, 880, 1330], [1, 0.8, 0.5, 0.3], [0.09, 0.065, 0.045, 0.03], rng, 0.01), t_slam, 0.28)])
    return _end(out)


def _register_reloads():
    for g in ("tern", "adder", "harrier", "kestrel", "boar", "heron"):
        cue(f"gun.{g}.reload.mag_out", "gun.mech", variations=3, trim_db=-2.0)(mag_out(g))
        cue(f"gun.{g}.reload.mag_in", "gun.mech", variations=3, trim_db=0.0)(mag_in(g))
        cue(f"gun.{g}.reload.charge", "gun.mech", variations=3, trim_db=0.0)(charge(g))
    cue("gun.rook.reload.shell_in", "gun.mech", variations=3, trim_db=-3.0)(rook_shell_in)
    cue("gun.rook.reload.pump", "gun.mech", variations=3, trim_db=0.0)(rook_pump)


# ── dry fire ───────────────────────────────────────────────────────────────────────────────────────────────────

def dry(g):
    m = M[g]

    def fn(rng, i):
        out = np.zeros(n_(0.4))
        s = jit(rng, 1.0, 0.05)
        t = 0.004
        if g == "adder":
            # open bolt: the bolt itself runs forward and shuts on nothing, with the wire stock rattling after it
            place(out, [(scrape(rng, 0.02, 1200, 6000, 0.5, lambda u: 0.3 + 0.7 * u, 1400, 0.5), t, 0.45)])
            t += 0.02
            place(out, [(tap(rng, 1.0, 0.9, 0.02, 800, 5200), t, 1.0), (thud(rng, 130, 0.025, 0.12), t, 0.7),
                        (synth.modal(n_(0.14), [1800 * s, 3600 * s], [1, 0.6], [0.05, 0.035], rng, 0.01), t, 0.3)])
            place(out, [(loose_rounds(rng, 0.06, 3, 0.4, 1.0, 0.0), t + 0.012, 0.3)])
        elif g == "rook":
            # the hammer falls on a firing pin inside a long hollow receiver; the tube and the stock answer
            place(out, [(tap(rng, 0.9, 0.7, 0.012, 1000, 5000), t, 0.9), (thud(rng, 150, 0.03, 0.12), t + 0.001, 0.6)])
            place(out, [(synth.modal(n_(0.3), [345, 700, 1090], [1, 0.6, 0.35], [0.1, 0.07, 0.05], rng, 0.01), t, 0.35)])
        elif g == "tern":
            place(out, [(tap(rng, 0.5, 1.0, 0.007, 1800, 8000), t, 0.9)])
            place(out, [(tap(rng, 0.4, 1.0, 0.004, 2400, 9000), t + 0.0035, 0.45), (thud(rng, 260, 0.014, 0.06), t + 0.001, 0.3)])
            place(out, [(synth.modal(n_(0.12), [2900 * s, 4500 * s], [1, 0.5], [0.03, 0.02], rng, 0.01), t, 0.2)])
        elif g == "heron":
            # a long, clean striker fall with a faint ring from the bolt and the scope tube
            place(out, [(tap(rng, 0.8, 0.95, 0.012, 1200, 6500), t, 0.9), (thud(rng, 190, 0.03, 0.12), t, 0.6)])
            place(out, [(synth.modal(n_(0.35), [1550 * s, 2750 * s, 960 * s], [1, 0.5, 0.4], [0.12, 0.08, 0.1], rng, 0.01), t, 0.3)])
        elif g == "boar":
            place(out, [(tap(rng, 1.4, 0.6, 0.02, 700, 4200), t, 1.0), (thud(rng, 120, 0.045, 0.18), t, 0.9)])
            place(out, [(synth.modal(n_(0.25), [520 * s, 1240 * s], [1, 0.4], [0.08, 0.04], rng, 0.01), t, 0.25)])
        elif g == "kestrel":
            place(out, [(tap(rng, 0.8, 1.0, 0.009, 1500, 7500), t, 0.9), (thud(rng, 200, 0.02, 0.1), t, 0.45)])
            place(out, [(synth.modal(n_(0.2), [1600 * s, 3300 * s], [1, 0.5], [0.07, 0.04], rng, 0.01), t, 0.22)])
        else:  # harrier
            place(out, [(tap(rng, 1.0, 0.85, 0.014, 1000, 5600), t, 0.95), (thud(rng, 160, 0.03, 0.14), t, 0.7)])
            place(out, [(synth.modal(n_(0.25), [1050 * s, 2900 * s], [1, 0.45], [0.07, 0.04], rng, 0.01), t, 0.25)])
        return _end(out)
    return fn


# ── swapping to the weapon ────────────────────────────────────────────────────────────────────────────────────────

def select(g):
    m = M[g]

    def fn(rng, i):
        out = np.zeros(n_(0.5))
        s = jit(rng, 1.0, 0.06)
        if g == "tern":
            # out of a leather holster: a rising hiss of leather on steel, then the little clack of the grip meeting the hand
            place(out, [(cloth(rng, 0.14 * s, 200, 2600, 1.0, lambda u: u ** 0.8 * (1 - u * 0.2), 0.7), 0.0, 0.5),
                        (scrape(rng, 0.05, 1500, 6000, 0.4, None, None, 0.4), 0.07, 0.25),
                        (tap(rng, 0.5, 0.8, 0.01), 0.15 * s, 0.5), (thud(rng, 190, 0.02, 0.08), 0.15 * s, 0.35)])
        else:
            # off the shoulder on its sling: strap on cloth, the swivel jingling, a palm slap on the handguard, the grip taking weight
            place(out, [(cloth(rng, 0.2 * s, 150, 1700, 1.0, lambda u: np.sin(np.pi * u) ** 0.9, 0.9), 0.0, 0.55)])
            for k in range(3):
                place(out, [(tap(rng, 0.25 + 0.1 * rng.random(), 0.9, 0.03, 2500, 9000, 8), 0.05 + 0.12 * rng.random() + 0.04 * k, 0.28 * (1 - 0.2 * k))])
            t = 0.17 * s
            place(out, [(cloth(rng, 0.05, 600, 3200, 1.0), t - 0.02, 0.25), (thud(rng, 150, 0.02, 0.1), t, 0.45 * m.heft),
                        (tap(rng, m.size * 0.9, m.hard * 0.8, 0.012), t + 0.012, 0.55)])
            _body(m, rng, 0.5, t + 0.012, out)
            if g == "harrier":        # rope-wrapped bar creaking in a fist
                place(out, [(cloth(rng, 0.1, 500, 2200, 1.0, None, 1.0), t - 0.03, 0.2)])
            if g == "heron":          # skeleton stock wire and the folded bipod tapping its clips
                place(out, [(synth.modal(n_(0.25), [780, 1630, 2740], [1, 0.5, 0.3], [0.09, 0.06, 0.04], rng, 0.01), t, 0.18),
                            (tap(rng, 0.4, 0.8, 0.02), t + 0.05, 0.3)])
            if g == "boar":
                place(out, [(thud(rng, 95, 0.05, 0.2), t + 0.005, 0.5)])   # timber cheeks knocking the forearm
        return _end(out)
    return fn


def _register_rest():
    for g in M:
        cue(f"gun.{g}.dry", "gun.dry", variations=2)(dry(g))
        cue(f"gun.{g}.select", "gun.mech", variations=2, trim_db=-5.0)(select(g))


# ── spent cases ───────────────────────────────────────────────────────────────────────────────────────────────────

CASE = {
    # ring modes (Hz), relative amps, decay s, gap to second bounce s, bounces on a hard floor, level
    "c9": dict(f=[5600, 9200, 12500], a=[1, 0.55, 0.25], tau=0.040, hop=0.07, bounce=4, level=0.8, dia=0.9),
    "c545": dict(f=[4300, 6900, 10200], a=[1, 0.6, 0.3], tau=0.060, hop=0.085, bounce=4, level=0.9, dia=0.8),
    "c556": dict(f=[4050, 6600, 9800], a=[1, 0.6, 0.3], tau=0.062, hop=0.085, bounce=4, level=0.9, dia=0.8),
    "c762": dict(f=[3600, 5900, 8700], a=[1, 0.6, 0.3], tau=0.070, hop=0.095, bounce=3, level=1.0, dia=1.0),
    "c762r": dict(f=[2900, 4750, 7500], a=[1, 0.65, 0.3], tau=0.085, hop=0.105, bounce=3, level=1.2, dia=1.3),
    "c12": dict(f=[1250, 2350, 3900], a=[1, 0.6, 0.3], tau=0.020, hop=0.115, bounce=3, level=1.4, dia=2.0),
}


def _plate(rng, n, mul=1.0):
    """A sheet of steel the case lands on: it rings in its own broad modes."""
    f, a = synth.inharmonic_modes(430.0 * mul, 10, 1.25, rng, 0.06)
    return synth.modal(n, f, a, 0.10 * (0.4 + rng.random(len(f))), rng, 0.0) * 0.25


def _hit(rng, c, surf, amp, size_s):
    """One landing of a case on a surface, amplitude amp (it falls with each bounce)."""
    n = n_(0.22 if surf in ("metal", "timber") else 0.14)
    ring_mul = {"concrete": 1.0, "metal": 1.0, "timber": 0.28, "gravel": 0.4, "soft": 0.03}[surf]
    # a thin brass tube has many modes, and each landing excites a different mix of them, so no two clinks share a pitch
    f0 = c["f"][0] * (1 + 0.03 * rng.standard_normal())
    k = np.arange(6)
    fr = f0 * np.array([1.0, 1.62, 2.3, 3.05, 4.1, 5.4]) * (1 + 0.025 * rng.standard_normal(6))
    am = np.array([1.0, 0.7, 0.55, 0.4, 0.3, 0.2]) * (0.25 + rng.random(6))
    ring = synth.modal(n, fr, am, c["tau"] * (1 - 0.1 * k) * (0.6 + 0.8 * rng.random(6)))
    x = ring * ring_mul
    if surf == "concrete":
        x += 0.5 * synth.click(n, rng, 6000, 0.0012) + 0.3 * filt.bp(white(rng, n), 2000, 9000, 1) * env.exp_env(n, 0.004)
    elif surf == "metal":
        x += _plate(rng, n) * 0.8 + 0.3 * synth.click(n, rng, 7000, 0.0008)
    elif surf == "timber":
        x += 0.9 * filt.bp(white(rng, n), 350, 1700, 1) * env.exp_env(n, 0.011, 0.0003)
        x += synth.modal(n, [210 * (1 + 0.05 * rng.standard_normal()), 390], [0.5, 0.25], [0.03, 0.02])
    elif surf == "gravel":
        gn = n_(0.07)
        x[:gn] += synth.grains(rng, gn, 900, 1800, 7500, 0.0004, 0.003, 0.5) * env.exp_env(gn, 0.02) * 0.6
        x += 0.5 * filt.bp(white(rng, n), 250, 1400, 1) * env.exp_env(n, 0.009, 0.0004)
    else:
        x += 1.0 * filt.bp(white(rng, n), 90, 700, 2) * env.exp_env(n, 0.014, 0.0008)
        th = thud(rng, 150, 0.014, 0.1)[:n]
        x[:len(th)] += 0.25 * th
    return x * amp * size_s


def case(cal, surf):
    c = CASE[cal]

    def fn(rng, i):
        n = n_(1.1)
        out = np.zeros(n)
        size_s = 1.0
        hop = c["hop"] * jit(rng, 1.0, 0.15)
        nb = c["bounce"] if surf not in ("soft",) else (1 if rng.random() < 0.6 else 2)
        if surf == "timber":
            nb = max(2, nb - 1)
        if surf == "gravel":
            nb = min(nb, 3)
        r = {"concrete": 0.62, "metal": 0.60, "timber": 0.5, "gravel": 0.45, "soft": 0.4}[surf] * (1 + 0.1 * rng.standard_normal())
        t, a = 0.0, 1.0
        for k in range(nb):
            place(out, [(_hit(rng, c, surf, a, size_s), t, 1.0)])
            t += hop * (r ** k) * (1 + 0.1 * rng.standard_normal())
            a *= r * (1.15 - 0.2 * rng.random())
        t_last = t
        if surf != "soft":
            if cal == "c12":
                # a hull rolls: a low irregular rumble pulsing at its roll rate, losing speed
                dur = 0.35 if surf != "gravel" else 0.2
                m = n_(dur)
                tt = core.t_(m)
                rate = 18.0 * (1 - 0.7 * tt / dur)
                phase = np.cumsum(rate) / core.SR
                roll = filt.bp(white(rng, m), 160, 1800 if surf != "timber" else 900, 1) * (0.5 + 0.5 * np.sin(2 * np.pi * phase)) ** 2 * env.exp_env(m, dur / 2.5, 0.01)
                place(out, [(roll, t_last * 0.9, 0.5 * (0.5 if surf == "gravel" else 1.0))])
            else:
                # the settling rattle: a case tipping on its rim ticks faster and fainter, like a coin spinning down
                k, dt, a2 = 0, 0.045 * jit(rng, 1.0, 0.2), 0.45 * (0.5 if surf in ("gravel", "timber") else 1.0)
                tt = t_last + 0.03
                while dt > 0.0035 and tt < 1.0 and a2 > 0.02:
                    place(out, [(_hit(rng, c, surf, 1.0, 1.0)[:n_(0.05)], tt, a2)])
                    tt += dt
                    dt *= 0.78
                    a2 *= 0.8
        out *= c["level"]
        return _end(out)
    return fn


CASE_TRIM = {"c9": -4.0, "c545": -2.5, "c556": -2.5, "c762": -1.5, "c762r": 0.0, "c12": 1.0}   # dB under the group's peak level


def _register_cases():
    for cal in CASE:
        for surf in ("concrete", "metal", "timber", "gravel", "soft"):
            trim = CASE_TRIM[cal] + {"soft": -5.0, "gravel": -1.5, "timber": -1.0}.get(surf, 0.0)
            cue(f"case.{cal}.{surf}", "case", variations=3, trim_db=trim)(case(cal, surf))


_register_reloads()
_register_rest()
_register_cases()
