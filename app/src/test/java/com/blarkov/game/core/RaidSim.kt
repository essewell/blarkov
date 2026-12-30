package com.blarkov.game.core

import kotlin.random.Random

/** The three loadouts the balance report plays with. Built fresh every raid: stacks are mutable. */
internal enum class Kit(val label: String) {
    STARTER("starter"), MIDDLE("middle"), BEST("best");

    fun equipment(): Equipment = when (this) {
        STARTER -> starterEquipment()
        MIDDLE -> Equipment().also { e ->
            val c = Catalog
            e.pickUp(ItemStack.loadedWeapon(c.BOAR, c.A762_FMJ)); e.pickUp(ItemStack.loadedWeapon(c.P9, c.A9_FMJ))
            e.pickUp(ItemStack(c.VEST_CARRIER)); e.pickUp(ItemStack(c.HELM_COMBAT)); e.pickUp(ItemStack(c.RIG_TAC)); e.pickUp(ItemStack(c.BAG_DAY))
            e.pickUp(ItemStack(c.A762_FMJ, 60)); e.pickUp(ItemStack(c.A762_FMJ, 30)); e.pickUp(ItemStack(c.A9_FMJ, 16))
            e.pickUp(ItemStack(c.BANDAGE)); e.pickUp(ItemStack(c.BANDAGE)); e.pickUp(ItemStack(c.MEDKIT))
        }
        BEST -> Equipment().also { e ->
            val c = Catalog
            e.pickUp(ItemStack.loadedWeapon(c.KESTREL, c.A556_AP)); e.pickUp(ItemStack.loadedWeapon(c.P9, c.A9_AP))
            e.pickUp(ItemStack(c.VEST_HEAVY)); e.pickUp(ItemStack(c.HELM_HEAVY)); e.pickUp(ItemStack(c.RIG_TAC)); e.pickUp(ItemStack(c.BAG_RAID))
            e.pickUp(ItemStack(c.A556_AP, 60)); e.pickUp(ItemStack(c.A556_AP, 30)); e.pickUp(ItemStack(c.A9_AP, 16))
            e.pickUp(ItemStack(c.BANDAGE)); e.pickUp(ItemStack(c.BANDAGE)); e.pickUp(ItemStack(c.MEDKIT)); e.pickUp(ItemStack(c.MEDKIT)); e.pickUp(ItemStack(c.SURGERY))
            e.pickUp(ItemStack(c.SPLINT))
        }
    }
}

/** What one simulated raid came to. Everything the report needs, nothing the game needs. */
internal data class Outcome(
    val kit: Kit, val seed: Int, val first: Boolean,
    val status: RaidStatus, val seconds: Float,
    /** Price of what was found in the raid and is still on the player at the end (marks count at face value). 0 unless he got out. */
    val foundValue: Int,
    /** Value of what he got out with, by item id. */
    val lootBy: Map<String, Int>,
    val kills: Int, val waderKills: Int, val runnerKills: Int,
    val killer: HitRecord?, val killerName: String?, val killerFaction: Faction?,
    val bleedOut: Boolean,
    val stuck: Boolean, val stuckNote: String,
    val keeperOut: Boolean, val keeperMet: Boolean, val keeperKilled: Boolean, val killedByKeeper: Boolean,
    val hits: List<HitRecord>,
    val firstBarkToHit: List<Float>,
    val hitsWithoutBark: Int, val engagements: Int, val engagementsWithoutBark: Int,
    val deathWithoutBark: Boolean?,
    val bells: Int, val sluices: Int, val giveUps: Int,
    /** Why fights opened without a warning: never barked / barked but longer ago / barked too far off to see. */
    val unwarnedWhy: IntArray,
    val boxesLooted: Int, val bodiesLooted: Int, val leave: String,
    /** Where he fell (area name or "open ground"), "-" if he lived. */
    val diedAt: String = "-",
    val fromBoxes: Int = 0, val fromBodies: Int = 0,
    /** Found-in-raid units he got out with, by item id, and what the task log would count. */
    val units: Map<String, Int> = emptyMap(), val supply: Map<String, Int> = emptyMap(), val chandlerySearched: Int = 0, val carriedKg: Float = 0f, val exitId: String? = null,
) {
    val alive get() = status == RaidStatus.SURVIVED || status == RaidStatus.RUN_THROUGH
}

/** Plays whole raids headlessly with the [Autopilot], the way the game would, and counts what matters. */
internal object RaidSim {
    const val STEP = 1f / 60f
    /** A raid that has not ended this long after it should have is stuck. */
    private const val STUCK_CHECK_SEC = 40f
    private const val STUCK_MOVE_TILES = 1.5f
    private const val WARNING_WINDOW_SEC = 2f

