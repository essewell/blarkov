package com.blarkov.game.core

import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One test or more per defect in the review of core/ since 025b2c4. Each fails on the code it was written against. */
private val map = Brackwater.build()

private fun fir(def: ItemDef, n: Int = 1) = ItemStack(def, n).also { it.foundInRaid = true }
private fun Actor.mode() = brain!!.debugState().substringBefore(' ')

/** Fills every free cell of the stash with 1x1 junk, so nothing more fits. */
private fun fillStash(p: Profile) { while (p.stash.add(ItemStack(Catalog.WATCH)) == 0) { /* until full */ } }

private fun doneTasks(p: Profile, n: Int) = Tasks.all.take(n).forEach { p.taskLog.states[it.id] = TaskState(it.id, TaskStatus.DONE, IntArray(it.objectives.size)) }

class TaskPayoutFixesTest {
    @Test fun aFullStashGivesBackTheFoundItemsAsTheyWere() {
        val p = Profile.fresh()
        Tasks.accept(p, "t_bandage")
        repeat(3) { p.loadout.pickUp(fir(Catalog.BANDAGE)) }
        p.loadout.pickUp(fir(Catalog.MEDKIT))
        fillStash(p)
        assertEquals(3, p.countFir(Catalog.BANDAGE)); assertEquals(1, p.countFir(Catalog.MEDKIT))
        assertEquals("Stash is full.", Tasks.complete(p, "t_bandage"))
        assertEquals(3, p.countFir(Catalog.BANDAGE)); assertEquals(1, p.countFir(Catalog.MEDKIT))
        assertTrue("every stack still within its limit", (p.loadout.allStacks() + p.stash.items.map { it.stack }).all { it.count <= it.def.maxStack })
        assertEquals(TaskStatus.ACTIVE, p.taskLog.state("t_bandage")!!.status)
        // and it survives a save, where an oversized stack would be cut down
        val q = ProfileCodec.decode(ProfileCodec.encode(p))!!
        assertEquals(3, q.countFir(Catalog.BANDAGE)); assertEquals(1, q.countFir(Catalog.MEDKIT))
    }

    @Test fun aFullStashKeepsTheTideBookToo() {
        val p = Profile.fresh()
        doneTasks(p, 9); Tasks.accept(p, "t_slack")
        p.taskLog.state("t_slack")!!.progress[0] = 1
        p.loadout.pickUp(fir(Catalog.TIDEBOOK))
        fillStash(p)
        val before = p.stash.items.sumOf { it.stack.count }
        assertEquals("Stash is full.", Tasks.complete(p, "t_slack"))
        assertEquals(before, p.stash.items.sumOf { it.stack.count })
        assertEquals(1, p.countFir(Catalog.TIDEBOOK))
    }

    @Test fun rewardsPayTheWholePromise() {
        val p = Profile.fresh()
        doneTasks(p, 3)
        p.taskLog.states["t_waders"] = TaskState("t_waders", TaskStatus.ACTIVE, intArrayOf(6))
        val buck = p.stash.count(Catalog.A12_BUCK)
        assertNull(Tasks.complete(p, "t_waders"))
        assertEquals(buck + 40, p.stash.count(Catalog.A12_BUCK))
        p.taskLog.states["t_wheel"] = TaskState("t_wheel", TaskStatus.ACTIVE, intArrayOf(1))
        val ap = p.stash.count(Catalog.A9_AP)
        assertNull(Tasks.complete(p, "t_wheel"))
        assertEquals(ap + 120, p.stash.count(Catalog.A9_AP))
        assertTrue(p.stash.items.all { it.stack.count <= it.stack.def.maxStack })
    }

    @Test fun takingSlackWaterBringsTheKeeperToTheNextRaidEvenIfTheForecastWasRolled() {
        repeat(20) { seed ->
            val p = Profile.fresh(); p.raids = 5
            doneTasks(p, 9)
            p.forecast = generateSequence(seed) { it + 100 }.map { Forecast.roll(Random(it), map, 5, false) }.first { !it.keeperOut }
            assertFalse(p.nextForecast(map).keeperOut)
            assertNull(Tasks.accept(p, "t_slack"))
            assertTrue("seed $seed", p.nextForecast(map).keeperOut)
        }
    }

