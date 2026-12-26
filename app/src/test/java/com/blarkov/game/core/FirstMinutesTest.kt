package com.blarkov.game.core

import kotlin.math.abs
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
                if (man < 0f && w.actors.any { it.alive && p.hostileTo(it) && abs(it.x - p.x) <= Tuning.VIEW_HALF_W && abs(it.y - p.y) <= Tuning.VIEW_HALF_H && w.map.hasLos(p.x, p.y, it.x, it.y) }) man = w.time
            }, probeEvery = 0.5f)
            boxAt += if (box < 0f) 999f else box; manAt += if (man < 0f) 999f else man
        }
        fun med(l: List<Float>) = l.sorted()[l.size / 2]
        println("FIRST MINUTES: median first box ${med(boxAt)} s, median first man ${med(manAt)} s; boxes ${boxAt.sorted()}; men ${manAt.sorted()}")
        assertTrue("first box ${med(boxAt)}", med(boxAt) < 45f)
        assertTrue("first man ${med(manAt)}", med(manAt) in 60f..100f)
    }
}
