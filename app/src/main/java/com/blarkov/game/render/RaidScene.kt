package com.blarkov.game.render

import com.blarkov.game.core.Door
import com.blarkov.game.core.Fx
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Mood
import com.blarkov.game.core.RippleTracker
import com.blarkov.game.core.Tuning
import com.blarkov.game.core.Tile
import com.blarkov.game.core.Weather
import com.blarkov.game.core.World
import kotlin.math.abs

/** The picture's own memory: camera, people, effects, doors in motion, roofs fading. Holds no GL objects, so it outlives a lost context. */
class RaidScene(val map: GameMap) {
    val field = MapField(map)
    val grid = RayGrid(map)
    val water = WaterField(map)
    val camera = Camera()
    val actors = ActorViews()
    val effects = Effects(grid, map::surfaceAt).also { it.setEaves(map) }
    val doors = map.doors.values.map { DoorView(it) }.toTypedArray()
    val roofShown = FloatArray(map.roofs.size) { 1f }
    /** Where each roof opens when it opens for someone other than the player; NaN when it opens over the player. */
    val roofHoleX = FloatArray(map.roofs.size) { Float.NaN }
    val roofHoleY = FloatArray(map.roofs.size) { Float.NaN }
    val blackouts = Blackouts()
    /** What the player hears and cannot see, as pulses at the screen edge. */
    val ripples = RippleTracker()
    private var lampState: LampState? = null

    /** Created on first use, because only then is the mood known. It lives here so a lost GL context does not turn the lamps off and on again. */
    fun lamps(mood: Mood): LampState = lampState ?: LampState(map.lights.size, mood.lampsOn).also { lampState = it }

    /** A door leaf turning on its hinge. The art is one tile long, hinge at the pivot, leaf toward +x. */
    inner class DoorView(val door: Door) {
        /** True when the wall runs east to west. */
        private val across = wall(door.x - 1, door.y) || wall(door.x + 1, door.y)
        val hingeX = if (across) door.x + HINGE_IN else door.x + 0.5f
        val hingeY = if (across) door.y + 0.5f else door.y + HINGE_IN
        private var side = 1f
        private var swing = if (door.open) 1f else 0f
        val angle get() = (if (across) 0f else PI_F / 2f) + side * swing * SWING_RAD

        fun step(w: World, dt: Float) {
            val to = if (door.open) 1f else 0f
            if (swing == to) return
            if (swing == 0f) awayFromNearest(w)
            swing = if (to > swing) minOf(to, swing + dt * SWING_RATE) else maxOf(to, swing - dt * SWING_RATE)
        }

        /** It swings away from whoever is nearest, normally the one who opened it. */
        private fun awayFromNearest(w: World) {
            var best = Float.MAX_VALUE
            for (i in 0 until w.actors.size) {
                val a = w.actors[i]
                val d = hypotF(a.x - door.x - 0.5f, a.y - door.y - 0.5f)
                if (d >= best) continue
                best = d
                side = if (across) (if (a.y < door.y + 0.5f) 1f else -1f) else (if (a.x < door.x + 0.5f) -1f else 1f)
            }
        }
    }

    private fun wall(x: Int, y: Int) = when (map[x, y]) { Tile.WALL, Tile.WALL_WOOD, Tile.WINDOW -> true; else -> false }

    /** The lamps within [radius] of the point go dark for [sec] seconds, each in its own moment, and come back the same way. */
    fun blackOut(x: Float, y: Float, radius: Float, sec: Float) = blackouts.add(x, y, radius, sec)

    fun beforeStep(w: World) = actors.remember(w)

