package com.blarkov.game.core

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

enum class Tile(val walk: Boolean, val stopsBullets: Boolean, val stopsSight: Boolean) {
    GRASS(true, false, false), DIRT(true, false, false), ROAD(true, false, false), GRAVEL(true, false, false),
    CONCRETE(true, false, false), WOOD_FLOOR(true, false, false), BRIDGE(true, false, false),
    BUSH(true, false, true),
    WATER(false, false, false), WINDOW(false, false, false), FENCE(false, false, false),
    WALL(false, true, true), WALL_WOOD(false, true, true), TREE(false, true, true),
    CRATE(false, true, false), CONTAINER(false, true, true),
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

/**
 * The tile map. Static layout, plus mutable door state for the current raid.
 * All queries are O(1) except LOS/raycasts (O(distance)) and A* (O(N log N), N = tiles).
 */
class GameMap(val w: Int, val h: Int) {
    val tiles = Array(w * h) { Tile.GRASS }
    val doors = HashMap<Int, Door>()
    val extracts = ArrayList<ExtractDef>()
    val containers = ArrayList<ContainerSpot>()
    val playerSpawns = ArrayList<Pair<Float, Float>>()
    val scavRoutes = ArrayList<List<Pair<Float, Float>>>()
    val pmcSpawns = ArrayList<Pair<Float, Float>>()
    val areas = ArrayList<Area>()
    var powerSwitch: Pair<Float, Float> = 0f to 0f

    fun inBounds(x: Int, y: Int) = x in 0 until w && y in 0 until h
    operator fun get(x: Int, y: Int): Tile = if (inBounds(x, y)) tiles[y * w + x] else Tile.WALL
    operator fun set(x: Int, y: Int, t: Tile) { if (inBounds(x, y)) tiles[y * w + x] = t }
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
 * West bank: gas station, two dorm blocks with locked rooms, sheds.
 * East bank: warehouses with an office, a container yard, the power station.
 */
object Brackwater {
    const val W = 110
    const val H = 80

    fun riverX(y: Int): Int = (52 + 3.5 * sin(y / 10.0)).toInt()

