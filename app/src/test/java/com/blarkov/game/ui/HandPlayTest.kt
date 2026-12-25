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
