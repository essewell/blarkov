package com.blarkov.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

private fun oldSave(name: String): String =
    (object {}).javaClass.getResourceAsStream("/saves/$name")!!.bufferedReader().readText().replace("\r", "")

private fun rich(): Profile = Profile.fresh().also { it.roubles = 1_000_000 }

private fun give(p: Profile, d: ItemDef, n: Int, fir: Boolean = false) {
    var left = n
    while (left > 0) { val t = minOf(left, d.maxStack); p.stash.add(ItemStack(d, t).also { it.foundInRaid = fir }); left -= t }
}

class ItemsTest {
    @Test fun newItemsExistWithTheirFinalIds() {
        listOf("k_lock", "v_tidebook", "v_bell", "v_eelskins", "v_ledger", "v_sextant", "v_rope", "v_lamp", "f_flask", "m_splint").forEach {
            assertNotNull(it, Catalog.find(it))
        }
        assertEquals("Chart recorder", Catalog.GPU.name); assertEquals("Punched code cards", Catalog.CRYPTO.name)
        assertEquals("Relay board", Catalog.BOARD.name); assertEquals("Barometer", Catalog.SCANNER.name)
        assertEquals(120_000, Catalog.GPU.price); assertEquals(160_000, Catalog.SCANNER.price)
    }

    @Test fun flaskGivesStaminaAndSplintMendsALimb() {
        val w = World(Brackwater.build(), Random(1))
        val a = Actor(0, "You", Faction.PLAYER, 10f, 10f); w.player = a; w.addActor(a)
        a.stamina = 20f
        val flask = ItemStack(Catalog.FLASK); a.equipment.pickUp(flask)
        w.useItem(flask)
        repeat(120) { w.update(1f / 60f) }
        assertTrue(a.stamina >= 59f)
        a.health.damage(Part.LLEG, 70f)
        assertTrue(a.health.blacked(Part.LLEG))
        val splint = ItemStack(Catalog.SPLINT); a.equipment.pickUp(splint)
        w.useItem(splint)
        repeat(300) { w.update(1f / 60f) }
        assertFalse(a.health.blacked(Part.LLEG))
    }

    @Test fun aKitIsNotWastedWhenItWouldNotHelp() {
        val w = World(Brackwater.build(), Random(1))
        val a = Actor(0, "You", Faction.PLAYER, 10f, 10f); w.player = a; w.addActor(a)
        val kit = ItemStack(Catalog.MEDKIT); a.equipment.pickUp(kit)
        w.useItem(kit)
        assertFalse(a.healing)
        a.health.damage(Part.THORAX, 20f)
        w.useItem(kit)
        assertTrue(a.healing)
    }

    @Test fun tasksCanBeFoundWhereTheyAreMeantToBe() {
        val map = Brackwater.build()
        val found = HashSet<String>()
        repeat(200) { s ->
            val w = Spawner.newRaid(map, Actor(0, "You", Faction.PLAYER, 0f, 0f), Random(s))
            for (b in w.boxes) for (i in b.grid.items) found += i.stack.def.id
        }
        for (id in listOf("v_scanner", "v_ledger", "v_eelskins", "v_rope", "v_lamp", "f_flask", "m_splint", "v_bell", "v_sextant")) assertTrue(id, id in found)
    }
}

class KeeperTest {
    @Test fun keepersStandTogetherAndFightEveryoneElse() {
        fun a(f: Faction) = Actor(1, "x", f, 0f, 0f)
        assertFalse(a(Faction.KEEPER).hostileTo(a(Faction.KEEPER)))
        for (f in listOf(Faction.PLAYER, Faction.SCAV, Faction.PMC)) {
            assertTrue(a(Faction.KEEPER).hostileTo(a(f))); assertTrue(a(f).hostileTo(a(Faction.KEEPER)))
        }
        assertFalse(a(Faction.SCAV).hostileTo(a(Faction.SCAV)))
    }
}

