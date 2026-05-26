package com.tarkov.mobile.game

import android.util.Log
import com.tarkov.mobile.config.GameConfig
import com.tarkov.mobile.data.models.*
import com.tarkov.mobile.game.entities.*
import com.tarkov.mobile.game.map.MapData
import com.tarkov.mobile.game.systems.*
import kotlinx.coroutines.*
import kotlin.random.Random

/**
 * Fixed-timestep game loop.
 * UPDATE: Fixed at 60Hz (16.67ms per step). All game logic runs here.
 * RENDER: As fast as possible with interpolation.
 *
 * Thread safety:
 * - Game update runs on a dedicated single thread (Dispatchers.Default).
 * - GameState mutations happen ONLY on this thread.
 * - Render thread reads via GameState.createRenderSnapshot() (immutable copy).
 * - Input events posted via Channel, consumed on update thread.
 */
class GameLoop(private val gameState: GameState) {

    private val TAG = "GameLoop"
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var isRunning = false

    // Subsystems
    private val combatSystem = CombatSystem(gameState)
    private val aiSystem = AISystem(gameState)
    private val lootSystem = LootSystem(gameState)

    // Timing
    private var previousTimeMs = System.currentTimeMillis()
    private var lagMs: Float = 0f

    // Raid timer coroutine
    private var raidTimerJob: Job? = null

    fun start() {
        if (isRunning) return
        isRunning = true
        previousTimeMs = System.currentTimeMillis()
        Log.i(TAG, "GameLoop starting")

        // Start raid timer (decrements every second)
        raidTimerJob = scope.launch {
            while (isActive && isRunning) {
                delay(1000)
                if (gameState.inRaid.value) {
                    gameState.tickRaidTimer()
                    gameState.extractionTimeSeconds++
                    // Check MIA
                    if (gameState.raidTimerSeconds.value <= 0) {
                        gameState.endRaid(ExtractionStatus.MIA)
                        stop()
                    }
                }
            }
        }

        // Main game loop
        scope.launch {
            while (isRunning) {
                val currentTimeMs = System.currentTimeMillis()
                val elapsedMs = (currentTimeMs - previousTimeMs).toFloat()
                previousTimeMs = currentTimeMs

                // Prevent spiral of death on long frames
                val safeElapsed = elapsedMs.coerceAtMost(100f)
                lagMs += safeElapsed

                // Fixed timestep updates
                var steps = 0
                while (lagMs >= GameConfig.UPDATE_INTERVAL_MS && steps < GameConfig.MAX_CATCH_UP_STEPS) {
                    update(GameConfig.UPDATE_INTERVAL_MS)
                    lagMs -= GameConfig.UPDATE_INTERVAL_MS
                    steps++
                }

                // Yield to prevent blocking
                delay(1)
            }
        }
    }

    fun stop() {
        isRunning = false
        raidTimerJob?.cancel()
        scope.cancel()
        Log.i(TAG, "GameLoop stopped")
    }

    private fun update(dtMs: Float) {
        if (!gameState.inRaid.value) return

        try {
            val player = gameState.player

            // 1. Update player reload
            player.updateReload(dtMs)

            // 2. Update fire cooldown
            if (player.fireCooldownMs > 0) player.fireCooldownMs -= dtMs

            // 3. Recoil recovery
            // (Handled in input/combined with aim direction)

            // 4. Update projectiles
            combatSystem.updateProjectiles(dtMs)

            // 5. Update AI
            aiSystem.update(dtMs)

            // 6. Check extraction
            checkExtraction(dtMs)

            // 7. Update effects (remove expired)
            gameState.setEffects(gameState.effects.value.filterNot { it.isExpired() })

            // 8. Clear old notifications
            gameState.clearOldNotifications()

            // 9. Update camera
            updateCamera(dtMs)

            // 10. Check player death
            if (!player.isAlive) {
                gameState.endRaid(ExtractionStatus.KIA)
                stop()
            }

        } catch (e: Exception) {
            Log.e(TAG, "Error in game update: ${e.message}", e)
        }
    }

