package com.blarkov.game.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import com.blarkov.game.core.World
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.max
import kotlin.math.pow

/**
 * One per app. Owns the mixer, the sample bank and the output thread, and speaks [AudioOut] to the game. The output thread
 * writes blocks to a low-latency AudioTrack and nothing else; every call from the game or UI returns at once.
 */
class AudioEngine private constructor(context: Context) : AudioOut {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    val settings = AudioSettings(PrefsStore(app.getSharedPreferences(AudioSettings.PREFS, Context.MODE_PRIVATE)))
    val manifest: Manifest = loadManifest()
    val cues = Cues(manifest) { Log.i(TAG, it) }
    val haptics = Haptics(app, settings)
    private val bank = SampleBank(manifest, MediaCodecDecoder(app.assets), log = { Log.w(TAG, it) })
    private val mixer = Mixer(
        manifest.sampleRate, IntArray(manifest.groups.size) { manifest.groups[it].priority }, IntArray(manifest.groups.size) { manifest.groups[it].maxVoices },
    )
    private val music = MusicStreamer(app, mixer) { Log.w(TAG, it) }
    /** Debug builds write one line per sound started to logcat (tag BlarkovAudio): cue, gain, pan, filter, voices. Release builds never do. */
    val debug = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    /**
     * Per-sound lines (`play`, `begin`, `event`, `vibe`) are written only while a drill runs or a debug launch asks (`--ez audiotrace true`):
     * a raid makes thousands of them. Rare lines (focus, headphones, music, skips, state) are written in every debug build.
     */
    @Volatile private var tracing = false

    private val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val lock = ReentrantLock()
    private val wake = lock.newCondition()
    private var thread: Thread? = null
    @Volatile private var foreground = false
    @Volatile private var focusOk = true
    @Volatile private var closed = false
    /** One request for the life of the app: a second one with its own listener would take focus from the first, and the game would interrupt itself. */
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .setWillPauseWhenDucked(false).setOnAudioFocusChangeListener { onFocusChange(it) }.build()
    private var noisyRegistered = false
    private var ducked = false

    init {
        settings.onChange { applySettings() }
        applySettings()
        mixer.reverb(ReverbPreset.ESTUARY, 0.01f)
        bank.start(preloadOrder())
        thread = Thread({ outputLoop() }, "blarkov-audio-out").also { it.start() }
    }

    private fun loadManifest(): Manifest = try {
        Manifest.parse(app.assets.open("audio/cues.json").bufferedReader().use { it.readText() })
    } catch (e: Exception) {
        // no sound is better than no game
        Log.e(TAG, "audio/cues.json is missing or broken: the game will be silent", e)
        Manifest(44100, emptyMap(), emptyList(), emptyMap())
    }

    /** Most important groups first. Beds (about 79 MB decoded) are left out: they load on demand and the bed driver retries. */
    /** The menus come first (a second of PCM): they are what the player touches before anything else, and a raid is a minute or more away. */
    private fun preloadOrder(): List<CueDef> = manifest.byIndex.filter { it.group.name != "ir" && !it.group.name.startsWith("music") && !it.group.name.startsWith("bed") }.sortedWith(compareBy({ !it.group.name.startsWith("ui") }, { -it.group.priority }))

    private fun applySettings() {
        val e = settings.effects
        for (b in Bus.values()) mixer.busGain(b, if (b == Bus.MUSIC) settings.music else e)
    }

    /** What a raid needs. Call [RaidAudio.close] when the raid view goes away. */
    /** [drill] is the debug launch extra `--es sounddrill all` (see [SoundDrill]), [traceAll] is `--ez audiotrace true`; release builds ignore both. */
    fun raid(world: World, drill: String? = null, traceAll: Boolean = false): RaidAudio {
        tracing = debug && (drill != null || traceAll)
        haptics.tracing = tracing
        val r = RaidAudio(this, cues, haptics, world, trace = if (tracing) { line -> Log.i(TRACE_TAG, line) } else null)
        if (debug && drill != null) SoundDrill.byName(drill)?.let { r.drill = it; Log.i(TRACE_TAG, "drill $drill armed") }
        return r
    }

