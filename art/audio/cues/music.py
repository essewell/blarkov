"""Music: low bowed strings, a harmonium and struck metal, in D minor. Used rarely; silence is the default.

The pieces share one small motif, the "slack water" figure: a rising fourth from A to D, up a third to F, a step down
(F E D), and an answer that climbs on to Bb and falls back to A (the sigh). Every piece is that figure in a different state:

    title      (105 s loop, 48 bpm, 21 bars)  stillness, the figure alone, a chorale, a build to one great bell, silence, a thin return
    hideout    (120 s loop, 48 bpm, 24 bars)  the figure in a warm small room, a lift to F major, near silence, the figure again
    deploy     (6 s)    plate strike, the sigh Bb to A on the cello, harmonium fifth, a far bell: going out
    extract    (8 s)    cellos climbing D A D, the harmonium turning D minor to D major for a moment, one bell: relief, lightly
    death      (10 s)   one great bell, a harmonium chord that sags as its bellows die, a cello that stops
    last3      (60 s loops, 72 bpm, 18 bars, two layers)  base: bass drone shifting D to Eb, reed cluster, plates; pulse: spiccato
               ostinato rising D, F, A with struck ticks. Same length and tempo, so the engine can start both together and fade the
               pulse in and out.

Notes come from the score lists below; instruments are in lib/instr.py, the player in lib/score.py. Players are humanised
(timing, vibrato, intonation, bow changes), loops are folded so the tails run into the start, and each bus goes through one
of the synthesized rooms (circular convolution for loops, so the room tail wraps too).
"""
import numpy as np

from ..lib import core, filt, loop, loud
from ..lib.score import Clock, Piece, mix, music_ir, play
from . import cue

# a sheet of steel rings at f0 * k**1.55: with f0 = 75 Hz its second mode is on A3 (220 Hz) and its third near D4, not on G#
PLATE = 75.0

CHORD = {
    "Dm": ["D3", "A3", "D4", "F4"], "Bb": ["Bb2", "F3", "Bb3", "D4"], "Gm": ["G2", "D3", "G3", "Bb3"],
    "A": ["A2", "E3", "A3", "C#4"], "F": ["F3", "A3", "C4", "F4"], "C": ["C3", "G3", "C4", "E4"],
    "Dsus": ["D3", "A3", "E4"], "Dmaj": ["D3", "A3", "D4", "F#4"], "clash": ["D3", "A3", "Eb4"],
}

# the figure, as (beats from the phrase start, pitch, beats long, dynamics 0..1)
ANTECEDENT = [(0, "A2", 3.2, .34), (3.2, "D3", 1.3, .36), (4.5, "F3", 2.0, .40), (6.5, "E3", 1.0, .38), (7.5, "D3", 2.6, .36)]
CONSEQUENT = [(11, "A2", 2.5, .38), (13.5, "D3", 1.2, .40), (14.7, "F3", 1.3, .42), (16, "G3", 1.5, .45), (17.5, "Bb3", 4.0, .50)]


def ev(inst, c, bar, beat, p, beats, d, **kw):
    return dict(inst=inst, t=c.t(bar, beat), p=p, dur=c.beats(beats), d=d, **kw)


def line(inst, c, bar, notes, scale=1.0, **kw):
    return [ev(inst, c, bar, off, p, b, d * scale, **kw) for off, p, b, d in notes]


def chord(c, bar, name, beats, d, beat=0.0, **kw):
    return ev("reed", c, bar, beat, CHORD[name], beats, d, **kw)


def _master(a):
    """Low strings carry most of their energy under 150 Hz, where a phone speaker gives up: thin the bottom and lift the upper
    harmonics so the music is there on a small speaker too, without turning it bright."""
    a = filt.hp(a, 28, 2)
    a = filt.low_shelf(a, 110, -5.0)
    a = filt.high_shelf(a, 700, 5.5)
    return filt.peak_eq(a, 2800, 2.0, 0.8)


