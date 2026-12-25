package com.blarkov.game.render

import com.blarkov.game.core.Actor
import com.blarkov.game.core.DeathFall
import com.blarkov.game.core.FireMode
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Gait
import com.blarkov.game.core.Mode
import com.blarkov.game.core.Tuning
import com.blarkov.game.core.World
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** People are drawn larger than their model (art bible, section 3), so they read on a phone. */
const val PERSON_SCALE = 1.45f

/** What the picture of one person remembers between frames. Simulation state stays in [Actor]. */
class ActorView(val actor: Actor) {
    private var lastX = actor.x
    private var lastY = actor.y
    private var lastAim = actor.aim
    private var lastDist = actor.walkDist
    private var lastFlinch = 0f
    /** Interpolated for this frame. */
    var x = actor.x; private set
    var y = actor.y; private set
    var aim = actor.aim; private set
    /** 0..1 through a walk cycle; the left foot lands at 0, the right at 0.5. */
    var stride = 0f; private set
    var legsAngle = actor.aim; private set
    /** The turn from the old legs to the new when the feet swap to walking backwards (or back), so the old pair can fade out where it was. */
    var legsOffset = 0f; private set
    private var reversing = false
    /** The way the body is drawn facing: follows the aim at about [BODY_TURN_RATE] a second, so a flick of the stick is not a one-frame spin. The bullet keeps the true aim. */
    var body = actor.aim; private set
    private var bodyNow = actor.aim
    private var lastBody = actor.aim
    var moving = 0f; private set
    /** 0..1: how much of it the player can see now. */
    var seen = 0f; private set
    /** 0 at rest, 1 raised to shoot. */
    var raised = 0f; private set
    /** 0..1: gun pulled back because something is right in front. */
    var blocked = 0f; private set
    /** 0..1: bent forward into a sprint. */
    var lean = 0f; private set
    /** Along the barrel, settling slower for a heavier gun. */
    val kick = Spring(520f, 30f)
    val twist = Spring(380f, 26f)
    /** Where the last hit pushed the body, in tiles, and a dip at each heavy footfall. */
    val hitX = Spring(300f, 20f)
    val hitY = Spring(300f, 20f)
    val dip = Spring(260f, 16f)
    val notice = Notice()
    /** The start when he sees someone: how much larger he is drawn as he stands up straight. */
    val rise = Spring(420f, 20f)
    /** How far the head is turned ahead of the body, toward whom he has just seen. */
    var look = 0f; private set
    /** How far the shoulders, and the gun with them, are pulled back from him; they come round as the gun comes out. */
    var blade = 0f; private set
    var deadFor = -1f; private set
    /** True from the first moment a dead person was in sight: the body stays drawn from then on, and only then does it bleed. */
    var foundDead = false; private set
    private var poolLaid = false
    /** A body lies longer than the person stood. This moves the picture off walls it would lie across. */
    var fallX = 0f; private set
    var fallY = 0f; private set
    var time = actor.id * 1.7f; private set
    /** World position of the muzzle and the ejection port, from the last frame drawn. */
    var muzzleX = actor.x; var muzzleY = actor.y
    var ejectX = actor.x; var ejectY = actor.y
    /** Where a lantern on the body hangs, from the last frame drawn; the person's own place when there is none. */
    var lampX = actor.x; var lampY = actor.y
    /** From the person to the muzzle. */
    var muzzleDist = Tuning.MUZZLE_OFFSET

    /** The arms animation now and the one before it, both kept running while [poseFade] crosses over. */
    var pose = Pose.READY; private set
    var prevPose = Pose.READY; private set
    var poseTime = 0f; private set
    var prevPoseTime = 0f; private set
    var progress = 0f; private set
    var prevProgress = 0f; private set
    val poseFade = Fade(POSE_FADE_SEC)
    var legs = LegsSet.IDLE; private set
    var prevLegs = LegsSet.IDLE; private set
    val legsFade = Fade(LEGS_FADE_SEC)
    /** 0..1 how loaded and how tired, for sway, breath and steps. */
    var load = 0f; private set
    var tired = 0f; private set
    /** Seconds since a pump gun was fired, or -1. */
    var pumpClock = -1f; private set
    private var lastGun: String? = actor.weapon?.def?.id
    /** The gun just put away, and how much of it is still drawn (1 to 0). */
    var oldGun: String? = null; private set
    var oldGunFade = 0f; private set
    private var ringLeft = 0f
    private var raiseLeft = 0f
    /** Seconds since the last hit while it still counts as a fresh one, for [Pose.choose]. */
    private var hitFor = 0f
    private var burdenIn = 0f
    private val input = PoseInput()
    /** The gun in hand is a pistol: it is holstered, not slung, when the hands are busy. */
    val pistol get() = input.pistol

