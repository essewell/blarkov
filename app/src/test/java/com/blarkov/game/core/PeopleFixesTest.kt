package com.blarkov.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Faults the second review of the joined game found in the first minutes of a new player's first raid. */
class FirstFightFixesTest {
    private val map = Brackwater.build()

    private fun firstRaid(seed: Int): World {
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        player.equipment.moveAllFrom(starterEquipment())
        player.activeSlot = Slot.PRIMARY
        return Spawner.newRaid(map, player, Random(seed), Forecast.roll(Random(seed), map, 0, false)).also { it.godMode = true }
    }

    @Test fun theWaderAFirstRaidSendsToMeetYouCarriesThePistol() {
        var met = 0
        for (seed in 1..200) {
            val w = firstRaid(seed)
            var t = 0f
            while (w.meetWader == null && t < Tuning.FIRST_RAID_NEAR_SEC + 10f) { w.update(1f / 30f); t += 1f / 30f }
            val m = w.meetWader ?: continue
            met++
            assertEquals("seed $seed", Catalog.P9, m.weapon?.def)
        }
        assertTrue("he came in most raids ($met of 200)", met > 150)
    }

    @Test fun otherWadersStillRollAnyGun() {
        val guns = (1..200).map { Spawner.spawnScav(firstRaid(it), listOf(30f to 10.5f)).weapon!!.def }.toSet()
        assertTrue("more than the pistol: $guns", guns.size > 2)
    }

    @Test fun aManWhoSeesYouInThePictureDoesNotStaySilentBehindHisCover() {
        var fighting = 0; var silent = 0; var firstBad = -1
        for (seed in 1..200) {
            val w = firstRaid(seed)
            val dt = 1f / 30f
            val quiet = HashMap<Int, Float>()
            var bad = false
            repeat((110f / dt).toInt()) {
                w.update(dt)
                for (a in w.actors) {
                    if (a.isPlayer || !a.alive || a.faction != Faction.SCAV || a.surrendered) continue
                    val inView = ViewBox.sees(w.player, w.viewAspect, a.x, a.y) && w.map.hasLos(w.player.x, w.player.y, a.x, a.y)
                    val fights = a.brain?.debugState()?.contains("target=You sees=true") == true
                    if (inView && fights) {
                        fighting++
                        val q = if (a.sinceShot < dt) 0f else (quiet[a.id] ?: 0f) + dt
                        quiet[a.id] = q
                        if (q > SILENT_LIMIT_SEC) bad = true
                    } else quiet.remove(a.id)
                }
            }
            if (bad) { silent++; if (firstBad < 0) firstBad = seed }
        }
        assertTrue("somebody fought in view (non-empty check, $fighting ticks)", fighting > 0)
        assertEquals("raids with a man in plain view who never fired for $SILENT_LIMIT_SEC s, first seed $firstBad", 0, silent)
    }

    /** A beginner who only stands there: the man he meets shows himself and shoots, or gives up; he does not dance about with an empty gun or stand behind a corner. */
    @Test fun theManYouMeetNeitherGoesSilentNorHidesForLong() {
        val open = ArrayList<Int>(); val hidden = ArrayList<Int>()
        val dt = 1f / 30f
        for (seed in 1..200) {
            val w = firstRaid(seed); val p = w.player
            var m: Actor? = null; var quiet = 0f; var silentSec = 0f; var hiddenSec = 0f
            repeat((110f / dt).toInt()) {
                w.update(dt); w.fx.clear()
                val him = m ?: w.meetWader.also { m = it } ?: return@repeat
                quiet = if (him.sinceShot < dt) 0f else quiet + dt
                if (!him.alive || him.brain?.mode != Mode.COMBAT || quiet < 5f || !ViewBox.sees(p, w.viewAspect, him.x, him.y)) return@repeat
                if (w.map.hasLos(p.x, p.y, him.x, him.y)) silentSec += dt else hiddenSec += dt
            }
            if (silentSec > 30f) open += seed
            if (hiddenSec > 30f) hidden += seed
        }
        assertTrue("silent in open view for over 30 s: $open", open.size <= 2)
        assertTrue("in the picture but hidden for over 30 s: $hidden", hidden.size <= 10)
    }

