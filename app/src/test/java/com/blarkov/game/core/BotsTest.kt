package com.blarkov.game.core

import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal const val DT = 1f / 60f

/** A flat arena with a hardy, unarmed-looking player who never moves unless a test moves him. */
/** [aspect] is the player's screen: wide by default, so the tests of what bots do keep their distances; the ones about the screen itself say their own. */
internal class Arena(val map: GameMap = GameMap(60, 30), seed: Int = 1, aspect: Float = 3f) {
    val w = World(map, Random(seed)).also { it.viewAspect = aspect }
    val player = Actor(0, "You", Faction.PLAYER, 40.5f, 15.5f).also {
        it.health = Health(60f)
        Spawner.starterKit().forEach { s -> it.equipment.pickUp(s) }
        it.activeSlot = Slot.PRIMARY
    }
    private var nextId = 100

    init { w.player = player; w.addActor(player); w.rollExtracts() }

    fun bot(profile: BrainProfile, x: Float, y: Float, faction: Faction = if (profile == BrainProfile.PMC) Faction.PMC else Faction.SCAV,
            gun: ItemDef = Catalog.ROOK, route: List<Pair<Float, Float>> = listOf(x to y)): Actor {
        val a = Actor(nextId++, "Bot$nextId", faction, x, y)
        a.health = Health(if (profile == BrainProfile.PMC) 1.2f else 0.85f)
        val wep = ItemStack.loadedWeapon(gun)
        a.equipment.equip(wep)
        a.equipment.pickUp(ItemStack(wep.magAmmo!!, gun.weapon!!.magSize * 3))
        a.activeSlot = if (a.equipment[Slot.PRIMARY] != null) Slot.PRIMARY else Slot.HOLSTER
        a.aim = atan2(player.y - y, player.x - x)
        a.brain = Brain(profile, route)
        w.addActor(a)
        return a
    }

    private var aimed = false
    /** Bots start facing the player wherever the test then put him. */
    private fun aimAll() { if (aimed) return; aimed = true; for (b in w.actors) if (b.brain != null) b.aim = atan2(player.y - b.y, player.x - b.x) }

    fun run(sec: Float, each: (World) -> Unit = {}) { aimAll(); repeat((sec * 60).toInt()) { w.update(DT); each(w) } }

    fun runUntil(maxSec: Float, done: () -> Boolean): Boolean {
        aimAll()
        repeat((maxSec * 60).toInt()) { w.update(DT); if (done()) return true }
        return false
    }

    fun wall(x0: Int, y0: Int, x1: Int, y1: Int, t: Tile = Tile.WALL) { for (y in y0..y1) for (x in x0..x1) map[x, y] = t }
    val shots get() = w.fx.filterIsInstance<Fx.Shot>()
    fun shotsBy(a: Actor) = shots.filter { it.shooterId == a.id }
}

private val Actor.stanceName get() = brain!!.debugState().split(' ')[1]
private val Actor.modeName get() = brain!!.debugState().split(' ')[0]

class BotTellTest {
    private fun firstShotAt(profile: BrainProfile, seed: Int): Float {
        val a = Arena(seed = seed)
        val b = a.bot(profile, 28.5f, 15.5f)
        var t = -1f
        a.runUntil(5f) { if (a.shotsBy(b).isNotEmpty()) { t = a.w.time; true } else false }
        return t
    }

    @Test fun waderBarksAndRaisesBeforeFirstShot() {
        val a = Arena()
        val b = a.bot(BrainProfile.SCAV, 28.5f, 15.5f)
        var barkAt = -1f; var shotAt = -1f; var raiseAtBark = 2f
        a.run(4f) { w ->
            if (barkAt < 0 && w.fx.any { it is Fx.Bark && it.actorId == b.id && it.kind == BarkKind.SPOTTED }) { barkAt = w.time; raiseAtBark = b.raise }
            if (shotAt < 0 && a.shotsBy(b).isNotEmpty()) shotAt = w.time
        }
        assertTrue("barked", barkAt > 0)
        assertTrue("shot", shotAt > 0)
        assertTrue("bark before shot", barkAt < shotAt)
        assertTrue("weapon not yet up at the bark", raiseAtBark < 0.5f)
        assertTrue("shot ${shotAt - barkAt}s after the bark", shotAt - barkAt >= 0.65f)
    }

