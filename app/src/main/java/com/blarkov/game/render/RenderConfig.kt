package com.blarkov.game.render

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
}