    /** The first man is a danger, not a sentence: of the beginners who only stand there about one in ten dies. */
    @Test fun aBeginnerWhoOnlyStandsThereMostlyLives() {
        val dead = (1..200).count { seed ->
            val w = firstRaid(seed); w.godMode = false
            while (w.status == RaidStatus.IN_PROGRESS && w.time < 110f) { w.update(DT); w.fx.clear() }
            !w.player.alive
        }
        assertTrue("$dead of 200 died", dead in 12..32)
    }

    private companion object { const val SILENT_LIMIT_SEC = 15f }
}

class OutOfRoundsTest {
    @Test fun aWaderWithNothingLeftToFireDropsHisGunAndGoes() {
        val a = Arena(); val him = a.bot(BrainProfile.SCAV, 30.5f, 15.5f)
        a.w.godMode = true
        him.equipment.pockets.clear(); him.equipment[Slot.RIG]?.grid?.clear(); him.weapon!!.magCount = 1
        assertTrue("he gives up once the last round is gone", a.runUntil(20f) { him.surrendered })
        assertTrue(a.w.boxes.any { b -> b.kind == ContainerKind.GROUND && b.grid.items.any { it.stack.def.weapon != null } })
    }

    @Test fun aWaderWithRoundsInHisPocketFightsOn() {
        val a = Arena(); val him = a.bot(BrainProfile.SCAV, 30.5f, 15.5f)
        a.w.godMode = true; him.weapon!!.magCount = 1
        a.run(12f)
        assertFalse(him.surrendered)
    }
}

class HurtBehindACrateTest {
    /** He sees the player over the crate and the player sees him, but no bullet passes: he may get his breath back there, not stay. */
    @Test fun aHurtManDoesNotCrouchInViewForTheRestOfTheRaid() {
        val stayed = (1..20).filter { seed ->
            val a = Arena(seed = seed); a.w.godMode = true
            a.wall(24, 13, 24, 18, Tile.CRATE)
            a.player.x = 14.5f
            val him = a.bot(BrainProfile.SCAV, 26.5f, 15.5f)
            a.run(1.5f)
            for (i in him.health.hp.indices) him.health.hp[i] = him.health.max[i] * 0.45f
            him.lastDamageTime = a.w.time
            a.run(15f); a.w.fx.clear()
            a.run(25f)
            him.alive && !him.surrendered && a.shotsBy(him).isEmpty()
        }
        assertEquals("seeds where he never fired again: $stayed", 0, stayed.size)
    }
}

class SurrenderedGunIsAFindTest {
    @Test fun aGunAWaderGivesUpIsFoundInRaidWhenYouTakeIt() {
        val (a, _) = (1..30).map { seed ->
            val ar = Arena(seed = seed); val bo = ar.bot(BrainProfile.SCAV, 25.5f, 15.5f)
            ar.player.x = 17.5f; ar.run(1.5f)
            for (i in bo.health.hp.indices) bo.health.hp[i] = bo.health.max[i] * 0.2f
            bo.lastDamageTime = ar.w.time; ar.run(2f)
            ar to bo
        }.first { it.second.surrendered }
        val box = a.w.boxes.first { it.kind == ContainerKind.GROUND && it.grid.items.any { s -> s.stack.def.weapon != null } }
        val gun = box.grid.items.first { it.stack.def.weapon != null }.stack
        assertTrue(gun.foundInRaid)
        a.w.openBox = box
        assertTrue(a.w.takeFromOpen(gun))
        assertTrue(a.player.equipment.allStacks().any { it === gun && it.foundInRaid })
    }

    @Test fun whatThePlayerDropsHimselfStaysWhatItWas() {
        val a = Arena()
        val mine = ItemStack(Catalog.BANDAGE)
        a.w.dropOnGround(1f, 1f, mine, a.player.id)
        assertFalse(mine.foundInRaid)
    }
}