    @Test fun waderTellIsSlowerThanRunnerTell() {
        val wader = (1..6).map { firstShotAt(BrainProfile.SCAV, it) }
        val runner = (1..6).map { firstShotAt(BrainProfile.PMC, it) }
        assertTrue("every wader tell is over 0.7 s: $wader", wader.all { it >= 0.7f })
        assertTrue("every runner tell is over 0.4 s: $runner", runner.all { it >= 0.4f })
        assertTrue("runners are quicker on average: $wader vs $runner", wader.average() > runner.average())
        assertTrue("and no tell is endless: $wader", wader.all { it < 3f })
    }

    @Test fun lockkeeperTellIsAtLeastNineTenthsOfASecond() {
        val w = bossWorld()
        val boss = Lockkeeper.spawn(w)
        val spot = requireNotNull(visibleSpot(w, boss, 8f))
        w.player.x = spot.first; w.player.y = spot.second
        boss.aim = atan2(spot.second - boss.y, spot.first - boss.x)
        var bell = -1f; var shot = -1f
        repeat(300) {
            w.update(DT)
            if (bell < 0 && w.fx.any { it is Fx.Bell }) bell = w.time
            if (shot < 0 && w.fx.any { it is Fx.Shot && it.shooterId == boss.id }) shot = w.time
        }
        assertTrue("rang", bell > 0)
        assertTrue("fired", shot > 0)
        assertTrue("he stood silent for the bell: bell $bell shot $shot", shot - bell >= Tuning.BELL_PAUSE_SEC - 0.05f)
    }

    @Test fun firstBurstGoesWideAndSettles() {
        val first = ArrayList<Float>(); val late = ArrayList<Float>()
        for (seed in 1..12) {
            val a = Arena(seed = seed)
            val b = a.bot(BrainProfile.SCAV, 30.5f, 15.5f, gun = Catalog.KORD)
            val seen = HashSet<Bullet>()
            var n = 0
            a.run(9f) { w ->
                for (bl in w.bullets) if (bl.owner === b && seen.add(bl)) {
                    n++
                    val err = abs(angDiff(atan2(bl.vy, bl.vx), atan2(a.player.y - b.y, a.player.x - b.x)))
                    if (n == 1) first += err else if (w.time > 6f) late += err
                }
            }
        }
        assertTrue("shots were fired", first.size >= 10 && late.size >= 10)
        assertTrue("first ${first.average()} late ${late.average()}", first.average() > late.average() * 1.15)
    }
}

private fun bossWorld(): World {
    val a = Arena(Brackwater.build())
    return a.w
}

private fun angDiff(a: Float, b: Float): Float {
    var d = (a - b) % (2 * Math.PI.toFloat())
    if (d > Math.PI) d -= 2 * Math.PI.toFloat()
    if (d < -Math.PI) d += 2 * Math.PI.toFloat()
    return d
}

/** The farthest open walkable tile (no more than [dist] tiles) with a clear line to [from]. */
internal fun visibleSpot(w: World, from: Actor, dist: Float): Pair<Float, Float>? {
    var best: Pair<Float, Float>? = null; var bestD = 0f
    var a = 0.0
    while (a < 6.28) {
        var d = dist
        while (d > 3f) {
            val x = from.x + (Math.cos(a) * d).toFloat(); val y = from.y + (Math.sin(a) * d).toFloat()
            if (d > bestD && w.map.walkable(x.toInt(), y.toInt()) && w.map[x.toInt(), y.toInt()] != Tile.DOOR && w.map.hasLos(from.x, from.y, x, y)) { best = x to y; bestD = d; break }
            d -= 1f
        }
        a += 0.3
    }
    return best
}

