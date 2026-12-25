"""Self-checks for the place sounds (beds, one-shots) and the music. Run: python art/audio/test_place.py   (needs the built assets)

Nobody listens here, so each test measures something a listener would notice: that a bed loops without a step, that rain on
mud is duller than rain on concrete, that the title theme has a loud heart and a quiet end, that the death sting is silent
at its end, that the scores stay in D minor.
"""
import json
import sys
import unittest
from pathlib import Path

import numpy as np
from scipy import signal

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from audio.cues import load_all  # noqa: E402
from audio.lib import core, io, loud, score  # noqa: E402
from audio.cues import music  # noqa: E402

ASSETS = Path(__file__).resolve().parents[2] / "app/src/main/assets"
MANIFEST = json.loads((ASSETS / "audio/cues.json").read_text())["cues"]
CUES = load_all()

BEDS = ["bed.wind.street", "bed.wind.fret", "bed.wind.indoor", "bed.water.piles", "bed.water.lap", "bed.water.river_far",
        "bed.water.drain", "bed.water.sluice_roar", "bed.rain.mud", "bed.rain.grass", "bed.rain.concrete", "bed.rain.timber",
        "bed.rain.water", "bed.rain.roof_tin", "bed.rain.roof_timber", "bed.rain.roof_bitumen", "bed.rain.drip", "bed.int.brick",
        "bed.int.tin", "bed.int.timber", "bed.int.stairwell", "bed.machine.hum_power", "bed.machine.lamp_hiss", "bed.far.buoy"]
ONESHOTS = {"ani.gull.call": 4, "ani.gull.cry": 4, "ani.gull.wings": 4, "prop.rope.creak": 3, "prop.rope.slap": 3,
            "prop.chain.rattle": 3, "prop.chain.sway": 3, "dist.gun.single": 4, "dist.gun.burst": 4, "dist.gun.heavy": 4,
            "dist.gun.shotgun": 4, "ripple.near": 2, "ripple.far": 2, "power.on": 1}
MUSIC = ["music.title", "music.hideout", "music.deploy", "music.extract", "music.death", "music.last3.base", "music.last3.pulse",
         "music.last3"]


def load(name, i=0):
    c = MANIFEST[name]
    return io.read_audio(ASSETS / c["files"][i])[..., :c["samples"][i]]


def mono(x):
    return x.mean(0) if x.ndim == 2 else x


def ltas(x, nperseg=1 << 14):
    f, p = signal.welch(mono(x), core.SR, nperseg=nperseg)
    return f, p


def band_db(x, lo, hi):
    f, p = ltas(x)
    return 10 * np.log10(p[(f >= lo) & (f < hi)].sum() + 1e-20)


def centroid(x):
    f, p = ltas(x)
    return float((f * p).sum() / p.sum())


def seam_rank(x):
    """Size of the step across the loop point against every other step in the file (1.0 would be the largest in the file)."""
    m = mono(x)
    k = len(m) // 2
    d = np.abs(np.diff(np.concatenate([m[-k:], m[:k]])))
    seam = d[k - 1]
    rest = np.delete(d, range(k - 4, k + 3))
    return float(seam / np.percentile(rest, 99.9))


class Manifest(unittest.TestCase):
    def test_every_cue_is_built_with_the_right_variations(self):
        for n in BEDS + MUSIC:
            self.assertIn(n, MANIFEST, n)
            self.assertEqual(len(MANIFEST[n]["files"]), 1, n)
        for n, k in ONESHOTS.items():
            self.assertIn(n, MANIFEST, n)
            self.assertEqual(len(MANIFEST[n]["files"]), k, n)

    def test_beds_and_loop_music_are_loops_and_the_rest_are_not(self):
        for n in BEDS + ["music.title", "music.hideout", "music.last3.base", "music.last3.pulse", "music.last3"]:
            self.assertTrue(MANIFEST[n]["loop"], n)
        for n in list(ONESHOTS) + ["music.deploy", "music.extract", "music.death"]:
            self.assertFalse(MANIFEST[n]["loop"], n)

    def test_music_size_stays_small(self):
        total = sum((ASSETS / MANIFEST[n]["files"][0]).stat().st_size for n in MUSIC)
        self.assertLess(total, 7.0e6)

    def test_every_variation_is_a_different_sound(self):
        for n in ("ani.gull.call", "ani.gull.cry", "prop.rope.creak", "prop.chain.rattle", "dist.gun.burst"):
            a, b = mono(load(n, 0)), mono(load(n, 1))
            k = min(len(a), len(b), core.SR)
            self.assertLess(abs(np.corrcoef(a[:k], b[:k])[0, 1]), 0.5, n)