    fun build(seed: Int = 7): GameMap {
        val m = GameMap(W, H)
        val rng = Random(seed)
        fun fill(x0: Int, y0: Int, x1: Int, y1: Int, t: Tile) { for (y in y0..y1) for (x in x0..x1) m[x, y] = t }
        fun hline(x0: Int, x1: Int, y: Int, t: Tile) = fill(x0, y, x1, y, t)
        fun vline(x: Int, y0: Int, y1: Int, t: Tile) = fill(x, y0, x, y1, t)
        fun door(x: Int, y: Int, lock: String? = null) { m[x, y] = Tile.DOOR; m.doors[y * W + x] = Door(x, y, lock) }
        /** Building: walls on the border, floor inside. */
        fun building(x0: Int, y0: Int, x1: Int, y1: Int, floor: Tile = Tile.CONCRETE, wall: Tile = Tile.WALL) {
            fill(x0, y0, x1, y1, floor)
            hline(x0, x1, y0, wall); hline(x0, x1, y1, wall); vline(x0, y0, y1, wall); vline(x1, y0, y1, wall)
        }

        // Ground: grass with dirt patches.
        for (y in 0 until H) for (x in 0 until W) m[x, y] = if (rng.nextFloat() < 0.12f) Tile.DIRT else Tile.GRASS

        // Roads: main east-west road, two north-south roads, rail line.
        fill(1, 12, W - 2, 15, Tile.ROAD)
        fill(36, 16, 38, H - 2, Tile.ROAD)
        fill(84, 16, 85, H - 2, Tile.ROAD)
        fill(1, 66, W - 2, 68, Tile.GRAVEL)

        // River with muddy banks, then the three crossings.
        for (y in 0 until H) {
            val rx = riverX(y)
            fill(rx - 3, y, rx + 3, y, Tile.DIRT)
            fill(rx - 2, y, rx + 2, y, Tile.WATER)
        }
        for (y in 12..15) { val rx = riverX(y); fill(rx - 4, y, rx + 4, y, Tile.BRIDGE) }
        for (y in 40..41) { val rx = riverX(y); fill(rx - 4, y, rx + 4, y, Tile.BRIDGE) }
        for (y in 66..68) { val rx = riverX(y); fill(rx - 4, y, rx + 4, y, Tile.BRIDGE) }
        // Bridge railings make them proper chokepoints.
        for (yy in listOf(11, 16, 39, 42, 65, 69)) { val rx = riverX(yy); for (x in rx - 3..rx + 3) if (m[x, yy] == Tile.WATER || m[x, yy] == Tile.DIRT) m[x, yy] = Tile.FENCE }

        // ── Gas station (north-west, on the main road) ─────────────────────
        building(15, 3, 29, 9)
        vline(24, 4, 8, Tile.WALL)              // back room wall
        door(24, 6, "station")                   // locked back room
        door(19, 9)                              // front door
        m[16, 9] = Tile.WINDOW; m[17, 9] = Tile.WINDOW; m[21, 9] = Tile.WINDOW; m[22, 9] = Tile.WINDOW
        fill(14, 10, 30, 11, Tile.CONCRETE)      // forecourt
        m[17, 11] = Tile.CRATE; m[21, 11] = Tile.CRATE; m[25, 11] = Tile.CRATE // pumps
        m.areas += Area("Gas station", 14, 3, 17, 9)
        m.containers += listOf(
            ContainerSpot(16.5f, 4.5f, ContainerKind.FILE_CABINET), ContainerSpot(22.5f, 4.5f, ContainerKind.LOOSE, 0.7f),
            ContainerSpot(18.5f, 7.5f, ContainerKind.PC), ContainerSpot(27.5f, 4.5f, ContainerKind.SAFE, rich = true),
            ContainerSpot(27.5f, 7.5f, ContainerKind.WEAPON_BOX), ContainerSpot(29.5f, 10.5f, ContainerKind.TOOLBOX),
        )

        // ── Dorm A (west, middle): corridor with rooms both sides ─────────
        dorm(m, ::building, ::door, x0 = 6, y0 = 22, rooms = 5, lockedRoom = 1, lockId = "dorm104", name = "Dorm A")
        // ── Dorm B (west, south) ──────────────────────────────────────────
        dorm(m, ::building, ::door, x0 = 8, y0 = 44, rooms = 5, lockedRoom = 3, lockId = "dorm212", name = "Dorm B")

        // Dorm courtyard cover
        for ((x, y) in listOf(14 to 39, 18 to 40, 25 to 39, 29 to 41)) m[x, y] = Tile.CRATE
        m.containers += ContainerSpot(20.5f, 40.5f, ContainerKind.DUFFLE, 0.6f)

        // ── Sheds near the south-west road ─────────────────────────────────
        for ((sx, sy) in listOf(40 to 52, 40 to 58, 28 to 61, 20 to 70)) {
            building(sx, sy, sx + 4, sy + 3, Tile.WOOD_FLOOR, Tile.WALL_WOOD)
            door(sx + 2, sy + 3)
            m.containers += ContainerSpot(sx + 1.5f, sy + 1.5f, if (rng.nextBoolean()) ContainerKind.TOOLBOX else ContainerKind.JACKET)
        }
        m.areas += Area("Sheds", 18, 50, 28, 24)

        // ── Warehouse 1 (east): open hall with crate stacks ───────────────
        building(64, 21, 81, 34)
        door(72, 34); door(73, 34); door(64, 27); door(81, 28)
        for ((x, y) in listOf(67 to 24, 68 to 24, 67 to 25, 72 to 24, 72 to 25, 76 to 23, 77 to 23, 69 to 29, 70 to 29, 75 to 30, 76 to 30, 76 to 31))
            m[x, y] = Tile.CRATE
        m.areas += Area("Warehouse 1", 64, 21, 18, 14)
        m.containers += listOf(
            ContainerSpot(66.5f, 22.5f, ContainerKind.CRATE), ContainerSpot(79.5f, 22.5f, ContainerKind.CRATE),
            ContainerSpot(66.5f, 32.5f, ContainerKind.WEAPON_BOX, 0.7f), ContainerSpot(73.5f, 27.5f, ContainerKind.LOOSE, 0.6f),
            ContainerSpot(79.5f, 32.5f, ContainerKind.TOOLBOX),
        )

        // ── Warehouse 2 + locked office annex ─────────────────────────────
        building(88, 21, 105, 34)
        vline(98, 22, 27, Tile.WALL); hline(98, 104, 27, Tile.WALL)
        door(98, 25, "office")
        m[101, 21] = Tile.WINDOW; m[102, 21] = Tile.WINDOW
        door(92, 34); door(93, 34); door(88, 30)
        for ((x, y) in listOf(91 to 24, 92 to 24, 91 to 25, 95 to 29, 96 to 29, 101 to 31, 102 to 31)) m[x, y] = Tile.CRATE
        m.areas += Area("Warehouse 2", 88, 21, 18, 14)
        m.containers += listOf(
            ContainerSpot(103.5f, 22.5f, ContainerKind.SAFE, rich = true), ContainerSpot(100.5f, 22.5f, ContainerKind.PC),
            ContainerSpot(103.5f, 25.5f, ContainerKind.FILE_CABINET), ContainerSpot(89.5f, 22.5f, ContainerKind.CRATE),
            ContainerSpot(96.5f, 32.5f, ContainerKind.MED_CASE), ContainerSpot(103.5f, 32.5f, ContainerKind.WEAPON_BOX, 0.6f),
        )

        // ── Container yard ────────────────────────────────────────────────
        for ((cx, cy) in listOf(64 to 40, 64 to 46, 71 to 41, 71 to 50, 78 to 39, 78 to 45, 90 to 40, 90 to 47, 97 to 42, 97 to 50, 104 to 40))
            fill(cx, cy, cx + 4, cy + 1, Tile.CONTAINER)
        m.areas += Area("Container yard", 62, 37, 46, 18)
        m.containers += listOf(
            ContainerSpot(69.5f, 43.5f, ContainerKind.DUFFLE, 0.7f), ContainerSpot(83.5f, 48.5f, ContainerKind.CRATE),
            ContainerSpot(95.5f, 45.5f, ContainerKind.LOOSE, 0.6f), ContainerSpot(102.5f, 52.5f, ContainerKind.JACKET),
        )

        // ── Power station (south-east) with the switch ────────────────────
        building(90, 57, 101, 64)
        door(95, 57); door(90, 61)
        fill(98, 59, 100, 60, Tile.CRATE) // transformers
        m.powerSwitch = 93.5f to 59.5f
        m.areas += Area("Power station", 90, 57, 12, 8)
        m.containers += listOf(ContainerSpot(99.5f, 62.5f, ContainerKind.TOOLBOX), ContainerSpot(91.5f, 63.5f, ContainerKind.MED_CASE, 0.6f))
        // Chain-link fence around the rail yard gate.
        hline(102, W - 2, 57, Tile.FENCE)

        // ── Scatter trees and bushes on open ground ───────────────────────
        for (y in 1 until H - 1) for (x in 1 until W - 1) {
            if (m[x, y] != Tile.GRASS && m[x, y] != Tile.DIRT) continue
            val r = rng.nextFloat()
            if (r < 0.035f) m[x, y] = Tile.TREE else if (r < 0.075f) m[x, y] = Tile.BUSH
        }
        // Keep both sides of every door clear so entrances never get blocked.
        for (d in m.doors.values) for (dy in -1..1) for (dx in -1..1) {
            val t = m[d.x + dx, d.y + dy]
            if (t == Tile.TREE || t == Tile.BUSH) m[d.x + dx, d.y + dy] = Tile.GRASS
        }
        for (c in m.containers) { val t = m[c.x.toInt(), c.y.toInt()]; if (t == Tile.TREE || t == Tile.BUSH) m[c.x.toInt(), c.y.toInt()] = Tile.GRASS }
        // Map border: tree line.
        for (x in 0 until W) { m[x, 0] = Tile.TREE; m[x, H - 1] = Tile.TREE }
        for (y in 0 until H) { m[0, y] = Tile.TREE; m[W - 1, y] = Tile.TREE }

        // ── Extracts ──────────────────────────────────────────────────────
        m.extracts += ExtractDef("checkpoint", "Old Checkpoint", 1f, 60f, 3f, 6f, ExtractKind.ALWAYS)
        m.extracts += ExtractDef("culvert", "Culvert", 40f, 1f, 5f, 3f, ExtractKind.CHANCE, chance = 0.6f)
        m.extracts += ExtractDef("crane", "Crane Gap", 99f, 1f, 6f, 3f, ExtractKind.ALWAYS)
        m.extracts += ExtractDef("railgate", "Rail Yard Gate", 104f, 60f, 5f, 6f, ExtractKind.POWER)
        m.extracts += ExtractDef("boat", "Smuggler's Boat", 44f, 74f, 5f, 4f, ExtractKind.PAID, cost = 7_000)
        for (e in m.extracts) for (y in e.y.toInt() until (e.y + e.h).toInt()) for (x in e.x.toInt() until (e.x + e.w).toInt()) {
            if (!m[x, y].walk || m[x, y] == Tile.BUSH) m[x, y] = Tile.DIRT
        }

        // ── Spawns and AI routes ──────────────────────────────────────────
        m.playerSpawns += listOf(3f to 20f, 3f to 40f, 30f to 76f, 106f to 18f, 106f to 76f, 70f to 76f)
        m.pmcSpawns += listOf(3f to 30f, 106f to 34f, 60f to 3f, 24f to 76f, 80f to 76f)
        m.scavRoutes += listOf(
            listOf(20f to 11f, 28f to 11f, 26.5f to 7f, 20f to 11f),                      // gas station
            listOf(10f to 28f, 30f to 28f, 34f to 33f, 10f to 38f),                       // dorm A
            listOf(12f to 50f, 30f to 50f, 33f to 57f, 12f to 57f),                       // dorm B
            listOf(42f to 56f, 37f to 64f, 26f to 66f, 37f to 74f),                       // sheds
            listOf(66f to 30f, 79f to 26f, 73f to 37f, 60f to 37f),                       // warehouse 1
            listOf(90f to 32f, 96f to 26f, 91f to 37f, 86f to 30f),                       // warehouse 2
            listOf(68f to 38f, 87f to 44f, 102f to 48f, 85f to 54f, 68f to 52f),          // container yard
            listOf(94f to 61f, 86f to 70f, 104f to 70f),                                  // power station
            listOf(57f to 13f, 70f to 13f, 84f to 13f, 70f to 18f),                       // road east
        )
        // Make every waypoint walkable.
        for (i in m.scavRoutes.indices) m.scavRoutes[i] = m.scavRoutes[i].map { m.nearestWalkable(it.first, it.second) }
        m.playerSpawns.replaceAll { m.nearestWalkable(it.first, it.second) }
        m.pmcSpawns.replaceAll { m.nearestWalkable(it.first, it.second) }
        return m
    }

