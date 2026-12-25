package com.blarkov.game.core

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Plays the player, as an average player would: it searches boxes and bodies, notices enemies late, aims with a shaky
 * thumb, sometimes runs for cover and leans out again, heals when it is safe, picks an exit and goes when the bag is full,
 * it is hurt, or the raid has gone on long enough. It only does what a player's thumbs can do (set movement and aim, hold
 * the trigger, use a door or box, start a reload or a heal), so a raid it plays is a raid a person could have played.
 * Used for unattended screenshots, full-raid checks and the balance report ([rng] makes it repeatable).
 *
 * shortcut: on its own it never uses keys, pays for exits, turns the sluice wheel or swaps its armor for a better one; a course
 * ([Courses]) makes it, through [orders]: what to do first, in order, before it goes on as usual. A balance question may need more.
 */
class Autopilot(lootTarget: Int? = null, private val rng: Random = Random(1), orders: List<Order> = emptyList()) {
    private sealed class Goal(val key: String) {
        class Box(val box: LootBox) : Goal("box:${box.id}")
        class Body(val body: Actor) : Goal("body:${body.id}")
        class Exit(val exit: ExtractDef) : Goal("exit:${exit.id}")
        object Roam : Goal("roam")
        class Task(order: Order) : Goal("order:${order.name}")
    }

    private enum class Phase { ENGAGE, TO_COVER, HIDE, PEEK }

    private val boxTarget = lootTarget ?: (BOXES_MIN + rng.nextInt(BOXES_SPREAD))
    private val leaveAtSec = LEAVE_MIN_SEC + rng.nextFloat() * LEAVE_SPREAD_SEC
    private val coverChance = COVER_CHANCE_MIN + rng.nextFloat() * COVER_CHANCE_SPREAD

    private var goal: Goal? = null
    private var path: List<Pair<Float, Float>> = emptyList()
    private var pathIdx = 0
    private var repathIn = 0f
    private val searched = HashSet<Int>()
    private val lootedBodies = HashSet<Int>()
    private val gaveUp = HashMap<String, Float>()
    private var stuckIn = STUCK_CHECK_SEC
    private var stuckCount = 0
    private var checkX = 0f
    private var checkY = 0f
    private var healRetryIn = 0f
    private var reloadRetryIn = 0f
    private var topUpAt = 0f
    private var clock = 0f
    private var pause = 0f
    private var leaving = false
    private var walked = 0f
    private var lootQueue: ArrayDeque<ItemStack>? = null
    private var tapIn = 0f
    private var arrivedAt = ""
    private var listenAt = LISTEN_EVERY_MIN_SEC

    private val orders = ArrayDeque(orders)
    private var orderFor = 0f
    /** The order he is on, and the ones he had to drop. */
    val order: String? get() = orders.firstOrNull()?.name
    val failed = ArrayList<String>()

    // The fight.
    private var fightActive = false
    private var phase = Phase.ENGAGE
    private var phaseLeft = 0f
    private var reactLeft = 0f
    private var coverPlan = false
    private var coverX = 0f
    private var coverY = 0f
    private var coverFound = false
    private var coverSince = 0f
    private var threatX = 0f
    private var threatY = 0f
    private var lastSeen = -100f
    private var threatIsBoss = false
    private var fightSince = 0f
    private var ignoreUntil = 0f
    private val contacts = ArrayList<Float>()
    private var barksSeen = 0
    private var avoidX = 0f
    private var avoidY = 0f
    private var avoidUntil = -1f
    private var aimErr = 0f
    private var aimErrIn = 0f
    private var burstLeft = 0f
    private var burstPause = 0f
    private var strafe = 1f
    private var strafeIn = 0f
    private var coverRetryAt = 0f

    /** Containers emptied so far, and ticks spent in a fight: read by tests and debug overlays. */
    var boxesLooted = 0
        private set
    var ticksFighting = 0
        private set
    var bodiesLooted = 0
    /** Price of what it picked up, from boxes and from bodies (for the balance report). */
    var valueFromBoxes = 0
    var valueFromBodies = 0
        private set
    /** Why it turned for the exit ("" while it has not). */
    var leaveReason = ""
        private set

    /** True while a fight is on: the balance report does not call a player who is shooting or hiding stuck. */
    val fighting get() = fightActive

    fun dbg2() = "fight=$fightActive ignore=${ignoreUntil - clock} fightFor=${clock - fightSince} react=$reactLeft pause=$pause"

    fun debug(): String = "goal=${order ?: goal?.key ?: "none"} phase=${if (fightActive) phase.name else "-"} leaving=${leaveReason.ifEmpty { "no" }} boxes=$boxesLooted path=${path.size - pathIdx} gaveUp=${gaveUp.keys}"

