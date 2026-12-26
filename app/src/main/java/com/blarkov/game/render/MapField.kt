package com.blarkov.game.render

import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Heights
import com.blarkov.game.core.Mood
import com.blarkov.game.core.Tile
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** How far things stand from the sun: metres of height lost per tile of shadow. Low numbers are long shadows. */
fun sunSlope(m: Mood): Float = when (m) {
    Mood.LOW_TIDE -> 0.55f
    Mood.EBB_RAIN -> 1.0f
    Mood.FRET -> 1.0f
    Mood.LAST_LIGHT -> 0.34f
    Mood.DEAD_WATER -> 0.6f
}

/**
 * The static map as the light sees it, worked out once from the tiles: wall strips as they are drawn (0.45 m, not a full
 * tile), a texture of heights, and edges that cast sun shadows. Pure, no GL.
 */
class MapField(val map: GameMap) {
    /** Solid boxes that cast shadows: x0, y0, x1, y1, height. */
    class Box(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val height: Float)

    val walls = ArrayList<Box>()
    /** Shadow edges, 5 floats each: x0, y0, x1, y1, height. [indoorFrom] is the first edge that is under a roof. */
    val edges: FloatArray
    val indoorFrom: Int
    val texW = map.w * PX
    val texH = map.h * PX
    /** RGBA bytes, row by row: height (metres x 32), under a roof, closeness to walls, water. */
    val texture: ByteArray

    private fun wallish(x: Int, y: Int) = when (map[x, y]) { Tile.WALL, Tile.WALL_WOOD, Tile.WINDOW, Tile.DOOR -> true; else -> false }

    init {
        buildWalls()
        val out = FloatList()
        val inside = FloatList()
        fun put(b: Box) {
            val list = if (map.indoors(b.x0 - EDGE_PROBE, b.y0 - EDGE_PROBE) && map.indoors(b.x1 + EDGE_PROBE, b.y1 + EDGE_PROBE)) inside else out
            list.edge(b.x0, b.y0, b.x1, b.y0, b.height); list.edge(b.x1, b.y0, b.x1, b.y1, b.height)
            list.edge(b.x1, b.y1, b.x0, b.y1, b.height); list.edge(b.x0, b.y1, b.x0, b.y0, b.height)
        }
        walls.forEach(::put)
        for (p in map.props) {
            val list = if (map.indoors(p.x, p.y)) inside else out
            val round = p.kind in ROUND_PROPS || p.kind in THIN_PROPS
            val thin = if (p.kind in THIN_PROPS) THIN_FILL else 1f
            val sides = if (round) 8 else 4
            var px = 0f; var py = 0f
            for (i in 0..sides) {
                // A rotated rectangle, or an octagon for barrels and posts.
                val a = (i + 0.5f) * 2f * PI_F / sides
                val lx: Float; val ly: Float
                if (round) { lx = cos(a) * p.w / 2f * thin; ly = sin(a) * p.h / 2f * thin }
                else { lx = (if (cos(a) > 0) 0.5f else -0.5f) * p.w * PROP_FILL; ly = (if (sin(a) > 0) 0.5f else -0.5f) * p.h * PROP_FILL }
                val x = p.x + lx * cos(p.rot) - ly * sin(p.rot); val y = p.y + lx * sin(p.rot) + ly * cos(p.rot)
                if (i > 0) list.edge(px, py, x, y, p.height)
                px = x; py = y
            }
        }
        for (y in 0 until map.h) for (x in 0 until map.w) when (map[x, y]) {
            // In a stand of trees the crowns already shade the ground: one trunk box per tile there threw a picket fence of stripes.
            Tile.TREE -> if (treeNeighbours(x, y) < STAND) put(Box(x + 0.5f - TRUNK, y + 0.5f - TRUNK, x + 0.5f + TRUNK, y + 0.5f + TRUNK, TRUNK_HEIGHT))
            Tile.FENCE -> put(Box(x + 0.5f - POST, y + 0.5f - POST, x + 0.5f + POST, y + 0.5f + POST, Heights.FENCE))
            else -> {}
        }
        indoorFrom = out.size / 5
        edges = out.array() + inside.array()
        texture = cached(map) ?: buildTexture().also { last = WeakReference(map) to it }
    }

    private fun treeNeighbours(x: Int, y: Int) = listOf(map[x - 1, y], map[x + 1, y], map[x, y - 1], map[x, y + 1]).count { it == Tile.TREE }

