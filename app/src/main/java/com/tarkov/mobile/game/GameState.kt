package com.tarkov.mobile.game

import com.tarkov.mobile.config.GameConfig
import com.tarkov.mobile.data.models.*
import com.tarkov.mobile.game.entities.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single source of truth for all game state.
 * Thread-safety: All mutations happen on the game update coroutine.
 * Compose UI reads via StateFlow. Render thread reads via snapshot.
 */
class GameState {

    // ─── Screen Navigation ──────────────────────────────────────────────────
    private val _currentScreen = MutableStateFlow(Screen.MAIN_MENU)
    val currentScreen: StateFlow<Screen> = _currentScreen.asStateFlow()

    // ─── Raid State ─────────────────────────────────────────────────────────
    private val _inRaid = MutableStateFlow(false)
    val inRaid: StateFlow<Boolean> = _inRaid.asStateFlow()

    private val _raidTimerSeconds = MutableStateFlow(0)
    val raidTimerSeconds: StateFlow<Int> = _raidTimerSeconds.asStateFlow()

    private val _extractionStatus = MutableStateFlow<ExtractionStatus?>(null)
    val extractionStatus: StateFlow<ExtractionStatus?> = _extractionStatus.asStateFlow()

    private val _isExtracting = MutableStateFlow(false)
    val isExtracting: StateFlow<Boolean> = _isExtracting.asStateFlow()

    private val _extractProgress = MutableStateFlow(0f)
    val extractProgress: StateFlow<Float> = _extractProgress.asStateFlow()

    // ─── Player ─────────────────────────────────────────────────────────────
    lateinit var player: Entity
        private set

    // ─── Entities ───────────────────────────────────────────────────────────
    private val _entities = MutableStateFlow<List<Entity>>(emptyList())
    val entities: StateFlow<List<Entity>> = _entities.asStateFlow()

    // ─── Projectiles ────────────────────────────────────────────────────────
    private val _projectiles = MutableStateFlow<List<Projectile>>(emptyList())
    val projectiles: StateFlow<List<Projectile>> = _projectiles.asStateFlow()

    // ─── Effects ────────────────────────────────────────────────────────────
    private val _effects = MutableStateFlow<List<GameEffect>>(emptyList())
    val effects: StateFlow<List<GameEffect>> = _effects.asStateFlow()

    // ─── Loot ───────────────────────────────────────────────────────────────
    private val _lootContainers = MutableStateFlow<List<LootContainer>>(emptyList())
    val lootContainers: StateFlow<List<LootContainer>> = _lootContainers.asStateFlow()

    // ─── Blood decals (persistent for duration of raid) ─────────────────────
    private val _bloodDecals = MutableStateFlow<List<BloodDecal>>(emptyList())
    val bloodDecals: StateFlow<List<BloodDecal>> = _bloodDecals.asStateFlow()

    // ─── Camera ─────────────────────────────────────────────────────────────
    var cameraX: Float = 0f
    var cameraY: Float = 0f

    // ─── Player Score/XP ────────────────────────────────────────────────────
    var raidXp: Int = 0
    var killsScav = 0
    var killsPmc = 0
    var itemsLooted = 0
    var extractionTimeSeconds = 0

    // ─── Active Extract Zone ────────────────────────────────────────────────
    var activeExtractId: String = ""

    // ─── Persistent Player Data ─────────────────────────────────────────────
    var playerLevel: Int = 1
    var playerXp: Int = 0
    var totalRoubles: Long = GameConfig.STARTING_ROUBLES
    var totalRaidsRun: Int = 0
    var totalSurvived: Int = 0
    var totalKia: Int = 0

    // ─── Stash ──────────────────────────────────────────────────────────────
    val stashItems = mutableListOf<StashItem>()
    val secureContainer = mutableListOf<StashItem>()

    // ─── Current Loadout (before deploying) ─────────────────────────────────
    var loadoutWeapon: WeaponInstance? = null
    var loadoutArmor: ArmorItem? = null
    var loadoutHelmet: ArmorItem? = null

    // ─── Quest State ────────────────────────────────────────────────────────
    val questStates = mutableMapOf<String, QuestState>()
    val questProgress = mutableMapOf<String, MutableMap<String, Int>>()

    // ─── Trader Reputation ──────────────────────────────────────────────────
    val traderRep = mutableMapOf(
        "gravik" to 0.0f,
        "mira" to 0.0f,
        "broker" to 0.0f
    )
    val traderLevel = mutableMapOf(
        "gravik" to 1,
        "mira" to 1,
        "broker" to 1
    )

