package com.blarkov.game.render

import com.blarkov.game.core.ItemDef
import com.blarkov.game.core.Tuning
import kotlin.math.abs

/** What decides which arms animation a person is in. Reused, so choosing allocates nothing. */
class PoseInput {
    var looting = false
    var healing = false
    var ringing = false
    var surrendered = false
    var reloading = false
    var pump = false
    var pistol = false
    var armed = true
    var sprinting = false
    var breathless = false
    /** 0 at rest, 1 raised to shoot. */
    var raised = 0f
    var flinching = false
    /** Within the first moments of a hit: a bot flinches with his arms even when his gun is up. */
    var freshHit = false
    /** Seconds left of the move from running to ready. */
    var raiseLeft = 0f
    /** [Notice.tell]: 0..1 from seeing someone to the first shot, below 0 when that is not going on. */
    var tell = -1f
}

/** Names of the arms animations the art lane draws (art/characters/people.py). */
object Pose {
    const val READY = "ready"; const val AIM = "aim"; const val RAISE = "raise"; const val SPRINT = "sprint"
    const val RELOAD = "reload"; const val RELOAD_SHELL = "reload_shell"; const val RELOAD_PISTOL = "reload_pistol"
    const val HIT = "hit"; const val EMPTY = "empty"; const val EMPTY_SPRINT = "empty_sprint"
    const val SURRENDER = "surrender"; const val BREATHLESS = "breathless"; const val HEAL = "heal"; const val LOOT = "loot"; const val BELL = "bell"
    const val PISTOL_READY = "pistol_ready"; const val PISTOL_AIM = "pistol_aim"; const val PISTOL_RAISE = "pistol_raise"
    const val PISTOL_SPRINT = "pistol_sprint"; const val PISTOL_HIT = "pistol_hit"
    const val RAISE_SEC = 0.2f
    private const val RAISED_AT = 0.5f
    /** Someone who has just seen a target pulls the gun across his chest, holds it there until the first of these, and has it out in front by the second. */
    private const val TELL_OUT_AT = 0.35f
    private const val TELL_AIM_AT = 0.75f

    fun tellProgress(tell: Float) = ((tell - TELL_OUT_AT) / (TELL_AIM_AT - TELL_OUT_AT)).coerceIn(0f, 1f)

    fun isSprint(p: String) = p == SPRINT || p == EMPTY_SPRINT || p == PISTOL_SPRINT

    /** Poses that follow the simulation (reload progress, flinch) instead of running on their own clock. */
    fun followsProgress(p: String) = p.startsWith("reload") || p == HIT || p == PISTOL_HIT || p == RAISE || p == PISTOL_RAISE

    /** Poses with nothing in the hands: no gun is drawn. */
    fun handsFree(p: String) = p == HEAL || p == LOOT || p == EMPTY || p == EMPTY_SPRINT || p == SURRENDER || p == BELL

    /** Poses in which the person is bent forward: the torso, head, vest and pack are drawn in their `lean` view. Sprinting is not one: it uses `up`. */
    fun leans(p: String) = p == BREATHLESS || p == HEAL || p == LOOT

    /** Poses that breathe slowly on their own and speed up when tired. */
    fun breathes(p: String) = p == READY || p == PISTOL_READY || p == EMPTY || p == SURRENDER

    fun choose(i: PoseInput): String = when {
        i.looting -> LOOT
        i.healing -> HEAL
        i.ringing -> BELL
        i.surrendered -> SURRENDER
        i.reloading && i.armed -> if (i.pistol) RELOAD_PISTOL else if (i.pump) RELOAD_SHELL else RELOAD
        !i.armed -> if (i.sprinting) EMPTY_SPRINT else EMPTY
        i.raiseLeft > 0f && !i.sprinting -> if (i.pistol) PISTOL_RAISE else RAISE
        i.flinching && (i.raised < RAISED_AT || i.freshHit) -> if (i.pistol) PISTOL_HIT else HIT
        i.tell in 0f..TELL_AIM_AT && !i.sprinting -> if (i.pistol) PISTOL_RAISE else RAISE
        i.sprinting && i.raised < RAISED_AT -> if (i.pistol) PISTOL_SPRINT else SPRINT
        i.raised >= RAISED_AT -> if (i.pistol) PISTOL_AIM else AIM
        i.breathless -> BREATHLESS
        else -> if (i.pistol) PISTOL_READY else READY
    }
}

