package com.blarkov.game.audio

import android.content.BroadcastReceiver
import android.content.Context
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

    private val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val lock = ReentrantLock()
    private val wake = lock.newCondition()
    private var thread: Thread? = null
    @Volatile private var foreground = false
    @Volatile private var focusOk = true
    @Volatile private var closed = false
    private var focus: AudioFocusRequest? = null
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
    private fun preloadOrder(): List<CueDef> = manifest.byIndex.filter { it.group.name != "ir" && !it.group.name.startsWith("music") && !it.group.name.startsWith("bed") }.sortedByDescending { it.group.priority }

    private fun applySettings() {
        val e = settings.effects
        for (b in Bus.values()) mixer.busGain(b, if (b == Bus.MUSIC) settings.music else e)
    }

    /** What a raid needs. Call [RaidAudio.close] when the raid view goes away. */
    fun raid(world: World) = RaidAudio(this, cues, haptics, world)

    // ───────────────────────────── AudioOut ─────────────────────────────
    override fun play(cue: CueDef, gain: Float, pan: Float, lowpassHz: Float, send: Float, pitch: Float, delaySec: Float, startSec: Float, fadeInSec: Float, loop: Boolean, side: Int): Int {
        if (!foreground || !focusOk) return 0
        val s = bank.pick(cue, side) ?: return 0
        // the Lockkeeper's bell must stay above everything it ducks, so it sits on the interface bus
        val bus = if (cue.group.name == "bell") Bus.UI else cue.group.bus
        return mixer.play(s, cue.group, gain, pan, lowpassHz, send, pitch, delaySec, startSec, fadeInSec, loop, bus)
    }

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
        if (foreground) music.play(cue, loop, fadeSec)
    }
    override fun stopMusic(fadeSec: Float) { resumeMusic = null; music.stop(fadeSec) }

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
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs).setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_GAIN -> { focusOk = true; setDucked(false); lock.withLock { wake.signalAll() } }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> setDucked(true)
                    else -> { focusOk = false; mixer.stopAll(0.05f) }   // a call or another player took over
                }
            }.build()
        focus = req
        if (audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_FAILED) Log.i(TAG, "audio focus refused, playing anyway")
        // an immediate grant never calls the listener, and abandoning focus on the way to the background never sends GAIN
        focusOk = true; setDucked(false)
    }

    private fun abandonFocus() { focus?.let { audioManager.abandonAudioFocusRequest(it) }; focus = null }

    private fun setDucked(on: Boolean) { ducked = on; mixer.masterGain(if (on) MASTER * 0.3f else MASTER) }

    /** Headphones pulled out: everything would suddenly come from the speaker, so it starts silent and comes back over a second and a half. */
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            mixer.masterGain(0f)
            for (k in 1..10) main.postDelayed({ if (!ducked) mixer.masterGain(MASTER * k / 10f) }, 150L * k)
        }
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
        mixer.music(deck, buf, MUSIC_GAIN, fadeSec)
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

    private companion object { const val MUSIC_GAIN = 0.9f }
}
