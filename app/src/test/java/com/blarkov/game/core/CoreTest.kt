package com.blarkov.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GridTest {
    @Test fun placesRotatesAndRejects() {
        val g = Grid(4, 2)
        assertEquals(0, g.add(ItemStack(Catalog.VK74)))           // 4x2 fills it exactly
        assertEquals(1, g.add(ItemStack(Catalog.BANDAGE)))        // full: 1 left over
        val g2 = Grid(1, 4)
        assertEquals(0, g2.add(ItemStack(Catalog.INTEL)))         // 2x1 only fits rotated
        assertTrue(g2.items[0].stack.rotated)
    }

    @Test fun stacksMergeAndOverflow() {
        val g = Grid(1, 1)
        assertEquals(0, g.add(ItemStack(Catalog.A545_FMJ, 50)))
        assertEquals(40, g.add(ItemStack(Catalog.A545_FMJ, 50)))  // tops up to 60, 40 left
        assertEquals(60, g.count(Catalog.A545_FMJ))
        assertEquals(25, g.take(Catalog.A545_FMJ, 25))
        assertEquals(35, g.count(Catalog.A545_FMJ))
    }

    @Test fun nonEmptyBagsDoNotNest() {
        val bag = ItemStack(Catalog.BAG_SLING)
        bag.grid!!.add(ItemStack(Catalog.CIGS))
        assertEquals(1, Grid(10, 10).add(bag))
        bag.grid!!.clear()
        assertEquals(0, Grid(10, 10).add(bag))
    }

    @Test fun equipmentPickupPrefersSlotsThenRigThenPockets() {
        val e = Equipment()
        assertEquals(0, e.pickUp(ItemStack(Catalog.RIG_CHEST)))
        assertNotNull(e[Slot.RIG])
        assertEquals(0, e.pickUp(ItemStack(Catalog.A545_FMJ, 30)))
        assertEquals(30, e[Slot.RIG]!!.grid!!.count(Catalog.A545_FMJ))
        assertEquals(Catalog.A545_FMJ, e.bestAmmo(Caliber.C545, null))
        assertEquals(20, e.takeAmmo(Catalog.A545_FMJ, 20))
        assertEquals(10, e.countAmmo(Caliber.C545))
    }
}

class HealthTest {
    @Test fun blackedLimbSpreadsDamageAndVitalsKill() {
        val h = Health()
        assertFalse(h.damage(Part.LARM, 100f))
        assertTrue(h.blacked(Part.LARM))
        assertTrue(h[Part.THORAX] < Part.THORAX.max)  // overflow spread
        assertTrue(h.damage(Part.HEAD, 40f))
        assertTrue(h.dead)
    }

    @Test fun healUsesPoolOnMostDamagedFirst() {
        val h = Health()
        h.damage(Part.THORAX, 30f); h.damage(Part.RLEG, 10f)
        val used = h.heal(25f, false)
        assertEquals(25f, used, 0.01f)
        assertEquals(Part.THORAX.max - 5f, h[Part.THORAX], 0.01f)
    }

    @Test fun penetrationIsMonotonic() {
        assertTrue(Combat.penChance(50f, 3, 1f) > Combat.penChance(30f, 3, 1f))
        assertTrue(Combat.penChance(30f, 4, 0.2f) > Combat.penChance(30f, 4, 1f))
        assertTrue(Combat.penChance(10f, 5, 1f) < 0.05f)
        assertTrue(Combat.penChance(46f, 2, 1f) > 0.9f)
    }
}

class MapTest {
    private val map = Brackwater.build()

    @Test fun everyExtractIsReachableFromEverySpawn() {
        for (s in map.playerSpawns) for (e in map.extracts) {
            val p = map.findPath(s.first.toInt(), s.second.toInt(), e.cx.toInt(), e.cy.toInt(), openDoors = true, maxNodes = 20000)
            assertTrue("no path ${s} -> ${e.name}", p.isNotEmpty())
        }
    }

