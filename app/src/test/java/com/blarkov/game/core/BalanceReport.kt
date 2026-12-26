package com.blarkov.game.core

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * The balance report: plays raids with the [Autopilot] and prints how fair and how rewarding the game is. It is not part
 * of the normal test run. Run it with
 *
 *     bash tools/heavy.sh gradle ./gradlew testDebugUnitTest -Pblarkov.balance=true [-Pblarkov.balance.raids=300] [-Pblarkov.balance.threads=1]
 *
 * and read the text it prints, or `app/build/balance/report.txt`. See docs/BALANCE.md for what the numbers mean.
 */
class BalanceReport {
    private val raids = System.getProperty("blarkov.balance.raids")?.toIntOrNull() ?: 300
    private val threads = System.getProperty("blarkov.balance.threads")?.toIntOrNull() ?: 1
    private val seed0 = System.getProperty("blarkov.balance.seed")?.toIntOrNull() ?: 1000

    @Test fun report() {
        assumeTrue("balance report: pass -Pblarkov.balance=true", System.getProperty("blarkov.balance") != null)
        val text = StringBuilder()
        fun line(s: String = "") { text.appendLine(s); println(s) }
        line("Blarkov balance report: $raids raids per kit, seeds from $seed0, autopilot at average skill")
        val pool = Executors.newFixedThreadPool(threads)
        try {
            val mapOf = ThreadLocal.withInitial { Brackwater.build() }
            fun runAll(kit: Kit, n: Int, raidsDone: Int, base: Int): List<Outcome> =
                (0 until n).map { i -> pool.submit(Callable { RaidSim.play(mapOf.get(), kit, base + i, raidsDone) }) }.map { it.get() }
            for (kit in Kit.values()) {
                val started = System.nanoTime()
                val o = runAll(kit, raids, raidsDone = 3, base = seed0 + kit.ordinal * 100_000)
                section(::line, kit, o)
                line("  (${(System.nanoTime() - started) / 1_000_000_000} s)")
            }
            val first = runAll(Kit.STARTER, maxOf(raids / 3, 30), raidsDone = 0, base = seed0 + 900_000)
            line()
            line("First raid (starter kit, Low Tide, 4 Waders, no Runners for 6 minutes), ${first.size} raids")
            line("  survival ${pct(first.count { it.alive }, first.size)}, mean length ${fmt(first.map { it.seconds / 60f }.average())} min, stuck ${first.count { it.stuck }}")
            line("  loot out after a survived raid: ${money(first.filter { it.alive }.map { it.foundValue })}")
        } finally { pool.shutdown() }
        File(System.getProperty("blarkov.repoRoot") ?: ".", "app/build/balance").also { it.mkdirs() }.resolve("report.txt").writeText(text.toString())
    }

