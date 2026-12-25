package com.blarkov.game.render

import android.util.SparseArray
import com.blarkov.game.core.Actor
import com.blarkov.game.core.DeathFall
import com.blarkov.game.core.Faction
import com.blarkov.game.core.Gait
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Tuning
import com.blarkov.game.core.World
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** People are drawn larger than their model (art bible, section 2), so they read on a phone. */
const val PERSON_SCALE = 1.45f

/** What the picture of one person remembers between frames. Simulation state stays in [Actor]. */
class ActorView(val actor: Actor) {
    private var lastX = actor.x
    private var lastY = actor.y
    private var lastAim = actor.aim
    private var lastDist = actor.walkDist
    /** Interpolated for this frame. */
    var x = actor.x; private set
    var y = actor.y; private set
    var aim = actor.aim; private set
    /** 0..1 through a walk cycle; the left foot lands at 0, the right at 0.5. */
    var stride = 0f; private set
    var legsAngle = actor.aim; private set
    var moving = 0f; private set
    /** 0..1: how much of it the player can see now. */
    var seen = 0f; private set
    /** 0 at rest, 1 raised to shoot. */
    var raised = 0f; private set
    /** 0..1: gun pulled back because something is right in front. */
    var blocked = 0f; private set
    val kick = Spring(520f, 30f)
    val twist = Spring(380f, 26f)
    var deadFor = -1f; private set
    /** A body lies longer than the person stood. This moves the picture off walls it would lie across. */
    var fallX = 0f; private set
    var fallY = 0f; private set
    var time = actor.id * 1.7f; private set
    /** World position of the muzzle and the ejection port, from the last frame drawn. */
    var muzzleX = actor.x; var muzzleY = actor.y
    var ejectX = actor.x; var ejectY = actor.y
    /** From the person to the muzzle. */
    var muzzleDist = Tuning.MUZZLE_OFFSET

    /** Before each simulation step. */
    fun remember() { lastX = actor.x; lastY = actor.y; lastAim = actor.aim }

    /** After each simulation step. */
    fun step(w: World, grid: RayGrid, effects: Effects, sightRange: Float, dt: Float) {
        val a = actor
        time += dt
        val moved = a.walkDist - lastDist
        lastDist = a.walkDist
        val busy = a.reloading || a.healing
        raised += ((if (!busy && (a.triggerHeld || a.sinceShot < RAISED_SEC)) 1f else 0f) - raised) * (dt * 12f).coerceAtMost(1f)
        moving += ((if (a.speedNow > 0.25f) 1f else 0f) - moving) * (dt * 14f).coerceAtMost(1f)
        // Walking backwards: the legs keep facing the way the body does and run in reverse.
        var want = a.moveAngle
        val backwards = abs(wrapAngle(a.moveAngle - a.aim)) > BACKWARDS_RAD
        if (backwards) want += PI_F
        if (moving < 0.5f) want = if (abs(wrapAngle(a.aim - legsAngle)) > STANCE_RAD) a.aim else legsAngle
        legsAngle = lerpAngle(legsAngle, want, (dt * 11f).coerceAtMost(1f))
        stride += (if (backwards) -moved else moved) / cycleLength(a.gait)
        val near = max(NEAR_REACH, muzzleDist)
        val free = if (a.alive) grid.free(a.x, a.y, a.aim, near) else near
        blocked += (((near - free) / BLOCKED_FULL).coerceIn(0f, 1f) - blocked) * (dt * 12f).coerceAtMost(1f)
        kick.step(dt); twist.step(dt)
        val p = w.player
        val canSee = a.isPlayer || a === p || (hypotF(a.x - p.x, a.y - p.y) < sightRange && grid.sees(p.x, p.y, a.x, a.y))
        seen = (seen + (if (canSee) dt else -dt) * SEEN_RATE).coerceIn(0f, 1f)
        if (!a.alive) {
            if (deadFor < 0f) { deadFor = 0f; findRoom(grid) }
            else if (deadFor < POOL_AT && deadFor + dt >= POOL_AT) effects.pool(a.x + fallX + cos(a.aim) * 0.15f, a.y + fallY + sin(a.aim) * 0.15f)
            deadFor += dt
        }
    }

