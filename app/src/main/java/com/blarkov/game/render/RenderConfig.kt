package com.blarkov.game.render

import android.content.Context

/** Player and debug settings the renderer reads. Written from the UI thread, read once per frame on the game thread. */
object RenderConfig {
    /** Internal resolution as a share of the screen. The display hardware scales the result. */
    @Volatile var renderScale = 1f
    /** Camera shake strength, 0 (off) to 1. */
    @Volatile var shake = 1f
    /** Writes pass timings to logcat tag `BlarkovPerf`. */
    @Volatile var perf = false
    /** Debug: ground chunks that were never baked are drawn as plain silt instead of a checkerboard, so weather and water can be judged anywhere. */
    @Volatile var fillMissing = false

    /** Lets the renderer draw at 0.7 to 1.0 of the screen when frames run long. Off on the emulator unless asked for, because there every frame runs long. */
    @Volatile var dynamicResolution = true

    /** Debug (`--ef dynscale 0.7`): draw at this share of the screen always, to look at what the lowest scale looks like. 0 is off. */
    @Volatile var forcedScale = 0f

    /** Debug (`--ez baseline true`): the work that is kept or skipped when nothing changed is done every frame, to measure what that saves. */
    @Volatile var baseline = false

    const val SETTINGS = "blarkov_settings"
    const val SHAKE_KEY = "shake"

    /** Reads the reduced-shake setting. The settings screen may have stored it as a float, a whole number, text, or an on/off switch; anything else leaves full shake. */
    fun shakeFrom(raw: Any?): Float = when (raw) {
        is Number -> raw.toFloat()
        is String -> raw.trim().toFloatOrNull() ?: 1f
        is Boolean -> if (raw) 1f else 0f
        else -> 1f
    }.let { if (it.isNaN()) 1f else it.coerceIn(0f, 1f) }

    fun loadShake(context: Context) { shake = shakeFrom(context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).all[SHAKE_KEY]) }
}
