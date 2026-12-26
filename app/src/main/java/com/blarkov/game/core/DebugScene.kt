package com.blarkov.game.core

import kotlin.math.PI
import kotlin.random.Random

/** Screens a debug launch can open. [id] is the text used on the command line. */
enum class SceneName(val id: String) {
    TITLE("title"), HIDEOUT("hideout"), STASH("stash"), TRADERS("traders"), RAID("raid"), LOOT("loot"),
    MAP("map"), DEATH("death"), EXTRACT("extract"), RESULT("result"), LINEUP("lineup"), NOTICE("notice"),
    DEPLOY("deploy"), TASKS("tasks"), SETTINGS("settings"), CHART("chart");

    /** Scenes that play out in a raid world; the rest are menu screens or the results screen. */
    val inRaid get() = this == RAID || this == LOOT || this == DEATH || this == EXTRACT || this == LINEUP || this == NOTICE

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
    /** Raid scenes: the Lockkeeper and his two hands walk, as in a raid the radio called. */
    val keeper: Boolean = false,
    /** A whole raid that plays itself, see [Courses]; the other staging extras are ignored. */
    val course: Course? = null,
    /** Loot scene: a dead Runner's things instead of the box. */
    val body: Boolean = false,
    /** Raid scenes: the coach talks, as in the first raid (the lessons are not shown otherwise). */
    val first: Boolean = false,
) {
    companion object {
        const val DEFAULT_SEED = 7
        const val MIN_RSCALE = 0.25f
        const val MAX_RSCALE = 2f

        /**
         * Reads intent extras (`scene`, `mood`, `seed`, `x`, `y`, `rscale`, `god`, `auto`, `perf`, `revealed`, `keeper`, `course`, `body`, `first`). Returns null when there is
         * no `scene` or `course` extra (a normal launch). Throws [IllegalArgumentException] with a readable message for a bad value, so
         * a typo in a test script is caught instead of silently opening the wrong thing.
         */
        fun parse(extras: Map<String, Any?>): DebugScene? {
            val course = extras["course"]?.let { c -> Courses.byId(c.toString()) ?: throw IllegalArgumentException("unknown course '$c'; use one of ${Courses.all.joinToString { it.id }}") }
            val sceneText = extras["scene"] ?: if (course != null) SceneName.RAID.id else return null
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
                flag(extras, "god"), flag(extras, "auto"), flag(extras, "perf"), revealed, flag(extras, "keeper"), course, flag(extras, "body"), flag(extras, "first"),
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
        scene.course?.let { return it.world(map, player) }
        val rng = Random(scene.seed)
        val w = Spawner.newRaid(map, player, rng)
        w.mood = scene.mood
        w.godMode = scene.god
        if (scene.first) w.firstRaid = true
        if (scene.keeper && !w.keeperOut) { w.keeperOut = true; Lockkeeper.spawn(w) }

        val (wantX, wantY) = when {
            scene.x != null && scene.y != null -> scene.x to scene.y
            scene.scene == SceneName.LOOT -> LOOT_X to LOOT_Y
            scene.scene == SceneName.LINEUP || scene.scene == SceneName.NOTICE -> LINEUP_X to LINEUP_Y
            scene.scene == SceneName.EXTRACT -> map.extracts.first { it.id == TOLL_ARCH_ID }.let { it.cx to it.cy }
            else -> START_X to START_Y
        }
        val (px, py) = if (map.circleFree(wantX, wantY, player.radius)) wantX to wantY else map.nearestWalkable(wantX, wantY)
        player.x = px; player.y = py
        player.aim = -(PI / 2).toFloat()

        val wader = ensureChandleryWader(w, map)
        when (scene.scene) {
            SceneName.LOOT -> if (scene.body) {
                val runner = Spawner.spawnPmc(w, px to py)
                w.kill(runner, player, Part.THORAX, shotAngle = 0f)
                w.openBody = runner
            } else openChandleryCabinet(w, scene.revealed)
            SceneName.LINEUP -> lineUp(w, map, px, py)
            SceneName.NOTICE -> notice(w, map, px, py, scene.seed)
            SceneName.DEATH -> if (wader != null) {
                wader.x = px + DEATH_RANGE; wader.y = py
                w.kill(player, wader, Part.THORAX, shotAngle = PI.toFloat())
            }
            else -> {}
        }
        if (scene.auto) w.autopilot = Autopilot()
        return w
    }

    /**
     * Every look, then every gun, then every vest, helmet, rig and pack, standing still in three rows on the road. The player
     * is the "player" look at the left end of the first row. The scene is for judging the art, so nobody here moves or shoots.
     */
    private fun lineUp(w: World, map: GameMap, px: Float, py: Float) {
        w.godMode = true
        w.actors.removeAll { it !== w.player }
        val guns = listOf(Catalog.P9, Catalog.KORD, Catalog.ROOK, Catalog.VK74, Catalog.KESTREL, Catalog.BOAR, Catalog.STRELOK)
        val kits = listOf(
            listOf(Catalog.VEST_SOFT, Catalog.HELM_CAP, Catalog.RIG_CHEST, Catalog.BAG_SLING),
            listOf(Catalog.VEST_POLICE, Catalog.HELM_COMBAT, Catalog.RIG_TAC, Catalog.BAG_DAY),
            listOf(Catalog.VEST_CARRIER, Catalog.HELM_HEAVY, Catalog.RIG_TAC, Catalog.BAG_RAID),
            listOf(Catalog.VEST_HEAVY, Catalog.HELM_COMBAT, Catalog.RIG_CHEST, Catalog.BAG_DAY),
            listOf(Catalog.VEST_SOFT), listOf(Catalog.HELM_COMBAT), listOf(Catalog.RIG_TAC, Catalog.BAG_SLING),
        )
        // Columns 0..7 across; the player stands in column 3 of the middle row, so the camera looks at the middle of it all.
        val x0 = px - LINEUP_STEP * LINEUP_PLAYER_COL
        fun at(col: Int, row: Int) = map.nearestWalkable(x0 + col * LINEUP_STEP, py + (row - 1) * LINEUP_ROW)
        fun put(id: Int, faction: Faction, col: Int, row: Int, gun: ItemDef?, kit: List<ItemDef>, aim: Float, boss: Boolean = false) {
            val p = at(col, row)
            val a = Actor(id, "Lineup $id", faction, p.first, p.second)
            a.isBoss = boss; a.aim = aim; a.moveAngle = aim
            if (gun != null) { a.equipment.equip(ItemStack.loadedWeapon(gun)); a.activeSlot = if (gun.w >= 3) Slot.PRIMARY else Slot.HOLSTER }
            for (d in kit) a.equipment.equip(ItemStack(d))
            w.addActor(a)
        }
        w.player.x = px; w.player.y = py; w.player.aim = 0f
        // The look follows the id: PMC by parity (rival, rival_b), Waders by remainder of three, the Keeper's hands, then the Lockkeeper.
        val looks = listOf(Faction.PMC to 2, Faction.PMC to 1, Faction.SCAV to 3, null, Faction.SCAV to 5, Faction.SCAV to 4, Faction.KEEPER to 7, Faction.KEEPER to 9)
        val loadout = listOf(Catalog.VEST_POLICE, Catalog.RIG_CHEST)
        looks.forEachIndexed { col, l ->
            if (l == null) return@forEachIndexed
            put(LINEUP_ID + l.second, l.first, col, 1, Catalog.VK74, loadout, 0f, boss = col == looks.size - 1)
        }
        guns.forEachIndexed { i, g -> put(LINEUP_ID + 200 + i, Faction.PMC, i, 0, g, emptyList(), PI.toFloat() / 5f * (i % 3 - 1)) }
        kits.forEachIndexed { i, k -> put(LINEUP_ID + 300 + i, Faction.PMC, i, 2, Catalog.KORD, k, -PI.toFloat() / 6f * (i % 3)) }
    }

    /** Someone walks away from the player, turns round and sees him: for judging what being noticed looks like. Three Waders with an odd seed, one Runner with an even one, since Runners fight everybody. */
    private fun notice(w: World, map: GameMap, px: Float, py: Float, seed: Int) {
        w.godMode = true
        w.actors.removeAll { it !== w.player }
        w.player.aim = PI.toFloat()
        for (row in if (seed % 2 != 0) -1..1 else 0..0) {
            val near = map.nearestWalkable(px - NOTICE_NEAR, py + row * NOTICE_ROW); val far = map.nearestWalkable(px - NOTICE_FAR, py + row * NOTICE_ROW)
            val a = if (seed % 2 != 0) Spawner.spawnScav(w, listOf(far, near)) else Spawner.spawnPmc(w, near).also { it.brain = Brain(BrainProfile.PMC, listOf(far, near)) }
            a.x = near.first; a.y = near.second; a.aim = PI.toFloat(); a.moveAngle = a.aim
        }
    }

    private const val NOTICE_NEAR = 4f
    private const val NOTICE_FAR = 9f
    private const val NOTICE_ROW = 2.4f
    private const val LINEUP_ID = 5_000
    /** An open stretch of ground on the east bank, 20 by 10 tiles of nothing. */
    private const val LINEUP_X = 40.5f
    private const val LINEUP_Y = 16.5f
    private const val LINEUP_STEP = 2.4f
    private const val LINEUP_ROW = 3f
    private const val LINEUP_PLAYER_COL = 3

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
