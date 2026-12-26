package com.blarkov.game.raid

import com.blarkov.game.core.RaidStatus
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the raid HUD decides from [HudState], kept apart from the drawing so it can be tested. */
object HudRules {
    /** Keys never go under 48 dp whatever the HUD size says. */
    const val MIN_KEY_DP = 48f
    /** The tide line of stamina shows only while it is in use or has not filled again. */
    private const val STAMINA_FULL = 0.995f
    const val LAST_SECONDS = 180
    const val KEYS_FADE_AFTER_MS = 4000L
    /** A hit or a shot at you this long ago, or an enemy this close in clear sight, keeps the keys at full strength. */
    const val THREAT_MEMORY_SEC = 8f
    const val THREAT_SIGHT_TILES = 40f
    const val COACH_MS = 6000L
    const val WEAPON_NAME_MS = 3000L
    /** Where a tile ends and the figure of the body begins: the middle 60% of the screen stays clear. */
    const val SIDE_FRACTION = 0.45f

    /** Men further from the middle of the screen than this (in screen heights) are out of the picture and cover nothing. */
    const val SPOT_MAX_U = 2f
    const val SPOT_MAX_V = 0.7f
    /** What a key or the strip drops to while a man stands under it, so he can be seen through it. */
    const val UNDER_ALPHA = 0.3f

    /** The men of [HudState.hostiles] as pixel points on a screen [w] by [h]: u and v are in screen heights from the middle. */
    fun spotsOnScreen(hostiles: List<Pair<Float, Float>>, w: Float, h: Float): List<Pair<Float, Float>> =
        hostiles.map { (u, v) -> w / 2f + u * h to h / 2f + v * h }

    /** True when one of the [spots] lies within [pad] of the rectangle, a key or the strip. */
    fun under(left: Float, top: Float, right: Float, bottom: Float, pad: Float, spots: List<Pair<Float, Float>>): Boolean =
        spots.any { (x, y) -> x >= left - pad && x <= right + pad && y >= top - pad && y <= bottom + pad }

    fun keyDp(base: Int, scale: Float): Float = (base * scale).coerceAtLeast(MIN_KEY_DP)

    /** The HUD exists only while the raid can be played: the picture is up, and nobody has died or got out yet. */
    fun live(h: HudState) = h.ready && h.status == RaidStatus.IN_PROGRESS

    /** The keys sink only when nothing is going on: not while bleeding, hit, shot at or watched. */
    fun keysFade(idleMs: Long, h: HudState) = idleMs > KEYS_FADE_AFTER_MS && !h.threat && !h.bleeding

    fun staminaShown(h: HudState) = h.sprinting || h.breathless || h.stamina < STAMINA_FULL

    fun lastMinutes(h: HudState) = h.timeLeft in 1..LAST_SECONDS

    fun clock(seconds: Int): String = "%02d:%02d".format(java.util.Locale.ROOT, seconds.coerceAtLeast(0) / 60, seconds.coerceAtLeast(0) % 60)

    /** A shut exit is named only when it is this close: it is not the one he is walking to. */
    const val SHUT_NAMED_TILES = 12f

    /** The one the strip names: the nearest open exit, or a shut one only if it is within [SHUT_NAMED_TILES]; never one that wants money the bag does not hold. Null with none. */
    fun nearestExit(exits: List<ExitMark>): ExitMark? = exits.filter { it.payable && (it.open || it.tiles <= SHUT_NAMED_TILES) }.minByOrNull { it.tiles }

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

    /** One mark on the exit strip. [x] is its centre; [count] is how many exits it stands for (more than one only at an edge). */
    class StripMark(val exit: ExitMark, val x: Float, val atEdge: Boolean, val count: Int)

    /**
     * Where the exit marks go on a strip [width] wide with its middle at [cx]. The nearest exit is placed first, then open ones,
     * then shut ones; a mark that would sit within [gap] of a placed one is pushed along its own side until it is clear.
     * Exits outside the view, and those the strip has no room for, are one mark at the end of their side, with a count.
     */
    fun stripMarks(exits: List<ExitMark>, aim: Float, half: Float, cx: Float, span: Float, width: Float, gap: Float, edge: Float): List<StripMark> {
        val order = exits.sortedWith(compareBy<ExitMark> { it !== nearestExit(exits) }.thenBy { !it.open }.thenBy { it.tiles })
        // A side that holds back a mark needs its end free for the one that stands for them, so lay out again once it does.
        var left = false
        var right = false
        while (true) {
            val placed = ArrayList<StripMark>()
            val lo = edge + gap / 2f + if (left) gap else 0f
            val hi = width - edge - gap / 2f - if (right) gap else 0f
            val held = HashMap<Boolean, MutableList<ExitMark>>()
            for (e in order) {
                val d = delta(e.bearing, aim)
                val dir = if (d >= 0f) 1f else -1f
                var x = cx + (d / half) * span
                while (x in lo..hi && placed.any { abs(it.x - x) < gap }) x += dir * gap
                if (abs(d) <= half && x in lo..hi) placed += StripMark(e, x, false, 1) else held.getOrPut(d > 0) { ArrayList() } += e
            }
            if ((false in held && !left) || (true in held && !right)) {
                left = left || false in held
                right = right || true in held
                continue
            }
            for ((onRight, es) in held) {
                placed += StripMark(es.first(), if (onRight) width - edge - gap / 2f else edge + gap / 2f, true, es.size)
            }
            return placed
        }
    }
}