class BotCoverTest {
    /** A pillar at x=24, y 14..17 between a bot at (22.5, 19.5) and the player east (14.7 tiles, on the bot's screen): tiles at x=23 behind it are cover. */
    private fun arena(profile: BrainProfile = BrainProfile.PMC): Pair<Arena, Actor> {
        val a = Arena()
        a.player.x = 37.2f   // on his screen (a wide one): a bot off it holds its fire
        a.player.aim = PI.toFloat()
        a.wall(24, 14, 24, 17)
        val b = a.bot(profile, 22.5f, 19.5f, gun = Catalog.KORD)
        b.equipment[Slot.PRIMARY]!!.magCount = 2
        return a to b
    }

    private fun behindPillar(b: Actor) = b.x < 24f && b.y in 13.9f..18.2f

    @Test fun botWithNoMagazineLeftHidesAndReloadsBehindCover() {
        val (a, b) = arena()
        var hidden = false; var reloadedAtCover = false; var peeked = false
        a.run(14f) { _ ->
            if (b.stanceName == "HIDE") hidden = true
            if (b.stanceName == "PEEK") peeked = true
            if (b.reloading && behindPillar(b)) reloadedAtCover = true
        }
        assertTrue("hid", hidden)
        assertTrue("reloaded behind the pillar", reloadedAtCover)
        assertTrue("then leaned out", peeked)
    }

    @Test fun goesBackBehindCoverAfterLeaningOut() {
        val (a, b) = arena()
        var returns = 0; var before = ""
        a.run(20f) {
            if (b.stanceName == "HIDE" && before == "TO_COVER") { returns++; assertTrue("hides at ${b.x},${b.y}", behindPillar(b)) }
            assertFalse("sat down where he had leaned out", b.stanceName == "HIDE" && before == "PEEK")
            before = b.stanceName
        }
        assertTrue("he went back ($returns)", returns >= 2)
    }

    @Test fun leansOutToFireAndNotFromTheCoverTile() {
        val (a, b) = arena()
        var shotsWhilePeeking = 0; var shotsWhileHiding = 0
        var last = 0; var sincePeek = 99
        a.run(20f) { _ ->
            val n = a.shotsBy(b).size
            if (b.stanceName == "PEEK") sincePeek = 0 else sincePeek++
            // A round already on its way as he ducks back (one tick) is not firing from cover.
            if (n > last) { if (b.stanceName == "PEEK") shotsWhilePeeking += n - last; if (b.stanceName == "HIDE" && sincePeek > 3) shotsWhileHiding += n - last }
            last = n
        }
        assertTrue("fired while leaning out ($shotsWhilePeeking)", shotsWhilePeeking > 0)
        assertEquals("never fired from deep cover", 0, shotsWhileHiding)
    }

    @Test fun noCoverNearbyBotKeepsFightingInTheOpen() {
        val a = Arena()
        val b = a.bot(BrainProfile.PMC, 22.5f, 15.5f, gun = Catalog.KORD)
        b.equipment[Slot.PRIMARY]!!.magCount = 2
        var worstCoverEvalsLeft = Int.MAX_VALUE
        a.run(8f) { w -> worstCoverEvalsLeft = minOf(worstCoverEvalsLeft, w.ai.coverEvals) }
        assertTrue("alive and fighting", b.alive && b.modeName == "COMBAT")
        assertNull(b.brain!!.coverIdx)
        assertTrue("it searched ($worstCoverEvalsLeft left at the busiest tick)", worstCoverEvalsLeft < Tuning.AI_COVER_EVALS_PER_TICK)
        assertTrue("and never spent more than the budget", worstCoverEvalsLeft >= 0)
        assertTrue("it still reloaded", (b.weapon?.magCount ?: 0) > 2 || b.reloading)
    }

