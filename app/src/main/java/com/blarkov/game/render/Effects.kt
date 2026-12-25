package com.blarkov.game.render

import com.blarkov.game.core.Caliber
import com.blarkov.game.core.Catalog
import com.blarkov.game.core.Fx
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Gait
import com.blarkov.game.core.Surface
import com.blarkov.game.core.Tuning
import com.blarkov.game.core.Weather
import com.blarkov.game.core.World
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** A fixed number of things with [fields] floats each. A full pool replaces its oldest. No allocation after construction. */
class Pool(val capacity: Int, private val fields: Int) {
    val data = FloatArray(capacity * fields)
    private var next = 0
    var used = 0
        private set

    /** Index in [data] of a free or the oldest entry, cleared. */
    fun take(): Int {
        val i = next * fields
        next = (next + 1) % capacity
        used = maxOf(used, if (next == 0) capacity else next)
        data.fill(0f, i, i + fields)
        return i
    }

    inline fun each(f: (Int) -> Unit) { for (n in 0 until used) f(at(n)) }
    fun at(n: Int) = n * fields
}

/**
 * Everything short-lived: smoke, dust, sparks, chips, spent cases, tracers, flashes, and the marks they leave.
 * Fed by simulation events, holds no GL objects, so it survives a lost context.
 */
class Effects(private val grid: RayGrid, private val surfaceAt: (Float, Float) -> Surface = { _, _ -> Surface.CONCRETE }) {
    /** life, total, x, y, z, vx, vy, vz, size, growth, r, g, b, opacity, kind, seed */
    val particles = Pool(420, 16)
    /** life, x0, y0, x1, y1, short (1: a pellet, drawn as a short streak that runs along the line) */
    val tracers = Pool(48, 6)
    /** life, x, y, angle, strength, seed, length scale, width scale (see [FlashLook]), shooter id or -1 */
    val flashes = Pool(10, 9)
    /** kind, x, y, angle, half length, half width, r, g, b, seed, strength, age */
    val marks = Pool(360, 12)
    /** delay, x, y, z, vx, vy, vz, angle, spin, kind (0 brass, 1 shell), age */
    val cases = Pool(140, 11)
    /** life, x, y, angle, strength: a bullet that went past, drawn as a streak where it went by. */
    val streaks = Pool(10, 5)
    var hitMarker = 0f; private set
    var hitKill = false; private set
    var hitArmor = false; private set
    var hitHead = false; private set
    var hurt = 0f; private set
    var hurtAngle = 0f; private set
    private val rng = Random(3)
    private var clock = 0f
    private val missGate = Gate(8, NEAR_MISS_GAP_SEC)

    private fun r(a: Float, b: Float) = a + rng.nextFloat() * (b - a)

    fun consume(w: World, actors: ActorViews, camera: Camera, dt: Float) {
        for (i in 0 until w.fx.size) when (val f = w.fx[i]) {
            is Fx.Shot -> shot(f, w, actors, camera)
            is Fx.Tracer -> tracer(f, actors)
            is Fx.Impact -> impact(f)
            is Fx.Blood -> blood(f)
            is Fx.Eject -> eject(f, actors)
            is Fx.Footstep -> {
                val v = actors.byId(f.actorId)
                v?.footstep(f.leftFoot)
                // What cannot be seen leaves no dust, ripples or prints: they would draw the player a map of where everyone walks.
                if (v != null && (f.actorId == w.player.id || v.seen > 0.5f)) step(f, w)
            }
            is Fx.BodyFall -> { if (f.surface == Surface.SHALLOW_WATER) splash(f.x, f.y, 1.0f) else dust(f.x, f.y, f.surface, 9, 0.9f); if (f.actorId == w.player.id) camera.addTrauma(0.6f) }
            is Fx.DoorEvent -> dust(f.x + 0.5f, f.y + 0.5f, Surface.TIMBER, 3, 0.4f)
            is Fx.HitMarker -> { hitMarker = if (f.kill) KILL_SEC else HIT_SEC; hitKill = f.kill; hitArmor = f.armor; hitHead = f.head }
            is Fx.PlayerHurt -> { hurt = minOf(1f, hurt + 0.35f + f.amount / 60f); hurtAngle = f.fromAngle; camera.addTrauma(0.3f + f.amount / 120f) }
            is Fx.NearMiss -> nearMiss(f, camera)
            is Fx.Bell -> actors.byId(f.actorId)?.ring(BELL_SEC)
            else -> {}
        }
        followMuzzles(actors)
        if (w.mood.weather == Weather.RAIN) drips(camera, dt)
        if (w.mood.weather == Weather.HAZE || w.mood.weather == Weather.DUSK) motes(camera, dt, w.mood.weather == Weather.DUSK)
        step(dt)
    }

