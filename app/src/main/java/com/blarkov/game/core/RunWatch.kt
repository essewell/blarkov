package com.blarkov.game.core

import kotlin.math.hypot

/**
 * Follows a raid and says what happens and what should not: people in walls, bots that walk without getting anywhere, numbers
 * that are not numbers. The unit tests read [wrong]; on the phone the lines go to logcat and tools/play.sh reads them.
 */
class RunWatch(private val say: (String) -> Unit) {
    /** Every fault seen, each once. */
    val wrong = LinkedHashSet<String>()
    /** Pictures are wanted at moments: a sped-up raid plays at normal speed until then (raid seconds). */
    @Volatile var slowUntil = 0f
        private set
    private var orderShown: String? = null
    private var nextLine = 0f
    private var nextFoe = 0f
    private var nextCheck = CHECK_SEC
    private val walked = HashMap<Int, Float>()
    private val from = HashMap<Int, Pair<Float, Float>>()
    private val farthest = HashMap<Int, Float>()
    private var ended = false

    private fun fault(s: String, t: Float) { if (wrong.add(s)) say("WRONG t=${t.toInt()} $s") }
    private fun moment(name: String, w: World) { slowUntil = w.time + MOMENT_SEC; say("MOMENT ${name.replace(' ', '_')} t=${w.time.toInt()}") }

    /** After every step of the raid, before its events are cleared. */
    fun step(w: World, dt: Float) {
        val pilot = w.autopilot
        val order = pilot?.order
        if (order != orderShown) { orderShown = order; moment(order ?: "orders_done", w) }
        pilot?.failed?.forEach { fault("could not: $it", w.time) }
        for (f in w.fx) when (f) {
            is Fx.Message -> say("says t=${w.time.toInt()} \"${f.text}\"")
            is Fx.Bell -> moment("bell", w)
            is Fx.SluiceOpen -> moment("sluice", w)
            is Fx.GiveUp -> moment("gives_up", w)
            is Fx.ExtractStarted -> moment("exit_${f.exitId}", w)
            is Fx.BodyFall -> if (f.actorId == w.player.id) moment("death", w)
            else -> {}
        }
        for (a in w.actors) if (a.alive) {
            if (!a.x.isFinite() || !a.y.isFinite()) fault("${a.name} is nowhere", w.time)
            // A hair of slack: a body may lean on a wall, not stand in it.
            else if (!w.map.circleFree(a.x, a.y, a.radius * 0.9f)) fault("${a.name} is in a wall at ${at(a)}", w.time)
            if (hypot(a.moveX, a.moveY) > TRYING) walked.merge(a.id, dt, Float::plus)
            from[a.id]?.let { (x, y) -> farthest.merge(a.id, dist(x, y, a.x, a.y), ::maxOf) }
        }
        if (w.time >= nextCheck) {
            nextCheck += CHECK_SEC
            for (a in w.actors) if (a.alive) {
                from[a.id] = a.x to a.y
                val reached = farthest.remove(a.id)
                val tried = walked.remove(a.id) ?: 0f
                if (reached != null && tried > CHECK_SEC * 0.9f && reached < STUCK_TILES && !(a.isPlayer && w.extractingAt != null)) fault("${a.name} walks on the spot at ${at(a)}", w.time)
            }
        }
        // A script that plays with its own thumbs needs to know where to point them; the autopilot does not.
        if (pilot == null && w.time >= nextFoe) {
            nextFoe = w.time + FOE_SEC
            val p = w.player
            w.actors.firstOrNull { it.alive && !it.surrendered && p.hostileTo(it) && ViewBox.sees(p, w.viewAspect, it.x, it.y) && w.map.hasLos(p.x, p.y, it.x, it.y) }
                ?.let { say("FOE t=${"%.1f".format(java.util.Locale.ROOT, w.time)} by=${"%.1f %.1f".format(java.util.Locale.ROOT, it.x - p.x, it.y - p.y)} hp=${(100 * p.health.total / p.health.maxTotal).toInt()}") }
        }
        if (w.time >= nextLine) { nextLine += LINE_SEC; say(line(w)) }
        if (w.status != RaidStatus.IN_PROGRESS && !ended) { ended = true; say("END status=${w.status} exit=${w.log.exitId ?: "-"} ${line(w)}") }
    }

    private fun at(a: Actor) = "%.1f,%.1f".format(java.util.Locale.ROOT, a.x, a.y)

    private fun line(w: World): String {
        val p = w.player
        val rt = Runtime.getRuntime()
        return "t=${w.time.toInt()} at=${at(p)} hp=${(100 * p.health.total / p.health.maxTotal).toInt()} alive=${w.actors.count { it.alive }}/${w.actors.size} boxes=${w.boxes.size}" +
            " kills=${w.log.kills.size} xp=${w.xp} kg=${"%.2f".format(java.util.Locale.ROOT, p.equipment.totalWeight())} heapMb=${(rt.totalMemory() - rt.freeMemory()) shr 20}" +
            " ${w.autopilot?.debug() ?: ""}"
    }

    companion object {
        /** Everything on [e] and in its bags, by id, with the weight: the same line before, in and after a raid can be compared. */
        fun tally(e: Equipment): String = tally(e.slots.values + (e.pockets.items + e.secure.items).map { it.stack }) + " kg=%.2f".format(java.util.Locale.ROOT, e.totalWeight())

        fun tally(stacks: Collection<ItemStack>): String {
            val n = java.util.TreeMap<String, Int>()
            fun walk(s: ItemStack) { n.merge(s.def.id, s.count, Int::plus); s.magAmmo?.let { if (s.magCount > 0) n.merge("${it.id}(loaded)", s.magCount, Int::plus) }; s.grid?.items?.forEach { walk(it.stack) } }
            stacks.forEach(::walk)
            return n.entries.joinToString(" ") { "${it.key}:${it.value}" }
        }

        private const val MOMENT_SEC = 1.2f
        private const val LINE_SEC = 15f
        private const val FOE_SEC = 0.25f
        private const val CHECK_SEC = 10f
        private const val STUCK_TILES = 0.3f
        private const val TRYING = 0.3f
    }
}