    @Test fun twoBotsNeverShareACoverTile() {
        val a = Arena()
        a.wall(24, 14, 24, 17)
        val b1 = a.bot(BrainProfile.PMC, 22.5f, 19.5f, gun = Catalog.KORD)
        val b2 = a.bot(BrainProfile.PMC, 22.5f, 20.5f, gun = Catalog.KORD)
        listOf(b1, b2).forEach { it.equipment[Slot.PRIMARY]!!.magCount = 2 }
        var both = false
        a.run(8f) { _ ->
            val i1 = b1.brain!!.coverIdx; val i2 = b2.brain!!.coverIdx
            if (i1 != null && i2 != null) { both = true; assertNotEquals("same tile claimed", i1, i2) }
        }
        assertTrue("both found cover", both)
    }

    @Test fun deadBotFreesItsCoverTile() {
        val (a, b) = arena()
        assertTrue(a.runUntil(8f) { b.brain!!.coverIdx != null })
        val idx = b.brain!!.coverIdx!!
        val other = a.bot(BrainProfile.PMC, 10.5f, 25.5f)
        assertFalse("claimed while alive", a.w.cover.isFreeFor(idx, other))
        a.w.kill(b, a.player, Part.HEAD)
        assertTrue(a.w.cover.isFreeFor(idx, other))
    }
}

class BotSquadTest {
    @Test fun twoBotsOnOneTargetAndTheHigherIdGoesRoundTheSide() {
        val a = Arena()
        val b1 = a.bot(BrainProfile.SCAV, 25.5f, 12.5f)
        val b2 = a.bot(BrainProfile.SCAV, 25.5f, 18.5f)
        a.player.x = 12.5f
        val startBearing = atan2(b2.y - a.player.y, b2.x - a.player.x)
        var maxTurn = 0f; var lowFlanked = false; var highFlanked = false
        a.run(10f) { _ ->
            if (b1.stanceName == "FLANK") lowFlanked = true
            if (b2.stanceName == "FLANK") highFlanked = true
            maxTurn = maxOf(maxTurn, abs(angDiff(atan2(b2.y - a.player.y, b2.x - a.player.x), startBearing)))
        }
        assertFalse("the lower id holds", lowFlanked)
        assertTrue("the higher id flanks", highFlanked)
        assertTrue("and goes well round: $maxTurn", maxTurn > 0.5f)
    }

    @Test fun aLoneBotNeverFlanks() {
        val a = Arena()
        val b = a.bot(BrainProfile.SCAV, 25.5f, 12.5f)
        a.player.x = 12.5f
        var flanked = false
        a.run(8f) { _ -> if (b.stanceName == "FLANK") flanked = true }
        assertFalse(flanked)
    }

    @Test fun anchorFiresOnTheLastSeenSpotWhileTheFlankerMoves() {
        val a = Arena()
        val anchor = a.bot(BrainProfile.SCAV, 25.5f, 12.5f, gun = Catalog.KORD)
        val flanker = a.bot(BrainProfile.SCAV, 25.5f, 18.5f, gun = Catalog.KORD)
        a.player.x = 12.5f
        // Let them find him and set off, then hide him behind a wall: the anchor shoots at where he was.
        assertTrue(a.runUntil(6f) { flanker.stanceName == "FLANK" })
        a.wall(16, 5, 16, 25)
        val before = a.shotsBy(anchor).size
        a.run(4f)
        assertTrue("covering fire after losing sight: ${a.shotsBy(anchor).size - before}", a.shotsBy(anchor).size > before)
    }
}

class BotFightTest {
    @Test fun losingTheTargetSendsTheBotToSearchWhereItWasLast() {
        val a = Arena(GameMap(90, 30))
        val b = a.bot(BrainProfile.SCAV, 20.5f, 15.5f)
        a.player.x = 30.5f
        a.run(3f)
        assertEquals("COMBAT", b.modeName)
        val seenAt = a.player.x
        a.player.x = 85.5f
        var searched = false; var closestToLastSeen = 99f
        a.run(30f) { _ ->
            if (b.modeName == "SEARCH") searched = true
            closestToLastSeen = minOf(closestToLastSeen, abs(b.x - seenAt))
        }
        assertTrue("searched", searched)
        assertTrue("walked to where he lost him ($closestToLastSeen)", closestToLastSeen < 4f)
    }