    /** Before each simulation step. */
    fun remember() { lastX = actor.x; lastY = actor.y; lastAim = actor.aim; lastBody = bodyNow }

    /** A new gun in the hands plays the raise, and the old one lets go over its first half. */
    private fun swapGuns(dt: Float) {
        val now = actor.weapon?.def?.id
        if (now != lastGun) {
            if (actor.alive && lastGun != null && now != null) { oldGun = lastGun; oldGunFade = 1f; raiseLeft = Pose.RAISE_SEC }
            lastGun = now
        }
        if (oldGunFade > 0f) oldGunFade = max(0f, oldGunFade - dt / (Pose.RAISE_SEC / 2f))
    }

    /** After each simulation step. */
    fun step(w: World, grid: RayGrid, effects: Effects, sightRange: Float, dt: Float) {
        val a = actor
        time += dt
        bodyNow = if (a.alive) lerpAngle(bodyNow, a.aim, (dt * BODY_TURN_RATE).coerceAtMost(1f)) else a.aim
        val moved = a.walkDist - lastDist
        lastDist = a.walkDist
        val busy = a.reloading || a.healing
        raised += (raisedTarget(!busy && (a.triggerHeld || a.sinceShot < RAISED_SEC), a.raise, busy) - raised) * (dt * 12f).coerceAtMost(1f)
        moving += ((if (a.speedNow > 0.25f) 1f else 0f) - moving) * (dt * 14f).coerceAtMost(1f)
        // Walking backwards: the legs keep facing the way the body does and run in reverse.
        var want = a.moveAngle
        // Walking backwards starts past BACKWARDS_RAD and ends short of BACKWARDS_OUT_RAD, so a strafe near the limit does not swap the feet every few frames.
        val backwards = stillBackwards(reversing, a.moveAngle, a.aim, BACKWARDS_RAD, BACKWARDS_OUT_RAD)
        if (backwards) want += PI_F
        if (moving < 0.5f) want = if (abs(wrapAngle(a.aim - legsAngle)) > STANCE_RAD) a.aim else legsAngle
        else if (backwards != reversing) {
            // The feet swap in one step; the old pair fades out where it was.
            legsOffset = wrapAngle(legsAngle - want); legsAngle = want; prevLegs = legs; legsFade.restart()
        }
        reversing = backwards
        legsAngle = lerpAngle(legsAngle, want, (dt * 11f).coerceAtMost(1f))
        stride += (if (backwards) -moved else moved) / cycleLength(a.gait)
        val near = max(NEAR_REACH, muzzleDist)
        val free = if (a.alive) grid.free(a.x, a.y, a.aim, near) else near
        blocked += (((near - free) / BLOCKED_FULL).coerceIn(0f, 1f) - blocked) * (dt * 12f).coerceAtMost(1f)
        val sprinting = a.alive && a.gait == Gait.SPRINT && moving > 0.5f
        lean += ((if (sprinting) 1f else 0f) - lean) * (dt * 9f).coerceAtMost(1f)
        burden(dt)
        tuneSprings()
        noticing(dt)
        kick.step(dt); twist.step(dt); rise.step(dt); hitX.step(dt); hitY.step(dt); dip.step(dt)
        if (pumpClock >= 0f) { pumpClock += dt; if (pumpClock > PUMP_SEC) pumpClock = -1f }
        if (a.flinch > lastFlinch + 0.001f) struck()
        lastFlinch = a.flinch
        if (ringLeft > 0f) ringLeft -= dt
        if (raiseLeft > 0f) raiseLeft -= dt
        if (hitFor > 0f) hitFor -= dt
        swapGuns(dt)
        choosePose(w, sprinting, dt)
        // Bent over a body or a bandage he is down on his haunches, not standing with a bent back.
        val kind = if ((pose == Pose.LOOT || pose == Pose.HEAL) && moving < 0.4f) LegsSet.CROUCH_IDLE else legsKind(a.crouch, sprinting, moving)
        if (kind != legs) { prevLegs = legs; legs = kind; legsFade.restart() }
        legsFade.step(dt)
        if (legsFade.done) legsOffset = 0f
        val p = w.player
        val canSee = a.isPlayer || a === p || (!p.alive && p.lastDamagedBy === a) ||
            (hypotF(a.x - p.x, a.y - p.y) < sightRange && grid.sees(p.x, p.y, a.x, a.y))
        seen = (seen + (if (canSee) dt else -dt) * SEEN_RATE).coerceIn(0f, 1f)
        if (!a.alive) {
            if (deadFor < 0f) { deadFor = 0f; findRoom(grid, w.map) }
            if (seen > 0.5f) foundDead = true
            // The pool is laid when the body is first seen, so there is never blood on an empty floor.
            if (foundDead && !poolLaid && deadFor >= POOL_AT) { poolLaid = true; effects.pool(chestX(1f), chestY(1f)) }
            deadFor += dt
        }
    }

