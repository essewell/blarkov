package com.blarkov.game.core

import kotlin.random.Random

/** Loot tables, AI loadouts and raid setup. */
object Spawner {
    const val START_SCAVS = 9
    const val START_PMCS = 3

    private class Entry(val def: ItemDef, val weight: Float, val min: Int = 1, val max: Int = 1)

    private fun table(vararg e: Entry) = e.toList()
    private fun e(d: ItemDef, w: Float, min: Int = 1, max: Int = 1) = Entry(d, w, min, max)

    private val tables: Map<ContainerKind, List<Entry>> = mapOf(
        ContainerKind.JACKET to table(e(Catalog.MONEY, 3f, 800, 6000), e(Catalog.CIGS, 3f), e(Catalog.KEY_OFFICE, 0.6f), e(Catalog.KEY_STATION, 0.8f),
            e(Catalog.KEY_DORM_104, 0.35f), e(Catalog.KEY_DORM_212, 0.2f), e(Catalog.BANDAGE, 2f), e(Catalog.A9_FMJ, 1.5f, 8, 20), e(Catalog.WATCH, 0.4f),
            e(Catalog.FLASK, 0.6f), e(Catalog.EELSKINS, 0.3f)),
        ContainerKind.DUFFLE to table(e(Catalog.CANNED, 3f), e(Catalog.WATER, 3f), e(Catalog.CIGS, 2f), e(Catalog.WIRES, 1f), e(Catalog.MONEY, 2f, 2000, 12000),
            e(Catalog.A545_FMJ, 1.5f, 15, 40), e(Catalog.MEDKIT, 1f), e(Catalog.BAG_SLING, 0.5f), e(Catalog.RIG_CHEST, 0.6f), e(Catalog.CHAIN, 0.5f),
            e(Catalog.FLASK, 1.5f), e(Catalog.ROPE, 1f), e(Catalog.SPLINT, 0.4f), e(Catalog.EELSKINS, 0.4f), e(Catalog.LEDGER, 0.2f)),
        ContainerKind.CRATE to table(e(Catalog.BOLTS, 3f), e(Catalog.WIRES, 1f), e(Catalog.FUEL, 3.5f), e(Catalog.BATTERY, 1f), e(Catalog.A545_FMJ, 2f, 20, 60),
            e(Catalog.A12_BUCK, 2f, 8, 20), e(Catalog.A762_FMJ, 1.5f, 20, 60), e(Catalog.CANNED, 1.5f), e(Catalog.HELM_CAP, 0.5f),
            e(Catalog.ROPE, 2f), e(Catalog.LAMP, 0.7f), e(Catalog.EELSKINS, 0.3f)),
        ContainerKind.WEAPON_BOX to table(e(Catalog.P9, 2f), e(Catalog.ROOK, 1.5f), e(Catalog.KORD, 1.2f), e(Catalog.VK74, 1f), e(Catalog.BOAR, 0.8f),
            e(Catalog.KESTREL, 0.35f), e(Catalog.STRELOK, 0.3f), e(Catalog.A545_AP, 0.8f, 20, 60), e(Catalog.A556_FMJ, 1f, 20, 60), e(Catalog.A762R, 0.6f, 10, 30),
            e(Catalog.A12_SLUG, 1f, 6, 15), e(Catalog.A9_AP, 1f, 20, 50), e(Catalog.SEXTANT, 0.05f)),
        ContainerKind.MED_CASE to table(e(Catalog.BANDAGE, 4f), e(Catalog.MEDKIT, 3f), e(Catalog.SURGERY, 0.8f), e(Catalog.SCANNER, 0.08f), e(Catalog.SPLINT, 2.5f)),
        ContainerKind.TOOLBOX to table(e(Catalog.BOLTS, 4f), e(Catalog.WIRES, 3f), e(Catalog.BATTERY, 0.5f), e(Catalog.BOARD, 0.4f), e(Catalog.KEY_STATION, 0.4f),
            e(Catalog.ROPE, 1.5f), e(Catalog.LAMP, 0.6f), e(Catalog.EELSKINS, 0.4f)),
        ContainerKind.FILE_CABINET to table(e(Catalog.MONEY, 4f, 3000, 20000), e(Catalog.INTEL, 0.5f), e(Catalog.KEY_DORM_104, 0.5f), e(Catalog.KEY_OFFICE, 0.8f),
            e(Catalog.KEY_DORM_212, 0.3f), e(Catalog.CIGS, 1f), e(Catalog.LEDGER, 0.5f)),
        ContainerKind.PC to table(e(Catalog.WIRES, 3f), e(Catalog.BOARD, 1.2f), e(Catalog.GPU, 0.25f), e(Catalog.CRYPTO, 0.12f), e(Catalog.LEDGER, 0.3f)),
        ContainerKind.SAFE to table(e(Catalog.MONEY, 4f, 10000, 60000), e(Catalog.WATCH, 2f), e(Catalog.CHAIN, 2f), e(Catalog.CRYPTO, 0.8f), e(Catalog.INTEL, 1f),
            e(Catalog.BELL, 0.6f), e(Catalog.SEXTANT, 0.5f), e(Catalog.LEDGER, 0.4f)),
        ContainerKind.LOOSE to table(e(Catalog.CIGS, 2f), e(Catalog.CANNED, 2f), e(Catalog.BOLTS, 2f), e(Catalog.MONEY, 1.5f, 500, 5000), e(Catalog.BANDAGE, 1.5f),
            e(Catalog.WATCH, 0.4f), e(Catalog.BOARD, 0.3f), e(Catalog.GPU, 0.08f), e(Catalog.SCANNER, 0.03f), e(Catalog.KEY_DORM_104, 0.2f),
            e(Catalog.FLASK, 1f), e(Catalog.SPLINT, 0.4f), e(Catalog.ROPE, 0.8f), e(Catalog.EELSKINS, 0.3f), e(Catalog.BELL, 0.1f), e(Catalog.LEDGER, 0.15f)),
        ContainerKind.GROUND to emptyList(),
    )

