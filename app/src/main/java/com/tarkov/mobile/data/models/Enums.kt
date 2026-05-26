package com.tarkov.mobile.data.models

/**
 * Enums used throughout the game.
 * Each enum includes all variants needed by game systems.
 */

/** Caliber types for weapons and ammunition. */
enum class Caliber {
    CAL_9MM,
    CAL_545,
    CAL_762,
    CAL_556,
    CAL_12GA,
    CAL_762x51
}

/** Fire modes available on weapons. */
enum class FireMode {
    SEMI,   // Semi-automatic, one shot per tap
    AUTO,   // Fully automatic, hold to fire continuously
    BURST   // 3-round burst (stub — no weapons use this initially)
}

/** Body parts for damage tracking. Each has independent HP. */
enum class BodyPart {
    HEAD,
    THORAX,
    STOMACH,
    LEFT_ARM,
    RIGHT_ARM,
    LEFT_LEG,
    RIGHT_LEG
}

/** Armor material affects destructibility/durability loss rate. */
enum class ArmorMaterial(val destructibility: Float) {
    ARAMID(0.25f),      // Soft armor, low destructibility
    COMBINED(0.45f),    // Combined materials
    CERAMIC(0.65f),     // Ceramic plates, high destructibility
    STEEL(0.35f),       // Steel plates
    TITANIUM(0.40f),    // Titanium plates
    UHMWPE(0.30f)       // Polyethylene
}

/** Types of AI entities. */
enum class AIType {
    SCAV,       // Basic scavenger, low gear
    AI_PMC,     // AI-controlled PMC, mid-high gear
    BOSS,       // Boss Reshank
    BOSS_GUARD  // Boss guard, aggressive
}

/** Current stance of a character. */
enum class Stance {
    STAND,
    CROUCH,
    PRONE       // Stub — not fully implemented
}

/** Extraction status at end of raid. */
enum class ExtractionStatus {
    SURVIVED,   // Successful extract with enough time/XP
    RUN_THROUGH,// Extracted too quickly, reduced rewards
    KIA,        // Killed in action
    MIA         // Missing in action (timer expired)
}

/** Rarity levels for items. */
enum class ItemRarity {
    JUNK,       // Nearly worthless
    COMMON,     // Basic items
    VALUABLE,   // Worth picking up
    RARE,       // Good finds
    UNIQUE      // Boss loot, quest items
}

/** Container types for loot spawn points. */
enum class ContainerType {
    WOODEN_CRATE,
    METAL_LOCKER,
    MED_BAG,
    WEAPON_BOX,
    PC_BLOCK,
    SAFE,
    FILING_CABINET,
    DRAWER,
    LOOSE_LOOT,     // Item directly on floor
    CORPSE          // Dead entity loot
}

/** Quest objective types. */
enum class ObjectiveType {
    KILL_COUNT,
    FIND_ITEM_FIR,
    EXTRACT_FROM,
    SURVIVE_RAIDS
}

/** Quest state progression. */
enum class QuestState {
    LOCKED,     // Prerequisites not met
    AVAILABLE,  // Can be accepted
    ACTIVE,     // Accepted and in progress
    COMPLETED   // Finished
}

/** Trader loyalty levels. */
enum class LoyaltyLevel(val minRep: Float, val minLevel: Int) {
    LL1(0.0f, 1),
    LL2(0.2f, 5),
    LL3(0.4f, 15),
    LL4(0.6f, 30)
}

/** Named zones on the map for quests and AI patrols. */
enum class Zone {
    DORMS,
    GAS_STATION,
    WAREHOUSE,
    OPEN_FIELD,
    PERIMETER_ROAD,
    UNKNOWN
}
