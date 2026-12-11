package com.blarkov.game.core

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

enum class BrainProfile(
    val vision: Float, val fovDeg: Float, val hearing: Float,
    val reactMin: Float, val reactMax: Float,
    /** Aim error in degrees when first spotting a target, and once settled. */
    val aimErrStart: Float, val aimErrSettled: Float,
    val turnRate: Float, val preferredRange: Float, val pushes: Boolean,
) {
    SCAV(19f, 120f, 0.85f, 0.6f, 1.1f, 14f, 4.5f, 4.5f, 9f, false),
    PMC(27f, 150f, 1.15f, 0.3f, 0.55f, 9f, 2.2f, 7.5f, 13f, true),
}

enum class Mode { PATROL, INVESTIGATE, COMBAT, SEARCH }

/**
 * Bot behaviour: patrol a route, hear gunshots and footsteps, see with a view
 * cone and line of sight, chase with A*, fight with reaction time, aim error
 * that settles over time, bursts, strafing, reloading and healing.
 * One Brain per bot; runs on the game thread.
 */
class Brain(val profile: BrainProfile, private val route: List<Pair<Float, Float>>) {
    var mode = Mode.PATROL
        private set
    var target: Actor? = null
        private set
    private var lastX = 0f; private var lastY = 0f
    private var lastSeen = -100f
    private var seesTarget = false
    private var reaction = 0f
    private var exposure = 0f
    private var aimOffset = 0f

    private var path: List<Pair<Float, Float>> = emptyList()
    private var pathIdx = 0
    private var pathGoalX = -1f; private var pathGoalY = -1f
    private var repath = 0f

    private var routeIdx = 0
    private var wait = 0f
    private var perceive = 0f
    private var strafeDir = 1f
    private var strafeTimer = 0f
    private var burstLeft = 0
    private var burstPause = 0f
    private var modeUntil = 0f
    private var stuckTimer = 0f
    private var stuckX = 0f; private var stuckY = 0f

    fun update(w: World, me: Actor, dt: Float) {
        me.triggerHeld = false
        perceive -= dt
        if (perceive <= 0f) { perceive = 0.15f; look(w, me) }
        listen(w, me)
        maybeHeal(w, me)
        when (mode) {
            Mode.PATROL -> patrol(w, me, dt)
            Mode.INVESTIGATE -> investigate(w, me, dt)
            Mode.COMBAT -> combat(w, me, dt)
            Mode.SEARCH -> search(w, me, dt)
        }
        checkStuck(me, dt)
    }

    // ── senses ────────────────────────────────────────────────────────────

    private fun look(w: World, me: Actor) {
        var best: Actor? = null; var bestD = Float.MAX_VALUE
        for (o in w.actors) {
            if (!o.alive || !me.hostileTo(o)) continue
            val d = dist(me.x, me.y, o.x, o.y)
            // Crouched targets in bushes are harder to spot.
            // Bots notice the player at full range but each other only closer, so
            // they don't wipe each other out before the player arrives.
            val range = profile.vision * (if (o.crouch) 0.75f else 1f) * (if (o.isPlayer) 1f else 0.35f)
            if (d > range) continue
            val ang = atan2(o.y - me.y, o.x - me.x)
            val inFov = World.angleDiff(ang, me.aim) <= Math.toRadians(profile.fovDeg / 2.0).toFloat()
            val aware = d < 3.5f || (o === target && w.time - lastSeen < 2f) || (me.lastDamagedBy === o && w.time - me.lastDamageTime < 3f)
            if (!inFov && !aware) continue
            if (!w.map.hasLos(me.x, me.y, o.x, o.y)) continue
            if (d < bestD) { bestD = d; best = o }
        }
        val prevTarget = target
        seesTarget = best != null
        if (best != null) {
            if (best !== prevTarget || mode != Mode.COMBAT) {
                reaction = profile.reactMin + w.rng.nextFloat() * (profile.reactMax - profile.reactMin)
                exposure = 0f
                aimOffset = (if (w.rng.nextBoolean()) 1f else -1f) * profile.aimErrStart
            }
            target = best
            lastX = best.x; lastY = best.y; lastSeen = w.time
            mode = Mode.COMBAT
        }
    }

