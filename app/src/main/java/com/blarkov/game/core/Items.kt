package com.blarkov.game.core

/**
 * Item definitions for Blarkov. Pure Kotlin, no Android imports, so the whole
 * simulation can be unit tested on the JVM.
 *
 * Every item has a footprint (w x h grid cells) and a base price in roubles.
 * Optional spec blocks say what the item does (weapon, ammo, armor, ...).
 */
enum class Category { WEAPON, AMMO, ARMOR, HELMET, RIG, BACKPACK, MEDS, KEY, VALUABLE, BARTER, FOOD, MONEY }

enum class Caliber(val label: String) {
    C9("9mm"), C12("12ga"), C545("5.45"), C556("5.56"), C762("7.62x39"), C762R("7.62x54R")
}

enum class FireMode { SEMI, AUTO }

data class WeaponSpec(
    val caliber: Caliber,
    val magSize: Int,
    val rpm: Int,
    val modes: List<FireMode>,
    /** Base cone half-angle in degrees when standing still. */
    val baseSpread: Float,
    /** Degrees of bloom added per shot. */
    val recoilKick: Float,
    /** Bloom recovered per second. */
    val recoilRecovery: Float,
    /** Maximum bloom in degrees. */
    val recoilMax: Float,
    val reloadSec: Float,
    /** Extra time to chamber a round when reloading from empty. */
    val emptyReloadExtraSec: Float,
    /** Noise radius in tiles when fired; AI inside it hears the shot. */
    val loudness: Float,
    val pellets: Int = 1,
    /** Multiplier on ammo damage (barrel length etc). */
    val damageMult: Float = 1f,
    val pump: Boolean = false,
)

data class AmmoSpec(
    val caliber: Caliber,
    val damage: Float,
    val penetration: Float,
    /** Armor durability removed on hit. */
    val armorDamage: Float,
    /** Tiles per second. */
    val speed: Float,
    val bleedChance: Float,
)

data class ArmorSpec(val armorClass: Int, val maxDurability: Float, val speedPenalty: Float)

data class GridSize(val w: Int, val h: Int)

/**
 * [staminaBack] is stamina given at once (Flask of tea); [restoresLimb] brings one blacked limb back to that fraction of its
 * health (Splint). Both go through the same use path as meds.
 */
data class MedSpec(
    val healPool: Int, val stopsBleed: Boolean, val useSec: Float, val fixesBlacked: Boolean = false,
    val staminaBack: Int = 0, val restoresLimb: Float = 0f,
)

data class ItemDef(
    val id: String,
    val name: String,
    val short: String,
    val category: Category,
    val w: Int,
    val h: Int,
    val price: Int,
    val maxStack: Int = 1,
    val weapon: WeaponSpec? = null,
    val ammo: AmmoSpec? = null,
    val armor: ArmorSpec? = null,
    /** Inner grid of a rig or backpack. */
    val grid: GridSize? = null,
    val med: MedSpec? = null,
    /** For keys: the door lock id this opens. */
    val opensLock: String? = null,
    val rarity: Int = 1,
    val weight: Float = 0.5f,
)

object Catalog {
    private val defs = LinkedHashMap<String, ItemDef>()

    private fun add(d: ItemDef): ItemDef { defs[d.id] = d; return d }

    fun get(id: String): ItemDef = defs[id] ?: error("Unknown item id: $id")
    fun find(id: String): ItemDef? = defs[id]
    val all: Collection<ItemDef> get() = defs.values

