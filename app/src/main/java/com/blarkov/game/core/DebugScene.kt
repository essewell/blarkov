package com.blarkov.game.core

import kotlin.math.PI
import kotlin.random.Random

/** Screens a debug launch can open. [id] is the text used on the command line. */
enum class SceneName(val id: String) {
    TITLE("title"), HIDEOUT("hideout"), STASH("stash"), TRADERS("traders"), RAID("raid"), LOOT("loot"),
    MAP("map"), DEATH("death"), EXTRACT("extract"), RESULT("result"),
    DEPLOY("deploy"), TASKS("tasks"), SETTINGS("settings"), CHART("chart");

    /** Scenes that play out in a raid world; the rest are menu screens or the results screen. */
    val inRaid get() = this == RAID || this == LOOT || this == DEATH || this == EXTRACT

    companion object { fun byId(id: String): SceneName? = values().firstOrNull { it.id == id } }
}

/**
 * A debug launch from `adb shell am start ... --es scene raid`, see `docs/ARCHITECTURE.md`. It builds a throwaway profile
 * and never reads or writes the player's save. The same seed gives the same raid: loot, bots and weather.
 */
data class DebugScene(
    val scene: SceneName,
    val mood: Mood = Mood.LOW_TIDE,
    val seed: Int = DEFAULT_SEED,
    /** Where to put the player, in tiles; both or neither. */
    val x: Float? = null,
    val y: Float? = null,
    /** Internal render resolution scale for the renderer. */
    val rscale: Float = 1f,
    val god: Boolean = false,
    val auto: Boolean = false,
    val perf: Boolean = false,
    /** Loot scene only: how many of the box's items are already found; the rest are still being searched for. */
    val revealed: Int? = null,
) {
    companion object {
        const val DEFAULT_SEED = 7
        const val MIN_RSCALE = 0.25f
        const val MAX_RSCALE = 2f

        /**
         * Reads intent extras (`scene`, `mood`, `seed`, `x`, `y`, `rscale`, `god`, `auto`, `perf`, `revealed`). Returns null when there is
         * no `scene` extra (a normal launch). Throws [IllegalArgumentException] with a readable message for a bad value, so
         * a typo in a test script is caught instead of silently opening the wrong thing.
         */
        fun parse(extras: Map<String, Any?>): DebugScene? {
            val sceneText = extras["scene"] ?: return null
            val scene = SceneName.byId(sceneText.toString())
                ?: throw IllegalArgumentException("unknown scene '$sceneText'; use one of ${SceneName.values().joinToString { it.id }}")
            val mood = extras["mood"]?.let { m ->
                Mood.byId(m.toString()) ?: throw IllegalArgumentException("unknown mood '$m'; use one of ${Mood.values().joinToString { it.id }}")
            } ?: Mood.LOW_TIDE
            val x = number(extras, "x")?.toFloat()
            val y = number(extras, "y")?.toFloat()
            require((x == null) == (y == null)) { "give both x and y, or neither" }
            val rscale = number(extras, "rscale")?.toFloat() ?: 1f
            require(rscale in MIN_RSCALE..MAX_RSCALE) { "rscale $rscale is outside $MIN_RSCALE..$MAX_RSCALE" }
            val revealed = number(extras, "revealed")?.toInt()
            require(revealed == null || revealed >= 0) { "revealed $revealed is below 0" }
            return DebugScene(
                scene, mood, number(extras, "seed")?.toInt() ?: DEFAULT_SEED, x, y, rscale,
                flag(extras, "god"), flag(extras, "auto"), flag(extras, "perf"), revealed,
            )
        }

        private fun number(extras: Map<String, Any?>, key: String): Number? = when (val v = extras[key]) {
            null -> null
            is Number -> v
            else -> v.toString().toDoubleOrNull() ?: throw IllegalArgumentException("$key '$v' is not a number")
        }

        private fun flag(extras: Map<String, Any?>, key: String): Boolean = when (val v = extras[key]) {
            null -> false
            is Boolean -> v
            else -> when (v.toString().lowercase()) {
                "true" -> true
                "false" -> false
                else -> throw IllegalArgumentException("$key '$v' is not true or false")
            }
        }
    }
}

