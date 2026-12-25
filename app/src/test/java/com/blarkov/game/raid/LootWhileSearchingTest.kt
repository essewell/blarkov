package com.blarkov.game.raid

import com.blarkov.game.core.Actor
import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.Catalog
import com.blarkov.game.core.DebugScene
import com.blarkov.game.core.DebugSetup
import com.blarkov.game.core.Faction
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Spawner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Moving loot out of a box that is still being searched: what fits moves, what does not says why. */
class LootWhileSearchingTest {
    private val map = Brackwater.build()

    /** The Chandlery cabinet with the first [revealed] of its items uncovered: a rifle, rounds, a bandage, a key, money. */
    private fun session(revealed: Int): RaidSession {
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        Spawner.starterKit().forEach { player.equipment.pickUp(it) }
        val scene = DebugScene.parse(mapOf("scene" to "loot", "revealed" to revealed, "god" to true))!!
        return RaidSession(map, player, world = DebugSetup.raidWorld(scene, map, player), onEnd = {})
    }

    private fun RaidSession.run(c: Cmd) { send(c); step(1f / 60f) }
    private fun RaidSession.box() = world.openBox!!

    @Test
    fun theWorthOfEveryShownItemIsReadyForTheUiThread() {
        val s = session(3)
        s.run(Cmd.Place(s.box().grid.items[2].stack, "Backpack", 1, 1, false))
        val shown = s.loot.value!!
        val worth = shown.worth
        assertTrue(worth.isNotEmpty())
        shown.containerItems.forEach { assertTrue(worth.containsKey(it.stack.uid)) }
        s.world.player.equipment.allStacks().forEach { assertTrue(worth.containsKey(it.uid)) }
    }

    @Test
    fun tappingAnItemTakesItBeforeTheSearchIsDone() {
        val s = session(3)
        val bandage = s.box().grid.items[2].stack
        s.run(Cmd.Take(bandage))
        assertFalse(s.box().grid.contains(bandage))
        assertFalse(s.box().fullySearched)
        assertEquals("only the taken item left the view", 2, s.box().revealed)
        assertNull(s.loot.value!!.notice)
    }

    @Test
    fun draggingAnItemPlacesItBeforeTheSearchIsDone() {
        val s = session(3)
        val bandage = s.box().grid.items[2].stack
        s.run(Cmd.Place(bandage, "Backpack", 1, 1, false))
        assertTrue(s.world.player.equipment[Slot.BACKPACK]!!.grid!!.contains(bandage))
        assertEquals(2, s.box().revealed)
    }

    @Test
    fun anItemThatDoesNotFitSaysSoOnTheLootScreen() {
        val s = session(2)
        val rifle = s.box().grid.items[0].stack
        s.run(Cmd.Take(rifle))
        assertTrue(s.box().grid.contains(rifle))
        assertNotNull(s.loot.value!!.notice)
    }

    @Test
    fun aRefusedDropLeavesTheSameItemsInView() {
        val s = session(2)
        val inView = s.loot().map { it.def.id }
        val rounds = s.box().grid.items[1].stack
        val rig = s.world.player.equipment[Slot.RIG]!!.grid!!
        val taken = rig.items.first()
        s.run(Cmd.Place(rounds, "Rig", taken.x, taken.y, false))
        assertEquals(inView, s.loot().map { it.def.id })
        assertTrue(s.box().grid.contains(rounds))
        assertFalse(rig.contains(rounds))
        assertEquals("No room there", s.loot.value!!.notice)
    }

    @Test
    fun anItemStillHiddenCannotBeTaken() {
        val s = session(2)
        val hidden = s.box().grid.items.first { it.stack.def == Catalog.MONEY }.stack
        s.run(Cmd.Take(hidden))
        assertTrue(s.box().grid.contains(hidden))
    }

    @Test
    fun leavingOrDyingIsToldAtOnceNotWhenTheResultComesUp() {
        val scene = DebugScene.parse(mapOf("scene" to "raid"))!!
        fun raid(told: () -> Unit): RaidSession {
            val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
            return RaidSession(map, player, world = DebugSetup.raidWorld(scene, map, player), onEnd = {}, onLost = told)
        }
        var left = 0
        raid { left++ }.abandon()
        assertEquals("before the raid takes another step", 1, left)
        var died = 0
        val s = raid { died++ }
        s.step(1f / 60f)
        assertEquals(0, died)
        s.world.player.alive = false
        repeat(3) { s.step(1f / 60f) }
        assertEquals(1, died)
    }

    @Test
    fun theSameMessageTwiceIsShownOnce() {
        val s = session(2)
        val rifle = s.box().grid.items[0].stack
        repeat(3) { s.run(Cmd.Take(rifle)) }
        repeat(6) { s.step(1f / 60f) } // the HUD is brought up to date 15 times a second
        assertEquals(listOf("No room"), s.hud.value.messages)
    }

    private fun RaidSession.loot() = world.visibleItems(box()).map { it.stack }
}
