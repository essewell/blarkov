package com.blarkov.game.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * How a kind of bot sees, aims and moves. [walk] and [run] are shares of full speed (no bot ever sprints: only the
 * player has stamina to spend). [fleeBelow] is the share of health at which it runs for cover. [voice] is how far its barks
 * carry, [patience] scales how long it holds, hides and searches, [coverBias] is the chance it takes cover when it is not
 * forced to. Waders are nervous, loud and miss; Runners are quiet, quick and patient; the Lockkeeper walks.
 */
enum class BrainProfile(
    val vision: Float, val fovDeg: Float, val hearing: Float,
    val reactMin: Float, val reactMax: Float,
    /** Aim error in degrees when first spotting a target, and once settled. */
    val aimErrStart: Float, val aimErrSettled: Float,
    val turnRate: Float, val preferredRange: Float, val pushes: Boolean,
    val walk: Float, val run: Float, val fleeBelow: Float, val voice: Float, val patience: Float, val coverBias: Float,
) {
    SCAV(19f, 120f, 0.85f, 0.8f, 1.3f, 28f, 11.5f, 4.5f, 9f, false, 0.5f, 0.85f, 0.5f, 14f, 0.8f, 0.45f),
    PMC(27f, 150f, 1.15f, 0.7f, 1.1f, 20f, 5.6f, 7.5f, 13f, true, 0.6f, 1.0f, 0.3f, 6f, 1.5f, 0.8f),
    KEEPER(24f, 140f, 1.0f, 0.9f, 0.9f, 10f, 2.5f, 3.5f, 12f, false, Tuning.BOSS_WALK, Tuning.BOSS_WALK, 0f, 10f, 2f, 0f),
}

enum class Mode { PATROL, INVESTIGATE, COMBAT, SEARCH, GIVE_UP }

/** Where a bot in a fight is: in the open, running for cover, behind it, leaning out to fire, or going round the side. */
internal enum class Stance { OPEN, TO_COVER, HIDE, PEEK, FLANK }

/**
 * Bot behaviour for one bot, run on the game thread. This file holds the state machine and the fight; what it sees and hears
 * is in [Senses], hiding in [CoverSeeker], who flanks in [Squad], looting in [Forager] and the Lockkeeper in [BossPlan].
 * Searches (paths, cover) are paid for from [World.ai] each tick.
 */
class Brain(val profile: BrainProfile, private val route: List<Pair<Float, Float>>) {
    var mode = Mode.PATROL
        private set
    val target: Actor? get() = s.target

    internal val s = Senses(profile)
    private val seek = CoverSeeker()
    private val forager = Forager(this)
    internal val boss: BossPlan? = if (profile == BrainProfile.KEEPER) BossPlan() else null

    internal var stance = Stance.OPEN
        private set
    internal val coverIdx: Int? get() = seek.pick?.idx
    internal val flanking get() = stance == Stance.FLANK
    internal val flankGoal get() = flankX to flankY
    internal fun fights(t: Actor) = mode == Mode.COMBAT && s.target === t

    private var reaction = 0f
    private var reactTotal = 0f
    private var exposure = 0f
    private var aimOffset = 0f

    private var path: List<Pair<Float, Float>> = emptyList()
    private var pathIdx = 0
    private var pathGoalX = -1f
    private var pathGoalY = -1f
    private var repath = 0f
    /** Set when the last [moveTo] returned true because there is no way there, not because the bot arrived. */
    internal var unreachable = false
        private set

    private var offScreenSince = -1f
    private var routeIdx = 0
    private var wait = 0f
    private var perceive = 0f
    private var strafeDir = 1f
    private var friendFlipAt = 0f
    private var strafeTimer = 0f
    private var burstLeft = 0
    private var burstPause = 0f
    private var modeUntil = 0f
    private var stuckTimer = 0f
    private var blockedFor = 0f
    /** How long he has had the target in sight since he last went to look for him; a new fight starts as after a good look. */
    private var sightFor = Float.MAX_VALUE
    private var stuckX = 0f
    private var stuckY = 0f

    private var role = Squad.Role.SOLO
    private var useCover = false
    private var coverCooldown = 0f
    private var coverSince = 0f
    /** Peeks in a row that ended without a shot: behind the same cover he would go on like this for ever. */
    private var emptyPeeks = 0
    private var hideUntil = 0f
    private var peekUntil = 0f
    private var peekStart = 0f
    private var healRetry = 0f
    private var flankX = 0f
    private var flankY = 0f
    private var flankUntil = 0f
    private var flankCooldown = 0f
    private var fleeing = false
    private var giveUpRolled = false
    private var giveUpUntil = 0f
    private var giveUpX = 0f
    private var giveUpY = 0f
    private var probeSet = false
    private var probeX = 0f
    private var probeY = 0f
    private val barkAt = FloatArray(BarkKind.values().size) { -100f }
    private var lastBark = -100f
    private var leadUntil = -1f

