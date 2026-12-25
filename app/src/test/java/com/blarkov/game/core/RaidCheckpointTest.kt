package com.blarkov.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** What a killed app leaves behind, whatever happened before it was killed. */
class RaidCheckpointTest {
    private var saved = ""
    private var kept = false
    private fun decoded() = ProfileCodec.decode(saved)!!

    /** Every thing in the save, by id. */
    private fun counts(p: Profile): Map<String, Int> {
        val out = HashMap<String, Int>()
        fun walk(s: ItemStack) { out.merge(s.def.id, s.count, Int::plus); s.grid?.items?.forEach { walk(it.stack) } }
        p.stash.items.forEach { walk(it.stack) }
        p.loadout.slots.values.forEach { walk(it) }
        p.loadout.pockets.items.forEach { walk(it.stack) }
        p.loadout.secure.items.forEach { walk(it.stack) }
        return out
    }

    /** A profile at the door with a bandage in the lockbox, and the raid it goes into. */
    private inner class Raid(raidsDone: Int) {
        val profile = Profile.fresh().also { it.raids = raidsDone; it.meal = 15; it.loadout.secure.add(ItemStack(Catalog.BANDAGE, 1)) }
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        val brought: Map<String, Int>
        val before: String
        val check: RaidCheckpoint
        init {
            profile.nextForecast(Brackwater.build(), Random(4))
            before = ProfileCodec.encode(profile)
            brought = counts(profile)
            val secure = profile.loadout.secure.items.toList()
            player.equipment.moveAllFrom(profile.loadout)
            profile.rememberFirstRaidGear(player.equipment)
            check = RaidCheckpoint(before, ProfileCodec.encodeLostRaid(profile, secure)) { s, k -> saved = s; kept = k }
            profile.forecast = null; profile.takeMeal()
        }
        /** Puts something found on the ground into the lockbox. */
        fun findIntoLockbox() {
            player.equipment.secure.add(ItemStack(Catalog.MONEY, 500).also { it.foundInRaid = true })
            check.lockbox(ProfileCodec.encodeLostRaid(profile, player.equipment.secure.items))
        }
    }

    @Test fun killedInTheBackgroundGivesBackExactlyWhatWasBroughtIn() {
        val r = Raid(raidsDone = 3)
        r.findIntoLockbox()
        r.check.away()
        assertTrue(kept)
        assertEquals("the save is the one from the door, forecast, meal and all", r.before, ProfileCodec.encode(decoded()))
    }

    @Test fun killedInFrontStillCostsTheKitButNotTheLockbox() {
        val r = Raid(raidsDone = 3)
        r.check.away(); r.check.back()
        r.findIntoLockbox()
        assertFalse(kept)
        val p = decoded()
        assertTrue(p.loadout.slots.isEmpty())
        assertEquals(1, p.loadout.secure.count(Catalog.BANDAGE))
        assertEquals(500, p.loadout.secure.count(Catalog.MONEY))
        assertEquals(4, p.raids)
    }

    @Test fun dyingOrLeavingCostsTheKitEvenIfTheAppIsPutAwayAtOnce() {
        val r = Raid(raidsDone = 3)
        r.check.decided(); r.check.away()
        assertFalse(kept)
        assertTrue(decoded().loadout.slots.isEmpty())
        val r2 = Raid(raidsDone = 3)
        r2.check.away(); r2.check.decided()
        assertFalse(kept)
        assertTrue(decoded().loadout.slots.isEmpty())
    }

    @Test fun afterTheRaidIsSavedNothingOverwritesIt() {
        val r = Raid(raidsDone = 3)
        r.check.close()
        saved = "the result"
        r.check.away(); r.check.back(); r.check.decided(); r.check.lockbox("x")
        assertEquals("the result", saved)
    }

    @Test fun noOrderOfEventsDoublesAnything() {
        val rng = Random(11)
        repeat(300) { n ->
            val r = Raid(raidsDone = n % 2) // 0 is the first raid, whose kit comes back once
            var found = 0
            repeat(rng.nextInt(1, 9)) {
                when (rng.nextInt(5)) {
                    0 -> r.check.away()
                    1 -> r.check.back()
                    2 -> if (found < 500) { r.findIntoLockbox(); found += 500 }
                    3 -> r.check.decided()
                    else -> { // moving brought things into the lockbox must not leave a second copy with the kit
                        val s = r.player.equipment.pockets.items.firstOrNull()?.stack ?: r.player.equipment[Slot.RIG]?.grid?.items?.firstOrNull()?.stack
                        if (s != null && r.player.equipment.secure.fits(s.w, s.h, 1, 1)) {
                            r.player.equipment.removeAnywhere(s)
                            r.player.equipment.secure.add(s)
                            r.check.lockbox(ProfileCodec.encodeLostRaid(r.profile, r.player.equipment.secure.items))
                        }
                    }
                }
                for ((id, have) in counts(decoded())) {
                    val most = (r.brought[id] ?: 0) + if (id == Catalog.MONEY.id) found else 0
                    assertTrue("run $n: $have of $id, brought ${r.brought[id]}", have <= most)
                }
            }
        }
    }
}
