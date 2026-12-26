package com.blarkov.game.core

import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.math.tan

/** What a bot heard that is worth walking over to look at. */
internal enum class Heard { SHOT, STEP, VOICE, ALERT, BELL }

/**
 * What one bot sees and hears: who it is fighting, where that one was last seen and which way they were going, and the
 * one noise it most wants to check. The [Brain] reads and clears [spotted] and [heard]; nothing else writes them.
 */
internal class Senses(private val profile: BrainProfile) {
    var target: Actor? = null
    var sees = false
    /** A bullet would reach the target now (sight alone passes crates, bullets do not). */
    var clearShot = false
    /** The shot is held because a friend stands on the line to the target (walls alone do not set this). */
    var friendInLine = false
    var lastX = 0f
    var lastY = 0f
    var lastVx = 0f
    var lastVy = 0f
    var lastSeen = -100f
    /** [look] picked a target it was not fighting a moment ago. */
    var spotted = false
    /** [spotted] is the same target coming back into view after a long gap, not a new one: he is surprised, but stays where he is. */
    var resighted = false

    var heard: Heard? = null
    var heardX = 0f
    var heardY = 0f
    /** A hostile shot within bell range, whether or not it was loud enough to hear. */
    var shotNear = false

    fun look(w: World, me: Actor, fighting: Boolean) {
        var best: Actor? = null
        var bestD = Float.MAX_VALUE
        for (o in w.actors) {
            if (!o.alive || !me.hostileTo(o)) continue
            val d = dist(me.x, me.y, o.x, o.y)
            // Crouched targets are harder to spot. Bots notice the player at full range but each other only closer, so
            // they do not wipe each other out before the player arrives.
            val range = profile.vision * (if (o.crouch) 0.75f else 1f) * (if (o.isPlayer) 1f else 0.35f)
            if (d > range) continue
            val ang = atan2(o.y - me.y, o.x - me.x)
            val inFov = World.angleDiff(ang, me.aim) <= Math.toRadians(profile.fovDeg / 2.0).toFloat()
            val aware = d < 3.5f || (o === target && w.time - lastSeen < 2f) || (me.lastDamagedBy === o && w.time - me.lastDamageTime < 3f)
            if (!inFov && !aware) continue
            if (!w.map.hasLos(me.x, me.y, o.x, o.y)) continue
            if (d < bestD) { bestD = d; best = o }
        }
        sees = best != null
        val wallsClear = best != null && w.map.raycast(me.x, me.y, best.x, best.y, w.bulletBlock) == null
        friendInLine = best != null && wallsClear && friendOnLine(w, me, best)
        clearShot = wallsClear && !friendInLine
        if (best == null) return
        val gap = w.time - lastSeen
        if (best !== target || !fighting) spotted = true
        else if (gap > RESIGHT_SEC) { spotted = true; resighted = true }
        if (best === target && gap > 0.01f && gap < 0.6f) {
            lastVx = lastVx * 0.5f + (best.x - lastX) / gap * 0.5f
            lastVy = lastVy * 0.5f + (best.y - lastY) / gap * 0.5f
        } else { lastVx = 0f; lastVy = 0f }
        target = best
        lastX = best.x; lastY = best.y; lastSeen = w.time
    }

    /** Bullets hit anyone but the shooter, so a man of his own side nearer than the target and on the line is in the way. */
    fun friendOnLine(w: World, me: Actor, t: Actor): Boolean = friendOnLine(w, me, t, t.x, t.y)

    /** The same for a bullet sent at a spot where the target was last seen ([t] is null then). */
    fun friendOnLine(w: World, me: Actor, t: Actor?, tx: Float, ty: Float): Boolean {
        val dx = tx - me.x; val dy = ty - me.y
        val len2 = dx * dx + dy * dy
        if (len2 < 1e-6f) return false
        // The bullets spread: a friend who is clear of the line by a hand's breadth at three tiles is not clear by the time the burst has climbed.
        val tanSpread = tan(Math.toRadians(w.spreadDeg(me).toDouble())).toFloat()
        val len = sqrt(len2)
        for (o in w.actors) {
            if (o === me || o === t || !o.alive || me.hostileTo(o)) continue
            val u = ((o.x - me.x) * dx + (o.y - me.y) * dy) / len2
            if (u <= 0f || u >= 1f) continue
            val off = dist(o.x, o.y, me.x + dx * u, me.y + dy * u)
            if (off < o.radius + FRIEND_LINE_MARGIN + u * len * tanSpread) return true
        }
        return false
    }

    fun listen(w: World, me: Actor, fighting: Boolean) {
        for (n in w.noises) {
            if (n.source === me) continue
            val d = dist(me.x, me.y, n.x, n.y)
            if (n.bell) {
                // His own come to the bell wherever they are; everyone else only if it is close.
                val own = me.faction == Faction.KEEPER && n.source.faction == Faction.KEEPER
                if (own || (me.hostileTo(n.source) && d <= Tuning.BELL_OTHERS_TILES)) note(Heard.BELL, n.aboutX, n.aboutY, fighting)
                continue
            }
            if (n.bark != null) {
                if (!me.hostileTo(n.source)) {
                    if ((n.bark == BarkKind.SPOTTED || n.bark == BarkKind.HURT) && d <= n.radius) note(Heard.ALERT, n.aboutX, n.aboutY, fighting)
                } else if (d <= n.radius * 0.8f * profile.hearing) note(Heard.VOICE, n.x, n.y, fighting)
                continue
            }
            if (!me.hostileTo(n.source)) continue
            if (n.gunshot && d <= Tuning.BELL_HEAR_SHOT_TILES) shotNear = true
            if (d > n.radius * profile.hearing) continue
            if (fighting) {
                if (n.source === target && !sees) { lastX = n.x; lastY = n.y; lastSeen = w.time }
            } else if (n.gunshot || d < n.radius * 0.7f) {
                note(if (n.gunshot) Heard.SHOT else Heard.STEP, n.x, n.y, false)
            }
        }
    }

    private fun note(kind: Heard, x: Float, y: Float, fighting: Boolean) {
        if (fighting) return
        val have = heard
        // A shot beats a step, and the bell beats both.
        if (have == null || kind == Heard.BELL || (kind == Heard.SHOT && have != Heard.BELL)) { heard = kind; heardX = x; heardY = y }
    }

    private companion object {
        /** Out of sight for longer than a hide-and-peek cycle takes: seeing him again counts as seeing him for the first time. */
        const val RESIGHT_SEC = 6f
        /** Extra width around a friend, tiles, for aim error. */
        const val FRIEND_LINE_MARGIN = 0.15f
    }

    fun clearHeard() { heard = null; shotNear = false }
}