    fun update(w: World, me: Actor, dt: Float) {
        me.triggerHeld = false
        if (me.surrendered) { giveUp(w, me, dt); return }
        perceive -= dt
        if (perceive <= 0f) {
            perceive = PERCEIVE_SEC
            s.look(w, me, mode == Mode.COMBAT)
            if (s.spotted) { s.spotted = false; onSpotted(w, me) }
            val t = s.target
            if (mode == Mode.COMBAT && t != null) role = Squad.role(w, me, t)
        }
        s.listen(w, me, mode == Mode.COMBAT)
        onHeard(w, me)
        if (boss?.pausing(w) == true) { stop(me); me.raise = 1f; return }
        maybeHeal(w, me)
        when (mode) {
            Mode.PATROL -> patrol(w, me, dt)
            Mode.INVESTIGATE -> investigate(w, me, dt)
            Mode.COMBAT -> combat(w, me, dt)
            Mode.SEARCH -> search(w, me, dt)
            Mode.GIVE_UP -> giveUp(w, me, dt)
        }
        if (mode != Mode.COMBAT) me.raise = (me.raise - dt * RAISE_DROP_PER_SEC).coerceAtLeast(0f)
        checkStuck(me, dt)
    }

    fun onDamaged(w: World, me: Actor, by: Actor) {
        if (!me.alive) return
        boss?.onDamaged(w, me)
        if (me.surrendered || !me.hostileTo(by)) return
        bark(w, me, BarkKind.HURT, by)
        if (s.target == null || mode != Mode.COMBAT || !s.sees) {
            if (mode != Mode.COMBAT) beginFight(w, me)
            s.target = by; s.lastX = by.x; s.lastY = by.y; s.lastSeen = w.time
            mode = Mode.COMBAT
            // Hit by someone unseen: he turns on them quickly, but not instantly.
            reactTotal = profile.reactMin * HIT_REACT_SHARE
            reaction = reactTotal
            boss?.ring(w, me)
            turnToward(me, atan2(by.y - me.y, by.x - me.x), 99f)
        }
    }

    /** A friend fell within sight: he shouts, and goes to where the shot came from. */
    fun onAllyDown(w: World, me: Actor, victim: Actor, killer: Actor?) {
        if (me.surrendered || victim.faction != me.faction || dist(me.x, me.y, victim.x, victim.y) > Tuning.SQUAD_TILES) return
        if (!w.map.hasLos(me.x, me.y, victim.x, victim.y)) return
        bark(w, me, BarkKind.ALLY_DOWN, killer)
        if (mode != Mode.COMBAT && killer != null && me.hostileTo(killer)) {
            mode = Mode.INVESTIGATE; modeUntil = w.time + INVESTIGATE_SEC
            s.lastX = killer.x; s.lastY = killer.y
        }
    }

    // ── senses to decisions ───────────────────────────────────────────────

    private fun onSpotted(w: World, me: Actor) {
        val t = s.target ?: return
        val resighted = s.resighted; s.resighted = false
        if (mode != Mode.COMBAT) beginFight(w, me) else if (!resighted) dropCover(w, me, 0f)
        reactTotal = profile.reactMin + w.rng.nextFloat() * (profile.reactMax - profile.reactMin)
        reaction = reactTotal
        exposure = 0f
        aimOffset = (if (w.rng.nextBoolean()) 1f else -1f) * profile.aimErrStart
        mode = Mode.COMBAT
        bark(w, me, BarkKind.SPOTTED, t)
        boss?.ring(w, me)
    }

    private fun beginFight(w: World, me: Actor) {
        useCover = w.rng.nextFloat() < profile.coverBias
        coverCooldown = 0f; flankCooldown = 0f
        fleeing = false; giveUpRolled = false; role = Squad.Role.SOLO; sightFor = Float.MAX_VALUE
        stance = Stance.OPEN
    }

    private fun onHeard(w: World, me: Actor) {
        if (boss != null && s.shotNear) { boss.ring(w, me); s.shotNear = false }
        val h = s.heard ?: return
        s.clearHeard()
        if (mode == Mode.COMBAT) return
        mode = Mode.INVESTIGATE
        modeUntil = w.time + (if (h == Heard.BELL) BELL_INVESTIGATE_SEC else INVESTIGATE_SEC)
        val jitter = if (h == Heard.BELL || h == Heard.ALERT) 0f else 3f
        s.lastX = s.heardX + (w.rng.nextFloat() - 0.5f) * jitter
        s.lastY = s.heardY + (w.rng.nextFloat() - 0.5f) * jitter
        path = emptyList()
        turnToward(me, atan2(s.heardY - me.y, s.heardX - me.x), 99f)
        // Waders mutter when something spooks them; Runners say nothing.
        if (profile == BrainProfile.SCAV && (h == Heard.SHOT || h == Heard.VOICE) && w.rng.nextFloat() < HEARD_BARK_CHANCE) bark(w, me, BarkKind.HEARD, null)
    }

    // ── calm modes ────────────────────────────────────────────────────────

    private fun patrol(w: World, me: Actor, dt: Float) {
        if (forager.step(w, me, dt)) { reloadIfLow(w, me, 0.99f); return }
        if (route.isEmpty()) return
        if (wait > 0f) { wait -= dt; stop(me); return }
        val (tx, ty) = route[routeIdx % route.size]
        if (moveTo(w, me, tx, ty, profile.walk, dt)) {
            routeIdx++
            wait = 1f + w.rng.nextFloat() * 3f
            me.aim += (w.rng.nextFloat() - 0.5f) * 2f
        }
        reloadIfLow(w, me, 0.99f)
    }

    /** Sent to look at ([x], [y]) as if he had heard something there; only a man at his patrol goes. */
    fun lookAt(w: World, me: Actor, x: Float, y: Float) {
        if (mode != Mode.PATROL) return
        s.lastX = x; s.lastY = y; path = emptyList()
        mode = Mode.INVESTIGATE; modeUntil = w.time + LOOK_AT_SEC
    }

