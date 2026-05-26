package com.tarkov.mobile.input

import android.view.MotionEvent
import android.view.View
import com.tarkov.mobile.config.GameConfig
import kotlin.math.hypot
import kotlin.math.min

/**
 * Handles all touch input for the game.
 * Implements dual virtual joysticks (movement + aim) and action buttons.
 *
 * The screen is divided into zones:
 * - Left half: movement joystick
 * - Right half: aim joystick
 * - Specific button areas: fire, reload, interact, heal, stance
 *
 * All input is posted as events to be consumed by the game update coroutine.
 */
class InputHandler(private val listener: InputListener) : View.OnTouchListener {

    interface InputListener {
        fun onMoveJoystick(x: Float, y: Float) // -1..1
        fun onAimJoystick(x: Float, y: Float) // -1..1, angle
        fun onFirePress()
        fun onFireRelease()
        fun onReloadPress()
        fun onInteractPress()
        fun onHealPress()
        fun onStanceToggle()
    }

    // Track active pointers
    private var movePointerId: Int = -1
    private var aimPointerId: Int = -1
    private var moveOriginX: Float = 0f
    private var moveOriginY: Float = 0f
    private var aimOriginX: Float = 0f
    private var aimOriginY: Float = 0f

    // Screen dimensions (set externally)
    var screenWidth: Float = 1920f
    var screenHeight: Float = 1080f

    // Button areas (calculated based on screen size)
    private val buttonAreaTop: Float get() = screenHeight * 0.65f
    private val buttonAreaBottom: Float get() = screenHeight * 0.95f
    private val leftJoystickCenterX: Float get() = screenWidth * 0.12f
    private val leftJoystickCenterY: Float get() = screenHeight * 0.78f
    private val rightJoystickCenterX: Float get() = screenWidth * 0.78f
    private val rightJoystickCenterY: Float get() = screenHeight * 0.78f
    private val fireButtonCenterX: Float get() = screenWidth * 0.92f
    private val fireButtonCenterY: Float get() = screenHeight * 0.65f
    private val reloadButtonCenterX: Float get() = screenWidth * 0.88f
    private val reloadButtonCenterY: Float get() = screenHeight * 0.55f
    private val interactButtonCenterX: Float get() = screenWidth * 0.50f
    private val interactButtonCenterY: Float get() = screenHeight * 0.85f
    private val stanceButtonCenterX: Float get() = screenWidth * 0.08f
    private val stanceButtonCenterY: Float get() = screenHeight * 0.55f

    private val joystickMaxPx: Float get() = GameConfig.JOYSTICK_MAX_DP * 3f // Approx dp to px
    private val fireButtonRadius: Float get() = GameConfig.FIRE_BUTTON_DP * 1.5f

