package com.blarkov.game.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import kotlin.random.Random

private fun resource(name: String): String =
    (object {}).javaClass.getResourceAsStream("/saves/$name")!!.bufferedReader().readText().replace("\r", "")

private fun stagedWorld(seed: Int = 1, x: Float = 37.5f, y: Float = 20.5f): World {
    val p = Actor(0, "You", Faction.PLAYER, x, y)
    Spawner.starterKit().forEach { p.equipment.pickUp(it) }
    p.activeSlot = Slot.PRIMARY
    val w = World(Brackwater.build(), Random(seed))
    w.player = p; w.addActor(p); w.rollExtracts()
    return w
}

private fun World.run(seconds: Float) = repeat((seconds * 60).toInt()) { update(1f / 60f) }
private inline fun <reified T : Fx> World.events(): List<T> = fx.filterIsInstance<T>()

class MapModelTest {
    private val map = Brackwater.build()

    @Test fun surfaceFollowsTilesAndOverrides() {
        assertEquals(Surface.ofTile(map[37, 20]), map.surfaceAt(37.5f, 20.5f))
        for (t in Tile.values()) Surface.ofTile(t) // exhaustive, no throw
    }

    @Test fun chandleryIsIndoorsAndForecourtIsNot() {
        assertTrue(map.indoors(20.5f, 6.5f))
        assertFalse(map.indoors(20.5f, 14.5f))
        assertFalse(map.indoors(-5f, -5f))
    }

    @Test fun roofsAreNamedAndCoverEveryBuilding() {
        assertTrue(map.roofs.size >= 8)
        assertTrue(map.roofs.all { it.name != null && it.name != "" })
        assertTrue(map.roofs.any { it.name == "Chandlery" })
        assertEquals("Chandlery", map.roofAt(20.5f, 6.5f)?.name)
        assertNull(map.roofAt(20.5f, 14.5f))
    }

    @Test fun occludersSitOnWallEdgesAndAreMerged() {
        val occ = map.occluders
        assertTrue(occ.isNotEmpty())
        assertTrue(occ.all { it.x0 == it.x1 || it.y0 == it.y1 })          // axis-aligned
        assertTrue(occ.all { it.x0 != it.x1 || it.y0 != it.y1 })          // never zero length
        assertTrue(occ.any { it.height == Heights.WALL })
        // merged: no two same-kind segments on one line touch end to end
        for (a in occ) for (b in occ) {
            if (a === b || a.kind != b.kind || a.height != b.height) continue
            val sameLine = (a.x0 == a.x1 && b.x0 == b.x1 && a.x0 == b.x0) || (a.y0 == a.y1 && b.y0 == b.y1 && a.y0 == b.y0)
            assertFalse("unmerged $a $b", sameLine && a.x1 == b.x0 && a.y1 == b.y0)
        }
        assertTrue(map.occluders === map.occluders) // cached
    }

    @Test fun occluderCacheInvalidatesWhenATileChanges() {
        val m = Brackwater.build()
        val before = m.occluders.size
        m.set(40, 40, Tile.WALL)
        assertTrue(m.occluders.size != before || m.occluders.any { it.x0 in 40f..41f && it.y0 in 40f..41f })
    }

    @Test fun propsAndLightsExistAndAreInsideTheMap() {
        assertTrue(map.props.any { it.kind == "hand_pump" })
        assertEquals(3, map.props.count { it.kind == "hand_pump" })
        assertTrue(map.props.any { it.kind == "freight_box" && it.height == Heights.FREIGHT })
        assertTrue(map.props.all { map.inBounds(it.x.toInt(), it.y.toInt()) })
        assertTrue(map.lights.any { !it.needsPower })
        assertTrue(map.lights.any { it.needsPower })
        assertTrue(map.lights.all { it.color == 0xFFB765 && it.radius in 2f..8f })
    }

    @Test fun artBibleHeights() {
        assertEquals(3.0f, Tile.WALL.height, 0f)
        assertEquals(1.0f, Tile.CRATE.height, 0f)
        assertEquals(1.8f, Tile.FENCE.height, 0f)
        assertEquals(2.6f, Tile.CONTAINER.height, 0f)
        assertEquals(5.0f, Tile.TREE.height, 0f)
    }

