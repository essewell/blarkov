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

    /** The player pushing at a wall is led to an open door that is ahead within this far and off to the side by this much, at this share of his speed. */
    const val DOOR_LEAD_AHEAD_TILES = 1.6f
    const val DOOR_LEAD_SIDE_TILES = 0.85f
    const val DOOR_LEAD_SPEED_SHARE = 0.5f

    const val INTERACT_RADIUS = 1.6f
    const val DOOR_PREFERENCE_PENALTY = 0.3f
    /** The sluice wheel counts as this much nearer than it is. */
    const val WHEEL_PREFERENCE = 0.5f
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

    /** Runners start at least this far from the player, so the first minutes are quiet. */
    const val RUNNER_SPAWN_MIN_TILES = 55f
    /** With the Lockkeeper out, the player lands at least this far from the Pump House. */
    const val KEEPER_SPAWN_MIN_TILES = 45f

    /** What is left of a round's damage when armor stops it. */
    const val BLOCKED_DAMAGE = 0.3f

    // Bots (docs/CONTENT.md sections 1 and 2). Budgets keep 16 bots cheap: whatever a bot cannot afford this tick waits for the next.
    const val AI_PATHS_PER_TICK = 3
    const val AI_COVER_EVALS_PER_TICK = 90
    /** How far from the bot to look for cover, in tiles, and the nearest to the threat a cover tile may be. */
    const val COVER_RADIUS = 6
    const val COVER_MIN_THREAT_TILES = 3.5f
    const val COVER_FLEE_MIN_THREAT_TILES = 7f
    /** Below this share of health a Wader alone may drop his gun and walk away; any bot below its profile's flee share runs. */
    const val GIVE_UP_BELOW = 0.35f
    const val GIVE_UP_CHANCE = 0.6f
    const val GIVE_UP_ALONE_TILES = 18f
    /** Seconds before a surrendered Wader is out of the raid. */
    const val GIVE_UP_LEAVE_SEC = 25f
    const val FLANK_MAX_SEC = 12f
    /** Closest two bots of one side stand to each other, tiles; the drawn figure is wider than the body circle. */
    const val FRIEND_APART_TILES = 1.05f
    /** Share of the usual push applied between that distance and touching. */
    const val FRIEND_APART_PUSH = 0.25f
    const val SQUAD_TILES = 25f

    // How much there is to find (see docs/BALANCE.md).
    /** Share of the map's containers that hold anything in a raid. */
    const val LOOT_BOX_SHARE = 0.5f
    /** Things priced at or above this turn up this much less often in the ordinary tables. */
    const val LOOT_DEAR_PRICE = 12_000
    const val LOOT_DEAR_WEIGHT = 0.02f
    /** The dear things the stations are built from keep more of their weight, or the third levels could never be built. */
    val LOOT_STATION_WEIGHT = mapOf(Catalog.FUEL to 0.6f, Catalog.BATTERY to 0.9f, Catalog.CHAIN to 0.3f, Catalog.BOARD to 0.2f, Catalog.CRYPTO to 0.1f, Catalog.GPU to 0.4f)
    const val LOOT_MONEY_SCALE = 0.15f

    /** Shots by the same bot at the player closer together than this are one engagement (the balance report counts warnings per engagement). */
    const val ENGAGEMENT_GAP_SEC = 4f

    // The first raid (docs/CONTENT.md section 6).
    const val FIRST_RAID_WADERS = 4
    const val FIRST_RAID_NO_RUNNERS_SEC = 360f
    /** One Runner, not three, comes to the first raid. */
    const val FIRST_RAID_RUNNERS = 1
    /** Where the first raid starts: on the road south of the Chandlery, far enough from the map edge that the first picture is ground, water and a roof, not forest. */
    val FIRST_RAID_START = 14.5f to 15.5f
    /** The first building, whose boxes are all there in the first raid. */
    const val FIRST_RAID_RICH_AREA = "Chandlery"
    /** The near Wader's route: along the Chandlery forecourt from its east end, so the first sight of a man is one a player going to the first building walks into. */
    val FIRST_RAID_NEAR_ROUTE = listOf(30f to 10.5f, 24f to 10.5f, 19f to 10.5f, 24f to 10.5f)
    /** His first waypoint is at least this far from the start and at most this far (the test that the first raid has one such man). */
    const val FIRST_RAID_NEAR_MIN = 12f
    const val FIRST_RAID_NEAR_MAX = 24f
    /** A player who has not had him on screen by this time (a still one, or one who went the other way) is walked up to by him, so the aim lesson is never left without a man. */
    const val FIRST_RAID_MEET_SEC = 55f
    /** He is not there at the start: he comes out onto the forecourt (out of the player's sight) after the first few seconds, so the first thing the player does is not a fight. */
    const val FIRST_RAID_NEAR_SEC = 25f
    /** Rounds the near Wader has in all; then he gives up. Of 200 players who only stand there 17 % died with 24 of them, 6 % with 16. */
    const val FIRST_RAID_NEAR_ROUNDS = 20

    /** What the player's screen shows (render/Camera.kt: REST, AIM and the leads there; core/ViewBox.kt): a bot that cannot be seen holds its fire and closes in instead. */
    const val CAMERA_REST_TILES = 13f
    const val CAMERA_AIM_TILES = 11.5f
    const val CAMERA_LEAD_REST = 0.6f
    const val CAMERA_LEAD_AIM = 3.2f
    const val CAMERA_LEAD_Y_SHARE = 0.6f
    /** Narrowest screen the game is built for (16:9), used where the real one is not known. */
    const val VIEW_ASPECT_MIN = 16f / 9f
    /** Kept in from the picture's edge: the camera follows a little behind, shakes and kicks. */
    const val VIEW_MARGIN_TILES = 1.5f
    /** The exit strip and its name, as shares of the screen height: how far down from the top edge, and half as wide as it gets. */
    const val STRIP_DEPTH_SHARE = 0.21f
    const val STRIP_HALF_WIDTH_SHARE = 0.42f

    // The Lockkeeper.
    const val BOSS_HEALTH_MULT = 1.6f
    /** Added to the penetration of every round he fires: Boar rounds that go through class 4 and 5 plate. */
    const val BOSS_PEN_BONUS = 25f
    /** The share of full speed he never exceeds: he walks. */
    const val BOSS_WALK = 0.45f
    const val BOSS_RETREAT_AT = 0.5f
    const val BOSS_SLUICE_AT = 0.35f
    const val BOSS_HEAL_SEC = 6f
    const val BELL_PAUSE_SEC = 1.6f
    /** He rings for a shot heard this close, and not again before this many seconds have passed. */
    const val BELL_HEAR_SHOT_TILES = 30f
    const val BELL_COOLDOWN_SEC = 45f
    /** Far enough that the whole map hears it. */
    const val BELL_RADIUS = 400f
    /** Bots that are not keepers come to the bell only from this close. */
    const val BELL_OTHERS_TILES = 40f
    const val SLUICE_BLACKOUT_SEC = 20f
    const val SLUICE_BLACKOUT_RADIUS = 16f
}