    /**
     * Extra entries by area name, added to every box table there. They make the tasks possible without making the item
     * common elsewhere: the Barometer in the Cold Store, ledgers in the Tally Office and the hostel, eel skins in the Huts.
     */
    private val areaExtras: Map<String, List<Entry>> = mapOf(
        "Cold Store" to table(e(Catalog.SCANNER, 0.5f)),
        "Tally Office" to table(e(Catalog.LEDGER, 0.2f)),
        "Seamen's Hostel, north house" to table(e(Catalog.LEDGER, 0.1f)),
        "Seamen's Hostel, south house" to table(e(Catalog.LEDGER, 0.1f)),
        "Eel Huts" to table(e(Catalog.EELSKINS, 2f), e(Catalog.ROPE, 1.5f)),
        "Freight Quay" to table(e(Catalog.ROPE, 1.5f), e(Catalog.SEXTANT, 0.3f)),
        "Pump House" to table(e(Catalog.LAMP, 1f), e(Catalog.BELL, 0.4f)),
    )

    /** Where [def] turns up, for the screens that say so: the boxes whose tables hold it, then the areas that add it. Read-only; never used by the raid. */
    fun foundIn(def: ItemDef): List<String> =
        tables.filter { (_, t) -> t.any { it.def === def } }.keys.map { it.label } + areaExtras.filter { (_, t) -> t.any { it.def === def } }.keys

    private fun tableFor(kind: ContainerKind, area: String?): List<Entry> {
        // Prices are fixed by docs/CONTENT.md, so how much loot there is comes from how rare the dear things are.
        val base = (tables[kind] ?: return emptyList()).map { if (it.def.price >= Tuning.LOOT_DEAR_PRICE) Entry(it.def, it.weight * (Tuning.LOOT_STATION_WEIGHT[it.def] ?: Tuning.LOOT_DEAR_WEIGHT), it.min, it.max) else it }
        val extra = if (base.isEmpty()) null else area?.let { areaExtras[it] }
        return if (extra == null) base else base + extra
    }