    private fun section(line: (String) -> Unit, kit: Kit, o: List<Outcome>) {
        val alive = o.filter { it.alive }
        val dead = o.filter { it.status == RaidStatus.KIA }
        line("")
        line("=== ${kit.label} kit: ${o.size} raids ===")
        line("  survival      ${pct(alive.size, o.size)}   (got out ${pct(o.count { it.status == RaidStatus.SURVIVED }, o.size)}, left early ${pct(o.count { it.status == RaidStatus.RUN_THROUGH }, o.size)}, lost ${pct(dead.size, o.size)}, left behind ${pct(o.count { it.status == RaidStatus.MIA }, o.size)})")
        line("  raid length   mean ${fmt(o.map { it.seconds / 60.0 }.average())} min (survived ${fmt(alive.map { it.seconds / 60.0 }.average())});  all ${spread(o.map { it.seconds / 60f })} min;  survived ${spread(alive.map { it.seconds / 60f })} min;  lost ${spread(dead.map { it.seconds / 60f })} min")
        line("  loot out      survived raids: ${money(alive.map { it.foundValue })}; without the Lockkeeper's Tide book: ${money(alive.map { it.foundValue - (it.lootBy[Catalog.TIDEBOOK.id] ?: 0) })}")
        run {
            val by = HashMap<String, Long>(); alive.forEach { r -> r.lootBy.forEach { (k, v) -> by.merge(k, v.toLong(), Long::plus) } }
            val total = by.values.sum().coerceAtLeast(1)
            line("  loot made of  " + by.entries.sortedByDescending { it.value }.take(16).joinToString(", ") { "${Catalog.find(it.key)?.short ?: it.key} ${(100 * it.value / total)}%" })
        }
        run {
            val sales = o.map { r -> r.lootBy.entries.sumOf { RaidSim.sale(it.key, it.value) } }
            val perRaid = sales.average()
            val kitLoss = RaidSim.resale(kit.equipment())
            val net = perRaid - dead.size.toDouble() / o.size * kitLoss
            val level1 = Hideout.cost(Station.SHELVES, 1).marks
            val all = Station.values().sumOf { s -> (1..Hideout.MAX_LEVEL).sumOf { Hideout.cost(s, it).marks } }
            val last = Station.values().sumOf { Hideout.cost(it, Hideout.MAX_LEVEL).marks }
            line("  economy       a survived raid sells for ${money(alive.map { r -> r.lootBy.entries.sumOf { RaidSim.sale(it.key, it.value) } })} (= ${fmt(alive.map { r -> r.lootBy.entries.sumOf { RaidSim.sale(it.key, it.value) } }.average() / level1)} level 1 stations); " +
                "every raid brings ${String.format(Locale.ROOT, "%,d", perRaid.roundToInt())} mk, ${String.format(Locale.ROOT, "%,d", net.roundToInt())} mk after losing the ${String.format(Locale.ROOT, "%,d", kitLoss)} mk kit on a death")
            line("  task supply   items lying in a raid (boxes and bots) per hand-in, so raids of supply per item: " + listOf("v_ledger" to 2, "v_scanner" to 1, "m_bandage" to 3, "m_kit" to 1, "v_eelskins" to 2).joinToString(", ") { (id, n) ->
                val per = o.sumOf { r -> r.supply[id] ?: 0 }.toDouble() / o.size
                "${Catalog.get(id).short} x$n ${if (per <= 0.0) "never" else fmt(n / per)} raids"
            } + "; 6 Waders ${fmt(6 / o.map { it.waderKills }.average())}, 3 Runners ${fmt(3 / o.map { it.runnerKills }.average())}, 6 boxes in the Chandlery ${fmt(6 / o.map { it.chandlerySearched }.average())}, 35 kg out ${pct(o.count { it.alive && it.carriedKg > 35f }, o.size)} of raids")
            line("  pace          the three level 3 builds ($last mk) take ${fmt(last / perRaid)} raids, every build ($all mk) ${fmt(all / perRaid)} raids (before losses)")
        }
        line("  picked up     per raid ${money(o.map { it.fromBoxes })} from boxes; ${money(o.map { it.fromBodies })} from bodies (price, whether or not he got out with it)")
        line("  kills         per raid ${fmt(o.map { it.kills }.average())} (Waders ${fmt(o.map { it.waderKills }.average())}, Runners ${fmt(o.map { it.runnerKills }.average())}); boxes searched ${fmt(o.map { it.boxesLooted }.average())}")
        val byFaction = dead.groupingBy { it.killerFaction?.label ?: "bleeding out" }.eachCount().entries.sortedByDescending { it.value }
        line("  deaths by     ${byFaction.joinToString(", ") { "${it.key} ${pct(it.value, dead.size)}" }.ifEmpty { "none" }}")
        val byWeapon = dead.groupingBy { it.killer?.weaponId?.let { id -> Catalog.find(id)?.short ?: id } ?: "-" }.eachCount().entries.sortedByDescending { it.value }.take(5)
        line("  deaths with   ${byWeapon.joinToString(", ") { "${it.key} ${it.value}" }.ifEmpty { "none" }}")
        val dists = dead.mapNotNull { it.killer?.distance }
        line("  death range   ${spread(dists)} tiles (closest 10% / median / farthest 10%)")
        val hit = o.flatMap { it.firstBarkToHit }
        line("  bark to hit   first bark to first hit on the player: ${spread(hit)} s over ${hit.size} meetings")
        val hits = o.sumOf { it.hits.size }
        line("  unannounced   hits from a bot that had not barked in the 2 s before it opened fire: ${pct(o.sumOf { it.hitsWithoutBark }, hits)} of $hits; fights opened without a bark: ${pct(o.sumOf { it.engagementsWithoutBark }, o.sumOf { it.engagements })} of ${o.sumOf { it.engagements }}; of those: never barked ${o.sumOf { it.unwarnedWhy[0] }}, last bark 0-4 s before (too early) ${o.sumOf { it.unwarnedWhy[1] }}, 4-8 s ${o.sumOf { it.unwarnedWhy[2] }}, 8-20 s ${o.sumOf { it.unwarnedWhy[3] }}, over 20 s ${o.sumOf { it.unwarnedWhy[4] }}; deaths without a bark: ${pct(dead.count { it.deathWithoutBark == true }, dead.size)}")
        val k = o.filter { it.keeperOut }
        line("  Lockkeeper    out in ${k.size} raids: met ${k.count { it.keeperMet }}, killed ${k.count { it.keeperKilled }}, killed the player ${k.count { it.killedByKeeper }}; bells ${o.sumOf { it.bells }}, sluice opened ${o.sumOf { it.sluices }}, Waders gave up ${o.sumOf { it.giveUps }}")
        line("  why it left   " + alive.groupingBy { it.leave }.eachCount().entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${it.value}" } + ";  bodies looted ${fmt(o.map { it.bodiesLooted }.average())} per raid")
        val early = dead.filter { it.seconds < 150f }
        line("  early deaths  ${early.size} under 2.5 min (${pct(early.size, dead.size)} of deaths): ${early.groupingBy { it.diedAt }.eachCount().entries.sortedByDescending { it.value }.take(6).joinToString(", ") { "${it.key} ${it.value}" }}; by ${early.groupingBy { it.killerFaction?.label ?: "blood" }.eachCount().entries.joinToString(", ") { "${it.key} ${it.value}" }}")
        val stuck = o.filter { it.stuck }
        line("  stuck raids   ${stuck.size}")
        for (s in stuck.take(8)) line("    seed ${s.seed} (${s.status}): ${s.stuckNote}")
    }

    private fun pct(n: Int, of: Int) = if (of == 0) "-" else "${(100.0 * n / of).roundToInt()}%"
    private fun fmt(d: Double) = if (d.isNaN()) "-" else String.format(Locale.ROOT, "%.1f", d)
    /** 10th percentile / median / 90th percentile. */
    private fun spread(v: List<Float>): String {
        if (v.isEmpty()) return "-"
        val s = v.sorted()
        fun at(q: Double) = s[((s.size - 1) * q).roundToInt()]
        return "${fmt(at(0.1).toDouble())} / ${fmt(at(0.5).toDouble())} / ${fmt(at(0.9).toDouble())}"
    }
    private fun money(v: List<Int>): String =
        if (v.isEmpty()) "-" else "mean ${String.format(Locale.ROOT, "%,d", v.average().roundToInt())} mk, median ${String.format(Locale.ROOT, "%,d", v.sorted()[v.size / 2])} mk"
}
