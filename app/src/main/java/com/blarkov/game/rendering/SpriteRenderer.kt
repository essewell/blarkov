package com.blarkov.game.rendering

import android.graphics.*
import androidx.compose.ui.graphics.toArgb
import com.blarkov.game.config.ColorPalette
import com.blarkov.game.data.models.*
import com.blarkov.game.game.entities.Entity
import com.blarkov.game.game.LootContainer
import kotlin.math.min

/**
 * Renders all entity sprites and loot containers procedurally.
 * Every sprite is composed of 5-20 carefully positioned shapes.
 * NO primitive blobs — each sprite is immediately recognizable.
 */
class SpriteRenderer {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    // Sprite scale — entities are drawn slightly smaller than a tile
    private val ENTITY_SCALE = 0.8f

    fun renderEntity(canvas: Canvas, entity: Entity, tileSize: Float) {
        val px = entity.centerX() * tileSize
        val py = entity.centerY() * tileSize
        val size = tileSize * ENTITY_SCALE

        canvas.save()
        canvas.translate(px, py)
        canvas.rotate(entity.rotation)

        if (!entity.isAlive) {
            drawDeadBody(canvas, entity, size)
        } else {
            when (entity.type) {
                AIType.SCAV -> drawScav(canvas, entity, size)
                AIType.AI_PMC -> drawPMC(canvas, entity, size)
                AIType.BOSS -> drawBoss(canvas, entity, size)
                AIType.BOSS_GUARD -> drawGuard(canvas, entity, size)
                null -> drawPlayer(canvas, entity, size)
            }
        }

        // Hit flash (white overlay when damaged)
        if (entity.hitFlashTimerMs > 0) {
            paint.color = Color.WHITE
            paint.alpha = (entity.hitFlashTimerMs * 2).toInt().coerceIn(0, 200)
            canvas.drawCircle(0f, 0f, size / 2f, paint)
            paint.alpha = 255
        }

        canvas.restore()
    }

    // ─── PLAYER SPRITE ────────────────────────────────────────────────────────

