package com.blarkov.game.audio

import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Tile
import kotlin.math.floor

/** Which room the listener stands in, for reverb, room tone and rain. */
enum class Place(val reverb: ReverbPreset, val roomTone: String?) {
    ESTUARY(ReverbPreset.ESTUARY, null),
    STREET(ReverbPreset.STREET, null),
    BRICK(ReverbPreset.BRICK, "bed.int.brick"),
    TIN(ReverbPreset.TIN, "bed.int.tin"),
    TIMBER(ReverbPreset.TIMBER, "bed.int.timber"),
    STAIRWELL(ReverbPreset.STAIRWELL, "bed.int.stairwell");

    val indoors get() = roomTone != null

    companion object {
        private val DX = intArrayOf(1, -1, 0, 0)
        private val DY = intArrayOf(0, 0, 1, -1)
        private const val LOOK = 10
        /** Steel-roofed halls; their walls are brick but they ring like tin. Matches the door list in RaidAudio. */
        private val TIN_AREAS = setOf("Cold Store", "Cannery", "Pump House", "Freight Quay")

        /**
         * Indoors the nearest wall decides: timber walls make a timber room, freight steel a tin one, masonry a brick one,
         * and a roof no wider than four tiles a stairwell. Outdoors, walls close by on at least two sides make a street.
         */
        fun classify(map: GameMap, x: Float, y: Float): Place {
            val tx = floor(x).toInt(); val ty = floor(y).toInt()
            if (map.indoors(x, y)) {
                var best = Int.MAX_VALUE; var kind = Tile.WALL
                for (d in 0 until 4) {
                    var s = 1
                    while (s <= LOOK) {
                        val t = map[tx + DX[d] * s, ty + DY[d] * s]
                        if (t == Tile.WALL || t == Tile.WALL_WOOD || t == Tile.CONTAINER) { if (s < best) { best = s; kind = t }; break }
                        s++
                    }
                }
                if (kind == Tile.WALL_WOOD) return TIMBER
                val roof = map.roofAt(x, y)
                if (roof != null && minOf(roof.w, roof.h) <= 4) return STAIRWELL
                if (kind == Tile.CONTAINER || map.areaAt(x, y) in TIN_AREAS) return TIN
                return BRICK
            }
            var sides = 0
            for (d in 0 until 4) {
                for (s in 1..4) {
                    val t = map[tx + DX[d] * s, ty + DY[d] * s]
                    if (t == Tile.WALL || t == Tile.WALL_WOOD || t == Tile.CONTAINER) { sides++; break }
                }
            }
            return if (sides >= 2) STREET else ESTUARY
        }

        /** 0 to 1: how much water lies within [radius] tiles. */
        fun waterNear(map: GameMap, x: Float, y: Float, radius: Int = 6): Float {
            val tx = floor(x).toInt(); val ty = floor(y).toInt()
            var n = 0; var all = 0
            for (yy in ty - radius..ty + radius) for (xx in tx - radius..tx + radius) { all++; if (map[xx, yy] == Tile.WATER) n++ }
            return (n * 4f / all).coerceIn(0f, 1f)
        }
    }
}
