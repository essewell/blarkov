package com.blarkov.game.core

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/** Heights in tiles (metres) for shadows, from the art bible. */
object Heights {
    const val PERSON = 1.7f
    const val CROUCHED = 1.0f
    const val CRATE = 1.0f
    const val FENCE = 1.8f
    const val WALL = 3.0f
    const val FREIGHT = 2.6f
    const val TREE = 5.0f
}

/** [height] is how tall it stands for shadows; 0 means it casts none (open ground, windows, doors). */
enum class Tile(val walk: Boolean, val stopsBullets: Boolean, val stopsSight: Boolean, val height: Float = 0f) {
    GRASS(true, false, false), DIRT(true, false, false), ROAD(true, false, false), GRAVEL(true, false, false),
    CONCRETE(true, false, false), WOOD_FLOOR(true, false, false), BRIDGE(true, false, false),
    BUSH(true, false, true),
    WATER(false, false, false), WINDOW(false, false, false), FENCE(false, false, false, Heights.FENCE),
    WALL(false, true, true, Heights.WALL), WALL_WOOD(false, true, true, Heights.WALL), TREE(false, true, true, Heights.TREE),
    CRATE(false, true, false, Heights.CRATE), CONTAINER(false, true, true, Heights.FREIGHT),
    DOOR(true, false, false); // real state lives in Door
}

class Door(val x: Int, val y: Int, val lockId: String?) {
    var open = false
    var locked = lockId != null
}

enum class ExtractKind { ALWAYS, CHANCE, PAID, POWER }

data class ExtractDef(
    val id: String, val name: String,
    val x: Float, val y: Float, val w: Float, val h: Float,
    val kind: ExtractKind, val chance: Float = 1f, val cost: Int = 0,
) {
    fun contains(px: Float, py: Float) = px >= x && px <= x + w && py >= y && py <= y + h
    val cx get() = x + w / 2f
    val cy get() = y + h / 2f
}

enum class ContainerKind(val label: String, val gw: Int, val gh: Int, val searchPerItem: Float) {
    JACKET("Jacket", 2, 2, 0.5f), DUFFLE("Duffle bag", 4, 3, 0.6f), CRATE("Wooden crate", 5, 3, 0.6f),
    WEAPON_BOX("Weapon box", 5, 4, 0.7f), MED_CASE("Med case", 3, 3, 0.6f), TOOLBOX("Toolbox", 4, 2, 0.6f),
    FILE_CABINET("Filing cabinet", 4, 3, 0.7f), PC("Computer", 3, 2, 0.8f), SAFE("Safe", 3, 3, 0.9f),
    LOOSE("Loose loot", 3, 2, 0.4f), GROUND("Ground", 6, 6, 0f),
}

data class ContainerSpot(val x: Float, val y: Float, val kind: ContainerKind, val spawnChance: Float = 1f, val rich: Boolean = false)

data class Area(val name: String, val x: Int, val y: Int, val w: Int, val h: Int)

/** A roofed building, in tiles (walls included). Roofs fade when someone is inside; [name] is the area it belongs to. */
data class Roof(val x: Int, val y: Int, val w: Int, val h: Int, val name: String? = null) {
    fun contains(tx: Int, ty: Int) = tx >= x && tx < x + w && ty >= y && ty < y + h
}

/**
 * Fixed scenery baked into the ground layer. [x], [y] is the centre in tiles, [w] x [h] the footprint before rotation [rot]
 * (radians, 0 faces east). [solid] means it sits on tiles that already block movement; false means floor clutter you walk over.
 */
data class Prop(
    val kind: String, val x: Float, val y: Float, val rot: Float = 0f,
    val w: Float = 1f, val h: Float = 1f, val height: Float = Heights.CRATE,
    val variant: Int = 0, val solid: Boolean = true,
)

/** A lamp, fire or screen. [needsPower] lights only come on once the sluice wheel has been turned. */
data class PointLight(
    val x: Float, val y: Float, val radius: Float, val color: Int, val intensity: Float,
    val flicker: Float = 0f, val needsPower: Boolean = false,
)

/** One straight wall edge that stops light, [kind] is the tile it comes from. Runs of identical tiles are merged. */
data class Occluder(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val height: Float, val kind: String)

/**
 * The tile map. Static layout, plus mutable door state for the current raid.
 * All queries are O(1) except LOS/raycasts (O(distance)) and A* (O(N log N), N = tiles).
 */
/** The longest run of bridge or fence tiles that is taken to stand over water. */
private const val MAX_SPAN = 12
/** How many times [GameMap.pushedOut] pushes a circle out of the walls it overlaps, and how far past the wall it leaves it, tiles. */
private const val PUSH_ROUNDS = 4
private const val PUSH_SLACK = 0.001f

class GameMap(val w: Int, val h: Int) {
    val tiles = Array(w * h) { Tile.GRASS }
    val doors = HashMap<Int, Door>()
    val extracts = ArrayList<ExtractDef>()
    val containers = ArrayList<ContainerSpot>()
    val playerSpawns = ArrayList<Pair<Float, Float>>()
    val scavRoutes = ArrayList<List<Pair<Float, Float>>>()
    val pmcSpawns = ArrayList<Pair<Float, Float>>()
    val areas = ArrayList<Area>()
    val roofs = ArrayList<Roof>()
    val props = ArrayList<Prop>()
    val lights = ArrayList<PointLight>()
    /** Per-tile surface where it differs from what the tile implies (a grating in a floor, a puddle). */
    val surfaceOverrides = HashMap<Int, Surface>()
    /** BUSH tiles that are standing reeds, not shrubs. They hide you the same way; only the art differs. */
    val reeds = java.util.TreeSet<Int>()
    private var occluderCache: List<Occluder>? = null
    private var indoorCache: BooleanArray? = null
    private var indoorRoofCount = -1
    private var overWaterCache: BooleanArray? = null
    var powerSwitch: Pair<Float, Float> = 0f to 0f

    fun inBounds(x: Int, y: Int) = x in 0 until w && y in 0 until h
    operator fun get(x: Int, y: Int): Tile = if (inBounds(x, y)) tiles[y * w + x] else Tile.WALL
    operator fun set(x: Int, y: Int, t: Tile) {
        if (inBounds(x, y)) tiles[y * w + x] = t
        occluderCache = null; overWaterCache = null
    }

    /**
     * True for a bridge or fence tile that stands in a river or ditch: a run of them, along one axis, with water at both ends. The water runs
     * on under it, so the river is one river and not a chain of ponds with a round end at every crossing. Cached until a tile changes.
     */
    fun overWater(x: Int, y: Int): Boolean {
        if (!inBounds(x, y)) return false
        val grid = overWaterCache ?: BooleanArray(w * h).also { g ->
            fun span(t: Tile) = t == Tile.BRIDGE || t == Tile.FENCE
            fun bounded(x0: Int, y0: Int, dx: Int, dy: Int): Boolean {
                // Walks one way along the run to the first tile that is not part of it, which must be water.
                var xx = x0 + dx; var yy = y0 + dy; var n = 0
                while (inBounds(xx, yy) && span(tiles[yy * w + xx]) && n < MAX_SPAN) { xx += dx; yy += dy; n++ }
                return n < MAX_SPAN && inBounds(xx, yy) && tiles[yy * w + xx] == Tile.WATER
            }
            for (yy in 0 until h) for (xx in 0 until w) {
                if (!span(tiles[yy * w + xx])) continue
                g[yy * w + xx] = (bounded(xx, yy, -1, 0) && bounded(xx, yy, 1, 0)) || (bounded(xx, yy, 0, -1) && bounded(xx, yy, 0, 1))
            }
            overWaterCache = g
        }
        return grid[y * w + x]
    }

    /** Water as the water renderer sees it: the water tiles and what stands over them. */
    fun wet(x: Int, y: Int) = this[x, y] == Tile.WATER || overWater(x, y)

    /** What is underfoot at a point, or the material of a wall tile at a point (for impacts). */
    fun surfaceAt(x: Float, y: Float): Surface {
        val tx = floor(x).toInt(); val ty = floor(y).toInt()
        if (!inBounds(tx, ty)) return Surface.CONCRETE
        return surfaceOverrides[ty * w + tx] ?: Surface.ofTile(this[tx, ty])
    }

    /** True under a roof. Roofs are fixed after the map is built; the lookup is a cached grid. */
    fun indoors(x: Float, y: Float): Boolean {
        val tx = floor(x).toInt(); val ty = floor(y).toInt()
        if (!inBounds(tx, ty)) return false
        val grid = indoorCache?.takeIf { indoorRoofCount == roofs.size } ?: BooleanArray(w * h).also { g ->
            for (r in roofs) for (yy in r.y until r.y + r.h) for (xx in r.x until r.x + r.w) if (inBounds(xx, yy)) g[yy * w + xx] = true
            indoorCache = g; indoorRoofCount = roofs.size
        }
        return grid[ty * w + tx]
    }

    fun roofAt(x: Float, y: Float): Roof? {
        val tx = floor(x).toInt(); val ty = floor(y).toInt()
        return roofs.firstOrNull { it.contains(tx, ty) }
    }

    /** Wall edges for shadow casting: every tile side that faces something lower, with collinear neighbours merged. */
    val occluders: List<Occluder>
        get() = occluderCache ?: buildOccluders().also { occluderCache = it }

