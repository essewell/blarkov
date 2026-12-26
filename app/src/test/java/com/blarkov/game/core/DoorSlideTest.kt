package com.blarkov.game.core

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DoorSlideTest {
    /** The player starts in the corridor south of the hostel's door at (8, 27), [off] tiles beside its middle, and heads for it. */
    private fun through(off: Float, mx: Float, my: Float): Boolean {
        val map = Brackwater.build()
        map.door(8, 27)?.open = true
        val p = Actor(0, "You", Faction.PLAYER, 8.5f + off, 29.5f)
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
}