    @Test fun badlyHurtWaderWithFriendsRunsAway() {
        val a = Arena()
        val b = a.bot(BrainProfile.SCAV, 25.5f, 15.5f)
        a.bot(BrainProfile.SCAV, 24.5f, 12.5f)
        a.player.x = 17.5f
        a.run(1.5f)
        for (i in b.health.hp.indices) b.health.hp[i] = b.health.max[i] * 0.3f
        b.lastDamageTime = a.w.time
        val before = abs(b.x - a.player.x)
        a.run(4f)
        assertEquals("not surrendering with a friend near", false, b.surrendered)
        assertTrue("runs: $before to ${abs(b.x - a.player.x)}", abs(b.x - a.player.x) > before + 3f || b.alive.not())
    }

    @Test fun targetDyingMidBurstEndsTheFightAtOnce() {
        val a = Arena()
        val b = a.bot(BrainProfile.SCAV, 30.5f, 15.5f, gun = Catalog.KORD)
        val victim = a.bot(BrainProfile.PMC, 25.5f, 15.5f, gun = Catalog.KORD)
        victim.brain = null
        victim.health = Health(30f)
        a.player.x = 58.5f; a.run(0f); b.aim = Math.PI.toFloat()
        assertTrue("it fought", a.runUntil(6f) { a.shotsBy(b).size >= 2 })
        a.w.kill(victim, null, Part.HEAD)
        val at = a.shotsBy(b).size
        a.run(2f)
        assertTrue("at most the shot already on the way: ${a.shotsBy(b).size - at}", a.shotsBy(b).size - at <= 1)
        assertNotEquals("COMBAT", b.modeName)
    }

    @Test fun noOneStepsOnTheTrigger() {
        // An actor with no weapon at all must not crash the brain.
        val a = Arena()
        val b = a.bot(BrainProfile.SCAV, 30.5f, 15.5f)
        b.equipment.slots.clear()
        a.player.x = 36.5f
        a.run(5f)
        assertTrue(b.alive)
    }
}

class BotSurrenderTest {
    private fun lone(seed: Int, profile: BrainProfile = BrainProfile.SCAV): Pair<Arena, Actor> {
        val a = Arena(seed = seed)
        val b = a.bot(profile, 25.5f, 15.5f)
        a.player.x = 17.5f
        a.run(1.5f)
        for (i in b.health.hp.indices) b.health.hp[i] = b.health.max[i] * 0.2f
        b.lastDamageTime = a.w.time
        return a to b
    }

    @Test fun someAloneBadlyHurtWadersGiveUpAndSomeFightOn() {
        val gave = (1..30).count { seed -> val (a, b) = lone(seed); a.run(2f); b.surrendered }
        assertTrue("some give up ($gave of 30)", gave in 8..28)
    }

    @Test fun aSurrenderedWaderDropsTheGunAndWalksAwayThenLeaves() {
        val (a, b) = (1..30).map { lone(it) }.first { (ar, bo) -> ar.run(2f); bo.surrendered }
        assertNull(b.weapon)
        assertTrue(a.w.fx.any { it is Fx.GiveUp && it.actorId == b.id })
        assertTrue(a.w.fx.any { it is Fx.Bark && it.kind == BarkKind.GIVE_UP })
        assertTrue("a gun lies on the ground", a.w.boxes.any { it.kind == ContainerKind.GROUND && it.grid.items.any { s -> s.stack.def.weapon != null } })
        val d0 = abs(b.x - a.player.x)
        a.run(Tuning.GIVE_UP_LEAVE_SEC + 3f)
        assertFalse("out of the raid", b in a.w.actors)
        assertTrue(d0 > 0)
    }

