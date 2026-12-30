package com.blarkov.game.render

import kotlin.math.floor
import kotlin.math.min

/**
 * How bright each lamp is right now, 0 to 1. A lamp does not jump when the power or the sky changes: it waits a moment of its
 * own, then eases, and one coming on stutters first, like a mantle catching. No GL, no allocation after construction.
 *
 * Without [dusk] each lamp starts at once as it is first asked to be. With [dusk] every lamp starts out and comes on over the first [DUSK_SPREAD_SEC] seconds, for moods in which the lamps are lit as the raid begins.
 */
class LampState(count: Int, private val dusk: Boolean) {
    val level = FloatArray(count) { if (dusk) 0f else 1f }
    private val wait = FloatArray(count) { if (dusk) 0.4f + hash(it) * DUSK_SPREAD_SEC else 0f }
    private val was = BooleanArray(count) { !dusk }
    private val fresh = BooleanArray(count) { true }

    /** Moves lamp [i] a step toward [wanted]. Returns what the picture should use: the level with the stutter in it. */
    fun update(i: Int, wanted: Boolean, dt: Float): Float {
        // Outside the dusk moods a lamp starts as it should be: lit lamps lit, the others out, with no going out in the first second.
        if (fresh[i]) { fresh[i] = false; if (!dusk) { was[i] = wanted; level[i] = if (wanted) 1f else 0f } }
        if (wanted != was[i]) { was[i] = wanted; wait[i] = hash(i + (if (wanted) 0 else 977)) * CHANGE_SPREAD_SEC }
        if (wait[i] > 0f) { wait[i] -= dt; return shown(i) }
        level[i] = if (wanted) min(1f, level[i] + dt / ON_SEC) else maxOf(0f, level[i] - dt / OFF_SEC)
        return shown(i)
    }

    /** A rising lamp catches and drops a few times before it holds. */
    fun shown(i: Int): Float {
        val l = level[i]
        if (l >= STUTTER_END || l <= 0f) return l
        val tick = floor(l * 22f) + i * 3f
        return if (hash(tick.toInt()) > 0.45f) l else l * 0.25f
    }

    companion object {
        const val DUSK_SPREAD_SEC = 6f
        const val CHANGE_SPREAD_SEC = 0.7f
        const val ON_SEC = 0.8f
        const val OFF_SEC = 0.3f
        private const val STUTTER_END = 0.6f

        /** A repeatable number in 0..1 for an integer. */
        fun hash(n: Int): Float { var h = n * -1640531535 + 0x1234567; h = h xor (h ushr 15); h *= -2048144789; h = h xor (h ushr 13); return (h and 0xffff) / 65536f }
    }
}

/** Places where the lamps are out for a while, such as when the sluice is opened. A few slots, reused. */
class Blackouts {
    private val x = FloatArray(SLOTS); private val y = FloatArray(SLOTS); private val r = FloatArray(SLOTS); private val until = FloatArray(SLOTS) { -1f }
    private var next = 0
    var clock = 0f
        private set

    fun advance(dt: Float) { clock += dt }

    /** The lamps within [radius] of the point go out for [sec] seconds. */
    fun add(px: Float, py: Float, radius: Float, sec: Float) {
        x[next] = px; y[next] = py; r[next] = radius; until[next] = clock + sec
        next = (next + 1) % SLOTS
    }

    fun isOut(px: Float, py: Float): Boolean {
        for (i in 0 until SLOTS) if (until[i] > clock && hypotF(px - x[i], py - y[i]) < r[i]) return true
        return false
    }

    private companion object { const val SLOTS = 4 }
}