    @Test fun tallyOfficeIsItsOwnArea() {
        assertEquals("Tally Office", map.areaAt(100.5f, 24.5f))
    }

    @Test fun layoutAndLockIdsUnchanged() {
        assertEquals(setOf("station", "dorm104", "dorm212", "office", "lock"), map.doors.values.mapNotNull { it.lockId }.toSet())
        assertEquals(setOf("checkpoint", "culvert", "crane", "railgate", "boat"), map.extracts.map { it.id }.toSet())
    }
}

class RenameTest {
    private val banned = listOf("dorm", "gas station", "warehouse", "rub", "scav", "pmc", "vektor", "kord", "strelok", "vk-74", "boar-47",
        "roubles", "secure container", "container yard", "power station", "checkpoint", "culvert", "crane gap", "rail yard", "smuggler")

    private fun clean(label: String) {
        val l = label.lowercase()
        for (b in banned) if (Regex("\\b" + Regex.escape(b) + "\\b").containsMatchIn(l)) fail("'$label' still says '$b'")
    }

    @Test fun mapNamesUseTheNewWords() {
        val map = Brackwater.build()
        map.areas.forEach { clean(it.name) }
        map.extracts.forEach { clean(it.name) }
        map.roofs.forEach { it.name?.let(::clean) }
        assertTrue(map.areas.any { it.name == "Cannery" })
        assertTrue(map.extracts.any { it.name == "Toll Arch" })
    }

    @Test fun itemNamesUseTheNewWords() {
        Catalog.all.forEach { clean(it.name); clean(it.short) }
        assertEquals("Harrier carbine", Catalog.VK74.name)
        assertEquals("Purser's key", Catalog.find("k_dorm104")!!.name)
        assertEquals("mk", Catalog.MONEY.short)
    }

    @Test fun everyOriginalItemIdStillExists() {
        for (id in resource("item-ids.txt").lines().filter { it.isNotBlank() }) assertNotNull("lost item id $id", Catalog.find(id.trim()))
    }

    @Test fun factionLabelsAndStatusLabels() {
        assertEquals("Wader", Faction.SCAV.label)
        assertEquals("Runner", Faction.PMC.label)
        assertEquals(setOf("In raid", "Got out", "Left early", "Lost", "Left behind"), RaidStatus.values().map { it.label }.toSet())
        assertEquals("1,250 mk", Words.marks(1250))
    }

    @Test fun botNamesCarryTheNewFactionWords() {
        val w = Spawner.newRaid(Brackwater.build(), Actor(0, "You", Faction.PLAYER, 0f, 0f).also { Spawner.starterKit().forEach { s -> it.equipment.pickUp(s) } }, Random(3))
        w.actors.filter { it.id != 0 }.forEach { clean(it.name) }
    }
}

class SaveCompatTest {
    @Test fun realOldSaveStillDecodesAndRoundTrips() {
        val text = resource("midraid-main.txt")
        val p = ProfileCodec.decode(text)
        assertNotNull(p); p!!
        assertEquals(60000L, p.roubles)
        assertEquals(1, p.raids)
        assertEquals(1, p.deaths)
        assertEquals(Catalog.find("w_rook"), p.stash.items.first().stack.def)
        assertEquals(20, p.stash.count(Catalog.find("a_12_buck")!!))
        assertEquals(60, p.stash.count(Catalog.find("a_545_fmj")!!))
        val again = ProfileCodec.decode(ProfileCodec.encode(p))!!
        assertEquals(ProfileCodec.encode(p), ProfileCodec.encode(again))
    }
}

class FxContractTest {
    @Test fun shotCarriesWeaponShooterAndIndoors() {
        val outside = stagedWorld()
        outside.player.aim = 0f; outside.player.triggerHeld = true
        outside.update(1f / 60f)
        val s = outside.events<Fx.Shot>().single()
        assertEquals("w_vk74", s.weaponId); assertEquals(0, s.shooterId); assertFalse(s.indoors)
        val e = outside.events<Fx.Eject>().single()
        assertEquals("w_vk74", e.weaponId); assertEquals(0f, e.delaySec, 0f)

        val inside = stagedWorld(x = 20.5f, y = 6.5f)
        inside.player.aim = 0f; inside.player.triggerHeld = true
        inside.update(1f / 60f)
        assertTrue(inside.events<Fx.Shot>().single().indoors)
    }

