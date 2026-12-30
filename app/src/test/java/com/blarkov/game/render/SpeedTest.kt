package com.blarkov.game.render

import com.blarkov.game.core.Brackwater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The parts of the speed and safety work that need no GL. */
class SpeedTest {
    private fun DynamicScale.run(frames: Int, ms: Float) { repeat(frames) { frame(ms) } }

    @Test fun staysFullWhenFramesAreOnTime() {
        val d = DynamicScale()
        d.run(2000, 16.7f)
        assertEquals(1f, d.scale, 0f)
    }

    @Test fun dropsInStepsToTheFloorWhenFramesRunLong() {
        val d = DynamicScale()
        d.run(DynamicScale.WARM_UP + DynamicScale.WINDOW, 30f)
        assertEquals(0.95f, d.scale, 1e-4f)
        d.run(2000, 30f)
        assertEquals("never below the floor", 0.7f, d.scale, 1e-4f)
    }

    @Test fun oneLateFrameInThreeOrFewerDoesNotCount() {
        val d = DynamicScale()
        d.run(DynamicScale.WARM_UP, 16f)
        repeat(20) { d.frame(if (it % 4 == 0) 33f else 16f) }  // a quarter late
        assertEquals(1f, d.scale, 0f)
    }

    @Test fun hitchesAreIgnored() {
        val d = DynamicScale()
        d.run(DynamicScale.WARM_UP, 16f)
        repeat(100) { d.frame(400f) }
        assertEquals(1f, d.scale, 0f)
    }

    @Test fun comesBackAfterAWhileOfCalm() {
        val d = DynamicScale()
        d.run(2000, 30f)
        assertEquals(0.7f, d.scale, 1e-4f)
        d.run(DynamicScale.CALM + 1, 12f)
        assertEquals(0.75f, d.scale, 1e-4f)
        d.run(DynamicScale.CALM * 8, 12f)
        assertEquals(1f, d.scale, 1e-4f)
    }

    @Test fun aMistakenClimbMakesTheNextOneWaitLonger() {
        val d = DynamicScale()
        d.run(2000, 30f)
        d.run(DynamicScale.CALM + 1, 12f)          // climbs to 0.75
        d.run(2 * DynamicScale.WINDOW, 30f)        // and is late at once: back to 0.7, and the wait doubles
        assertEquals(0.7f, d.scale, 1e-4f)
        d.run(DynamicScale.CALM + 1, 12f)
        assertEquals("one calm stretch is no longer enough", 0.7f, d.scale, 1e-4f)
        d.run(DynamicScale.CALM + 1, 12f)
        assertEquals(0.75f, d.scale, 1e-4f)
    }

    @Test fun aStrayLateFrameDoesNotHoldThePictureDown() {
        val d = DynamicScale()
        d.run(2000, 30f)
        repeat(DynamicScale.CALM * 12) { d.frame(if (it % 100 == 0) 25f else 12f) }  // one in a hundred is late
        assertEquals(1f, d.scale, 1e-4f)
    }

    @Test fun aClimbThatHoldsForgetsAnEarlierMistake() {
        val d = DynamicScale()
        d.run(2000, 30f)
        repeat(4) { d.run(DynamicScale.MAX_CALM + 1, 12f); d.run(2 * DynamicScale.WINDOW, 30f) }  // the wait has grown
        d.run(2000, 30f)
        // Each climb that holds halves the wait: all the way back up in well under a minute and a half.
        d.run(DynamicScale.CALM * 28, 12f)
        assertEquals(1f, d.scale, 1e-4f)
    }

    @Test fun chunksAskedForReachFurtherTheWayTheCameraMoves() {
        val still = MapChunks.reach(40f, 40f, 20f, 13f, MapChunks.MARGIN, 0f, 0f)
        val east = MapChunks.reach(40f, 40f, 20f, 13f, MapChunks.MARGIN, 10f, 0f)
        val west = MapChunks.reach(40f, 40f, 20f, 13f, MapChunks.MARGIN, -10f, 0f)
        assertEquals(still[0], east[0]); assertTrue(east[2] > still[2])
        assertEquals(still[2], west[2]); assertTrue(west[0] < still[0])
        assertEquals("no lead in the other axis", still[1], east[1]); assertEquals(still[3], east[3])
        val view = MapChunks.reach(40f, 40f, 20f, 13f, 0f, 10f, 0f)
        assertEquals(listOf(5, 5, 7, 6), view.toList())
    }

    @Test fun theWidestViewFitsTheTextureBudget() {
        // 21:9 while sprinting: 15 tiles tall, 35 wide, plus the margin, ground and roof.
        val r = MapChunks.reach(0f, 0f, 35f, 15f, MapChunks.MARGIN, 6f, 6f)
        val ground = (r[2] - r[0] + 1) * (r[3] - r[1] + 1)
        assertTrue("$ground ground chunks, a third more for roofs", ground * 4 / 3 <= MapChunks.MAX_PAIRS)
        assertTrue(MapChunks.BUDGET_MB < 220)
    }

    @Test fun rayStateCountsOnlyRealChanges() {
        val map = Brackwater.build()
        val g = RayGrid(map)
        val v = g.version
        g.refresh(); g.refresh()
        assertEquals("nothing moved", v, g.version)
        val door = map.doors.values.first()
        val was = door.open
        door.open = !was
        g.refresh()
        assertEquals(v + 1, g.version)
        g.refresh()
        assertEquals(v + 1, g.version)
        door.open = was
        g.refresh()
        assertEquals(v + 2, g.version)
    }
}
