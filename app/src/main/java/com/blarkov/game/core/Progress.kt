package com.blarkov.game.core

import kotlin.math.ceil
import kotlin.random.Random

/** The five things you can build in the lock cottage (docs/CONTENT.md section 4). Levels 0 to [Hideout.MAX_LEVEL]. */
enum class Station(val title: String, val blurb: String) {
    SHELVES("Shelves", "More room in the stash."),
    STRONGBOX("Strongbox", "A bigger lockbox: it comes home even when you do not."),
    BENCH("Bench", "Mends armor for marks. Level 2 packs loose rounds."),
    STOVE("Stove", "A meal before the raid keeps you running longer."),
    RADIO("Radio", "Tells you what the next raid will be.");

    /** The word used in the save text. Never rename. */
    val key get() = name.lowercase()
}

/** What one upgrade takes: marks from the balance, and items from the stash. */
data class StationCost(val marks: Int, val items: List<Pair<ItemDef, Int>>) {
    /** "15,000 mk, 2 Bolts" for the build button. */
    fun text(): String = (listOf(Words.marks(marks)) + items.map { (d, n) -> "$n ${d.short}" }).joinToString(", ")
}

/** Station levels and what each level does. Pure data; the upgrade itself needs the [Profile], see [upgrade]. */
class Hideout {
    private val lv = IntArray(Station.values().size)

    fun level(s: Station): Int = lv[s.ordinal]

    /** Sets a level without paying: for the save loader and for tests. Clamped to the real range. */
    fun setLevel(s: Station, level: Int) { lv[s.ordinal] = level.coerceIn(0, MAX_LEVEL) }

    /** The cost of the next level, or null at the top. */
    fun nextCost(s: Station): StationCost? = if (level(s) >= MAX_LEVEL) null else cost(s, level(s) + 1)

    /**
     * Builds the next level of [s], paying from [p]'s balance and stash. Returns a plain error text, or null on success.
     * Nothing is taken unless the whole cost can be paid.
     */
    fun upgrade(p: Profile, s: Station): String? {
        val cost = nextCost(s) ?: return "${s.title} is as good as it gets."
        if (p.roubles < cost.marks) return "Not enough marks: ${Words.marks(cost.marks)}."
        val missing = cost.items.filter { (d, n) -> p.stash.count(d) < n }
        if (missing.isNotEmpty()) return "Missing in the stash: " + missing.joinToString(", ") { (d, n) -> "${n - p.stash.count(d)} ${d.short}" } + "."
        p.roubles -= cost.marks
        for ((d, n) in cost.items) p.stash.take(d, n)
        lv[s.ordinal]++
        p.applyHideout()
        return null
    }

    /** Stash rows: 40, 50, 60, 70. */
    val stashRows: Int get() = STASH_ROWS_BASE + STASH_ROWS_PER_LEVEL * level(Station.SHELVES)

    /** Lockbox size: 2 x 2, 3 x 2, 3 x 3, 4 x 3. */
    val lockbox: GridSize get() = LOCKBOX[level(Station.STRONGBOX)]

    /** Share of an armor's new price that a full repair costs, or null before the bench is built. */
    val repairRate: Float? get() = REPAIR_RATES.getOrNull(level(Station.BENCH) - 1)

    val canPackRounds: Boolean get() = level(Station.BENCH) >= PACK_LEVEL

    /** Extra stamina for the raid after a meal: 0, 15, 25, 40. */
    val mealStamina: Int get() = MEAL_STAMINA[level(Station.STOVE)]

    /** What the radio lets you read of [f] at the current level. Null parts are not known yet. */
    fun radio(f: Forecast): RadioReport {
        val l = level(Station.RADIO)
        return RadioReport(
            mood = f.mood.takeIf { l >= 1 },
            openChanceExits = f.openChanceExits.takeIf { l >= 2 },
            keeperOut = f.keeperOut.takeIf { l >= 3 },
        )
    }

