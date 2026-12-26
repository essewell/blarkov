package com.blarkov.game.audio

import com.blarkov.game.core.Actor
import com.blarkov.game.core.Catalog
import com.blarkov.game.core.BarkKind
import com.blarkov.game.core.Category
import com.blarkov.game.core.ContainerKind
import com.blarkov.game.core.DeathFall
import com.blarkov.game.core.Faction
import com.blarkov.game.core.Fx
import com.blarkov.game.core.Gait
import com.blarkov.game.core.Load
import com.blarkov.game.core.Mood
import com.blarkov.game.core.Part
import com.blarkov.game.core.RaidStatus
import com.blarkov.game.core.Surface
import com.blarkov.game.core.World
import com.blarkov.game.core.dist
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Turns [World.fx] into sound. The game thread calls [consume] once per simulation step; everything here is a decision
 * (which cue, how loud, where, how muffled, what to duck); the mixing happens on the audio thread. Cues that do not
 * exist yet are skipped (and logged once). See docs/SOUND.md for the rules this follows.
 */
class RaidAudio(
    output: AudioOut,
    private val cues: Cues,
    private val haptics: HapticOut,
    private val world: World,
    seed: Int = 7,
    /** Debug builds only: gets one line per event (what, where, how far, how many walls) and one when an event made no sound. */
    private val trace: ((String) -> Unit)? = null,
) {
    private class Counting(val inner: AudioOut) : AudioOut by inner {
        var plays = 0
        override fun play(cue: CueDef, gain: Float, pan: Float, lowpassHz: Float, send: Float, pitch: Float, delaySec: Float, startSec: Float, fadeInSec: Float, loop: Boolean, side: Int): Int {
            plays++
            return inner.play(cue, gain, pan, lowpassHz, send, pitch, delaySec, startSec, fadeInSec, loop, side)
        }
        override fun playMusic(cue: CueDef, loop: Boolean, fadeSec: Float) { plays++; inner.playMusic(cue, loop, fadeSec) }
    }
    private val counting = if (trace != null) Counting(output) else null
    private val out: AudioOut = counting ?: output
    private val rng = Random(seed)
    private val map = world.map
    private val occ = Occlusion(map)

    // ── cue families, looked up once and remembered ──
    private val gunShot = CueTable(cues, 21) { "gun.${G[it / 3]}.shot.${V[it % 3]}" }
    private val gunReload = CueTable(cues, 35) { "gun.${G[it / 5]}.reload.${CueNames.RELOAD_STEPS[it % 5]}" }
    private val gunDry = CueTable(cues, 7) { "gun.${G[it]}.dry" }
    private val gunSelect = CueTable(cues, 7) { "gun.${G[it]}.select" }
    private val distGun = CueTable(cues, 4) { "dist.gun.${CueNames.DIST_GUNS[it]}" }
    private val step = CueTable(cues, 21) { "step.${CueNames.SURFACES[it / 3]}.${CueNames.GAITS[it % 3]}" }
    private val gearStep = CueTable(cues, 9) { "gear.step.${CueNames.LOADS[it / 3]}.${CueNames.GAITS[it % 3]}" }
    private val caseDrop = CueTable(cues, 30) { "case.${CueNames.CALIBERS[it / 5]}.${CueNames.CASE_SURFACES[it % 5]}" }
    private val impact = CueTable(cues, 7) { "impact.${CueNames.SURFACES[it]}" }
    private val ricochet = CueTable(cues, 3) { "impact.${RICO[it]}.rico" }
    private val whiz = CueTable(cues, 3) { "miss.whiz.${CueNames.WHIZ[it]}" }
    private val bodyHit = CueTable(cues, 4) { "body.hit.${CueNames.PARTS[it]}" }
    private val bodyFall = CueTable(cues, 9) { "body.fall.${CueNames.FALLS[it / 3]}.${CueNames.FALL_SURFACES[it % 3]}" }
    private val bodyGear = CueTable(cues, 2) { "body.gear.${if (it == 0) "light" else "heavy"}" }
    private val door = CueTable(cues, 8) { "door.${CueNames.DOOR_ACTIONS[it / 2]}.${CueNames.DOOR_MATERIALS[it % 2]}" }
    private val boxOpen = CueTable(cues, 9) { "box.open.${CueNames.BOXES[it]}" }
    private val boxClose = CueTable(cues, 9) { "box.close.${CueNames.BOXES[it]}" }
    private val rustle = CueTable(cues, 4) { "search.rustle.${CueNames.RUSTLES[it]}" }
    private val reveal = CueTable(cues, 4) { "search.reveal.${CueNames.REVEALS[it]}" }
    private val itemDrop = CueTable(cues, 7) { "item.drop.${CueNames.ITEM_CLASSES[it]}" }
    private val medLoop = CueTable(cues, 3) { "med.${CueNames.MEDS[it]}.loop" }
    private val medDone = CueTable(cues, 3) { "med.${CueNames.MEDS[it]}.done" }
    private val voice = CueTable(cues, 54) { "voice.${CueNames.VOICES[it / 9]}.${CueNames.BARKS[it % 9]}" }
    private val keeperDeath = CueTable(cues, 1) { "voice.keeper.death" }
    private val keeperVoice = CueTable(cues, 3) { "voice.keeper.${KEEPER_SOUNDS[it]}" }
    private val wheelTurn by lazy { cues.find("sluice.wheel.turn") }
    private val wheelDone by lazy { cues.find("sluice.wheel.done") }
    private val bellFar by lazy { cues.find("bell.hand.far") }
    private val uiHit = CueTable(cues, 4) { "ui.hit.${CueNames.HITS[it]}" }
    private val armor by lazy { cues.find("body.armor") }
    private val playerHurtCue by lazy { cues.find("body.player.hurt") }
    private val heartBeat by lazy { cues.find("heart.beat") }
    private val breathLight by lazy { cues.find("voice.breath.light") }
    private val breathWinded by lazy { cues.find("voice.breath.winded") }
    private val bell by lazy { cues.find("bell.hand") }
    private val sluiceOpenCue by lazy { cues.find("sluice.open") }
    private val powerOnCue by lazy { cues.find("power.on") }
    private val medCancel by lazy { cues.find("med.cancel") }
    private val extractLoop by lazy { cues.find("ui.loop.extract") }
    private val extractDone by lazy { cues.find("raid.extract.done") }

    // ── state ──
    private var px = 0f; private var py = 0f; private var pIn = false
    private var place = Place.ESTUARY
    private var placeTile = -1
    private var bedTimer = 0f
    private var rustleTimer = 0f
    private var ambientTimer = 8f
    private var shotDose = 0f
    private var sinceRing = 99f
    private var sluiceOpened = false
    private var sluiceAt = 0f to 0f
    private var deployed = false
    private var last3 = false
    private var endedPlayed = false
    private var extractVoice = 0
    private val healVoices = HashMap<Int, Int>()
    private var heartVoice = 0
    private var breathVoice = 0
    private var breathKind = 0
    private val beds = HashMap<String, Bed>()
    // Beds leave memory when a raid ends; the ones every spawn wants are asked for while the map loads, not at the first frame.
    init { for (n in FIRST_BEDS) if (cues.has(n)) cues.find(n)?.let(out::prepare) }

    private class Bed(val cue: CueDef) { var id = 0; var gain = 0f; var lp = 20000f }

    // ───────────────────────────── per step ─────────────────────────────
    fun consume(w: World, dt: Float) {
        val p = w.player
        px = p.x; py = p.y; pIn = p.indoors
        occ.beginFrame()
        val fx = w.fx
        for (i in 0 until fx.size) traced(w, fx[i])
        drill?.step(this, w, dt)
        if (!deployed) { deployed = true; music("music.deploy") }
        timers(w, p, dt)
    }

    /** One event, with a debug line before it and another if it made no sound. Without [trace] this is just [handle]. */
    private fun traced(w: World, f: Fx) {
        val t = trace
        if (t == null || f is Fx.Tracer || f is Fx.Message) { handle(w, f); return }
        scoped(f.toString().take(TRACE_MAX)) { handle(w, f) }
    }

    /** The engine writes one line per sound; the line after them says which event they were for and where the listener stood. */
    private fun scoped(what: String, block: () -> Unit) {
        val t = trace ?: run { block(); return }
        val before = counting?.plays ?: 0
        seenD = -1f; seenWalls = -1f
        t("begin")
        block()
        val n = (counting?.plays ?: 0) - before
        t("${if (injecting) "drill-event" else "event"} $what plays=$n d=${"%.1f".format(seenD)} walls=${"%.2f".format(seenWalls)} listener=${"%.1f".format(px)},${"%.1f".format(py)}${if (pIn) " in" else " out"}")
    }

    /** What the last decision saw: distance to the source and how many walls were in the way (-1 when it did not look). */
    private var seenD = -1f
    private var seenWalls = -1f

    /** Debug: injects an event as if the simulation had made it. Used by [SoundDrill]. */
    internal fun inject(w: World, f: Fx) = injectCall { traced(w, f) }

    /** Debug: runs something the game would run in one place, as an injected event. */
    internal fun injectCall(block: () -> Unit) { injecting = true; try { block() } finally { injecting = false } }

    internal fun injectNamed(what: String, block: () -> Unit) = injectCall { scoped(what, block) }
    private var injecting = false

    /** Debug: the drill's own actors, so barks and healing find a person to come from. */
    internal val drillActors = HashMap<Int, Actor>()
    internal var drill: SoundDrill? = null

    private fun handle(w: World, f: Fx) {
        when (f) {
            is Fx.Shot -> shot(f)
            is Fx.Eject -> eject(w, f)
            is Fx.Impact -> impactAt(f)
            is Fx.NearMiss -> nearMiss(w, f)
            is Fx.Blood -> blood(f)
            is Fx.Footstep -> footstep(f)
            is Fx.DoorEvent -> doorEvent(f)
            is Fx.BodyFall -> bodyFallAt(f)
            is Fx.ReloadBeat -> reloadBeat(w, f)
            is Fx.HealStart -> healStart(w, f)
            is Fx.HealEnd -> healEnd(w, f)
            is Fx.SearchReveal -> searchReveal(f)
            is Fx.PowerOn -> powerOn(f)
            is Fx.StaminaOut -> staminaOut(w, f)
            is Fx.HitMarker -> hitMarker(f)
            is Fx.PlayerHurt -> playerHurt(f)
            is Fx.DryFire -> dryFire(w)
            is Fx.Bark -> bark(w, f)
            is Fx.Bell -> ringBell(f)
            is Fx.SluiceOpen -> sluiceOpen(f)
            is Fx.ExtractStarted -> { extractLoop?.let { extractVoice = out.play(it, 0.7f, loop = true, fadeInSec = 0.2f) }; haptics.tick() }
            is Fx.ExtractAborted -> { out.stop(extractVoice, 0.2f); extractVoice = 0 }
            is Fx.ExtractFinished -> extractFinished(f)
            is Fx.ItemDropped -> itemDropped(f)
            is Fx.ContainerOpened -> container(f.kind, f.x, f.y, true)
            is Fx.ContainerClosed -> container(f.kind, f.x, f.y, false)
            is Fx.WeaponSwap -> weaponSwap(w, f)
            is Fx.ArmorBroken -> { val a = actor(w, f.actorId); if (a != null) positional(armor, a.x, a.y, 6f, 60f, pitch = 0.8f) }
            else -> {}
        }
    }

    // ───────────────────────────── guns ─────────────────────────────
    private fun aliasIndex(weaponId: String): Int {
        val a = cues.alias(weaponId) ?: return -1
        return G.indexOf(a)
    }

    private fun shot(f: Fx.Shot) {
        val ai = aliasIndex(f.weaponId); if (ai < 0) return
        val own = f.byPlayer
        val d = if (own) 0f else dist(px, py, f.x, f.y)
        var lp = 20000f
        val ver: Int
        var walls = 0f
        if (own) ver = if (f.indoors) INDOOR else NEAR
        else {
            walls = occ.walls(px, py, f.x, f.y, pIn, f.indoors)
            ver = when {
                f.indoors == pIn && pIn -> if (d < INDOOR_RANGE) INDOOR else FAR
                f.indoors == pIn -> if (d < NEAR_RANGE) NEAR else if (d < FAR_RANGE) FAR else DIST
                else -> { lp = if (pIn) 1800f else 2500f; FAR }
            }
            if (ver != DIST) lp = Spatial.combineCutoff(lp, min(Spatial.airCutoff(d), Spatial.wallCutoff(walls * 0.6f)))
        }
        seenD = d; seenWalls = walls
        val cue = (if (ver == DIST) distGun[distClass(ai)] ?: gunShot[ai * 3 + FAR] else gunShot[ai * 3 + ver]) ?: gunShot[ai * 3 + NEAR] ?: return
        val ref = if (ver == INDOOR) cue.refM(6f) else NEAR_REF
        // the near and far files already carry their distance, so the law is gentle for them
        val dg = if (ver == NEAR || ver == FAR) (NEAR_REF / max(d, NEAR_REF)).pow(0.6f) else Spatial.distanceGain(d, ref)
        val g = if (own) OWN_SHOT_GAIN else dg * Spatial.wallGain(walls * 0.6f)
        if (g < 0.003f) return
        val pitch = 1f + (rng.nextFloat() - 0.5f) * 0.02f
        out.play(cue, g, if (own) 0f else Spatial.pan(f.x - px, f.y - py), lp, 0f, pitch, if (own) 0f else min(Spatial.delaySec(d), 1.6f))
        // beds and ambience give way to gunfire; the nearer, the deeper
        val depth = if (own) 0.75f else (1f - 0.45f * Spatial.distanceGain(d, NEAR_REF)).coerceIn(0.5f, 1f)
        if (own || d < 60f) out.duck(Mixer.busMask(Bus.WORLD), depth, 0.01f, 0.25f, 0.7f)
        if (own) {
            haptics.shot(G[ai])
            if (f.indoors) { shotDose += 1f; if (shotDose >= 5f && sinceRing > 6f) { earsRing(0.5f); sinceRing = 0f; shotDose = 0f } }
        } else if (d < 6f && walls < 1f) earsRing(1f - d / 6f)
    }

    private fun distClass(ai: Int) = when (G[ai]) { "rook" -> 3; "boar", "heron" -> 2; "harrier", "kestrel" -> 1; else -> 0 }

    /** The short high ring and the muffled world after a shot very close by. */
    private fun earsRing(strength: Float) {
        out.ring(0.025f * strength.coerceIn(0f, 1f), 2.2f)
        out.muffle(2200f, 0.2f, 1.4f)
    }

    private fun dryFire(w: World) { dryFireOf(w.player.weapon?.def?.id ?: return) }

    internal fun dryFireOf(weaponId: String) {
        val ai = aliasIndex(weaponId); if (ai < 0) return
        gunDry[ai]?.let { out.play(it, 0.7f) }
    }

    internal fun soundReady() = out.ready()

    /** The first open-air tile with [surface] underfoot, for the weather drill. */
    internal fun spotOn(w: World, surface: Surface): FloatArray? {
        for (ty in 0 until w.map.h) for (tx in 0 until w.map.w) if (!w.map.indoors(tx + 0.5f, ty + 0.5f) && w.map.surfaceAt(tx + 0.5f, ty + 0.5f) == surface) return floatArrayOf(tx + 0.5f, ty + 0.5f)
        return null
    }

    /** The first tile of the map that [Place.classify] calls [place], for the weather drill; null when the map has none. */
    internal fun spotFor(w: World, place: Place): FloatArray? {
        for (ty in 0 until w.map.h) for (tx in 0 until w.map.w) if (Place.classify(w.map, tx + 0.5f, ty + 0.5f) == place) return floatArrayOf(tx + 0.5f, ty + 0.5f)
        return null
    }

    internal fun mark(label: String) { trace?.invoke("DRILL $label") }

    /** Debug: the drill stood the player somewhere else. */
    internal fun listenAt(w: World, indoors: Boolean) { px = w.player.x; py = w.player.y; pIn = indoors; occ.beginFrame() }

    private fun weaponSwap(w: World, f: Fx.WeaponSwap) {
        val ai = aliasIndex(f.toId); if (ai < 0) return
        val a = actor(w, f.actorId)
        positional(gunSelect[ai], a?.x ?: px, a?.y ?: py, 5f, 25f)
    }

    private fun reloadBeat(w: World, f: Fx.ReloadBeat) {
        val ai = aliasIndex(f.weaponId); if (ai < 0) return
        val cue = gunReload[ai * 5 + f.step.ordinal] ?: return
        if (f.actorId == w.player.id) out.play(cue, 0.8f, pitch = vary(0.015f))
        else positional(cue, f.x, f.y, 4f, 22f, indoorsSource = f.indoors)
    }

    private fun eject(w: World, f: Fx.Eject) {
        val surf = map.surfaceAt(f.x + cos(f.angle) * 0.8f, f.y + sin(f.angle) * 0.8f)
        val cs = when (surf) { Surface.CONCRETE -> 0; Surface.METAL -> 1; Surface.TIMBER -> 2; Surface.GRAVEL -> 3; else -> 4 }
        val cue = caseDrop[f.caliber.ordinal * 5 + cs] ?: return
        // a case takes about a quarter of a second to land
        positional(cue, f.x, f.y, 3f, 18f, delay = f.delaySec + 0.2f + rng.nextFloat() * 0.12f, gain = if (f.shooterId == w.player.id) 0.7f else 1f)
    }

    // ───────────────────────────── hits ─────────────────────────────
    /** About one hit in three whines off hard surfaces. The drill sets it to 1 to hear them on purpose. */
    internal var ricochetChance = 0.3f

    private fun impactAt(f: Fx.Impact) {
        positional(impact[f.surface.ordinal], f.x, f.y, 5f, 50f, send = 0.1f)
        val ri = when (f.surface) { Surface.CONCRETE -> 0; Surface.METAL -> 1; Surface.GRAVEL -> 2; else -> -1 }
        if (ri >= 0 && rng.nextFloat() < ricochetChance) positional(ricochet[ri], f.x, f.y, 5f, 60f, delay = 0.05f)
    }

    private fun nearMiss(w: World, f: Fx.NearMiss) {
        if (f.shooterId == w.player.id) return
        val cls = when (cues.alias(f.weaponId)) { "tern", "adder" -> 0; "rook" -> 2; else -> 1 }
        val cue = whiz[cls] ?: return
        val g = (1.1f - f.distance / 5f).coerceIn(0.25f, 1f)
        out.play(cue, g, Spatial.pan(f.x - px, f.y - py), pitch = vary(0.04f))
        if (f.distance < 1.2f) haptics.tick()
    }

    private fun blood(f: Fx.Blood) {
        val cue = if (f.blocked) armor else bodyHit[when (f.part) { Part.HEAD -> 0; Part.THORAX -> 1; Part.STOMACH -> 2; else -> 3 }]
        positional(cue, f.x, f.y, 4f, 45f)
    }

    private fun bodyFallAt(f: Fx.BodyFall) {
        val fi = when (f.fall) { DeathFall.BACK -> 0; DeathFall.FRONT -> 1; DeathFall.SIDE -> 2 }
        val si = when (f.surface) { Surface.MUD, Surface.GRASS -> 0; Surface.SHALLOW_WATER -> 2; else -> 1 }
        positional(bodyFall[fi * 3 + si], f.x, f.y, 5f, 45f, indoorsSource = f.indoors, send = 0.15f)
        positional(bodyGear[if (f.load == Load.LIGHT) 0 else 1], f.x, f.y, 4f, 30f, delay = 0.22f, indoorsSource = f.indoors)
        if (f.faction == Faction.KEEPER) positional(keeperDeath[0], f.x, f.y, 8f, 70f)
    }

    private fun doorEvent(f: Fx.DoorEvent) {
        val metal = when (map.areaAt(f.x + 0.5f, f.y + 0.5f)) { "Cold Store", "Cannery", "Pump House", "Freight Quay" -> 1; else -> 0 }
        positional(door[f.action.ordinal * 2 + metal], f.x + 0.5f, f.y + 0.5f, 4f, 40f, send = 0.25f)
    }

    // ───────────────────────────── people ─────────────────────────────
    private fun footstep(f: Fx.Footstep) {
        val sc = step[f.surface.ordinal * 3 + f.gait.ordinal]
        val gc = gearStep[f.load.ordinal * 3 + f.gait.ordinal]
        val side = if (f.leftFoot) 0 else 1
        val send = if (pIn) 0.3f else 0.1f
        if (f.byPlayer) {
            sc?.let { out.play(it, 0.55f, 0f, send = send, pitch = vary(0.03f), side = side) }
            gc?.let { out.play(it, 0.6f, 0f, send = send * 0.5f, pitch = vary(0.02f), side = side) }
            if (f.load == Load.HEAVY && f.gait != Gait.CREEP) haptics.heavyStep()
            return
        }
        val d = dist(px, py, f.x, f.y)
        if (d > STEP_RANGE) return
        val walls = occ.walls(px, py, f.x, f.y, pIn, f.indoors)
        seenD = d; seenWalls = walls
        val g = Spatial.fadeOut(d, 5f, STEP_RANGE) * Spatial.wallGain(walls)
        if (g < 0.01f) return
        val lp = Spatial.combineCutoff(Spatial.airCutoff(d), Spatial.wallCutoff(walls))
        val pan = Spatial.pan(f.x - px, f.y - py)
        sc?.let { out.play(it, g, pan, lp, send, vary(0.03f), side = side) }
        gc?.let { out.play(it, g * 0.8f, pan, lp, send * 0.5f, vary(0.02f), side = side) }
    }

    private fun bark(w: World, f: Fx.Bark) {
        val a = actor(w, f.actorId) ?: return
        val cue = if (a.faction == Faction.KEEPER) keeperVoice[keeperBark(f.kind)] else voice[(when (a.faction) {
            Faction.SCAV -> a.id % 3
            Faction.PMC, Faction.PLAYER -> 3 + a.id % 2
            Faction.KEEPER -> 5
        }) * 9 + f.kind.ordinal]
        positional(cue, f.x, f.y, 6f, 45f, send = 0.2f, pitch = vary(0.03f))
    }

    /** The Lockkeeper has four sounds, not nine: he calls out when he sees or hears you, grunts when hurt, laughs when he hunts. -1 is silence. */
    private fun keeperBark(kind: BarkKind) = when (kind) {
        BarkKind.SPOTTED, BarkKind.HEARD -> 0
        BarkKind.HURT, BarkKind.ALLY_DOWN, BarkKind.BREATHLESS -> 1
        BarkKind.LOST, BarkKind.SEARCHING -> 2
        BarkKind.RELOADING, BarkKind.GIVE_UP -> -1
    }

    private fun staminaOut(w: World, f: Fx.StaminaOut) {
        // the player's own gasping is the breath loop in updateBody; a bot out of breath gets his wordless gasp
        if (f.actorId == w.player.id) return
        val a = actor(w, f.actorId) ?: return
        bark(w, Fx.Bark(a.id, a.x, a.y, BarkKind.BREATHLESS))
    }

    private fun powerOn(f: Fx.PowerOn) {
        // the wheel turns, stops against its stop, and the contactor takes over; each waits for the one before
        val turn = wheelTurn; val done = wheelDone
        positional(turn, f.x, f.y, 14f, 120f, send = 0.2f)
        val t = turn?.let { it.samples[0] / SR } ?: 0f
        positional(done, f.x, f.y, 14f, 120f, delay = t, send = 0.2f)
        positional(powerOnCue, f.x, f.y, 14f, 120f, delay = t + (done?.let { it.samples[0] / SR } ?: 0f) * 0.6f, send = 0.2f)
    }

    private fun sluiceOpen(f: Fx.SluiceOpen) {
        sluiceOpened = true; sluiceAt = f.x to f.y
        positional(wheelTurn, f.x, f.y, 14f, 140f)
        positional(sluiceOpenCue, f.x, f.y, 14f, 140f, delay = wheelTurn?.let { it.samples[0] / SR } ?: 0f)
    }

    private fun ringBell(f: Fx.Bell) {
        val d = dist(px, py, f.x, f.y)
        seenD = d
        // from across the water the estuary takes the highs and slaps the rest back
        val cue = (if (d > BELL_FAR_TILES) bellFar else null) ?: bell ?: return
        // the bell carries over the whole map: it only thins out to a fraction, and loses its highs
        val g = max(0.18f, Spatial.distanceGain(d, 10f))
        out.play(cue, g, Spatial.pan(f.x - px, f.y - py), min(17000f, Spatial.airCutoff(d * 0.4f)), 0.2f, delaySec = min(Spatial.delaySec(d), 1.5f))
        // the bell plays on the interface bus (see AudioEngine), so everything else gives way to it
        out.duck(Mixer.EVERYTHING and Mixer.busMask(Bus.UI).inv(), 0.7f, 0.05f, 1.5f, 0.8f)
    }

    private fun healStart(w: World, f: Fx.HealStart) {
        val mi = medIndex(f.itemId); if (mi < 0) return
        val cue = medLoop[mi] ?: return
        val a = actor(w, f.actorId) ?: return
        val d = dist(px, py, a.x, a.y)
        if (!a.isPlayer && d > 20f) return
        val id = if (a.isPlayer) out.play(cue, 0.8f, loop = true, fadeInSec = 0.1f)
        else out.play(cue, Spatial.fadeOut(d, 3f, 20f), Spatial.pan(a.x - px, a.y - py), loop = true)
        if (id != 0) healVoices[f.actorId] = id
    }

    private fun healEnd(w: World, f: Fx.HealEnd) {
        healVoices.remove(f.actorId)?.let { out.stop(it, 0.08f) }
        val mi = medIndex(f.itemId)
        val cue = if (f.completed && mi >= 0) medDone[mi] else medCancel
        val a = actor(w, f.actorId) ?: return
        val d = dist(px, py, a.x, a.y)
        if (a.isPlayer) cue?.let { out.play(it, 0.8f) }
        else if (d <= 20f) cue?.let { out.play(it, Spatial.fadeOut(d, 3f, 20f), Spatial.pan(a.x - px, a.y - py)) }
    }

    private fun medIndex(itemId: String): Int = when (itemId) {
        "m_bandage" -> 0; "m_kit" -> 1; "m_surgery" -> 2; else -> if (Catalog.find(itemId)?.category == Category.MEDS) 1 else -1
    }

    // ───────────────────────────── player and interface ─────────────────────────────
    private fun hitMarker(f: Fx.HitMarker) {
        val i = when { f.kill -> 3; f.armor -> 2; f.head -> 1; else -> 0 }
        uiHit[i]?.let { out.play(it, 0.7f) }
        haptics.hit(f.kill)
    }

    private fun playerHurt(f: Fx.PlayerHurt) {
        if (f.amount <= 0f) return
        val big = (f.amount / 40f).coerceIn(0.3f, 1f)
        playerHurtCue?.let { out.play(it, 0.5f + 0.5f * big, pitch = vary(0.05f)) }
        out.duck(Mixer.busMask(Bus.WORLD, Bus.FOLEY), 0.5f, 0.01f, 0.5f, 0.3f)
        if (big > 0.6f) out.muffle(3500f, 0.3f, 0.9f)
        haptics.hurt(f.amount)
    }

    private fun extractFinished(f: Fx.ExtractFinished) {
        out.stop(extractVoice, 0.15f); extractVoice = 0
        extractDone?.let { out.play(it, 0.8f) }
        haptics.exitDone()
        if (f.status == RaidStatus.SURVIVED) music("music.extract")
    }

    private fun itemDropped(f: Fx.ItemDropped) {
        positional(itemDrop[CueNames.itemClass(f.itemId)], f.x, f.y, 4f, 30f, delay = 0.12f)
    }

    private fun container(kind: ContainerKind, x: Float, y: Float, open: Boolean) {
        val i = BOX_OF[kind] ?: return
        positional((if (open) boxOpen else boxClose)[i], x, y, 4f, 30f, send = 0.15f)
        if (open) haptics.search()
    }

    private fun searchReveal(f: Fx.SearchReveal) {
        val def = Catalog.find(f.itemId)
        val rarity = def?.rarity ?: 1
        val i = when { def?.category == Category.KEY -> 3; rarity >= 3 -> 2; rarity == 2 -> 1; else -> 0 }
        positional(reveal[i], f.x, f.y, 3f, 20f)
        haptics.search()
    }

    // ───────────────────────────── continuous ─────────────────────────────
    private fun timers(w: World, p: Actor, dt: Float) {
        sinceRing += dt; shotDose = max(0f, shotDose - dt * 1.2f)
        // rustling while a box is being searched
        val box = w.openBox
        if (box != null && !box.fullySearched) {
            rustleTimer -= dt
            if (rustleTimer <= 0f) {
                rustleTimer = 0.38f + rng.nextFloat() * 0.2f
                searchTick(box.kind)
            }
        } else rustleTimer = 0f

        if (w.timeLeft < 180f && !last3 && w.status == RaidStatus.IN_PROGRESS) { last3 = true; music("music.last3") }
        if (w.status != RaidStatus.IN_PROGRESS && !endedPlayed) {
            endedPlayed = true
            if (w.status == RaidStatus.KIA) music("music.death")
        }

        bedTimer -= dt
        if (bedTimer > 0f) return
        bedTimer = BED_STEP
        updatePlace(p)
        updateBeds(w, p)
        updateBody(p)
        ambient(w, p)
    }

    /** One rustle for one search step, by what the box is made of. */
    internal fun searchTick(kind: ContainerKind) {
        val ri = when (kind) {
            ContainerKind.JACKET, ContainerKind.DUFFLE -> 0
            ContainerKind.TOOLBOX, ContainerKind.MED_CASE, ContainerKind.SAFE -> 1
            ContainerKind.FILE_CABINET, ContainerKind.PC -> 2
            else -> 3
        }
        rustle[ri]?.let { out.play(it, 0.8f, pitch = vary(0.04f)) }
        haptics.search()
    }

    private fun updatePlace(p: Actor) {
        val tile = (p.y.toInt() shl 16) or p.x.toInt()
        if (tile == placeTile) return
        placeTile = tile
        val np = Place.classify(map, p.x, p.y)
        if (np != place) { place = np; out.reverb(np.reverb, 1.2f) }
    }

    internal fun music(name: String) { if (cues.has(name)) cues.find(name)?.let { out.playMusic(it, it.loop, 0.5f) } else cues.find(name) }

    private fun updateBody(p: Actor) {
        // heartbeat: faster and louder as health goes
        val frac = (p.health.total / p.health.maxTotal).coerceIn(0f, 1f)
        val hc = heartBeat
        if (hc != null) {
            if (frac < 0.35f && p.alive) {
                val g = ((0.35f - frac) / 0.35f).coerceIn(0.1f, 1f) * 0.7f
                val pitch = 0.9f + (1f - frac) * 0.45f
                if (heartVoice == 0 || !out.alive(heartVoice)) heartVoice = out.play(hc, g, loop = true, pitch = pitch, fadeInSec = 1f)
                else out.set(heartVoice, gain = g, pitch = pitch, rampSec = 0.5f)
            } else if (heartVoice != 0) { out.stop(heartVoice, 1.2f); heartVoice = 0 }
        }
        // breath: winded below a fifth of the stamina, a light one just after a sprint
        val want = when {
            !p.alive -> 0
            p.breathless || p.stamina < p.staminaMax * 0.2f -> 2
            p.sinceSprint < 3.5f -> 1
            else -> 0
        }
        if (want != breathKind || (want != 0 && !out.alive(breathVoice))) {
            if (breathVoice != 0) out.stop(breathVoice, 0.6f)
            breathVoice = 0; breathKind = want
            val cue = if (want == 2) breathWinded else if (want == 1) breathLight else null
            if (cue != null) breathVoice = out.play(cue, if (want == 2) 0.8f else 0.4f, loop = true, fadeInSec = 0.4f)
        }
    }

    private fun updateBeds(w: World, p: Actor) {
        val indoors = p.indoors
        val water = Place.waterNear(map, p.x, p.y)
        val windMood = when (w.mood) { Mood.LOW_TIDE -> 0.8f; Mood.EBB_RAIN -> 0.6f; Mood.FRET -> 0.45f; Mood.LAST_LIGHT -> 0.65f; Mood.DEAD_WATER -> 0.5f }

        // wind: the cue made for the place if it exists, else the open bed, dulled when indoors
        val windPick = when {
            indoors && cues.has("bed.wind.indoor") -> "bed.wind.indoor"
            !indoors && w.mood == Mood.FRET && cues.has("bed.wind.fret") -> "bed.wind.fret"
            !indoors && place == Place.STREET && cues.has("bed.wind.street") -> "bed.wind.street"
            else -> "bed.wind.open"
        }
        val windDull = indoors && windPick == "bed.wind.open"
        for (n in WIND) drive(n, if (n == windPick) windMood * (if (windDull) 0.22f else 1f) else 0f, if (windDull) 1200f else 20000f)

        // water on piles and along the shore, quieter and duller from inside
        val wetMul = if (indoors) 0.25f else 1f; val wetLp = if (indoors) 900f else 20000f
        drive("bed.water.piles", water * 0.8f * wetMul, wetLp)
        drive("bed.water.lap", water * 0.5f * wetMul, wetLp)
        drive("bed.water.river_far", 0.3f * (1f - water * 0.6f) * wetMul, wetLp)
        val sluiceG = if (sluiceOpened) Spatial.fadeOut(dist(p.x, p.y, sluiceAt.first, sluiceAt.second), 6f, 70f) * 0.9f * (if (indoors) 0.5f else 1f) else 0f
        // the Storm Drain trickles in its tube: you hear it before you see the exit
        val drain = map.extracts.firstOrNull { it.id == DRAIN_EXIT }
        drive("bed.water.drain", if (drain != null) Spatial.fadeOut(dist(p.x, p.y, drain.cx, drain.cy), 4f, DRAIN_RANGE) * 0.7f else 0f, if (indoors) 900f else 20000f)
        drive("bed.water.sluice_roar", sluiceG, if (indoors) 1200f else 20000f)

        // rain by the surface under the player, or the roof over the head
        val rain = w.mood == Mood.EBB_RAIN
        val rainPick = when {
            !rain -> ""
            indoors -> when (place) { Place.TIN -> "bed.rain.roof_tin"; Place.TIMBER -> "bed.rain.roof_timber"; else -> "bed.rain.roof_bitumen" }
            else -> when (p.surface) {
                Surface.MUD -> "bed.rain.mud"; Surface.GRASS -> "bed.rain.grass"; Surface.TIMBER -> "bed.rain.timber"
                Surface.SHALLOW_WATER -> "bed.rain.water"; else -> "bed.rain.concrete"
            }
        }
        for (n in RAIN) drive(n, if (n == rainPick) 0.9f else 0f, 20000f)
        drive("bed.rain.drip", if (rain && indoors) 0.35f else 0f, 20000f)

        // room tone, machines, the far buoy
        for (pl in Place.values()) pl.roomTone?.let { drive(it, if (indoors && place == pl) 0.6f else 0f, 20000f) }
        val dPump = dist(p.x, p.y, map.powerSwitch.first, map.powerSwitch.second)
        drive("bed.machine.hum_power", if (w.powerOn) Spatial.fadeOut(dPump, 8f, 90f) * 0.8f else 0f, if (indoors && dPump > 12f) 1000f else 20000f)
        drive("bed.machine.lamp_hiss", if (w.powerOn && lampNear(p)) 0.35f else 0f, 20000f)
        drive("bed.far.buoy", if (indoors) 0.1f else (if (w.mood == Mood.FRET) 0.6f else 0.4f) * (0.5f + 0.5f * water), 6000f)
    }

    private fun lampNear(p: Actor): Boolean {
        for (l in map.lights) if (l.needsPower && abs(l.x - p.x) < 9f && abs(l.y - p.y) < 9f) return true
        return false
    }

    /** Fades one bed toward [target] (0 stops it). A bed whose cue is not built stays silent. */
    private fun drive(name: String, target: Float, lp: Float) {
        val bed = beds[name] ?: run {
            if (!cues.has(name)) { if (target > BED_ON) cues.find(name); return }
            val c = cues.find(name) ?: return
            Bed(c).also { beds[name] = it }
        }
        if (target > BED_ON) {
            if (bed.id == 0 || !out.alive(bed.id)) {
                val start = rng.nextFloat() * (bed.cue.samples[0] / 44100f)
                bed.id = out.play(bed.cue, target, 0f, lp, 0f, 1f, 0f, start, BED_FADE, loop = true)
                bed.gain = target; bed.lp = lp
            } else if (abs(bed.gain - target) > 0.01f || bed.lp != lp) {
                out.set(bed.id, gain = target, lowpassHz = lp, rampSec = BED_FADE)
                bed.gain = target; bed.lp = lp
            }
        } else if (bed.id != 0) {
            out.stop(bed.id, BED_FADE); bed.id = 0; bed.gain = 0f
        }
    }

    /** Gulls, rope and chain now and then, from off in the distance. */
    private fun ambient(w: World, p: Actor) {
        ambientTimer -= BED_STEP
        if (ambientTimer > 0f) return
        ambientTimer = 7f + rng.nextFloat() * 14f
        // Dead Water: a fight somewhere up the creek that is none of your business, for dread
        if (w.mood == Mood.DEAD_WATER && rng.nextFloat() < RIPPLE_CHANCE) {
            val c = cues.find(if (rng.nextBoolean()) "ripple.near" else "ripple.far")
            if (c != null) out.play(c, 0.6f + 0.4f * rng.nextFloat(), rng.nextFloat() * 2f - 1f, if (p.indoors) 1500f else 6000f, 0.3f, 1f, rng.nextFloat())
        }
        if (p.indoors) return
        val ang = rng.nextFloat() * 6.283f; val d = 22f + rng.nextFloat() * 40f
        val x = p.x + cos(ang) * d; val y = p.y + sin(ang) * d
        val name = when {
            rng.nextFloat() < 0.55f -> "ani.gull.${AMBIENT_GULLS[rng.nextInt(3)]}"
            Place.waterNear(map, p.x, p.y, 8) > 0.1f -> if (rng.nextBoolean()) "prop.rope.creak" else "prop.rope.slap"
            else -> if (rng.nextBoolean()) "prop.chain.rattle" else "prop.chain.sway"
        }
        if (w.mood == Mood.FRET && name.startsWith("ani.")) return
        val c = cues.find(name) ?: return
        out.play(c, Spatial.distanceGain(d, 22f) * 0.8f, Spatial.pan(x - p.x, y - p.y), Spatial.airCutoff(d), 0.2f, vary(0.05f), Spatial.delaySec(d))
    }

    // ───────────────────────────── helpers ─────────────────────────────
    private fun vary(amount: Float) = 1f + (rng.nextFloat() - 0.5f) * 2f * amount

    private fun actor(w: World, id: Int): Actor? { val a = w.actors; for (i in 0 until a.size) if (a[i].id == id) return a[i]; return drillActors[id] }

    /**
     * A sound at a place on the map: distance gain, air, walls, pan, travel time and a send to the reverb. [maxRange] is
     * where it stops being audible. Does nothing when the cue is missing or the sound would be inaudible.
     */
    private fun positional(
        cue: CueDef?, x: Float, y: Float, ref: Float, maxRange: Float, delay: Float = 0f, gain: Float = 1f, send: Float = 0.12f,
        pitch: Float = 1f, indoorsSource: Boolean = map.indoors(x, y),
    ) {
        if (cue == null) return
        val d = dist(px, py, x, y)
        if (d > maxRange) return
        val walls = if (d < 1.5f) 0f else occ.walls(px, py, x, y, pIn, indoorsSource)
        seenD = d; seenWalls = walls
        val g = Spatial.fadeOut(d, ref, maxRange) * Spatial.wallGain(walls) * gain
        if (g < 0.01f) return
        val lp = Spatial.combineCutoff(Spatial.airCutoff(d), Spatial.wallCutoff(walls))
        out.play(cue, g, Spatial.pan(x - px, y - py), lp, if (walls > 0.5f) send * 0.5f else send, pitch * vary(0.025f), delay + min(Spatial.delaySec(d), 0.4f))
    }

    /** Stops what this class started when the raid view goes away. */
    fun close() {
        for (b in beds.values) if (b.id != 0) out.stop(b.id, 0.5f)
        if (heartVoice != 0) out.stop(heartVoice, 0.5f)
        if (breathVoice != 0) out.stop(breathVoice, 0.5f)
        if (extractVoice != 0) out.stop(extractVoice, 0.2f)
        for (id in healVoices.values) out.stop(id, 0.2f)
        // Once the raid has ended its music is the way out or the death: it plays on over the result.
        if (!endedPlayed) out.stopMusic(1f)
        out.reverb(ReverbPreset.ESTUARY, 0.5f)
        out.releaseBeds()
    }

    private companion object {
        const val TRACE_MAX = 230
        const val SR = 44100f
        val KEEPER_SOUNDS = listOf("spotted", "hurt", "laugh")
        val G = CueNames.GUNS
        val V = CueNames.GUN_VERSIONS
        val RICO = listOf("concrete", "metal", "gravel")
        val AMBIENT_GULLS = listOf("call", "cry", "wings")
        const val NEAR = 0; const val FAR = 1; const val INDOOR = 2; const val DIST = 3
        const val NEAR_RANGE = 30f; const val FAR_RANGE = 120f; const val INDOOR_RANGE = 40f
        const val NEAR_REF = 8f
        const val OWN_SHOT_GAIN = 0.9f
        const val BELL_FAR_TILES = 70f; const val RIPPLE_CHANCE = 0.6f
        const val DRAIN_EXIT = "culvert"; const val DRAIN_RANGE = 45f
        const val STEP_RANGE = 28f
        const val BED_STEP = 0.25f; const val BED_FADE = 1.6f; const val BED_ON = 0.004f
        val FIRST_BEDS = listOf("bed.wind.open", "bed.water.piles", "bed.water.lap", "bed.water.river_far", "bed.far.buoy")
        val WIND = listOf("bed.wind.open", "bed.wind.street", "bed.wind.fret", "bed.wind.indoor")
        val RAIN = listOf(
            "bed.rain.mud", "bed.rain.grass", "bed.rain.concrete", "bed.rain.timber", "bed.rain.water",
            "bed.rain.roof_tin", "bed.rain.roof_timber", "bed.rain.roof_bitumen",
        )
        val BOX_OF = mapOf(
            ContainerKind.JACKET to 0, ContainerKind.DUFFLE to 1, ContainerKind.CRATE to 2, ContainerKind.WEAPON_BOX to 3, ContainerKind.MED_CASE to 4,
            ContainerKind.TOOLBOX to 5, ContainerKind.FILE_CABINET to 6, ContainerKind.PC to 7, ContainerKind.SAFE to 8,
        )
    }
}