    private fun buildOccluders(): List<Occluder> {
        fun heightAt(x: Int, y: Int) = if (inBounds(x, y)) this[x, y].height else Float.MAX_VALUE
        // Edges keyed by (line coordinate, tile kind, height); each holds the sorted start cells along the line.
        class Key(val axis: Char, val line: Int, val kind: Tile) : Comparable<Key> {
            override fun compareTo(other: Key) = compareValuesBy(this, other, { it.axis }, { it.line }, { it.kind.ordinal })
        }
        val runs = java.util.TreeMap<Key, java.util.TreeSet<Int>>()
        fun edge(axis: Char, line: Int, cell: Int, kind: Tile) { runs.getOrPut(Key(axis, line, kind)) { java.util.TreeSet() }.add(cell) }
        for (y in 0 until h) for (x in 0 until w) {
            val t = this[x, y]
            if (t.height <= 0f) continue
            if (heightAt(x, y - 1) < t.height) edge('h', y, x, t)
            if (heightAt(x, y + 1) < t.height) edge('h', y + 1, x, t)
            if (heightAt(x - 1, y) < t.height) edge('v', x, y, t)
            if (heightAt(x + 1, y) < t.height) edge('v', x + 1, y, t)
        }
        val out = ArrayList<Occluder>()
        for ((k, cells) in runs) {
            var start = -1; var prev = -2
            fun flush() {
                if (start < 0) return
                val end = prev + 1
                out += if (k.axis == 'h') Occluder(start.toFloat(), k.line.toFloat(), end.toFloat(), k.line.toFloat(), k.kind.height, k.kind.name.lowercase())
                else Occluder(k.line.toFloat(), start.toFloat(), k.line.toFloat(), end.toFloat(), k.kind.height, k.kind.name.lowercase())
            }
            for (c in cells) { if (c != prev + 1) { flush(); start = c }; prev = c }
            flush()
        }
        return out
    }
    fun door(x: Int, y: Int): Door? = doors[y * w + x]

    fun walkable(x: Int, y: Int): Boolean {
        val t = this[x, y]
        if (t == Tile.DOOR) return door(x, y)?.open == true
        return t.walk
    }

    fun stopsBullets(x: Int, y: Int): Boolean {
        val t = this[x, y]
        if (t == Tile.DOOR) return door(x, y)?.open != true
        return t.stopsBullets
    }

    fun stopsSight(x: Int, y: Int): Boolean {
        val t = this[x, y]
        if (t == Tile.DOOR) return door(x, y)?.open != true
        return t.stopsSight
    }

    /** True when nothing in [stops] lies between the two points. Walks tiles with a DDA. */
    fun clearLine(x0: Float, y0: Float, x1: Float, y1: Float, stops: (Int, Int) -> Boolean): Boolean {
        val hit = raycast(x0, y0, x1, y1, stops)
        return hit == null
    }

    fun hasLos(x0: Float, y0: Float, x1: Float, y1: Float) = clearLine(x0, y0, x1, y1, ::stopsSight)

    /**
     * Amanatides-Woo grid traversal from (x0,y0) toward (x1,y1). Returns the
     * fraction t in 0..1 where the first blocking tile is entered, or null.
     * The starting tile is ignored so shooters standing in a doorway still fire.
     */
    fun raycast(x0: Float, y0: Float, x1: Float, y1: Float, stops: (Int, Int) -> Boolean): Float? {
        var tx = floor(x0).toInt(); var ty = floor(y0).toInt()
        val ex = floor(x1).toInt(); val ey = floor(y1).toInt()
        val dx = x1 - x0; val dy = y1 - y0
        val stepX = if (dx > 0) 1 else -1; val stepY = if (dy > 0) 1 else -1
        val tDeltaX = if (dx != 0f) abs(1f / dx) else Float.MAX_VALUE
        val tDeltaY = if (dy != 0f) abs(1f / dy) else Float.MAX_VALUE
        var tMaxX = if (dx != 0f) (if (dx > 0) (tx + 1 - x0) else (x0 - tx)) * tDeltaX else Float.MAX_VALUE
        var tMaxY = if (dy != 0f) (if (dy > 0) (ty + 1 - y0) else (y0 - ty)) * tDeltaY else Float.MAX_VALUE
        var guard = 0
        while ((tx != ex || ty != ey) && guard++ < 4096) {
            val t: Float
            if (tMaxX < tMaxY) { t = tMaxX; tMaxX += tDeltaX; tx += stepX } else { t = tMaxY; tMaxY += tDeltaY; ty += stepY }
            if (t > 1f) return null
            if (stops(tx, ty)) return t
        }
        return null
    }

    fun areaAt(x: Float, y: Float): String? = areas.firstOrNull { x >= it.x && x < it.x + it.w && y >= it.y && y < it.y + it.h }?.name

    /** True if a circle of radius r centred at (x,y) overlaps no non-walkable tile. */
    fun circleFree(x: Float, y: Float, r: Float): Boolean {
        val minX = floor(x - r).toInt(); val maxX = floor(x + r).toInt()
        val minY = floor(y - r).toInt(); val maxY = floor(y + r).toInt()
        for (ty in minY..maxY) for (tx in minX..maxX) {
            if (walkable(tx, ty)) continue
            val nx = x.coerceIn(tx.toFloat(), tx + 1f); val ny = y.coerceIn(ty.toFloat(), ty + 1f)
            if ((x - nx) * (x - nx) + (y - ny) * (y - ny) < r * r) return false
        }
        return true
    }

    /**
     * Where a circle of radius [r] that was moved to ([x], [y]) and overlaps walls ends up once each wall pushes it out along
     * its own normal: round a corner the circle slides, where trying one axis at a time stops dead. Null if it is inside a tile or cannot be freed.
     */
    fun pushedOut(x: Float, y: Float, r: Float): Pair<Float, Float>? {
        var px = x; var py = y
        repeat(PUSH_ROUNDS) {
            var deepest = 0f; var wx = 0f; var wy = 0f
            for (ty in floor(py - r).toInt()..floor(py + r).toInt()) for (tx in floor(px - r).toInt()..floor(px + r).toInt()) {
                if (walkable(tx, ty)) continue
                val nx = px.coerceIn(tx.toFloat(), tx + 1f); val ny = py.coerceIn(ty.toFloat(), ty + 1f)
                val d = kotlin.math.hypot(px - nx, py - ny)
                if (d >= r) continue
                if (d < 1e-4f) return null
                if (r - d > deepest) { deepest = r - d; wx = (px - nx) / d; wy = (py - ny) / d }
            }
            if (deepest == 0f) return px to py
            px += wx * (deepest + PUSH_SLACK); py += wy * (deepest + PUSH_SLACK)
        }
        return if (circleFree(px, py, r)) px to py else null
    }

    /**
     * The middle of the open door that a circle at ([x], [y]), pushing along ([dirX], [dirY]) at the wall in front of it, can be led to: the door is
     * ahead of it, within [Tuning.DOOR_LEAD_AHEAD_TILES], and off to the side by no more than [Tuning.DOOR_LEAD_SIDE_TILES]. Null when there is none.
     */
    fun openDoorBeside(x: Float, y: Float, dirX: Float, dirY: Float): Pair<Float, Float>? {
        val vertical = abs(dirY) >= abs(dirX)
        var best: Pair<Float, Float>? = null; var bestSide = Float.MAX_VALUE
        for (d in doors.values) {
            if (!d.open) continue
            val cx = d.x + 0.5f; val cy = d.y + 0.5f
            val ahead = if (vertical) (cy - y) * Math.signum(dirY) else (cx - x) * Math.signum(dirX)
            val side = if (vertical) abs(cx - x) else abs(cy - y)
            if (ahead in 0f..Tuning.DOOR_LEAD_AHEAD_TILES && side <= Tuning.DOOR_LEAD_SIDE_TILES && side < bestSide) { best = cx to cy; bestSide = side }
        }
        return best
    }

    /**
     * A* over the tile grid, 8-way without corner cutting. Closed unlocked doors
     * count as passable when [openDoors] (AI opens them on the way).
     * Returns tile-centre waypoints excluding the start, or empty if unreachable.
     * Complexity O(N log N) worst case with N = w*h (8,800 here); capped by [maxNodes].
     */
    fun findPath(sx: Int, sy: Int, gx: Int, gy: Int, openDoors: Boolean = true, maxNodes: Int = 6000): List<Pair<Float, Float>> {
        if (!inBounds(gx, gy) || !inBounds(sx, sy)) return emptyList()
        fun pass(x: Int, y: Int): Boolean {
            if (!inBounds(x, y)) return false
            val t = this[x, y]
            if (t == Tile.DOOR) { val d = door(x, y) ?: return false; return d.open || (openDoors && !d.locked) }
            return t.walk
        }
        if (!pass(gx, gy)) return emptyList()
        val n = w * h
        val g = FloatArray(n) { Float.MAX_VALUE }
        val came = IntArray(n) { -1 }
        val closed = BooleanArray(n)
        val open = PriorityQueue<Long>()
        fun hfun(x: Int, y: Int): Float { val ax = abs(x - gx); val ay = abs(y - gy); return max(ax, ay) + 0.414f * minOf(ax, ay) }
        fun push(i: Int, f: Float) = open.add((java.lang.Float.floatToIntBits(f).toLong() shl 32) or i.toLong())
        val s = sy * w + sx; val goal = gy * w + gx
        g[s] = 0f; push(s, hfun(sx, sy))
        var expanded = 0
        while (open.isNotEmpty()) {
            val cur = (open.poll() and 0xffffffffL).toInt()
            if (closed[cur]) continue
            if (cur == goal) break
            closed[cur] = true
            if (++expanded > maxNodes) return emptyList()
            val cx = cur % w; val cy = cur / w
            for (dy in -1..1) for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val nx = cx + dx; val ny = cy + dy
                if (!pass(nx, ny)) continue
                if (dx != 0 && dy != 0 && (!pass(cx + dx, cy) || !pass(cx, cy + dy))) continue
                val ni = ny * w + nx
                if (closed[ni]) continue
                val ng = g[cur] + if (dx != 0 && dy != 0) 1.414f else 1f
                if (ng < g[ni]) { g[ni] = ng; came[ni] = cur; push(ni, ng + hfun(nx, ny)) }
            }
        }
        if (came[goal] == -1 && goal != s) return emptyList()
        val out = ArrayList<Pair<Float, Float>>()
        var c = goal
        while (c != s && c != -1) { out.add((c % w) + 0.5f to (c / w) + 0.5f); c = came[c] }
        out.reverse()
        return out
    }

    /** Nearest walkable tile centre to (x,y), searching outward. */
    fun nearestWalkable(x: Float, y: Float): Pair<Float, Float> {
        val cx = x.toInt(); val cy = y.toInt()
        for (r in 0..20) for (dy in -r..r) for (dx in -r..r) {
            if (max(abs(dx), abs(dy)) != r) continue
            if (this[cx + dx, cy + dy].walk && this[cx + dx, cy + dy] != Tile.DOOR) return (cx + dx + 0.5f) to (cy + dy + 0.5f)
        }
        return x to y
    }

    fun resetDoors() {
        for (d in doors.values) { d.open = false; d.locked = d.lockId != null }
    }
}