    // ── Weapons ────────────────────────────────────────────────────────────
    val P9 = add(ItemDef("w_p9", "Tern 9 pistol", "Tern", Category.WEAPON, 2, 1, 9_000, weight = 0.8f,
        weapon = WeaponSpec(Caliber.C9, 8, 420, listOf(FireMode.SEMI), 2.2f, 2.5f, 14f, 9f, 1.6f, 0.4f, 16f)))
    val KORD = add(ItemDef("w_kord", "Adder 9 SMG", "Adder", Category.WEAPON, 3, 2, 26_000, rarity = 2, weight = 2.6f,
        weapon = WeaponSpec(Caliber.C9, 30, 780, listOf(FireMode.AUTO, FireMode.SEMI), 2.6f, 1.15f, 13f, 9f, 2.3f, 0.5f, 18f)))
    val ROOK = add(ItemDef("w_rook", "Rook-12 pump shotgun", "Rook", Category.WEAPON, 4, 1, 16_000, weight = 3.3f,
        weapon = WeaponSpec(Caliber.C12, 6, 70, listOf(FireMode.SEMI), 5.5f, 4f, 10f, 8f, 3.4f, 0.6f, 24f, pellets = 8, pump = true)))
    val VK74 = add(ItemDef("w_vk74", "Harrier carbine", "Harrier", Category.WEAPON, 4, 2, 38_000, rarity = 2, weight = 3.2f,
        weapon = WeaponSpec(Caliber.C545, 30, 650, listOf(FireMode.AUTO, FireMode.SEMI), 1.6f, 1.35f, 11f, 11f, 2.6f, 0.6f, 24f)))
    val KESTREL = add(ItemDef("w_kestrel", "Kestrel AR", "Kestrel", Category.WEAPON, 4, 2, 62_000, rarity = 3, weight = 3.0f,
        weapon = WeaponSpec(Caliber.C556, 30, 800, listOf(FireMode.AUTO, FireMode.SEMI), 1.2f, 1.1f, 13f, 9f, 2.4f, 0.5f, 24f)))
    val BOAR = add(ItemDef("w_boar", "Boar rifle", "Boar", Category.WEAPON, 4, 2, 45_000, rarity = 2, weight = 3.6f,
        weapon = WeaponSpec(Caliber.C762, 30, 600, listOf(FireMode.AUTO, FireMode.SEMI), 1.8f, 2.0f, 10f, 14f, 2.8f, 0.6f, 26f, damageMult = 1.0f)))
    val STRELOK = add(ItemDef("w_strelok", "Heron DMR", "Heron", Category.WEAPON, 5, 2, 70_000, rarity = 3, weight = 4.3f,
        weapon = WeaponSpec(Caliber.C762R, 10, 260, listOf(FireMode.SEMI), 0.5f, 3.4f, 9f, 9f, 2.9f, 0.7f, 30f)))

    // ── Ammo ───────────────────────────────────────────────────────────────
    val A9_FMJ = add(ItemDef("a_9_fmj", "9mm FMJ", "9 FMJ", Category.AMMO, 1, 1, 40, maxStack = 60, weight = 0.01f,
        ammo = AmmoSpec(Caliber.C9, 52f, 12f, 0.25f, 85f, 0.25f)))
    val A9_AP = add(ItemDef("a_9_ap", "9mm AP", "9 AP", Category.AMMO, 1, 1, 160, maxStack = 60, rarity = 2, weight = 0.01f,
        ammo = AmmoSpec(Caliber.C9, 46f, 30f, 0.45f, 90f, 0.2f)))
    val A12_BUCK = add(ItemDef("a_12_buck", "12ga buckshot", "Buck", Category.AMMO, 1, 1, 60, maxStack = 20, weight = 0.05f,
        ammo = AmmoSpec(Caliber.C12, 28f, 3f, 0.2f, 70f, 0.3f)))
    val A12_SLUG = add(ItemDef("a_12_slug", "12ga slug", "Slug", Category.AMMO, 1, 1, 180, maxStack = 20, rarity = 2, weight = 0.05f,
        ammo = AmmoSpec(Caliber.C12, 150f, 26f, 0.6f, 75f, 0.4f)))
    val A545_FMJ = add(ItemDef("a_545_fmj", "5.45 FMJ", "545 FMJ", Category.AMMO, 1, 1, 90, maxStack = 60, weight = 0.01f,
        ammo = AmmoSpec(Caliber.C545, 50f, 26f, 0.35f, 120f, 0.2f)))
    val A545_AP = add(ItemDef("a_545_ap", "5.45 AP", "545 AP", Category.AMMO, 1, 1, 420, maxStack = 60, rarity = 3, weight = 0.01f,
        ammo = AmmoSpec(Caliber.C545, 45f, 42f, 0.5f, 125f, 0.15f)))
    val A556_FMJ = add(ItemDef("a_556_fmj", "5.56 FMJ", "556 FMJ", Category.AMMO, 1, 1, 110, maxStack = 60, weight = 0.01f,
        ammo = AmmoSpec(Caliber.C556, 54f, 30f, 0.37f, 125f, 0.2f)))
    val A556_AP = add(ItemDef("a_556_ap", "5.56 AP", "556 AP", Category.AMMO, 1, 1, 500, maxStack = 60, rarity = 3, weight = 0.01f,
        ammo = AmmoSpec(Caliber.C556, 48f, 46f, 0.52f, 130f, 0.15f)))
    val A762_FMJ = add(ItemDef("a_762_fmj", "7.62x39 FMJ", "762 FMJ", Category.AMMO, 1, 1, 100, maxStack = 60, weight = 0.015f,
        ammo = AmmoSpec(Caliber.C762, 57f, 34f, 0.45f, 110f, 0.25f)))
    val A762R = add(ItemDef("a_762r", "7.62x54R LPS", "54R", Category.AMMO, 1, 1, 450, maxStack = 40, rarity = 2, weight = 0.02f,
        ammo = AmmoSpec(Caliber.C762R, 82f, 44f, 0.6f, 150f, 0.3f)))

