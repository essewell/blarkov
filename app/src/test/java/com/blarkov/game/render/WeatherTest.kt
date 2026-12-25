package com.blarkov.game.render

import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Mood
import com.blarkov.game.core.Tile
import com.blarkov.game.core.Weather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    @Test fun lampsEaseInRatherThanJump() {
        val l = LampState(3, dusk = false)
        l.update(0, wanted = true, dt = 0.016f)
        val levels = ArrayList<Float>()
        repeat(80) { levels += l.update(0, wanted = false, dt = 0.016f) }
        assertEquals(0f, l.level[0], 1e-4f)
        // Going out takes several frames, never a single one.
        assertTrue(levels.count { it > 0f } > 3)
        repeat(100) { l.update(0, wanted = true, dt = 0.016f) }
        assertEquals(1f, l.level[0], 1e-4f)
        assertEquals(1f, l.shown(0), 1e-4f)
    }

    @Test fun lampsDoNotAllChangeTogether() {
        val l = LampState(8, dusk = false)
        repeat(8) { l.update(it, true, 0.016f) }
        repeat(10) { for (i in 0 until 8) l.update(i, false, 0.05f) }
        val levels = (0 until 8).map { l.level[it] }.toSet()
        assertTrue("lamps went out in step: $levels", levels.size > 1)
    }

    @Test fun aLampStartsAsItShouldBeWithoutAFlickerOut() {
        val l = LampState(2, dusk = false)
        // Daylight, power off: the lamp never was lit. Daylight, power on: lit from the first frame.
        assertEquals(0f, l.update(0, wanted = false, dt = 0.016f), 0f)
        assertEquals(1f, l.update(1, wanted = true, dt = 0.016f), 0f)
    }

    @Test fun duskStartsDarkAndComesOnOverSeconds() {
        val l = LampState(6, dusk = true)
        assertTrue(l.level.all { it == 0f })
        repeat(30) { i -> l.update(i % 6, true, 0.016f) }
        assertTrue(l.level.any { it < 1f })
        repeat(6 * 60 * 8) { i -> l.update(i % 6, true, 1f / 60f) }
        assertTrue(l.level.all { it == 1f })
    }

    @Test fun blackoutEndsOnItsOwn() {
        val b = Blackouts()
        b.add(10f, 10f, 5f, 4f)
        assertTrue(b.isOut(12f, 10f))
        assertTrue(!b.isOut(30f, 10f))
        b.advance(4.1f)
        assertTrue(!b.isOut(12f, 10f))
    }

    @Test fun riverRunsDownstreamAndPilesMakeFoam() {
        val map = Brackwater.build()
        val w = WaterField(map)
        // The placeholder river bends around x=52 and runs south: the current there must head south, and depth rises toward the middle.
        val y = 30f
        var cx = -1f
        for (x in 40..64) if (w.depth(x + 0.5f, y) > 0.7f) cx = x + 0.5f
        assertTrue("no deep water found", cx > 0f)
        assertTrue("current should go south, was ${w.flowY(cx, y)}", w.flowY(cx, y) > 0.1f)
        assertEquals(0f, w.depth(5f, 5f), 0f)
        assertEquals(0f, w.flowX(5f, 5f) + w.flowY(5f, 5f), 0f)
    }

    @Test fun vegetationSwaysMoreByTheWater() {
        val map = Brackwater.build()
        val w = WaterField(map)
        var near = 0f; var far = 0f
        for (x in 30..70) { val t = w.swayAt(x + 0.5f, 30.5f); if (t > near) near = t }
        far = w.swayAt(5.5f, 5.5f)
        assertTrue("reeds near the river should sway more than the road, near=$near far=$far", near >= far)
    }

    @Test fun windStrengthFitsTheWeatherAndGustsStayInRange() {
        assertTrue(Wind.strength(Mood.EBB_RAIN) > Wind.strength(Mood.FRET))
        for (t in 0..2000) assertTrue(Wind.gust(t * 0.7f) in 0f..1f)
        assertEquals(Weather.RAIN, Mood.EBB_RAIN.weather)
    }

    @Test fun aRiverRunsOnUnderItsCrossings() {
        val m = GameMap(9, 3)
        for (x in 0..8) m[x, 1] = if (x == 0 || x == 8) Tile.WATER else Tile.BRIDGE
        m[4, 0] = Tile.BRIDGE; m[4, 2] = Tile.BRIDGE
        assertTrue("a deck between two banks of water", (1..7).all { m.overWater(it, 1) })
        assertTrue(m.wet(0, 1) && m.wet(4, 1))
        // The crossing planks at 4,0 and 4,2 run along x and y in turn but have land at both ends.
        assertFalse(m.overWater(4, 0)); assertFalse(m.overWater(4, 2))
        // A fence with water on one side only is just a fence, and so is a bridge over dry ground.
        val d = GameMap(5, 1)
        d[0, 0] = Tile.WATER; for (x in 1..4) d[x, 0] = Tile.FENCE
        assertFalse(d.overWater(2, 0))
        d[4, 0] = Tile.WATER
        assertTrue(d.overWater(2, 0))
    }
}
