package com.blarkov.game.rendering

import android.content.res.Resources
import android.graphics.*
import androidx.compose.ui.graphics.toArgb
import com.blarkov.game.config.ColorPalette
import com.blarkov.game.config.GameConfig
import com.blarkov.game.game.map.MapData
import kotlin.random.Random

/**
 * Renders the tile map with procedural textures.
 * Each tile type has a unique multi-shape drawing function.
 * Only renders visible tiles (culling) for performance.
 */
class MapRenderer(resources: Resources) {

    // Paint objects reused to avoid allocation in render loop
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    // Random seeded by tile position for deterministic procedural textures
    private fun tileRandom(tx: Int, ty: Int): Random = Random(tx * 7919 + ty * 104729)

    fun renderMap(canvas: Canvas, cameraX: Float, cameraY: Float, viewW: Float, viewH: Float, tileSize: Float) {
        val halfViewTilesX = (viewW / tileSize / 2).toInt() + 2
        val halfViewTilesY = (viewH / tileSize / 2).toInt() + 2
        val startX = (cameraX.toInt() - halfViewTilesX).coerceAtLeast(0)
        val endX = (cameraX.toInt() + halfViewTilesX).coerceAtMost(GameConfig.MAP_WIDTH_TILES - 1)
        val startY = (cameraY.toInt() - halfViewTilesY).coerceAtLeast(0)
        val endY = (cameraY.toInt() + halfViewTilesY).coerceAtMost(GameConfig.MAP_HEIGHT_TILES - 1)

        for (ty in startY..endY) {
            for (tx in startX..endX) {
                val tile = MapData.getTileDirect(tx, ty)
                val px = tx * tileSize
                val py = ty * tileSize
                drawTile(canvas, tile, px, py, tileSize, tx, ty)
            }
        }
    }

    private fun drawTile(canvas: Canvas, tile: String, px: Float, py: Float, size: Float, tx: Int, ty: Int) {
        val rng = tileRandom(tx, ty)

        when (tile) {
            "CONCRETE_FLOOR" -> drawConcreteFloor(canvas, px, py, size, rng)
            "ASPHALT" -> drawAsphalt(canvas, px, py, size, rng)
            "MUD_DIRT" -> drawMud(canvas, px, py, size, rng)
            "GRASS_DEAD" -> drawGrassDead(canvas, px, py, size, rng)
            "GRAVEL" -> drawGravel(canvas, px, py, size, rng)
            "WALL_CONCRETE" -> drawWallConcrete(canvas, px, py, size, rng)
            "WALL_METAL" -> drawWallMetal(canvas, px, py, size, rng)
            "WALL_WOOD" -> drawWallWood(canvas, px, py, size)
            "DOOR_CLOSED" -> drawDoorClosed(canvas, px, py, size)
            "DOOR_OPEN" -> drawConcreteFloor(canvas, px, py, size, rng)
            "DOOR_LOCKED" -> drawDoorLocked(canvas, px, py, size)
            "WINDOW" -> drawWindow(canvas, px, py, size)
            "FENCE_METAL" -> drawFenceMetal(canvas, px, py, size)
            "FENCE_WIRE" -> drawFenceWire(canvas, px, py, size)
            "WATER_SHALLOW" -> drawWater(canvas, px, py, size)
            "RUBBLE" -> drawRubble(canvas, px, py, size, rng)
            "EXTRACTION_ZONE" -> drawExtractionZone(canvas, px, py, size, tx, ty)
            else -> drawGrassDead(canvas, px, py, size, rng)
        }
    }

    // ─── FLOOR TILES ──────────────────────────────────────────────────────────

    private fun drawConcreteFloor(canvas: Canvas, px: Float, py: Float, size: Float, rng: Random) {
        paint.color = ColorPalette.CONCRETE_BASE.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)

        // Dithered grime (15-20 small darker rects)
        paint.color = ColorPalette.CONCRETE_DARK.toArgb()
        val count = 15 + rng.nextInt(6)
        for (i in 0 until count) {
            val rx = px + rng.nextFloat() * size
            val ry = py + rng.nextFloat() * size
            val rw = 2f + rng.nextFloat() * 2f
            val rh = 2f + rng.nextFloat() * 2f
            canvas.drawRect(rx, ry, rx + rw, ry + rh, paint)
        }