class StaminaTest {
    @Test fun drainRisesWithLoadAndRunningOutLocksSprint() {
        assertEquals(12f, Stamina.drainPerSec(0f), 0.01f)
        assertEquals(26f, Stamina.drainPerSec(40f), 0.01f)
        assertTrue(Stamina.regenPerSec(Tuning.LOAD_FREE_KG + 1) < Stamina.regenPerSec(0f))
        val a = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        var out = false
        repeat(60 * 9) { if (Stamina.update(a, true, 1f / 60f)) out = true }
        assertTrue(out); assertTrue(a.breathless); assertFalse(a.sprinting)
        repeat(60 * 4) { Stamina.update(a, false, 1f / 60f) }
        assertFalse(a.breathless); assertTrue(a.stamina >= Tuning.STAMINA_RECOVER_AT)
    }

    @Test fun sprintingIsFasterAndOnlyWhenHeld() {
        fun dist(held: Boolean): Float {
            val w = World(Brackwater.build(), Random(1))
            val a = Actor(0, "You", Faction.PLAYER, 37.5f, 20.5f); w.player = a; w.addActor(a)
            a.moveX = 1f; a.sprintHeld = held
            repeat(60) { w.update(1f / 60f) }
            return a.x - 37.5f
        }
        assertTrue(dist(true) > dist(false) * 1.2f)
    }
}

class HideoutTest {
    @Test fun upgradeTakesMarksAndItemsAndTellsWhatIsMissing() {
        val p = Profile.fresh(); p.roubles = 0
        assertTrue(p.hideout.upgrade(p, Station.SHELVES)!!.startsWith("Not enough marks"))
        p.roubles = 100_000
        assertTrue(p.hideout.upgrade(p, Station.SHELVES)!!.startsWith("Missing in the stash"))
        assertEquals(100_000, p.roubles)
        give(p, Catalog.BOLTS, 2); give(p, Catalog.ROPE, 1)
        assertNull(p.hideout.upgrade(p, Station.SHELVES))
        assertEquals(85_000, p.roubles); assertEquals(0, p.stash.count(Catalog.BOLTS))
        assertEquals(50, p.stash.h)
    }

    @Test fun lockboxGrowsAndComesHomeWithTheLoadout() {
        val p = rich(); give(p, Catalog.BOLTS, 2); give(p, Catalog.CHAIN, 1); give(p, Catalog.CRYPTO, 1)
        assertNull(p.hideout.upgrade(p, Station.STRONGBOX))
        assertEquals(3, p.loadout.secure.w); assertEquals(2, p.loadout.secure.h)
        val a = Actor(0, "You", Faction.PLAYER, 0f, 0f); a.equipment.moveAllFrom(p.loadout)
        assertEquals(3, a.equipment.secure.w)
        p.applyRaid(a.equipment, true, 0, 0)
        assertEquals(3, p.loadout.secure.w)
    }

    @Test fun costsFollowTheDesign() {
        assertEquals(15_000, Hideout.cost(Station.RADIO, 1).marks); assertEquals(120_000, Hideout.cost(Station.BENCH, 3).marks)
        assertEquals(listOf(Catalog.GPU to 1), Hideout.cost(Station.RADIO, 3).items)
        assertEquals(listOf(Catalog.FUEL to 2), Hideout.cost(Station.STOVE, 3).items)
    }

