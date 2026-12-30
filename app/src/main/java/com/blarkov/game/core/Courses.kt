package com.blarkov.game.core

import kotlin.random.Random

/**
 * One thing a course asks of the [Autopilot] when no fight, wound or open box is in the way: walk to [at] (if given), then call
 * [act] every tick until it says true. A [free] order lets him search boxes as usual until [act] says true.
 * An order that takes longer than [maxSec] is dropped and counted as failed.
 */
class Order(
    val name: String, val at: ((World) -> Pair<Float, Float>?)? = null, val reach: Float = 1f, val maxSec: Float = 150f, val free: Boolean = false,
    val act: (World, Autopilot) -> Boolean = { _, _ -> true },
)

/**
 * A whole raid that plays itself in a known way: [stage] prepares the world, the autopilot follows [orders] and then leaves as
 * usual. The same course runs in the unit tests and on the phone (`--es course <id>`, tools/play.sh), step for step the same.
 * [ends] is how it must end, [exit] by which way, and [check] says what else went wrong, or null; [verdict] asks all three.
 */
class Course(
    val id: String, val seed: Int, val ends: Set<RaidStatus>, val exit: String? = null, val god: Boolean = true, val first: Boolean = false,
    val forecast: Forecast? = null, val start: Pair<Float, Float>? = null, val stage: (World) -> Unit = {}, val orders: () -> List<Order> = { emptyList() },
    val check: (World) -> String? = { null },
) {
    fun verdict(w: World): String? = when {
        w.status !in ends -> "ended ${w.status}"
        exit != null && w.log.exitId != exit -> "left by ${w.log.exitId}"
        else -> check(w)
    }

    fun world(map: GameMap, player: Actor): World {
        val f = if (first) Forecast.roll(Random(seed), map, 0, false) else forecast ?: Forecast(seed, Mood.LOW_TIDE, emptySet(), keeperOut = false, spawnIndex = 0)
        val w = Spawner.newRaid(map, player, forecast = f)
        start?.let { val p = map.nearestWalkable(it.first, it.second); player.x = p.first; player.y = p.second }
        w.godMode = god
        stage(w)
        w.autopilot = Autopilot(rng = Random(seed), orders = orders())
        return w
    }
}

object Courses {
    private val OUT = setOf(RaidStatus.SURVIVED, RaidStatus.RUN_THROUGH)
    private fun lone(w: World) { w.actors.removeAll { !it.isPlayer } }
    private fun give(w: World, vararg s: ItemStack) = s.forEach { check(w.player.equipment.pickUp(it) == 0) { "no room for ${it.def.id}" } }
    private fun wader(w: World, vararg route: Pair<Float, Float>) = Spawner.spawnScav(w, route.map { near(w, it.first, it.second) })
    private fun exit(w: World, id: String) = w.map.extracts.first { it.id == id }
    private fun near(w: World, x: Float, y: Float) = w.map.nearestWalkable(x, y)

    /** Presses the USE key if it offers what [key] starts with, as a thumb would. */
    private fun use(w: World, key: String): Boolean = (w.nearestInteractable()?.key?.startsWith(key) == true).also { if (it) w.interact() }

    private fun search(n: Int) = Order("search $n boxes", free = true, maxSec = 700f) { _, a -> a.boxesLooted >= n }
    private fun wait(name: String, sec: Float): Order { var since = -1f; return Order(name, maxSec = sec + 5f) { w, _ -> if (since < 0f) since = w.time; w.time - since >= sec } }
    private fun leave(id: String) = Order("leave by $id", at = { w -> exit(w, id).let { it.cx to it.cy } }, maxSec = 200f) { _, _ -> false }
    private fun wheel() = Order("turn the wheel", at = { w -> near(w, w.map.powerSwitch.first, w.map.powerSwitch.second) }) { w, _ -> use(w, "power") }
    private fun body(name: String, pick: (World) -> Actor?) =
        Order(name, at = { w -> pick(w)?.let { it.x to it.y } }, reach = 1.3f) { w, a ->
            val b = pick(w).takeIf { a.bodiesLooted == 0 }
            if (b != null) { w.openBody = b; w.openBox = null }
            b == null
        }

    private fun droppedGun(w: World) = w.boxes.filter { it.kind == ContainerKind.GROUND }.firstNotNullOfOrNull { b -> b.grid.items.firstOrNull { it.stack.def.weapon != null }?.let { b to it.stack } }

    private fun door(w: World) = w.map.doors.values.filter { !it.locked && !it.open }.minByOrNull { dist(w.player.x, w.player.y, it.x + 0.5f, it.y + 0.5f) }

