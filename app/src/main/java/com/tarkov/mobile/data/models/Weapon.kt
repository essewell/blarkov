package com.tarkov.mobile.data.models

/**
 * Represents a weapon in the game.
 * Weapons have caliber, fire modes, recoil characteristics, and ergonomics.
 */
data class Weapon(
    val id: String,
    val displayName: String,
    val caliber: Caliber,
    val fireMode: FireMode,
    val fireRateRPM: Int,           // Rounds per minute
    val magazineCapacity: Int,      // Default/current mag size
    val maxMagazineCapacity: Int,
    val reloadTimeMs: Long,         // Milliseconds to reload
    val recoilVertical: Float,      // Upward kick per shot in degrees
    val recoilHorizontal: Float,    // Side kick per shot in degrees
    val ergonomics: Int,            // 0-100, affects aim speed
    val gridWidth: Int,             // Inventory size
    val gridHeight: Int,
    val weight: Float,              // In kg
    val loudness: Float = 20f,      // Noise radius in tiles for gunshot
    val valueRoubles: Long = 0L,
    val rarity: ItemRarity = ItemRarity.COMMON,
    val isUnique: Boolean = false
)

/** All weapons in the game. */
object Weapons {
    // Pistols
    val PM_PISTOL = Weapon(
        id = "wep_pm", displayName = "PM Pistol",
        caliber = Caliber.CAL_9MM, fireMode = FireMode.SEMI, fireRateRPM = 360,
        magazineCapacity = 8, maxMagazineCapacity = 8,
        reloadTimeMs = 2200L, recoilVertical = 2.5f, recoilHorizontal = 1.0f,
        ergonomics = 80, gridWidth = 1, gridHeight = 2, weight = 0.73f,
        loudness = 12f, valueRoubles = 8000
    )
    val USP_S = Weapon(
        id = "wep_usps", displayName = "USP-S",
        caliber = Caliber.CAL_9MM, fireMode = FireMode.SEMI, fireRateRPM = 400,
        magazineCapacity = 12, maxMagazineCapacity = 12,
        reloadTimeMs = 2000L, recoilVertical = 2.2f, recoilHorizontal = 0.8f,
        ergonomics = 85, gridWidth = 1, gridHeight = 2, weight = 0.75f,
        loudness = 12f, valueRoubles = 15000
    )

    // SMGs
    val PP19 = Weapon(
        id = "wep_pp19", displayName = "PP-19 Vityaz",
        caliber = Caliber.CAL_9MM, fireMode = FireMode.AUTO, fireRateRPM = 700,
        magazineCapacity = 30, maxMagazineCapacity = 30,
        reloadTimeMs = 2800L, recoilVertical = 3.5f, recoilHorizontal = 2.0f,
        ergonomics = 70, gridWidth = 2, gridHeight = 3, weight = 2.7f,
        loudness = 15f, valueRoubles = 30000
    )

    // Shotgun
    val MP133 = Weapon(
        id = "wep_mp133", displayName = "MP-133",
        caliber = Caliber.CAL_12GA, fireMode = FireMode.SEMI, fireRateRPM = 60,
        magazineCapacity = 8, maxMagazineCapacity = 8,
        reloadTimeMs = 3500L, recoilVertical = 8.0f, recoilHorizontal = 3.0f,
        ergonomics = 45, gridWidth = 2, gridHeight = 6, weight = 3.2f,
        loudness = 25f, valueRoubles = 18000
    )

    // Assault Rifles
    val AKS74U = Weapon(
        id = "wep_aks74u", displayName = "AKS-74U",
        caliber = Caliber.CAL_545, fireMode = FireMode.AUTO, fireRateRPM = 650,
        magazineCapacity = 30, maxMagazineCapacity = 30,
        reloadTimeMs = 3200L, recoilVertical = 4.5f, recoilHorizontal = 2.5f,
        ergonomics = 62, gridWidth = 2, gridHeight = 5, weight = 2.7f,
        loudness = 18f, valueRoubles = 35000
    )
    val AK74M = Weapon(
        id = "wep_ak74m", displayName = "AK-74M",
        caliber = Caliber.CAL_545, fireMode = FireMode.AUTO, fireRateRPM = 600,
        magazineCapacity = 30, maxMagazineCapacity = 30,
        reloadTimeMs = 3000L, recoilVertical = 3.8f, recoilHorizontal = 2.0f,
        ergonomics = 65, gridWidth = 2, gridHeight = 6, weight = 3.4f,
        loudness = 18f, valueRoubles = 50000
    )

    // Marksman
    val SKS = Weapon(
        id = "wep_sks", displayName = "SKS",
        caliber = Caliber.CAL_762, fireMode = FireMode.SEMI, fireRateRPM = 400,
        magazineCapacity = 10, maxMagazineCapacity = 10,
        reloadTimeMs = 3800L, recoilVertical = 6.0f, recoilHorizontal = 2.0f,
        ergonomics = 55, gridWidth = 2, gridHeight = 6, weight = 3.8f,
        loudness = 22f, valueRoubles = 25000
    )

    // LMG
    val RPK16 = Weapon(
        id = "wep_rpk16", displayName = "RPK-16",
        caliber = Caliber.CAL_545, fireMode = FireMode.AUTO, fireRateRPM = 600,
        magazineCapacity = 95, maxMagazineCapacity = 95,
        reloadTimeMs = 6000L, recoilVertical = 5.0f, recoilHorizontal = 3.0f,
        ergonomics = 30, gridWidth = 3, gridHeight = 7, weight = 5.2f,
        loudness = 20f, valueRoubles = 80000, rarity = ItemRarity.RARE
    )

    // Unique boss weapon
    val GOLDEN_PISTOL = Weapon(
        id = "wep_golden_usp", displayName = "Reshank's Golden Pistol",
        caliber = Caliber.CAL_9MM, fireMode = FireMode.SEMI, fireRateRPM = 400,
        magazineCapacity = 12, maxMagazineCapacity = 12,
        reloadTimeMs = 2000L, recoilVertical = 2.0f, recoilHorizontal = 0.6f,
        ergonomics = 90, gridWidth = 1, gridHeight = 2, weight = 0.9f,
        loudness = 12f, valueRoubles = 200000,
        rarity = ItemRarity.UNIQUE, isUnique = true
    )

    val ALL = mapOf(
        PM_PISTOL.id to PM_PISTOL, USP_S.id to USP_S,
        PP19.id to PP19, MP133.id to MP133,
        AKS74U.id to AKS74U, AK74M.id to AK74M,
        SKS.id to SKS, RPK16.id to RPK16,
        GOLDEN_PISTOL.id to GOLDEN_PISTOL
    )
}