    @Test fun benchRepairsAndPacksRounds() {
        val p = rich()
        val vest = ItemStack(Catalog.VEST_POLICE); vest.durability = 0f; p.stash.add(vest)
        assertEquals("Build the bench first.", Bench.repair(p, vest))
        give(p, Catalog.BOLTS, 20); give(p, Catalog.WIRES, 20); give(p, Catalog.BOARD, 5)
        repeat(2) { assertNull(p.hideout.upgrade(p, Station.BENCH)) }
        val before = p.roubles
        assertEquals(Math.ceil(Catalog.VEST_POLICE.price * 0.45), Bench.repairCost(p, vest)!!.toDouble(), 1.0)
        assertNull(Bench.repair(p, vest))
        assertTrue(p.roubles < before); assertEquals(Catalog.VEST_POLICE.armor!!.maxDurability, vest.durability, 0.01f)
        assertEquals("It needs nothing.", Bench.repair(p, vest))
        val opt = Bench.packOptions().first { it.from === Catalog.A9_FMJ }
        give(p, Catalog.A9_FMJ, 60)
        assertNull(Bench.pack(p, opt))
        assertEquals(30, p.stash.count(Catalog.A9_AP)); assertEquals(0, p.stash.count(Catalog.A9_FMJ))
    }

    @Test fun mealGivesStaminaOnce() {
        val p = rich()
        assertTrue(Stove.eat(p)!!.contains("cold"))
        give(p, Catalog.FUEL, 3); give(p, Catalog.LAMP, 1); assertNull(p.hideout.upgrade(p, Station.STOVE))
        assertTrue(Stove.eat(p)!!.contains("Nothing to cook"))
        give(p, Catalog.CANNED, 2)
        assertNull(Stove.eat(p)); assertEquals(15, p.meal)
        assertNotNull(Stove.eat(p))
        assertEquals(15, p.takeMeal()); assertEquals(0, p.meal)
    }

    @Test fun radioReadsAsMuchAsItsLevel() {
        val f = Forecast(1, Mood.EBB_RAIN, setOf("culvert"), true, 0)
        val h = Hideout()
        assertNull(h.radio(f).mood)
        h.setLevel(Station.RADIO, 1); assertEquals(Mood.EBB_RAIN, h.radio(f).mood); assertNull(h.radio(f).openChanceExits)
        h.setLevel(Station.RADIO, 3); assertEquals(true, h.radio(f).keeperOut)
    }
}

class ForecastTest {
    private val map = Brackwater.build()

    @Test fun firstRaidIsAlwaysTheSame() {
        val f = Forecast.roll(Random(5), map, 0, false)
        assertEquals(Mood.LOW_TIDE, f.mood); assertEquals(0, f.spawnIndex); assertTrue("culvert" in f.openChanceExits); assertFalse(f.keeperOut)
    }

    @Test fun deployingUsesWhatTheRadioSaid() {
        val f = Forecast(77, Mood.EBB_RAIN, emptySet(), true, 2)
        val w = Spawner.newRaid(map, Actor(0, "You", Faction.PLAYER, 0f, 0f), Random(1), f)
        assertEquals(Mood.EBB_RAIN, w.mood); assertTrue(w.keeperOut)
        val culvert = map.extracts.first { it.id == "culvert" }
        assertFalse(w.extractOpen(culvert))
        assertEquals(map.playerSpawns[2].first, w.player.x, 1.5f)
        // The same forecast builds the same raid.
        val w2 = Spawner.newRaid(map, Actor(0, "You", Faction.PLAYER, 0f, 0f), Random(999), f)
        assertEquals(w.boxes.map { it.kind to it.grid.items.map { i -> i.stack.def.id } }, w2.boxes.map { it.kind to it.grid.items.map { i -> i.stack.def.id } })
    }

    @Test fun keeperWalksWhileTheTaskIsActive() {
        repeat(20) { assertTrue(Forecast.roll(Random(it), map, 5, true).keeperOut) }
        assertFalse(Forecast.roll(Random(1), map, 1, false).keeperOut)
        // the forecast the player already sees is cached, so accepting must replace it
        repeat(20) { seed ->
            val p = Profile.fresh(); p.raids = 5
            Tasks.all.take(9).forEach { p.taskLog.states[it.id] = TaskState(it.id, TaskStatus.DONE, IntArray(it.objectives.size)) }
            p.forecast = (seed..seed + 400).map { Forecast.roll(Random(it), map, 5, false) }.first { !it.keeperOut }
            assertNull(Tasks.accept(p, "t_slack"))
            assertTrue(p.nextForecast(map).keeperOut)
        }
    }
}

