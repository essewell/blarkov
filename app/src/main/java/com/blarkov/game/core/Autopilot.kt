package com.blarkov.game.core

import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Plays the player: walks, shoots what it can see, searches containers, takes what fits, heals, and leaves by an open exit.
 * It only does what a player's thumbs can do (set movement and aim, hold the trigger, use a door or box, start a reload or
 * a heal), so a raid it plays is a raid a person could have played. Used for unattended screenshots and full-raid checks.
 *
 * shortcut: it never uses keys, pays for exits, turns the sluice wheel or loots bodies, and holds its ground in a fight;
 * upgrade when a scene needs those.
 */
class Autopilot(private val lootTarget: Int = DEFAULT_LOOT_TARGET) {
    private sealed class Goal(val key: String) {
        class Box(val box: LootBox) : Goal("box:${box.id}")
        class Exit(val exit: ExtractDef) : Goal("exit:${exit.id}")
    }

    private var goal: Goal? = null
    private var path: List<Pair<Float, Float>> = emptyList()
    private var pathIdx = 0
    private var repathIn = 0f
    private val searched = HashSet<Int>()
    private val gaveUp = HashSet<String>()
    private var stuckIn = STUCK_CHECK_SEC
    private var stuckCount = 0
    private var checkX = 0f
    private var checkY = 0f
    private var healRetryIn = 0f
    private var reloadRetryIn = 0f

    /** Containers emptied so far, and shots-fired-at-an-enemy ticks: read by tests and debug overlays. */
    var boxesLooted = 0
        private set
    var ticksFighting = 0
        private set

    fun update(w: World, dt: Float) {
        val p = w.player
        if (!p.alive) return
        p.moveX = 0f; p.moveY = 0f; p.triggerHeld = false
        healRetryIn -= dt; reloadRetryIn -= dt

        val enemy = nearestVisibleEnemy(w, p)
        if (enemy == null && !p.healing && !p.reloading && healRetryIn <= 0f &&
            (p.health.bleeding || p.health.total < p.health.maxTotal * HEAL_BELOW_FRACTION)
        ) {
            healRetryIn = HEAL_RETRY_SEC
            w.startHeal(p)
        }
        if (enemy != null) { fight(w, p, enemy); return }
        if (w.openBox != null) { workBox(w, p); return }
        pursue(w, p, dt)
    }

    private fun nearestVisibleEnemy(w: World, p: Actor): Actor? =
        w.actors.filter { it.alive && p.hostileTo(it) && dist(p.x, p.y, it.x, it.y) <= ENGAGE_RANGE && w.map.hasLos(p.x, p.y, it.x, it.y) }
            .minByOrNull { dist(p.x, p.y, it.x, it.y) }

    private fun fight(w: World, p: Actor, enemy: Actor) {
        ticksFighting++
        if (w.openBox != null || w.openBody != null) w.closeLoot()
        p.aim = atan2(enemy.y - p.y, enemy.x - p.x)
        val gun = p.weapon ?: return
        if (gun.magCount == 0 && !p.reloading && reloadRetryIn <= 0f) {
            reloadRetryIn = RELOAD_RETRY_SEC
            val other = if (p.activeSlot == Slot.PRIMARY) Slot.HOLSTER else Slot.PRIMARY
            if (!w.startReload(p) && p.equipment[other] != null) w.swapWeapon(p)
        }
        if (p.reloading || p.healing) return
        // A semi-automatic trigger must be released between shots, so alternate it.
        p.triggerHeld = gun.fireMode == FireMode.AUTO || !p.triggerWasHeld
    }

    private fun workBox(w: World, p: Actor) {
        val box = w.openBox ?: return
        if (!box.fullySearched) return
        for (placed in w.visibleItems(box).toList()) w.takeFromOpen(placed.stack)
        w.closeLoot()
        searched += box.id
        boxesLooted++
        goal = null
    }

