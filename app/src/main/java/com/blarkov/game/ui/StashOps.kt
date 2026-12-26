package com.blarkov.game.ui

import com.blarkov.game.core.Category
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Profile
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Tasks
import com.blarkov.game.core.Objective
import com.blarkov.game.core.Trader
import com.blarkov.game.core.Traders
import com.blarkov.game.core.Tuning
import com.blarkov.game.core.Grid
import com.blarkov.game.core.Words

/** Where an item can be dropped in the stash screen. Grid names are the ones [com.blarkov.game.core.Equipment.namedGrids] gives, plus [STASH]. */
sealed interface Drop {
    data class Cell(val grid: String, val x: Int, val y: Int) : Drop
    data class OnSlot(val slot: Slot) : Drop
}

/** What the loadout tray is called to the player. The save and the lookup key stay "Secure". */
fun gridTitle(name: String): String = if (name == "Secure") "Lockbox" else name

/**
 * Everything the stash and loadout screen does to the [Profile], in one place and with no Compose in it. Every move is
 * all-or-nothing: on a refusal nothing has moved, and the answer is the words to show.
 */
object StashOps {
    const val STASH = "Stash"
    const val STASH_FULL = "Stash is full."
    const val NO_ROOM = "No room."
    const val NO_ROOM_ON_YOU = "No room on you."
    const val WRONG_PLACE = "That does not go there."
    const val LOCKBOX_LOOSE = "The lockbox takes loose things only."
    /** A rig or pack with things in it goes nowhere but on you: nothing nests (core/Inventory.kt). */
    const val EMPTY_IT_FIRST = "Empty it first."

    fun gridOf(p: Profile, name: String): Grid? = if (name == STASH) p.stash else p.loadout.gridNamed(name)

    /** Tap: an item goes to where it belongs: stash to loadout, anything on you to the stash. */
    fun autoMove(p: Profile, s: ItemStack): String? = when {
        // Gear that has a slot and finds it taken swaps in: a better vest tapped in the stash is worn, not carried as dead weight.
        p.stash.contains(s) -> {
            val taken = p.loadout.slotFor(s)?.takeIf { p.loadout[it] != null }
            if (taken != null) drop(p, s, Drop.OnSlot(taken)) else if (p.stashToLoadout(s)) null else NO_ROOM_ON_YOU
        }
        p.loadout.allStacks().any { it === s } -> if (p.loadoutToStash(s)) null else if (s.grid?.isEmpty() == false) EMPTY_IT_FIRST else STASH_FULL
        else -> "That is not yours to move."
    }

    /** Takes [s] out of wherever it is, giving back a way to put it exactly there. Null if it is not on the player or in the stash. */
    private fun lift(p: Profile, s: ItemStack): (() -> Unit)? {
        if (p.stash.contains(s)) {
            val at = p.stash.items.first { it.stack === s }; val rot = s.rotated
            p.stash.remove(s)
            return { s.rotated = rot; p.stash.placeAt(s, at.x, at.y) }
        }
        return p.loadout.detach(s)
    }

    /**
     * Drop [s] on [to], turned if [rotated]. A slot that is taken swaps: the old item goes where [s] came from, or to the
     * stash. Same stackable things merge; what does not fit stays where it was.
     */
    fun drop(p: Profile, s: ItemStack, to: Drop, rotated: Boolean = s.rotated): String? {
        val wasRot = s.rotated
        val undo = lift(p, s) ?: return "That is not yours to move."
        val err = place(p, s, to, rotated, undo)
        if (err != null) { s.rotated = wasRot; undo() }
        return err
    }

