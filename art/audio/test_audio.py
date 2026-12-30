"""Self-checks for the sound pipeline. Run: python art/audio/test_audio.py   (about a minute; needs the built assets)"""
import json
import sys
import unittest
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from audio import groups, plan  # noqa: E402
from audio.cues import load_all  # noqa: E402
from audio.lib import check, core, filt, io, loop, loud  # noqa: E402

ASSETS = Path(__file__).resolve().parents[2] / "app/src/main/assets"
CUES = load_all()


def render(name, i=0):
    return np.asarray(CUES[name]["fn"](core.rng_for(name, i), i))


class Loudness(unittest.TestCase):
    def test_full_scale_sine_is_minus_3_lufs(self):  # BS.1770: a 997 Hz mono sine at 0 dBFS reads -3.01 LUFS
        t = core.t_(core.SR * 2)
        self.assertAlmostEqual(loud.lufs(np.sin(2 * np.pi * 997 * t)), -3.01, delta=0.15)

    def test_limiter_respects_ceiling(self):
        x = np.random.default_rng(1).standard_normal(core.SR) * 0.6
        self.assertLessEqual(loud.true_peak_db(loud.limit(x, -1.0)), -0.99)

    def test_normalise_hits_target(self):
        x = np.random.default_rng(2).standard_normal(core.SR * 2) * 0.05
        y, _, _ = loud.normalise(x, "lufs", -30.0)
        self.assertAlmostEqual(loud.lufs(y), -30.0, delta=0.2)


class Filters(unittest.TestCase):
    def test_circular_keeps_period(self):
        x = core.shaped_noise(np.random.default_rng(3), core.SR * 2, lambda f: 1 / f)
        y = loop.circular(lambda a: filt.hp(a, 40, 2), x)
        self.assertLess(loop.seam_report(y)["jump_over_typical"], 4.0)
        self.assertGreater(loop.seam_report(filt.hp(x, 40, 2))["jump_over_typical"], loop.seam_report(y)["jump_over_typical"] * 0.5)


class Harrier(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.near = [render("gun.harrier.shot.near", i) for i in range(4)]
        cls.far = render("gun.harrier.shot.far", 0)
        cls.indoor = render("gun.harrier.shot.indoor", 0)

    def test_same_seed_same_sound(self):
        self.assertTrue(np.array_equal(self.near[0], render("gun.harrier.shot.near", 0)))

    def test_crack_attack_under_a_millisecond(self):
        for x in self.near:
            self.assertLess(check.measure(x)["attack_ms"], 1.0)

    def test_highs_die_first(self):
        d = check.band_decay(self.near[0])
        self.assertLess(d[8000], d[1000])
        self.assertLess(d[4000], d[250] + 1)
        cs = [c for _, _, c in check.centroid_over_time(self.near[0]) if c]
        self.assertGreater(cs[0], 3 * cs[-1])

    def test_far_is_duller_and_longer(self):
        near, far = check.balance(self.near[0]), check.balance(self.far)
        self.assertLess(far[8000], near[8000] - 8)
        self.assertGreater(check.measure(self.far)["dur_s"], check.measure(self.near[0])["dur_s"] - 0.2)

    def test_indoor_has_a_fuller_tail(self):
        def tail_share(x):
            m = np.abs(x); return float(np.sum(m[core.n_(0.1):core.n_(0.4)] ** 2) / np.sum(m ** 2))
        self.assertGreater(tail_share(self.indoor), tail_share(self.near[0]) * 0.8)

    def test_variations_differ(self):
        sp = check.variation_spread(self.near)
        self.assertGreater(sp["wave_diff"], 0.3)
        self.assertGreater(sp["spec_diff_db"], 1.0)


class Concrete(unittest.TestCase):
    def test_gaits_differ_in_loudness_order_and_timing(self):
        creep, walk, sprint = (render(f"step.concrete.{g}") for g in ("creep", "walk", "sprint"))
        self.assertLess(check.measure(creep)["crest100_db"], check.measure(walk)["crest100_db"] + 10)
        self.assertGreater(check.measure(creep)["dur_s"], check.measure(sprint)["dur_s"])

    def test_variations_differ(self):
        sp = check.variation_spread([render("step.concrete.walk", i) for i in range(6)])
        self.assertGreater(sp["wave_diff"], 0.3)


class Surfaces(unittest.TestCase):
    def test_each_surface_sounds_different(self):
        cents = {}
        for s in ("mud", "grass", "gravel", "concrete", "timber", "metal", "shallow_water"):
            x = render(f"step.{s}.walk")
            b = check.balance(x)
            cents[s] = sum(f * 10 ** (v / 10) for f, v in b.items()) / sum(10 ** (v / 10) for v in b.values())
        v = sorted(cents.values())
        self.assertGreater(min(b / a for a, b in zip(v, v[1:])), 1.03, cents)  # no two surfaces share a spectral balance
        self.assertLess(cents["mud"], cents["gravel"])
        self.assertLess(cents["timber"], cents["metal"] * 1.5)


class WindBed(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.x = render("bed.wind.open")

    def test_stereo_loop_without_seam(self):
        self.assertEqual(self.x.shape[0], 2)
        r = loop.seam_report(self.x)
        self.assertLess(r["jump_over_typical"], 3.0)

    def test_lows_coherent_highs_not(self):
        def corr(lo, hi):
            a, b = filt.bp(self.x[0], lo, hi, 2), filt.bp(self.x[1], lo, hi, 2)
            return float(np.corrcoef(a, b)[0, 1])
        self.assertGreater(corr(30, 120), corr(2000, 6000) + 0.2)

    def test_gusts_move_the_loudness(self):
        m = np.abs(self.x).mean(0)
        w = core.n_(0.5)
        blocks = np.array([m[i:i + w].mean() for i in range(0, len(m) - w, w)])
        self.assertGreater(blocks.max() / blocks.min(), 2.0)


class Manifest(unittest.TestCase):
    def test_cues_json_matches_disk_and_groups(self):
        m = json.loads((ASSETS / "audio/cues.json").read_text())
        self.assertEqual(set(m["groups"]), set(groups.G))
        total = 0
        for name, c in m["cues"].items():
            self.assertIn(name, CUES, f"{name} is built but no longer registered")
            self.assertIn(c["group"], m["groups"])
            for f in c["files"]:
                p = ASSETS / f
                self.assertTrue(p.exists(), f)
                total += p.stat().st_size
            self.assertEqual(len(c["files"]), CUES[name]["variations"] if CUES[name]["variations"] > 1 else 1)
        self.assertLess(total / 1e6, 25.0)

    def test_every_registered_cue_is_in_the_plan(self):
        planned = set(plan.all_names())
        self.assertEqual([n for n in CUES if n not in planned], [])

    def test_ogg_decodes_to_about_the_stated_length(self):
        m = json.loads((ASSETS / "audio/cues.json").read_text())
        for name in ("gun.harrier.shot.near", "step.concrete.walk", "bed.wind.open"):
            c = m["cues"][name]
            for f, n in zip(c["files"], c["samples"]):
                got = io.read_audio(ASSETS / f).shape[-1]
                self.assertGreaterEqual(got, n if c["loop"] else n - 128, f)  # loops are never short
                self.assertLessEqual(got, n + 1024, f)


if __name__ == "__main__":
    unittest.main(verbosity=2)