    private fun drawPlayer(canvas: Canvas, entity: Entity, size: Float) {
        val s = size / 2f // Half-size for easier positioning

        // Shadow (drawn first, beneath everything)
        paint.color = Color.BLACK
        paint.alpha = 60
        canvas.drawOval(-s * 0.8f, s * 0.3f, s * 0.8f, s * 1.0f, paint)
        paint.alpha = 255

        // Backpack (behind torso)
        paint.color = ColorPalette.PLAYER_ARMOR.toArgb()
        val backpackColor = Color.rgb(30, 45, 30)
        paint.color = backpackColor
        canvas.drawRect(-s * 0.5f, -s * 0.7f, s * 0.5f, s * 0.3f, paint)
        // Backpack straps
        paint.color = ColorPalette.AMBER_DARK.toArgb()
        paint.strokeWidth = 1.5f
        canvas.drawLine(-s * 0.25f, -s * 0.7f, -s * 0.25f, -s * 0.2f, paint)
        canvas.drawLine(s * 0.25f, -s * 0.7f, s * 0.25f, -s * 0.2f, paint)

        // Legs
        paint.color = Color.rgb(45, 40, 30)
        // Left leg
        canvas.drawRect(-s * 0.4f, s * 0.1f, -s * 0.05f, s * 0.9f, paint)
        // Right leg
        canvas.drawRect(s * 0.05f, s * 0.1f, s * 0.4f, s * 0.9f, paint)
        // Knee pads
        paint.color = ColorPalette.METAL_GREY.toArgb()
        canvas.drawRect(-s * 0.4f, s * 0.4f, -s * 0.05f, s * 0.55f, paint)
        canvas.drawRect(s * 0.05f, s * 0.4f, s * 0.4f, s * 0.55f, paint)

        // Boots
        paint.color = Color.rgb(30, 25, 15)
        canvas.drawRect(-s * 0.42f, s * 0.75f, -s * 0.02f, s * 0.95f, paint)
        canvas.drawRect(s * 0.02f, s * 0.75f, s * 0.42f, s * 0.95f, paint)

        // Torso / Armor
        paint.color = ColorPalette.PLAYER_ARMOR.toArgb()
        if (entity.armorVest != null) {
            // Draw armor with shoulder pads
            canvas.drawRect(-s * 0.55f, -s * 0.5f, s * 0.55f, s * 0.25f, paint)
            // Shoulder pads
            val padColor = Color.rgb(35, 50, 35)
            paint.color = padColor
            canvas.drawRect(-s * 0.7f, -s * 0.5f, -s * 0.45f, -s * 0.1f, paint)
            canvas.drawRect(s * 0.45f, -s * 0.5f, s * 0.7f, -s * 0.1f, paint)
        } else {
            // No armor — slimmer torso
            paint.color = Color.rgb(50, 55, 40)
            canvas.drawRect(-s * 0.4f, -s * 0.5f, s * 0.4f, s * 0.2f, paint)
        }

        // Vertical straps on armor
        paint.color = ColorPalette.AMBER_DARK.toArgb()
        paint.strokeWidth = 1.5f
        canvas.drawLine(-s * 0.15f, -s * 0.45f, -s * 0.15f, s * 0.15f, paint)
        canvas.drawLine(s * 0.15f, -s * 0.45f, s * 0.15f, s * 0.15f, paint)

        // Magazine pouch (front-left)
        paint.color = ColorPalette.METAL_GREY.toArgb()
        canvas.drawRect(-s * 0.35f, s * 0.0f, -s * 0.1f, s * 0.2f, paint)

        // Neck
        paint.color = ColorPalette.SKIN_TONE.toArgb()
        canvas.drawRect(-s * 0.12f, -s * 0.65f, s * 0.12f, -s * 0.5f, paint)

        // Helmet
        if (entity.helmet != null) {
            paint.color = ColorPalette.PLAYER_HELMET.toArgb()
            // Use round rect for helmet
            val helmetRect = RectF(-s * 0.35f, -s * 0.9f, s * 0.35f, -s * 0.5f)
            canvas.drawRoundRect(helmetRect, 6f, 6f, paint)
            // Brim at front
            paint.color = Color.rgb(25, 35, 25)
            canvas.drawRect(s * 0.15f, -s * 0.7f, s * 0.4f, -s * 0.55f, paint)
            // Night vision mount stub
            paint.color = ColorPalette.METAL_GREY.toArgb()
            canvas.drawRect(s * 0.1f, -s * 0.95f, s * 0.25f, -s * 0.85f, paint)
            // Visor slit
            paint.color = Color.rgb(40, 55, 40)
            canvas.drawRect(-s * 0.2f, -s * 0.75f, s * 0.2f, -s * 0.65f, paint)
        } else {
            // No helmet — show head
            paint.color = ColorPalette.SKIN_TONE.toArgb()
            canvas.drawOval(-s * 0.25f, -s * 0.85f, s * 0.25f, -s * 0.55f, paint)
            // Hair
            paint.color = Color.rgb(40, 35, 25)
            canvas.drawRect(-s * 0.22f, -s * 0.9f, s * 0.22f, -s * 0.75f, paint)
        }

        // Weapon (held in right hand, pointing forward/rotation direction)
        entity.equippedWeapon?.let { wep ->
            paint.color = ColorPalette.METAL_GREY.toArgb()
            val isRifle = wep.weapon.gridHeight >= 5
            if (isRifle) {
                // Long rifle: barrel extends forward
                canvas.drawRect(s * 0.3f, -s * 0.15f, s * 1.5f, -s * 0.05f, paint) // Barrel
                paint.color = Color.rgb(30, 30, 30)
                canvas.drawRect(s * 0.2f, -s * 0.25f, s * 0.6f, s * 0.05f, paint) // Receiver
                paint.color = ColorPalette.METAL_GREY.toArgb()
                canvas.drawRect(s * 0.3f, s * 0.05f, s * 0.5f, s * 0.25f, paint) // Magazine
            } else {
                // Pistol/SMG: shorter
                canvas.drawRect(s * 0.3f, -s * 0.1f, s * 0.9f, s * 0.0f, paint) // Barrel
                paint.color = Color.rgb(30, 30, 30)
                canvas.drawRect(s * 0.15f, -s * 0.2f, s * 0.45f, s * 0.05f, paint) // Receiver
            }
        }

        // Arms
        paint.color = ColorPalette.PLAYER_ARMOR.toArgb()
        // Left arm
        canvas.drawRect(-s * 0.75f, -s * 0.3f, -s * 0.45f, s * 0.1f, paint)
        // Right arm (holding weapon)
        canvas.drawRect(s * 0.1f, -s * 0.3f, s * 0.4f, s * 0.0f, paint)
    }

