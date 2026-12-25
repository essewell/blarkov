package com.blarkov.game.audio

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * Vibration through VibrationEffect, with amplitude where the phone can do it. Calls are posted to a small thread so a slow
 * vibrator service never stalls the game thread. [AudioSettings.vibration] scales every pulse; 0 turns them off.
 */
class Haptics(context: Context, private val settings: AudioSettings) : HapticOut {
    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    } catch (e: Exception) { Log.w(TAG, "no vibrator", e); null }
    private val amplitude = vibrator?.hasAmplitudeControl() == true
    private val thread = HandlerThread("blarkov-haptics").also { it.start() }
    private val handler = Handler(thread.looper)
    private var busyUntil = 0L

    private fun pulse(ms: Long, amp: Int) {
        val v = vibrator ?: return
        val scale = settings.vibration
        if (scale <= 0.01f || !v.hasVibrator()) return
        val a = (amp * scale).toInt().coerceIn(1, 255)
        // a phone without amplitude control cannot do soft pulses: skip the weak ones rather than buzz hard
        if (!amplitude && a < 90) return
        val now = SystemClock.uptimeMillis()
        if (now < busyUntil - ms / 2) return
        busyUntil = now + ms
        handler.post { vibe { VibrationEffect.createOneShot(ms, if (amplitude) a else VibrationEffect.DEFAULT_AMPLITUDE) } }
    }

    private fun pattern(timings: LongArray, amps: IntArray) {
        val v = vibrator ?: return
        val scale = settings.vibration
        if (scale <= 0.01f || !v.hasVibrator()) return
        busyUntil = SystemClock.uptimeMillis() + timings.sum()
        handler.post {
            vibe {
                if (amplitude) VibrationEffect.createWaveform(timings, IntArray(amps.size) { (amps[it] * scale).toInt().coerceIn(0, 255) }, -1)
                else VibrationEffect.createWaveform(timings, -1)
            }
        }
    }

    private inline fun vibe(effect: () -> VibrationEffect) {
        try { vibrator?.vibrate(effect()) } catch (e: Exception) { Log.w(TAG, "vibration failed", e) }
    }

    override fun shot(weaponAlias: String) {
        when (weaponAlias) {
            "tern" -> pulse(14, 90); "adder" -> pulse(12, 100); "rook" -> pulse(42, 255)
            "harrier" -> pulse(20, 170); "kestrel" -> pulse(18, 150); "boar" -> pulse(24, 205); "heron" -> pulse(32, 225)
            else -> pulse(16, 120)
        }
    }

    override fun hurt(amount: Float) {
        val big = (amount / 40f).coerceIn(0.2f, 1f)
        pattern(longArrayOf(0, (35 + 70 * big).toLong(), 40, (20 + 40 * big).toLong()), intArrayOf(0, (150 + 105 * big).toInt(), 0, (90 + 80 * big).toInt()))
    }

    override fun heavyStep() = pulse(10, 45)
    override fun search() = pulse(8, 50)
    override fun exitDone() = pattern(longArrayOf(0, 40, 70, 60), intArrayOf(0, 170, 0, 255))
    override fun hit(kill: Boolean) = if (kill) pulse(18, 130) else pulse(8, 60)
    override fun tick() = pulse(6, 40)
    override fun thunk() = pulse(18, 110)

    fun close() { thread.quitSafely() }

    private companion object { const val TAG = "Haptics" }
}