    @Test fun anOrderFilledBeforeALostRaidIsNotKeptByItsSave() {
        val p = Profile.fresh()
        for (id in listOf("t_firstout", "t_bandage", "t_shelves")) p.taskLog.states[id] = TaskState(id, TaskStatus.DONE, IntArray(2))
        val o = Tasks.standingOrder(p, "gravik")!!
        p.stash.add(ItemStack(o.item, o.count)); assertNull(Tasks.fillOrder(p, "gravik"))
        val q = ProfileCodec.decode(ProfileCodec.encodeLostRaid(p, emptyList()))!!
        assertTrue(q.taskLog.filledOrders.isEmpty())
        assertTrue("in memory it is still filled until the raid ends", "gravik" in p.taskLog.filledOrders)
    }
}

class FirstRaidSaveFixesTest {
    @Test fun theKitIsInTheSaveSoAKilledAppStillGetsItBack() {
        val p = Profile.fresh()
        val carried = Equipment().also { it.moveAllFrom(p.loadout) }
        p.rememberCarried(carried)
        assertTrue(p.loadout.slots.isEmpty())
        val q = ProfileCodec.decode(ProfileCodec.encodeLostRaid(p, emptyList()))!!
        assertEquals(1, q.raids)
        assertEquals(6, q.loadout.slots.size)
        assertTrue("memory is left alone", p.loadout.slots.isEmpty() && p.loadout.pockets.isEmpty())
        // a later save of the same raid says the same, and a second raid's save carries no rebate
        assertEquals(6, ProfileCodec.decode(ProfileCodec.encodeLostRaid(p, emptyList()))!!.loadout.slots.size)
        p.raids = 1; p.rememberCarried(carried)
        assertTrue(ProfileCodec.decode(ProfileCodec.encodeLostRaid(p, emptyList()))!!.loadout.slots.isEmpty())
    }

    @Test fun whatCameHomeInTheLockboxIsNotGivenAgainByTheRebate() {
        val p = Profile.fresh()
        val carried = Equipment().also { it.moveAllFrom(p.loadout) }
        p.rememberCarried(carried)
        // during the raid the medkit goes into the lockbox
        val kit = carried.allStacks().first { it.def === Catalog.MEDKIT }
        assertNotNull(carried.detach(kit)); assertTrue(carried.secure.add(kit) == 0)
        carried.loseAllButSecure()
        val save = ProfileCodec.decode(ProfileCodec.encodeLostRaid(p, carried.secure.items.toList()))!!
        assertEquals(1, save.loadout.allStacks().count { it.def === Catalog.MEDKIT })
        p.applyRaid(carried, RaidStatus.KIA, 0, RaidLog())
        assertEquals(1, p.loadout.allStacks().count { it.def === Catalog.MEDKIT })
        assertTrue(p.gearReturned)
    }
}

class JoinedReviewFixesTest {
    private fun firstRaid(p: Profile) = Equipment().also { it.moveAllFrom(p.loadout); p.rememberCarried(it) }
    private fun rounds(e: Equipment) = e.allStacks().filter { it.def === Catalog.A545_FMJ }.sumOf { it.count }

    @Test fun roundsPouredOntoAStackInTheLockboxAreNotGivenBackTwice() {
        val p = Profile.fresh()
        p.loadout.secure.add(ItemStack(Catalog.A545_FMJ, 20))
        val carried = firstRaid(p)
        val took = rounds(carried)
        val moved = carried.allStacks().first { it.def === Catalog.A545_FMJ && it.count == 30 }
        carried.detach(moved)
        assertEquals("they go onto the stack that is there", 0, carried.secure.add(moved)); assertEquals(1, carried.secure.items.size)
        carried.loseAllButSecure()
        assertEquals(took, rounds(ProfileCodec.decode(ProfileCodec.encodeLostRaid(p, carried.secure.items.toList()))!!.loadout))
        p.applyRaid(carried, RaidStatus.KIA, 0, RaidLog())
        assertEquals(took, rounds(p.loadout))
    }

