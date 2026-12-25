"""Mix groups: what the engine needs to know to play a cue without guessing.

priority 0..100: when the voice limit is hit, the lowest priority (then the quietest, then the oldest) is stolen.
max: voices of this group at once, all cues of the group together.
bus: sfx | foley | voice | world | ui | music (the engine owns one gain per bus and the settings screen the sound and music sliders).
norm: how the files are levelled when built. peak = true peak in dBTP; lufs = integrated loudness (beds and music), limited to -1 dBTP.
q: libvorbis quality. loop: true for beds. Short sounds are mono, beds and music are stereo.
"""

G = {
    # name:            bus,      prio, max, norm,            q
    "gun.shot":       ("sfx",    90, 16, ("peak", -1.0), 4.5),
    "gun.mech":       ("sfx",    72, 6, ("peak", -4.0), 4.0),
    "gun.dry":        ("sfx",    78, 2, ("peak", -8.0), 3.5),
    "case":           ("sfx",    28, 6, ("peak", -12.0), 3.0),
    "impact":         ("sfx",    62, 8, ("peak", -8.0), 4.0),
    "miss":           ("sfx",    82, 4, ("peak", -9.0), 4.0),
    "body.hit":       ("sfx",    86, 6, ("peak", -6.0), 4.0),
    "body.fall":      ("sfx",    66, 4, ("peak", -5.0), 3.5),
    "body.gear":      ("foley",  40, 4, ("peak", -14.0), 3.0),
    "step":           ("foley",  52, 10, ("lufs", -30.0), 3.5),
    "gear":           ("foley",  46, 8, ("lufs", -38.0), 3.0),
    "voice.bark":     ("voice",  76, 4, ("peak", -6.0), 3.5),
    "voice.player":   ("voice",  96, 2, ("peak", -6.0), 3.5),
    "heart":          ("voice",  60, 1, ("peak", -6.0), 3.0),
    "bell":           ("world",  100, 2, ("peak", -2.0), 4.0),
    "door":           ("foley",  62, 4, ("peak", -6.0), 3.5),
    "box":            ("foley",  56, 3, ("peak", -8.0), 3.5),
    "search":         ("foley",  50, 3, ("peak", -14.0), 3.0),
    "item":           ("foley",  47, 4, ("peak", -12.0), 3.0),
    "med":            ("foley",  66, 2, ("peak", -10.0), 3.0),
    "sluice":         ("world",  88, 2, ("peak", -3.0), 3.5),
    "prop":           ("world",  34, 3, ("peak", -10.0), 3.0),
    "ani":            ("world",  26, 3, ("peak", -10.0), 3.0),
    "dist.gun":       ("sfx",    42, 3, ("peak", -4.0), 3.5),
    "ripple":         ("sfx",    20, 1, ("peak", -20.0), 2.0),
    "bed.wind":       ("world",  20, 3, ("lufs", -36.0), 2.5),
    "bed.water":      ("world",  20, 5, ("lufs", -36.0), 2.5),
    "bed.rain":       ("world",  22, 4, ("lufs", -33.0), 2.5),
    "bed.int":        ("world",  18, 3, ("lufs", -34.0), 2.5),
    "bed.machine":    ("world",  24, 3, ("lufs", -34.0), 2.5),
    "bed.far":        ("world",  16, 2, ("lufs", -36.0), 2.5),
    "ir":             ("world",   0, 0, ("peak", -1.0), 4.0),
    "ui":             ("ui",    100, 6, ("peak", -8.0), 4.0),
    "ui.loop":        ("ui",    100, 1, ("peak", -14.0), 3.5),
    "music":          ("music", 100, 2, ("lufs", -22.0), 3.5),
}

LOOPS = {"bed.wind", "bed.water", "bed.rain", "bed.int", "bed.machine", "bed.far", "ui.loop"}
STEREO = {"bed.wind", "bed.water", "bed.rain", "bed.int", "bed.machine", "bed.far", "music", "ir"}


def as_json():
    return {name: {"bus": b, "priority": p, "maxVoices": m, "normMode": nm[0], "normLevel": nm[1], "quality": q,
                   "loop": name in LOOPS, "stereo": name in STEREO}
            for name, (b, p, m, nm, q) in G.items()}