    private fun listen(w: World, me: Actor) {
        for (n in w.noises) {
            if (!me.hostileTo(n.source) || n.source === me) continue
            val d = dist(me.x, me.y, n.x, n.y)
            if (d > n.radius * profile.hearing) continue
            if (mode == Mode.COMBAT) {
                if (n.source === target && !seesTarget) { lastX = n.x; lastY = n.y; lastSeen = w.time }
            } else {
                // Gunshots are worth investigating; footsteps only when close.
                if (n.gunshot || d < n.radius * 0.7f) {
                    mode = Mode.INVESTIGATE
                    lastX = n.x + (w.rng.nextFloat() - 0.5f) * 3f
                    lastY = n.y + (w.rng.nextFloat() - 0.5f) * 3f
                    modeUntil = w.time + 25f
                    turnToward(me, atan2(n.y - me.y, n.x - me.x), 99f)
                }
            }
        }
    }

    fun onDamaged(w: World, me: Actor, by: Actor) {
        if (!me.alive || !me.hostileTo(by)) return
        if (target == null || mode != Mode.COMBAT || !seesTarget) {
            target = by; lastX = by.x; lastY = by.y; lastSeen = w.time
            mode = Mode.COMBAT
            turnToward(me, atan2(by.y - me.y, by.x - me.x), 99f)
        }
    }

    // ── modes ─────────────────────────────────────────────────────────────

    /** PMC plan: loot a few containers, then head for an exit and leave the raid. */
    private var plan: ArrayList<LootBox?>? = null
    private var planExit: ExtractDef? = null

    private fun pmcPlan(w: World, me: Actor, dt: Float): Boolean {
        if (profile != BrainProfile.PMC) return false
        val pl = plan ?: ArrayList<LootBox?>().also { list ->
            val boxes = w.boxes.filter { it.kind != ContainerKind.GROUND }.shuffled(w.rng)
            list.addAll(boxes.take(3))
            planExit = w.map.extracts.filter { it.kind == ExtractKind.ALWAYS }.random(w.rng)
            plan = list
        }
        if (wait > 0f) { wait -= dt; me.moveX = 0f; me.moveY = 0f; me.aim += dt; return true }
        val box = pl.firstOrNull()
        if (box != null) {
            if (moveTo(w, me, box.x, box.y, 0.6f, dt)) {
                pl.removeAt(0)
                if (unreachable) return true // e.g. a safe behind a locked door: skip it
                // Grab the most valuable thing that fits.
                box.grid.items.drop(box.revealed).ifEmpty { box.grid.items }.maxByOrNull { it.stack.totalValue() }?.stack?.let { best ->
                    if (box.notOpenByPlayer(w)) { box.grid.remove(best); if (me.equipment.pickUp(best) > 0) box.grid.add(best) }
                }
                wait = 3f
            }
            return true
        }
        val ex = planExit ?: return false
        if (ex.contains(me.x, me.y)) w.leaveRaid(me)
        else if (moveTo(w, me, ex.cx, ex.cy, 0.6f, dt) && unreachable) planExit = null // no way there: go back to patrolling
        return true
    }

    private fun LootBox.notOpenByPlayer(w: World) = w.openBox !== this

    private fun patrol(w: World, me: Actor, dt: Float) {
        // PMCs only start the plan after a couple of minutes, so they don't all rush loot at once.
        if (w.time > 90f && pmcPlan(w, me, dt)) { reloadIfLow(w, me, 0.99f); return }
        if (route.isEmpty()) return
        if (wait > 0f) { wait -= dt; me.moveX = 0f; me.moveY = 0f; return }
        val (tx, ty) = route[routeIdx % route.size]
        if (moveTo(w, me, tx, ty, 0.45f, dt)) {
            routeIdx++
            wait = 1f + w.rng.nextFloat() * 3f
            me.aim += (w.rng.nextFloat() - 0.5f) * 2f
        }
        reloadIfLow(w, me, 0.99f)
    }