    private fun place(p: Profile, s: ItemStack, to: Drop, rotated: Boolean, undo: () -> Unit): String? = when (to) {
        is Drop.OnSlot -> equip(p, s, to.slot)
        is Drop.Cell -> {
            val g = gridOf(p, to.grid)
            when {
                g == null -> WRONG_PLACE
                s.grid?.isEmpty() == false -> EMPTY_IT_FIRST
                to.grid == "Secure" && s.grid != null -> LOCKBOX_LOOSE
                else -> {
                    s.rotated = rotated
                    val into = g.items.firstOrNull { it.stack !== s && it.stack.def === s.def && it.stack.def.maxStack > 1 && it.stack.foundInRaid == s.foundInRaid && to.x in it.x until it.x + it.stack.w && to.y in it.y until it.y + it.stack.h }
                    if (into != null) merge(s, into.stack, undo)
                    else if (g.placeAt(s, to.x, to.y)) null
                    else NO_ROOM
                }
            }
        }
    }

    /** Pours [from] into [into] up to the stack limit. The rest goes back where it came from. */
    private fun merge(from: ItemStack, into: ItemStack, undo: () -> Unit): String? {
        val room = into.def.maxStack - into.count
        if (room <= 0) return NO_ROOM
        val n = minOf(room, from.count)
        into.count += n; from.count -= n
        if (from.count > 0) undo()
        return null
    }

    private fun equip(p: Profile, s: ItemStack, slot: Slot): String? {
        if (!p.loadout.accepts(slot, s)) return WRONG_PLACE
        val old = p.loadout.slots.remove(slot)
        p.loadout.slots[slot] = s
        if (old != null) {
            // Swap: the old one takes the freed place if that was in the stash or another slot, else the stash.
            if (!p.stash.tryAdd(old)) {
                p.loadout.slots.remove(slot); p.loadout.slots[slot] = old
                return if (old.grid?.isEmpty() == false) EMPTY_IT_FIRST else STASH_FULL
            }
        }
        return null
    }

    // ── What you found ────────────────────────────────────────────────────

    /** Things found in a raid that lie in the rig, pockets or pack: they go with you into the next raid, and the next death takes them. The lockbox keeps its own. */
    fun findsOnYou(p: Profile): List<ItemStack> =
        p.loadout.namedGrids().filter { it.first != "Secure" }.flatMap { (_, g) -> g.items.map { it.stack } }.filter { it.foundInRaid }

    /** What of the kit at risk was found in a raid, worn pieces and their contents included. */
    fun findsValue(p: Profile): Int {
        fun found(s: ItemStack): Int = if (s.foundInRaid) s.totalValue() else s.grid?.items.orEmpty().sumOf { found(it.stack) }
        return p.loadout.slots.values.sumOf { found(it) } + p.loadout.pockets.items.sumOf { found(it.stack) }
    }

    /** The word for the key and the line: what [findsOnYou] holds, said in marks. */
    const val FINDS_STILL_ON_YOU = "You still carry what you found. Put it in the stash."
    const val NOTHING_TO_PUT_AWAY = "Nothing you found is on you."

    /** Puts every find from the rig, pockets and pack in the stash. What the stash has no room for stays; bought and brought things never move. Returns the words to show. */
    fun putFindsAway(p: Profile): String {
        val finds = findsOnYou(p)
        if (finds.isEmpty()) return NOTHING_TO_PUT_AWAY
        var moved = 0
        // Big things first: a full stash then keeps the small ones out, not a rifle.
        for (s in finds.sortedByDescending { it.def.w * it.def.h }) if (p.loadoutToStash(s)) moved++
        val left = finds.size - moved
        return when {
            left == 0 -> "Put ${things(moved)} in the stash."
            moved == 0 -> STASH_FULL
            else -> "$STASH_FULL ${things(left)} stay${if (left == 1) "s" else ""} with you."
        }
    }

    private fun things(n: Int) = if (n == 1) "1 find" else "$n finds"

    fun throwAway(p: Profile, s: ItemStack): Boolean = p.stash.remove(s) || p.loadout.removeAnywhere(s)

    // ── Sorting and filtering ─────────────────────────────────────────────

    private val ORDER = listOf(
        Category.WEAPON, Category.AMMO, Category.ARMOR, Category.HELMET, Category.RIG, Category.BACKPACK,
        Category.MEDS, Category.FOOD, Category.KEY, Category.VALUABLE, Category.BARTER, Category.MONEY,
    )

