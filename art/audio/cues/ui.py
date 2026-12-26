"""Interface sounds: vitreous enamel plates, latches, rubber and brass stamps, cloth, brass tags, a tide gauge. ART_BIBLE section 9:
nothing here is a tone or a beep. Every sound is a short contact between real-feeling things, and every number is drawn from the
cue's rng so the two variations of a sound are two takes, not a copy."""
import numpy as np

from ..lib import core, env, filt, synth
from ..lib.core import n_
from . import cue
from .foley import (_snap, bn, buf, finish, hit, knock, ping, put, rattle, rustle, scrape, thud, tick, whoosh, wrapped)


def plate_arrive(rng, i):
    """A heavy enamel plate set down on its frame: weight first, then the glassy ring of the enamel."""
    b = buf(0.7)
    put(b, thud(rng, 85 * rng.uniform(0.9, 1.1), 0.2, 0.05), 0.0, 1.0)
    put(b, knock(rng, 150 * rng.uniform(0.9, 1.1), 0.3, 0.7, (1.0, 1.8, 2.7, 3.9), 0.4), 0.0, 0.7)
    put(b, hit(rng, 900, 6500, 0.3, 0.07, 11, 1.3, 0.5), 0.002, 0.4)
    put(b, tick(rng, 2500, 8000, 0.002), 0.03 + 0.02 * rng.random(), 0.2)      # a fixing seating
    return finish(b, 50.0, 60.0, 14.0)


def plate_leave(rng, i):
    b = buf(0.5)
    put(b, scrape(rng, 0.11, 1800, 3, 1.4), 0.0, 0.35)
    put(b, hit(rng, 700, 5500, 0.2, 0.05, 9, 1.3, 0.4), 0.06, 0.4)
    put(b, thud(rng, 110, 0.1, 0.03), 0.07, 0.4)
    return finish(b, 60.0, 50.0, 14.0)


def tick_(rng, i):
    b = buf(0.1)
    put(b, tick(rng, 1700 * rng.uniform(0.85, 1.2), 5600, 0.0014, 0.03), 0.0, 1.0)
    put(b, knock(rng, 520 * rng.uniform(0.9, 1.15), 0.05, 0.3, (1.0, 2.1, 3.3), 0.0), 0.0, 0.35)
    return finish(b, 150.0, 20.0, 12.0)


def latch(on, rng, i):
    b = buf(0.3)
    if on:      # lever over, spring, the catch drops home
        put(b, tick(rng, 1200, 4000, 0.003), 0.0, 0.4)
        put(b, _snap(rng, 1.1), 0.025, 1.0)
        put(b, thud(rng, 140, 0.08, 0.02), 0.03, 0.4)
    else:       # catch lifted, lever swings back and rests
        put(b, hit(rng, 1500, 6000, 0.07, 0.011, 6, 1.3, 0.8), 0.0, 0.6)
        put(b, tick(rng, 2000, 6500, 0.002), 0.045, 0.35)
        put(b, thud(rng, 180, 0.05, 0.012), 0.05, 0.25)
    return finish(b, 100.0, 30.0, 13.0)


def stamp(kind, rng, i):
    """A rubber stamp onto paper over a steel desk. deploy: firm; extract: lighter with a brass tap; dead: heavy and dull."""
    b = buf(0.8)
    heavy = kind == "dead"
    put(b, thud(rng, (62 if heavy else 105) * rng.uniform(0.92, 1.08), 0.25 if heavy else 0.14, 0.07 if heavy else 0.04), 0.0, 1.0)
    put(b, rustle(rng, 0.06, 1200, 7000, 700, shape="decay"), 0.0, 0.5)           # paper and ink pad
    put(b, knock(rng, 190 if not heavy else 120, 0.12, 0.8, (1.0, 1.7, 2.6), 0.3), 0.0, 0.5)
    if kind == "extract":
        put(b, hit(rng, 2200, 8000, 0.12, 0.025, 7, 1.3, 0.6), 0.002, 0.45)
    if heavy:
        put(b, hit(rng, 150, 2800, 0.5, 0.13, 12, 1.35, 0.2), 0.0, 0.35)          # the desk answering
        put(b, rattle(rng, 0.25, 4, 600, 3500, 0.04), 0.05, 0.15)
    else:
        put(b, scrape(rng, 0.05, 2500, 3, 1.5), 0.1 + 0.03 * rng.random(), 0.12)  # lifted off
    return finish(b, 40.0, 60.0, 14.0)