    // ─── Settings ───────────────────────────────────────────────────────────
    var debugMode: Boolean = GameConfig.DEBUG_MODE
    var musicVolume: Float = GameConfig.MUSIC_VOLUME
    var sfxVolume: Float = GameConfig.SFX_MASTER_VOLUME

    // ─── Notifications ──────────────────────────────────────────────────────
    private val _notifications = MutableStateFlow<List<GameNotification>>(emptyList())
    val notifications: StateFlow<List<GameNotification>> = _notifications.asStateFlow()

    // ─── Minimap ────────────────────────────────────────────────────────────
    var playerMapX: Float = 0f
    var playerMapY: Float = 0f

    // ─── Active Quest Display ───────────────────────────────────────────────
    var activeQuestText: String = ""

    // ─── Camera bounds ──────────────────────────────────────────────────────
    val mapWidthTiles = GameConfig.MAP_WIDTH_TILES
    val mapHeightTiles = GameConfig.MAP_HEIGHT_TILES

    // ─── Extraction zones ───────────────────────────────────────────────────
    val extractionZones = mutableListOf<ExtractZone>()

    fun setScreen(screen: Screen) {
        _currentScreen.value = screen
    }

    fun startRaid() {
        _inRaid.value = true
        _raidTimerSeconds.value = if (debugMode) GameConfig.RAID_DURATION_MINUTES_DEBUG * 60 else GameConfig.RAID_DURATION_MINUTES * 60
        _extractionStatus.value = null
        _isExtracting.value = false
        _extractProgress.value = 0f
        raidXp = 0
        killsScav = 0
        killsPmc = 0
        itemsLooted = 0
        extractionTimeSeconds = 0
        _projectiles.value = emptyList()
        _effects.value = emptyList()
        _bloodDecals.value = emptyList()
    }

    fun endRaid(status: ExtractionStatus) {
        _extractionStatus.value = status
        _inRaid.value = false
        totalRaidsRun++
        when (status) {
            ExtractionStatus.SURVIVED -> totalSurvived++
            ExtractionStatus.KIA, ExtractionStatus.MIA -> totalKia++
            else -> {}
        }
    }

    fun setPlayer(p: Entity) {
        player = p
    }

    fun setEntities(list: List<Entity>) {
        _entities.value = list
    }

    fun updateEntity(e: Entity) {
        val list = _entities.value.toMutableList()
        val idx = list.indexOfFirst { it.id == e.id }
        if (idx >= 0) list[idx] = e
        _entities.value = list
    }

    fun setProjectiles(list: List<Projectile>) {
        _projectiles.value = list
    }

    fun addProjectile(p: Projectile) {
        _projectiles.value = _projectiles.value + p
    }

    fun removeProjectiles(pred: (Projectile) -> Boolean) {
        _projectiles.value = _projectiles.value.filterNot(pred)
    }

    fun addEffect(effect: GameEffect) {
        _effects.value = _effects.value + effect
    }

    fun setEffects(list: List<GameEffect>) {
        _effects.value = list
    }

    fun setLootContainers(list: List<LootContainer>) {
        _lootContainers.value = list
    }

    fun updateLootContainer(lc: LootContainer) {
        val list = _lootContainers.value.toMutableList()
        val idx = list.indexOfFirst { it.id == lc.id }
        if (idx >= 0) list[idx] = lc
        _lootContainers.value = list
    }

    fun addBloodDecal(decal: BloodDecal) {
        _bloodDecals.value = _bloodDecals.value + decal
    }

    fun setBloodDecals(list: List<BloodDecal>) {
        _bloodDecals.value = list
    }

    fun setExtracting(extracting: Boolean) {
        _isExtracting.value = extracting
    }

    fun setExtractProgress(p: Float) {
        _extractProgress.value = p.coerceIn(0f, 1f)
    }

    fun tickRaidTimer() {
        val current = _raidTimerSeconds.value
        if (current > 0) {
            _raidTimerSeconds.value = current - 1
        }
    }

    fun getRaidTimeFormatted(): String {
        val s = _raidTimerSeconds.value
        val min = s / 60
        val sec = s % 60
        return "%02d:%02d".format(min, sec)
    }

    fun addNotification(text: String, durationMs: Long = 2000L) {
        val list = _notifications.value.toMutableList()
        list.add(GameNotification(text, System.currentTimeMillis(), durationMs))
        if (list.size > 5) list.removeAt(0)
        _notifications.value = list
    }