    /** Where rain collects on a roof edge and falls: x, y of the ground just outside, four floats a point. */
    private var eaves = FloatArray(0)

    fun setEaves(map: GameMap) {
        val out = ArrayList<Float>()
        for (r in map.roofs) {
            for (i in 0 until r.w) { out += r.x + i + 0.5f; out += r.y - EAVE_OUT; out += r.x + i + 0.5f; out += r.y + r.h + EAVE_OUT }
            for (j in 0 until r.h) { out += r.x - EAVE_OUT; out += r.y + j + 0.5f; out += r.x + r.w + EAVE_OUT; out += r.y + j + 0.5f }
        }
        eaves = FloatArray(out.size) { out[it] }
    }

    /** Each frame picks a few eaves at random; those near the camera drip. Always the same cost however many roofs there are. */
    private fun drips(camera: Camera, dt: Float) {
        val n = eaves.size / 2
        if (n == 0) return
        val tries = dt * DRIP_TRIES_PER_SEC + dripCarry
        dripCarry = tries - tries.toInt()
        repeat(tries.toInt()) {
            val k = rng.nextInt(n) * 2
            val x = eaves[k]; val y = eaves[k + 1]
            if (hypotF(x - camera.x, y - camera.y) < DRIP_RANGE) {
                put(RIPPLE, x, y, 0f, 0f, 0f, 0f, r(0.35f, 0.6f), r(0.1f, 0.3f), 0f, 0.62f, 0.68f, 0.7f, 0.45f)
                repeat(2) { val a = r(0f, 6.28f); val v = r(0.3f, 0.9f); puff(x, y, 0.05f, cos(a) * v, sin(a) * v, 0.1f, r(0.15f, 0.3f), r(0.018f, 0.032f), 0.3f, 0.62f, 0.68f, 0.7f, 0.5f) }
            }
        }
    }
    private var dripCarry = 0f
    private var moteCarry = 0f

    /** Pollen and dust lit by the low sun, drifting downwind. A few at a time, each fading as it goes. */
    private fun motes(camera: Camera, dt: Float, warm: Boolean) {
        val n = dt * MOTES_PER_SEC + moteCarry
        moteCarry = n - n.toInt()
        repeat(n.toInt()) {
            val a = r(0f, 6.28f); val d = r(0f, MOTE_RANGE)
            val v = r(0.15f, 0.45f)
            put(GLOW, camera.x + cos(a) * d, camera.y + sin(a) * d * 0.6f, 1.2f, Wind.DIR_X * v + r(-0.08f, 0.08f), Wind.DIR_Y * v + r(-0.08f, 0.08f), 0f,
                r(4f, 8f), r(0.07f, 0.15f), 0f, 1f, if (warm) 0.72f else 0.88f, if (warm) 0.45f else 0.66f, r(0.3f, 0.55f))
        }
    }