    private fun findRoom(grid: RayGrid) {
        val along = push(grid, actor.aim, BODY_LONG); val across = push(grid, actor.aim + PI_F / 2f, BODY_WIDE)
        val c = cos(actor.aim); val s = sin(actor.aim)
        fallX = c * along - s * across; fallY = s * along + c * across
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
    }

    fun fired() {
        val k = actor.weapon?.def?.weapon?.recoilKick ?: 1f
        kick.vel -= (1.3f + 0.5f * k).coerceAtMost(4f)
        twist.vel += (if ((time * 997f).toInt() % 2 == 0) 1f else -1f) * (0.6f + 0.35f * k).coerceAtMost(2.6f)
        raised = 1f
    }

    fun frame(alpha: Float) {
        x = lerp(lastX, actor.x, alpha); y = lerp(lastY, actor.y, alpha)
        aim = lerpAngle(lastAim, actor.aim, alpha)
    }

    companion object {
        private const val BODY_LONG = 1.3f
        private const val BODY_WIDE = 0.65f
        /** Tiles walked in one full cycle, two footsteps. */
        fun cycleLength(g: Gait) = 2f * when (g) { Gait.CREEP -> Tuning.STRIDE_CREEP; Gait.WALK -> Tuning.STRIDE_WALK; Gait.SPRINT -> Tuning.STRIDE_SPRINT }
        private const val RAISED_SEC = 1.6f
        private const val BACKWARDS_RAD = 1.9f
        private const val STANCE_RAD = 0.8f
        private const val NEAR_REACH = 1.0f
        private const val BLOCKED_FULL = 0.7f
        private const val SEEN_RATE = 7f
        private const val POOL_AT = 0.7f
    }
}

/** All people in the raid, by actor id. */
class ActorViews {
    private val views = SparseArray<ActorView>()

    fun byId(id: Int): ActorView? = views.get(id)

    fun of(a: Actor): ActorView {
        val v = views.get(a.id)
        if (v != null && v.actor === a) return v
        return ActorView(a).also { views.put(a.id, it) }
    }

    fun remember(w: World) { for (i in 0 until w.actors.size) of(w.actors[i]).remember() }
}

/** Puts a person together from atlas layers, all facing east in the art and turned here. Layer order and anchors: art/characters. */
class ActorRenderer(private val atlas: Atlas) {
    /** All the animations of one outfit. */
    private inner class Look(name: String) {
        private val look = if (atlas.find("torso/$name/aim") != null || atlas.findAnim("torso/$name/ready") != null || name == FALLBACK) name else FALLBACK
        val idle = atlas.anim("legs/$look/idle")
        val walk = atlas.anim("legs/$look/walk")
        val sprint = atlas.anim("legs/$look/sprint")
        val crouch = atlas.anim("legs/$look/crouch")
        val ready = Layers(look, "ready", "ready"); val aim = Layers(look, "aim", "aim")
        val pistolReady = Layers(look, "pistol_ready", "ready"); val pistolAim = Layers(look, "pistol_aim", "aim")
        val reload = Layers(look, "reload", "reload"); val reloadShell = Layers(look, "reload_shell", "reload"); val reloadPistol = Layers(look, "reload_pistol", "reload")
        val heal = Layers(look, "heal", "heal"); val loot = Layers(look, "loot", "loot"); val hit = Layers(look, "hit", "hit")
        val deaths = Array(DeathFall.values().size) { atlas.anim("death/${look}_${DeathFall.values()[it].name.lowercase()}") }
    }

    private inner class Layers(look: String, name: String, fallback: String) {
        private val use = if (atlas.findAnim("torso/$look/$name") != null || atlas.find("torso/$look/$name") != null) name else fallback
        val torso = atlas.anim("torso/$look/$use")
        val arms = atlas.anim("arms/$look/$use")
        /** Hands lie over the gun, the head over both. */
        val hands = atlas.anim("hands/$look/$use")
        val head = atlas.anim("head/$look/$use")
    }

