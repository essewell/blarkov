package com.blarkov.game.raid

import com.blarkov.game.core.RaidStatus
import kotlin.math.PI
import kotlin.math.roundToInt

/** What the raid HUD decides from [HudState], kept apart from the drawing so it can be tested. */
object HudRules {
    /** Keys never go under 48 dp whatever the HUD size says. */
    const val MIN_KEY_DP = 48f
    /** The tide line of stamina shows only while it is in use or has not filled again. */
    private const val STAMINA_FULL = 0.995f
    const val LAST_SECONDS = 180
    const val KEYS_FADE_AFTER_MS = 4000L
    const val COACH_MS = 6000L
    const val WEAPON_NAME_MS = 3000L
    /** Where a tile ends and the figure of the body begins: the middle 60% of the screen stays clear. */
    const val SIDE_FRACTION = 0.45f

    fun keyDp(base: Int, scale: Float): Float = (base * scale).coerceAtLeast(MIN_KEY_DP)

    /** The HUD exists only while the raid can be played: the picture is up, and nobody has died or got out yet. */
    fun live(h: HudState) = h.ready && h.status == RaidStatus.IN_PROGRESS

    fun staminaShown(h: HudState) = h.sprinting || h.breathless || h.stamina < STAMINA_FULL

    fun lastMinutes(h: HudState) = h.timeLeft in 1..LAST_SECONDS

    fun clock(seconds: Int): String = "%02d:%02d".format(seconds.coerceAtLeast(0) / 60, seconds.coerceAtLeast(0) % 60)

    /** The exit nearest to the player, or null with none. */
    fun nearestExit(exits: List<ExitMark>): ExitMark? = exits.minByOrNull { it.tiles }

    fun exitLine(e: ExitMark): String = "${e.name}, ${e.tiles.roundToInt()} m" + if (e.open) "" else ", ${e.note}"

    /** The one thing happening that takes time, in words, with how far along it is. Extraction wins, then healing, then reloading. */
    fun progress(h: HudState): List<Pair<String, Float>> = buildList {
        h.extractName?.let { add("Leaving by the $it" to h.extractFrac) }
        if (h.healFrac > 0f) add((if (h.bleeding) "Dressing the wound" else "Healing") to h.healFrac)
        if (h.reloadFrac > 0f) add("Reloading" to h.reloadFrac)
    }

    /** True when a magazine is at its last quarter, which is when Reload pulses once. */
    fun lowMagazine(h: HudState) = h.magSize > 0 && h.mag > 0 && h.mag * 4 <= h.magSize

    /** Smallest turn from [aim] to [bearing], radians in -PI..PI. */
    fun delta(bearing: Float, aim: Float): Float {
        var d = bearing - aim
        while (d > PI) d -= 2 * PI.toFloat()
        while (d < -PI) d += 2 * PI.toFloat()
        return d
    }

    /** Ticks drawn for a magazine: one per round up to [MAX_PIPS], then in proportion. */
    fun pips(mag: Int, magSize: Int): Pair<Int, Int> {
        if (magSize <= 0) return 0 to 0
        val n = magSize.coerceAtMost(MAX_PIPS)
        return n to (if (magSize <= MAX_PIPS) mag else (mag * n + magSize - 1) / magSize).coerceIn(0, n)
    }

    const val MAX_PIPS = 30
}