    fun clearOldNotifications() {
        val now = System.currentTimeMillis()
        _notifications.value = _notifications.value.filter {
            now - it.timestamp < it.durationMs
        }
    }

    /** Create a snapshot for the render thread. Safe to call from any thread. */
    fun createRenderSnapshot(): RenderSnapshot {
        return RenderSnapshot(
            player = player,
            entities = _entities.value,
            projectiles = _projectiles.value,
            effects = _effects.value,
            lootContainers = _lootContainers.value,
            bloodDecals = _bloodDecals.value,
            cameraX = cameraX,
            cameraY = cameraY,
            raidTimerSeconds = _raidTimerSeconds.value,
            isExtracting = _isExtracting.value,
            extractProgress = _extractProgress.value
        )
    }

    fun getXpForNextLevel(): Int {
        // Exponential XP curve: level^2.5 * 100
        val nextLevel = playerLevel + 1
        return (Math.pow(nextLevel.toDouble(), 2.5) * 100).toInt()
    }

    fun addXp(amount: Int) {
        raidXp += amount
        playerXp += amount
        while (playerXp >= getXpForNextLevel() && playerLevel < 50) {
            playerXp -= getXpForNextLevel()
            playerLevel++
            addNotification("Level up! Now level $playerLevel")
        }
    }
}

/** Game screens. */
enum class Screen {
    MAIN_MENU, CHARACTER, STASH, LOADOUT, TRADERS, QUESTS, IN_GAME, POST_RAID, DEATH, SETTINGS
}

/** Snapshot of game state for rendering. Immutable copy — thread safe. */
data class RenderSnapshot(
    val player: Entity,
    val entities: List<Entity>,
    val projectiles: List<Projectile>,
    val effects: List<GameEffect>,
    val lootContainers: List<LootContainer>,
    val bloodDecals: List<BloodDecal>,
    val cameraX: Float,
    val cameraY: Float,
    val raidTimerSeconds: Int,
    val isExtracting: Boolean,
    val extractProgress: Float
)

/** Projectile in flight. */
data class Projectile(
    val id: String,
    val x: Float,
    val y: Float,
    val vx: Float,  // Velocity in tiles/sec
    val vy: Float,
    val ammoType: AmmoType,
    val ownerId: String,  // Who fired
    val distanceTraveled: Float = 0f,
    val maxRange: Float = GameConfig.BULLET_MAX_RANGE_TILES
) {
    fun speed(): Float = kotlin.math.hypot(vx, vy)
}

/** Loot container in the world. */
data class LootContainer(
    val id: String,
    val x: Float,
    val y: Float,
    val containerType: ContainerType,
    val items: MutableList<LootItem> = mutableListOf(),
    var isOpen: Boolean = false,
    var zone: Zone = Zone.UNKNOWN,
    val requiresKey: String? = null
)

/** A lootable item instance. */
data class LootItem(
    val itemId: String,
    val foundInRaid: Boolean = true,
    var quantity: Int = 1
)

/** Blood decal on the floor. */
data class BloodDecal(
    val x: Float,
    val y: Float,
    val size: Float,
    val rotation: Float
)

/** Visual effect (muzzle flash, explosion, etc). */
data class GameEffect(
    val type: EffectType,
    val x: Float,
    val y: Float,
    val rotation: Float = 0f,
    val startTimeMs: Long = System.currentTimeMillis(),
    val durationMs: Long = 200L
) {
    fun ageMs(): Long = System.currentTimeMillis() - startTimeMs
    fun isExpired(): Boolean = ageMs() > durationMs
    fun progress(): Float = (ageMs().toFloat() / durationMs).coerceIn(0f, 1f)
}

enum class EffectType {
    MUZZLE_FLASH, SHELL_CASING, WALL_IMPACT, GRENADE_EXPLOSION, EXTRACT_SMOKE
}

/** Extraction zone on the map. */
data class ExtractZone(
    val id: String,
    val name: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    var isActive: Boolean = true,
    val requiresTimer: Boolean = true
)

/** Stash item with grid position. */
data class StashItem(
    val itemId: String,
    val quantity: Int = 1,
    val gridX: Int = 0,
    val gridY: Int = 0,
    val foundInRaid: Boolean = false
)

/** In-game notification. */
data class GameNotification(
    val text: String,
    val timestamp: Long,
    val durationMs: Long
)
