package com.blarkov.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FirstRaidTest {
    private fun firstRaid(seed: Int, forecast: Forecast? = null): World {
        val map = Brackwater.build()
        val f = forecast ?: Forecast.roll(Random(seed), map, 0, false)
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        player.equipment.moveAllFrom(starterEquipment())
        player.activeSlot = Slot.PRIMARY
        return Spawner.newRaid(map, player, Random(seed), f)
    }

    @Test fun theFirstRaidIsLowTideWithItsWadersAndNoRunnersAtFirst() {
        val w = firstRaid(5)
        assertTrue(w.firstRaid)
        assertEquals(Mood.LOW_TIDE, w.mood)
        assertEquals(Tuning.FIRST_RAID_WADERS + 1, w.actors.count { it.faction == Faction.SCAV })
        assertEquals(0, w.actors.count { it.faction == Faction.PMC })
        assertTrue(w.map.extracts.filter { it.kind == ExtractKind.CHANCE }.all { w.extractOpen(it) })
        w.godMode = true
        repeat(((Tuning.FIRST_RAID_NO_RUNNERS_SEC + 5f) * 60).toInt()) { w.update(1f / 60f) }
        assertTrue(w.actors.count { it.faction == Faction.PMC } in 1..Tuning.FIRST_RAID_RUNNERS)
        assertTrue(w.actors.any { it.faction == Faction.PMC })
    }

    @Test fun laterRaidsAreNotFirstRaids() {
        val f = Forecast.roll(Random(1), Brackwater.build(), 1, false)
        assertFalse(f.first)
        assertFalse(firstRaid(9, f).firstRaid)
    }

    @Test fun everyLineIsShortAndPlain() {
        for (h in Hint.values()) {
            val words = h.line.split(" ").size
            assertTrue("${h.name} has $words words", words <= 12)
            assertFalse(h.name, h.line.contains("  "))
        }
        assertEquals(Hint.values().size, Hint.values().map { it.line }.toSet().size)
    }

    /** Plays the first raid with the autopilot and returns every line the Coach put up, in order. */
    private fun lines(seed: Int, enabled: Boolean = true): List<String> {
        val w = firstRaid(seed)
        w.autopilot = Autopilot(rng = Random(seed))
        val coach = Coach(enabled)
        val shown = ArrayList<String>()
        var last: String? = null
        while (w.status == RaidStatus.IN_PROGRESS && w.time < 900f) {
            w.update(1f / 60f); w.fx.clear()
            val now = coach.update(w, 1f / 60f)
            if (now != null && now != last) shown += now
            last = now
        }
        return shown
    }

    @Test fun eachLineComesOnceAndOnlyAHintAtATime() {
        var any = 0
        for (seed in 1..6) {
            val shown = lines(seed)
            assertEquals("seed $seed: $shown", shown.size, shown.toSet().size)
            assertTrue(shown.all { s -> Hint.values().any { it.line == s } })
            any += shown.size
        }
        assertTrue("the Coach said nothing in six raids", any > 6)
    }

    @Test fun turnedOffItSaysNothing() {
        assertTrue(lines(3, enabled = false).isEmpty())
    }

    @Test fun movesHintOnlyForAPlayerWhoStandsStill() {
        val w = firstRaid(2)
        val coach = Coach()
        repeat(60 * 2) { w.update(1f / 60f); coach.update(w, 1f / 60f) }
        assertEquals("the goal comes first", Hint.GOAL.line, coach.line)
        repeat(60 * 8) { w.update(1f / 60f); coach.update(w, 1f / 60f) }
        assertEquals(Hint.MOVE.line, coach.line)
        // the hint goes by itself, and is not repeated
        repeat(60 * 10) { w.update(1f / 60f); coach.update(w, 1f / 60f) }
        assertTrue(coach.given(Hint.MOVE))
        assertTrue(coach.line != Hint.MOVE.line)
    }

    @Test fun searchHintComesAtABoxAndTakeHintOnceItIsOpen() {
        val w = firstRaid(2)
        val coach = Coach()
        val box = w.boxes.first { it.kind != ContainerKind.GROUND }
        w.player.x = box.x; w.player.y = box.y + 0.5f
        coach.update(w, 1f / 60f)
        // the move hint is not due yet: the player is at the box at once
        repeat(200) { coach.update(w, 1f / 60f) }
        assertTrue(coach.given(Hint.SEARCH))
        assertFalse(coach.given(Hint.EXITS))
    }

    @Test fun theHurtHintJumpsTheQueue() {
        val w = firstRaid(4)
        val coach = Coach()
        repeat(120) { coach.update(w, 1f / 60f) }
        w.player.health.bleeding = true
        coach.update(w, 1f / 60f)
        assertEquals(Hint.HURT.line, coach.line)
    }

    @Test fun neverStartsOutsideTheFirstRaidOrAfterItEnds() {
        val w = firstRaid(7)
        val coach = Coach()
        w.status = RaidStatus.KIA
        assertNull(coach.update(w, 1f))
    }

    private fun lostRaid(p: Profile, carried: Equipment = Equipment()) = p.applyRaid(carried, RaidStatus.KIA, 0, RaidLog())

    @Test fun dyingInTheFirstRaidGivesTheGearBackOnce() {
        val p = Profile.fresh()
        val carried = Equipment().also { it.moveAllFrom(p.loadout) }
        val gun = carried[Slot.PRIMARY]!!
        p.rememberCarried(carried)
        // he dies with nothing left on him
        lostRaid(p)
        assertTrue(p.gearReturned)
        assertEquals(gun.def, p.loadout[Slot.PRIMARY]?.def)
        assertNotNull(p.loadout[Slot.ARMOR])
        // the second time is lost for good
        p.gearReturned = false
        val again = Equipment().also { it.moveAllFrom(p.loadout) }
        p.rememberCarried(again)
        lostRaid(p)
        assertFalse(p.gearReturned)
        assertNull(p.loadout[Slot.PRIMARY])
    }

    @Test fun survivingTheFirstRaidKeepsWhatHeHasAndReturnsNothing() {
        val p = Profile.fresh()
        val carried = Equipment().also { it.moveAllFrom(p.loadout) }
        p.rememberCarried(carried)
        p.applyRaid(carried, RaidStatus.SURVIVED, 0, RaidLog())
        assertFalse(p.gearReturned)
        assertNotNull(p.loadout[Slot.PRIMARY])
        assertEquals(1, p.raids)
    }

    @Test fun theLockboxIsNotCopiedBack() {
        val p = Profile.fresh()
        p.loadout.secure.add(ItemStack(Catalog.WATCH))
        val carried = Equipment().also { it.moveAllFrom(p.loadout) }
        p.rememberCarried(carried)
        // the secure container comes home by itself, so a rescue must not double it
        val secureBefore = carried.secure.items.size
        lostRaid(p, Equipment().also { it.secure.add(ItemStack(Catalog.WATCH)) })
        assertEquals(secureBefore, p.loadout.secure.items.size)
    }

    @Test fun hintsSettingSurvivesTheSave() {
        val p = Profile.fresh()
        assertTrue(p.hints)
        p.hints = false
        assertEquals(false, ProfileCodec.decode(ProfileCodec.encode(p))?.hints)
        assertEquals(true, ProfileCodec.decode(ProfileCodec.encode(Profile.fresh()))?.hints)
    }
}
