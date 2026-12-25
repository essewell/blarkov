package com.blarkov.game.core

/** One kill by the player, kept for tasks and the result screen. [area] is where the victim fell, [distance] in tiles. */
data class KillRecord(
    val name: String, val faction: Faction, val weaponId: String, val area: String?, val distance: Float, val part: Part,
)

/**
 * Everything a raid did that progression cares about. [World] fills it in during the raid; [Profile.applyRaid] reads it
 * once, so nothing else has to watch the raid.
 */
class RaidLog {
    val kills = ArrayList<KillRecord>()
    /** Areas the player stood in, in order of first visit. */
    val areasVisited = LinkedHashSet<String>()
    /** Containers searched to the end, counted by area name (the ones outside any area under ""). */
    val searchedByArea = HashMap<String, Int>()
    private val searchedIds = HashSet<Int>()
    var wheelTurned = false
    /** The player killed a Wader who had dropped his gun: Mira gives nothing for this raid's tasks. */
    var goodwillLost = false
    /** Id of the exit used, or null if the raid did not end at one. */
    var exitId: String? = null
    /** Kilograms the player had on at the end. */
    var carriedKg = 0f

    fun noteSearched(boxId: Int, area: String?) {
        if (searchedIds.add(boxId)) searchedByArea.merge(area ?: "", 1, Int::plus)
    }

    fun killsOf(f: Faction) = kills.count { it.faction == f }
}