    // ─── SCAV SPRITE ─────────────────────────────────────────────────────────

    private fun drawScav(canvas: Canvas, entity: Entity, size: Float) {
        val s = size / 2f

        // Shadow
        paint.color = Color.BLACK
        paint.alpha = 60
        canvas.drawOval(-s * 0.7f, s * 0.3f, s * 0.7f, s * 0.9f, paint)
        paint.alpha = 255

        // Legs (ragged)
        paint.color = ColorPalette.SCAV_BODY.toArgb()
        canvas.drawRect(-s * 0.35f, s * 0.1f, -s * 0.05f, s * 0.85f, paint)
        canvas.drawRect(s * 0.05f, s * 0.1f, s * 0.35f, s * 0.85f, paint)

        // Boots
        paint.color = Color.rgb(35, 30, 20)
        canvas.drawRect(-s * 0.38f, s * 0.7f, -s * 0.02f, s * 0.9f, paint)
        canvas.drawRect(s * 0.02f, s * 0.7f, s * 0.38f, s * 0.9f, paint)

        // Torso — mismatched clothing
        paint.color = ColorPalette.SCAV_CLOTHING.toArgb()
        canvas.drawRect(-s * 0.4f, -s * 0.4f, s * 0.4f, s * 0.2f, paint)

        // Thin vest outline (no real armor)
        paint.color = Color.rgb(60, 50, 30)
        paint.strokeWidth = 1.5f
        paint.style = Paint.Style.STROKE
        canvas.drawRect(-s * 0.38f, -s * 0.38f, s * 0.38f, s * 0.15f, paint)
        paint.style = Paint.Style.FILL

        // Arms
        paint.color = ColorPalette.SCAV_CLOTHING.toArgb()
        canvas.drawRect(-s * 0.6f, -s * 0.25f, -s * 0.35f, s * 0.1f, paint)
        canvas.drawRect(s * 0.35f, -s * 0.25f, s * 0.6f, s * 0.0f, paint)

        // Neck
        paint.color = ColorPalette.SKIN_TONE.toArgb()
        canvas.drawRect(-s * 0.1f, -s * 0.55f, s * 0.1f, -s * 0.4f, paint)

        // Head — no helmet, messy hair
        paint.color = ColorPalette.SKIN_TONE.toArgb()
        canvas.drawOval(-s * 0.22f, -s * 0.75f, s * 0.22f, -s * 0.5f, paint)
        // Messy hair
        paint.color = Color.rgb(30, 25, 15)
        for (i in 0..5) {
            val hx = -s * 0.2f + i * s * 0.08f
            canvas.drawRect(hx, -s * 0.85f, hx + s * 0.06f, -s * 0.7f, paint)
        }

        // Weapon (smaller, cruder)
        entity.equippedWeapon?.let {
            paint.color = ColorPalette.METAL_GREY.toArgb()
            canvas.drawRect(s * 0.25f, -s * 0.05f, s * 0.8f, s * 0.05f, paint)
        }
    }

    // ─── PMC SPRITE ──────────────────────────────────────────────────────────

