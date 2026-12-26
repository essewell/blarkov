package com.blarkov.game.core

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewBoxTest {
    @Test fun aManOffTheScreenDoesNotShootAndClosesIn() {
        for (seed in 1..40) {
            val a = Arena(seed = seed)
            val b = a.bot(BrainProfile.PMC, 18.5f, 15.5f, gun = Catalog.VK74)
            var blind = 0
            var closed = false
            var seen = 0
            a.run(15f) { _ ->
                val onScreen = abs(b.x - a.player.x) <= Tuning.VIEW_HALF_W + 1f && abs(b.y - a.player.y) <= Tuning.VIEW_HALF_H + 1f
                val n = a.shotsBy(b).size
                if (onScreen) closed = true else if (n > seen) blind += n - seen
                seen = n
            }
            assertEquals("seed $seed: shots from off the screen", 0, blind)
            assertTrue("seed $seed: he never came onto the screen", closed)
        }
    }

    @Test fun theFirstRaidSendsOneRunnerAndOneWaderInSightOfTheStart() {
        val map = Brackwater.build()
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        player.equipment.moveAllFrom(starterEquipment())
        player.activeSlot = Slot.PRIMARY
        val w = Spawner.newRaid(map, player, kotlin.random.Random(3), Forecast.roll(kotlin.random.Random(3), map, 0, false))
        assertEquals(Tuning.FIRST_RAID_RUNNERS, w.runnersLeft)
        val near = w.actors.filter { it.faction == Faction.SCAV && dist(it.x, it.y, player.x, player.y) in Tuning.FIRST_RAID_NEAR_MIN..Tuning.FIRST_RAID_NEAR_MAX }
        assertEquals(1, near.size)
        assertEquals(Tuning.FIRST_RAID_WADERS + 1, w.actors.count { it.faction == Faction.SCAV })
        assertTrue("fewer than two boxes in the Chandlery", w.boxes.count { map.areaAt(it.x, it.y) == "Chandlery" } >= 2)
    }
}