    /** Where the chest of a body lies: the body's origin is at the feet, and a fall backward lies away from the way he faced, forward toward it. */
    fun chestX(slide: Float) = actor.x + fallX * slide + cos(actor.aim) * chestAlong()
    fun chestY(slide: Float) = actor.y + fallY * slide + sin(actor.aim) * chestAlong()
    private fun chestAlong() = when (actor.deathFall ?: DeathFall.SIDE) { DeathFall.BACK -> -CHEST_AT; DeathFall.FRONT -> CHEST_AT; DeathFall.SIDE -> 0.15f }

    /** He has seen someone: he starts, and his head is round before his shoulders are. */
    private fun noticing(dt: Float) {
        val a = actor; val brain = a.brain
        val t = brain?.target?.takeIf { a.alive && !a.surrendered && brain.mode == Mode.COMBAT }
        val began = notice.step(t != null, a.raise, dt)
        val to = if (t == null) 0f else atan2(t.y - a.y, t.x - a.x)
        if (began) { rise.vel += START_RISE; hitX.vel -= cos(to) * START_BACK; hitY.vel -= sin(to) * START_BACK }
        if (notice.on) markMine = t?.isPlayer == true
        val want = if (notice.on) wrapAngle(to - bodyNow).coerceIn(-LOOK_MAX, LOOK_MAX) else 0f
        blade += ((if (notice.on) BLADE * (1f - Pose.tellProgress(notice.tell)) else 0f) - blade) * (dt * BLADE_RATE).coerceAtMost(1f)
        look += (want - look) * (dt * (if (notice.on) LOOK_SNAP else LOOK_BACK)).coerceAtMost(1f)
    }

    /** 0..1: the mark over someone who has just seen the player. It is there only as far as he can be seen himself. */
    val mark get() = if (markMine && actor.alive) notice.mark * seen else 0f
    private var markMine = false

    /** Weight and breath change slowly: look at them twice a second. */
    private fun burden(dt: Float) {
        burdenIn -= dt
        if (burdenIn > 0f) return
        burdenIn = BURDEN_EVERY
        load = Burden.load(actor.equipment.totalWeight())
        tired = Burden.tired(actor.stamina, actor.staminaMax, actor.breathless)
    }

    /** A heavy gun swings slowly, a light one snaps back; a loaded person settles slower too. */
    private fun tuneSprings() {
        val weight = actor.weapon?.def?.weight ?: 1f
        val stiff = Burden.gunStiffness(weight, automatic())
        kick.tune(stiff, 0.5f)
        twist.tune(stiff * 0.75f, 0.45f)
        dip.tune(260f - 90f * load, 0.4f)
    }

    private fun automatic() = actor.weapon?.def?.weapon?.modes?.contains(FireMode.AUTO) == true

    /** The picture's reaction to a hit: pushed along the bullet's path, shoulders turned toward the side it came from. */
    private fun struck() {
        val a = actor
        val side = sin(a.flinchAngle - a.aim)
        // The rest of a burst shoves him half as hard and does not hold the flinch: it is the first hit that shows, then each one after a beat.
        val again = hitFor > 0f
        val push = (4.5f + 3.5f * (1f - load * 0.4f)) * (if (again) AGAIN_PUSH else 1f)
        hitX.vel += cos(a.flinchAngle) * push; hitY.vel += sin(a.flinchAngle) * push
        twist.vel += side * 9f - cos(a.flinchAngle - a.aim) * 2.5f
        kick.vel -= 2f
        // A bot with his gun up flinches with his arms for [HIT_SHOW_SEC] after a hit (`freshHit`); the player's arms stay on his gun.
        if (!again) hitFor = HIT_SHOW_SEC
    }

