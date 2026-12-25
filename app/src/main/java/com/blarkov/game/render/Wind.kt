package com.blarkov.game.render

import com.blarkov.game.core.Mood
import com.blarkov.game.core.Weather
import kotlin.math.sin

/** One wind for the whole raid: a steady push from the west-north-west with gusts that come and go. Pure. */
object Wind {
    const val DIR_X = 0.894f
    const val DIR_Y = 0.447f

    /** How hard it blows, 0 to 1, by weather. */
    fun strength(m: Mood): Float = when (m.weather) {
        Weather.HAZE -> 0.55f
        Weather.RAIN -> 0.95f
        Weather.FRET -> 0.18f
        Weather.DUSK -> 0.45f
        Weather.NIGHT -> 0.4f
    }

    /** 0 to 1, slow and never quite repeating: three sines that do not line up. */
    fun gust(t: Float): Float = (0.5f + 0.5f * (sin(t * 0.31f) * 0.5f + sin(t * 0.113f + 1.7f) * 0.3f + sin(t * 0.71f + 0.4f) * 0.2f)).coerceIn(0f, 1f)
}