fun dist(x0: Float, y0: Float, x1: Float, y1: Float) = hypot(x1 - x0, y1 - y0)

/**
 * Brackwater: an original map. A river runs north to south and splits it in two,
 * crossed only by a road bridge, a footbridge and a rail bridge.
 * West bank: the Chandlery, the Seamen's Hostel (two houses with locked rooms), the Eel Huts.
 * East bank: the Cannery and the Cold Store (with the Tally Office), the Freight Quay, the Pump House.
 *
 * Steer by: the bell post at the crossroads, the water tower south of it, the wreck's ribs (north-east), the Cannery
 * chimney, the quay crane and the beached ferry (middle of the east bank).
 *
 * Collision honesty: whatever blocks is a blocking tile, and every CRATE or CONTAINER tile carries a solid prop that looks
 * the part. Anything laid on a walkable tile is flat. BrackwaterLayoutTest holds the map to that.
 */
object Brackwater {
    const val W = 110
    const val H = 80
    private const val LAMP = 0xFFB765
    private const val HALF_PI = (Math.PI / 2).toFloat()
    private const val KERB = 0.2f
    private val OPEN_GROUND = setOf(Tile.GRASS, Tile.DIRT)

    fun riverX(y: Int): Int = (52 + 3.5 * sin(y / 10.0)).toInt()

    /** Stable pseudo-random number from a tile position, so scenery varies but never changes between builds. */
    private fun scatter(x: Int, y: Int): Int = ((x * 73856093) xor (y * 19349663)) and 0x7fffffff

    fun build(seed: Int = 7): GameMap = Draft(seed).run {
        ground()
        chandlery(); hostel(); eelHuts(); cannery(); coldStore(); freightQuay(); pumpHouse()
        westRoad(); mainRoad(); northSouthRoads(); railway(); riverside(); northEast()
        exits(); spawns(); paths(); country()
        m.roofs.replaceAll { it.copy(name = m.areaAt(it.x + it.w / 2f, it.y + it.h / 2f)) }
        m
    }

    /** The map while it is being drawn: the drawing tools first, then one function per place. */
    private class Draft(val seed: Int) {
        val m = GameMap(W, H)
        /** Tiles that planting must leave open: paths, doorways, loot, spawns and exits. */
        val keep = BooleanArray(W * H)

        // ── Tools ─────────────────────────────────────────────────────────

        fun fill(x0: Int, y0: Int, x1: Int, y1: Int, t: Tile) { for (y in y0..y1) for (x in x0..x1) m[x, y] = t }

        fun door(x: Int, y: Int, lock: String? = null) { m[x, y] = Tile.DOOR; m.doors[y * W + x] = Door(x, y, lock) }

        /** Building: walls on the border, floor inside. */
        fun building(x0: Int, y0: Int, x1: Int, y1: Int, floor: Tile = Tile.CONCRETE, wall: Tile = Tile.WALL) {
            m.roofs += Roof(x0, y0, x1 - x0 + 1, y1 - y0 + 1)
            fill(x0, y0, x1, y1, wall)
            fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, floor)
        }

        /**
         * A solid thing on tiles x..x+w-1, y..y+h-1. [turn] is quarter turns clockwise; the prop's w and h are swapped to
         * match, so they are always its own length and depth. Things of [height] 1.8 and up also stop sight.
         */
        fun put(
            kind: String, x: Int, y: Int, w: Int = 1, h: Int = 1, height: Float = Heights.CRATE, turn: Int = 0, askew: Float = 0f,
            variant: Int = scatter(x, y) % 6, tile: Tile = if (height >= 1.8f) Tile.CONTAINER else Tile.CRATE,
        ) {
            for (yy in y until y + h) for (xx in x until x + w) {
                val under = m[xx, yy]
                check((under.walk && under != Tile.DOOR) || under == Tile.WATER) { "$kind at $x,$y lands on $under at $xx,$yy" }
                m[xx, yy] = tile
            }
            val side = turn % 2 != 0
            m.props += Prop(kind, x + w / 2f, y + h / 2f, turn * HALF_PI + askew, (if (side) h else w).toFloat(), (if (side) w else h).toFloat(), height, variant)
        }

        /** Something flat on walkable ground. */
        fun lay(kind: String, x: Float, y: Float, rot: Float = 0f, w: Float = 1f, h: Float = 1f, height: Float = 0.1f, variant: Int = scatter((x * 10).toInt(), (y * 10).toInt()) % 6) {
            m.props += Prop(kind, x, y, rot, w, h, height, variant, solid = false)
        }

        /**
         * A see-through run of [kind] along a row or column, left open at [gaps] and wherever the ground is not one of [over].
         * The FENCE tile already gives the post shadows, so the prop itself is entered only as high as its kerb.
         */
        fun fence(kind: String, x0: Int, y0: Int, x1: Int, y1: Int, gaps: Set<Int> = emptySet(), over: Set<Tile> = OPEN_GROUND, variant: Int = 0) {
            val across = y0 == y1
            val end = if (across) x1 else y1
            var from = -1
            for (i in (if (across) x0 else y0)..end + 1) {
                val x = if (across) i else x0; val y = if (across) y0 else i
                if (i <= end && i !in gaps && m[x, y] in over) { m[x, y] = Tile.FENCE; if (from < 0) from = i; continue }
                if (from < 0) continue
                val n = (i - from).toFloat(); val mid = from + n / 2f
                m.props += if (across) Prop(kind, mid, y0 + 0.5f, 0f, n, 1f, KERB, variant) else Prop(kind, x0 + 0.5f, mid, HALF_PI, n, 1f, KERB, variant)
                from = -1
            }
        }

        fun loot(x: Float, y: Float, kind: ContainerKind, chance: Float = 1f, rich: Boolean = false) { m.containers += ContainerSpot(x, y, kind, chance, rich) }

        /** An oil lamp or a fire: burns whether or not the pumps run. */
        fun flame(x: Float, y: Float, radius: Float, intensity: Float = 0.85f, flicker: Float = 0.16f, prop: String? = "lantern") {
            m.lights += PointLight(x, y, radius, LAMP, intensity, flicker)
            if (prop != null) lay(prop, x, y, 0f, 0.2f, 0.2f, 0.25f)
        }

        /** An electric lamp: dead until the sluice wheel in the Pump House is turned. */
        fun electric(x: Float, y: Float, radius: Float, intensity: Float = 1f, prop: String? = "lamp_post") {
            m.lights += PointLight(x, y, radius, LAMP, intensity, 0.05f, needsPower = true)
            if (prop != null) lay(prop, x, y, 0f, 0.3f, 0.3f, 4f)
        }

        /** Smooth noise 0..1 with features about [scale] tiles across. */
        fun noise(x: Int, y: Int, scale: Float, salt: Int): Float {
            val fx = x / scale; val fy = y / scale
            val ix = floor(fx).toInt(); val iy = floor(fy).toInt()
            fun at(cx: Int, cy: Int) = (scatter(cx + 31 * (salt + seed), cy + 57 * salt) / 97 % 1000) / 1000f
            fun ease(t: Float) = t * t * (3 - 2 * t)
            val tx = ease(fx - ix); val ty = ease(fy - iy)
            val top = at(ix, iy) * (1 - tx) + at(ix + 1, iy) * tx
            val low = at(ix, iy + 1) * (1 - tx) + at(ix + 1, iy + 1) * tx
            return top * (1 - ty) + low * ty
        }

        /** Every open, unreserved tile inside a wobbly ellipse, with how deep inside it lies (0 at the rim, 1 in the middle). */
        fun blob(cx: Int, cy: Int, rx: Int, ry: Int, each: (Int, Int, Float) -> Unit) {
            for (y in cy - ry - 1..cy + ry + 1) for (x in cx - rx - 1..cx + rx + 1) {
                if (x !in 1 until W - 1 || y !in 1 until H - 1 || keep[y * W + x] || m[x, y] !in OPEN_GROUND) continue
                val d = hypot((x - cx) / (rx + 0.5f), (y - cy) / (ry + 0.5f)) + (noise(x, y, 2.2f, 3) - 0.5f) * 0.5f
                if (d < 1f) each(x, y, 1f - d)
            }
        }

        /** Trees on a jittered three-tile grid, so you can always slip between trunks, with brush under the rim. */
        fun grove(cx: Int, cy: Int, rx: Int, ry: Int) = blob(cx, cy, rx, ry) { x, y, depth ->
            val gx = x / 3; val gy = y / 3
            val r = scatter(gx * 7 + 3, gy * 13 + 5) / 7
            if (x == gx * 3 + r % 2 && y == gy * 3 + r / 2 % 2) m[x, y] = Tile.TREE
            else if (depth < 0.45f && noise(x, y, 1.7f, 5) > 0.62f) m[x, y] = Tile.BUSH
        }

        fun scrub(cx: Int, cy: Int, rx: Int, ry: Int) = blob(cx, cy, rx, ry) { x, y, _ -> if (noise(x, y, 2.1f, 8) > 0.52f) m[x, y] = Tile.BUSH }

        /** An unbroken line of brush. */
        fun hedge(x0: Int, y0: Int, x1: Int, y1: Int) { for (y in y0..y1) for (x in x0..x1) if (m[x, y] in OPEN_GROUND && !keep[y * W + x]) m[x, y] = Tile.BUSH }

        /** Standing reeds on mud. You can walk in and hide; the plain mud between clumps shows the way through. */
        fun reeds(cx: Int, cy: Int, rx: Int, ry: Int) = blob(cx, cy, rx, ry) { x, y, _ ->
            if (noise(x, y, 2.4f, 11) > 0.42f) { m[x, y] = Tile.BUSH; m.reeds += y * W + x } else m[x, y] = Tile.DIRT
        }