    /** Told, on the main thread, when sound has been taken away from the player (a call, another player, headphones pulled): a raid should stand still. */
    @Volatile var onInterrupt: (() -> Unit)? = null

    // ───────────────────────────── AudioOut ─────────────────────────────
    override fun play(cue: CueDef, gain: Float, pan: Float, lowpassHz: Float, send: Float, pitch: Float, delaySec: Float, startSec: Float, fadeInSec: Float, loop: Boolean, side: Int): Int {
        if (!foreground || !focusOk) { if (debug) skip(cue, if (!foreground) "background" else "no audio focus"); return 0 }
        val s = bank.pick(cue, side)
        if (s == null) { if (debug) skip(cue, "not decoded yet"); return 0 }
        // the Lockkeeper's bell must stay above everything it ducks, so it sits on the interface bus
        val bus = if (cue.group.name == "bell") Bus.UI else cue.group.bus
        val id = mixer.play(s, cue.group, gain, pan, lowpassHz, send, pitch, delaySec, startSec, fadeInSec, loop, bus)
        if (debug) synchronized(skipped) { skipped.removeAll { it.startsWith(cue.name) } }
        if (tracing) trace("play ${cue.name} gain=${"%.3f".format(gain)} pan=${"%.2f".format(pan)} lp=${lowpassHz.toInt()} send=${"%.2f".format(send)} delay=${"%.2f".format(delaySec)}${if (loop) " loop" else ""} bus=${bus.name.lowercase()} voices=${mixer.voiceCount()} stolen=${mixer.stolen} id=$id")
        return id
    }

    private fun trace(line: String) { Log.i(TRACE_TAG, line) }

    /** A cue that could not start. Beds retry every quarter second, so each reason is written once per cue until the cue plays. */
    private val skipped = HashSet<String>()
    private fun skip(cue: CueDef, why: String) { if (synchronized(skipped) { skipped.add(cue.name + why) }) trace("skip ${cue.name} $why") }
    override fun voices() = mixer.voiceCount()
    override fun ready() = bank.idle()
    override fun prepare(cue: CueDef) = bank.prepare(cue)
    override fun releaseBeds() = bank.releaseBeds()

    override fun set(id: Int, gain: Float, pan: Float, lowpassHz: Float, send: Float, pitch: Float, rampSec: Float) = mixer.set(id, gain, pan, lowpassHz, send, pitch, rampSec)
    override fun stop(id: Int, fadeSec: Float) = mixer.stop(id, fadeSec)
    override fun alive(id: Int) = id != 0 && mixer.hasVoice(id)
    override fun duck(busMask: Int, gain: Float, attackSec: Float, holdSec: Float, releaseSec: Float) = mixer.duck(busMask, gain, attackSec, holdSec, releaseSec)
    override fun muffle(cutoffHz: Float, holdSec: Float, releaseSec: Float) = mixer.muffle(cutoffHz, holdSec, releaseSec)
    override fun ring(level: Float, decaySec: Float) = mixer.ring(level, decaySec)
    override fun reverb(preset: ReverbPreset, fadeSec: Float) = mixer.reverb(preset, fadeSec)
    /** The looping track that should be playing: going to the background stops the streamer, coming back starts this again. */
    @Volatile private var resumeMusic: CueDef? = null

    override fun playMusic(cue: CueDef, loop: Boolean, fadeSec: Float) {
        resumeMusic = if (loop) cue else null
        if (debug) trace("music ${cue.name} gain=${"%.3f".format(MusicStreamer.gainFor(cue))} loop=$loop fade=$fadeSec foreground=$foreground")
        if (foreground) music.play(cue, loop, fadeSec)
    }
    override fun stopMusic(fadeSec: Float) { if (debug) trace("music stop fade=$fadeSec"); resumeMusic = null; music.stop(fadeSec) }

    /** Called every frame by whoever draws, so the sample bank can age its cache. */
    fun tick() = bank.tick()

