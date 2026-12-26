package com.blarkov.game.ui

import com.blarkov.game.core.Hideout
import com.blarkov.game.core.ItemDef
import com.blarkov.game.core.Profile
import com.blarkov.game.core.Station
import com.blarkov.game.core.Words

/** What the cottage's stations say about themselves, and what is still missing to build the next level. No Compose here. */
object Stations {
    /** At most this many places are named under a part you are short of. */
    const val FOUND_SHOWN = 3

    /** One line of the cost tray: "Bolts  2 of 4". [have] is what you hold, [need] what it takes; short when have < need. */
    data class CostRow(val label: String, val have: Long, val need: Long, val marks: Boolean, val def: com.blarkov.game.core.ItemDef? = null) {
        /** Where to look for a part you are short of: the box kinds, then the places that add it. Empty for marks. */
        val foundIn: String get() = def?.let { d -> com.blarkov.game.core.Spawner.foundIn(d).take(FOUND_SHOWN).joinToString(", ") }.orEmpty()
        val short get() = have < need
        val text get() = if (marks) marksText(need) else "$have of $need"
    }

    fun costRows(p: Profile, s: Station): List<CostRow> {
        val c = p.hideout.nextCost(s) ?: return emptyList()
        return listOf(CostRow("Marks", p.roubles, c.marks.toLong(), true)) +
            c.items.map { (d, n) -> CostRow(d.name, p.stash.count(d).toLong(), n.toLong(), false, d) }
    }

    fun canBuild(p: Profile, s: Station): Boolean = p.hideout.nextCost(s) != null && costRows(p, s).none { it.short }

    /** The words on the build key when it cannot be pressed: "Needs 1 more Fuel canister", "Needs 3 more: Box of bolts" or "Needs 1,200 mk more". */
    fun missing(p: Profile, s: Station): String? {
        if (p.hideout.nextCost(s) == null) return null
        val rows = costRows(p, s).filter { it.short }
        if (rows.isEmpty()) return null
        val first = rows.first()
        return if (first.marks) "Needs ${marksText(first.need - first.have)} more"
        else (first.need - first.have).let { n -> if (n == 1L) "Needs 1 more ${first.label}" else "Needs $n more: ${first.label}" }
    }

    fun buildLabel(p: Profile, s: Station): String = "Build, ${Words.marks(p.hideout.nextCost(s)?.marks ?: 0)}"

    private fun at(s: Station, level: Int) = Hideout().also { it.setLevel(s, level) }

    /** What the station does at [level] (0 is not built). */
    fun effect(s: Station, level: Int): String {
        val h = at(s, level)
        return when (s) {
            Station.SHELVES -> "Stash: ${h.stashRows} rows."
            Station.STRONGBOX -> "Lockbox: ${h.lockbox.w} by ${h.lockbox.h}."
            Station.BENCH -> if (level == 0) "Not built." else
                "Mending costs ${((h.repairRate ?: 0f) * 100).toInt()}% of the price of a new one." + if (h.canPackRounds) " Packs loose rounds." else ""
            Station.STOVE -> if (level == 0) "Cold." else "A meal gives +${h.mealStamina} stamina."
            Station.RADIO -> when (level) {
                0 -> "Silent."
                1 -> "Tells you the weather."
                2 -> "Weather, and which exits are open."
                else -> "Weather, exits, and whether the Lockkeeper walks."
            }
        }
    }

    fun now(s: Station, level: Int) = effect(s, level)
    fun next(s: Station, level: Int): String? = if (level >= Hideout.MAX_LEVEL) null else effect(s, level + 1)

    /** "Stove 2", "Build stove" or just "Stove": the brass tag at a station's foot. */
    fun tag(p: Profile, s: Station): String {
        val l = p.hideout.level(s)
        return if (l > 0) "${s.title} $l" else if (canBuild(p, s)) "Build ${s.title.lowercase()}" else s.title
    }

    fun item(d: ItemDef) = d.name
}