    private fun pick(rng: Random, t: List<Entry>): Entry {
        var r = rng.nextFloat() * t.sumOf { it.weight.toDouble() }.toFloat()
        for (e in t) { r -= e.weight; if (r <= 0f) return e }
        return t.last()
    }

    /** Picks up [n] units as stacks no taller than the item allows: a taller one is cut down to the limit when it is saved. */
    private fun give(e: Equipment, def: ItemDef, n: Int) {
        var left = n
        while (left > 0) { val k = minOf(left, def.maxStack); e.pickUp(ItemStack(def, k)); left -= k }
    }

    fun makeStack(def: ItemDef, count: Int = 1): ItemStack =
        if (def.weapon != null) ItemStack.loadedWeapon(def).also { it.magCount = (it.magCount * 0.6f).toInt() }
        else ItemStack(def, (if (def === Catalog.MONEY) (count * Tuning.LOOT_MONEY_SCALE).toInt().coerceAtLeast(1) else count).coerceAtMost(def.maxStack))

    fun fillBox(rng: Random, box: LootBox, rich: Boolean, area: String? = null) {
        val t = tableFor(box.kind, area)
        if (t.isEmpty()) return
        val n = 1 + rng.nextInt(if (rich) 3 else 2)
        repeat(n) {
            var en = pick(rng, t)
            // A rich box leans to the better of two draws, but never to the dear things: those stay rare everywhere.
            if (rich) { val alt = pick(rng, t); if (alt.def.price > en.def.price && alt.def.price < Tuning.LOOT_DEAR_PRICE) en = alt }
            val s = makeStack(en.def, en.min + rng.nextInt(en.max - en.min + 1))
            s.foundInRaid = true
            box.grid.add(s)
        }
    }

    // ── Raid setup ─────────────────────────────────────────────────────────

    /** Builds a ready-to-play raid around an already-equipped [player]. */
    fun newRaid(map: GameMap, player: Actor, rng: Random = Random(System.nanoTime()), forecast: Forecast? = null): World {
        map.resetDoors()
        // A forecast decides the random numbers too, so the raid is the one the radio described.
        val rng = if (forecast != null) Random(forecast.seed) else rng
        val w = World(map, rng)
        val first = forecast?.first == true
        val spawn = if (first) Tuning.FIRST_RAID_START else map.playerSpawns[(forecast?.spawnIndex ?: rng.nextInt(map.playerSpawns.size)) % map.playerSpawns.size]
        player.x = spawn.first; player.y = spawn.second
        w.player = player
        w.addActor(player)
        if (forecast != null) w.applyForecast(forecast) else w.rollExtracts()
        for (spot in map.containers) {
            // The first building is always worth the walk: its boxes are all there in the first raid.
            val share = if (first && map.areaAt(spot.x, spot.y) == Tuning.FIRST_RAID_RICH_AREA) 1f else Tuning.LOOT_BOX_SHARE
            if (rng.nextFloat() > spot.spawnChance * share) continue
            val b = LootBox(w.newId(), spot.kind, spot.x, spot.y)
            fillBox(rng, b, spot.rich, map.areaAt(spot.x, spot.y))
            w.boxes += b
        }
        // Scavs: one per route (shuffled) up to START_SCAVS, starting away from the player.
        val routes = map.scavRoutes.shuffled(rng).filter { r -> dist(r[0].first, r[0].second, player.x, player.y) > 25f }
        for (i in 0 until minOf(if (first) Tuning.FIRST_RAID_WADERS else START_SCAVS, routes.size)) spawnScav(w, routes[i])
        // The first raid has one more, on a short route in sight of the start, walking away: the player's first sight of a man is one he can take his time over.
        if (first) map.scavRoutes.filter { r -> dist(r[0].first, r[0].second, player.x, player.y) in Tuning.FIRST_RAID_NEAR_MIN..Tuning.FIRST_RAID_NEAR_MAX }
            .minByOrNull { r -> dist(r[0].first, r[0].second, player.x, player.y) }?.let { spawnScav(w, it) }
        // Runners stand at spawns far from the player; in the first raid they arrive only after a few quiet minutes.
        if (first) { w.firstRaid = true; w.runnersLeft = Tuning.FIRST_RAID_RUNNERS; w.runnersAt = Tuning.FIRST_RAID_NO_RUNNERS_SEC }
        else spawnRunners(w, START_PMCS)
        if (w.keeperOut) Lockkeeper.spawn(w)
        return w
    }

