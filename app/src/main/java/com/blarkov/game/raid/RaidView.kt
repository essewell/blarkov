package com.blarkov.game.raid

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ApplicationInfo
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.opengl.EGL14
import android.os.Build
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.blarkov.game.audio.AudioEngine
import com.blarkov.game.render.AssetSource
import com.blarkov.game.render.Egl
import com.blarkov.game.render.RaidScene
import com.blarkov.game.render.RenderConfig
import com.blarkov.game.render.WorldRenderer
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * SurfaceView that runs the game thread: fixed 60 Hz simulation steps, then one OpenGL frame. The World is touched only
 * from this thread. The thread and its GL context live as long as the view is on screen; while the app is in the
 * background there is no surface, and both the raid and the drawing stand still.
 */
@SuppressLint("ViewConstructor")
class RaidView(
    context: Context,
    private val session: RaidSession,
    /** The raid cannot go on. Called on the game thread as it ends. */
    private val onBroken: () -> Unit = {},
) : SurfaceView(context), SurfaceHolder.Callback {
    private val source = AssetSource(context)
    private val engine = AudioEngine.get(context)
    private val sound = engine.raid(session.world, (context as? Activity)?.intent?.getStringExtra("sounddrill"))
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()

    // Guarded by lock. The UI thread sets what it wants, the game thread sets what it is using.
    private var wanted: SurfaceHolder? = null
    private var bufferW = 0
    private var bufferH = 0
    private var using = false
    private var stop = false
    private var thread: Thread? = null

    private val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    /** Set when the game thread has to look at the fields above. */
    @Volatile private var news = false
    /** The system wants memory back: the game thread lets go of the map pictures at its next chance. Guarded by lock. */
    private var trim = false
    private var speed = 1f

    private val memory = object : ComponentCallbacks2 {
        override fun onTrimMemory(level: Int) { if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) askToTrim() }
        override fun onLowMemory() = askToTrim()
        override fun onConfigurationChanged(newConfig: Configuration) {}
    }

    /** While the raid is on screen this only leaves a note: letting go of the pictures there would black out a fight. */
    private fun askToTrim() = lock.withLock { trim = true; changed.signalAll() }

    init {
        holder.addCallback(this)
        // `--ez fillmissing false` on a debug launch brings the checkerboard back, see RenderConfig.fillMissing.
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        RenderConfig.loadShake(context)
        val intent = (context as? Activity)?.intent
        RenderConfig.fillMissing = !(debuggable && intent?.getBooleanExtra("fillmissing", true) == false)
        // The emulator's frames are all long, so it would only ever sit at the lowest scale. `--ez dyn true` turns it on there; `--ez dyn false` off anywhere.
        val emulator = Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish"
        RenderConfig.dynamicResolution = if (debuggable && intent?.hasExtra("dyn") == true) intent.getBooleanExtra("dyn", true) else !emulator
        RenderConfig.forcedScale = if (debuggable) (intent?.getFloatExtra("dynscale", 0f) ?: 0f).coerceIn(0f, 1f) else 0f
        // A long raid on a slow emulator: `--ef speed 6`. Moments the watch marks play at normal speed, so they can be photographed.
        if (debuggable) speed = (intent?.getFloatExtra("speed", 1f) ?: 1f).coerceIn(1f, MAX_SPEED)
        RenderConfig.baseline = debuggable && intent?.getBooleanExtra("baseline", false) == true
        context.registerComponentCallbacks(memory)
    }

    override fun surfaceCreated(h: SurfaceHolder) {}

    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {
        val scale = RenderConfig.renderScale
        val w = (getWidth() * scale).toInt(); val t = (getHeight() * scale).toInt()
        // The buffer is smaller than the view at a lower scale, and the display stretches it. This is called again with the new size.
        if (scale != 1f && w > 0 && t > 0 && (w != width || t != height)) { h.setFixedSize(w, t); return }
        // The raid runs at 60. A 90 or 120 Hz display would otherwise have the phone draw every step twice, and get hot for it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) h.surface.setFrameRate(FRAME_RATE, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
        lock.withLock {
            bufferW = width; bufferH = height
            wanted = h; news = true
            if (thread == null) { stop = false; thread = Thread({ run() }, "blarkov-game").also { it.start() } }
            changed.signalAll()
        }
    }

    /** The surface must not be drawn to after this returns, so wait until the game thread has let go of it. */
    override fun surfaceDestroyed(h: SurfaceHolder) = lock.withLock {
        wanted = null; news = true
        changed.signalAll()
        while (using) changed.awaitUninterruptibly()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        context.unregisterComponentCallbacks(memory)
        val t = lock.withLock { stop = true; news = true; changed.signalAll(); thread.also { thread = null } }
        // Wait for it to end: the World must only ever be stepped by one thread.
        var interrupted = false
        while (t?.isAlive == true) try { t.join() } catch (_: InterruptedException) { interrupted = true }
        if (interrupted) Thread.currentThread().interrupt()
        sound.close()
    }

    private fun run() {
        var game: Game? = null
        try {
            // Built inside the try: the map's pictures are the biggest allocation of a raid, and an OutOfMemoryError here must not kill the app.
            val g = Game().also { game = it }
            while (true) {
                if (news && !g.follow()) return
                g.frame()
            }
        } catch (e: Throwable) {   // an OutOfMemoryError too: whatever it was, the player gets the kit back and not a dead screen
            Log.e(TAG, "the game thread stopped", e)
            onBroken()
        } finally {
            game?.release()
            lock.withLock { using = false; changed.signalAll() }
        }
    }

    /** What the game thread owns. */
    private inner class Game {
        private val scene = RaidScene(session.world.map)
        private var egl: Egl? = null
        private var renderer: WorldRenderer? = null
        private var drawnW = 0
        private var drawnH = 0
        private var last = 0L
        private var acc = 0f
        private var errors = 0
        private val tour = Tour()
        /** This surface has refused a brand new context too: wait for another one. */
        private var refused = false
        /** The surface holds a finished picture of the raid as it stands. */
        private var shown = false
        // Debug builds: what the game thread did in the last two seconds, for the drills on the test phone (tag BlarkovRaid).
        private var tallyAt = 0L
        private var drawn = 0
        private var stepped = 0

        /** Takes the new surface, or lets go of the old one and waits for the next. False when the view is gone. */
        fun follow(): Boolean {
            val (w, h) = lock.withLock {
                egl?.detach()
                using = false; shown = false
                changed.signalAll()
                while (wanted == null && !stop) {
                    // The context is still current here, on its 1 x 1 buffer, so it can be tidied while the window is gone.
                    if (trim) { trim = false; renderer?.releaseMemory() }
                    changed.awaitUninterruptibly()
                }
                if (stop) return false
                news = false
                bufferW to bufferH
            }
            // Built outside the lock, on the 1 x 1 buffer: it takes long enough for the UI thread to freeze if it had to wait for it.
            val e = egl ?: Egl().also { egl = it }
            if (renderer == null) { drawnW = w; drawnH = h; renderer = WorldRenderer(scene, source, w, h) }
            // The lock is held through this, so the surface cannot go away while it is being attached. If it went meanwhile, news is set again.
            return lock.withLock {
                val surface = wanted?.surface ?: return true
                if (!e.attach(surface)) {
                    if (refused) { Log.e(TAG, "cannot draw to this surface"); wanted = null }
                    else { Log.w(TAG, "the GL context was lost in the background, building a new one"); rebuild() }
                    refused = !refused; news = true
                    return true
                }
                refused = false
                using = true
                // A new window size (split screen, a bigger display) gets new targets; the pictures already loaded stay.
                if (drawnW != bufferW || drawnH != bufferH) { drawnW = bufferW; drawnH = bufferH; renderer?.resize(drawnW, drawnH) }
                last = System.nanoTime(); acc = 0f
                true
            }
        }

        fun frame() {
            val r = renderer ?: return
            val now = System.nanoTime()
            val dt = ((now - last) / 1e9f).coerceAtMost(MAX_FRAME_SEC)
            last = now
            val w = session.world
            val ready = r.ready
            try {
                session.loadFrac = r.loadFrac
                // The raid starts when it can be seen.
                if (ready) tour.before(w, scene, r, dt)
                if (ready && r.ready && !tour.frozen) {
                    acc += if (tour.settling) 0.5f else if (w.time < (session.watch?.slowUntil ?: 0f)) dt else dt * speed
                    while (acc >= STEP_SEC) {
                        scene.beforeStep(w)
                        session.step(STEP_SEC)
                        stepped++
                        scene.afterStep(w, STEP_SEC)
                        sound.consume(w, STEP_SEC)
                        engine.tick()
                        w.fx.clear()
                        acc -= STEP_SEC
                    }
                }
                // Paused, or under the chart, the picture does not change or cannot be seen: the phone rests instead of drawing it.
                if (shown && (session.paused || session.covered)) { rest(); return }
                val i = session.input
                val aiming = i.aimX != 0f || i.aimY != 0f || w.player.triggerHeld
                scene.frame(w, aiming, acc / STEP_SEC, if (tour.settling) 0.5f else dt)
                r.draw(w, aiming, dt)
                drawn++
                errors = 0
            } catch (e: Exception) {
                // Log and keep going: one bad frame must not kill the raid. A long run of them is something else.
                Log.e(TAG, "frame error", e)
                if (++errors > MAX_ERRORS) throw e
            }
            val status = egl?.swap() ?: return
            r.frameDone()
            tally(now, w.time)
            if (status == EGL14.EGL_SUCCESS) { shown = ready; return }
            Log.w(TAG, "swap failed: 0x${status.toString(16)}")
            if (status == EGL14.EGL_CONTEXT_LOST) { rebuild(); news = true }
        }

        /** One step's wait, cut short when the surface goes away. */
        private fun rest() { tally(System.nanoTime(), session.world.time); lock.withLock { if (!news) changed.awaitNanos(STEP_NANOS) } }

        private fun tally(now: Long, time: Float) {
            if (!debuggable || now - tallyAt < TALLY_NANOS) return
            tallyAt = now
            Log.i(BLARKOV_RAID, "tick time=${"%.1f".format(time)} drawn=$drawn steps=$stepped paused=${session.paused} covered=${session.covered}")
            drawn = 0; stepped = 0
        }

        private fun rebuild() { renderer?.close(); renderer = null; egl?.release(); egl = null }

        fun release() = rebuild()
    }

    /** Test build only: jumps and walks asked for in files/cmd, "n x y aimdeg mood power bots walkx walky". */
    private inner class Tour {
        var frozen = false; var settling = false
        private var last = ""; private var name = ""; private var left = 0
        private var path: List<Pair<Float, Float>> = emptyList(); private var at = 0
        private var walkFrames = 0; private var holeFrames = 0; private var maxHoles = 0; private var worst = 0f; private var stuck = 0; private var ox = 0f; private var oy = 0f
        private val file = java.io.File(context.filesDir, "cmd")
        private fun say(s: String) { Log.i("BlarkovTour", s) }
        fun before(w: com.blarkov.game.core.World, scene: RaidScene, r: WorldRenderer, dt: Float) {
            w.time = 200f; w.extractTimer = 0f
            val c = try { file.readText().trim() } catch (e: java.io.IOException) { "" }
            if (c.isNotEmpty() && c != last) {
                last = c
                val p = c.split(" ")
                name = p[0]
                val m = com.blarkov.game.core.Mood.byId(p[4])!!
                val power = p[5] == "1"
                w.powerOn = power
                w.mood = m; scene.lampState = null
                if (p[6] == "0") w.actors.removeAll { !it.isPlayer }
                if (',' in p[6]) { val b = w.actors.first { !it.isPlayer && it.alive }; w.actors.removeAll { !it.isPlayer && it !== b }; val q2 = p[6].split(","); b.x = q2[0].toFloat(); b.y = q2[1].toFloat() }
                val q = p[1].toFloat() to p[2].toFloat()
                val f = if (w.map.circleFree(q.first, q.second, w.player.radius)) q else w.map.nearestWalkable(q.first, q.second)
                w.player.x = f.first; w.player.y = f.second; w.player.aim = Math.toRadians(p[3].toDouble()).toFloat()
                for (d in w.map.doors.values) if (p[6] == "2" && kotlin.math.hypot(d.x + 0.5f - f.first, d.y + 0.5f - f.second) < 6f) { d.open = true; d.locked = false }
                scene.camera = com.blarkov.game.render.Camera()
                path = emptyList()
                if (p.size > 8) { path = w.map.findPath(f.first.toInt(), f.second.toInt(), p[7].toFloat().toInt(), p[8].toFloat().toInt(), true, 9000); at = 0; walkFrames = 0; holeFrames = 0; maxHoles = 0; worst = 0f; stuck = 0; say("PATH $name ${path.size}") }
                frozen = false; settling = true; left = 6
                r.reloadView()
                return
            }
            if (settling) {
                if (--left > 0) return
                settling = false; r.chunks.burst = com.blarkov.game.render.MapChunks.BURST_PICTURES
                say("AT $name ${w.player.x} ${w.player.y} area=${w.map.areaAt(w.player.x, w.player.y)}")
                if (path.isEmpty()) frozen = true
                return
            }
            if (path.isEmpty()) return
            val pl = w.player
            pl.stamina = pl.staminaMax
            while (at < path.size && kotlin.math.hypot(path[at].first - pl.x, path[at].second - pl.y) < 0.45f) at++
            for (d in w.map.doors.values) if (kotlin.math.hypot(d.x + 0.5f - pl.x, d.y + 0.5f - pl.y) < 1.6f && !d.locked) d.open = true
            walkFrames++
            val h = r.chunks.missingInView(); if (h > 0) { holeFrames++; if (h > maxHoles) maxHoles = h; say("HOLE $name $h at ${pl.x} ${pl.y}") }
            worst = maxOf(worst, dt)
            if (kotlin.math.hypot(pl.x - ox, pl.y - oy) < 0.05f) stuck++ else stuck = 0
            ox = pl.x; oy = pl.y
            if (stuck > 25 && at < path.size) { say("STUCK $name ${pl.x} ${pl.y} next ${path[at]}"); pl.x = path[at].first; pl.y = path[at].second; stuck = 0 }
            if (walkFrames % 10 == 0) say("WALK $name ${pl.x} ${pl.y} ${r.chunks.status} mb=${r.chunks.textureMB}")
            if (at >= path.size) {
                session.input.moveX = 0f; session.input.moveY = 0f; path = emptyList(); frozen = true
                say("DONE $name frames=$walkFrames holes=$holeFrames max=$maxHoles mb=${r.chunks.textureMB}")
                return
            }
            val dx = path[at].first - pl.x; val dy = path[at].second - pl.y; val d = kotlin.math.hypot(dx, dy)
            session.input.moveX = dx / d; session.input.moveY = dy / d
        }
    }

    private companion object {
        const val TAG = "RaidView"
        const val BLARKOV_RAID = "BlarkovRaid"
        const val TALLY_NANOS = 2_000_000_000L
        const val STEP_SEC = 1f / 60f
        const val STEP_NANOS = 1_000_000_000L / 60
        const val FRAME_RATE = 60f
        const val MAX_FRAME_SEC = 0.1f
        const val MAX_ERRORS = 30
        const val MAX_SPEED = 20f
    }
}