    fun update(w: World, dt: Float) {
        val p = w.player
        if (!p.alive) return
        clock += dt
        p.moveX = 0f; p.moveY = 0f; p.triggerHeld = false; p.sprintHeld = false
        healRetryIn -= dt; reloadRetryIn -= dt; pause -= dt
        hearBells(w)
        gaveUp.entries.removeAll { clock - it.value > GAVE_UP_FORGET_SEC }

        // A stand-off (both sides hiding, nobody hitting) is given up after a while: he goes on with what he was doing.
        if (fightActive && clock - fightSince > FIGHT_MAX_SEC && sinceHit(w) > FIGHT_QUIET_SEC) { fightActive = false; goal = null; ignoreUntil = clock + IGNORE_SEC }
        var enemy = if (clock < ignoreUntil) null else pickEnemy(w, p)
        if (enemy != null && !fightActive && sinceHit(w) > CONTACT_QUIET_SEC) {
            // Seeing someone who is not hurting him again and again (a Runner leaning out of cover at the far end of a street) is not worth
            // stopping for every time, and with nothing to shoot he has nothing to stop for.
            contacts.removeAll { clock - it > CONTACT_WINDOW_SEC }
            contacts += clock
            if (contacts.size > CONTACT_LIMIT || unarmed(p)) { contacts.clear(); ignoreUntil = clock + IGNORE_SEC; enemy = null }
        }
        if (enemy != null || fightActive || sinceHit(w) < 1f) { fight(w, p, enemy, dt); return }

        if (!p.healing && !p.reloading && healRetryIn <= 0f && needsHeal(p)) { healRetryIn = HEAL_RETRY_SEC; w.startHeal(p) }
        if (p.healing || p.reloading) { if (w.openBox == null) return }
        topUpMagazine(w, p)
        if (w.openBox != null) { workBox(w, p, dt); return }
        if (w.openBody != null) { workBody(w, p, dt); return }
        if (pause > 0f) { p.aim += LOOK_RATE * dt; return }
        walked += dt
        if (walked > listenAt && w.extractingAt == null && goal !is Goal.Exit) {
            walked = 0f; listenAt = LISTEN_EVERY_MIN_SEC + rng.nextFloat() * LISTEN_EVERY_SPREAD_SEC
            pause = LISTEN_MIN_SEC + rng.nextFloat() * LISTEN_SPREAD_SEC
            return
        }
        pursue(w, p, dt)
    }

    // ── seeing and choosing ────────────────────────────────────────────────

    /** He sees it and a bullet can get there: a window or a fence is something he sees across and cannot shoot through. */
    private fun open(w: World, x0: Float, y0: Float, x1: Float, y1: Float) = w.map.hasLos(x0, y0, x1, y1) && w.map.clearLine(x0, y0, x1, y1, w.map::stopsBullets)

    private fun hostiles(w: World, p: Actor) = w.actors.filter { it.alive && !it.surrendered && p.hostileTo(it) }

    /** What the player can make out on his screen, or has just been shot by. */
    private fun pickEnemy(w: World, p: Actor): Actor? {
        var best: Actor? = null; var bestD = Float.MAX_VALUE
        for (a in hostiles(w, p)) {
            val d = dist(p.x, p.y, a.x, a.y)
            if (d > SEE_TILES || !open(w, p.x, p.y, a.x, a.y)) continue
            if (d < bestD) { bestD = d; best = a }
        }
        if (best != null) return best
        val by = p.lastDamagedBy
        if (by != null && by.alive && !by.surrendered && sinceHit(w) < SHOT_BY_MEMORY_SEC && open(w, p.x, p.y, by.x, by.y)) return by
        return null
    }

    private fun needsHeal(p: Actor) = p.health.bleeding || p.health.total < p.health.maxTotal * HEAL_BELOW_FRACTION ||
        Part.values().any { !it.isVital && p.health.blacked(it) }

    /** No round in either gun and none to load. */
    private fun unarmed(p: Actor): Boolean = listOf(Slot.PRIMARY, Slot.HOLSTER).mapNotNull { p.equipment[it] }.none { g ->
        val spec = g.def.weapon
        g.magCount > 0 || (spec != null && p.equipment.countAmmo(spec.caliber) > 0)
    }

    /** Seconds since a bullet last hit him (bleeding also counts as damage, so [Actor.lastDamageTime] cannot tell). */
    private fun sinceHit(w: World) = w.log.hitsOnPlayer.lastOrNull()?.let { w.time - it.time } ?: Float.MAX_VALUE

    private fun hpFrac(p: Actor) = p.health.total / p.health.maxTotal