/** Builds the raid world for a [DebugScene]. Pure: no Android, no save access. */
object DebugSetup {
    /** On the road below the Chandlery forecourt, facing its door. */
    const val START_X = 20.5f
    const val START_Y = 12.5f
    const val CHANDLERY_AREA = "Chandlery"
    /** Waders closer than this to the start make the slice's own Wader unnecessary. */
    private const val WADER_NEAR_TILES = 25f
    /** Where the loot scene stands: beside the Chandlery filing cabinet. */
    private const val LOOT_X = 17.5f
    private const val LOOT_Y = 5.5f
    private const val TOLL_ARCH_ID = "checkpoint"
    private const val DEATH_RANGE = 2.5f

    fun raidWorld(scene: DebugScene, map: GameMap, player: Actor): World {
        require(scene.scene.inRaid) { "${scene.scene.id} is not a raid scene" }
        val rng = Random(scene.seed)
        val w = Spawner.newRaid(map, player, rng)
        w.mood = scene.mood
        w.godMode = scene.god

        val (wantX, wantY) = when {
            scene.x != null && scene.y != null -> scene.x to scene.y
            scene.scene == SceneName.LOOT -> LOOT_X to LOOT_Y
            scene.scene == SceneName.EXTRACT -> map.extracts.first { it.id == TOLL_ARCH_ID }.let { it.cx to it.cy }
            else -> START_X to START_Y
        }
        val (px, py) = if (map.circleFree(wantX, wantY, player.radius)) wantX to wantY else map.nearestWalkable(wantX, wantY)
        player.x = px; player.y = py
        player.aim = -(PI / 2).toFloat()

        val wader = ensureChandleryWader(w, map)
        when (scene.scene) {
            SceneName.LOOT -> openChandleryCabinet(w, scene.revealed)
            SceneName.DEATH -> if (wader != null) {
                wader.x = px + DEATH_RANGE; wader.y = py
                w.kill(player, wader, Part.THORAX, shotAngle = PI.toFloat())
            }
            else -> {}
        }
        if (scene.auto) w.autopilot = Autopilot()
        return w
    }

    /** Makes sure one Wader walks the Chandlery's forecourt, starting at the end of its round farthest from the player. */
    private fun ensureChandleryWader(w: World, map: GameMap): Actor? {
        val near = w.actors.firstOrNull { it.alive && it.faction == Faction.SCAV && dist(it.x, it.y, w.player.x, w.player.y) < WADER_NEAR_TILES }
        if (near != null) return near
        val route = map.scavRoutes.firstOrNull { r -> r.any { map.areaAt(it.first, it.second) == CHANDLERY_AREA } } ?: return null
        val far = route.indices.maxByOrNull { dist(route[it].first, route[it].second, w.player.x, w.player.y) } ?: return null
        return Spawner.spawnScav(w, route.drop(far) + route.take(far))
    }

    /** The loot scene's box: the filing cabinet holds a loaded Harrier and a few small things, fully searched. */
    private fun openChandleryCabinet(w: World, revealed: Int?) {
        val box = w.boxes.firstOrNull { it.kind == ContainerKind.FILE_CABINET && dist(it.x, it.y, LOOT_X, LOOT_Y) < 2f }
            ?: LootBox(w.newId(), ContainerKind.FILE_CABINET, LOOT_X - 1f, LOOT_Y - 1f).also { w.boxes += it }
        box.grid.clear()
        val stacks = listOf(
            ItemStack.loadedWeapon(Catalog.VK74, Catalog.A545_FMJ),
            ItemStack(Catalog.A545_FMJ, 30), ItemStack(Catalog.BANDAGE), ItemStack(Catalog.KEY_STATION),
            ItemStack(Catalog.MONEY, 4_200), ItemStack(Catalog.WATCH),
        )
        for (s in stacks) { s.foundInRaid = true; box.grid.add(s) }
        box.revealed = (revealed ?: box.grid.items.size).coerceAtMost(box.grid.items.size)
        box.searchProgress = 0f
        w.openBox = box
    }
}