    private fun drawPMC(canvas: Canvas, entity: Entity, size: Float) {
        val s = size / 2f

        // Shadow
        paint.color = Color.BLACK
        paint.alpha = 60
        canvas.drawOval(-s * 0.75f, s * 0.3f, s * 0.75f, s * 0.95f, paint)
        paint.alpha = 255

        // Legs
        paint.color = Color.rgb(35, 40, 25)
        canvas.drawRect(-s * 0.38f, s * 0.1f, -s * 0.03f, s * 0.88f, paint)
        canvas.drawRect(s * 0.03f, s * 0.1f, s * 0.38f, s * 0.88f, paint)

        // Boots
        paint.color = Color.rgb(25, 25, 15)
        canvas.drawRect(-s * 0.4f, s * 0.78f, s * 0.0f, s * 0.95f, paint)
        canvas.drawRect(s * 0.0f, s * 0.78f, s * 0.4f, s * 0.95f, paint)

        // Torso with armor
        paint.color = ColorPalette.PMC_ARMOR.toArgb()
        canvas.drawRect(-s * 0.5f, -s * 0.45f, s * 0.5f, s * 0.2f, paint)

        // Angular shoulder pads (PMC characteristic)
        paint.color = Color.rgb(35, 45, 28)
        path.reset()
        path.moveTo(-s * 0.65f, -s * 0.45f)
        path.lineTo(-s * 0.4f, -s * 0.2f)
        path.lineTo(-s * 0.4f, -s * 0.45f)
        path.close()
        canvas.drawPath(path, paint)
        path.reset()
        path.moveTo(s * 0.65f, -s * 0.45f)
        path.lineTo(s * 0.4f, -s * 0.2f)
        path.lineTo(s * 0.4f, -s * 0.45f)
        path.close()
        canvas.drawPath(path, paint)

        // Arms
        paint.color = ColorPalette.PMC_ARMOR.toArgb()
        canvas.drawRect(-s * 0.7f, -s * 0.25f, -s * 0.4f, s * 0.1f, paint)
        canvas.drawRect(s * 0.35f, -s * 0.25f, s * 0.65f, s * 0.0f, paint)

        // Neck
        paint.color = ColorPalette.SKIN_TONE.toArgb()
        canvas.drawRect(-s * 0.1f, -s * 0.6f, s * 0.1f, -s * 0.45f, paint)

        // Helmet — rounder with chin guard
        paint.color = ColorPalette.PMC_HELMET.toArgb()
        val helmetRect = RectF(-s * 0.3f, -s * 0.85f, s * 0.3f, -s * 0.5f)
        canvas.drawRoundRect(helmetRect, 8f, 8f, paint)
        // Chin guard
        paint.color = Color.rgb(30, 38, 25)
        canvas.drawRect(-s * 0.15f, -s * 0.55f, s * 0.15f, -s * 0.42f, paint)

        // Visor
        paint.color = Color.rgb(50, 65, 50)
        canvas.drawRect(-s * 0.2f, -s * 0.72f, s * 0.2f, -s * 0.62f, paint)

        // Weapon
        entity.equippedWeapon?.let {
            paint.color = ColorPalette.METAL_GREY.toArgb()
            canvas.drawRect(s * 0.3f, -s * 0.1f, s * 1.3f, s * 0.0f, paint)
        }
    }

    // ─── BOSS RESHANK SPRITE ────────────────────────────────────────────────

