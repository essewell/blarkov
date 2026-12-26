package com.blarkov.game.render

import com.blarkov.game.core.Actor
import com.blarkov.game.core.DeathFall
import com.blarkov.game.core.Faction

/**
 * What the art calls a person. The look picks torso, head and the pieces worn over the arms; the family picks arms, hands
 * and legs (see the header of art/characters/people.py). Pure, so it is tested without a GL context.
 */
object Outfits {
    private val WADERS = arrayOf("wader", "wader_b", "wader_c")
    private val RIVALS = arrayOf("rival", "rival_b")

    fun lookOf(a: Actor): String = when {
        a.isBoss -> "lockkeeper"
        a.faction == Faction.PLAYER -> "player"
        a.faction == Faction.SCAV -> WADERS[Math.floorMod(a.id, WADERS.size)]
        a.faction == Faction.PMC -> RIVALS[Math.floorMod(a.id, RIVALS.size)]
        else -> "keeper"
    }

    fun familyOf(look: String): String = when {
        look.startsWith("wader") -> "wader"
        look.startsWith("rival") -> "rival"
        look == "keeper" || look == "lockkeeper" -> "keeper"
        else -> "runner"
    }

    /** Keepers walk in dark trousers of their own; the Lockkeeper's coat has legs of its own too. Every Runner, the player or a rival, has the same legs. */
    fun legsOf(look: String): String = when (val family = familyOf(look)) { "rival" -> "runner"; else -> if (look == "keeper") "guard" else family }

    /** The head drawn under a helmet: a runner's or a rival's own, or the plain wader head for everyone else. */
    fun bareOf(look: String): String = when (val family = familyOf(look)) { "runner", "rival" -> "${family}_bare"; else -> "wader_bare" }

    /** How large a look is drawn compared with the others: the Lockkeeper is the boss and stands over them. */
    fun sizeOf(look: String): Float = if (look == "lockkeeper") LOCKKEEPER_SIZE else 1f
    const val LOCKKEEPER_SIZE = 1.08f

    /** What to try, in order, when the art for [look] is not drawn yet. */
    fun candidates(look: String): List<String> = buildList {
        add(look)
        val base = look.substringBefore('_')
        if (base != look) add(base)
        if (look == "lockkeeper") add("keeper")
        val fam = familyOf(look)
        if (fam !in this) add(fam)
        if ("wader" !in this && fam == "keeper") add("wader")
        if ("runner" !in this) add("runner")
    }
}

/** The pictures of one standing view and the nine stages of each fall, for a torso, head, helmet, vest or pack. */
class ViewSet(atlas: Atlas, prefix: String) {
    val up: Sprite? = atlas.find("$prefix/up") ?: atlas.find(prefix)
    val lean: Sprite? = atlas.find("$prefix/lean") ?: up
    /** [DeathFall] ordinal, then stage 0..8; null where there is no art. */
    val falls: Array<Array<Sprite?>> = Array(DeathFall.values().size) { f ->
        val name = DeathFall.values()[f].name.lowercase()
        Array(STAGES) { k -> atlas.find("$prefix/$name#%02d".format(java.util.Locale.ROOT, k)) }
    }
    val any get() = up != null
    val hasFalls get() = falls.any { row -> row.any { it != null } }

    companion object { const val STAGES = 9 }
}

/** The layers of one pose: arms always, hands where a gun is held, and torso and head too in the older art, where they were drawn per pose. */
class PoseLayers(val arms: Anim, val hands: Anim?, val torso: Anim?, val head: Anim?)

/** All the art for one look, found once and with quiet fallbacks. */
class Wardrobe(private val atlas: Atlas, requested: String) {
    val look: String
    val armsFamily: String
    val legsFamily: String
    private val poses = HashMap<String, PoseLayers?>()
    private val gear = HashMap<String, ViewSet>()

    init {
        val c = Outfits.candidates(requested)
        look = c.firstOrNull { atlas.find("torso/$it/up") != null || atlas.findAnim("torso/$it/ready") != null || atlas.find("torso/$it/ready") != null } ?: c.last()
        val fam = Outfits.familyOf(requested)
        armsFamily = (listOf(fam) + c).firstOrNull { atlas.findAnim("arms/$it/ready") != null || atlas.find("arms/$it/ready") != null } ?: "runner"
        val legs = Outfits.legsOf(requested)
        legsFamily = (listOf(legs) + c).firstOrNull { atlas.findAnim("legs/$it/walk") != null || atlas.find("legs/$it/walk") != null } ?: "runner"
    }