    /** Initialize a new raid. Spawn player, AI, loot. */
    fun initRaid() {
        try {
            Log.i(TAG, "Initializing raid")
            gameState.startRaid()

            // Spawn player at random spawn
            val spawn = MapData.playerSpawns.random()
            val player = Entity(
                id = "player",
                x = spawn.first,
                y = spawn.second,
                rotation = 0f
            )
            // Equip loadout
            player.equippedWeapon = gameState.loadoutWeapon ?: WeaponInstance.create(Weapons.PM_PISTOL, AmmoTypes.RIP_9MM)
            player.currentAmmoType = player.equippedWeapon?.loadedAmmoType
            player.armorVest = gameState.loadoutArmor
            player.helmet = gameState.loadoutHelmet
            player.moveSpeed = GameConfig.PLAYER_MOVE_SPEED

            gameState.setPlayer(player)

            // Spawn AI
            val entities = mutableListOf<Entity>()

            // Scavs
            repeat(GameConfig.SCAV_COUNT_PER_RAID) { i ->
                val patrol = MapData.scavPatrols.getOrNull(i) ?: listOf(Pair(10f, 10f))
                val startPos = patrol.first()
                val scav = Entity(
                    id = "scav_$i",
                    type = AIType.SCAV,
                    x = startPos.first + Random.nextFloat() * 2f,
                    y = startPos.second + Random.nextFloat() * 2f
                )
                // Random low-tier gear
                scav.equippedWeapon = when (Random.nextInt(3)) {
                    0 -> WeaponInstance.create(Weapons.PM_PISTOL, AmmoTypes.RIP_9MM)
                    1 -> WeaponInstance.create(Weapons.MP133, AmmoTypes.BUCKSHOT_12GA)
                    else -> WeaponInstance.create(Weapons.AKS74U, AmmoTypes.PS_545)
                }
                scav.currentAmmoType = scav.equippedWeapon?.loadedAmmoType
                scav.aiState = AIState.PATROL
                entities.add(scav)
            }

            // AI PMCs
            repeat(GameConfig.AI_PMC_COUNT_PER_RAID) { i ->
                val patrol = MapData.pmcPatrols.getOrNull(i) ?: listOf(Pair(30f, 30f))
                val startPos = patrol.first()
                val pmc = Entity(
                    id = "pmc_$i",
                    type = AIType.AI_PMC,
                    x = startPos.first + Random.nextFloat() * 2f,
                    y = startPos.second + Random.nextFloat() * 2f
                )
                pmc.equippedWeapon = when (Random.nextInt(3)) {
                    0 -> WeaponInstance.create(Weapons.AK74M, AmmoTypes.BT_545)
                    1 -> WeaponInstance.create(Weapons.SKS, AmmoTypes.PS_762)
                    else -> WeaponInstance.create(Weapons.AKS74U, AmmoTypes.BS_545)
                }
                pmc.currentAmmoType = pmc.equippedWeapon?.loadedAmmoType
                pmc.armorVest = ArmorItems.VEST_6B23
                pmc.helmet = ArmorItems.RYS_T_HELMET
                pmc.aiState = AIState.PATROL
                entities.add(pmc)
            }

            // Boss Reshank (35% chance)
            if (Random.nextFloat() < GameConfig.BOSS_SPAWN_CHANCE) {
                val bossPos = if (Random.nextBoolean()) MapData.bossSpawnDorms else MapData.bossSpawnGasStation
                val boss = Entity(
                    id = "boss_reshank",
                    type = AIType.BOSS,
                    x = bossPos.first,
                    y = bossPos.second,
                    health = BodyHealth.boss()
                )
                boss.equippedWeapon = WeaponInstance.create(Weapons.USP_S, AmmoTypes.AP_9MM)
                boss.currentAmmoType = AmmoTypes.AP_9MM
                boss.aiState = AIState.IDLE
                entities.add(boss)

                // Boss guards
                repeat(GameConfig.BOSS_GUARD_COUNT) { gi ->
                    val guard = Entity(
                        id = "guard_$gi",
                        type = AIType.BOSS_GUARD,
                        x = bossPos.first + Random.nextFloat() * 3f,
                        y = bossPos.second + Random.nextFloat() * 3f
                    )
                    guard.equippedWeapon = when (Random.nextInt(2)) {
                        0 -> WeaponInstance.create(Weapons.AK74M, AmmoTypes.BT_545)
                        else -> WeaponInstance.create(Weapons.RPK16, AmmoTypes.BS_545)
                    }
                    guard.currentAmmoType = guard.equippedWeapon?.loadedAmmoType
                    guard.armorVest = ArmorItems.FORT_ARMOR
                    guard.helmet = ArmorItems.ALTYN_HELMET
                    guard.aiState = AIState.IDLE
                    entities.add(guard)
                }
            }

            gameState.setEntities(entities)

            // Spawn loot
            gameState.setLootContainers(MapData.generateLootSpawns())

            // Set extraction zones
            gameState.extractionZones.clear()
            gameState.extractionZones.addAll(MapData.extracts)
            gameState.activeExtractId = ""

            // Reset camera
            gameState.cameraX = player.x
            gameState.cameraY = player.y

            Log.i(TAG, "Raid initialized with ${entities.size} entities")

        } catch (e: Exception) {
            Log.e(TAG, "Error initializing raid: ${e.message}", e)
        }
    }