    private fun drawBoss(canvas: Canvas, entity: Entity, size: Float) {
        // Boss is 40x40 instead of 32x32 — noticeably larger
        val s = size * 0.65f

        // Shadow
        paint.color = Color.BLACK
        paint.alpha = 80
        canvas.drawOval(-s * 0.8f, s * 0.2f, s * 0.8f, s * 0.9f, paint)
        paint.alpha = 255

        // Legs
        paint.color = Color.rgb(30, 25, 20)
        canvas.drawRect(-s * 0.35f, s * 0.05f, -s * 0.02f, s * 0.85f, paint)
        canvas.drawRect(s * 0.02f, s * 0.05f, s * 0.35f, s * 0.85f, paint)

        // Boots
        paint.color = Color.rgb(40, 30, 20)
        canvas.drawRect(-s * 0.38f, s * 0.72f, s * 0.0f, s * 0.92f, paint)
        canvas.drawRect(s * 0.0f, s * 0.72f, s * 0.38f, s * 0.92f, paint)

        // Leather jacket — dark maroon with lapels
        paint.color = ColorPalette.BOSS_JACKET.toArgb()
        canvas.drawRect(-s * 0.5f, -s * 0.4f, s * 0.5f, s * 0.15f, paint)

        // Lapels (diagonal paths)
        paint.color = ColorPalette.BOSS_ACCENT.toArgb()
        path.reset()
        path.moveTo(-s * 0.15f, -s * 0.4f)
        path.lineTo(-s * 0.25f, s * 0.05f)
        path.lineTo(-s * 0.05f, s * 0.05f)
        path.lineTo(s * 0.0f, -s * 0.4f)
        path.close()
        canvas.drawPath(path, paint)

        // Accent detail (pocket square)
        paint.color = ColorPalette.BOSS_ACCENT.toArgb()
        canvas.drawRect(s * 0.25f, -s * 0.35f, s * 0.4f, -s * 0.2f, paint)

        // Arms
        paint.color = ColorPalette.BOSS_JACKET.toArgb()
        canvas.drawRect(-s * 0.7f, -s * 0.2f, -s * 0.45f, s * 0.15f, paint)
        canvas.drawRect(s * 0.45f, -s * 0.2f, s * 0.7f, s * 0.1f, paint)

        // Neck
        paint.color = ColorPalette.SKIN_TONE.toArgb()
        canvas.drawRect(-s * 0.12f, -s * 0.55f, s * 0.12f, -s * 0.42f, paint)

        // Head — bare, with goatee
        paint.color = ColorPalette.SKIN_TONE.toArgb()
        canvas.drawOval(-s * 0.22f, -s * 0.8f, s * 0.22f, -s * 0.5f, paint)

        // Goatee
        paint.color = Color.rgb(25, 20, 15)
        canvas.drawRect(-s * 0.08f, -s * 0.55f, s * 0.08f, -s * 0.42f, paint)
        canvas.drawOval(-s * 0.06f, -s * 0.48f, s * 0.06f, -s * 0.4f, paint)

        // Hair (slicked back)
        paint.color = Color.rgb(35, 30, 25)
        canvas.drawRect(-s * 0.2f, -s * 0.88f, s * 0.2f, -s * 0.72f, paint)

        // Pistol (small L-shape)
        entity.equippedWeapon?.let {
            paint.color = ColorPalette.METAL_GREY.toArgb()
            canvas.drawRect(s * 0.35f, -s * 0.05f, s * 0.7f, s * 0.05f, paint)
            paint.color = Color.rgb(30, 30, 30)
            canvas.drawRect(s * 0.25f, -s * 0.12f, s * 0.45f, s * 0.05f, paint)
        }
    }

    // ─── GUARD SPRITE ────────────────────────────────────────────────────────

