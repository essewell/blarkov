package com.blarkov.game.core

/**
 * The player's persistent progress: money, XP, stash and the loadout for the
 * next raid. Saved as a small text format (see [ProfileCodec]).
 * Thread-safety: use from the UI thread only (never during a raid's game thread).
 */
class Profile {
    var roubles: Long = 60_000
    var xp: Int = 0
    var raids = 0
    var survived = 0
    var deaths = 0
    var kills = 0
    val stash = Grid(10, 40)
    val loadout = Equipment()

    val level: Int get() = Leveling.levelFor(xp)

    /** Move a stash item onto the loadout (equip if its slot is free, otherwise into rig/pockets/backpack). */
    fun stashToLoadout(s: ItemStack): Boolean {
        if (!stash.contains(s)) return false
        stash.remove(s)
        val before = s.count
        val left = loadout.pickUp(s)
        if (left == 0) return true
        stash.add(s)
        return left < before
    }

    /** Move a loadout item (or a stack inside the rig/backpack) back to the stash. */
    fun loadoutToStash(s: ItemStack): Boolean {
        if (!loadout.removeAnywhere(s)) return false
        if (stash.add(s) > 0) { loadout.pickUp(s); return false }
        return true
    }

    fun toSecure(s: ItemStack): Boolean {
        if (s.grid != null) return false
        val fromStash = stash.contains(s)
        if (fromStash) stash.remove(s) else if (!loadout.removeAnywhere(s)) return false
        if (loadout.secure.add(s) > 0) { if (fromStash) stash.add(s) else loadout.pickUp(s); return false }
        return true
    }

    /** Puts cash from the balance into the loadout (for the paid exit). */
    fun takeCash(amount: Int): Boolean {
        if (roubles < amount) return false
        val st = ItemStack(Catalog.MONEY, amount)
        val left = loadout.carryGrids(includeSecure = true).fold(amount) { acc, g -> if (acc == 0) 0 else g.add(st) }
        roubles -= (amount - left)
        return left == 0
    }

    /** Converts every RUB stack in stash and loadout into balance. */
    fun depositCash() {
        for (g in listOf(stash) + loadout.carryGrids(includeSecure = true)) {
            val n = g.count(Catalog.MONEY)
            if (n > 0) { g.take(Catalog.MONEY, n); roubles += n }
        }
    }

    /** Apply the outcome of a raid. [carried] is what the player had at the end (already stripped on death). */
    fun applyRaid(carried: Equipment, survived: Boolean, xpGained: Int, killCount: Int) {
        raids++
        if (survived) this.survived++ else deaths++
        kills += killCount
        xp += xpGained
        loadout.slots.clear(); loadout.pockets.clear(); loadout.secure.clear()
        loadout.moveAllFrom(carried)
        for (s in loadout.allStacks()) s.foundInRaid = false
        depositCash()
    }

    /** A broke player with no gun can always get a free pistol kit so the game can't soft-lock. */
    fun needsCharity(): Boolean {
        val hasGun = (stash.items.map { it.stack } + loadout.allStacks()).any { it.def.weapon != null }
        return !hasGun && roubles < 15_000
    }

    fun giveCharity() {
        if (!needsCharity()) return
        loadout.pickUp(ItemStack.loadedWeapon(Catalog.P9, Catalog.A9_FMJ))
        loadout.pickUp(ItemStack(Catalog.A9_FMJ, 24))
        loadout.pickUp(ItemStack(Catalog.BANDAGE))
    }

    companion object {
        fun fresh(): Profile = Profile().also { p ->
            Spawner.starterKit().forEach { p.loadout.pickUp(it) }
            p.stash.add(ItemStack.loadedWeapon(Catalog.ROOK, Catalog.A12_BUCK))
            p.stash.add(ItemStack(Catalog.A12_BUCK, 20))
            p.stash.add(ItemStack(Catalog.A545_FMJ, 60))
            p.stash.add(ItemStack(Catalog.BANDAGE)); p.stash.add(ItemStack(Catalog.BANDAGE))
            p.stash.add(ItemStack(Catalog.MEDKIT))
            p.stash.add(ItemStack(Catalog.VEST_SOFT))
        }
    }
}

object Leveling {
    /** Total XP needed to reach each level (index = level - 1). */
    private val thresholds = intArrayOf(0, 800, 2000, 3800, 6200, 9500, 14000, 20000, 28000, 40000)
    fun levelFor(xp: Int): Int = thresholds.indexOfLast { xp >= it } + 1
    fun xpForNext(level: Int): Int? = thresholds.getOrNull(level)
}