    private fun investigate(w: World, me: Actor, dt: Float) {
        if (w.time > modeUntil) { mode = Mode.PATROL; return }
        if (moveTo(w, me, s.lastX, s.lastY, (profile.walk + profile.run) / 2f, dt)) startSearch(w, me)
    }

    /** Where he lost them: first the spot they were heading for, then a few places around it. */
    private fun startSearch(w: World, me: Actor) {
        if (mode == Mode.COMBAT) endFight(w, me)
        mode = Mode.SEARCH
        modeUntil = w.time + SEARCH_SEC * profile.patience
        wait = 0f; probeSet = false; path = emptyList()
        bark(w, me, BarkKind.SEARCHING, null)
    }

    private fun search(w: World, me: Actor, dt: Float) {
        if (w.time > modeUntil) { mode = Mode.PATROL; s.target = null; return }
        if (wait > 0f) { wait -= dt; stop(me); me.aim += dt * 1.6f; return }
        if (!probeSet) {
            val p = w.map.nearestWalkable(s.lastX + s.lastVx * AHEAD_SEC, s.lastY + s.lastVy * AHEAD_SEC)
            probeX = p.first; probeY = p.second; probeSet = true
            return
        }
        if (moveTo(w, me, probeX, probeY, profile.walk, dt)) {
            val p = w.map.nearestWalkable(s.lastX + (w.rng.nextFloat() - 0.5f) * 10f, s.lastY + (w.rng.nextFloat() - 0.5f) * 10f)
            probeX = p.first; probeY = p.second; path = emptyList()
            wait = 0.8f + w.rng.nextFloat() * 1.5f
        }
    }

    // ── the fight ─────────────────────────────────────────────────────────

    private fun combat(w: World, me: Actor, dt: Float) {
        val t = s.target
        if (t == null || !t.alive) { targetGone(w, me); return }
        if (maybeGiveUp(w, me, t)) return
        // Whatever he is doing (hiding, peeking, running, holding), a target gone this long is lost: go and look, then back to the route.
        if (!s.sees && w.time - s.lastSeen > HOLD_SEC * profile.patience && (boss == null || boss.state == BossState.ADVANCE)) {
            bark(w, me, BarkKind.LOST, null); startSearch(w, me); return
        }
        val hp = me.health.total / me.health.maxTotal
        updateFlee(w, me, t, hp)
        val d = dist(me.x, me.y, t.x, t.y)
        // Cover is for a man who shoots and is shot at. One the player cannot see may not shoot and cannot be shot at: after a moment he leaves it and walks up instead of sitting behind a crate.
        if (boss == null && inHisPicture(w, me, t)) offScreenSince = -1f
        else if (boss == null) {
            if (offScreenSince < 0f) offScreenSince = w.time
            if (stance != Stance.OPEN && stance != Stance.FLANK && !fleeing && !me.reloading && !me.healing && w.time - offScreenSince > OFF_SCREEN_COVER_SEC) {
                dropCover(w, me, OFF_SCREEN_NO_COVER_SEC); offScreenSince = w.time
            }
        }
        if (s.sees) {
            exposure += dt
            sightFor += dt
            reaction -= dt
            // The tell: the weapon comes up while the reaction runs out.
            me.raise = if (reactTotal <= 0f) 1f else (1f - reaction / reactTotal).coerceIn(0f, 1f)
        }
        val tx = if (s.sees) t.x else s.lastX
        val ty = if (s.sees) t.y else s.lastY
        if (boss != null) boss.combatMove(w, me, this, dt)
        else {
            if (stance == Stance.OPEN) decideCover(w, me, tx, ty, hp)
            if (stance == Stance.OPEN) decideFlank(w, me, tx, ty, hp)
            when (stance) {
                Stance.OPEN -> openFight(w, me, t, d, dt)
                Stance.TO_COVER -> toCover(w, me, tx, ty, dt)
                Stance.HIDE -> hide(w, me, tx, ty, hp, dt)
                Stance.PEEK -> peek(w, me, dt)
                Stance.FLANK -> flank(w, me, dt)
            }
        }
        val suppress = !s.sees && w.time - s.lastSeen < SUPPRESS_SEC && d < profile.vision &&
            (boss?.pins(this, w) == true || (role == Squad.Role.ANCHOR && Squad.flankerMoving(w, me, t)))
        aimAndFire(w, me, t, d, dt, suppress)
    }

    private fun targetGone(w: World, me: Actor) {
        endFight(w, me)
        s.target = null; s.sees = false
        mode = Mode.PATROL
        wait = 1f + w.rng.nextFloat()
    }

    /** Clears everything a fight set up: cover claim, stance, bursts. */
    private fun endFight(w: World, me: Actor) {
        dropCover(w, me, 0f)
        burstLeft = 0; burstPause = 0f
        fleeing = false; giveUpRolled = false; role = Squad.Role.SOLO
        me.crouch = false
    }

