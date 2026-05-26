package com.tarkov.mobile.game.systems

import android.util.Log
import com.tarkov.mobile.config.GameConfig
import com.tarkov.mobile.data.models.*
import com.tarkov.mobile.game.*
import com.tarkov.mobile.game.entities.Entity
import com.tarkov.mobile.game.map.MapData
import kotlin.math.max
import kotlin.random.Random

/**
 * Handles all combat mechanics: projectile movement, collision detection,
 * and the full EFT ballistics damage resolution model.
 *
 * Thread-safety: Called only from GameLoop.update() on the game update thread.
 */
class CombatSystem(private val gameState: GameState) {

    private val TAG = "CombatSystem"

    /** Update all projectiles: move, check collisions, resolve hits. */
    fun updateProjectiles(dtMs: Float) {
        val dtSec = dtMs / 1000f
        val projectiles = gameState.projectiles.value.toMutableList()
        val toRemove = mutableListOf<Projectile>()
        val newDecals = mutableListOf<BloodDecal>()

        for (proj in projectiles) {
            // Move
            val newX = proj.x + proj.vx * dtSec
            val newY = proj.y + proj.vy * dtSec
            val distStep = kotlin.math.hypot(newX - proj.x, newY - proj.y)
            val newDist = proj.distanceTraveled + distStep

            // Check max range
            if (newDist >= proj.maxRange) {
                toRemove.add(proj)
                continue
            }

            // Check wall collision (line segment vs tile grid)
            val hitWall = checkWallCollision(proj.x, proj.y, newX, newY, proj.ammoType)
            if (hitWall != null) {
                // Wall impact effect
                gameState.addEffect(GameEffect(
                    type = EffectType.WALL_IMPACT,
                    x = hitWall.first, y = hitWall.second,
                    durationMs = 300
                ))
                toRemove.add(proj)
                continue
            }

            // Check entity collision
            val hitEntity = checkEntityCollision(proj, newX, newY)
            if (hitEntity != null) {
                // Determine hit body part (randomized with bias toward center mass)
                val hitPart = rollHitBodyPart()

                // Resolve damage with full ballistics
                val killed = resolveHit(proj, hitEntity, hitPart)

                // Blood decal
                newDecals.add(BloodDecal(
                    x = newX, y = newY,
                    size = 0.3f + Random.nextFloat() * 0.5f,
                    rotation = Random.nextFloat() * 360f
                ))

                if (killed) {
                    handleKill(proj, hitEntity)
                }

                toRemove.add(proj)
                continue
            }

            // Update projectile position
            val idx = projectiles.indexOf(proj)
            if (idx >= 0) {
                projectiles[idx] = proj.copy(
                    x = newX, y = newY,
                    distanceTraveled = newDist
                )
            }
        }

        // Remove expired projectiles
        val remaining = projectiles.filterNot { p -> toRemove.any { it.id == p.id } }
        gameState.setProjectiles(remaining)

        // Add blood decals
        newDecals.forEach { gameState.addBloodDecal(it) }
    }