    /** After a fight a player tops up a half-empty magazine; in one he only reloads when it is dry. */
    private fun topUpMagazine(w: World, p: Actor) {
        val gun = p.weapon ?: return
        val spec = gun.def.weapon ?: return
        // Once in a while, and only with rounds to put in: a reload that cannot fill the magazine would otherwise start again at once, for ever.
        if (p.reloading || p.healing || reloadRetryIn > 0f || clock < topUpAt || gun.magCount > spec.magSize / 2 || p.equipment.countAmmo(spec.caliber) <= 0) return
        reloadRetryIn = RELOAD_RETRY_SEC
        topUpAt = clock + TOP_UP_GAP_SEC
        w.startReload(p)
    }

    // ── the fight ──────────────────────────────────────────────────────────

    private fun fight(w: World, p: Actor, enemy: Actor?, dt: Float) {
        ticksFighting++
        if (w.openBox != null || w.openBody != null) { w.closeLoot(); goal = null }
        if (!fightActive) beginFight(w, p, enemy)
        if (enemy != null) { lastSeen = w.time; threatX = enemy.x; threatY = enemy.y; threatIsBoss = enemy.isBoss }
        else if (w.time - lastSeen > FIGHT_LOST_SEC && sinceHit(w) > SHOT_BY_MEMORY_SEC) { fightActive = false; goal = null; return }
        // Surprised: he stands for a moment before he does anything about it.
        if (reactLeft > 0f) { reactLeft -= dt; turnTo(p, atan2(threatY - p.y, threatX - p.x), dt); return }
        // In an exit with the clock running he does not leave it to dodge.
        val holding = w.extractingAt != null
        if (holding) phase = Phase.ENGAGE
        refreshAimError(dt)
        val hp = hpFrac(p)
        phaseLeft -= dt
        when (phase) {
            Phase.ENGAGE -> {
                if (enemy != null) shoot(w, p, enemy, dt)
                else turnTo(p, atan2(threatY - p.y, threatX - p.x), dt)
                if (!holding) strafe(w, p, dt)
                if (!holding && (coverPlan || hp < COVER_BELOW_HP) && (phaseLeft <= 0f || hp < LOW_HP)) startCover(w, p)
                else if (phaseLeft <= 0f) phaseLeft = ENGAGE_MIN_SEC + rng.nextFloat() * ENGAGE_SPREAD_SEC
            }
            Phase.TO_COVER -> {
                if (!walkTo(w, p, coverX, coverY, dt) || clock - coverSince > COVER_RUN_MAX_SEC) {
                    phase = Phase.HIDE; phaseLeft = HIDE_MIN_SEC + rng.nextFloat() * HIDE_SPREAD_SEC
                } else if (enemy != null && open(w, p.x, p.y, enemy.x, enemy.y) && dist(p.x, p.y, coverX, coverY) < 1.2f) shoot(w, p, enemy, dt)
            }
            Phase.HIDE -> {
                val exposed = enemy != null && open(w, p.x, p.y, enemy.x, enemy.y)
                if (exposed && enemy != null) { shoot(w, p, enemy, dt) }
                else {
                    if (!p.healing && !p.reloading && healRetryIn <= 0f && needsHeal(p)) { healRetryIn = HEAL_RETRY_SEC; w.startHeal(p) }
                    else if (!p.healing) topUpMagazine(w, p)
                }
                if (phaseLeft <= 0f && !p.healing && hp > LOW_HP) { phase = Phase.PEEK; phaseLeft = PEEK_MAX_SEC }
                else if (phaseLeft <= 0f && !p.healing) phaseLeft = HIDE_MIN_SEC
            }
            Phase.PEEK -> {
                if (enemy != null && open(w, p.x, p.y, enemy.x, enemy.y)) {
                    shoot(w, p, enemy, dt)
                    if (phaseLeft < PEEK_MAX_SEC - PEEK_SHOOT_SEC) startCover(w, p)
                } else {
                    walkTo(w, p, threatX, threatY, dt, stopAt = PEEK_STEP_TILES)
                    if (phaseLeft <= 0f) startCover(w, p)
                }
            }
        }
        // A magazine that runs dry mid-fight is changed at once, from cover if there is any.
        val gun = p.weapon
        if (gun != null && gun.magCount == 0 && !p.reloading && reloadRetryIn <= 0f) {
            reloadRetryIn = RELOAD_RETRY_SEC
            val other = if (p.activeSlot == Slot.PRIMARY) Slot.HOLSTER else Slot.PRIMARY
            if (!w.startReload(p) && p.equipment[other] != null) w.swapWeapon(p)
        }
    }

    private fun beginFight(w: World, p: Actor, enemy: Actor?) {
        fightActive = true
        fightSince = clock
        phase = Phase.ENGAGE
        phaseLeft = ENGAGE_MIN_SEC + rng.nextFloat() * ENGAGE_SPREAD_SEC
        reactLeft = REACT_MIN_SEC + rng.nextFloat() * REACT_SPREAD_SEC
        val many = hostiles(w, p).count { dist(p.x, p.y, it.x, it.y) < SEE_TILES && open(w, p.x, p.y, it.x, it.y) } >= 2
        coverPlan = many || rng.nextFloat() < coverChance
        coverFound = false
        (enemy ?: p.lastDamagedBy?.takeIf { it.alive })?.let { threatX = it.x; threatY = it.y; lastSeen = w.time; threatIsBoss = it.isBoss }
        burstLeft = 0f; burstPause = 0f
        // Being shot from where he was not looking costs a little extra time.
        if (enemy == null || enemy === p.lastDamagedBy && sinceHit(w) < 1f) reactLeft += REACT_HIT_EXTRA_SEC
    }