    // ── Armor ──────────────────────────────────────────────────────────────
    val VEST_SOFT = add(ItemDef("ar_soft", "Soft vest (class 2)", "Soft", Category.ARMOR, 3, 3, 12_000, weight = 2.5f,
        armor = ArmorSpec(2, 45f, 0.0f)))
    val VEST_POLICE = add(ItemDef("ar_police", "Police vest (class 3)", "Police", Category.ARMOR, 3, 3, 28_000, rarity = 2, weight = 3.5f,
        armor = ArmorSpec(3, 50f, 0.02f)))
    val VEST_CARRIER = add(ItemDef("ar_carrier", "Plate carrier (class 4)", "Carrier", Category.ARMOR, 3, 3, 65_000, rarity = 3, weight = 6.5f,
        armor = ArmorSpec(4, 60f, 0.05f)))
    val VEST_HEAVY = add(ItemDef("ar_heavy", "Assault plates (class 5)", "Assault", Category.ARMOR, 3, 3, 140_000, rarity = 4, weight = 9.5f,
        armor = ArmorSpec(5, 70f, 0.09f)))
    val HELM_CAP = add(ItemDef("h_cap", "Ballistic cap (class 2)", "Cap", Category.HELMET, 2, 2, 8_000, weight = 0.9f,
        armor = ArmorSpec(2, 25f, 0f)))
    val HELM_COMBAT = add(ItemDef("h_combat", "Combat helmet (class 3)", "Helmet", Category.HELMET, 2, 2, 30_000, rarity = 2, weight = 1.4f,
        armor = ArmorSpec(3, 35f, 0.01f)))
    val HELM_HEAVY = add(ItemDef("h_heavy", "Heavy helmet (class 4)", "Heavy", Category.HELMET, 2, 2, 85_000, rarity = 3, weight = 3.0f,
        armor = ArmorSpec(4, 45f, 0.04f)))

    // ── Rigs and backpacks (footprint, then inner grid) ────────────────────
    val RIG_CHEST = add(ItemDef("rig_chest", "Chest rig", "Chest rig", Category.RIG, 2, 2, 7_000, weight = 0.6f, grid = GridSize(4, 2)))
    val RIG_TAC = add(ItemDef("rig_tac", "Tactical rig", "Tac rig", Category.RIG, 3, 3, 22_000, rarity = 2, weight = 1.2f, grid = GridSize(4, 3)))
    val BAG_SLING = add(ItemDef("bag_sling", "Sling bag", "Sling", Category.BACKPACK, 2, 2, 5_000, weight = 0.4f, grid = GridSize(3, 3)))
    val BAG_DAY = add(ItemDef("bag_day", "Day pack", "Day pack", Category.BACKPACK, 3, 3, 16_000, weight = 0.9f, grid = GridSize(4, 5)))
    val BAG_RAID = add(ItemDef("bag_raid", "Raid pack", "Raid pack", Category.BACKPACK, 4, 4, 48_000, rarity = 3, weight = 1.8f, grid = GridSize(6, 6)))

    // ── Meds ───────────────────────────────────────────────────────────────
    val BANDAGE = add(ItemDef("m_bandage", "Bandage", "Bandage", Category.MEDS, 1, 1, 1_500, weight = 0.05f,
        med = MedSpec(0, true, 2.5f)))
    val MEDKIT = add(ItemDef("m_kit", "Field medkit", "Medkit", Category.MEDS, 1, 2, 9_000, weight = 0.4f,
        med = MedSpec(220, true, 4f)))
    val SURGERY = add(ItemDef("m_surgery", "Surgical kit", "Surgery", Category.MEDS, 2, 1, 22_000, rarity = 3, weight = 0.6f,
        med = MedSpec(60, true, 7f, fixesBlacked = true)))

    // ── Keys (lock ids match doors in Brackwater; ids and lock ids never change, only names) ───────────────────────
    val KEY_DORM_104 = add(ItemDef("k_dorm104", "Purser's key", "Purser", Category.KEY, 1, 1, 18_000, rarity = 3, opensLock = "dorm104"))
    val KEY_DORM_212 = add(ItemDef("k_dorm212", "Matron's key", "Matron", Category.KEY, 1, 1, 30_000, rarity = 3, opensLock = "dorm212"))
    val KEY_OFFICE = add(ItemDef("k_office", "Tally Office key", "Tally", Category.KEY, 1, 1, 12_000, rarity = 2, opensLock = "office"))
    val KEY_STATION = add(ItemDef("k_station", "Chandlery back room key", "Back room", Category.KEY, 1, 1, 9_000, rarity = 2, opensLock = "station"))