        // Crack lines (2-3 thin lines)
        paint.color = ColorPalette.CONCRETE_DARK.toArgb()
        paint.alpha = 153 // 60%
        val crackCount = 2 + rng.nextInt(2)
        for (i in 0 until crackCount) {
            path.reset()
            var cx = px + rng.nextFloat() * size
            var cy = py + rng.nextFloat() * size
            path.moveTo(cx, cy)
            val segments = 3 + rng.nextInt(3)
            for (j in 0 until segments) {
                cx += (rng.nextFloat() - 0.5f) * size * 0.6f
                cy += (rng.nextFloat() - 0.5f) * size * 0.6f
                path.lineTo(cx, cy)
            }
            paint.strokeWidth = 1f
            paint.style = Paint.Style.STROKE
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.FILL
        }
        paint.alpha = 255
    }

    private fun drawAsphalt(canvas: Canvas, px: Float, py: Float, size: Float, rng: Random) {
        paint.color = ColorPalette.ASPHALT.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)

        // Horizontal parallel lines at 20% alpha
        paint.color = Color.BLACK
        paint.alpha = 51
        paint.strokeWidth = 0.5f
        for (i in 1..3) {
            val ly = py + i * size / 4f
            canvas.drawLine(px, ly, px + size, ly, paint)
        }

        // Potholes (1-2 dark ellipses with lighter rim)
        paint.alpha = 255
        val holeCount = 1 + rng.nextInt(2)
        for (i in 0 until holeCount) {
            val hx = px + rng.nextFloat() * size * 0.6f + size * 0.2f
            val hy = py + rng.nextFloat() * size * 0.6f + size * 0.2f
            paint.color = ColorPalette.CONCRETE_DARK.toArgb()
            canvas.drawOval(hx, hy, hx + size * 0.3f, hy + size * 0.2f, paint)
            paint.color = ColorPalette.CONCRETE_LIGHT.toArgb()
            paint.strokeWidth = 1f
            paint.style = Paint.Style.STROKE
            canvas.drawOval(hx, hy, hx + size * 0.3f, hy + size * 0.2f, paint)
            paint.style = Paint.Style.FILL
        }
        paint.alpha = 255
    }

    private fun drawMud(canvas: Canvas, px: Float, py: Float, size: Float, rng: Random) {
        paint.color = ColorPalette.MUD_BASE.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)

        // 8-12 irregular blob shapes
        val blobCount = 8 + rng.nextInt(5)
        paint.color = ColorPalette.MUD_DARK.toArgb()
        for (i in 0 until blobCount) {
            val bx = px + rng.nextFloat() * size
            val by = py + rng.nextFloat() * size
            val bw = 3f + rng.nextFloat() * 6f
            val bh = 2f + rng.nextFloat() * 5f
            canvas.drawOval(bx, by, bx + bw, by + bh, paint)
        }

        // Occasional small rock
        if (rng.nextFloat() < 0.3f) {
            paint.color = ColorPalette.CONCRETE_LIGHT.toArgb()
            val rx = px + rng.nextFloat() * size
            val ry = py + rng.nextFloat() * size
            canvas.drawRect(rx, ry, rx + 3f, ry + 2f, paint)
        }
    }

    private fun drawGrassDead(canvas: Canvas, px: Float, py: Float, size: Float, rng: Random) {
        paint.color = ColorPalette.GRASS_BASE.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)

        // 6-10 small rect clusters (dead grass blades)
        val bladeCount = 6 + rng.nextInt(5)
        paint.color = ColorPalette.GRASS_DARK.toArgb()
        for (i in 0 until bladeCount) {
            val bx = px + rng.nextFloat() * size
            val by = py + rng.nextFloat() * size
            canvas.save()
            canvas.rotate(rng.nextFloat() * 30f - 15f, bx, by)
            canvas.drawRect(bx, by, bx + 2f, by + 4f + rng.nextFloat() * 3f, paint)
            canvas.restore()
        }

        // Occasional bare dirt patch
        if (rng.nextFloat() < 0.15f) {
            paint.color = ColorPalette.MUD_BASE.toArgb()
            canvas.drawOval(px + size * 0.2f, py + size * 0.2f, px + size * 0.8f, py + size * 0.7f, paint)
        }
    }

    private fun drawGravel(canvas: Canvas, px: Float, py: Float, size: Float, rng: Random) {
        paint.color = ColorPalette.CONCRETE_DARK.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)
        paint.color = ColorPalette.CONCRETE_LIGHT.toArgb()
        val pebbleCount = 6 + rng.nextInt(5)
        for (i in 0 until pebbleCount) {
            val ex = px + rng.nextFloat() * size
            val ey = py + rng.nextFloat() * size
            canvas.drawRect(ex, ey, ex + 2f, ey + 2f, paint)
        }
    }

    // ─── WALL TILES ──────────────────────────────────────────────────────────

    private fun drawWallConcrete(canvas: Canvas, px: Float, py: Float, size: Float, rng: Random) {
        paint.color = ColorPalette.CONCRETE_DARK.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)

        // Horizontal mortar lines every 8px (block pattern)
        paint.color = ColorPalette.CONCRETE_LIGHT.toArgb()
        paint.alpha = 100
        paint.strokeWidth = 1f
        val blockH = size / 4f
        for (i in 1..3) {
            val ly = py + i * blockH
            canvas.drawLine(px, ly, px + size, ly, paint)
        }
        // Vertical staggered lines
        for (row in 0..3) {
            val stagger = if (row % 2 == 0) 0f else size / 2f
            val ly = py + row * blockH
            canvas.drawLine(px + stagger + size / 2f, ly, px + stagger + size / 2f, ly + blockH, paint)
        }

        // Rust streaks
        paint.color = ColorPalette.RUST.toArgb()
        paint.alpha = 102 // 40%
        if (rng.nextFloat() < 0.4f) {
            path.reset()
            val sx = px + rng.nextFloat() * size
            path.moveTo(sx, py)
            path.quadTo(sx + 3f, py + size / 2f, sx - 1f, py + size)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.FILL
        }
        paint.alpha = 255
    }

    private fun drawWallMetal(canvas: Canvas, px: Float, py: Float, size: Float, rng: Random) {
        paint.color = ColorPalette.METAL_GREY.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)

        // Horizontal corrugation lines every 4px
        paint.color = ColorPalette.METAL_LIGHT.toArgb()
        paint.strokeWidth = 0.5f
        val corrugationSpacing = size / 8f
        for (i in 0..8) {
            val ly = py + i * corrugationSpacing
            canvas.drawLine(px, ly, px + size, ly, paint)
        }

        // Rivet dots at corners and intervals
        paint.color = ColorPalette.METAL_LIGHT.toArgb()
        val rivetPositions = listOf(
            Pair(px + 3f, py + 3f), Pair(px + size - 3f, py + 3f),
            Pair(px + 3f, py + size - 3f), Pair(px + size - 3f, py + size - 3f),
            Pair(px + size / 2f, py + size / 2f)
        )
        for ((rx, ry) in rivetPositions) {
            canvas.drawCircle(rx, ry, 1.5f, paint)
        }

        // Rust patches at corners
        paint.color = ColorPalette.RUST_LIGHT.toArgb()
        paint.alpha = 180
        if (rng.nextFloat() < 0.5f) {
            canvas.drawOval(px, py, px + size * 0.25f, py + size * 0.25f, paint)
        }
        paint.alpha = 255
    }

    private fun drawWallWood(canvas: Canvas, px: Float, py: Float, size: Float) {
        paint.color = ColorPalette.WOOD_BASE.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)

        // Wood grain lines
        paint.color = ColorPalette.WOOD_DARK.toArgb()
        paint.strokeWidth = 1f
        paint.alpha = 120
        for (i in 1..3) {
            val ly = py + i * size / 4f
            canvas.drawLine(px, ly, px + size, ly, paint)
        }
        paint.alpha = 255
    }

    // ─── DOOR/WINDOW TILES ───────────────────────────────────────────────────

    private fun drawDoorClosed(canvas: Canvas, px: Float, py: Float, size: Float) {
        // Frame
        paint.color = ColorPalette.CONCRETE_DARK.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)
        // Door
        paint.color = ColorPalette.WOOD_BASE.toArgb()
        canvas.drawRect(px + 2f, py + 2f, px + size - 2f, py + size - 2f, paint)
        // Frame border
        paint.color = ColorPalette.WOOD_DARK.toArgb()
        paint.strokeWidth = 2f
        paint.style = Paint.Style.STROKE
        canvas.drawRect(px + 2f, py + 2f, px + size - 2f, py + size - 2f, paint)
        paint.style = Paint.Style.FILL
        // Handle
        paint.color = ColorPalette.AMBER_DARK.toArgb()
        canvas.drawCircle(px + size - 6f, py + size / 2f, 3f, paint)
    }

    private fun drawDoorLocked(canvas: Canvas, px: Float, py: Float, size: Float) {
        drawDoorClosed(canvas, px, py, size)
        // Padlock icon
        paint.color = ColorPalette.AMBER_DARK.toArgb()
        val lockX = px + size / 2f - 4f
        val lockY = py + size / 2f - 5f
        canvas.drawRect(lockX, lockY + 4f, lockX + 8f, lockY + 12f, paint)
        path.reset()
        path.moveTo(lockX + 2f, lockY + 4f)
        path.arcTo(lockX, lockY - 4f, lockX + 8f, lockY + 6f, -180f, 180f, false)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawWindow(canvas: Canvas, px: Float, py: Float, size: Float) {
        // Wall frame
        paint.color = ColorPalette.CONCRETE_DARK.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)
        // Glass area
        paint.color = ColorPalette.CONCRETE_LIGHT.toArgb()
        paint.alpha = 120
        canvas.drawRect(px + 3f, py + 3f, px + size - 3f, py + size - 3f, paint)
        paint.alpha = 255
        // Cross bars
        paint.color = ColorPalette.CONCRETE_DARK.toArgb()
        paint.strokeWidth = 2f
        canvas.drawLine(px + size / 2f, py + 3f, px + size / 2f, py + size - 3f, paint)
        canvas.drawLine(px + 3f, py + size / 2f, px + size - 3f, py + size / 2f, paint)
    }

    // ─── FENCE TILES ──────────────────────────────────────────────────────────

    private fun drawFenceMetal(canvas: Canvas, px: Float, py: Float, size: Float) {
        paint.color = ColorPalette.MUD_BASE.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)

        paint.color = ColorPalette.METAL_GREY.toArgb()
        paint.strokeWidth = 2f
        // Vertical posts
        canvas.drawLine(px + 4f, py, px + 4f, py + size, paint)
        canvas.drawLine(px + size - 4f, py, px + size - 4f, py + size, paint)
        // Horizontal rails
        canvas.drawLine(px, py + size * 0.3f, px + size, py + size * 0.3f, paint)
        canvas.drawLine(px, py + size * 0.7f, px + size, py + size * 0.7f, paint)
    }

    private fun drawFenceWire(canvas: Canvas, px: Float, py: Float, size: Float) {
        paint.color = ColorPalette.GRASS_BASE.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)

        paint.color = ColorPalette.METAL_LIGHT.toArgb()
        paint.alpha = 128
        paint.strokeWidth = 1f
        // Zigzag wire
        path.reset()
        path.moveTo(px, py + size * 0.3f)
        path.lineTo(px + size / 4f, py + size * 0.5f)
        path.lineTo(px + size / 2f, py + size * 0.2f)
        path.lineTo(px + size * 0.75f, py + size * 0.5f)
        path.lineTo(px + size, py + size * 0.3f)
        canvas.drawPath(path, paint)
        paint.alpha = 255
    }

    // ─── SPECIAL TILES ───────────────────────────────────────────────────────

    private fun drawWater(canvas: Canvas, px: Float, py: Float, size: Float) {
        paint.color = ColorPalette.WATER_SHALLOW.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)
        // Subtle ripple lines
        paint.color = ColorPalette.CONCRETE_LIGHT.toArgb()
        paint.alpha = 40
        paint.strokeWidth = 0.5f
        for (i in 0..2) {
            val ry = py + i * size / 3f + 3f
            canvas.drawLine(px + 2f, ry, px + size - 2f, ry, paint)
        }
        paint.alpha = 255
    }

    private fun drawRubble(canvas: Canvas, px: Float, py: Float, size: Float, rng: Random) {
        paint.color = ColorPalette.RUBBLE.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)

        // Irregular cluster of small rects/polygons
        val pieceCount = 5 + rng.nextInt(5)
        for (i in 0 until pieceCount) {
            paint.color = if (rng.nextBoolean()) ColorPalette.CONCRETE_DARK.toArgb() else ColorPalette.RUST.toArgb()
            val rx = px + rng.nextFloat() * size * 0.8f
            val ry = py + rng.nextFloat() * size * 0.8f
            canvas.save()
            canvas.rotate(rng.nextFloat() * 30f - 15f, rx, ry)
            canvas.drawRect(rx, ry, rx + 3f + rng.nextFloat() * 4f, ry + 2f + rng.nextFloat() * 3f, paint)
            canvas.restore()
        }
    }

    private fun drawExtractionZone(canvas: Canvas, px: Float, py: Float, size: Float, tx: Int, ty: Int) {
        // Base grass
        drawGrassDead(canvas, px, py, size, tileRandom(tx, ty))

        // Green tint overlay
        paint.color = ColorPalette.GREEN_EXTRACT_GLOW.toArgb()
        canvas.drawRect(px, py, px + size, py + size, paint)

        // Extract marker — small pulsing green rect in center
        paint.color = ColorPalette.GREEN_EXTRACT.toArgb()
        val markerSize = size * 0.3f
        canvas.drawRect(
            px + size / 2f - markerSize / 2f,
            py + size / 2f - markerSize / 2f,
            px + size / 2f + markerSize / 2f,
            py + size / 2f + markerSize / 2f,
            paint
        )
    }

    // ─── EXTRACTION ZONES OVERLAY ────────────────────────────────────────────

    fun renderExtractZones(canvas: Canvas, tileSize: Float) {
        // Extract zones are rendered as part of tiles, but we can add
        // additional visual markers here if needed
    }
}