/**
 * From the moment someone sees a target to the moment his gun is on it. [tell] follows the simulation's raise and drives the start,
 * the head, the gun across the chest and the mark. It runs once per fight: a target lost and seen again does not start it over.
 */
class Notice {
    var tell = -1f; private set
    /** 0..1: how much of the mark is there. In at once, out over [MARK_OUT_SEC]. */
    var mark = 0f; private set
    private var was = false
    private var clock = 0f
    val on get() = tell >= 0f

    /** True in the first step of it. */
    fun step(fighting: Boolean, raise: Float, dt: Float): Boolean {
        val began = fighting && !was
        was = fighting
        if (began) clock = 0f else clock += dt
        tell = if (fighting && raise < 1f && (began || on) && clock < MAX_SEC) raise.coerceAtLeast(0f) else -1f
        mark = if (on) (mark + dt / MARK_IN_SEC).coerceAtMost(1f) else (mark - dt / MARK_OUT_SEC).coerceAtLeast(0f)
        return began
    }

    companion object {
        /** Hit by someone he cannot see, he would otherwise stand with the gun across his chest until he does. */
        const val MAX_SEC = 2f
        const val MARK_IN_SEC = 0.06f
        const val MARK_OUT_SEC = 0.3f
    }
}

/**
 * How loaded someone looks, 0 empty-handed to 1 at the weight where the sim already slows them, and how tired.
 * Both stretch sway, shorten the breath and deepen steps in the picture; neither changes anything the simulation does.
 */
object Burden {
    fun load(kg: Float): Float = (kg / (Tuning.LOAD_FREE_KG * 1.4f)).coerceIn(0f, 1f)

    /** 0 fresh, 1 gasping. */
    fun tired(stamina: Float, max: Float, breathless: Boolean): Float = if (breathless) 1f else (1f - stamina / max).coerceIn(0f, 1f).let { it * it }

    /** The weapon's own settle time: heavy guns swing slowly; an automatic one is pulled back in time for the next round, so each shot of a burst shows. */
    fun gunStiffness(weight: Float, automatic: Boolean = false) = (if (automatic) AUTO_STIFFNESS else 560f) / (1f + 0.16f * weight)

    private const val AUTO_STIFFNESS = 1200f
}

/**
 * How hard a gun looks like it kicks. The sim's bloom per shot does not say it (the pistol blooms more than the rifle), so this is the
 * bloom scaled by the gun's mass: a heavy gun in the hands throws the picture further than a light one.
 */
object Recoil {
    fun punch(def: ItemDef?): Float {
        val spec = def?.weapon ?: return 1f
        return (spec.recoilKick * (0.5f + 0.2f * def.weight) * (if (spec.pellets > 1) 1.5f else 1f)).coerceIn(0.5f, 6f)
    }
}

/** The crossfade between two things that both keep playing: [t] runs 0 to 1 over [sec] after [restart]. */
class Fade(private val sec: Float) {
    var t = 1f; private set
    fun restart() { t = 0f }
    fun step(dt: Float) { if (t < 1f) t = (t + dt / sec).coerceAtMost(1f) }
    /** Eased, so both ends meet the motion without a corner. */
    val eased get() = t * t * (3f - 2f * t)
    val done get() = t >= 1f
}

/** The leg picture for a gait. [stride] decides the frame, so a change of gait keeps the foot where it was. */
fun legsKind(creeping: Boolean, sprinting: Boolean, moving: Float): Int = when {
    creeping && moving < 0.4f -> LegsSet.CROUCH_IDLE
    creeping -> LegsSet.CROUCH
    moving < 0.4f -> LegsSet.IDLE
    sprinting -> LegsSet.SPRINT
    else -> LegsSet.WALK
}

/** Walking backwards from the aim: the legs keep facing the body and run in reverse. */
fun isBackwards(moveAngle: Float, aim: Float, limit: Float) = abs(wrapAngle(moveAngle - aim)) > limit

/** Backwards with a memory: it starts past [enter] and stops short of [leave] (smaller), so a strafe near the limit does not swap the feet every few frames. */
fun stillBackwards(was: Boolean, moveAngle: Float, aim: Float, enter: Float, leave: Float) = isBackwards(moveAngle, aim, if (was) leave else enter)