def _finish(piece, events, name, rooms, fade_s=0.0):
    """rooms: {bus: (kind, rts, wet_energy, wet_db, dry_db)}."""
    rng = core.rng_for(name + ".room", 0)
    play(piece, events, name)
    sends = {}
    for bus, (kind, rts, energy, wet_db, dry_db) in rooms.items():
        sends[bus] = (music_ir(kind, rng, rts, energy), wet_db, dry_db)
    out = mix(piece, sends)
    out = out - out.mean(axis=1, keepdims=True)
    # a loop must be filtered round the circle, or the filter's start-up leaves a step at the seam
    out = loop.circular(_master, out) if piece.loop else _master(out)
    if fade_s:
        out = core.fade(out, 15, fade_s * 1000)
    return out


# ------------------------------------------------------------------------------------------------- title

def title_score():
    c = Clock(48)
    e = []
    # bass drone: one long bow per chord root, the last one runs through the loop seam into the first
    e += [ev("bass", c, 1, 2, "D1", 36, .30, attack=2.5, release=2.0),
          ev("bass", c, 10, 2, "A1", 9, .40, attack=1.5, release=1.5), ev("bass", c, 12, 3, "A1", 10, .58, attack=1.5, release=1.5),
          ev("bass", c, 15, 0, "D1", 30, .66, attack=0.4, release=2.5)]
    # the figure alone, then the answer rising to Bb, the sigh to A, and a first step towards the dominant
    e += line("cello", c, 3, ANTECEDENT + CONSEQUENT, vib_cents=0)
    e += line("cello", c, 3, [(21.5, "A3", 3.0, .42)], vib_cents=8)
    e += line("cello", c, 9, [(0.5, "D3", 3.0, .45), (3.5, "F3", 2.0, .48), (5.5, "E3", 2.7, .45)], vib_cents=10)
    # harmonium: a soft fifth, then a chorale of one chord per bar
    e += [chord(c, 6, "Dsus", 10, .18, beat=2, attack=1.2)]
    for bar, name, d in ((7, "Bb", .30), (8, "Gm", .32), (9, "Dm", .34), (10, "A", .38), (11, "Gm", .45), (12, "A", .52), (13, "Bb", .60)):
        e.append(chord(c, bar, name, 4.3, d, attack=0.3))
    e += [chord(c, 14, "A", 4.6, .70, attack=0.2), chord(c, 15, "Dm", 6.0, .75, attack=0.1, release=1.2)]
    # the build: higher cello, vibrato deepening, plate and bell marking the bars
    e += line("cello", c, 11, [(0, "D4", 3.0, .55), (3, "F4", 1.0, .60), (4, "G4", 2.0, .65), (6, "A4", 2.0, .70), (8, "Bb4", 3.0, .78),
                               (11, "A4", 1.0, .72), (12, "Bb4", 4.0, .90)], vib_cents=18, attack=0.35)
    e += line("cello", c, 15, [(0, "A4", 2.5, .85), (2.5, "F4", 1.5, .60), (4, "D4", 3.0, .35)], vib_cents=20)
    for bar, d in ((11, .35), (12, .45), (13, .60), (14, .75)):
        e.append(ev("plate", c, bar, 0, "D2", 4, d, decay=2.6))
    e += [ev("bell", c, 12, 2, "A3", 8, .50, decay=5.5), ev("bell", c, 14, 2, "A3", 8, .70, decay=6.0),
          ev("bell", c, 15, 0, "D3", 14, 1.0, decay=10.0, hard=.85), ev("plate", c, 15, 0, "D2", 6, .90, decay=4.0)]
    # before and after: single points in the quiet
    e += [ev("pipe", c, 6, 0, "A4", 4, .25), ev("bell", c, 7, 0, "D3", 8, .38, decay=7.0), ev("pipe", c, 17, 0, "D5", 4, .30),
          ev("bell", c, 19, 0, "D3", 10, .38, decay=8.0), ev("pipe", c, 21, 2, "A4", 4, .18)]
    # the return: the figure again, quieter, left open on E
    e += [chord(c, 17, "Dm", 7.6, .28, attack=0.8, release=1.5), chord(c, 19, "Bb", 6.0, .26, attack=0.8, release=1.5)]
    e += line("cello", c, 17, [(2, "A2", 3.0, .25), (5.5, "D3", 2.5, .27), (8.2, "F3", 3.0, .28), (11.5, "E3", 4.5, .22)], vib_cents=0)
    return c, e


