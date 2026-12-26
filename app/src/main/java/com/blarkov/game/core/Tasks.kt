package com.blarkov.game.core

import kotlin.random.Random

/**
 * One thing a task asks for. [target] is the count to reach. Progress is counted in the raid and only kept if you get out,
 * except where [keepsOnDeath] is true (kills). [HandIn] is not counted in a raid: it reads what you hold.
 */
/** "a Field medkit", "an Antiseptic": one thing, said in a sentence. */
internal fun withArticle(name: String) = (if (name.first().lowercaseChar() in "aeiou") "an " else "a ") + name

sealed class Objective(val text: String, val target: Int, val keepsOnDeath: Boolean = false) {
    /** Leave Brackwater alive, by any exit. */
    object LeaveAlive : Objective("Leave Brackwater alive", 1)

    /** Search [n] containers to the end in [area], over any number of raids. */
    class Search(val area: String, n: Int) : Objective("Search $n containers in the $area", n)

    /** Hold [n] found-in-raid [itemId], in the stash or on the loadout. They are handed in when the task is completed. */
    class HandIn(val itemId: String, n: Int) : Objective("Bring ${if (n == 1) withArticle(Catalog.get(itemId).name) else Words.counted(Catalog.get(itemId), n)}", n)

    /**
     * Kill [n] of [faction] (or the one named [named]). With [weapons], only kills made with one of those weapon ids count.
     * Kills always count, even if you do not get out.
     */
    class Kill(val faction: Faction, n: Int, text: String, val weapons: Set<String>? = null, val named: String? = null) :
        Objective(text, n, keepsOnDeath = true)

    /** Stand in every one of [areas] in a single raid and get out. */
    class VisitAll(val areas: List<String>, text: String) : Objective(text, 1)

    /** Leave by exit [exitId] carrying at least [n] of [itemId]. */
    class LeaveWith(val exitId: String, val itemId: String, n: Int, text: String) : Objective(text, 1) {
        val needed = n
    }

    /** Turn the sluice wheel and leave by exit [exitId] in the same raid. */
    class WheelAndLeave(val exitId: String, text: String) : Objective(text, 1)

    /** Leave carrying more than [kg]. */
    class CarryOut(val kg: Float, text: String) : Objective(text, 1)
}

data class Reward(
    val marks: Int = 0,
    val xp: Int = 0,
    val items: List<Pair<String, Int>> = emptyList(),
    /** Something the player is told or shown, kept in the save under this key ("last_page"). */
    val lore: String? = null,
) {
    fun text(): String = buildList {
        if (marks > 0) add(Words.marks(marks))
        if (xp > 0) add("$xp xp")
        items.forEach { (id, n) -> add(Words.counted(Catalog.get(id), n)) }
        if (lore != null) add("the last page")
    }.joinToString(", ")
}

/** [offer], [waiting] and [done] are what the trader says: two sentences at most, art bible section 11. */
class TaskDef(
    val id: String, val traderId: String, val title: String,
    val objectives: List<Objective>, val reward: Reward,
    val offer: String, val waiting: String, val done: String,
)

enum class TaskStatus { ACTIVE, DONE }

class TaskState(val id: String, var status: TaskStatus, val progress: IntArray)

/** One line of "what changed in this raid" for the result screen. */
data class TaskChange(
    val taskId: String, val title: String, val objective: String, val before: Int, val after: Int, val target: Int,
    /** True when every objective of the task is now met: go and see the trader. */
    val readyToHandIn: Boolean,
)

/** What a trader wants this raid cycle, for marks, once a task from each trader is done. */
data class StandingOrder(val traderId: String, val item: ItemDef, val count: Int, val marks: Int)

/** Accepted and finished tasks, and the standing orders already filled this cycle. Part of the [Profile] and the save. */
class TaskLog {
    val states = LinkedHashMap<String, TaskState>()
    val filledOrders = HashSet<String>()

    fun state(id: String): TaskState? = states[id]
    fun isDone(id: String) = states[id]?.status == TaskStatus.DONE
    val doneCount get() = states.values.count { it.status == TaskStatus.DONE }
}

object Tasks {
    private const val ORDER_MULT = 1.6f
    private const val SLACK_NEEDS_DONE = 9
    /** Heavier than this is never asked for in a standing order. */
    private const val ORDER_MAX_WEIGHT = 5f