class TasksTest {
    private fun alive(p: Profile, log: RaidLog, carried: Equipment = Equipment()) = p.applyRaid(carried, RaidStatus.SURVIVED, 0, log)
    private fun dead(p: Profile, log: RaidLog) = p.applyRaid(Equipment(), RaidStatus.KIA, 0, log)

    @Test fun twelveTasksAndTheOrderTheyOpenIn() {
        assertEquals(12, Tasks.all.size)
        val p = Profile.fresh()
        assertEquals(setOf("t_firstout", "t_shelves", "t_bandage"), Tasks.all.filter { Tasks.isOpen(p, it) }.map { it.id }.toSet())
        assertEquals("Not open yet.", Tasks.accept(p, "t_waders"))
        assertNull(Tasks.accept(p, "t_firstout"))
        assertEquals("Not finished yet.", Tasks.complete(p, "t_firstout"))
        alive(p, RaidLog())
        assertNull(Tasks.complete(p, "t_firstout"))
        assertTrue(Tasks.isOpen(p, Tasks.get("t_waders")!!))
        assertEquals(5_000L, p.roubles - Profile.fresh().roubles)
        assertEquals(60, p.stash.count(Catalog.A545_FMJ) - 60)
    }

    @Test fun everyTaskHasTwoSentenceLinesAndRealItems() {
        for (t in Tasks.all) {
            for (line in listOf(t.offer, t.waiting, t.done)) assertTrue("${t.id}: $line", line.count { it == '.' || it == '?' || it == '!' } <= 3)
            t.reward.items.forEach { assertNotNull(it.first, Catalog.find(it.first)) }
            t.objectives.filterIsInstance<Objective.HandIn>().forEach { assertNotNull(Catalog.find(it.itemId)) }
        }
    }

    @Test fun searchingOnlyCountsIfYouGetOut() {
        val p = Profile.fresh(); Tasks.accept(p, "t_shelves")
        val log = RaidLog().also { for (i in 1..4) it.noteSearched(i, "Chandlery"); it.noteSearched(1, "Chandlery") }
        assertEquals(4, log.searchedByArea["Chandlery"])
        val changes = dead(p, log)
        assertTrue(changes.isEmpty()); assertEquals(0, Tasks.progress(p, Tasks.get("t_shelves")!!, 0))
        alive(p, log); assertEquals(4, Tasks.progress(p, Tasks.get("t_shelves")!!, 0))
        val ch = alive(p, RaidLog().also { for (i in 10..15) it.noteSearched(i, "Chandlery") })
        assertEquals(6, ch.single().after); assertTrue(ch.single().readyToHandIn)
        assertNull(Tasks.complete(p, "t_shelves")); assertTrue(p.xp >= 200)
    }

    @Test fun killsCountEvenIfYouDie() {
        val p = Profile.fresh(); p.taskLog.states["t_waders"] = TaskState("t_waders", TaskStatus.ACTIVE, IntArray(1))
        val log = RaidLog(); repeat(4) { log.kills += KillRecord("Wader", Faction.SCAV, "w_p9", "Eel Huts", 10f, Part.THORAX) }
        log.kills += KillRecord("Runner", Faction.PMC, "w_p9", null, 5f, Part.HEAD)
        dead(p, log)
        assertEquals(4, Tasks.progress(p, Tasks.get("t_waders")!!, 0))
    }

    @Test fun runnerTaskWantsOneKillByAHeronOrRook() {
        val p = Profile.fresh(); p.taskLog.states["t_runner"] = TaskState("t_runner", TaskStatus.ACTIVE, IntArray(2))
        val log = RaidLog(); repeat(3) { log.kills += KillRecord("R", Faction.PMC, "w_p9", null, 5f, Part.HEAD) }
        alive(p, log)
        assertFalse(Tasks.isMet(p, Tasks.get("t_runner")!!))
        alive(p, RaidLog().also { it.kills += KillRecord("R", Faction.PMC, "w_strelok", null, 60f, Part.HEAD) })
        assertTrue(Tasks.isMet(p, Tasks.get("t_runner")!!))
    }

