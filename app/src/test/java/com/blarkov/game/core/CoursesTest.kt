package com.blarkov.game.core

import com.blarkov.game.raid.RaidResult
import com.blarkov.game.raid.RaidSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Plays every course from start to end the way the phone does, through the raid session, and lets nothing odd pass. */
class CoursesTest {
    private val map = Brackwater.build()

    private fun play(c: Course): String {
        val profile = Profile.fresh()
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        player.equipment.moveAllFrom(profile.loadout)
        player.activeSlot = Slot.PRIMARY
        val said = ArrayList<String>()
        var result: RaidResult? = null
        val w = c.world(map, player)
        val watch = RunWatch { said += it }
        val s = RaidSession(map, player, world = w, onEnd = { result = it }, watch = watch)
        var steps = 0
        while (result == null && steps++ < MAX_SEC * 60) { s.step(1f / 60f); w.fx.clear() }
        val story = "course ${c.id}:\n" + said.joinToString("\n")
        System.getenv("COURSE_LOG")?.let { java.io.File(it, "${c.id}.txt").writeText(story) }
        return when {
            result == null -> "$story\nnever ended"
            c.verdict(w) != null -> "$story\n${c.verdict(w)}"
            watch.wrong.isNotEmpty() -> "$story\n${watch.wrong}"
            else -> ""
        }
    }

    @Test fun everyCourseEndsAsItShould() {
        val bad = Courses.all.map { play(it) }.filter { it.isNotEmpty() }
        assertTrue(bad.joinToString("\n\n"), bad.isEmpty())
    }

    /** `--es scene raid --ez auto true`: on an early build he left after 21 s ("Left early"). */
    @Test fun anAutomaticRaidIsAWholeRaid() {
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        player.equipment.moveAllFrom(Profile.fresh().loadout)
        val w = DebugSetup.raidWorld(DebugScene.parse(mapOf("scene" to "raid", "auto" to true, "god" to true))!!, map, player)
        val said = ArrayList<String>(); val watch = RunWatch { said += it }
        while (w.status == RaidStatus.IN_PROGRESS) { w.update(1f / 60f); watch.step(w, 1f / 60f); w.fx.clear() }
        // Which exit the autopilot picks depends on how the fights went; the checkpoint is a run-through, still a way out alive.
        assertTrue(said.joinToString("\n"), w.status == RaidStatus.SURVIVED || w.status == RaidStatus.RUN_THROUGH)
    }

    /** In these raids somebody used to push against a wall corner beside his cover, or shuffle between two walls, for up to a minute. */
    @Test fun nobodyWalksOnTheSpot() {
        for (seed in listOf(28, 37, 45, 54, 59, 84)) {
            val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
            player.equipment.moveAllFrom(Profile.fresh().loadout)
            val w = Spawner.newRaid(map, player, Random(seed))
            w.autopilot = Autopilot(rng = Random(seed)); w.godMode = true
            val watch = RunWatch { }
            while (w.status == RaidStatus.IN_PROGRESS) { w.update(1f / 60f); watch.step(w, 1f / 60f); w.fx.clear() }
            assertEquals("seed $seed", emptySet<String>(), watch.wrong.toSet())
        }
    }

    @Test fun aBodyInFrontOfTheWheelDoesNotHideIt() {
        val w = World(map, Random(1)); val (x, y) = map.powerSwitch
        val player = Actor(0, "You", Faction.PLAYER, x - 0.9f, y); w.actors += player
        val dead = Actor(9, "Tikhon", Faction.KEEPER, x - 0.4f, y); dead.alive = false; w.actors += dead
        assertTrue(w.nearestInteractable(player) is Interactable.PowerI)
        player.x = dead.x - 0.1f
        assertTrue("and he can still be searched", w.nearestInteractable(player) is Interactable.BodyI)
    }

    @Test fun aCourseIsADebugLaunchOfItsOwn() {
        assertEquals("long", DebugScene.parse(mapOf("course" to "long"))?.course?.id)
        assertNotNull(runCatching { DebugScene.parse(mapOf("course" to "nowhere")) }.exceptionOrNull())
        assertEquals(Courses.all.size, Courses.all.map { it.id }.toSet().size)
    }

    private companion object { const val MAX_SEC = 1_600 }
}