    private const val CHANDLERY = "Chandlery"
    private const val HOSTEL_N = "Seamen's Hostel, north house"
    private const val HOSTEL_S = "Seamen's Hostel, south house"
    private const val EEL_PUNT = "boat"
    private const val SLUICE_GATE = "railgate"
    private const val LOCKKEEPER = "The Lockkeeper"
    private const val HEAVY_KG = 35f

    /** Stands among the filled orders, and is saved and cleared with them: the player killed a Wader who had given up, and Mira settles nothing until the next raid. */
    internal const val MIRA_HEARD = "mira_heard"

    private fun hand(id: String, n: Int) = Objective.HandIn(id, n)
    private fun items(vararg p: Pair<String, Int>) = p.toList()

    val all: List<TaskDef> = listOf(
        TaskDef("t_firstout", "gravik", "Get your feet wet", listOf(Objective.LeaveAlive),
            Reward(marks = 5_000, items = items("a_545_fmj" to 60)),
            "Go in, come out. That is all I want to see. Walk to the Toll Arch and stand in it.",
            "Still here? The Arch is west. Stand in it until the lamp goes out.",
            "Dry enough. Take the ammunition, it is not a gift, it is a start."),
        TaskDef("t_shelves", "broker", "Stock take", listOf(Objective.Search(CHANDLERY, 6)),
            Reward(xp = 200, items = items("k_station" to 1)),
            "The Chandlery shelves have not been counted since the Authority left. Open six boxes there and tell me what is in them.",
            "Six boxes. Open them all the way, a glance is not a count.",
            "Good enough. The back room key is yours. I never gave it to you."),
        TaskDef("t_bandage", "mira", "Clean linen", listOf(hand("m_bandage", 3), hand("m_kit", 1)),
            Reward(marks = 6_000, items = items("m_surgery" to 1)),
            "I am short of linen and short of kits. Bring three Bandages and a Field medkit that you found out there.",
            "Three Bandages and one Field medkit, found in a raid. Mine are all spoken for.",
            "That will keep three people on their feet. Here is something for the next one who will not."),
        TaskDef("t_waders", "gravik", "Thin the reeds", listOf(Objective.Kill(Faction.SCAV, 6, "Put down 6 Waders")),
            Reward(items = items("w_rook" to 1, "a_12_buck" to 40)),
            "The Waders have got bold. Six of them should make the rest think again.",
            "Count again. Six, and I will know if you are guessing.",
            "That is quiet enough. Take the Rook-12, and mind the pump."),
        TaskDef("t_hostel", "mira", "Bed count",
            listOf(Objective.VisitAll(listOf(HOSTEL_N, HOSTEL_S), "Visit both hostel houses in one raid and get out")),
            Reward(marks = 8_000, items = items("rig_tac" to 1)),
            "I need to know if anyone is still sleeping in the Seamen's Hostel. Look in both houses, north and south, and come back.",
            "Both houses, in one go. Half a look tells me nothing.",
            "Empty, then. I am glad and sorry in equal parts. The rig was somebody's."),
        TaskDef("t_eel", "broker", "Eelman's due", listOf(Objective.LeaveWith(EEL_PUNT, "v_eelskins", 2, "Leave by Eelman's Punt with 2 Bundles of eel skins")),
            Reward(marks = 12_000, items = items("bag_day" to 1)),
            "The Eelman wants 7,000 mk for the crossing, and I want him sweetened. Carry the marks and two bundles of eel skins to his Punt and leave that way.",
            "Two bundles, 7,000 mk in your bag, and the Punt. He counts both himself.",
            "He was satisfied. That is rarer than you think. The pack is for the trouble."),
        TaskDef("t_office", "broker", "Double entry", listOf(hand("v_ledger", 2)),
            Reward(marks = 15_000, items = items("k_dorm104" to 1)),
            "Somebody kept two sets of books at the Tally Office. I would like both. Bring two Tally ledgers.",
            "Two ledgers, from the Tally Office or the hostel. Found, not bought.",
            "Same hand, different sums. Interesting. Here is a key for your curiosity."),
        TaskDef("t_wheel", "gravik", "Turn the wheel",
            listOf(Objective.WheelAndLeave(SLUICE_GATE, "Turn the sluice wheel and leave by the Sluice Gate")),
            Reward(items = items("w_kord" to 1, "a_9_ap" to 120)),
            "The Sluice Gate has not opened in years. Turn the wheel at the Pump House and leave by it.",
            "The wheel first, then the Gate. In that order, in one raid.",
            "You made the whole Quay shake. Good. Take the Adder, it likes a short fight."),
        TaskDef("t_runner", "gravik", "Professional courtesy",
            listOf(Objective.Kill(Faction.PMC, 3, "Put down 3 Runners"),
                Objective.Kill(Faction.PMC, 1, "One of them with a Heron or a Rook-12", weapons = setOf("w_strelok", "w_rook"))),
            Reward(marks = 20_000, items = items("ar_carrier" to 1)),
            "Runners carry the good steel, and they think no one is counting. Three of them, and one by the Heron or the Rook-12, as a courtesy.",
            "Three Runners, one of them to a Heron or Rook-12. Do not argue the arithmetic with me.",
            "Politely done. The plate carrier was his, now it is yours."),
        TaskDef("t_cold", "mira", "Cold chain", listOf(hand("v_scanner", 1)),
            Reward(marks = 25_000, items = items("h_combat" to 1)),
            "The Cold Store had a Barometer that ran the whole cold chain. I want it, and I want it undamaged.",
            "A Barometer from the Cold Store. It is a small brass thing, you will know it.",
            "Still ticking. The doctors will be glad of it. Here is a helmet, it has been useful before."),
        TaskDef("t_heavy", "broker", "Heavy water", listOf(Objective.CarryOut(HEAVY_KG, "Get out carrying more than 35 kg")),
            Reward(marks = 15_000, items = items("bag_raid" to 1)),
            "I would like to see a man leave with more than he arrived with. Thirty-five kilos, out the door, on your own legs.",
            "More than thirty-five kilos, and out the door. I weigh it myself.",
            "You are breathing hard. The pack is good, you will need it."),
        TaskDef("t_slack", "gravik", "Slack water",
            listOf(Objective.Kill(Faction.KEEPER, 1, "Put down the Lockkeeper", named = LOCKKEEPER), hand("v_tidebook", 1)),
            Reward(items = items("w_kestrel" to 1, "ar_heavy" to 1), lore = "last_page"),
            "He still keeps the sluices for people who are not coming back. Put him down and bring me his Tide book.",
            "The Lockkeeper walks, he never runs. Bring the book, and be alive to carry it.",
            "So the tide has turned. The Kestrel and the plates are the Authority's last gift. His last page is yours too: \"Nobody came to relieve me, so I keep the sluices until somebody does.\""),
    )

