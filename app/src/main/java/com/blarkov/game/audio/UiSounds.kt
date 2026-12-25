package com.blarkov.game.audio

import com.blarkov.game.ui.theme.Feedback
import kotlin.random.Random

/**
 * Menu sounds. The phone's own haptic tick that [Feedback] already gives is left alone; these only add the sound.
 * Every call is cheap and safe from the UI thread; a cue that is not built yet is silent.
 */
class UiSounds(private val out: AudioOut, private val cues: Cues) {
    private val rng = Random(11)
    private val names = arrayOf("ui.tick", "ui.plate.arrive", "ui.cloth.swipe", "ui.latch.on", "ui.stamp.deploy", "ui.deny", "ui.buy", "ui.sell", "item.pick.cloth", "item.drop.cloth")
    private val table = CueTable(cues, names.size) { names[it] }

    private fun play(i: Int, gain: Float = 0.7f) { table[i]?.let { out.play(it, gain, 0f, pitch = 1f + (rng.nextFloat() - 0.5f) * 0.04f) } }

    fun tick() = play(TICK, 0.5f)
    fun thunk() = play(THUNK, 0.8f)
    fun rustle() = play(RUSTLE, 0.6f)
    fun latch() = play(LATCH)
    fun stamp() = play(STAMP, 0.9f)
    fun deny() = play(DENY)
    fun buy() = play(BUY)
    fun sell() = play(SELL)
    fun pick() = play(PICK, 0.6f)
    fun drop() = play(DROP, 0.6f)

    /** For `ProvideFeedback(extra = ui.feedback())`. */
    fun feedback() = Feedback(tick = ::tick, thunk = ::thunk, rustle = ::rustle)

    private companion object { const val TICK = 0; const val THUNK = 1; const val RUSTLE = 2; const val LATCH = 3; const val STAMP = 4; const val DENY = 5; const val BUY = 6; const val SELL = 7; const val PICK = 8; const val DROP = 9 }
}