    /** One raid on [map] (doors are reset). [raidsDone] picks the forecast rules: 0 is the first raid, 3+ may meet the Lockkeeper. */
    fun play(map: GameMap, kit: Kit, seed: Int, raidsDone: Int = 3, forceKeeper: Boolean = false, carried: Equipment = kit.equipment(), probe: ((World, Autopilot) -> Unit)? = null, probeEvery: Float = 30f): Outcome {
        val rng = Random(seed)
        val forecast = Forecast.roll(rng, map, raidsDone, keeperTaskActive = forceKeeper)
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        player.equipment.moveAllFrom(carried)
        player.activeSlot = if (player.equipment[Slot.PRIMARY] != null) Slot.PRIMARY else Slot.HOLSTER
        val w = Spawner.newRaid(map, player, Random(seed xor 0x5F3759DF), forecast)
        val pilot = Autopilot(rng = Random(seed * 31 + 7))
        w.autopilot = pilot
        val supply = HashMap<String, Int>()
        fun count(s: ItemStack) { supply.merge(s.def.id, s.count, Int::plus); s.grid?.items?.forEach { count(it.stack) } }
        w.boxes.forEach { b -> b.grid.items.forEach { count(it.stack) } }
        w.actors.filter { it !== player }.forEach { a -> a.equipment.slots.values.forEach { count(it) }; a.equipment.pockets.items.forEach { count(it.stack) } }

        var bells = 0; var sluices = 0; var giveUps = 0
        var stuck = false; var stuckNote = ""
        var probeAt = 0f
        var checkAt = STUCK_CHECK_SEC; var cx = player.x; var cy = player.y; var idle = 0; var looted = 0
        while (w.status == RaidStatus.IN_PROGRESS) {
            w.update(STEP)
            for (f in w.fx) when (f) { is Fx.Bell -> bells++; is Fx.SluiceOpen -> sluices++; is Fx.GiveUp -> giveUps++; else -> {} }
            w.fx.clear()
            if (probe != null && w.time >= probeAt) { probeAt += probeEvery; probe(w, pilot) }
            if (w.time >= checkAt) {
                checkAt += STUCK_CHECK_SEC
                val moved = dist(player.x, player.y, cx, cy)
                cx = player.x; cy = player.y
                val busy = w.extractingAt != null || w.openBox != null || w.openBody != null || player.healing || pilot.fighting
                // Working a small room (looting, listening, hiding) barely moves him; a stuck player does nothing at all.
                val worked = pilot.boxesLooted + pilot.bodiesLooted != looted
                looted = pilot.boxesLooted + pilot.bodiesLooted
                if (moved < STUCK_MOVE_TILES && !busy && !worked) idle++ else idle = 0
                if (idle >= 2 && !stuck) {
                    stuck = true
                    stuckNote = "t=${w.time.toInt()}s at ${"%.1f".format(player.x)},${"%.1f".format(player.y)} (${w.map.areaAt(player.x, player.y) ?: "open ground"}): ${pilot.debug()}"
                }
            }
        }
        if (w.status == RaidStatus.MIA && !stuck) { stuck = true; stuckNote = "ran out of time at ${w.time.toInt()}s: ${pilot.debug()}" }
        return outcome(w, pilot, kit, seed, forecast.first, stuck, stuckNote, bells, sluices, giveUps).copy(supply = supply)
    }

