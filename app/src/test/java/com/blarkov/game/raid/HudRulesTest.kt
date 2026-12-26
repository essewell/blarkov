package com.blarkov.game.raid

import com.blarkov.game.core.RaidStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HudRulesTest {
    @Test fun theHudIsHiddenUntilTheRaidIsReadyAndAfterItEnds() {
        assertFalse(HudRules.live(HudState()))
        assertTrue(HudRules.live(HudState(ready = true)))
        assertFalse(HudRules.live(HudState(ready = true, status = RaidStatus.KIA)))
        assertFalse(HudRules.live(HudState(ready = true, status = RaidStatus.SURVIVED)))
    }

    @Test fun keysAreNeverSmallerThan48() {
        assertEquals(48f, HudRules.keyDp(48, 0.9f), 0f)
        assertEquals(50.4f, HudRules.keyDp(56, 0.9f), 0.01f)
        assertEquals(64.4f, HudRules.keyDp(56, 1.15f), 0.01f)
    }

    @Test fun staminaShowsOnlyWhileUsedOrRecovering() {
        assertFalse(HudRules.staminaShown(HudState(stamina = 1f)))
        assertTrue(HudRules.staminaShown(HudState(stamina = 1f, sprinting = true)))
        assertTrue(HudRules.staminaShown(HudState(stamina = 0.4f)))
        assertTrue(HudRules.staminaShown(HudState(stamina = 0.1f, breathless = true)))
    }

    @Test fun nearestExitAndItsLine() {
        val far = ExitMark("Toll Arch", true, "open", 0f, 120f)
        val near = ExitMark("Eelman's Punt", false, "7,000 mk", 1f, 41.6f)
        assertEquals("a shut exit far off is not the one named", far, HudRules.nearestExit(listOf(far, near)))
        val shutClose = ExitMark("Gantry Stair", false, "shut", 2f, 9f)
        assertEquals("a shut one close by is", shutClose, HudRules.nearestExit(listOf(far, near, shutClose)))
        assertNull(HudRules.nearestExit(listOf(near)))
        val unpaid = ExitMark("Eelman's Punt", false, "7,000 mk", 1f, 7f, payable = false)
        assertEquals("an exit he cannot pay for is not the one named", far, HudRules.nearestExit(listOf(far, unpaid)))
        assertNull(HudRules.nearestExit(listOf(unpaid)))
        assertEquals("one he can pay for, close, is", near.copy(tiles = 7f), HudRules.nearestExit(listOf(far, near.copy(tiles = 7f))))
        assertNull(HudRules.nearestExit(emptyList()))
        assertEquals("Eelman's Punt, 42 m, 7,000 mk", HudRules.exitLine(near))
        assertEquals("Toll Arch, 120 m", HudRules.exitLine(far))
    }

    @Test fun aDoorHasTheDoorGlyphWhetherItOpensOrCloses() {
        assertEquals("door", interactGlyph("Open door"))
        assertEquals("door", interactGlyph("Close door"))
        assertEquals("open", interactGlyph("Search crate"))
    }

    @Test fun progressNamesWhatIsHappening() {
        assertTrue(HudRules.progress(HudState()).isEmpty())
        assertEquals(listOf("Reloading" to 0.5f), HudRules.progress(HudState(reloadFrac = 0.5f)))
        assertEquals("Dressing the wound", HudRules.progress(HudState(healFrac = 0.2f, bleeding = true)).single().first)
        assertEquals("Healing", HudRules.progress(HudState(healFrac = 0.2f)).single().first)
        assertEquals("Leaving by the Storm Drain", HudRules.progress(HudState(extractName = "Storm Drain", extractFrac = 0.3f)).first().first)
    }

    @Test fun reloadPulsesAtTheLastQuarterOfAMagazineButNotWhenEmptyOrUnarmed() {
        assertTrue(HudRules.lowMagazine(HudState(mag = 7, magSize = 30)))
        assertFalse(HudRules.lowMagazine(HudState(mag = 8, magSize = 30)))
        assertFalse(HudRules.lowMagazine(HudState(mag = 0, magSize = 30)))
        assertFalse(HudRules.lowMagazine(HudState()))
    }

    @Test fun roundsAreCountableAndLargeMagazinesScale() {
        assertEquals(12 to 5, HudRules.pips(5, 12))
        assertEquals(30 to 30, HudRules.pips(30, 30))
        assertEquals(30 to 15, HudRules.pips(30, 60))
        assertEquals(30 to 1, HudRules.pips(1, 60))
        assertEquals(0 to 0, HudRules.pips(0, 0))
    }

    @Test fun clockFormat() {
        assertEquals("08:14", HudRules.clock(494))
        assertEquals("00:00", HudRules.clock(-3))
        assertTrue(HudRules.lastMinutes(HudState(timeLeft = 180)))
        assertFalse(HudRules.lastMinutes(HudState(timeLeft = 181)))
        assertFalse(HudRules.lastMinutes(HudState(timeLeft = 0)))
    }

    @Test fun turnsTakeTheShortWay() {
        assertEquals(-0.1f, HudRules.delta(6.18319f, 0f), 0.01f)
        assertEquals(0.5f, HudRules.delta(0.5f, 0f), 0.001f)
    }
}

