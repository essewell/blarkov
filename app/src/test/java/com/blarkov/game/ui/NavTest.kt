package com.blarkov.game.ui

import com.blarkov.game.core.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavTest {
    @Test fun backClosesWhatIsOnTopThenGoesUp() {
        val n = NavStack(Dest.Title)
        n.push(Dest.Hideout); n.push(Dest.StationSheet(Station.STOVE)); n.push(Dest.Settings)
        // overlays do not stack: settings replaced the station sheet
        assertEquals(Dest.Settings, n.top); assertEquals(Dest.Hideout, n.base)
        assertTrue(n.back()); assertEquals(Dest.Hideout, n.top); assertNull(n.overlay)
        assertTrue(n.back()); assertEquals(Dest.Title, n.top)
    }

    @Test fun onTheFirstScreenBackSaysSoSoTheAppCanLeave() {
        assertFalse(NavStack(Dest.Title).back())
    }

    @Test fun pushingTheSameScreenTwiceDoesNotDoubleIt() {
        val n = NavStack(Dest.Hideout); n.push(Dest.Stash); n.push(Dest.Stash)
        assertEquals(2, n.depth)
    }

    @Test fun replaceSwapsTheTopSoBackSkipsIt() {
        val n = NavStack(Dest.Hideout); n.push(Dest.Trader("gravik")); n.replace(Dest.Trader("mira", TraderTab.TASKS))
        assertEquals(Dest.Trader("mira", TraderTab.TASKS), n.top); assertEquals(2, n.depth)
        n.back(); assertEquals(Dest.Hideout, n.top)
    }

    @Test fun resetStartsTheWayAgain() {
        val n = NavStack(Dest.Title); n.push(Dest.Hideout); n.push(Dest.Deploy)
        n.reset(Dest.Hideout)
        assertEquals(1, n.depth); assertEquals(Dest.Hideout, n.top)
    }
}

class SettingsTest {
    @Test fun roundTrips() {
        val s = Settings(sound = 0, music = 2, vibration = 4, shake = 1, leftHanded = true, hints = false, hudSize = 2)
        assertEquals(s, Settings.decode(s.encode()))
    }

    @Test fun brokenOrMissingTextGivesTheDefaults() {
        assertEquals(Settings(), Settings.decode(null))
        assertEquals(Settings(), Settings.decode("garbage;;==;sound"))
    }

    @Test fun outOfRangeValuesAreClamped() {
        val s = Settings.decode("sound=99;hud=7;shake=-3")
        assertEquals(Settings.NOTCHES, s.sound); assertEquals(0, s.shake); assertEquals(Settings.HUD_SCALES.lastIndex, s.hudSize)
        assertEquals(1.15f, s.hudScale, 0.001f)
    }
}