    companion object {
        const val MAX_LEVEL = 3
        const val STASH_ROWS_BASE = 40
        const val STASH_ROWS_PER_LEVEL = 10
        const val PACK_LEVEL = 2
        private val LOCKBOX = listOf(GridSize(2, 2), GridSize(3, 2), GridSize(3, 3), GridSize(4, 3))
        private val REPAIR_RATES = listOf(0.60f, 0.45f, 0.30f)
        private val MEAL_STAMINA = listOf(0, 15, 25, 40)
        private val MARKS = listOf(15_000, 45_000, 120_000)

        /** Everything the levels of [s] ask for. */
        fun materials(s: Station): Set<ItemDef> = (1..MAX_LEVEL).flatMapTo(HashSet()) { l -> cost(s, l).items.map { it.first } }

        /** Level [level] (1 to 3) of [s]. Items per level are the ones docs/CONTENT.md lists, in order. */
        fun cost(s: Station, level: Int): StationCost {
            require(level in 1..MAX_LEVEL) { "level $level" }
            val i = level - 1
            val c = Catalog
            val items: List<Pair<ItemDef, Int>> = when (s) {
                Station.SHELVES -> listOf(c.BOLTS to listOf(2, 4, 5)[i], c.ROPE to listOf(1, 2, 3)[i])
                Station.STRONGBOX -> listOf(listOf(c.BOLTS to 2, c.CHAIN to 1, c.CRYPTO to 1)[i])
                Station.BENCH -> listOf(listOf(c.BOLTS to 3, c.WIRES to 3, c.BOARD to 2)[i])
                Station.STOVE -> listOf(listOf(c.FUEL to 1, c.LAMP to 1, c.FUEL to 2)[i])
                Station.RADIO -> listOf(listOf(c.WIRES to 2, c.BATTERY to 1, c.GPU to 1)[i])
            }
            return StationCost(MARKS[i], items)
        }
    }
}

/** What the radio says: null means the radio is not good enough to tell. */
data class RadioReport(val mood: Mood?, val openChanceExits: Set<String>?, val keeperOut: Boolean?)

/**
 * The next raid, rolled before it starts so the radio tells the truth. Deploying builds the raid from it: [seed] drives the
 * world's random numbers, [mood] and [openChanceExits] are applied as they are, [keeperOut] says whether the Lockkeeper walks.
 */
data class Forecast(
    val seed: Int, val mood: Mood, val openChanceExits: Set<String>, val keeperOut: Boolean, val spawnIndex: Int,
    /** The very first raid: 4 Waders, no Runners for [Tuning.FIRST_RAID_NO_RUNNERS_SEC], no waves, the Coach on. */
    val first: Boolean = false,
) {
    companion object {
        /** The Lockkeeper walks in this share of raids from the third on. */
        const val KEEPER_CHANCE = 0.3f
        const val KEEPER_FIRST_RAID_INDEX = 2

        /**
         * The first raid is Low Tide at the west road with the Storm Drain open. Later ones roll the mood, each chance exit,
         * and the Lockkeeper; he always walks while [keeperTaskActive] (the task "Slack water").
         */
        /** The first landing from [from] on that is far enough from the Pump House for the bell not to ring in the first minute. */
        private fun awayFromPumpHouse(map: GameMap, from: Int): Int {
            val house = map.areas.firstOrNull { it.name == BossPlan.HOUSE } ?: return from
            val hx = house.x + house.w / 2f; val hy = house.y + house.h / 2f
            val n = map.playerSpawns.size
            return (0 until n).map { (from + it) % n }.firstOrNull { dist(map.playerSpawns[it].first, map.playerSpawns[it].second, hx, hy) >= Tuning.KEEPER_SPAWN_MIN_TILES } ?: from
        }

        fun roll(rng: Random, map: GameMap, raidsDone: Int, keeperTaskActive: Boolean): Forecast {
            val chance = map.extracts.filter { it.kind == ExtractKind.CHANCE }
            if (raidsDone == 0) return Forecast(rng.nextInt(), Mood.LOW_TIDE, chance.map { it.id }.toSet(), false, 0, first = true)
            val mood = Mood.roll(rng, false)
            val open = chance.filter { rng.nextFloat() < it.chance }.map { it.id }.toSet()
            val keeper = keeperTaskActive || (raidsDone >= KEEPER_FIRST_RAID_INDEX && rng.nextFloat() < KEEPER_CHANCE)
            val spawn = rng.nextInt(map.playerSpawns.size)
            return Forecast(rng.nextInt(), mood, open, keeper, if (keeper) awayFromPumpHouse(map, spawn) else spawn)
        }
    }
}

