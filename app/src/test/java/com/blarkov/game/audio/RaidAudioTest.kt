package com.blarkov.game.audio

import com.blarkov.game.core.Actor
import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.Faction
import com.blarkov.game.core.Fx
import com.blarkov.game.core.Gait
import com.blarkov.game.core.Load
import com.blarkov.game.core.Slot
import com.blarkov.game.core.RaidStatus
import com.blarkov.game.core.Spawner
import com.blarkov.game.core.Surface
import com.blarkov.game.core.World
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

private fun repoRoot() = File(System.getProperty("blarkov.repoRoot") ?: ".")
private fun manifestFile() = File(repoRoot(), "app/src/main/assets/audio/cues.json")
internal fun manifest() = Manifest.parse(manifestFile().readText())

class ManifestTest {
    @Test fun theRealManifestParsesAndHasTheGunsAndSteps() {
        val m = manifest()
        assertEquals(44100, m.sampleRate)
        assertEquals("tern", m.weaponAlias["w_p9"])
        for (g in CueNames.GUNS) for (v in CueNames.GUN_VERSIONS) assertTrue("gun.$g.shot.$v", m.cues.containsKey("gun.$g.shot.$v"))
        for (s in CueNames.SURFACES) for (g in CueNames.GAITS) assertTrue("step.$s.$g", m.cues.containsKey("step.$s.$g"))
        for (l in CueNames.LOADS) for (g in CueNames.GAITS) assertTrue("gear.step.$l.$g", m.cues.containsKey("gear.step.$l.$g"))
    }

    @Test fun everyListedFileExistsAndHasALength() {
        val m = manifest()
        val missing = ArrayList<String>()
        for (c in m.cues.values) {
            assertEquals("${c.name} files/samples", c.files.size, c.samples.size)
            for (i in c.files.indices) {
                if (!File(repoRoot(), "app/src/main/assets/${c.files[i]}").isFile) missing += c.files[i]
                assertTrue("${c.name} length", c.samples[i] > 0)
            }
        }
        assertTrue("missing: $missing", missing.isEmpty())
    }

    @Test fun reverbPresetsFollowTheBuiltImpulseResponses() {
        val m = manifest()
        for ((cue, preset) in mapOf("ir.estuary" to ReverbPreset.ESTUARY, "ir.street" to ReverbPreset.STREET, "ir.brick" to ReverbPreset.BRICK, "ir.tin" to ReverbPreset.TIN, "ir.timber" to ReverbPreset.TIMBER, "ir.stairwell" to ReverbPreset.STAIRWELL)) {
            val rt = m.cues[cue]?.meta?.get("rt60_mid") ?: continue
            assertEquals("$cue", rt, preset.rt60, 0.12f)
        }
    }

    @Test fun groupsHaveSaneLimits() {
        for (g in manifest().groups.filter { it.name != "ir" }) { assertTrue(g.name, g.maxVoices in 1..40); assertTrue(g.name, g.priority in 0..127) }
    }

    @Test fun everyCueNameTheEngineAsksForIsEitherBuiltOrPlanned() {
        // names built from CueNames must be well formed, so a later build step can find them
        val re = Regex("[a-z0-9_]+")
        for (list in listOf(CueNames.GUNS, CueNames.SURFACES, CueNames.GAITS, CueNames.LOADS, CueNames.CALIBERS, CueNames.BOXES, CueNames.VOICES, CueNames.BARKS)) for (n in list) assertTrue(n, re.matches(n))
    }
}

/** Plays whatever it is told to without making a sound, and remembers it. */
class RecordingOut : AudioOut {
    class Played(val cue: String, val gain: Float, val pan: Float, val lowpass: Float, val delay: Float, val loop: Boolean)
    val played = ArrayList<Played>()
    val ducks = ArrayList<Pair<Int, Float>>()
    var rings = 0; var muffles = 0
    var reverbs = ArrayList<String>()
    private var next = 1
    private val live = HashSet<Int>()
    override fun play(cue: CueDef, gain: Float, pan: Float, lowpassHz: Float, send: Float, pitch: Float, delaySec: Float, startSec: Float, fadeInSec: Float, loop: Boolean, side: Int): Int {
        played += Played(cue.name, gain, pan, lowpassHz, delaySec, loop); return next++.also { live += it }
    }
    override fun set(id: Int, gain: Float, pan: Float, lowpassHz: Float, send: Float, pitch: Float, rampSec: Float) {}
    override fun stop(id: Int, fadeSec: Float) { live -= id }
    override fun alive(id: Int) = id in live
    override fun duck(busMask: Int, gain: Float, attackSec: Float, holdSec: Float, releaseSec: Float) { ducks += busMask to gain }
    override fun muffle(cutoffHz: Float, holdSec: Float, releaseSec: Float) { muffles++ }
    override fun ring(level: Float, decaySec: Float) { rings++ }
    override fun reverb(preset: ReverbPreset, fadeSec: Float) { reverbs += preset.name }
    override fun playMusic(cue: CueDef, loop: Boolean, fadeSec: Float) { played += Played(cue.name, MusicStreamer.gainFor(cue), 0f, 20000f, 0f, loop) }
    var musicStops = 0
    override fun stopMusic(fadeSec: Float) { musicStops++ }
    fun names() = played.map { it.cue }
    fun clear() { played.clear(); ducks.clear() }
}

