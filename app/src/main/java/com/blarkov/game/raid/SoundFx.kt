package com.blarkov.game.raid

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import com.blarkov.game.core.Fx
import com.blarkov.game.core.World
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural sound effects (no audio files): short PCM buffers synthesised at
 * startup and played through small pools of static AudioTracks. Also drives haptics.
 * Called from the game thread only.
 */
class SoundFx(context: Context) {
    private val rate = 22050
    private val vibrator: Vibrator? = try { context.getSystemService(Vibrator::class.java) } catch (_: Exception) { null }

    private inner class Pool(pcm: ShortArray, size: Int) {
        private val tracks = (0 until size).mapNotNull { makeTrack(pcm) }
        private var next = 0
        fun play(vol: Float) {
            if (tracks.isEmpty() || vol <= 0.01f) return
            val t = tracks[next]; next = (next + 1) % tracks.size
            try {
                t.stop()
                t.reloadStaticData()
                t.setVolume(vol.coerceIn(0f, 1f))
                t.play()
            } catch (e: IllegalStateException) { Log.w("SoundFx", "play failed", e) }
        }
        fun release() = tracks.forEach { it.release() }
    }

    private fun makeTrack(pcm: ShortArray): AudioTrack? = try {
        AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build().also { it.write(pcm, 0, pcm.size) }
    } catch (e: Exception) { Log.w("SoundFx", "AudioTrack unavailable", e); null }

    private val rng = Random(5)

    /** Noise burst with an exponential decay and a low thump. */
    private fun shot(len: Float, decay: Float, thump: Float, lowpass: Float): ShortArray {
        val n = (rate * len).toInt()
        var lp = 0f
        return ShortArray(n) { i ->
            val t = i.toFloat() / rate
            val noise = rng.nextFloat() * 2f - 1f
            lp += (noise - lp) * lowpass
            val env = exp(-t * decay)
            val boom = sin(2 * Math.PI * 70 * t).toFloat() * exp(-t * 18f) * thump
            ((lp * env + boom) * 26000f).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    private fun click(freq: Float, len: Float): ShortArray {
        val n = (rate * len).toInt()
        return ShortArray(n) { i -> val t = i.toFloat() / rate; (sin(2 * Math.PI * freq * t).toFloat() * exp(-t * 60f) * 20000f).toInt().toShort() }
    }

    private val gun = Pool(shot(0.35f, 14f, 0.8f, 0.9f), 6)
    private val farGun = Pool(shot(0.45f, 9f, 0.5f, 0.25f), 4)
    private val hit = Pool(click(900f, 0.06f), 3)
    private val kill = Pool(click(500f, 0.12f), 2)
    private val hurt = Pool(shot(0.15f, 25f, 1f, 0.4f), 2)
    private val reload = Pool(click(1500f, 0.05f), 2)
    private val dry = Pool(click(2200f, 0.03f), 2)

    fun consume(w: World) {
        val p = w.player
        for (f in w.fx) when (f) {
            is Fx.Shot -> {
                if (f.byPlayer) gun.play(0.9f)
                else {
                    val d = com.blarkov.game.core.dist(p.x, p.y, f.x, f.y)
                    val vol = 1f - d / (f.loud * 2.5f)
                    if (d < 15f) gun.play(vol) else farGun.play(vol)
                }
            }
            is Fx.HitMarker -> if (f.kill) kill.play(0.8f) else hit.play(0.6f)
            is Fx.PlayerHurt -> { hurt.play(0.9f); buzz(40, 200) }
            is Fx.ReloadDone -> reload.play(0.6f)
            is Fx.DryFire -> dry.play(0.6f)
            else -> {}
        }
    }

    private fun buzz(ms: Long, amp: Int) {
        try { vibrator?.vibrate(VibrationEffect.createOneShot(ms, amp)) } catch (_: Exception) {}
    }

    fun release() { listOf(gun, farGun, hit, kill, hurt, reload, dry).forEach { it.release() } }
}
