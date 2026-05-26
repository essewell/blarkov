package com.tarkov.mobile.data.models

/**
 * Represents a type of ammunition in the game.
 * Every ammo type has penetration power and flesh damage that interact
 * with armor classes — this is the core of Tarkov's ballistics system.
 */
data class AmmoType(
    val id: String,
    val displayName: String,
    val caliber: Caliber,
    val damage: Int,              // Flesh damage on unarmored hit or penetration
    val penetration: Int,         // Armor penetration power (10-70 range)
    val armorDamage: Float,       // % of armor durability removed per hit (0.0-1.0)
    val velocity: Float,          // Projectile speed in tiles/second
    val fragmentationChance: Float,// Chance to fragment on penetration (bonus damage)
    val rarity: ItemRarity = ItemRarity.COMMON
)

/** All ammunition types available in the game. */
object AmmoTypes {
    // 9mm
    val RIP_9MM = AmmoType(
        id = "ammo_9mm_rip",
        displayName = "9mm RIP",
        caliber = Caliber.CAL_9MM,
        damage = 74, penetration = 8,
        armorDamage = 0.18f, velocity = 380f,
        fragmentationChance = 0.15f,
        rarity = ItemRarity.VALUABLE
    )
    val AP_9MM = AmmoType(
        id = "ammo_9mm_ap",
        displayName = "9mm AP",
        caliber = Caliber.CAL_9MM,
        damage = 44, penetration = 30,
        armorDamage = 0.42f, velocity = 415f,
        fragmentationChance = 0.05f,
        rarity = ItemRarity.RARE
    )

    // 5.45x39mm
    val PS_545 = AmmoType(
        id = "ammo_545_ps",
        displayName = "5.45 PS",
        caliber = Caliber.CAL_545,
        damage = 50, penetration = 28,
        armorDamage = 0.35f, velocity = 890f,
        fragmentationChance = 0.08f
    )
    val BT_545 = AmmoType(
        id = "ammo_545_bt",
        displayName = "5.45 BT",
        caliber = Caliber.CAL_545,
        damage = 46, penetration = 42,
        armorDamage = 0.58f, velocity = 900f,
        fragmentationChance = 0.10f,
        rarity = ItemRarity.VALUABLE
    )
    val BS_545 = AmmoType(
        id = "ammo_545_bs",
        displayName = "5.45 BS",
        caliber = Caliber.CAL_545,
        damage = 40, penetration = 55,
        armorDamage = 0.72f, velocity = 910f,
        fragmentationChance = 0.12f,
        rarity = ItemRarity.RARE
    )

    // 7.62x39mm
    val PS_762 = AmmoType(
        id = "ammo_762_ps",
        displayName = "7.62 PS",
        caliber = Caliber.CAL_762,
        damage = 56, penetration = 29,
        armorDamage = 0.38f, velocity = 740f,
        fragmentationChance = 0.09f
    )
    val BP_762 = AmmoType(
        id = "ammo_762_bp",
        displayName = "7.62 BP",
        caliber = Caliber.CAL_762,
        damage = 52, penetration = 47,
        armorDamage = 0.60f, velocity = 750f,
        fragmentationChance = 0.11f,
        rarity = ItemRarity.RARE
    )

    // 12GA
    val SLUG_12GA = AmmoType(
        id = "ammo_12ga_slug",
        displayName = "12GA Slug",
        caliber = Caliber.CAL_12GA,
        damage = 140, penetration = 22,
        armorDamage = 0.30f, velocity = 380f,
        fragmentationChance =0.0f,
        rarity = ItemRarity.COMMON
    )
    val BUCKSHOT_12GA = AmmoType(
        id = "ammo_12ga_buck",
        displayName = "12GA Buckshot",
        caliber = Caliber.CAL_12GA,
        damage = 32 * 9, // 9 pellets x 32 damage
        penetration = 10,
        armorDamage = 0.15f, velocity = 330f,
        fragmentationChance = 0.0f,
        rarity = ItemRarity.COMMON
    )

    /** All ammo types in a lookup map. */
    val ALL = mapOf(
        RIP_9MM.id to RIP_9MM, AP_9MM.id to AP_9MM,
        PS_545.id to PS_545, BT_545.id to BT_545, BS_545.id to BS_545,
        PS_762.id to PS_762, BP_762.id to BP_762,
        SLUG_12GA.id to SLUG_12GA, BUCKSHOT_12GA.id to BUCKSHOT_12GA
    )

    fun byId(id: String): AmmoType = ALL[id] ?: RIP_9MM
}
