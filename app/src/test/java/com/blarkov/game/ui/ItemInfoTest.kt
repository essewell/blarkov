package com.blarkov.game.ui

import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Catalog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemInfoTest {
    private fun says(d: com.blarkov.game.core.ItemDef, word: String) = assertTrue(d.name, itemEffects(ItemStack(d)).any { word in it })

    @Test
    fun everyThingSaysWhatItIsFor() {
        says(Catalog.SPLINT, "dead limb"); says(Catalog.FLASK, "40 stamina")
        says(Catalog.CANNED, "stove"); says(Catalog.FUEL, "the stove"); says(Catalog.BATTERY, "the radio")
        says(Catalog.WIRES, "the bench and the radio"); says(Catalog.LEDGER, "traders will ask"); says(Catalog.MONEY, "Eelman's Punt")
        assertTrue(com.blarkov.game.core.Brackwater.build().extracts.any { it.name == "Eelman's Punt" })
    }

    @Test
    fun aShellSaysPelletsAndAVestSaysWhatItCovers() {
        says(Catalog.A12_BUCK, "8 pellets, 28 damage each")
        says(Catalog.VEST_SOFT, "Covers chest and stomach")
        says(Catalog.HELM_CAP, "Covers the head")
    }

    @Test
    fun bandageNeverPromisesZeroHealth() {
        val lines = itemEffects(ItemStack(Catalog.BANDAGE))
        assertFalse(lines.any { it.contains("0 health") })
        assertTrue(lines.any { it.contains("Stops bleeding") })
    }
}
