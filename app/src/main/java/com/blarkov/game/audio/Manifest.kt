package com.blarkov.game.audio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Mix buses. The ordinal is the index into every per-bus array. */
enum class Bus {
    SFX, FOLEY, VOICE, WORLD, UI, MUSIC;

    companion object {
        fun of(name: String): Bus = values().firstOrNull { it.name.equals(name, true) } ?: error("unknown bus $name")
        const val COUNT = 6
    }
}

class GroupDef(val name: String, val index: Int, val bus: Bus, val priority: Int, val maxVoices: Int, val loop: Boolean, val stereo: Boolean)

/** One named sound with its variations. Names come from `assets/audio/cues.json` and never change. */
class CueDef(
    val name: String, val index: Int, val group: GroupDef, val files: List<String>, val samples: IntArray,
    val loop: Boolean, val channels: Int, val gainDb: Float, val meta: Map<String, Float>,
) {
    val variations get() = files.size
    /** Tiles at which the file is at its recorded loudness (guns), or [default]. */
    fun refM(default: Float) = meta["ref_m"] ?: default
    override fun toString() = name
}

/** What `cues.json` says exists. Parsing is plain JVM so the tests can read the real file. */
class Manifest(val sampleRate: Int, val weaponAlias: Map<String, String>, val groups: List<GroupDef>, val cues: Map<String, CueDef>) {
    val byIndex: Array<CueDef> = cues.values.sortedBy { it.index }.toTypedArray()

    companion object {
        fun parse(text: String): Manifest {
            val root = Json.parseToJsonElement(text).jsonObject
            val alias = root["weaponAlias"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()
            val groupObjs = root["groups"]?.jsonObject ?: error("cues.json has no groups")
            val groups = groupObjs.entries.mapIndexed { i, (name, v) ->
                val o = v.jsonObject
                GroupDef(
                    name, i, Bus.of(o.getValue("bus").jsonPrimitive.content), o.getValue("priority").jsonPrimitive.int,
                    o.getValue("maxVoices").jsonPrimitive.int, o["loop"]?.jsonPrimitive?.boolean ?: false, o["stereo"]?.jsonPrimitive?.boolean ?: false,
                )
            }
            val byName = groups.associateBy { it.name }
            val cueObjs = root["cues"]?.jsonObject ?: error("cues.json has no cues")
            val cues = LinkedHashMap<String, CueDef>()
            cueObjs.entries.forEachIndexed { i, (name, v) ->
                val o: JsonObject = v.jsonObject
                val files = o.getValue("files").jsonArray.map { it.jsonPrimitive.content }
                val samples = (o.getValue("samples") as JsonArray).map { it.jsonPrimitive.int }.toIntArray()
                require(files.isNotEmpty() && files.size == samples.size) { "cue $name: files and samples disagree" }
                val meta = HashMap<String, Float>()
                for ((k, e) in o) if (k !in KNOWN) (e as? JsonPrimitive)?.let { p -> if (p.intOrNull != null || p.content.toDoubleOrNull() != null) meta[k] = p.double.toFloat() }
                cues[name] = CueDef(
                    name, i, byName[o.getValue("group").jsonPrimitive.content] ?: error("cue $name: unknown group"),
                    files, samples, o["loop"]?.jsonPrimitive?.boolean ?: false, o["channels"]?.jsonPrimitive?.int ?: 1,
                    o["gainDb"]?.jsonPrimitive?.double?.toFloat() ?: 0f, meta,
                )
            }
            return Manifest(root["sampleRate"]?.jsonPrimitive?.int ?: 44100, alias, groups, cues)
        }

        private val KNOWN = setOf("group", "files", "samples", "loop", "channels", "gainDb", "peakDb", "lufs")
    }
}
