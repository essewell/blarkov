package com.blarkov.game.core

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmptiedBoxTest {
    private fun arenaWithBox(): Pair<Arena, LootBox> {
        val a = Arena()
        val b = LootBox(a.w.newId(), ContainerKind.values().first(), a.player.x + 0.5f, a.player.y)
        b.grid.add(ItemStack(Catalog.BANDAGE, 1))
        a.w.boxes += b
        return a to b
    }

    @Test fun aBoxStillHoldingThingsOffersSearch() {
        val (a, b) = arenaWithBox()
        a.w.openBox = b
        assertNotNull(a.w.nearestInteractable())
    }

    @Test fun aBoxThatWasOpenedAndEmptiedOffersNothing() {
        val (a, b) = arenaWithBox()
        a.w.openBox = b
        b.grid.remove(b.grid.items.first().stack)
        a.w.openBox = null
        assertTrue(b.emptied)
        assertNull("no Search key on an empty box", a.w.nearestInteractable())
    }

    @Test fun aBoxNobodyHasOpenedYetIsStillSearchable() {
        val (a, b) = arenaWithBox()
        assertNotNull(a.w.nearestInteractable())
        assertTrue(!b.emptied)
    }
}