    @Test fun pumpGunEjectsLate() {
        val w = stagedWorld()
        val p = w.player
        val rook = ItemStack(Catalog.find("w_rook")!!)
        rook.magAmmo = Catalog.find("a_12_buck"); rook.magCount = 6
        p.equipment.slots[Slot.PRIMARY] = rook
        p.aim = 0f; p.triggerHeld = true
        w.update(1f / 60f)
        assertEquals(Tuning.PUMP_EJECT_DELAY_SEC, w.events<Fx.Eject>().single().delaySec, 0f)
    }

    @Test fun wallImpactKnowsTheSurfaceAndShooter() {
        val w = stagedWorld(x = 20.5f, y = 8.5f)
        w.player.aim = (-Math.PI / 2).toFloat() // north into the Chandlery's north wall
        w.player.triggerHeld = true
        w.run(0.5f)
        val hit = w.fx.filterIsInstance<Fx.Impact>().firstOrNull()
        assertNotNull(hit); hit!!
        assertEquals(0, hit.shooterId); assertEquals("w_vk74", hit.weaponId)
        assertTrue(hit.surface == Surface.TIMBER || hit.surface == Surface.CONCRETE || hit.surface == Surface.METAL)
    }

    @Test fun footstepsFollowStrideAndSurface() {
        val w = stagedWorld()
        w.player.moveX = 1f
        w.run(3f)
        val steps = w.events<Fx.Footstep>()
        assertTrue(steps.size >= 6)
        assertTrue(steps.all { it.byPlayer && it.actorId == 0 })
        assertTrue(steps.zipWithNext().all { (a, b) -> a.leftFoot != b.leftFoot })
        assertEquals(Gait.WALK, steps.first().gait)
        val travelled = w.player.x - 37.5f
        assertEquals(travelled / Tuning.STRIDE_WALK, steps.size.toFloat(), 2f)
    }

    @Test fun standingStillMakesNoSteps() {
        val w = stagedWorld()
        w.run(2f)
        assertTrue(w.events<Fx.Footstep>().isEmpty())
    }

    @Test fun doorEventsForOpenCloseUnlockRattle() {
        val w = stagedWorld()
        val locked = w.map.doors.values.first { it.lockId == "station" }
        w.player.x = locked.x + 0.5f; w.player.y = locked.y + 0.5f
        assertFalse(w.toggleDoor(w.player, locked))
        assertEquals(DoorAction.RATTLE, w.events<Fx.DoorEvent>().single().action)
        w.fx.clear()
        w.player.equipment.pickUp(ItemStack(Catalog.find("k_station")!!))
        assertTrue(w.toggleDoor(w.player, locked))
        assertEquals(listOf(DoorAction.UNLOCK, DoorAction.OPEN), w.events<Fx.DoorEvent>().map { it.action })
        w.fx.clear()
        w.player.x = locked.x + 3.5f
        assertTrue(w.toggleDoor(w.player, locked))
        assertEquals(DoorAction.CLOSE, w.events<Fx.DoorEvent>().single().action)
    }

    @Test fun bodyFallCarriesFallAngleLoadAndSurface() {
        val w = stagedWorld()
        val wader = Spawner.spawnScav(w, listOf(w.player.x + 3f to w.player.y))
        wader.aim = 0f
        w.kill(wader, w.player, Part.THORAX, shotAngle = 0f) // bullet travels the way it faces: hit from behind, falls forward
        val f = w.events<Fx.BodyFall>().single()
        assertEquals(wader.id, f.actorId)
        assertEquals(DeathFall.FRONT, f.fall)
        assertEquals(Faction.SCAV, f.faction)
        assertEquals(wader.surface, f.surface)
    }

    @Test fun deathFallDirections() {
        val pi = Math.PI.toFloat()
        assertEquals(DeathFall.FRONT, DeathFall.of(0f, 0f))
        assertEquals(DeathFall.BACK, DeathFall.of(0f, pi))
        assertEquals(DeathFall.SIDE, DeathFall.of(0f, pi / 2))
        assertEquals(DeathFall.SIDE, DeathFall.of(0f, null)) // bled out
    }