    /** Fire player weapon. Called from input handler. */
    fun playerFire(aimAngleDeg: Float) {
        val player = gameState.player
        if (!player.canFire()) {
            if (player.equippedWeapon?.currentMagazine == 0) {
                player.startReload()
            }
            return
        }

        try {
            val weapon = player.equippedWeapon ?: return
            val ammo = player.currentAmmoType ?: return

            // Consume ammo
            weapon.currentMagazine--
            player.fireCooldownMs = 60000f / weapon.weapon.fireRateRPM

            // Calculate fire direction with recoil
            val spread = if (player.stance == Stance.CROUCH) 2f else 4f
            val recoilOffsetY = weapon.weapon.recoilVertical * (Random.nextFloat() - 0.5f)
            val recoilOffsetX = weapon.weapon.recoilHorizontal * (Random.nextFloat() - 0.5f)
            val angleRad = Math.toRadians((aimAngleDeg + recoilOffsetX).toDouble())
            val vx = (kotlin.math.cos(angleRad) * ammo.velocity / 32f + recoilOffsetX * 0.1f).toFloat()
            val vy = (kotlin.math.sin(angleRad) * ammo.velocity / 32f + recoilOffsetY * 0.1f).toFloat()

            // Create projectile
            val proj = Projectile(
                id = "proj_${System.currentTimeMillis()}_${Random.nextInt(10000)}",
                x = player.centerX(),
                y = player.centerY(),
                vx = vx,
                vy = vy,
                ammoType = ammo,
                ownerId = player.id
            )
            gameState.addProjectile(proj)

            // Muzzle flash effect
            val flashX = player.centerX() + kotlin.math.cos(angleRad).toFloat() * 0.8f
            val flashY = player.centerY() + kotlin.math.sin(angleRad).toFloat() * 0.8f
            gameState.addEffect(GameEffect(
                type = EffectType.MUZZLE_FLASH,
                x = flashX, y = flashY,
                rotation = aimAngleDeg,
                durationMs = 80
            ))

            // Noise event for AI (stub - would alert nearby AI)
            // Create noise at player position
        } catch (e: Exception) {
            Log.e(TAG, "Error firing weapon: ${e.message}", e)
        }
    }

    /** Set player movement input. Called from input handler. x/y are -1..1 joystick values. */
    fun setPlayerMoveInput(x: Float, y: Float) {
        val player = gameState.player
        player.velocityX = x
        player.velocityY = y
    }

    /** Toggle player stance. */
    fun toggleStance() {
        val player = gameState.player
        player.stance = when (player.stance) {
            Stance.STAND -> Stance.CROUCH
            Stance.CROUCH -> Stance.STAND
            Stance.PRONE -> Stance.CROUCH
        }
    }