@cue("music.title", "music", variations=1, play_db=0.0, loop=True, bpm=48, bars=21, key="D minor", seconds=105.0)
def title(rng, i):
    c, e = title_score()
    p = Piece(105.0, True, 12.0)
    return _finish(p, e, "music.title", {
        "str": ("stairwell", [3.6, 3.0, 2.0, 0.9], 0.22, -7.0, -1.0), "reed": ("stairwell", [3.4, 2.8, 1.8, 0.8], 0.22, -8.0, -1.0),
        "metal": ("stairwell", [3.8, 3.2, 2.2, 1.0], 0.26, -5.0, 0.0)})


# ------------------------------------------------------------------------------------------------- hideout

def hideout_score():
    c = Clock(48)
    e = []
    e += [ev("bass", c, 1, 0, "D2", 24, .24, attack=2.0, release=1.5), ev("bass", c, 23, 0, "D2", 10, .26, attack=2.5, release=1.5)]
    for bar, name in ((1, "Dm"), (3, "F"), (5, "C")):
        e.append(chord(c, bar, name, 6.8, .30, beat=0.3, attack=0.5, release=0.8))
    e += [ev("pipe", c, 2, 3, "A4", 4, .20, decay=3.0), ev("pipe", c, 5, 3, "A4", 4, .20, decay=3.0)]
    e += line("cello", c, 7, ANTECEDENT + [(11, "A2", 2.5, .36), (13.5, "D3", 1.2, .38), (14.7, "F3", 1.3, .40), (16, "G3", 1.5, .42),
                                           (17.5, "A3", 4.0, .42), (21.5, "D3", 2.5, .30)], scale=0.95, vib_cents=10, bright=0.8)
    for bar, name in ((7, "Dm"), (9, "Bb"), (11, "Gm")):
        e.append(chord(c, bar, name, 8.0, .32, attack=0.5, release=1.0))
    e += line("cello", c, 13, [(0, "A3", 3.0, .40), (3, "C4", 1.0, .42), (4, "D4", 3.0, .45), (7, "F4", 1.0, .46), (8, "E4", 2.0, .42),
                               (10, "D4", 2.0, .40), (12, "C4", 3.5, .38)], vib_cents=12, bright=0.85)
    for bar, name in ((13, "F"), (14, "C"), (15, "Bb")):
        e.append(chord(c, bar, name, 4.4, .38, attack=0.4))
    e.append(chord(c, 16, "Dm", 5.5, .36, attack=0.4, release=1.2))
    e += [ev("bell", c, 17, 0, "D3", 10, .30, decay=8.0), ev("pipe", c, 17, 1, "D4", 4, .25), ev("pipe", c, 18, 3, "F4", 4, .22),
          ev("pipe", c, 19, 2, "A3", 4, .22), chord(c, 18, "clash", 9, .16, attack=1.5, release=1.5)]
    e += [chord(c, 21, "Dm", 6.5, .30, attack=0.6, release=1.2), chord(c, 23, "Dm", 9.0, .26, attack=0.8, release=2.0)]
    e += line("cello", c, 21, [(5, "A2", 3.0, .30), (8.2, "D3", 2.0, .32), (10.5, "F3", 4.0, .30)], vib_cents=8, bright=0.8)
    e.append(ev("bass", c, 17, 0, "D2", 20, .22, attack=2.0, release=1.5))
    return c, e


@cue("music.hideout", "music", variations=1, play_db=0.0, loop=True, bpm=48, bars=24, key="D minor", seconds=120.0)
def hideout(rng, i):
    c, e = hideout_score()
    p = Piece(120.0, True, 10.0)
    return _finish(p, e, "music.hideout", {
        "str": ("timber", [1.1, 1.0, 0.6, 0.25], 0.18, -6.0, -1.0), "reed": ("timber", [1.0, 0.9, 0.55, 0.22], 0.16, -7.0, -1.0),
        "metal": ("timber", [1.3, 1.1, 0.7, 0.3], 0.2, -5.0, 0.0)})