    /** Runs of wall tiles become one strip each way; a strip reaches a neighbouring door or window so there is no gap. */
    private fun buildWalls() {
        val pad = (1f - WALL_THICK) / 2f
        fun solid(x: Int, y: Int) = map[x, y] == Tile.WALL || map[x, y] == Tile.WALL_WOOD
        for (y in 0 until map.h) for (x in 0 until map.w) {
            if (map[x, y] == Tile.WINDOW) {
                val ew = wallish(x - 1, y) && wallish(x + 1, y)
                walls += if (ew) Box(x.toFloat(), y + pad, x + 1f, y + 1 - pad, SILL) else Box(x + pad, y.toFloat(), x + 1 - pad, y + 1f, SILL)
            }
            if (!solid(x, y)) continue
            val alone = !wallish(x - 1, y) && !wallish(x + 1, y) && !wallish(x, y - 1) && !wallish(x, y + 1)
            if (alone) { walls += Box(x + pad, y + pad, x + 1 - pad, y + 1 - pad, Heights.WALL); continue }
            if (!solid(x - 1, y) && (wallish(x - 1, y) || wallish(x + 1, y))) {
                var e = x; while (solid(e + 1, y)) e++
                walls += Box(if (wallish(x - 1, y)) x.toFloat() else x + pad, y + pad, if (wallish(e + 1, y)) e + 1f else e + 1 - pad, y + 1 - pad, Heights.WALL)
            }
            if (!solid(x, y - 1) && (wallish(x, y - 1) || wallish(x, y + 1))) {
                var e = y; while (solid(x, e + 1)) e++
                walls += Box(x + pad, if (wallish(x, y - 1)) y.toFloat() else y + pad, x + 1 - pad, if (wallish(x, e + 1)) e + 1f else e + 1 - pad, Heights.WALL)
            }
        }
    }

    private fun buildTexture(): ByteArray {
        val height = FloatArray(texW * texH)
        fun raise(b: Box) {
            for (py in max(0, (b.y0 * PX).toInt()) until min(texH, (b.y1 * PX + 0.5f).toInt())) for (px in max(0, (b.x0 * PX).toInt()) until min(texW, (b.x1 * PX + 0.5f).toInt()))
                height[py * texW + px] = max(height[py * texW + px], b.height)
        }
        walls.forEach(::raise)
        val tall = BooleanArray(height.size) { height[it] > 1.5f }
        for (p in map.props) {
            if (!p.solid) continue
            val c = cos(p.rot); val s = sin(p.rot); val r = max(p.w, p.h)
            for (py in max(0, ((p.y - r) * PX).toInt()) until min(texH, ((p.y + r) * PX).toInt())) for (px in max(0, ((p.x - r) * PX).toInt()) until min(texW, ((p.x + r) * PX).toInt())) {
                val dx = (px + 0.5f) / PX - p.x; val dy = (py + 0.5f) / PX - p.y
                if (underProp(p.kind, p.w, p.h, dx * c + dy * s, -dx * s + dy * c)) height[py * texW + px] = max(height[py * texW + px], p.height)
            }
        }
        // Worked out one after the other, so that no more than three of these 9 MB arrays are alive at once: a second raid on a phone ran out of memory here.
        val water = waterMask()
        clearHulls(water)
        val occ = blur(FloatArray(tall.size) { if (tall[it]) 1f else 0f }, AO_RADIUS)
        val out = ByteArray(texW * texH * 4)
        for (i in 0 until texW * texH) {
            val x = i % texW; val y = i / texW
            out[i * 4] = (height[i] * HEIGHT_SCALE).toInt().coerceIn(0, 255).toByte()
            out[i * 4 + 1] = if (map.indoors((x + 0.5f) / PX, (y + 0.5f) / PX)) -1 else 0
            out[i * 4 + 2] = (occ[i] * 255f).toInt().coerceIn(0, 255).toByte()
            out[i * 4 + 3] = (water[i] * 255f).toInt().coerceIn(0, 255).toByte()
        }
        return out
    }

