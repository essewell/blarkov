package com.tarkov.mobile.data.models

/**
 * Tracks health for each body part of an entity.
 * Head or Thorax reaching 0 = death.
 * Stomach 0 = bleed-out over time.
 * Limbs 0 (blacked) = penalties, overflow damage goes to thorax.
 */
data class BodyHealth(
    var head: Int = 35,
    var thorax: Int = 85,
    var stomach: Int = 70,
    var leftArm: Int = 60,
    var rightArm: Int = 60,
    var leftLeg: Int = 65,
    var rightLeg: Int = 65
) {
    companion object {
        /** Max HP values for each body part. */
        val MAX_HP = mapOf(
            BodyPart.HEAD to 35,
            BodyPart.THORAX to 85,
            BodyPart.STOMACH to 70,
            BodyPart.LEFT_ARM to 60,
            BodyPart.RIGHT_ARM to 60,
            BodyPart.LEFT_LEG to 65,
            BodyPart.RIGHT_LEG to 65
        )

        /** Factory: create full health. */
        fun full(): BodyHealth = BodyHealth()

        /** Factory: create with boss-level health (Reshank). */
        fun boss(): BodyHealth = BodyHealth(
            head = 100, thorax = 752, stomach = 150,
            leftArm = 120, rightArm = 120, leftLeg = 130, rightLeg = 130
        )
    }

    /** Check if entity is dead (head or thorax = 0). */
    fun isDead(): Boolean = head <= 0 || thorax <= 0

    /** Get current HP for a body part. */
    fun get(part: BodyPart): Int = when (part) {
        BodyPart.HEAD -> head
        BodyPart.THORAX -> thorax
        BodyPart.STOMACH -> stomach
        BodyPart.LEFT_ARM -> leftArm
        BodyPart.RIGHT_ARM -> rightArm
        BodyPart.LEFT_LEG -> leftLeg
        BodyPart.RIGHT_LEG -> rightLeg
    }

    /** Apply damage to a body part. Returns overflow damage if limb is blacked. */
    fun applyDamage(part: BodyPart, damage: Int): Int {
        if (isDead()) return 0
        val current = get(part)
        val max = MAX_HP[part] ?: 60
        return if (current <= 0) {
            // Limb already blacked — 50% overflow to thorax
            val overflow = (damage * 0.5f).toInt()
            thorax -= overflow
            overflow
        } else {
            val newVal = (current - damage).coerceAtLeast(0)
            when (part) {
                BodyPart.HEAD -> head = newVal
                BodyPart.THORAX -> thorax = newVal
                BodyPart.STOMACH -> stomach = newVal
                BodyPart.LEFT_ARM -> leftArm = newVal
                BodyPart.RIGHT_ARM -> rightArm = newVal
                BodyPart.LEFT_LEG -> leftLeg = newVal
                BodyPart.RIGHT_LEG -> rightLeg = newVal
            }
            if (newVal == 0 && part != BodyPart.HEAD && part != BodyPart.THORAX) {
                // Limb just blacked — no overflow from initial hit
                0
            } else {
                0
            }
        }
    }

    /** Get HP as a fraction (0.0 - 1.0) for a body part. */
    fun fraction(part: BodyPart): Float {
        val max = MAX_HP[part] ?: 60
        return get(part).toFloat() / max
    }

    /** Check if a limb is blacked (0 HP). */
    fun isBlacked(part: BodyPart): Boolean = get(part) <= 0

    /** Total HP across all parts (for display). */
    fun totalHp(): Int = head + thorax + stomach + leftArm + rightArm + leftLeg + rightLeg

    fun maxTotalHp(): Int = MAX_HP.values.sum()

    /** Overall health fraction. */
    fun overallFraction(): Float = totalHp().toFloat() / maxTotalHp()
}
