package com.blarkov.game.ui

import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.Catalog
import com.blarkov.game.core.Forecast
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Mood
import com.blarkov.game.core.Profile
import com.blarkov.game.core.Slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeployInfoTest {
    private val map = Brackwater.build()

    @Test fun everyMoodHasItsLine() {
        Mood.values().forEach { assertTrue(DeployInfo.moodLine(it).isNotBlank()) }
        assertEquals("Dark. Whoever is in there has a torch.", DeployInfo.moodLine(Mood.DEAD_WATER))
    }

    @Test fun withoutARadioTheWeatherIsNotKnownButTheExitsStillShow() {
        val p = Profile.fresh()
        val rows = DeployInfo.tideRows(p, map, Forecast(1, Mood.FRET, emptySet(), false, 0))
        assertEquals("Weather: no radio", rows.first().text)
        assertFalse(rows.first().known)
        assertTrue(rows.any { it.text == "Eelman's Punt: 7,000 mk, carried in your bag" })
        assertTrue(rows.any { it.text.startsWith("Sluice Gate") })
    }

    @Test fun warningsComeInOrderAndNeverBlock() {
        val p = Profile.fresh()
        assertTrue(DeployInfo.warnings(p).isEmpty())
        p.loadout.slots.remove(Slot.PRIMARY); p.loadout.slots.remove(Slot.HOLSTER)
        assertEquals("No weapon.", DeployInfo.warnings(p).first())
    }

    @Test fun lockboxLineIsHonest() {
        val p = Profile.fresh()
        assertEquals("Lockbox: nothing in it.", DeployInfo.lockboxLine(p))
        p.loadout.secure.add(ItemStack(Catalog.MONEY, 5_000))
        assertTrue(DeployInfo.lockboxLine(p).endsWith("Comes home whatever happens."))
    }
}

class OverloadTest {
    @Test fun theWarningMatchesWhatCoreDoesAtTheOverloadedWeight() {
        val kg = com.blarkov.game.core.Tuning.STAMINA_HEAVY_KG
        // Slower on foot, a sprint that drains faster, and breath that returns slower; sprinting itself is still allowed.
        assertTrue(1f - (kg - com.blarkov.game.core.Tuning.LOAD_FREE_KG) * com.blarkov.game.core.Tuning.LOAD_SLOWDOWN_PER_KG < 0.8f)
        assertTrue(com.blarkov.game.core.Stamina.drainPerSec(kg) >= 2 * com.blarkov.game.core.Stamina.drainPerSec(0f))
        assertTrue(com.blarkov.game.core.Stamina.regenPerSec(kg) < com.blarkov.game.core.Stamina.regenPerSec(0f))
    }

    @Test fun carryingFortyKilosWarnsInThoseWords() {
        val p = Profile.fresh()
        p.loadout.slots[Slot.BACKPACK] = ItemStack(Catalog.BAG_RAID)
        repeat(7) { assertTrue(p.loadout.slots[Slot.BACKPACK]!!.grid!!.add(ItemStack(Catalog.FUEL)) == 0) }
        assertTrue(p.loadout.totalWeight() >= com.blarkov.game.core.Tuning.STAMINA_HEAVY_KG)
        assertTrue(DeployInfo.warnings(p).contains(DeployInfo.OVERLOADED))
    }
}