    // ───────────────────────────── lifecycle ─────────────────────────────
    /** True while any activity is visible. In the background the track is paused and focus is let go. */
    fun setForeground(on: Boolean) {
        if (foreground == on) return
        foreground = on
        if (on) { requestFocus(); registerNoisy(); resumeMusic?.let { music.play(it, true, MUSIC_RESUME_FADE_SEC) } } else { mixer.stopAll(0.05f); music.stop(0.05f); abandonFocus(); unregisterNoisy() }
        lock.withLock { wake.signalAll() }
    }

    private fun requestFocus() {
        if (audioManager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_FAILED) Log.i(TAG, "audio focus refused, playing anyway")
        // an immediate grant never calls the listener, and abandoning focus on the way to the background never sends GAIN
        focusOk = true; setDucked(false)
        lock.withLock { wake.signalAll() }
    }

    internal fun onFocusChange(change: Int) {
        if (debug) trace("focus change $change")
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> { focusOk = true; setDucked(false); lock.withLock { wake.signalAll() } }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> setDucked(true)
            else -> {   // a call or another player took over: the track pauses, loops are let go, and the raid stands still
                focusOk = false; mixer.stopAll(0.05f)
                main.post { onInterrupt?.invoke() }
            }
        }
    }

    /** After a permanent loss nothing tells us when the other player is done, so the game asks again when the player comes back to it. */
    fun retakeFocus() { if (foreground && !focusOk) requestFocus() }

    private fun abandonFocus() { audioManager.abandonAudioFocusRequest(focus) }

    private fun setDucked(on: Boolean) { ducked = on; mixer.masterGain(if (on) MASTER * 0.3f else MASTER) }

    /** Headphones pulled out: everything would suddenly come from the speaker, so it starts silent and comes back over a second and a half. */
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = onNoisy()
    }

    internal fun onNoisy() {
        if (debug) trace("headphones out: silent, back over ${NOISY_RETURN_STEPS * NOISY_STEP_MS} ms")
        mixer.masterGain(0f)
        for (k in 1..NOISY_RETURN_STEPS) main.postDelayed({ if (!ducked) mixer.masterGain(MASTER * k / NOISY_RETURN_STEPS) }, NOISY_STEP_MS * k)
        main.post { onInterrupt?.invoke() }
    }

    /** Debug builds only: adb can stand in for a phone call (`FOCUS_LOSS`, `FOCUS_GAIN`) and for pulled headphones (`NOISY`). */
    private val drillReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            when (i?.action) {
                DEBUG_FOCUS_LOSS -> onFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
                DEBUG_FOCUS_GAIN -> onFocusChange(AudioManager.AUDIOFOCUS_GAIN)
                DEBUG_NOISY -> onNoisy()
                // `--ez gc true` cleans up first, so heapUsed is what is really held
                DEBUG_STATE -> { if (i.getBooleanExtra("gc", false)) { Runtime.getRuntime().gc(); System.runFinalization(); Runtime.getRuntime().gc() }; trace("state foreground=$foreground focus=$focusOk voices=${mixer.voiceCount()}[${mixer.voiceNames()}] effects=${settings.effects} music=${settings.music} vibration=${settings.vibration} musicNow=${resumeMusic?.name} ${bank.stats()} heapUsed=${Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) shr 20 }}MB heapMax=${Runtime.getRuntime().maxMemory() shr 20}MB") }
                DEBUG_UI -> debugUi()
                DEBUG_VIBRATION -> { haptics.tracing = true; settings.vibration = i.getFloatExtra("level", 1f); haptics.thunk(); haptics.hurt(30f) }
            }
        }
    }

    init {
        if (debug) androidx.core.content.ContextCompat.registerReceiver(
            app, drillReceiver, IntentFilter().apply { addAction(DEBUG_FOCUS_LOSS); addAction(DEBUG_FOCUS_GAIN); addAction(DEBUG_NOISY); addAction(DEBUG_STATE); addAction(DEBUG_VIBRATION); addAction(DEBUG_UI) },
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
        )
    }

    /** Debug only: every menu sound and every item class, half a second apart, for the screens a drill cannot tap through (trader, loot panel, result). */
    private fun debugUi() {
        tracing = true
        val ui = UiSounds(this, cues, haptics)
        val calls = ArrayList<Pair<String, () -> Unit>>()
        calls += "tick" to ui::tick; calls += "thunk" to ui::thunk; calls += "rustle" to ui::rustle; calls += "latch.on" to { ui.latch(true) }; calls += "latch.off" to { ui.latch(false) }
        calls += "deny" to ui::deny; calls += "buy" to ui::buy; calls += "sell" to ui::sell; calls += "tag" to ui::tag; calls += "leave" to ui::leave
        for (k in listOf("deploy", "extract", "dead")) calls += "stamp.$k" to { ui.stamp(k) }
        for (item in listOf("w_vk74", "v_rope", "v_ledger", "v_wires", "v_lamp", "v_sextant", "a_9_fmj", "v_eelskins")) { calls += "pick.$item" to { ui.pick(item) }; calls += "drop.$item" to { ui.drop(item) } }
        calls += "progress.on" to { ui.progress(true) }; calls += "progress.off" to { ui.progress(false) }
        for ((i, c) in calls.withIndex()) main.postDelayed({ trace("ui ${c.first}"); c.second() }, 600L * i)
    }

    private fun registerNoisy() { if (!noisyRegistered) { app.registerReceiver(noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)); noisyRegistered = true } }
    private fun unregisterNoisy() { if (noisyRegistered) { app.unregisterReceiver(noisy); noisyRegistered = false } }

    fun close() {
        closed = true
        setForeground(false)
        lock.withLock { wake.signalAll() }
        bank.close(); haptics.close()
    }

    // ───────────────────────────── output thread ─────────────────────────────
    private fun outputLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val rate = manifest.sampleRate
        var track = try { buildTrack(rate) } catch (e: Exception) { Log.e(TAG, "cannot open an audio track: the game will be silent", e); return }
        val block = ShortArray(Mixer.BLOCK * 2)
        var playing = false
        var underruns = 0
        var burst = max(track.bufferSizeInFrames / 2, Mixer.BLOCK)
        try {
            while (!closed) {
                lock.withLock { while (!closed && !(foreground && focusOk)) { if (playing) { track.pause(); playing = false }; wake.await() } }
                if (closed) break
                if (!playing) { track.play(); playing = true }
                mixer.render(block, 0, Mixer.BLOCK)
                val n = track.write(block, 0, block.size)
                if (n < 0) {
                    Log.w(TAG, "track write failed: $n, rebuilding the track")
                    track.release()
                    track = try { buildTrack(rate) } catch (e: Exception) { Log.e(TAG, "cannot rebuild the audio track: the game will be silent", e); return }
                    playing = false; underruns = 0
                    continue
                }
                // grow the buffer a burst at a time if the device could not keep up, never past its capacity
                val u = track.underrunCount
                if (u > underruns) { underruns = u; track.bufferSizeInFrames = minOf(track.bufferSizeInFrames + burst, track.bufferCapacityInFrames); Log.i(TAG, "underrun $u, buffer now ${track.bufferSizeInFrames} frames") }
            }
        } finally {
            track.release()
        }
    }

    private fun buildTrack(rate: Int): AudioTrack {
        val fmt = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder().setAudioAttributes(attrs).setAudioFormat(fmt)
            .setTransferMode(AudioTrack.MODE_STREAM).setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setBufferSizeInBytes(max(min, Mixer.BLOCK * 4 * 4)).build()
        // two blocks of slack is enough on a good device; the loop above grows it if not
        track.bufferSizeInFrames = minOf(track.bufferCapacityInFrames, Mixer.BLOCK * 4)
        return track
    }

    companion object {
        private const val TAG = "AudioEngine"
        private const val TRACE_TAG = "BlarkovAudio"
        const val DEBUG_FOCUS_LOSS = "com.blarkov.audio.FOCUS_LOSS"
        const val DEBUG_FOCUS_GAIN = "com.blarkov.audio.FOCUS_GAIN"
        const val DEBUG_NOISY = "com.blarkov.audio.NOISY"
        const val DEBUG_STATE = "com.blarkov.audio.STATE"
        const val DEBUG_VIBRATION = "com.blarkov.audio.VIBRATION"
        const val DEBUG_UI = "com.blarkov.audio.UI"
        private const val NOISY_STEP_MS = 150L; private const val NOISY_RETURN_STEPS = 10
        const val MASTER = 0.85f
        private const val MUSIC_RESUME_FADE_SEC = 1.5f
        @Volatile private var instance: AudioEngine? = null

        fun get(context: Context): AudioEngine = instance ?: synchronized(this) { instance ?: AudioEngine(context).also { instance = it } }
    }

    init { mixer.masterGain(MASTER) }
}

