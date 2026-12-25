package com.blarkov.game.core

import kotlin.random.Random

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
    val stash = Grid(10, Hideout.STASH_ROWS_BASE)
    val loadout = Equipment()
    val hideout = Hideout()
    val taskLog = TaskLog()
    /** Stamina bonus from a meal at the stove, spent on the next raid (see [takeMeal]). */
    var meal = 0
    /** The first raid's Coach speaks while this is on. A setting, saved. */
    var hints = true
    /** The next raid, rolled before it starts so the radio tells the truth. Null until [nextForecast] rolls it. */
    var forecast: Forecast? = null
    /** Story pages and the like the player has earned, by key. */
    val lore = LinkedHashSet<String>()
    /** What was carried into the first raid, kept in memory so that losing it can be undone once. Never saved. */
    private var firstRaidGear: Equipment? = null
    /** For each stack in [firstRaidGear], the uid of the stack it was copied from, so what came home another way can be left out. */
    private val firstRaidOrigin = HashMap<Long, Long>()
    /** How many of each stackable thing the lockbox held at the door of the first raid: rounds poured onto a stack there keep that stack's uid. */
    private val firstRaidLockbox = HashMap<ItemDef, Int>()
    /** Found-in-raid units that went in at the door, so that bringing them home again is not counted as progress. In memory only. */
    internal val carriedFir = HashMap<ItemDef, Int>()
    /** Set by [applyRaid] when the first raid was lost and the gear came back; the result screen reads it, then clears it. */
    var gearReturned = false

    val level: Int get() = Leveling.levelFor(xp)

    /** Makes the stash and lockbox as big as the hideout says. Never shrinks. */
    fun applyHideout() {
        stash.grow(10, hideout.stashRows)
        loadout.secure.grow(hideout.lockbox.w, hideout.lockbox.h)
    }

    /** The forecast for the next raid: the one already rolled, or a fresh one. */
    fun nextForecast(map: GameMap, rng: Random = Random(System.nanoTime())): Forecast =
        forecast ?: Forecast.roll(rng, map, raids, taskLog.state("t_slack")?.status == TaskStatus.ACTIVE).also { forecast = it }

    /**
     * Call when deploying, with what the player takes in. It counts the found things for the tasks, and in the first raid only
     * (no raid done yet) it keeps a copy, so that dying there gives the gear back once ([Words.GEAR_RETURNED]). The lockbox is
     * left out of the copy: it comes home on its own.
     */
    fun rememberCarried(carried: Equipment) {
        carriedFir.clear()
        for (s in carried.allStacks()) if (s.foundInRaid) carriedFir.merge(s.def, s.count, Int::plus)
        firstRaidLockbox.clear()
        for (pl in carried.secure.items) if (!pl.stack.foundInRaid) firstRaidLockbox.merge(pl.stack.def, pl.stack.count, Int::plus)
        firstRaidOrigin.clear()
        firstRaidGear = if (raids != 0) null else Equipment().also { copy ->
            for ((slot, s) in carried.slots) copy.slots[slot] = copyTracked(s)
            for (pl in carried.pockets.items) copy.pockets.placeAt(copyTracked(pl.stack), pl.x, pl.y)
        }
    }

    private fun copyTracked(s: ItemStack): ItemStack = s.deepCopy().also { track(s, it) }

    private fun track(orig: ItemStack, copy: ItemStack) {
        firstRaidOrigin[copy.uid] = orig.uid
        val og = orig.grid ?: return
        val cg = copy.grid ?: return
        og.items.zip(cg.items).forEach { (o, c) -> track(o.stack, c.stack) }
    }

    /**
     * What losing the first raid gives back: a fresh copy of the remembered gear, without whatever the lockbox (the stacks in
     * [kept]) brought home anyway. Null when this is not the first raid.
     */
    internal fun firstRaidRescue(kept: Collection<ItemStack>): Equipment? {
        val stored = firstRaidGear?.takeIf { raids == 0 } ?: return null
        val gone = kept.mapTo(HashSet()) { it.uid }
        // Stackable things merge, so they are told apart by number: what the lockbox gained, whichever stack it went onto.
        val gained = HashMap<ItemDef, Int>()
        for (s in kept) if (s.def.maxStack > 1 && !s.foundInRaid) gained.merge(s.def, s.count, Int::plus)
        for ((def, n) in firstRaidLockbox) gained.merge(def, -n, Int::plus)
        /** Takes what already came home off [c], the copy of [s]. False when nothing of it is left. */
        fun remains(s: ItemStack, c: ItemStack): Boolean {
            if (s.def.maxStack == 1) return firstRaidOrigin[s.uid] !in gone
            val n = (gained[s.def] ?: 0).coerceIn(0, c.count)
            gained.merge(s.def, -n, Int::plus)
            c.count -= n
            return c.count > 0
        }
        fun copyOf(s: ItemStack): ItemStack? {
            val c = s.deepCopy()
            if (!remains(s, c)) return null
            val sg = s.grid ?: return c
            sg.items.zip(c.grid?.items.orEmpty()).forEach { (o, n) -> if (!remains(o.stack, n.stack)) c.grid?.remove(n.stack) }
            return c
        }
        return Equipment().also { out ->
            for ((slot, s) in stored.slots) copyOf(s)?.let { out.slots[slot] = it }
            for (pl in stored.pockets.items) copyOf(pl.stack)?.let { out.pockets.placeAt(it, pl.x, pl.y) }
        }
    }

    /** Spends the meal: returns the stamina bonus for the raid being deployed, and clears it. */
    fun takeMeal(): Int = meal.also { meal = 0 }

    /** Found-in-raid units of [def] in the stash and on the loadout. */
    fun countFir(def: ItemDef): Int = stash.countFir(def) + loadout.carryGrids(true).sumOf { it.countFir(def) }

    /** Removes up to [n] found-in-raid units, from the stash first. Returns how many were removed. */
    fun takeFir(def: ItemDef, n: Int): Int {
        var got = stash.takeFir(def, n)
        for (g in loadout.carryGrids(true)) { if (got >= n) break; got += g.takeFir(def, n - got) }
        return got
    }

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
        val undo = loadout.detach(s) ?: return false
        if (!stash.tryAdd(s)) { undo(); return false }
        return true
    }

    fun toSecure(s: ItemStack): Boolean {
        if (s.grid != null) return false
        val undo: () -> Unit = if (stash.contains(s)) {
            val p = stash.items.first { it.stack === s }; val rot = s.rotated
            stash.remove(s); { s.rotated = rot; stash.placeAt(s, p.x, p.y) }
        } else loadout.detach(s) ?: return false
        if (!loadout.secure.tryAdd(s)) { undo(); return false }
        return true
    }

    /** Puts cash from the balance into the loadout (for the paid exit), all of it or none. */
    fun takeCash(amount: Int): Boolean {
        if (roubles < amount || !tryAddAcross(loadout.carryGrids(includeSecure = true), ItemStack(Catalog.MONEY, amount))) return false
        roubles -= amount
        return true
    }

    /** Converts every RUB stack in stash and loadout into balance. */
    fun depositCash() {
        for (g in listOf(stash) + loadout.carryGrids(includeSecure = true)) {
            val n = g.count(Catalog.MONEY)
            if (n > 0) { g.take(Catalog.MONEY, n); roubles += n }
        }
    }

    /**
     * Apply the outcome of a raid. [carried] is what the player had at the end (already stripped on death). Tasks are
     * advanced from [log]; the result says what changed in them. Found-in-raid marks stay on the items.
     */
    fun applyRaid(carried: Equipment, status: RaidStatus, xpGained: Int, log: RaidLog): List<TaskChange> {
        val alive = status == RaidStatus.SURVIVED || status == RaidStatus.RUN_THROUGH
        val changes = Tasks.applyRaid(this, log, alive, carried)
        val rescue = if (alive) null else firstRaidRescue(carried.secure.items.map { it.stack })
        finishRaid(carried, alive, xpGained, log.kills.size)
        if (rescue != null) {
            for ((slot, s) in rescue.slots) if (loadout.slots[slot] == null) loadout.slots[slot] = s
            for (pl in rescue.pockets.items) loadout.pockets.placeAt(pl.stack, pl.x, pl.y)
            gearReturned = true
        }
        firstRaidGear = null; firstRaidOrigin.clear(); firstRaidLockbox.clear(); carriedFir.clear()
        if (log.goodwillLost) taskLog.filledOrders += Tasks.MIRA_HEARD
        return changes
    }

    /** The same without task bookkeeping, for callers that only have the totals. */
    fun applyRaid(carried: Equipment, survived: Boolean, xpGained: Int, killCount: Int) = finishRaid(carried, survived, xpGained, killCount)

    private fun finishRaid(carried: Equipment, survived: Boolean, xpGained: Int, killCount: Int) {
        raids++
        if (survived) this.survived++ else deaths++
        kills += killCount
        xp += xpGained
        loadout.slots.clear(); loadout.pockets.clear(); loadout.secure.clear()
        loadout.moveAllFrom(carried)
        applyHideout()
        depositCash()
        taskLog.filledOrders.clear()
        forecast = null
    }

    /** A broke player with no gun can always get a free pistol kit so the game can't soft-lock. */
    fun needsCharity(): Boolean {
        val hasGun = (stash.items.map { it.stack } + loadout.allStacks()).any { it.def.weapon != null }
        return !hasGun && roubles < 15_000
    }

    /** True when it gave the kit; the deploy screen says so. */
    fun giveCharity(): Boolean {
        if (!needsCharity()) return false
        loadout.pickUp(ItemStack.loadedWeapon(Catalog.P9, Catalog.A9_FMJ))
        loadout.pickUp(ItemStack(Catalog.A9_FMJ, 24))
        loadout.pickUp(ItemStack(Catalog.BANDAGE))
        return true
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
    fun sellPrice(s: ItemStack): Int = if (!canBuyFromPlayer(s)) 0 else Words.roundPrice((s.totalValue() * buyRate).toInt().coerceAtLeast(1))
}

object Traders {
    private fun o(d: ItemDef, mult: Float = 1.3f, count: Int = 1, lvl: Int = 1) = Offer(d, Words.roundPrice((d.price * mult * count).toInt()), count, lvl)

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
            o(Catalog.BANDAGE), o(Catalog.MEDKIT), o(Catalog.SURGERY, lvl = 3), o(Catalog.SPLINT, lvl = 2), o(Catalog.FLASK),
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
        if (!p.stash.tryAdd(st)) return "Stash is full"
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
