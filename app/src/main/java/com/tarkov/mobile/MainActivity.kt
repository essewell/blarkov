package com.tarkov.mobile

import android.os.Bundle
import android.util.Log
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.tarkov.mobile.config.GameConfig
import com.tarkov.mobile.data.models.*
import com.tarkov.mobile.game.*
import com.tarkov.mobile.game.entities.WeaponInstance
import com.tarkov.mobile.game.StashItem
import com.tarkov.mobile.input.InputHandler
import com.tarkov.mobile.ui.screens.*
import com.tarkov.mobile.ui.theme.TarkovTheme
import kotlinx.coroutines.launch

/**
 * MainActivity — entry point for Tarkov Mobile.
 *
 * Architecture:
 * - GameState: single source of truth, thread-safe
 * - GameLoop: fixed timestep update loop on dedicated thread
 * - GameSurfaceView: SurfaceView render thread for game world
 * - Compose: UI overlays (menus, HUD) via collectAsState()
 *
 * Orientation: LANDSCAPE ONLY (locked in manifest and enforced here).
 * No recreation on rotation (configChanges in manifest).
 */
class MainActivity : ComponentActivity() {

    private val TAG = "MainActivity"
    private lateinit var gameState: GameState
    private lateinit var gameLoop: GameLoop
    private lateinit var inputHandler: InputHandler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            Log.i(TAG, "onCreate: initializing Tarkov Mobile")

            // Hide system bars for immersive fullscreen
            enableEdgeToEdge()
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }

            // Initialize game state
            gameState = GameState()
            initializeNewGame()

            // Initialize game loop
            gameLoop = GameLoop(gameState)

            // Initialize input handler
            inputHandler = object : InputHandler.InputListener {
                override fun onMoveJoystick(x: Float, y: Float) {
                    if (::gameLoop.isInitialized && gameState.inRaid.value) {
                        // Apply movement
                        val player = gameState.player
                        val speed = player.getEffectiveSpeed()
                        player.x += x * speed * 0.016f
                        player.y += y * speed * 0.016f
                        // Collision check
                        if (com.tarkov.mobile.game.map.MapData.isSolid(player.x.toInt(), player.y.toInt())) {
                            player.x -= x * speed * 0.016f
                            player.y -= y * speed * 0.016f
                        }
                        // Cancel reload if moving
                        if (kotlin.math.abs(x) > 0.3f || kotlin.math.abs(y) > 0.3f) {
                            if (player.isReloading) player.cancelReload()
                        }
                    }
                }

                override fun onAimJoystick(x: Float, y: Float) {
                    if (gameState.inRaid.value) {
                        val angle = kotlin.math.atan2(y, x)
                        gameState.player.rotation = Math.toDegrees(angle).toFloat()
                    }
                }

                override fun onFirePress() {
                    if (gameState.inRaid.value) {
                        gameLoop.playerFire(gameState.player.rotation)
                    }
                }

                override fun onFireRelease() {
                    // Auto fire handled by holding
                }

                override fun onReloadPress() {
                    if (gameState.inRaid.value) {
                        gameState.player.startReload()
                    }
                }

                override fun onInteractPress() {
                    if (gameState.inRaid.value) {
                        gameLoop.interact()
                    }
                }

                override fun onHealPress() {
                    // Stub: healing would consume meds
                }

                override fun onStanceToggle() {
                    if (gameState.inRaid.value) {
                        gameLoop.toggleStance()
                    }
                }
            }.let { InputHandler(it) }

            // Set content
            setContent {
                TarkovTheme {
                    val currentScreen by gameState.currentScreen.collectAsState()

                    // Update input handler screen dimensions
                    val configuration = LocalConfiguration.current
                    inputHandler.screenWidth = configuration.screenWidthDp * resources.displayMetrics.density
                    inputHandler.screenHeight = configuration.screenHeightDp * resources.displayMetrics.density

                    // Observe screen changes to start/stop game loop
                    LaunchedEffect(currentScreen) {
                        when (currentScreen) {
                            Screen.IN_GAME -> {
                                gameLoop.initRaid()
                                gameLoop.start()
                            }
                            else -> {
                                gameLoop.stop()
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        when (currentScreen) {
                            Screen.MAIN_MENU -> MainMenuScreen(gameState)
                            Screen.CHARACTER -> CharacterScreen(gameState)
                            Screen.STASH -> StashScreen(gameState)
                            Screen.LOADOUT -> LoadoutScreen(gameState)
                            Screen.TRADERS -> TradersScreen(gameState)
                            Screen.QUESTS -> QuestsScreen(gameState)
                            Screen.IN_GAME -> InGameScreen(gameState)
                            Screen.POST_RAID -> PostRaidScreen(gameState)
                            Screen.DEATH -> DeathScreen(gameState)
                            Screen.SETTINGS -> SettingsScreen(gameState)
                        }
                    }
                }
            }

            Log.i(TAG, "onCreate: completed successfully")

        } catch (e: Exception) {
            Log.e(TAG, "Fatal error in onCreate: ${e.message}", e)
            throw e
        }
    }

    override fun onResume() {
        super.onResume()
        Log.i(TAG, "onResume")
    }

    override fun onPause() {
        super.onPause()
        Log.i(TAG, "onPause: saving game state")
        gameLoop.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.i(TAG, "onDestroy: cleaning up")
        gameLoop.stop()
    }

    /** Initialize new game with starter kit. */
    private fun initializeNewGame() {
        try {
            // Starter kit: PM pistol + 2 mags of 9mm RIP, PACA vest, basic bandages, 15,000 RUB
            gameState.loadoutWeapon = WeaponInstance.create(Weapons.PM_PISTOL, AmmoTypes.RIP_9MM)
            gameState.loadoutArmor = ArmorItems.PACA_VEST

            // Add starter items to stash
            gameState.stashItems.add(StashItem("wep_pm", foundInRaid = false))
            gameState.stashItems.add(StashItem("ammo_9mm_rip", quantity = 2, foundInRaid = false))
            gameState.stashItems.add(StashItem("armor_paca", foundInRaid = false))
            gameState.stashItems.add(StashItem("med_bandage", quantity = 3, foundInRaid = false))

            // Initialize quest states
            gameState.questStates["gravik_debut"] = QuestState.ACTIVE
            gameState.questProgress["gravik_debut"] = mutableMapOf("kills" to 0)

            Log.i(TAG, "New game initialized with starter kit")
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing new game: ${e.message}", e)
        }
    }
}