private class PrefsStore(private val p: android.content.SharedPreferences) : SettingsStore {
    override fun getFloat(key: String, default: Float) = p.getFloat(key, default)
    override fun putFloat(key: String, value: Float) { p.edit().putFloat(key, value).apply() }
}

/**
 * Music, streamed: one decoder thread per track fills a ring buffer that one of two mixer decks reads, so a change of
 * track is a crossfade. Music cues are decoded as they play, not kept in memory.
 */
class MusicStreamer(private val context: Context, private val mixer: Mixer, private val log: (String) -> Unit) {
    private class Track(val buffer: StreamBuffer, @Volatile var stop: Boolean = false)
    private var deck = 0
    private var current: Track? = null
    private val main = Handler(Looper.getMainLooper())

    fun play(cue: CueDef, loop: Boolean, fadeSec: Float) {
        stop(fadeSec)
        val buf = StreamBuffer()
        val t = Track(buf)
        current = t
        deck = 1 - deck
        val file = cue.files[0]
        Thread({ feed(file, cue.samples[0], loop, t) }, "blarkov-music").also { it.priority = Thread.NORM_PRIORITY - 1; it.isDaemon = true; it.start() }
        mixer.music(deck, buf, gainFor(cue), fadeSec)
    }

    fun stop(fadeSec: Float) {
        val t = current ?: return
        current = null
        mixer.music(1 - deck, null, 0f, fadeSec)
        mixer.music(deck, null, 0f, fadeSec)
        main.postDelayed({ t.stop = true }, (fadeSec * 1000).toLong() + 300)
    }

