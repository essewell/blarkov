package com.blarkov.game.render

import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Surface
import com.blarkov.game.core.Tile
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * What the water shader and the wind need to know, worked out once from the tiles. Pure, no GL, [PX] pixels to the tile.
 *
 * [water]: R foam (collars and wakes behind piles, edges of hard shores), G and B the current as (x, y) * 0.5 + 0.5, A depth.
 * [sway]: R how much the ground vegetation moves in wind (reeds near water most, grass a little, roads and floors not at all).
 * Downstream is south, toward the estuary, wherever the shape of the river leaves a choice.
 */
class WaterField(private val map: GameMap) {
    val texW = map.w * PX
    val texH = map.h * PX
    val water = ByteArray(texW * texH * 4)
    val sway = ByteArray(texW * texH * 4)

    /** The current at a point, tiles per second times [CURRENT_SPEED], for tests and for wakes. Zero on dry land. */
    fun flowX(x: Float, y: Float) = decode(at(x, y, 1))
    fun flowY(x: Float, y: Float) = decode(at(x, y, 2))
    fun depth(x: Float, y: Float) = at(x, y, 3) / 255f
    fun foam(x: Float, y: Float) = at(x, y, 0) / 255f
    fun swayAt(x: Float, y: Float) = (sway[index(x, y) * 4].toInt() and 255) / 255f

    private fun index(x: Float, y: Float) = (y * PX).toInt().coerceIn(0, texH - 1) * texW + (x * PX).toInt().coerceIn(0, texW - 1)
    private fun at(x: Float, y: Float, c: Int) = water[index(x, y) * 4 + c].toInt() and 255
    private fun decode(b: Int) = (b - 128) / 127f

    init {
        val n = texW * texH
        val wet = FloatArray(n)
        for (i in 0 until n) wet[i] = wetness(i % texW / PX, i / texW / PX)
        val depth = depthOf(wet)
        val flow = currentOf(depth, wet)
        // Ponds and ditches stand still: their wet pixels keep the depth and the foam but lose the current.
        val moving = movingTiles(map)
        for (i in 0 until n) if (!moving[(i / texW / PX) * map.w + i % texW / PX]) { flow[i * 2] = 0f; flow[i * 2 + 1] = 0f }
        val foam = foamOf(wet, flow)
        for (i in 0 until n) {
            val o = i * 4
            water[o] = (foam[i] * 255f).toInt().coerceIn(0, 255).toByte()
            water[o + 1] = (128f + flow[i * 2] * 127f).toInt().coerceIn(0, 255).toByte()
            water[o + 2] = (128f + flow[i * 2 + 1] * 127f).toInt().coerceIn(0, 255).toByte()
            water[o + 3] = (depth[i] * 255f).toInt().coerceIn(0, 255).toByte()
        }
        val near = blur(wet, NEAR_WATER_TILES * PX)
        val moves = FloatArray(n)
        for (i in 0 until n) {
            val land = when (map[i % texW / PX, i / texW / PX]) { Tile.GRASS, Tile.DIRT, Tile.GRAVEL -> true; else -> false }
            if (land) moves[i] = GRASS_SWAY + (1f - GRASS_SWAY) * smooth(0.02f, 0.25f, near[i])
        }
        // Soft edges: the picture slides under the wind, and a hard edge would tear it against a road next door.
        val soft = blur(moves, PX)
        for (i in 0 until n) sway[i * 4] = (soft[i] * 255f).toInt().coerceIn(0, 255).toByte()
    }

    /** 1 deep water, [SHALLOW] for a wade, 0 dry. */
    private fun wetness(tx: Int, ty: Int): Float = when {
        map.wet(tx, ty) -> 1f
        map.surfaceOverrides[ty * map.w + tx] == Surface.SHALLOW_WATER -> SHALLOW
        else -> 0f
    }

    /** 0 at the bank to 1 at [DEEP_TILES] from it. Shallow water never gets deeper than its own level. */
    private fun depthOf(wet: FloatArray): FloatArray {
        val far = Float.MAX_VALUE / 4
        val d = FloatArray(wet.size) { if (wet[it] > 0f) far else 0f }
        fun relax(i: Int, j: Int, cost: Float) { if (d[j] + cost < d[i]) d[i] = d[j] + cost }
        for (y in 0 until texH) for (x in 0 until texW) {
            val i = y * texW + x
            if (d[i] == 0f) continue
            relax(i, if (x > 0) i - 1 else i, 1f); relax(i, if (y > 0) i - texW else i, 1f)
            if (x > 0 && y > 0) relax(i, i - texW - 1, DIAG); if (x < texW - 1 && y > 0) relax(i, i - texW + 1, DIAG)
        }
        for (y in texH - 1 downTo 0) for (x in texW - 1 downTo 0) {
            val i = y * texW + x
            if (d[i] == 0f) continue
            relax(i, if (x < texW - 1) i + 1 else i, 1f); relax(i, if (y < texH - 1) i + texW else i, 1f)
            if (x < texW - 1 && y < texH - 1) relax(i, i + texW + 1, DIAG); if (x > 0 && y < texH - 1) relax(i, i + texW - 1, DIAG)
        }
        // Water at the edge of the map has no bank beyond it; call it far.
        val out = FloatArray(d.size) { min(1f, d[it] / (DEEP_TILES * PX)).let { v -> v * wet[it].coerceAtLeast(0f).coerceAtMost(1f) } }
        return blur(out, PX / 2)
    }

