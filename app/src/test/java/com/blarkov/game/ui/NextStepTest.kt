package com.blarkov.game.ui

import com.blarkov.game.core.Catalog
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Profile
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Station
import com.blarkov.game.core.Tasks
import com.blarkov.game.core.TaskState
import com.blarkov.game.core.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextStepTest {
    /** Every task settled, no marks: nothing to say until a test adds a reason. */
    private fun quiet() = Profile.fresh().also { p ->
        p.roubles = 0
        Tasks.all.forEach { p.taskLog.states[it.id] = TaskState(it.id, TaskStatus.DONE, IntArray(it.objectives.size)) }
    }

    private fun fir(d: com.blarkov.game.core.ItemDef, n: Int = 1) = ItemStack(d, n).also { it.foundInRaid = true }

    private fun giveCost(p: Profile, s: Station) {
        val c = p.hideout.nextCost(s)!!
        p.roubles = c.marks.toLong()
        for ((d, n) in c.items) p.stash.add(ItemStack(d, n))
    }

    @Test fun saysNothingWhenThereIsNothingToSay() = assertNull(NextStep.line(quiet()))

    @Test fun saysNothingWithHintsOff() {
        val p = Profile.fresh().also { it.hints = false }
        assertNotNull("a new player has work to take", NextStep.line(Profile.fresh()))
        assertNull(NextStep.line(p))
    }

    @Test fun aTaskReadyToHandInComesFirstOfAll() {
        val p = Profile.fresh()
        p.loadout.slots.clear()
        giveCost(p, Station.STOVE)
        Tasks.accept(p, "t_bandage")
        p.stash.add(fir(Catalog.BANDAGE, 3)); p.stash.add(fir(Catalog.MEDKIT))
        assertEquals("Hand in \"Clean linen\" to Mira.", NextStep.line(p))
    }

    @Test fun noGunPointsToTheStashThenToGravikThenKeepsQuiet() {
        val p = quiet()
        p.loadout.slots.remove(Slot.PRIMARY); p.loadout.slots.remove(Slot.HOLSTER)
        assertTrue("fresh() keeps a gun in the stash", p.stash.items.any { it.stack.def.weapon != null })
        assertEquals("You have no gun. Take one from the stash.", NextStep.line(p))
        p.stash.items.map { it.stack }.filter { it.def.weapon != null }.forEach { p.stash.remove(it) }
        assertNull("no marks: the deploy screen lends a pistol", NextStep.line(p))
        p.roubles = 100_000
        assertEquals("You have no gun. Gravik sells them.", NextStep.line(p))
    }

    @Test fun aStationYouCanAffordIsNamed() {
        val p = quiet()
        Station.values().filter { it != Station.BENCH }.forEach { p.hideout.setLevel(it, 1) }
        giveCost(p, Station.BENCH)
        assertEquals("You can build the bench now.", NextStep.line(p))
        p.roubles -= 1
        assertNull("one mark short", NextStep.line(p))
    }

    @Test fun anUpgradeIsNotPressedOnYou() {
        val p = quiet()
        p.hideout.setLevel(Station.STOVE, 1)
        giveCost(p, Station.STOVE)
        assertNull(NextStep.line(p))
    }

    @Test fun theOpenTasksNextObjectiveWithItsCount() {
        val p = quiet()
        p.taskLog.states["t_waders"] = TaskState("t_waders", TaskStatus.ACTIVE, intArrayOf(2))
        assertEquals("Gravik's task: Put down 6 Waders, 2 of 6.", NextStep.line(p))
    }

    @Test fun aTaskWithTwoObjectivesNamesTheOneNotYetDone() {
        val p = quiet()
        p.taskLog.states["t_bandage"] = TaskState("t_bandage", TaskStatus.ACTIVE, IntArray(2))
        p.stash.add(fir(Catalog.BANDAGE, 3))
        assertEquals("Mira's task: Bring Field medkit.", NextStep.line(p))
    }

    @Test fun withNothingOpenTheNextTraderWithWorkIsNamed() {
        val p = quiet()
        p.taskLog.states.remove("t_hostel")
        assertEquals("Mira has work for you.", NextStep.line(p))
    }
}