    /** Call after every simulation step and before the events are cleared. */
    fun afterStep(w: World, dt: Float) {
        grid.refresh()
        blackouts.advance(dt)
        val far = sightRange(w.mood)
        for (i in 0 until w.actors.size) actors.of(w.actors[i]).step(w, grid, effects, far, dt)
        effects.consume(w, actors, camera, dt)
        ripples.advance(dt); ripples.consume(w, 0)
        for (i in 0 until w.fx.size) { val f = w.fx[i]; if (f is Fx.SluiceOpen) blackOut(f.x, f.y, Tuning.SLUICE_BLACKOUT_RADIUS, Tuning.SLUICE_BLACKOUT_SEC) }
        for (d in doors) d.step(w, dt)
        val p = w.player
        val under = map.indoors(p.x, p.y) || inDoorway(p.x, p.y)
        for (i in roofShown.indices) {
            val r = map.roofs[i]
            val mine = under && p.x > r.x - UNDER_EAVES && p.x < r.x + r.w + UNDER_EAVES && p.y > r.y - UNDER_EAVES && p.y < r.y + r.h + UNDER_EAVES
            val other = if (mine) null else seenInside(w, r)
            // Where the roof opens: over the player, or over the man who is seen inside. It stays where it was until the roof has closed again, and slides to the next man.
            if (mine) { roofHoleX[i] = Float.NaN; roofHoleY[i] = Float.NaN }
            else if (other != null) {
                if (roofHoleX[i].isNaN()) { roofHoleX[i] = other.x; roofHoleY[i] = other.y }
                else { val k = (dt * HOLE_SLIDE).coerceAtMost(1f); roofHoleX[i] += (other.x - roofHoleX[i]) * k; roofHoleY[i] += (other.y - roofHoleY[i]) * k }
            } else if (roofShown[i] >= 1f) { roofHoleX[i] = Float.NaN; roofHoleY[i] = Float.NaN }
            val inside = mine || other != null
            roofShown[i] = (roofShown[i] + (if (inside) -dt else dt) * ROOF_RATE).coerceIn(0f, 1f)
        }
    }

    /** A person the player can see, deep inside the roof: the roof lifts, so he is not drawn standing on it. Only the strip at the eaves is [WorldRenderer]'s covered-people case. */
    private fun seenInside(w: World, r: com.blarkov.game.core.Roof): com.blarkov.game.core.Actor? {
        // The living first. A man who has just died there keeps the roof open for a moment, so his fall is seen.
        for (pass in 0..1) for (i in 0 until w.actors.size) {
            val a = w.actors[i]
            if (a.isPlayer || a.alive != (pass == 0)) continue
            val v = actors.of(a)
            if (!a.alive && !(v.foundDead && v.deadFor in 0f..DEAD_HOLE_SEC)) continue
            if (v.seen > SEEN_INSIDE && deepInside(a.x, a.y, r.x.toFloat(), r.y.toFloat(), (r.x + r.w).toFloat(), (r.y + r.h).toFloat())) return a
        }
        return null
    }

    /** At an open door the roof already lifts, so you see the room before you step in. */
    private fun inDoorway(x: Float, y: Float): Boolean {
        for (d in doors) if (d.door.open && abs(d.door.x + 0.5f - x) < DOORWAY && abs(d.door.y + 0.5f - y) < DOORWAY) return true
        return false
    }

    /** [alpha] is how far real time is between the last two simulation steps. */
    fun frame(w: World, aiming: Boolean, alpha: Float, dt: Float) {
        for (i in 0 until w.actors.size) actors.of(w.actors[i]).frame(alpha)
        val p = actors.of(w.player)
        if (!w.player.alive) mourn(w) else camera.revive()
        camera.update(p.x, p.y, p.aim, aiming, w.player.speedNow > SPRINT_ZOOM_SPEED, RenderConfig.shake, dt)
    }

    /** Look toward the one who did it (the sim keeps the bearing and the distance); if nobody did, stay on the body. */
    private fun mourn(w: World) { val d = w.player; camera.mourn(d.killedFromAngle, d.killedDistance) }

    companion object {
        /** How far a person can be made out. Haze and dark do the rest. */
        fun sightRange(m: Mood) = when (m.weather) { Weather.FRET -> 12f; Weather.RAIN -> 30f; Weather.NIGHT -> 24f; Weather.HAZE, Weather.DUSK -> 40f }
        private const val HINGE_IN = 0.03f
        private const val SWING_RAD = 1.75f
        private const val SWING_RATE = 4.5f
        private const val UNDER_EAVES = 1.2f
        private const val SEEN_INSIDE = 0.5f
        /** How long the roof stays open over a man who died inside it, and how fast the hole slides to the next one. */
        private const val DEAD_HOLE_SEC = 2.5f
        private const val HOLE_SLIDE = 8f
        /** Past the wall line: a man fighting from a doorway is in the building, so the roof opens over him instead of him standing on it. The strip outside the walls under the eaves stays the covered-people case. */
        const val DEEP_IN = 0.2f
        fun deepInside(x: Float, y: Float, x0: Float, y0: Float, x1: Float, y1: Float) = x > x0 + DEEP_IN && x < x1 - DEEP_IN && y > y0 + DEEP_IN && y < y1 - DEEP_IN
        private const val DOORWAY = 1.3f
        private const val ROOF_RATE = 3.5f
        private const val SPRINT_ZOOM_SPEED = 3.6f
    }
}