    private fun startCover(w: World, p: Actor) {
        if (clock < coverRetryAt) { phaseLeft = ENGAGE_MIN_SEC; phase = Phase.ENGAGE; return }
        val spot = findCover(w, p)
        if (spot == null) { coverRetryAt = clock + COVER_RETRY_SEC; coverPlan = false; phase = Phase.ENGAGE; phaseLeft = ENGAGE_MIN_SEC; return }
        coverX = spot.first; coverY = spot.second; coverFound = true; coverSince = clock
        phase = Phase.TO_COVER
        path = emptyList()
    }

    /** The nearest tile close by that the threat's last known place cannot see. */
    private fun findCover(w: World, p: Actor): Pair<Float, Float>? {
        val px = p.x.toInt(); val py = p.y.toInt()
        var best: Pair<Float, Float>? = null; var bestScore = Float.MAX_VALUE
        for (dy in -COVER_RADIUS..COVER_RADIUS) for (dx in -COVER_RADIUS..COVER_RADIUS) {
            val x = px + dx + 0.5f; val y = py + dy + 0.5f
            if (!w.map.walkable(px + dx, py + dy) || !w.map.circleFree(x, y, p.radius)) continue
            val toThreat = dist(x, y, threatX, threatY)
            if (toThreat < COVER_MIN_THREAT_TILES) continue
            if (open(w, x, y, threatX, threatY)) continue
            val score = dist(p.x, p.y, x, y) + (if (toThreat < dist(p.x, p.y, threatX, threatY)) 1.5f else 0f)
            if (score < bestScore) { bestScore = score; best = x to y }
        }
        return best
    }

    private fun refreshAimError(dt: Float) {
        aimErrIn -= dt
        if (aimErrIn > 0f) return
        aimErrIn = AIM_WOBBLE_SEC
        aimErr = gauss()
    }

    /** One burst at a time: the thumb comes off the trigger now and then, and what is hit is mostly luck at range. */
    private fun shoot(w: World, p: Actor, enemy: Actor, dt: Float) {
        val d = dist(p.x, p.y, enemy.x, enemy.y)
        val sigmaRad = Math.toRadians((AIM_SIGMA_BASE_DEG + AIM_SIGMA_PER_TILE_DEG * d).toDouble()).toFloat()
        turnTo(p, atan2(enemy.y - p.y, enemy.x - p.x) + aimErr * sigmaRad, dt)
        val gun = p.weapon ?: return
        if (p.reloading || p.healing) return
        if (burstPause > 0f) { burstPause -= dt; return }
        if (burstLeft <= 0f) {
            burstLeft = (BURST_MIN_SEC + rng.nextFloat() * BURST_SPREAD_SEC) * (if (d > FAR_TILES) 0.6f else 1f)
            burstPause = BURST_PAUSE_MIN_SEC + rng.nextFloat() * BURST_PAUSE_SPREAD_SEC
            return
        }
        burstLeft -= dt
        // A semi-automatic trigger must be released between shots, so alternate it.
        p.triggerHeld = gun.fireMode == FireMode.AUTO || !p.triggerWasHeld
    }

    private fun strafe(w: World, p: Actor, dt: Float) {
        strafeIn -= dt
        if (strafeIn <= 0f) { strafeIn = STRAFE_MIN_SEC + rng.nextFloat() * STRAFE_SPREAD_SEC; strafe = if (rng.nextFloat() < STRAFE_STILL) 0f else if (rng.nextBoolean()) 1f else -1f }
        if ((strafe == 0f && !threatIsBoss) || p.reloading || p.healing) return
        // Away from the Lockkeeper while he is near: he walks, a person can keep clear of him.
        val keep = if (threatIsBoss && dist(p.x, p.y, threatX, threatY) < BOSS_KEEP_AWAY_TILES) PI.toFloat() * 0.85f * (if (strafe == 0f) 1f else strafe) else (PI / 2).toFloat() * strafe
        val a = atan2(threatY - p.y, threatX - p.x) + keep
        val nx = p.x + cos(a) * 0.5f; val ny = p.y + sin(a) * 0.5f
        if (!w.map.circleFree(nx, ny, p.radius)) { strafe = -strafe; return }
        p.moveX = cos(a) * STRAFE_SPEED; p.moveY = sin(a) * STRAFE_SPEED
    }