    /** Does any task ask for [def] to be brought or carried out? */
    fun wants(def: ItemDef): Boolean = all.any { t -> t.objectives.any { (it is Objective.HandIn && it.itemId == def.id) || (it is Objective.LeaveWith && it.itemId == def.id) } }

    private val byId = all.associateBy { it.id }
    fun get(id: String): TaskDef? = byId[id]
    fun forTrader(traderId: String) = all.filter { it.traderId == traderId }

    /** Open from the start; every other task opens when the one before it for the same trader is done. */
    private val firstOfTrader = setOf("t_firstout", "t_shelves", "t_bandage")

    /** Is [def] open to take: not taken, not done, and its turn has come? */
    fun isOpen(p: Profile, def: TaskDef): Boolean {
        if (p.taskLog.state(def.id) != null) return false
        if (def.id == "t_slack") return p.taskLog.doneCount >= SLACK_NEEDS_DONE
        if (def.id in firstOfTrader) return true
        val line = forTrader(def.traderId)
        val i = line.indexOf(def)
        return i > 0 && p.taskLog.isDone(line[i - 1].id)
    }

    /** Tasks a trader can give now. */
    fun available(p: Profile, traderId: String): List<TaskDef> = forTrader(traderId).filter { isOpen(p, it) }

    fun active(p: Profile): List<TaskDef> = p.taskLog.states.values.filter { it.status == TaskStatus.ACTIVE }.mapNotNull { byId[it.id] }
    fun done(p: Profile): List<TaskDef> = p.taskLog.states.values.filter { it.status == TaskStatus.DONE }.mapNotNull { byId[it.id] }