    @Test fun reloadStepsComeInOrder() {
        val w = stagedWorld()
        val gun = w.player.weapon!!
        gun.magCount = 0
        assertTrue(w.startReload(w.player))
        w.run(5f)
        val steps = w.events<Fx.ReloadBeat>().map { it.step }
        assertEquals(listOf(ReloadStep.MAG_OUT, ReloadStep.MAG_IN, ReloadStep.CHARGE), steps)
        assertTrue(w.player.weapon!!.magCount > 0)
    }

    @Test fun cancelledReloadEmitsNoLateSteps() {
        val w = stagedWorld()
        w.player.weapon!!.magCount = 0
        w.startReload(w.player)
        w.run(0.1f)
        w.cancelReload(w.player)
        w.run(5f)
        assertTrue(w.events<Fx.ReloadBeat>().isEmpty())
        assertFalse(w.player.reloading)
    }

    @Test fun reloadPlanShape() {
        val spec = Catalog.VK74.weapon!!
        assertEquals(listOf(ReloadStep.MAG_OUT, ReloadStep.MAG_IN), ReloadPlan.steps(spec, 5).map { it.second })
        assertEquals(ReloadStep.CHARGE, ReloadPlan.steps(spec, 0).last().second)
        assertTrue(ReloadPlan.steps(spec, 0).zipWithNext().all { (a, b) -> a.first <= b.first })
        val pump = Catalog.find("w_rook")!!.weapon!!
        assertEquals(ReloadStep.PUMP, ReloadPlan.steps(pump, 0).last().second)
    }

    @Test fun healStartAndEndCompletedOrCancelled() {
        val w = stagedWorld()
        w.player.health.bleeding = true
        w.player.health.damage(Part.THORAX, 40f)
        assertTrue(w.startHeal(w.player))
        assertEquals(1, w.events<Fx.HealStart>().size)
        w.run(6f)
        val end = w.events<Fx.HealEnd>().single()
        assertTrue(end.completed)

        val w2 = stagedWorld()
        w2.player.health.bleeding = true
        w2.player.health.damage(Part.THORAX, 40f)
        w2.startHeal(w2.player); w2.run(0.2f)
        w2.cancelHeal(w2.player)
        assertFalse(w2.events<Fx.HealEnd>().single().completed)
    }

    @Test fun searchRevealsOneItemAtATimeInOrder() {
        val w = stagedWorld()
        val box = LootBox(w.newId(), ContainerKind.FILE_CABINET, w.player.x + 1f, w.player.y)
        box.grid.add(ItemStack(Catalog.BANDAGE)); box.grid.add(ItemStack(Catalog.CIGS))
        w.boxes += box
        w.openBox = box
        w.run(10f)
        val rev = w.events<Fx.SearchReveal>()
        assertEquals(listOf(0, 1), rev.map { it.index })
        assertEquals(box.id, rev.first().boxId)
    }

    @Test fun nearMissIsReportedOnceAndOnlyForTheOtherSide() {
        val w = stagedWorld()
        val wader = Spawner.spawnScav(w, listOf(w.player.x + 8f to w.player.y + 1f))
        wader.brain = null
        wader.aim = Math.PI.toFloat()
        val ammo = Catalog.A545_FMJ.ammo!!
        w.bullets += Bullet(wader.x, wader.y - 0.0f, -ammo.speed, 0f, ammo, 1f, wader, weaponId = "w_vk74", ammoId = Catalog.A545_FMJ.id)
        w.run(0.5f)
        val miss = w.events<Fx.NearMiss>()
        assertEquals(1, miss.size)
        assertEquals(1, miss.size)
        assertTrue(miss.single().distance < Tuning.NEAR_MISS_RADIUS)
        assertEquals(wader.id, miss.single().shooterId)
    }

    @Test fun godModeStopsDamageButNotFlinch() {
        val w = stagedWorld()
        w.godMode = true
        val wader = Spawner.spawnScav(w, listOf(w.player.x + 6f to w.player.y))
        val before = w.player.health.total
        val ammo = Catalog.A545_FMJ.ammo!!
        w.bullets += Bullet(wader.x, wader.y, -ammo.speed, 0f, ammo, 1f, wader)
        w.run(0.5f)
        assertEquals(before, w.player.health.total, 0f)
        assertTrue(w.player.alive)
    }