    override fun onTouch(v: View?, event: MotionEvent?): Boolean {
        if (event == null) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val pointerIndex = event.actionIndex
                val pointerId = event.getPointerId(pointerIndex)
                val x = event.getX(pointerIndex)
                val y = event.getY(pointerIndex)

                // Check which zone was touched
                when {
                    isInLeftJoystickZone(x, y) && movePointerId == -1 -> {
                        movePointerId = pointerId
                        moveOriginX = x
                        moveOriginY = y
                    }
                    isInRightJoystickZone(x, y) && aimPointerId == -1 -> {
                        aimPointerId = pointerId
                        aimOriginX = x
                        aimOriginY = y
                    }
                    isInFireButton(x, y) -> {
                        listener.onFirePress()
                    }
                    isInReloadButton(x, y) -> {
                        listener.onReloadPress()
                    }
                    isInInteractButton(x, y) -> {
                        listener.onInteractPress()
                    }
                    isInStanceButton(x, y) -> {
                        listener.onStanceToggle()
                    }
                    // Default: if on left side, use as move; right side as aim
                    x < screenWidth / 2 && movePointerId == -1 -> {
                        movePointerId = pointerId
                        moveOriginX = leftJoystickCenterX
                        moveOriginY = leftJoystickCenterY
                    }
                    x >= screenWidth / 2 && aimPointerId == -1 -> {
                        aimPointerId = pointerId
                        aimOriginX = rightJoystickCenterX
                        aimOriginY = rightJoystickCenterY
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                // Update all active pointers
                for (i in 0 until event.pointerCount) {
                    val pid = event.getPointerId(i)
                    val x = event.getX(i)
                    val y = event.getY(i)

                    if (pid == movePointerId) {
                        val dx = x - moveOriginX
                        val dy = y - moveOriginY
                        val dist = hypot(dx, dy)
                        val maxDist = joystickMaxPx
                        val clampedDist = min(dist, maxDist)
                        val angle = kotlin.math.atan2(dy, dx)
                        val normalizedX = (kotlin.math.cos(angle) * clampedDist / maxDist).toFloat()
                        val normalizedY = (kotlin.math.sin(angle) * clampedDist / maxDist).toFloat()
                        listener.onMoveJoystick(normalizedX, normalizedY)
                    }

                    if (pid == aimPointerId) {
                        val dx = x - aimOriginX
                        val dy = y - aimOriginY
                        val dist = hypot(dx, dy)
                        val maxDist = joystickMaxPx
                        val clampedDist = min(dist, maxDist)
                        val angle = kotlin.math.atan2(dy, dx)
                        val normalizedX = (kotlin.math.cos(angle) * clampedDist / maxDist).toFloat()
                        val normalizedY = (kotlin.math.sin(angle) * clampedDist / maxDist).toFloat()
                        listener.onAimJoystick(normalizedX, normalizedY)
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val pointerIndex = event.actionIndex
                val pointerId = event.getPointerId(pointerIndex)

                if (pointerId == movePointerId) {
                    movePointerId = -1
                    listener.onMoveJoystick(0f, 0f)
                }
                if (pointerId == aimPointerId) {
                    aimPointerId = -1
                    listener.onAimJoystick(0f, 0f)
                    listener.onFireRelease()
                }
                // For single-pointer buttons, release fire if it was the primary pointer
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    listener.onFireRelease()
                }
            }
        }

        return true
    }

    private fun isInLeftJoystickZone(x: Float, y: Float): Boolean {
        val dist = hypot(x - leftJoystickCenterX, y - leftJoystickCenterY)
        return dist < GameConfig.JOYSTICK_DP * 2f
    }

    private fun isInRightJoystickZone(x: Float, y: Float): Boolean {
        val dist = hypot(x - rightJoystickCenterX, y - rightJoystickCenterY)
        return dist < GameConfig.JOYSTICK_DP * 2f
    }

    private fun isInFireButton(x: Float, y: Float): Boolean {
        val dist = hypot(x - fireButtonCenterX, y - fireButtonCenterY)
        return dist < fireButtonRadius
    }

    private fun isInReloadButton(x: Float, y: Float): Boolean {
        val dist = hypot(x - reloadButtonCenterX, y - reloadButtonCenterY)
        return dist < GameConfig.JOYSTICK_DP.toFloat()
    }

    private fun isInInteractButton(x: Float, y: Float): Boolean {
        val dist = hypot(x - interactButtonCenterX, y - interactButtonCenterY)
        return dist < GameConfig.JOYSTICK_DP.toFloat()
    }

    private fun isInStanceButton(x: Float, y: Float): Boolean {
        val dist = hypot(x - stanceButtonCenterX, y - stanceButtonCenterY)
        return dist < GameConfig.JOYSTICK_DP.toFloat()
    }

    // Public getters for HUD rendering
    fun getLeftJoystickCenter(): Pair<Float, Float> = Pair(leftJoystickCenterX, leftJoystickCenterY)
    fun getRightJoystickCenter(): Pair<Float, Float> = Pair(rightJoystickCenterX, rightJoystickCenterY)
    fun getFireButtonCenter(): Pair<Float, Float> = Pair(fireButtonCenterX, fireButtonCenterY)
    fun getReloadButtonCenter(): Pair<Float, Float> = Pair(reloadButtonCenterX, reloadButtonCenterY)
    fun getInteractButtonCenter(): Pair<Float, Float> = Pair(interactButtonCenterX, interactButtonCenterY)
    fun getStanceButtonCenter(): Pair<Float, Float> = Pair(stanceButtonCenterX, stanceButtonCenterY)
}
