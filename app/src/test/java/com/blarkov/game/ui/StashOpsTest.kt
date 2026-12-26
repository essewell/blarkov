package com.blarkov.game.ui

import com.blarkov.game.core.Arena
import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.BrainProfile
import com.blarkov.game.core.Catalog
import com.blarkov.game.core.ContainerKind
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Profile
import com.blarkov.game.core.RaidStatus
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Traders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StashOpsTest {
    private fun total(p: Profile) = p.stash.items.sumOf { it.stack.count.toLong() * 1000 + it.stack.def.id.hashCode() } +
        p.loadout.allStacks().sumOf { it.count.toLong() * 1000 + it.def.id.hashCode() }

    @Test fun tapMovesAStashItemOntoYouAndBackAgain() {
        val p = Profile.fresh()
        val bandage = p.stash.items.first { it.stack.def === Catalog.BANDAGE }.stack
        assertNull(StashOps.autoMove(p, bandage))
        assertFalse(p.stash.contains(bandage))
        assertTrue(p.loadout.allStacks().any { it === bandage })
        assertNull(StashOps.autoMove(p, bandage))
        assertTrue(p.stash.contains(bandage))
    }

    @Test fun droppingOnAFullSlotSwapsAndKeepsEverything() {
        val p = Profile.fresh()
        val before = total(p)
        val rook = p.stash.items.first { it.stack.def === Catalog.ROOK }.stack
        val worn = p.loadout[Slot.PRIMARY]
        assertNotNull(worn)
        assertNull(StashOps.drop(p, rook, Drop.OnSlot(Slot.PRIMARY)))
        assertSame(rook, p.loadout[Slot.PRIMARY])
        assertTrue("the old rifle went to the stash", p.stash.contains(worn!!))
        assertEquals(before, total(p))
    }

    @Test fun aWrongSlotRefusesAndLeavesTheItemWhereItWas() {
        val p = Profile.fresh()
        val before = total(p)
        val bandage = p.stash.items.first { it.stack.def === Catalog.BANDAGE }.stack
        val at = p.stash.items.first { it.stack === bandage }
        assertEquals(StashOps.WRONG_PLACE, StashOps.drop(p, bandage, Drop.OnSlot(Slot.PRIMARY)))
        assertTrue(p.stash.contains(bandage))
        assertEquals(at.x to at.y, p.stash.items.first { it.stack === bandage }.let { it.x to it.y })
        assertEquals(before, total(p))
    }

    @Test fun droppingOnATakenCellRefusesAndNothingMoves() {
        val p = Profile.fresh()
        val a = p.stash.items[0]; val b = p.stash.items[1]
        val before = total(p)
        val err = StashOps.drop(p, a.stack, Drop.Cell(StashOps.STASH, b.x, b.y))
        if (b.stack.def !== a.stack.def) assertNotNull(err)
        assertEquals(before, total(p))
        assertTrue(p.stash.contains(a.stack) && p.stash.contains(b.stack))
    }

    @Test fun sameRoundsMergeUpToTheStackLimit() {
        val p = Profile.fresh()
        p.stash.clear()
        val a = ItemStack(Catalog.A545_FMJ, 40); val b = ItemStack(Catalog.A545_FMJ, 40)
        p.stash.placeAt(a, 0, 0); p.stash.placeAt(b, 5, 0)
        assertNull(StashOps.drop(p, b, Drop.Cell(StashOps.STASH, 0, 0)))
        assertEquals(80, p.stash.items.sumOf { it.stack.count })
    }

    @Test fun sortKeepsEveryItemAndGroupsGunsFirst() {
        val p = SampleProfile.build(Brackwater.build(), 1)
        val before = p.stash.items.map { it.stack }.toSet()
        assertTrue(StashOps.sort(p))
        assertEquals(before, p.stash.items.map { it.stack }.toSet())
        assertEquals(com.blarkov.game.core.Category.WEAPON, p.stash.items.first { it.y == 0 && it.x == 0 }.stack.def.category)
    }

    @Test fun throwingAwayRemovesFromWhereverItIs() {
        val p = Profile.fresh()
        val s = p.stash.items.first().stack
        assertTrue(StashOps.throwAway(p, s)); assertFalse(p.stash.contains(s))
        val worn = p.loadout[Slot.PRIMARY]!!
        assertTrue(StashOps.throwAway(p, worn)); assertNull(p.loadout[Slot.PRIMARY])
    }

    @Test fun weightWordsFollowTheTuning() {
        assertEquals(StashOps.Load.FREE, StashOps.load(14.2f))
        assertEquals(StashOps.Load.HEAVY, StashOps.load(30f))
        assertEquals(StashOps.Load.OVERLOADED, StashOps.load(45f))
    }

    @Test fun comparingGearSaysWhichWayEachNumberGoes() {
        val soft = ItemStack(Catalog.VEST_SOFT); val police = ItemStack(Catalog.VEST_POLICE)
        val lines = StashOps.compare(police, soft)
        assertTrue(lines.isNotEmpty())
        assertEquals(StashOps.Verdict.BETTER, lines.first { it.label == "Armor class" }.verdict)
    }

    @Test fun sellingSeveralPaysTheSumAndRefusesWhatTheTraderWillNotTake() {
        val p = SampleProfile.build(Brackwater.build(), 1)
        val mira = Traders.MIRA
        val meds = p.stash.items.map { it.stack }.filter { mira.sellPrice(it) > 0 }.take(3)
        val gun = p.stash.items.map { it.stack }.first { it.def.category == com.blarkov.game.core.Category.WEAPON }
        val plan = SellPlan.of(p, mira, meds + gun)
        assertEquals(meds.size + (if (mira.sellPrice(gun) > 0) 1 else 0), plan.count)
        val cash = p.roubles
        val expected = plan.total
        assertEquals(plan.count, plan.execute(p))
        assertEquals(cash + expected, p.roubles)
        assertTrue(plan.label.startsWith("Sell ${plan.count} for "))
    }

    private fun fir(d: com.blarkov.game.core.ItemDef, n: Int = 1) = ItemStack(d, n).also { it.foundInRaid = true }

    @Test fun sellingBelowWhatATaskNeedsAsksFirst() {
        val p = Profile()
        com.blarkov.game.core.Tasks.accept(p, "t_bandage")   // wants three found bandages
        val have = List(4) { fir(Catalog.BANDAGE) }.onEach { p.stash.add(it) }
        assertFalse("one is spare", SellPlan.neededByTask(p, have[0]))
        assertTrue("the second is not", SellPlan.neededByTask(p, have[1], listOf(have[0])))
        assertTrue(SellPlan.of(p, Traders.MIRA, have.take(2)).needsAsking)
        assertFalse(SellPlan.neededByTask(p, ItemStack(Catalog.BANDAGE)))
    }

    @Test fun aRefusedSortPutsEveryRoundBack() {
        var refused = 0
        for (seed in 1..60) {
            val rng = kotlin.random.Random(seed); val p = Profile()
            repeat(6) { p.stash.placeAt(ItemStack(Catalog.A9_FMJ, 40), it, 0) }
            // Every gap gets something, so the stash is as full as it goes and packing big things first need not work out.
            val kinds = listOf(Catalog.BAG_RAID, Catalog.VEST_SOFT, Catalog.STRELOK, Catalog.RIG_CHEST, Catalog.VK74, Catalog.WATCH)
            for (y in 0 until p.stash.h) for (x in 0 until p.stash.w) kinds.shuffled(rng).sortedBy { it === Catalog.WATCH }.any { p.stash.placeAt(ItemStack(it).also { s -> s.rotated = rng.nextBoolean() }, x, y) }
            fun picture() = p.stash.items.map { listOf(it.stack.uid, it.stack.count, it.stack.rotated, it.x, it.y) }
            val before = picture()
            if (!StashOps.sort(p)) { refused++; assertEquals("seed $seed", before, picture()) }
        }
        assertTrue("no stash was awkward enough to refuse", refused > 0)
    }

    @Test fun anItemAnActiveTaskStillWantsAsksFirst() {
        val p = SampleProfile.build(Brackwater.build(), 1)
        val wanted = p.stash.items.map { it.stack }.filter { SellPlan.neededByTask(p, it) }
        // The sample has an active hand-in task whose items are found in raid; if it names one, the plan flags it.
        for (s in wanted) assertTrue(SellPlan.of(p, Traders.BROKER, listOf(s)).rows.all { it.neededByTask })
    }
}