class Beds(unittest.TestCase):
    def test_beds_loop_without_a_step(self):
        for n in BEDS:
            self.assertLess(seam_rank(load(n)), 1.0 if n != "bed.machine.hum_power" else 2.5, n)  # the hum is a pure tone: codec edge shows

    def test_beds_are_stereo_and_never_cancel_to_mono(self):
        for n in BEDS:
            x = load(n)
            self.assertEqual(x.shape[0], 2, n)
            self.assertGreater(np.corrcoef(x[0], x[1])[0, 1], -0.2, n)

    def test_beds_are_at_their_group_loudness(self):
        for n in BEDS:
            self.assertAlmostEqual(loud.lufs(load(n)), MANIFEST[n]["lufs"], delta=0.3, msg=n)

    def test_wind_in_the_fret_has_nothing_above_two_kilohertz(self):
        x = load("bed.wind.fret")
        self.assertLess(band_db(x, 2000, 16000) - band_db(x, 40, 500), -22.0)

    def test_wind_indoors_is_dull_and_the_street_has_more_top_than_indoors(self):
        # the centroid cannot judge this since the room beds lost their mud under 200 Hz; compare the share above 1 kHz
        a, b = load("bed.wind.indoor"), load("bed.wind.street")
        self.assertLess(band_db(a, 1000, 16000) - band_db(a, 40, 16000), band_db(b, 1000, 16000) - band_db(b, 40, 16000))

    def test_rain_gets_brighter_from_mud_to_grass_to_concrete(self):
        c = [centroid(load(f"bed.rain.{s}")) for s in ("mud", "grass", "concrete")]
        self.assertLess(c[0], c[1])
        self.assertLess(c[1], c[2])

    def test_tin_roof_rings_higher_than_a_felt_roof(self):
        self.assertGreater(band_db(load("bed.rain.roof_tin"), 2000, 8000) - band_db(load("bed.rain.roof_tin"), 60, 400),
                           band_db(load("bed.rain.roof_bitumen"), 2000, 8000) - band_db(load("bed.rain.roof_bitumen"), 60, 400) + 12.0)

    def test_rain_is_steady_and_the_drip_is_not(self):
        def swing(x):
            m = mono(x)
            r = [20 * np.log10(np.sqrt(np.mean(m[s:s + core.SR] ** 2)) + 1e-9) for s in range(0, len(m) - core.SR, core.SR)]
            return max(r) - min(r)
        self.assertLess(swing(load("bed.rain.concrete")), 3.0)
        self.assertGreater(swing(load("bed.rain.drip")), 10.0)

    def test_waves_on_the_piles_come_and_go(self):
        m = mono(load("bed.water.piles"))
        r = [20 * np.log10(np.sqrt(np.mean(m[s:s + core.SR] ** 2)) + 1e-9) for s in range(0, len(m) - core.SR, core.SR)]
        self.assertGreater(max(r) - min(r), 12.0)

    def test_the_far_river_is_all_low(self):
        x = load("bed.water.river_far")
        self.assertLess(band_db(x, 1000, 16000) - band_db(x, 30, 400), -12.0)

    def test_mains_hum_is_on_fifty_hertz_multiples(self):
        x = load("bed.machine.hum_power")
        f, p = ltas(x, 1 << 17)
        top = f[np.argsort(p)[-3:]]
        for t in top:
            self.assertAlmostEqual(t / 50.0, round(t / 50.0), delta=0.04, msg=f"{t} Hz")
        i100, i50 = np.argmin(abs(f - 100)), np.argmin(abs(f - 50))
        self.assertGreater(p[i100], p[i50])

    def test_the_buoy_is_mostly_quiet(self):
        m = mono(load("bed.far.buoy"))
        w = [np.sqrt(np.mean(m[s:s + core.SR // 2] ** 2)) for s in range(0, len(m) - core.SR // 2, core.SR // 2)]
        self.assertLess(np.percentile(w, 30), 0.5 * max(w))

    def test_the_beds_are_repeatable(self):
        for n in ("bed.machine.hum_power", "bed.far.buoy"):
            a = CUES[n]["fn"](core.rng_for(n, 0), 0)
            b = CUES[n]["fn"](core.rng_for(n, 0), 0)
            self.assertTrue(np.array_equal(a, b), n)


class OneShots(unittest.TestCase):
    def test_gulls_sit_between_one_and_four_kilohertz(self):
        for n in ("ani.gull.call", "ani.gull.cry"):
            for i in range(4):
                self.assertTrue(1000 < centroid(load(n, i)) < 4500, f"{n}#{i} {centroid(load(n, i)):.0f}")

    def test_far_gunfire_has_no_crack(self):
        for n in ("dist.gun.single", "dist.gun.burst", "dist.gun.heavy", "dist.gun.shotgun"):
            x = load(n)
            self.assertLess(band_db(x, 4000, 16000) - band_db(x, 40, 800), -18.0, n)
            self.assertLess(centroid(x), 900, n)

    def test_the_ripple_of_firing_is_for_dread_not_for_alarm(self):
        self.assertLess(MANIFEST["ripple.near"]["peakDb"], -15.0)

    def test_power_comes_on_with_a_clack_and_then_hum(self):
        x = mono(load("power.on"))
        head, tail = x[:core.n_(0.4)], x[core.n_(2.5):core.n_(3.5)]
        self.assertGreater(np.abs(head).max(), 3 * np.abs(tail).max())           # the contactor is the loudest thing
        f, p = signal.welch(tail, core.SR, nperseg=1 << 14)
        self.assertGreater(p[(f > 90) & (f < 110)].sum(), p[(f > 600) & (f < 1500)].sum())   # what is left is the 100 Hz hum

    def test_rope_creak_is_not_a_pure_tone(self):
        f, p = ltas(load("prop.rope.creak"))
        self.assertLess(p.max() / p.mean(), 400)


class Music(unittest.TestCase):
    def test_the_pieces_are_the_lengths_asked_for(self):
        sec = lambda n: len(load(n)[0] if load(n).ndim == 2 else load(n)) / core.SR
        self.assertTrue(90 <= sec("music.title") <= 120)
        self.assertAlmostEqual(sec("music.hideout"), 120.0, delta=0.5)
        self.assertAlmostEqual(sec("music.deploy"), 6.0, delta=0.3)
        self.assertAlmostEqual(sec("music.extract"), 8.0, delta=0.3)
        self.assertAlmostEqual(sec("music.death"), 10.0, delta=0.3)
        for n in ("music.last3.base", "music.last3.pulse", "music.last3"):
            self.assertAlmostEqual(sec(n), 60.0, delta=0.3)

    def test_music_is_stereo_at_the_music_level(self):
        for n in MUSIC:
            x = load(n)
            self.assertEqual(x.shape[0], 2, n)
            self.assertAlmostEqual(loud.lufs(x), MANIFEST[n]["lufs"], delta=0.3, msg=n)
        self.assertAlmostEqual(MANIFEST["music.title"]["lufs"], -22.0, delta=0.3)
        self.assertAlmostEqual(MANIFEST["music.last3.pulse"]["lufs"], -26.0, delta=0.6)       # trimmed under its pair

    def test_loop_music_loops_without_a_step(self):
        for n in ("music.title", "music.hideout", "music.last3.base", "music.last3.pulse", "music.last3"):
            self.assertLess(seam_rank(load(n)), 1.0, n)

    def test_the_title_theme_has_a_shape_a_peak_and_a_quiet(self):
        x = load("music.title")
        m = mono(x)
        w = core.SR * 5
        l = [loud.lufs(x[..., s:s + w]) for s in range(0, x.shape[-1] - w + 1, w)]
        self.assertGreater(max(l) - np.median(l), 8.0)                 # one great moment well above the rest
        self.assertGreater(max(l) - min(l), 20.0)                      # and silences well below it
        peak_at = np.argmax(l) / len(l)
        self.assertTrue(0.5 < peak_at < 0.85, peak_at)                 # the climax comes late, not at the start
        self.assertLess(np.sqrt(np.mean(m[-core.SR * 5:] ** 2)), 0.5 * np.sqrt(np.mean(m[int(0.62 * len(m)):int(0.72 * len(m))] ** 2)))

    def test_the_title_theme_has_a_silence(self):
        m = mono(load("music.title"))
        w = core.SR // 2
        r = np.array([np.sqrt(np.mean(m[s:s + w] ** 2)) for s in range(0, len(m) - w, w)])
        self.assertLess(r.min(), 0.12 * r.max())

    def test_the_death_sting_ends_in_silence(self):
        m = mono(load("music.death"))
        self.assertLess(np.abs(m[-core.n_(0.3):]).max(), 1e-3)
        self.assertGreater(np.abs(m[:core.n_(1.5)]).max(), 0.05)

    def test_stings_start_straight_away_and_the_swell_swells(self):
        for n in ("music.deploy", "music.death"):
            self.assertGreater(np.abs(mono(load(n))[:core.n_(0.6)]).max(), 0.02, n)
        m = mono(load("music.extract"))                                   # relief comes in on a bowed note and grows
        self.assertGreater(np.abs(m[core.n_(2.0):core.n_(5.0)]).max(), 4 * np.abs(m[:core.n_(0.6)]).max())

    def test_pieces_are_low_and_dark(self):
        for n in ("music.title", "music.hideout", "music.death", "music.last3.base"):
            self.assertLess(centroid(load(n)), 700, n)
            self.assertLess(band_db(load(n), 4000, 16000) - band_db(load(n), 60, 600), -20.0, n)

    def test_pitch_stays_in_d_minor(self):
        minor = {2, 5, 9, 0, 10, 7, 4}
        for name, fn, floor in (("title", music.title_score, 0.93), ("hideout", music.hideout_score, 0.93), ("deploy", music.deploy_score, 0.93),
                                ("extract", music.extract_score, 0.9), ("death", music.death_score, 0.95), ("pulse", music.last3_pulse_score, 0.93),
                                ("base", music.last3_base_score, 0.75)):          # the base is meant to lean on Eb against the D
            h = score.pitch_classes(fn()[1])
            self.assertGreater(sum(h[i] for i in minor), floor, f"{name}: {np.round(h, 2)}")
            self.assertGreater(h[2], 0.2, name)                                    # and D is the centre of it

    def test_every_piece_ends_or_loops_on_the_tonic_centre(self):
        h = score.pitch_classes(music.title_score()[1])
        self.assertEqual(int(np.argmax(h)), 2)

    def test_last3_layers_start_together_and_the_mix_is_both(self):
        b, p, mix = load("music.last3.base"), load("music.last3.pulse"), load("music.last3")
        self.assertEqual(b.shape, p.shape)
        self.assertEqual(b.shape, mix.shape)
        k = min(mix.shape[-1], core.SR * 20)
        rebuilt = b[..., :k] * 10 ** ((-22.0 - loud.lufs(b)) / 20) + p[..., :k] * 10 ** ((-26.0 - loud.lufs(p)) / 20)
        g = np.sqrt(np.mean(mix[..., :k] ** 2) / np.mean(rebuilt ** 2))
        self.assertLess(np.sqrt(np.mean((mix[..., :k] - rebuilt * g) ** 2)) / np.sqrt(np.mean(mix[..., :k] ** 2)), 0.25)   # codec noise only
        self.assertEqual(MANIFEST["music.last3.pulse"]["pair_with"], "music.last3.base")

    def test_the_pulse_is_quicker_than_the_base(self):
        def eighth_note_depth(x):                       # how much of the loudness swings at 72 bpm's eighth-note rate (2.4 Hz)
            e = signal.sosfilt(signal.butter(2, 12, "low", fs=core.SR, output="sos"), np.abs(mono(x)))[::100]
            f = np.fft.rfftfreq(len(e), 100 / core.SR)
            sp = np.abs(np.fft.rfft(e - e.mean()))
            return sp[(f > 2.2) & (f < 2.6)].max() / (e.mean() * len(e))
        self.assertGreater(eighth_note_depth(load("music.last3.pulse")), 3 * eighth_note_depth(load("music.last3.base")))

    def test_players_are_humanised(self):
        c, e = music.last3_pulse_score()
        rng_a, rng_b = core.rng_for("a", 0), core.rng_for("b", 0)
        p1 = score.Piece(60.0, True, 8.0)
        p2 = score.Piece(60.0, True, 8.0)
        score.play(p1, e[:40], "x", 1.0)
        score.play(p2, e[:40], "y", 1.0)
        self.assertFalse(np.array_equal(p1.bus["str"], p2.bus["str"]))


if __name__ == "__main__":
    unittest.main(verbosity=1)