    @Test fun riverOnlyCrossableAtBridges() {
        for (y in 1 until Brackwater.H - 1) {
            val rx = Brackwater.riverX(y)
            val crossing = (rx - 2..rx + 2).all { map[it, y].walk }
            val isBridgeRow = y in 12..15 || y in 40..41 || y in 66..68
            assertEquals("row $y", isBridgeRow, crossing)
        }
    }

    @Test fun containersSitOnWalkableTiles() {
        for (c in map.containers) assertTrue("${c.kind} at ${c.x},${c.y} is ${map[c.x.toInt(), c.y.toInt()]}", map[c.x.toInt(), c.y.toInt()].walk)
    }

    @Test fun lockedRoomsNeedKeys() {
        val locks = map.doors.values.mapNotNull { it.lockId }.toSet()
        assertEquals(setOf("dorm104", "dorm212", "office", "station", "lock"), locks)
        for (l in locks - "lock") assertTrue(Catalog.all.any { it.opensLock == l }) // "lock" opens the Pump House strongroom; its key item is added on the core branch
    }

    @Test fun losBlockedByWalls() {
        // Inside gas station vs outside north of it: wall between.
        assertFalse(map.hasLos(20.5f, 5.5f, 20.5f, 1.5f))
        assertTrue(map.hasLos(36.5f, 20.5f, 37.5f, 30.5f)) // along the road
    }
}

class RaidTest {
    private fun player(): Actor {
        val p = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        Spawner.starterKit().forEach { p.equipment.pickUp(it) }
        return p
    }

    private fun emptyRaid(): World {
        val map = Brackwater.build()
        val w = World(map, Random(1))
        w.player = player().also { it.x = 37.5f; it.y = 20.5f }
        w.addActor(w.player)
        w.rollExtracts()
        return w
    }

    @Test fun starterKitIsEquipped() {
        val p = player()
        assertEquals(Catalog.VK74, p.equipment[Slot.PRIMARY]!!.def)
        assertEquals(Catalog.P9, p.equipment[Slot.HOLSTER]!!.def)
        assertTrue(p.equipment.countAmmo(Caliber.C545) >= 90)
    }

    @Test fun shootingKillsATargetAndReloadUsesInventoryAmmo() {
        val w = emptyRaid()
        val p = w.player
        val dummy = Actor(99, "Dummy", Faction.SCAV, 37.5f, 26.5f)
        w.addActor(dummy)
        p.aim = (Math.PI / 2).toFloat()
        p.triggerHeld = true
        val wep = p.weapon!!
        val ammoBefore = p.equipment.countAmmo(Caliber.C545)
        repeat(60 * 6) { if (dummy.alive) w.update(1f / 60f) }
        assertFalse("dummy should die", dummy.alive)
        assertTrue(w.fx.any { it is Fx.HitMarker })
        p.triggerHeld = false
        assertTrue(wep.magCount < 30)
        assertTrue(w.startReload(p))
        repeat(60 * 4) { w.update(1f / 60f) }
        assertEquals(30, wep.magCount)
        assertTrue(p.equipment.countAmmo(Caliber.C545) < ammoBefore)
        assertTrue(w.kills.isNotEmpty())
    }

    @Test fun recoilBloomGrowsAndRecovers() {
        val w = emptyRaid()
        val p = w.player
        val base = w.spreadDeg(p)
        p.triggerHeld = true
        repeat(20) { w.update(1f / 60f) }
        val hot = w.spreadDeg(p)
        assertTrue("$hot > $base", hot > base + 3f)
        p.triggerHeld = false
        repeat(120) { w.update(1f / 60f) }
        assertTrue(w.spreadDeg(p) < hot)
    }

    @Test fun searchingRevealsItemsThenTakeMovesThem() {
        val w = emptyRaid()
        val box = LootBox(w.newId(), ContainerKind.DUFFLE, w.player.x + 1f, w.player.y)
        box.grid.add(ItemStack(Catalog.WATCH)); box.grid.add(ItemStack(Catalog.CIGS))
        w.boxes += box
        w.interact()
        assertEquals(box, w.openBox)
        assertEquals(0, w.visibleItems(box).size)
        repeat(90) { w.update(1f / 60f) }
        assertTrue(box.fullySearched)
        val watch = box.grid.items.first { it.stack.def == Catalog.WATCH }.stack
        assertTrue(w.takeFromOpen(watch))
        assertTrue(w.player.equipment.allStacks().any { it === watch })
        assertTrue(w.putFromPlayer(watch))
        assertTrue(box.grid.contains(watch))
    }