    fun accept(p: Profile, id: String): String? {
        val def = byId[id] ?: return "No such task."
        if (!isOpen(p, def)) return "Not open yet."
        p.taskLog.states[id] = TaskState(id, TaskStatus.ACTIVE, IntArray(def.objectives.size))
        // The forecast already rolled does not know the keeper must walk now; roll it again for the next raid.
        if (id == "t_slack") p.forecast = null
        return null
    }

    /** Current progress of objective [i] of an accepted task. Hand-ins read what the player holds. */
    fun progress(p: Profile, def: TaskDef, i: Int): Int {
        val o = def.objectives[i]
        val st = p.taskLog.state(def.id) ?: return 0
        if (st.status == TaskStatus.DONE) return o.target
        return if (o is Objective.HandIn) minOf(o.target, p.countFir(Catalog.get(o.itemId))) else minOf(o.target, st.progress[i])
    }

    fun isMet(p: Profile, def: TaskDef) = def.objectives.indices.all { progress(p, def, it) >= def.objectives[it].target }

    /** Hands in the items, pays the reward and marks the task done. Returns a plain error text, or null on success. */
    fun complete(p: Profile, id: String): String? {
        val def = byId[id] ?: return "No such task."
        val st = p.taskLog.state(id) ?: return "You have not taken that one."
        if (st.status == TaskStatus.DONE) return "Already settled."
        if (!isMet(p, def)) return "Not finished yet."
        if (def.traderId == "mira" && MIRA_HEARD in p.taskLog.filledOrders) return "Mira heard about the Wader. Not until you have been out again."
        val prizes = def.reward.items.flatMap { (itemId, n) -> reward(itemId, n) }
        // Hand in first, so the room the items leave can hold the prizes; if the stash cannot take them, every stack goes back as it was.
        val undo = (listOf(p.stash) + p.loadout.carryGrids(true)).map { it.snapshot() }
        for (o in def.objectives.filterIsInstance<Objective.HandIn>()) p.takeFir(Catalog.get(o.itemId), o.target)
        if (!prizes.all { p.stash.tryAdd(it) }) {
            undo.forEach { it() }
            return "Stash is full."
        }
        p.roubles += def.reward.marks
        p.xp += def.reward.xp
        def.reward.lore?.let { p.lore += it }
        st.status = TaskStatus.DONE
        return null
    }

    /** A reward of [n] units comes as as many stacks as it takes: the promise is the total, not what one cell holds. */
    private fun reward(itemId: String, n: Int): List<ItemStack> {
        val d = Catalog.get(itemId)
        if (d.weapon != null) return listOf(ItemStack.loadedWeapon(d))
        return (0 until (n + d.maxStack - 1) / d.maxStack).map { i -> ItemStack(d, minOf(d.maxStack, n - i * d.maxStack)) }
    }

    /**
     * Applies one raid to every accepted task. [alive] is whether the player got out; [carried] is what they had on then.
     * Returns what changed, for the result screen. Call before the carried gear moves to the loadout.
     */
    fun applyRaid(p: Profile, log: RaidLog, alive: Boolean, carried: Equipment): List<TaskChange> {
        val changes = ArrayList<TaskChange>()
        for (st in p.taskLog.states.values) {
            if (st.status != TaskStatus.ACTIVE) continue
            val def = byId[st.id] ?: continue
            if (log.goodwillLost && def.traderId == "mira") continue // she heard what happened to the Wader
            val before = def.objectives.mapIndexed { i, o -> if (o is Objective.HandIn) minOf(o.target, Catalog.get(o.itemId).let { p.countFir(it) + (p.carriedFir[it] ?: 0) }) else progress(p, def, i) }
            val wasReady = def.objectives.indices.all { before[it] >= def.objectives[it].target }
            def.objectives.forEachIndexed { i, o ->
                if (o is Objective.HandIn) return@forEachIndexed
                if (alive || o.keepsOnDeath) st.progress[i] = minOf(o.target, st.progress[i] + gained(o, log, alive, carried))
            }
            // The carried gear is not on the loadout yet, so hand-ins must be counted with it.
            val ready = isMetWith(p, def, carried)
            val start = changes.size
            def.objectives.forEachIndexed { i, o ->
                val after = if (o is Objective.HandIn) minOf(o.target, p.countFir(Catalog.get(o.itemId)) + carriedFir(carried, o.itemId)) else progress(p, def, i)
                // Less than before is a hand-in lost with the kit: the result lists what was lost, this is about what was done.
                if (after > before[i]) changes += TaskChange(def.id, def.title, o.text, before[i], after, o.target, ready)
            }
            if (ready && !wasReady && changes.size == start) {
                val o = def.objectives.last()
                changes += TaskChange(def.id, def.title, o.text, o.target, o.target, o.target, true)
            }
        }
        return changes
    }