    private fun feed(path: String, frames: Int, loop: Boolean, t: Track) {
        try {
            val bytes = context.assets.open(path).use { it.readBytes() }
            OggStream(bytes).use { s ->
                val tmp = ShortArray(4096)
                val stereo = ShortArray(tmp.size * 2)
                var written = 0L
                while (!t.stop) {
                    if (t.buffer.space() < 2048) { Thread.sleep(8); continue }
                    var got = s.read(tmp, if (s.channels == 2) 4096 else 2048)
                    // the file ends in padding frames; stop at the true length so a loop does not hiccup
                    var n = got / s.channels
                    val left = frames - written
                    if (n >= left) { n = left.toInt(); got = 0 }
                    if (n > 0) {
                        if (s.channels == 2) { t.buffer.write(tmp, n) }
                        else { for (i in 0 until n) { stereo[i * 2] = tmp[i]; stereo[i * 2 + 1] = tmp[i] }; t.buffer.write(stereo, n) }
                        written += n
                    }
                    if (got <= 0) { if (loop) { s.rewind(); written = 0; continue } else break }
                }
            }
        } catch (e: Exception) { log("music $path stopped: ${e.message}") }
        t.buffer.finished = true
    }

    companion object {
        const val MUSIC_GAIN = 0.9f
        /**
         * What a track is played at, before the player's music slider. Every music file is already levelled to -22 LUFS (that is what the
         * build's own `gainDb` brought it to, so it is not applied again: it would put the title at -32 LUFS and the death sting at -41).
         * `play_db` in cues.json says where the track sits against the rest of the mix: menus 0, stings -3, the last minutes -9, so that
         * footsteps and beds at -30 LUFS stay audible under it in a raid.
         */
        fun gainFor(cue: CueDef): Float = MUSIC_GAIN * 10f.pow((cue.meta["play_db"] ?: 0f) / 20f)
    }
}
