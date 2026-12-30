package com.blarkov.game.render

/**
 * Where an exit leaves the map by a road, the rails or a yard: a rectangle in tiles, just outside the border, that shows a row of the
 * `paths` picture (art/edge.py) and is lost in the grass by [run] tiles out.
 */
class EdgePath(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val row: Float, val run: Float) {
    /** It leaves to the west or the east. */
    val alongX get() = x1 <= 0f || y0 > 0f

    companion object {
        /** Tiles from the top of the picture to its bottom, and where each kind of ground starts. */
        const val ROWS = 16f
        private const val RAILS = 0f
        private const val ROAD = 2.5f
        private const val SLAB = 8.5f
        /** Of Brackwater, 110 x 80 tiles. The Storm Drain goes under the ground and the punt leaves by water, so neither has one. */
        val ALL = listOf(
            EdgePath(-10f, 60.3f, 0f, 65.8f, ROAD, 9f),
            EdgePath(110f, 60f, 116f, 65.8f, SLAB, 5f),
            EdgePath(110f, 65.8f, 122f, 68.3f, RAILS, 11f),
            EdgePath(98.5f, -5f, 106.5f, 0f, SLAB, 4.5f),
        )
    }
}
