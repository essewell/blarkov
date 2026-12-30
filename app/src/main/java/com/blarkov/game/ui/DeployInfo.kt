package com.blarkov.game.ui

import com.blarkov.game.core.ExtractKind
import com.blarkov.game.core.Forecast
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Mood
import com.blarkov.game.core.Profile
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Words

/** One line of the tide table. [glyph] is a `glyph_<name>` drawable; [known] is false for what the radio cannot tell. */
data class TideRow(val glyph: String, val text: String, val known: Boolean = true)

/** What the deploy screen says, worked out from the profile and the forecast. No Compose in here. */
object DeployInfo {
    fun moodLine(m: Mood): String = when (m) {
        Mood.LOW_TIDE -> "Clear enough. You can be seen a long way."
        Mood.EBB_RAIN -> "Sounds carry less. Boots leave marks."
        Mood.FRET -> "You will hear them before you see them."
        Mood.LAST_LIGHT -> "The lamps are lit. Long shadows."
        Mood.DEAD_WATER -> "Dark. Whoever is in there has a torch."
    }

    fun moodGlyph(m: Mood): String = when (m) {
        Mood.LOW_TIDE -> "lowtide"; Mood.EBB_RAIN -> "rain"; Mood.FRET -> "fret"
        Mood.LAST_LIGHT -> "lastlight"; Mood.DEAD_WATER -> "deadwater"
    }

    /** The forecast as a tide table. What the radio is too weak to tell is still a row, so the player knows what is missing. */
    fun tideRows(p: Profile, map: GameMap, f: Forecast): List<TideRow> {
        val radio = p.hideout.radio(f)
        val rows = ArrayList<TideRow>()
        rows += radio.mood?.let { TideRow(moodGlyph(it), "${it.title}. ${moodLine(it)}") } ?: TideRow("radio", "Weather: no radio", known = false)
        for (e in map.extracts) {
            rows += when (e.kind) {
                ExtractKind.ALWAYS -> TideRow("exit", "${e.name}: open")
                ExtractKind.CHANCE -> when {
                    radio.openChanceExits == null -> TideRow("radio", "${e.name}: not known", known = false)
                    e.id in radio.openChanceExits -> TideRow("exit", "${e.name}: open")
                    else -> TideRow("shut", "${e.name}: shut")
                }
                ExtractKind.PAID -> TideRow("marks", "${e.name}: ${Words.marks(e.cost)}, carried in your bag")
                ExtractKind.POWER -> TideRow("wheel", "${e.name}: turn the wheel first")
            }
        }
        rows += when (radio.keeperOut) {
            null -> TideRow("radio", "The Lockkeeper: not known", known = false)
            true -> TideRow("warning", "The Lockkeeper is out.")
            false -> TideRow("done", "The Lockkeeper stays in.")
        }
        return rows
    }

    const val NO_WEAPON = "No weapon."
    /** From 40 kg you walk about a fifth slower, a sprint drains twice as fast and the breath comes back at half speed; you can still run. */
    const val OVERLOADED = "Overloaded: you slow down and tire fast."

    /** Things that make the raid harder, most serious first. They warn and never block. */
    fun warnings(p: Profile): List<String> {
        val e = p.loadout
        val out = ArrayList<String>()
        val guns = listOfNotNull(e[Slot.PRIMARY], e[Slot.HOLSTER])
        if (guns.isEmpty()) out += NO_WEAPON
        else for (g in guns) {
            val spec = g.def.weapon ?: continue
            if (g.magCount == 0 && e.countAmmo(spec.caliber) == 0) { out += "No rounds for the ${g.def.short}."; break }
        }
        if (e.findMed { it.stopsBleed } == null) out += "Nothing to stop bleeding."
        if (StashOps.load(e.totalWeight()) == StashOps.Load.OVERLOADED) out += OVERLOADED
        return out
    }

    fun kgText(kg: Float): String = "%.1f kg".format(java.util.Locale.ROOT, kg)

    /** "14.2 kg, moves freely" */
    fun loadText(kg: Float): String {
        val l = StashOps.load(kg)
        return if (l == StashOps.Load.FREE) "${kgText(kg)}, ${l.word}" else "${kgText(kg)}, ${l.word}"
    }

    /** What of the kit at risk was found in a raid, so the player knows a death takes the reward too. Null when none of it is. */
    fun findsLine(p: Profile): String? = StashOps.findsValue(p).takeIf { it > 0 }?.let { "${Words.marks(it)} of it is what you found. The stash keeps it safe." }

    fun lockboxLine(p: Profile): String =
        if (p.loadout.secure.isEmpty()) "Lockbox: nothing in it." else "In the lockbox ${Words.marks(p.loadout.secure.items.sumOf { it.stack.totalValue() })}. Comes home whatever happens."
}