    @Test fun visitExitAndCarryTasks() {
        val p = Profile.fresh()
        fun active(id: String) { val t = Tasks.get(id)!!; p.taskLog.states[id] = TaskState(id, TaskStatus.ACTIVE, IntArray(t.objectives.size)) }
        active("t_hostel"); active("t_wheel"); active("t_heavy"); active("t_eel")
        val log = RaidLog().also {
            it.areasVisited += listOf("Seamen's Hostel, north house", "Seamen's Hostel, south house"); it.wheelTurned = true
            it.exitId = "railgate"; it.carriedKg = 36f
        }
        alive(p, log)
        for (id in listOf("t_hostel", "t_wheel", "t_heavy")) assertTrue(id, Tasks.isMet(p, Tasks.get(id)!!))
        assertFalse(Tasks.isMet(p, Tasks.get("t_eel")!!))
        val eq = Equipment(); eq.pockets.add(ItemStack(Catalog.EELSKINS, 2))
        alive(p, RaidLog().also { it.exitId = "boat" }, eq)
        assertTrue(Tasks.isMet(p, Tasks.get("t_eel")!!))
    }

    @Test fun handInNeedsFoundInRaidItemsAndTakesThem() {
        val p = Profile.fresh(); Tasks.accept(p, "t_shelves"); Tasks.accept(p, "t_bandage")
        // Bought bandages do not count; the starter stash has two plus a kit, none found.
        assertEquals(0, Tasks.progress(p, Tasks.get("t_bandage")!!, 0))
        give(p, Catalog.BANDAGE, 3, fir = true); p.stash.add(ItemStack(Catalog.MEDKIT).also { it.foundInRaid = true })
        assertTrue(Tasks.isMet(p, Tasks.get("t_bandage")!!))
        val before = p.stash.count(Catalog.BANDAGE)
        assertNull(Tasks.complete(p, "t_bandage"))
        assertEquals(before - 3, p.stash.count(Catalog.BANDAGE)); assertEquals(1, p.stash.count(Catalog.SURGERY))
        assertEquals("Already settled.", Tasks.complete(p, "t_bandage"))
    }

    @Test fun lastPageIsLoreAndStashFullUndoesTheHandIn() {
        val p = Profile.fresh()
        Tasks.all.take(9).forEach { p.taskLog.states[it.id] = TaskState(it.id, TaskStatus.DONE, IntArray(it.objectives.size)) }
        assertTrue(Tasks.isOpen(p, Tasks.get("t_slack")!!)); assertNull(Tasks.accept(p, "t_slack"))
        p.taskLog.state("t_slack")!!.progress[0] = 1
        give(p, Catalog.TIDEBOOK, 1, fir = true)
        while (p.stash.add(ItemStack(Catalog.WATCH)) == 0) { /* until full */ }
        assertEquals("Stash is full.", Tasks.complete(p, "t_slack"))
        assertEquals("the hand-in came back", 1, p.countFir(Catalog.TIDEBOOK)); assertFalse("last_page" in p.lore)
        assertEquals(TaskStatus.ACTIVE, p.taskLog.state("t_slack")!!.status)
        p.stash.items.filter { it.stack.def === Catalog.WATCH }.forEach { p.stash.remove(it.stack) }
        assertNull(Tasks.complete(p, "t_slack")); assertTrue("last_page" in p.lore)
        assertEquals(1, p.stash.count(Catalog.KESTREL)); assertEquals(0, p.stash.count(Catalog.TIDEBOOK))
    }