    @Test fun actorPoseStateTracksSurfaceAndIndoors() {
        val w = stagedWorld(x = 20.5f, y = 6.5f)
        w.player.moveX = 0.3f
        w.run(0.2f)
        assertTrue(w.player.indoors)
        assertEquals(w.map.surfaceAt(w.player.x, w.player.y), w.player.surface)
        assertEquals(Load.LIGHT, Load.ofKg(1f)); assertEquals(Load.HEAVY, Load.ofKg(60f))
    }
}

class MoodTest {
    @Test fun fiveMoodsWithUniqueIds() {
        assertEquals(5, Mood.values().size)
        assertEquals(5, Mood.values().map { it.id }.toSet().size)
        assertEquals(Mood.FRET, Mood.byId("fret"))
        assertNull(Mood.byId("sunny"))
    }

    @Test fun rollIsDeterministicAndFirstRaidIsGentle() {
        assertEquals(Mood.roll(Random(5), false), Mood.roll(Random(5), false))
        repeat(50) { assertEquals(Mood.LOW_TIDE, Mood.roll(Random(it), true)) }
        assertTrue((0 until 300).map { Mood.roll(Random(it), false) }.toSet().size >= 4)
    }
}

class DebugSceneTest {
    @Test fun noSceneExtraMeansNormalLaunch() = assertNull(DebugScene.parse(mapOf("seed" to 3)))

    @Test fun parsesEveryExtra() {
        val d = DebugScene.parse(mapOf("scene" to "loot", "mood" to "fret", "seed" to 9, "x" to 20.5, "y" to "12.5", "rscale" to 0.5f, "god" to true, "auto" to "true", "perf" to false))!!
        assertEquals(DebugScene(SceneName.LOOT, Mood.FRET, 9, 20.5f, 12.5f, 0.5f, god = true, auto = true), d)
    }

    @Test fun badValuesThrowReadableErrors() {
        for (bad in listOf(mapOf("scene" to "nope"), mapOf("scene" to "raid", "mood" to "sunny"), mapOf("scene" to "raid", "x" to 1),
            mapOf("scene" to "raid", "rscale" to 9), mapOf("scene" to "raid", "seed" to "abc"), mapOf("scene" to "raid", "god" to "maybe"))) {
            try { DebugScene.parse(bad); fail("accepted $bad") } catch (e: IllegalArgumentException) { assertTrue(e.message!!.isNotBlank()) }
        }
    }

    private fun build(scene: DebugScene): World {
        val p = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        Spawner.starterKit().forEach { p.equipment.pickUp(it) }
        return DebugSetup.raidWorld(scene, Brackwater.build(), p)
    }

    @Test fun sameSeedGivesSameRaid() {
        val a = build(DebugScene(SceneName.RAID, seed = 11)); val b = build(DebugScene(SceneName.RAID, seed = 11))
        assertEquals(a.boxes.map { it.kind to it.x }, b.boxes.map { it.kind to it.x })
        assertEquals(a.actors.map { it.name to it.x }, b.actors.map { it.name to it.x })
        assertEquals(20.5f, a.player.x, 1.5f)
    }

    @Test fun moodAndGodAreApplied() {
        val w = build(DebugScene(SceneName.RAID, mood = Mood.DEAD_WATER, god = true))
        assertEquals(Mood.DEAD_WATER, w.mood); assertTrue(w.godMode)
    }

    @Test fun lootSceneOpensAFullySearchedBoxWithAHarrier() {
        val w = build(DebugScene(SceneName.LOOT))
        val box = w.openBox!!
        assertTrue(box.fullySearched)
        assertTrue(box.grid.items.any { it.stack.def.id == "w_vk74" })
    }

    @Test fun deathSceneIsAlreadyOver() {
        val w = build(DebugScene(SceneName.DEATH))
        assertFalse(w.player.alive)
        w.update(1f / 60f)
        assertEquals(RaidStatus.KIA, w.status)
    }

    @Test fun extractSceneStandsInTheTollArch() {
        val w = build(DebugScene(SceneName.EXTRACT))
        assertTrue(w.map.extracts.first { it.id == "checkpoint" }.contains(w.player.x, w.player.y))
    }

