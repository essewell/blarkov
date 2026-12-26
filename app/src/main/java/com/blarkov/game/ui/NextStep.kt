package com.blarkov.game.ui

import com.blarkov.game.core.Category
import com.blarkov.game.core.Profile
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Station
import com.blarkov.game.core.Tasks
import com.blarkov.game.core.Traders

/**
 * The one line the cottage says about what to do next, worked out from the profile alone: a task to hand in, then a gun to take,
 * then something to build, then what the open task wants. Null when nothing needs saying, and always null with Hints off.
 */
object NextStep {
    fun line(p: Profile): String? = if (!p.hints) null else handIn(p) ?: noGun(p) ?: finds(p) ?: build(p) ?: task(p)

    private fun traderName(id: String) = Traders.ALL.first { it.id == id }.name

    private fun handIn(p: Profile): String? =
        Tasks.active(p).firstOrNull { Tasks.isMet(p, it) }?.let { "Hand in \"${it.title}\" to ${traderName(it.traderId)}." }

    /** The deploy screen lends a pistol to someone with no gun and no marks, so this speaks only where the player can act. */
    private fun noGun(p: Profile): String? {
        if (listOf(Slot.PRIMARY, Slot.HOLSTER).any { p.loadout[it] != null }) return null
        if (p.stash.items.any { it.stack.def.weapon != null }) return "You have no gun. Take one from the stash."
        val cheapest = Traders.GRAVIK.offers.filter { it.def.category == Category.WEAPON }.minOf { it.price }
        return if (p.roubles >= cheapest) "You have no gun. Gravik sells them." else null
    }

    /** Finds worth putting away stay on the player until he does it, and the next death takes them; small change is not nagged about. */
    private fun finds(p: Profile): String? =
        if (StashOps.findsOnYou(p).sumOf { it.totalValue() } >= FINDS_NAG_VALUE) StashOps.FINDS_STILL_ON_YOU else null

    private const val FINDS_NAG_VALUE = 3_000

    private fun build(p: Profile): String? =
        Station.values().firstOrNull { p.hideout.level(it) == 0 && Stations.canBuild(p, it) }?.let { "You can build the ${it.title.lowercase()} now." }

    private fun task(p: Profile): String? {
        for (def in Tasks.active(p)) {
            val i = def.objectives.indices.firstOrNull { Tasks.progress(p, def, it) < def.objectives[it].target } ?: continue
            val o = def.objectives[i]
            val count = if (o.target > 1) ", ${Tasks.progress(p, def, i)} of ${o.target}" else ""
            return "${traderName(def.traderId)}'s task: ${o.text}$count."
        }
        val giver = Traders.ALL.firstOrNull { Tasks.available(p, it.id).isNotEmpty() } ?: return null
        return "${giver.name} has work for you."
    }
}