    @Test fun cashForThePuntIsAllOrNothing() {
        val p = Profile()
        while (p.loadout.pockets.add(ItemStack(Catalog.WATCH)) == 0) { /* until full */ }
        while (p.loadout.secure.add(ItemStack(Catalog.WATCH)) == 0) { /* until full */ }
        assertFalse(p.takeCash(7_000)); assertEquals(60_000L, p.roubles)
        p.loadout.pockets.remove(p.loadout.pockets.items.first().stack)
        assertTrue(p.takeCash(7_000)); assertEquals(53_000L, p.roubles)
        assertEquals(7_000, p.loadout.pockets.count(Catalog.MONEY))
        assertFalse("more than there is", p.takeCash(60_000))
    }

    @Test fun carryingAHandInThereAndBackIsNotProgress() {
        val p = Profile(); p.raids = 3
        Tasks.accept(p, "t_bandage")
        repeat(2) { p.loadout.pickUp(fir(Catalog.BANDAGE)) }
        val carried = firstRaid(p)
        carried.pickUp(fir(Catalog.MEDKIT))
        val seen = p.applyRaid(carried, RaidStatus.SURVIVED, 0, RaidLog())
        assertEquals(listOf("Bring a Field medkit"), seen.map { it.objective })
        val again = firstRaid(p)
        again.loseAllButSecure()
        assertTrue("losing them is not progress either", p.applyRaid(again, RaidStatus.KIA, 0, RaidLog()).isEmpty())
    }

    @Test fun miraSettlesNothingUntilTheNextRaidAfterAWaderWhoGaveUp() {
        val p = Profile(); p.raids = 3
        Tasks.accept(p, "t_bandage")
        repeat(3) { p.stash.add(fir(Catalog.BANDAGE)) }; p.stash.add(fir(Catalog.MEDKIT))
        p.applyRaid(Equipment(), RaidStatus.SURVIVED, 0, RaidLog().also { it.goodwillLost = true })
        val q = ProfileCodec.decode(ProfileCodec.encode(p))!!
        assertTrue(Tasks.complete(q, "t_bandage")!!.startsWith("Mira heard"))
        assertEquals(3, q.countFir(Catalog.BANDAGE))
        q.applyRaid(Equipment(), RaidStatus.SURVIVED, 0, RaidLog())
        assertNull(Tasks.complete(q, "t_bandage"))
    }

    @Test fun whatLiesInARigTakenOffABodyIsFoundToo() {
        val a = Arena()
        val dead = a.bot(BrainProfile.SCAV, 41f, 15.5f)
        dead.equipment.slots.clear()
        val rig = ItemStack(Catalog.RIG_CHEST); val kit = ItemStack(Catalog.BANDAGE)
        rig.grid!!.add(kit); dead.equipment.slots[Slot.RIG] = rig
        dead.alive = false; a.w.openBody = dead
        a.w.player.equipment.slots[Slot.RIG] = ItemStack(Catalog.RIG_CHEST)
        assertFalse("no place for a second rig with things in it", a.w.takeFromOpen(rig))
        assertFalse(rig.foundInRaid || kit.foundInRaid)
        a.w.player.equipment.slots.remove(Slot.RIG)
        assertTrue(a.w.takeFromOpen(rig))
        assertTrue(rig.foundInRaid && kit.foundInRaid)
    }

    @Test fun theHealKeyKeepsTheMedkitWhenOnlyADeadLimbIsLeft() {
        val a = Arena(); val p = a.w.player
        p.equipment.pockets.clear()
        p.equipment.pickUp(ItemStack(Catalog.MEDKIT))
        p.health.hp[Part.LLEG.ordinal] = 0f
        assertFalse(a.w.startHeal(p))
        assertTrue(a.w.fx.any { it is Fx.Message && it.text == "Needs a splint" })
        p.health.hp[Part.THORAX.ordinal] -= 20f
        assertTrue("a wound that can be mended", a.w.startHeal(p))
    }