    private fun aimAndFire(w: World, me: Actor, t: Actor, d: Float, dt: Float, suppress: Boolean) {
        val wep = me.weapon ?: return
        wep.def.weapon ?: return
        if (s.sees) {
            // Aim error shrinks with exposure; moving targets and range make it worse.
            val settle = (exposure / SETTLE_SEC).coerceIn(0f, 1f)
            val errDeg = (profile.aimErrStart + (profile.aimErrSettled - profile.aimErrStart) * settle) * (1f + t.speedNow / 8f) * (0.7f + d / 30f)
            aimOffset += (w.rng.nextFloat() - 0.5f) * 40f * dt
            aimOffset = aimOffset.coerceIn(-errDeg, errDeg)
            val want = atan2(t.y - me.y, t.x - me.x) + Math.toRadians(aimOffset.toDouble()).toFloat()
            turnToward(me, want, profile.turnRate * dt)
            if (wep.magCount == 0) reload(w, me)
            else if (reaction <= 0f && s.clearShot && stance != Stance.HIDE && World.angleDiff(me.aim, want) < 0.25f && d < profile.vision * 1.1f && (boss != null || onHisScreen(w, me, t))) shoot(w, me, wep, dt)
        } else if (suppress) {
            val want = atan2(s.lastY - me.y, s.lastX - me.x)
            turnToward(me, want, profile.turnRate * dt)
            if (wep.magCount == 0) reload(w, me)
            else if (World.angleDiff(me.aim, want) < 0.25f && !s.friendOnLine(w, me, null, s.lastX, s.lastY) && (boss != null || inHisPicture(w, me, t))) shoot(w, me, wep, dt)
        }
    }

    private fun inHisPicture(w: World, me: Actor, t: Actor) = !t.isPlayer || ViewBox.sees(t, w.viewAspect, me.x, me.y)

    /**
     * A man the player cannot see on his screen does not shoot him: the first shot comes after the player has had the chance to see the man.
     * At a corner sight can go one way only (a ray ignores the tile it starts in), so the player's own line to him counts.
     */
    private fun onHisScreen(w: World, me: Actor, t: Actor) = !t.isPlayer || inHisPicture(w, me, t) && w.map.hasLos(t.x, t.y, me.x, me.y)

    private fun openFight(w: World, me: Actor, t: Actor, d: Float, dt: Float) {
        if (s.sees) {
            if (fleeing) { runAway(w, me, t, d, dt); return }
            // He sees the target over something no bullet passes: after a while he comes round it instead of shuffling behind it.
            // A friend in the line is not something to walk at: he steps aside instead.
            blockedFor = if (s.clearShot || s.friendInLine) 0f else blockedFor + dt
            if (s.friendInLine && w.time >= friendFlipAt) { strafeDir = -strafeDir; strafeTimer = FRIEND_FLIP_HOLD_SEC; friendFlipAt = w.time + FRIEND_FLIP_HOLD_SEC }
            if (blockedFor > BLOCKED_SHOT_SEC) { me.crouch = false; if (!moveTo(w, me, t.x, t.y, profile.run, dt)) return }
            // Out of the player's picture he may not fire: he walks the way round to where he can be seen, not straight at a wall.
            if (boss == null && !onHisScreen(w, me, t)) { me.crouch = false; moveTo(w, me, t.x, t.y, profile.run, dt, arrive = OFF_SCREEN_ARRIVE_TILES); return }
            // Hold the preferred range and strafe.
            strafeTimer -= dt
            if (strafeTimer <= 0f) { strafeTimer = 0.8f + w.rng.nextFloat() * 1.4f; strafeDir = if (w.rng.nextBoolean()) 1f else -1f; me.crouch = profile.pushes && w.rng.nextFloat() < 0.3f }
            val range = if ((me.weapon?.def?.weapon?.pellets ?: 1) > 1) 5f else profile.preferredRange
            val ax = (t.x - me.x) / d; val ay = (t.y - me.y) / d
            // Not into a wall: sideways the other way, and with walls on both sides, or behind him, not at all.
            fun open(dx: Float, dy: Float) = w.map.circleFree(me.x + dx * STRAFE_LOOK_TILES, me.y + dy * STRAFE_LOOK_TILES, me.radius)
            if (!open(-ay * strafeDir, ax * strafeDir)) strafeDir = if (open(ay * strafeDir, -ax * strafeDir)) -strafeDir else 0f
            var mx = -ay * strafeDir * 0.6f; var my = ax * strafeDir * 0.6f
            if (d > range + 3f) { mx += ax * 0.7f; my += ay * 0.7f } else if (d < maxOf(range * 0.5f, TOO_CLOSE_TILES) && open(-ax, -ay)) { mx -= ax * 0.6f; my -= ay * 0.6f }
            val k = if (me.reloading || me.healing) 0.6f else profile.run / RUN_BASE
            me.moveX = mx * k; me.moveY = my * k
            path = emptyList()
            return
        }
        me.crouch = false
        reloadIfLow(w, me, 0.5f)
        if (fleeing) { stop(me); return }
        val since = w.time - s.lastSeen
        // Runners push the last known position; Waders hold for a bit, then go and look.
        if (since > HOLD_SEC * profile.patience) { bark(w, me, BarkKind.LOST, null); startSearch(w, me); return }
        // Only after a real look at him: a man at a corner who stopped again for every glimpse stood there for a minute.
        if (!profile.pushes && since < LOST_WAIT_SEC && sightFor > GLIMPSE_SEC) { stop(me); turnToward(me, atan2(s.lastY - me.y, s.lastX - me.x), profile.turnRate * dt); return }
        sightFor = 0f
        if (moveTo(w, me, s.lastX, s.lastY, profile.run, dt)) startSearch(w, me)
    }

