package com.blarkov.game.rendering

import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.util.AttributeSet
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.blarkov.game.config.GameConfig
import com.blarkov.game.game.GameState
import kotlinx.coroutines.*

/**
 * SurfaceView with dedicated render thread for the game world.
 * Compose overlays this for HUD elements.
 *
 * Thread-safety:
 * - Render thread reads GameState via createRenderSnapshot() (immutable copy).
 * - Never writes to GameState.
 * - SurfaceHolder callbacks run on main thread — we start/stop the render thread there.
 */
class GameSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : SurfaceView(context, attrs), SurfaceHolder.Callback {

    private val TAG = "GameSurfaceView"
    private val renderScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var isRendering = false

    private lateinit var mapRenderer: MapRenderer
    private lateinit var spriteRenderer: SpriteRenderer
    private lateinit var effectsRenderer: EffectsRenderer
    private lateinit var gameState: GameState

    init {
        holder.setFormat(PixelFormat.RGBA_8888)
        holder.addCallback(this)
        setZOrderOnTop(false)
    }

    fun init(gs: GameState) {
        gameState = gs
        mapRenderer = MapRenderer(context.resources)
        spriteRenderer = SpriteRenderer()
        effectsRenderer = EffectsRenderer()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        Log.i(TAG, "Surface created")
        isRendering = true
        startRenderLoop()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        Log.i(TAG, "Surface changed: ${width}x${height}")
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        Log.i(TAG, "Surface destroyed")
        isRendering = false
        renderScope.cancel()
    }

    private fun startRenderLoop() {
        renderScope.launch {
            while (isRendering && isActive) {
                val frameStart = System.nanoTime()

                val canvas = holder.lockCanvas()
                if (canvas != null) {
                    try {
                        render(canvas)
                    } catch (e: Exception) {
                        Log.e(TAG, "Render error: ${e.message}", e)
                    } finally {
                        holder.unlockCanvasAndPost(canvas)
                    }
                }

                // Frame rate limiting to ~60 FPS
                val frameTime = (System.nanoTime() - frameStart) / 1_000_000f
                val targetFrameTime = 16.67f
                if (frameTime < targetFrameTime) {
                    delay((targetFrameTime - frameTime).toLong())
                }
            }
        }
    }

    private fun render(canvas: Canvas) {
        // Get snapshot (thread-safe)
        val snapshot = if (::gameState.isInitialized) gameState.createRenderSnapshot() else return

        // Clear
        canvas.drawColor(android.graphics.Color.BLACK)

        val tileSize = GameConfig.RENDER_TILE_SIZE.toFloat()
        val viewW = width.toFloat()
        val viewH = height.toFloat()

        // Calculate camera offset in pixels
        val cameraPixelX = snapshot.cameraX * tileSize
        val cameraPixelY = snapshot.cameraY * tileSize
        val offsetX = viewW / 2f - cameraPixelX
        val offsetY = viewH / 2f - cameraPixelY

        canvas.save()
        canvas.translate(offsetX, offsetY)

        // 1. Render map tiles (only visible area + margin)
        mapRenderer.renderMap(canvas, snapshot.cameraX, snapshot.cameraY, viewW, viewH, tileSize)

        // 2. Render loot containers
        spriteRenderer.renderLootContainers(canvas, snapshot.lootContainers, tileSize)

        // 3. Render blood decals
        effectsRenderer.renderBloodDecals(canvas, snapshot.bloodDecals, tileSize)

        // 4. Render entities (dead first, then alive)
        val (dead, alive) = snapshot.entities.partition { !it.isAlive }
        dead.forEach { spriteRenderer.renderEntity(canvas, it, tileSize) }
        alive.forEach { spriteRenderer.renderEntity(canvas, it, tileSize) }

        // 5. Render player
        spriteRenderer.renderEntity(canvas, snapshot.player, tileSize)

        // 6. Render projectiles (bullet tracers)
        effectsRenderer.renderProjectiles(canvas, snapshot.projectiles, tileSize)

        // 7. Render effects (muzzle flashes, etc)
        effectsRenderer.renderEffects(canvas, snapshot.effects, tileSize)

        // 8. Render extraction zones (green markers)
        mapRenderer.renderExtractZones(canvas, tileSize)

        canvas.restore()
    }

    fun stopRendering() {
        isRendering = false
        renderScope.cancel()
    }
}
