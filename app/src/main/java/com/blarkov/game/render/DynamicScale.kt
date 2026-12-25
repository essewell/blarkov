package com.blarkov.game.render

/**
 * Picks how much of the screen the picture is drawn at, between [min] and [max], from how long frames take. Pure, no GL.
 *
 * Down is quick: a window of [WINDOW] frames with [LATE_SHARE] of them late takes one [step] off. Up is slow and grows
 * more careful each time it was a mistake: after [calm] frames with none late it adds a step, and if frames are late
 * again within [BURNED] frames of that, the wait before the next try doubles (to [MAX_CALM]). Hitches (a chunk load, a pause,
 * the first frames) are longer than [HITCH_MS] and say nothing about the load, so they are skipped.
 */
class DynamicScale(val min: Float = 0.7f, val max: Float = 1f, private val step: Float = 0.05f, private val lateMs: Float = LATE_MS) {
    var scale = max
        private set
    private var calm = CALM
    private var window = 0
    private var late = 0
    private var quiet = 0
    private var sinceUp = NEVER
    private var warm = WARM_UP

    /** Forget what was measured, for a new size or after the raid waited. */
    fun restart() { window = 0; late = 0; quiet = 0; warm = WARM_UP }

    /** One frame took [ms] from the last swap to this one. Returns the scale to draw the next frame at. */
    fun frame(ms: Float): Float {
        if (warm > 0) { warm--; return scale }
        if (ms > HITCH_MS) { restart(); warm = 0; return scale }
        if (sinceUp < NEVER) sinceUp++
        val isLate = ms > lateMs
        if (isLate) quiet = 0 else quiet++
        window++; if (isLate) late++
        if (window >= WINDOW) {
            if (late >= WINDOW * LATE_SHARE && scale > min) {
                scale = (scale - step).coerceAtLeast(min).snap()
                if (sinceUp < BURNED) calm = (calm * 2).coerceAtMost(MAX_CALM)
                quiet = 0
            }
            window = 0; late = 0
        }
        if (quiet >= calm && scale < max) {
            scale = (scale + step).coerceAtMost(max).snap()
            sinceUp = 0; quiet = 0
        }
        return scale
    }

    /** Whole hundredths, so the same scale is the same number whichever way it was reached. */
    private fun Float.snap() = Math.round(this * 100f) / 100f

    companion object {
        /** A frame later than this missed its slot on a 60 Hz display (16.7 ms), with a little slack for the swap itself. */
        const val LATE_MS = 19.5f
        const val HITCH_MS = 250f
        const val WINDOW = 20
        const val LATE_SHARE = 0.3f
        const val CALM = 180
        const val MAX_CALM = 2400
        const val BURNED = 400
        const val WARM_UP = 45
        private const val NEVER = 1_000_000
    }
}