    /** Packs the stash again, grouped by kind, big things first. Nothing is lost: if it would not all fit it stays as it was. */
    fun sort(p: Profile): Boolean {
        val before = p.stash.items.toList()
        if (before.size < 2) return true
        val sorted = before.map { it.stack }.sortedWith(
            compareBy<ItemStack>({ ORDER.indexOf(it.def.category) }, { it.def.ammo?.caliber?.ordinal ?: 0 }, { -(it.def.w * it.def.h) }, { it.def.name }, { -it.count }),
        )
        val undo = p.stash.snapshot()
        p.stash.clear()
        if (sorted.all { p.stash.add(it) == 0 }) return true
        // Adding also pours small stacks together, so the counts have to go back too, not only the places.
        undo()
        return false
    }

    enum class Filter(val word: String) {
        ALL("All"), GUNS("Guns"), AMMO("Rounds"), GEAR("Gear"), MEDS("Meds"), LOOT("Loot");

        fun matches(s: ItemStack): Boolean = when (this) {
            ALL -> true
            GUNS -> s.def.category == Category.WEAPON
            AMMO -> s.def.category == Category.AMMO
            GEAR -> s.def.category in setOf(Category.ARMOR, Category.HELMET, Category.RIG, Category.BACKPACK)
            MEDS -> s.def.category == Category.MEDS
            LOOT -> s.def.category in setOf(Category.VALUABLE, Category.BARTER, Category.KEY, Category.FOOD, Category.MONEY)
        }
    }

    // ── Weight ────────────────────────────────────────────────────────────

    enum class Load(val word: String) { FREE("moves freely"), HEAVY("Heavy"), OVERLOADED("Overloaded") }

    fun load(kg: Float): Load = when {
        kg >= Tuning.STAMINA_HEAVY_KG -> Load.OVERLOADED
        kg > Tuning.LOAD_FREE_KG -> Load.HEAVY
        else -> Load.FREE
    }

    // ── Comparing with what is worn ───────────────────────────────────────

    enum class Verdict(val mark: String) { BETTER("better"), WORSE("worse"), SAME("same") }

    /** One row of "this" against "yours": the numbers as words, and which way it goes. */
    data class CompareLine(val label: String, val other: String, val worn: String, val verdict: Verdict)

    /** What is worn in the slot [s] would go in, or null. */
    fun wornFor(p: Profile, s: ItemStack): ItemStack? = p.loadout.slotFor(s)?.let { p.loadout[it] }?.takeIf { it !== s }

    /** Compares [s] with [worn] for what matters in that kind of gear. Empty when they are not alike. */
    fun compare(s: ItemStack, worn: ItemStack): List<CompareLine> {
        fun line(label: String, a: Float, b: Float, fmt: (Float) -> String, higherIsBetter: Boolean = true): CompareLine {
            val v = when { a == b -> Verdict.SAME; (a > b) == higherIsBetter -> Verdict.BETTER; else -> Verdict.WORSE }
            return CompareLine(label, fmt(a), fmt(b), v)
        }
        val out = ArrayList<CompareLine>()
        val a = s.def.armor; val b = worn.def.armor
        if (a != null && b != null) {
            out += line("Armor class", a.armorClass.toFloat(), b.armorClass.toFloat(), { "%d".format(java.util.Locale.ROOT, it.toInt()) })
            out += line("Condition", s.durability / a.maxDurability * 100f, worn.durability / b.maxDurability * 100f, { "%d%%".format(java.util.Locale.ROOT, it.toInt()) })
            out += line("Slows you", a.speedPenalty * 100f, b.speedPenalty * 100f, { "%d%%".format(java.util.Locale.ROOT, it.toInt()) }, higherIsBetter = false)
        }
        val wa = s.def.weapon; val wb = worn.def.weapon
        if (wa != null && wb != null) {
            out += line("Magazine", wa.magSize.toFloat(), wb.magSize.toFloat(), { "%d".format(java.util.Locale.ROOT, it.toInt()) })
            val ra = s.magAmmo?.ammo; val rb = worn.magAmmo?.ammo
            // Without damage the heavy rifles read as worse than a carbine on every line.
            if (ra != null && rb != null) out += line("Hits for", ra.damage * wa.pellets, rb.damage * wb.pellets, { "%d".format(java.util.Locale.ROOT, it.toInt()) })
            out += line("Rounds a minute", wa.rpm.toFloat(), wb.rpm.toFloat(), { "%d".format(java.util.Locale.ROOT, it.toInt()) })
            out += line("Reload", wa.reloadSec, wb.reloadSec, { "%.1f s".format(java.util.Locale.ROOT, it) }, higherIsBetter = false)
            out += line("Spread", wa.baseSpread, wb.baseSpread, { "%.1f deg".format(java.util.Locale.ROOT, it) }, higherIsBetter = false)
        }
        val ga = s.def.grid; val gb = worn.def.grid
        if (ga != null && gb != null) out += line("Room", (ga.w * ga.h).toFloat(), (gb.w * gb.h).toFloat(), { "%d cells".format(java.util.Locale.ROOT, it.toInt()) })
        if (out.isNotEmpty()) out += line("Weight", s.def.weight, worn.def.weight, { "%.1f kg".format(java.util.Locale.ROOT, it) }, higherIsBetter = false)
        return out
    }
}