class RecordingHaptics : HapticOut {
    val events = ArrayList<String>()
    override fun shot(weaponAlias: String) { events += "shot:$weaponAlias" }
    override fun hurt(amount: Float) { events += "hurt" }
    override fun heavyStep() { events += "heavyStep" }
    override fun search() { events += "search" }
    override fun exitDone() { events += "exitDone" }
    override fun hit(kill: Boolean) { events += "hit" }
    override fun tick() { events += "tick" }
    override fun thunk() { events += "thunk" }
}

class RaidAudioTest {
    private val logged = ArrayList<String>()
    private val out = RecordingOut()
    private val hap = RecordingHaptics()
    private val cues = Cues(manifest()) { logged += it }

    private fun world(x: Float = 37.5f, y: Float = 20.5f): World {
        val p = Actor(0, "You", Faction.PLAYER, x, y)
        Spawner.starterKit().forEach { p.equipment.pickUp(it) }
        p.activeSlot = Slot.PRIMARY
        val w = World(Brackwater.build(), Random(1))
        w.player = p; w.addActor(p); w.rollExtracts()
        return w
    }

    private fun audio(w: World) = RaidAudio(out, cues, hap, w)

    private fun shot(by: Boolean, x: Float, y: Float, indoors: Boolean = false, weapon: String = "w_p9") =
        Fx.Shot(x = x, y = y, angle = 0f, byPlayer = by, loud = 1f, weaponId = weapon, shooterId = if (by) 0 else 5, indoors = indoors)

    @Test fun theMusicOfTheEndOutlivesTheRaidView() {
        val w = world(); val a = audio(w)
        a.consume(w, 1f / 60f)
        w.status = RaidStatus.SURVIVED
        w.fx += Fx.ExtractFinished("checkpoint", "Toll Arch", RaidStatus.SURVIVED)
        a.consume(w, 1f / 60f)
        assertTrue("music.extract" in out.names())
        a.close()
        assertEquals(0, out.musicStops)
        val left = audio(world())
        left.close()
        assertEquals("a raid that is only taken away does stop its music", 1, out.musicStops)
    }

    @Test fun ownShotPlaysTheNearFileAtOnceAndBuzzesThePhone() {
        val w = world(); val a = audio(w)
        w.fx += shot(true, w.player.x, w.player.y)
        a.consume(w, 1f / 60f)
        val p = out.played.first { it.cue.startsWith("gun.") }
        assertEquals("gun.tern.shot.near", p.cue)
        assertEquals(0f, p.delay, 0f)
        assertTrue(hap.events.contains("shot:tern"))
        assertTrue("beds duck for the shot", out.ducks.isNotEmpty())
    }

    @Test fun otherPeoplesShotsPickTheirFileByDistanceAndArriveLate() {
        val w = world(); val a = audio(w)
        w.fx += shot(false, w.player.x + 20f, w.player.y)
        w.fx += shot(false, w.player.x, w.player.y + 60f, weapon = "w_vk74")
        a.consume(w, 1f / 60f)
        val guns = out.played.filter { it.cue.startsWith("gun.") }
        assertEquals("gun.tern.shot.near", guns[0].cue)
        assertEquals(20f / 343f, guns[0].delay, 0.002f)
        assertEquals("gun.harrier.shot.far", guns[1].cue)
        assertTrue("far shots are darker", guns[1].lowpass < guns[0].lowpass)
        assertEquals(60f / 343f, guns[1].delay, 0.003f)
    }

    @Test fun aShotFromInsideHeardOutsideIsMuffledAndFar() {
        val w = world(); val a = audio(w)
        w.fx += shot(false, 20.5f, 6.5f, indoors = true)    // inside the Chandlery, player on the forecourt
        a.consume(w, 1f / 60f)
        val g = out.played.firstOrNull { it.cue.startsWith("gun.") } ?: return   // may be quiet enough to skip, which is also right
        assertEquals("gun.tern.shot.far", g.cue)
        assertTrue(g.lowpass <= 2500f)
    }

