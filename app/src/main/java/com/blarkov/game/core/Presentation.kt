package com.blarkov.game.core

import kotlin.math.PI
import kotlin.random.Random

/** What the ground or wall is made of, for footsteps, impacts and sounds. */
enum class Surface(val id: String) {
    MUD("mud"), GRASS("grass"), GRAVEL("gravel"), CONCRETE("concrete"), TIMBER("timber"), METAL("metal"), SHALLOW_WATER("shallow_water");

    companion object {
        fun ofTile(t: Tile): Surface = when (t) {
            Tile.GRASS, Tile.BUSH -> GRASS
            Tile.DIRT -> MUD
            Tile.GRAVEL -> GRAVEL
            Tile.ROAD, Tile.CONCRETE, Tile.WALL -> CONCRETE
            Tile.WOOD_FLOOR, Tile.BRIDGE, Tile.WALL_WOOD, Tile.TREE, Tile.CRATE, Tile.DOOR, Tile.WINDOW -> TIMBER
            Tile.CONTAINER, Tile.FENCE -> METAL
            Tile.WATER -> SHALLOW_WATER
        }
    }
}

enum class Gait { CREEP, WALK, SPRINT }

/** How loaded someone is, for strap and metal noise in footsteps. */
enum class Load {
    LIGHT, MEDIUM, HEAVY;

    companion object {
        fun ofKg(kg: Float) = when {
            kg >= Tuning.LOAD_FREE_KG -> HEAVY
            kg >= Tuning.LOAD_MEDIUM_KG -> MEDIUM
            else -> LIGHT
        }
    }
}

enum class DoorAction { OPEN, CLOSE, UNLOCK, RATTLE }

enum class ReloadStep { MAG_OUT, MAG_IN, CHARGE, SHELL_IN, PUMP }

/** Which death animation plays: the body falls away from the shot. */
enum class DeathFall {
    BACK, FRONT, SIDE;

    companion object {
        /** [aim] is where the victim faced; [shotAngle] the direction the bullet travelled (null: bled out). */
        fun of(aim: Float, shotAngle: Float?): DeathFall {
            if (shotAngle == null) return SIDE
            val fromFront = World.angleDiff(shotAngle, aim + PI.toFloat())
            return when {
                fromFront < Tuning.FALL_BACK_ARC_RAD -> BACK
                fromFront > Tuning.FALL_FRONT_ARC_RAD -> FRONT
                else -> SIDE
            }
        }
    }
}

/** When in a reload each sound or animation beat happens, as fractions of the whole reload. */
object ReloadPlan {
    private const val MAG_OUT_AT = 0.25f
    private const val MAG_IN_AT = 0.7f
    private const val CHARGE_AT = 0.92f
    private const val FIRST_SHELL_AT = 0.1f
    private const val LAST_SHELL_AT = 0.85f
    private const val PUMP_AT = 0.95f

    fun steps(spec: WeaponSpec, magCountBefore: Int): List<Pair<Float, ReloadStep>> {
        if (spec.pump) {
            val shells = (spec.magSize - magCountBefore).coerceAtLeast(1)
            val gap = (LAST_SHELL_AT - FIRST_SHELL_AT) / shells
            return List(shells) { (FIRST_SHELL_AT + gap * (it + 0.5f)) to ReloadStep.SHELL_IN } + (PUMP_AT to ReloadStep.PUMP)
        }
        val steps = arrayListOf(MAG_OUT_AT to ReloadStep.MAG_OUT, MAG_IN_AT to ReloadStep.MAG_IN)
        if (magCountBefore == 0) steps += CHARGE_AT to ReloadStep.CHARGE
        return steps
    }
}

enum class Weather { HAZE, RAIN, FRET, DUSK, NIGHT }

/** The five raid moods from the art bible. Colours are sRGB; the key light comes from ([keyFromX], [keyFromY]), y south. */
enum class Mood(
    val id: String, val title: String,
    val skyColor: Int, val skyIntensity: Float,
    val keyColor: Int, val keyIntensity: Float, val keyFromX: Float, val keyFromY: Float,
    val weather: Weather, val lampsOn: Boolean, val weight: Float,
) {
    LOW_TIDE("lowtide", "Low Tide", 0x7C8A92, 0.62f, 0xFFE3BC, 0.75f, 0.707f, 0.707f, Weather.HAZE, false, 0.4f),
    EBB_RAIN("rain", "Ebb Rain", 0x6E7F88, 0.58f, 0xB9C6CC, 0.25f, 0f, -1f, Weather.RAIN, false, 0.25f),
    FRET("fret", "Fret", 0x98A3A4, 0.72f, 0x000000, 0f, 0f, 0f, Weather.FRET, false, 0.15f),
    LAST_LIGHT("lastlight", "Last Light", 0x4A5A70, 0.42f, 0xFF9E5E, 0.6f, -1f, 0f, Weather.DUSK, true, 0.15f),
    DEAD_WATER("deadwater", "Dead Water", 0x2C3A4E, 0.34f, 0x8FA6C8, 0.18f, -0.707f, -0.707f, Weather.NIGHT, true, 0.05f);

    companion object {
        fun byId(id: String): Mood? = values().firstOrNull { it.id == id }

        /** The first raid is always Low Tide; later ones are weighted. */
        fun roll(rng: Random, firstRaid: Boolean): Mood {
            if (firstRaid) return LOW_TIDE
            var r = rng.nextFloat() * values().sumOf { it.weight.toDouble() }.toFloat()
            for (m in values()) { r -= m.weight; if (r <= 0f) return m }
            return LOW_TIDE
        }
    }
}

/** Display words from the art bible, section 11. Ids and save text never use these. */
object Words {
    fun marks(n: Int): String = "%,d mk".format(java.util.Locale.ROOT, n)

    /** A trader's price for the shelf: 58,499 and 7,019 read as an error, so big sums go to the nearest 50 and middling ones to 10. Small ones stay exact. */
    fun roundPrice(n: Int): Int = when {
        n < 200 -> n
        n < 1000 -> (n + 5) / 10 * 10
        else -> (n + 25) / 50 * 50
    }

    /** "3 bandages", "60 rounds of 5.45 FMJ", "the Tide book": what a count of [def] is called in a sentence. */
    fun counted(def: ItemDef, n: Int): String = when {
        n <= 1 -> def.name
        def.category == Category.AMMO -> "$n rounds of ${def.name}"
        else -> "$n ${def.name.replaceFirstChar { c -> if (def.name.getOrNull(1)?.isLowerCase() == true) c.lowercaseChar() else c }}${if (def.name.endsWith("s")) "" else "s"}"
    }
    /** Shown on the result screen when the first raid was lost and the gear came back. */
    const val GEAR_RETURNED = "Gravik fished your things out. He won't again."
    /** Said on the deploy screen when a player with no gun and no money is lent a pistol, so there is always a way on. */
    const val CHARITY = "Gravik left a pistol, 24 rounds and a bandage at your door."
}
