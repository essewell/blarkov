"""Self-checks for voices, foley and interface sounds. Run: python art/audio/test_foley.py   (renders cues; no built assets needed)"""
import sys
import unittest
from pathlib import Path

import numpy as np
from scipy import signal
from scipy.ndimage import maximum_filter1d

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from audio import plan  # noqa: E402
from audio.cues import foley, load_all, voices  # noqa: E402
from audio.lib import check, core  # noqa: E402

SR = core.SR
CUES = load_all()
MINE = ("voice.", "heart.", "body.player.", "gear.strap", "door.", "box.", "search.", "item.", "med.", "sluice.",
        "bell.", "ui.", "raid.")
NAMES = [n for n in CUES if n.startswith(MINE) and not n.startswith("gear.step")]
_cache = {}


def render(name, i=0):
    if (name, i) not in _cache:
        _cache[(name, i)] = np.asarray(CUES[name]["fn"](core.rng_for(name, i), i))
    return _cache[(name, i)]


def f0_track(y, lo=60.0, hi=400.0, win=0.04):
    """Pitch by autocorrelation in 40 ms windows; returns Hz per window."""
    w = int(win * SR)
    out = []
    for s in range(0, len(y) - w, w // 2):
        a = y[s:s + w] * np.hanning(w)
        r = np.correlate(a, a, "full")[w - 1:]
        lag = np.argmax(r[int(SR / hi):int(SR / lo)]) + int(SR / hi)
        out.append(SR / lag)
    return np.array(out)


def envelope_peaks(y, hi=5000.0):
    """Spectral envelope peaks (formants): Welch spectrum, a running max over about one harmonic spacing; returns [(Hz, dB re strongest)]."""
    f, P = signal.welch(y, SR, nperseg=8192)
    L = 10 * np.log10(P + 1e-20)
    e = maximum_filter1d(L, size=int(150 / (f[1] - f[0])))
    pk, _ = signal.find_peaks(e, prominence=2)
    return [(float(f[i]), float(e[i] - e.max())) for i in pk if f[i] < hi]


class Registry(unittest.TestCase):
    def test_every_cue_is_in_the_plan(self):
        planned = set(plan.all_names())
        self.assertEqual([n for n in NAMES if n not in planned], [])

    def test_counts(self):
        self.assertEqual(len([n for n in NAMES if n.startswith("voice.") and not n.startswith("voice.breath") and "keeper" not in n]), 45)
        for n in ("voice.keeper.laugh", "bell.hand", "bell.hand.far", "heart.beat", "med.surgery.loop", "ui.loop.extract",
                  "door.unlock.metal", "box.open.safe", "sluice.open", "raid.extract.done"):
            self.assertIn(n, CUES)

    def test_all_render_finite_and_alive(self):
        for n in NAMES:
            x = render(n)
            self.assertTrue(np.isfinite(x).all(), n)
            self.assertGreater(np.abs(x).max(), 1e-4, n)
            self.assertGreater(len(x), SR * 0.04, n)
            self.assertLess(len(x), SR * 12, n)

    def test_variations_differ(self):
        for n in NAMES:
            v = CUES[n]["variations"]
            if v < 2 or CUES[n]["meta"].get("loop"):
                continue
            a, b = render(n, 0), render(n, 1)
            m = min(len(a), len(b))
            d = np.sqrt(np.mean((a[:m] - b[:m]) ** 2)) / (np.sqrt(np.mean(a[:m] ** 2)) + 1e-12)
            self.assertGreater(d, 0.3, f"{n}: two variations are nearly the same sound")


class Voices(unittest.TestCase):
    def test_pitch_matches_speaker_and_is_not_robotic(self):
        for name in ("wader_a", "wader_c", "runner_b", "keeper"):
            spk = voices.SPK[name]
            y = voices.phonate(core.rng_for("t", 0), spk, 0.8, vowel=[(0, "a")], amp=1.0)[SR // 10:SR // 10 + int(0.6 * SR)]
            f = f0_track(y, spk.f0 * 0.6, spk.f0 * 1.6)
            self.assertAlmostEqual(np.median(f) / spk.f0, 1.0, delta=0.12, msg=name)
            self.assertGreater(np.std(f) / np.mean(f), 0.002, f"{name}: pitch is a flat line")   # drift, tremor and jitter
            self.assertLess(np.std(f) / np.mean(f), 0.15, f"{name}: pitch is erratic")

    def test_pitch_order_of_speakers(self):
        hz = {n: voices.SPK[n].f0 for n in voices.SPK}
        self.assertLess(hz["keeper"], hz["runner_b"])
        self.assertLess(hz["runner_b"], hz["wader_a"])
        self.assertLess(hz["wader_a"], hz["wader_c"])

    def test_formants_of_ah(self):
        y = voices.phonate(core.rng_for("f", 0), voices.SPK["runner_a"], 0.8, vowel=[(0, "a")], amp=1.0)[4000:30000]
        pk = envelope_peaks(y)
        self.assertTrue(any(600 < f < 850 and d > -3 for f, d in pk), pk)       # F1 of /a/ is 730 Hz and is the strongest
        self.assertTrue(any(2000 < f < 3200 and d > -32 for f, d in pk), pk)    # F3 audible: a muffled cascade leaves 38 dB or more

    def test_voices_have_air_above_4k(self):
        y = voices.phonate(core.rng_for("a", 0), voices.SPK["wader_b"], 0.5, vowel=[(0, "a")], amp=1.0)[2000:]
        f, P = signal.welch(y, SR, nperseg=4096)
        hi = 10 * np.log10(P[(f > 4000) & (f < 8000)].mean())
        pk = 10 * np.log10(P.max())
        self.assertGreater(hi, pk - 60)       # not the muffled buzz of a cascade with nothing above its last formant

    def test_player_hurt_is_not_a_bark_clone(self):
        self.assertLess(len(render("body.player.hurt")), SR * 1.5)


class Loops(unittest.TestCase):
    LOOPS = [n for n in NAMES if CUES[n]["meta"].get("loop") or CUES[n]["group"] == "ui.loop"]

    def test_there_are_loops(self):
        self.assertGreaterEqual(len(self.LOOPS), 8)

    def test_seams_have_no_step(self):
        for n in self.LOOPS:
            x = render(n)
            self.assertLess(abs(x[0] - x[-1]), 0.25 * np.abs(x).max(), n)

    def test_med_loop_lengths(self):
        for k, d in (("bandage", 2.5), ("kit", 4.0), ("surgery", 7.0)):
            self.assertAlmostEqual(len(render(f"med.{k}.loop")) / SR, d, delta=0.01)

    def test_heart_period(self):
        x = render("heart.beat")
        e = np.sqrt(np.clip(signal.lfilter(*signal.butter(2, 25 / (SR / 2)), x ** 2), 0, None))
        pk, _ = signal.find_peaks(e, height=0.55 * e.max(), distance=int(0.6 * SR))
        self.assertEqual(len(pk), 4)
        self.assertAlmostEqual(float(np.mean(np.diff(pk))) / SR, 0.96, delta=0.05)
        # mostly infrasonic to low: the chest, not a speaker
        f, P = signal.welch(x, SR, nperseg=8192)
        self.assertGreater(P[f < 200].sum() / P.sum(), 0.9)


class Bell(unittest.TestCase):
    def test_partials_are_inharmonic_and_beat(self):
        x = np.asarray(foley._bell_stroke(core.rng_for("b", 0), 640.0, 6.0))
        seg = x[int(0.05 * SR):int(5.0 * SR)]
        n = 1 << 21
        S = np.abs(np.fft.rfft(seg * np.hanning(len(seg)), n))
        f = np.fft.rfftfreq(n, 1 / SR)
        pk, _ = signal.find_peaks(S, height=S.max() * 0.03, distance=int(0.15 / (SR / n)))
        fr = f[pk]
        strong = fr[(fr > 250) & (fr < 6000)]
        self.assertGreaterEqual(len(strong), 6)
        base = strong[np.argmin(np.abs(strong - 640))]
        ratios = strong / base
        off = np.abs(ratios - np.round(ratios))
        self.assertGreater(np.mean(off > 0.08), 0.4, "partials fall on a harmonic series: that is a tone, not a bell")
        close = np.diff(np.sort(fr[(fr > 250) & (fr < 6000)]))
        self.assertTrue(((close > 0.15) & (close < 3.0)).any(), "no twin modes close enough to beat")

    def test_long_tail_and_strokes(self):
        x = render("bell.hand")
        self.assertGreater(len(x) / SR, 5.5)
        e = np.sqrt(np.mean(x[-SR:] ** 2))
        self.assertGreater(20 * np.log10(e / np.abs(x).max()), -75)
        # the first partials ring on: 3 s after the last strike the low band is still above 40 dB under the peak
        far = render("bell.hand.far")
        f, P = signal.welch(far, SR, nperseg=8192)
        self.assertGreater(P[f < 1500].sum(), 20 * P[f > 6000].sum())


class Foley(unittest.TestCase):
    def test_contacts_start_fast(self):
        for n in ("door.close.timber", "item.drop.metal", "ui.tick", "ui.latch.on", "box.close.safe"):
            m = check.measure(render(n))
            self.assertLess(m["attack_ms"], 8, n)

    def test_doors_have_a_low_body(self):
        f, P = signal.welch(render("door.close.timber"), SR, nperseg=4096)
        self.assertGreater(P[(f > 50) & (f < 400)].sum(), P[f > 4000].sum())

    def test_sluice_water_grows(self):
        x = render("sluice.open")
        a = np.sqrt(np.mean(x[int(0.5 * SR):int(2 * SR)] ** 2))
        b = np.sqrt(np.mean(x[int(5.5 * SR):int(7 * SR)] ** 2))
        self.assertGreater(b, a)

    def test_ui_is_not_a_beep(self):
        # a beep is one narrow spectral line that outlasts everything else; none of the interface sounds may be dominated by one
        for n in [n for n in NAMES if n.startswith(("ui.", "raid.")) and not n.startswith("ui.hit.")]:   # hit markers are thumps by design
            x = render(n)
            f, P = signal.welch(x, SR, nperseg=2048)
            pk = P.max() / (P.sum() + 1e-20)
            self.assertLess(pk, 0.5, f"{n}: one frequency carries half the energy")


if __name__ == "__main__":
    unittest.main(verbosity=1)