    // ── cover ─────────────────────────────────────────────────────────────

    private fun decideCover(w: World, me: Actor, tx: Float, ty: Float, hp: Float) {
        if (w.time < coverCooldown) return
        val wep = me.weapon
        val lowMag = wep?.def?.weapon?.let { wep.magCount * 5 <= it.magSize } == true
        val need = fleeing || me.reloading || me.healing || lowMag || hp < HURT_SHARE
        if (!need && !(useCover && s.sees && exposure > COVER_AFTER_SEC)) return
        if (!seek.busy && seek.pick == null) seek.begin(tx, ty, if (fleeing) Tuning.COVER_FLEE_MIN_THREAT_TILES else Tuning.COVER_MIN_THREAT_TILES)
        if (seek.busy && seek.step(w, me)) {
            if (seek.pick != null) { stance = Stance.TO_COVER; coverSince = w.time; emptyPeeks = 0 } else coverCooldown = w.time + NO_COVER_RETRY_SEC
        }
    }

    /** Gives the tile back and goes to the open; it will not look again for [cooldown] seconds. */
    private fun dropCover(w: World, me: Actor, cooldown: Float) {
        seek.clear(w, me)
        stance = Stance.OPEN
        coverCooldown = w.time + cooldown
        me.crouch = false
    }

    private fun toCover(w: World, me: Actor, tx: Float, ty: Float, dt: Float) {
        val p = seek.pick ?: run { stance = Stance.OPEN; return }
        if (!CoverSeeker.hides(w, p, tx, ty) || w.time - coverSince > TO_COVER_MAX_SEC) { dropCover(w, me, NO_COVER_RETRY_SEC / 2f); return }
        if (dist(me.x, me.y, p.x, p.y) < NEAR_TILE_TILES) {
            if (!walkExact(me, p.x, p.y, profile.run)) return
        } else {
            if (moveTo(w, me, p.x, p.y, profile.run, dt, arrive = 0.5f) && unreachable) dropCover(w, me, NO_COVER_RETRY_SEC)
            return
        }
        stance = Stance.HIDE
        hideUntil = w.time + hideSec(w, me)
    }

    private fun hideSec(w: World, me: Actor) = (if (me.reloading) me.reloadLeft else 0f) + (0.9f + w.rng.nextFloat() * 1.4f) * profile.patience

    private fun hide(w: World, me: Actor, tx: Float, ty: Float, hp: Float, dt: Float) {
        val p = seek.pick
        if (p == null || !CoverSeeker.hides(w, p, tx, ty)) { dropCover(w, me, 0.5f); return }
        stop(me); me.crouch = true
        turnToward(me, atan2(ty - me.y, tx - me.x), profile.turnRate * dt)
        reloadIfLow(w, me, 0.7f)
        healRetry -= dt
        if ((hp < HURT_SHARE || me.health.bleeding) && !me.healing && !me.reloading && !s.sees && healRetry <= 0f) { healRetry = HEAL_RETRY_SEC; w.startHeal(me) }
        if (fleeing && hp > profile.fleeBelow + FLEE_RECOVER_SHARE) fleeing = false
        if (!fleeing && w.time >= hideUntil && !me.reloading && !me.healing) {
            stance = Stance.PEEK; peekStart = w.time; peekUntil = w.time + PEEK_MIN_SEC + w.rng.nextFloat() * PEEK_VAR_SEC
            me.crouch = false
        }
    }

    private fun peek(w: World, me: Actor, dt: Float) {
        val p = seek.pick ?: run { stance = Stance.OPEN; return }
        // Back behind it when the time is up, when he is hit, or when there is nothing to shoot at out there.
        val nothing = !s.sees && w.time - peekStart > PEEK_NOTHING_SEC
        if (w.time >= peekUntil || me.lastDamageTime >= peekStart || nothing) {
            // A second empty peek means this cover gives him no shot: he walks up instead of going back to it.
            emptyPeeks = if (me.sinceShot < w.time - peekStart) 0 else emptyPeeks + 1
            if (emptyPeeks >= EMPTY_PEEKS_MAX) { emptyPeeks = 0; dropCover(w, me, OFF_SCREEN_NO_COVER_SEC); return }
            stance = Stance.TO_COVER; coverSince = w.time
            return
        }
        if (dist(me.x, me.y, p.leanX, p.leanY) > LEAN_ARRIVED) walkExact(me, p.leanX, p.leanY, profile.walk) else stop(me)
    }

    // ── going round the side ──────────────────────────────────────────────

    /** ([tx], [ty]) is where he believes the target is: the real spot only while he sees it. */
    private fun decideFlank(w: World, me: Actor, tx: Float, ty: Float, hp: Float) {
        if (role != Squad.Role.FLANKER || hp < FLANK_MIN_HP || fleeing || w.time < flankCooldown || me.reloading) return
        val a = atan2(me.y - ty, me.x - tx) + (if (w.rng.nextBoolean()) 1f else -1f) * (1.4f + w.rng.nextFloat() * 0.5f)
        val r = dist(me.x, me.y, tx, ty).coerceIn(7f, profile.preferredRange + 3f)
        val g = w.map.nearestWalkable(tx + kotlin.math.cos(a) * r, ty + kotlin.math.sin(a) * r)
        flankX = g.first; flankY = g.second
        flankUntil = w.time + Tuning.FLANK_MAX_SEC
        stance = Stance.FLANK
        path = emptyList()
    }

