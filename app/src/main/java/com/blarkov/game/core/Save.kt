package com.blarkov.game.core

/**
 * Text save format. One line per fact; the first line is always `BLARKOV1` and the last `end`.
 *   item <depth> <x> <y> <defId> <count> <rot> <durability> <mag> <magAmmo|-> <mode> [<foundInRaid 0|1>]
 * Sections: stash, slot <SLOT>, pockets, secure; children of an item are indented by depth.
 *
 * Rules that keep every older save loadable, and an older app able to read a newer save:
 *  - Existing lines never change meaning. New facts are new line kinds, or optional trailing fields.
 *  - A reader skips line kinds it does not know, and ids it does not know (items, tasks, stations, moods).
 *  - New lines come before `end`, so a cut-short save is still recognised as cut short.
 *
 * New in this version:
 *   hideout <shelves> <strongbox> <bench> <stove> <radio>   levels, in [Station] order
 *   meal <stamina>                                          bonus waiting for the next raid
 *   forecast <seed> <moodId> <spawnIndex> <keeper 0|1> <exitId,exitId|-> [<first 0|1>]
 *   task <id> <ACTIVE|DONE> <p0,p1,...>
 *   filled <traderId> ...                                   standing orders done this cycle
 *   lore <key>
 */
object ProfileCodec {
    private const val MAGIC = "BLARKOV1"

    fun encode(p: Profile): String = buildString {
        appendLine(MAGIC)
        appendLine("money ${p.roubles}")
        appendLine("stats ${p.xp} ${p.raids} ${p.survived} ${p.deaths} ${p.kills}")
        appendLine("hideout " + Station.values().joinToString(" ") { p.hideout.level(it).toString() })
        if (p.meal > 0) appendLine("meal ${p.meal}")
        if (!p.hints) appendLine("hints 0")
        p.forecast?.let { f -> appendLine("forecast ${f.seed} ${f.mood.id} ${f.spawnIndex} ${if (f.keeperOut) 1 else 0} ${f.openChanceExits.sorted().joinToString(",").ifEmpty { "-" }} ${if (f.first) 1 else 0}") }
        for (st in p.taskLog.states.values) appendLine("task ${st.id} ${st.status.name} ${st.progress.joinToString(",")}")
        if (p.taskLog.filledOrders.isNotEmpty()) appendLine("filled " + p.taskLog.filledOrders.sorted().joinToString(" "))
        for (key in p.lore) appendLine("lore $key")
        appendLine("stash"); grid(this, p.stash, 0)
        for ((slot, s) in p.loadout.slots) { appendLine("slot ${slot.name}"); item(this, s, 0, 0, 0) }
        appendLine("pockets"); grid(this, p.loadout.pockets, 0)
        appendLine("secure"); grid(this, p.loadout.secure, 0)
        appendLine("end")
    }

    /**
     * The save to write when a raid starts: as if it were lost, so a killed app loses the gear but not the lockbox. [secure]
     * is what the raid's lockbox holds. The in-memory [p] is left exactly as it was.
     */
    fun encodeLostRaid(p: Profile, secure: List<Placed>): String {
        secure.forEach { p.loadout.secure.placeAt(it.stack, it.x, it.y) }
        // Losing the first raid gives the kit back once, so a killed app must find it in the save, not only the in-memory copy.
        val rescue = p.firstRaidRescue(secure.map { it.stack })
        val slotsAdded = ArrayList<Slot>(); val pocketsAdded = ArrayList<ItemStack>()
        rescue?.let { r ->
            for ((slot, s) in r.slots) if (p.loadout.slots[slot] == null) { p.loadout.slots[slot] = s; slotsAdded += slot }
            for (pl in r.pockets.items) if (p.loadout.pockets.placeAt(pl.stack, pl.x, pl.y)) pocketsAdded += pl.stack
        }
        val raids = p.raids; val deaths = p.deaths; val forecast = p.forecast; val meal = p.meal; val filled = p.taskLog.filledOrders.toList()
        p.raids++; p.deaths++
        // The raid is under way: its forecast, meal and filled orders are spent, and what it counts waits until it ends.
        p.forecast = null; p.meal = 0; p.taskLog.filledOrders.clear()
        return try { encode(p) } finally {
            p.raids = raids; p.deaths = deaths; p.forecast = forecast; p.meal = meal; p.taskLog.filledOrders.addAll(filled)
            p.loadout.secure.clear()
            slotsAdded.forEach { p.loadout.slots.remove(it) }
            pocketsAdded.forEach { p.loadout.pockets.remove(it) }
        }
    }

    private fun grid(sb: StringBuilder, g: Grid, depth: Int) { for (pl in g.items) item(sb, pl.stack, depth, pl.x, pl.y) }

