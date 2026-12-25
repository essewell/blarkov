package com.blarkov.game.core

/** Named simulation numbers. Behaviour constants only; art numbers live in the art bible. */
object Tuning {
    const val ACTOR_RADIUS = 0.35f
    const val WALK_SPEED = 4.4f
    const val CREEP_SPEED = 2.2f
    /** Carried kg above this slows you down (and makes footsteps heavy). */
    const val LOAD_FREE_KG = 22f
    const val LOAD_SLOWDOWN_PER_KG = 0.012f
    const val LOAD_MIN_SPEED_MULT = 0.6f
    const val BLACKED_LEG_SPEED_MULT = 0.6f
    const val HEALING_SPEED_MULT = 0.5f

    /** Above this speed (tiles/s) a standing actor is loud and counts as sprinting. */
    const val SPRINT_SPEED = 3f
    const val STEP_NOISE_INTERVAL_SEC = 0.45f
    const val STEP_NOISE_RADIUS = 7f
    const val DOOR_NOISE_RADIUS = 5f
    const val SWITCH_NOISE_RADIUS = 25f

    /** Distance moved per footstep, by gait. */
    /** Moving faster than this multiple of walking speed counts as a sprint gait. */
    const val SPRINT_GAIT_FACTOR = 1.05f
    /** A raid left after this long, or with this much XP, counts as survived rather than left early. */
    const val SURVIVE_TIME_SEC = 420f
    const val SURVIVE_XP = 300
    // People are drawn 1.45x their model size (art bible, section 2), so a step of the model covers 1.45x as much ground.
    const val STRIDE_CREEP = 0.55f * 1.45f
    const val STRIDE_WALK = 0.8f * 1.45f
    const val STRIDE_SPRINT = 1.15f * 1.45f
    /** Carried kg where a footstep stops being light. */
    const val LOAD_MEDIUM_KG = 10f

    const val MUZZLE_OFFSET = 0.55f
    const val BULLET_RANGE = 70f
    /** Pump guns eject their shell on the pump stroke, this long after the shot. */
    const val PUMP_EJECT_DELAY_SEC = 0.45f
    /** A bullet passing the player closer than this (and missing) is a near miss. */
    const val NEAR_MISS_RADIUS = 1.4f
    /** How far past a wall edge to look when asking what a bullet hit. */
    const val IMPACT_PROBE = 0.02f
    const val HIT_FLINCH_SEC = 0.25f
    const val AIM_PUNCH_DEG = 3f

    const val INTERACT_RADIUS = 1.6f
    const val DOOR_PREFERENCE_PENALTY = 0.3f
    const val LOOT_CLOSE_RADIUS = 2.2f
    const val SEARCH_XP_PER_ITEM = 5

    /** Body falls toward the shot: within this of straight-on it falls back, within it of straight-behind it falls forward. */
    const val FALL_BACK_ARC_RAD = 1.05f
    const val FALL_FRONT_ARC_RAD = 2.09f

    // Stamina and sprinting (docs/CONTENT.md section 1).
    const val STAMINA_MAX = 100f
    /** Pushing the move stick past this share of its travel sprints. */
    const val SPRINT_STICK = 0.92f
    const val SPRINT_MULT = 1.35f
    const val STAMINA_DRAIN_LIGHT = 12f
    const val STAMINA_DRAIN_AT_HEAVY_KG = 26f
    /** Carried kg at which the drain reaches [STAMINA_DRAIN_AT_HEAVY_KG]. */
    const val STAMINA_HEAVY_KG = 40f
    const val STAMINA_REGEN = 14f
    const val STAMINA_REGEN_DELAY_SEC = 0.8f
    /** Regeneration is multiplied by this while carrying [LOAD_FREE_KG] or more. */
    const val STAMINA_REGEN_HEAVY_MULT = 0.5f
    const val STAMINA_RECOVER_AT = 25f
    /** Breathing hard is heard this far, and re-announced this often. */
    const val BREATH_NOISE_RADIUS = 4f
    const val BREATH_NOISE_INTERVAL_SEC = 0.6f
    /** The gun comes up this long after sprinting stops. */
    const val GUN_UP_SEC = 0.2f

    // What the player hears at the screen edge (see [RippleTracker]).
    /** Beyond this, or behind a wall, a sound is outside sight and gets a ripple. */
    const val RIPPLE_SIGHT_TILES = 12f
    const val RIPPLE_STEP_RADIUS = 10f
    const val RIPPLE_DOOR_RADIUS = 14f
    const val RIPPLE_BARK_RADIUS = 22f
    const val RIPPLE_LIFE_SEC = 1.6f
    const val RIPPLE_MAX = 12
}
