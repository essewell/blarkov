package com.blarkov.game.audio

import com.blarkov.game.core.Actor
import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.Faction
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Spawner
import com.blarkov.game.core.World
import com.blarkov.game.ui.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow
import kotlin.random.Random

/** Every sound event of a raid reaches a cue, every cue in cues.json is played by something, and the player's settings reach the mixer. */
/** No room on Brackwater is a roof four tiles wide or less with no timber wall nearest, so [Place.STAIRWELL] never happens; the cue waits for a map that has one. */
private const val STAIRWELL_BED = "bed.int.stairwell"

class SoundCoverageTest {
    private val logged = ArrayList<String>()
    private val cues = Cues(manifest()) { logged += it }

    private fun world(): World {
        val p = Actor(0, "You", Faction.PLAYER, 4.5f, 14.5f)
        Spawner.starterKit().forEach { p.equipment.pickUp(it) }
        p.activeSlot = Slot.PRIMARY
        val w = World(Brackwater.build(), Random(1))
        w.player = p; w.addActor(p); w.rollExtracts()
        return w
    }

    /** Runs the whole drill on the JVM and returns, per step, how many sounds it started. */
    private fun drill(out: RecordingOut, hap: RecordingHaptics = RecordingHaptics()): LinkedHashMap<String, Int> {
        val w = world()
        val lines = ArrayList<String>()
        val a = RaidAudio(out, cues, hap, w, trace = { lines += it })
        a.drill = SoundDrill.byName("all")
        var guard = 0
        while (lines.none { it == "DRILL end" } && guard++ < 60 * 60 * 40) { a.consume(w, 1f / 60f); w.fx.clear() }
        assertTrue("drill did not finish", lines.any { it == "DRILL end" })
        exerciseMenus(out, hap)
        val result = LinkedHashMap<String, Int>()
        var label = ""
        for (l in lines) {
            if (l.startsWith("DRILL ")) label = l.removePrefix("DRILL ")
            else if (l.startsWith("drill-event")) result.merge(label, Regex("plays=(\\d+)").find(l)!!.groupValues[1].toInt(), Int::plus)
        }
        return result
    }

    private fun exerciseMenus(out: RecordingOut, hap: RecordingHaptics) {
        val ui = UiSounds(out, cues, hap)
        val fb = ui.feedback()
        fb.tick(); fb.thunk(); fb.rustle(); fb.hammer(); fb.buy(); fb.sell(); fb.deny(); fb.tag(); fb.leave(); fb.latch(true); fb.latch(false)
        for (k in listOf("deploy", "extract", "dead")) fb.stamp(k)
        for (id in listOf("w_vk74", "a_vest_soft", "f_canned", "m_bandage", "v_cigs", "v_lamp", "a_556_fmj", "v_sextant", "v_intel", "v_eelskins", "v_watch")) { fb.pick(id); fb.drop(id) }
        fb.progress(true); fb.progress(false)
    }

    @Test fun everyDrillStepMakesASoundExceptThoseOutOfEarshot() {
        val out = RecordingOut()
        val result = drill(out)
        // Silent on purpose: out of earshot; the keeper has no word for reloading or giving up; the player's own gasp is the breath loop;
        // GiveUp comes with a dropped gun and a bark of its own; a heap on the ground has no lid; aborting only stops the countdown loop.
        val quiet = Regex(".*(outofrange|keeper\\.(RELOADING|GIVE_UP)|stamina\\.out\\.player|^giveup|box\\.(open|close)\\.(LOOSE|GROUND)|extract\\.aborted).*")
        val silent = result.filter { it.value == 0 && !quiet.matches(it.key) }.keys
        assertTrue("silent: $silent", silent.isEmpty())
        for ((k, v) in result) if (k.contains("outofrange")) assertEquals(k, 0, v)
    }

    @Test fun everyCueThatIsBuiltIsPlayedBySomething() {
        val out = RecordingOut()
        drill(out)
        bedsAndAmbience(out)
        out.played += RecordingOut.Played("music.title", 0f, 0f, 0f, 0f, true)      // the menus play the two menu tracks (MainActivity)
        out.played += RecordingOut.Played("music.hideout", 0f, 0f, 0f, 0f, true)
        val played = out.names().toSet()
        // impulse responses are the reverb's, and the two layers of the last minutes are only the sources of music.last3
        val never = cues.manifest.byIndex.map { it.name }.filter { it !in played && !it.startsWith("ir.") && it !in setOf("music.last3.base", "music.last3.pulse", STAIRWELL_BED) }
        assertTrue("never played: $never", never.isEmpty())
    }

