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
        assertTrue(rows.any { it.text == "Eelman's Punt: 7,000 mk" })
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