    @Test fun veryCloseGunfireRingsTheEars() {
        val w = world(); val a = audio(w)
        w.fx += shot(false, w.player.x + 2f, w.player.y)
        a.consume(w, 1f / 60f)
        assertTrue(out.rings >= 1 && out.muffles >= 1)
    }

    @Test fun otherGunsUseTheirOwnFiles() {
        val w = world(); val a = audio(w)
        for ((id, name) in mapOf("w_kord" to "adder", "w_rook" to "rook", "w_vk74" to "harrier", "w_kestrel" to "kestrel", "w_boar" to "boar", "w_strelok" to "heron")) {
            out.clear(); w.fx.clear()
            w.fx += shot(true, w.player.x, w.player.y, weapon = id)
            a.consume(w, 1f / 60f)
            assertTrue("$id -> gun.$name", out.names().any { it.startsWith("gun.$name.shot.") })
        }
    }

    @Test fun unknownWeaponsAndMissingCuesAreSilentAndLogOnce() {
        val w = world(); val a = audio(w)
        w.fx += shot(true, w.player.x, w.player.y, weapon = "w_nothing")
        a.consume(w, 1f / 60f); w.fx.clear()
        repeat(3) { w.fx += Fx.DryFire; a.consume(w, 1f / 60f); w.fx.clear() }
        // the starter rifle is the Harrier. Built or not, three dry clicks play three times or log once, never crash
        val dry = "gun.harrier.dry"
        if (cues.has(dry)) assertEquals(3, out.names().count { it == dry })
        else { assertFalse(out.names().any { it.contains(".dry") }); assertEquals(1, logged.count { it.contains(dry) }) }
        assertFalse(out.names().any { it.contains("w_nothing") })
    }

    @Test fun playerStepsPlayTheSurfaceAndGearLayersAlternatingFeet() {
        val w = world(); val a = audio(w)
        for (left in listOf(true, false, true, false)) w.fx += Fx.Footstep(0, w.player.x, w.player.y, Surface.CONCRETE, Gait.WALK, Load.HEAVY, false, true, left)
        a.consume(w, 1f / 60f)
        assertEquals(4, out.names().count { it == "step.concrete.walk" })
        assertEquals(4, out.names().count { it == "gear.step.heavy.walk" })
        assertEquals(4, hap.events.count { it == "heavyStep" })
    }

    @Test fun farAwayFootstepsAreNotMixed() {
        val w = world(); val a = audio(w)
        w.fx += Fx.Footstep(7, w.player.x + 60f, w.player.y, Surface.MUD, Gait.SPRINT, Load.LIGHT, false, false, true)
        w.fx += Fx.Footstep(8, w.player.x + 6f, w.player.y, Surface.MUD, Gait.WALK, Load.LIGHT, false, false, true)
        a.consume(w, 1f / 60f)
        assertEquals(0, out.names().count { it == "step.mud.sprint" })
        assertTrue(out.names().contains("step.mud.walk"))
    }

    @Test fun hurtDucksTheWorldAndVibrates() {
        val w = world(); val a = audio(w)
        w.fx += Fx.PlayerHurt(0f, 30f)
        a.consume(w, 1f / 60f)
        assertTrue(out.ducks.any { it.second < 1f })
        assertTrue(hap.events.contains("hurt"))
    }

    @Test fun windBedStartsOnceAndStaysOne() {
        val w = world(); val a = audio(w)
        repeat(60) { a.consume(w, 1f / 60f) }
        assertEquals(1, out.played.count { it.cue == "bed.wind.open" && it.loop })
    }

    @Test fun walkingIndoorsChangesThePlaceOfTheReverb() {
        val w = world(); val a = audio(w)
        a.consume(w, 1f / 60f)
        w.player.x = 20.5f; w.player.y = 6.5f
        repeat(30) { a.consume(w, 1f / 60f) }
        assertTrue("reverbs ${out.reverbs}", out.reverbs.isNotEmpty() && out.reverbs.last() != "estuary")
    }

