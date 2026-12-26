package com.blarkov.game.audio

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** How far and where a sound is: the numbers that go to the mixer. One tile is one metre. */
object Spatial {
    const val SPEED_OF_SOUND = 343f

    /** Full level out to [refM] tiles, then 6 dB less for every doubling. */
    fun distanceGain(d: Float, refM: Float): Float = if (d <= refM) 1f else refM / d

    /** Quiet things (steps, rustles) that must vanish at [maxM] rather than only thin out. */
    fun fadeOut(d: Float, refM: Float, maxM: Float): Float {
        if (d >= maxM) return 0f
        val g = distanceGain(d, refM)
        val edge = ((maxM - d) / (maxM * 0.35f)).coerceIn(0f, 1f)
        return g * edge * edge
    }

    /** Air takes the highs: about 17 kHz close by, 4 kHz at 80 tiles, 2 kHz at 300. */
    fun airCutoff(d: Float): Float = (17000f / (1f + d / 28f)).coerceIn(1500f, 17000f)

    /** Left/right from the offset of the source on screen. Within a tile or two of the listener it is centred. */
    fun pan(dx: Float, dy: Float): Float {
        val d = hypot(dx, dy)
        if (d < 0.01f) return 0f
        val wide = (d / 4f).coerceIn(0f, 1f)
        return (dx / d) * wide * 0.9f
    }

    fun delaySec(d: Float): Float = d / SPEED_OF_SOUND

    /** Cut-off after [walls] solid walls between listener and source. */
    fun wallCutoff(walls: Float): Float = (17000f * exp(-1.15f * walls * 2f)).coerceAtLeast(380f)

    /** Level lost to walls. */
    fun wallGain(walls: Float): Float = exp(-0.42f * walls)

    fun combineCutoff(a: Float, b: Float): Float {
        // two low-passes in series: the result is a bit lower than either
        val lo = min(a, b); val hi = max(a, b)
        return lo / hypot(1f, lo / hi)
    }

    fun dbToGain(db: Float): Float = Math.pow(10.0, db / 20.0).toFloat()
    fun gainToDb(g: Float): Float = 20f * kotlin.math.log10(max(g, 1e-6f))
    fun approxEq(a: Float, b: Float, eps: Float = 1e-4f) = abs(a - b) <= eps
}