        /** Bare mud left by the tide. */
        fun mud(cx: Int, cy: Int, rx: Int, ry: Int) = blob(cx, cy, rx, ry) { x, y, _ -> m[x, y] = Tile.DIRT }

        /** A one-tile drainage ditch along a row or column, planked over at [crossings]. */
        fun ditch(x0: Int, y0: Int, x1: Int, y1: Int, crossings: Set<Int>) {
            for (y in y0..y1) for (x in x0..x1) if (m[x, y] in OPEN_GROUND) m[x, y] = if ((if (y0 == y1) x else y) in crossings) Tile.BRIDGE else Tile.WATER
        }

        /** A worn line two tiles wide. Turns grass to mud and keeps anything from growing on it. */
        fun path(vararg points: Pair<Int, Int>) {
            for ((a, b) in points.toList().zipWithNext()) {
                val n = max(1, max(abs(b.first - a.first), abs(b.second - a.second)) * 2)
                for (i in 0..n) {
                    val x = Math.round(a.first + (b.first - a.first) * i / n.toFloat()); val y = Math.round(a.second + (b.second - a.second) * i / n.toFloat())
                    for (dy in 0..1) for (dx in 0..1) if (m.inBounds(x + dx, y + dy)) {
                        keep[(y + dy) * W + x + dx] = true
                        if (m[x + dx, y + dy] == Tile.GRASS) m[x + dx, y + dy] = Tile.DIRT
                    }
                }
            }
        }

        // ── Ground ────────────────────────────────────────────────────────

        fun ground() {
            for (y in 0 until H) for (x in 0 until W) m[x, y] = if (noise(x, y, 5f, 1) * 0.7f + noise(x, y, 2f, 2) * 0.3f > 0.66f) Tile.DIRT else Tile.GRASS
            // Roads. The west road wanders, the others were laid straight.
            fill(1, 12, W - 2, 15, Tile.ROAD)
            for (y in 16..65) { val x = when { y < 24 -> 2; y < 40 -> 1; y < 53 -> 3; else -> 1 }; fill(x, y, x + 2, y, Tile.ROAD) }
            fill(36, 16, 38, H - 2, Tile.ROAD)
            fill(84, 16, 85, H - 2, Tile.ROAD)
            // Edges have crumbled into the verge and frost has opened the middle down to the bed.
            val laid = (0 until W * H).filter { m.tiles[it] == Tile.ROAD }
            val edge = laid.filter { i -> listOf(i - 1, i + 1, i - W, i + W).any { m.tiles[it] in OPEN_GROUND } }.toSet()
            for (i in laid) {
                val n = noise(i % W, i / W, 2.6f, 4)
                if (i in edge && n > 0.7f) m[i % W, i / W] = Tile.DIRT else if (n > 0.84f) m[i % W, i / W] = Tile.GRAVEL
            }
            fill(5, 66, W - 2, 68, Tile.GRAVEL)
            // River with muddy banks, then the three crossings, with railings that make them proper chokepoints.
            for (y in 0 until H) { val rx = riverX(y); fill(rx - 3, y, rx + 3, y, Tile.DIRT); fill(rx - 2, y, rx + 2, y, Tile.WATER) }
            for (y in (12..15) + (40..41) + (66..68)) { val rx = riverX(y); fill(rx - 4, y, rx + 4, y, Tile.BRIDGE) }
            for ((i, y) in listOf(11, 16, 39, 42, 65, 69).withIndex()) { val rx = riverX(y); fence("bridge_rail", rx - 3, y, rx + 3, y, over = setOf(Tile.WATER, Tile.DIRT), variant = i / 2) }
            fill(0, 0, W - 1, 0, Tile.TREE); fill(0, H - 1, W - 1, H - 1, Tile.TREE)
            fill(0, 0, 0, H - 1, Tile.TREE); fill(W - 1, 0, W - 1, H - 1, Tile.TREE)
        }

        // ── West bank ─────────────────────────────────────────────────────

        fun chandlery() {
            building(15, 3, 29, 9)
            fill(24, 4, 24, 8, Tile.WALL)            // back room wall
            door(24, 6, "station")                   // locked back room; the lock id stays "station" so old keys work
            door(19, 9)                              // front door
            for (x in listOf(16, 17, 21, 22)) m[x, 9] = Tile.WINDOW
            fill(14, 10, 30, 11, Tile.CONCRETE)      // forecourt
            m.areas += Area("Chandlery", 14, 3, 17, 9)
            loot(16.5f, 4.5f, ContainerKind.FILE_CABINET); loot(22.5f, 4.5f, ContainerKind.LOOSE, 0.7f)
            loot(18.5f, 7.5f, ContainerKind.PC); loot(27.5f, 4.5f, ContainerKind.SAFE, rich = true)
            loot(27.5f, 7.5f, ContainerKind.WEAPON_BOX); loot(29.5f, 10.5f, ContainerKind.TOOLBOX)
            for (x in listOf(17, 21, 25)) put("hand_pump", x, 11, height = 1.2f, turn = 1)
            // Shelving fills the wall band of each interior wall, facing into the room: w is its depth, h its length.
            m.props += Prop("shelving", 19.5f, 3.5f, rot = HALF_PI, w = 1f, h = 8f, height = 2.2f)
            m.props += Prop("shelving", 15.5f, 6.5f, rot = 0f, w = 1f, h = 5f, height = 2.2f)
            m.props += Prop("shelving", 24.5f, 7.75f, rot = 0f, w = 1f, h = 1.5f, height = 2.0f, variant = 1)
            m.props += Prop("shelving", 29.5f, 6.5f, rot = 2 * HALF_PI, w = 1f, h = 5f, height = 2.2f)
            // The shop counter, an L facing the front door; the back room door at 24,6 is reached round its north end.
            put("counter", 21, 7, 3, 1, height = 1f, variant = 0); put("counter", 21, 5, 1, 2, height = 1f, turn = 1, variant = 1)
            for (c in listOf(
                Prop("rope_coil", 16.6f, 7.5f, rot = 0.4f, w = 0.8f, h = 0.8f, height = 0.2f, solid = false),
                Prop("net_pile", 16.7f, 5.9f, rot = -0.3f, w = 0.9f, h = 0.7f, height = 0.25f, solid = false),
                Prop("barrel", 23.4f, 8.4f, w = 0.6f, h = 0.6f, height = 0.9f, solid = false),
                Prop("sack_stack", 25.6f, 8.4f, rot = 0.2f, w = 0.9f, h = 0.7f, height = 0.5f, solid = false),
                Prop("barrel", 28.4f, 8.4f, w = 0.6f, h = 0.6f, height = 0.9f, variant = 1, solid = false),
                Prop("bollard", 14.5f, 10.5f, w = 0.35f, h = 0.35f, height = 0.6f, solid = false),
                Prop("bollard", 29.5f, 11.5f, w = 0.35f, h = 0.35f, height = 0.6f, variant = 1, solid = false),
            )) m.props += c
            flame(20.5f, 6.0f, 5.5f, 0.9f, 0.12f, prop = null); flame(26.5f, 6.0f, 4.0f, 0.8f, 0.2f, prop = null); flame(19.5f, 9.8f, 3.0f, 0.6f, 0.15f, prop = null)
            electric(16.5f, 10.3f, 6.5f); electric(26.5f, 10.3f, 6.5f)
            // The dinghy aground on the creek, and the spar yard to the east.
            put("dinghy", 10, 5, 4, 2, height = 0.6f, askew = 0.31f, variant = 0)
            put("spar_stack", 32, 4, 1, 5, height = 0.9f, turn = 1)
            put("anchor_heap", 31, 10, 2, 1, height = 0.9f)
            put("crate", 31, 3); put("crate", 34, 7, askew = 0.2f)
            lay("chain_pile", 30.6f, 8.6f, 0.4f, 0.9f, 0.7f); lay("rope_coil", 33.6f, 9.4f, 0f, 0.8f, 0.8f, 0.2f); lay("buoy", 13.3f, 8.4f, 0.8f, 0.5f, 0.5f, 0.4f)
        }

        /** Two blocks, each a corridor with five rooms either side. Every room was for something, and shows it. */
        fun hostel() {
            dorm(6, 22, 1, "dorm104", "Seamen's Hostel, north house", listOf("bunks", "purser", "bunks", "washroom", "bunks"), listOf("dayroom", "bunks", "galley", "bunks", "drying"))
            dorm(8, 44, 3, "dorm212", "Seamen's Hostel, south house", listOf("bunks", "laundry", "bunks", "matron", "bunks"), listOf("sickbay", "bunks", "washroom", "bunks", "linen"))
            // The yard between the houses: brick walls to break it up, coal, privies, washing, a kitchen garden gone over.
            for ((x, y) in listOf(14 to 39, 18 to 40, 25 to 39, 29 to 41)) put("crate", x, y, askew = (scatter(x, y) % 9 - 4) * 0.05f)
            loot(20.5f, 40.5f, ContainerKind.DUFFLE, 0.6f)
            fill(9, 37, 13, 37, Tile.WALL); fill(23, 42, 27, 42, Tile.WALL); fill(30, 37, 30, 39, Tile.WALL)
            put("privy", 8, 41, 2, 2, height = 2.2f)
            put("coal_bunker", 33, 24, 2, 2, height = 1.2f, variant = 0)
            put("bicycle_rack", 34, 32, 1, 3, height = 1f, turn = 1)
            put("water_butt", 32, 36, height = 1.2f)
            put("brazier", 22, 38, height = 0.9f); flame(22.5f, 38.5f, 5f, 0.9f, 0.3f, prop = null)
            fence("washing_line", 15, 42, 19, 42)
            lay("garden_bed", 17.5f, 37.6f, 0f, 4f, 1.6f, 0.15f); lay("garden_bed", 27f, 37.4f, 0.05f, 3.4f, 1.4f, 0.15f)
            lay("coal_spill", 32.6f, 26.6f, 0.4f, 1.6f, 1.2f); lay("bedding_heap", 11.4f, 39.6f, 0.7f, 1.2f, 0.9f, 0.2f)
        }