    /**
     * Full EFT ballistics hit resolution.
     * Returns true if target was killed.
     *
     * Big-O: O(1) — constant time lookup for armor and damage calc.
     */
    fun resolveHit(projectile: Projectile, target: Entity, hitBodyPart: BodyPart): Boolean {
        try {
            val ammo = projectile.ammoType

            // Step 1: Check if body part is armored
            val armor = target.getArmorForPart(hitBodyPart)

            if (armor == null) {
                // No armor — direct flesh damage
                val killed = target.takeDamage(hitBodyPart, ammo.damage)
                Log.d(TAG, "Hit ${target.id} ${hitBodyPart.name} for ${ammo.damage} (unarmored)")
                return killed
            }

            // Step 2: Calculate effective protection
            val currentDurability = armor.maxDurability // Simplified: don't track per-raid durability
            val effectiveProtection = armor.armorClass * (currentDurability / armor.maxDurability)

            // Step 3: Calculate penetration chance
            val penDelta = ammo.penetration - effectiveProtection * 10
            val penChance = when {
                penDelta > 20  -> 0.95f
                penDelta > 10  -> 0.75f
                penDelta > 0   -> 0.50f
                penDelta > -10 -> 0.25f
                penDelta > -20 -> 0.10f
                else           -> 0.02f
            }
            val penetrated = Random.nextFloat() < penChance

            // Step 4: Apply armor durability damage (simplified)
            // In full implementation, track per-instance durability

            // Step 5: Apply flesh damage
            if (penetrated) {
                val fleshDamage = (ammo.damage * (1f - penChance * 0.3f)).toInt()
                val killed = target.takeDamage(hitBodyPart, fleshDamage)
                Log.d(TAG, "Hit ${target.id} ${hitBodyPart.name} for $fleshDamage (PENETRATED, chance=${"%.2f".format(penChance)})")

                // Step 6: Fragmentation check
                if (Random.nextFloat() < ammo.fragmentationChance) {
                    val fragmentDamage = (ammo.damage * 0.5f).toInt()
                    val randomLimb = BodyPart.values().random()
                    target.takeDamage(randomLimb, fragmentDamage)
                    Log.d(TAG, "Fragmentation hit ${randomLimb.name} for $fragmentDamage")
                }

                return killed
            } else {
                // Blunt damage through armor
                val bluntDamage = max(1, (ammo.damage * 0.1f * (1f - currentDurability / armor.maxDurability)).toInt())
                val killed = target.takeDamage(hitBodyPart, bluntDamage)
                Log.d(TAG, "Hit ${target.id} ${hitBodyPart.name} for $bluntDamage (BLOCKED, blunt)")
                return killed
            }

        } catch (e: Exception) {
            Log.e(TAG, "Error resolving hit: ${e.message}", e)
            return false
        }
    }

    /** Roll which body part was hit. Weighted toward thorax (center mass). */
    private fun rollHitBodyPart(): BodyPart {
        val roll = Random.nextFloat()
        return when {
            roll < 0.05f -> BodyPart.HEAD        // 5% headshot
            roll < 0.45f -> BodyPart.THORAX      // 40% thorax
            roll < 0.60f -> BodyPart.STOMACH     // 15% stomach
            roll < 0.70f -> BodyPart.LEFT_ARM    // 10% left arm
            roll < 0.80f -> BodyPart.RIGHT_ARM   // 10% right arm
            roll < 0.90f -> BodyPart.LEFT_LEG    // 10% left leg
            else -> BodyPart.RIGHT_LEG           // 10% right leg
        }
    }

    /**
     * Check line segment against wall tiles.
     * Returns collision point or null if clear.
     * Uses grid-based spatial hashing — O(k) where k = tiles on line segment.
     */
    private fun checkWallCollision(
        x0: Float, y0: Float, x1: Float, y1: Float, ammo: AmmoType
    ): Pair<Float, Float>? {
        val dx = x1 - x0
        val dy = y1 - y0
        val dist = kotlin.math.hypot(dx, dy)
        if (dist < 0.01f) return null

        val steps = (dist * 2).toInt().coerceAtLeast(2)
        for (i in 0 until steps) {
            val t = i.toFloat() / steps
            val cx = x0 + dx * t
            val cy = y0 + dy * t
            val ix = cx.toInt()
            val iy = cy.toInt()

            if (MapData.blocksBullets(ix, iy)) {
                // Check wood cover penetration
                if (MapData.isWoodCover(ix, iy)) {
                    val penRoll = Random.nextFloat()
                    if (penRoll < 0.5f) {
                        // Bullet penetrates wood
                        continue
                    }
                }
                return Pair(cx, cy)
            }
        }
        return null
    }