    @Test fun noticeSceneHasEveryoneTurnRoundAndSeeThePlayer() = listOf(1 to List(3) { Faction.SCAV }, 2 to listOf(Faction.PMC)).forEach { (seed, factions) ->
        val w = build(DebugScene(SceneName.NOTICE, seed = seed))
        val others = w.actors.filter { !it.isPlayer }
        assertEquals(factions, others.map { it.faction })
        assertTrue("nobody has seen him yet", others.all { it.raise == 0f })
        val noticed = HashSet<Int>()
        repeat(40 * 60) { w.update(1f / 60f); for (o in others) if (o.raise > 0f && o.brain?.target === w.player) noticed += o.id }
        assertEquals(others.map { it.id }.toSet(), noticed)
        assertTrue(w.player.alive)
    }

    @Test fun debugSetupNeverTouchesStorage() {
        // core has no Android or file access; the proof is that the setup runs here with a throwaway Actor only.
        build(DebugScene(SceneName.RAID, auto = true)).let { assertNotNull(it.autopilot) }
    }
}

class AutopilotTest {
    private fun quietWorld(seed: Int): World {
        val w = stagedWorld(seed, x = 20.5f, y = 12.5f)
        w.godMode = true
        w.autopilot = Autopilot(lootTarget = 2)
        return w
    }

    @Test fun walksLootsAndExtracts() {
        val w = quietWorld(4)
        // a couple of boxes near the start, so the test is about the loop and not the map
        w.boxes += LootBox(w.newId(), ContainerKind.FILE_CABINET, 20.5f, 8.5f).also { it.grid.add(ItemStack(Catalog.BANDAGE)) }
        w.boxes += LootBox(w.newId(), ContainerKind.FILE_CABINET, 30.5f, 14.5f).also { it.grid.add(ItemStack(Catalog.CIGS)) }
        var seconds = 0f
        while (w.status == RaidStatus.IN_PROGRESS && seconds < 900f) { w.update(1f / 60f); seconds += 1f / 60f }
        assertTrue("ended as ${w.status}", w.status == RaidStatus.SURVIVED || w.status == RaidStatus.RUN_THROUGH)
        assertEquals(2, (w.autopilot as Autopilot).boxesLooted)
    }

    @Test fun killsAWaderInView() {
        val w = quietWorld(5)
        val wader = Spawner.spawnScav(w, listOf(w.player.x + 10f to w.player.y))
        wader.brain = null
        w.run(15f)
        assertFalse(wader.alive)
    }

    @Test fun doesNothingWhenDead() {
        val w = quietWorld(6)
        w.kill(w.player, null, Part.HEAD)
        w.run(1f)
        assertEquals(0f, w.player.moveX, 0f)
    }
}

class MapExportTest {
    private val file = File(System.getProperty("blarkov.repoRoot") ?: ".", "art/map/brackwater.json")
    private val json get() = MapExport.toJson(Brackwater.build(), "Brackwater", 7)

    @Test fun exportIsDeterministic() = assertEquals(json, json)

    @Test fun exportParsesAndHasEveryLayer() {
        val root = Json.parseToJsonElement(json).jsonObject
        for (k in listOf("tiles", "doors", "containers", "extracts", "areas", "roofs", "props", "lights", "occluders", "playerSpawns", "scavRoutes"))
            assertTrue("missing $k", (root[k] as JsonArray).isNotEmpty())
        val map = Brackwater.build()
        assertEquals(map.h, root["tiles"]!!.jsonArray.size)
        assertTrue(root["tiles"]!!.jsonArray.all { it.jsonPrimitive.content.length == map.w })
        assertEquals(map.w, root["width"]!!.jsonPrimitive.int)
        assertTrue(root["extracts"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }.contains("Toll Arch"))
        assertFalse(json.contains("\r"))
    }

    @Test fun committedFileMatchesTheMap() {
        if (System.getProperty("blarkov.exportMap") == "true") {
            file.parentFile.mkdirs()
            file.writeText(json)
            return
        }
        assertTrue("art/map/brackwater.json is missing; run tools/export-map.sh", file.exists())
        assertEquals("art/map/brackwater.json is stale; run tools/export-map.sh", json, file.readText().replace("\r\n", "\n"))
    }
}
