package com.blarkov.game.raid

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.util.concurrent.atomic.AtomicBoolean
import com.blarkov.game.core.Actor
import com.blarkov.game.core.ContainerKind
import com.blarkov.game.core.ExtractKind
import com.blarkov.game.core.Faction
import com.blarkov.game.core.Fx
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Tile
import com.blarkov.game.core.World
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * SurfaceView that runs the game thread: fixed 60 Hz simulation steps, then a
 * Canvas render. The World is touched only from this thread.
 */
@SuppressLint("ViewConstructor")
class RaidView(context: Context, private val session: RaidSession) : SurfaceView(context), SurfaceHolder.Callback {
    private var thread: Thread? = null
    /** Per-worker stop flag, so a new surface can never revive an old worker. */
    private var stop: AtomicBoolean? = null
    private val sound = SoundFx(context)

    init { holder.addCallback(this) }

    override fun surfaceCreated(h: SurfaceHolder) {
        val s = AtomicBoolean(false)
        stop = s
        thread = Thread({ loop(s) }, "blarkov-game").also { it.start() }
    }

    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(h: SurfaceHolder) {
        stop?.set(true)
        // Wait for the worker to exit: the World must only ever be stepped by one thread,
        // and the surface must not be drawn after this returns.
        var interrupted = false
        while (thread?.isAlive == true) try { thread?.join() } catch (_: InterruptedException) { interrupted = true }
        if (interrupted) Thread.currentThread().interrupt()
        thread = null; stop = null
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); sound.release() }

    private fun loop(stop: AtomicBoolean) {
        val renderer = WorldRenderer(session.world.map)
        val dt = 1f / 60f
        var last = System.nanoTime()
        var acc = 0f
        while (!stop.get()) {
            val now = System.nanoTime()
            acc += ((now - last) / 1e9f).coerceAtMost(0.1f)
            last = now
            try {
                while (acc >= dt) {
                    session.step(dt)
                    val w = session.world
                    renderer.consume(w, dt)
                    sound.consume(w)
                    w.fx.clear()
                    acc -= dt
                }
                val c = holder.lockHardwareCanvas() ?: continue
                try { renderer.draw(c, session.world) } finally { holder.unlockCanvasAndPost(c) }
            } catch (e: Exception) {
                // Log and keep going: one bad frame must not kill the raid.
                Log.e("RaidView", "frame error", e)
            }
        }
    }
}

