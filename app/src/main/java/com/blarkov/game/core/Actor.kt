package com.blarkov.game.core

/**
 * [label] is the name players read: Waders are the scavengers, Runners the armed raiders (the player is one too), Keepers
 * the Authority's last men at the sluices. Keepers stand together and are hostile to everyone else.
 */
enum class Faction(val label: String) { PLAYER("Runner"), SCAV("Wader"), PMC("Runner"), KEEPER("Keeper") }

enum class Part(val label: String, val max: Float, val hitWeight: Float) {
    HEAD("Head", 35f, 6f), THORAX("Chest", 85f, 30f), STOMACH("Stomach", 70f, 18f),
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

    /** Brings one blacked limb back to [frac] of its health. Returns false when no limb is blacked. */
    fun restoreLimb(frac: Float): Boolean {
        val p = Part.values().firstOrNull { !it.isVital && blacked(it) } ?: return false
        hp[p.ordinal] = max[p.ordinal] * frac
        return true
    }

    fun fullyHealthy() = Part.values().all { hp[it.ordinal] >= max[it.ordinal] } && !bleeding
}

/**
 * A character in the raid: the player, a scav or a PMC bot.
 * Thread-safety: mutate only on the game thread.
 */
class Actor(val id: Int, val name: String, val faction: Faction, var x: Float, var y: Float) {
    val radius = Tuning.ACTOR_RADIUS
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
    /** The rounds the player asked for by name; null reloads what is loaded already. */
    var reloadWith: ItemDef? = null
    var healLeft = 0f
    var healTotal = 0f
    var healItem: ItemStack? = null

    /** Reload beats still to come, as (fraction of the reload, step), in order. Presentation reads progress from [reloadFrac]. */
    var reloadPlan: List<Pair<Float, ReloadStep>> = emptyList()
    var reloadPlanIdx = 0

    // Presentation state, all derived from the simulation each tick. Nothing here changes gameplay.
    /** Surface under the feet and whether a roof is overhead. */
    var surface = Surface.GRASS
    var indoors = false
    /** Direction the legs point: the last direction of movement. */
    var moveAngle = 0f
    /** Total distance walked, so a walk cycle can be matched to ground speed. */
    var walkDist = 0f
    /** Distance left before the next footstep. */
    var strideLeft = 0f
    var leftFoot = false
    /** Seconds left of the hit reaction, and where the hit came from (direction of travel). */
    var flinch = 0f
    var flinchAngle = 0f
    var deathFall: DeathFall? = null
    var deathAngle = 0f

    /** Stamina in units (see [Stamina]); sprinting spends it. [sprintHeld] is the wish (set by input), [sprinting] what is happening. */
    var staminaMax = Tuning.STAMINA_MAX
    var stamina = Tuning.STAMINA_MAX
    var sprintHeld = false
    var sprinting = false
    /** True from running out of stamina until [Tuning.STAMINA_RECOVER_AT] is back: no sprinting, loud breathing. */
    var breathless = false
    var sinceSprint = 10f
    var breathTimer = 0f

    /** How the killing blow came, for the death screen: weapon id, tiles from the shooter, and the bearing to the shooter. */
    var killedWeapon: String? = null
    var killedDistance = 0f
    var killedFromAngle = 0f

    /** How far the weapon is up after spotting something, 0..1. Bots take 0.4 to 1.2 s (their tell) before the first shot. */
    var raise = 0f
    /** A Wader who dropped his gun and walks away with his hands up. */
    var surrendered = false
    /** The Lockkeeper: carries a lantern (a warm light before him), walks and never runs. */
    var isBoss = false
    /** Added to the penetration of every round this actor fires. */
    var penBonus = 0f

    var lastDamagedBy: Actor? = null
    /** The weapon of the last hit that landed on this actor, so that a bleed-out is still credited to it. */
    var lastDamageWeaponId = ""
    var lastDamageTime = -100f
    var killedBy: String? = null
    var killedPart: Part? = null
    var footstepTimer = 0f

    var brain: Brain? = null
    /** Bodies are searched like containers; this tracks how far. */
    var searchedSlots = 0

    val weapon: ItemStack? get() = equipment[activeSlot] ?: equipment[Slot.PRIMARY] ?: equipment[Slot.HOLSTER]
    val reloading get() = reloadLeft > 0f
    val reloadFrac get() = if (reloadLeft > 0f && reloadTotal > 0f) 1f - reloadLeft / reloadTotal else 0f
    val healFrac get() = if (healLeft > 0f && healTotal > 0f) 1f - healLeft / healTotal else 0f
    val gait get() = when { crouch -> Gait.CREEP; speedNow > Tuning.WALK_SPEED * Tuning.SPRINT_GAIT_FACTOR -> Gait.SPRINT; else -> Gait.WALK }
    val healing get() = healLeft > 0f
    val isPlayer get() = faction == Faction.PLAYER

    /** Drops any reload in progress along with its planned beats. */
    fun clearReload() { reloadLeft = 0f; reloadPlan = emptyList(); reloadPlanIdx = 0 }

    fun hostileTo(o: Actor): Boolean = when {
        o === this -> false
        faction == Faction.SCAV && o.faction == Faction.SCAV -> false
        faction == Faction.KEEPER && o.faction == Faction.KEEPER -> false
        else -> true
    }

    fun maxSpeed(): Float {
        var s = if (crouch) Tuning.CREEP_SPEED else Tuning.WALK_SPEED
        val overweight = equipment.totalWeight() - Tuning.LOAD_FREE_KG
        if (overweight > 0f) s *= (1f - overweight * Tuning.LOAD_SLOWDOWN_PER_KG).coerceAtLeast(Tuning.LOAD_MIN_SPEED_MULT)
        for (sl in listOf(Slot.ARMOR, Slot.HELMET)) equipment[sl]?.def?.armor?.let { s *= 1f - it.speedPenalty }
        if (health.blacked(Part.LLEG) || health.blacked(Part.RLEG)) s *= Tuning.BLACKED_LEG_SPEED_MULT
        if (healing) s *= Tuning.HEALING_SPEED_MULT
        return s
    }
}
