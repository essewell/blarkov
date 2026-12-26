package com.blarkov.game.audio

import android.content.Context
import android.content.pm.ApplicationInfo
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
    private val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    /** Debug builds say what every pattern did, so a drill can show each one is reachable and obeys the setting. */
    @Volatile var tracing = false
    private fun note(name: String, ms: Long, amp: Int, outcome: String) { if (debug && tracing) Log.i(TRACE_TAG, "vibe $name ${ms}ms amp=$amp setting=${"%.2f".format(settings.vibration)} $outcome") }

    private fun pulse(name: String, ms: Long, amp: Int) {
        val v = vibrator ?: return note(name, ms, amp, "no vibrator service")
        val scale = settings.vibration
        if (scale <= 0.01f) return note(name, ms, amp, "off by the setting")
        if (!v.hasVibrator()) return note(name, ms, amp, "no motor on this device")
        val a = (amp * scale).toInt().coerceIn(1, 255)
        // a phone without amplitude control cannot do soft pulses: skip the weak ones rather than buzz hard
        if (!amplitude && a < 90) return note(name, ms, amp, "too weak without amplitude control")
        val now = SystemClock.uptimeMillis()
        if (now < busyUntil - ms / 2) return note(name, ms, amp, "dropped, the last one is still running")
        busyUntil = now + ms
        note(name, ms, a, "sent")
        handler.post { vibe { VibrationEffect.createOneShot(ms, if (amplitude) a else VibrationEffect.DEFAULT_AMPLITUDE) } }
    }

    private fun pattern(name: String, timings: LongArray, amps: IntArray) {
        val v = vibrator ?: return note(name, timings.sum(), amps.max(), "no vibrator service")
        val scale = settings.vibration
        if (scale <= 0.01f) return note(name, timings.sum(), amps.max(), "off by the setting")
        if (!v.hasVibrator()) return note(name, timings.sum(), amps.max(), "no motor on this device")
        busyUntil = SystemClock.uptimeMillis() + timings.sum()
        note(name, timings.sum(), (amps.max() * scale).toInt(), "sent")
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
            "tern" -> pulse("shot.tern", 14, 90); "adder" -> pulse("shot.adder", 12, 100); "rook" -> pulse("shot.rook", 42, 255)
            "harrier" -> pulse("shot.harrier", 20, 170); "kestrel" -> pulse("shot.kestrel", 18, 150); "boar" -> pulse("shot.boar", 24, 205); "heron" -> pulse("shot.heron", 32, 225)
            else -> pulse("shot", 16, 120)
        }
    }

    override fun hurt(amount: Float) {
        val big = (amount / 40f).coerceIn(0.2f, 1f)
        pattern("hurt", longArrayOf(0, (35 + 70 * big).toLong(), 40, (20 + 40 * big).toLong()), intArrayOf(0, (150 + 105 * big).toInt(), 0, (90 + 80 * big).toInt()))
    }

    override fun heavyStep() = pulse("heavyStep", 10, 45)
    override fun search() = pulse("search", 8, 50)
    override fun exitDone() = pattern("exitDone", longArrayOf(0, 40, 70, 60), intArrayOf(0, 170, 0, 255))
    override fun hit(kill: Boolean) = if (kill) pulse("hit.kill", 18, 130) else pulse("hit", 8, 60)
    override fun tick() = pulse("tick", 6, 40)
    override fun thunk() = pulse("thunk", 18, 110)

    fun close() { thread.quitSafely() }

    private companion object { const val TAG = "Haptics"; const val TRACE_TAG = "BlarkovAudio" }
}