    private fun turnTo(p: Actor, target: Float, dt: Float) {
        var d = target - p.aim
        while (d > PI) d -= 2 * PI.toFloat()
        while (d < -PI) d += 2 * PI.toFloat()
        val step = TURN_RATE * dt
        p.aim += d.coerceIn(-step, step)
    }

    private fun gauss(): Float {
        val u = rng.nextFloat().coerceAtLeast(1e-6f); val v = rng.nextFloat()
        return (sqrt(-2.0 * ln(u.toDouble())) * cos(2.0 * PI * v)).toFloat().coerceIn(-2.5f, 2.5f)
    }

    // ── looting ────────────────────────────────────────────────────────────

    /** One tap per item, with a moment to read what is there first: a thumb is not instant. */
    private fun tapNext(p: Actor, dt: Float, items: () -> List<ItemStack>, take: (ItemStack) -> Unit): Boolean {
        val q = lootQueue ?: ArrayDeque(items().sortedByDescending { density(it) }).also { lootQueue = it; tapIn = READ_MIN_SEC + rng.nextFloat() * READ_SPREAD_SEC }
        tapIn -= dt
        if (tapIn > 0f) return false
        val next = q.removeFirstOrNull() ?: return true
        if (worthTaking(p, next)) { take(next); tapIn = TAP_MIN_SEC + rng.nextFloat() * TAP_SPREAD_SEC }
        return false
    }

    private fun workBox(w: World, p: Actor, dt: Float) {
        val box = w.openBox ?: return
        if (!box.fullySearched) return
        if (!tapNext(p, dt, { w.visibleItems(box).map { it.stack } }) { valueFromBoxes += it.totalValue(); w.takeFromOpen(it) }) return
        lootQueue = null
        w.closeLoot()
        searched += box.id
        boxesLooted++
        goal = null
        pause = TAKE_PAUSE_SEC
    }

    private fun density(s: ItemStack) = s.totalValue().toFloat() / (s.w * s.h)

    /** A player fills the bag with what is worth the room: the fuller it is, the pickier he gets. Healing he lacks is always worth it. */
    private fun worthTaking(p: Actor, s: ItemStack): Boolean {
        val total = p.equipment.carryGrids().sumOf { it.w * it.h }.coerceAtLeast(1)
        val fill = 1f - Forager.freeCells(p.equipment).toFloat() / total
        if (s.def.med != null && p.equipment.findMed { it.healPool > 0 || it.stopsBleed } == null) return true
        return density(s) >= TAKE_DENSITY_MIN + fill * TAKE_DENSITY_PER_FILL
    }

    private fun workBody(w: World, p: Actor, dt: Float) {
        val body = w.openBody ?: return
        // Loose things first, then what is worn: a rig with things in it cannot go into a bag.
        val done = tapNext(p, dt, {
            val loose = body.equipment.carryGrids(true).flatMap { g -> g.items.map { it.stack } }
            val worn = body.equipment.slots.values.filter { it.grid?.isEmpty() != false }
            (loose + worn).filter { it.totalValue() >= BODY_MIN_VALUE }
        }) { valueFromBodies += it.totalValue(); w.takeFromOpen(it) }
        if (!done) return
        lootQueue = null
        w.closeLoot()
        lootedBodies += body.id
        bodiesLooted++
        goal = null
        pause = TAKE_PAUSE_SEC
    }

    // ── going places ───────────────────────────────────────────────────────

    /** Works on the first order. True when it took this tick; false leaves the tick to the usual searching. */
    private fun follow(w: World, p: Actor, dt: Float): Boolean {
        val o = orders.firstOrNull() ?: return false
        orderFor += dt
        val done = if (o.free) o.act(w, this) else {
            val to = o.at?.invoke(w)
            if (to != null && dist(p.x, p.y, to.first, to.second) > o.reach) { walk(w, p, Goal.Task(o), to.first, to.second, dt); false } else o.act(w, this)
        }
        val late = !done && orderFor > o.maxSec
        if (late) failed += o.name
        if (done || late) { orders.removeFirst(); orderFor = 0f; goal = null; path = emptyList() }
        return !o.free || done
    }

    private fun pursue(w: World, p: Actor, dt: Float) {
        if (follow(w, p, dt)) return
        if (orders.isEmpty()) updateLeaving(w, p)
        val g = goal ?: chooseGoal(w, p)?.also { goal = it; path = emptyList() } ?: return
        when (g) {
            is Goal.Box -> if (dist(p.x, p.y, g.box.x, g.box.y) <= BOX_REACH) { if (arrive(g)) return; w.openBox = g.box; w.openBody = null; goal = null; return }
            is Goal.Body -> if (dist(p.x, p.y, g.body.x, g.body.y) <= BOX_REACH) { if (arrive(g)) return; w.openBody = g.body; w.openBox = null; goal = null; return }
            is Goal.Exit -> if (g.exit.contains(p.x, p.y)) return // hold still: the exit timer runs while you stand in it
            Goal.Roam -> if (path.isNotEmpty() && pathIdx >= path.size) { goal = null; return }
            is Goal.Task -> return
        }
        val (tx, ty) = when (g) {
            is Goal.Box -> g.box.x to g.box.y
            is Goal.Body -> g.body.x to g.body.y
            is Goal.Exit -> g.exit.cx to g.exit.cy
            Goal.Roam -> roamTarget(w, p)
            is Goal.Task -> return
        }
        walk(w, p, g, tx, ty, dt)
    }

