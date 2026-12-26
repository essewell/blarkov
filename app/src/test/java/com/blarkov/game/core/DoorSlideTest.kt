package com.blarkov.game.core

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DoorSlideTest {
    /** The player starts in the corridor south of the hostel's door at (8, 27), [off] tiles beside its middle, and heads for it. */
    private fun through(off: Float, mx: Float, my: Float, startY: Float = 29.5f): Boolean {
        val map = Brackwater.build()
        map.door(8, 27)?.open = true
        val p = Actor(0, "You", Faction.PLAYER, 8.5f + off, startY)
        val w = World(map, Random(1))
        w.player = p; w.addActor(p)
        p.moveX = mx; p.moveY = my
        repeat(60) {
            w.update(1f / 60f)
            assertTrue("inside a wall at $off", map.circleFree(p.x, p.y, p.radius))
        }
        return p.y < 26.5f
    }

    @Test fun aDoorIsPassedWhateverTheOffset() {
        for (i in 0..9) {
            val off = i * 0.05f
            assertTrue("straight at $off", through(off, 0f, -1f))
            assertTrue("sloping at $off", through(off, -off, -1f))
        }
    }

    @Test fun pushingStraightAtTheWallBesideAnOpenDoorGoesThroughWithinASecond() {
        for (off in listOf(0f, 0.4f, 0.6f, 0.8f)) {
            assertTrue("right of the door by $off", through(off, 0f, -1f, startY = 28.6f))
            assertTrue("left of the door by $off", through(-off, 0f, -1f, startY = 28.6f))
        }
    }

    @Test fun aWallFarFromTheDoorIsStillAWall() {
        assertTrue("1.5 tiles off is not led", !through(1.5f, 0f, -1f, startY = 28.6f))
    }

    @Test fun aShutDoorLeadsNowhere() {
        val map = Brackwater.build()
        val p = Actor(0, "You", Faction.PLAYER, 9.2f, 29.5f)
        val w = World(map, Random(1))
        w.player = p; w.addActor(p)
        p.moveX = 0f; p.moveY = -1f
        repeat(60) { w.update(1f / 60f) }
        assertTrue("stopped by the wall, not led through a shut door", p.y > 28f)
    }
}