    /** A body or a heavy foot in the river: a ring that opens, a second behind it, and spray. */
    private fun splash(x: Float, y: Float, strength: Float) {
        ripple(x, y, 0.55f * strength + 0.25f)
        put(RIPPLE, x, y, 0f, 0f, 0f, 0f, 0.95f, 0.9f * strength + 0.3f, 0f, 0.6f, 0.66f, 0.68f, 0.3f)
        repeat((6 * strength).toInt() + 2) {
            val a = r(0f, 6.28f); val v = r(0.6f, 2.4f) * strength
            puff(x, y, 0.2f, cos(a) * v, sin(a) * v, 0.1f, r(0.25f, 0.55f), r(0.03f, 0.07f), 0.5f, 0.7f, 0.76f, 0.78f, 0.55f)
        }
    }

    private fun shot(f: Fx.Shot, w: World, actors: ActorViews, camera: Camera) {
        val v = actors.byId(f.shooterId)
        v?.fired()
        val x = v?.muzzleX ?: f.x; val y = v?.muzzleY ?: f.y
        val strength = (f.loud / 45f).coerceIn(0.35f, 1.3f)
        val i = flashes.take(); val d = flashes.data
        d[i] = FLASH_SEC; d[i + 1] = x; d[i + 2] = y; d[i + 3] = f.angle; d[i + 4] = strength; d[i + 5] = rng.nextFloat()
        val look = FlashLook.of(Catalog.find(f.weaponId)?.weapon?.caliber ?: v?.actor?.weapon?.def?.weapon?.caliber)
        d[i + 6] = look.length; d[i + 7] = look.width; d[i + 8] = if (v != null) f.shooterId.toFloat() else -1f
        repeat(5) {
            // Smoke leaves along the barrel and is gone in a breath, not a ball that hangs at the muzzle.
            val s = r(2f, 7f)
            puff(x, y, 1.2f, cos(f.angle) * s + r(-0.3f, 0.3f), sin(f.angle) * s + r(-0.3f, 0.3f), 0.25f, r(0.25f, 0.7f), r(0.10f, 0.2f), 0.75f, 0.42f, 0.43f, 0.42f, 0.12f)
        }
        repeat(3) { spark(x, y, f.angle + r(-0.35f, 0.35f), r(6f, 13f), r(0.05f, 0.11f), 1f, 0.72f, 0.35f) }
        if (f.byPlayer) {
            // A heavier gun shakes more; the picture's own recoil is in the person.
            val kick = Recoil.punch(v?.actor?.weapon?.def)
            camera.addTrauma(0.10f + strength * 0.08f + 0.04f * kick); camera.kick(f.angle + PI_F, 0.035f + 0.035f * strength + 0.012f * kick)
        }
    }

    /** A flash lives three frames and its gun kicks back in that time: it stays on the muzzle as last drawn. */
    private fun followMuzzles(actors: ActorViews) {
        val d = flashes.data
        flashes.each { i ->
            val v = if (d[i] > 0f && d[i + 8] >= 0f) actors.byId(d[i + 8].toInt()) else null
            if (v != null) { d[i + 1] = v.muzzleX; d[i + 2] = v.muzzleY }
        }
    }

    /** A bullet went by: a bright streak where it passed, and a start. A volley (a shotgun's pellets) counts once. */
    private fun nearMiss(f: Fx.NearMiss, camera: Camera) {
        if (!missGate.allow(f.shooterId, clock)) return
        camera.addTrauma(0.12f)
        val i = streaks.take(); val d = streaks.data
        d[i] = STREAK_SEC; d[i + 1] = f.x; d[i + 2] = f.y; d[i + 3] = f.angle; d[i + 4] = (1.2f - f.distance / 2f).coerceIn(0.4f, 1f)
        repeat(2) { puff(f.x, f.y, 1f, cos(f.angle) * r(2f, 5f), sin(f.angle) * r(2f, 5f), 0f, r(0.3f, 0.6f), r(0.05f, 0.1f), 0.5f, 0.62f, 0.62f, 0.6f, 0.2f) }
    }