    @Test fun standingOrdersOpenAfterOneTaskPerTraderAndFillOnce() {
        val p = rich()
        assertNull(Tasks.standingOrder(p, "gravik"))
        for (id in listOf("t_firstout", "t_bandage", "t_shelves")) p.taskLog.states[id] = TaskState(id, TaskStatus.DONE, IntArray(2))
        val o = Tasks.standingOrder(p, "gravik")!!
        assertEquals(o, Tasks.standingOrder(p, "gravik"))
        assertEquals((o.item.price * 1.6f * o.count).toInt(), o.marks)
        assertTrue(Tasks.fillOrder(p, "gravik")!!.startsWith("Needs"))
        give(p, o.item, o.count); val m = p.roubles
        assertNull(Tasks.fillOrder(p, "gravik")); assertEquals(m + o.marks, p.roubles)
        assertNull(Tasks.standingOrder(p, "gravik"))
        p.applyRaid(Equipment(), true, 0, 0)
        assertNotNull(Tasks.standingOrder(p, "gravik"))
    }
}

class SaveTest {
    private fun roundTrip(p: Profile) = ProfileCodec.decode(ProfileCodec.encode(p))!!

    @Test fun newStateRoundTrips() {
        val p = Profile.fresh(); p.roubles = 777
        p.hideout.setLevel(Station.SHELVES, 2); p.hideout.setLevel(Station.STRONGBOX, 3); p.applyHideout()
        p.meal = 25; p.lore += "last_page"
        p.forecast = Forecast(42, Mood.EBB_RAIN, setOf("culvert"), true, 3)
        Tasks.accept(p, "t_firstout")
        p.taskLog.state("t_firstout")!!.progress[0] = 1
        p.taskLog.states["t_hostel"] = TaskState("t_hostel", TaskStatus.DONE, intArrayOf(1))
        p.taskLog.filledOrders += "mira"
        p.stash.add(ItemStack(Catalog.ROPE, 2).also { it.foundInRaid = true })
        val q = roundTrip(p)
        assertEquals(2, q.hideout.level(Station.SHELVES)); assertEquals(60, q.stash.h); assertEquals(4, q.loadout.secure.w)
        assertEquals(25, q.meal); assertTrue("last_page" in q.lore); assertEquals(p.forecast, q.forecast)
        assertEquals(1, q.taskLog.state("t_firstout")!!.progress[0]); assertTrue(q.taskLog.isDone("t_hostel"))
        assertTrue("mira" in q.taskLog.filledOrders)
        assertEquals(2, q.stash.countFir(Catalog.ROPE))
        assertEquals(ProfileCodec.encode(p), ProfileCodec.encode(q))
    }

    @Test fun biggerStashAndLockboxItemsSurvive() {
        val p = Profile.fresh(); p.hideout.setLevel(Station.SHELVES, 3); p.hideout.setLevel(Station.STRONGBOX, 3); p.applyHideout()
        assertTrue(p.stash.placeAt(ItemStack(Catalog.BANDAGE), 5, 65)); p.loadout.secure.add(ItemStack(Catalog.WATCH)); p.loadout.secure.add(ItemStack(Catalog.CHAIN))
        val q = roundTrip(p)
        assertEquals(1, q.stash.items.count { it.y == 65 }); assertEquals(2, q.loadout.secure.items.size)
    }

    @Test fun oldSaveStillLoadsAndRoundTrips() {
        val text = oldSave("midraid-main.txt")
        val p = ProfileCodec.decode(text)!!
        assertEquals(Hideout.STASH_ROWS_BASE, p.stash.h); assertNull(p.forecast); assertEquals(0, p.taskLog.states.size)
        assertEquals(p.xp, roundTrip(p).xp)
        assertEquals(ProfileCodec.encode(p), ProfileCodec.encode(roundTrip(p)))
    }

    @Test fun truncatedAndForeignSavesAreRefused() {
        val text = ProfileCodec.encode(Profile.fresh())
        assertNull(ProfileCodec.decode(text.substringBeforeLast("end")))
        assertNull(ProfileCodec.decode("hello\n" + text))
    }