    /**
     * The water as the shader sees it. The tile mask is looked up through [warpX] and [warpY], so no edge follows the tile grid, blurred
     * and cut back to a clean edge, then blurred again. Ditches (water that is one tile wide) take a small blur so a one tile cut
     * stays a ditch; ponds, the basin and the river take a wide one, which turns their two and three tile steps into long diagonals.
     * Same recipe as `water_mask` in art/map/mapdata.py: the bank that is baked and the water that is tinted over it must part at the same line.
     */
    private fun waterMask(): FloatArray {
        val fat = fatWater()
        val thin = FloatArray(texW * texH); val wide = FloatArray(texW * texH)
        for (i in thin.indices) {
            val x = (i % texW + 0.5f) / PX; val y = (i / texW + 0.5f) / PX
            val tx = warpX(x, y).toInt().coerceIn(0, map.w - 1); val ty = warpY(x, y).toInt().coerceIn(0, map.h - 1)
            if (fat[ty * map.w + tx]) wide[i] = 1f else if (map.wet(tx, ty)) thin[i] = 1f
        }
        val a = blur(thin, WATER_FEATHER); val b = blur(wide, WATER_WIDE)
        for (i in a.indices) a[i] = max(cut(a[i], 0.3f, 0.7f), cut(b[i], 0.38f, 0.62f))
        val settled = blur(a, WATER_SETTLE)
        // The river runs on under a bridge, but the deck is not water: it is cut off along the edge of the deck, a straight line.
        val deck = b.also { it.fill(0f) }
        for (i in deck.indices) { val tx = i % texW / PX; val ty = i / texW / PX; if (isDeck(map, tx, ty)) deck[i] = 1f }
        val edge = blur(deck, DECK_FEATHER)
        for (i in settled.indices) settled[i] *= 1f - edge[i]
        return settled
    }