    private fun tracer(f: Fx.Tracer, actors: ActorViews) {
        var x0 = f.x0; var y0 = f.y0
        val v = actors.byId(f.shooterId)
        if (v != null) {
            // The bullet starts inside the drawn gun; the line begins at the muzzle, so there is no second line beside the flash. Its end stays where the bullet stopped.
            val len = hypotF(f.x1 - f.x0, f.y1 - f.y0)
            val cut = v.muzzleDist - hypotF(f.x0 - v.x, f.y0 - v.y)
            if (cut >= len) return
            x0 = v.muzzleX; y0 = v.muzzleY
        }
        val i = tracers.take(); val d = tracers.data
        d[i] = TRACER_SEC; d[i + 1] = x0; d[i + 2] = y0; d[i + 3] = f.x1; d[i + 4] = f.y1
        d[i + 5] = if ((Catalog.find(f.weaponId)?.weapon?.pellets ?: 1) > 1) 1f else 0f
    }

    private fun impact(f: Fx.Impact) {
        // Bullets stop at the tile edge, but walls are drawn thinner than a tile: carry the hit to what is seen.
        val x = f.x + cos(f.angle) * WALL_INSET; val y = f.y + sin(f.angle) * WALL_INSET
        val back = f.angle + PI_F
        // Water takes the bullet without a hole or a spark: a splash and that is all.
        if (f.surface == Surface.SHALLOW_WATER) { splash(x, y, 0.35f); return }
        val metal = f.surface == Surface.METAL
        val c = dustColor(f.surface)
        val i = marks.take(); val d = marks.data
        d[i] = MARK_HOLE; d[i + 1] = x; d[i + 2] = y; d[i + 3] = f.angle; val s = r(0.06f, 0.1f); d[i + 4] = s; d[i + 5] = s
        d[i + 6] = c * 0.5f; d[i + 7] = c * 0.49f; d[i + 8] = c * 0.46f; d[i + 9] = rng.nextFloat() * 50f; d[i + 10] = 0.9f
        // Only hard things throw sparks; timber and earth throw splinters and dust.
        repeat(if (metal) 9 else if (f.surface == Surface.CONCRETE) 4 else 0) { spark(x, y, back + r(-1.1f, 1.1f), r(3f, 11f), r(0.08f, 0.22f), 1f, 0.75f, 0.4f) }
        if (!metal) repeat(5) {
            val a = back + r(-0.9f, 0.9f); val v = r(0.6f, 3f)
            puff(x, y, 1.1f, cos(a) * v, sin(a) * v, 0.2f, r(0.4f, 1.1f), r(0.08f, 0.17f), 0.8f, c, c * 0.97f, c * 0.9f, 0.45f)
        }
        repeat(if (f.surface == Surface.TIMBER) 6 else 4) { chip(x, y, back + r(-1f, 1f), f.surface) }
    }

    private fun blood(f: Fx.Blood) {
        if (f.blocked) { repeat(4) { spark(f.x, f.y, f.angle + PI_F + r(-1f, 1f), r(3f, 8f), r(0.06f, 0.14f), 1f, 0.8f, 0.5f) }; return }
        if (surfaceAt(f.x, f.y) == Surface.SHALLOW_WATER) return
        val len = r(0.35f, 0.75f)
        val i = marks.take(); val d = marks.data
        // Each hit lands a little to one side and at its own angle: a burst along one line is a spray, not one straight-edged carpet.
        val side = r(-0.15f, 0.15f)
        d[i] = MARK_BLOOD; d[i + 1] = f.x + cos(f.angle) * (0.35f + len * 0.6f) - sin(f.angle) * side; d[i + 2] = f.y + sin(f.angle) * (0.35f + len * 0.6f) + cos(f.angle) * side; d[i + 3] = f.angle + r(-0.45f, 0.45f)
        d[i + 4] = len; d[i + 5] = len * 0.55f; setBlood(d, i + 6); d[i + 9] = rng.nextFloat() * 50f; d[i + 10] = 0.95f
        // Small dark drops thrown away from the shooter: the hit shows where it came from even when the body does not move much.
        repeat(r(8f, 10.99f).toInt()) { val a = f.angle + r(-0.5f, 0.5f); val v = r(3f, 7f); put(CHIP, f.x, f.y, 1.1f, cos(a) * v, sin(a) * v, r(0.3f, 1.6f), r(0.3f, 0.7f), r(0.012f, 0.026f), 0f, 0.10f, 0.009f, 0.011f, 1f) }
    }