    @Test fun lootingABodyTakesItsGun() {
        val w = emptyRaid()
        val body = Spawner.spawnScav(w, listOf(w.player.x + 1f to w.player.y))
        w.kill(body, w.player, Part.HEAD)
        w.interact()
        assertEquals(body, w.openBody)
        val gun = body.weapon!!
        // Make room: drop our weapons first.
        w.closeLoot()
        w.putFromPlayer(w.player.equipment[Slot.PRIMARY]!!)
        w.putFromPlayer(w.player.equipment[Slot.HOLSTER]!!)
        w.openBody = body
        assertTrue(w.takeFromOpen(gun))
        assertTrue(w.player.equipment.slots.containsValue(gun))
    }

    @Test fun lockedDoorNeedsKey() {
        val w = emptyRaid()
        val d = w.map.doors.values.first { it.lockId == "office" }
        assertFalse(w.toggleDoor(w.player, d))
        w.player.equipment.pickUp(ItemStack(Catalog.KEY_OFFICE))
        assertTrue(w.toggleDoor(w.player, d))
        assertTrue(d.open)
    }

    @Test fun extractingAndConditionalExtracts() {
        val w = emptyRaid()
        val rail = w.map.extracts.first { it.kind == ExtractKind.POWER }
        w.player.x = rail.cx; w.player.y = rail.cy
        repeat(60 * 8) { w.update(1f / 60f) }
        assertEquals(RaidStatus.IN_PROGRESS, w.status)  // no power yet
        w.powerOn = true
        repeat(60 * 8) { w.update(1f / 60f) }
        assertTrue(w.status == RaidStatus.RUN_THROUGH || w.status == RaidStatus.SURVIVED)
    }

    @Test fun paidExtractTakesMoney() {
        val w = emptyRaid()
        val boat = w.map.extracts.first { it.kind == ExtractKind.PAID }
        w.player.x = boat.cx; w.player.y = boat.cy
        w.player.equipment.pickUp(ItemStack(Catalog.MONEY, 10_000))
        assertTrue(w.nearestInteractable() is Interactable.PayI)
        w.interact()
        assertEquals(3_000, w.player.equipment.carryGrids(true).sumOf { it.count(Catalog.MONEY) })
        repeat(60 * 8) { w.update(1f / 60f) }
        assertTrue(w.status != RaidStatus.IN_PROGRESS)
    }

    @Test fun bleedingAndHealing() {
        val w = emptyRaid()
        val p = w.player
        p.health.bleeding = true
        p.health.damage(Part.THORAX, 40f)
        assertTrue(w.startHeal(p))
        repeat(60 * 5) { w.update(1f / 60f) }
        assertFalse(p.health.bleeding)
    }

    @Test fun fullRaidSimulationRunsAndBotsFight() {
        // Headless: the player hides in a corner; bots patrol, hear and fight each other.
        repeat(3) { seed ->
            val map = Brackwater.build()
            val p = player()
            val w = Spawner.newRaid(map, p, Random(seed))
            p.health = Health(1000f) // invulnerable-ish observer
            var shots = 0
            for (i in 0 until 60 * 240) {
                w.update(1f / 60f)
                shots += w.fx.count { it is Fx.Shot }
                w.fx.clear()
                if (w.status != RaidStatus.IN_PROGRESS) break
            }
            println("seed $seed: shots=$shots alive=${w.actors.count { it.alive }}/${w.actors.size} " +
                w.actors.filter { !it.isPlayer }.joinToString { "${it.name}:${it.brain?.debugState()}" })
            assertTrue("bots should fight within 4 minutes (seed $seed)", shots > 0)
        }
    }

