package com.blarkov.game.render

import com.blarkov.game.core.Actor
import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.Faction
import com.blarkov.game.core.Gait
import com.blarkov.game.core.Mood
import com.blarkov.game.core.Tile
import com.blarkov.game.core.Tuning
import com.blarkov.game.core.World
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.random.Random

/** The parts of the renderer that need no GL. The shop is the Chandlery: roof at x 15..30, y 3..10, front door on its south side. */
class RenderTest {
    private val map = Brackwater.build()

    private val json = """{"version":1,"pages":[{"albedo":"p0_a.webp","surface":"p0_s.webp","w":100,"h":50}],
        "sprites":{"a#00":{"page":0,"x":10,"y":5,"w":64,"h":32,"px":32,"py":16,"ppt":128,"height":1.5,"anchors":{"muzzle":[0.4,-0.1]}},
                   "a#01":{"page":0,"x":10,"y":5,"w":64,"h":32,"px":32,"py":16,"ppt":128,"height":1.5,"anchors":{}}},
        "anims":{"a":{"frames":["a#00","a#01"],"fps":10,"loop":true}}}"""

    @Test fun atlasReadsSpritesInTiles() {
        val s = Atlas(json) { error(it) }.sprite("a#00")
        assertEquals(-0.25f, s.x0, 1e-5f); assertEquals(0.125f, s.y1, 1e-5f)
        assertEquals(0.1f, s.u0, 1e-5f); assertEquals(0.74f, s.v1, 1e-5f)
        assertEquals(0.4f, requireNotNull(s.anchor("muzzle"))[0], 1e-5f)
    }

    @Test fun missingSpriteIsReportedOnceAndDrawnAsMarker() {
        val said = ArrayList<String>()
        val atlas = Atlas(json) { said += it }
        assertEquals(-1, atlas.sprite("wpn/none").page)
        assertSame(atlas.sprite("wpn/none"), atlas.anim("wpn/none").at(0.3f))
        assertEquals(1, said.size); assertTrue("wpn/none" in said[0])
    }

    @Test fun animationsWrapOrHold() {
        assertEquals(listOf(0, 1, 3, 0, 3), listOf(0f, 0.25f, 0.99f, 1f, -0.1f).map { frameIndex(it, 4, true) })
        assertEquals(listOf(0, 3, 3), listOf(-1f, 1f, 9f).map { frameIndex(it, 4, false) })
    }

    @Test fun raysStopAtWallsAndNoteThinThings() {
        val g = RayGrid(map)
        // From the middle of the shop to its north wall, the tile y = 3.
        assertEquals(2.5f, g.cast(20.5f, 6.5f, 0f, -1f, 40f, 0f, false), 1e-4f)
        assertEquals(3.1f, g.cast(20.5f, 6.5f, 0f, -1f, 40f, 0.6f, false), 1e-4f)
        assertEquals(2f, g.cast(20.5f, 6.5f, 0f, -1f, 2f, 0.6f, false), 1e-4f)
        assertFalse(g.sees(20.5f, 6.5f, 20.5f, 1.5f))
        val tree = map.tiles.indices.first { i ->
            map.tiles[i] == com.blarkov.game.core.Tile.TREE && i % map.w > 3 && (1..3).all { map.tiles[i - it] == com.blarkov.game.core.Tile.GRASS }
        }
        val x = tree % map.w + 0.5f; val y = tree / map.w + 0.5f
        val far = g.cast(x - 3f, y, 1f, 0f, 3.9f, 0f, false)
        assertEquals("a tree does not stop sight", 3.9f, far, 1e-4f)
        assertTrue("but it is noted", g.thin in 3f..3.5f)
    }

    @Test fun aClosedDoorStopsRaysAndAnOpenOneDoesNot() {
        val g = RayGrid(map)
        val d = map.doors.values.first { it.x in 15..29 && it.y == 9 }
        d.open = false; g.refresh()
        assertFalse(g.sees(d.x + 0.5f, 8f, d.x + 0.5f, 11.5f))
        d.open = true; g.refresh()
        assertTrue(g.sees(d.x + 0.5f, 8f, d.x + 0.5f, 11.5f))
    }

    @Test fun mapFieldKnowsWallsAndRoofs() {
        val f = MapField(map)
        fun at(x: Float, y: Float, c: Int) = f.texture[((y * MapField.PX).toInt() * f.texW + (x * MapField.PX).toInt()) * 4 + c].toInt() and 255
        assertEquals("the wall is 3 tiles high", 96, at(20.5f, 3.5f, 0))
        assertEquals("the floor is flat", 0, at(20.5f, 6.5f, 0))
        assertTrue("the room has a roof", at(20.5f, 6.5f, 1) > 200)
        assertEquals("the yard has none", 0, at(20.5f, 14.5f, 1))
    }

