package com.blarkov.game.rendering

import android.graphics.*
import androidx.compose.ui.graphics.toArgb
import com.blarkov.game.config.ColorPalette
import com.blarkov.game.game.*
import com.blarkov.game.game.entities.*

/**
 * Renders all visual effects: projectiles, muzzle flashes, blood decals,
 * explosions, extraction smoke, and wall impacts.
 */
class EffectsRenderer {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun renderProjectiles(canvas: Canvas, projectiles: List<Projectile>, tileSize: Float) {
        projectiles.forEach { proj ->
            val px = proj.x * tileSize
            val py = proj.y * tileSize

            // Bullet tracer: line from current position back along velocity
            val speed = proj.speed()
            if (speed > 0.01f) {
                val tailLen = (speed * 0.05f).coerceIn(2f, 8f)
                val nx = -(proj.vx / speed) * tailLen
                val ny = -(proj.vy / speed) * tailLen

                val gradient = LinearGradient(
                    px, py, px + nx, py + ny,
                    ColorPalette.BULLET_TRACER.toArgb(),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
                paint.shader = gradient
                paint.strokeWidth = 2f
                canvas.drawLine(px, py, px + nx, py + ny, paint)
                paint.shader = null
            }
        }
    }

    fun renderEffects(canvas: Canvas, effects: List<GameEffect>, tileSize: Float) {
        effects.forEach { effect ->
            val px = effect.x * tileSize
            val py = effect.y * tileSize
            val progress = effect.progress()

            when (effect.type) {
                EffectType.MUZZLE_FLASH -> drawMuzzleFlash(canvas, px, py, effect.rotation, progress)
                EffectType.WALL_IMPACT -> drawWallImpact(canvas, px, py, progress)
                EffectType.GRENADE_EXPLOSION -> drawExplosion(canvas, px, py, progress)
                else -> {} // Other effects handled separately
            }
        }
    }

    private fun drawMuzzleFlash(canvas: Canvas, px: Float, py: Float, rotation: Float, progress: Float) {
        canvas.save()
        canvas.translate(px, py)
        canvas.rotate(rotation)

        val alpha = ((1f - progress) * 255).toInt()
        paint.alpha = alpha

        // Frame-based: large bright oval fading to smoke
        when {
            progress < 0.2f -> {
                // Core flash
                paint.color = ColorPalette.MUZZLE_FLASH.toArgb()
                canvas.drawOval(-8f, -6f, 12f, 6f, paint)
                paint.color = Color.WHITE
                paint.alpha = alpha
                canvas.drawOval(-4f, -3f, 6f, 3f, paint)
            }
            progress < 0.6f -> {
                // Fading irregular shape
                paint.color = Color.YELLOW
                canvas.drawOval(-6f + progress * 5f, -4f, 4f, 4f, paint)
            }
            else -> {
                // Smoke
                paint.color = ColorPalette.SMOKE_GREY.toArgb()
                canvas.drawOval(-4f, -3f, 6f, 3f, paint)
            }
        }

        paint.alpha = 255
        canvas.restore()
    }

    private fun drawWallImpact(canvas: Canvas, px: Float, py: Float, progress: Float) {
        val alpha = ((1f - progress) * 255).toInt()
        paint.alpha = alpha
        paint.color = ColorPalette.CONCRETE_LIGHT.toArgb()

        // 3-4 tiny rect chips scattering
        for (i in 0..3) {
            val angle = i * Math.PI / 2 + 0.5f
            val dist = progress * 8f
            val ix = px + kotlin.math.cos(angle).toFloat() * dist
            val iy = py + kotlin.math.sin(angle).toFloat() * dist
            val size = 2f * (1f - progress)
            canvas.drawRect(ix - size, iy - size, ix + size, iy + size, paint)
        }

        paint.alpha = 255
    }

    private fun drawExplosion(canvas: Canvas, px: Float, py: Float, progress: Float) {
        val radius = progress * 40f
        val alpha = ((1f - progress) * 200).toInt()

        // Outer transparent ring
        paint.color = Color.argb(alpha / 3, 100, 100, 100)
        canvas.drawCircle(px, py, radius, paint)

        // Mid red ring
        paint.color = Color.argb(alpha / 2, 200, 50, 0)
        canvas.drawCircle(px, py, radius * 0.7f, paint)

        // Core orange
        paint.color = Color.argb(alpha, 255, 150, 0)
        canvas.drawCircle(px, py, radius * 0.4f, paint)
    }

    fun renderBloodDecals(canvas: Canvas, decals: List<BloodDecal>, tileSize: Float) {
        decals.forEach { decal ->
            val px = decal.x * tileSize
            val py = decal.y * tileSize
            val size = decal.size * tileSize

            canvas.save()
            canvas.translate(px, py)
            canvas.rotate(decal.rotation)

            // Draw 5-8 small irregular ellipses
            val rng = kotlin.random.Random(decal.x.toInt() * 1000 + decal.y.toInt())
            val count = 5 + rng.nextInt(4)
            for (i in 0 until count) {
                val color = if (rng.nextBoolean()) ColorPalette.BLOOD_RED.toArgb() else ColorPalette.BLOOD_DARK.toArgb()
                paint.color = color
                paint.alpha = 180
                val ex = (rng.nextFloat() - 0.5f) * size
                val ey = (rng.nextFloat() - 0.5f) * size
                val ew = 2f + rng.nextFloat() * 4f
                val eh = 1.5f + rng.nextFloat() * 3f
                canvas.drawOval(ex - ew, ey - eh, ex + ew, ey + eh, paint)
            }
            paint.alpha = 255

            canvas.restore()
        }
    }
}
