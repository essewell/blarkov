package com.blarkov.game.ui

import com.blarkov.game.core.Catalog
import com.blarkov.game.core.Category
import com.blarkov.game.core.FireMode
import com.blarkov.game.core.Hideout
import com.blarkov.game.core.ItemDef
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Station
import com.blarkov.game.core.Tasks
import com.blarkov.game.core.Words
import java.util.Locale

/** One plain word for what an item is, for the sheet's subtitle. */
fun itemKind(d: ItemDef): String = when (d.category) {
    Category.WEAPON -> if (d.h <= 1 && d.w <= 2) "Sidearm" else if (d.weapon?.pump == true) "Shotgun" else "Long gun"
    Category.AMMO -> "Ammunition"
    Category.ARMOR -> "Body armor"
    Category.HELMET -> "Headgear"
    Category.RIG -> "Chest rig"
    Category.BACKPACK -> "Bag"
    Category.MEDS -> "Medical"
    Category.KEY -> "Key"
    Category.VALUABLE -> "Valuable"
    Category.BARTER -> "Salvage"
    Category.FOOD -> "Food and drink"
    Category.MONEY -> "Cash"
}

/** What the item does, in short sentences a thumb-sized sheet can hold. Derived from the real numbers, never invented. */
fun itemEffects(s: ItemStack): List<String> {
    val d = s.def
    val out = ArrayList<String>()
    d.weapon?.let { w ->
        out += "Fires ${w.caliber.label}, ${w.magSize} rounds a magazine."
        out += "${w.rpm} rounds a minute, " + w.modes.joinToString(" or ") { if (it == FireMode.AUTO) "automatic" else "single shot" } + "."
        out += "Heard about ${w.loudness.toInt()} m away. Reloads in ${"%.1f".format(Locale.ROOT, w.reloadSec)} s."
        if (s.magAmmo != null) out += "Loaded: ${s.magCount} x ${s.magAmmo?.name}."
    }
    d.ammo?.let { a ->
        // A shell is its pellets: what the gun that fires it throws, not one hit of 28.
        val pellets = Catalog.all.mapNotNull { it.weapon }.filter { it.caliber == a.caliber }.maxOfOrNull { it.pellets } ?: 1
        out += if (pellets > 1) "${a.caliber.label} round. $pellets pellets, ${a.damage.toInt()} damage each." else "${a.caliber.label} round. ${a.damage.toInt()} damage."
        out += "Goes through armor up to class ${(a.penetration / 10f).toInt()} while the armor is fresh."
    }
    d.armor?.let { a ->
        val slow = (a.speedPenalty * 100).toInt()
        out += "Armor class ${a.armorClass}." + if (slow > 0) " Slows you by $slow%." else ""
        out += if (d.category == Category.HELMET) "Covers the head." else "Covers chest and stomach."
        out += "Condition ${s.durability.toInt()} of ${a.maxDurability.toInt()}. It wears with every hit."
    }
    d.grid?.let { g -> out += "Holds ${g.w} by ${g.h} cells of kit." }
    d.med?.let { m ->
        if (m.healPool > 0) out += "Restores up to ${m.healPool} health, spread over the worst wounds."
        if (m.stopsBleed) out += "Stops bleeding."
        if (m.restoresLimb > 0f) out += "Brings one dead limb back to ${(m.restoresLimb * 100).toInt()}%."
        if (m.staminaBack > 0) out += "Gives back ${m.staminaBack} stamina."
        if (m.fixesBlacked) out += "Mends a limb that has gone dead."
        out += "Takes ${"%.1f".format(Locale.ROOT, m.useSec)} s to use, and you cannot fire."
    }
    if (d.category == Category.KEY) out += "Opens one locked door. Worth more if you are the one carrying it out."
    if (out.isEmpty()) {
        when (d.category) {
            Category.MONEY -> out += "Pays for Eelman's Punt out there. What you bring home goes to your balance."
            Category.FOOD -> out += "The stove makes a meal of it before a raid. Traders buy it too."
            else -> {
                val stations = Station.values().filter { d in Hideout.materials(it) }.map { "the ${it.title.lowercase()}" }
                if (stations.isNotEmpty()) out += "Goes into building ${stations.joinToString(" and ")}."
                if (Tasks.wants(d)) out += "One of the traders will ask for it."
                out += "Does nothing in a fight, but traders pay for it."
            }
        }
    }
    return out
}

fun itemWorth(s: ItemStack): String = Words.marks(s.totalValue())

fun itemWeight(s: ItemStack): String = "%.1f kg".format(Locale.ROOT, s.def.weight * s.count)
