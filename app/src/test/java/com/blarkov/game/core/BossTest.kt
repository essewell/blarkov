package com.blarkov.game.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Lockkeeper on the real map. The player is a sturdy bystander the test places and fires from. */
internal class BossStage(seed: Int = 1) {
    val arena = Arena(Brackwater.build(), seed)
    val w = arena.w
    val map = w.map
    val player = w.player
    val boss: Actor = Lockkeeper.spawn(w)
    val hands get() = w.actors.filter { it.faction == Faction.KEEPER && it !== boss }
    val plan get() = boss.brain!!.boss!!

    init { player.x = 2.5f; player.y = 2.5f }

    fun place(a: Actor, x: Float, y: Float) { val p = map.nearestWalkable(x, y); a.x = p.first; a.y = p.second }

    /** Puts the player in the open within sight of the boss and turns the boss to face him. */
    fun player(near: Float = 8f) {
        val f = requireNotNull(visibleSpot(w, boss, near))
        player.x = f.first; player.y = f.second
        face()
    }

    /** The hands stand idle so only the boss's own plan decides what happens. */
    fun quietHands() { hands.forEach { it.brain = null } }

    fun houseDoors(): List<Door> {
        val house = map.areas.first { it.name == "Pump House" }
        return map.doors.values.filter { it.lockId == null && it.x in house.x - 1..house.x + house.w && it.y in house.y - 1..house.y + house.h }
    }

    fun face() { boss.aim = atan2(player.y - boss.y, player.x - boss.x) }

    fun hp(share: Float) { for (i in boss.health.hp.indices) boss.health.hp[i] = boss.health.max[i] * share; boss.lastDamageTime = w.time }

    fun run(sec: Float, each: () -> Unit = {}) = repeat((sec * 60).toInt()) { w.update(DT); each() }
    fun runUntil(sec: Float, done: () -> Boolean): Boolean { repeat((sec * 60).toInt()) { w.update(DT); if (done()) return true }; return false }
    val bells get() = w.fx.filterIsInstance<Fx.Bell>()
    fun shotsByBoss() = w.fx.filterIsInstance<Fx.Shot>().filter { it.shooterId == boss.id }
}

class LockkeeperSetTest {
    @Test fun heIsTheLockkeeperWithTwoKeeperHandsAndTheRightKit() {
        val s = BossStage()
        assertEquals("The Lockkeeper", s.boss.name)
        assertEquals(Faction.KEEPER, s.boss.faction)
        assertEquals(2, s.hands.size)
        assertTrue(s.boss.isBoss)
        assertEquals(Catalog.BOAR, s.boss.equipment[Slot.PRIMARY]!!.def)
        assertEquals(4, s.boss.equipment[Slot.ARMOR]!!.def.armor!!.armorClass)
        assertEquals(Health(1f).maxTotal * Tuning.BOSS_HEALTH_MULT, s.boss.health.maxTotal, 0.01f)
        assertTrue(s.boss.equipment.allStacks().any { it.def == Catalog.KEY_LOCK })
        assertTrue(s.boss.equipment.allStacks().any { it.def == Catalog.TIDEBOOK })
        assertTrue(s.hands.all { !it.hostileTo(s.boss) && it.hostileTo(s.player) })
    }

    @Test fun hisRoundsGoThroughPlateThatStopsOrdinaryBoarRounds() {
        val s = BossStage()
        s.player(8f)
        var b: Bullet? = null
        s.run(10f) { if (b == null) b = s.w.bullets.firstOrNull { it.owner === s.boss } }
        val base = Catalog.A762_FMJ.ammo!!.penetration
        assertNotNull("one of his rounds was seen in flight", b)
        assertEquals(base + Tuning.BOSS_PEN_BONUS, b!!.ammo.penetration, 0.01f)
        assertEquals("the catalog round itself is unchanged", base, Catalog.A762_FMJ.ammo!!.penetration, 0f)
    }

    @Test fun heAppearsInRaidsTheForecastNamesAndNoOthers() {
        val map = Brackwater.build()
        fun raid(out: Boolean) = Spawner.newRaid(map, Actor(0, "You", Faction.PLAYER, 0f, 0f), forecast = Forecast(7, Mood.LOW_TIDE, emptySet(), out, 0))
        val with = raid(true); val without = raid(false)
        assertEquals(1, with.actors.count { it.name == "The Lockkeeper" })
        assertEquals(2, with.actors.count { it.faction == Faction.KEEPER && !it.isBoss })
        assertEquals(0, without.actors.count { it.faction == Faction.KEEPER })
    }

    @Test fun theStrongroomDoorOpensWithHisKeyAndNotWithout() {
        val map = GameMap(20, 20)
        map[10, 10] = Tile.DOOR
        map.doors[10 * map.w + 10] = Door(10, 10, "lock")
        val w = World(map, Random(1))
        val p = Actor(0, "You", Faction.PLAYER, 9.5f, 10.5f)
        w.player = p; w.addActor(p)
        val door = map.door(10, 10)!!
        assertTrue(door.locked)
        assertFalse(w.toggleDoor(p, door))
        assertTrue(door.locked)
        p.equipment.pickUp(ItemStack(Catalog.KEY_LOCK))
        assertTrue(w.toggleDoor(p, door))
        assertTrue(door.open)
        assertFalse(door.locked)
    }
}

