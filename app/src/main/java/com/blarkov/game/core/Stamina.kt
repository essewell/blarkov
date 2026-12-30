package com.blarkov.game.core

/** Stamina rules in one place, so the world, the HUD and the tests agree. Units are stamina points per second. */
object Stamina {
    /** Sprinting costs [Tuning.STAMINA_DRAIN_LIGHT] per second when light, rising in a straight line to [Tuning.STAMINA_DRAIN_AT_HEAVY_KG] at 40 kg. */
    fun drainPerSec(kg: Float): Float {
        val t = (kg / Tuning.STAMINA_HEAVY_KG).coerceIn(0f, 1f)
        return Tuning.STAMINA_DRAIN_LIGHT + (Tuning.STAMINA_DRAIN_AT_HEAVY_KG - Tuning.STAMINA_DRAIN_LIGHT) * t
    }

    fun regenPerSec(kg: Float): Float = Tuning.STAMINA_REGEN * if (kg >= Tuning.LOAD_FREE_KG) Tuning.STAMINA_REGEN_HEAVY_MULT else 1f

    /**
     * Advances [a]'s stamina by [dt]. [wantsSprint] is whether the player is pushing hard enough and moving. Sets
     * [Actor.sprinting] and [Actor.breathless]. Returns true on the tick the last of the stamina went.
     */
    fun update(a: Actor, wantsSprint: Boolean, dt: Float): Boolean {
        val kg = a.equipment.totalWeight()
        a.sprinting = wantsSprint && !a.breathless && a.stamina > 0f && !a.crouch
        var ranOut = false
        if (a.sprinting) {
            a.sinceSprint = 0f
            a.stamina -= drainPerSec(kg) * dt
            if (a.stamina <= 0f) { a.stamina = 0f; a.breathless = true; a.sprinting = false; ranOut = true }
        } else {
            a.sinceSprint += dt
            if (a.sinceSprint >= Tuning.STAMINA_REGEN_DELAY_SEC) a.stamina = minOf(a.staminaMax, a.stamina + regenPerSec(kg) * dt)
            if (a.breathless && a.stamina >= Tuning.STAMINA_RECOVER_AT) a.breathless = false
        }
        return ranOut
    }
}