    /** A short walk to one way out. [before] is what has to be done first. */
    private fun byExit(id: String, start: Pair<Float, Float>, before: List<Order> = emptyList(), forecast: Forecast? = null, stage: (World) -> Unit = {}) =
        Course("exit_$id", 31, OUT, id, start = start, forecast = forecast, stage = { lone(it); stage(it) }, orders = { before + leave(id) })

    private fun forecast(seed: Int, vararg open: String, keeper: Boolean = false) = Forecast(seed, Mood.LOW_TIDE, open.toSet(), keeper, 0)

    val all: List<Course> = listOf(
        // The very first raid, as a new player gets it: four Waders, the Coach, nobody immortal.
        Course("first", 3, OUT, god = false, first = true, orders = { listOf(search(3)) }),
        // Everything a pair of thumbs can do in one raid.
        Course(
            "long", 12, OUT,
            stage = { w -> give(w, ItemStack(Catalog.FLASK), ItemStack(Catalog.A545_FMJ, 60), ItemStack(Catalog.A545_FMJ, 60)); w.player.stamina = 20f; w.player.health.damage(Part.LLEG, 30f); w.player.health.bleeding = true },
            orders = {
                listOf(
                    Order("drink") { w, _ -> val f = w.player.equipment.allStacks().firstOrNull { it.def === Catalog.FLASK }; if (f != null && !w.player.healing) w.useItem(f); f == null },
                    search(2),
                    Order("open a door", at = { w -> door(w)?.let { near(w, it.x + 0.5f, it.y + 0.5f) } }, reach = 1.2f) { w, _ -> use(w, "door:") },
                    Order("crouch") { w, _ -> w.player.crouch = true; true },
                    Order("creep to a box", at = { w -> w.boxes.filter { !it.fullySearched }.minByOrNull { dist(w.player.x, w.player.y, it.x, it.y) }?.let { near(w, it.x, it.y) } }) { w, _ -> w.player.crouch = false; true },
                    Order("swap to the pistol") { w, _ -> w.swapWeapon(w.player); w.player.activeSlot == Slot.HOLSTER },
                    wait("hold the pistol", 2f),
                    Order("swap back") { w, _ -> w.swapWeapon(w.player); w.player.activeSlot == Slot.PRIMARY },
                    Order("reload") { w, _ -> w.player.weapon?.let { it.magCount -= 5 }; w.startReload(w.player) },
                    Order("drop the rounds") { w, _ -> w.player.equipment.allStacks().firstOrNull { it.def === Catalog.A9_FMJ }?.let { w.putFromPlayer(it) } ?: false },
                    search(9),
                )
            },
            check = { w -> if (w.log.searchedByArea.values.sum() < 6) "only ${w.log.searchedByArea} searched" else null },
        ),
        // Three Waders on one round, met on the road, by someone who can die.
        Course(
            "fight", 5, OUT, god = false, start = 20.5f to 14f,
            stage = { w ->
                lone(w)
                give(w, ItemStack(Catalog.MEDKIT), ItemStack(Catalog.BANDAGE), ItemStack(Catalog.A545_FMJ, 60))
                repeat(3) { wader(w, 26f + it to 11f, 20f to 11f, 28f to 11f) }
            },
            orders = { listOf(Order("fight", maxSec = 90f) { w, _ -> w.log.kills.size >= 2 }, body("search the dead") { w -> w.actors.firstOrNull { !it.alive } }) },
            check = { w -> if (w.log.kills.size < 2) "only ${w.log.kills.size} fell" else null },
        ),
        // A Wader alone and badly hurt drops his gun and walks off; he must be left alone and be gone in the end. The gun comes home as a find.
        Course(
            "surrender", 2, OUT, start = 20.5f to 14f,
            stage = { w -> lone(w); hurt(wader(w, 20f to 11f, 24f to 11f)) },
            orders = {
                listOf(
                    Order("make him give up", maxSec = 60f) { w, _ -> w.actors.any { it.surrendered } },
                    Order("let him go", maxSec = Tuning.GIVE_UP_LEAVE_SEC + 10f) { w, _ -> w.actors.none { it.surrendered } },
                    Order("take his gun", at = { w -> droppedGun(w)?.let { (b, _) -> b.x to b.y } }, reach = 1.2f) { w, _ ->
                        droppedGun(w)?.let { (b, gun) -> w.openBox = b; w.takeFromOpen(gun); w.closeLoot() }
                        droppedGun(w) == null
                    },
                    leave("checkpoint"),
                )
            },
            check = { w ->
                when {
                    w.log.kills.isNotEmpty() || w.log.goodwillLost -> "he was shot"
                    w.player.equipment.allStacks().none { it.def.weapon != null && it.foundInRaid } -> "his gun did not come home"
                    else -> null
                }
            },
        ),
        // The Lockkeeper to the end: bell, retreat, sluice and dark, then his key and the strongroom.
        Course(
            "keeper", 10, OUT, exit = "railgate", start = 88f to 57f, forecast = forecast(10, keeper = true),
            stage = { w ->
                w.actors.removeAll { !it.isPlayer && it.faction != Faction.KEEPER }
                give(w, ItemStack(Catalog.A545_AP, 60), ItemStack(Catalog.A545_AP, 60), ItemStack(Catalog.A545_AP, 60))
            },
            orders = {
                listOf(
                    Order("find him", at = { w -> w.actors.firstOrNull { it.isBoss && it.alive }?.let { it.x to it.y } }, reach = 3f, maxSec = 500f) { w, _ -> w.actors.none { it.isBoss && it.alive } },
                    body("search him") { w -> w.actors.firstOrNull { it.isBoss && !it.alive } },
                    Order("open the strongroom", at = { w -> w.map.doors.values.firstOrNull { it.lockId == "lock" && it.locked }?.let { beside(w, it) } }, reach = 0.2f) { w, _ ->
                        w.map.doors.values.none { it.lockId == "lock" && it.locked } || use(w, "door:")
                    },
                    wheel(), leave("railgate"),
                )
            },
            check = { w ->
                when {
                    w.log.kills.none { it.name == Lockkeeper.NAME } -> "he lives"
                    w.blackoutUntil < 0f -> "the sluice never opened"
                    w.map.doors.values.any { it.lockId == "lock" && it.locked } -> "the strongroom is shut"
                    else -> null
                }
            },
        ),
        // Unarmed on the road with a patrol coming.
        Course(
            "death", 5, setOf(RaidStatus.KIA), god = false, start = 20.5f to 14f,
            stage = { w -> lone(w); w.player.equipment.slots.remove(Slot.PRIMARY); w.player.equipment.slots.remove(Slot.HOLSTER); w.player.health = Health(0.5f)
                repeat(3) { wader(w, 24f + it to 11f, 20f to 11f) } },
            orders = { listOf(wait("stand there", 200f)) },
        ),
        byExit("checkpoint", 14f to 62f),
        byExit("crane", 101f to 16f),
        byExit("culvert", 42f to 16f, forecast = forecast(31, "culvert")),
        byExit("railgate", 92f to 62f, listOf(
            Order("try the shut gate", at = { w -> exit(w, "railgate").let { it.cx to it.cy } }) { _, _ -> true }, wait("nothing happens", 9f), wheel(),
        )),
        byExit("boat", 46f to 66f, listOf(
            Order("walk to the punt", at = { w -> exit(w, "boat").let { it.cx to it.cy } }) { _, _ -> true }, wait("he wants paying", 9f), Order("pay") { w, _ -> use(w, "pay:") },
        )) { w -> give(w, ItemStack(Catalog.MONEY, 9_000)) },
        // The drain is shut today: standing in it does nothing, and he has to find another way.
        Course(
            "exit_shut", 31, OUT, start = 42f to 16f, forecast = forecast(31), stage = ::lone,
            orders = { listOf(Order("try the shut drain", at = { w -> exit(w, "culvert").let { it.cx to it.cy } }) { _, _ -> true }, wait("nothing happens", 9f), leave("checkpoint")) },
            check = { w -> if (w.log.exitId == "culvert") "a shut exit let him out" else null },
        ),
        // The tide comes in while he stands there.
        Course("timeout", 31, setOf(RaidStatus.MIA), stage = { w -> lone(w); w.raidLength = 40f }, orders = { listOf(wait("wait for the tide", 100f)) }),
    )

    fun byId(id: String): Course? = all.firstOrNull { it.id == id }

    /** Everything but head and chest is nearly gone, so the next hit makes up his mind and seldom kills him. */
    private fun hurt(a: Actor) { for (p in Part.values()) if (!p.isVital) a.health.hp[p.ordinal] *= 0.08f }

    /** The free tile next to a shut door. */
    private fun beside(w: World, d: Door): Pair<Float, Float>? {
        val here = w.player.x.toInt() to w.player.y.toInt()
        return listOf(0 to 1, 0 to -1, 1 to 0, -1 to 0).map { (dx, dy) -> d.x + dx to d.y + dy }
            .firstOrNull { it == here || w.map.walkable(it.first, it.second) && w.map.findPath(here.first, here.second, it.first, it.second).isNotEmpty() }
            ?.let { it.first + 0.5f to it.second + 0.5f }
    }
}