    private fun choosePose(w: World, sprinting: Boolean, dt: Float) {
        val a = actor
        val gun = a.weapon; val spec = gun?.def?.weapon
        val i = input
        i.looting = a.isPlayer && (w.openBox != null || w.openBody != null)
        i.healing = a.healing; i.ringing = ringLeft > 0f; i.surrendered = a.surrendered
        i.reloading = a.reloading; i.pump = spec?.pump == true; i.pistol = spec != null && gun.def.w <= PISTOL_CELLS
        i.armed = spec != null && !a.surrendered
        i.sprinting = sprinting; i.breathless = a.breathless; i.raised = raised
        i.flinching = a.flinch > 0f
        i.freshHit = !a.isPlayer && hitFor > 0f
        // From a run to a raised gun takes its own six frames.
        if (Pose.isSprint(pose) && !sprinting && raiseLeft <= 0f) raiseLeft = Pose.RAISE_SEC
        i.raiseLeft = raiseLeft; i.tell = notice.tell
        val next = Pose.choose(i)
        if (next != pose) {
            prevPose = pose; prevPoseTime = poseTime; prevProgress = progress
            pose = next; poseTime = 0f
            poseFade.restart()
        }
        poseTime += dt
        if (!poseFade.done) { prevPoseTime += dt; if (prevPose.startsWith("reload")) prevProgress = 1f }
        progress = progressOf(pose)
        poseFade.step(dt)
    }

    private fun progressOf(p: String): Float = when {
        p == Pose.RELOAD_SHELL -> shellPhase()
        p.startsWith("reload") -> actor.reloadFrac
        p == Pose.HIT || p == Pose.PISTOL_HIT -> 1f - actor.flinch / Tuning.HIT_FLINCH_SEC
        (p == Pose.RAISE || p == Pose.PISTOL_RAISE) && notice.on && raiseLeft <= 0f -> Pose.tellProgress(notice.tell)
        p == Pose.RAISE || p == Pose.PISTOL_RAISE -> 1f - raiseLeft / Pose.RAISE_SEC
        else -> 0f
    }

    /** Pump guns load shell by shell: one pass of the animation per shell. */
    private fun shellPhase(): Float {
        val beats = max(1, actor.reloadPlan.size - 1)
        return (actor.reloadFrac * beats) % 1f
    }

    private fun findRoom(grid: RayGrid, map: GameMap) {
        val along = push(grid, actor.aim, BODY_LONG); val across = push(grid, actor.aim + PI_F / 2f, BODY_WIDE)
        val c = cos(actor.aim); val s = sin(actor.aim)
        fallX = c * along - s * across; fallY = s * along + c * across
        // A body lying half under the eaves is cut in two by the roof: move it out from under.
        for (r in map.roofs) {
            val e = WorldRenderer.EAVES
            val out = pushFromRect(actor.x + fallX, actor.y + fallY, r.x - e, r.y - e, r.x + r.w + e, r.y + r.h + e, BODY_REACH)
            fallX += out[0]; fallY += out[1]
        }
    }

    /** How far to move along [angle] so that [half] is free on both sides, or the middle when it is too tight. */
    private fun push(grid: RayGrid, angle: Float, half: Float): Float {
        val ahead = grid.free(actor.x, actor.y, angle, half); val behind = grid.free(actor.x, actor.y, angle + PI_F, half)
        return if (ahead < half && behind < half) (ahead - behind) / 2f else ahead - behind
    }

    /** The sound of a footstep and the foot landing are the same moment: pull the cycle toward it. */
    fun footstep(left: Boolean) {
        val at = if (left) 0f else 0.5f
        var d = (at - stride) % 1f
        if (d > 0.5f) d -= 1f
        if (d < -0.5f) d += 1f
        stride += d * 0.35f
        // A loaded person lands harder: the body drops a little each time.
        dip.vel -= (0.25f + 1.6f * load) * (0.6f + 0.4f * moving)
    }

    /** The Lockkeeper rings his bell. */
    fun ring(seconds: Float) { ringLeft = seconds }

    /** The shot leaves along the true aim, so the drawn body (and its muzzle and ejection port) is turned to it first: after a flick the flash is on the gun. */
    private fun snapToAim() {
        val turn = wrapAngle(actor.aim - body)
        if (abs(turn) > 1e-3f) {
            val c = cos(turn); val s = sin(turn)
            var dx = muzzleX - x; var dy = muzzleY - y
            muzzleX = x + dx * c - dy * s; muzzleY = y + dx * s + dy * c
            dx = ejectX - x; dy = ejectY - y
            ejectX = x + dx * c - dy * s; ejectY = y + dx * s + dy * c
        }
        body = actor.aim; bodyNow = actor.aim; lastBody = actor.aim
    }

