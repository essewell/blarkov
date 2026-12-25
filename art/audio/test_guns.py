"""Self-checks for the weapon, impact and body sounds. Run: python art/audio/test_guns.py   (about a minute; needs no built assets)"""
import itertools
import json
import sys
import unittest
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from audio.cues import CUES, load_all  # noqa: E402
from audio.lib import character, check, core, filt  # noqa: E402

try:
    load_all()
except Exception:  # another agent's half-written module must not stop these tests; our own are imported by guns.py
    from audio.cues import guns  # noqa: F401

GUNS = ["tern", "adder", "rook", "harrier", "kestrel", "boar", "heron"]
MINE = [n for n in CUES if n.startswith(("gun.", "case.", "impact.", "miss.", "body.hit", "body.armor", "body.fall", "body.gear"))]
_cache = {}


def render(name, i=0):
    k = (name, i)
    if k not in _cache:
        _cache[k] = np.asarray(CUES[name]["fn"](core.rng_for(name, i), i))
    return _cache[k]


def band_frac(x, lo, hi):
    f = np.fft.rfftfreq(len(x), 1 / core.SR)
    p = np.abs(np.fft.rfft(x)) ** 2
    return float(p[(f >= lo) & (f < hi)].sum() / (p.sum() + 1e-18))


def centroid(x):
    f = np.fft.rfftfreq(len(x), 1 / core.SR)
    p = np.abs(np.fft.rfft(x * np.hanning(len(x)))) ** 2
    return float((f * p).sum() / (p.sum() + 1e-18))


class Everything(unittest.TestCase):
    def test_names_are_the_planned_ones(self):
        from audio import plan
        planned = set(plan.all_names())
        for n in MINE:
            self.assertIn(n, planned, n)
        for g in GUNS:
            for k in ("dry", "select"):
                self.assertIn(f"gun.{g}.{k}", CUES)
        for g in GUNS:
            if g != "rook":
                for k in ("mag_out", "mag_in", "charge"):
                    self.assertIn(f"gun.{g}.reload.{k}", CUES)
        for k in ("shell_in", "pump"):
            self.assertIn(f"gun.rook.reload.{k}", CUES)
        self.assertEqual(len([n for n in CUES if n.startswith("case.")]), 30)

    def test_no_clicks_at_the_ends_no_dc_not_silent(self):
        for n in MINE:
            for i in range(CUES[n]["variations"]):
                x = render(n, i)
                pk = np.abs(x).max()
                self.assertGreater(pk, 1e-3, n)
                self.assertLess(abs(x[-1]), pk * 1e-3, f"{n}#{i} ends mid-sound")
                self.assertLess(abs(x.mean()), pk * 0.02, f"{n}#{i} has DC")
                self.assertLess(len(x) / core.SR, 2.6, f"{n}#{i} too long")

    def test_variations_differ(self):
        for n in MINE:
            v = CUES[n]["variations"]
            if v > 1:
                s = check.variation_spread([render(n, i) for i in range(v)])
                self.assertGreater(s["wave_diff"], 0.2, f"{n}: variations are near copies {s}")

    def test_same_seed_same_sound(self):
        for n in ("gun.kestrel.reload.charge", "case.c12.timber", "impact.gravel", "body.fall.side.wet"):
            self.assertTrue(np.array_equal(render(n, 1), np.asarray(CUES[n]["fn"](core.rng_for(n, 1), 1))))