    private val scavNames = listOf("Grisha", "Tolik", "Vovan", "Lyokha", "Sanya", "Zhenka", "Pashka", "Kolyan", "Dima", "Stas", "Borya", "Fedya", "Yura", "Misha")
    private val pmcNames = listOf("Viper", "Kodiak", "Ghost", "Hound", "Wraith", "Talon", "Rook", "Saber", "Nomad", "Havoc")

    fun spawnScav(w: World, route: List<Pair<Float, Float>>): Actor {
        val rng = w.rng
        val a = Actor(w.newId(), scavNames[rng.nextInt(scavNames.size)] + " (${Faction.SCAV.label})", Faction.SCAV, route[0].first, route[0].second)
        a.health = Health(0.85f)
        val e = a.equipment
        val gun = listOf(Catalog.P9 to 3.5f, Catalog.ROOK to 3f, Catalog.KORD to 1.2f, Catalog.VK74 to 0.8f, Catalog.BOAR to 0.3f).let { weighted(rng, it) }
        val wep = ItemStack.loadedWeapon(gun)
        e.equip(wep)
        if (rng.nextFloat() < 0.5f) e.equip(ItemStack(Catalog.RIG_CHEST))
        if (rng.nextFloat() < 0.35f) e.equip(ItemStack(Catalog.VEST_SOFT).also { it.durability *= 0.6f + rng.nextFloat() * 0.4f })
        if (rng.nextFloat() < 0.3f) e.equip(ItemStack(Catalog.HELM_CAP))
        if (rng.nextFloat() < 0.25f) e.equip(ItemStack(if (rng.nextBoolean()) Catalog.BAG_SLING else Catalog.BAG_DAY))
        val ammo = wep.magAmmo!!
        give(e, ammo, wep.def.weapon!!.magSize * 2)
        if (rng.nextFloat() < 0.5f) e.pickUp(ItemStack(Catalog.BANDAGE))
        repeat(1 + rng.nextInt(2)) { val en = pick(rng, tableFor(ContainerKind.LOOSE, null)); e.pickUp(makeStack(en.def, en.min + rng.nextInt(en.max - en.min + 1))) }
        a.activeSlot = if (e[Slot.PRIMARY] != null) Slot.PRIMARY else Slot.HOLSTER
        a.brain = Brain(BrainProfile.SCAV, route)
        w.addActor(a)
        return a
    }