# ------------------------------------------------------------------------------------------------- stings

def deploy_score():
    c = Clock(60)
    return c, [ev("plate", c, 1, 0, PLATE, 5, .85, decay=2.6), ev("bass", c, 1, 0.15, "D1", 4.6, .55, attack=1.2, release=1.0),
               ev("cello", c, 1, 0.5, "Bb3", 1.6, .50, attack=0.5, release=0.6, vib_cents=8),
               ev("cello", c, 1, 2.0, "A3", 3.0, .45, attack=0.3, release=0.8, vib_cents=8),
               chord(c, 1, "Dsus", 3.8, .40, beat=0.9, attack=0.5), ev("bell", c, 1, 2.5, "D3", 3.5, .40, decay=5.0),
               ev("pipe", c, 1, 4.2, "A4", 1.8, .20)]


@cue("music.deploy", "music", variations=1, play_db=-3.0, bpm=60, seconds=6.0, key="D minor")
def deploy(rng, i):
    c, e = deploy_score()
    return _finish(Piece(6.0, False, 0.0), e, "music.deploy", {
        "str": ("estuary", [2.4, 1.9, 1.0, 0.4], 0.12, -6.0, -1.0), "reed": ("estuary", [2.4, 1.9, 1.0, 0.4], 0.12, -7.0, -1.0),
        "metal": ("estuary", [2.4, 1.9, 1.0, 0.4], 0.14, -5.0, 0.0)}, fade_s=1.4)


def extract_score():
    c = Clock(60)
    return c, [ev("bass", c, 1, 0, "D1", 6.0, .40, attack=1.5, release=1.2),
               ev("cello", c, 1, 0.2, "D3", 3.6, .35, attack=1.2, release=0.8, vib_cents=8),
               ev("cello", c, 1, 2.4, "A3", 3.2, .55, attack=0.9, release=0.8, vib_cents=12),
               ev("cello", c, 1, 4.3, "D4", 3.0, .75, attack=0.8, release=1.0, vib_cents=16),
               chord(c, 1, "Dm", 3.8, .45, beat=0.8, attack=0.8), chord(c, 1, "Dmaj", 3.4, .65, beat=4.2, attack=0.45, release=1.0),
               ev("bell", c, 1, 5.2, "A4", 2.8, .75, decay=5.0), ev("pipe", c, 1, 5.9, "D5", 2.1, .30)]


@cue("music.extract", "music", variations=1, play_db=-3.0, bpm=60, seconds=8.0, key="D minor")
def extract(rng, i):
    c, e = extract_score()
    return _finish(Piece(8.0, False, 0.0), e, "music.extract", {
        "str": ("estuary", [2.6, 2.1, 1.1, 0.45], 0.14, -6.0, -1.0), "reed": ("estuary", [2.6, 2.1, 1.1, 0.45], 0.14, -7.0, -1.0),
        "metal": ("estuary", [2.6, 2.1, 1.1, 0.45], 0.16, -5.0, 0.0)}, fade_s=1.6)


def death_score():
    c = Clock(60)
    return c, [ev("bell", c, 1, 0, "D3", 10.0, 1.0, decay=8.0, hard=.8), ev("plate", c, 1, 0, "D2", 6.0, .80, decay=3.0),
               chord(c, 1, "Dm", 7.0, .60, beat=0.1, attack=0.1, release=2.0, sag=0.85),
               ev("cello", c, 1, 0.6, "D3", 4.5, .35, attack=1.5, release=2.5, vib_cents=6)]


@cue("music.death", "music", variations=1, play_db=-3.0, bpm=60, seconds=10.0, key="D minor")
def death(rng, i):
    c, e = death_score()
    return _finish(Piece(10.0, False, 0.0), e, "music.death", {
        "str": ("stairwell", [3.4, 2.8, 1.8, 0.8], 0.24, -5.0, -1.0), "reed": ("stairwell", [3.4, 2.8, 1.8, 0.8], 0.24, -6.0, -1.0),
        "metal": ("stairwell", [3.6, 3.0, 2.0, 0.9], 0.26, -4.0, 0.0)}, fade_s=2.5)