    private fun flank(w: World, me: Actor, dt: Float) {
        me.crouch = false
        val done = moveTo(w, me, flankX, flankY, profile.run, dt)
        // Close and in sight he has arrived: going on only walks him into the target.
        val onTop = s.sees && s.target?.let { dist(me.x, me.y, it.x, it.y) < FLANK_ENDS_NEAR_TILES } == true
        if (done || onTop || w.time > flankUntil || role != Squad.Role.FLANKER) { stance = Stance.OPEN; flankCooldown = w.time + FLANK_COOLDOWN_SEC; path = emptyList() }
    }

    // ── being hurt ────────────────────────────────────────────────────────

    private fun updateFlee(w: World, me: Actor, t: Actor, hp: Float) {
        if (boss != null) return
        if (!fleeing && hp < profile.fleeBelow && w.time - me.lastDamageTime < FLEE_RECENT_SEC) { fleeing = true; bark(w, me, BarkKind.HURT, t) }
        // Out of sight for a while he is no longer running from anyone. Not hit for a while he has his breath back: behind a crate, in view, he would crouch for the rest of the raid.
        if (fleeing && (!s.sees && w.time - s.lastSeen > FLEE_UNSEEN_SEC || w.time - me.lastDamageTime > FLEE_CALM_SEC)) fleeing = false
        // Cornered: nowhere left to run, so he fights.
        if (fleeing && dist(me.x, me.y, t.x, t.y) < CORNERED_TILES && s.sees && stance == Stance.OPEN) fleeing = false
    }

    private fun runAway(w: World, me: Actor, t: Actor, d: Float, dt: Float) {
        val g = w.map.nearestWalkable(me.x + (me.x - t.x) / d * FLEE_STEP_TILES, me.y + (me.y - t.y) / d * FLEE_STEP_TILES)
        if (moveTo(w, me, g.first, g.second, profile.run, dt)) fleeing = false
    }

    /** Not a round left for any gun he has. */
    private fun outOfRounds(me: Actor) = me.weapon?.magCount == 0 && !me.reloading &&
        GUNS.mapNotNull { me.equipment[it] }.all { g -> g.magCount == 0 && me.equipment.countAmmo(g.def.weapon!!.caliber) == 0 }

    /** A Wader alone and badly hurt may drop his gun and walk away with his hands up, rolled once per fight. One with nothing left to fire always does: he would only dance in front of the player. */
    private fun maybeGiveUp(w: World, me: Actor, t: Actor): Boolean {
        if (profile != BrainProfile.SCAV || me.faction != Faction.SCAV) return false
        if (!outOfRounds(me) && !losesHeart(w, me)) return false
        for (slot in GUNS) me.equipment.slots.remove(slot)?.let { w.dropOnGround(me.x, me.y, it, me.id) }
        endFight(w, me)
        me.surrendered = true; me.raise = 0f
        mode = Mode.GIVE_UP
        val d = dist(me.x, me.y, t.x, t.y).coerceAtLeast(0.5f)
        val g = w.map.nearestWalkable(me.x + (me.x - t.x) / d * GIVE_UP_WALK_TILES, me.y + (me.y - t.y) / d * GIVE_UP_WALK_TILES)
        giveUpX = g.first; giveUpY = g.second; giveUpUntil = w.time + Tuning.GIVE_UP_LEAVE_SEC; path = emptyList()
        w.fx += Fx.GiveUp(me.id)
        bark(w, me, BarkKind.GIVE_UP, null)
        return true
    }

    private fun losesHeart(w: World, me: Actor): Boolean {
        if (giveUpRolled) return false
        if (me.health.total >= me.health.maxTotal * Tuning.GIVE_UP_BELOW || w.time - me.lastDamageTime > FLEE_RECENT_SEC) return false
        giveUpRolled = true
        val friend = w.actors.any { o -> o !== me && o.alive && !o.surrendered && !o.hostileTo(me) && o.weapon != null && dist(me.x, me.y, o.x, o.y) < Tuning.GIVE_UP_ALONE_TILES }
        return !friend && w.rng.nextFloat() <= Tuning.GIVE_UP_CHANCE
    }

    private fun giveUp(w: World, me: Actor, dt: Float) {
        if (w.time > giveUpUntil) { w.leaveRaid(me); stop(me); return }
        if (moveTo(w, me, giveUpX, giveUpY, profile.walk * 0.8f, dt)) { w.leaveRaid(me); stop(me) }
    }

    private fun maybeHeal(w: World, me: Actor) {
        if (boss != null || me.healing || me.reloading) return
        val calm = !s.sees && w.time - me.lastDamageTime > 3f
        if (!calm) return
        if (me.health.bleeding || me.health.total < me.health.maxTotal * HURT_SHARE) w.startHeal(me)
    }

    // ── shooting ──────────────────────────────────────────────────────────

