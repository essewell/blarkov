package com.blarkov.game.core

/**
 * The first raid's teacher (docs/CONTENT.md section 6). It watches the raid and offers one short line at a time, each once, at
 * the moment it is useful. A line cut short before it could be read comes back. It never pauses the game and has no say over it: the app shows [line] where it likes.
 * Words follow the art bible, section 11: plain, dry, twelve words at most.
 */
enum class Hint(val line: String, val urgent: Boolean = false) {
    GOAL("Leave by the Toll Arch. Bring something out."),
    MOVE("Left thumb walks. Push it to the rim and you run."),
    AIM("Right thumb aims. Push past the ring to fire.", urgent = true),
    SEARCH("Stand close and tap Search."),
    TAKE("Tap what you want. It lands in your bags."),
    HEAVY("Heavy bags slow and tire you. Drop what you can spare."),
    HURT("Bleeding wears you down. Use a bandage.", urgent = true),
    EXITS("Exits are on your tide chart. Walk into one to leave."),
    STAY("Stay in the exit until the bar fills.", urgent = true),
    LOCKBOX("The lockbox comes home even when you do not."),
}

class Coach(var enabled: Boolean = true) {
    /** What to show now, or null. Changes only when a hint starts or ends. */
    var line: String? = null
        private set
    private val given = HashSet<Hint>()
    private var current: Hint? = null
    private var shownFor = 0f
    /** How long the lines that were cut short have been up already. */
    private val readFor = HashMap<Hint, Float>()
    private var manGoneFor = 0f
    private var quiet = 0f
    private var startX = Float.NaN
    private var startY = 0f
    private var moved = 0f
    private var boxesOpened = 0
    private var lastBox: LootBox? = null
    private var tookSomething = false
    private var tookAt = 0f

    fun given(h: Hint) = h in given

    /** Call once per simulation step. Returns [line]. */
    fun update(w: World, dt: Float): String? {
        if (!enabled || w.status != RaidStatus.IN_PROGRESS) { clear(); return null }
        val p = w.player
        if (startX.isNaN()) { startX = p.x; startY = p.y }
        moved = maxOf(moved, dist(p.x, p.y, startX, startY))
        val box = w.openBox
        if (box != null && box !== lastBox) boxesOpened++
        lastBox = box
        if (box != null && box.revealed >= 1 && !tookSomething && p.equipment.allStacks().any { it.foundInRaid }) { tookSomething = true; tookAt = w.time }

        current?.let { h ->
            shownFor += dt
            if (h == Hint.AIM) manGoneFor = if (due(h, w)) 0f else manGoneFor + dt
            if (shownFor >= SHOW_SEC || h == Hint.STAY && w.extractingAt == null) { clear(); quiet = GAP_SEC }
            // He is behind something or gone: the lesson goes with him, and comes back with him if it was too short to read.
            else if (h == Hint.AIM && manGoneFor > AIM_HOLD_SEC) { cutShort(h); clear(); quiet = GAP_SEC }
        }
        quiet -= dt
        val due = Hint.values().filter { it !in given && due(it, w) }
        val next = due.firstOrNull { it.urgent } ?: due.firstOrNull() ?: return line
        val preempt = next.urgent && current?.urgent != true
        if (current == null && quiet <= 0f || preempt) show(next)
        return line
    }

    private fun due(h: Hint, w: World): Boolean {
        val p = w.player
        return when (h) {
            Hint.GOAL -> w.time >= GOAL_AFTER_SEC
            Hint.MOVE -> w.time >= MOVE_AFTER_SEC && moved < MOVED_ENOUGH_TILES
            // Only when a man is in the picture: "push past the ring to fire" at nobody he can see is a lesson in nothing.
            Hint.AIM -> w.actors.any { it.alive && !it.surrendered && p.hostileTo(it) && ViewBox.sees(p, w.viewAspect, it.x, it.y) && w.map.hasLos(p.x, p.y, it.x, it.y) }
            Hint.SEARCH -> w.openBox == null && w.nearestInteractable() is Interactable.BoxI
            Hint.TAKE -> (w.openBox?.revealed ?: 0) >= 1
            Hint.HEAVY -> p.equipment.totalWeight() > Tuning.LOAD_FREE_KG
            Hint.HURT -> p.health.bleeding || p.health.total < p.health.maxTotal * HURT_FRACTION
            Hint.EXITS -> w.time >= EXITS_AFTER_SEC || tookSomething && w.time - tookAt >= EXITS_AFTER_TAKE_SEC
            Hint.STAY -> w.extractingAt != null
            Hint.LOCKBOX -> tookSomething && w.openBox == null && valuableOutsideLockbox(p)
        }
    }

    private fun valuableOutsideLockbox(p: Actor) = p.equipment.allStacks().any {
        it.foundInRaid && it.def.category != Category.MONEY && it.totalValue() >= LOCKBOX_VALUE && p.equipment.secure.items.none { s -> s.stack === it }
    }

    private fun show(h: Hint) {
        current?.let { cutShort(it) }
        current = h; given += h; line = h.line; shownFor = readFor[h] ?: 0f; manGoneFor = 0f
    }

    private fun cutShort(h: Hint) { if (shownFor < READ_SEC) { given -= h; readFor[h] = shownFor } }

    private fun clear() { current = null; line = null }

    companion object {
        const val SHOW_SEC = 6f
        /** Long enough to have read a line: one that was up for less is shown again. */
        const val READ_SEC = 4f
        const val GAP_SEC = 2.5f
        /** The aim lesson outlasts the man in the picture by this much, so it does not flicker as he passes a post. */
        const val AIM_HOLD_SEC = 0.7f
        const val GOAL_AFTER_SEC = 0.5f
        const val MOVE_AFTER_SEC = 1.5f
        const val MOVED_ENOUGH_TILES = 4f
        const val HURT_FRACTION = 0.6f
        const val EXITS_AFTER_SEC = 150f
        const val EXITS_AFTER_TAKE_SEC = 20f
        const val LOCKBOX_VALUE = 8_000
    }
}