def cloth_swipe(rng, i):
    d = rng.uniform(0.17, 0.26)
    b = buf(d)
    put(b, rustle(rng, d, 600, 4800, 420, (0.0005, 0.004), "swell"), 0.0, 1.0)
    put(b, whoosh(rng, d, 250, 1800), 0.0, 0.3)
    return finish(b, 120.0, 40.0, 14.0)


def tag(rng, i):
    b = buf(0.6)
    f = rng.uniform(2800, 3500)
    put(b, ping(rng, f, 0.045, ((1.0, 1.0), (2.45, 0.5), (4.6, 0.3)), 0.004, 0.3), 0.0, 1.0)
    put(b, ping(rng, f * rng.uniform(1.05, 1.25), 0.03, ((1.0, 1.0), (2.45, 0.4)), 0.004, 0.2), 0.045 + 0.03 * rng.random(), 0.6)
    return finish(b, 300.0, 40.0, 14.0)


def coins(buying, rng, i):
    """Marks are brass and tin tokens. Buying drops a few into a tin; selling slides a stack across and taps it square."""
    b = buf(0.9)
    k = int(rng.integers(3, 5))
    if buying:
        t0 = 0.0
        for j in range(k):
            put(b, ping(rng, rng.uniform(2200, 3600), 0.05, ((1.0, 1.0), (2.3, 0.5), (4.4, 0.3)), 0.004, 0.3), t0, 0.8)
            put(b, hit(rng, 1200, 6000, 0.1, 0.02, 7, 1.3, 0.6), t0, 0.5)
            t0 += rng.uniform(0.05, 0.11)
        put(b, rattle(rng, 0.3, 4, 2500, 8000, 0.03), t0, 0.3)
    else:
        put(b, scrape(rng, 0.14, 3800, 4, 1.4), 0.0, 0.4)
        put(b, rattle(rng, 0.16, 5, 2500, 7500, 0.03, decay=False), 0.0, 0.5)
        for j in range(2):
            put(b, ping(rng, rng.uniform(2500, 3300), 0.05, ((1.0, 1.0), (2.3, 0.5)), 0.004, 0.3), 0.18 + 0.07 * j, 0.6)
    return finish(b, 300.0, 50.0, 14.0)


def deny(rng, i):
    """A latch that will not take: a dull knock, then another, softer."""
    b = buf(0.4)
    put(b, knock(rng, 210 * rng.uniform(0.9, 1.1), 0.14, 1.6, (1.0, 1.6, 2.5), 0.5), 0.0, 1.0)
    put(b, tick(rng, 800, 2500, 0.003), 0.0, 0.3)
    put(b, knock(rng, 195 * rng.uniform(0.9, 1.1), 0.12, 1.6, (1.0, 1.6, 2.5), 0.4), 0.085 + 0.015 * rng.random(), 0.65)
    return finish(b, 80.0, 40.0, 13.0)


def hitmarker(kind, rng, i):
    """Felt more than heard: a very short low knock with a small tick on top. Head is higher and sharper, armour has metal in it,
    a kill is two beats."""
    b = buf(0.25)
    f = {"normal": 120, "head": 170, "armor": 140, "kill": 90}[kind] * rng.uniform(0.93, 1.08)
    put(b, thud(rng, f, 0.05, 0.012), 0.0, 1.0)
    if kind == "armor":
        put(b, hit(rng, 2500, 8500, 0.09, 0.02, 7, 1.3, 0.6), 0.0, 0.55)
    else:
        put(b, tick(rng, 2000 if kind != "head" else 3500, 6000 if kind != "head" else 9000, 0.0011, 0.02), 0.0, 0.5)
    if kind == "kill":
        put(b, thud(rng, f * 0.85, 0.07, 0.016), 0.075, 1.0)
        put(b, tick(rng, 1500, 5000, 0.0012, 0.02), 0.075, 0.4)
    return finish(b, 60.0, 15.0, 10.0)


