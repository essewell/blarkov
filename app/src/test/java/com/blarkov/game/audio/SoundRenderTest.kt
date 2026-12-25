package com.blarkov.game.audio

import com.blarkov.game.core.Actor
import com.blarkov.game.core.BarkKind
import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.Faction
import com.blarkov.game.core.Fx
import com.blarkov.game.core.Gait
import com.blarkov.game.core.Load
import com.blarkov.game.core.Mood
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Spawner
import com.blarkov.game.core.Surface
import com.blarkov.game.core.World
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/**
 * Renders raid scenes to WAV through the real mixer, so they can be measured (art/audio/scene_report.py) when nobody can listen.
 * Off unless Gradle is given `-Pblarkov.soundRender=<folder>`; needs ffmpeg on the PATH to decode the OGG files.
 *
 * Each scene is rendered three times: everything, only the background (beds, music, gulls and ropes) and only the events.
 * The report compares the last two inside the window of each event: that is how far a shot, a step or a bark stands out.
 */
class SoundRenderTest {
    /** A cue is background when the player does not cause it. */
    private fun background(c: CueDef) = c.group.name.let { it.startsWith("bed") || it.startsWith("ani") || it.startsWith("prop") || it.startsWith("music") }

    private class Event(val label: String, val at: Float, val length: Float, val fx: (World, Later) -> Unit)
    private fun interface Later { fun at(delay: Float, f: () -> Unit) }

    private class Scene(
        val name: String, val mood: Mood, val x: Float, val y: Float, val indoors: Boolean, val seconds: Float, val last3: Boolean,
        val events: List<Event>,
    )

    private fun shot(w: World, by: Boolean, dx: Float, dy: Float, weapon: String = "w_vk74", indoors: Boolean = false) =
        Fx.Shot(w.player.x + dx, w.player.y + dy, 0f, by, 1f, weapon, if (by) w.player.id else 5, indoors)

    private fun steps(w: World, dx: Float, dy: Float, gait: Gait, count: Int, surface: Surface, indoors: Boolean, later: Later) {
        // the sim fires one Footstep per foot fall, about 0.55 s apart when walking
        for (i in 0 until count) later.at(i * (if (gait == Gait.SPRINT) 0.3f else 0.55f)) { w.fx += Fx.Footstep(5, w.player.x + dx, w.player.y + dy, surface, gait, Load.MEDIUM, indoors, false, i % 2 == 0) }
    }

    private val scenes = listOf(
        Scene("rain_last3", Mood.EBB_RAIN, 12.5f, 16.5f, false, 40f, true, listOf(
            Event("enemy shot 20 tiles", 4f, 1.5f) { w, later -> w.fx += shot(w, false, 20f, 0f) },
            Event("enemy shot 45 tiles", 7f, 2f) { w, later -> w.fx += shot(w, false, 0f, -45f) },
            Event("own shots", 10f, 1.5f) { w, later -> for (i in 0 until 3) later.at(i * 0.12f) { w.fx += shot(w, true, 0f, 0f) } },
            Event("enemy steps behind 4 tiles", 14f, 4f) { w, later -> steps(w, -4f, 0f, Gait.WALK, 7, Surface.CONCRETE, false, later) },
            Event("warning bark 14 tiles", 20f, 2f) { w, later -> w.fx += Fx.Bark(9001, w.player.x + 14f, w.player.y, BarkKind.SPOTTED) },
            Event("enemy steps creeping 10 tiles", 24f, 4f) { w, later -> steps(w, 10f, 0f, Gait.CREEP, 6, Surface.GRAVEL, false, later) },
            Event("enemy shot 90 tiles", 30f, 3f) { w, later -> w.fx += shot(w, false, 90f, 0f) },
            Event("hurt", 34f, 2f) { w, later -> w.fx += Fx.PlayerHurt(0f, 30f) },
        )),
        Scene("low_tide_quiet", Mood.LOW_TIDE, 12.5f, 16.5f, false, 40f, false, listOf(
            Event("enemy shot 20 tiles", 4f, 1.5f) { w, later -> w.fx += shot(w, false, 20f, 0f) },
            Event("enemy steps behind 4 tiles", 8f, 4f) { w, later -> steps(w, -4f, 0f, Gait.WALK, 7, Surface.CONCRETE, false, later) },
            Event("warning bark 14 tiles", 14f, 2f) { w, later -> w.fx += Fx.Bark(9001, w.player.x + 14f, w.player.y, BarkKind.SPOTTED) },
            Event("enemy steps sprinting 15 tiles", 18f, 3f) { w, later -> steps(w, 15f, 0f, Gait.SPRINT, 8, Surface.MUD, false, later) },
            Event("own shots", 24f, 1.5f) { w, later -> for (i in 0 until 3) later.at(i * 0.12f) { w.fx += shot(w, true, 0f, 0f) } },
        )),
        Scene("hostel_inside", Mood.FRET, 20.5f, 6.5f, true, 36f, false, listOf(
            Event("enemy shot outside 15 tiles", 4f, 1.5f) { w, later -> w.fx += shot(w, false, 0f, 15f) },
            Event("enemy shot next room", 7f, 1.5f) { w, later -> w.fx += shot(w, false, 7f, 0f, indoors = true) },
            Event("enemy steps next room 6 tiles", 11f, 4f) { w, later -> steps(w, 6f, 0f, Gait.WALK, 7, Surface.CONCRETE, true, later) },
            Event("warning bark next room", 17f, 2f) { w, later -> w.fx += Fx.Bark(9001, w.player.x + 7f, w.player.y, BarkKind.SPOTTED) },
            Event("door rattle", 21f, 2f) { w, later -> w.fx += Fx.DoorEvent(24, 6, com.blarkov.game.core.DoorAction.RATTLE, 5, false) },
        )),
    )