    /**
     * Check projectile against all entities (except owner).
     * Broad phase: simple distance check. O(n) for n entities.
     * In full implementation, use spatial hash grid for O(1) average.
     */
    private fun checkEntityCollision(proj: Projectile, newX: Float, newY: Float): Entity? {
        val allEntities = gameState.entities.value + gameState.player
        for (entity in allEntities) {
            if (entity.id == proj.ownerId) continue
            if (!entity.isAlive) continue

            val dist = MapData.distance(newX, newY, entity.centerX(), entity.centerY())
            if (dist < 0.6f) { // Entity hit radius
                return entity
            }
        }
        return null
    }

    private fun handleKill(proj: Projectile, victim: Entity) {
        val killerId = proj.ownerId
        if (killerId == "player") {
            val xp = when (victim.type) {
                AIType.SCAV -> GameConfig.XP_SCAV_KILL
                AIType.AI_PMC -> GameConfig.XP_PMC_KILL
                AIType.BOSS -> GameConfig.XP_BOSS_KILL
                AIType.BOSS_GUARD -> GameConfig.XP_GUARD_KILL
                null -> 0
            }
            gameState.addXp(xp)
            when (victim.type) {
                AIType.SCAV -> gameState.killsScav++
                AIType.AI_PMC -> gameState.killsPmc++
                AIType.BOSS -> {}
                AIType.BOSS_GUARD -> {}
                null -> {}
            }
            val name = when (victim.type) {
                AIType.SCAV -> "Scav"
                AIType.AI_PMC -> "PMC"
                AIType.BOSS -> "Reshank (BOSS)"
                AIType.BOSS_GUARD -> "Guard"
                null -> "?"
            }
            gameState.addNotification("Killed $name (+$xp XP)")
        }
    }

    /** AI fires at a target. Returns true if shot was fired. */
    fun aiFire(ai: Entity, targetX: Float, targetY: Float): Boolean {
        if (!ai.canFire()) {
            if (ai.equippedWeapon?.currentMagazine == 0) {
                ai.startReload()
            }
            return false
        }

        try {
            val weapon = ai.equippedWeapon ?: return false
            val ammo = ai.currentAmmoType ?: return false

            // Check line of sight
            if (!MapData.hasLineOfSight(ai.centerX(), ai.centerY(), targetX, targetY)) {
                return false
            }

            // Consume ammo
            weapon.currentMagazine--
            ai.fireCooldownMs = 60000f / weapon.weapon.fireRateRPM

            // Calculate aim with accuracy spread
            val baseAngle = kotlin.math.atan2(targetY - ai.centerY(), targetX - ai.centerX())
            val spreadDeg = when (ai.type) {
                AIType.SCAV -> GameConfig.SCAV_ACCURACY_SPREAD_DEG
                AIType.AI_PMC -> GameConfig.AI_PMC_ACCURACY_SPREAD_DEG
                AIType.BOSS, AIType.BOSS_GUARD -> GameConfig.BOSS_ACCURACY_SPREAD_DEG
                null -> 10f
            }
            val spreadRad = Math.toRadians((Random.nextFloat() * spreadDeg * 2 - spreadDeg).toDouble())
            val finalAngle = baseAngle + spreadRad

            val vx = (kotlin.math.cos(finalAngle) * ammo.velocity / 32f).toFloat()
            val vy = (kotlin.math.sin(finalAngle) * ammo.velocity / 32f).toFloat()

            val proj = Projectile(
                id = "proj_ai_${System.currentTimeMillis()}_${Random.nextInt(10000)}",
                x = ai.centerX(),
                y = ai.centerY(),
                vx = vx, vy = vy,
                ammoType = ammo,
                ownerId = ai.id
            )
            gameState.addProjectile(proj)

            // Muzzle flash
            gameState.addEffect(GameEffect(
                type = EffectType.MUZZLE_FLASH,
                x = ai.centerX() + kotlin.math.cos(finalAngle).toFloat() * 0.8f,
                y = ai.centerY() + kotlin.math.sin(finalAngle).toFloat() * 0.8f,
                rotation = Math.toDegrees(finalAngle).toFloat(),
                durationMs = 60
            ))

            return true

        } catch (e: Exception) {
            Log.e(TAG, "Error in AI fire: ${e.message}", e)
            return false
        }
    }
}