    @Test fun roundsAskedForByNameAreLoaded() {
        val a = Arena(); val p = a.w.player
        val gun = ItemStack.loadedWeapon(Catalog.VK74, Catalog.A545_FMJ)
        p.equipment.slots.clear(); p.equipment.pockets.clear()
        p.equipment.slots[Slot.PRIMARY] = gun; p.activeSlot = Slot.PRIMARY
        val ap = ItemStack(Catalog.A545_AP, 40)
        p.equipment.pickUp(ItemStack(Catalog.A545_FMJ, 60)); p.equipment.pickUp(ap)
        a.w.useItem(ap)
        assertTrue(p.reloading)
        repeat(60 * 5) { a.w.update(1f / 60f) }
        assertEquals(Catalog.A545_AP, gun.magAmmo); assertEquals(30, gun.magCount)
        assertEquals("the old rounds went back", 90, p.equipment.pockets.count(Catalog.A545_FMJ))
        gun.magCount = 5; a.w.startReload(p)
        repeat(60 * 5) { a.w.update(1f / 60f) }
        assertEquals("the reload key stays with what is loaded", Catalog.A545_AP, gun.magAmmo)
        p.equipment.pockets.add(ItemStack(Catalog.A9_FMJ, 8)); a.w.useItem(ItemStack(Catalog.A9_FMJ, 8))
        assertFalse(p.reloading)
    }

    @Test fun everyStationMaterialTurnsUpInAReasonableNumberOfRaids() {
        val seen = HashMap<ItemDef, Int>(); val raids = 150
        for (seed in 1..raids) for (b in Spawner.newRaid(map, Actor(0, "You", Faction.PLAYER, 0f, 0f), Random(seed)).boxes) for (i in b.grid.items) seen.merge(i.stack.def, i.stack.count, Int::plus)
        val rare = Station.values().flatMap { Hideout.materials(it) }.distinct().associate { it.name to (seen[it] ?: 0) / raids.toFloat() }.filterValues { it < 0.08f }
        assertTrue("less than one in twelve raids: $rare", rare.isEmpty())
        val once = listOf(Catalog.FUEL, Catalog.BATTERY, Catalog.CHAIN, Catalog.BOARD).associate { it.name to (seen[it] ?: 0) / raids.toFloat() }.filterValues { it < 0.25f }
        assertTrue("less than one in four raids: $once", once.isEmpty())
    }
}

class RaidSpawnFixesTest {
    @Test fun spawnedBotsCarryNoStackTallerThanTheItemAllows() {
        for (seed in 1..15) {
            val w = Spawner.newRaid(map, Actor(0, "You", Faction.PLAYER, 0f, 0f), Random(seed))
            for (a in w.actors) for (s in a.equipment.allStacks()) assertTrue("${a.name} ${s.def.id} ${s.count}", s.count <= s.def.maxStack)
        }
    }

    @Test fun boughtItemsStayBoughtWhenTakenBackFromACrate() {
        val a = Arena()
        val box = LootBox(a.w.newId(), ContainerKind.CRATE, 41f, 15.5f)
        val bought = ItemStack(Catalog.BANDAGE)
        box.grid.add(bought); box.revealed = 1
        a.w.boxes += box; a.w.openBox = box
        assertTrue(a.w.takeFromOpen(bought))
        assertFalse(bought.foundInRaid)
        val found = LootBox(a.w.newId(), ContainerKind.CRATE, 41f, 15.5f)
        Spawner.fillBox(Random(3), found, true)
        assertTrue(found.grid.items.isNotEmpty() && found.grid.items.all { it.stack.foundInRaid })
    }

    @Test fun aWornRigCannotBePlacedInsideItself() {
        val a = Arena()
        val rig = ItemStack(Catalog.RIG_CHEST)
        a.player.equipment.slots[Slot.RIG] = rig
        assertFalse(a.w.placeInPlayerGrid(rig, rig.grid!!, 0, 0, false))
        assertTrue(a.player.equipment[Slot.RIG] === rig)
    }
}