class SellTapTest {
    private fun fir(d: com.blarkov.game.core.ItemDef, n: Int = 1) = ItemStack(d, n).also { it.foundInRaid = true }

    @Test fun theSecondStackOfWhatATaskNeedsAsksEvenThoughTheFirstWasSpare() {
        val p = Profile()
        com.blarkov.game.core.Tasks.accept(p, "t_bandage")   // three found bandages
        val have = List(4) { fir(Catalog.BANDAGE) }.onEach { p.stash.add(it) }
        val marked = ArrayList<ItemStack>()
        val asked = HashSet<ItemStack>()
        assertEquals(SellPlan.Tap.MARK, SellPlan.tap(p, Traders.MIRA, have[0], marked, asked)); marked += have[0]
        assertEquals("the second one is the one the task needs", SellPlan.Tap.ASK, SellPlan.tap(p, Traders.MIRA, have[1], marked, asked)); asked += have[1]
        assertEquals("after asking, the same tap marks", SellPlan.Tap.MARK, SellPlan.tap(p, Traders.MIRA, have[1], marked, asked))
        assertEquals(SellPlan.Tap.UNMARK, SellPlan.tap(p, Traders.MIRA, have[0], marked, asked))
    }

    @Test fun whatTheTraderWillNotTakeIsRefusedBeforeAnythingElse() {
        val p = Profile()
        val gun = ItemStack(Catalog.P9).also { p.stash.add(it) }
        assertEquals(SellPlan.Tap.REFUSE, SellPlan.tap(p, Traders.MIRA, gun, emptyList(), emptyList()))
    }
}