def progress_loop(rng, i):
    """The tide gauge float ticking up a notch four times a second over a faint wash: a brass ratchet, not a beep."""
    L = 2.0
    n = n_(L)
    b = buf(L + 0.3)
    for j in range(8):
        put(b, hit(rng, 1800, 5500, 0.05, 0.007, 5, 1.25, 0.8) * (0.8 + 0.2 * (j % 2)), j * L / 8 + 0.004 * rng.standard_normal() + 0.01, 0.7 * rng.uniform(0.85, 1.0))
        put(b, knock(rng, 380, 0.06, 0.3, (1.0, 2.2, 3.4), 0.0), j * L / 8 + 0.01, 0.25)
    x = wrapped(b, n)
    wash = core.shaped_noise(rng, n, lambda f: 1.0 / (1.0 + (f / 700) ** 2) / (1.0 + (150 / f) ** 2), rms=0.03)
    wash *= 0.6 + 0.4 * np.sin(2 * np.pi * np.arange(n) / n)
    return x * 0.5 + wash


def extract_loop(rng, i):
    """Holding at the water's edge: one slow swell of surf on shingle and a low hull knock per loop."""
    L = 3.2
    n = n_(L)
    t = np.arange(n) / n
    swell = 0.18 + 0.82 * np.sin(np.pi * t) ** 2
    surf = core.shaped_noise(rng, n, lambda f: 1.0 / np.sqrt(f) / (1.0 + (f / 2500) ** 2) / (1.0 + (180 / f) ** 2), rms=0.1) * swell
    hiss = core.shaped_noise(rng, n, lambda f: 1.0 / (1.0 + (f / 7000) ** 2) / (1.0 + (2500 / f) ** 2), rms=0.04) * swell ** 3
    b = buf(L + 0.6)
    put(b, thud(rng, 52, 0.4, 0.1), 0.55 * L, 0.18)
    put(b, knock(rng, 110, 0.4, 1.2, (1.0, 1.9, 2.8), 0.1), 0.55 * L, 0.05)
    return surf + hiss + wrapped(b, n)


def extract_done(rng, i):
    """The Authority's own seal on the trip: a heavy stamp, a gate bolt run home, then the water settling."""
    b = buf(3.0)
    put(b, thud(rng, 70, 0.3, 0.08), 0.0, 1.0)
    put(b, knock(rng, 140, 0.25, 1.0, (1.0, 1.7, 2.6), 0.3), 0.0, 0.5)
    put(b, rustle(rng, 0.06, 1200, 7000, 700, shape="decay"), 0.0, 0.4)
    put(b, scrape(rng, 0.3, 1500, 2.5, 0.8), 0.42, 0.35)                              # the bolt travelling
    put(b, hit(rng, 200, 3200, 0.8, 0.2, 13, 1.35, 0.5) + thud(rng, 55, 0.3, 0.07) * 0.8, 0.74, 0.9)
    put(b, _snap(rng, 1.2), 0.9, 0.5)
    m = n_(2.0)
    wash = core.shaped_noise(rng, m, lambda f: 1.0 / np.sqrt(f) / (1.0 + (f / 2000) ** 2) / (1.0 + (200 / f) ** 2), rms=0.04)
    put(b, wash * np.sin(np.pi * np.linspace(0, 1, m) ** 0.7) ** 2, 1.0, 1.0)
    return finish(b, 40.0, 400.0, 15.0)


def _register():
    cue("ui.plate.arrive", "ui", variations=2)(plate_arrive)
    cue("ui.plate.leave", "ui", variations=2)(plate_leave)
    cue("ui.tick", "ui", variations=2)(tick_)
    cue("ui.latch.on", "ui", variations=2)(lambda rng, i: latch(True, rng, i))
    cue("ui.latch.off", "ui", variations=2)(lambda rng, i: latch(False, rng, i))
    for k in ("deploy", "extract", "dead"):
        cue(f"ui.stamp.{k}", "ui", variations=2)(lambda rng, i, k=k: stamp(k, rng, i))
    cue("ui.cloth.swipe", "ui", variations=2)(cloth_swipe)
    cue("ui.tag", "ui", variations=2)(tag)
    cue("ui.buy", "ui", variations=2)(lambda rng, i: coins(True, rng, i))
    cue("ui.sell", "ui", variations=2)(lambda rng, i: coins(False, rng, i))
    cue("ui.deny", "ui", variations=2)(deny)
    for k in ("normal", "head", "armor", "kill"):
        cue(f"ui.hit.{k}", "ui", variations=2)(lambda rng, i, k=k: hitmarker(k, rng, i))
    cue("ui.loop.progress", "ui.loop", variations=1)(progress_loop)
    cue("ui.loop.extract", "ui.loop", variations=1)(extract_loop)
    cue("raid.extract.done", "ui", variations=1)(extract_done)


_register()