    private fun setBlood(d: FloatArray, i: Int) { d[i] = 0.070f; d[i + 1] = 0.006f; d[i + 2] = 0.007f }

    /** A pool that spreads from under a body. */
    fun pool(x: Float, y: Float) {
        if (surfaceAt(x, y) == Surface.SHALLOW_WATER) return
        val i = marks.take(); val d = marks.data
        d[i] = MARK_POOL; d[i + 1] = x; d[i + 2] = y; d[i + 3] = r(0f, 6f); val s = r(0.9f, 1.2f); d[i + 4] = s; d[i + 5] = s * r(0.75f, 1f)
        setBlood(d, i + 6); d[i + 9] = rng.nextFloat() * 50f; d[i + 10] = 0.96f
    }

    private fun eject(f: Fx.Eject, actors: ActorViews) {
        val v = actors.byId(f.shooterId)
        val i = cases.take(); val d = cases.data
        val s = r(1.6f, 2.7f)
        d[i] = f.delaySec; d[i + 1] = v?.ejectX ?: f.x; d[i + 2] = v?.ejectY ?: f.y; d[i + 3] = 1.25f
        d[i + 4] = cos(f.angle + r(-0.25f, 0.25f)) * s; d[i + 5] = sin(f.angle + r(-0.25f, 0.25f)) * s; d[i + 6] = r(0.8f, 2f)
        d[i + 7] = r(0f, 6f); d[i + 8] = r(-26f, 26f); d[i + 9] = if (f.caliber == Caliber.C12) 1f else 0f
    }

    private fun step(f: Fx.Footstep, w: World) {
        val wet = w.mood.weather == Weather.RAIN && !f.indoors
        val a = w.actors.firstOrNullById(f.actorId)
        val angle = a?.moveAngle ?: 0f
        if (f.surface == Surface.MUD || f.surface == Surface.GRASS && wet) {
            val i = marks.take(); val d = marks.data
            val side = if (f.leftFoot) -FOOT_SIDE else FOOT_SIDE
            d[i] = MARK_FOOT; d[i + 1] = f.x - sin(angle) * side; d[i + 2] = f.y + cos(angle) * side; d[i + 3] = angle; d[i + 4] = 0.19f; d[i + 5] = 0.07f
            d[i + 6] = 0.035f; d[i + 7] = 0.030f; d[i + 8] = 0.022f; d[i + 9] = rng.nextFloat() * 50f; d[i + 10] = if (f.surface == Surface.MUD) 0.55f else 0.3f
        }
        if (f.surface == Surface.SHALLOW_WATER) splash(f.x, f.y, if (f.gait == Gait.SPRINT) 0.7f else if (f.gait == Gait.CREEP) 0.2f else 0.4f)
        else if (wet) ripple(f.x, f.y, 0.22f) else dust(f.x, f.y, f.surface, 1, 0.25f)
    }


    private fun dustColor(s: Surface) = when (s) {
        Surface.MUD -> 0.10f; Surface.GRASS -> 0.12f; Surface.GRAVEL -> 0.24f; Surface.CONCRETE -> 0.33f
        Surface.TIMBER -> 0.20f; Surface.METAL -> 0.2f; Surface.SHALLOW_WATER -> 0.3f
    }

