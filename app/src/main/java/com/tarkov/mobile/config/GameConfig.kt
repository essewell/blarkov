package com.tarkov.mobile.config

/**
 * ALL tunable game constants in one place.
 * Every magic number in the game lives here with an explanation.
 * Change values here to balance the game without hunting through code.
 */
object GameConfig {

    // ─── DISPLAY ──────────────────────────────────────────────────────────────
    /** Logical pixels per tile. All game coordinates use this as base unit. */
    const val TILE_SIZE = 32

    /** Upscale factor for rendering — sprites drawn at 2x for chunky pixel look. */
    const val RENDER_SCALE = 2

    /** Effective tile size in render pixels. */
    const val RENDER_TILE_SIZE = TILE_SIZE * RENDER_SCALE

    /** Map width in tiles. 80 tiles = 2560 logical pixels. */
    const val MAP_WIDTH_TILES = 80

    /** Map height in tiles. 60 tiles = 1920 logical pixels. */
    const val MAP_HEIGHT_TILES = 60

    /** Target game update rate in Hz. Fixed timestep at 60 FPS. */
    const val UPDATE_RATE_HZ = 60

    /** Fixed update interval in milliseconds: 1000 / 60 ≈ 16.67ms. */
    const val UPDATE_INTERVAL_MS = 1000L / UPDATE_RATE_HZ

    /** Maximum catch-up update steps per frame to prevent spiral of death. */
    const val MAX_CATCH_UP_STEPS = 5

    // ─── CAMERA ───────────────────────────────────────────────────────────────
    /** Camera lerp factor per frame (0.0-1.0). Higher = snappier follow. */
    const val CAMERA_LERP_FACTOR = 0.1f

    /** Camera deadzone radius in tiles — player can move this much without camera following. */
    const val CAMERA_DEADZONE_TILES = 2f

    // ─── RAID PARAMETERS ──────────────────────────────────────────────────────
    /** Default raid duration in minutes. 25 min = authentic Tarkov feel. */
    const val RAID_DURATION_MINUTES = 25

    /** Debug raid duration in minutes — fast for testing. */
    const val RAID_DURATION_MINUTES_DEBUG = 5

    /** Extraction wait time in seconds — player must stand still this long. */
    const val EXTRACTION_WAIT_SECONDS = 4

    /** Radius in tiles around extract that must be clear of enemies. */
    const val EXTRACTION_CLEAR_RADIUS_TILES = 15f

    /** Minimum raid time in minutes for "Survived" status (not Run Through). */
    const val SURVIVED_MIN_TIME_MINUTES = 7

    /** Minimum XP for "Survived" status (alternative to time threshold). */
    const val SURVIVED_MIN_XP = 200

    /** Chance (0.0-1.0) that ZIL Vehicle extract is active per raid. */
    const val ZIL_EXTRACT_ACTIVE_CHANCE = 0.70f

    /** Boss spawn chance per raid (0.0-1.0). */
    const val BOSS_SPAWN_CHANCE = 0.35f

    // ─── PLAYER MOVEMENT ──────────────────────────────────────────────────────
    /** Player base movement speed in tiles per second. */
    const val PLAYER_MOVE_SPEED = 4.0f

    /** Sprint speed multiplier. Applied to base speed. */
    const val SPRINT_MULTIPLIER = 1.6f

    /** Crouch speed multiplier. Slower but quieter. */
    const val CROUCH_MULTIPLIER = 0.5f

    /** Prone speed multiplier (if implemented). */
    const val PRONE_MULTIPLIER = 0.25f

    /** Movement speed reduction per kg of weight over threshold. */
    const val WEIGHT_SPEED_PENALTY_PER_KG = 0.03f

    /** Weight threshold in kg before penalties apply. */
    const val WEIGHT_THRESHOLD_KG = 30f

    // ─── COMBAT ───────────────────────────────────────────────────────────────
    /** Maximum bullet range in tiles before despawn. */
    const val BULLET_MAX_RANGE_TILES = 50f

    /** Bullet speed in tiles per second. */
    const val BULLET_SPEED_TILES_PER_SEC = 25f

    /** Recoil recovery rate in degrees per millisecond. */
    const val RECOIL_RECOVERY_RATE_PER_MS = 0.005f

    /** Base weapon jam chance per shot (0.5%). */
    const val BASE_JAM_CHANCE = 0.005f

    /** Cover penetration damage multiplier for wood walls. */
    const val WALL_PENETRATION_DAMAGE_MULT = 0.6f

    /** Cover penetration pen multiplier for wood walls. */
    const val WALL_PENETRATION_PEN_MULT = 0.7f

    // ─── AI PARAMETERS ────────────────────────────────────────────────────────
    /** Number of scavengers spawned per raid. */
    const val SCAV_COUNT_PER_RAID = 8

