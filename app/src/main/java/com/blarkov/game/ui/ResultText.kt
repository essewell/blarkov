package com.blarkov.game.ui

import com.blarkov.game.core.Catalog
import com.blarkov.game.core.Equipment
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Leveling
import com.blarkov.game.core.Part
import com.blarkov.game.core.RaidStatus
import com.blarkov.game.core.Words
import com.blarkov.game.raid.KillerInfo
import com.blarkov.game.raid.RaidResult
import kotlin.math.PI
import kotlin.math.roundToInt

/** One line of what came home or was lost. A snapshot: the stacks themselves move on the moment the raid is applied to the profile. */
data class HomeItem(val id: String, val name: String, val count: Int, val kg: Float, val value: Int, val found: Boolean, val lockbox: Boolean)

/** Everything the results screen needs, gathered before the profile changes. */
class ResultData(
    val result: RaidResult,
    val home: List<HomeItem>,
    val lost: List<HomeItem>,
    val xpBefore: Int,
    val xpAfter: Int,
    /** What Gravik put back in the loadout after a lost first raid: the kit taken in, not what was carried at the end. */
    val rescued: List<HomeItem> = emptyList(),
) {
    val broughtOut get() = home.sumOf { it.value }
    val found get() = home.filter { it.found }.sumOf { it.value }
    /** What the marsh kept of a lost first raid: the things found in it, which Gravik could not know about. */
    val stayed get() = lost.filter { it.found }
}

/** Where the experience bar stood, as fractions of the level it is in. */
data class XpLine(val gain: Int, val levelBefore: Int, val levelAfter: Int, val fracBefore: Float, val fracAfter: Float)

/** The words of the results screen (docs/SCREENS.md 15), in one place so they can be checked without drawing anything. */
object ResultText {
    /** What the item is worth by itself: a rig or a gun does not count what is inside it twice. */
    private fun ownValue(s: ItemStack): Int = s.totalValue() - (s.grid?.items?.sumOf { it.stack.totalValue() } ?: 0)

    fun items(stacks: List<ItemStack>, lockbox: Collection<ItemStack> = emptyList()): List<HomeItem> = stacks.map { s ->
        HomeItem(s.def.id, s.def.name, s.count, s.def.weight * s.count, ownValue(s), s.foundInRaid, lockbox.any { it === s })
    }

    fun home(e: Equipment): List<HomeItem> = items(e.allStacks(), e.secure.items.map { it.stack })

    fun clock(seconds: Int): String = "%d:%02d".format(java.util.Locale.ROOT, seconds / 60, seconds % 60)

    /** Eight points of the compass; 0 is east and the angle turns toward the south, as the map's y runs down. */
    fun direction(angle: Float): String {
        val names = listOf("east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east")
        val turns = (angle / (2 * PI.toFloat()) * 8f).roundToInt()
        return names[((turns % 8) + 8) % 8]
    }

    fun killerLine(k: KillerInfo): String {
        if (k.weaponId.isEmpty() && k.distance <= 0.01f) return if (k.name == "Blood loss") "Bled out." else "${k.name}."
        val with = Catalog.find(k.weaponId)?.name?.let { " with the $it" } ?: ""
        val part = if (k.part.isEmpty()) "" else " ${k.part}."
        return "${k.name}$with, from the ${direction(k.angle)}, ${k.distance.roundToInt()} m.$part"
    }

    /** The exit or how it ended, under the stamp. */
    fun how(r: RaidResult): String = when (r.status) {
        RaidStatus.SURVIVED, RaidStatus.RUN_THROUGH -> (r.exitName?.let { "By the $it" } ?: "Out of Brackwater") + ", ${clock(r.seconds)}"
        RaidStatus.KIA -> r.killer?.let { killerLine(it) } ?: "Lost, ${clock(r.seconds)}"
        RaidStatus.MIA -> if (r.timedOut) "The water came in." else "You left it all behind."
        RaidStatus.IN_PROGRESS -> "Raid over."
    }

    fun lost(r: RaidResult) = r.status == RaidStatus.KIA || r.status == RaidStatus.MIA

    /** The label and figure pairs under the stamp. */
    fun rows(d: ResultData): List<Pair<String, String>> = buildList {
        if (lost(d.result)) {
            // Gravik fishes the kit out the first time: what he brought back and what the marsh kept are told apart.
            if (d.result.gearReturned) {
                add("Brought back" to Words.marks(d.rescued.sumOf { it.value }))
                add("Stayed in Brackwater" to Words.marks(d.stayed.sumOf { it.value }))
            } else add("Lost" to Words.marks(d.result.lostValue))
            add("Came home in the lockbox" to Words.marks(d.result.lockboxValue))
        } else {
            add("Brought out" to Words.marks(d.broughtOut))
            if (d.found > 0) add("Of that found" to Words.marks(d.found))
        }
    }

    fun xp(before: Int, after: Int): XpLine {
        val lb = Leveling.levelFor(before); val la = Leveling.levelFor(after)
        fun frac(xp: Int, level: Int): Float {
            val lo = if (level <= 1) 0 else Leveling.xpForNext(level - 1) ?: 0
            val hi = Leveling.xpForNext(level) ?: return 1f
            return ((xp - lo) / (hi - lo).toFloat()).coerceIn(0f, 1f)
        }
        // A level up shows the bar starting from empty in the new level.
        return XpLine(after - before, lb, la, if (la > lb) 0f else frac(before, lb), frac(after, la))
    }

    /** The one line on why a short raid pays less. */
    const val EARLY_NOTE = "You were out before the tide turned. You keep what you carry, but it pays less."
    const val FIRST_LOSS = Words.GEAR_RETURNED
    const val EMPTY_LOCKBOX = "The lockbox was empty."

    /** The part of the body for the figure, from the words the core puts on a hit. */
    fun part(label: String): Part? = Part.values().firstOrNull { it.label == label }
}