class LockkeeperBellTest {
    @Test fun heRingsOnceOnFirstSightAndSaysNothingMoreFor45Seconds() {
        val s = BossStage()
        s.player(8f)
        s.run(30f) { s.face() }
        assertEquals(1, s.bells.size)
        assertEquals(s.boss.id, s.bells[0].actorId)
    }

    @Test fun heStandsSilentWhileTheBellRings() {
        val s = BossStage()
        s.player(8f)
        var rang = -1f
        s.run(6f) { s.face(); if (rang < 0 && s.bells.isNotEmpty()) rang = s.w.time }
        assertTrue(rang > 0)
        val inPause = s.shotsByBoss().count()
        assertTrue("he fires after the pause ($inPause shots)", inPause > 0)
        val s2 = BossStage()
        s2.player(8f)
        var shotInPause = 0
        var ringAt = -1f
        s2.run(6f) { s2.face(); if (ringAt < 0 && s2.bells.isNotEmpty()) ringAt = s2.w.time; if (ringAt > 0 && s2.w.time < ringAt + Tuning.BELL_PAUSE_SEC - 0.1f) shotInPause = s2.shotsByBoss().size }
        assertEquals("no shot inside the pause", 0, shotInPause)
    }

    @Test fun aShotWithin30TilesRingsItEvenUnseen() {
        val s = BossStage()
        s.place(s.player, s.boss.x - 20f, s.boss.y - 20f)
        assertTrue(dist(s.player.x, s.player.y, s.boss.x, s.boss.y) in 20f..30f)
        s.player.aim = 0f; s.player.triggerHeld = true
        s.w.update(DT); s.player.triggerHeld = false
        s.run(1f)
        assertTrue("the player's shot was heard", s.w.fx.any { it is Fx.Shot && it.byPlayer })
        assertEquals(1, s.bells.size)
    }

    @Test fun aShotBeyond30TilesIsNotHeardByHim() {
        val s = BossStage()
        s.place(s.player, s.boss.x - 38f, s.boss.y - 30f)
        s.player.triggerHeld = true
        s.w.update(DT); s.player.triggerHeld = false
        s.run(1f)
        assertTrue(s.w.fx.any { it is Fx.Shot && it.byPlayer })
        assertEquals(0, s.bells.size)
    }

    @Test fun everyKeeperComesToTheBell() {
        val s = BossStage()
        val far = s.hands[0]
        s.place(far, 40f, 40f)
        s.player(8f)
        val before = dist(far.x, far.y, s.boss.x, s.boss.y)
        s.run(12f) { s.face() }
        assertTrue("bell rang", s.bells.isNotEmpty())
        assertTrue("the hand came: $before to ${dist(far.x, far.y, s.boss.x, s.boss.y)}", dist(far.x, far.y, s.boss.x, s.boss.y) < before - 15f)
    }

    @Test fun otherBotsCloseEnoughComeAndFarOnesStayHome() {
        val s = BossStage()
        val near = Spawner.spawnScav(s.w, listOf(s.map.nearestWalkable(s.boss.x - 25f, s.boss.y - 15f)))
        val far = Spawner.spawnScav(s.w, listOf(s.map.nearestWalkable(10f, 10f)))
        s.player(8f)
        s.run(3f) { s.face() }
        assertTrue(dist(near.x, near.y, s.boss.x, s.boss.y) < Tuning.BELL_OTHERS_TILES)
        assertTrue("a Wader nearby is drawn in", near.brain!!.debugState().startsWith("INVESTIGATE") || near.brain!!.debugState().startsWith("COMBAT"))
        assertFalse("far one is not", far.brain!!.debugState().startsWith("INVESTIGATE"))
    }

    @Test fun killedDuringTheBellHeStillDiesCleanlyAndDropsHisKeyAndBook() {
        val s = BossStage()
        s.player(8f)
        assertTrue(s.runUntil(5f) { s.face(); s.bells.isNotEmpty() })
        assertTrue(s.plan.pausing(s.w))
        s.w.kill(s.boss, s.player, Part.HEAD)
        s.run(3f)
        assertFalse(s.boss.alive)
        val rec = s.w.log.kills.single { it.name == "The Lockkeeper" }
        assertEquals(Faction.KEEPER, rec.faction)
        assertEquals(1, s.bells.size)
        val loot = s.boss.equipment.allStacks().map { it.def }
        assertTrue(Catalog.KEY_LOCK in loot && Catalog.TIDEBOOK in loot)
        assertTrue("his hands carry on", s.hands.any { it.alive })
    }
}