    private val looks = arrayOfNulls<Look>(Faction.values().size)
    private val items = HashMap<String, Sprite>()

    private fun look(f: Faction): Look = looks[f.ordinal] ?: Look(when (f) { Faction.PLAYER -> "player"; Faction.SCAV -> "wader"; Faction.PMC -> "runner"; Faction.KEEPER -> "wader" }).also { looks[f.ordinal] = it }
    private fun item(prefix: String, id: String): Sprite = items[id] ?: atlas.sprite(prefix + id).also { items[id] = it }

    fun drawBody(v: ActorView, b: SpriteBatch) {
        val a = v.actor
        val anim = look(a.faction).deaths[(a.deathFall ?: DeathFall.SIDE).ordinal]
        val s = anim.at((v.deadFor * DEATH_FPS / DEATH_FRAMES).coerceIn(0f, 0.999f))
        val slide = (v.deadFor * 3f).coerceIn(0f, 1f)
        b.draw(s, v.x + v.fallX * slide, v.y + v.fallY * slide, cos(v.aim), sin(v.aim), PERSON_SCALE, lerp(1.4f, 0.3f, (v.deadFor * 2f).coerceIn(0f, 1f)))
    }

    /** [looting] is true while the player's hands are in a container. */
    fun draw(v: ActorView, b: SpriteBatch, looting: Boolean) {
        val a = v.actor
        val l = look(a.faction)
        val crouched = a.crouch
        // Legs, turned with movement, then a step of the walk matched to the ground covered.
        val legs = if (v.moving < 0.4f && !crouched) l.idle else when (a.gait) { Gait.CREEP -> l.crouch; Gait.WALK -> l.walk; Gait.SPRINT -> l.sprint }
        val down = if (crouched) CROUCH_HEIGHT else 1f
        val flinch = a.flinch / Tuning.HIT_FLINCH_SEC
        // The body rides the hips: a small lean into the walk, a bob twice per cycle, a knock when hit.
        val bob = sin(v.stride * 4f * PI_F) * 0.012f * v.moving
        val sway = sin(v.stride * 2f * PI_F) * 0.035f * v.moving
        val ox = cos(a.moveAngle) * 0.05f * v.moving + cos(a.flinchAngle) * 0.09f * flinch
        val oy = sin(a.moveAngle) * 0.05f * v.moving + sin(a.flinchAngle) * 0.09f * flinch
        b.draw(legs.at(v.stride), v.x, v.y, cos(v.legsAngle), sin(v.legsAngle), PERSON_SCALE, 0.7f * down)

        val gun = a.weapon
        val spec = gun?.def?.weapon
        val pistol = spec != null && gun.def.w <= PISTOL_CELLS
        val layers: Layers; val phase: Float
        when {
            looting -> { layers = l.loot; phase = v.time * 30f / 16f }
            a.reloading -> { layers = if (pistol) l.reloadPistol else if (spec?.pump == true) l.reloadShell else l.reload; phase = if (spec?.pump == true) shellPhase(a) else a.reloadFrac }
            a.healing -> { layers = l.heal; phase = v.time * 1.5f }
            flinch > 0f && v.raised < 0.5f -> { layers = l.hit; phase = 1f - flinch }
            v.raised > 0.5f -> { layers = if (pistol) l.pistolAim else l.aim; phase = 0f }
            else -> { layers = if (pistol) l.pistolReady else l.ready; phase = v.time * READY_LOOPS_PER_SEC }
        }
        val torso = layers.torso.at(phase)
        val breath = sin(v.time * 1.9f) * 0.012f
        val angle = v.aim + sway * (1f - 0.6f * v.raised) + breath + v.twist.pos * 0.35f + wrapAngle(a.flinchAngle - v.aim) * 0.05f * flinch
        val c = cos(angle); val s = sin(angle)
        val back = v.kick.pos * 0.3f - v.blocked * 0.10f
        val x = v.x + ox + c * (back + bob); val y = v.y + oy + s * (back + bob)
        val h = TORSO_HEIGHT * down
        b.draw(torso, x, y, c, s, PERSON_SCALE, h)
        worn(a, Slot.BACKPACK, b, x, y, c, s, h)
        worn(a, Slot.ARMOR, b, x, y, c, s, h + 0.02f)
        worn(a, Slot.RIG, b, x, y, c, s, h + 0.03f)
        b.draw(layers.arms.at(phase), x, y, c, s, PERSON_SCALE, h)

        if (gun != null && spec != null) {
            val grip = torso.anchor("grip") ?: torso.anchor("hand") ?: DEFAULT_GRIP
            // Close to a wall the gun comes back and swings aside instead of poking through it. Recoil moves it further than the arms.
            val ga = angle + v.blocked * BLOCKED_TURN + v.twist.pos * 0.5f + (if (v.raised < 0.5f) sin(v.time * 1.3f) * 0.015f else 0f)
            val gc = cos(ga); val gs = sin(ga)
            val gx = (grip[0] + v.kick.pos * 0.35f - v.blocked * 0.12f) * PERSON_SCALE; val gy = grip[1] * PERSON_SCALE
            val wx = x + gx * c - gy * s; val wy = y + gx * s + gy * c
            val w = item("wpn/", gun.def.id)
            if (!looting && !a.healing) b.draw(w, wx, wy, gc, gs, PERSON_SCALE, h)
            val m = w.anchor("muzzle") ?: DEFAULT_MUZZLE; val e = w.anchor("eject") ?: DEFAULT_GRIP
            v.muzzleX = wx + (m[0] * gc - m[1] * gs) * PERSON_SCALE; v.muzzleY = wy + (m[0] * gs + m[1] * gc) * PERSON_SCALE
            v.ejectX = wx + (e[0] * gc - e[1] * gs) * PERSON_SCALE; v.ejectY = wy + (e[0] * gs + e[1] * gc) * PERSON_SCALE
            v.muzzleDist = hypotF(v.muzzleX - v.x, v.muzzleY - v.y)
        }
        b.draw(layers.hands.at(phase), x, y, c, s, PERSON_SCALE, h)
        b.draw(layers.head.at(phase), x, y, c, s, PERSON_SCALE, h + 0.2f)
        val hat = a.equipment[Slot.HELMET]
        if (hat != null) {
            val at = torso.anchor("head") ?: NO_OFFSET
            val hx = at[0] * PERSON_SCALE; val hy = at[1] * PERSON_SCALE
            b.draw(item("gear/", hat.def.id), x + hx * c - hy * s, y + hx * s + hy * c, c, s, PERSON_SCALE, h + 0.2f)
        }
    }

    private fun worn(a: Actor, slot: Slot, b: SpriteBatch, x: Float, y: Float, c: Float, s: Float, h: Float) {
        val i = a.equipment[slot] ?: return
        b.draw(item("gear/", i.def.id), x, y, c, s, PERSON_SCALE, h)
    }

    /** Pump guns load shell by shell: one pass of the animation per shell. */
    private fun shellPhase(a: Actor): Float {
        val beats = max(1, a.reloadPlan.size - 1)
        return (a.reloadFrac * beats) % 1f
    }

    private companion object {
        const val FALLBACK = "runner"
        const val PISTOL_CELLS = 2
        const val CROUCH_HEIGHT = 0.62f
        const val TORSO_HEIGHT = 1.4f
        const val DEATH_FPS = 30f
        const val DEATH_FRAMES = 18f
        const val READY_LOOPS_PER_SEC = 0.35f
        const val BLOCKED_TURN = 0.55f
        val DEFAULT_GRIP = floatArrayOf(0.2f, 0.1f)
        val DEFAULT_MUZZLE = floatArrayOf(0.4f, 0f)
        val NO_OFFSET = floatArrayOf(0f, 0f)
    }
}