        fun dorm(x0: Int, y0: Int, lockedRoom: Int, lockId: String, name: String, north: List<String>, south: List<String>) {
            val x1 = x0 + north.size * 5; val y1 = y0 + 13
            building(x0, y0, x1, y1, Tile.WOOD_FLOOR)
            fill(x0, y0 + 5, x1, y0 + 8, Tile.WALL); fill(x0 + 1, y0 + 6, x1 - 1, y0 + 7, Tile.CONCRETE)
            door(x0, y0 + 6); door(x1, y0 + 7)
            for (i in north.indices) {
                val rx = x0 + i * 5
                if (i > 0) { fill(rx, y0 + 1, rx, y0 + 4, Tile.WALL); fill(rx, y0 + 9, rx, y1 - 1, Tile.WALL) }
                val locked = i == lockedRoom
                door(rx + 2, y0 + 5, if (locked) lockId else null); door(rx + 3, y0 + 8)
                if (i % 2 == 0) { m[rx + 2, y0] = Tile.WINDOW; m[rx + 3, y1] = Tile.WINDOW }
                if (locked) { loot(rx + 3.5f, y0 + 2.5f, ContainerKind.SAFE, rich = true); loot(rx + 1.5f, y0 + 1.5f, ContainerKind.WEAPON_BOX, rich = true) }
                else loot(rx + 1.5f, y0 + 1.5f, listOf(ContainerKind.JACKET, ContainerKind.DUFFLE, ContainerKind.PC, ContainerKind.LOOSE)[(i + y0) % 4], 0.8f)
                loot(rx + 3.5f, y1 - 1.5f, listOf(ContainerKind.LOOSE, ContainerKind.JACKET, ContainerKind.MED_CASE, ContainerKind.FILE_CABINET)[(i + 1) % 4], 0.75f)
                furnish(north[i], rx, y0, north = true); furnish(south[i], rx, y0 + 8, north = false)
            }
            m.areas += Area(name, x0, y0, x1 - x0 + 1, y1 - y0 + 1)
            // Lamp oil, not mains: the hostel never had the current.
            flame(x0 + 6.5f, y0 + 6.4f, 5.5f); flame(x0 + 19.5f, y0 + 7.6f, 5.5f)
            lay("floor_litter", x0 + 11.5f, y0 + 7f, 0f, 2.4f, 1.2f, 0.05f); lay("floor_litter", x0 + 22.5f, y0 + 6.9f, 0.3f, 2f, 1.2f, 0.05f)
        }

        /** Furniture for a 4 x 4 room at x+1..x+4, y+1..y+4. North rooms: door at 2,5, loot at 1,1. South rooms: door at 3,0, loot at 3,3. */
        fun furnish(use: String, x: Int, y: Int, north: Boolean) {
            when (use) {
                "bunks" -> if (north) {
                    put("bunk", x + 4, y + 1, 1, 2, height = 1.6f, turn = 1); put("locker", x + 4, y + 4, height = 1.7f)
                    lay("bedding_heap", x + 2.7f, y + 3.1f, 0.5f, 1.1f, 0.8f, 0.2f)
                } else {
                    put("bunk", x + 1, y + 1, 1, 2, height = 1.6f, turn = 1); put("bunk", x + 1, y + 3, 1, 2, height = 1.6f, turn = 1)
                    lay("floor_litter", x + 2.8f, y + 2.6f, 1f, 1.2f, 1f, 0.05f)
                }
                "purser" -> {
                    put("desk", x + 3, y + 4, 2, 1, height = 0.8f, variant = 0); put("bed_single", x + 4, y + 1, 1, 2, height = 0.6f, turn = 1, variant = 0)
                    lay("strewn_papers", x + 2.6f, y + 3.2f, 0f, 1.6f, 1.2f, 0.03f)
                }
                "matron" -> {
                    put("bed_single", x + 4, y + 1, 1, 2, height = 0.6f, turn = 1, variant = 1); put("med_cupboard", x + 4, y + 4, height = 1.7f)
                    put("desk", x + 1, y + 3, 1, 2, height = 0.8f, turn = 1, variant = 1)
                }
                "washroom" -> {
                    if (north) { put("wash_trough", x + 4, y + 1, 1, 3, height = 0.9f, turn = 1); put("bath_tub", x + 1, y + 3, 1, 2, height = 0.6f, turn = 1) }
                    else put("wash_trough", x + 1, y + 1, 1, 3, height = 0.9f, turn = 1)
                    lay("broken_tiles", x + 3f, y + 3f, 0f, 1.8f, 1.6f, 0.04f)
                }
                "dayroom" -> { put("mess_table", x + 1, y + 3, 2, 1, height = 0.8f); put("stove", x + 1, y + 1, height = 1.1f); flame(x + 2.4f, y + 1.6f, 3.5f, 0.7f, 0.3f, prop = null) }
                "galley" -> { put("range", x + 1, y + 1, 1, 2, height = 1f, turn = 1); put("mess_table", x + 1, y + 4, 2, 1, height = 0.8f); lay("smashed_crockery", x + 3f, y + 2.4f, 0f, 1.2f, 1f, 0.05f) }
                "laundry" -> { put("wash_copper", x + 4, y + 1, height = 1.1f); put("mangle", x + 4, y + 3, height = 1.2f); lay("bedding_heap", x + 2.5f, y + 3f, 0.2f, 1.4f, 1f, 0.25f) }
                "drying" -> { put("clothes_horse", x + 1, y + 2, 1, 2, height = 1.4f, turn = 1); put("stove", x + 1, y + 4, height = 1.1f) }
                "sickbay" -> { put("bed_single", x + 1, y + 1, 1, 2, height = 0.6f, turn = 1, variant = 2); put("bed_single", x + 1, y + 3, 1, 2, height = 0.6f, turn = 1, variant = 3) }
                "linen" -> { put("linen_shelf", x + 1, y + 1, 1, 4, height = 2f, turn = 1); lay("bedding_heap", x + 2.9f, y + 2.5f, 0.9f, 1.3f, 1f, 0.25f) }
                else -> error(use)
            }
        }

        /** Four huts and the ground they worked: eels smoking over ash, traps to mend, tar for the hulls, the pier and its punts. */
        fun eelHuts() {
            for ((i, at) in listOf(40 to 52, 40 to 58, 28 to 61, 20 to 70).withIndex()) {
                val (x, y) = at
                building(x, y, x + 4, y + 3, Tile.WOOD_FLOOR, Tile.WALL_WOOD)
                door(x + 2, y + 3)
                loot(x + 1.5f, y + 1.5f, if (i % 2 == 0) ContainerKind.TOOLBOX else ContainerKind.JACKET)
                put(if (i % 2 == 0) "eel_traps" else "smoke_box", x + 3, y + 1, height = 1.3f)
                flame(x + 2.4f, y + 1.4f, 3.5f, 0.75f, 0.2f)
            }
            m.areas += Area("Eel Huts", 18, 50, 28, 24)
            put("smoke_rack", 40, 50, 3, 1, height = 1.5f); put("smoke_rack", 34, 60, 1, 3, height = 1.5f, turn = 1)
            for ((x, y) in listOf(45 to 53, 46 to 60, 33 to 65, 26 to 71, 26 to 72)) put("eel_traps", x, y, height = 1.1f)
            put("tar_pot", 39, 63, height = 0.9f); put("hull_upturned", 24, 61, 2, 4, height = 0.9f, turn = 1)
            put("eel_tank", 18, 71, 1, 2, height = 0.9f, turn = 1)
            fence("net_rack", 40, 64, 44, 64); fence("net_rack", 27, 58, 31, 58)
            fill(44, 56, 48, 57, Tile.BRIDGE)
            put("punt", 48, 53, 1, 3, height = 0.4f, turn = 1, variant = 0, tile = Tile.WATER); put("punt", 49, 58, 1, 3, height = 0.4f, turn = 1, variant = 1, tile = Tile.WATER)
            lay("bollard", 48.7f, 56.2f, 0f, 0.35f, 0.35f, 0.6f); lay("bollard", 48.7f, 57.8f, 0f, 0.35f, 0.35f, 0.6f)
            flame(47.6f, 56.2f, 4f)
            lay("eel_skins", 41.6f, 51.4f, 0.2f, 1.2f, 0.8f, 0.05f); lay("net_pile", 45.6f, 62.6f, 0.5f, 0.9f, 0.7f, 0.25f)
        }

        // ── East bank ─────────────────────────────────────────────────────

        /** Work ran through the hall in order: fish in, gutting tables, cooking vats on the north wall, seaming press, stacked tins out. */
        fun cannery() {
            building(64, 21, 81, 34)
            door(72, 34); door(73, 34); door(64, 27); door(81, 28)
            for ((x, y) in listOf(68 to 21, 74 to 21, 78 to 21, 67 to 34, 78 to 34)) m[x, y] = Tile.WINDOW
            m.areas += Area("Cannery", 64, 21, 18, 14)
            loot(66.5f, 22.5f, ContainerKind.CRATE); loot(79.5f, 22.5f, ContainerKind.CRATE); loot(66.5f, 32.5f, ContainerKind.WEAPON_BOX, 0.7f)
            loot(73.5f, 27.5f, ContainerKind.LOOSE, 0.6f); loot(79.5f, 32.5f, ContainerKind.TOOLBOX)
            for ((i, x) in listOf(68, 71, 74).withIndex()) put("vat", x, 22, 2, 2, height = 1.6f, variant = i)
            put("boiler", 77, 22, 2, 1, height = 1.7f)
            put("gutting_table", 67, 25, 5, 1, height = 0.9f, variant = 0); put("gutting_table", 74, 25, 5, 1, height = 0.9f, variant = 1)
            put("conveyor", 67, 29, 6, 1, height = 0.9f); put("seaming_press", 74, 29, 2, 1, height = 1.5f)
            put("fish_crates", 65, 24, 1, 2, height = 1.2f, turn = 1); put("fish_crates", 69, 32, 2, 1, height = 1.2f)
            put("tin_stack", 77, 28, 1, 2, height = 2.2f, turn = 1); put("tin_stack", 79, 30, 1, 1, height = 2.2f); put("tin_stack", 75, 32, 2, 1, height = 2.2f)
            put("crate", 71, 31, askew = 0.1f); put("crate", 65, 30, askew = -0.15f)
            lay("fish_spill", 69.5f, 26.7f, 0.1f, 2.2f, 1f, 0.05f); lay("scattered_tins", 76.4f, 30.9f, 0f, 1.6f, 1.2f, 0.1f); lay("floor_drain", 73f, 26.9f, 0f, 1f, 0.4f, 0.02f)
            electric(69f, 27.5f, 6.5f, 0.8f, prop = null); electric(76.5f, 27.5f, 6.5f, 0.8f, prop = null)
            // Outside: the dock on the south side, and the chimney you can steer by.
            fill(64, 35, 81, 36, Tile.CONCRETE); fill(82, 26, 83, 30, Tile.CONCRETE); fill(61, 26, 63, 29, Tile.CONCRETE)
            put("chimney", 61, 23, 2, 2, height = 5f)
            put("fish_crates", 68, 36, 2, 1, height = 1.2f); put("fish_crates", 77, 35, 1, 2, height = 1.2f, turn = 1); put("handcart", 80, 36, 2, 1, height = 0.9f)
            put("coal_bunker", 61, 30, 2, 2, height = 1.2f, variant = 1)
            electric(72.9f, 35.2f, 5.5f)
        }