    private fun pursue(w: World, p: Actor, dt: Float) {
        val g = goal ?: chooseGoal(w, p)?.also { goal = it; path = emptyList() } ?: return
        when (g) {
            is Goal.Box -> if (dist(p.x, p.y, g.box.x, g.box.y) <= BOX_REACH) {
                w.openBox = g.box; w.openBody = null
                goal = null
                return
            }
            is Goal.Exit -> if (g.exit.contains(p.x, p.y)) return // hold still: the exit timer runs while you stand in it
        }
        val tx = if (g is Goal.Box) g.box.x else (g as Goal.Exit).exit.cx
        val ty = if (g is Goal.Box) g.box.y else (g as Goal.Exit).exit.cy
        walk(w, p, g, tx, ty, dt)
    }

    private fun chooseGoal(w: World, p: Actor): Goal? {
        if (boxesLooted < lootTarget && w.time < LOOT_DEADLINE_SEC) {
            val boxes = w.boxes.filter { it.kind != ContainerKind.GROUND && it.id !in searched && "box:${it.id}" !in gaveUp }
                .sortedBy { dist(p.x, p.y, it.x, it.y) }.take(CANDIDATES)
            bestByPath(w, p, boxes.map { Goal.Box(it) to (it.x to it.y) })?.let { return it }
        }
        val exits = w.map.extracts.filter { w.extractOpen(it) && "exit:${it.id}" !in gaveUp }
        return bestByPath(w, p, exits.map { Goal.Exit(it) to (it.cx to it.cy) })
    }

    private fun bestByPath(w: World, p: Actor, options: List<Pair<Goal, Pair<Float, Float>>>): Goal? =
        options.mapNotNull { (goal, at) ->
            val route = w.map.findPath(p.x.toInt(), p.y.toInt(), at.first.toInt(), at.second.toInt(), maxNodes = PATH_NODES)
            if (route.isEmpty()) { gaveUp += goal.key; null } else goal to route.size
        }.minByOrNull { it.second }?.first

    private fun walk(w: World, p: Actor, g: Goal, tx: Float, ty: Float, dt: Float) {
        repathIn -= dt
        if (path.isEmpty() || pathIdx >= path.size || repathIn <= 0f) {
            path = w.map.findPath(p.x.toInt(), p.y.toInt(), tx.toInt(), ty.toInt(), maxNodes = PATH_NODES)
            pathIdx = 0
            repathIn = REPATH_SEC
            if (path.isEmpty()) { gaveUp += g.key; goal = null; return }
        }
        while (pathIdx < path.size - 1 && dist(p.x, p.y, path[pathIdx].first, path[pathIdx].second) < WAYPOINT_REACH) pathIdx++
        val (wx, wy) = path[pathIdx]
        w.map.door(wx.toInt(), wy.toInt())?.let { d ->
            if (!d.open && !d.locked && dist(p.x, p.y, d.x + 0.5f, d.y + 0.5f) < DOOR_REACH) w.toggleDoor(p, d)
        }
        val d = hypot(wx - p.x, wy - p.y)
        if (d > 1e-3f) { p.moveX = (wx - p.x) / d; p.moveY = (wy - p.y) / d; p.aim = atan2(wy - p.y, wx - p.x) }

        stuckIn -= dt
        if (stuckIn <= 0f) {
            stuckIn = STUCK_CHECK_SEC
            if (hypot(p.x - checkX, p.y - checkY) < STUCK_MIN_MOVE) {
                repathIn = 0f
                if (++stuckCount > STUCK_LIMIT) { gaveUp += g.key; goal = null; stuckCount = 0 }
            } else stuckCount = 0
            checkX = p.x; checkY = p.y
        }
    }

    companion object {
        const val DEFAULT_LOOT_TARGET = 3
        /** After this long in a raid it stops looting and heads out. */
        const val LOOT_DEADLINE_SEC = 600f
        const val ENGAGE_RANGE = 28f
        const val HEAL_BELOW_FRACTION = 0.6f
        const val HEAL_RETRY_SEC = 4f
        const val RELOAD_RETRY_SEC = 1f
        const val BOX_REACH = 1.3f
        const val WAYPOINT_REACH = 0.4f
        const val DOOR_REACH = 1.6f
        const val CANDIDATES = 4
        const val PATH_NODES = 20_000
        const val REPATH_SEC = 3f
        const val STUCK_CHECK_SEC = 1.5f
        const val STUCK_MIN_MOVE = 0.3f
        const val STUCK_LIMIT = 3
    }
}