    /**
     * The player is never shot by someone who has not said so: a bot that opens fire after a quiet spell (a new fight, or a peek
     * from cover) calls out first and waits a beat. The Lockkeeper rings the bell instead.
     */
    private fun holdForWarning(w: World, me: Actor): Boolean {
        if (w.time < leadUntil) return true
        if (me.sinceShot < FIRE_STREAK_SEC || w.time - lastBark < FIRE_QUIET_SEC) return false
        // A fresh fight only starts where the player can see or hear the warning: a Runner far off waits, or comes closer.
        s.target?.let { if (it.isPlayer && dist(me.x, me.y, it.x, it.y) > Tuning.RIPPLE_BARK_RADIUS - 1f) return true }
        if (boss != null) { if (!boss.ring(w, me)) return false } else bark(w, me, BarkKind.SPOTTED, s.target, force = true)
        leadUntil = w.time + FIRE_LEAD_SEC
        return true
    }

    private fun shoot(w: World, me: Actor, wep: ItemStack, dt: Float) {
        if (holdForWarning(w, me)) return
        if (burstPause > 0f) { burstPause -= dt; return }
        val long = me.isBoss
        if (wep.fireMode == FireMode.AUTO) {
            if (burstLeft <= 0) burstLeft = if (long) 8 + w.rng.nextInt(7) else if (profile.pushes) 4 + w.rng.nextInt(5) else 2 + w.rng.nextInt(4)
            me.triggerHeld = true
            if (me.fireCooldown <= 0f) {
                burstLeft--
                if (burstLeft <= 0) burstPause = if (long) 0.12f + w.rng.nextFloat() * 0.2f else if (profile.pushes) 0.25f + w.rng.nextFloat() * 0.3f else 0.45f + w.rng.nextFloat() * 0.6f
            }
        } else {
            me.triggerHeld = !me.triggerWasHeld && me.fireCooldown <= 0f
            if (me.triggerHeld) burstPause = if (profile.pushes) 0.15f + w.rng.nextFloat() * 0.2f else 0.35f + w.rng.nextFloat() * 0.45f
        }
    }

    /** Reloads; with no rounds for this gun, takes the other one up. */
    private fun reload(w: World, me: Actor) {
        if (me.reloading) return
        if (w.startReload(me)) bark(w, me, BarkKind.RELOADING, null)
        else if (me.weapon?.magCount == 0 && me.equipment[if (me.activeSlot == Slot.PRIMARY) Slot.HOLSTER else Slot.PRIMARY] != null) w.swapWeapon(me)
    }

    private fun reloadIfLow(w: World, me: Actor, frac: Float) {
        val wep = me.weapon ?: return
        val spec = wep.def.weapon ?: return
        if (!me.reloading && wep.magCount < spec.magSize * frac && w.startReload(me) && mode == Mode.COMBAT) bark(w, me, BarkKind.RELOADING, null)
    }

    // ── voice ─────────────────────────────────────────────────────────────

    /** One bark: no kind twice within a few seconds, and none right after another unless it is a warning. */
    internal fun bark(w: World, me: Actor, kind: BarkKind, about: Actor?, force: Boolean = false) {
        val i = kind.ordinal
        if (!force && w.time - barkAt[i] < BARK_GAP_SEC) return
        if (w.time - lastBark < BARK_ANY_GAP_SEC && kind != BarkKind.SPOTTED && kind != BarkKind.GIVE_UP) return
        barkAt[i] = w.time; lastBark = w.time
        val reach = profile.voice * when (kind) {
            BarkKind.SPOTTED, BarkKind.HURT, BarkKind.ALLY_DOWN, BarkKind.GIVE_UP -> 1f
            BarkKind.HEARD, BarkKind.LOST -> 0.7f
            else -> 0.5f
        }
        w.bark(me, kind, reach, about?.x ?: me.x, about?.y ?: me.y)
    }

    // ── movement helpers ──────────────────────────────────────────────────

    internal fun stop(me: Actor) { me.moveX = 0f; me.moveY = 0f }

    private fun turnToward(me: Actor, want: Float, maxStep: Float) {
        var d = (want - me.aim) % (2 * PI.toFloat())
        if (d > PI) d -= 2 * PI.toFloat()
        if (d < -PI) d += 2 * PI.toFloat()
        me.aim += d.coerceIn(-maxStep, maxStep)
    }

    /** Straight to a point a step or two away (cover and lean tiles). True once there. */
    private fun walkExact(me: Actor, x: Float, y: Float, speed: Float): Boolean {
        val dx = x - me.x; val dy = y - me.y
        val len = hypot(dx, dy)
        if (len < ARRIVED_TILES) { stop(me); return true }
        val k = speed * (len / SLOW_WITHIN_TILES).coerceIn(0.3f, 1f)
        me.moveX = dx / len * k; me.moveY = dy / len * k
        return false
    }

    /**
     * Walks along an A* path to (gx, gy) at [speed] (a share of full speed). True once there, or when there is no way:
     * check [unreachable]. A path costs one of this tick's searches; without one the bot waits for the next tick.
     */
    internal fun moveTo(w: World, me: Actor, gx: Float, gy: Float, speed: Float, dt: Float, arrive: Float = 0.8f): Boolean {
        unreachable = false
        if (dist(me.x, me.y, gx, gy) < arrive) { stop(me); return true }
        repath -= dt
        val goalMoved = dist(gx, gy, pathGoalX, pathGoalY) > 1.5f
        if (path.isEmpty() || goalMoved || repath <= 0f) {
            if (w.ai.takePath()) {
                path = route(w, me, gx, gy)
                pathIdx = 0; pathGoalX = gx; pathGoalY = gy; repath = 2f + w.rng.nextFloat()
                if (path.isEmpty()) { stop(me); unreachable = true; return true } // give up on it
            } else if (path.isEmpty() || goalMoved) { stop(me); return false } else repath = 0.1f
        }
        while (pathIdx < path.size && dist(me.x, me.y, path[pathIdx].first, path[pathIdx].second) < minOf(0.45f, arrive)) pathIdx++
        if (pathIdx >= path.size) { stop(me); return true }
        val (nx, ny) = path[pathIdx]
        w.map.door(nx.toInt(), ny.toInt())?.let { if (!it.open && !it.locked) w.toggleDoor(me, it) }
        val dx = nx - me.x; val dy = ny - me.y
        val len = hypot(dx, dy).coerceAtLeast(1e-3f)
        me.moveX = dx / len * speed; me.moveY = dy / len * speed
        if (mode != Mode.COMBAT || !s.sees) turnToward(me, atan2(dy, dx), profile.turnRate * dt)
        return false
    }