/** Draws the world. Lives on the game thread. */
class WorldRenderer(private val map: GameMap) {
    private val px = 16 // pixels per tile in the cached map bitmaps
    private val ground: Bitmap = Bitmap.createBitmap(map.w * px, map.h * px, Bitmap.Config.ARGB_8888)
    private val canopy: Bitmap = Bitmap.createBitmap(map.w * px, map.h * px, Bitmap.Config.ARGB_8888)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER }
    private val fog = Path()
    private val src = Rect()
    private val dst = RectF()

    private class Line(val x0: Float, val y0: Float, val x1: Float, val y1: Float, var life: Float)
    private class Spot(val x: Float, val y: Float, var life: Float, val size: Float, val color: Int)
    private val tracers = ArrayList<Line>()
    private val flashes = ArrayList<Spot>()
    private val decals = ArrayList<Spot>()
    private val particles = ArrayList<Spot>()
    private var shake = 0f
    private var hurt = 0f
    private var hurtAngle = 0f
    private var hitMarker = 0f
    private var hitKill = false
    private var hitArmor = false
    private var camX = 0f
    private var camY = 0f
    private val rng = Random(3)

    init { bakeMap() }

    fun consume(w: World, dt: Float) {
        for (f in w.fx) when (f) {
            is Fx.Tracer -> tracers += Line(f.x0, f.y0, f.x1, f.y1, 0.05f)
            is Fx.Shot -> { flashes += Spot(f.x, f.y, 0.05f, 0.55f, Color.rgb(255, 220, 120)); if (f.byPlayer) shake = min(0.35f, shake + f.loud / 120f) }
            is Fx.Impact -> repeat(3) { particles += Spot(f.x + rng.nextFloat() * 0.2f, f.y + rng.nextFloat() * 0.2f, 0.25f, 0.08f, Color.rgb(200, 190, 160)) }
            is Fx.Blood -> {
                if (decals.size > 400) decals.removeAt(0)
                decals += Spot(f.x + cos(f.angle) * 0.5f, f.y + sin(f.angle) * 0.5f, 999f, 0.25f + rng.nextFloat() * 0.25f, Color.argb(200, 110, 10, 10))
                repeat(5) { particles += Spot(f.x + (rng.nextFloat() - 0.3f) * cos(f.angle), f.y + (rng.nextFloat() - 0.3f) * sin(f.angle), 0.3f, 0.09f, Color.rgb(170, 20, 20)) }
            }
            is Fx.HitMarker -> { hitMarker = 0.25f; hitKill = f.kill; hitArmor = f.armor }
            is Fx.PlayerHurt -> { hurt = min(1f, hurt + 0.35f + f.amount / 60f); hurtAngle = f.fromAngle; shake = min(0.5f, shake + 0.2f) }
            else -> {}
        }
        tracers.removeAll { it.life -= dt; it.life <= 0f }
        flashes.removeAll { it.life -= dt; it.life <= 0f }
        particles.removeAll { it.life -= dt; it.life <= 0f }
        shake = (shake - dt * 1.5f).coerceAtLeast(0f)
        hurt = (hurt - dt * 0.8f).coerceAtLeast(0f)
        hitMarker = (hitMarker - dt).coerceAtLeast(0f)
    }

    fun draw(c: Canvas, w: World) {
        val pl = w.player
        val vw = c.width.toFloat(); val vh = c.height.toFloat()
        val ts = vh / 17f // tile size on screen
        // Camera leads toward the aim direction.
        val tx = pl.x + cos(pl.aim) * 2.5f; val ty = pl.y + sin(pl.aim) * 2.5f
        camX += (tx - camX) * 0.12f; camY += (ty - camY) * 0.12f
        val sx = camX + (rng.nextFloat() - 0.5f) * shake; val sy = camY + (rng.nextFloat() - 0.5f) * shake
        val ox = vw / 2f - sx * ts; val oy = vh / 2f - sy * ts
        fun X(x: Float) = ox + x * ts
        fun Y(y: Float) = oy + y * ts

        c.drawColor(Color.BLACK)
        // Ground layer, cropped to the screen.
        val x0 = ((-ox) / ts).toInt().coerceIn(0, map.w); val y0 = ((-oy) / ts).toInt().coerceIn(0, map.h)
        val x1 = ((vw - ox) / ts + 1).toInt().coerceIn(0, map.w); val y1 = ((vh - oy) / ts + 1).toInt().coerceIn(0, map.h)
        src.set(x0 * px, y0 * px, x1 * px, y1 * px)
        dst.set(X(x0.toFloat()), Y(y0.toFloat()), X(x1.toFloat()), Y(y1.toFloat()))
        p.reset(); p.isFilterBitmap = false
        c.drawBitmap(ground, src, dst, p)
        p.isAntiAlias = true

        // Doors (dynamic).
        for (d in map.doors.values) {
            if (d.x < x0 - 1 || d.x > x1 || d.y < y0 - 1 || d.y > y1) continue
            p.color = when { d.open -> Color.argb(90, 120, 90, 60); d.locked -> Color.rgb(150, 60, 40); else -> Color.rgb(120, 85, 50) }
            if (d.open) c.drawRect(X(d.x.toFloat()), Y(d.y.toFloat()), X(d.x + 0.25f), Y(d.y + 1f), p)
            else c.drawRect(X(d.x + 0.05f), Y(d.y + 0.05f), X(d.x + 0.95f), Y(d.y + 0.95f), p)
        }
        // Extract zones.
        for (e in map.extracts) {
            val open = w.extractOpen(e)
            val maybe = w.extractActive[e.id] == true && (e.kind == ExtractKind.PAID || e.kind == ExtractKind.POWER)
            p.color = when { open -> Color.argb(70, 60, 220, 90); maybe -> Color.argb(60, 230, 190, 40); else -> Color.argb(50, 200, 40, 40) }
            c.drawRect(X(e.x), Y(e.y), X(e.x + e.w), Y(e.y + e.h), p)
            text.textSize = ts * 0.45f; text.color = Color.argb(220, 230, 230, 210)
            c.drawText(e.name, X(e.cx), Y(e.y) - ts * 0.15f, text)
        }
        // Power switch.
        p.color = if (w.powerOn) Color.rgb(90, 220, 90) else Color.rgb(240, 200, 40)
        c.drawRect(X(map.powerSwitch.first - 0.25f), Y(map.powerSwitch.second - 0.3f), X(map.powerSwitch.first + 0.25f), Y(map.powerSwitch.second + 0.3f), p)

        // Blood decals.
        for (d in decals) { p.color = d.color; c.drawCircle(X(d.x), Y(d.y), d.size * ts, p) }
        // Loot boxes.
        for (b in w.boxes) {
            p.color = boxColor(b.kind, b.fullySearched && b.grid.isEmpty())
            val s = if (b.kind == ContainerKind.GROUND) 0.25f else 0.38f
            c.drawRect(X(b.x - s), Y(b.y - s * 0.7f), X(b.x + s), Y(b.y + s * 0.7f), p)
            if (!b.fullySearched && b.kind != ContainerKind.GROUND) { p.color = Color.argb(160, 255, 230, 140); c.drawCircle(X(b.x + s), Y(b.y - s * 0.7f), ts * 0.07f, p) }
        }
        // Bodies.
        for (a in w.actors) if (!a.alive) drawBody(c, a, ts, ::X, ::Y)
        // Living bots the player can see.
        for (a in w.actors) {
            if (!a.alive || a.isPlayer) continue
            if (kotlin.math.abs(a.x - pl.x) > 30 || kotlin.math.abs(a.y - pl.y) > 20) continue
            if (!map.hasLos(pl.x, pl.y, a.x, a.y)) continue
            drawActor(c, a, ts, ::X, ::Y)
        }
        // Canopy (trees, bushes) hides things beneath it.
        p.reset(); p.isFilterBitmap = false; p.alpha = 235
        c.drawBitmap(canopy, src, dst, p)
        p.reset(); p.isAntiAlias = true

        // Player, spread cone, reticle.
        drawActor(c, pl, ts, ::X, ::Y)
        if (pl.alive) {
            val spread = Math.toRadians(w.spreadDeg(pl).toDouble()).toFloat()
            p.color = Color.argb(60, 255, 255, 255); p.strokeWidth = ts * 0.04f
            for (s in listOf(-spread, spread)) c.drawLine(X(pl.x + cos(pl.aim + s) * 0.6f), Y(pl.y + sin(pl.aim + s) * 0.6f), X(pl.x + cos(pl.aim + s) * 7f), Y(pl.y + sin(pl.aim + s) * 7f), p)
        }
        // Tracers, flashes, particles.
        p.strokeWidth = ts * 0.06f
        for (t in tracers) { p.color = Color.argb((255 * t.life / 0.05f).toInt().coerceIn(0, 255), 255, 230, 150); c.drawLine(X(t.x0), Y(t.y0), X(t.x1), Y(t.y1), p) }
        for (f in flashes) { p.color = f.color; c.drawCircle(X(f.x), Y(f.y), f.size * ts * (f.life / 0.05f), p) }
        for (q in particles) { p.color = q.color; c.drawCircle(X(q.x), Y(q.y), q.size * ts, p) }

        // Fog of war: darken everything the player can't see.
        buildFog(pl, ::X, ::Y)
        c.save()
        c.clipOutPath(fog)
        c.drawColor(Color.argb(175, 0, 0, 0))
        c.restore()

        // Reticle + hit marker.
        val rx = X(pl.x + cos(pl.aim) * 5f); val ry = Y(pl.y + sin(pl.aim) * 5f)
        p.style = Paint.Style.STROKE; p.strokeWidth = ts * 0.05f; p.color = Color.argb(150, 255, 255, 255)
        c.drawCircle(rx, ry, ts * 0.25f, p)
        if (hitMarker > 0f) {
            val k = ts * (if (hitKill) 0.5f else 0.35f)
            p.color = when { hitKill -> Color.rgb(255, 60, 60); hitArmor -> Color.rgb(150, 190, 255); else -> Color.WHITE }
            p.strokeWidth = ts * 0.08f
            c.drawLine(rx - k, ry - k, rx - k / 3, ry - k / 3, p); c.drawLine(rx + k, ry + k, rx + k / 3, ry + k / 3, p)
            c.drawLine(rx + k, ry - k, rx + k / 3, ry - k / 3, p); c.drawLine(rx - k, ry + k, rx - k / 3, ry + k / 3, p)
        }
        p.style = Paint.Style.FILL

        // Damage feedback: red edge plus a wedge toward the shooter.
        val lowHp = pl.health.total / pl.health.maxTotal
        val pulse = if (lowHp < 0.4f) (0.25f + 0.15f * sin(w.time * 6f)) else 0f
        val red = (hurt * 0.45f + pulse).coerceIn(0f, 0.7f)
        if (red > 0.01f) {
            p.color = Color.argb((red * 255).toInt(), 160, 0, 0)
            val bw = vw * 0.06f
            c.drawRect(0f, 0f, vw, bw, p); c.drawRect(0f, vh - bw, vw, vh, p); c.drawRect(0f, 0f, bw, vh, p); c.drawRect(vw - bw, 0f, vw, vh, p)
        }
        if (hurt > 0.05f) {
            val cx = X(pl.x); val cy = Y(pl.y)
            p.color = Color.argb((hurt * 220).toInt().coerceIn(0, 255), 230, 30, 30)
            p.style = Paint.Style.STROKE; p.strokeWidth = ts * 0.15f
            val deg = Math.toDegrees(hurtAngle.toDouble()).toFloat()
            c.drawArc(cx - ts * 1.6f, cy - ts * 1.6f, cx + ts * 1.6f, cy + ts * 1.6f, deg - 25f, 50f, false, p)
            p.style = Paint.Style.FILL
        }
    }

    private fun buildFog(pl: Actor, X: (Float) -> Float, Y: (Float) -> Float) {
        fog.reset()
        val rays = 240
        val range = 32f
        for (i in 0..rays) {
            val a = i * 2f * PI.toFloat() / rays
            val ex = pl.x + cos(a) * range; val ey = pl.y + sin(a) * range
            val t = map.raycast(pl.x, pl.y, ex, ey, map::stopsSight) ?: 1f
            // Push slightly into the wall so its face is lit.
            val d = (t * range + 0.5f).coerceAtMost(range)
            val hx = X(pl.x + cos(a) * d); val hy = Y(pl.y + sin(a) * d)
            if (i == 0) fog.moveTo(hx, hy) else fog.lineTo(hx, hy)
        }
        fog.close()
    }

    private fun drawActor(c: Canvas, a: Actor, ts: Float, X: (Float) -> Float, Y: (Float) -> Float) {
        val cx = X(a.x); val cy = Y(a.y); val r = a.radius * ts * (if (a.crouch) 0.9f else 1f)
        // Gun barrel.
        val wep = a.weapon
        val len = when (wep?.def?.w ?: 0) { 0 -> 0f; 1, 2 -> 0.45f; 3 -> 0.65f; 4 -> 0.8f; else -> 0.95f }
        if (len > 0f) {
            p.color = Color.rgb(25, 25, 25); p.strokeWidth = ts * 0.12f
            c.drawLine(cx, cy, cx + cos(a.aim) * len * ts, cy + sin(a.aim) * len * ts, p)
        }
        p.color = when (a.faction) { Faction.PLAYER -> Color.rgb(196, 178, 120); Faction.SCAV -> Color.rgb(120, 110, 70); Faction.PMC -> Color.rgb(70, 80, 95) }
        c.drawCircle(cx, cy, r, p)
        if (a.equipment[Slot.ARMOR] != null) { p.color = Color.argb(140, 40, 45, 40); c.drawCircle(cx, cy, r * 0.75f, p) }
        p.color = if (a.equipment[Slot.HELMET] != null) Color.rgb(60, 70, 55) else Color.rgb(205, 170, 140)
        c.drawCircle(cx + cos(a.aim) * r * 0.15f, cy + sin(a.aim) * r * 0.15f, r * 0.5f, p)
        if (a.isPlayer) { p.style = Paint.Style.STROKE; p.strokeWidth = ts * 0.04f; p.color = Color.rgb(240, 230, 170); c.drawCircle(cx, cy, r + ts * 0.04f, p); p.style = Paint.Style.FILL }
        else if (a.faction == Faction.PMC) { p.style = Paint.Style.STROKE; p.strokeWidth = ts * 0.04f; p.color = Color.rgb(220, 60, 60); c.drawCircle(cx, cy, r + ts * 0.04f, p); p.style = Paint.Style.FILL }
    }

    private fun drawBody(c: Canvas, a: Actor, ts: Float, X: (Float) -> Float, Y: (Float) -> Float) {
        val cx = X(a.x); val cy = Y(a.y)
        p.color = Color.argb(200, 90, 10, 10); c.drawCircle(cx, cy, ts * 0.55f, p)
        p.color = when (a.faction) { Faction.SCAV -> Color.rgb(85, 78, 50); Faction.PMC -> Color.rgb(50, 56, 66); Faction.PLAYER -> Color.rgb(150, 136, 90) }
        c.save(); c.rotate(Math.toDegrees(a.aim.toDouble()).toFloat(), cx, cy)
        c.drawOval(cx - ts * 0.45f, cy - ts * 0.22f, cx + ts * 0.45f, cy + ts * 0.22f, p)
        c.restore()
    }

    private fun boxColor(k: ContainerKind, empty: Boolean): Int {
        if (empty) return Color.argb(120, 60, 55, 45)
        return when (k) {
            ContainerKind.SAFE -> Color.rgb(90, 90, 100)
            ContainerKind.WEAPON_BOX -> Color.rgb(70, 90, 60)
            ContainerKind.MED_CASE -> Color.rgb(200, 200, 200)
            ContainerKind.PC -> Color.rgb(50, 55, 65)
            ContainerKind.FILE_CABINET -> Color.rgb(110, 115, 105)
            ContainerKind.TOOLBOX -> Color.rgb(170, 50, 40)
            ContainerKind.JACKET -> Color.rgb(80, 70, 50)
            ContainerKind.DUFFLE -> Color.rgb(60, 70, 55)
            ContainerKind.CRATE -> Color.rgb(140, 105, 60)
            ContainerKind.LOOSE -> Color.rgb(190, 170, 110)
            ContainerKind.GROUND -> Color.rgb(160, 150, 120)
        }
    }

    /** Pre-draws the static map once into two bitmaps: ground and canopy. */
    private fun bakeMap() {
        val g = Canvas(ground)
        val k = Canvas(canopy)
        val bp = Paint()
        val r = Random(11)
        fun jitter(col: Int, amt: Int): Int {
            val d = r.nextInt(amt * 2 + 1) - amt
            return Color.rgb((Color.red(col) + d).coerceIn(0, 255), (Color.green(col) + d).coerceIn(0, 255), (Color.blue(col) + d).coerceIn(0, 255))
        }
        for (y in 0 until map.h) for (x in 0 until map.w) {
            val t = map[x, y]
            val base = when (t) {
                Tile.GRASS, Tile.TREE, Tile.BUSH -> Color.rgb(74, 88, 50)
                Tile.DIRT -> Color.rgb(104, 88, 62)
                Tile.ROAD -> Color.rgb(58, 58, 60)
                Tile.GRAVEL -> Color.rgb(106, 100, 90)
                Tile.CONCRETE, Tile.CRATE, Tile.DOOR -> Color.rgb(112, 112, 104)
                Tile.WOOD_FLOOR -> Color.rgb(108, 80, 54)
                Tile.BRIDGE -> Color.rgb(92, 74, 52)
                Tile.WATER -> Color.rgb(40, 72, 88)
                Tile.WINDOW -> Color.rgb(150, 190, 210)
                Tile.FENCE -> Color.rgb(74, 88, 50)
                Tile.WALL -> Color.rgb(46, 46, 48)
                Tile.WALL_WOOD -> Color.rgb(70, 50, 34)
                Tile.CONTAINER -> listOf(Color.rgb(120, 50, 40), Color.rgb(40, 80, 110), Color.rgb(60, 100, 60))[(x / 5 + y) % 3]
            }
            // Fine noise for texture.
            for (yy in 0 until px step 4) for (xx in 0 until px step 4) {
                bp.color = jitter(base, if (t == Tile.WALL || t == Tile.WATER) 4 else 9)
                g.drawRect((x * px + xx).toFloat(), (y * px + yy).toFloat(), (x * px + xx + 4).toFloat(), (y * px + yy + 4).toFloat(), bp)
            }
            when (t) {
                Tile.ROAD -> if (y == 13 && x % 4 < 2) { bp.color = Color.rgb(200, 190, 120); g.drawRect((x * px).toFloat(), (y * px + px - 2).toFloat(), ((x + 1) * px).toFloat(), (y * px + px + 1).toFloat(), bp) }
                Tile.GRAVEL -> if (y == 67) { bp.color = Color.rgb(70, 50, 35); g.drawRect((x * px + 6).toFloat(), (y * px - 8).toFloat(), (x * px + 10).toFloat(), (y * px + px + 8).toFloat(), bp) }
                Tile.BRIDGE, Tile.WOOD_FLOOR -> { bp.color = Color.argb(60, 0, 0, 0); g.drawRect((x * px).toFloat(), (y * px + px - 2).toFloat(), ((x + 1) * px).toFloat(), ((y + 1) * px).toFloat(), bp) }
                Tile.WALL -> { bp.color = Color.rgb(78, 78, 80); g.drawRect((x * px).toFloat(), (y * px).toFloat(), ((x + 1) * px).toFloat(), (y * px + 3).toFloat(), bp) }
                Tile.CRATE -> { bp.color = Color.rgb(130, 98, 58); g.drawRect((x * px + 1).toFloat(), (y * px + 1).toFloat(), ((x + 1) * px - 1).toFloat(), ((y + 1) * px - 1).toFloat(), bp); bp.color = Color.rgb(90, 66, 40); g.drawLine((x * px + 1).toFloat(), (y * px + 1).toFloat(), ((x + 1) * px - 1).toFloat(), ((y + 1) * px - 1).toFloat(), bp) }
                Tile.FENCE -> { bp.color = Color.rgb(150, 150, 150); for (i in 0 until px step 4) { g.drawLine((x * px + i).toFloat(), (y * px).toFloat(), (x * px + i + 4).toFloat(), ((y + 1) * px).toFloat(), bp) } }
                Tile.WATER -> if (r.nextFloat() < 0.3f) { bp.color = Color.rgb(70, 110, 125); g.drawRect((x * px + 3).toFloat(), (y * px + 6).toFloat(), (x * px + 10).toFloat(), (y * px + 7).toFloat(), bp) }
                Tile.CONTAINER -> { bp.color = Color.argb(70, 0, 0, 0); for (i in 2 until px step 4) g.drawRect((x * px + i).toFloat(), (y * px).toFloat(), (x * px + i + 1).toFloat(), ((y + 1) * px).toFloat(), bp) }
                Tile.TREE -> {
                    bp.color = Color.rgb(60, 45, 30); g.drawCircle(x * px + px / 2f, y * px + px / 2f, px * 0.22f, bp)
                    bp.isAntiAlias = true
                    bp.color = Color.rgb(36 + r.nextInt(12), 58 + r.nextInt(14), 32); k.drawCircle(x * px + px / 2f, y * px + px / 2f, px * 0.85f, bp)
                    bp.color = Color.argb(80, 90, 120, 60); k.drawCircle(x * px + px * 0.4f, y * px + px * 0.4f, px * 0.45f, bp)
                    bp.isAntiAlias = false
                }
                Tile.BUSH -> {
                    bp.isAntiAlias = true
                    bp.color = Color.argb(230, 52 + r.nextInt(12), 76 + r.nextInt(14), 38); k.drawCircle(x * px + px / 2f, y * px + px / 2f, px * 0.62f, bp)
                    bp.isAntiAlias = false
                }
                else -> {}
            }
        }
    }
}