    @Test fun unknownIdsAreSkippedWithTheirChildren() {
        val text = ProfileCodec.encode(Profile.fresh()).replace("hideout 0 0 0 0 0", "hideout 1 1 1 1 1 9 9").replace("\nend", """
task t_from_the_future ACTIVE 1,2
task t_firstout MAYBE 1
forecast 1 no_such_mood 0 0 -
lore page_two
end""")
        val p = ProfileCodec.decode(text)!!
        assertEquals(1, p.hideout.level(Station.SHELVES)); assertEquals(0, p.taskLog.states.size); assertNull(p.forecast); assertTrue("page_two" in p.lore)
    }

    @Test fun childrenOfAnUnknownItemAreNotPutInTheWrongParent() {
        val base = ProfileCodec.encode(Profile.fresh())
        val bad = base.replace("\nstash\n", "\nstash\nitem 0 0 0 x_unknown 1 0 1.0 0 - 0\nitem 1 0 0 v_watch 1 0 1.0 0 - 0\n")
        val p = ProfileCodec.decode(bad)!!
        assertEquals(ProfileCodec.decode(base)!!.stash.items.size, p.stash.items.size)
    }

    @Test fun lostRaidSaveKeepsOnlyTheLockboxAndLeavesTheProfileAlone() {
        val p = Profile.fresh(); p.forecast = Forecast(1, Mood.EBB_RAIN, emptySet(), false, 0); p.meal = 15
        val a = Actor(0, "You", Faction.PLAYER, 0f, 0f); val secureItem = ItemStack(Catalog.WATCH)
        a.equipment.secure.add(secureItem); val secure = a.equipment.secure.items.toList()
        a.equipment.moveAllFrom(p.loadout)
        val raids = p.raids
        val q = ProfileCodec.decode(ProfileCodec.encodeLostRaid(p, secure))!!
        assertEquals(raids + 1, q.raids); assertEquals(1, q.deaths); assertEquals(1, q.loadout.secure.items.size)
        assertNull(q.forecast); assertEquals(0, q.meal); assertTrue(q.loadout.slots.isEmpty())
        assertEquals(raids, p.raids); assertNotNull(p.forecast); assertEquals(15, p.meal); assertTrue(p.loadout.secure.isEmpty())
    }
}

class RaidLogTest {
    @Test fun worldLogsAreasSearchesAndKills() {
        val w = World(Brackwater.build(), Random(1))
        val a = Actor(0, "You", Faction.PLAYER, 37.5f, 20.5f); w.player = a; w.addActor(a); w.rollExtracts()
        w.update(1f / 60f)
        assertEquals(w.map.areaAt(a.x, a.y)?.let { listOf(it) } ?: emptyList<String>(), w.log.areasVisited.toList())
        val v = Actor(5, "Wader", Faction.SCAV, 40f, 20.5f); w.addActor(v)
        w.kill(v, a, Part.HEAD, weaponId = "w_p9")
        val k = w.log.kills.single()
        assertEquals("w_p9", k.weaponId); assertEquals(Faction.SCAV, k.faction); assertEquals(Part.HEAD, k.part); assertTrue(k.distance > 2f)
    }

    @Test fun ripplesShowSoundsOutOfSightOnly() {
        val w = World(Brackwater.build(), Random(1))
        val a = Actor(0, "You", Faction.PLAYER, 37.5f, 20.5f); w.player = a; w.addActor(a)
        val t = RippleTracker()
        w.fx += Fx.Bark(9, 37.5f, 20.5f + 1f, BarkKind.SPOTTED)   // next to you: seen, not a ripple
        w.fx += Fx.Bark(9, 37.5f + 16f, 20.5f, BarkKind.HEARD)
        t.consume(w, 0)
        val r = t.snapshot()
        assertEquals(1, r.size); assertEquals(0f, r[0].direction, 0.05f); assertEquals(RippleKind.BARK, r[0].kind)
        t.advance(Tuning.RIPPLE_LIFE_SEC + 0.1f)
        assertTrue(t.snapshot().isEmpty())
    }
}