    private fun item(sb: StringBuilder, s: ItemStack, depth: Int, x: Int, y: Int) {
        sb.append("item $depth $x $y ${s.def.id} ${s.count} ${if (s.rotated) 1 else 0} ${s.durability} ${s.magCount} ${s.magAmmo?.id ?: "-"} ${s.modeIndex} ${if (s.foundInRaid) 1 else 0}\n")
        s.grid?.let { grid(sb, it, depth + 1) }
    }

    /** Parses a save. Returns null if it isn't a Blarkov save, or is cut short (no end marker). */
    fun decode(text: String): Profile? {
        val lines = text.lines()
        if (lines.firstOrNull() != MAGIC || lines.none { it.trim() == "end" }) return null
        val p = Profile()
        // The stash and lockbox must be their full size before any item is placed in them.
        lines.firstOrNull { it.startsWith("hideout ") }?.let { readHideout(p, it) }
        p.applyHideout()
        var section: String? = null
        var slot: Slot? = null
        // Stack of containers by depth: [0] = the section's grid, deeper = item grids.
        val parents = ArrayList<Grid?>()
        // Children of an item we could not read (unknown id) have nowhere to go: skip everything deeper than this.
        var skipBelow = Int.MAX_VALUE
        for (raw in lines.drop(1)) {
            val t = raw.trim().split(" ")
            when (t[0]) {
                "money" -> p.roubles = t.getOrNull(1)?.toLongOrNull() ?: p.roubles
                "stats" -> { p.xp = t[1].toInt(); p.raids = t[2].toInt(); p.survived = t[3].toInt(); p.deaths = t[4].toInt(); p.kills = t[5].toInt() }
                "meal" -> p.meal = t.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                "hints" -> p.hints = t.getOrNull(1) != "0"
                "forecast" -> readForecast(p, t)
                "task" -> readTask(p, t)
                "filled" -> p.taskLog.filledOrders += t.drop(1).filter { it.isNotEmpty() }
                "lore" -> t.getOrNull(1)?.let { p.lore += it }
                "stash" -> { section = "stash"; skipBelow = Int.MAX_VALUE; parents.clear(); parents.add(p.stash) }
                "pockets" -> { section = "pockets"; skipBelow = Int.MAX_VALUE; parents.clear(); parents.add(p.loadout.pockets) }
                "secure" -> { section = "secure"; skipBelow = Int.MAX_VALUE; parents.clear(); parents.add(p.loadout.secure) }
                "slot" -> { section = "slot"; skipBelow = Int.MAX_VALUE; slot = Slot.values().firstOrNull { it.name == t.getOrNull(1) }; parents.clear(); parents.add(null) }
                "item" -> {
                    if (t.size < 11) continue
                    val depth = t[1].toInt(); val x = t[2].toInt(); val y = t[3].toInt()
                    if (depth > skipBelow) continue
                    skipBelow = Int.MAX_VALUE
                    val def = Catalog.find(t[4])
                    if (def == null) { skipBelow = depth; continue }
                    val s = ItemStack(def, t[5].toInt().coerceIn(1, def.maxStack))
                    s.rotated = t[6] == "1"
                    s.durability = t[7].toFloat()
                    s.magCount = t[8].toInt()
                    s.magAmmo = if (t[9] == "-") null else Catalog.find(t[9])
                    if (s.magAmmo == null) s.magCount = 0
                    s.modeIndex = t[10].toInt()
                    s.foundInRaid = t.getOrNull(11) == "1"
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

    private fun readHideout(p: Profile, line: String) {
        val t = line.trim().split(" ").drop(1)
        Station.values().forEachIndexed { i, s -> t.getOrNull(i)?.toIntOrNull()?.let { p.hideout.setLevel(s, it) } }
    }

    private fun readForecast(p: Profile, t: List<String>) {
        val seed = t.getOrNull(1)?.toIntOrNull() ?: return
        val mood = t.getOrNull(2)?.let { Mood.byId(it) } ?: return
        val spawn = t.getOrNull(3)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val keeper = t.getOrNull(4) == "1"
        val exits = t.getOrNull(5)?.split(",")?.filter { it.isNotEmpty() && it != "-" }?.toSet() ?: emptySet()
        p.forecast = Forecast(seed, mood, exits, keeper, spawn, first = t.getOrNull(6) == "1")
    }

    private fun readTask(p: Profile, t: List<String>) {
        val def = Tasks.get(t.getOrNull(1) ?: return) ?: return
        val status = TaskStatus.values().firstOrNull { it.name == t.getOrNull(2) } ?: return
        val progress = IntArray(def.objectives.size)
        t.getOrNull(3)?.split(",")?.forEachIndexed { i, v -> if (i < progress.size) progress[i] = v.toIntOrNull()?.coerceIn(0, def.objectives[i].target) ?: 0 }
        p.taskLog.states[def.id] = TaskState(def.id, status, progress)
    }
}
