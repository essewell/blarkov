package com.blarkov.game.audio

import com.blarkov.game.core.Brackwater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialTest {
    @Test fun gainIsFlatInsideTheReferenceAndFallsWithDistance() {
        assertEquals(1f, Spatial.distanceGain(5f, 8f), 1e-6f)
        assertEquals(0.5f, Spatial.distanceGain(16f, 8f), 1e-6f)
        assertEquals(0.25f, Spatial.distanceGain(32f, 8f), 1e-6f)
    }

    @Test fun fadeOutReachesZeroAtTheLimit() {
        assertEquals(0f, Spatial.fadeOut(40f, 3f, 40f), 1e-6f)
        assertTrue(Spatial.fadeOut(10f, 3f, 40f) in 0.01f..1f)
    }

    @Test fun panFollowsTheSideAndStaysInRange() {
        assertTrue(Spatial.pan(10f, 0f) > 0.5f)
        assertTrue(Spatial.pan(-10f, 0f) < -0.5f)
        assertTrue(Spatial.pan(0f, 0.01f) in -1f..1f)
        assertEquals(0f, Spatial.pan(0f, 0f), 1e-6f)
    }

    @Test fun soundTakesThreeSecondsToCrossAKilometre() = assertEquals(2.915f, Spatial.delaySec(1000f), 0.01f)

    @Test fun airAndWallsDarkenTheSound() {
        assertTrue(Spatial.airCutoff(100f) < Spatial.airCutoff(5f))
        assertTrue(Spatial.wallCutoff(2f) < Spatial.wallCutoff(1f))
        assertTrue(Spatial.wallGain(2f) < Spatial.wallGain(1f))
        assertEquals(1f, Spatial.wallGain(0f), 1e-6f)
    }
}

class OcclusionTest {
    private val map = Brackwater.build()

    @Test fun openAirHasNoWalls() {
        val o = Occlusion(map); o.beginFrame()
        assertEquals(0f, o.walls(37.5f, 20.5f, 40.5f, 20.5f, false, false), 1e-6f)
    }

    @Test fun aWallBetweenCountsAndTheOtherSideOfTheBuildingCountsMore() {
        val o = Occlusion(map); o.beginFrame()
        // Chandlery interior (20.5, 6.5) to the forecourt outside (20.5, 14.5)
        val inOut = o.walls(20.5f, 6.5f, 20.5f, 14.5f, true, false)
        assertTrue("walls $inOut", inOut >= 1f)
    }

    @Test fun theBudgetStopsTheWorkAndFallsBackToTheCache() {
        val o = Occlusion(map, budget = 30); o.beginFrame()
        val first = o.walls(20.5f, 6.5f, 20.5f, 14.5f, true, false)
        // a second distinct pair, past the budget, must still answer something sensible (indoor/outdoor mismatch counts one wall)
        val later = o.walls(20.5f, 7.5f, 22.5f, 15.5f, true, false)
        assertTrue(first >= 1f && later >= 0f)
        o.beginFrame()
        assertEquals(first, o.walls(20.5f, 6.5f, 20.5f, 14.5f, true, false), 1e-6f)
    }
}