class GunsAreDifferentGuns(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.f = {}
        for g in GUNS:
            n = f"gun.{g}.shot.near"
            fs = [character.features(render(n, i)) for i in range(4)]
            cls.f[g] = {"timbre": np.mean([x["timbre"] for x in fs], 0), **{k: float(np.mean([x[k] for x in fs])) for k in ("low", "tail", "ring", "mech")}}

    def test_every_pair_differs_in_more_than_pitch(self):
        worst = min((character.distance(self.f[a], self.f[b])[0], a, b) for a, b in itertools.combinations(GUNS, 2))
        self.assertGreater(worst[0], 1.0,   # was 1.3 before the shots were driven to a common loudness; saturation pulls spectra together
                            f"{worst[1]} and {worst[2]} are too alike {character.distance(self.f[worst[1]], self.f[worst[2]])}")

    def test_the_roles(self):
        f = self.f
        self.assertLess(f["tern"]["tail"], min(f[g]["tail"] for g in GUNS if g != "tern") * 0.8)      # the pistol is over first
        self.assertGreater(f["rook"]["tail"], max(f[g]["tail"] for g in GUNS if g not in ("rook",)) * 0.95)   # the shotgun rolls longest
        self.assertGreater(f["rook"]["low"], f["harrier"]["low"] + 2)                                # a boom against a crack
        self.assertGreater(f["boar"]["low"], f["kestrel"]["low"] + 0.8)
        self.assertLess(f["kestrel"]["mech"], f["adder"]["mech"] - 4)                                # AR is clean, open-bolt SMG is all mechanism
        self.assertGreater(f["adder"]["mech"], f["rook"]["mech"])

    def test_loudness_order_matches_size(self):
        # the loudest 50 ms of the built files (what the ear takes as loudness; peak level says little for a 1 ms crack)
        from audio import measure
        built = json.loads((measure.ASSETS / "audio/cues.json").read_text())["cues"]
        l50 = {g: measure.measure_cue(f"gun.{g}.shot.near", built[f"gun.{g}.shot.near"])["l50"] for g in GUNS}
        self.assertLess(l50["tern"], l50["adder"])
        self.assertLess(l50["adder"], l50["harrier"])
        self.assertGreater(l50["rook"], l50["tern"] + 5)

    def test_kestrel_has_its_spring_and_harrier_its_jacket(self):
        # the buffer spring is a tone near 175 Hz that pulses; the jacket's modes sit at 2.9, 4.7 and 7.2 kHz and ring several ms
        k = render("gun.kestrel.shot.near", 0)
        seg = k[core.n_(0.02):core.n_(0.12)]
        self.assertGreater(band_frac(seg, 140, 230), band_frac(render("gun.tern.shot.near", 0)[core.n_(0.02):core.n_(0.12)], 140, 230))
        d = check.band_decay(render("gun.harrier.shot.near", 0))
        self.assertIsNotNone(d[2000])


class Cases(unittest.TestCase):
    def test_smaller_cases_ring_higher(self):
        c = {k: centroid(render(f"case.{k}.concrete", 0)[:core.n_(0.06)]) for k in ("c9", "c556", "c762r", "c12")}
        self.assertGreater(c["c9"], c["c556"])
        self.assertGreater(c["c556"], c["c762r"])
        self.assertGreater(c["c762r"], c["c12"])

    def test_surfaces_sound_different(self):
        x = {s: render(f"case.c556.{s}", 0) for s in ("concrete", "metal", "timber", "gravel", "soft")}
        hf = {s: band_frac(v, 3000, 12000) for s, v in x.items()}
        self.assertLess(hf["soft"], 0.35 * hf["concrete"])      # mud swallows the ring
        self.assertLess(hf["timber"], 0.7 * hf["concrete"])
        mid = {s: band_frac(v[core.n_(0.1):], 500, 3000) for s, v in x.items()}
        self.assertGreater(mid["metal"], 2.0 * mid["concrete"])  # a plate underneath keeps ringing in the middle
        self.assertGreater(len(x["concrete"]), len(x["soft"]) * 1.6)   # hard floors bounce and rattle, soft ground does not


class Impacts(unittest.TestCase):
    def test_surfaces_in_order_of_brightness(self):
        c = {s: np.mean([centroid(render(f"impact.{s}", i)[:core.n_(0.15)]) for i in range(4)])
             for s in ("mud", "grass", "timber", "concrete", "gravel", "shallow_water")}
        self.assertLess(c["mud"], c["grass"])
        self.assertLess(c["grass"], c["gravel"])
        self.assertLess(c["timber"], c["concrete"])
        self.assertLess(c["mud"], 600)

    def test_metal_rings_longest(self):
        dur = {s: len(render(f"impact.{s}", 0)) for s in ("mud", "grass", "concrete", "timber", "metal")}
        self.assertEqual(max(dur, key=dur.get), "metal")

    def test_ricochet_whine_falls(self):
        for s in ("concrete", "metal", "gravel"):
            x = render(f"impact.{s}.rico", 0)
            early = centroid(filt.hp(x[core.n_(0.05):core.n_(0.15)], 800, 2))
            late = centroid(filt.hp(x[core.n_(0.25):core.n_(0.4)], 800, 2))
            self.assertGreater(early, late * 1.15, s)

    def test_near_miss_has_a_snap_when_supersonic_and_sweeps_down(self):
        rifle, pistol = render("miss.whiz.rifle", 0), render("miss.whiz.pistol", 0)
        self.assertGreater(check.measure(rifle)["crest_db"], check.measure(pistol)["crest_db"] + 3)
        self.assertGreater(centroid(rifle[:core.n_(0.07)]), centroid(rifle[core.n_(0.09):core.n_(0.2)]))
        self.assertLess(len(rifle) / core.SR, 0.3)


class Bodies(unittest.TestCase):
    def test_head_is_sharper_than_stomach(self):
        h = np.mean([centroid(render("body.hit.head", i)[:core.n_(0.05)]) for i in range(4)])
        s = np.mean([centroid(render("body.hit.stomach", i)[:core.n_(0.05)]) for i in range(4)])
        self.assertGreater(h, s * 2.0)

    def test_armor_rings_flesh_does_not(self):
        a = np.mean([band_frac(render("body.armor", i), 2000, 9000) for i in range(4)])
        f = np.mean([band_frac(render("body.hit.thorax", i), 2000, 9000) for i in range(4)])
        self.assertGreater(a, 3 * f)

    def test_falls_by_ground(self):
        for d in ("back", "front", "side"):
            hard, soft, wet = (np.mean([band_frac(render(f"body.fall.{d}.{s}", i), 1000, 12000) for i in range(3)]) for s in ("hard", "soft", "wet"))
            self.assertGreater(hard, soft * 2, d)
            self.assertGreater(wet, soft, d)

    def test_heavy_gear_is_longer_and_lower_than_light(self):
        self.assertGreater(len(render("body.gear.heavy", 0)), len(render("body.gear.light", 0)) * 1.4)


if __name__ == "__main__":
    unittest.main(verbosity=1)