    private fun investigate(w: World, me: Actor, dt: Float) {
        if (w.time > modeUntil) { mode = Mode.PATROL; return }
        if (moveTo(w, me, lastX, lastY, if (profile.pushes) 0.8f else 0.6f, dt)) startSearch(w)
    }

    private fun startSearch(w: World) { mode = Mode.SEARCH; modeUntil = w.time + 10f; wait = 0f; pathGoalX = -1f }

    private fun search(w: World, me: Actor, dt: Float) {
        if (w.time > modeUntil) { mode = Mode.PATROL; target = null; return }
        if (wait > 0f) { wait -= dt; me.moveX = 0f; me.moveY = 0f; me.aim += dt * 1.6f; return }
        if (pathGoalX < 0f || moveTo(w, me, pathGoalX, pathGoalY, 0.5f, dt)) {
            val p = w.map.nearestWalkable(lastX + (w.rng.nextFloat() - 0.5f) * 10f, lastY + (w.rng.nextFloat() - 0.5f) * 10f)
            pathGoalX = p.first; pathGoalY = p.second; path = emptyList()
            wait = 0.8f + w.rng.nextFloat() * 1.5f
        }
    }

    private fun combat(w: World, me: Actor, dt: Float) {
        val t = target
        if (t == null || !t.alive) { target = null; seesTarget = false; startSearch(w); return }
        val d = dist(me.x, me.y, t.x, t.y)
        if (seesTarget) {
            exposure += dt
            reaction -= dt
            // Aim error shrinks with exposure; moving targets and range make it worse.
            val settle = (exposure / 1.6f).coerceIn(0f, 1f)
            val errDeg = (profile.aimErrStart + (profile.aimErrSettled - profile.aimErrStart) * settle) * (1f + t.speedNow / 8f) * (0.7f + d / 30f)
            aimOffset += (w.rng.nextFloat() - 0.5f) * 4f * dt * 10f
            aimOffset = aimOffset.coerceIn(-errDeg, errDeg)
            val want = atan2(t.y - me.y, t.x - me.x) + Math.toRadians(aimOffset.toDouble()).toFloat()
            turnToward(me, want, profile.turnRate * dt)

            val wep = me.weapon
            val spec = wep?.def?.weapon
            if (wep != null && spec != null) {
                if (wep.magCount == 0) w.startReload(me)
                else if (reaction <= 0f && World.angleDiff(me.aim, want) < 0.25f && d < profile.vision * 1.1f) shoot(w, me, wep, dt)
            }
            // Movement: hold preferred range and strafe.
            strafeTimer -= dt
            if (strafeTimer <= 0f) { strafeTimer = 0.8f + w.rng.nextFloat() * 1.4f; strafeDir = if (w.rng.nextBoolean()) 1f else -1f; me.crouch = profile.pushes && w.rng.nextFloat() < 0.3f }
            val range = if (spec?.pellets ?: 1 > 1) 5f else profile.preferredRange
            val ax = (t.x - me.x) / d; val ay = (t.y - me.y) / d
            var mx = -ay * strafeDir * 0.6f; var my = ax * strafeDir * 0.6f
            if (d > range + 3f) { mx += ax * 0.7f; my += ay * 0.7f } else if (d < range * 0.5f) { mx -= ax * 0.6f; my -= ay * 0.6f }
            if (me.reloading || me.healing) { mx *= 0.6f; my *= 0.6f }
            me.moveX = mx; me.moveY = my
            path = emptyList()
        } else {
            me.crouch = false
            reloadIfLow(w, me, 0.5f)
            val since = w.time - lastSeen
            // PMCs push the last known position; scavs hold for a bit, then go look.
            val giveUp = if (profile.pushes) 18f else 12f
            if (since > giveUp) { startSearch(w); return }
            if (!profile.pushes && since < 2.5f) { me.moveX = 0f; me.moveY = 0f; turnToward(me, atan2(lastY - me.y, lastX - me.x), profile.turnRate * dt); return }
            if (moveTo(w, me, lastX, lastY, 0.85f, dt)) startSearch(w)
        }
    }

