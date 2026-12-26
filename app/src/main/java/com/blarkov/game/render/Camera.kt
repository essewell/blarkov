package com.blarkov.game.render

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Follows the player with a lead toward the aim, widens for sprinting, tightens for aiming, and shakes. Pure, no GL. */
class Camera {
    /** Centre of the view in tiles, shake included, and the view height. */
    var x = 0f; private set
    var y = 0f; private set
    var tiles = REST; private set
    private var cx = 0f
    private var cy = 0f
    private var leadX = 0f
    private var leadY = 0f
    private var trauma = 0f
    private var kickX = 0f
    private var kickY = 0f
    private var time = 0f
    private var placed = false
    private var mourning = false
    private var gazeX = 0f
    private var gazeY = 0f

    /** The player is down: turn toward whoever did it, [dist] tiles away at [angle], drawing in and holding still. */
    fun mourn(angle: Float, dist: Float) {
        mourning = true
        val lead = (dist * 0.5f).coerceIn(MOURN_MIN, MOURN_MAX)
        gazeX = cos(angle) * lead; gazeY = sin(angle) * lead * LEAD_Y_SHARE
    }

    fun revive() { mourning = false }

    /** Adds shake, 0 to 1. Shake grows with the square, so small knocks stay small. */
    fun addTrauma(t: Float) { trauma = (trauma + t).coerceAtMost(1f) }

    /** A push that springs back, for the player's own shots. */
    fun kick(angle: Float, tiles: Float) { kickX += cos(angle) * tiles; kickY += sin(angle) * tiles }

    fun update(px: Float, py: Float, aim: Float, aiming: Boolean, sprinting: Boolean, shake: Float, dt: Float) {
        time += dt
        val lead = if (aiming) LEAD_AIM else if (sprinting) LEAD_SPRINT else LEAD_IDLE
        val k = ease(if (mourning) MOURN_RATE else LEAD_RATE, dt)
        leadX += ((if (mourning) gazeX else cos(aim) * lead) - leadX) * k
        leadY += ((if (mourning) gazeY else sin(aim) * lead * LEAD_Y_SHARE) - leadY) * k
        if (!placed) { placed = true; leadX = 0f; leadY = 0f; cx = px; cy = py }
        val f = ease(FOLLOW_RATE, dt)
        cx += (px - cx) * f; cy += (py - cy) * f
        tiles += ((if (mourning) MOURN else if (aiming) AIM else if (sprinting) SPRINT else REST) - tiles) * ease(if (mourning) MOURN_RATE else ZOOM_RATE, dt)
        trauma = (trauma - TRAUMA_FADE * dt).coerceAtLeast(0f)
        if (mourning) trauma = 0f
        val s = trauma * trauma * SHAKE_TILES * shake
        val fade = exp(-KICK_FADE * dt)
        kickX *= fade; kickY *= fade
        x = cx + leadX + s * wobble(time, 0f) + kickX * shake
        y = cy + leadY + s * wobble(time, 9.7f) + kickY * shake
    }

    /** Smooth, never repeating on screen: sines whose periods do not line up. */
    private fun wobble(t: Float, seed: Float) = (sin(t * 47f + seed) + sin(t * 71.3f + seed * 2.1f) * 0.6f + sin(t * 29.7f + seed * 0.7f) * 0.8f) / 2.4f

    private fun ease(rate: Float, dt: Float) = 1f - exp(-rate * dt)

    companion object {
        const val REST = 13f
        const val SPRINT = 15f
        const val AIM = 11.5f
        const val MOURN = 10.5f
        private const val MOURN_MIN = 1.2f
        private const val MOURN_MAX = 5.5f
        private const val MOURN_RATE = 1.6f
        private const val LEAD_IDLE = 0.6f
        private const val LEAD_SPRINT = 1.6f
        private const val LEAD_AIM = 3.2f
        /** The screen is twice as wide as tall, so the same lead up or down would push the player to the edge. */
        private const val LEAD_Y_SHARE = 0.6f
        private const val LEAD_RATE = 5f
        private const val FOLLOW_RATE = 14f
        private const val ZOOM_RATE = 3f
        private const val TRAUMA_FADE = 1.7f
        private const val SHAKE_TILES = 0.45f
        private const val KICK_FADE = 16f
    }
}

/** A damped spring toward zero, for recoil and flinch. */
class Spring(var stiffness: Float, var damping: Float) {
    var pos = 0f
    var vel = 0f
    /** Settles as fast as it can without overshooting, [bounce] 1, or rings longer with less. */
    fun tune(k: Float, bounce: Float = 0.55f) { stiffness = k; damping = 2f * kotlin.math.sqrt(k) * bounce }
    fun step(dt: Float) {
        // Two half steps keep it stable at 30 fps.
        repeat(2) { vel += (-stiffness * pos - damping * vel) * dt / 2f; pos += vel * dt / 2f }
    }
}

fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Shortest-way interpolation between two angles. */
fun lerpAngle(a: Float, b: Float, t: Float) = a + wrapAngle(b - a) * t

fun wrapAngle(a: Float): Float {
    var d = a % (2 * PI_F)
    if (d > PI_F) d -= 2 * PI_F
    if (d < -PI_F) d += 2 * PI_F
    return d
}

fun hypotF(x: Float, y: Float) = sqrt(x * x + y * y)