    /** A dorm block: corridor down the middle, [rooms] rooms on each side, one locked rich room. */
    private fun dorm(
        m: GameMap,
        building: (Int, Int, Int, Int, Tile, Tile) -> Unit,
        door: (Int, Int, String?) -> Unit,
        x0: Int, y0: Int, rooms: Int, lockedRoom: Int, lockId: String, name: String,
    ) {
        val roomW = 5
        val x1 = x0 + rooms * roomW
        val y1 = y0 + 13
        building(x0, y0, x1, y1, Tile.WOOD_FLOOR, Tile.WALL)
        val cy0 = y0 + 6; val cy1 = y0 + 7 // corridor rows
        for (x in x0..x1) { m[x, cy0 - 1] = Tile.WALL; m[x, cy1 + 1] = Tile.WALL }
        for (y in cy0..cy1) for (x in x0 + 1 until x1) m[x, y] = Tile.CONCRETE
        // End doors of the corridor.
        door(x0, cy0, null); door(x1, cy1, null)
        for (i in 0 until rooms) {
            val rx = x0 + i * roomW
            if (i > 0) { for (y in y0 + 1 until cy0 - 1) m[rx, y] = Tile.WALL; for (y in cy1 + 2 until y1) m[rx, y] = Tile.WALL }
            val dx = rx + 2
            val northLocked = i == lockedRoom
            door(dx, cy0 - 1, if (northLocked) lockId else null)
            door(dx + 1, cy1 + 1, null)
            // Outer windows on every other room.
            if (i % 2 == 0) { m[rx + 2, y0] = Tile.WINDOW; m[rx + 3, y1] = Tile.WINDOW }
            val north = if (northLocked) ContainerSpot(rx + 3.5f, y0 + 2.5f, ContainerKind.SAFE, rich = true)
            else ContainerSpot(rx + 1.5f, y0 + 1.5f, listOf(ContainerKind.JACKET, ContainerKind.DUFFLE, ContainerKind.PC, ContainerKind.LOOSE)[(i + y0) % 4], 0.8f)
            m.containers += north
            if (northLocked) m.containers += ContainerSpot(rx + 1.5f, y0 + 1.5f, ContainerKind.WEAPON_BOX, rich = true)
            m.containers += ContainerSpot(rx + 3.5f, y1 - 1.5f, listOf(ContainerKind.LOOSE, ContainerKind.JACKET, ContainerKind.MED_CASE, ContainerKind.FILE_CABINET)[(i + 1) % 4], 0.75f)
        }
        m.areas += Area(name, x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }
}