/** Selling several things at once: what the trader pays, what he will not take, and what a task still wants. */
class SellPlan private constructor(val trader: Trader, val rows: List<Row>) {
    class Row(val stack: ItemStack, val price: Int, val neededByTask: Boolean)

    /** What tapping a stack on the sell tab does. */
    enum class Tap { REFUSE, UNMARK, ASK, MARK }

    val total: Int get() = rows.sumOf { it.price }
    val count: Int get() = rows.size
    val needsAsking: Boolean get() = rows.any { it.neededByTask }

    /** "Sell 6 for 8,310 mk" */
    val label: String get() = "Sell $count for ${Words.marks(total)}"

    /** Sells every row. Returns how many sold; the first refusal's words go to [onRefused]. */
    fun execute(p: Profile, onRefused: (String) -> Unit = {}): Int {
        var sold = 0
        for (r in rows) {
            val err = Traders.sell(p, trader, r.stack)
            if (err == null) sold++ else onRefused(err)
        }
        return sold
    }

    companion object {
        /** Said once before a stack a task still needs is marked or sold; pressing again goes ahead. */
        const val ASK_FIRST = "A task needs this. Sell anyway?"

        /** Rows for the marked items that [trader] will take. Others are left out: the screen says why when they are tapped. */
        fun of(p: Profile, trader: Trader, marked: Collection<ItemStack>): SellPlan = SellPlan(
            trader,
            marked.filter { p.stash.contains(it) && trader.sellPrice(it) > 0 && it.grid?.isEmpty() != false }
                .map { Row(it, trader.sellPrice(it), neededByTask(p, it, marked)) },
        )

        /** [confirmed] are the stacks already asked about. */
        fun tap(p: Profile, trader: Trader, s: ItemStack, marked: Collection<ItemStack>, confirmed: Collection<ItemStack>): Tap = when {
            trader.sellPrice(s) <= 0 || s.grid?.isEmpty() == false -> Tap.REFUSE
            s in marked -> Tap.UNMARK
            s !in confirmed && neededByTask(p, s, marked) -> Tap.ASK
            else -> Tap.MARK
        }

        /** Would selling [s] on top of what is [marked] already leave an accepted task short of found-in-raid things to hand in? */
        fun neededByTask(p: Profile, s: ItemStack, marked: Collection<ItemStack> = emptyList()): Boolean {
            if (!s.foundInRaid) return false
            val left = p.countFir(s.def) - s.count - marked.filter { it !== s && it.def === s.def && it.foundInRaid }.sumOf { it.count }
            return Tasks.active(p).any { def -> def.objectives.any { it is Objective.HandIn && it.itemId == s.def.id && left < it.target } }
        }

        /** The words when [trader] will not take [s]. */
        fun refusal(trader: Trader, s: ItemStack): String =
            if (s.grid?.isEmpty() == false) "Empty it first." else "${trader.name} does not buy that."
    }
}