    private fun outcome(w: World, pilot: Autopilot, kit: Kit, seed: Int, first: Boolean, stuck: Boolean, note: String, bells: Int, sluices: Int, giveUps: Int): Outcome {
        val p = w.player
        val log = w.log
        val alive = w.status == RaidStatus.SURVIVED || w.status == RaidStatus.RUN_THROUGH
        val boss = w.actors.firstOrNull { it.isBoss }
        val lethal = log.hitsOnPlayer.lastOrNull { it.lethal }.takeIf { !p.alive }
        val killerActor = lethal?.let { l -> w.actors.firstOrNull { it.id == l.shooterId } }
        val barksBy = log.barks.groupBy { it.actorId }

        // A bark the player could see on his screen edge (ripple radius) counts as a warning.
        // The Lockkeeper's warning is the bell, which the whole map hears and which he rings once per BELL_COOLDOWN_SEC.
        fun warned(e: EngagementRecord): Boolean {
            val keeper = e.shooterId == boss?.id
            val window = if (keeper) Tuning.BELL_COOLDOWN_SEC else WARNING_WINDOW_SEC
            return barksBy[e.shooterId]?.any { it.time >= e.time - window && it.time <= e.time && (keeper || it.playerDistance <= Tuning.RIPPLE_BARK_RADIUS) } == true
        }
        val engagementsBy = log.engagements.groupBy { it.shooterId }
        fun engagementOf(h: HitRecord) = engagementsBy[h.shooterId]?.lastOrNull { it.time <= h.time + STEP }
        val unwarnedWhy = IntArray(5)
        var withoutBark = 0
        for (e in log.engagements) if (!warned(e)) {
            withoutBark++
            val gap = barksBy[e.shooterId]?.lastOrNull { it.time <= e.time }?.let { e.time - it.time }
            unwarnedWhy[when { gap == null -> 0; gap < 4f -> 1; gap < 8f -> 2; gap < 20f -> 3; else -> 4 }]++
        }
        fun hitUnwarned(h: HitRecord) = engagementOf(h)?.let { !warned(it) } ?: true
        val lethalWarned = lethal?.let { !hitUnwarned(it) }
        val firstBarkToHit = ArrayList<Float>()
        val seen = HashSet<Int>()
        for (h in log.hitsOnPlayer) {
            if (!seen.add(h.shooterId)) continue
            val bark = barksBy[h.shooterId]?.firstOrNull { it.kind == BarkKind.SPOTTED && it.time <= h.time } ?: continue
            firstBarkToHit += h.time - bark.time
        }
        val lootBy = if (alive) foundBy(p.equipment) else emptyMap()
        val found = lootBy.values.sum()
        val keeperKilled = log.kills.any { it.name == Lockkeeper.NAME }
        return Outcome(
            kit = kit, seed = seed, first = first, status = w.status, seconds = w.time, foundValue = found, lootBy = lootBy,
            kills = log.kills.size, waderKills = log.killsOf(Faction.SCAV), runnerKills = log.killsOf(Faction.PMC),
            killer = lethal, killerName = killerActor?.name ?: p.killedBy.takeIf { !p.alive }, killerFaction = lethal?.faction,
            bleedOut = !p.alive && lethal == null,
            stuck = stuck, stuckNote = note,
            keeperOut = w.keeperOut, keeperMet = bells > 0 || log.hitsOnPlayer.any { it.shooterId == boss?.id } || keeperKilled,
            keeperKilled = keeperKilled, killedByKeeper = lethal != null && boss != null && lethal.shooterId == boss.id,
            hits = log.hitsOnPlayer.toList(), firstBarkToHit = firstBarkToHit,
            hitsWithoutBark = log.hitsOnPlayer.count { hitUnwarned(it) }, engagements = log.engagements.size, engagementsWithoutBark = withoutBark,
            deathWithoutBark = lethalWarned?.let { !it },
            bells = bells, sluices = sluices, giveUps = giveUps, unwarnedWhy = unwarnedWhy, boxesLooted = pilot.boxesLooted, bodiesLooted = pilot.bodiesLooted, leave = pilot.leaveReason.ifEmpty { "-" },
            units = if (alive) foundUnits(p.equipment) else emptyMap(), chandlerySearched = log.searchedByArea["Chandlery"] ?: 0, carriedKg = log.carriedKg, exitId = log.exitId,
            fromBoxes = pilot.valueFromBoxes, fromBodies = pilot.valueFromBodies,
            diedAt = if (p.alive) "-" else (w.map.areaAt(p.x, p.y) ?: "open ground"),
        )
    }

    /** What a trader pays for [value] marks of [id]: gear and meds at Gravik's and Mira's 60%, anything else at the Broker's 45%, marks at face value. */
    fun sale(id: String, value: Int): Int {
        val cat = Catalog.find(id)?.category ?: return 0
        val rate = when {
            cat == Category.MONEY -> 1f
            cat in Traders.GRAVIK.buys || cat in Traders.MIRA.buys -> Traders.GRAVIK.buyRate
            else -> Traders.BROKER.buyRate
        }
        return (value * rate).toInt()
    }

    /** What the kit would fetch if sold: what a death costs. */
    fun resale(e: Equipment): Int {
        var sum = 0
        fun walk(s: ItemStack) { sum += sale(s.def.id, s.def.price * s.count); s.grid?.items?.forEach { walk(it.stack) } }
        e.slots.values.forEach { walk(it) }
        e.pockets.items.forEach { walk(it.stack) }
        return sum
    }

    /** Found-in-raid units on [e] by item id (contents included). */
    fun foundUnits(e: Equipment): Map<String, Int> {
        val out = HashMap<String, Int>()
        fun walk(s: ItemStack) { if (s.foundInRaid) out.merge(s.def.id, s.count, Int::plus); s.grid?.items?.forEach { walk(it.stack) } }
        e.slots.values.forEach { walk(it) }
        e.pockets.items.forEach { walk(it.stack) }
        e.secure.items.forEach { walk(it.stack) }
        return out
    }

    /** Price of every found-in-raid thing on [e] by item id, without counting an item's contents twice. */
    fun foundBy(e: Equipment): Map<String, Int> {
        val out = HashMap<String, Int>()
        fun walk(s: ItemStack) {
            // As the result screen counts it: worn armor is worth less, loaded rounds count, contents are counted on their own.
            if (s.foundInRaid) out.merge(s.def.id, s.totalValue() - (s.grid?.items?.sumOf { it.stack.totalValue() } ?: 0), Int::plus)
            s.grid?.items?.forEach { walk(it.stack) }
        }
        e.slots.values.forEach { walk(it) }
        e.pockets.items.forEach { walk(it.stack) }
        e.secure.items.forEach { walk(it.stack) }
        return out
    }
}