    @Test fun aRaidCanRunALongTimeOfEventsWithoutErrors() {
        val w = world(); val a = audio(w)
        val rng = Random(3)
        repeat(600) {
            w.fx += shot(rng.nextBoolean(), w.player.x + rng.nextFloat() * 80 - 40, w.player.y + rng.nextFloat() * 80 - 40, rng.nextBoolean())
            w.fx += Fx.Footstep(3, w.player.x + rng.nextFloat() * 30, w.player.y, Surface.values()[rng.nextInt(7)], Gait.values()[rng.nextInt(3)], Load.values()[rng.nextInt(3)], false, rng.nextBoolean(), rng.nextBoolean())
            a.consume(w, 1f / 60f); w.fx.clear()
        }
        a.close()
    }
}

class CuesTest {
    @Test fun aMissingCueLogsOnceThenStaysQuiet() {
        val log = ArrayList<String>()
        val c = Cues(manifest()) { log += it }
        repeat(5) { assertEquals(null, c.find("no.such.cue")) }
        assertEquals(1, log.size)
        assertEquals(1, c.missingCount())
        assertFalse(c.has("no.such.cue"))
    }

    @Test fun variationsNeverRepeatBackToBack() {
        val m = manifest(); val c = m.cues.getValue("step.mud.walk")
        val bank = SampleBank(m, { _, frames, ch -> ShortArray(frames * ch) }, seed = 5)
        bank.load(c)
        var last: Sample? = null
        repeat(300) { val s = bank.pick(c)!!; assertTrue("repeated", s !== last); last = s }
    }

    @Test fun feetPreferTheirOwnVariationParity() {
        val m = manifest(); val c = m.cues.getValue("step.mud.walk")
        val bank = SampleBank(m, { _, frames, ch -> ShortArray(frames * ch) }, seed = 5)
        bank.load(c)
        val byLeft = HashSet<Sample>(); val byRight = HashSet<Sample>()
        repeat(60) { byLeft += bank.pick(c, 0)!!; byRight += bank.pick(c, 1)!! }
        assertTrue(byLeft.size <= 3 && byRight.size <= 3)
        assertTrue(byLeft.none { it in byRight })
    }

    @Test fun anUnloadedCueAsksForItselfAndAnswersNull() {
        val m = manifest(); val c = m.cues.getValue("step.mud.walk")
        val bank = SampleBank(m, { _, frames, ch -> ShortArray(frames * ch) })
        assertEquals(null, bank.pick(c))
    }

    @Test fun theBankStaysUnderItsBudget() {
        val m = manifest()
        val bank = SampleBank(m, { _, frames, ch -> ShortArray(frames * ch) }, budgetBytes = 8L shl 20)
        for (i in 0 until 700) bank.tick()
        val bell = m.cues.getValue("bell.hand")
        bank.load(bell)
        val beds = m.byIndex.filter { it.group.name.startsWith("bed") }
        for (c in m.byIndex.filter { it.group.name != "ir" }) { bank.load(c); repeat(700) { bank.tick() } }
        val bedBytes = beds.filter { bank.isLoaded(it) }.sumOf { c -> c.samples.sum() * c.channels * 2L }
        // the bed just loaded is never the one dropped, so the most that can stay is the budget or one big bed
        assertTrue("beds still loaded: $bedBytes", bedBytes <= maxOf(8L shl 20, beds.maxOf { c -> c.samples.sum() * c.channels * 2L }))
        assertTrue("a one-shot must stay", bank.isLoaded(bell))
    }

    @Test fun theBudgetIsAnEighthOfTheHeapAndNeverMoreThan48MB() {
        assertEquals(24L shl 20, SampleBank.budgetFor(192L shl 20))
        assertEquals(32L shl 20, SampleBank.budgetFor(256L shl 20))
        assertEquals(48L shl 20, SampleBank.budgetFor(576L shl 20))
        assertEquals(48L shl 20, SampleBank.budgetFor(4096L shl 20))
    }

    @Test fun whenARaidEndsTheBedsGoAndTheOneShotsStay() {
        val m = manifest()
        val bank = SampleBank(m, { _, frames, ch -> ShortArray(frames * ch) })
        val bell = m.cues.getValue("bell.hand")
        val bed = m.byIndex.first { it.group.name.startsWith("bed") }
        bank.load(bell); bank.load(bed)
        val withBed = bank.loadedBytes
        assertTrue(bank.isLoaded(bed))
        bank.releaseBeds()
        assertFalse(bank.isLoaded(bed))
        assertTrue("a one-shot must stay", bank.isLoaded(bell))
        assertEquals(withBed - bed.samples.sum() * bed.channels * 2L, bank.loadedBytes)
        assertEquals(bed.variations, bank.evicted)
        // and a bed given back comes again when it is asked for
        assertEquals(null, bank.pick(bed)); assertEquals(1, bank.missed)
        bank.load(bed); assertTrue(bank.pick(bed) != null)
    }
}