class LockkeeperFightTest {
    @Test fun heNeverMovesFasterThanAWalk() {
        val s = BossStage()
        s.quietHands()
        s.place(s.boss, 86f, 61f)
        s.player(16f)
        val standing = s.boss.maxSpeed()
        var fastest = 0f; var moved = 0f
        val x0 = s.boss.x; val y0 = s.boss.y
        s.run(40f) {
            s.face()
            fastest = maxOf(fastest, s.boss.speedNow)
            moved = maxOf(moved, dist(x0, y0, s.boss.x, s.boss.y))
        }
        assertTrue("he did advance ($moved tiles)", moved > 3f)
        assertTrue("fastest $fastest against $standing", fastest <= standing * Tuning.BOSS_WALK * 1.05f)
    }

    @Test fun underHalfHealthHeFallsBackShutsTheDoorsAndHealsOnce() {
        val s = BossStage()
        s.quietHands()
        val doors = s.houseDoors()
        assertTrue(doors.isNotEmpty())
        doors.forEach { it.open = true }
        s.place(s.boss, 82f, 61f)
        s.player(12f)
        s.hp(0.45f)
        assertTrue("he began to heal", s.runUntil(60f) { s.face(); s.w.fx.any { it is Fx.HealStart && it.actorId == s.boss.id } })
        assertTrue("at the wheel: ${s.boss.x},${s.boss.y}", dist(s.boss.x, s.boss.y, s.map.powerSwitch.first, s.map.powerSwitch.second) < 3.5f)
        assertTrue("every door of the house shut by then: ${doors.map { it.open }}", doors.none { it.open })
        val start = s.w.fx.filterIsInstance<Fx.HealStart>().first { it.actorId == s.boss.id }
        assertEquals(Tuning.BOSS_HEAL_SEC, start.seconds, 0.01f)
        val before = s.boss.health.total
        s.run(Tuning.BOSS_HEAL_SEC + 1f)
        assertTrue("healed: $before to ${s.boss.health.total}", s.boss.health.total > before)
        s.run(60f)
        assertEquals("only once", 1, s.w.fx.filterIsInstance<Fx.HealStart>().count { it.actorId == s.boss.id })
    }

    @Test fun aHitInterruptsTheHealAndHeDoesNotTryAgain() {
        val s = BossStage()
        s.quietHands()
        s.place(s.boss, s.map.powerSwitch.first + 1f, s.map.powerSwitch.second)
        s.player(9f)
        s.hp(0.4f)
        assertTrue("healing began", s.runUntil(30f) { s.face(); s.boss.healing })
        s.run(1f) { s.face() }
        assertTrue(s.boss.healing)
        s.w.wound(s.boss, s.player)
        assertFalse("the hit stopped it", s.boss.healing)
        s.run(30f) { s.face() }
        assertEquals("no second kit", 1, s.w.fx.filterIsInstance<Fx.HealStart>().count { it.actorId == s.boss.id })
    }

    @Test fun underAQuarterHeOpensTheSluiceAndTheLampsGoOutForTwentySeconds() {
        val s = BossStage()
        s.quietHands()
        s.houseDoors().forEach { it.open = true }
        s.place(s.boss, 82f, 61f)
        s.player(12f)
        val near = PointLight(93f, 60f, 4f, 0, 1f, needsPower = false)
        val far = PointLight(10f, 10f, 4f, 0, 1f)
        s.hp(0.2f)
        assertFalse(s.w.lampOut(near))
        assertTrue("sluice opened", s.runUntil(60f) { s.face(); s.w.fx.any { it is Fx.SluiceOpen } })
        assertTrue(s.w.blackout)
        assertTrue(s.w.lampOut(near))
        assertFalse("lamps elsewhere stay lit", s.w.lampOut(far))
        s.run(Tuning.SLUICE_BLACKOUT_SEC - 1f)
        assertTrue(s.w.lampOut(near))
        s.run(2f)
        assertFalse(s.w.lampOut(near))
        assertEquals(1, s.w.fx.filterIsInstance<Fx.SluiceOpen>().size)
        s.run(30f)
        assertEquals("only once", 1, s.w.fx.filterIsInstance<Fx.SluiceOpen>().size)
    }

    @Test fun afterTheSluiceHeComesOnAtAWalk() {
        val s = BossStage()
        s.quietHands()
        s.houseDoors().forEach { it.open = true }
        s.place(s.boss, 82f, 61f)
        s.player(12f)
        s.hp(0.2f)
        assertTrue(s.runUntil(60f) { s.face(); s.w.fx.any { it is Fx.SluiceOpen } })
        s.run(70f) { s.face() }
        assertTrue(s.boss.alive)
        assertEquals("after his kit he comes on", BossState.ADVANCE, s.plan.state)
    }

    @Test fun targetGoneMidFightDoesNotLeaveHimStuck() {
        val s = BossStage()
        s.player(8f)
        s.run(3f) { s.face() }
        s.player.x = 2.5f; s.player.y = 2.5f
        s.run(120f)
        assertTrue(s.boss.alive)
        assertNull("no stale cover claim", s.boss.brain!!.coverIdx)
        assertFalse(s.boss.brain!!.debugState(), s.boss.brain!!.debugState().startsWith("COMBAT"))
    }
}

private fun World.wound(v: Actor, by: Actor) {
    v.health.damage(Part.THORAX, 3f)
    v.lastDamagedBy = by; v.lastDamageTime = time
    v.brain?.onDamaged(this, v, by)
}