        /** Racks stop sight, so the store is a maze of aisles with hook rails hanging between them. */
        fun coldStore() {
            building(88, 21, 105, 34)
            fill(98, 22, 98, 27, Tile.WALL); fill(98, 27, 104, 27, Tile.WALL)
            door(98, 25, "office")
            m[101, 21] = Tile.WINDOW; m[102, 21] = Tile.WINDOW
            door(92, 34); door(93, 34); door(88, 30)
            m.areas += Area("Tally Office", 98, 22, 7, 6) // listed first so it wins over the Cold Store around it
            m.areas += Area("Cold Store", 88, 21, 18, 14)
            loot(103.5f, 22.5f, ContainerKind.SAFE, rich = true); loot(100.5f, 22.5f, ContainerKind.PC); loot(103.5f, 25.5f, ContainerKind.FILE_CABINET)
            loot(89.5f, 22.5f, ContainerKind.CRATE); loot(96.5f, 32.5f, ContainerKind.MED_CASE); loot(103.5f, 32.5f, ContainerKind.WEAPON_BOX, 0.6f)
            put("cold_rack", 91, 22, 1, 4, height = 2.3f, turn = 1); put("cold_rack", 94, 23, 1, 4, height = 2.3f, turn = 1); put("hook_rail", 96, 22, 1, 4, height = 2f, turn = 1)
            put("cold_rack", 90, 28, 3, 1, height = 2.3f); put("hook_rail", 99, 30, 4, 1, height = 2f)
            put("ice_stack", 95, 29, 2, 1, height = 1.2f); put("ice_stack", 90, 32, 1, 1, height = 1.2f); put("compressor", 102, 28, 2, 1, height = 1.4f); put("fish_crates", 99, 33, 2, 1, height = 1.2f)
            lay("frost_melt", 93f, 27.6f, 0f, 2.4f, 1.6f, 0.02f); lay("frost_melt", 98f, 31.6f, 0.4f, 2.6f, 1.6f, 0.02f)
            put("tally_desk", 100, 24, 2, 1, height = 0.8f); put("ledger_shelf", 104, 23, 1, 2, height = 1.7f, turn = 1); put("plan_chest", 100, 26, 2, 1, height = 0.9f)
            lay("strewn_papers", 102.6f, 23.6f, 0.3f, 1.6f, 1.2f, 0.03f)
            electric(91f, 30.5f, 6f, 0.7f, prop = null); electric(99f, 29f, 6f, 0.7f, prop = null); electric(101.5f, 24f, 4f, 0.8f, prop = null)
            fill(88, 35, 98, 36, Tile.CONCRETE); fill(86, 28, 87, 31, Tile.CONCRETE)
            put("condenser", 107, 24, 2, 3, height = 1.8f); put("ice_stack", 96, 35, 2, 1, height = 1.2f)
            electric(92.9f, 35.2f, 5.5f)
        }

        fun freightQuay() {
            fill(62, 38, 107, 54, Tile.CONCRETE); fill(54, 43, 61, 51, Tile.CONCRETE)
            for (y in 38..54) for (x in 54..107) {
                // The lookup is shoved sideways by a second noise, so the worn patches have ragged, leaning outlines and no straight sides.
                val sx = x + ((noise(x, y, 2.3f, 31) - 0.5f) * 5f).toInt(); val sy = y + ((noise(y, x, 2.3f, 32) - 0.5f) * 5f).toInt()
                if (m[x, y] == Tile.CONCRETE && noise(sx, sy, 3.4f, 14) > 0.7f) m[x, y] = if (noise(sx, sy, 1.5f, 15) > 0.5f) Tile.GRAVEL else Tile.DIRT
            }
            fill(84, 37, 85, 55, Tile.ROAD)
            for ((x, y) in listOf(64 to 40, 64 to 46, 71 to 41, 71 to 50, 78 to 39, 78 to 45, 90 to 40, 90 to 47, 97 to 42, 97 to 50, 104 to 40))
                put("freight_box", x, y, 5, 2, height = Heights.FREIGHT, variant = scatter(x, y), askew = when (x to y) { 71 to 41 -> 0.24f; 78 to 45 -> -0.3f; 90 to 40 -> 0.15f; 97 to 50 -> -0.2f; else -> 0f })
            m.areas += Area("Freight Quay", 62, 37, 46, 18)
            loot(69.5f, 43.5f, ContainerKind.DUFFLE, 0.7f); loot(83.5f, 48.5f, ContainerKind.CRATE); loot(95.5f, 45.5f, ContainerKind.LOOSE, 0.6f); loot(102.5f, 52.5f, ContainerKind.JACKET)
            put("quay_crane", 57, 45, 4, 4, height = 5f)
            put("cable_spool", 69, 47, 2, 2, height = 1.9f); put("cable_spool", 88, 44); put("cable_spool", 103, 44, 2, 2, height = 1.9f); put("cable_spool", 76, 43, 2, 2, height = 1.9f)
            for ((x, y) in listOf(77 to 48, 95 to 43, 87 to 51, 66 to 43)) put("pallet_stack", x, y, askew = (scatter(x, y) % 5 - 2) * 0.08f)
            put("pipe_stack", 64, 50, 4, 1, height = 1.1f); put("pipe_stack", 101, 48, 1, 2, height = 1.1f, turn = 1); put("pipe_stack", 79, 52, 4, 1, height = 1.1f)
            for ((x, y) in listOf(68 to 37, 94 to 37, 63 to 42, 82 to 42, 74 to 46, 106 to 51, 64 to 52, 90 to 52, 97 to 53, 61 to 53)) put("tarp_stack", x, y, 2, 2, height = 2f)
            put("handcart", 82, 50, 2, 1, height = 0.9f); put("crate", 86, 40, askew = 0.2f); put("crate", 68, 53); put("crate", 69, 53, askew = 0.12f)
            put("oil_tank", 93, 44, 1, 2, height = 2f, turn = 1); put("lorry", 86, 46, 2, 4, height = 2.2f, turn = 1, variant = 2)
            for (y in listOf(43, 47, 50)) lay("bollard", 54.5f, y + 0.5f, 0f, 0.35f, 0.35f, 0.6f)
            lay("rope_coil", 56f, 44.4f, 0f, 0.8f, 0.8f, 0.2f); lay("chain_pile", 62.6f, 45f, 0.6f, 0.9f, 0.7f); lay("scattered_tins", 88f, 49.6f, 0f, 1.6f, 1.2f, 0.1f)
            for ((x, y) in listOf(70.4f to 45.4f, 83.4f to 45.5f, 96.4f to 47.5f, 62.4f to 48.5f)) electric(x, y, 8f)
        }

        /** The hall with the sluice wheel is open to anyone. The strongroom in its corner is not: lock id "lock". */
        fun pumpHouse() {
            building(90, 57, 101, 64)
            fill(97, 58, 97, 61, Tile.WALL); fill(97, 61, 100, 61, Tile.WALL)
            door(95, 57); door(90, 61); door(97, 59, "lock")
            m[93, 64] = Tile.WINDOW; m[95, 64] = Tile.WINDOW
            m.powerSwitch = 93.5f to 59.5f
            m.areas += Area("Pump House", 90, 57, 12, 8)
            loot(99.5f, 62.5f, ContainerKind.TOOLBOX); loot(91.5f, 63.5f, ContainerKind.MED_CASE, 0.6f)
            loot(99.5f, 58.5f, ContainerKind.SAFE, rich = true); loot(98.5f, 60.5f, ContainerKind.WEAPON_BOX, rich = true)
            put("pump_engine", 93, 61, 3, 2, height = 1.7f); put("switchboard", 91, 58, 2, 1, height = 1.7f); put("strong_shelf", 100, 59, 1, 2, height = 1.7f, turn = 1)
            lay("oil_leak", 94.6f, 60.6f, 0f, 1.6f, 0.7f, 0.02f)
            // One hurricane lamp by the wheel so it can be found in the dark; the rest waits for the current.
            flame(92.5f, 59.4f, 3.5f, 0.7f); electric(96f, 60.5f, 6f, 0.9f, prop = null); electric(99f, 59.4f, 3f, 0.8f, prop = null)
            fence("chain_fence", 102, 57, W - 2, 57)
            put("transformer", 102, 58, 1, 2, height = 1.7f, turn = 1); put("coal_bunker", 87, 58, 2, 2, height = 1.2f, variant = 2)
            put("pipe_stack", 97, 55, 4, 1, height = 1.1f); put("barrel_rack", 103, 55, 2, 1, height = 1.2f)
        }

        // ── Roads and rail ────────────────────────────────────────────────