    fun fired() {
        snapToAim()
        val spec = actor.weapon?.def?.weapon
        val k = Recoil.punch(actor.weapon?.def)
        kick.vel -= (1.6f + 0.9f * k).coerceAtMost(7f) * (if (automatic()) AUTO_KICK else 1f)
        ringLeft = 0f
        twist.vel += (if ((time * 997f).toInt() % 2 == 0) 1f else -1f) * (0.6f + 0.35f * k).coerceAtMost(2.6f)
        if (spec?.pump == true) pumpClock = 0f
        raised = 1f
    }

    fun frame(alpha: Float) {
        x = lerp(lastX, actor.x, alpha); y = lerp(lastY, actor.y, alpha)
        aim = lerpAngle(lastAim, actor.aim, alpha)
        body = lerpAngle(lastBody, bodyNow, alpha)
    }

    companion object {
        private const val BODY_LONG = 1.12f
        private const val BODY_WIDE = 0.56f
        private const val BODY_REACH = 0.8f
        /** Tiles walked in one full cycle, two footsteps. */
        fun cycleLength(g: Gait) = 2f * when (g) { Gait.CREEP -> Tuning.STRIDE_CREEP; Gait.WALK -> Tuning.STRIDE_WALK; Gait.SPRINT -> Tuning.STRIDE_SPRINT }
        private const val AUTO_KICK = 1.5f
        private const val AGAIN_PUSH = 0.5f
        const val POSE_FADE_SEC = 0.11f
        const val LEGS_FADE_SEC = 0.14f
        const val PUMP_SEC = 0.9f
        private const val BURDEN_EVERY = 0.5f
        private const val PISTOL_CELLS = 2
        private const val RAISED_SEC = 1.6f
        private const val BACKWARDS_RAD = 1.9f
        private const val BACKWARDS_OUT_RAD = 1.45f
        private const val BODY_TURN_RATE = 28f
        private const val START_RISE = 3.6f
        private const val START_BACK = 3f
        private const val BLADE = 0.45f
        private const val BLADE_RATE = 16f
        private const val LOOK_MAX = 1.2f
        private const val LOOK_SNAP = 40f
        private const val LOOK_BACK = 8f
        private const val STANCE_RAD = 0.8f
        private const val NEAR_REACH = 1.0f
        private const val BLOCKED_FULL = 0.7f
        private const val SEEN_RATE = 7f
        private const val POOL_AT = 0.7f
        /** How long after a hit a bot flinches with his arms even though his gun is up. */
        private const val HIT_SHOW_SEC = 0.15f
        private const val CHEST_AT = 0.52f
    }
}

/** All people in the raid, by actor id. A few dozen at most, so a scan beats boxing every lookup. */
class ActorViews {
    private var ids = IntArray(16)
    private var views = arrayOfNulls<ActorView>(16)
    private var count = 0

    fun byId(id: Int): ActorView? {
        for (i in 0 until count) if (ids[i] == id) return views[i]
        return null
    }

    fun of(a: Actor): ActorView {
        for (i in 0 until count) if (ids[i] == a.id) {
            val v = views[i]
            if (v != null && v.actor === a) return v
            return ActorView(a).also { views[i] = it }
        }
        if (count == ids.size) { ids = ids.copyOf(count * 2); views = views.copyOf(count * 2) }
        return ActorView(a).also { ids[count] = a.id; views[count] = it; count++ }
    }

    fun remember(w: World) { for (i in 0 until w.actors.size) of(w.actors[i]).remember() }
}

/**
 * Where the weapon is meant to be: up while shooting, and, before the first shot, as far as the bot's own tell ([raise], 0 to 1) has come,
 * so a person who has noticed you can be told from one who has not. Reloading and healing lower it.
 */
fun raisedTarget(shooting: Boolean, raise: Float, busy: Boolean): Float = if (busy) 0f else max(if (shooting) 1f else 0f, raise.coerceIn(0f, 1f))

/**
 * How far to move a body at ([cx], [cy]) so that a circle of [reach] round it no longer overlaps the rectangle, as a pair (dx, dy).
 * Only for a middle that is outside the rectangle: a body lying inside a building stays there.
 */
fun pushFromRect(cx: Float, cy: Float, x0: Float, y0: Float, x1: Float, y1: Float, reach: Float): FloatArray {
    if (cx > x0 && cx < x1 && cy > y0 && cy < y1) return floatArrayOf(0f, 0f)
    val nx = cx.coerceIn(x0, x1); val ny = cy.coerceIn(y0, y1)
    val dx = cx - nx; val dy = cy - ny
    val d = kotlin.math.sqrt(dx * dx + dy * dy)
    if (d >= reach || d < 1e-4f) return floatArrayOf(0f, 0f)
    return floatArrayOf(dx / d * (reach - d), dy / d * (reach - d))
}