    /** Attempt to interact (loot, open door, extract). */
    fun interact() {
        val player = gameState.player
        val px = player.centerX()
        val py = player.centerY()

        // Check loot containers
        gameState.lootContainers.value.forEach { container ->
            val dist = MapData.distance(px, py, container.x, container.y)
            if (dist < 2f) {
                if (container.requiresKey != null && !container.isOpen) {
                    // Check if player has key in inventory
                    val hasKey = gameState.stashItems.any { it.itemId == container.requiresKey }
                    if (hasKey) {
                        container.isOpen = true
                        gameState.addNotification("Unlocked with key!")
                    } else {
                        gameState.addNotification("Locked. Need: ${container.requiresKey}")
                    }
                } else {
                    container.isOpen = true
                    // Transfer loot to player stash (simplified)
                    container.items.forEach { lootItem ->
                        gameState.stashItems.add(StashItem(
                            itemId = lootItem.itemId,
                            foundInRaid = lootItem.foundInRaid
                        ))
                        gameState.addXp(GameConfig.XP_LOOT_ITEM)
                        gameState.itemsLooted++
                    }
                    container.items.clear()
                    gameState.addNotification("Looted ${container.containerType.name}")
                }
                gameState.updateLootContainer(container)
                return
            }
        }

        // Check extraction zones
        gameState.extractionZones.forEach { extract ->
            if (px in extract.x..(extract.x + extract.width) &&
                py in extract.y..(extract.y + extract.height)) {
                if (extract.isActive) {
                    gameState.activeExtractId = extract.id
                    gameState.addNotification("Stay in zone to extract...")
                } else {
                    gameState.addNotification("Extract not active")
                }
            }
        }
    }

    private fun checkExtraction(dtMs: Float) {
        if (gameState.activeExtractId.isEmpty()) {
            gameState.setExtracting(false)
            gameState.setExtractProgress(0f)
            return
        }

        val player = gameState.player
        val px = player.centerX()
        val py = player.centerY()

        // Find the extract zone
        val zone = gameState.extractionZones.find { it.id == gameState.activeExtractId } ?: return

        // Check if still in zone
        val inZone = px in zone.x..(zone.x + zone.width) &&
                     py in zone.y..(zone.y + zone.height)

        // Check if clear of enemies
        val enemiesNearby = gameState.entities.value.filter {
            it.isAlive && it.type != null &&
            MapData.distance(px, py, it.centerX(), it.centerY()) < GameConfig.EXTRACTION_CLEAR_RADIUS_TILES
        }

        if (inZone && enemiesNearby.isEmpty()) {
            val currentProgress = gameState.extractProgress.value
            val newProgress = currentProgress + dtMs / (GameConfig.EXTRACTION_WAIT_SECONDS * 1000f)
            gameState.setExtractProgress(newProgress)
            gameState.setExtracting(true)

            if (newProgress >= 1f) {
                // Determine extraction status
                val timeInRaid = gameState.extractionTimeSeconds
                val status = if (timeInRaid >= GameConfig.SURVIVED_MIN_TIME_MINUTES * 60 ||
                                gameState.raidXp >= GameConfig.SURVIVED_MIN_XP) {
                    ExtractionStatus.SURVIVED
                } else {
                    ExtractionStatus.RUN_THROUGH
                }
                gameState.endRaid(status)
                stop()
            }
        } else {
            gameState.setExtractProgress(0f)
            gameState.setExtracting(false)
            if (!inZone) {
                gameState.activeExtractId = ""
            }
        }
    }

    private fun updateCamera(dtMs: Float) {
        val player = gameState.player
        val targetX = player.x
        val targetY = player.y
        val lerp = GameConfig.CAMERA_LERP_FACTOR * (dtMs / 16.67f)
        gameState.cameraX += (targetX - gameState.cameraX) * lerp
        gameState.cameraY += (targetY - gameState.cameraY) * lerp

        // Clamp to map bounds
        val halfViewW = 15f
        val halfViewH = 10f
        gameState.cameraX = gameState.cameraX.coerceIn(halfViewW, GameConfig.MAP_WIDTH_TILES - halfViewW)
        gameState.cameraY = gameState.cameraY.coerceIn(halfViewH, GameConfig.MAP_HEIGHT_TILES - halfViewH)
    }
}