    @Test fun botsChaseAndShootThePlayer() {
        val w = emptyRaid()
        val bot = Spawner.spawnPmc(w, w.player.x to w.player.y + 12f)
        bot.aim = (-Math.PI / 2).toFloat()
        val hp0 = w.player.health.total
        repeat(60 * 10) { w.update(1f / 60f); w.fx.clear() }
        assertTrue("PMC should engage", bot.brain!!.mode == Mode.COMBAT || !w.player.alive)
        assertTrue("player should take damage", w.player.health.total < hp0 || !w.player.alive)
    }
}

class SecureTest {
    @Test fun secureContainerRoundTrip() {
        val w = World(Brackwater.build(), Random(2))
        val p = Actor(0, "You", Faction.PLAYER, 37.5f, 20.5f)
        Spawner.starterKit().forEach { p.equipment.pickUp(it) }
        w.player = p; w.addActor(p)
        val watch = ItemStack(Catalog.WATCH); p.equipment.pickUp(watch)
        assertTrue(w.toggleSecure(watch))
        assertTrue(p.equipment.secure.contains(watch))
        assertFalse(w.toggleSecure(p.equipment[Slot.BACKPACK]!!))
        assertTrue(w.toggleSecure(watch))
        assertFalse(p.equipment.secure.contains(watch))
        assertTrue(p.equipment.allStacks().any { it === watch })
    }
}

class EconomyTest {
    @Test fun buySellAndLevelGates() {
        val p = Profile.fresh()
        val money0 = p.roubles
        val bandage = Traders.MIRA.offers.first { it.def == Catalog.BANDAGE }
        assertEquals(null, Traders.buy(p, bandage))
        assertEquals(money0 - bandage.price, p.roubles)
        val strelok = Traders.GRAVIK.offers.first { it.def == Catalog.STRELOK }
        assertEquals("Needs level 5", Traders.buy(p, strelok))
        val watch = ItemStack(Catalog.WATCH); p.stash.add(watch)
        assertEquals("Gravik doesn't buy that", Traders.sell(p, Traders.GRAVIK, watch))
        val before = p.roubles
        assertEquals(null, Traders.sell(p, Traders.BROKER, watch))
        assertEquals(before + Words.roundPrice((Catalog.WATCH.price * 0.45f).toInt()), p.roubles)
        assertFalse(p.stash.contains(watch))
    }

    @Test fun moveBetweenStashAndLoadout() {
        val p = Profile.fresh()
        val rook = p.stash.items.first { it.stack.def == Catalog.ROOK }.stack
        // Primary slot is taken by the VK-74, so the shotgun goes into a bag or stays.
        val vk = p.loadout[Slot.PRIMARY]!!
        assertTrue(p.loadoutToStash(vk))
        assertTrue(p.stashToLoadout(rook))
        assertEquals(rook, p.loadout[Slot.PRIMARY])
        assertTrue(p.takeCash(7000))
        assertEquals(7000, p.loadout.carryGrids(true).sumOf { it.count(Catalog.MONEY) })
    }

    @Test fun raidOutcomeAndCharity() {
        val p = Profile.fresh()
        val carried = Equipment()
        carried.secure.add(ItemStack(Catalog.CRYPTO))
        carried.pockets.add(ItemStack(Catalog.MONEY, 5000))
        val m0 = p.roubles
        p.applyRaid(carried, survived = false, xpGained = 900, killCount = 1)
        assertEquals(1, p.deaths); assertEquals(2, p.level)
        assertEquals(m0 + 5000, p.roubles)
        assertTrue(p.loadout.secure.items.any { it.stack.def == Catalog.CRYPTO })
        p.roubles = 0; p.stash.clear()
        assertTrue(p.needsCharity())
        assertTrue(p.giveCharity())
        assertFalse(p.needsCharity())
        assertFalse(p.giveCharity())
    }

