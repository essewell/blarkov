package com.blarkov.game.ui

import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Catalog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemInfoTest {
    @Test
    fun bandageNeverPromisesZeroHealth() {
        val lines = itemEffects(ItemStack(Catalog.BANDAGE))
        assertFalse(lines.any { it.contains("0 health") })
        assertTrue(lines.any { it.contains("Stops bleeding") })
    }
}