    @Test fun waterFollowsTheTilesButNotTheirGrid() {
        val f = MapField(map)
        fun water(x: Float, y: Float) = f.texture[((y * MapField.PX).toInt() * f.texW + (x * MapField.PX).toInt()) * 4 + 3].toInt() and 255
        fun wet(x: Int, y: Int, r: Int) = (-r..r).all { dy -> (-r..r).all { dx -> map[x + dx, y + dy] == Tile.WATER } }
        fun dry(x: Int, y: Int, r: Int) = (-r..r).all { dy -> (-r..r).all { dx -> map[x + dx, y + dy] != Tile.WATER } }
        val inside = (3 until map.w - 3).flatMap { x -> (3 until map.h - 3).map { y -> x to y } }
        val deep = inside.first { (x, y) -> wet(x, y, 2) }
        val far = inside.first { (x, y) -> dry(x, y, 3) }
        assertTrue("the middle of a pond is water", water(deep.first + 0.5f, deep.second + 0.5f) > 220)
        assertEquals("far from water there is none", 0, water(far.first + 0.5f, far.second + 0.5f))
        val ditch = inside.first { (x, y) -> map[x, y] == Tile.WATER && map[x - 1, y] == Tile.WATER && map[x + 1, y] == Tile.WATER && dry(x, y - 2, 0) && dry(x, y + 2, 0) && dry(x, y - 1, 0) && dry(x, y + 1, 0) }
        assertTrue("a one tile ditch still holds water", water(ditch.first + 0.5f, ditch.second + 0.5f) > 150)
    }

    @Test fun cameraLeadsTheAimAndSettles() {
        val c = Camera()
        repeat(300) { c.update(20f, 20f, 0f, aiming = true, sprinting = false, shake = 1f, dt = 1f / 60f) }
        assertTrue(c.x > 20.5f); assertEquals(20f, c.y, 0.05f)
        val tiles = c.tiles
        repeat(300) { c.update(20f, 20f, 0f, aiming = false, sprinting = true, shake = 1f, dt = 1f / 60f) }
        assertTrue("sprinting looks wider than aiming", c.tiles > tiles + 2f)
    }

    @Test fun shakeSettingAtZeroKeepsTheCameraStill() {
        val still = Camera(); val shaken = Camera()
        shaken.addTrauma(1f)
        var most = 0f
        repeat(20) {
            still.update(20f, 20f, 0f, false, false, 0f, 1f / 60f); shaken.update(20f, 20f, 0f, false, false, 0f, 1f / 60f)
            most = maxOf(most, hypotF(still.x - shaken.x, still.y - shaken.y))
        }
        assertEquals(0f, most, 1e-4f)
    }

    @Test fun anglesTakeTheShortWay() {
        val pi = PI.toFloat()
        assertEquals(pi, kotlin.math.abs(wrapAngle(lerpAngle(pi - 0.1f, -pi + 0.1f, 0.5f))), 1e-4f)
    }

    @Test fun poolsReuseTheOldest() {
        val p = Pool(3, 2)
        val first = p.take()
        p.data[first] = 7f
        repeat(2) { p.take() }
        assertEquals(first, p.take()); assertEquals(0f, p.data[first], 0f)
        var n = 0; p.each { n++ }
        assertEquals(3, n)
    }

    @Test fun legsTurnOneCycleForTwoSteps() {
        val a = Actor(0, "You", Faction.PLAYER, 37.5f, 20.5f)
        val w = World(map, Random(1)).also { it.player = a; it.addActor(a) }
        val v = ActorView(a); val grid = RayGrid(map); val fx = Effects(grid)
        a.moveX = 1f
        var cycles = 0f; var from = a.x
        repeat(120) {
            val before = v.stride
            v.remember(); w.update(1f / 60f); v.step(w, grid, fx, RaidScene.sightRange(Mood.LOW_TIDE), 1f / 60f)
            if (it == 0) from = a.x else cycles += Math.floorMod(((v.stride - before) * 1000f).toInt(), 1000) / 1000f
        }
        assertEquals((a.x - from) / (2f * Tuning.STRIDE_WALK), cycles, 0.15f)
        assertEquals(2f * Tuning.STRIDE_SPRINT, ActorView.cycleLength(Gait.SPRINT), 1e-5f)
        v.frame(1f)
        assertEquals(a.x, v.x, 1e-4f)
    }

    @Test fun aBodyDoesNotLieAcrossAWall() {
        // Just south of the Chandlery front wall (tile y = 9, solid brick at x = 18; x = 17 is a window, which sight sees through), facing it.
        val a = Actor(3, "Stas", Faction.SCAV, 18.5f, 10.3f).also { it.aim = -PI.toFloat() / 2f; it.alive = false }
        val w = World(map, Random(1)).also { val p = Actor(0, "You", Faction.PLAYER, 20.5f, 14.5f); it.player = p; it.addActor(p); it.addActor(a) }
        val grid = RayGrid(map); val v = ActorView(a)
        v.step(w, grid, Effects(grid), 40f, 1f / 60f)
        assertEquals("1.12 tiles free toward the wall", 11.12f, a.y + v.fallY, 0.15f)
    }

    @Test fun roundPropsRaiseAnEllipseNotTheWholeSquare() {
        // The corner of a 2x2 cable spool is outside its round; the same corner of a crate is under it.
        assertFalse(MapField.underProp("cable_spool", 2f, 2f, 0.85f, 0.85f))
        assertTrue(MapField.underProp("cable_spool", 2f, 2f, 0.5f, 0.5f))
        assertTrue(MapField.underProp("crate", 2f, 2f, 0.85f, 0.85f))
        // A telegraph pole stands in a tile but fills a fifth of it.
        assertTrue(MapField.underProp("telegraph_pole", 1f, 1f, 0.1f, 0.1f))
        assertFalse(MapField.underProp("telegraph_pole", 1f, 1f, 0.3f, 0f))
    }
}