    private fun drawGuard(canvas: Canvas, entity: Entity, size: Float) {
        val s = size / 2f

        // Shadow
        paint.color = Color.BLACK
        paint.alpha = 60
        canvas.drawOval(-s * 0.75f, s * 0.3f, s * 0.75f, s * 0.95f, paint)
        paint.alpha = 255

        // Legs
        paint.color = Color.rgb(30, 35, 22)
        canvas.drawRect(-s * 0.38f, s * 0.1f, -s * 0.03f, s * 0.88f, paint)
        canvas.drawRect(s * 0.03f, s * 0.1f, s * 0.38f, s * 0.88f, paint)

        // Boots
        paint.color = Color.rgb(20, 22, 15)
        canvas.drawRect(-s * 0.4f, s * 0.78f, s * 0.0f, s * 0.95f, paint)
        canvas.drawRect(s * 0.0f, s * 0.78f, s * 0.4f, s * 0.95f, paint)

        // Torso — bulkier than PMC
        paint.color = ColorPalette.GUARD_ARMOR.toArgb()
        canvas.drawRect(-s * 0.55f, -s * 0.5f, s * 0.55f, s * 0.2f, paint)

        // Extra wide shoulder armor
        paint.color = Color.rgb(25, 33, 20)
        canvas.drawRect(-s * 0.8f, -s * 0.5f, -s * 0.45f, -s * 0.05f, paint)
        canvas.drawRect(s * 0.45f, -s * 0.5f, s * 0.8f, -s * 0.05f, paint)

        // Arms
        paint.color = ColorPalette.GUARD_ARMOR.toArgb()
        canvas.drawRect(-s * 0.85f, -s * 0.25f, -s * 0.5f, s * 0.1f, paint)
        canvas.drawRect(s * 0.5f, -s * 0.25f, s * 0.85f, s * 0.0f, paint)

        // Neck
        paint.color = ColorPalette.SKIN_TONE.toArgb()
        canvas.drawRect(-s * 0.1f, -s * 0.6f, s * 0.1f, -s * 0.48f, paint)

        // Helmet with full visor
        paint.color = ColorPalette.PMC_HELMET.toArgb()
        val helmetRect = RectF(-s * 0.32f, -s * 0.88f, s * 0.32f, -s * 0.52f)
        canvas.drawRoundRect(helmetRect, 6f, 6f, paint)
        // Wide visor
        paint.color = Color.rgb(40, 55, 40)
        canvas.drawRect(-s * 0.28f, -s * 0.75f, s * 0.28f, -s * 0.62f, paint)

        // Rifle (longer L-shape)
        entity.equippedWeapon?.let {
            paint.color = ColorPalette.METAL_GREY.toArgb()
            canvas.drawRect(s * 0.3f, -s * 0.12f, s * 1.4f, s * 0.0f, paint)
            paint.color = Color.rgb(30, 30, 30)
            canvas.drawRect(s * 0.2f, -s * 0.25f, s * 0.55f, s * 0.05f, paint)
        }
    }

    // ─── DEAD BODY ───────────────────────────────────────────────────────────

    private fun drawDeadBody(canvas: Entity, size: Float) {
        // Flat dark body-shaped decal on the floor
        paint.color = Color.rgb(20, 15, 10)
        canvas.drawOval(-size * 0.4f, -size * 0.3f, size * 0.4f, size * 0.5f, paint)
        // Blood pool
        paint.color = ColorPalette.BLOOD_DARK.toArgb()
        paint.alpha = 150
        canvas.drawOval(-size * 0.35f, size * 0.1f, size * 0.5f, size * 0.55f, paint)
        paint.alpha = 255
    }

    private fun drawDeadBody(canvas: Canvas, entity: Entity, size: Float) {
        paint.color = Color.rgb(20, 15, 10)
        canvas.drawOval(-size * 0.4f, -size * 0.3f, size * 0.4f, size * 0.5f, paint)
        paint.color = ColorPalette.BLOOD_DARK.toArgb()
        paint.alpha = 150
        canvas.drawOval(-size * 0.35f, size * 0.1f, size * 0.5f, size * 0.55f, paint)
        paint.alpha = 255
    }

    // ─── LOOT CONTAINERS ─────────────────────────────────────────────────────