    private fun carriedFir(e: Equipment, itemId: String) = e.allStacks().filter { it.def.id == itemId && it.foundInRaid }.sumOf { it.count }

    private fun isMetWith(p: Profile, def: TaskDef, carried: Equipment): Boolean = def.objectives.indices.all { i ->
        val o = def.objectives[i]
        if (o is Objective.HandIn) p.countFir(Catalog.get(o.itemId)) + carriedFir(carried, o.itemId) >= o.target
        else progress(p, def, i) >= o.target
    }

    /** How much of [o] this one raid adds. */
    internal fun gained(o: Objective, log: RaidLog, alive: Boolean, carried: Equipment): Int = when (o) {
        Objective.LeaveAlive -> if (alive) 1 else 0
        is Objective.Search -> if (alive) log.searchedByArea[o.area] ?: 0 else 0
        is Objective.HandIn -> 0
        is Objective.Kill -> log.kills.count { k ->
            (o.named == null || k.name == o.named) && (o.named != null || k.faction == o.faction) && (o.weapons == null || k.weaponId in o.weapons)
        }
        is Objective.VisitAll -> if (alive && log.areasVisited.containsAll(o.areas)) 1 else 0
        is Objective.LeaveWith -> if (alive && log.exitId == o.exitId && carried.allStacks().filter { it.def.id == o.itemId }.sumOf { it.count } >= o.needed) 1 else 0
        is Objective.WheelAndLeave -> if (alive && log.wheelTurned && log.exitId == o.exitId) 1 else 0
        is Objective.CarryOut -> if (alive && log.exitId != null && log.carriedKg > o.kg) 1 else 0
    }

    // ── Standing orders ────────────────────────────────────────────────────

    /** Orders open once a task from each trader is done. */
    fun ordersOpen(p: Profile): Boolean = Traders.ALL.all { t -> forTrader(t.id).any { p.taskLog.isDone(it.id) } }

    /** What [traderId] wants this raid cycle, or null if orders are not open or it is filled. Same answer until the next raid. */
    fun standingOrder(p: Profile, traderId: String): StandingOrder? {
        if (!ordersOpen(p) || traderId in p.taskLog.filledOrders || (traderId == "mira" && MIRA_HEARD in p.taskLog.filledOrders)) return null
        val rng = Random(p.raids * 7919 + traderId.hashCode())
        val pool = Catalog.all.filter { it.category == Category.BARTER && it.weight <= ORDER_MAX_WEIGHT }
        val item = pool[rng.nextInt(pool.size)]
        val n = 2 + rng.nextInt(3)
        return StandingOrder(traderId, item, n, (item.price * ORDER_MULT * n).toInt())
    }

    fun fillOrder(p: Profile, traderId: String): String? {
        val o = standingOrder(p, traderId) ?: return "Nothing is wanted just now."
        if (p.stash.count(o.item) < o.count) return "Needs ${o.count} ${o.item.short} in the stash."
        p.stash.take(o.item, o.count)
        p.roubles += o.marks
        p.taskLog.filledOrders += traderId
        return null
    }

    /** The trader's line for an order. */
    fun orderLine(o: StandingOrder): String = when (o.traderId) {
        "gravik" -> "I will pay ${Words.marks(o.marks)} for ${o.count} ${o.item.short}. Do not ask what for."
        "mira" -> "I need ${o.count} ${o.item.short}, and I will give ${Words.marks(o.marks)} for them. Clean ones, please."
        else -> "${o.count} ${o.item.short}, ${Words.marks(o.marks)}. It is a fair price, and the offer ends with your next raid."
    }
}
