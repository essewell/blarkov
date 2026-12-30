package com.blarkov.game.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * What the player really sees of the world, worked out from the camera's rules (render/Camera.kt: view height, the lead toward the aim,
 * the narrower view when aiming) and from what the raid screen lays over the picture at the top: the exit strip. The camera is not held
 * back at the map edge, so this is the same everywhere. A man outside it must not shoot the player (core/Brain.kt).
 *
 * The camera eases between its poses, so a point is only counted as seen when it lies in the view of the resting pose and of the aiming pose:
 * every view in between contains both.
 */
object ViewBox {
    private class Pose(val tiles: Float, val lead: Float)

    private val RESTING = Pose(Tuning.CAMERA_REST_TILES, Tuning.CAMERA_LEAD_REST)
    private val AIMING = Pose(Tuning.CAMERA_AIM_TILES, Tuning.CAMERA_LEAD_AIM)

    /** True when ([x], [y]) is on the screen of [p] and not under the exit strip; [aspect] is the screen's width over its height. */
    fun sees(p: Actor, aspect: Float, x: Float, y: Float): Boolean = seenIn(RESTING, p, aspect, x, y) && seenIn(AIMING, p, aspect, x, y)

    private fun seenIn(pose: Pose, p: Actor, aspect: Float, x: Float, y: Float): Boolean {
        val halfH = pose.tiles / 2f
        val halfW = halfH * aspect
        val dx = x - p.x - cos(p.aim) * pose.lead
        val dy = y - p.y - sin(p.aim) * pose.lead * Tuning.CAMERA_LEAD_Y_SHARE
        if (abs(dx) > halfW - Tuning.VIEW_MARGIN_TILES || abs(dy) > halfH - Tuning.VIEW_MARGIN_TILES) return false
        // The strip and its name hang from the top edge, a share of the screen's height.
        return !(abs(dx) <= Tuning.STRIP_HALF_WIDTH_SHARE * pose.tiles && dy < -halfH + Tuning.STRIP_DEPTH_SHARE * pose.tiles)
    }
}