    // ── Loot ───────────────────────────────────────────────────────────────
    val MONEY = add(ItemDef("money", "Marks", "mk", Category.MONEY, 1, 1, 1, maxStack = 500_000, weight = 0f))
    val CIGS = add(ItemDef("v_cigs", "Pack of cigarettes", "Cigs", Category.BARTER, 1, 1, 3_500, maxStack = 5))
    val BOLTS = add(ItemDef("v_bolts", "Box of bolts", "Bolts", Category.BARTER, 1, 1, 2_800, maxStack = 5))
    val WIRES = add(ItemDef("v_wires", "Bundle of wires", "Wires", Category.BARTER, 1, 1, 5_500, maxStack = 5))
    val CANNED = add(ItemDef("f_canned", "Canned beef", "Beef", Category.FOOD, 1, 1, 4_000))
    val WATER = add(ItemDef("f_water", "Water bottle", "Water", Category.FOOD, 1, 2, 3_500))
    val BATTERY = add(ItemDef("v_battery", "Car battery", "Battery", Category.BARTER, 2, 2, 19_000, weight = 12f))
    val FUEL = add(ItemDef("v_fuel", "Fuel canister", "Fuel", Category.BARTER, 2, 2, 14_000, weight = 6f))
    val WATCH = add(ItemDef("v_watch", "Gold wristwatch", "Watch", Category.VALUABLE, 1, 1, 24_000, rarity = 2))
    val CHAIN = add(ItemDef("v_chain", "Gold chain", "Chain", Category.VALUABLE, 1, 1, 21_000, rarity = 2))
    val BOARD = add(ItemDef("v_board", "Relay board", "Board", Category.VALUABLE, 1, 1, 34_000, rarity = 3))
    val INTEL = add(ItemDef("v_intel", "Intelligence folder", "Intel", Category.VALUABLE, 2, 1, 55_000, rarity = 3))
    val CRYPTO = add(ItemDef("v_crypto", "Punched code cards", "Cards", Category.VALUABLE, 1, 1, 95_000, rarity = 4))
    val GPU = add(ItemDef("v_gpu", "Chart recorder", "Recorder", Category.VALUABLE, 2, 1, 120_000, rarity = 4))
    val SCANNER = add(ItemDef("v_scanner", "Barometer", "Barometer", Category.VALUABLE, 1, 1, 160_000, rarity = 5))

    // ── Added for the lock cottage, the Lockkeeper and the tasks (docs/CONTENT.md section 3). Ids are final. ──
    val KEY_LOCK = add(ItemDef("k_lock", "Lock key", "Lock key", Category.KEY, 1, 1, 35_000, rarity = 4, opensLock = "lock"))
    val TIDEBOOK = add(ItemDef("v_tidebook", "Tide book", "Tide book", Category.VALUABLE, 1, 2, 210_000, rarity = 5, weight = 1.2f))
    val BELL = add(ItemDef("v_bell", "Brass handbell", "Bell", Category.VALUABLE, 1, 1, 38_000, rarity = 3, weight = 1.0f))
    val EELSKINS = add(ItemDef("v_eelskins", "Bundle of eel skins", "Eel skins", Category.BARTER, 1, 1, 6_500, maxStack = 3, weight = 0.8f))
    val LEDGER = add(ItemDef("v_ledger", "Tally ledger", "Ledger", Category.VALUABLE, 1, 2, 27_000, rarity = 2, weight = 1.0f))
    val SEXTANT = add(ItemDef("v_sextant", "Sextant", "Sextant", Category.VALUABLE, 1, 1, 46_000, rarity = 4, weight = 1.2f))
    val ROPE = add(ItemDef("v_rope", "Coil of rope", "Rope", Category.BARTER, 1, 1, 3_200, maxStack = 3, weight = 1.5f))
    val LAMP = add(ItemDef("v_lamp", "Hurricane lamp", "Lamp", Category.BARTER, 1, 2, 8_000, weight = 1.5f))
    val FLASK = add(ItemDef("f_flask", "Flask of tea", "Tea", Category.FOOD, 1, 1, 4_500, weight = 0.5f,
        med = MedSpec(0, false, 1.5f, staminaBack = 40)))
    val SPLINT = add(ItemDef("m_splint", "Splint", "Splint", Category.MEDS, 1, 1, 5_000, weight = 0.3f,
        med = MedSpec(0, false, 4f, restoresLimb = 0.2f)))

    fun ammoFor(cal: Caliber): List<ItemDef> = all.filter { it.ammo?.caliber == cal }
}