    fun renderLootContainers(canvas: Canvas, containers: List<LootContainer>, tileSize: Float) {
        containers.forEach { container ->
            val px = container.x * tileSize
            val py = container.y * tileSize
            val size = tileSize * 0.7f

            when (container.containerType) {
                ContainerType.WOODEN_CRATE -> drawWoodenCrate(canvas, px, py, size, container.isOpen)
                ContainerType.METAL_LOCKER -> drawMetalLocker(canvas, px, py, size)
                ContainerType.MED_BAG -> drawMedBag(canvas, px, py, size)
                ContainerType.WEAPON_BOX -> drawWeaponBox(canvas, px, py, size)
                ContainerType.PC_BLOCK -> drawPCBlock(canvas, px, py, size)
                ContainerType.SAFE -> drawSafe(canvas, px, py, size)
                ContainerType.FILING_CABINET -> drawFilingCabinet(canvas, px, py, size)
                ContainerType.DRAWER -> drawDrawer(canvas, px, py, size)
                ContainerType.LOOSE_LOOT -> drawLooseLoot(canvas, px, py, size)
                else -> {}
            }
        }
    }

    private fun drawWoodenCrate(canvas: Canvas, px: Float, py: Float, size: Float, isOpen: Boolean) {
        paint.color = ColorPalette.WOOD_BASE.toArgb()
        canvas.drawRect(px - size / 2f, py - size / 2f, px + size / 2f, py + size / 2f, paint)

        // Plank lines
        paint.color = ColorPalette.WOOD_DARK.toArgb()
        paint.strokeWidth = 1f
        for (i in 1..2) {
            val ly = py - size / 2f + i * size / 3f
            canvas.drawLine(px - size / 2f, ly, px + size / 2f, ly, paint)
        }
        canvas.drawLine(px, py - size / 2f, px, py + size / 2f, paint)

        // Corner brackets
        paint.color = ColorPalette.METAL_GREY.toArgb()
        val b = size * 0.15f
        canvas.drawRect(px - size / 2f, py - size / 2f, px - size / 2f + b, py - size / 2f + b, paint)
        canvas.drawRect(px + size / 2f - b, py - size / 2f, px + size / 2f, py - size / 2f + b, paint)
        canvas.drawRect(px - size / 2f, py + size / 2f - b, px - size / 2f + b, py + size / 2f, paint)
        canvas.drawRect(px + size / 2f - b, py + size / 2f - b, px + size / 2f, py + size / 2f, paint)

        if (isOpen) {
            // Open — darker interior
            paint.color = Color.rgb(20, 15, 10)
            canvas.drawRect(px - size * 0.35f, py - size * 0.35f, px + size * 0.35f, py + size * 0.35f, paint)
        }
    }

    private fun drawMetalLocker(canvas: Canvas, px: Float, py: Float, size: Float) {
        paint.color = ColorPalette.METAL_GREY.toArgb()
        canvas.drawRect(px - size * 0.3f, py - size / 2f, px + size * 0.3f, py + size / 2f, paint)
        // Center seam
        paint.color = ColorPalette.METAL_LIGHT.toArgb()
        paint.strokeWidth = 1f
        canvas.drawLine(px, py - size / 2f, px, py + size / 2f, paint)
        // Handle
        paint.color = ColorPalette.AMBER_DARK.toArgb()
        canvas.drawRect(px + size * 0.1f, py - size * 0.05f, px + size * 0.2f, py + size * 0.05f, paint)
        // Ventilation slits
        paint.color = ColorPalette.METAL_LIGHT.toArgb()
        paint.alpha = 100
        for (i in 0..2) {
            val vy = py - size * 0.3f + i * size * 0.15f
            canvas.drawLine(px - size * 0.2f, vy, px - size * 0.05f, vy, paint)
        }
        paint.alpha = 255
    }

    private fun drawMedBag(canvas: Canvas, px: Float, py: Float, size: Float) {
        paint.color = Color.rgb(45, 50, 25)
        canvas.drawRect(px - size / 2f, py - size * 0.35f, px + size / 2f, py + size * 0.35f, paint)
        // Cross
        paint.color = Color.rgb(140, 30, 30)
        val cw = size * 0.08f
        val ch = size * 0.25f
        canvas.drawRect(px - cw, py - ch, px + cw, py + ch, paint)
        canvas.drawRect(px - ch, py - cw, px + ch, py + cw, paint)
    }

