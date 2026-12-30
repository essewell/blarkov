package com.blarkov.game.core

import kotlin.math.hypot

/** What the bots may spend in one tick on searches. Each tick it is refilled; a bot that finds it empty waits for the next tick. */
class AiBudget {
    var paths = 0
        private set
    var coverEvals = 0
        private set

    init { reset() }

    fun reset() { paths = Tuning.AI_PATHS_PER_TICK; coverEvals = Tuning.AI_COVER_EVALS_PER_TICK }

    fun takePath(): Boolean { if (paths <= 0) return false; paths--; return true }

    /** Gives up to [want] cover-tile checks and returns how many were granted. */
    fun takeCoverEvals(want: Int): Int { val n = minOf(want, coverEvals); coverEvals -= n; return n }
}

/** A tile to hide behind and the tile next to it that sees the threat, to lean out to. [idx] is the map index of the cover tile. */
class CoverPick(val idx: Int, val x: Float, val y: Float, val leanX: Float, val leanY: Float)

/** Who has claimed which cover tile, so two bots never pick the same one. */
class CoverBook {
    private val claims = HashMap<Int, Actor>()

    fun isFreeFor(idx: Int, by: Actor): Boolean {
        val c = claims[idx] ?: return true
        return c === by || !c.alive
    }

    fun claim(idx: Int, by: Actor) { claims[idx] = by }

    fun release(by: Actor) { if (claims.isNotEmpty()) claims.values.removeAll { it === by } }

    fun holder(idx: Int): Actor? = claims[idx]?.takeIf { it.alive }
}

/**
 * Looks for cover for one bot, a few tiles per tick. Candidates are checked nearest first and the first good one wins, so
 * a bot with cover at hand pays for a handful of checks and one with none pays for a whole ring and then gives up for a while.
 * A tile is cover when a bullet from the threat is stopped by something within [BLOCKER_REACH] tiles of it, and a neighbour
 * of it can see the threat (to lean out to).
 */
class CoverSeeker {
    var pick: CoverPick? = null
        private set
    var busy = false
        private set
    private var i = 0
    private var threatX = 0f
    private var threatY = 0f
    private var minThreat = Tuning.COVER_MIN_THREAT_TILES

    fun begin(tx: Float, ty: Float, minThreatTiles: Float) {
        busy = true; i = 0; pick = null; threatX = tx; threatY = ty; minThreat = minThreatTiles
    }

    /** Spends this tick's share of the budget. True when it is finished (a [pick] or nothing in reach). */
    fun step(w: World, me: Actor): Boolean {
        if (!busy) return true
        val n = w.ai.takeCoverEvals(OFFSETS.size - i)
        if (n == 0) return false
        val cx = me.x.toInt(); val cy = me.y.toInt()
        repeat(n) {
            val o = OFFSETS[i++]
            val c = evaluate(w, me, cx + o[0], cy + o[1])
            if (c != null) { pick = c; w.cover.claim(c.idx, me); busy = false; return true }
        }
        if (i >= OFFSETS.size) { busy = false; return true }
        return false
    }

    fun clear(w: World, me: Actor) { pick = null; busy = false; w.cover.release(me) }

    private fun evaluate(w: World, me: Actor, tx: Int, ty: Int): CoverPick? {
        val map = w.map
        if (!map.inBounds(tx, ty) || !map.walkable(tx, ty) || map[tx, ty] == Tile.DOOR) return null
        val idx = ty * map.w + tx
        if (!w.cover.isFreeFor(idx, me)) return null
        val px = tx + 0.5f; val py = ty + 0.5f
        val dT = hypot(threatX - px, threatY - py)
        if (dT < minThreat || dT > MAX_THREAT_TILES) return null
        val hit = map.raycast(px, py, threatX, threatY, w.bulletBlock) ?: return null
        if (hit * dT > BLOCKER_REACH) return null
        for (d in NEIGHBOURS) {
            val nx = tx + d[0]; val ny = ty + d[1]
            if (!map.walkable(nx, ny) || map[nx, ny] == Tile.DOOR) continue
            // He leans out and back in a straight line, and a person does not fit past a corner.
            if (d[0] != 0 && d[1] != 0 && (!map.walkable(nx, ty) || !map.walkable(tx, ny))) continue
            val lx = nx + 0.5f; val ly = ny + 0.5f
            if (map.raycast(lx, ly, threatX, threatY, w.bulletBlock) == null) {
                // Lean a little past the tile centre: a thin pillar hides its own edge, so the centre alone may still be covered.
                return CoverPick(idx, px, py, lx + (lx - px) * LEAN_PAST, ly + (ly - py) * LEAN_PAST)
            }
        }
        return null
    }

    companion object {
        const val BLOCKER_REACH = 2.2f
        const val LEAN_PAST = 0.3f
        const val MAX_THREAT_TILES = 30f
        private val NEIGHBOURS = arrayOf(intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1), intArrayOf(1, 1), intArrayOf(-1, 1), intArrayOf(1, -1), intArrayOf(-1, -1))
        private val OFFSETS: List<IntArray> = run {
            val r = Tuning.COVER_RADIUS
            val all = ArrayList<IntArray>()
            for (dy in -r..r) for (dx in -r..r) if (hypot(dx.toFloat(), dy.toFloat()) <= r + 0.5f) all += intArrayOf(dx, dy)
            all.sortBy { hypot(it[0].toFloat(), it[1].toFloat()) }
            all
        }

        /** True while [pick] still hides from a threat at ([tx], [ty]). */
        fun hides(w: World, pick: CoverPick, tx: Float, ty: Float): Boolean = w.map.raycast(pick.x, pick.y, tx, ty, w.bulletBlock) != null
    }
}