    /** Walks the player over the whole map in every mood, with the power on and the sluice open, long enough for the gulls and ropes. */
    private fun bedsAndAmbience(out: RecordingOut) {
        for (mood in com.blarkov.game.core.Mood.values()) {
            val w = world(); w.mood = mood; w.powerOn = true
            val a = RaidAudio(out, cues, RecordingHaptics(), w)
            w.fx += com.blarkov.game.core.Fx.SluiceOpen(93.5f, 59.5f)
            val p = w.player
            // one spot for every kind of room the map has, found by the same classifier the engine uses
            val rooms = HashMap<Place, FloatArray>()
            for (ty in 0 until w.map.h) for (tx in 0 until w.map.w) rooms.getOrPut(Place.classify(w.map, tx + 0.5f, ty + 0.5f)) { floatArrayOf(tx + 0.5f, ty + 0.5f) }
            for ((_, at) in rooms) {
                p.x = at[0]; p.y = at[1]; p.indoors = w.map.indoors(at[0], at[1]); p.surface = w.map.surfaceAt(at[0], at[1])
                repeat(60 * 25) { a.consume(w, 1f / 60f); w.fx.clear() }
            }
            var n = 0
            var y = 2f
            while (y < w.map.h) {
                var x = 2f
                while (x < w.map.w) {
                    p.x = x; p.y = y; p.indoors = w.map.indoors(x, y); p.surface = w.map.surfaceAt(x, y)
                    // a second at each spot: the beds are driven every quarter second, the ambience every seven to twenty-one
                    repeat(60) { a.consume(w, 1f / 60f); w.fx.clear() }
                    if (n++ % 5 == 0) repeat(60 * 20) { a.consume(w, 1f / 60f); w.fx.clear() }
                    x += 6f
                }
                y += 6f
            }
        }
    }

    @Test fun everyVibrationPatternIsReachable() {
        val hap = RecordingHaptics()
        drill(RecordingOut(), hap)
        val seen = hap.events.toSet()
        val want = CueNames.GUNS.map { "shot:$it" } + listOf("hurt", "heavyStep", "search", "exitDone", "hit", "tick", "thunk")
        assertTrue("never vibrated: ${want - seen}", (want - seen).isEmpty())
    }

    @Test fun musicSitsUnderTheEffectsInARaid() {
        val m = manifest()
        val title = MusicStreamer.gainFor(m.cues.getValue("music.title"))
        val last3 = MusicStreamer.gainFor(m.cues.getValue("music.last3"))
        assertEquals(MusicStreamer.MUSIC_GAIN, title, 1e-5f)
        assertEquals(MusicStreamer.MUSIC_GAIN * 10f.pow(-9f / 20f), last3, 1e-5f)
        assertTrue(last3 < title * 0.4f)
        // the build's own gainDb is already inside the file: applying it again would make the title -32 LUFS
        assertTrue(m.cues.getValue("music.title").gainDb < -5f)
        assertTrue(title > 0.5f)
    }

    private class MapStore : SettingsStore {
        val m = HashMap<String, Float>()
        override fun getFloat(key: String, default: Float) = m[key] ?: default
        override fun putFloat(key: String, value: Float) { m[key] = value }
    }

    @Test fun settingsSurviveARestartAndMuteIsSilence() {
        val store = MapStore()
        val a = AudioSettings(store)
        val s = Settings(sound = 0, music = 2, vibration = 0)
        a.effects = s.level(s.sound); a.music = s.level(s.music); a.vibration = s.level(s.vibration)
        val after = AudioSettings(store)   // a new process reads the same preferences
        assertEquals(0f, after.effects, 0f)
        assertEquals(0.5f, after.music, 0f)
        assertEquals(0f, after.vibration, 0f)
        var heard = 0
        a.onChange { heard++ }
        a.effects = 1f
        assertEquals("a change is announced at once", 1, heard)
    }

    @Test fun everyNotchIsAUsableLevel() {
        val s = Settings()
        assertEquals(0f, s.level(0), 0f)
        assertEquals(1f, s.level(Settings.NOTCHES), 0f)
        for (n in 0 until Settings.NOTCHES) assertTrue(s.level(n) < s.level(n + 1))
    }
}