    @Test fun shootingASurrenderedWaderCostsMirasGoodwill() {
        val (a, b) = (1..30).map { lone(it) }.first { (ar, bo) -> ar.run(2f); bo.surrendered }
        assertFalse(a.w.log.goodwillLost)
        a.w.kill(b, a.player, Part.HEAD)
        assertTrue(a.w.log.goodwillLost)
    }

    @Test fun killingAWaderWhoFightsOnIsNoCrime() {
        val (a, b) = (1..30).map { lone(it) }.first { (ar, bo) -> ar.run(2f); !bo.surrendered }
        a.w.kill(b, a.player, Part.HEAD)
        assertFalse(a.w.log.goodwillLost)
    }

    @Test fun runnersNeverGiveUp() {
        for (seed in 1..20) { val (a, b) = lone(seed, BrainProfile.PMC); a.run(2f); assertFalse(b.surrendered) }
    }

    @Test fun lostGoodwillMeansNothingFromMiraForThatRaid() {
        val p = Profile.fresh()
        p.taskLog.states["t_hostel"] = TaskState("t_hostel", TaskStatus.ACTIVE, IntArray(1))
        fun raid(lost: Boolean) = RaidLog().also {
            it.areasVisited += listOf("Seamen's Hostel, north house", "Seamen's Hostel, south house"); it.goodwillLost = lost
        }
        p.applyRaid(Equipment(), RaidStatus.SURVIVED, 0, raid(true))
        assertFalse("Mira gives nothing after the Wader", Tasks.isMet(p, Tasks.get("t_hostel")!!))
        p.applyRaid(Equipment(), RaidStatus.SURVIVED, 0, raid(false))
        assertTrue(Tasks.isMet(p, Tasks.get("t_hostel")!!))
    }
}

class BotForageTest {
    @Test fun aWaderPicksUpABetterGunLyingNearby() {
        val a = Arena()
        val b = a.bot(BrainProfile.SCAV, 20.5f, 15.5f, gun = Catalog.P9, route = emptyList())
        a.player.x = 58.5f; a.player.y = 2.5f
        a.w.dropOnGround(24.5f, 15.5f, ItemStack.loadedWeapon(Catalog.VK74))
        assertTrue("took it", a.runUntil(20f) { b.equipment[Slot.PRIMARY]?.def == Catalog.VK74 })
        assertTrue("left the ground empty of it", a.w.boxes.none { it.grid.items.any { s -> s.stack.def == Catalog.VK74 } })
    }

    @Test fun aWaderLeavesAGunItCannotFeed() {
        val a = Arena()
        val b = a.bot(BrainProfile.SCAV, 20.5f, 15.5f, gun = Catalog.P9, route = emptyList())
        a.player.x = 58.5f; a.player.y = 2.5f
        a.w.dropOnGround(24.5f, 15.5f, ItemStack(Catalog.VK74)) // empty magazine and no 5.45 in his pockets
        a.run(10f)
        assertNull(b.equipment[Slot.PRIMARY])
    }

    @Test fun aRunnerWithAFullBagLeavesByAnExit() {
        val map = GameMap(60, 30)
        map.extracts += ExtractDef("test_exit", "Test", 54f, 12f, 4f, 4f, ExtractKind.ALWAYS)
        val a = Arena(map)
        a.player.x = 2.5f; a.player.y = 2.5f
        val b = a.bot(BrainProfile.PMC, 40.5f, 25.5f, route = emptyList())
        b.equipment.equip(ItemStack(Catalog.BAG_SLING))
        repeat(60) { if (!Forager.bagFull(b)) b.equipment.pickUp(ItemStack(Catalog.TIDEBOOK)) }
        assertTrue("bag is full", Forager.bagFull(b))
        a.w.time = Tuning_RUNNER_START + 1f
        val gone = a.runUntil(70f) { b !in a.w.actors || !b.alive }
        assertTrue("left", gone && b !in a.w.actors)
    }