    private fun cut(v: Float, lo: Float, hi: Float): Float { val t = ((v - lo) / (hi - lo)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

    /** Water tiles in a body at least three across somewhere: the interior (all eight neighbours water) grown by two tiles, so a bump on a pond goes with the pond. */
    private fun fatWater(): BooleanArray {
        fun wet(x: Int, y: Int) = map.wet(x.coerceIn(0, map.w - 1), y.coerceIn(0, map.h - 1))
        val inner = BooleanArray(map.w * map.h)
        for (y in 0 until map.h) for (x in 0 until map.w) inner[y * map.w + x] = (-1..1).all { dy -> (-1..1).all { dx -> wet(x + dx, y + dy) } }
        val fat = BooleanArray(map.w * map.h)
        for (y in 0 until map.h) for (x in 0 until map.w) {
            if (!wet(x, y)) continue
            fat[y * map.w + x] = (-2..2).any { dy -> (-2..2).any { dx -> x + dx in 0 until map.w && y + dy in 0 until map.h && inner[(y + dy) * map.w + x + dx] } }
        }
        return fat
    }

    /** Boats afloat sit on water tiles. Without this the river tint drowns the hull, so the water thins out inside it and the foam line falls round it. */
    private fun clearHulls(water: FloatArray) {
        for (p in map.props) {
            if (p.kind != "punt" && p.kind != "eel_punt") continue
            val c = cos(p.rot); val s = sin(p.rot); val r = max(p.w, p.h) + 1f
            for (py in max(0, ((p.y - r) * PX).toInt()) until min(texH, ((p.y + r) * PX).toInt())) for (px in max(0, ((p.x - r) * PX).toInt()) until min(texW, ((p.x + r) * PX).toInt())) {
                val dx = (px + 0.5f) / PX - p.x; val dy = (py + 0.5f) / PX - p.y
                val u = (dx * c + dy * s) / (p.w / 2); val v = (-dx * s + dy * c) / (p.h / 2)
                val keep = ((sqrt(u * u + v * v) - HULL_CLEAR) / HULL_SOFT).coerceIn(0f, 1f)
                water[py * texW + px] *= keep
            }
        }
    }

    /** Two box blurs, which is close enough to a Gaussian. Overwrites [a]: these arrays are the biggest thing a raid allocates, and copies ran a phone out of memory. */
    private fun blur(a: FloatArray, r: Int): FloatArray {
        val line = FloatArray(max(texW, texH))
        fun pass(from: Int, step: Int, n: Int) {
            for (i in 0 until n) line[i] = a[from + i * step]
            var sum = 0f
            for (i in -r..r) sum += line[i.coerceIn(0, n - 1)]
            for (i in 0 until n) { a[from + i * step] = sum / (2 * r + 1); sum += line[min(i + r + 1, n - 1)] - line[max(i - r, 0)] }
        }
        repeat(2) {
            for (y in 0 until texH) pass(y * texW, 1, texW)
            for (x in 0 until texW) pass(x, texW, texH)
        }
        return a
    }

    private class FloatList {
        private var a = FloatArray(1024)
        var size = 0
        fun edge(x0: Float, y0: Float, x1: Float, y1: Float, h: Float) {
            if (size + 5 > a.size) a = a.copyOf(a.size * 2)
            a[size++] = x0; a[size++] = y0; a[size++] = x1; a[size++] = y1; a[size++] = h
        }
        fun array() = a.copyOf(size)
    }

    companion object {
        /** The texture of the map built last: it depends on nothing but the map, and building it is the biggest allocation of a raid. */
        @Volatile private var last: Pair<WeakReference<GameMap>, ByteArray>? = null

        private fun cached(map: GameMap): ByteArray? = last?.takeIf { it.first.get() === map }?.second

        /** A bridge tile, or a rail that is over the water or touches a bridge: the water must not climb over any of them. */
        internal fun isDeck(map: GameMap, tx: Int, ty: Int): Boolean {
            val t = map[tx, ty]
            if (t == Tile.BRIDGE) return true
            if (t != Tile.FENCE) return false
            if (map.overWater(tx, ty)) return true
            for (dy in -1..1) for (dx in -1..1) if (map[tx + dx, ty + dy] == Tile.BRIDGE) return true
            return false
        }

        /** Texels per tile of [texture]. */
        const val PX = 16
        const val HEIGHT_SCALE = 32f
        const val WALL_THICK = 0.45f
        private const val SILL = 1.0f
        private const val TRUNK = 0.16f
        private const val TRUNK_HEIGHT = 3.2f
        /** A tree with this many tree neighbours (of four) is inside a stand and casts no trunk shadow. */
        const val STAND = 2
        private const val POST = 0.05f
        private const val AO_RADIUS = 7
        private const val WATER_FEATHER = 6   // texels, 6 of 16 to the tile: art/map/mapdata.py water_mask uses 6/16 of a tile too
        private const val WATER_SETTLE = 4
        private const val DECK_FEATHER = 1
        private const val WATER_WIDE = 14    // 14 of 16 texels to the tile, as in mapdata.water_mask
        private const val HULL_CLEAR = 0.9f   // no water inside this share of the hull's half-size
        private const val HULL_SOFT = 0.5f    // and it comes back over this much more
        /** Things are a little smaller than the footprint they block. */
        private const val PROP_FILL = 0.9f
        /** Walls whose outside is open air count as outdoor edges. */
        private const val EDGE_PROBE = 0.6f
        private val ROUND_PROPS = setOf(
            "barrel", "lamp_post", "bollard", "rope_coil", "hand_pump",
            "water_tower", "cable_spool", "vat", "brazier", "stove", "tar_pot", "smoke_box", "water_butt", "tyre_pile",
        )
        /** Thin posts in a tile of their own: the footprint is a small round, not the tile. */
        private val THIN_PROPS = setOf("telegraph_pole", "signpost")
        private const val THIN_FILL = 0.4f

        /** True when the point [u], [v] (tiles from the centre, along the prop's own width and depth) is under it: an ellipse for round things, a rectangle for the rest. */
        internal fun underProp(kind: String, w: Float, h: Float, u: Float, v: Float): Boolean {
            val hw = w * PROP_FILL / 2; val hh = h * PROP_FILL / 2
            if (kind in THIN_PROPS) return (u * u) / (hw * hw * THIN_FILL * THIN_FILL) + (v * v) / (hh * hh * THIN_FILL * THIN_FILL) < 1f
            if (kind in ROUND_PROPS) return (u * u) / (hw * hw) + (v * v) / (hh * hh) < 1f
            return abs(u) < hw && abs(v) < hh
        }
    }
}

const val PI_F = Math.PI.toFloat()

/** Where the water mask is looked up, in tiles: a smooth shift of up to 0.35 tile over waves about four tiles long. Mirrors `warp` in art/map/mapdata.py. */
internal const val WATER_WARP = 0.35f

internal fun warpX(x: Float, y: Float): Float =
    x + WATER_WARP * 0.5f * (sin(1.1f * x + 1.0f * y + 1.7f) + sin(-0.6f * x + 1.4f * y + 4.1f))
internal fun warpY(x: Float, y: Float): Float =
    y + WATER_WARP * 0.5f * (sin(1.2f * x - 0.9f * y + 0.4f) + sin(0.5f * x + 1.4f * y + 2.9f))

/**
 * Rays over the tile grid for sight and lamps. Three kinds of thing are in the way: hard ones end the ray, thin ones
 * (trees, bushes) and low ones (crates) only dim what is behind them. Reads door state live. No allocation.
 */
class RayGrid(private val map: GameMap) {
    private val w = map.w
    private val h = map.h
    private val cell = ByteArray(w * h)
    private val doors = map.doors.values.toTypedArray()
    /** Set by [cast]: distance to the first thin (or low, if asked) thing, or [FAR]. */
    var thin = FAR
        private set

    init {
        for (i in cell.indices) cell[i] = when (map.tiles[i]) {
            Tile.WALL, Tile.WALL_WOOD, Tile.CONTAINER -> HARD
            Tile.TREE -> TREE
            Tile.BUSH -> BUSH
            Tile.CRATE -> LOW
            else -> OPEN
        }
        refresh()
    }

    /** Counts every change of what the rays can pass, so what was cast under an earlier count can be kept while it stays the same. */
    var version = 0
        private set

    /** Copies door states in. Call once per frame. */
    fun refresh() {
        for (d in doors) {
            val now = if (d.open) OPEN else HARD
            val i = d.y * w + d.x
            if (cell[i] != now) { cell[i] = now; version++ }
        }
    }

    private fun at(x: Int, y: Int): Byte = if (x < 0 || y < 0 || x >= w || y >= h) HARD else cell[y * w + x]

    /** Distance along a unit direction to the first hard tile, at most [range]. [sink] lets the ray run on into it. */
    fun cast(ox: Float, oy: Float, dx: Float, dy: Float, range: Float, sink: Float, lowThings: Boolean): Float {
        thin = FAR
        var tx = floor(ox).toInt(); var ty = floor(oy).toInt()
        val sx = if (dx > 0) 1 else -1; val sy = if (dy > 0) 1 else -1
        val stepX = if (abs(dx) > 1e-6f) abs(1f / dx) else FAR
        val stepY = if (abs(dy) > 1e-6f) abs(1f / dy) else FAR
        var nextX = if (stepX < FAR) (if (dx > 0) tx + 1 - ox else ox - tx) * stepX else FAR
        var nextY = if (stepY < FAR) (if (dy > 0) ty + 1 - oy else oy - ty) * stepY else FAR
        while (true) {
            val t: Float
            if (nextX < nextY) { t = nextX; nextX += stepX; tx += sx } else { t = nextY; nextY += stepY; ty += sy }
            if (t >= range) return range
            val c = at(tx, ty)
            if (c == HARD) return min(range, t + sink)
            if (c != OPEN && thin == FAR) {
                val r = when (c) { TREE -> TREE_R; BUSH -> BUSH_R; else -> if (lowThings) LOW_R else 0f }
                if (r > 0f) {
                    // Round things: where the ray enters a circle in the middle of the tile, if it does.
                    val cx = tx + 0.5f - ox; val cy = ty + 0.5f - oy
                    val along = cx * dx + cy * dy
                    val off2 = cx * cx + cy * cy - along * along
                    if (off2 < r * r) thin = along + sqrt(r * r - off2)
                }
            }
        }
    }

    /** True when nothing hard, and no bush, stands between the points. Trees do not hide a person: they are thinner than one. */
    fun sees(x0: Float, y0: Float, x1: Float, y1: Float): Boolean {
        val dx = x1 - x0; val dy = y1 - y0
        val d = sqrt(dx * dx + dy * dy)
        if (d < 0.01f) return true
        val ex = floor(x1).toInt(); val ey = floor(y1).toInt()
        if (at(ex, ey) == BUSH && d > BUSH_SEE_IN) return false
        var i = 0f
        while (i < d) {
            val tx = floor(x0 + dx * i / d).toInt(); val ty = floor(y0 + dy * i / d).toInt()
            val c = at(tx, ty)
            if (c == HARD && !(tx == ex && ty == ey)) return false
            if (c == BUSH && i > BUSH_SEE_IN) return false
            i += 0.1f
        }
        return true
    }

    /** Free length in a direction, up to [range]. */
    fun free(x: Float, y: Float, angle: Float, range: Float) = cast(x, y, cos(angle), sin(angle), range, 0f, true)

    companion object {
        const val FAR = 1e6f
        private const val OPEN: Byte = 0
        private const val HARD: Byte = 1
        private const val TREE: Byte = 2
        private const val BUSH: Byte = 3
        private const val LOW: Byte = 4
        private const val TREE_R = 0.22f
        private const val BUSH_R = 0.45f
        private const val LOW_R = 0.42f
        /** You can see into a bush you are standing next to. */
        private const val BUSH_SEE_IN = 1.6f
    }
}
