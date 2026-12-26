package com.blarkov.game.ui

import com.blarkov.game.core.Actor
import com.blarkov.game.core.Catalog
import com.blarkov.game.core.Equipment
import com.blarkov.game.core.Profile
import com.blarkov.game.core.RaidLog
import com.blarkov.game.core.Faction
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Part
import com.blarkov.game.core.RaidStatus
import com.blarkov.game.raid.KillerInfo
import com.blarkov.game.raid.RaidResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class ResultTextTest {
    private fun result(status: RaidStatus, killer: KillerInfo? = null, exit: String? = null, timedOut: Boolean = false) =
        RaidResult(status, 18 * 60 + 40, 100, emptyList(), null, null, Actor(0, "You", Faction.PLAYER, 0f, 0f), 0, exitName = exit, killer = killer, timedOut = timedOut)

    @Test fun theExitAndTheTimeAreSaidWhenYouGetOut() {
        assertEquals("By the Storm Drain, 18:40", ResultText.how(result(RaidStatus.SURVIVED, exit = "Storm Drain")))
        assertEquals("By the Toll Arch, 18:40", ResultText.how(result(RaidStatus.RUN_THROUGH, exit = "Toll Arch")))
    }

    @Test fun whoWithWhatFromWhereAndWhereItHit() {
        val k = KillerInfo("Boar", "harrier", 14.2f, 0f, "Head")
        val line = ResultText.killerLine(k)
        assertTrue(line, line.startsWith("Boar"))
        assertTrue(line, line.endsWith("from the east, 14 m. Head."))
        assertEquals("Bled out.", ResultText.killerLine(KillerInfo("Blood loss", "", 0f, 0f, "")))
    }

    @Test fun theWaterCameInOnlyWhenTheTimeRanOut() {
        assertEquals("The water came in.", ResultText.how(result(RaidStatus.MIA, timedOut = true)))
        assertEquals("You left it all behind.", ResultText.how(result(RaidStatus.MIA)))
    }

    @Test fun directionsTurnTowardTheSouth() {
        assertEquals("east", ResultText.direction(0f))
        assertEquals("south", ResultText.direction(PI.toFloat() / 2))
        assertEquals("west", ResultText.direction(PI.toFloat()))
        assertEquals("north", ResultText.direction(-PI.toFloat() / 2))
        assertEquals("north-east", ResultText.direction(-PI.toFloat() / 4))
    }

    @Test fun theHitPartIsFoundByItsLabel() {
        assertEquals(Part.HEAD, ResultText.part("Head"))
        assertEquals(Part.LLEG, ResultText.part("L leg"))
        assertEquals(null, ResultText.part(""))
    }

    @Test fun lostAndLeftBehindAreLost() {
        assertTrue(ResultText.lost(result(RaidStatus.KIA)))
        assertTrue(ResultText.lost(result(RaidStatus.MIA)))
        assertFalse(ResultText.lost(result(RaidStatus.RUN_THROUGH)))
    }

    @Test fun theFirstLossListsWhatGravikBroughtBackAndNotWhatWasFoundOrCarried() {
        val p = Profile.fresh()
        val carried = Equipment().also { it.moveAllFrom(p.loadout) }
        val taken = ResultText.items(carried.allStacks()).map { it.id }.sorted()
        p.rememberCarried(carried)
        // he found a watch, and dies with it on him
        val dead = Equipment().also { e -> e.pickUp(ItemStack(Catalog.WATCH).also { it.foundInRaid = true }) }
        val lost = ResultText.items(dead.allStacks())
        p.applyRaid(Equipment(), RaidStatus.KIA, 0, RaidLog())
        val rescued = ResultText.home(p.loadout).filterNot { it.lockbox }
        assertEquals(taken, rescued.map { it.id }.sorted())
        val d = ResultData(result(RaidStatus.KIA).copy(gearReturned = true), emptyList(), lost, 0, 0, rescued)
        assertEquals(listOf(Catalog.WATCH.id), d.stayed.map { it.id })
        assertEquals(listOf("Brought back", "Stayed in Brackwater", "Came home in the lockbox"), ResultText.rows(d).map { it.first })
    }

    @Test fun aPackAndWhatIsInItAreNotCountedTwice() {
        val pack = ItemStack(Catalog.A9_FMJ, 30)
        val items = ResultText.items(listOf(pack), emptyList())
        assertEquals(pack.totalValue(), items.single().value)
        assertEquals(30, items.single().count)
    }

    @Test fun experienceFillsTheLevelItIsIn() {
        val a = ResultText.xp(0, 400)
        assertEquals(1, a.levelBefore); assertEquals(1, a.levelAfter)
        assertEquals(0.5f, a.fracAfter, 0.001f)
        val up = ResultText.xp(700, 900)
        assertEquals(1, up.levelBefore); assertEquals(2, up.levelAfter)
        assertEquals(0f, up.fracBefore, 0f)
        assertTrue(up.fracAfter > 0f && up.fracAfter < 0.2f)
    }

    @Test fun everyThingIsLaidOutBeforeTheCountingStops() {
        fun things(n: Int, lockbox: Boolean = false) = List(n) { HomeItem("m_kit", "Medkit", 1, 0.4f, 100, false, lockbox) }
        val dead = ResultData(result(RaidStatus.KIA), home = things(2, lockbox = true), lost = things(11), xpBefore = 0, xpAfter = 0)
        assertTrue(thingBeat(2 + 11 - 1) <= lastBeat(dead, tasks = 0))
        val full = ResultData(result(RaidStatus.SURVIVED), home = things(60), lost = emptyList(), xpBefore = 0, xpAfter = 0)
        assertTrue(thingBeat(60 - 1) <= lastBeat(full, tasks = 0))
    }
}