    /** A look round before he opens anything; true on the tick that starts it. */
    private fun arrive(g: Goal): Boolean {
        if (arrivedAt == g.key) return false
        arrivedAt = g.key
        pause = ARRIVE_MIN_SEC + rng.nextFloat() * ARRIVE_SPREAD_SEC
        return true
    }

    private var roamX = -1f
    private var roamY = -1f
    private fun roamTarget(w: World, p: Actor): Pair<Float, Float> {
        if (roamX < 0f || dist(p.x, p.y, roamX, roamY) < 1f) {
            val a = rng.nextFloat() * 2f * PI.toFloat(); val r = 4f + rng.nextFloat() * 8f
            val t = w.map.nearestWalkable(p.x + cos(a) * r, p.y + sin(a) * r)
            roamX = t.first; roamY = t.second
        }
        return roamX to roamY
    }

    private fun updateLeaving(w: World, p: Actor) {
        if (leaving) return
        val gun = p.weapon?.def?.weapon
        val rounds = if (gun == null) 0 else (p.weapon?.magCount ?: 0) + p.equipment.countAmmo(gun.caliber)
        val hurt = hpFrac(p) < LEAVE_HURT_HP && p.equipment.findMed { it.healPool > 0 || it.stopsBleed } == null
        val hunted = w.time > leaveAtSec
        val full = Forager.freeCells(p.equipment) <= Forager.FULL_BAG_CELLS
        val done = boxesLooted >= boxTarget
        val dry = rounds < LEAVE_ROUNDS
        val late = w.time > HARD_LEAVE_SEC
        if (hurt || hunted || full || done || dry || late) {
            leaving = true; goal = null
            leaveReason = listOfNotNull("hurt".takeIf { hurt }, "time".takeIf { hunted }, "full".takeIf { full }, "boxes".takeIf { done }, "dry".takeIf { dry }, "late".takeIf { late }).joinToString("+")
        }
    }

    private fun chooseGoal(w: World, p: Actor): Goal? {
        if (!leaving) {
            bodyGoal(w, p)?.let { return it }
            val boxes = w.boxes.filter { it.kind != ContainerKind.GROUND && it.id !in searched && ok("box:${it.id}") && !avoided(it.x, it.y) }
                .sortedBy { dist(p.x, p.y, it.x, it.y) * kindFactor(it.kind) }.take(CANDIDATES)
            bestByPath(w, p, boxes.map { Goal.Box(it) to (it.x to it.y) }, boxes.map { kindFactor(it.kind) })?.let { return it }
        }
        val open = w.map.extracts.filter { w.extractOpen(it) && ok("exit:${it.id}") }
        val exits = open.filter { !avoided(it.cx, it.cy) }.ifEmpty { open }
        bestByPath(w, p, exits.map { Goal.Exit(it) to (it.cx to it.cy) })?.let { return it }
        // Nothing to aim for (every way out was tried and failed): wander and try again, rather than stand still until time runs out.
        return Goal.Roam
    }

    private fun bodyGoal(w: World, p: Actor): Goal? {
        val body = w.actors.filter { !it.alive && !it.isPlayer && it.id !in lootedBodies && ok("body:${it.id}") && !avoided(it.x, it.y) && dist(p.x, p.y, it.x, it.y) < BODY_RADIUS }
            .filter { b -> b.equipment.allStacks().any { it.totalValue() >= BODY_MIN_VALUE } }
            .minByOrNull { dist(p.x, p.y, it.x, it.y) } ?: return null
        return Goal.Body(body)
    }

    /** Where the bell last rang: a player who hears it keeps away from that place for a while. */
    private fun avoided(x: Float, y: Float) = clock < avoidUntil && dist(x, y, avoidX, avoidY) < KEEPER_AVOID_TILES

    private fun hearBells(w: World) {
        val barks = w.log.barks
        while (barksSeen < barks.size) {
            val b = barks[barksSeen++]
            val a = w.actors.firstOrNull { it.id == b.actorId } ?: continue
            if (a.isBoss) { avoidX = a.x; avoidY = a.y; avoidUntil = clock + KEEPER_AVOID_SEC; if (goal != null && avoided(goalX(), goalY())) goal = null }
        }
    }