data class Offer(val def: ItemDef, val price: Int, val count: Int, val minLevel: Int)

class Trader(val id: String, val name: String, val blurb: String, val buys: Set<Category>, val buyRate: Float, val offers: List<Offer>) {
    fun canBuyFromPlayer(s: ItemStack) = s.def.category in buys && s.def.category != Category.MONEY

    /** What this trader pays for an item (0 if it won't take it). */
    fun sellPrice(s: ItemStack): Int = if (!canBuyFromPlayer(s)) 0 else (s.totalValue() * buyRate).toInt().coerceAtLeast(1)
}

object Traders {
    private fun o(d: ItemDef, mult: Float = 1.3f, count: Int = 1, lvl: Int = 1) = Offer(d, (d.price * mult * count).toInt(), count, lvl)

    val GRAVIK = Trader(
        "gravik", "Gravik", "Ex-army quartermaster. Guns and ammo.",
        setOf(Category.WEAPON, Category.AMMO), 0.6f,
        listOf(
            o(Catalog.P9), o(Catalog.ROOK), o(Catalog.KORD, lvl = 2), o(Catalog.VK74, lvl = 2), o(Catalog.BOAR, lvl = 3),
            o(Catalog.KESTREL, lvl = 4), o(Catalog.STRELOK, lvl = 5),
            o(Catalog.A9_FMJ, count = 30), o(Catalog.A9_AP, count = 30, lvl = 3), o(Catalog.A12_BUCK, count = 20), o(Catalog.A12_SLUG, count = 10, lvl = 2),
            o(Catalog.A545_FMJ, count = 60), o(Catalog.A545_AP, count = 60, lvl = 4), o(Catalog.A556_FMJ, count = 60, lvl = 2), o(Catalog.A556_AP, count = 60, lvl = 5),
            o(Catalog.A762_FMJ, count = 60, lvl = 2), o(Catalog.A762R, count = 20, lvl = 4),
        ),
    )
    val MIRA = Trader(
        "mira", "Mira", "Field medic. Meds, armor and carry gear.",
        setOf(Category.MEDS, Category.ARMOR, Category.HELMET, Category.RIG, Category.BACKPACK, Category.FOOD), 0.6f,
        listOf(
            o(Catalog.BANDAGE), o(Catalog.MEDKIT), o(Catalog.SURGERY, lvl = 3),
            o(Catalog.VEST_SOFT), o(Catalog.VEST_POLICE, lvl = 2), o(Catalog.VEST_CARRIER, lvl = 4), o(Catalog.VEST_HEAVY, lvl = 6),
            o(Catalog.HELM_CAP), o(Catalog.HELM_COMBAT, lvl = 2), o(Catalog.HELM_HEAVY, lvl = 5),
            o(Catalog.RIG_CHEST), o(Catalog.RIG_TAC, lvl = 2), o(Catalog.BAG_SLING), o(Catalog.BAG_DAY), o(Catalog.BAG_RAID, lvl = 3),
        ),
    )
    val BROKER = Trader(
        "broker", "The Broker", "Buys anything, no questions. Sells keys at a markup.",
        Category.values().toSet() - Category.MONEY, 0.45f,
        listOf(o(Catalog.KEY_STATION, 2f), o(Catalog.KEY_OFFICE, 2f, lvl = 2), o(Catalog.KEY_DORM_104, 2f, lvl = 3), o(Catalog.KEY_DORM_212, 2f, lvl = 4)),
    )
    val ALL = listOf(GRAVIK, MIRA, BROKER)

    /** Buy an offer into the stash. Returns an error message, or null on success. */
    fun buy(p: Profile, offer: Offer): String? {
        if (p.level < offer.minLevel) return "Needs level ${offer.minLevel}"
        if (p.roubles < offer.price) return "Not enough money"
        val st = if (offer.def.weapon != null) ItemStack.loadedWeapon(offer.def) else ItemStack(offer.def, offer.count)
        // add() may top up existing stacks before failing; remember counts to undo that.
        val before = p.stash.items.map { it.stack to it.stack.count }
        if (p.stash.add(st) > 0) {
            p.stash.remove(st)
            before.forEach { (s, c) -> s.count = c }
            return "Stash is full"
        }
        p.roubles -= offer.price
        return null
    }

