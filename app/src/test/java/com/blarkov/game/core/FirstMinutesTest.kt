package com.blarkov.game.core

import org.junit.Assert.assertTrue
import org.junit.Test

/** The first raid by autopilot: how soon there is a box to open, and how soon a man to see. */
class FirstMinutesTest {
    @Test fun aBoxSoonAndAManNotTooSoon() {
        val map = Brackwater.build()
        val boxAt = ArrayList<Float>(); val manAt = ArrayList<Float>()
        for (seed in 1..50) {
            var box = -1f; var man = -1f
            RaidSim.play(map, Kit.STARTER, seed, 0, probe = { w, _ ->
                if (box < 0f && w.openBox != null) box = w.time
                val p = w.player
                if (man < 0f && w.actors.any { it.alive && p.hostileTo(it) && ViewBox.sees(p, w.viewAspect, it.x, it.y) && w.map.hasLos(p.x, p.y, it.x, it.y) }) man = w.time
            }, probeEvery = 0.5f)
            boxAt += if (box < 0f) 999f else box; manAt += if (man < 0f) 999f else man
        }
        fun med(l: List<Float>) = l.sorted()[l.size / 2]
        println("FIRST MINUTES: median first box ${med(boxAt)} s, median first man ${med(manAt)} s; boxes ${boxAt.sorted()}; men ${manAt.sorted()}")
        assertTrue("first box ${med(boxAt)}", med(boxAt) < 45f)
        assertTrue("first man ${med(manAt)}", med(manAt) in 20f..100f)
    }
}

/** The first raid has a man on the player's screen soon enough for the aim lesson, whatever the player does with his first minute. */
class FirstManOnScreenTest {
    private enum class Way { STILL, STANDS_WHERE_HE_WOULD_COME_OUT, LOOTS_THE_CHANDLERY, WALKS_TO_THE_TOLL_ARCH }

    /** When the first hostile man in clear sight was on the screen, or [LIMIT_SEC] + 1 if he never was before the raid ended. */
    private fun firstMan(map: GameMap, seed: Int, way: Way): Float {
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        player.equipment.moveAllFrom(starterEquipment())
        player.activeSlot = Slot.PRIMARY
        val w = Spawner.newRaid(map, player, kotlin.random.Random(seed xor 0x5F3759DF), Forecast.roll(kotlin.random.Random(seed), map, 0, false))
        w.godMode = true
        w.autopilot = when (way) {
            Way.STILL -> null
            Way.STANDS_WHERE_HE_WOULD_COME_OUT -> { player.x = Tuning.FIRST_RAID_NEAR_ROUTE[0].first - 1.9f; player.y = Tuning.FIRST_RAID_NEAR_ROUTE[0].second; null }
            Way.LOOTS_THE_CHANDLERY -> Autopilot(rng = kotlin.random.Random(seed))
            Way.WALKS_TO_THE_TOLL_ARCH -> Autopilot(rng = kotlin.random.Random(seed), orders = listOf(
                Order("leave by checkpoint", at = { world -> world.map.extracts.first { it.id == "checkpoint" }.let { it.cx to it.cy } }, maxSec = 200f) { _, _ -> false },
            ))
        }
        while (w.status == RaidStatus.IN_PROGRESS && w.time < LIMIT_SEC) {
            w.update(1f / 60f)
            val p = w.player
            if (w.actors.any { it.alive && p.hostileTo(it) && ViewBox.sees(p, w.viewAspect, it.x, it.y) && w.map.hasLos(p.x, p.y, it.x, it.y) }) return w.time
        }
        ends += w.time
        return LIMIT_SEC + 1f
    }

    private val ends = ArrayList<Float>()

    @Test fun aManIsOnScreenByNinetySecondsWhateverThePlayerDoes() {
        val map = Brackwater.build()
        val seeds = 1..30
        val late = ArrayList<String>()
        for (way in Way.values()) {
            ends.clear()
            val times = seeds.map { firstMan(map, it, way) }.sorted()
            val over = times.count { it > LIMIT_SEC }
            println("FIRST MAN ON SCREEN ($way): median ${times[times.size / 2]} s, none by $LIMIT_SEC s in $over of ${times.size}; $times; raids that ended without one did so at ${ends.sorted().let { it.getOrNull(it.size / 2) }} s (median)")
            // The one who runs straight for the Toll Arch is out of the map in about half a minute; he is measured and reported, not held to the 90 s.
            if (way != Way.WALKS_TO_THE_TOLL_ARCH && over > MISSES_ALLOWED) late += "$way: $over of ${times.size}"
        }
        assertTrue("no man on screen by $LIMIT_SEC s: $late", late.isEmpty())
    }

    private companion object {
        const val LIMIT_SEC = 90f
        const val MISSES_ALLOWED = 1
    }
}