/** The bench: armor repair and packing rounds. */
object Bench {
    const val PACK_FROM = 60
    const val PACK_TO = 30
    /** Marks charged per packed lot, as a share of the price of the rounds that come out. */
    const val PACK_FEE = 0.15f

    /** What a full repair of [s] costs, 0 if it is whole, or null if it is not armor or the bench is not built. */
    fun repairCost(p: Profile, s: ItemStack): Int? {
        val spec = s.def.armor ?: return null
        val rate = p.hideout.repairRate ?: return null
        val missing = (1f - s.durability / spec.maxDurability).coerceIn(0f, 1f)
        if (missing <= 0f) return 0
        return ceil(s.def.price * rate * missing).toInt().coerceAtLeast(1)
    }

    /** Repairs [s] (in the stash or worn) for marks. Returns a plain error text, or null on success. */
    fun repair(p: Profile, s: ItemStack): String? {
        val spec = s.def.armor ?: return "Only armor and helmets can be mended."
        if (p.hideout.repairRate == null) return "Build the bench first."
        if (!p.stash.contains(s) && p.loadout.allStacks().none { it === s }) return "That is not in your stash or on your loadout."
        val cost = repairCost(p, s) ?: return "Only armor and helmets can be mended."
        if (cost == 0) return "It needs nothing."
        if (p.roubles < cost) return "Not enough marks: ${Words.marks(cost)}."
        p.roubles -= cost
        s.durability = spec.maxDurability
        return null
    }

    /** One way to pack: [PACK_FROM] of [from] become [PACK_TO] of [to] for [marks]. */
    data class PackOption(val from: ItemDef, val to: ItemDef, val marks: Int)

    /** For every calibre with a basic and a penetrating round (the cheapest and the dearest of the calibre). */
    fun packOptions(): List<PackOption> = Caliber.values().mapNotNull { cal ->
        val ammo = Catalog.ammoFor(cal)
        val basic = ammo.minByOrNull { it.price }; val pen = ammo.maxByOrNull { it.price }
        if (basic == null || pen == null || basic === pen) null
        else PackOption(basic, pen, (PACK_TO * pen.price * PACK_FEE / 100).toInt() * 100)
    }

    /** Packs from the stash, back into the stash. Returns a plain error text, or null on success. */
    fun pack(p: Profile, o: PackOption): String? {
        if (!p.hideout.canPackRounds) return "The bench needs level ${Hideout.PACK_LEVEL} for that."
        if (p.stash.count(o.from) < PACK_FROM) return "Needs $PACK_FROM ${o.from.short} in the stash."
        if (p.roubles < o.marks) return "Not enough marks: ${Words.marks(o.marks)}."
        p.stash.take(o.from, PACK_FROM)
        val out = ArrayList<ItemStack>()
        var left = PACK_TO
        while (left > 0) { val n = minOf(left, o.to.maxStack); out += ItemStack(o.to, n); left -= n }
        val placed = ArrayList<ItemStack>()
        for (st in out) { if (p.stash.tryAdd(st)) placed += st else break }
        if (placed.size < out.size) {
            // No room: put everything back as it was.
            for (st in placed) p.stash.remove(st)
            p.stash.add(ItemStack(o.from, PACK_FROM).also { it.foundInRaid = false })
            return "Stash is full."
        }
        p.roubles -= o.marks
        return null
    }
}

/** The stove: one meal before a raid. */
object Stove {
    fun eat(p: Profile): String? {
        if (p.hideout.level(Station.STOVE) == 0) return "The stove is cold. Build it first."
        if (p.meal > 0) return "You have eaten already."
        val food = listOf(Catalog.CANNED, Catalog.WATER).firstOrNull { p.stash.count(it) > 0 } ?: return "Nothing to cook: Canned beef or Water, in the stash."
        p.stash.take(food, 1)
        p.meal = p.hideout.mealStamina
        return null
    }
}
