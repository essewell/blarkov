package com.blarkov.game.audio

/** Looks cues up by name. A name that is not in the manifest logs once and then stays quietly null. */
class Cues(val manifest: Manifest, private val log: (String) -> Unit = {}) {
    private val missing = HashSet<String>()

    fun find(name: String): CueDef? {
        val c = manifest.cues[name]
        if (c == null && missing.add(name)) log("sound cue not built: $name")
        return c
    }

    /** Like [find] but without the log, for choosing between a cue and its fallback. */
    fun has(name: String) = manifest.cues.containsKey(name)

    /** The gun name used in cue names for an item id, or null for anything that is not a gun with sounds. */
    fun alias(weaponId: String): String? = manifest.weaponAlias[weaponId]

    fun missingCount() = missing.size
}

/** A small family of cues looked up by index and memoised, so building the names costs nothing per event. */
class CueTable(private val cues: Cues, size: Int, private val nameOf: (Int) -> String) {
    private val found = arrayOfNulls<CueDef>(size)
    private val done = BooleanArray(size)

    operator fun get(i: Int): CueDef? {
        if (i < 0 || i >= found.size) return null
        if (!done[i]) { found[i] = cues.find(nameOf(i)); done[i] = true }
        return found[i]
    }
}

/** The names the game uses, in the order of their enums. One place, so a typo shows in a test. */
object CueNames {
    val GUNS = listOf("tern", "adder", "rook", "harrier", "kestrel", "boar", "heron")
    val GUN_VERSIONS = listOf("near", "far", "indoor")
    val SURFACES = listOf("mud", "grass", "gravel", "concrete", "timber", "metal", "shallow_water")
    val GAITS = listOf("creep", "walk", "sprint")
    val LOADS = listOf("light", "medium", "heavy")
    val CALIBERS = listOf("c9", "c12", "c545", "c556", "c762", "c762r")
    val CASE_SURFACES = listOf("concrete", "metal", "timber", "gravel", "soft")
    val RELOAD_STEPS = listOf("mag_out", "mag_in", "charge", "shell_in", "pump")
    val PARTS = listOf("head", "thorax", "stomach", "limb")
    val FALLS = listOf("back", "front", "side")
    val FALL_SURFACES = listOf("soft", "hard", "wet")
    val DOOR_ACTIONS = listOf("open", "close", "unlock", "rattle")
    val DOOR_MATERIALS = listOf("timber", "metal")
    val BOXES = listOf("jacket", "duffle", "crate", "weapon_box", "med_case", "toolbox", "file_cabinet", "pc", "safe")
    val RUSTLES = listOf("cloth", "metal", "paper", "wood")
    val REVEALS = listOf("common", "uncommon", "rare", "key")
    val ITEM_CLASSES = listOf("metal", "cloth", "paper", "plastic", "glass", "wood", "ammo")
    val MEDS = listOf("bandage", "kit", "surgery")
    val VOICES = listOf("wader_a", "wader_b", "wader_c", "runner_a", "runner_b", "keeper")
    val BARKS = listOf("spotted", "heard", "lost", "reloading", "hurt", "ally_down", "searching", "give_up", "breathless")
    val HITS = listOf("normal", "head", "armor", "kill")
    val WHIZ = listOf("pistol", "rifle", "shell")
    val DIST_GUNS = listOf("single", "burst", "heavy", "shotgun")
}
