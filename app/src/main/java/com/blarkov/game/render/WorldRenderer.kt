package com.blarkov.game.render

import android.opengl.GLES30.*
import android.util.Log
import com.blarkov.game.core.ContainerKind
import com.blarkov.game.core.ExtractKind
import com.blarkov.game.core.Faction
import com.blarkov.game.core.Gait
import com.blarkov.game.core.Mood
import com.blarkov.game.core.PointLight
import com.blarkov.game.core.RippleKind
import com.blarkov.game.core.Roof
import com.blarkov.game.core.Tile
import com.blarkov.game.core.Tuning
import com.blarkov.game.core.Weather
import com.blarkov.game.core.World
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

/**
 * Draws a raid with OpenGL ES 3.0. Passes and formats: docs/ARCHITECTURE.md. Everything here belongs to one GL context;
 * when that is lost, throw this away and make another. What must survive is in [RaidScene].
 */
class WorldRenderer(private val scene: RaidScene, source: AssetSource, private var w: Int, private var h: Int) {
    private val map = scene.map
    private val atlas = Atlas(source.open("sprites/atlas.json").use { it.readBytes().decodeToString() }) { Log.e(GL_TAG, it) }
    val chunks = MapChunks(map, source, atlas)
    private val people = ActorRenderer(atlas)

    private val chunkShader = Program("chunk", Shaders.CHUNK_V, Shaders.CHUNK_F)
    private val spriteShader = Program("sprite", Shaders.SPRITE_V, Shaders.SPRITE_F, half = true)
    private val decalShader = Program("decal", Shaders.DECAL_V, Shaders.DECAL_F)
    private val shadowShader = Program("shadow", Shaders.SHADOW_V, Shaders.SHADOW_F)
    private val casterShader = Program("caster", Shaders.CASTER_V, Shaders.CASTER_F)
    private val roofShadeShader = Program("roof shade", Shaders.ROOFSHADE_V, Shaders.ROOFSHADE_F)
    private val sightShader = Program("sight", Shaders.FULL_V, Shaders.SIGHT_F)
    private val blobShader = Program("blob", Shaders.BLOB_V, Shaders.BLOB_F)
    private val lightShader = Program("light", Shaders.LIGHT_V, Shaders.LIGHT_F)
    private val composeShader = Program("compose", Shaders.FULL_V, Shaders.COMPOSE_F, half = true)
    private val overShader = Program("overlay", Shaders.OVER_V, Shaders.OVER_F)
    private val rainShader = Program("rain", Shaders.RAIN_V, Shaders.RAIN_F)

    private val sprites = SpriteBatch(spriteShader)
    private val one = QuadBatch(1, "chunk")
    private val quads = QuadBatch(1600, "quads")
    private val empty = IntArray(1).also { glGenVertexArrays(1, it, 0) }

    private var surface = Target(w, h, GL_SRGB8_ALPHA8, GL_RGBA8, GL_RGBA8)
    private var mask = Target(max(1, w / 2), max(1, h / 2), GL_RGBA8)
    private var light = Target(max(1, w / 2), max(1, h / 2), GL_RGB10_A2, GL_RGBA8)
    /** Where the picture is composed while it is drawn at less than full size, made the first time it is needed. */
    private var small: Target? = null
    private val dynamic = DynamicScale()
    /** How much of the screen is drawn at, 0.7 to 1. */
    private var dyn = 1f
    private var lastSwap = 0L
    /** How fast the camera moves, tiles a second, smoothed: chunks are asked for further ahead the way it goes. */
    private var camVx = 0f
    private var camVy = 0f
    private var camLastX = 0f
    private var camLastY = 0f
    private var camSeen = false
    private var lightClean = false
    /** Where the sight rays were last cast from, and under which state of the doors. */
    private var sightX = Float.NaN
    private var sightY = Float.NaN
    private var sightVersion = -1
    private var sightReach = 0f
    /** Per lamp of the map: its rays, and the state of the doors they were cast under. They only change when a door does. */
    private val lampRays1 = Array(map.lights.size) { FloatArray(LAMP_RAYS * 2) }
    private val lampCastAt = IntArray(map.lights.size) { -1 }
    /** The map lamp each of this frame's lights is, or -1; and what each row of the lamp texture holds: lamp and door state, or -1 for rays that must be cast again. */
    private val lightSource = IntArray(MAX_LIGHTS)
    private val lampRow = LongArray(MAX_LIGHTS) { -1L }

    private val mapTexture = newTexture()
    private val waterTexture = newTexture()
    private val swayTexture = newTexture()
    private val noise = newTexture(GL_LINEAR, GL_REPEAT, GL_REPEAT)
    private val sightTexture = newTexture(GL_LINEAR, GL_REPEAT, GL_CLAMP_TO_EDGE)
    private val lampTexture = newTexture(GL_LINEAR, GL_REPEAT, GL_CLAMP_TO_EDGE)
    private val sightRays = directFloats(SIGHT_RAYS * 2)
    private val lampRays = directFloats(LAMP_RAYS * 2 * MAX_LIGHTS)
    private val rays = FloatArray(SIGHT_RAYS * 2)
    private val shaded = FloatArray(LAMP_RAYS * 2)
    /** People who can throw a shadow from a lamp: the player and everyone he can see. */
    private val shadowX = FloatArray(MAX_SHADOWERS); private val shadowY = FloatArray(MAX_SHADOWERS)
    private var shadowers = 0

    private val trees = tilesOf(Tile.TREE)
    private val bushes = tilesOf(Tile.BUSH).filter { it !in map.reeds }.toIntArray()
    private val reedTiles = map.reeds.toIntArray()
    private val treeCrowns = variants("canopy/tree")
    private val bushCrowns = variants("canopy/bush")
    private val reedCrowns = variants("canopy/reed")
    private val boxClosed = Array(ContainerKind.values().size) { looks(ContainerKind.values()[it], false) }
    private val boxOpen = Array(ContainerKind.values().size) { looks(ContainerKind.values()[it], true) }
    private val doorWood = atlas.sprite("door/wood_closed")
    private val doorSteel = atlas.sprite("door/steel_closed")
    private val doorLocked = atlas.sprite("door/steel_locked")
    private val wheel = atlas.sprite("prop/sluice_wheel")
    /** Openings in the outer wall of a roofed area that daylight can come in at: x, y, outward normal x, y, door index or -1, roof index. */
    private val openings = findOpenings()

    /** The lights of this frame: x, y, height, radius, r, g, b, cone x, cone y, cone cosine. */
    private val lights = FloatArray(MAX_LIGHTS * 10)
    private var lightCount = 0
    private val timer = PassTimer(PASSES, glGetString(GL_EXTENSIONS).orEmpty())

    private var left = 0f
    private var top = 0f
    private var viewW = 1f
    private var viewH = 1f
    private var time = 0f
    private var beatPhase = 0f
    private val focus = FloatArray(64)
    private var focusCount = 0
    private var shownFor = 0f
    private var frameDt = 0f
    private var holeX = 0f
    private var windStrength = 0f
    private var holeY = 0f
    private var waited = 0
    private val sky = FloatArray(3)
    private val key = FloatArray(3)
    private val mist = FloatArray(3)
    private var sunX = 0f
    private var sunY = 0f
    private var rain = 0f

    /** True once what is in view has been loaded. Before that the raid should wait. */
    var ready = false
        private set
    /** How far the sprites and the chunks in view have got, 0..1, for the loading card. */
    val loadFrac: Float get() = if (ready) 1f else chunks.loadFrac