    @Test fun aRunnerEmptyHandedGoesLooting() {
        val a = Arena()
        a.player.x = 2.5f; a.player.y = 2.5f
        val box = LootBox(500, ContainerKind.CRATE, 30.5f, 15.5f).also { it.grid.add(ItemStack(Catalog.MEDKIT)) }
        a.w.boxes += box
        val b = a.bot(BrainProfile.PMC, 40.5f, 25.5f, route = emptyList())
        b.equipment.equip(ItemStack(Catalog.BAG_SLING))
        a.w.time = Tuning_RUNNER_START + 1f
        assertTrue("emptied the box", a.runUntil(60f) { box.grid.items.isEmpty() })
        assertTrue(b.equipment.allStacks().any { it.def == Catalog.MEDKIT })
    }

    @Test fun aLockedDoorDoesNotTrapABot() {
        val map = GameMap(60, 30)
        for (y in 10..20) for (x in 20..30) map[x, y] = Tile.WALL
        for (y in 11..19) for (x in 21..29) map[x, y] = Tile.WOOD_FLOOR
        map[20, 15] = Tile.DOOR
        map.doors[15 * map.w + 20] = Door(20, 15, "lock")
        val a = Arena(map)
        a.player.x = 2.5f; a.player.y = 2.5f
        val b = a.bot(BrainProfile.SCAV, 40.5f, 15.5f, route = listOf(25.5f to 15.5f, 40.5f to 5.5f, 50.5f to 5.5f))
        a.run(40f)
        assertTrue("walked on to the open points", b.x > 38f || b.y < 12f)
        assertFalse("never got through", b.x in 21f..29f)
    }
}

class BotBudgetTest {
    @Test fun sixteenBotsFitInTheFrame() {
        val map = Brackwater.build()
        val p = Actor(0, "You", Faction.PLAYER, 37.5f, 20.5f).also { it.health = Health(80f); Spawner.starterKit().forEach { s -> p0(it, s) } }
        val w = Spawner.newRaid(map, p, Random(3))
        val routes = map.scavRoutes.shuffled(Random(5))
        var i = 0
        while (w.actors.count { it.brain != null } < 16 && i < routes.size) Spawner.spawnScav(w, routes[i++])
        while (w.actors.count { it.brain != null } < 16) Spawner.spawnScav(w, routes[0])
        val bots = w.actors.count { it.brain != null }
        assertEquals(16, bots)
        repeat(900) { w.update(DT) }
        val times = LongArray(3600)
        for (k in times.indices) { val t = System.nanoTime(); w.update(DT); times[k] = System.nanoTime() - t }
        val avg = times.average() / 1e6
        val worst = times.max() / 1e6
        println("BOTS16: World.update with $bots bots over 60 s of play: average %.3f ms, worst %.3f ms".format(avg, worst))
        assertTrue("average $avg ms", avg < 4.0)
        assertTrue("worst $worst ms", worst < 120.0)
    }

    private fun p0(a: Actor, s: ItemStack) { a.equipment.pickUp(s) }

    @Test fun pathAndCoverSearchesAreCappedPerTick() {
        val a = Arena()
        repeat(12) { a.bot(BrainProfile.PMC, 10.5f + it * 0.2f, 5f + it, route = listOf(50.5f to 25.5f - it)) }
        var busiest = 0; var leastLeft = Int.MAX_VALUE
        a.run(5f) { w -> busiest = maxOf(busiest, Tuning.AI_PATHS_PER_TICK - w.ai.paths); leastLeft = minOf(leastLeft, w.ai.paths) }
        assertTrue("the bots did ask for paths", busiest > 0)
        assertTrue("and no tick spent more than the cap ($leastLeft left)", leastLeft >= 0)
    }
}

private const val Tuning_RUNNER_START = 90f