class GunAndHealFixesTest {
    @Test fun aSemiTriggerPulledWhileSprintingFiresOnceTheGunCanAct() {
        val a = Arena()
        val p = a.player
        p.activeSlot = Slot.HOLSTER
        assertEquals(FireMode.SEMI, p.weapon!!.fireMode)
        p.triggerHeld = true; p.sprintHeld = true; p.moveX = -1f
        a.run(1.2f)
        assertTrue("sprinting", p.sprinting)
        assertTrue("no shot while sprinting", a.shotsBy(p).isEmpty())
        p.sprintHeld = false; p.moveX = 0f
        a.run(1f)
        assertTrue("the held press fires once he stops: ${a.shotsBy(p).size}", a.shotsBy(p).size == 1)
    }

    @Test fun healingStopsTheBleedBeforeMendingALimbOrTheStomach() {
        val w = World(GameMap(20, 20), Random(1))
        val p = Actor(0, "You", Faction.PLAYER, 5f, 5f); w.player = p; w.addActor(p)
        p.equipment.equip(ItemStack(Catalog.BAG_DAY))
        listOf(Catalog.SPLINT, Catalog.BANDAGE, Catalog.MEDKIT).forEach { p.equipment.pickUp(ItemStack(it)) }
        p.health.damage(Part.STOMACH, 1000f)
        assertTrue(p.health.blacked(Part.STOMACH))
        p.health.bleeding = true
        assertTrue(w.startHeal(p))
        assertTrue("used ${p.healItem!!.def.id}", p.healItem!!.def.med!!.stopsBleed)
    }

    @Test fun aKillByBleedingNamesTheWeaponThatMadeTheWound() {
        val a = Arena()
        val v = Actor(50, "Victim", Faction.PMC, 30.5f, 15.5f); v.health = Health(10f); a.w.addActor(v)
        val ammo = Catalog.A12_BUCK.ammo!!
        a.w.bullets += Bullet(30f, 15.5f, 40f, 0f, ammo, 1f, a.player, weaponId = Catalog.ROOK.id, ammoId = Catalog.A12_BUCK.id)
        a.w.update(DT)
        assertTrue("hit", v.lastDamagedBy === a.player)
        v.health.bleeding = true
        for (i in v.health.hp.indices) if (i != Part.HEAD.ordinal) v.health.hp[i] = 0f
        v.health.hp[Part.THORAX.ordinal] = 0.05f
        a.run(3f)
        assertFalse(v.alive)
        assertEquals(Catalog.ROOK.id, a.w.log.kills.single().weaponId)
        assertEquals(Catalog.ROOK.id, v.killedWeapon)
    }
}

class SoundFixesTest {
    @Test fun aNoiseMadeBetweenTicksIsHeardInTheNextOne() {
        val a = Arena()
        a.player.x = 2.5f; a.player.y = 2.5f
        val caller = a.bot(BrainProfile.SCAV, 20.5f, 15.5f)
        val friend = a.bot(BrainProfile.SCAV, 24.5f, 15.5f)
        assertEquals("PATROL", friend.mode())
        // what a player command does before the update: it makes a noise, and the update must not throw it away
        a.w.bark(caller, BarkKind.SPOTTED, 14f, 5f, 5f)
        a.w.update(DT)
        assertEquals("INVESTIGATE", friend.mode())
    }

    @Test fun oneQuietShotFarOffRingsTheBellOnlyOnce() {
        val s = BossStage()
        s.quietHands()
        val far = (0 until 72).map { i -> s.map.nearestWalkable(s.boss.x + cos(i * 0.0873f) * 23f, s.boss.y + sin(i * 0.0873f) * 23f) }
            .first { dist(it.first, it.second, s.boss.x, s.boss.y) in 21f..25f && !s.map.hasLos(it.first, it.second, s.boss.x, s.boss.y) }
        s.player.x = far.first; s.player.y = far.second; s.player.activeSlot = Slot.HOLSTER
        s.player.triggerHeld = true; s.w.update(DT); s.player.triggerHeld = false
        s.run(200f)
        assertEquals(1, s.bells.size)
    }
}

