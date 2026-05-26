package com.tarkov.mobile.config

import androidx.compose.ui.graphics.Color

/**
 * Complete color palette for Tarkov Mobile.
 * All colors are ARGB hex values. Every visual element in the game
 * uses colors defined here — no hardcoded colors anywhere else.
 *
 * The palette follows a grim, desaturated post-Soviet industrial aesthetic.
 * Warm accents (amber, rust) punctuate cold grey/brown environments.
 */
object ColorPalette {

    // ─── ENVIRONMENT ──────────────────────────────────────────────────────────
    /** Base concrete floor color — cool medium grey */
    val CONCRETE_BASE = Color(0xFF4A4A4A)

    /** Darker concrete for cracks, shadowed areas */
    val CONCRETE_DARK = Color(0xFF333333)

    /** Lighter concrete for highlights, worn areas */
    val CONCRETE_LIGHT = Color(0xFF5C5C5C)

    /** Asphalt road surface — very dark grey */
    val ASPHALT = Color(0xFF2D2D2D)

    /** Mud/dirt ground — warm dark brown */
    val MUD_BASE = Color(0xFF3D2E1E)

    /** Darker mud patches */
    val MUD_DARK = Color(0xFF2A1E10)

    /** Dead grass base — olive-grey-green */
    val GRASS_BASE = Color(0xFF2D3318)

    /** Darker dead grass tufts */
    val GRASS_DARK = Color(0xFF1E2310)

    /** Rust color for metal surfaces */
    val RUST = Color(0xFF6B3A2A)

    /** Lighter rust for highlights */
    val RUST_LIGHT = Color(0xFF8B4A35)

    /** Dark metal surfaces */
    val METAL_GREY = Color(0xFF3A3A3A)

    /** Lighter metal for corrugation, edges */
    val METAL_LIGHT = Color(0xFF4D4D4D)

    /** Wood base color */
    val WOOD_BASE = Color(0xFF4A3728)

    /** Darker wood for grain lines */
    val WOOD_DARK = Color(0xFF332618)

    /** Shallow water */
    val WATER_SHALLOW = Color(0xFF1A2A2A)

    /** Rubble/debris color */
    val RUBBLE = Color(0xFF3A3A30)

    // ─── CHARACTERS ───────────────────────────────────────────────────────────
    /** Scavenger body/armor color — ragged brown */
    val SCAV_BODY = Color(0xFF3D3020)

    /** Scavenger clothing — mismatched tan/brown */
    val SCAV_CLOTHING = Color(0xFF4A3D28)

    /** PMC armor — military green-grey */
    val PMC_ARMOR = Color(0xFF2D3828)

    /** PMC helmet — dark olive */
    val PMC_HELMET = Color(0xFF252E20)

    /** Boss Reshank's leather jacket — dark maroon */
    val BOSS_JACKET = Color(0xFF3D1A1A)

    /** Boss accent color — deep red detail */
    val BOSS_ACCENT = Color(0xFF8B2222)

    /** Guard armor — very dark green */
    val GUARD_ARMOR = Color(0xFF1E2818)

    /** Player armor — teal-grey green */
    val PLAYER_ARMOR = Color(0xFF2A3A2A)

    /** Player helmet — dark green-black */
    val PLAYER_HELMET = Color(0xFF1E2B1E)

    /** Fresh blood red */
    val BLOOD_RED = Color(0xFF8B0000)

    /** Dark dried blood */
    val BLOOD_DARK = Color(0xFF5C0000)

    /** Skin tone for exposed faces — muted desaturated */
    val SKIN_TONE = Color(0xFF8B7D6B)

    // ─── UI & HUD ─────────────────────────────────────────────────────────────
    /** Primary amber — all interactive elements, highlights */
    val AMBER_PRIMARY = Color(0xFFD4A017)

    /** Darker amber for shadows, borders */
    val AMBER_DARK = Color(0xFF8B6914)

    /** Amber glow effect at low opacity */
    val AMBER_GLOW = Color(0x40D4A017)

    /** Tan/cream text color for readability on dark backgrounds */
    val TAN_TEXT = Color(0xFFD4C9A8)

    /** Semi-transparent dark panel background */
    val PANEL_BG = Color(0xCC0D0D0D)

    /** Inactive panel border */
    val PANEL_BORDER = Color(0xFF2A2A1E)

    /** Active/focused panel border */
    val PANEL_BORDER_ACTIVE = Color(0xFFD4A017)

    /** Extraction zone green */
    val GREEN_EXTRACT = Color(0xFF2A6B2A)

    /** Extraction zone glow */
    val GREEN_EXTRACT_GLOW = Color(0x402A6B2A)

    /** Danger/death red */
    val RED_DANGER = Color(0xFF8B1A1A)

    /** Health: full/good */
    val HEALTH_GREEN = Color(0xFF2A6B2A)

    /** Health: caution/yellow */
    val HEALTH_YELLOW = Color(0xFF8B8B00)

    /** Health: warning/orange */
    val HEALTH_ORANGE = Color(0xFF8B4500)

    /** Health: critical/red */
    val HEALTH_RED = Color(0xFF8B0000)

    /** Health: blacked limb (0 HP) */
    val HEALTH_BLACK = Color(0xFF1A0A0A)

    // ─── RARITY COLORS (inventory item backgrounds) ───────────────────────────
    val RARITY_JUNK = Color(0xFF1A1A1A)
    val RARITY_COMMON = Color(0xFF0D2B2B)
    val RARITY_VALUABLE = Color(0xFF1E0D2B)
    val RARITY_RARE = Color(0xFF2B1500)
    val RARITY_UNIQUE = Color(0xFF2B2000)
    val RARITY_UNIQUE_BORDER = Color(0xFFD4A017)

    // ─── EFFECTS ──────────────────────────────────────────────────────────────
    /** Muzzle flash core */
    val MUZZLE_FLASH = Color(0xFFFFD700)

    /** Bullet tracer */
    val BULLET_TRACER = Color(0xFFFFFF99)

    /** Shell casing brass */
    val SHELL_CASING = Color(0xFFD4A017)

    /** Smoke grey */
    val SMOKE_GREY = Color(0xFF666666)

    /** Night darkness overlay */
    val NIGHT_OVERLAY = Color(0xCC000000)

    // ─── TILE TYPE QUICK LOOKUP ─────────────────────────────────────────────
    /** Gets the base color for a given tile type string. Used by MapRenderer. */
    fun getTileBaseColor(tileType: String): Color = when (tileType) {
        "CONCRETE_FLOOR" -> CONCRETE_BASE
        "ASPHALT" -> ASPHALT
        "MUD_DIRT" -> MUD_BASE
        "GRASS_DEAD" -> GRASS_BASE
        "GRAVEL" -> CONCRETE_DARK
        "WALL_CONCRETE" -> CONCRETE_DARK
        "WALL_METAL" -> METAL_GREY
        "WALL_WOOD" -> WOOD_BASE
        "DOOR_CLOSED" -> WOOD_BASE
        "DOOR_OPEN" -> CONCRETE_DARK
        "DOOR_LOCKED" -> WOOD_BASE
        "WINDOW" -> CONCRETE_LIGHT
        "FENCE_WIRE" -> MUD_BASE
        "FENCE_METAL" -> METAL_GREY
        "WATER_SHALLOW" -> WATER_SHALLOW
        "RUBBLE" -> RUBBLE
        "EXTRACTION_ZONE" -> GREEN_EXTRACT
        else -> CONCRETE_BASE
    }
}