# ------------------------------------------------------------------------------------------------- the last three minutes

LAST3_BPM = 72


def last3_base_score():
    c = Clock(LAST3_BPM)
    e = [ev("bass", c, 1, 0, "D1", 24, .50, attack=2.5, release=2.5), ev("bass", c, 7, 0, "Eb1", 12, .52, attack=2.0, release=2.5),
         ev("bass", c, 10, 0, "D1", 36, .55, attack=2.0, release=2.5)]
    for bar in (2, 6, 11, 15):
        e.append(chord(c, bar, "clash", 7.5, .38, beat=0.0, attack=0.9, release=1.2, sag=0.1))
    e += [ev("plate", c, 3, 2, PLATE, 5, .55, decay=3.5), ev("plate", c, 9, 0, PLATE, 5, .65, decay=3.5),
          ev("plate", c, 14, 3, PLATE, 5, .70, decay=3.5), ev("bell", c, 17, 2, "A3", 14, .50, decay=9.0)]
    return c, e


def last3_pulse_score():
    c = Clock(LAST3_BPM)
    e = []
    eighth = 0.5
    plan = {1: ("D3", "Eb3"), 5: ("D3", "C3"), 9: ("F3", "E3"), 13: ("A3", "Bb3")}
    for start, (main, nb) in plan.items():
        for bar in range(start, start + 4):
            level = 0.34 + 0.05 * ((bar - 1) // 4) + 0.02 * (bar - start)
            for k in range(8):
                p = nb if (k == 7 or (k == 3 and bar % 2 == 0)) else main
                accent = 1.25 if k % 4 == 0 else 1.0
                e.append(ev("cello", c, bar, k * eighth, p, 0.42, min(0.95, level * accent), attack=0.02, release=0.08, vel=0.72,
                            vib_cents=0, bow_changes=False, scoop=0.3))
    for bar in range(1, 17):
        d = 0.22 + 0.014 * bar
        for beat in (0, 2):
            e.append(ev("pipe", c, bar, beat, "A5", 1.0, d, decay=0.5, hard=.9))
        e.append(ev("knock", c, bar, 3, "G3", 0.3, d * 1.1))
    e += [ev("pipe", c, 17, 0, "A5", 1.0, .30, decay=0.5), ev("knock", c, 17, 2, "G3", 0.3, .3)]
    return c, e


def _last3(name, score):
    c, e = score()
    p = Piece(60.0, True, 8.0)
    return _finish(p, e, name, {
        "str": ("tin", [2.6, 2.8, 2.4, 1.4], 0.30, -9.0, -1.0), "reed": ("tin", [2.6, 2.8, 2.4, 1.4], 0.30, -9.0, -1.0),
        "metal": ("tin", [2.4, 2.8, 2.4, 1.6], 0.35, -6.0, 0.0)})


@cue("music.last3.base", "music", variations=1, play_db=-9.0, loop=True, bpm=LAST3_BPM, bars=18, key="D minor", seconds=60.0, layer="base")
def last3_base(rng, i):
    return _last3("music.last3.base", last3_base_score)


@cue("music.last3.pulse", "music", variations=1, play_db=-9.0, loop=True, bpm=LAST3_BPM, bars=18, key="D minor", seconds=60.0, layer="pulse",
     trim_db=-4.0, pair_with="music.last3.base")
def last3_pulse(rng, i):
    return _last3("music.last3.pulse", last3_pulse_score)


@cue("music.last3", "music", variations=1, play_db=-9.0, loop=True, bpm=LAST3_BPM, bars=18, key="D minor", seconds=60.0, layer="mix",
     made_of=["music.last3.base", "music.last3.pulse"])
def last3_mix(rng, i):
    """Both layers summed at the levels the engine would give them, for an engine that plays one music file at a time (the
    raid audio asks for music.last3). The layers are rendered again from their own names, so this is exactly base + pulse."""
    base = last3_base(rng, i)
    pulse = last3_pulse(rng, i)
    base = base * 10 ** ((-22.0 - loud.lufs(base)) / 20)
    pulse = pulse * 10 ** ((-26.0 - loud.lufs(pulse)) / 20)
    return base + pulse
