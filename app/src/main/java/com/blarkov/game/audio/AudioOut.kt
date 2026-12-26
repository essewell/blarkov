package com.blarkov.game.audio

/**
 * What the game side asks of the sound engine. The Android [AudioEngine] implements it; tests use a recorder. Every
 * call returns at once and never allocates on the audio thread.
 */
interface AudioOut {
    /** Plays one variation of [cue] and returns a handle for [set] and [stop], or 0 when nothing started (cue not loaded yet, or full). */
    fun play(
        cue: CueDef, gain: Float, pan: Float = 0f, lowpassHz: Float = 20000f, send: Float = 0f, pitch: Float = 1f,
        delaySec: Float = 0f, startSec: Float = 0f, fadeInSec: Float = 0f, loop: Boolean = cue.loop, side: Int = -1,
    ): Int

    fun set(id: Int, gain: Float = Float.NaN, pan: Float = Float.NaN, lowpassHz: Float = Float.NaN, send: Float = Float.NaN, pitch: Float = Float.NaN, rampSec: Float = 0.05f)
    fun stop(id: Int, fadeSec: Float = 0.05f)
    /** True while the voice is still sounding. A voice that was stolen or ran out is not alive. */
    fun alive(id: Int): Boolean
    fun duck(busMask: Int, gain: Float, attackSec: Float, holdSec: Float, releaseSec: Float)
    fun muffle(cutoffHz: Float, holdSec: Float, releaseSec: Float)
    fun ring(level: Float, decaySec: Float)
    fun reverb(preset: ReverbPreset, fadeSec: Float = 1.2f)
    /** Streams a music cue, fading out whatever played before. */
    fun playMusic(cue: CueDef, loop: Boolean, fadeSec: Float)
    fun stopMusic(fadeSec: Float)
    /** Voices sounding now, for the debug trace. */
    fun voices(): Int = 0
    /** False while cues are still being decoded; the debug drill waits for it so it measures the engine, not the loader. */
    fun ready(): Boolean = true
    /** Asks for [cue] to be decoded soon, so it is there the first time it is wanted. */
    fun prepare(cue: CueDef) {}
    /** The raid is over: what only a raid needs (the ambience beds, most of the sound memory) can go. */
    fun releaseBeds() {}
}

/** Vibration, scaled and switched by the player's setting. */
interface HapticOut {
    /** [weaponAlias] is the gun name from cues.json: tern, adder, rook, harrier, kestrel, boar, heron. */
    fun shot(weaponAlias: String)
    fun hurt(amount: Float)
    fun heavyStep()
    fun search()
    fun exitDone()
    fun hit(kill: Boolean)
    fun tick()
    fun thunk()

    object None : HapticOut {
        override fun shot(weaponAlias: String) {}
        override fun hurt(amount: Float) {}
        override fun heavyStep() {}
        override fun search() {}
        override fun exitDone() {}
        override fun hit(kill: Boolean) {}
        override fun tick() {}
        override fun thunk() {}
    }
}

/** Where the three player settings live: real preferences on the phone, a map in tests. */
interface SettingsStore {
    fun getFloat(key: String, default: Float): Float
    fun putFloat(key: String, value: Float)
}

/** Sound, music and vibration levels, 0 to 1, kept in SharedPreferences "blarkov_settings". */
class AudioSettings(private val store: SettingsStore) {
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    var effects: Float
        get() = store.getFloat(EFFECTS, 1f).coerceIn(0f, 1f)
        set(v) { store.putFloat(EFFECTS, v.coerceIn(0f, 1f)); changed() }
    var music: Float
        get() = store.getFloat(MUSIC, 0.8f).coerceIn(0f, 1f)
        set(v) { store.putFloat(MUSIC, v.coerceIn(0f, 1f)); changed() }
    /** 0 is off. */
    var vibration: Float
        get() = store.getFloat(VIBRATION, 1f).coerceIn(0f, 1f)
        set(v) { store.putFloat(VIBRATION, v.coerceIn(0f, 1f)); changed() }

    fun onChange(l: () -> Unit) { listeners += l }
    private fun changed() { for (l in listeners) l() }

    companion object {
        const val PREFS = "blarkov_settings"
        const val EFFECTS = "audio_effects"; const val MUSIC = "audio_music"; const val VIBRATION = "audio_vibration"
    }
}