    /** Number of AI PMCs spawned per raid. */
    const val AI_PMC_COUNT_PER_RAID = 3

    /** Number of boss guards (if boss spawns). */
    const val BOSS_GUARD_COUNT = 4

    /** Scav vision range in tiles. */
    const val SCAV_VISION_RANGE_TILES = 12f

    /** PMC vision range in tiles. */
    const val PMC_VISION_RANGE_TILES = 18f

    /** Boss vision range in tiles. */
    const val BOSS_VISION_RANGE_TILES = 20f

    /** Scav field of view in degrees. */
    const val SCAV_FOV_DEGREES = 120f

    /** PMC field of view in degrees. */
    const val AI_PMC_FOV_DEGREES = 150f

    /** Boss field of view in degrees. */
    const val BOSS_FOV_DEGREES = 180f

    /** Scav hearing range in tiles. */
    const val SCAV_HEARING_RANGE_TILES = 15f

    /** PMC hearing range in tiles. */
    const val AI_PMC_HEARING_RANGE_TILES = 20f

    /** Scav reaction time in milliseconds. */
    const val SCAV_REACTION_TIME_MS = 600L

    /** PMC reaction time in milliseconds. */
    const val AI_PMC_REACTION_TIME_MS = 300L

    /** Boss/Guard reaction time in milliseconds. */
    const val BOSS_REACTION_TIME_MS = 200L

    /** Scav accuracy base spread in degrees (±). */
    const val SCAV_ACCURACY_SPREAD_DEG = 15f

    /** PMC accuracy base spread in degrees (±). */
    const val AI_PMC_ACCURACY_SPREAD_DEG = 6f

    /** Boss/Guard accuracy base spread in degrees (±). */
    const val BOSS_ACCURACY_SPREAD_DEG = 4f

    /** AI health threshold to flee (scavs only, % of max). */
    const val AI_FLEE_HEALTH_THRESHOLD = 0.30f

    /** AI communication range — when one PMC spots player, others in range alerted. */
    const val AI_COMMS_RANGE_TILES = 20f

    /** How often AI recomputes A* path in milliseconds. */
    const val AI_PATH_RECOMPUTE_MS = 1000L

    /** AI path recalculation distance threshold in tiles. */
    const val AI_PATH_RECOMPUTE_DIST_TILES = 3f

    // ─── LOOT ─────────────────────────────────────────────────────────────────
    /** Total loot spawn points across the map. */
    const val LOOT_SPAWN_POINT_COUNT = 50

    /** Minimum items per container. */
    const val LOOT_MIN_ITEMS_PER_CONTAINER = 1

    /** Maximum items per container. */
    const val LOOT_MAX_ITEMS_PER_CONTAINER = 4

    // ─── XP VALUES ────────────────────────────────────────────────────────────
    const val XP_SCAV_KILL = 100
    const val XP_PMC_KILL = 300
    const val XP_BOSS_KILL = 1000
    const val XP_GUARD_KILL = 150
    const val XP_LOOT_ITEM = 10
    const val XP_SURVIVE_RAID = 200
    const val XP_QUEST_COMPLETE_BASE = 500

    // ─── STASH ────────────────────────────────────────────────────────────────
    /** Stash grid width in cells. */
    const val STASH_WIDTH_CELLS = 10

    /** Stash initial height in cells (expands with upgrades). */
    const val STASH_INITIAL_HEIGHT_CELLS = 10

    /** Secure container width in cells. */
    const val SECURE_CONTAINER_WIDTH = 2

    /** Secure container height in cells. */
    const val SECURE_CONTAINER_HEIGHT = 3

    /** Starting roubles for new players. */
    const val STARTING_ROUBLES = 15000L

    // ─── UI SIZES ─────────────────────────────────────────────────────────────
    /** Virtual joystick diameter in dp. */
    const val JOYSTICK_DP = 120

    /** Joystick max thumb displacement in dp. */
    const val JOYSTICK_MAX_DP = 48

    /** Fire button diameter in dp. */
    const val FIRE_BUTTON_DP = 80

    /** Body part diagram width in dp. */
    const val BODY_DIAGRAM_WIDTH_DP = 60

    /** Body part diagram height in dp. */
    const val BODY_DIAGRAM_HEIGHT_DP = 90

    // ─── AUDIO (stub values for future implementation) ────────────────────────
    const val SFX_MASTER_VOLUME = 0.8f
    const val MUSIC_VOLUME = 0.4f

    // ─── DEBUG ────────────────────────────────────────────────────────────────
    /** When true, enables debug overlays and shortened raid timer. */
    const val DEBUG_MODE = false

    /** Show AI vision cones and state labels. */
    const val DEBUG_SHOW_AI_INFO = false

    /** Show collision boxes and tile grid. */
    const val DEBUG_SHOW_COLLISION = false

    /** God mode — player takes no damage. */
    const val DEBUG_GOD_MODE = false
}
