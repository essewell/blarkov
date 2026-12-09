package com.blarkov.game.core

enum class Faction { PLAYER, SCAV, PMC }

enum class Part(val label: String, val max: Float, val hitWeight: Float) {
    HEAD("Head", 35f, 7f), THORAX("Thorax", 85f, 30f), STOMACH("Stomach", 70f, 18f),
    LARM("L arm", 60f, 11f), RARM("R arm", 60f, 11f), LLEG("L leg", 65f, 11.5f), RLEG("R leg", 65f, 11.5f);

    val isVital get() = this == HEAD || this == THORAX
    companion object {
        private val totalWeight = values().sumOf { it.hitWeight.toDouble() }.toFloat()
        fun roll(r: Float): Part {
            var acc = r * totalWeight
            for (p in values()) { acc -= p.hitWeight; if (acc <= 0f) return p }
            return THORAX
        }
    }
}

/** Per-part health. Damage to a blacked (0 HP) limb spreads to the others, like the genre expects. */
class Health(maxMult: Float = 1f) {
    val max = FloatArray(Part.values().size) { Part.values()[it].max * maxMult }
    val hp = max.copyOf()
    var bleeding = false

    operator fun get(p: Part) = hp[p.ordinal]
    fun blacked(p: Part) = hp[p.ordinal] <= 0f
    val dead get() = hp[Part.HEAD.ordinal] <= 0f || hp[Part.THORAX.ordinal] <= 0f
    val total get() = hp.sum()
    val maxTotal get() = max.sum()

    /** Applies damage; returns true if this killed. */
    fun damage(p: Part, amount: Float): Boolean {
        if (amount <= 0f || dead) return false
        val i = p.ordinal
        if (hp[i] > 0f) {
            val over = amount - hp[i]
            hp[i] = (hp[i] - amount).coerceAtLeast(0f)
            if (over > 0f && !p.isVital) spread(over * 0.7f, p)
        } else if (!p.isVital) {
            spread(amount * 0.7f, p)
        }
        return dead
    }

    private fun spread(amount: Float, from: Part) {
        val targets = Part.values().filter { it != from && !blacked(it) }
        if (targets.isEmpty()) return
        val each = amount / targets.size
        for (t in targets) hp[t.ordinal] = (hp[t.ordinal] - each).coerceAtLeast(0f)
    }

    /** Heals up to [pool] HP over damaged, non-blacked parts (most damaged first). Returns HP used. */
    fun heal(pool: Float, fixBlacked: Boolean): Float {
        var left = pool
        if (fixBlacked) for (p in Part.values()) if (blacked(p) && !p.isVital) hp[p.ordinal] = max[p.ordinal] * 0.3f
        while (left > 0.5f) {
            val p = Part.values().filter { !blacked(it) && hp[it.ordinal] < max[it.ordinal] }
                .maxByOrNull { max[it.ordinal] - hp[it.ordinal] } ?: break
            val add = minOf(left, max[p.ordinal] - hp[p.ordinal])
            hp[p.ordinal] += add; left -= add
        }
        return pool - left
    }

    fun fullyHealthy() = Part.values().all { hp[it.ordinal] >= max[it.ordinal] } && !bleeding
}

/**
 * A character in the raid: the player, a scav or a PMC bot.
 * Thread-safety: mutate only on the game thread.
 */
class Actor(val id: Int, val name: String, val faction: Faction, var x: Float, var y: Float) {
    val radius = 0.35f
    val equipment = Equipment()
    var health = Health()
    var alive = true

    /** Aim direction in radians (0 = east, +y is south). */
    var aim = 0f
    var moveX = 0f
    var moveY = 0f
    var crouch = false
    var speedNow = 0f

    var activeSlot = Slot.PRIMARY
    var triggerHeld = false
    var triggerWasHeld = false
    var fireCooldown = 0f
    /** Current recoil bloom in degrees. */
    var bloom = 0f
    /** Seconds since the last shot; recoil only recovers once you stop firing. */
    var sinceShot = 10f

    var reloadLeft = 0f
    var reloadTotal = 0f
    var healLeft = 0f
    var healTotal = 0f
    var healItem: ItemStack? = null

    var lastDamagedBy: Actor? = null
    var lastDamageTime = -100f
    var killedBy: String? = null
    var killedPart: Part? = null
    var footstepTimer = 0f

    var brain: Brain? = null
    /** Bodies are searched like containers; this tracks how far. */
    var searchedSlots = 0

    val weapon: ItemStack? get() = equipment[activeSlot] ?: equipment[Slot.PRIMARY] ?: equipment[Slot.HOLSTER]
    val reloading get() = reloadLeft > 0f
    val healing get() = healLeft > 0f
    val isPlayer get() = faction == Faction.PLAYER

    fun hostileTo(o: Actor): Boolean = when {
        o === this -> false
        faction == Faction.SCAV && o.faction == Faction.SCAV -> false
        else -> true
    }

    fun maxSpeed(): Float {
        var s = if (crouch) 2.2f else 4.4f
        val overweight = equipment.totalWeight() - 22f
        if (overweight > 0f) s *= (1f - overweight * 0.012f).coerceAtLeast(0.6f)
        for (sl in listOf(Slot.ARMOR, Slot.HELMET)) equipment[sl]?.def?.armor?.let { s *= 1f - it.speedPenalty }
        if (health.blacked(Part.LLEG) || health.blacked(Part.RLEG)) s *= 0.6f
        if (healing) s *= 0.5f
        return s
    }
}