    /** x, y per pixel. Along the banks, oriented downstream, with the middle of the river taking the direction of its edges. */
    private fun currentOf(depth: FloatArray, wet: FloatArray): FloatArray {
        val big = blur(depth, PX)
        val dx = FloatArray(depth.size); val dy = FloatArray(depth.size); val wt = FloatArray(depth.size)
        for (y in 1 until texH - 1) for (x in 1 until texW - 1) {
            val i = y * texW + x
            if (wet[i] <= 0f) continue
            val gx = big[i + 1] - big[i - 1]; val gy = big[i + texW] - big[i - texW]
            val m = sqrt(gx * gx + gy * gy)
            if (m < 1e-4f) continue
            // A quarter turn from "toward deeper" is along the bank. Pick the way that runs south.
            var ax = -gy / m; var ay = gx / m
            if (ay < 0f || (ay == 0f && ax < 0f)) { ax = -ax; ay = -ay }
            val k = min(1f, m * 40f)
            dx[i] = ax * k; dy[i] = ay * k; wt[i] = k
        }
        val r = (CURRENT_SMOOTH_TILES * PX).toInt()
        val bx = blur(dx, r); val by = blur(dy, r); val bw = blur(wt, r)
        val out = FloatArray(depth.size * 2)
        for (i in depth.indices) {
            if (wet[i] <= 0f || bw[i] < 0.01f) continue
            val m = sqrt(bx[i] * bx[i] + by[i] * by[i])
            if (m < 1e-5f) continue
            val speed = (SLOW + (1f - SLOW) * smooth(0.1f, 0.8f, depth[i])) * min(1f, bw[i] * 6f)
            out[i * 2] = bx[i] / m * speed; out[i * 2 + 1] = by[i] / m * speed
        }
        return out
    }

    /** Foam round piles and their wakes, and along walls and posts that stand at the water's edge. */
    private fun foamOf(wet: FloatArray, flow: FloatArray): FloatArray {
        val foam = FloatArray(wet.size)
        val hard = FloatArray(wet.size)
        for (i in hard.indices) if (isHard(map[i % texW / PX, i / texW / PX])) hard[i] = 1f
        val shore = blur(hard, PX / 2)
        for (i in foam.indices) if (wet[i] > 0f) foam[i] = min(1f, shore[i] * SHORE_FOAM)
        for (p in map.props) if (p.kind in PILE_KINDS && nearWater(wet, p.x, p.y, PILE_REACH)) splat(foam, flow, p.x, p.y, max(p.w, p.h) * 0.5f + 0.1f)
        for (ty in 0 until map.h) for (tx in 0 until map.w) {
            val t = map[tx, ty]
            if ((t == Tile.FENCE || t == Tile.TREE) && nearWater(wet, tx + 0.5f, ty + 0.5f, STANDS_IN_WATER)) splat(foam, flow, tx + 0.5f, ty + 0.5f, 0.28f)
        }
        return foam
    }

    private fun isHard(t: Tile) = when (t) { Tile.WALL, Tile.WALL_WOOD, Tile.CONTAINER, Tile.CRATE, Tile.WINDOW -> true; else -> false }

    private fun nearWater(wet: FloatArray, x: Float, y: Float, reach: Float): Boolean {
        val r = (reach * PX).toInt()
        val cx = (x * PX).toInt(); val cy = (y * PX).toInt()
        for (yy in max(0, cy - r)..min(texH - 1, cy + r)) for (xx in max(0, cx - r)..min(texW - 1, cx + r)) if (wet[yy * texW + xx] > 0.2f) return true
        return false
    }

    /** A collar round the pile and a wake that trails away downstream and thins out. */
    private fun splat(foam: FloatArray, flow: FloatArray, x: Float, y: Float, radius: Float) {
        val ci = min(texH - 1, (y * PX).toInt()) * texW + min(texW - 1, (x * PX).toInt())
        var fx = flow[ci * 2]; var fy = flow[ci * 2 + 1]
        val m = sqrt(fx * fx + fy * fy)
        if (m < 0.05f) { fx = 0f; fy = 1f } else { fx /= m; fy /= m }
        val reach = WAKE_TILES + radius
        val x0 = max(0, ((x - reach) * PX).toInt()); val x1 = min(texW - 1, ((x + reach) * PX).toInt())
        val y0 = max(0, ((y - reach) * PX).toInt()); val y1 = min(texH - 1, ((y + reach) * PX).toInt())
        for (py in y0..y1) for (px in x0..x1) {
            val rx = (px + 0.5f) / PX - x; val ry = (py + 0.5f) / PX - y
            val along = rx * fx + ry * fy; val across = abs(-rx * fy + ry * fx)
            val collar = smooth(radius + COLLAR_TILES, radius * 0.6f, sqrt(rx * rx + ry * ry))
            var wake = 0f
            if (along > 0f) {
                val t = along / WAKE_TILES
                if (t < 1f) wake = (1f - t) * (1f - t) * smooth(WAKE_WIDTH * (1f + 2f * t), WAKE_WIDTH * 0.25f, across) * WAKE_STRENGTH
            }
            val i = py * texW + px
            foam[i] = max(foam[i], max(collar, wake))
        }
    }