    private fun drawWeaponBox(canvas: Canvas, px: Float, py: Float, size: Float) {
        paint.color = ColorPalette.METAL_GREY.toArgb()
        canvas.drawRect(px - size / 2f, py - size * 0.25f, px + size / 2f, py + size * 0.25f, paint)
        // Latch
        paint.color = ColorPalette.AMBER_DARK.toArgb()
        canvas.drawRect(px - size * 0.06f, py - size * 0.25f, px + size * 0.06f, py - size * 0.15f, paint)
        // Handle
        paint.color = ColorPalette.METAL_LIGHT.toArgb()
        canvas.drawRect(px - size * 0.15f, py - size * 0.35f, px + size * 0.15f, py - size * 0.25f, paint)
    }

    private fun drawPCBlock(canvas: Canvas, px: Float, py: Float, size: Float) {
        paint.color = Color.rgb(40, 40, 40)
        canvas.drawRect(px - size * 0.35f, py - size * 0.4f, px + size * 0.35f, py + size * 0.4f, paint)
        // Front panel details
        paint.color = Color.rgb(60, 60, 60)
        canvas.drawRect(px - size * 0.25f, py - size * 0.3f, px + size * 0.25f, py + size * 0.1f, paint)
        // LED
        paint.color = Color.rgb(0, 200, 0)
        canvas.drawCircle(px + size * 0.2f, py + size * 0.25f, 2f, paint)
    }

    private fun drawSafe(canvas: Canvas, px: Float, py: Float, size: Float) {
        paint.color = Color.rgb(45, 45, 50)
        canvas.drawRect(px - size * 0.35f, py - size * 0.4f, px + size * 0.35f, py + size * 0.4f, paint)
        // Door outline
        paint.color = Color.rgb(70, 70, 80)
        paint.strokeWidth = 2f
        paint.style = Paint.Style.STROKE
        canvas.drawRect(px - size * 0.28f, py - size * 0.33f, px + size * 0.28f, py + size * 0.33f, paint)
        paint.style = Paint.Style.FILL
        // Dial
        paint.color = ColorPalette.METAL_LIGHT.toArgb()
        canvas.drawCircle(px + size * 0.15f, py, size * 0.1f, paint)
    }

    private fun drawFilingCabinet(canvas: Canvas, px: Float, py: Float, size: Float) {
        paint.color = Color.rgb(55, 55, 60)
        canvas.drawRect(px - size * 0.3f, py - size / 2f, px + size * 0.3f, py + size / 2f, paint)
        // Drawers
        paint.color = Color.rgb(65, 65, 70)
        for (i in 0..3) {
            val dy = py - size * 0.4f + i * size * 0.2f
            canvas.drawRect(px - size * 0.25f, dy, px + size * 0.25f, dy + size * 0.15f, paint)
            // Handle
            paint.color = ColorPalette.METAL_LIGHT.toArgb()
            canvas.drawRect(px - size * 0.05f, dy + size * 0.05f, px + size * 0.05f, dy + size * 0.1f, paint)
            paint.color = Color.rgb(65, 65, 70)
        }
    }

    private fun drawDrawer(canvas: Canvas, px: Float, py: Float, size: Float) {
        paint.color = ColorPalette.WOOD_BASE.toArgb()
        canvas.drawRect(px - size * 0.35f, py - size * 0.15f, px + size * 0.35f, py + size * 0.15f, paint)
        // Handle
        paint.color = ColorPalette.AMBER_DARK.toArgb()
        canvas.drawRect(px - size * 0.08f, py, px + size * 0.08f, py + size * 0.08f, paint)
    }

    private fun drawLooseLoot(canvas: Canvas, px: Float, py: Float, size: Float) {
        // Small item on floor — subtle glint
        paint.color = ColorPalette.AMBER_PRIMARY.toArgb()
        paint.alpha = 180
        canvas.drawCircle(px, py, size * 0.08f, paint)
        paint.alpha = 255
    }
}
