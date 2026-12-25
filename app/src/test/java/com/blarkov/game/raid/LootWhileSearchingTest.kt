package com.blarkov.game.raid

import com.blarkov.game.core.Actor
import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.Catalog
import com.blarkov.game.core.DebugScene
import com.blarkov.game.core.DebugSetup
import com.blarkov.game.core.Faction
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Spawner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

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
    fun thePanelIsPublishedOnlyWhenItHasSomethingNewToShow() {
        val s = session(5)
        s.run(Cmd.OpenInventory)
        repeat(60 * 4) { s.step(1f / 60f) }   // the messages and the search are over
        val still = s.loot.value!!
        repeat(60) { s.step(1f / 60f) }
        assertTrue("nothing changed for a second", still === s.loot.value)
        s.world.player.weapon!!.magCount--
        repeat(6) { s.step(1f / 60f) }
        assertEquals("a round less in the gun does show", still.version + 1, s.loot.value!!.version)
    }

    @Test
    fun withoutTheRadioAChanceExitIsNotKnownUntilThePlayerIsThere() {
        fun raid(known: Boolean): RaidSession {
            val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
            return RaidSession(map, player, world = Spawner.newRaid(map, player, Random(4)), onEnd = {}, exitsKnown = known)
        }
        fun RaidSession.drain(): ExitMark { repeat(6) { step(1f / 60f) }; return hud.value.exits.first { it.name == "Storm Drain" } }
        assertTrue(raid(true).drain().note != "not known")
        val s = raid(false)
        val e = map.extracts.first { it.name == "Storm Drain" }
        s.world.player.x = e.cx; s.world.player.y = e.cy + 40f
        assertEquals("not known", s.drain().note); assertFalse(s.drain().open)
        s.world.player.x = e.cx; s.world.player.y = e.cy
        assertTrue(s.drain().note != "not known")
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

    /** Every thing in the raid by name, with what lies inside bags and the rounds in magazines. */
    private fun RaidSession.everything(): Map<String, Int> {
        val n = HashMap<String, Int>()
        fun count(st: ItemStack) {
            n.merge(st.def.id, st.count, Int::plus)
            st.magAmmo?.let { if (st.magCount > 0) n.merge(it.id, st.magCount, Int::plus) }
            st.grid?.items?.forEach { count(it.stack) }
        }
        for (a in world.actors) { for (s in Slot.values()) a.equipment[s]?.let(::count); for (g in listOf(a.equipment.pockets, a.equipment.secure)) g.items.forEach { count(it.stack) } }
        for (b in world.boxes) b.grid.items.forEach { count(it.stack) }
        return n
    }

    /** Hundreds of moves in any order, stale ones too (a tap on a thing that is no longer there), over a box and over a body. */
    @Test
    fun noOrderOfMovesDoublesOrLosesAThing() {
        for (body in listOf(false, true)) for (seed in 1..40) {
            val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
            Spawner.starterKit().forEach { player.equipment.pickUp(it) }
            val scene = DebugScene.parse(mapOf("scene" to "loot", "revealed" to 1, "god" to true, "body" to body, "seed" to seed))!!
            val s = RaidSession(map, player, world = DebugSetup.raidWorld(scene, map, player), onEnd = {})
            val w = s.world; val open = w.openBody
            if (body) assertFalse("a dead Runner is open", open!!.alive)
            w.actors.removeAll { it !== player && it !== open }
            val before = s.everything()
            val rng = Random(seed)
            val seen = LinkedHashSet<ItemStack>()
            var moved = 0; var mine = player.equipment.allStacks()
            repeat(300) { move ->
                seen += player.equipment.allStacks(); w.openBox?.let { seen += w.visibleItems(it).map { i -> i.stack } }; open?.let { seen += it.equipment.allStacks() }
                val a = seen.random(rng); val b = seen.random(rng)
                val c = when (rng.nextInt(7)) {
                    0, 1 -> Cmd.Take(a)
                    2 -> Cmd.Put(a)
                    3 -> Cmd.Secure(a)
                    4 -> Cmd.Merge(a, b)
                    5 -> Cmd.Equip(a, Slot.values().random(rng))
                    else -> Cmd.Place(a, listOf("Rig", "Pockets", "Backpack", "Secure").random(rng), rng.nextInt(5), rng.nextInt(4), rng.nextBoolean())
                }
                s.run(c)
                assertEquals("body $body seed $seed move $move ${c.javaClass.simpleName} ${a.def.id} / ${b.def.id}", before, s.everything())
                val now = player.equipment.allStacks(); if (now != mine) moved++; mine = now
            }
            assertTrue("only $moved of the moves did anything", moved > 10)
        }
    }

    private fun RaidSession.loot() = world.visibleItems(box()).map { it.stack }
}
