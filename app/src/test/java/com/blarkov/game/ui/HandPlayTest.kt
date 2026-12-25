package com.blarkov.game.ui

import com.blarkov.game.core.Catalog
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Profile
import com.blarkov.game.core.Slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Things found by playing the menus by hand. */
class HandPlayTest {
    private fun withLoadedPack(): Triple<Profile, ItemStack, ItemStack> {
        val p = Profile.fresh()
        val pack = ItemStack(Catalog.BAG_DAY)
        p.loadout.slots[Slot.BACKPACK] = pack
        val bandage = ItemStack(Catalog.BANDAGE)
        assertTrue(pack.grid!!.add(bandage) == 0)
        return Triple(p, pack, bandage)
    }

    @Test fun aLoadedPackTakenOffSaysItIsFullNotThatTheStashIs() {
        val (p, pack, bandage) = withLoadedPack()
        val err = StashOps.autoMove(p, pack)
        assertEquals(StashOps.EMPTY_IT_FIRST, err)
        assertNotEquals(StashOps.STASH_FULL, err)
        assertSame(pack, p.loadout[Slot.BACKPACK])
        assertTrue(pack.grid!!.contains(bandage))
    }

    @Test fun aLoadedPackDroppedInTheStashSaysToEmptyItAndStaysPut() {
        val (p, pack, _) = withLoadedPack()
        assertEquals(StashOps.EMPTY_IT_FIRST, StashOps.drop(p, pack, Drop.Cell(StashOps.STASH, 0, 30)))
        assertSame(pack, p.loadout[Slot.BACKPACK])
    }

    @Test fun swappingAnEmptyPackForALoadedOneKeepsBothAndSaysWhy() {
        val (p, pack, bandage) = withLoadedPack()
        val spare = ItemStack(Catalog.BAG_SLING)
        assertTrue(p.stash.tryAdd(spare))
        assertEquals(StashOps.EMPTY_IT_FIRST, StashOps.drop(p, spare, Drop.OnSlot(Slot.BACKPACK)))
        assertSame(pack, p.loadout[Slot.BACKPACK])
        assertTrue(p.stash.contains(spare))
        assertTrue(pack.grid!!.contains(bandage))
    }

    @Test fun anEmptiedPackGoesBackToTheStash() {
        val (p, pack, bandage) = withLoadedPack()
        pack.grid!!.remove(bandage)
        assertNull(StashOps.autoMove(p, pack))
        assertTrue(p.stash.contains(pack))
    }
}

class TapSwapTest {
    @Test fun tappingABetterVestInTheStashWearsItAndSendsTheOldOneToTheStash() {
        val p = Profile.fresh()
        val old = ItemStack(Catalog.VEST_SOFT)
        p.loadout.slots[Slot.ARMOR] = old
        val police = ItemStack(Catalog.VEST_POLICE)
        assertTrue(p.stash.tryAdd(police))
        assertNull(StashOps.autoMove(p, police))
        assertSame(police, p.loadout[Slot.ARMOR])
        assertTrue(p.stash.contains(old))
        assertTrue(!p.stash.contains(police))
    }

    @Test fun tappingTheSameKindOfGearIntoAnEmptySlotStillWearsIt() {
        val p = Profile.fresh()
        p.loadout.slots.remove(Slot.HELMET)
        val cap = ItemStack(Catalog.HELM_CAP)
        assertTrue(p.stash.tryAdd(cap))
        assertNull(StashOps.autoMove(p, cap))
        assertSame(cap, p.loadout[Slot.HELMET])
    }
}

class CompareTest {
    @Test fun aRifleIsComparedOnWhatItsRoundsDoToo() {
        val heron = ItemStack.loadedWeapon(Catalog.STRELOK)
        val harrier = ItemStack.loadedWeapon(Catalog.VK74)
        val line = StashOps.compare(heron, harrier).first { it.label == "Hits for" }
        val want = if (heron.magAmmo!!.ammo!!.damage > harrier.magAmmo!!.ammo!!.damage) StashOps.Verdict.BETTER else StashOps.Verdict.WORSE
        assertEquals(want, line.verdict)
    }
}

class DocketLineTest {
    @Test fun aDocketNamesEveryObjectiveNotJustHowManyMore() {
        assertEquals("Bring 3 Bandages, bring 1 Field medkit", TraderLines.objectiveLine(listOf("Bring 3 Bandages", "Bring 1 Field medkit")))
        assertEquals("Put down 6 Waders", TraderLines.objectiveLine(listOf("Put down 6 Waders")))
    }
}

class FirstTaskFlowTest {
    @Test fun gettingOutOfTheFirstRaidReadiesGraviksTaskAndLosingItDoesNot() {
        val won = Profile.fresh()
        assertNull(com.blarkov.game.core.Tasks.accept(won, GameState.FIRST_TASK))
        val changes = won.applyRaid(com.blarkov.game.core.Equipment(), com.blarkov.game.core.RaidStatus.SURVIVED, 0, com.blarkov.game.core.RaidLog())
        assertTrue(changes.any { it.taskId == GameState.FIRST_TASK && it.readyToHandIn })
        assertEquals(1, tasksReady(won))

        val lost = Profile.fresh()
        assertNull(com.blarkov.game.core.Tasks.accept(lost, GameState.FIRST_TASK))
        val c2 = lost.applyRaid(com.blarkov.game.core.Equipment(), com.blarkov.game.core.RaidStatus.KIA, 0, com.blarkov.game.core.RaidLog())
        assertTrue(c2.none { it.readyToHandIn })
        assertEquals(0, tasksReady(lost))
    }
}
