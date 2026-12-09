package com.blarkov.game.data.models

/**
 * Represents any item that can exist in the game world or inventory.
 * Items include weapons, ammo, armor, meds, keys, quest items, junk, etc.
 */
data class Item(
    val id: String,
    val displayName: String,
    val category: ItemCategory,
    val rarity: ItemRarity = ItemRarity.COMMON,
    val gridWidth: Int = 1,
    val gridHeight: Int = 1,
    val weight: Float = 0.1f,
    val valueRoubles: Long = 100L,
    val isQuestItem: Boolean = false,
    val questId: String? = null,
    val maxStack: Int = 1,
    val description: String = ""
)

enum class ItemCategory {
    WEAPON, AMMO, ARMOR, HELMET, MED, KEY, QUEST, FOOD, JUNK, BACKPACK, RIG, MAGAZINE
}

/** All general items (non-weapon, non-armor, non-ammo). */
object Items {
    // Meds
    val BANDAGE = Item(
        id = "med_bandage", displayName = "Bandage",
        category = ItemCategory.MED, gridWidth = 1, gridHeight = 1,
        weight = 0.05f, valueRoubles = 500, maxStack = 5,
        description = "Stops light bleeding."
    )
    val IFAK = Item(
        id = "med_ifak", displayName = "IFAK",
        category = ItemCategory.MED, rarity = ItemRarity.VALUABLE,
        gridWidth = 1, gridHeight = 1, weight = 0.3f,
        valueRoubles = 8000, maxStack = 3,
        description = "Restores 50 HP to any body part."
    )

    // Keys
    val DORMS_204_KEY = Item(
        id = "key_dorms_204", displayName = "Dorms 204 Key",
        category = ItemCategory.KEY, rarity = ItemRarity.RARE,
        gridWidth = 1, gridHeight = 1, weight = 0.01f,
        valueRoubles = 25000,
        description = "Unlocks Dorms room 204."
    )
    val DORMS_110_KEY = Item(
        id = "key_dorms_110", displayName = "Dorms 110 Key",
        category = ItemCategory.KEY, rarity = ItemRarity.VALUABLE,
        gridWidth = 1, gridHeight = 1, weight = 0.01f,
        valueRoubles = 12000,
        description = "Unlocks Dorms room 110."
    )

    // Quest items
    val FUEL_CANISTER = Item(
        id = "quest_fuel_can", displayName = "Fuel Canister",
        category = ItemCategory.QUEST, rarity = ItemRarity.UNIQUE,
        isQuestItem = true, questId = "mira_the_package",
        gridWidth = 2, gridHeight = 2, weight = 5f,
        valueRoubles = 10000,
        description = "Quest item for Mira's 'The Package'."
    )
    val MILITARY_DOCUMENT = Item(
        id = "quest_mil_doc", displayName = "Military Document",
        category = ItemCategory.QUEST, rarity = ItemRarity.UNIQUE,
        isQuestItem = true, questId = "broker_the_evidence",
        gridWidth = 1, gridHeight = 1, weight = 0.1f,
        valueRoubles = 0,
        description = "Classified document for Broker."
    )

    // Junk/loot
    val SCREWDRIVER = Item(
        id = "junk_screwdriver", displayName = "Screwdriver",
        category = ItemCategory.JUNK, gridWidth = 1, gridHeight = 2,
        weight = 0.2f, valueRoubles = 1500
    )
    val CPU_FAN = Item(
        id = "junk_cpu_fan", displayName = "CPU Fan",
        category = ItemCategory.JUNK, gridWidth = 1, gridHeight = 1,
        weight = 0.3f, valueRoubles = 3000
    )
    val POWER_CORD = Item(
        id = "junk_power_cord", displayName = "Power Cord",
        category = ItemCategory.JUNK, gridWidth = 2, gridHeight = 1,
        weight = 0.4f, valueRoubles = 2000
    )
    val CANNED_FOOD = Item(
        id = "food_canned", displayName = "Canned Food",
        category = ItemCategory.FOOD, gridWidth = 1, gridHeight = 1,
        weight = 0.4f, valueRoubles = 800, maxStack = 5
    )
    val WATER_BOTTLE = Item(
        id = "food_water", displayName = "Water Bottle",
        category = ItemCategory.FOOD, gridWidth = 1, gridHeight = 2,
        weight = 0.6f, valueRoubles = 600, maxStack = 3
    )

    // Backpacks
    val DAYPACK = Item(
        id = "pack_day", displayName = "Daypack",
        category = ItemCategory.BACKPACK, gridWidth = 3, gridHeight = 4,
        weight = 0.8f, valueRoubles = 5000
    )

    // Ammo boxes for loot
    val AMMO_BOX_9MM = Item(
        id = "ammo_box_9mm", displayName = "9mm Ammo Box (50)",
        category = ItemCategory.AMMO, gridWidth = 1, gridHeight = 1,
        weight = 0.6f, valueRoubles = 2500, maxStack = 3
    )
    val AMMO_BOX_545 = Item(
        id = "ammo_box_545", displayName = "5.45 Ammo Box (60)",
        category = ItemCategory.AMMO, gridWidth = 1, gridHeight = 1,
        weight = 0.7f, valueRoubles = 4000, maxStack = 3
    )

    val ALL = mapOf(
        BANDAGE.id to BANDAGE, IFAK.id to IFAK,
        DORMS_204_KEY.id to DORMS_204_KEY, DORMS_110_KEY.id to DORMS_110_KEY,
        FUEL_CANISTER.id to FUEL_CANISTER, MILITARY_DOCUMENT.id to MILITARY_DOCUMENT,
        SCREWDRIVER.id to SCREWDRIVER, CPU_FAN.id to CPU_FAN,
        POWER_CORD.id to POWER_CORD, CANNED_FOOD.id to CANNED_FOOD,
        WATER_BOTTLE.id to WATER_BOTTLE, DAYPACK.id to DAYPACK,
        AMMO_BOX_9MM.id to AMMO_BOX_9MM, AMMO_BOX_545.id to AMMO_BOX_545
    )
}
