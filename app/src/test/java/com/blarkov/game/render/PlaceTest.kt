package com.blarkov.game.render

import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Tile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure parts of the second look at the place: still water, what runs on past an exit, decks, tree stands. */
class PlaceTest {
    private val map = Brackwater.build()

    @Test fun theRiverRunsAndPondsAndDitchesStandStill() {
        val moving = WaterField.movingTiles(map)
        val river = (0 until map.w * map.h).count { moving[it] }
        assertTrue("the river and its basin are one big body, $river tiles", river > 100)
        val water = (0 until map.w * map.h).filter { map.wet(it % map.w, it / map.w) }
        val still = water.filter { !moving[it] }
        assertTrue("some water stands still", still.isNotEmpty())
        // A flow field of a standing pond must read zero, whatever its banks look like.
        val w = WaterField(map)
        val pond = still.first { (0 until 3).all { d -> map.wet(it % map.w + d, it / map.w) } }
        assertEquals(0f, w.flowX(pond % map.w + 1.5f, pond / map.w + 0.5f), 0f)
        assertEquals(0f, w.flowY(pond % map.w + 1.5f, pond / map.w + 0.5f), 0f)
    }

    @Test fun aBodyNeedsSizeAndLengthToRun() {
        val m = GameMap(70, 5)
        for (x in 0 until 60) m[x, 2] = Tile.WATER          // 60 tiles long, one wide: big enough to run
        for (x in 62 until 68) for (y in 0..4) m[x, y] = Tile.WATER   // a 6 x 5 pond: 30 tiles, 6 across
        val moving = WaterField.movingTiles(m)
        assertTrue(moving[2 * 70 + 30]); assertFalse(moving[2 * 70 + 65])
    }

    @Test fun aPathThatRunsOnStartsAtTheBorderBesideAnExit() {
        for (p in EdgePath.ALL) {
            val w = map.w.toFloat(); val h = map.h.toFloat()
            assertTrue("outside, touching the border", p.x1 == 0f || p.x0 == w || p.y1 == 0f || p.y0 == h)
            assertEquals(p.x1 == 0f || p.x0 == w, p.alongX)
            assertTrue("beside an exit", map.extracts.any { e -> p.x0 < e.x + e.w + 3 && p.x1 > e.x - 3 && p.y0 < e.y + e.h + 3 && p.y1 > e.y - 3 })
            assertTrue("inside the picture", p.row + p.y1 - p.y0 <= EdgePath.ROWS)
        }
    }

    @Test fun aRailBesideABridgeIsPartOfTheDeck() {
        val m = GameMap(6, 6)
        m[2, 2] = Tile.BRIDGE; m[3, 1] = Tile.FENCE; m[5, 5] = Tile.FENCE
        assertTrue(MapField.isDeck(m, 2, 2))
        assertTrue("a rail that touches the planks, even across a corner", MapField.isDeck(m, 3, 1))
        assertFalse("a rail far from any bridge is only a fence", MapField.isDeck(m, 5, 5))
        assertFalse(MapField.isDeck(m, 0, 0))
    }

    @Test fun insideAStandOfTreesNoTrunkCastsAStripe() {
        val lone = GameMap(9, 3).also { it[4, 1] = Tile.TREE }
        val row = GameMap(9, 3).also { for (x in 1..7) it[x, 1] = Tile.TREE }
        val one = MapField(lone).edges.size / 5 / 4
        val stand = MapField(row).edges.size / 5 / 4
        assertEquals("a lone tree keeps its trunk", 1, one)
        // The ends of the row have one neighbour and keep theirs; the five between have two and lose it.
        assertEquals(2, stand)
    }
}
