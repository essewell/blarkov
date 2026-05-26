package com.tarkov.mobile.game.entities

import com.tarkov.mobile.config.GameConfig
import com.tarkov.mobile.data.models.*

/**
 * Base entity class for all characters in the game (player, AI).
 * Thread-safety: Entity is mutated only on the game update thread.
 * Render thread reads position/health via GameState snapshot.
 */
open class Entity(
    val id: String,
    val type: AIType? = null,  // null = player
    var x: Float = 0f,         // Position in tile coordinates (float for smooth movement)
    var y: Float = 0f,
    var rotation: Float = 0f,  // Facing direction in degrees, 0 = right
    val health: BodyHealth = BodyHealth.full(),
    var stance: Stance = Stance.STAND,
    var isAlive: Boolean = true
) {
    // Movement
    var moveSpeed: Float = GameConfig.PLAYER_MOVE_SPEED
    var velocityX: Float = 0f
    var velocityY: Float = 0f

    // Combat
    var equippedWeapon: WeaponInstance? = null
    var armorVest: ArmorItem? = null
    var helmet: ArmorItem? = null
    var isReloading: Boolean = false
    var reloadTimerMs: Long = 0
    var isFiring: Boolean = false
    var fireCooldownMs: Float = 0f
    var currentAmmoType: AmmoType? = null

    // AI
    var aiState: AIState = AIState.IDLE
    var lastKnownTargetX: Float = 0f
    var lastKnownTargetY: Float = 0f
    var patrolIndex: Int = 0
    var alertTimerMs: Float = 0f
    var investigateX: Float = 0f
    var investigateY: Float = 0f

    // Effects
    var muzzleFlashTimerMs: Float = 0f
    var hitFlashTimerMs: Float = 0f

    fun centerX(): Float = x + 0.5f
    fun centerY(): Float = y + 0.5f

    fun setPosition(tx: Float, ty: Float) {
        x = tx
        y = ty
    }

    /** Apply damage with body part targeting. Returns true if killed. */
    fun takeDamage(part: BodyPart, damage: Int): Boolean {
        if (!isAlive) return false
        health.applyDamage(part, damage)
        hitFlashTimerMs = 100f
        if (health.isDead()) {
            isAlive = false
            return true
        }
        return false
    }

    /** Get effective movement speed based on stance and equipment. */
    fun getEffectiveSpeed(): Float {
        var speed = moveSpeed
        when (stance) {
            Stance.CROUCH -> speed *= GameConfig.CROUCH_MULTIPLIER
            Stance.PRONE -> speed *= GameConfig.PRONE_MULTIPLIER
            else -> {} // Standing uses base speed
        }
        // Weight penalty
        val totalWeight = getTotalWeight()
        if (totalWeight > GameConfig.WEIGHT_THRESHOLD_KG) {
            val excess = totalWeight - GameConfig.WEIGHT_THRESHOLD_KG
            speed *= (1f - excess * GameConfig.WEIGHT_SPEED_PENALTY_PER_KG).coerceAtLeast(0.3f)
        }
        // Leg damage penalty
        if (health.isBlacked(BodyPart.LEFT_LEG) || health.isBlacked(BodyPart.RIGHT_LEG)) {
            speed *= 0.4f
        }
        return speed.coerceAtLeast(0.5f)
    }

    fun getTotalWeight(): Float {
        var w = 0f
        equippedWeapon?.let { w += it.weapon.weight }
        armorVest?.let { w += it.weight }
        helmet?.let { w += it.weight }
        return w
    }

    fun canFire(): Boolean {
        if (!isAlive) return false
        if (isReloading) return false
        if (fireCooldownMs > 0) return false
        val wep = equippedWeapon ?: return false
        return wep.currentMagazine > 0
    }

    fun startReload() {
        if (isReloading) return
        equippedWeapon?.let { wep ->
            if (wep.currentMagazine < wep.weapon.maxMagazineCapacity && wep.reserveAmmo > 0) {
                isReloading = true
                reloadTimerMs = wep.weapon.reloadTimeMs
            }
        }
    }

    fun updateReload(dtMs: Float) {
        if (!isReloading) return
        reloadTimerMs -= dtMs.toLong()
        if (reloadTimerMs <= 0) {
            finishReload()
        }
    }

    private fun finishReload() {
        equippedWeapon?.let { wep ->
            val needed = wep.weapon.maxMagazineCapacity - wep.currentMagazine
            val available = wep.reserveAmmo.coerceAtMost(needed)
            wep.currentMagazine += available
            wep.reserveAmmo -= available
        }
        isReloading = false
        reloadTimerMs = 0
    }

    /** Cancel reload (e.g., player moved). */
    fun cancelReload() {
        isReloading = false
        reloadTimerMs = 0
    }

    /** Get armor covering a body part. */
    fun getArmorForPart(part: BodyPart): ArmorItem? = when (part) {
        BodyPart.HEAD -> helmet
        BodyPart.THORAX, BodyPart.STOMACH -> armorVest
        else -> null // Limbs never armored in this build
    }
}

/** Mutable weapon instance with current ammo count. */
data class WeaponInstance(
    val weapon: Weapon,
    var currentMagazine: Int,
    var reserveAmmo: Int,
    var loadedAmmoType: AmmoType? = null
) {
    companion object {
        fun create(weapon: Weapon, ammoType: AmmoType? = null): WeaponInstance {
            return WeaponInstance(
                weapon = weapon,
                currentMagazine = weapon.magazineCapacity,
                reserveAmmo = weapon.magazineCapacity * 2,
                loadedAmmoType = ammoType
            )
        }
    }
}

/** AI state machine states. */
enum class AIState {
    IDLE, PATROL, ALERT, INVESTIGATE, ENGAGE, SUPPRESS, REPOSITION, FLEE
}