    /** Sell a stash item to [t]. Returns an error message, or null on success. */
    fun sell(p: Profile, t: Trader, s: ItemStack): String? {
        if (!p.stash.contains(s)) return "Only stash items can be sold"
        if (s.grid?.isEmpty() == false) return "Empty it first"
        val price = t.sellPrice(s)
        if (price <= 0) return "${t.name} doesn't buy that"
        p.stash.remove(s)
        p.roubles += price
        return null
    }
}

/**
 * Text save format, one item per line, children indented by depth:
 *   item <depth> <x> <y> <defId> <count> <rot> <durability> <mag> <magAmmo|-> <mode>
 * Sections: stash, slot <SLOT>, pockets, secure. Unknown item ids are skipped,
 * so older saves survive catalog changes.
 */
object ProfileCodec {
    private const val MAGIC = "BLARKOV1"

    fun encode(p: Profile): String = buildString {
        appendLine(MAGIC)
        appendLine("money ${p.roubles}")
        appendLine("stats ${p.xp} ${p.raids} ${p.survived} ${p.deaths} ${p.kills}")
        appendLine("stash"); grid(this, p.stash, 0)
        for ((slot, s) in p.loadout.slots) { appendLine("slot ${slot.name}"); item(this, s, 0, 0, 0) }
        appendLine("pockets"); grid(this, p.loadout.pockets, 0)
        appendLine("secure"); grid(this, p.loadout.secure, 0)
        appendLine("end")
    }

    private fun grid(sb: StringBuilder, g: Grid, depth: Int) { for (pl in g.items) item(sb, pl.stack, depth, pl.x, pl.y) }

    private fun item(sb: StringBuilder, s: ItemStack, depth: Int, x: Int, y: Int) {
        sb.append("item $depth $x $y ${s.def.id} ${s.count} ${if (s.rotated) 1 else 0} ${s.durability} ${s.magCount} ${s.magAmmo?.id ?: "-"} ${s.modeIndex}\n")
        s.grid?.let { grid(sb, it, depth + 1) }
    }

    /** Parses a save. Returns null if it isn't a Blarkov save at all. */
    fun decode(text: String): Profile? {
        val lines = text.lines()
        if (lines.firstOrNull() != MAGIC) return null
        val p = Profile()
        var section: String? = null
        var slot: Slot? = null
        // Stack of containers by depth: [0] = the section's grid, deeper = item grids.
        val parents = ArrayList<Grid?>()
        for (raw in lines.drop(1)) {
            val t = raw.trim().split(" ")
            when (t[0]) {
                "money" -> p.roubles = t.getOrNull(1)?.toLongOrNull() ?: p.roubles
                "stats" -> { p.xp = t[1].toInt(); p.raids = t[2].toInt(); p.survived = t[3].toInt(); p.deaths = t[4].toInt(); p.kills = t[5].toInt() }
                "stash" -> { section = "stash"; parents.clear(); parents.add(p.stash) }
                "pockets" -> { section = "pockets"; parents.clear(); parents.add(p.loadout.pockets) }
                "secure" -> { section = "secure"; parents.clear(); parents.add(p.loadout.secure) }
                "slot" -> { section = "slot"; slot = Slot.values().firstOrNull { it.name == t[1] }; parents.clear(); parents.add(null) }
                "item" -> {
                    if (t.size < 11) continue
                    val depth = t[1].toInt(); val x = t[2].toInt(); val y = t[3].toInt()
                    val def = Catalog.find(t[4]) ?: continue
                    val s = ItemStack(def, t[5].toInt().coerceIn(1, def.maxStack))
                    s.rotated = t[6] == "1"
                    s.durability = t[7].toFloat()
                    s.magCount = t[8].toInt()
                    s.magAmmo = if (t[9] == "-") null else Catalog.find(t[9])
                    if (s.magAmmo == null) s.magCount = 0
                    s.modeIndex = t[10].toInt()
                    while (parents.size > depth + 1) parents.removeAt(parents.size - 1)
                    if (depth == 0 && section == "slot") { slot?.let { p.loadout.slots[it] = s } }
                    else { val g = parents.getOrNull(depth); if (g == null || !g.placeAt(s, x, y)) g?.add(s) }
                    while (parents.size < depth + 2) parents.add(null)
                    parents[depth + 1] = s.grid
                }
            }
        }
        return p
    }
}
