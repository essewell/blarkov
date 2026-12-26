package com.blarkov.game.render

import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Tile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure parts of the second look at the place: still water, the folded border, decks, tree stands. */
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

    @Test fun foldedBorderCutsAtEdgesAndChunkBorders() {
        val out = FloatArray(MapChunks.FOLD_SEGS * 4)
        val n = MapChunks.foldSegments(-3f, 12f, 110f, out)
        assertEquals(3, n)
        // West of the map: 3 tiles of the first chunk, drawn the other way round.
        assertEquals(-3f, out[0], 0f); assertEquals(0f, out[1], 0f); assertEquals(3f, out[2], 0f); assertEquals(0f, out[3], 0f)
        assertEquals(0f, out[4], 0f); assertEquals(8f, out[5], 0f); assertEquals(8f, out[8], 0f); assertEquals(12f, out[9], 0f)
        // East of it: the last chunk is only 6 tiles wide, and the fold goes round the real edge, not the chunk's.
        val e = MapChunks.foldSegments(106f, 114f, 110f, out)
        assertEquals(2, e)
        assertEquals(110f, out[1], 0f); assertEquals(106f, out[2], 0f); assertEquals(110f, out[3], 0f)
        assertEquals(110f, out[4], 0f); assertEquals(114f, out[5], 0f); assertEquals(110f, out[6], 0f); assertEquals(106f, out[7], 0f)
    }

    @Test fun foldedPiecesNeverStraddleAChunkOfThePictureTheyShow() {
        val out = FloatArray(MapChunks.FOLD_SEGS * 4)
        for (lo in listOf(-16f, -13.5f, 70f)) {
            val n = MapChunks.foldSegments(lo, lo + 40f, 80f, out)
            var at = lo
            for (i in 0 until n) {
                assertEquals("pieces run on without gaps", at, out[i * 4], 1e-4f); at = out[i * 4 + 1]
                val a = out[i * 4 + 2]; val b = out[i * 4 + 3]
                assertEquals("one chunk of the source", Math.floor(((a + b) / 2f / 8f).toDouble()), Math.floor((minOf(a, b) / 8f + 1e-4f).toDouble()), 0.0)
                assertTrue("never wider than a chunk", Math.abs(b - a) <= 8f + 1e-4f)
            }
            assertEquals(lo + 40f, at, 1e-4f)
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
