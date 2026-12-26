package com.blarkov.game.audio

import com.blarkov.game.ui.theme.Feedback
import kotlin.random.Random

/**
 * Menu sounds and the vibration that goes with a press. The platform's own touch feedback is not used: it ignores the
 * Vibration setting, [haptics] does not. Every call is cheap and safe from the UI thread; a cue that is not built yet is silent.
 */
class UiSounds(private val out: AudioOut, private val cues: Cues, private val haptics: HapticOut = HapticOut.None) {
    private val rng = Random(11)
    private val names = arrayOf(
        "ui.tick", "ui.plate.arrive", "ui.cloth.swipe", "ui.latch.on", "ui.latch.off", "ui.stamp.deploy", "ui.stamp.extract", "ui.stamp.dead",
        "ui.deny", "ui.buy", "ui.sell", "ui.tag", "ui.plate.leave", "ui.loop.progress", "gear.strap",
    )
    private val table = CueTable(cues, names.size) { names[it] }
    private val picks = CueTable(cues, CueNames.ITEM_CLASSES.size) { "item.pick.${CueNames.ITEM_CLASSES[it]}" }
    private val drops = CueTable(cues, CueNames.ITEM_CLASSES.size) { "item.drop.${CueNames.ITEM_CLASSES[it]}" }
    private var progressVoice = 0

    private fun play(cue: CueDef?, gain: Float) { cue?.let { out.play(it, gain, 0f, pitch = 1f + (rng.nextFloat() - 0.5f) * 0.04f) } }
    private fun play(i: Int, gain: Float = 0.7f) = play(table[i], gain)

    fun tick() { play(TICK, 0.5f); haptics.tick() }
    fun thunk() { play(THUNK, 0.8f); haptics.thunk() }
    fun rustle() = play(RUSTLE, 0.6f)
    fun latch(on: Boolean) { play(if (on) LATCH_ON else LATCH_OFF); haptics.tick() }
    fun deny() = play(DENY)
    fun buy() = play(BUY)
    fun sell() = play(SELL)
    fun tag() { play(TAG, 0.6f); haptics.tick() }
    fun leave() = play(LEAVE, 0.6f)

    /** The Authority stamps a paper: [kind] is `deploy`, `extract` or `dead`. */
    fun stamp(kind: String) {
        play(when (kind) { "extract" -> STAMP_EXTRACT; "dead" -> STAMP_DEAD; else -> STAMP_DEPLOY }, 0.9f)
        haptics.thunk()
    }

    /** A building goes up: the work is done with one stamp of the Authority. */
    fun hammer() = stamp("deploy")

    fun pick(itemId: String) {
        val c = CueNames.itemClass(itemId)
        play(picks[c], 0.6f)
        if (CueNames.strapped(itemId)) play(STRAP, 0.5f)
    }

    fun drop(itemId: String) = play(drops[CueNames.itemClass(itemId)], 0.6f)

    /** The quiet scratch that runs while a building is made; [on] false lets it go. */
    fun progress(on: Boolean) {
        if (on) {
            if (progressVoice == 0 || !out.alive(progressVoice)) progressVoice = table[PROGRESS]?.let { out.play(it, 0.5f, loop = true, fadeInSec = 0.1f) } ?: 0
        } else if (progressVoice != 0) { out.stop(progressVoice, 0.15f); progressVoice = 0 }
    }

    /** For `ProvideFeedback(extra = ui.feedback(), vibrate = false)`. */
    fun feedback() = Feedback(
        tick = ::tick, thunk = ::thunk, rustle = ::rustle, stamp = ::stamp, hammer = ::hammer, buy = ::buy, sell = ::sell,
        deny = ::deny, tag = ::tag, leave = ::leave, latch = ::latch, pick = ::pick, drop = ::drop, progress = ::progress,
    )

    private companion object {
        const val TICK = 0; const val THUNK = 1; const val RUSTLE = 2; const val LATCH_ON = 3; const val LATCH_OFF = 4
        const val STAMP_DEPLOY = 5; const val STAMP_EXTRACT = 6; const val STAMP_DEAD = 7; const val DENY = 8; const val BUY = 9; const val SELL = 10
        const val TAG = 11; const val LEAVE = 12; const val PROGRESS = 13; const val STRAP = 14
    }
}