    companion object {
        const val PX = 4
        const val SHALLOW = 0.45f
        private const val DEEP_TILES = 2f
        private const val DIAG = 1.4142f
        private const val SLOW = 0.2f
        private const val CURRENT_SMOOTH_TILES = 1.5f
        private const val NEAR_WATER_TILES = 3
        private const val GRASS_SWAY = 0.25f
        private const val SHORE_FOAM = 1.6f
        private const val WAKE_TILES = 2.8f
        private const val WAKE_WIDTH = 0.13f
        private const val WAKE_STRENGTH = 0.85f
        private const val COLLAR_TILES = 0.3f
        /** A pile counts if water is within this of its middle; a fence or tree only if it stands in it. */
        private const val PILE_REACH = 0.7f
        private const val STANDS_IN_WATER = 0.3f
        private val PILE_KINDS = setOf("bollard", "pile", "piling", "post", "mooring", "lamp_post")

        /** Bodies this big and this long run with the river. Same rule as `moving_tile` in art/map/mapdata.py, whose bake agrees. */
        private const val MOVING_TILES = 50
        private const val MOVING_SPAN = 8

        /**
         * True for the tiles of the river and its basin: a connected body of water (four neighbours, wading tiles that touch it
         * included) of at least [MOVING_TILES] tiles and [MOVING_SPAN] tiles along one axis. Ponds and ditches are false.
         */
        fun movingTiles(map: GameMap): BooleanArray {
            val w = map.w; val h = map.h
            fun wade(i: Int) = map.surfaceOverrides[i] == Surface.SHALLOW_WATER
            val body = BooleanArray(w * h) { map.wet(it % w, it / w) }
            val out = BooleanArray(w * h)
            val seen = BooleanArray(w * h)
            val stack = ArrayDeque<Int>()
            val tiles = ArrayList<Int>()
            for (start in 0 until w * h) {
                if (!body[start] || seen[start]) continue
                tiles.clear(); stack.add(start); seen[start] = true
                var x0 = w; var x1 = 0; var y0 = h; var y1 = 0
                while (stack.isNotEmpty()) {
                    val i = stack.removeLast(); tiles.add(i)
                    val x = i % w; val y = i / w
                    x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y)
                    for ((dx, dy) in NEIGHBOURS) {
                        val nx = x + dx; val ny = y + dy
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                        val j = ny * w + nx
                        if (body[j] && !seen[j]) { seen[j] = true; stack.add(j) }
                    }
                }
                if (tiles.size >= MOVING_TILES && max(x1 - x0, y1 - y0) >= MOVING_SPAN) for (i in tiles) out[i] = true
            }
            // A ford or shallows beside the river runs with it.
            for (i in 0 until w * h) {
                if (out[i] || !wade(i)) continue
                val x = i % w; val y = i / w
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx in 0 until w && ny in 0 until h && out[ny * w + nx] && !wade(ny * w + nx)) { out[i] = true; break }
                }
            }
            return out
        }

        private val NEIGHBOURS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

        /** Smoothstep that also works when [e1] is below [e0]. */
        fun smooth(e0: Float, e1: Float, x: Float): Float { val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

        /** Two box blurs of radius [r] pixels, close to a Gaussian. */
        fun blurred(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
            if (r <= 0) return src
            var a = src
            repeat(2) {
                val b = FloatArray(a.size)
                for (y in 0 until h) {
                    var sum = 0f
                    for (x in -r..r) sum += a[y * w + x.coerceIn(0, w - 1)]
                    for (x in 0 until w) { b[y * w + x] = sum / (2 * r + 1); sum += a[y * w + min(x + r + 1, w - 1)] - a[y * w + max(x - r, 0)] }
                }
                val c = FloatArray(a.size)
                for (x in 0 until w) {
                    var sum = 0f
                    for (y in -r..r) sum += b[y.coerceIn(0, h - 1) * w + x]
                    for (y in 0 until h) { c[y * w + x] = sum / (2 * r + 1); sum += b[min(y + r + 1, h - 1) * w + x] - b[max(y - r, 0) * w + x] }
                }
                a = c
            }
            return a
        }
    }

    private fun blur(src: FloatArray, r: Int) = blurred(src, texW, texH, r)
    private fun smooth(e0: Float, e1: Float, x: Float) = Companion.smooth(e0, e1, x)
}