    /**
     * The way to (gx, gy). findPath comes back empty both when the goal is not walkable and when we already stand on its tile, and
     * neither is "unreachable": a heard position is blurred and can land in a wall beside the speaker, and a door-closing walk ends
     * inside the goal tile. Only a goal that is walkable and still has no way to it counts as unreachable.
     */
    private fun route(w: World, me: Actor, gx: Float, gy: Float): List<Pair<Float, Float>> {
        val sx = me.x.toInt(); val sy = me.y.toInt()
        val direct = w.map.findPath(sx, sy, gx.toInt(), gy.toInt())
        if (direct.isNotEmpty()) return direct
        if (sx == gx.toInt() && sy == gy.toInt()) return listOf(gx to gy)
        val near = w.map.nearestWalkable(gx, gy)
        if (near.first.toInt() == gx.toInt() && near.second.toInt() == gy.toInt()) return direct
        if (near.first.toInt() == sx && near.second.toInt() == sy) return listOf(near)
        return w.map.findPath(sx, sy, near.first.toInt(), near.second.toInt())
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
    fun debugState() = "$mode $stance target=${target?.name} sees=${s.sees}"

    private companion object {
        const val PERCEIVE_SEC = 0.15f
        const val RAISE_DROP_PER_SEC = 3f
        const val HIT_REACT_SHARE = 0.6f
        const val INVESTIGATE_SEC = 25f
        const val BELL_INVESTIGATE_SEC = 40f
        const val HEARD_BARK_CHANCE = 0.5f
        const val SEARCH_SEC = 10f
        /** How long a man sent to look at a place keeps going there. */
        const val LOOK_AT_SEC = 40f
        /** A man the player cannot see leaves cover after this long out of the picture, and does not look for cover for the second after it. */
        const val OFF_SCREEN_COVER_SEC = 2.5f
        const val OFF_SCREEN_NO_COVER_SEC = 6f
        const val OFF_SCREEN_ARRIVE_TILES = 3f
        const val AHEAD_SEC = 1.5f
        const val HOLD_SEC = 15f
        const val SETTLE_SEC = 1.6f
        const val SUPPRESS_SEC = 10f
        const val RUN_BASE = 0.85f
        const val HURT_SHARE = 0.7f
        const val COVER_AFTER_SEC = 0.3f
        const val NO_COVER_RETRY_SEC = 4f
        const val TO_COVER_MAX_SEC = 8f
        /** From here he walks straight onto the cover tile; from farther a straight line can end at a wall corner. */
        const val NEAR_TILE_TILES = 0.7f
        const val BLOCKED_SHOT_SEC = 3f
        const val FRIEND_FLIP_HOLD_SEC = 1.2f
        const val TOO_CLOSE_TILES = 1.6f
        const val FLANK_ENDS_NEAR_TILES = 2.5f
        const val STRAFE_LOOK_TILES = 0.4f
        const val ARRIVED_TILES = 0.15f
        const val SLOW_WITHIN_TILES = 0.6f
        const val LEAN_ARRIVED = 0.12f
        const val HEAL_RETRY_SEC = 4f
        const val FLEE_RECOVER_SHARE = 0.25f
        const val FLEE_RECENT_SEC = 4f
        const val FLEE_STEP_TILES = 8f
        const val FLEE_UNSEEN_SEC = 5f
        const val FLEE_CALM_SEC = 10f
        const val CORNERED_TILES = 4f
        const val PEEK_MIN_SEC = 1.0f
        const val PEEK_VAR_SEC = 0.9f
        const val PEEK_NOTHING_SEC = 1.2f
        const val EMPTY_PEEKS_MAX = 2
        const val FLANK_MIN_HP = 0.5f
        const val FLANK_COOLDOWN_SEC = 10f
        const val GIVE_UP_WALK_TILES = 25f
        /** A Wader who loses his man stands and waits this long, if he had him in sight for longer than a glimpse. */
        const val LOST_WAIT_SEC = 2.5f
        const val GLIMPSE_SEC = 1f
        /** Not shot at for this long counts as a fresh fight, which opens with a call; the shot follows [FIRE_LEAD_SEC] after it. */
        const val FIRE_STREAK_SEC = 2f
        const val FIRE_QUIET_SEC = 1.8f
        const val FIRE_LEAD_SEC = 0.3f
        const val BARK_GAP_SEC = 2.5f
        const val BARK_ANY_GAP_SEC = 0.5f
        val GUNS = listOf(Slot.PRIMARY, Slot.HOLSTER)
    }
}