    /** Standing torso, head and the painted bar, in the newer art where they are single pictures. */
    val torso = ViewSet(atlas, "torso/$look")
    val head = ViewSet(atlas, "head/$look")
    val over = ViewSet(atlas, "over/$requested")
    /** The head under a helmet, which may differ from [head] (a cap, a hood). */
    val bare = ViewSet(atlas, "head/${Outfits.bareOf(requested)}")
    val size = Outfits.sizeOf(requested)
    /** The Lockkeeper's lantern: x and y in tiles from the torso picture's pivot. */
    val lamp: FloatArray? = torso.up?.anchor("lamp")
    /** True when arms carry the pose and torso and head are rigid, as drawn by people.py. */
    val rigid: Boolean = torso.up != null && atlas.findAnim("torso/$look/ready") == null && atlas.find("torso/$look/ready") == null

    val legs = LegsSet(atlas, legsFamily)
    /** Death: the newer art is layers with nine stages, the older one a picture per fall. */
    val layeredDeath: Boolean = torso.hasFalls && atlas.findAnim("arms/$armsFamily/back") != null
    val bodies by lazy { Array(DeathFall.values().size) { f ->
        val fall = DeathFall.values()[f].name.lowercase()
        val own = "death/${look}_$fall"
        atlas.anim(if (atlas.findAnim(own) != null || atlas.find(own) != null) own else "death/runner_$fall")
    } }
    val deathArms = Array(DeathFall.values().size) { atlas.findAnim("arms/$armsFamily/${DeathFall.values()[it].name.lowercase()}") }
    val deathLegs = Array(DeathFall.values().size) { atlas.findAnim("legs/$legsFamily/${DeathFall.values()[it].name.lowercase()}") }

    /** A family may wear an item its own way (`kit/<family>/<item>`): a rival's packs are square and his helmet is painted, so he never has the player's outline. */
    fun gear(id: String): ViewSet = gear.getOrPut(id) { ViewSet(atlas, "kit/$armsFamily/$id").takeIf { it.any } ?: ViewSet(atlas, "gear/$id") }

    /** Arms (and, in the older art, everything but the legs) for a pose; poses that were not drawn use the nearest one that was. */
    fun pose(name: String): PoseLayers? {
        if (poses.containsKey(name)) return poses[name]
        var n: String? = name
        var found: PoseLayers? = null
        var guard = 0
        while (n != null && found == null && guard++ < 8) {
            found = build(n)
            n = FALLBACK[n]
        }
        poses[name] = found
        return found
    }

    private fun build(n: String): PoseLayers? {
        val arms = atlas.findAnim("arms/$armsFamily/$n") ?: atlas.find("arms/$armsFamily/$n")?.let { atlas.anim("arms/$armsFamily/$n") } ?: return null
        val hands = atlas.findAnim("hands/$armsFamily/$n") ?: atlas.find("hands/$armsFamily/$n")?.let { atlas.anim("hands/$armsFamily/$n") }
        if (!rigid) {
            val t = atlas.findAnim("torso/$look/$n") ?: atlas.find("torso/$look/$n")?.let { atlas.anim("torso/$look/$n") } ?: return null
            val h = atlas.findAnim("head/$look/$n") ?: atlas.find("head/$look/$n")?.let { atlas.anim("head/$look/$n") }
            return PoseLayers(arms, hands, t, h)
        }
        return PoseLayers(arms, hands, null, null)
    }

    companion object {
        /** Where to look when a pose was not drawn. */
        val FALLBACK = mapOf(
            "pistol_ready" to "ready", "pistol_aim" to "aim", "pistol_raise" to "raise", "pistol_sprint" to "pistol_ready", "pistol_hit" to "hit",
            "reload_pistol" to "reload", "reload_shell" to "reload", "raise" to "ready", "sprint" to "ready", "hit" to "ready", "aim" to "ready",
            "empty_sprint" to "empty", "empty" to "ready", "surrender" to "empty", "breathless" to "ready", "bell" to "empty",
        )
    }
}

/** Legs by gait. The standing and crouched stances are single pictures where drawn; where not, the first step of a walk stands in. */
class LegsSet(atlas: Atlas, family: String) {
    val walk: Anim = atlas.anim("legs/$family/walk")
    val sprint: Anim = pick(atlas, "legs/$family/sprint") ?: walk
    val crouch: Anim = atlas.anim("legs/$family/crouch")
    val idle: Anim = pick(atlas, "legs/$family/idle") ?: still(walk)
    val crouchIdle: Anim = pick(atlas, "legs/$family/crouch_idle") ?: still(crouch)

    fun of(kind: Int): Anim = when (kind) { IDLE -> idle; WALK -> walk; SPRINT -> sprint; CROUCH -> crouch; else -> crouchIdle }

    private fun pick(atlas: Atlas, name: String): Anim? = atlas.findAnim(name) ?: atlas.find(name)?.let { atlas.anim(name) }
    private fun still(a: Anim) = Anim(arrayOf(a.frames[0]), 1f, true)

    companion object { const val IDLE = 0; const val WALK = 1; const val SPRINT = 2; const val CROUCH = 3; const val CROUCH_IDLE = 4 }
}