    fun spawnPmc(w: World, at: Pair<Float, Float>): Actor {
        val rng = w.rng
        val a = Actor(w.newId(), pmcNames[rng.nextInt(pmcNames.size)] + " (${Faction.PMC.label})", Faction.PMC, at.first, at.second)
        val e = a.equipment
        val gun = weighted(rng, listOf(Catalog.VK74 to 2.5f, Catalog.BOAR to 1.5f, Catalog.KESTREL to 0.8f, Catalog.STRELOK to 0.3f, Catalog.KORD to 1.5f))
        val cal = gun.weapon!!.caliber
        val ammo = Catalog.ammoFor(cal).let { list -> if (rng.nextFloat() < 0.2f) list.maxBy { it.price } else list.minBy { it.price } }
        e.equip(ItemStack.loadedWeapon(gun, ammo))
        e.equip(ItemStack.loadedWeapon(Catalog.P9))
        e.equip(ItemStack(weighted(rng, listOf(Catalog.VEST_POLICE to 2.5f, Catalog.VEST_CARRIER to 0.7f, Catalog.VEST_HEAVY to 0.06f))))
        e.equip(ItemStack(weighted(rng, listOf(Catalog.HELM_COMBAT to 0.7f, Catalog.HELM_HEAVY to 0.12f, Catalog.HELM_CAP to 2f))))
        e.equip(ItemStack(weighted(rng, listOf(Catalog.RIG_CHEST to 1f, Catalog.RIG_TAC to 1f))))
        e.equip(ItemStack(weighted(rng, listOf(Catalog.BAG_SLING to 1.5f, Catalog.BAG_DAY to 2f, Catalog.BAG_RAID to 0.25f))))
        give(e, ammo, gun.weapon!!.magSize * 3)
        give(e, Catalog.A9_FMJ, 16)
        if (rng.nextBoolean()) e.pickUp(ItemStack(Catalog.MEDKIT)); e.pickUp(ItemStack(Catalog.BANDAGE)); e.pickUp(ItemStack(Catalog.BANDAGE))
        e.pickUp(ItemStack(Catalog.MONEY, 1_000 + rng.nextInt(3_000)))
        repeat(1 + rng.nextInt(2)) { val en = pick(rng, tableFor(listOf(ContainerKind.JACKET, ContainerKind.PC, ContainerKind.LOOSE, ContainerKind.DUFFLE)[rng.nextInt(4)], null)); e.pickUp(makeStack(en.def, en.min + rng.nextInt(en.max - en.min + 1))) }
        a.brain = Brain(BrainProfile.PMC, w.map.scavRoutes[rng.nextInt(w.map.scavRoutes.size)])
        w.addActor(a)
        return a
    }

    /** Up to [n] Runners at spawns far from where the player is now. */
    fun spawnRunners(w: World, n: Int) {
        // Far enough that a Runner cannot be on the player in the first minute or two; if too few are that far, the farthest ones do.
        val far = w.map.pmcSpawns.sortedByDescending { dist(it.first, it.second, w.player.x, w.player.y) }
        val pmcSpots = (far.filter { dist(it.first, it.second, w.player.x, w.player.y) > Tuning.RUNNER_SPAWN_MIN_TILES }.shuffled(w.rng) +
            far.filter { dist(it.first, it.second, w.player.x, w.player.y) <= Tuning.RUNNER_SPAWN_MIN_TILES })
        for (i in 0 until minOf(n, pmcSpots.size)) spawnPmc(w, pmcSpots[i])
    }

    /** Mid-raid scav reinforcements at routes the player can't see. */
    fun scavWave(w: World) {
        val alive = w.actors.count { it.alive && it.faction == Faction.SCAV }
        if (alive >= START_SCAVS + 2) return
        val routes = w.map.scavRoutes.filter { r -> dist(r[0].first, r[0].second, w.player.x, w.player.y) > 30f }.shuffled(w.rng)
        routes.take(2 + w.rng.nextInt(2)).forEach { spawnScav(w, it) }
    }

    private fun <T> weighted(rng: Random, l: List<Pair<T, Float>>): T {
        var r = rng.nextFloat() * l.sumOf { it.second.toDouble() }.toFloat()
        for ((v, wgt) in l) { r -= wgt; if (r <= 0f) return v }
        return l.last().first
    }

    /** Default kit for a brand-new profile (and the fallback if the stash is empty). */
    fun starterKit(): List<ItemStack> = listOf(
        ItemStack.loadedWeapon(Catalog.VK74, Catalog.A545_FMJ),
        ItemStack.loadedWeapon(Catalog.P9, Catalog.A9_FMJ),
        ItemStack(Catalog.VEST_SOFT), ItemStack(Catalog.HELM_CAP),
        ItemStack(Catalog.RIG_CHEST), ItemStack(Catalog.BAG_SLING),
        ItemStack(Catalog.A545_FMJ, 60), ItemStack(Catalog.A545_FMJ, 30), ItemStack(Catalog.A9_FMJ, 16),
        ItemStack(Catalog.BANDAGE), ItemStack(Catalog.MEDKIT),
    )
}