    private fun dust(x: Float, y: Float, s: Surface, n: Int, strength: Float) {
        val c = dustColor(s)
        repeat(n) { val a = r(0f, 6.28f); val v = r(0.1f, 0.9f) * strength; puff(x + cos(a) * 0.1f, y + sin(a) * 0.1f, 0.1f, cos(a) * v, sin(a) * v, 0.1f, r(0.5f, 1.2f), r(0.1f, 0.22f), 0.45f, c, c * 0.96f, c * 0.88f, 0.22f * strength) }
    }

    private fun put(kind: Float, x: Float, y: Float, z: Float, vx: Float, vy: Float, vz: Float, life: Float, size: Float, grow: Float, cr: Float, cg: Float, cb: Float, a: Float) {
        val i = particles.take(); val d = particles.data
        d[i] = life; d[i + 1] = life; d[i + 2] = x; d[i + 3] = y; d[i + 4] = z; d[i + 5] = vx; d[i + 6] = vy; d[i + 7] = vz; d[i + 8] = size; d[i + 9] = grow
        d[i + 10] = cr; d[i + 11] = cg; d[i + 12] = cb; d[i + 13] = a; d[i + 14] = kind; d[i + 15] = rng.nextFloat() * 50f
    }

    fun puff(x: Float, y: Float, z: Float, vx: Float, vy: Float, vz: Float, life: Float, size: Float, grow: Float, cr: Float, cg: Float, cb: Float, a: Float) = put(PUFF, x, y, z, vx, vy, vz, life, size, grow, cr, cg, cb, a)
    private fun spark(x: Float, y: Float, a: Float, v: Float, life: Float, cr: Float, cg: Float, cb: Float) = put(SPARK, x, y, 1f, cos(a) * v, sin(a) * v, 0f, life, 0.014f, 0f, cr, cg, cb, 1f)
    private fun ripple(x: Float, y: Float, size: Float) = put(RIPPLE, x, y, 0f, 0f, 0f, 0f, 0.6f, size, 0f, 0.5f, 0.55f, 0.55f, 0.35f)
    private fun chip(x: Float, y: Float, a: Float, s: Surface) {
        val c = dustColor(s); val v = r(1f, 4.5f)
        put(CHIP, x, y, 1.1f, cos(a) * v, sin(a) * v, r(0.5f, 2.5f), r(0.8f, 2.2f), r(0.014f, 0.034f), 0f, c, c * 0.93f, c * 0.82f, 1f)
    }

    private fun step(dt: Float) {
        clock += dt
        hitMarker = (hitMarker - dt).coerceAtLeast(0f); hurt = (hurt - dt * HURT_FADE_PER_SEC).coerceAtLeast(0f)
        val slow = exp(-3.2f * dt)
        val p = particles.data
        particles.each { i ->
            if (p[i] > 0f) {
                p[i] -= dt
                p[i + 2] += p[i + 5] * dt; p[i + 3] += p[i + 6] * dt
                p[i + 8] += p[i + 9] * dt
                if (p[i + 14] == CHIP) {
                    p[i + 7] -= GRAVITY * dt; p[i + 4] += p[i + 7] * dt
                    if (p[i + 4] < 0f) { p[i + 4] = 0f; p[i + 7] *= -0.35f; p[i + 5] *= 0.45f; p[i + 6] *= 0.45f }
                } else if (p[i + 14] == PUFF) { p[i + 5] *= slow; p[i + 6] *= slow; p[i + 9] *= slow }
            }
        }
        val c = cases.data
        cases.each { i ->
            if (c[i] > 0f) c[i] -= dt
            else if (c[i + 10] < CASE_REST_SEC) {
                c[i + 10] += dt
                c[i + 6] -= GRAVITY * dt; c[i + 3] += c[i + 6] * dt
                val nx = c[i + 1] + c[i + 4] * dt; val ny = c[i + 2] + c[i + 5] * dt
                if (grid.sees(c[i + 1], c[i + 2], nx, ny)) { c[i + 1] = nx; c[i + 2] = ny } else { c[i + 4] *= -0.4f; c[i + 5] *= -0.4f }
                c[i + 7] += c[i + 8] * dt
                if (c[i + 3] < 0f) { c[i + 3] = 0f; c[i + 6] *= -0.42f; c[i + 4] *= 0.5f; c[i + 5] *= 0.5f; c[i + 8] *= 0.5f }
            }
        }
        val t = tracers.data; tracers.each { t[it] -= dt }
        val f = flashes.data; flashes.each { f[it] -= dt }
        val g = streaks.data; streaks.each { g[it] -= dt }
        val m = marks.data; marks.each { m[it + 11] += dt }
    }