    @Test fun saveRoundTripKeepsNestedItemsAndState() {
        val p = Profile.fresh()
        p.roubles = 123_456; p.xp = 2500
        val rig = p.loadout[Slot.RIG]!!
        rig.grid!!.add(ItemStack(Catalog.KEY_OFFICE))
        p.loadout[Slot.ARMOR]!!.durability = 12.5f
        p.loadout[Slot.PRIMARY]!!.magCount = 7
        p.loadout.secure.add(ItemStack(Catalog.GPU))
        val text = ProfileCodec.encode(p)
        val q = ProfileCodec.decode(text)!!
        assertEquals(123_456L, q.roubles)
        assertEquals(3, q.level)
        assertEquals(7, q.loadout[Slot.PRIMARY]!!.magCount)
        assertEquals(12.5f, q.loadout[Slot.ARMOR]!!.durability, 0.01f)
        assertTrue(q.loadout[Slot.RIG]!!.grid!!.items.any { it.stack.def == Catalog.KEY_OFFICE })
        assertEquals(p.stash.items.size, q.stash.items.size)
        assertTrue(q.loadout.secure.items.any { it.stack.def == Catalog.GPU })
        assertEquals(text, ProfileCodec.encode(q))
        assertEquals(null, ProfileCodec.decode("garbage"))
    }
}

class ReviewFixTest {
    @Test fun failedPurchaseDoesNotLeakMergedAmmo() {
        val p = Profile.fresh()
        p.stash.clear()
        // Fill the stash: one partial ammo stack, then filler everywhere else.
        p.stash.add(ItemStack(Catalog.A9_FMJ, 50))
        while (p.stash.add(ItemStack(Catalog.CIGS, 5)) == 0) {}
        val offer = Traders.GRAVIK.offers.first { it.def == Catalog.A9_FMJ }
        val money = p.roubles
        assertEquals("Stash is full", Traders.buy(p, offer))
        assertEquals(50, p.stash.count(Catalog.A9_FMJ))
        assertEquals(money, p.roubles)
    }

    @Test fun cannotDropFilledBag() {
        val w = World(Brackwater.build(), Random(3))
        val pl = Actor(0, "You", Faction.PLAYER, 37.5f, 20.5f)
        Spawner.starterKit().forEach { pl.equipment.pickUp(it) }
        w.player = pl; w.addActor(pl)
        val rig = pl.equipment[Slot.RIG]!!
        assertFalse(rig.grid!!.isEmpty())
        assertFalse(w.putFromPlayer(rig))
        assertEquals(rig, pl.equipment[Slot.RIG])
    }
}

class CodeRabbitFixTest {
    private fun worldWithPlayer(x: Float = 37.5f, y: Float = 20.5f): Pair<World, Actor> {
        val w = World(Brackwater.build(), Random(5))
        val pl = Actor(0, "You", Faction.PLAYER, x, y)
        w.player = pl; w.addActor(pl)
        return w to pl
    }

    @Test fun tryAddRollsBackPartialMerge() {
        val g = Grid(1, 1)
        g.add(ItemStack(Catalog.A9_FMJ, Catalog.A9_FMJ.maxStack - 5))
        val extra = ItemStack(Catalog.A9_FMJ, 20)
        assertFalse(g.tryAdd(extra))
        assertEquals(Catalog.A9_FMJ.maxStack - 5, g.count(Catalog.A9_FMJ))
        assertEquals(20, extra.count)
    }

    @Test fun secureItemSurvivesFailedMoveToFullStash() {
        val p = Profile.fresh()
        while (p.stash.add(ItemStack(Catalog.CIGS, 5)) == 0) {}
        val drive = ItemStack(Catalog.WATCH)
        assertTrue(p.loadout.secure.add(drive) == 0)
        assertFalse(p.loadoutToStash(drive))
        assertTrue(p.loadout.secure.contains(drive))
    }

    @Test fun secureItemSurvivesFailedPutIntoFullCrate() {
        val (w, pl) = worldWithPlayer()
        val drive = ItemStack(Catalog.WATCH)
        pl.equipment.secure.add(drive)
        val box = LootBox(99, ContainerKind.values().first { it != ContainerKind.GROUND }, pl.x, pl.y).also { w.boxes += it }
        box.grid.clear(); while (box.grid.add(ItemStack(Catalog.CIGS, 5)) == 0) {}
        box.revealed = box.grid.items.size
        w.openBox = box
        assertTrue(box.fullySearched)
        assertFalse(w.putFromPlayer(drive))
        assertTrue(pl.equipment.secure.contains(drive))
    }

