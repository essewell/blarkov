package com.blarkov.game.render

import com.blarkov.game.core.Brackwater
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The shipped map pictures cover the whole map: MapChunks draws a checkerboard for every chunk it cannot load. */
class BakedMapTest {
    private val map = Brackwater.build()
    private val dir = File("src/main/assets/map")
    private val tiles = MapChunks.TILES
    private val cols = (map.w + tiles - 1) / tiles
    private val rows = (map.h + tiles - 1) / tiles

    @Test fun everyGroundChunkIsThere() {
        val missing = mutableListOf<String>()
        for (cy in 0 until rows) for (cx in 0 until cols) for (layer in listOf("ground_a", "ground_s")) {
            if (!File(dir, "$layer/${cx}_$cy.webp").isFile) missing += "$layer/${cx}_$cy"
        }
        assertTrue("missing: $missing", missing.isEmpty())
    }

    @Test fun everyChunkAnyRoofTouchesIsThere() {
        val missing = mutableListOf<String>()
        for (cy in 0 until rows) for (cx in 0 until cols) {
            val touched = map.roofs.any { it.x < (cx + 1) * tiles && it.x + it.w > cx * tiles && it.y < (cy + 1) * tiles && it.y + it.h > cy * tiles }
            if (touched) for (layer in listOf("roof_a", "roof_s")) if (!File(dir, "$layer/${cx}_$cy.webp").isFile) missing += "$layer/${cx}_$cy"
        }
        assertTrue("missing: $missing", missing.isEmpty())
    }

    @Test fun picturesStayUnderTheSizeBudget() {
        val bytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        assertTrue("assets/map is ${bytes / 1_000_000} MB", bytes < 45_000_000)
    }
}
