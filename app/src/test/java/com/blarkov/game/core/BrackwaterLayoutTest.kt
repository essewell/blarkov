package com.blarkov.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/** Holds the layout of Brackwater to its rules: everything can be reached, nothing lies about where you can walk. */
class BrackwaterLayoutTest {
    private val map = Brackwater.build()
    private val locks = map.doors.values.mapNotNull { it.lockId }.toSet()
    private fun at(x: Float, y: Float) = floor(y).toInt() * map.w + floor(x).toInt()
    private fun name(i: Int) = "${i % map.w},${i / map.w} ${map.tiles[i]}"

    /** Tiles you can walk to from the first spawn, moving the way findPath does, holding the keys to [keys]. */
    private fun reach(keys: Set<String>): BooleanArray {
        fun pass(x: Int, y: Int) = map.inBounds(x, y) && map[x, y].walk && (map[x, y] != Tile.DOOR || map.door(x, y)!!.lockId.let { it == null || it in keys })
        val seen = BooleanArray(map.w * map.h); val queue = ArrayDeque<Int>()
        fun visit(i: Int) { if (!seen[i]) { seen[i] = true; queue += i } }
        visit(at(map.playerSpawns[0].first, map.playerSpawns[0].second))
        while (queue.isNotEmpty()) {
            val i = queue.removeFirst(); val x = i % map.w; val y = i / map.w
            for (dy in -1..1) for (dx in -1..1) if (pass(x + dx, y + dy) && pass(x + dx, y) && pass(x, y + dy)) visit((y + dy) * map.w + x + dx)
        }
        return seen
    }

    @Test fun everythingYouNeedCanBeReached() {
        val open = reach(emptySet()); val all = reach(locks)
        for (e in map.extracts) for (y in 0 until e.h.toInt()) for (x in 0 until e.w.toInt()) assertTrue("${e.name} ${e.x + x},${e.y + y}", open[at(e.x + x, e.y + y)])
        for (p in map.playerSpawns + map.pmcSpawns + map.scavRoutes.flatten().filter { it.first < 24 || it.first > 29 || it.second > 9 }) assertTrue("$p", open[at(p.first, p.second)])
        assertTrue("sluice wheel", open[at(map.powerSwitch.first, map.powerSwitch.second)])
        for (c in map.containers) assertTrue("${c.kind} ${c.x},${c.y}", all[at(c.x, c.y)])
        // Each key opens something the others do not.
        for (l in locks) assertTrue("$l guards nothing", map.containers.any { val i = at(it.x, it.y); !open[i] && reach(setOf(l))[i] })
    }

    @Test fun noWalkablePocketIsCutOff() {
        val all = reach(locks)
        val cut = map.tiles.indices.filter { map.tiles[it].walk && !all[it] }
        assertTrue("cut off: ${cut.map(::name)}", cut.isEmpty())
    }

    @Test fun theStrongroomHoldsTheBestBoxes() {
        val behind = reach(setOf("lock")); val open = reach(emptySet())
        assertEquals(setOf(ContainerKind.SAFE, ContainerKind.WEAPON_BOX), map.containers.filter { it.rich && behind[at(it.x, it.y)] && !open[at(it.x, it.y)] }.map { it.kind }.toSet())
        assertEquals("the 50 old boxes and the two in the strongroom", 52, map.containers.size)
    }

    @Test fun noSpawnSeesAnExit() {
        for ((sx, sy) in map.playerSpawns + map.pmcSpawns) for (e in map.extracts) for (y in 0 until e.h.toInt()) for (x in 0 until e.w.toInt())
            assertTrue("$sx,$sy sees ${e.name} at ${e.x + x},${e.y + y}", !map.hasLos(sx, sy, e.x + x + 0.5f, e.y + y + 0.5f))
    }

    /** Runs between cover are 6 to 12 tiles, so no open tile is much more than six from something to get behind. */
    @Test fun coverIsNeverFar() {
        val cover = map.tiles.indices.filter { map.tiles[it].stopsBullets || map.tiles[it] == Tile.BUSH }
        val bare = map.tiles.indices.filter { i -> map.tiles[i].walk && cover.none { hypot((it % map.w - i % map.w).toDouble(), (it / map.w - i / map.w).toDouble()) <= 6.5 } }
        assertTrue("too open: ${bare.map(::name)}", bare.isEmpty())
    }

    /** No straight view over dry land runs longer than a rifle fight should. Across the river is another matter. */
    @Test fun longViewsAreBroken() {
        val long = ArrayList<String>()
        fun scan(n: Int, label: String, tile: (Int) -> Tile) {
            var run = 0
            for (i in 0..n) if (i < n && !tile(i).stopsSight && tile(i) != Tile.WATER && tile(i) != Tile.BRIDGE) run++ else { if (run > 36) long += "$label ${i - run}..${i - 1}"; run = 0 }
        }
        for (y in 0 until map.h) scan(map.w, "row $y") { map[it, y] }
        for (x in 0 until map.w) scan(map.h, "column $x") { map[x, it] }
        assertTrue("$long", long.isEmpty())
    }

    @Test fun whatBlocksLooksLikeItAndWhatDoesNotIsFlat() {
        val covered = HashSet<Int>()
        for (p in map.props.filter { it.solid }) {
            val hw = (abs(cos(p.rot)) * p.w + abs(sin(p.rot)) * p.h) / 2; val hh = (abs(sin(p.rot)) * p.w + abs(cos(p.rot)) * p.h) / 2
            for (y in 0 until map.h) for (x in 0 until map.w) {
                if (abs(x + 0.5f - p.x) > hw - 0.3f || abs(y + 0.5f - p.y) > hh - 0.3f) continue
                assertTrue("${p.kind} stands on walkable $x,$y", !map[x, y].walk)
                covered += y * map.w + x
            }
        }
        val bare = map.tiles.indices.filter { (map.tiles[it] == Tile.CRATE || map.tiles[it] == Tile.CONTAINER || map.tiles[it] == Tile.FENCE) && it !in covered }
        assertTrue("blocks but has no prop: ${bare.map(::name)}", bare.isEmpty())
        for (p in map.props.filter { !it.solid && max(it.w, it.h) > 0.6f }) assertTrue("${p.kind} at ${p.x},${p.y} is too tall to walk over", p.height <= 0.5f)
    }

    @Test fun everyOutdoorLightHasALamp() {
        val lamps = map.props.filter { it.kind in setOf("lamp_post", "lantern", "brazier") }
        for (l in map.lights) if (!map.indoors(l.x, l.y)) assertTrue("light at ${l.x},${l.y}", lamps.any { dist(it.x, it.y, l.x, l.y) < 0.3f })
    }
}