    @Test fun extractingOnTheLastTickIsNotMia() {
        val ex = Brackwater.build().extracts.first { it.kind == ExtractKind.ALWAYS }
        val (w, _) = worldWithPlayer(ex.cx, ex.cy)
        w.rollExtracts()
        w.time = w.raidLength - 0.001f
        w.extractingAt = w.map.extracts.first { it.id == ex.id }
        w.extractTimer = w.extractSeconds - 0.001f
        w.update(1f / 60f)
        assertTrue(w.status == RaidStatus.SURVIVED || w.status == RaidStatus.RUN_THROUGH)
    }

    @Test fun pmcExitsAreReachable() {
        val m = Brackwater.build()
        for (e in m.extracts.filter { it.kind == ExtractKind.ALWAYS }) {
            val s = m.nearestWalkable(30f, 40f)
            assertTrue(e.name, m.findPath(s.first.toInt(), s.second.toInt(), e.cx.toInt(), e.cy.toInt()).isNotEmpty())
        }
    }

    @Test fun bulletCannotStartPastAClosedDoor() {
        val (w, pl) = worldWithPlayer()
        // The gas station's locked back-room door; standing just west of it, the muzzle would sit inside the door tile.
        val d = w.map.door(24, 6)!!
        assertTrue(d.locked && !d.open)
        pl.x = 23.60f; pl.y = 6.5f; pl.aim = 0f
        val gun = ItemStack.loadedWeapon(Catalog.P9)
        pl.equipment.equip(gun); pl.activeSlot = Slot.HOLSTER
        val mag = gun.magCount
        pl.triggerHeld = true
        w.update(1f / 60f)
        assertTrue(gun.magCount < mag)
        w.bullets.forEach { assertTrue(it.x < d.x + 0.01f) }
    }
}

class SecureTransferTest {
    @Test fun failedMoveOutOfSecureRestoresEverything() {
        val w = World(Brackwater.build(), Random(6))
        val pl = Actor(0, "You", Faction.PLAYER, 37.5f, 20.5f)
        w.player = pl; w.addActor(pl)
        // Pockets only (no rig/backpack): fill them with a near-full money stack and filler.
        val max = Catalog.MONEY.maxStack
        pl.equipment.pockets.add(ItemStack(Catalog.MONEY, max - 10))
        while (pl.equipment.pockets.add(ItemStack(Catalog.CIGS, 5)) == 0) {}
        val cash = ItemStack(Catalog.MONEY, 100)
        pl.equipment.secure.add(cash)
        assertFalse(w.toggleSecure(cash))
        assertTrue(pl.equipment.secure.contains(cash))
        assertEquals(100, cash.count)
        assertEquals(max - 10, pl.equipment.pockets.count(Catalog.MONEY))
    }

    @Test fun moveOutOfSecureCanSplitAcrossBags() {
        val w = World(Brackwater.build(), Random(7))
        val pl = Actor(0, "You", Faction.PLAYER, 37.5f, 20.5f)
        w.player = pl; w.addActor(pl)
        assertTrue(pl.equipment.equip(ItemStack(Catalog.all.first { it.category == Category.RIG })))
        val max = Catalog.MONEY.maxStack
        // Each bag has 50 RUB of headroom in an existing stack and no free cells.
        for (g in pl.equipment.carryGrids()) {
            g.add(ItemStack(Catalog.MONEY, max - 50))
            while (g.add(ItemStack(Catalog.CIGS, 5)) == 0) {}
        }
        val cash = ItemStack(Catalog.MONEY, 100)
        pl.equipment.secure.add(cash)
        assertTrue(w.toggleSecure(cash))
        assertFalse(pl.equipment.secure.contains(cash))
        assertEquals(2 * max, pl.equipment.carryGrids().sumOf { it.count(Catalog.MONEY) })
    }
}

class CodecTruncationTest {
    @Test fun truncatedSaveIsRejected() {
        val text = ProfileCodec.encode(Profile.fresh())
        assertNotNull(ProfileCodec.decode(text))
        assertEquals(null, ProfileCodec.decode(text.substringBefore("\nend")))
    }
}