    private val decoder = PcmDecoder { path, frames, channels -> ffmpegDecode(File(File(System.getProperty("blarkov.repoRoot") ?: "."), "app/src/main/assets/$path"), frames, channels) }

    @Test fun render() {
        val out = System.getProperty("blarkov.soundRender")
        assumeTrue("set -Pblarkov.soundRender=<folder> to render the scenes", !out.isNullOrBlank())
        val dir = File(out).also { it.mkdirs() }
        for (s in scenes) {
            for ((tag, keep) in listOf<Pair<String, (CueDef) -> Boolean>>("full" to { true }, "bg" to { background(it) }, "events" to { !background(it) })) {
                val r = render(s, keep)
                File(dir, "${s.name}.$tag.wav").writeBytes(wav(r.pcm))
                if (tag == "full") File(dir, "${s.name}.json").writeText(r.json(s))
            }
        }
    }

    private class Result(val pcm: ShortArray, val peak: Int, val clipped: Int, val maxVoices: Int, val stolen: Int, val dropped: Int, val skipped: List<String>) {
        fun json(s: Scene) = buildString {
            append("{\"scene\":\"${s.name}\",\"seconds\":${s.seconds},\"peak\":$peak,\"clipped\":$clipped,\"maxVoices\":$maxVoices,\"stolen\":$stolen,\"dropped\":$dropped,")
            append("\"skipped\":[${skipped.joinToString(",") { "\"$it\"" }}],\"events\":[")
            append(s.events.joinToString(",") { "{\"label\":\"${it.label}\",\"from\":${it.at},\"to\":${it.at + it.length}}" })
            append("]}")
        }
    }

    private fun render(s: Scene, keep: (CueDef) -> Boolean): Result {
        val m = manifest()
        val cues = Cues(m)
        val mixer = Mixer(m.sampleRate, IntArray(m.groups.size) { m.groups[it].priority }, IntArray(m.groups.size) { m.groups[it].maxVoices })
        val bank = SampleBank(m, decoder, budgetBytes = 2L shl 30)
        val skipped = LinkedHashSet<String>()
        // what the engine does at start-up with default settings: master 0.85, effects 1, music at notch 3 of 4
        mixer.masterGain(0.85f)
        for (b in Bus.values()) mixer.busGain(b, if (b == Bus.MUSIC) 0.75f else 1f)
        val music = OfflineMusic(mixer, decoder)
        val out = object : AudioOut {
            override fun play(cue: CueDef, gain: Float, pan: Float, lowpassHz: Float, send: Float, pitch: Float, delaySec: Float, startSec: Float, fadeInSec: Float, loop: Boolean, side: Int): Int {
                if (!keep(cue)) return 0
                bank.load(cue)
                val smp = bank.pick(cue, side) ?: run { skipped += cue.name; return 0 }
                return mixer.play(smp, cue.group, gain, pan, lowpassHz, send, pitch, delaySec, startSec, fadeInSec, loop, if (cue.group.name == "bell") Bus.UI else cue.group.bus)
            }
            override fun set(id: Int, gain: Float, pan: Float, lowpassHz: Float, send: Float, pitch: Float, rampSec: Float) = mixer.set(id, gain, pan, lowpassHz, send, pitch, rampSec)
            override fun stop(id: Int, fadeSec: Float) = mixer.stop(id, fadeSec)
            override fun alive(id: Int) = id != 0 && mixer.hasVoice(id)
            override fun duck(busMask: Int, gain: Float, attackSec: Float, holdSec: Float, releaseSec: Float) = mixer.duck(busMask, gain, attackSec, holdSec, releaseSec)
            override fun muffle(cutoffHz: Float, holdSec: Float, releaseSec: Float) = mixer.muffle(cutoffHz, holdSec, releaseSec)
            override fun ring(level: Float, decaySec: Float) = mixer.ring(level, decaySec)
            override fun reverb(preset: ReverbPreset, fadeSec: Float) = mixer.reverb(preset, fadeSec)
            override fun playMusic(cue: CueDef, loop: Boolean, fadeSec: Float) { if (keep(cue)) music.play(cue, loop, fadeSec) }
            override fun stopMusic(fadeSec: Float) = music.stop(fadeSec)
        }
        val p = Actor(0, "You", Faction.PLAYER, s.x, s.y)
        Spawner.starterKit().forEach { p.equipment.pickUp(it) }
        p.activeSlot = Slot.PRIMARY
        val w = World(Brackwater.build(), Random(1))
        w.player = p; w.addActor(p); w.rollExtracts()
        w.mood = mood(s); p.indoors = s.indoors; p.surface = w.map.surfaceAt(s.x, s.y)
        if (s.last3) w.time = w.raidLength - 170f
        val a = RaidAudio(out, cues, RecordingHaptics(), w)
        for (e in listOf(Actor(9001, "wader", Faction.SCAV, 0f, 0f))) a.drillActors[e.id] = e
        val block = ShortArray(Mixer.BLOCK * 2)
        val dt = Mixer.BLOCK / m.sampleRate.toFloat()
        val total = (s.seconds * m.sampleRate).toInt() / Mixer.BLOCK * Mixer.BLOCK
        val pcm = ShortArray(total * 2)
        var peak = 0; var clipped = 0; var maxVoices = 0
        var done = 0
        var pending = s.events.sortedBy { it.at }
        val queued = ArrayList<Pair<Float, () -> Unit>>()
        while (done < total) {
            t = done / m.sampleRate.toFloat()
            while (pending.isNotEmpty() && pending.first().at <= t) { val e = pending.first(); pending = pending.drop(1); val base = t; e.fx(w) { d, f -> queued += (base + d) to f } }
            val due = queued.filter { it.first <= t }; queued.removeAll(due); for (d in due) d.second()
            a.consume(w, dt); w.fx.clear()
            music.feed()
            mixer.render(block, 0, Mixer.BLOCK)
            System.arraycopy(block, 0, pcm, done * 2, block.size)
            for (v in block) { val x = kotlin.math.abs(v.toInt()); if (x > peak) peak = x; if (x >= 32767) clipped++ }
            maxVoices = maxOf(maxVoices, mixer.activeVoices)
            done += Mixer.BLOCK
        }
        return Result(pcm, peak, clipped, maxVoices, mixer.stolen, mixer.dropped, skipped.toList())
    }

    private var t = 0f
    private fun mood(s: Scene) = s.mood

    /** The music streamer without Android: the whole file decoded, fed to the mixer's deck as it has room. */
    private class OfflineMusic(private val mixer: Mixer, private val decoder: PcmDecoder) {
        private var deck = 0
        private var buf: StreamBuffer? = null
        private var pcm: ShortArray? = null
        private var at = 0
        private var loop = false
        fun play(cue: CueDef, loop: Boolean, fade: Float) {
            mixer.music(1 - deck, null, 0f, fade); mixer.music(deck, null, 0f, fade)
            deck = 1 - deck
            val b = StreamBuffer(); buf = b; this.loop = loop; at = 0
            pcm = decoder.decode(cue.files[0], cue.samples[0], 2)
            mixer.music(deck, b, MusicStreamer.gainFor(cue), fade)
        }
        fun stop(fade: Float) { mixer.music(deck, null, 0f, fade); mixer.music(1 - deck, null, 0f, fade); buf = null; pcm = null }
        fun feed() {
            val b = buf ?: return; val d = pcm ?: return
            while (b.space() >= 1024) {
                val frames = d.size / 2
                if (at >= frames) { if (!loop) return; at = 0 }
                val n = minOf(1024, frames - at, b.space())
                b.write(d.copyOfRange(at * 2, (at + n) * 2), n)
                at += n
            }
        }
    }

    private fun ffmpegDecode(f: File, frames: Int, channels: Int): ShortArray? {
        if (!f.isFile) return null
        val p = ProcessBuilder("ffmpeg", "-loglevel", "error", "-i", f.absolutePath, "-f", "s16le", "-ac", channels.toString(), "-ar", "44100", "-").redirectError(File(if (System.getProperty("os.name").startsWith("Windows")) "NUL" else "/dev/null")).start()
        val bytes = p.inputStream.readBytes(); p.waitFor()
        val sb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val all = ShortArray(sb.remaining()); sb.get(all)
        return all.copyOf(frames * channels)   // cut or padded to the true length, as the engine does
    }

    private fun wav(pcm: ShortArray): ByteArray {
        val data = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (v in pcm) data.putShort(v)
        val o = ByteArrayOutputStream()
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + data.capacity()).put("WAVE".toByteArray()).put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(2)
            .putInt(44100).putInt(44100 * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(data.capacity())
        o.write(h.array()); o.write(data.array())
        return o.toByteArray()
    }
}
