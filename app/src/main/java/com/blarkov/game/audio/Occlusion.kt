package com.blarkov.game.audio

import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Tile
import kotlin.math.abs
import kotlin.math.floor

/**
 * How many solid walls lie between the listener and a sound, from line-of-sight steps on the map. Each query costs about
 * one step per tile of distance, so a frame has a [budget]; when it is used up the answer comes from a small cache of
 * recent results for the same pair of tiles, and failing that from whether the two are inside and outside. Allocation-free.
 */
class Occlusion(private val map: GameMap, private val budget: Int = DEFAULT_BUDGET) {
    private var spent = 0
    private val keys = LongArray(CACHE) { -1L }
    private val vals = FloatArray(CACHE)
    var skipped = 0
        private set
    var measured = 0
        private set

    fun beginFrame() { spent = 0; skipped = 0; measured = 0 }

    /** Walls between the two points: 0 is clear, 1 is one wall or a closed door, and so on, capped at 4. */
    fun walls(lx: Float, ly: Float, sx: Float, sy: Float, listenerIndoors: Boolean, sourceIndoors: Boolean): Float {
        val lt = floor(lx).toInt(); val ltY = floor(ly).toInt(); val st = floor(sx).toInt(); val stY = floor(sy).toInt()
        val key = ((lt.toLong() and 0xFFFF) shl 48) or ((ltY.toLong() and 0xFFFF) shl 32) or ((st.toLong() and 0xFFFF) shl 16) or (stY.toLong() and 0xFFFF)
        val slot = ((key * -0x61c8864680b583ebL) ushr 54).toInt() and (CACHE - 1)
        val steps = (abs(lt - st) + abs(ltY - stY)).coerceAtLeast(1)
        if (steps > MAX_STEPS || spent + steps > budget) {
            skipped++
            if (keys[slot] == key) return vals[slot]
            return if (listenerIndoors != sourceIndoors) 1f else 0f
        }
        spent += steps; measured++
        val w = count(lx, ly, sx, sy)
        keys[slot] = key; vals[slot] = w
        return w
    }

    /** Counts runs of solid tiles along the line; a thick wall counts once, plus a little for thickness. */
    private fun count(x0: Float, y0: Float, x1: Float, y1: Float): Float {
        var tx = floor(x0).toInt(); var ty = floor(y0).toInt()
        val ex = floor(x1).toInt(); val ey = floor(y1).toInt()
        val dx = x1 - x0; val dy = y1 - y0
        val stepX = if (dx > 0) 1 else -1; val stepY = if (dy > 0) 1 else -1
        val tDeltaX = if (dx != 0f) abs(1f / dx) else Float.MAX_VALUE
        val tDeltaY = if (dy != 0f) abs(1f / dy) else Float.MAX_VALUE
        var tMaxX = if (dx != 0f) (if (dx > 0) (tx + 1 - x0) else (x0 - tx)) * tDeltaX else Float.MAX_VALUE
        var tMaxY = if (dy != 0f) (if (dy > 0) (ty + 1 - y0) else (y0 - ty)) * tDeltaY else Float.MAX_VALUE
        var walls = 0f; var inWall = false; var thick = 0
        var guard = 0
        while ((tx != ex || ty != ey) && guard++ < MAX_STEPS * 3) {
            val t: Float
            if (tMaxX < tMaxY) { t = tMaxX; tMaxX += tDeltaX; tx += stepX } else { t = tMaxY; tMaxY += tDeltaY; ty += stepY }
            if (t > 1f) break
            val solid = blocksSound(tx, ty)
            if (solid) { if (!inWall) { walls += 1f; thick = 0 }; inWall = true; thick++; if (thick > 1) walls += 0.25f } else inWall = false
        }
        return walls.coerceAtMost(4f)
    }

    /** Walls, freight containers and shut doors stop sound. Crates, bushes and fences let most of it past. */
    private fun blocksSound(x: Int, y: Int): Boolean = when (map[x, y]) {
        Tile.WALL, Tile.WALL_WOOD, Tile.CONTAINER -> true
        Tile.DOOR -> map.door(x, y)?.open != true
        else -> false
    }

    private companion object {
        const val DEFAULT_BUDGET = 260
        const val MAX_STEPS = 140
        const val CACHE = 256
    }
}