    private fun goalX() = when (val g = goal) { is Goal.Box -> g.box.x; is Goal.Body -> g.body.x; is Goal.Exit -> g.exit.cx; else -> Float.MAX_VALUE }
    private fun goalY() = when (val g = goal) { is Goal.Box -> g.box.y; is Goal.Body -> g.body.y; is Goal.Exit -> g.exit.cy; else -> Float.MAX_VALUE }

    private fun ok(key: String) = key !in gaveUp

    /** What a box of this kind is likely worth the walk. */
    private fun kindFactor(k: ContainerKind) = when (k) {
        ContainerKind.SAFE -> 0.6f; ContainerKind.WEAPON_BOX -> 0.7f; ContainerKind.DUFFLE, ContainerKind.MED_CASE -> 0.85f
        ContainerKind.JACKET, ContainerKind.LOOSE -> 1.15f
        else -> 1f
    }

    private fun bestByPath(w: World, p: Actor, options: List<Pair<Goal, Pair<Float, Float>>>, factors: List<Float> = emptyList()): Goal? =
        options.withIndex().mapNotNull { (i, o) ->
            val (goal, at) = o
            val route = w.map.findPath(p.x.toInt(), p.y.toInt(), at.first.toInt(), at.second.toInt(), maxNodes = PATH_NODES)
            if (route.isEmpty()) { gaveUp[goal.key] = clock; null } else goal to route.size * (factors.getOrNull(i) ?: 1f)
        }.minByOrNull { it.second }?.first

    /** One step along a path to ([tx], [ty]); returns true once there (or when there is no way). */
    private fun walkTo(w: World, p: Actor, tx: Float, ty: Float, dt: Float, stopAt: Float = 0.35f): Boolean {
        if (dist(p.x, p.y, tx, ty) <= stopAt) return false
        repathIn -= dt
        if (path.isEmpty() || pathIdx >= path.size || repathIn <= 0f) {
            path = w.map.findPath(p.x.toInt(), p.y.toInt(), tx.toInt(), ty.toInt(), maxNodes = PATH_NODES)
            pathIdx = 0; repathIn = REPATH_SEC
            if (path.isEmpty()) return false
        }
        steer(w, p)
        return true
    }

    private fun steer(w: World, p: Actor) {
        while (pathIdx < path.size - 1 && dist(p.x, p.y, path[pathIdx].first, path[pathIdx].second) < WAYPOINT_REACH) pathIdx++
        val (wx, wy) = path[pathIdx]
        w.map.door(wx.toInt(), wy.toInt())?.let { d ->
            if (!d.open && !d.locked && dist(p.x, p.y, d.x + 0.5f, d.y + 0.5f) < DOOR_REACH) w.toggleDoor(p, d)
        }
        val d = hypot(wx - p.x, wy - p.y)
        if (d > 1e-3f) { p.moveX = (wx - p.x) / d; p.moveY = (wy - p.y) / d; p.aim = atan2(wy - p.y, wx - p.x) }
    }

    private fun walk(w: World, p: Actor, g: Goal, tx: Float, ty: Float, dt: Float) {
        repathIn -= dt
        if (path.isEmpty() || pathIdx >= path.size || repathIn <= 0f) {
            path = w.map.findPath(p.x.toInt(), p.y.toInt(), tx.toInt(), ty.toInt(), maxNodes = PATH_NODES)
            // On the right tile already, but not at the spot: findPath has nothing to say about that.
            if (path.isEmpty() && p.x.toInt() == tx.toInt() && p.y.toInt() == ty.toInt()) path = listOf(tx to ty)
            pathIdx = 0
            repathIn = REPATH_SEC
            if (path.isEmpty()) { gaveUp[g.key] = clock; goal = null; return }
        }
        steer(w, p)
        // He runs between places while he has the breath for it, and walks when it is nearly gone.
        // Between places he runs only when he is on his way out; looking for loot he walks, and not flat out.
        p.sprintHeld = leaving && !p.breathless && p.stamina > SPRINT_ABOVE * p.staminaMax && path.size - pathIdx > SPRINT_PATH_TILES
        if (!p.sprintHeld) { p.moveX *= CRUISE; p.moveY *= CRUISE }
        stuckIn -= dt
        if (stuckIn <= 0f) {
            stuckIn = STUCK_CHECK_SEC
            if (hypot(p.x - checkX, p.y - checkY) < STUCK_MIN_MOVE) {
                repathIn = 0f
                if (++stuckCount > STUCK_LIMIT) { gaveUp[g.key] = clock; goal = null; stuckCount = 0 }
            } else stuckCount = 0
            checkX = p.x; checkY = p.y
        }
    }

