package com.blarkov.game.core

import org.junit.Test

class StuckRepro {
    @Test fun repro() {
        val seed = System.getProperty("blarkov.repro")?.toIntOrNull() ?: return
        val kit = Kit.values()[(seed / 100_000)]
        val o = RaidSim.play(Brackwater.build(), kit, seed, 3, probe = { w, p ->
            if (w.time in 110f..210f) {
                val pl = w.player
                val near = w.actors.filter { it !== pl && it.alive && dist(it.x, it.y, pl.x, pl.y) < 14f }.joinToString { "${it.name}@${"%.0f".format(dist(it.x, it.y, pl.x, pl.y))}" }
                println("REPRO t=${w.time.toInt()} pos=${"%.1f".format(pl.x)},${"%.1f".format(pl.y)} area=${w.map.areaAt(pl.x, pl.y)} hp=${"%.0f".format(pl.health.total)} ${p.debug()} ${p.dbg2()} near=[$near] open=${w.openBox != null}/${w.openBody != null}")
            }
        }, probeEvery = 3f)
        println("REPRO result ${o.status} ${o.seconds} stuck=${o.stuck} ${o.stuckNote}")
    }
}