    companion object {
        const val PUFF = 2f
        const val SPARK = 5f
        const val RIPPLE = 6f
        const val EDGE_RIPPLE = 8f
        const val GLOW = 7f
        /** Chips are solid, so they are drawn and lit with the ground, not over the picture. */
        const val CHIP = 100f
        const val MARK_BLOOD = 0f
        const val MARK_POOL = 1f
        const val MARK_HOLE = 2f
        const val MARK_FOOT = 4f
        const val MARK_ZONE = 5f
        const val MARK_SOLID = 6f
        const val FLASH_SEC = 0.055f
        const val TRACER_SEC = 0.07f
        const val HIT_SEC = 0.28f
        const val STREAK_SEC = 0.14f
        /** One near miss per shooter in this time: a shotgun's pellets arrive together and are one event to the eye and to the camera. */
        const val NEAR_MISS_GAP_SEC = 0.1f
        const val KILL_SEC = 0.42f
        /** The picture rings exactly as long as the game lets him: the bell is out of his hand when he shoots. */
        const val HURT_FADE_PER_SEC = 1.8f
        const val BELL_SEC = Tuning.BELL_PAUSE_SEC
        const val POOL_GROW_SEC = 14f
        /** From the tile edge to the drawn face of a wall. */
        private const val WALL_INSET = (1f - MapField.WALL_THICK) / 2f
        private const val GRAVITY = 9.8f
        private const val CASE_REST_SEC = 2.5f
        private const val FOOT_SIDE = 0.12f
        private const val EAVE_OUT = 0.18f
        private const val MOTES_PER_SEC = 7f
        private const val MOTE_RANGE = 13f
        private const val DRIP_TRIES_PER_SEC = 520f
        private const val DRIP_RANGE = 15f
    }
}

fun List<com.blarkov.game.core.Actor>.firstOrNullById(id: Int): com.blarkov.game.core.Actor? { for (i in indices) if (this[i].id == id) return this[i]; return null }

/** At most one yes per key in [gap] seconds, for a few keys at a time; when all slots are in use the oldest is replaced. */
class Gate(slots: Int, private val gap: Float) {
    private val keys = IntArray(slots) { Int.MIN_VALUE }
    private val at = FloatArray(slots) { -1e9f }

    fun allow(key: Int, now: Float): Boolean {
        var oldest = 0
        for (i in keys.indices) {
            if (keys[i] == key) { if (now - at[i] < gap) return false; at[i] = now; return true }
            if (at[i] < at[oldest]) oldest = i
        }
        keys[oldest] = key; at[oldest] = now
        return true
    }
}

/** How long and how wide a muzzle flash is, by the kind of gun (art/weapons/flash.py classes), compared with a rifle's. */
class FlashLook(val length: Float, val width: Float) {
    companion object {
        private val PISTOL = FlashLook(0.55f, 0.8f)
        private val RIFLE = FlashLook(1f, 1f)
        private val SHOTGUN = FlashLook(1.15f, 1.5f)
        private val LONG = FlashLook(1.4f, 0.8f)
        fun of(c: Caliber?): FlashLook = when (c) { Caliber.C9 -> PISTOL; Caliber.C12 -> SHOTGUN; Caliber.C762R -> LONG; else -> RIFLE }
    }
}
