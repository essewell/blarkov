package com.tarkov.mobile.data.models

/**
 * Represents an armor or helmet item.
 * Armor has a class (2-6), durability, and coverage of body parts.
 * Durability degrades as the armor is hit, reducing its effective protection.
 */
data class ArmorItem(
    val id: String,
    val displayName: String,
    val armorClass: Int,           // 2-6, higher = more protection
    val maxDurability: Float,
    val coverage: Set<BodyPart>,   // Which body parts this armor covers
    val weight: Float,             // In kg, affects movement speed
    val armorMaterial: ArmorMaterial,
    val rarity: ItemRarity = ItemRarity.COMMON,
    val gridWidth: Int = 2,        // Inventory size
    val gridHeight: Int = 2,
    val valueRoubles: Long = 0L
)

/** All armor items in the game. */
object ArmorItems {
    val PACA_VEST = ArmorItem(
        id = "armor_paca",
        displayName = "PACA Soft Armor",
        armorClass = 2, maxDurability = 45f,
        coverage = setOf(BodyPart.THORAX),
        weight = 4.5f, armorMaterial = ArmorMaterial.ARAMID,
        valueRoubles = 25000
    )
    val VEST_6B23 = ArmorItem(
        id = "armor_6b23",
        displayName = "6B23 Vest",
        armorClass = 3, maxDurability = 55f,
        coverage = setOf(BodyPart.THORAX, BodyPart.STOMACH),
        weight = 7f, armorMaterial = ArmorMaterial.CERAMIC,
        valueRoubles = 45000
    )
    val FORT_ARMOR = ArmorItem(
        id = "armor_fort",
        displayName = "Fort Redut-M",
        armorClass = 4, maxDurability = 65f,
        coverage = setOf(BodyPart.THORAX, BodyPart.STOMACH),
        weight = 11f, armorMaterial = ArmorMaterial.STEEL,
        valueRoubles = 85000
    )
    val ZHUK_6A = ArmorItem(
        id = "armor_zhuk6a",
        displayName = "Zhuk-6a",
        armorClass = 5, maxDurability = 80f,
        coverage = setOf(BodyPart.THORAX, BodyPart.STOMACH),
        weight = 13f, armorMaterial = ArmorMaterial.TITANIUM,
        rarity = ItemRarity.RARE, valueRoubles = 150000
    )
    val RYS_T_HELMET = ArmorItem(
        id = "helm_ryst",
        displayName = "Rys-T Helmet",
        armorClass = 3, maxDurability = 40f,
        coverage = setOf(BodyPart.HEAD),
        weight = 3f, armorMaterial = ArmorMaterial.STEEL,
        gridWidth = 2, gridHeight = 2,
        valueRoubles = 35000
    )
    val ALTYN_HELMET = ArmorItem(
        id = "helm_altyn",
        displayName = "Altyn Helmet",
        armorClass = 5, maxDurability = 50f,
        coverage = setOf(BodyPart.HEAD),
        weight = 4.5f, armorMaterial = ArmorMaterial.TITANIUM,
        rarity = ItemRarity.RARE, gridWidth = 2, gridHeight = 2,
        valueRoubles = 90000
    )

    val ALL = mapOf(
        PACA_VEST.id to PACA_VEST, VEST_6B23.id to VEST_6B23,
        FORT_ARMOR.id to FORT_ARMOR, ZHUK_6A.id to ZHUK_6A,
        RYS_T_HELMET.id to RYS_T_HELMET, ALTYN_HELMET.id to ALTYN_HELMET
    )
}
