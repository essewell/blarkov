package com.blarkov.game.core

import kotlin.math.atan2
import kotlin.math.hypot

enum class RippleKind { STEP, SHOT, DOOR, BARK, BELL }

/** A faint pulse at the screen edge: [direction] radians from the player (+y south), [strength] 0..1, [age] seconds. */
data class Ripple(val direction: Float, val strength: Float, val kind: RippleKind, val age: Float)

/**
 * Turns the sounds the player cannot see into ripples at the screen edge. Feed it the events of one step with
 * [consume] (those from index `from` on), and age it every step with [advance].
 */
class RippleTracker {
    class Live(val direction: Float, var strength: Float, val kind: RippleKind, var age: Float)
    @PublishedApi internal val live = ArrayList<Live>()

    /** Draws without allocating: the renderer asks every frame. */
    inline fun each(block: (direction: Float, strength: Float, kind: RippleKind, age: Float) -> Unit) {
        for (i in live.indices) { val r = live[i]; block(r.direction, r.strength, r.kind, r.age) }
    }

    fun advance(dt: Float) {
        for (r in live) r.age += dt
        live.removeAll { it.age >= Tuning.RIPPLE_LIFE_SEC }
    }

    fun consume(w: World, from: Int) {
        val p = w.player
        if (!p.alive) return
        for (i in from until w.fx.size) when (val f = w.fx[i]) {
            is Fx.Shot -> if (!f.byPlayer) hear(w, f.x, f.y, f.loud * 2.5f, RippleKind.SHOT, 1f)
            is Fx.Footstep -> if (!f.byPlayer) hear(w, f.x, f.y, Tuning.RIPPLE_STEP_RADIUS, RippleKind.STEP, 0.4f)
            is Fx.DoorEvent -> if (!f.byPlayer) hear(w, f.x + 0.5f, f.y + 0.5f, Tuning.RIPPLE_DOOR_RADIUS, RippleKind.DOOR, 0.5f)
            is Fx.Bark -> if (f.actorId != p.id) hear(w, f.x, f.y, Tuning.RIPPLE_BARK_RADIUS, RippleKind.BARK, 0.7f)
            is Fx.Bell -> add(atan2(f.y - p.y, f.x - p.x), 1f, RippleKind.BELL)
            else -> {}
        }
    }

    /** Strongest first. */
    fun snapshot(): List<Ripple> = live.sortedByDescending { it.strength * (1f - it.age / Tuning.RIPPLE_LIFE_SEC) }
        .map { Ripple(it.direction, it.strength, it.kind, it.age) }

    private fun hear(w: World, x: Float, y: Float, radius: Float, kind: RippleKind, base: Float) {
        val p = w.player
        val d = hypot(x - p.x, y - p.y)
        if (d > radius) return
        // Close and in the open: the player sees it, and a ripple would only repeat the picture.
        if (d <= Tuning.RIPPLE_SIGHT_TILES && w.map.hasLos(p.x, p.y, x, y)) return
        add(atan2(y - p.y, x - p.x), base * (1f - 0.6f * d / radius), kind)
    }

    private fun add(direction: Float, strength: Float, kind: RippleKind) {
        val near = live.firstOrNull { it.kind == kind && it.age < MERGE_SEC && World.angleDiff(it.direction, direction) < MERGE_ANGLE }
        if (near != null) { near.strength = maxOf(near.strength, strength); return }
        if (live.size >= Tuning.RIPPLE_MAX) live.removeAt(0)
        live += Live(direction, strength, kind, 0f)
    }

    private companion object {
        const val MERGE_SEC = 0.2f
        const val MERGE_ANGLE = 0.25f
    }
}