class BotMindFixesTest {
    private fun hurt(b: Actor, a: Arena, share: Float) {
        for (i in b.health.hp.indices) b.health.hp[i] = b.health.max[i] * share
        b.lastDamageTime = a.w.time
        b.brain!!.onDamaged(a.w, b, a.player)
    }

    @Test fun aBadlyHurtRunnerInTheOpenStopsFleeingOnceHeIsAloneAgain() {
        for (seed in 1..6) {
            val a = Arena(seed = seed)
            val b = a.bot(BrainProfile.PMC, 50.5f, 15.5f)
            a.player.x = 40.5f
            a.run(0.5f)
            hurt(b, a, 0.2f)
            a.run(1f)
            a.player.x = 2.5f; a.player.y = 2.5f
            a.run(60f)
            assertFalse("seed $seed ${b.brain!!.debugState()}", b.mode() == "COMBAT")
        }
    }

    @Test fun botsInCoverLeaveTheFightWhenThePlayerIsGoneForGood() {
        for (profile in listOf(BrainProfile.SCAV, BrainProfile.PMC)) {
            val a = Arena()
            a.wall(24, 14, 24, 17)
            val b = a.bot(profile, 22.5f, 19.5f, gun = Catalog.KORD)
            b.equipment[Slot.PRIMARY]!!.magCount = 2
            assertTrue("$profile found cover", a.runUntil(10f) { b.brain!!.debugState().contains("HIDE") })
            a.player.x = 2.5f; a.player.y = 2.5f
            a.wall(10, 0, 10, 29)
            a.run(90f)
            assertFalse("$profile ${b.brain!!.debugState()}", b.mode() == "COMBAT")
        }
    }

    @Test fun aTargetBackAfterALongGapIsSpottedAsIfNew() {
        val a = Arena()
        val b = a.bot(BrainProfile.SCAV, 30.5f, 15.5f)
        val s = b.brain!!.s
        s.target = a.player; s.lastSeen = a.w.time - 1f
        s.look(a.w, b, true)
        assertFalse("a short gap is the same fight", s.spotted)
        s.lastSeen = a.w.time - 10f
        s.look(a.w, b, true)
        assertTrue(s.spotted); assertTrue(s.resighted)
    }

    @Test fun theFlankerGoesRoundWhereHeLastSawTheTargetNotWhereHeReallyIs() {
        var flanked = 0
        for (seed in 1..30) {
            val a = Arena(seed = seed)
            a.wall(16, 0, 16, 29)
            val b1 = a.bot(BrainProfile.SCAV, 25.5f, 12.5f)
            val b2 = a.bot(BrainProfile.SCAV, 25.5f, 18.5f)
            a.player.x = 12.5f; a.player.y = 2.5f
            for (b in listOf(b1, b2)) b.brain!!.onDamaged(a.w, b, a.player)
            a.player.y = 28.5f
            var goal: Pair<Float, Float>? = null
            a.run(6f) { _ -> if (goal == null) listOf(b1, b2).firstOrNull { it.brain!!.flanking }?.let { goal = it.brain!!.flankGoal } }
            val g = goal ?: continue
            flanked++
            assertTrue("seed $seed goal $g", dist(g.first, g.second, 12.5f, 2.5f) < dist(g.first, g.second, 12.5f, 28.5f))
        }
        assertTrue("a flanker was seen: $flanked", flanked >= 3)
    }
}

class LockkeeperFixesTest {
    @Test fun heLeavesTheFightWhenTheTargetStaysGone() {
        val s = BossStage()
        s.quietHands()
        s.player(8f)
        s.run(3f) { s.face() }
        s.player.x = 2.5f; s.player.y = 2.5f
        s.run(300f)
        assertTrue(s.boss.alive && s.player.alive)
        assertFalse(s.boss.brain!!.debugState(), s.boss.mode() == "COMBAT")
    }
}