    init {
        val f = scene.field
        glBindTexture(GL_TEXTURE_2D, mapTexture)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, f.texW, f.texH, 0, GL_RGBA, GL_UNSIGNED_BYTE, bytes(f.texture))
        val wf = scene.water
        glBindTexture(GL_TEXTURE_2D, waterTexture)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, wf.texW, wf.texH, 0, GL_RGBA, GL_UNSIGNED_BYTE, bytes(wf.water))
        glBindTexture(GL_TEXTURE_2D, swayTexture)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, wf.texW, wf.texH, 0, GL_RGBA, GL_UNSIGNED_BYTE, bytes(wf.sway))
        glBindTexture(GL_TEXTURE_2D, noise)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, NOISE, NOISE, 0, GL_RGBA, GL_UNSIGNED_BYTE, bytes(noisePixels(NOISE)))
        glBindTexture(GL_TEXTURE_2D, sightTexture)
        glTexStorage2D(GL_TEXTURE_2D, 1, GL_RG16F, SIGHT_RAYS, 1)
        glBindTexture(GL_TEXTURE_2D, lampTexture)
        glTexStorage2D(GL_TEXTURE_2D, 1, GL_RG16F, LAMP_RAYS, MAX_LIGHTS)
        glDisable(GL_DEPTH_TEST); glDisable(GL_CULL_FACE); glDisable(GL_DITHER)
        checkGl("renderer setup")
    }

    private fun bytes(b: ByteArray): ByteBuffer = ByteBuffer.allocateDirect(b.size).order(ByteOrder.nativeOrder()).put(b).also { it.position(0) }

    /** `name_0`, `name_1`, ... as far as they go, or just `name`. */
    private fun variants(name: String): Array<Sprite> {
        val found = ArrayList<Sprite>()
        while (true) found += atlas.find("${name}_${found.size}") ?: break
        return if (found.isEmpty()) arrayOf(atlas.sprite(name)) else found.toTypedArray()
    }

    /** A container's looks: the base sprite, then `_V1`, `_V2` ... as far as the atlas has them. An open look falls back to the closed one. */
    private fun looks(kind: ContainerKind, open: Boolean): Array<Sprite> {
        val name = "box/$kind"
        val tail = if (open) "_open" else ""
        val found = ArrayList<Sprite>()
        found += atlas.find(name + tail) ?: atlas.sprite(name)
        var i = 1
        while (true) {
            found += atlas.find("${name}_V$i$tail") ?: (if (open) atlas.find("${name}_V$i") else null) ?: break
            i++
        }
        return found.toTypedArray()
    }

    /** Things on the floor were dropped, not placed: loose bags lie at any angle, boxes a little askew. Furniture stands square. */
    private fun boxTurn(kind: ContainerKind, seed: Int): Float {
        val u = ((seed / 7) % 1000) / 1000f - 0.5f
        return when (kind) {
            ContainerKind.JACKET, ContainerKind.DUFFLE, ContainerKind.LOOSE -> u * 6.2832f
            ContainerKind.CRATE, ContainerKind.TOOLBOX, ContainerKind.WEAPON_BOX, ContainerKind.MED_CASE -> u * 0.6f
            else -> 0f
        }
    }

    private fun tilesOf(t: Tile): IntArray = map.tiles.indices.filter { map.tiles[it] == t }.toIntArray()

    private fun findOpenings(): FloatArray {
        val out = ArrayList<Float>()
        for ((ri, r) in map.roofs.withIndex()) for (y in r.y until r.y + r.h) for (x in r.x until r.x + r.w) {
            val t = map[x, y]
            if (t != Tile.WINDOW && t != Tile.DOOR) continue
            val door = if (t == Tile.DOOR) scene.doors.indexOfFirst { it.door.x == x && it.door.y == y } else -1
            for ((nx, ny) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) if (!r.contains(x + nx, y + ny)) {
                for (n in listOf(x, y, nx, ny, door, ri)) out += n.toFloat()
            }
        }
        return out.toFloatArray()
    }

    fun reloadView() { ready = false; shownFor = 5f; camSeen = false; camVx = 0f; camVy = 0f; sightX = Float.NaN; chunks.burst = 1000 }
    /** Draws one frame to the current window surface. */
    fun draw(world: World, aiming: Boolean, dt: Float) {
        if (!RenderConfig.perf) { drawFrame(world, aiming, dt); return }
        val before = GlStats.allocatedHere()
        drawFrame(world, aiming, dt)
        GlStats.drawAlloc += GlStats.allocatedHere() - before
    }

    private fun drawFrame(world: World, aiming: Boolean, dt: Float) {
        time += dt; frameDt = dt
        holeX = world.player.x; holeY = world.player.y; windStrength = Wind.strength(world.mood)
        val cam = scene.camera
        viewH = cam.tiles; viewW = cam.tiles * w / h
        left = cam.x - viewW / 2f; top = cam.y - viewH / 2f
        GlStats.viewArea = viewW * viewH
        setMood(world.mood)

        if (RenderConfig.perf) timer.begin(STREAM)
        if (dt > 0f && camSeen) { val k = min(1f, dt * 6f); camVx += ((cam.x - camLastX) / dt - camVx) * k; camVy += ((cam.y - camLastY) / dt - camVy) * k }
        camLastX = cam.x; camLastY = cam.y; camSeen = true
        chunks.update(left, top, viewW, viewH, sprites, dt, camVx, camVy)
        if (!ready) {
            ready = chunks.settled
            if (ready) Log.i(GL_TAG, "ready after $waited frames")
            if (!ready && ++waited % 120 == 0) Log.w(GL_TAG, "still loading: ${chunks.status}")
            timer.end()
            dynamic.restart(); lastSwap = 0L
            glBindFramebuffer(GL_FRAMEBUFFER, 0); glViewport(0, 0, w, h)
            glClearColor(BLACK_R, BLACK_G, BLACK_B, 1f); glClear(GL_COLOR_BUFFER_BIT)
            return
        }
        chooseScale()
        val before = shownFor
        shownFor += dt
        if (before < FADE_IN_SEC + 1f && shownFor >= FADE_IN_SEC + 1f) Log.i(GL_TAG, "faded in")
        pass(RAYS); castSight(world); gatherLights(world); castLamps()
        pass(SURFACE); drawSurface(world)
        pass(MASK); drawMask(world)
        pass(LIGHT); drawLights()
        pass(COMPOSE); compose(world)
        pass(OVERLAY); overlay(world, aiming)
        timer.end()
    }

    /** Frame time since the last frame decides how much of the screen is drawn at. See [DynamicScale]. */
    private fun chooseScale() {
        val now = System.nanoTime()
        val ms = if (lastSwap == 0L) 0f else (now - lastSwap) / 1e6f
        lastSwap = now
        val s = if (RenderConfig.forcedScale > 0f) RenderConfig.forcedScale.coerceIn(dynamic.min, dynamic.max) else if (RenderConfig.dynamicResolution) dynamic.frame(ms) else 1f
        if (s != dyn) { Log.i(GL_TAG, "drawing at $s of the screen (was $dyn), last frame ${"%.1f".format(java.util.Locale.ROOT, ms)} ms"); dyn = s }
        surface.scale = dyn; mask.scale = dyn; light.scale = dyn; small?.scale = dyn
    }

    /** The window changed size (split screen, a different display): new targets, and the pictures already loaded are kept. */
    fun resize(newW: Int, newH: Int) {
        if (newW == w && newH == h) return
        Log.i(GL_TAG, "window is now ${newW}x$newH (was ${w}x$h)")
        surface.delete(); mask.delete(); light.delete(); small?.delete(); small = null
        w = newW; h = newH
        surface = Target(w, h, GL_SRGB8_ALPHA8, GL_RGBA8, GL_RGBA8)
        mask = Target(max(1, w / 2), max(1, h / 2), GL_RGBA8)
        light = Target(max(1, w / 2), max(1, h / 2), GL_RGB10_A2, GL_RGBA8)
        lightClean = false; dynamic.restart(); lastSwap = 0L
    }

    /** The app went to the background and the system wants memory back: let go of the map pictures. They come back, behind black, when it returns. */
    fun releaseMemory() {
        chunks.dropAll(); small?.delete(); small = null
        ready = false; shownFor = 0f
    }

    private fun pass(n: Int) { if (RenderConfig.perf) timer.begin(n) }

    /** After the swap. */
    fun frameDone() { if (RenderConfig.perf && ready) timer.frameDone() }

    fun close() = chunks.close()

    private fun setMood(m: Mood) {
        linear(m.skyColor, m.skyIntensity * SKY_GAIN * skyBoost(m), sky); linear(m.keyColor, m.keyIntensity * KEY_GAIN, key)
        val lit = m.keyIntensity > 0f
        sunX = if (lit) -m.keyFromX / sunSlope(m) else 0f; sunY = if (lit) -m.keyFromY / sunSlope(m) else 0f
        rain = if (m.weather == Weather.RAIN) 1f else 0f
        // Mist takes the color of the sky with a little of the sun in it.
        for (i in 0..2) mist[i] = sky[i] * 0.34f + key[i] * 0.05f
    }

    /** How much of the sun the passing clouds take away, on days that have one. */
    private fun cloudShade(m: Mood) = when (m.weather) { Weather.HAZE -> 0.4f; Weather.DUSK -> 0.25f; else -> 0f }

    /** Sun and moon glitter on water, held back where the key light is strong for the ground's sake: more of it draws swirls. */
    private fun glint(m: Mood) = when (m.weather) { Weather.NIGHT -> 0.8f; Weather.DUSK -> 0.75f; else -> 1f }

    /** At the art bible's values rain, dusk and night are too dark to read the ground on a phone: lift the sky, leave the moods alone. */
    private fun skyBoost(m: Mood) = when (m) { Mood.DEAD_WATER -> 3.26f; Mood.LAST_LIGHT -> 1.87f; Mood.EBB_RAIN -> 1.34f; Mood.LOW_TIDE -> 1.2f; else -> 1f }

    private fun linear(c: Int, gain: Float, out: FloatArray) { for (i in 0..2) out[i] = channel(c, 16 - 8 * i) * gain }
    private fun channel(c: Int, shift: Int) = srgbToLinear((c shr shift and 255) / 255f)

    private fun view(p: Program) {
        val sx = 2f / viewW; val sy = -2f / viewH
        p.set("uView", sx, sy, -(left + viewW / 2f) * sx, -(top + viewH / 2f) * sy)
    }

    private fun inView(x: Float, y: Float, r: Float) = x + r > left && x - r < left + viewW && y + r > top && y - r < top + viewH

    // ---- What rays see -------------------------------------------------------------------------------------------

    private fun castSight(world: World) {
        val p = scene.actors.of(world.player)
        // SIGHT_F shows nothing past sightRange + SIGHT_FADE; one tile more keeps the soft end of a stopped ray out of the picture.
        val reach = min(RaidScene.sightRange(world.mood) + SIGHT_FADE + 1f, SIGHT_RANGE)
        // Standing still with the doors and the weather as they were: the same rays, already on the GPU.
        if (!RenderConfig.baseline && abs(p.x - sightX) < SIGHT_STILL && abs(p.y - sightY) < SIGHT_STILL && sightVersion == scene.grid.version && sightReach == reach) return
        sightX = p.x; sightY = p.y; sightVersion = scene.grid.version; sightReach = reach
        for (i in 0 until SIGHT_RAYS) {
            val a = (i + 0.5f) * 2f * PI_F / SIGHT_RAYS
            rays[i * 2] = scene.grid.cast(p.x, p.y, cos(a), sin(a), reach, WALL_SINK, false)
            rays[i * 2 + 1] = min(scene.grid.thin, reach)
        }
        sightRays.position(0); sightRays.put(rays, 0, SIGHT_RAYS * 2).position(0)
        glBindTexture(GL_TEXTURE_2D, sightTexture)
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, SIGHT_RAYS, 1, GL_RG, GL_FLOAT, sightRays)
        GlStats.uploads++; GlStats.uploadBytes += SIGHT_RAYS * 8
    }

    private fun addLight(x: Float, y: Float, height: Float, radius: Float, r: Float, g: Float, b: Float, gain: Float, coneX: Float = 0f, coneY: Float = 0f, coneCos: Float = -1f, source: Int = -1) {
        if (lightCount == MAX_LIGHTS || !inView(x, y, radius)) return
        lightSource[lightCount] = source
        val i = lightCount++ * 10
        // The falloff counts the lamp's height; the gain puts its brightest spot back where the art previews have it.
        val k = gain * (1f + height * height) * LAMP_GAIN
        lights[i] = x; lights[i + 1] = y; lights[i + 2] = height; lights[i + 3] = radius
        lights[i + 4] = r * k; lights[i + 5] = g * k; lights[i + 6] = b * k; lights[i + 7] = coneX; lights[i + 8] = coneY; lights[i + 9] = coneCos
    }

    private fun gatherLights(world: World) {
        lightCount = 0
        shadowers = 0
        for (i in 0 until world.actors.size) {
            val a = world.actors[i]
            if (!a.alive || shadowers == MAX_SHADOWERS) continue
            val v = scene.actors.of(a)
            if (a.isPlayer || v.seen > 0.5f) { shadowX[shadowers] = v.x; shadowY[shadowers] = v.y; shadowers++ }
        }
        val d = scene.effects.flashes.data
        scene.effects.flashes.each { i -> if (d[i] > 0f) addLight(d[i + 1], d[i + 2], 0.7f, 6.5f, 1f, 0.52f, 0.2f, 1.5f * d[i + 4] * d[i] / Effects.FLASH_SEC) }
        if (world.mood.weather == Weather.NIGHT && world.player.alive) {
            val v = scene.actors.of(world.player)
            addLight(v.x + cos(v.aim) * 0.35f, v.y + sin(v.aim) * 0.35f, 0.9f, 11f, 0.80f, 0.90f, 1f, 1.9f, cos(v.aim), sin(v.aim), TORCH_COS)
        }
        // The Lockkeeper walks with a lantern, drawn where his torso picture says (`lamp`): a warm, swaying light that is on at any hour, so you see him come before you see him.
        for (i in 0 until world.actors.size) {
            val a = world.actors[i]
            if (!a.isBoss) continue
            val v = scene.actors.of(a)
            // Put out over half a second, not in one frame, when he dies.
            val fade = if (a.alive) 1f else (1f - v.deadFor / LAMP_FADE_SEC).coerceIn(0f, 1f)
            if (fade <= 0f) continue
            val sway = 1f + 0.12f * sin(time * 5.3f + a.id) * sin(time * 3.1f)
            addLight(v.lampX, v.lampY, 0.7f, 8.5f, 1f, 0.68f, 0.30f, 1.4f * sway * fade)
        }
        // shortcut: lamps are taken in map order up to the limit. Sort by distance if a view ever holds more than 12.
        val lamps = scene.lamps(world.mood)
        for (i in 0 until map.lights.size) {
            val l = map.lights[i]
            val level = lamps.update(i, lampOn(l, world) && !scene.blackouts.isOut(l.x, l.y), frameDt)
            if (level <= 0.003f) continue
            val dip = if (sin(time * 2.1f + i * 9f) > 0.985f) 0.8f else 0f
            val wobble = 1f - l.flicker * (0.5f + 0.5f * sin(time * 11f + i * 5f) * sin(time * 7.3f + i * 2f) + dip)
            addLight(l.x, l.y, LAMP_HEIGHT, l.radius, channel(l.color, 16), channel(l.color, 8), channel(l.color, 0), l.intensity * wobble * level, source = i)
        }
    }

    /** Flames burn in every mood and the electric lamps burn whenever the power is on, indoors or out: throwing the switch shows from the yard. */
    private fun lampOn(l: PointLight, world: World) = !l.needsPower || world.powerOn

    /**
     * One row of the lamp texture per light. Lamps of the map stand still, so their rays are cast again only when a door has
     * moved, and a row is sent only when it holds something else than last frame. Flashes, the torch and the lantern move.
     */
    private fun castLamps() {
        if (lightCount == 0) return
        val version = scene.grid.version
        glBindTexture(GL_TEXTURE_2D, lampTexture)
        for (n in 0 until lightCount) {
            val src = lightSource[n]
            val i = n * 10
            val shadeCount = peopleNear(lights[i], lights[i + 1], lights[i + 3])
            val key = if (src >= 0 && shadeCount == 0 && !RenderConfig.baseline) src.toLong() * ROW_KEY_STEP + version else -1L
            if (key != -1L && lampRow[n] == key) continue
            val kept = if (src >= 0) lampRays1[src] else null
            val out = kept ?: rays
            if (kept == null || lampCastAt[src] != version || RenderConfig.baseline) {
                for (r in 0 until LAMP_RAYS) {
                    val a = (r + 0.5f) * 2f * PI_F / LAMP_RAYS
                    out[r * 2] = scene.grid.cast(lights[i], lights[i + 1], cos(a), sin(a), lights[i + 3], WALL_SINK, true)
                    out[r * 2 + 1] = min(scene.grid.thin, lights[i + 3])
                }
                if (src >= 0) lampCastAt[src] = version
            }
            var upload = out
            if (shadeCount > 0) { System.arraycopy(out, 0, shaded, 0, LAMP_RAYS * 2); shadePeople(lights[i], lights[i + 1], lights[i + 3]); upload = shaded }
            lampRays.position(0); lampRays.put(upload, 0, LAMP_RAYS * 2).position(0)
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, n, LAMP_RAYS, 1, GL_RG, GL_FLOAT, lampRays)
            GlStats.uploads++; GlStats.uploadBytes += LAMP_RAYS * 8
            lampRow[n] = key
        }
    }

    /** How many people stand within reach of this lamp, not counting whoever carries it. */
    private fun peopleNear(lx: Float, ly: Float, radius: Float): Int {
        var n = 0
        for (k in 0 until shadowers) { val d = hypotF(shadowX[k] - lx, shadowY[k] - ly); if (d < radius && d > CARRIER_DIST) n++ }
        return n
    }

    /** A person is a post of light blocking: rays that cross him stop being full strength there. Only the thin distance is cut, so the shadow stays soft. */
    private fun shadePeople(lx: Float, ly: Float, radius: Float) {
        for (k in 0 until shadowers) {
            val dx = shadowX[k] - lx; val dy = shadowY[k] - ly; val dist = hypotF(dx, dy)
            if (dist >= radius || dist <= CARRIER_DIST) continue
            val half = asin(min(1f, PERSON_RADIUS / dist)); val centre = atan2(dy, dx)
            val per = 2f * PI_F / LAMP_RAYS
            val first = floor((centre - half) / per - 0.5f).toInt(); val last = ceil((centre + half) / per - 0.5f).toInt()
            for (rr in first..last) {
                val r = Math.floorMod(rr, LAMP_RAYS)
                val a = (r + 0.5f) * per
                val ux = cos(a); val uy = sin(a)
                val along = dx * ux + dy * uy
                val across = abs(dx * uy - dy * ux)
                if (along <= 0f || across >= PERSON_RADIUS) continue
                val hit = along - sqrt(PERSON_RADIUS * PERSON_RADIUS - across * across)
                if (hit < shaded[r * 2 + 1]) shaded[r * 2 + 1] = max(hit, 0.05f)
            }
        }
    }

    // ---- Surface: what everything is made of ---------------------------------------------------------------------

    private fun drawSurface(world: World) {
        surface.begin()
        glEnable(GL_BLEND); glBlendEquation(GL_FUNC_ADD); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        chunkShader.use(); view(chunkShader); mapSize(chunkShader)
        chunkShader.set("uTime", time); chunkShader.set("uRain", rain); chunkShader.set("uCam", scene.camera.x, scene.camera.y)
        chunkShader.texture("uMap", 2, mapTexture); chunkShader.texture("uNoise", 3, noise)
        chunkShader.texture("uWater", 4, waterTexture); chunkShader.texture("uSway", 5, swayTexture)
        chunkShader.set("uWind", Wind.strength(world.mood), Wind.DIR_X, Wind.DIR_Y, Wind.gust(time))
        val t = MapChunks.TILES
        for (cy in floor(top / t).toInt()..floor((top + viewH) / t).toInt()) for (cx in floor(left / t).toInt()..floor((left + viewW) / t).toInt()) {
            val c = chunks.ground(cx, cy) ?: continue
            piece(c, cx * t.toFloat(), cy * t.toFloat(), (cx + 1) * t.toFloat(), (cy + 1) * t.toFloat(), 1f, false)
        }
        outsideGround()
        marks(world)

        spriteShader.use(); view(spriteShader); mapSize(spriteShader)
        spriteShader.set("uRain", rain); spriteShader.texture("uMap", 2, mapTexture)
        sprites.opacity = 1f; sprites.lift = 0f
        val p = world.player
        for (i in 0 until world.boxes.size) {
            val b = world.boxes[i]
            if (!inView(b.x, b.y, 1f)) continue
            val k = b.kind.ordinal
            // Every box nobody has emptied glows a little all the time, and pulses once you are close enough to open it.
            sprites.lift = if (b.fullySearched) 0f else if (hypotF(b.x - p.x, b.y - p.y) < Tuning.INTERACT_RADIUS) 0.6f + 0.4f * sin(time * 5f) else BOX_LIFT
            val seed = ((b.x * 73856.093f).toInt() xor (b.y * 19349.663f).toInt()) and 0x7fffffff
            val set = if (b.fullySearched || world.openBox === b) boxOpen[k] else boxClosed[k]
            sprites.draw(set[seed % set.size], b.x, b.y, 1f, boxTurn(b.kind, seed), if (b.kind == ContainerKind.JACKET) JACKET_SCALE else 1f)
        }
        sprites.lift = 0f
        val wheelX = map.powerSwitch.first; val wheelY = map.powerSwitch.second
        if (inView(wheelX, wheelY, 1f)) { val a = if (world.powerOn) 0.8f else 0f; sprites.draw(wheel, wheelX, wheelY, cos(a), sin(a)) }
        for (d in scene.doors) if (inView(d.hingeX, d.hingeY, 1.5f)) sprites.draw(if (d.door.locked) doorLocked else if (d.door.lockId != null) doorSteel else doorWood, d.hingeX, d.hingeY, cos(d.angle), sin(d.angle))
        for (i in 0 until world.actors.size) {
            val v = scene.actors.of(world.actors[i])
            if (!v.actor.alive && inView(v.x, v.y, 2f) && (v.seen > 0f || v.foundDead)) {
                sprites.opacity = if (v.foundDead) 1f else v.seen
                // At night a body already found is not a black shape.
                sprites.lift = if (v.foundDead && world.mood.weather == Weather.NIGHT) BODY_LIFT_NIGHT else 0f
                people.drawBody(v, sprites)
            }
        }
        sprites.lift = 0f
        sprites.opacity = 1f
        sprites.flush()
        solids()
        for (i in 0 until world.actors.size) {
            val a = world.actors[i]
            val v = scene.actors.of(a)
            if (!a.alive || a.isPlayer || v.seen <= 0f || !inView(v.x, v.y, 2f)) continue
            sprites.opacity = v.seen; sprites.lift = if (a.hostileTo(p)) HOSTILE_LIFT * v.seen else 0f
            people.draw(v, sprites)
        }
        sprites.opacity = 1f; sprites.lift = OWN_LIFT
        if (p.alive) people.draw(scene.actors.of(p), sprites)
        sprites.lift = 0f
        gatherFocus(world)
        crowns(bushes, bushCrowns, BUSH_HEIGHT, 0f, 0.9f)
        crowns(reedTiles, reedCrowns, BUSH_HEIGHT, 0f, 0.9f)
        crowns(trees, treeCrowns, CROWN_HEIGHT, CROWN_PARALLAX, TREE_CLEAR, TREE_FAINTEST)
        outsideCrowns()
        sprites.opacity = 1f
        sprites.flush()
        roofs()
        coveredPeople(world)
    }

    private fun mapSize(p: Program) = p.set("uMapSize", map.w.toFloat(), map.h.toFloat())

    /** Plain dark ground in a rectangle: under chunks that are still arriving, and beyond the edge of the map. */
    private fun fillRect(x0: Float, y0: Float, x1: Float, y1: Float) {
        val ax = max(x0, left); val ay = max(y0, top); val bx = min(x1, left + viewW); val by = min(y1, top + viewH)
        if (bx <= ax || by <= ay) return
        chunkShader.set("uMissing", 2f)
        one.add(ax, ay, bx - ax, by - ay, 0f, 0f, 1f, 1f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        one.draw()
    }

    /**
     * Past the edge of the map lies plain marsh (art/edge.py) with nothing in it anybody could recognise. It creeps a little way in
     * over the border, so no straight line shows, and gets darker the further out it is. Where people leave by a road, the rails or a
     * yard, that runs on for a few tiles and is lost in the grass.
     */
    private fun outsideGround() {
        val w = map.w.toFloat(); val h = map.h.toFloat(); val i = MARSH_IN
        if (left >= i && top >= i && left + viewW <= w - i && top + viewH <= h - i) return
        chunkShader.set("uMissing", 0f)
        edgeTexture(MapChunks.MARSH)
        marsh(left, top, left + viewW, i); marsh(left, h - i, left + viewW, top + viewH)
        marsh(left, i, i, h - i); marsh(w - i, i, left + viewW, h - i)
        edgeTexture(MapChunks.PATHS)
        for (p in EdgePath.ALL) {
            if (p.x1 < left || p.x0 > left + viewW || p.y1 < top || p.y0 > top + viewH) continue
            val t = MapChunks.TILES.toFloat(); val v = p.row / EdgePath.ROWS
            edgeQuad(p.x0, p.y0, p.x1, p.y1, (p.x0 - w) / t, v, (p.x1 - w) / t, v + (p.y1 - p.y0) / EdgePath.ROWS, p.run, if (p.alongX) 2f else 3f)
        }
    }

    private fun edgeTexture(i: Int) { chunkShader.texture("uAlbedo", 0, chunks.edgeAlbedo[i]); chunkShader.texture("uSurface", 1, chunks.edgeSurface[i]) }

    private fun marsh(x0: Float, y0: Float, x1: Float, y1: Float) {
        val ax = max(x0, left); val ay = max(y0, top); val bx = min(x1, left + viewW); val by = min(y1, top + viewH)
        if (bx <= ax || by <= ay) return
        val t = MapChunks.TILES.toFloat()
        edgeQuad(ax, ay, bx, by, ax / t, ay / t, bx / t, by / t, 0f, 1f)
    }

    private fun edgeQuad(x0: Float, y0: Float, x1: Float, y1: Float, u0: Float, v0: Float, u1: Float, v1: Float, run: Float, kind: Float) {
        one.add(x0, y0, x1 - x0, y1 - y0, u0, v0, u1, v1, 1f, run, 0f, kind, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        one.draw()
    }

    private fun piece(c: MapChunks.Chunk, x0: Float, y0: Float, x1: Float, y1: Float, opacity: Float, isRoof: Boolean) {
        // A picture that has not come yet, or is still fading in, shows plain ground instead of the black of an empty target.
        if (!isRoof && RenderConfig.fillMissing && (c.state == MapChunks.State.ABSENT || c.state == MapChunks.State.LOADING || (c.state == MapChunks.State.READY && c.age < 0.25f))) fillRect(x0, y0, x1, y1)
        if (c.state != MapChunks.State.READY && c.state != MapChunks.State.MISSING) return
        if (c.state == MapChunks.State.MISSING && isRoof && RenderConfig.fillMissing) return
        val t = MapChunks.TILES.toFloat(); val ox = c.cx * t; val oy = c.cy * t
        GlStats.fillChunks += (x1 - x0) * (y1 - y0)
        chunkShader.set("uMissing", if (c.state != MapChunks.State.MISSING) 0f else if (RenderConfig.fillMissing && !isRoof) 2f else 1f)
        chunkShader.texture("uAlbedo", 0, c.albedo); chunkShader.texture("uSurface", 1, c.surface)
        one.add(
            x0, y0, x1 - x0, y1 - y0, (x0 - ox) / t, (y0 - oy) / t, (x1 - ox) / t, (y1 - oy) / t,
            opacity * min(1f, c.age * 4f), if (isRoof) ROOF_HEIGHT else 0f, if (isRoof) 1f else 0f, 0f,
            if (isRoof) ROOF_PARALLAX else 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
        )
        one.draw()
    }

    private fun roofs() {
        chunkShader.use()
        val t = MapChunks.TILES
        for (i in scene.roofShown.indices) {
            val shown = scene.roofShown[i]; val r = map.roofs[i]
            // Over you the roof opens a soft round hole, and what is left of it hangs as a faint ghost: the place never goes bare.
            val eased = shown * shown * (3f - 2f * shown)
            val hx = scene.roofHoleX[i]
            if (hx.isNaN()) chunkShader.set("uHole", holeX, holeY, ROOF_HOLE_R, 1f - eased) else chunkShader.set("uHole", hx, scene.roofHoleY[i], ROOF_HOLE_R, 1f - eased)
            val x0 = r.x - EAVES; val y0 = r.y - EAVES; val x1 = r.x + r.w + EAVES; val y1 = r.y + r.h + EAVES
            if (x1 < left || x0 > left + viewW || y1 < top || y0 > top + viewH) continue
            for (cy in floor(y0 / t).toInt()..floor(y1 / t).toInt()) for (cx in floor(x0 / t).toInt()..floor(x1 / t).toInt()) {
                val c = chunks.roof(cx, cy) ?: continue
                piece(c, max(x0, cx * t.toFloat()), max(y0, cy * t.toFloat()), min(x1, (cx + 1) * t.toFloat()), min(y1, (cy + 1) * t.toFloat()), 1f, true)
            }
        }
    }

    /** The player and everyone he can see: leaves thin out over all of them, so nobody visible stands under a crown. */
    private fun gatherFocus(world: World) {
        var n = 0
        val p = world.player
        focus[n++] = p.x; focus[n++] = p.y
        for (i in 0 until world.actors.size) {
            val a = world.actors[i]
            if (a.isPlayer || !a.alive || n >= focus.size) continue
            val v = scene.actors.of(a)
            if (v.seen > 0.5f && inView(v.x, v.y, 3f)) { focus[n++] = v.x; focus[n++] = v.y }
        }
        // The loot within reach and the exit you are heading for stay clear of leaves too.
        for (i in 0 until world.boxes.size) {
            val b = world.boxes[i]
            if (n >= focus.size - 6) break
            if (!b.fullySearched && hypotF(b.x - p.x, b.y - p.y) < Tuning.INTERACT_RADIUS + 1f) { focus[n++] = b.x; focus[n++] = b.y }
        }
        for (e in map.extracts) {
            if (n >= focus.size - 6 || hypotF(e.cx - p.x, e.cy - p.y) > EXIT_CLEAR_NEAR) continue
            focus[n++] = e.cx; focus[n++] = e.cy
            if (e.w > e.h) { focus[n++] = e.x + 1f; focus[n++] = e.cy; focus[n++] = e.x + e.w - 1f; focus[n++] = e.cy }
            else { focus[n++] = e.cx; focus[n++] = e.y + 1f; focus[n++] = e.cx; focus[n++] = e.y + e.h - 1f }
        }
        // Bodies the player has found and is near enough to loot: a crown must not close over what he came for.
        for (i in 0 until world.actors.size) {
            val a = world.actors[i]
            if (a.alive || n >= focus.size) continue
            val v = scene.actors.of(a)
            if (v.foundDead && hypotF(v.x - p.x, v.y - p.y) < BODY_FOCUS_RANGE) { focus[n++] = v.x; focus[n++] = v.y }
        }
        focusCount = n / 2
    }

    /** Seen people at an eave or under a roof are drawn again on top, half see-through, so a roof never cuts someone you can see in half. */
    private fun coveredPeople(world: World) {
        val p = world.player
        var any = false
        for (i in 0 until world.actors.size) {
            val a = world.actors[i]
            if (a === p || !a.alive) continue
            val v = scene.actors.of(a)
            if (v.seen <= 0.5f || !inView(v.x, v.y, 2f)) continue
            var under = false
            // Deep inside, the roof is about to lift over him: he comes through as it opens, and is not drawn standing on it while it is shut. Only the strip at the eaves keeps its steady half.
            var shown = 0f
            for (k in scene.roofShown.indices) {
                if (scene.roofShown[k] < 0.1f) continue
                val r = map.roofs[k]; val m = EAVES + 0.5f
                if (v.x > r.x - m && v.x < r.x + r.w + m && v.y > r.y - m && v.y < r.y + r.h + m) {
                    under = true
                    if (RaidScene.deepInside(v.x, v.y, r.x.toFloat(), r.y.toFloat(), (r.x + r.w).toFloat(), (r.y + r.h).toFloat())) shown = scene.roofShown[k]
                    break
                }
            }
            if (!under) continue
            sprites.opacity = COVERED_OPACITY * v.seen * (1f - shown); sprites.lift = if (a.hostileTo(p)) HOSTILE_LIFT * v.seen else 0f
            people.draw(v, sprites)
            any = true
        }
        sprites.opacity = 1f; sprites.lift = 0f
        if (any) sprites.flush()
    }

    private fun crowns(tiles: IntArray, art: Array<Sprite>, height: Float, parallax: Float, clear: Float, faintest: Float = SCRUB_FAINTEST) {
        for (n in tiles) crown(n % map.w + 0.5f, n / map.w + 0.5f, scatter(n), art, height, parallax, clear, 1f, faintest)
    }

    /** What grows beyond the edge: reeds, bushes and trees by chance, thicker further out, and none on a road that runs on. */
    private fun outsideCrowns() {
        for (trees in 0..1) for (ty in floor(top).toInt() - 1..floor(top + viewH).toInt() + 1) for (tx in floor(left).toInt() - 1..floor(left + viewW).toInt() + 1) {
            if (tx in 0 until map.w && ty in 0 until map.h) continue
            val seed = scatter(tx * 7919 + ty * 104729 + 17); val pick = scatter(tx * 15731 + ty * 789221 + 5)
            if ((pick < 0.5f) != (trees == 1)) continue
            val dist = hypotF(max(max(-tx - 0.5f, tx + 0.5f - map.w), 0f), max(max(-ty - 0.5f, ty + 0.5f - map.h), 0f))
            if (seed > 0.22f + 0.33f * smooth(dist / 7f)) continue
            val r = scatter(tx * 3571 + ty * 27644437 + 11)
            val x = tx + 0.2f + 0.6f * r; val y = ty + 0.2f + 0.6f * ((r * 13f) % 1f)
            if (EdgePath.ALL.any { x > it.x0 - 1.2f && x < it.x1 + 1.2f && y > it.y0 - 1.2f && y < it.y1 + 1.2f }) continue
            val dark = 1f - OUTSIDE_DARK * smooth(dist / OUTSIDE)
            if (trees == 1) crown(x, y, r, treeCrowns, CROWN_HEIGHT, CROWN_PARALLAX, TREE_CLEAR, dark, TREE_FAINTEST)
            else crown(x, y, r, if (pick < 0.7f) bushCrowns else reedCrowns, BUSH_HEIGHT, 0f, 0.9f, dark, SCRUB_FAINTEST)
        }
    }

    /** Crowns on the last two tiles of the map are smaller, so they do not hang three tiles inward over the road and its lorries. */
    private fun edgeScale(x: Float, y: Float): Float {
        val e = min(min(x, map.w - x), min(y, map.h - y))
        return if (e < 0f) 1f else BORDER_CROWN + (1f - BORDER_CROWN) * smooth(e - BORDER_TILES)
    }

    private fun smooth(t: Float): Float { val k = t.coerceIn(0f, 1f); return k * k * (3f - 2f * k) }

    private fun crown(x: Float, y: Float, r: Float, art: Array<Sprite>, height: Float, parallax: Float, clear: Float, dark: Float, faintest: Float) {
        if (!inView(x, y, 3f)) return
        // Leaves thin out over the player, and stir in the wind.
        var d = Float.MAX_VALUE
        for (k in 0 until focusCount) d = min(d, hypotF(x - focus[k * 2], y - focus[k * 2 + 1]))
        sprites.opacity = faintest + (1f - faintest) * ((d - clear * 0.6f) / (clear * 0.7f)).coerceIn(0f, 1f)
        // A gust crosses the map downwind, so neighbouring crowns lean one after another; each also flutters on its own.
        val gust = Wind.gust(time - (x * Wind.DIR_X + y * Wind.DIR_Y) * 0.35f)
        val push = windStrength * (0.25f + 0.75f * gust)
        val flutter = sin(time * (1.7f + r) + x * 3.1f + y * 1.7f) * (0.015f + 0.03f * windStrength)
        val a = r * 6.28f + sin(time * (0.9f + r * 0.5f) + x) * (0.015f + 0.05f * push)
        sprites.draw(
            art[(r * 97f).toInt() % art.size],
            x + (x - scene.camera.x) * parallax + Wind.DIR_X * push * 0.11f + flutter,
            y + (y - scene.camera.y) * parallax + Wind.DIR_Y * push * 0.11f + flutter * 0.6f,
            cos(a), sin(a), (0.88f + 0.24f * ((r * 7.13f) % 1f) * (1f + 0.04f * push)) * edgeScale(x, y), height, tint = (0.9f + 0.2f * ((r * 3.7f) % 1f)) * dark,
        )
    }

    private fun decal(x: Float, y: Float, a: Float, hw: Float, hh: Float, kind: Float, seed: Float, strength: Float, progress: Float, r: Float, g: Float, b: Float) =
        quads.add(x, y, cos(a), sin(a), hw, hh, kind, seed, strength, progress, 0f, 0f, r, g, b, 0f, 0f, 0f, 0f, 0f)

    private fun drawDecals() {
        decalShader.use(); view(decalShader); decalShader.texture("uNoise", 3, noise)
        quads.draw()
    }

    private fun marks(world: World) {
        for (i in 0 until map.extracts.size) {
            val e = map.extracts[i]
            if (!inView(e.x + e.w / 2, e.y + e.h / 2, max(e.w, e.h))) continue
            // Signal yellow when you can leave here, weathered chalk when you cannot. A paid way out is chalked without the bar: it
            // is not shut, it wants money, and the bar across a pier read as a burnt-out streak.
            val open = world.extractOpen(e)
            decal(
                e.x + e.w / 2, e.y + e.h / 2, 0f, e.w / 2, e.h / 2, Effects.MARK_ZONE, i.toFloat(), if (open) 1f else CLOSED_MARK, if (open || e.kind == ExtractKind.PAID) 0f else 1f,
                if (open) 0.686f else 0.62f, if (open) 0.645f else 0.62f, if (open) 0.042f else 0.55f,
            )
        }
        val d = scene.effects.marks.data
        scene.effects.marks.each { i ->
            val age = d[i + 11]
            val strength = d[i + 10] * (if (d[i] == Effects.MARK_FOOT) (1f - age / FOOT_SEC).coerceIn(0f, 1f) else 1f)
            if (strength > 0f && inView(d[i + 1], d[i + 2], d[i + 4])) {
                val left = 1f - (age / Effects.POOL_GROW_SEC).coerceIn(0f, 1f)
                decal(d[i + 1], d[i + 2], d[i + 3], d[i + 4], d[i + 5], d[i], d[i + 9], strength, 1f - left * left * left, d[i + 6], d[i + 7], d[i + 8])
            }
        }
        drawDecals()
    }

    /** Spent cases and chips: small solid things that catch the light. */
    private fun solids() {
        val d = scene.effects.cases.data
        scene.effects.cases.each { i ->
            // An unused slot has no age and no height.
            if (d[i] <= 0f && d[i + 3] + d[i + 10] > 0f && inView(d[i + 1], d[i + 2], 0.2f)) {
                val shell = d[i + 9] > 0.5f; val size = 1f + d[i + 3] * 0.25f
                decal(
                    d[i + 1], d[i + 2], d[i + 7], (if (shell) 0.055f else 0.042f) * size, (if (shell) 0.021f else 0.013f) * size, Effects.MARK_SOLID, 0f, 1f, 0.82f,
                    if (shell) 0.32f else 0.50f, if (shell) 0.05f else 0.33f, if (shell) 0.03f else 0.11f,
                )
            }
        }
        val q = scene.effects.particles.data
        scene.effects.particles.each { i ->
            if (q[i] > 0f && q[i + 14] == Effects.CHIP) decal(q[i + 2], q[i + 3], q[i + 15], q[i + 8] * 1.4f, q[i + 8], Effects.MARK_SOLID, 0f, min(1f, q[i] * 4f), 0.1f, q[i + 10], q[i + 11], q[i + 12])
        }
        drawDecals()
    }

    // ---- Mask: sun shadow heights, sight, contact shade ----------------------------------------------------------

    private fun drawMask(world: World) {
        mask.begin()
        glEnable(GL_BLEND); glBlendEquation(GL_MAX)
        if (sunX != 0f || sunY != 0f) {
            edges(0, scene.field.indoorFrom)
            for (i in 0 until map.roofs.size) { val r = map.roofs[i]; roofShade(r, r.x + ROOM_IN, r.y + ROOM_IN, r.x + r.w - ROOM_IN, r.y + r.h - ROOM_IN, 1f, 0f, 0f) }
            roofShadeShader.use(); view(roofShadeShader); quads.draw()
            daylight()
            edges(scene.field.indoorFrom, scene.field.edges.size / 5)
            props(world)
            casters(world)
        }
        // Contact shade under people.
        for (i in 0 until world.actors.size) {
            val v = scene.actors.of(world.actors[i])
            val shown = if (v.foundDead) 1f else v.seen
            if (shown > 0f && inView(v.x, v.y, 1f)) {
                val alive = v.actor.alive; val slide = (v.deadFor * 3f).coerceIn(0f, 1f)
                quads.add(if (alive) v.x else v.chestX(slide), if (alive) v.y else v.chestY(slide), if (alive) CONTACT_HALF else CONTACT_HALF_DEAD, CONTACT_SHADE * shown, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
            }
        }
        blobShader.use(); view(blobShader); quads.draw()
        val p = scene.actors.of(world.player)
        sightShader.use(); frame(sightShader)
        sightShader.set("uEye", p.x, p.y, RaidScene.sightRange(world.mood) + SIGHT_FADE)
        sightShader.texture("uPolar", 0, sightTexture)
        full()
        glBlendEquation(GL_FUNC_ADD)
    }

    private fun frame(p: Program) = p.set("uFrame", left, top, viewW, viewH)
    private fun full() { glBindVertexArray(empty[0]); glDrawArrays(GL_TRIANGLES, 0, 3) }

    private fun edges(from: Int, to: Int) {
        val e = scene.field.edges
        for (n in from until to) {
            val i = n * 5
            val height = e[i + 4]
            val x0 = min(e[i], e[i + 2]) + min(0f, sunX * height); val y0 = min(e[i + 1], e[i + 3]) + min(0f, sunY * height)
            val x1 = max(e[i], e[i + 2]) + max(0f, sunX * height); val y1 = max(e[i + 1], e[i + 3]) + max(0f, sunY * height)
            if (x1 < left || x0 > left + viewW || y1 < top || y0 > top + viewH) continue
            quads.add(e[i], e[i + 1], e[i + 2], e[i + 3], height, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        }
        shadowShader.use(); view(shadowShader); shadowShader.set("uSun", sunX, sunY)
        quads.draw()
    }

    /** Things that stand in the sun and are not walls: containers and the leaves of doors. */
    private fun props(world: World) {
        for (b in world.boxes) {
            if (b.kind == ContainerKind.GROUND || !inView(b.x, b.y, 3f)) continue
            val h = BOX_SHADOW
            quads.add(b.x - h, b.y - h, b.x + h, b.y - h, BOX_HEIGHT, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
            quads.add(b.x + h, b.y - h, b.x + h, b.y + h, BOX_HEIGHT, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
            quads.add(b.x + h, b.y + h, b.x - h, b.y + h, BOX_HEIGHT, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
            quads.add(b.x - h, b.y + h, b.x - h, b.y - h, BOX_HEIGHT, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        }
        for (d in scene.doors) {
            if (!inView(d.hingeX, d.hingeY, 2f)) continue
            quads.add(d.hingeX, d.hingeY, d.hingeX + cos(d.angle), d.hingeY + sin(d.angle), DOOR_HEIGHT, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        }
        if (quads.count == 0) return
        shadowShader.use(); view(shadowShader); shadowShader.set("uSun", sunX, sunY)
        quads.draw()
    }

    private fun roofShade(r: Roof, x0: Float, y0: Float, x1: Float, y1: Float, solid: Float, dx: Float, dy: Float) =
        quads.add(x0, y0, x1, y1, ROOF_SHADE, solid, dx, dy, r.x + ROOM_IN, r.y + ROOM_IN, r.x + r.w - ROOM_IN, r.y + r.h - ROOM_IN, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)

    /** Sun that comes in at windows and open doors, as bright patches on the floor. */
    private fun daylight() {
        for (n in 0 until openings.size / 6) {
            val i = n * 6
            val nx = openings[i + 2]; val ny = openings[i + 3]; val door = openings[i + 4].toInt()
            if (nx * -sunX + ny * -sunY < 0.05f || door >= 0 && !scene.doors[door].door.open) continue
            val r = map.roofs[openings[i + 5].toInt()]
            val sill = if (door >= 0) 0f else SILL
            val cx = openings[i] + 0.5f + sunX * sill; val cy = openings[i + 1] + 0.5f + sunY * sill
            if (!inView(cx, cy, 8f)) continue
            val hx = if (nx == 0f) 0.46f else 0f; val hy = if (ny == 0f) 0.46f else 0f
            roofShade(r, cx - hx, cy - hy, cx + hx, cy + hy, 0f, sunX * (LINTEL - sill), sunY * (LINTEL - sill))
        }
        // The big halls have no windows to speak of: their rooflights lay pools of daylight on the floor, so they read when the power is off.
        for (r in map.roofs) {
            val pools = ROOFLIGHTS[r.name?.lowercase().orEmpty()] ?: continue
            if (!inView(r.x + r.w / 2f, r.y + r.h / 2f, max(r.w, r.h).toFloat())) continue
            for (k in pools.indices step 2) {
                val cx = r.x + r.w * pools[k]; val cy = r.y + r.h * pools[k + 1]
                roofShade(r, cx - ROOFLIGHT_HALF, cy - ROOFLIGHT_HALF * 0.7f, cx + ROOFLIGHT_HALF, cy + ROOFLIGHT_HALF * 0.7f, 0f, sunX * ROOFLIGHT_HEIGHT, sunY * ROOFLIGHT_HEIGHT)
            }
        }
        if (quads.count == 0) return
        glBlendEquation(GL_MIN); glColorMask(true, false, false, false)
        roofShadeShader.use(); view(roofShadeShader); quads.draw()
        glColorMask(true, true, true, true); glBlendEquation(GL_MAX)
    }

    private fun caster(x: Float, y: Float, height: Float, width: Float, kind: Float, crown: Float, seed: Float) =
        quads.add(x, y, height, width, kind, crown, seed, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)

    private fun casters(world: World) {
        for (i in 0 until world.actors.size) {
            val v = scene.actors.of(world.actors[i])
            if (v.seen < 0.5f || !inView(v.x, v.y, 6f)) continue
            // A body on the ground is low, but it is not weightless.
            if (!v.actor.alive) { val slide = (v.deadFor * 3f).coerceIn(0f, 1f); caster(v.x + v.fallX * slide, v.y + v.fallY * slide, DEAD_HEIGHT, 1f, 0f, 0f, 0f); continue }
            caster(v.x, v.y, if (v.actor.gait == Gait.CREEP) 1.05f else 1.75f, 1f, 0f, 0f, 0f)
        }
        for (n in trees) {
            val x = n % map.w + 0.5f; val y = n / map.w + 0.5f
            if (inView(x + sunX * CROWN_HEIGHT, y + sunY * CROWN_HEIGHT, 2f)) caster(x, y, 0f, 1.45f * edgeScale(x, y), 1f, CROWN_HEIGHT, scatter(n))
        }
        for (low in arrayOf(bushes, reedTiles)) for (n in low) {
            val x = n % map.w + 0.5f; val y = n / map.w + 0.5f
            if (inView(x, y, 3f)) caster(x, y, 0f, 0.75f, 1f, BUSH_HEIGHT, scatter(n))
        }
        casterShader.use(); view(casterShader); casterShader.set("uSun", sunX, sunY); casterShader.texture("uNoise", 3, noise)
        quads.draw()
    }

    // ---- Light, compose, overlay ---------------------------------------------------------------------------------

    private fun drawLights() {
        // Nothing lit and the picture already black: nothing to clear.
        if (lightCount == 0 && lightClean && !RenderConfig.baseline) return
        light.begin()
        lightClean = lightCount == 0
        if (lightCount == 0) return
        glBlendFunc(GL_ONE, GL_ONE)
        for (n in 0 until lightCount) {
            val i = n * 10
            val side = lights[i + 3] * 2f
            GlStats.fillLights += min(side, viewW) * min(side, viewH)
            quads.add(
                lights[i], lights[i + 1], lights[i + 2], lights[i + 3], lights[i + 4], lights[i + 5], lights[i + 6], (n + 0.5f) / MAX_LIGHTS,
                lights[i + 7], lights[i + 8], lights[i + 9], 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
            )
        }
        lightShader.use(); view(lightShader); lightShader.set("uScale", 1f / LIGHT_RANGE); lightShader.texture("uPolar", 0, lampTexture)
        quads.draw()
    }

    private fun compose(world: World) {
        val m = world.mood
        // Less than full size: compose into a smaller picture and stretch it over the window afterwards.
        val stretch = if (dyn < 1f) (small ?: Target(w, h, GL_RGBA8).also { small = it }).also { it.scale = dyn } else null
        if (stretch != null) stretch.bind() else { glBindFramebuffer(GL_FRAMEBUFFER, 0); glViewport(0, 0, w, h) }
        glDisable(GL_BLEND)
        val c = composeShader
        c.use(); frame(c); mapSize(c)
        c.texture("uAlbedo", 0, surface.textures[0]); c.texture("uSurface", 1, surface.textures[1]); c.texture("uMisc", 2, surface.textures[2])
        c.texture("uNoise", 3, noise); c.texture("uLight", 4, light.textures[0]); c.texture("uDir", 5, light.textures[1])
        c.texture("uMask", 6, mask.textures[0]); c.texture("uMap", 7, mapTexture)
        c.set("uSky", sky[0], sky[1], sky[2]); c.set("uKey", key[0], key[1], key[2]); c.set("uMistColor", mist[0], mist[1], mist[2])
        val rise = sunSlope(m); val n = 1f / sqrt(m.keyFromX * m.keyFromX + m.keyFromY * m.keyFromY + rise * rise)
        c.set("uToSun", m.keyFromX * n, m.keyFromY * n, rise * n)
        when (m.weather) {
            Weather.FRET -> c.set("uMist", 0.10f, 0.97f, 3f, 13f)
            Weather.RAIN -> c.set("uMist", 0.05f, 0.24f, 5f, 24f)
            Weather.NIGHT -> c.set("uMist", 0.04f, 0.22f, 4f, 20f)
            Weather.HAZE, Weather.DUSK -> c.set("uMist", 0.02f, 0.13f, 7f, 26f)
        }
        val e = scene.effects; val p = world.player
        val frac = p.health.total / p.health.maxTotal
        val pulse = if (p.alive && frac < LOW_HEALTH) ((LOW_HEALTH - frac) / LOW_HEALTH).coerceIn(0.2f, 1f) else 0f
        c.set("uHurt", cos(e.hurtAngle), sin(e.hurtAngle), e.hurt, pulse)
        val v = scene.actors.of(p)
        c.set("uEye", v.x, v.y, 0f)
        c.set("uCloud", cloudShade(m)); c.set("uGlint", glint(m)); c.set("uWindDir", Wind.DIR_X, Wind.DIR_Y)
        beatPhase += frameDt * (1.1f + 0.9f * pulse)
        c.set("uBeat", beatPhase - floor(beatPhase))
        var roofOpen = 0f
        for (shown in scene.roofShown) roofOpen = max(roofOpen, 1f - shown)
        c.set("uCrown", CROWN_SEEN + (CROWN_SEEN_INDOORS - CROWN_SEEN) * roofOpen)
        c.set("uUnder", when (m.weather) { Weather.NIGHT -> 0.15f; Weather.DUSK -> 0.18f; else -> 0.30f })
        c.set("uTime", time); c.set("uInvScale", LIGHT_RANGE); c.set("uCold", 0.8f)
        c.set("uSoft", if (m.weather == Weather.RAIN) 0.20f else 0.055f); c.set("uFade", min(1f, shownFor / FADE_IN_SEC))
        // Stay half a texel inside the used part, so smoothing never reaches what is outside it.
        if (dyn < 1f) c.set("uDyn", dyn, dyn - 1f / w, dyn - 1f / h) else c.set("uDyn", 1f, 1f, 1f)
        full()
        if (stretch != null) { stretch.blitToWindow(w, h); glViewport(0, 0, w, h) }
        glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
    }

    private fun over(x: Float, y: Float, a: Float, hw: Float, hh: Float, kind: Float, seed: Float, r: Float, g: Float, b: Float, alpha: Float, progress: Float = 0f) =
        quads.add(x, y, cos(a), sin(a), hw, hh, kind, seed, r, g, b, alpha, progress, 0f, 0f, 0f, 0f, 0f, 0f, 0f)

    private fun overlay(world: World, aiming: Boolean) {
        val e = scene.effects
        val p = e.particles.data
        e.particles.each { i ->
            if (p[i] > 0f && p[i + 14] != Effects.CHIP && inView(p[i + 2], p[i + 3], 1f)) {
                val left = p[i] / p[i + 1]
                if (p[i + 14] == Effects.SPARK) over(p[i + 2], p[i + 3], atan2(p[i + 6], p[i + 5]), 0.018f * hypotF(p[i + 5], p[i + 6]) + 0.03f, 0.018f, Effects.SPARK, 0f, p[i + 10], p[i + 11], p[i + 12], left)
                else over(p[i + 2], p[i + 3], p[i + 15], p[i + 8], p[i + 8], p[i + 14], p[i + 15], p[i + 10], p[i + 11], p[i + 12], p[i + 13] * left, 1f - left)
            }
        }
        val t = e.tracers.data
        e.tracers.each { i ->
            if (t[i] > 0f) {
                val dx = t[i + 3] - t[i + 1]; val dy = t[i + 4] - t[i + 2]; val left = t[i] / Effects.TRACER_SEC
                if (t[i + 5] > 0.5f) {
                    // A pellet is a short streak running along its line, not the whole line at once.
                    val len = hypotF(dx, dy); val head = len * (1f - left); val tail = max(0f, head - PELLET_LEN)
                    val mid = (head + tail) / 2f / max(len, 0.001f)
                    over(t[i + 1] + dx * mid, t[i + 2] + dy * mid, atan2(dy, dx), (head - tail) / 2f + 0.03f, 0.03f, STREAK, 0f, 1f, 0.70f, 0.32f, 0.8f * min(1f, left * 3f))
                    return@each
                }
                over((t[i + 1] + t[i + 3]) / 2, (t[i + 2] + t[i + 4]) / 2, atan2(dy, dx), hypotF(dx, dy) / 2 + 0.05f, 0.045f, STREAK, 0f, 1f, 0.70f, 0.32f, 0.85f * left * left)
            }
        }
        val f = e.flashes.data
        e.flashes.each { i ->
            if (f[i] > 0f) {
                val k = f[i] / Effects.FLASH_SEC; val s = f[i + 4] * (0.75f + 0.25f * k)
                val len = f[i + 6]; val wid = f[i + 7]
                over(f[i + 1] + cos(f[i + 3]) * 0.55f * s * len, f[i + 2] + sin(f[i + 3]) * 0.55f * s * len, f[i + 3], 0.68f * s * len, 0.42f * s * wid, FLASH, f[i + 5] * 40f, 1f, 1f, 1f, k)
            }
        }
        if (world.player.alive) reticle(world, aiming)
        noticed(world); edge(world); streaks()
        overShader.use(); view(overShader)
        overShader.texture("uNoise", 3, noise); overShader.texture("uLight", 4, light.textures[0]); overShader.texture("uMask", 6, mask.textures[0])
        overShader.set("uSky", sky[0], sky[1], sky[2]); overShader.set("uKey", key[0], key[1], key[2]); overShader.set("uInvScale", LIGHT_RANGE); overShader.set("uDyn", dyn)
        quads.draw()
        if (rain <= 0f) return
        rainShader.use(); view(rainShader); frame(rainShader); mapSize(rainShader)
        rainShader.set("uTime", time); rainShader.set("uAmount", rain); rainShader.set("uTint", 0.72f, 0.80f, 0.84f); rainShader.texture("uMap", 7, mapTexture)
        rainShader.texture("uSurface", 1, surface.textures[1]); rainShader.texture("uMisc", 2, surface.textures[2]); rainShader.set("uDyn", dyn)
        var open = 0f
        for (shown in scene.roofShown) open = max(open, 1f - shown)
        rainShader.set("uInside", open)
        one.drawCorners(RAIN_DROPS)
    }

    /** The ring is as wide as the shot can stray at that distance. */
    private fun reticle(world: World, aiming: Boolean) {
        val e = scene.effects
        val v = scene.actors.of(world.player)
        val far = min(RETICLE_DISTANCE, scene.grid.free(v.x, v.y, v.aim, RETICLE_DISTANCE + 1f))
        val x = v.x + cos(v.aim) * far; val y = v.y + sin(v.aim) * far
        val r = max(0.17f, tan(world.spreadDeg(world.player) * PI_F / 180f) * far + 0.08f)
        val a = if (aiming) 0.75f else 0.28f
        over(x, y, v.aim, r, r, RING, RETICLE_LINE / r, CHALK_R, CHALK_G, CHALK_B, a * (1f - 0.47f * ((r - 0.2f) / 0.5f).coerceIn(0f, 1f)))
        over(x, y, 0f, 0.022f, 0.022f, BAR, 0f, CHALK_R, CHALK_G, CHALK_B, a)
        if (e.hitMarker <= 0f) return
        val k = e.hitMarker / Effects.HIT_SEC
        val s = (if (e.hitKill) 0.26f else 0.19f) + (1f - k) * 0.05f
        if (e.hitHead) over(x, y, 0f, 0.11f + (1f - k) * 0.05f, 0.11f + (1f - k) * 0.05f, RING, 0.05f, 0.96f, 0.80f, 0.36f, k)
        for (n in 0 until 4) {
            val d = PI_F / 4f + n * PI_F / 2f
            val hx = x + cos(d) * s; val hy = y + sin(d) * s
            when {
                e.hitKill -> over(hx, hy, d, 0.12f, 0.024f, BAR, 0f, 0.80f, 0.16f, 0.16f, minOf(1f, k * 1.6f))
                e.hitArmor -> over(hx, hy, d, 0.07f, 0.034f, BAR, 0f, 0.62f, 0.76f, 0.92f, k)
                e.hitHead -> over(hx, hy, d, 0.10f, 0.024f, BAR, 0f, 0.96f, 0.80f, 0.36f, k)
                else -> over(hx, hy, d, 0.085f, 0.022f, BAR, 0f, CHALK_R, CHALK_G, CHALK_B, k)
            }
        }
    }

    /** In front of someone in sight who has just seen the player: a short bar square to the line between them, as at the screen edge, there until his gun is up. */
    private fun noticed(world: World) {
        val p = scene.actors.of(world.player)
        for (i in 0 until world.actors.size) {
            val v = scene.actors.of(world.actors[i])
            if (v.mark <= 0f || !inView(v.x, v.y, 1f)) continue
            val d = hypotF(p.x - v.x, p.y - v.y)
            // Close to him his body says it: a bar there lies on the shoulder it is meant to point at.
            val fade = ((d - NOTICE_FADE_FROM) / NOTICE_FADE_LEN).coerceIn(0f, 1f)
            if (fade <= 0f) continue
            noticeSpot(world, v, p, d)
            val bx = noticeX; val by = noticeY
            // Two men close together: only the nearer one's bar is drawn, or it reads as a stick between them.
            var shadowed = false
            for (j in 0 until world.actors.size) {
                if (j == i) continue
                val o = scene.actors.of(world.actors[j])
                if (o.mark <= 0f || !inView(o.x, o.y, 1f)) continue
                val od = hypotF(p.x - o.x, p.y - o.y)
                if (od >= d) continue
                noticeSpot(world, o, p, od)
                if (hypotF(noticeX - bx, noticeY - by) < NOTICE_APART) { shadowed = true; break }
            }
            if (shadowed) continue
            val a = atan2(p.y - v.y, p.x - v.x)
            over(bx, by, a + PI_F / 2f, 0.26f, 0.04f, BAR, 0f, CHALK_R, CHALK_G, CHALK_B, 0.65f * v.mark * fade)
        }
    }

    private var noticeX = 0f
    private var noticeY = 0f

    /** Where [v]'s bar stands: in front of him toward the player, pulled in when another man is on that spot, so it is not on his gun. */
    private fun noticeSpot(world: World, v: ActorView, p: ActorView, d: Float) {
        val a = atan2(p.y - v.y, p.x - v.x)
        var reach = NOTICE_AT
        for (k in 0 until world.actors.size) {
            val o = world.actors[k]
            if (o === v.actor || o.isPlayer || !o.alive) continue
            val ov = scene.actors.of(o)
            if (ov.seen <= 0.5f) continue
            if (hypotF(ov.x - (v.x + cos(a) * reach), ov.y - (v.y + sin(a) * reach)) < NOTICE_CROWD) { reach = NOTICE_CROWDED_AT; break }
        }
        val at = min(reach, d * 0.5f)
        noticeX = v.x + cos(a) * at; noticeY = v.y + sin(a) * at
    }

    /** Something heard that cannot be seen: a pulse at the edge of the screen on the side it came from, in the colour of what it was. */
    private fun edge(world: World) {
        val v = scene.actors.of(world.player)
        scene.ripples.each { dir, strength, kind, age ->
            val dx = cos(dir); val dy = sin(dir)
            var k = Float.MAX_VALUE
            if (dx > 0.001f) k = min(k, (left + viewW - EDGE_PRESS - v.x) / dx) else if (dx < -0.001f) k = min(k, (left + EDGE_PRESS - v.x) / dx)
            val kx = k
            if (dy > 0.001f) k = min(k, (top + viewH - EDGE_PRESS - v.y) / dy) else if (dy < -0.001f) k = min(k, (top + EDGE_PRESS - v.y) / dy)
            // The side wall is the one touched when the x limit was not beaten by the y limit.
            val side = k == kx
            val life = age / Tuning.RIPPLE_LIFE_SEC
            val fade = (1f - life) * min(1f, age * 14f)
            val shot = kind == RippleKind.SHOT
            val long = when (kind) { RippleKind.SHOT -> 1.6f; RippleKind.BELL -> 1.3f; RippleKind.BARK -> 0.7f; else -> 0.55f }
            val (r, g, b) = when (kind) {
                RippleKind.SHOT -> EDGE_SHOT; RippleKind.BELL -> EDGE_BELL; RippleKind.BARK -> EDGE_BARK; else -> EDGE_CHALK
            }
            // A flat bar pressed to the screen edge, its middle pushed out toward the sound; louder is thicker.
            val x = v.x + dx * k; val y = v.y + dy * k
            // Flat to the edge it touches, so a heard shot is a bar on the frame and not a tilted scratch; only a shot is made heavier than a step.
            val along = if (shot) (if (side) PI_F / 2f else 0f) else atan2(dy, dx) + PI_F / 2f
            val thick = (0.04f + 0.06f * strength.coerceIn(0f, 1.3f)) * (if (shot) 1.6f else 1f)
            over(x, y, along, long * (0.85f + 0.3f * life), thick, BAR, 0f, r, g, b, 0.7f * min(1f, strength) * fade)
            over(x + dx * thick, y + dy * thick, along, long * 0.45f, thick * 1.1f, BAR, 0f, r, g, b, 0.6f * min(1f, strength) * fade)
            // A shot is one crack: a second bar for the first moment makes it flash where a step only creeps.
            if (shot && age < SHOT_DOUBLE_SEC) over(x - dx * thick * 2f, y - dy * thick * 2f, along, long * 0.6f, thick * 0.7f, BAR, 0f, r, g, b, 0.5f * min(1f, strength) * fade)
        }
    }

    /** The streaks of bullets that went past, long and thin, with a bright core. */
    private fun streaks() {
        val s = scene.effects.streaks.data
        scene.effects.streaks.each { i ->
            if (s[i] > 0f) {
                val k = s[i] / Effects.STREAK_SEC
                over(s[i + 1], s[i + 2], s[i + 3], NEAR_LEN, 0.035f, STREAK, 0f, 1f, 0.9f, 0.62f, k * k * s[i + 4])
            }
        }
    }

    /** The same random number for a tile every time. */
    private fun scatter(n: Int): Float = ((n * 73856093 xor (n * 19349663 ushr 5)) and 0xffff) / 65536f

    companion object {
        // Match art/preview.py, so the game looks like the previews the art was judged by.
        const val SKY_GAIN = 2.6f
        const val DEAD_HEIGHT = 0.3f
        const val BOX_HEIGHT = 0.6f
        const val BOX_SHADOW = 0.4f
        const val DOOR_HEIGHT = 2.0f
        const val MAX_SHADOWERS = 24
        const val PERSON_RADIUS = 0.3f
        const val CARRIER_DIST = 0.9f
        const val CROWN_SEEN = 0.82f
        const val CROWN_SEEN_INDOORS = 0.35f
        const val COVERED_OPACITY = 0.6f
        const val BODY_FOCUS_RANGE = 5f
        const val RETICLE_LINE = 0.006f
        const val KEY_GAIN = 1.7f
        const val LAMP_GAIN = 2.2f
        const val LIGHT_RANGE = 6f
        const val SIGHT_RAYS = 720
        /** The player has not moved if this close to where the rays were cast from. */
        const val SIGHT_STILL = 0.002f
        const val ROW_KEY_STEP = 4_294_967_296L
        const val LAMP_RAYS = 256
        const val MAX_LIGHTS = 12
        const val SIGHT_RANGE = 40f
        const val SIGHT_FADE = 3f
        /** Rays run this far into a wall tile, so the near face and the top of the wall are lit. */
        const val WALL_SINK = 0.6f
        const val LAMP_HEIGHT = 1.9f
        const val TORCH_COS = 0.90f
        const val HOSTILE_LIFT = 0.33f
        /** The player himself stands out from the ground a little, in every mood. */
        const val OWN_LIFT = 0.15f
        const val BODY_LIFT_NIGHT = 0.15f
        const val CROWN_HEIGHT = 4.2f
        const val BUSH_HEIGHT = 0.8f
        const val CROWN_PARALLAX = 0.022f
        const val ROOF_HEIGHT = 3.4f
        const val ROOF_HOLE_R = 5.5f
        const val ROOF_PARALLAX = 0.012f
        const val EAVES = 0.4f
        /** Leaves thin out this far round the player, a box in reach, an exit, and at least as far as this: the faintest a crown gets over them. */
        const val TREE_CLEAR = 2.6f
        const val TREE_FAINTEST = 0.10f
        const val SCRUB_FAINTEST = 0.32f
        const val EXIT_CLEAR_NEAR = 14f
        /** A closed exit is chalked at nearly full strength, with a bar across it. */
        const val CLOSED_MARK = 0.85f
        /** How much loot that is not within reach stands out from the ground. */
        const val BOX_LIFT = 0.2f
        /** A coat was the biggest thing on the floor; drawn at this share of its size it is still the biggest of the loose things. */
        const val JACKET_SCALE = 0.75f
        /** Beyond the edge of the map it gets darker by this much over this many tiles. The chunk shader has the same two numbers. */
        const val OUTSIDE_DARK = 0.6f
        const val OUTSIDE = 14f
        /** How far the marsh outside creeps in over the border. */
        const val MARSH_IN = 0.6f
        /** Where a hall's rooflights stand, as fractions of the roof: x, y for each. */
        private val ROOFLIGHTS = mapOf("cannery" to floatArrayOf(0.22f, 0.55f, 0.5f, 0.3f, 0.78f, 0.62f), "cold store" to floatArrayOf(0.3f, 0.35f, 0.62f, 0.7f, 0.82f, 0.4f))
        private const val ROOFLIGHT_HALF = 1.5f
        private const val ROOFLIGHT_HEIGHT = 1.6f
        const val BORDER_TILES = 2f
        const val BORDER_CROWN = 0.75f
        const val LAMP_FADE_SEC = 0.5f
        /** The soft shade under a person, as half size in tiles and strength; a body, drawn smaller, has a smaller one. */
        const val CONTACT_HALF = 0.9f
        const val CONTACT_HALF_DEAD = 0.82f
        const val CONTACT_SHADE = 1f
        const val EDGE_PRESS = 0.5f
        const val NOTICE_AT = 1.35f
        /** The bar is gone when he is nearer than this, and full from this much further: close, his body says it. */
        const val NOTICE_FADE_FROM = 1.8f
        const val NOTICE_FADE_LEN = 0.8f
        /** Another man this close to the bar's place shortens it to [NOTICE_CROWDED_AT]; two bars closer than [NOTICE_APART] leave the nearer man's. */
        const val NOTICE_CROWD = 0.6f
        const val NOTICE_CROWDED_AT = 0.85f
        const val NOTICE_APART = 0.5f
        const val SHOT_DOUBLE_SEC = 0.3f
        /** The roof shades everything below this. Just under the wall tops, which stay in the sun. */
        const val ROOF_SHADE = 2.8f
        const val ROOM_IN = 0.5f
        const val SILL = 1.0f
        const val LINTEL = 2.1f
        const val FOOT_SEC = 45f
        const val LOW_HEALTH = 0.4f
        const val FADE_IN_SEC = 0.7f
        const val RETICLE_DISTANCE = 5f
        const val EDGE_IN = 0.9f
        const val NEAR_LEN = 2.4f
        const val PELLET_LEN = 0.9f
        /** Not Lamp orange: warm means somebody is there and can be seen; this is only a sound. */
        val EDGE_SHOT = Triple(CHALK_R, CHALK_G, CHALK_B)
        val EDGE_BELL = Triple(0.98f, 0.88f, 0.52f)
        val EDGE_BARK = Triple(0.74f, 0.84f, 0.92f)
        val EDGE_CHALK = Triple(CHALK_R, CHALK_G, CHALK_B)
        const val RAIN_DROPS = 900
        const val NOISE = 256
        const val BLACK_R = 0.043f; const val BLACK_G = 0.059f; const val BLACK_B = 0.063f
        const val CHALK_R = 0.894f; const val CHALK_G = 0.902f; const val CHALK_B = 0.875f
        // Overlay kinds, see Shaders.OVER_F.
        const val STREAK = 0f
        const val FLASH = 1f
        const val RING = 3f
        const val BAR = 4f
        const val STREAM = 0
        const val RAYS = 1
        const val SURFACE = 2
        const val MASK = 3
        const val LIGHT = 4
        const val COMPOSE = 5
        const val OVERLAY = 6
        val PASSES = arrayOf("stream", "rays", "surface", "mask", "light", "compose", "overlay")
    }
}

fun srgbToLinear(c: Float): Float = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

/** Tiling noise, [n] square, RGBA: two smooth fields, white noise, and a third smooth field. Smooth ones are centred on 128. */
fun noisePixels(n: Int): ByteArray {
    val rng = Random(41)
    val out = ByteArray(n * n * 4)
    for (channel in intArrayOf(0, 1, 3)) {
        val sum = FloatArray(n * n)
        var cells = 4; var weight = 1f
        while (cells <= n / 2) {
            val grid = FloatArray(cells * cells) { rng.nextFloat() - 0.5f }
            val size = n / cells
            for (y in 0 until n) for (x in 0 until n) {
                val gx = x / size; val gy = y / size
                val fx = (x % size + 0.5f) / size; val fy = (y % size + 0.5f) / size
                val sx = fx * fx * (3 - 2 * fx); val sy = fy * fy * (3 - 2 * fy)
                val x1 = (gx + 1) % cells; val y1 = (gy + 1) % cells
                sum[y * n + x] += weight * lerp(lerp(grid[gy * cells + gx], grid[gy * cells + x1], sx), lerp(grid[y1 * cells + gx], grid[y1 * cells + x1], sx), sy)
            }
            cells *= 2; weight *= 0.55f
        }
        val peak = sum.maxOf { abs(it) }
        for (i in sum.indices) out[i * 4 + channel] = (127.5f + sum[i] / peak * 127.5f).toInt().toByte()
    }
    for (i in 0 until n * n) out[i * 4 + 2] = rng.nextInt(256).toByte()
    return out
}