        /** The first raid starts here, at 3, 20, and goes up to the main road and east to the Chandlery. */
        fun westRoad() {
            put("milestone", 5, 19, height = 0.8f, variant = 0); put("signpost", 5, 16, height = 1.2f)
            put("handcart", 4, 23, 2, 1, height = 0.9f, askew = 0.2f)
            put("lorry", 1, 25, 2, 5, height = 2.2f, turn = 1, variant = 0)                      // broken down, its load half taken
            put("road_barrier", 1, 34, 2, 1); put("tarp_stack", 3, 36, 2, 2, height = 2f); put("crate", 5, 37, askew = 0.3f)
            put("telegraph_pole", 5, 33, height = 1.2f); put("telegraph_pole", 6, 43, height = 1.2f)
            put("hay_cart", 5, 45, 2, 3, height = 2f, turn = 1); put("lorry", 3, 49, 2, 5, height = 2.2f, turn = 1, variant = 1)
            put("sandbags", 3, 56, 3, 1); put("crate", 1, 57)
            lay("tyre_pile", 5.6f, 21.4f, 0f, 0.9f, 0.9f, 0.35f); lay("spilled_load", 4.6f, 27.4f, 0.3f, 1.8f, 1.6f, 0.12f)
        }

        fun mainRoad() {
            put("lorry", 7, 12, 5, 2, height = 2.2f, askew = 0.04f, variant = 2)
            put("road_barrier", 33, 15, 2, 1); put("sandbags", 33, 12, 2, 1)
            put("hay_cart", 24, 14, 3, 2, height = 2f, askew = 0.03f)
            put("bell_post", 40, 16, height = 1.4f)                                                // the crossroads landmark
            electric(35.5f, 11.4f, 7f)
            put("coach", 40, 14, 7, 2, height = 2.4f, askew = -0.05f); put("hay_cart", 48, 12, 3, 2, height = 2f)
            put("lorry", 63, 12, 5, 2, height = 2.2f, askew = -0.05f, variant = 1); put("road_barrier", 60, 15, 3, 1); put("hay_cart", 59, 18, 2, 3, height = 2f, turn = 1)
            put("road_barrier", 72, 13, 3, 1); put("hay_cart", 77, 14, 3, 2, height = 2f)
            put("lorry", 88, 12, 5, 2, height = 2.2f, askew = 0.05f, variant = 0); put("pipe_stack", 97, 14, 5, 2, height = 1.2f, variant = 3); put("road_barrier", 103, 12, 1, 2, turn = 1); put("sandbags", 82, 12, 2, 1)
            for (x in listOf(6, 34, 58, 70, 82, 97)) put("telegraph_pole", x, 17, height = 1.2f)
            lay("tyre_pile", 13.4f, 15.6f, 0f, 0.9f, 0.9f, 0.35f); lay("spilled_load", 69f, 14f, 0f, 1.8f, 1.6f, 0.12f); lay("wire_down", 38f, 16.8f, 0.1f, 4f, 0.8f, 0.05f)
            electric(51.6f, 12.3f, 6.5f); electric(58.4f, 15.7f, 6.5f)
        }

        fun northSouthRoads() {
            // The first stretch south of the crossroads stays open: it is the one long view on the west bank.
            put("water_tower", 43, 24, 4, 4, height = 5f)
            put("lorry", 37, 36, 2, 5, height = 2.2f, turn = 1, variant = 2); put("sandbags", 35, 45, 3, 1)
            put("hay_cart", 37, 50, 2, 3, height = 2f, turn = 1); put("road_barrier", 36, 57, 2, 1); put("crate", 38, 63, askew = 0.2f)
            put("lorry", 36, 72, 2, 5, height = 2.2f, turn = 1, variant = 0)
            for ((x, y) in listOf(35 to 21, 39 to 32, 39 to 47)) put("telegraph_pole", x, y, height = 1.2f)
            put("milestone", 39, 23, height = 0.8f, variant = 1)
            put("road_barrier", 84, 18, 2, 1); put("lorry", 84, 23, 2, 5, height = 2.2f, turn = 1, variant = 1); put("sandbags", 84, 35, 1, 2, turn = 1); fill(63, 35, 63, 38, Tile.WALL); fill(87, 36, 87, 38, Tile.WALL); fill(100, 35, 100, 37, Tile.WALL) // stubs of the old yard walls
            put("cable_spool", 85, 57); put("hay_cart", 84, 61, 2, 3, height = 2f, turn = 1); put("sleeper_stack", 85, 73, 2, 4, height = 0.9f, turn = 1, variant = 2)
        }

        fun railway() {
            fill(58, 70, 82, 72, Tile.GRAVEL)                                                       // the siding
            put("buffer_stop", 5, 66, 1, 3, height = 1.2f, turn = 1, variant = 0)
            for ((i, x) in listOf(11, 60, 77, 103).withIndex()) put("wagon", x, 66, 6, 2, height = 2.4f, variant = i % 3)
            for ((x, v) in listOf(25 to 1, 92 to 0)) put("wagon", x, 67, 6, 2, height = 2.4f, askew = 0.04f, variant = v) // derailed: 0.5 m south of the track
            put("wagon", 62, 71, 6, 2, height = 2.4f, variant = 1); put("wagon", 70, 71, 6, 2, height = 2.4f, variant = 2); put("buffer_stop", 58, 70, 1, 3, height = 1.2f, turn = 1, variant = 1)
            for ((x, y) in listOf(20 to 68, 43 to 66, 71 to 68, 88 to 69)) put("sleeper_stack", x, y, 2, 1, height = 0.9f)
            put("tarp_stack", 80, 70, 2, 2, height = 2f); put("signal_post", 41, 69, height = 1.4f); put("signal_post", 83, 65, height = 1.4f)
            for (x in 6 until W - 1 step 8) lay("rail_track", x + 4f, 67f, 0f, 8f, 1.6f, 0.12f, variant = 0)
            for (x in 59 until 83 step 8) lay("rail_track", x + 4f, 72f, 0f, 8f, 1.6f, 0.12f, variant = 1)
        }

        // ── River and rough country ───────────────────────────────────────

        fun riverside() {
            put("ferry", 55, 53, 5, 9, height = 3f, turn = 1)                                       // beached, listing, holed
            lay("chain_pile", 61f, 57.4f, 0.4f, 0.9f, 0.7f); lay("anchor", 61.6f, 60.4f, 0.9f, 1.2f, 0.9f, 0.2f)
            put("dinghy", 42, 44, 2, 3, height = 0.6f, turn = 1, variant = 1); put("punt", 52, 24, 1, 3, height = 0.4f, turn = 1, variant = 2, tile = Tile.WATER)
            put("pier_stump", 58, 34, 2, 1); put("pier_stump", 58, 37, 2, 1)
            flame(45.6f, 42.6f, 4.5f); electric(53.6f, 38.6f, 6f)                                   // footbridge: a lantern this side, a dead lamp that side
        }

        /** Slipway, laid-up boats and drying nets west of the gantry yard. */
        fun northEast() {
            fill(59, 4, 64, 6, Tile.CONCRETE)
            put("hull_upturned", 65, 3, 2, 4, height = 0.9f, turn = 1); put("hull_upturned", 62, 8, 4, 2, height = 0.9f)
            put("wreck_ribs", 70, 5, 7, 3, height = 1.5f)
            fence("net_rack", 79, 3, 83, 3); fence("net_rack", 80, 8, 85, 8)
            put("spar_stack", 87, 9, 5, 1, height = 0.9f); put("anchor_heap", 68, 10, 2, 1, height = 0.9f); put("tar_pot", 67, 8, height = 0.9f)
            lay("buoy", 78.4f, 9f, 0.4f, 0.5f, 0.5f, 0.4f); lay("rope_coil", 64.6f, 7.2f, 0f, 0.8f, 0.8f, 0.2f); lay("anchor", 78f, 5f, 0.5f, 1.2f, 0.9f, 0.2f)
            fill(95, 1, 108, 11, Tile.CONCRETE)
            for (y in 1..11) for (x in 95..108) if (noise(x, y, 3f, 16) > 0.7f) m[x, y] = Tile.DIRT
            put("freight_box", 103, 9, 5, 2, height = Heights.FREIGHT, variant = 3); put("freight_box", 96, 7, 5, 2, height = Heights.FREIGHT, variant = 1)
            put("cable_spool", 106, 5, 2, 2, height = 1.9f); put("pipe_stack", 95, 4, 1, 3, height = 1.1f, turn = 1); put("pallet_stack", 102, 6)
            put("cable_spool", 104, 17); put("tarp_stack", 107, 16, 1, 2, height = 2f, turn = 1); put("sandbags", 102, 19, 3, 1)
        }

        // ── Exits, spawns, routes ─────────────────────────────────────────