class PauseWordsTest {
    @Test fun leavingSaysWhatYouLose() {
        assertEquals("Leave now and everything you carry stays here. The lockbox comes home.", leaveWords(0))
        assertEquals("Leave now and everything you carry stays here, 38,400 mk of it. The lockbox comes home.", leaveWords(38_400))
    }
}

class KeysAndStripTest {
    private fun exit(name: String, open: Boolean, bearing: Float, tiles: Float) = ExitMark(name, open, if (open) "open" else "shut", bearing, tiles)

    @Test fun keysSinkOnlyWhenNothingIsHappening() {
        assertTrue(HudRules.keysFade(5000, HudState()))
        assertFalse(HudRules.keysFade(3000, HudState()))
        assertFalse(HudRules.keysFade(9000, HudState(threat = true)))
        assertFalse(HudRules.keysFade(9000, HudState(bleeding = true)))
    }

    @Test fun marksAtTheSameBearingAreSpreadAtLeastAGapApart() {
        val exits = listOf(exit("A", true, 0f, 50f), exit("B", true, 0.02f, 60f), exit("C", false, -0.01f, 70f))
        val marks = HudRules.stripMarks(exits, 0f, 1.3f, 150f, 130f, 300f, 22f, 1f)
        assertEquals(3, marks.size)
        for (a in marks) for (b in marks) if (a !== b) assertTrue(kotlin.math.abs(a.x - b.x) >= 22f)
        assertEquals("A", marks.first().exit.name)
    }

    @Test fun exitsOutOfViewAreOneMarkPerSideWithACount() {
        val exits = listOf(exit("Near", true, 3f, 20f), exit("Far", false, 3.1f, 90f), exit("Left", true, -2.5f, 40f))
        val marks = HudRules.stripMarks(exits, 0f, 1.3f, 150f, 130f, 300f, 22f, 1f)
        assertEquals(2, marks.size)
        assertTrue(marks.all { it.atEdge })
        assertEquals(2, marks.first { it.x > 150f }.count)
        assertEquals("Near", marks.first { it.x > 150f }.exit.name)
        assertEquals(1, marks.first { it.x < 150f }.count)
    }

    @Test fun marksNeverOverlapAndEveryExitIsCounted() {
        val exits = listOf(
            exit("A", true, 1.25f, 20f), exit("B", false, 1.28f, 30f), exit("C", true, 1.1f, 40f),
            exit("D", true, 2.4f, 50f), exit("E", false, -1.29f, 60f), exit("F", true, -2f, 70f),
        )
        for (step in 0 until 360) {
            val aim = Math.toRadians(step.toDouble()).toFloat()
            val marks = HudRules.stripMarks(exits, aim, 1.3f, 150f, 130f, 300f, 22f, 1f)
            for (a in marks) for (b in marks) if (a !== b) assertTrue("overlap at $step", kotlin.math.abs(a.x - b.x) >= 21.9f)
            assertEquals("lost an exit at $step", exits.size, marks.sumOf { it.count })
        }
    }
}

class UnderTheHudTest {
    @Test fun aManInTheMiddleOfTheScreenIsMidScreen() {
        val spots = HudRules.spotsOnScreen(listOf(0f to 0f), 2000f, 1000f)
        assertEquals(listOf(1000f to 500f), spots)
    }

    @Test fun aManUnderTheStripMakesItFadeAndOneBesideItDoesNot() {
        val strip = floatArrayOf(700f, 0f, 1300f, 210f)
        fun under(u: Float, v: Float) = HudRules.under(strip[0], strip[1], strip[2], strip[3], 20f, HudRules.spotsOnScreen(listOf(u to v), 2000f, 1000f))
        assertTrue("on the strip", under(0f, -0.4f))
        assertTrue("a hand's breadth under it", under(0.1f, -0.27f))
        assertFalse("well below it", under(0f, 0f))
        assertFalse("off to the side", under(0.5f, -0.4f))
    }

    @Test fun noMenMeansNothingFades() {
        assertFalse(HudRules.under(0f, 0f, 2000f, 1000f, 0f, emptyList()))
    }
}
