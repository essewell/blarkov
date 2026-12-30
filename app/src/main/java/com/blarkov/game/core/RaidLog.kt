package com.blarkov.game.core

/** One kill by the player, kept for tasks and the result screen. [area] is where the victim fell, [distance] in tiles. */
data class KillRecord(
    val name: String, val faction: Faction, val weaponId: String, val area: String?, val distance: Float, val part: Part,
)

/** A bullet that hit the player: who, with what, from how far. For the balance report and the death screen's story. */
data class HitRecord(val time: Float, val shooterId: Int, val faction: Faction, val weaponId: String, val distance: Float, val damage: Float, val lethal: Boolean)

/** The first shot of a burst of fire a bot aimed at the player, after at least a few quiet seconds. */
data class EngagementRecord(val time: Float, val shooterId: Int)

/** A bot's bark, kept so the balance report can tell whether a hit was announced. */
data class BarkRecord(val time: Float, val actorId: Int, val kind: BarkKind, val playerDistance: Float = 0f)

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

    val hitsOnPlayer = ArrayList<HitRecord>()
    val barks = ArrayList<BarkRecord>()
    val engagements = ArrayList<EngagementRecord>()

    fun noteSearched(boxId: Int, area: String?) {
        if (searchedIds.add(boxId)) searchedByArea.merge(area ?: "", 1, Int::plus)
    }

    fun killsOf(f: Faction) = kills.count { it.faction == f }
}