        /** Each way out is built at the map's edge, on tiles you cannot reach, so it can stand tall without hiding you. */
        fun exits() {
            m.extracts += ExtractDef("checkpoint", "Toll Arch", 1f, 60f, 3f, 6f, ExtractKind.ALWAYS)
            fill(1, 60, 3, 65, Tile.ROAD); fill(0, 59, 0, 66, Tile.DIRT)
            put("toll_arch", 0, 59, 1, 8, height = 4f, turn = 1); put("toll_booth", 5, 60, 2, 2, height = 2.4f)
            fence("toll_boom", 1, 58, 2, 58, over = OPEN_GROUND + Tile.ROAD + Tile.GRAVEL); put("brazier", 4, 63, height = 0.9f); flame(4.5f, 63.5f, 5f, 0.9f, 0.3f, prop = null)

            m.extracts += ExtractDef("culvert", "Storm Drain", 40f, 1f, 5f, 3f, ExtractKind.CHANCE, chance = 0.6f)
            fill(40, 1, 44, 11, Tile.CONCRETE); fill(39, 0, 45, 0, Tile.DIRT)
            put("drain_head", 39, 0, 7, 1, height = 2.6f)
            put("culvert_wing", 39, 1, 1, 4, turn = 1, variant = 0); put("culvert_wing", 45, 1, 1, 4, turn = 1, variant = 1)
            lay("drain_grating", 41.4f, 4.6f, 0.3f, 1.6f, 1.2f, 0.06f); lay("drift_wrack", 43.6f, 6.6f, 0.2f, 1.6f, 2.2f, 0.12f); lay("drift_wrack", 40.8f, 9.4f, 1.2f, 1.4f, 1.6f, 0.12f)
            put("pipe_stack", 45, 8, 1, 3, height = 1.1f, turn = 1); put("fallen_block", 41, 7, height = 0.9f); put("sandbags", 38, 9, 1, 2, turn = 1)
            flame(44.4f, 4.6f, 4.5f)                                                               // somebody left a lantern at the mouth

            m.extracts += ExtractDef("crane", "Gantry Stair", 99f, 1f, 6f, 3f, ExtractKind.ALWAYS)
            fill(97, 0, 106, 0, Tile.DIRT)
            put("gantry_beam", 97, 0, 10, 1, height = 5f); put("gantry_stair", 97, 1, 2, 3, height = 4f, turn = 1); put("gantry_leg", 105, 1, 2, 3, height = 4f, turn = 1)
            electric(104.4f, 4.4f, 6.5f)

            m.extracts += ExtractDef("railgate", "Sluice Gate", 104f, 60f, 5f, 6f, ExtractKind.POWER)
            fill(102, 60, 108, 65, Tile.CONCRETE); fill(109, 59, 109, 66, Tile.DIRT)
            put("sluice_gate", 109, 59, 1, 8, height = 4f, turn = 3)
            electric(103.4f, 60.4f, 6.5f); electric(107.6f, 58.6f, 5f)

            m.extracts += ExtractDef("boat", "Eelman's Punt", 44f, 74f, 5f, 4f, ExtractKind.PAID, cost = 7_000)
            fill(44, 73, 48, 78, Tile.DIRT); fill(49, 74, 52, 77, Tile.WATER); fill(46, 75, 48, 76, Tile.BRIDGE)
            put("eel_punt", 49, 75, 4, 1, height = 0.5f, tile = Tile.WATER)
            put("hull_upturned", 40, 73, 2, 4, height = 0.9f, turn = 1); put("eel_traps", 43, 73, height = 1.1f); put("spar_stack", 43, 78, 5, 1, height = 0.9f)
            flame(48.6f, 74.6f, 4.5f)
            for (e in m.extracts) for (y in e.y.toInt() until (e.y + e.h).toInt()) for (x in e.x.toInt() until (e.x + e.w).toInt()) keep[y * W + x] = true
        }

        fun spawns() {
            m.playerSpawns += listOf(3f to 20f, 3f to 40f, 30f to 76f, 106f to 18f, 106f to 76f, 70f to 76f)
            m.pmcSpawns += listOf(3f to 30f, 106f to 34f, 60f to 3f, 24f to 76f, 80f to 76f)
            m.scavRoutes += listOf(
                listOf(20f to 11f, 28f to 11f, 26.5f to 7f, 20f to 11f),                      // Chandlery
                listOf(10f to 28f, 30f to 28f, 34f to 33f, 10f to 38f),                       // Hostel, north house
                listOf(12f to 50f, 30f to 50f, 33f to 57f, 12f to 57f),                       // Hostel, south house
                listOf(42f to 56f, 37f to 64f, 26f to 66f, 37f to 74f),                       // Eel Huts
                listOf(66f to 30f, 79f to 26f, 73f to 37f, 60f to 37f),                       // Cannery
                listOf(90f to 32f, 96f to 26f, 91f to 37f, 86f to 30f),                       // Cold Store
                listOf(68f to 38f, 87f to 44f, 102f to 48f, 85f to 54f, 68f to 52f),          // Freight Quay
                listOf(94f to 61f, 86f to 70f, 104f to 70f),                                  // Pump House
                listOf(57f to 13f, 70f to 13f, 84f to 13f, 70f to 18f),                       // main road, east
            )
            // Make every waypoint walkable.
            for (i in m.scavRoutes.indices) m.scavRoutes[i] = m.scavRoutes[i].map { m.nearestWalkable(it.first, it.second) }
            m.playerSpawns.replaceAll { m.nearestWalkable(it.first, it.second) }
            m.pmcSpawns.replaceAll { m.nearestWalkable(it.first, it.second) }
            val clear = m.playerSpawns + m.pmcSpawns + m.scavRoutes.flatten() + m.containers.map { it.x to it.y } + m.doors.values.map { it.x + 0.5f to it.y + 0.5f }
            for ((x, y) in clear) for (dy in -1..1) for (dx in -1..1) keep[(y.toInt() + dy) * W + x.toInt() + dx] = true
        }

        /** Where feet have worn the ground: between the roads, the doors and the ways out. */
        fun paths() {
            path(4 to 27, 5 to 28); path(21 to 15, 22 to 19, 33 to 21, 32 to 29, 36 to 29); path(28 to 16, 28 to 20)
            path(32 to 30, 33 to 38, 20 to 40, 7 to 40, 6 to 49, 4 to 50); path(33 to 38, 36 to 39); path(34 to 51, 36 to 51)
            path(38 to 56, 45 to 56); path(42 to 62, 38 to 63); path(36 to 59, 32 to 59, 33 to 63, 30 to 65, 22 to 65, 25 to 75, 31 to 76, 37 to 76)
            path(4 to 64, 12 to 64, 22 to 65); path(22 to 74, 25 to 75); path(39 to 20, 48 to 21)
            path(59 to 16, 60 to 24, 60 to 40, 54 to 40); path(60 to 40, 62 to 52, 61 to 64); path(86 to 61, 89 to 61); path(86 to 55, 95 to 55)
            path(86 to 70, 104 to 70, 106 to 75); path(70 to 75, 84 to 75); path(101 to 68, 102 to 66, 102 to 62)
            path(60 to 11, 60 to 3); path(66 to 11, 76 to 9, 93 to 6, 98 to 5); path(101 to 11, 102 to 4); path(105 to 18, 104 to 15)
        }

        fun country() {
            // Ditches drain the fields to the river. Planks cross them where the paths do.
            ditch(7, 18, 34, 18, setOf(10, 21, 22, 23, 28, 29)); ditch(41, 18, riverX(18) - 3, 18, setOf(45, 46))
            ditch(8, 65, 21, 65, setOf(12, 13)); ditch(87, 56, 108, 56, setOf(88, 95, 96, 102)); ditch(64, 74, 82, 74, setOf(70, 71, 78)); ditch(92, 1, 92, 11, setOf(5, 6, 7))
            for ((x, y, r) in listOf(Triple(10, 74, 3), Triple(94, 76, 2), Triple(30, 71, 1))) blob(x, y, r + 1, r) { xx, yy, _ -> m[xx, yy] = Tile.WATER }

            mud(11, 7, 5, 4); mud(57, 57, 6, 8); mud(48, 48, 4, 6); mud(58, 8, 4, 4); mud(46, 76, 5, 4)
            reeds(11, 10, 3, 1); reeds(5, 6, 4, 4); reeds(10, 75, 7, 4); reeds(18, 77, 3, 2); reeds(48, 27, 3, 6); reeds(46, 36, 3, 3); reeds(46, 47, 3, 4); reeds(46, 71, 5, 2)
            reeds(59, 31, 2, 4); reeds(57, 21, 3, 3); reeds(60, 63, 4, 2); reeds(62, 76, 5, 3); reeds(94, 76, 6, 3); reeds(98, 72, 4, 2); reeds(60, 72, 2, 3); reeds(48, 7, 3, 4)

            for (y in 1 until H - 1) if (y !in 9..18 && y !in 37..44 && y !in 63..71) for (x in listOf(riverX(y) - 4, riverX(y) - 3, riverX(y) + 3, riverX(y) + 4)) if (noise(x, y, 3f, 21) > 0.45f) reeds(x, y, 0, 0)

            grove(9, 20, 4, 2); grove(17, 20, 3, 1); grove(35, 5, 3, 4); grove(48, 3, 3, 3); grove(42, 34, 3, 4); grove(43, 21, 3, 2); grove(20, 61, 6, 3); grove(10, 61, 4, 3)
            grove(3, 71, 3, 5); grove(16, 72, 3, 3); grove(31, 73, 4, 3); grove(76, 5, 4, 3); grove(88, 4, 4, 4); grove(66, 18, 4, 2); grove(76, 18, 5, 2); grove(93, 18, 5, 2)
            grove(72, 60, 9, 4); grove(78, 77, 4, 2); grove(100, 75, 4, 3); grove(107, 30, 2, 4); grove(66, 57, 3, 3); grove(89, 73, 3, 4); grove(2, 7, 2, 4)

            scrub(24, 20, 4, 1); scrub(32, 20, 3, 2); scrub(5, 38, 2, 4); scrub(20, 59, 7, 1); scrub(39, 27, 1, 5); scrub(39, 43, 2, 3); scrub(35, 42, 1, 4); scrub(13, 1, 12, 1); scrub(28, 1, 6, 1)
            scrub(77, 57, 6, 2); scrub(106, 21, 2, 2); scrub(60, 19, 3, 2); scrub(84, 9, 5, 3); scrub(66, 9, 3, 2); scrub(30, 60, 3, 1); scrub(98, 18, 4, 2); scrub(33, 47, 2, 6)
            scrub(12, 17, 2, 1); scrub(31, 17, 2, 1); scrub(49, 17, 2, 1); scrub(62, 17, 2, 2); scrub(76, 16, 3, 1); scrub(94, 17, 3, 1); scrub(83, 20, 1, 2); scrub(82, 32, 1, 2); scrub(87, 22, 1, 3); scrub(83, 8, 2, 2); scrub(50, 21, 2, 2)
            hedge(1, 44, 2, 47); hedge(35, 9, 37, 10); hedge(47, 1, 48, 5); hedge(39, 70, 40, 72); hedge(39, 77, 42, 78)
            scrub(35, 65, 1, 1); scrub(83, 64, 1, 3); scrub(87, 72, 2, 3); scrub(56, 36, 2, 2); scrub(86, 5, 2, 2); scrub(105, 37, 2, 1)
        }
    }
}