class PutFindsAwayTest {
    private fun fir(d: com.blarkov.game.core.ItemDef, n: Int = 1) = ItemStack(d, n).also { it.foundInRaid = true }

    private fun carrying(vararg s: ItemStack) = Profile.fresh().also { p -> p.loadout.pockets.items.toList().forEach { p.loadout.pockets.remove(it.stack) }; s.forEach { check(p.loadout.pockets.tryAdd(it)) } }

    /** Big things first, then smaller, so no cell is left: a one-by-two does not fit anywhere afterwards. */
    private fun fillStash(p: Profile) {
        for (d in listOf(Catalog.ROOK, Catalog.P9, Catalog.MEDKIT, Catalog.BANDAGE)) while (p.stash.tryAdd(ItemStack(d, 1))) { /* fill it */ }
    }

    @Test fun findsGoToTheStashAndBoughtThingsStayOnYou() {
        val bought = ItemStack(Catalog.BANDAGE, 2)
        val p = carrying(fir(Catalog.MEDKIT), bought, fir(Catalog.BANDAGE, 3))
        val lock = fir(Catalog.BANDAGE, 5).also { assertTrue(p.loadout.secure.tryAdd(it)) }
        val said = StashOps.putFindsAway(p)
        assertEquals("Put 2 finds in the stash.", said)
        assertTrue("the bought bandages stay", p.loadout.pockets.items.any { it.stack === bought })
        assertEquals(0, StashOps.findsOnYou(p).size)
        assertTrue("the lockbox is left alone", p.loadout.secure.items.any { it.stack === lock })
        assertEquals(0, StashOps.findsValue(p))
    }

    /** The whole way: he gives up in a fight, the player takes the gun off the ground, walks out, and puts it away at home. */
    @Test fun theGunOfAWaderWhoGaveUpIsAFindAtHome() {
        val a = (1..30).firstNotNullOf { seed ->
            val a = Arena(seed = seed); val him = a.bot(BrainProfile.SCAV, 25.5f, 15.5f, gun = Catalog.P9)
            a.player.x = 17.5f; a.run(1.5f)
            for (i in him.health.hp.indices) him.health.hp[i] = him.health.max[i] * 0.2f
            him.lastDamageTime = a.w.time; a.run(2f)
            a.takeIf { him.surrendered }
        }
        val box = a.w.boxes.first { it.kind == ContainerKind.GROUND && it.grid.items.any { s -> s.stack.def.weapon != null } }
        val gun = box.grid.items.first { it.stack.def.weapon != null }.stack
        a.w.openBox = box
        assertTrue(a.w.takeFromOpen(gun))
        val p = Profile.fresh()
        p.applyRaid(a.player.equipment, RaidStatus.SURVIVED, 0, a.w.log)
        assertTrue(StashOps.findsOnYou(p).any { it === gun })
        assertTrue("the deploy screen counts it", StashOps.findsValue(p) >= gun.totalValue())
        StashOps.putFindsAway(p)
        assertTrue("it is in the stash", p.stash.items.any { it.stack === gun })
        assertFalse(p.loadout.allStacks().any { it === gun })
        assertNull(DeployInfo.findsLine(p))
    }

    @Test fun aFullStashIsSaidPlainlyAndNothingIsLost() {
        val p = carrying(fir(Catalog.MEDKIT))
        fillStash(p)
        val before = p.loadout.pockets.items.size
        assertEquals(StashOps.STASH_FULL, StashOps.putFindsAway(p))
        assertEquals(before, p.loadout.pockets.items.size)
        assertEquals(1, StashOps.findsOnYou(p).size)
    }

    @Test fun someFitAndSomeStay() {
        val p = carrying(fir(Catalog.BANDAGE), fir(Catalog.MEDKIT))
        fillStash(p)
        // Room for one cell only: the bandage fits, the medkit (one by two) does not.
        p.stash.remove(p.stash.items.last().stack)
        val said = StashOps.putFindsAway(p)
        assertTrue(said, said.startsWith(StashOps.STASH_FULL) && said.contains("stay"))
        assertEquals(1, StashOps.findsOnYou(p).size)
    }

    @Test fun nothingFoundMeansNothingToDo() {
        val p = carrying(ItemStack(Catalog.BANDAGE, 2))
        assertEquals(StashOps.NOTHING_TO_PUT_AWAY, StashOps.putFindsAway(p))
        assertNull(DeployInfo.findsLine(p))
    }

    @Test fun theDeployScreenSaysHowMuchOfTheRiskWasFound() {
        val p = carrying(fir(Catalog.MEDKIT), ItemStack(Catalog.BANDAGE, 2))
        val line = DeployInfo.findsLine(p)
        assertNotNull(line)
        assertTrue(line!!, line.contains("of it is what you found"))
        assertEquals(Catalog.MEDKIT.price, StashOps.findsValue(p))
    }
}