    companion object {
        const val BOXES_MIN = 18
        const val BOXES_SPREAD = 14
        const val TAKE_DENSITY_MIN = 1_500f
        const val TAKE_DENSITY_PER_FILL = 9_000f
        /** Players go when the raid has gone about this long: between 10 and 15 minutes. */
        const val LEAVE_MIN_SEC = 600f
        const val LEAVE_SPREAD_SEC = 300f
        /** After this long it heads for the exit whatever it was doing. */
        const val HARD_LEAVE_SEC = 1080f
        const val LEAVE_HURT_HP = 0.4f
        const val LEAVE_ROUNDS = 12
        /** What fits on the screen: farther than this he does not see an enemy. */
        const val SEE_TILES = 22f
        const val SHOT_BY_MEMORY_SEC = 3f
        const val FIGHT_LOST_SEC = 5f
        const val CONTACT_QUIET_SEC = 15f
        const val CONTACT_WINDOW_SEC = 40f
        const val CONTACT_LIMIT = 3
        const val FIGHT_MAX_SEC = 75f
        const val FIGHT_QUIET_SEC = 25f
        const val IGNORE_SEC = 20f
        const val FAR_TILES = 14f
        const val HEAL_BELOW_FRACTION = 0.6f
        const val HEAL_RETRY_SEC = 4f
        const val RELOAD_RETRY_SEC = 1f
        const val TOP_UP_GAP_SEC = 15f

        const val REACT_MIN_SEC = 0.3f
        const val REACT_SPREAD_SEC = 0.35f
        const val REACT_HIT_EXTRA_SEC = 0.2f
        /** Aim error in degrees: a base wobble plus some for every tile to the target, re-rolled every [AIM_WOBBLE_SEC]. */
        const val AIM_SIGMA_BASE_DEG = 2.5f
        const val AIM_SIGMA_PER_TILE_DEG = 0.28f
        const val AIM_WOBBLE_SEC = 0.3f
        const val TURN_RATE = 12f
        const val BURST_MIN_SEC = 0.25f
        const val BURST_SPREAD_SEC = 0.45f
        const val BURST_PAUSE_MIN_SEC = 0.15f
        const val BURST_PAUSE_SPREAD_SEC = 0.3f
        const val STRAFE_MIN_SEC = 0.8f
        const val STRAFE_SPREAD_SEC = 1.2f
        const val STRAFE_STILL = 0.45f
        const val STRAFE_SPEED = 0.7f

        const val COVER_CHANCE_MIN = 0.3f
        const val COVER_CHANCE_SPREAD = 0.4f
        const val COVER_BELOW_HP = 0.55f
        const val LOW_HP = 0.35f
        const val COVER_RADIUS = 7
        const val COVER_MIN_THREAT_TILES = 3.5f
        const val COVER_RUN_MAX_SEC = 5f
        const val COVER_RETRY_SEC = 3f
        const val ENGAGE_MIN_SEC = 2f
        const val ENGAGE_SPREAD_SEC = 3f
        const val HIDE_MIN_SEC = 1.4f
        const val HIDE_SPREAD_SEC = 1.8f
        const val PEEK_MAX_SEC = 4.5f
        const val PEEK_SHOOT_SEC = 2.2f
        const val PEEK_STEP_TILES = 2f

        const val SPRINT_ABOVE = 0.3f
        const val CRUISE = 0.75f
        const val SPRINT_PATH_TILES = 18
        /** He stops to look and listen every so often, as a careful player does. */
        const val LISTEN_EVERY_MIN_SEC = 4f
        const val LISTEN_EVERY_SPREAD_SEC = 6f
        const val LISTEN_MIN_SEC = 2f
        const val LISTEN_SPREAD_SEC = 4f
        const val LOOK_RATE = 0.9f
        const val ARRIVE_MIN_SEC = 2f
        const val ARRIVE_SPREAD_SEC = 4f
        const val READ_MIN_SEC = 0.8f
        const val READ_SPREAD_SEC = 1.2f
        const val TAP_MIN_SEC = 0.7f
        const val TAP_SPREAD_SEC = 1.1f
        const val BOSS_KEEP_AWAY_TILES = 15f
        const val KEEPER_AVOID_TILES = 24f
        const val KEEPER_AVOID_SEC = 120f
        const val BODY_RADIUS = 14f
        const val BODY_MIN_VALUE = 2_000
        const val TAKE_PAUSE_SEC = 0.6f
        const val BOX_REACH = 1.3f
        const val WAYPOINT_REACH = 0.4f
        const val DOOR_REACH = 1.6f
        const val CANDIDATES = 4
        const val PATH_NODES = 20_000
        const val REPATH_SEC = 3f
        const val STUCK_CHECK_SEC = 1.5f
        const val STUCK_MIN_MOVE = 0.3f
        const val STUCK_LIMIT = 3
        /** A goal given up on is tried again after this long: a door may have opened, a body may have moved. */
        const val GAVE_UP_FORGET_SEC = 60f
    }
}