    private fun shoot(w: World, me: Actor, wep: ItemStack, dt: Float) {
        if (burstPause > 0f) { burstPause -= dt; return }
        if (wep.fireMode == FireMode.AUTO) {
            if (burstLeft <= 0) burstLeft = if (profile.pushes) 4 + w.rng.nextInt(5) else 2 + w.rng.nextInt(4)
            me.triggerHeld = true
            if (me.fireCooldown <= 0f) {
                burstLeft--
                if (burstLeft <= 0) burstPause = if (profile.pushes) 0.25f + w.rng.nextFloat() * 0.3f else 0.45f + w.rng.nextFloat() * 0.6f
            }
        } else {
            me.triggerHeld = !me.triggerWasHeld && me.fireCooldown <= 0f
            if (me.triggerHeld) burstPause = if (profile.pushes) 0.15f + w.rng.nextFloat() * 0.2f else 0.35f + w.rng.nextFloat() * 0.45f
        }
    }

    private fun reloadIfLow(w: World, me: Actor, frac: Float) {
        val wep = me.weapon ?: return
        val spec = wep.def.weapon ?: return
        if (!me.reloading && wep.magCount < spec.magSize * frac) w.startReload(me)
    }

    private fun maybeHeal(w: World, me: Actor) {
        if (me.healing || me.reloading) return
        val calm = !seesTarget && w.time - me.lastDamageTime > 3f
        if (!calm) return
        if (me.health.bleeding || me.health.total < me.health.maxTotal * 0.55f) w.startHeal(me)
    }

    // ── movement helpers ──────────────────────────────────────────────────

    private fun turnToward(me: Actor, want: Float, maxStep: Float) {
        var d = (want - me.aim) % (2 * PI.toFloat())
        if (d > PI) d -= 2 * PI.toFloat()
        if (d < -PI) d += 2 * PI.toFloat()
        me.aim += d.coerceIn(-maxStep, maxStep)
    }

    /** Walks along an A* path to (gx, gy). Returns true once there. */
    /** Set when the last [moveTo] returned true because no path exists, not because the bot arrived. */
    private var unreachable = false

    private fun moveTo(w: World, me: Actor, gx: Float, gy: Float, speed: Float, dt: Float): Boolean {
        unreachable = false
        if (dist(me.x, me.y, gx, gy) < 0.8f) { me.moveX = 0f; me.moveY = 0f; return true }
        repath -= dt
        if (path.isEmpty() || dist(gx, gy, pathGoalX, pathGoalY) > 1.5f || repath <= 0f) {
            path = w.map.findPath(me.x.toInt(), me.y.toInt(), gx.toInt(), gy.toInt())
            pathIdx = 0; pathGoalX = gx; pathGoalY = gy; repath = 2f + w.rng.nextFloat()
            if (path.isEmpty()) { me.moveX = 0f; me.moveY = 0f; unreachable = true; return true } // give up on it
        }
        while (pathIdx < path.size && dist(me.x, me.y, path[pathIdx].first, path[pathIdx].second) < 0.45f) pathIdx++
        if (pathIdx >= path.size) { me.moveX = 0f; me.moveY = 0f; return true }
        val (nx, ny) = path[pathIdx]
        w.map.door(nx.toInt(), ny.toInt())?.let { if (!it.open && !it.locked) w.toggleDoor(me, it) }
        val dx = nx - me.x; val dy = ny - me.y
        val len = hypot(dx, dy).coerceAtLeast(1e-3f)
        me.moveX = dx / len * speed; me.moveY = dy / len * speed
        if (mode != Mode.COMBAT || !seesTarget) turnToward(me, atan2(dy, dx), profile.turnRate * dt)
        return false
    }

    private fun checkStuck(me: Actor, dt: Float) {
        if (hypot(me.moveX, me.moveY) < 0.1f) { stuckTimer = 0f; return }
        stuckTimer += dt
        if (stuckTimer > 1.5f) {
            if (dist(me.x, me.y, stuckX, stuckY) < 0.3f) { path = emptyList(); repath = 0f; strafeDir = -strafeDir; if (mode == Mode.PATROL) routeIdx++ }
            stuckTimer = 0f; stuckX = me.x; stuckY = me.y
        }
    }

    /** For debugging overlays and tests. */
    fun debugState() = "$mode target=${target?.name} sees=$seesTarget"
}

