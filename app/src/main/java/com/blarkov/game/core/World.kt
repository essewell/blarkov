package com.blarkov.game.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Things the renderer, audio and HUD react to. Drained once per frame by the app. They say what happened and what it
 * happened to (weapon id, surface, indoors or not, actor id); `core` never knows about sprites or sounds.
 * Items are named by catalog id. Fields after the first five of an older event all have defaults.
 */
sealed class Fx {
    data class Shot(
        val x: Float, val y: Float, val angle: Float, val byPlayer: Boolean, val loud: Float,
        val weaponId: String = "", val shooterId: Int = -1, val indoors: Boolean = false,
    ) : Fx()
    /** A spent case leaves the weapon. [angle] is the way it flies; [delaySec] is how long after the shot (pump guns). */
    data class Eject(val x: Float, val y: Float, val angle: Float, val weaponId: String, val shooterId: Int, val caliber: Caliber, val delaySec: Float) : Fx()
    data class Tracer(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val shooterId: Int = -1, val weaponId: String = "") : Fx()
    /** A bullet hit a wall or prop. [surface] is what it hit; [angle] the way the bullet was travelling. */
    data class Impact(val x: Float, val y: Float, val surface: Surface = Surface.CONCRETE, val angle: Float = 0f, val weaponId: String = "", val shooterId: Int = -1) : Fx()
    /** A bullet passed the player without hitting, at its closest point [distance] tiles away. */
    data class NearMiss(val x: Float, val y: Float, val angle: Float, val distance: Float, val shooterId: Int, val weaponId: String) : Fx()
    data class Blood(val x: Float, val y: Float, val angle: Float, val victimId: Int = -1, val part: Part = Part.THORAX, val blocked: Boolean = false) : Fx()
    data class Footstep(val actorId: Int, val x: Float, val y: Float, val surface: Surface, val gait: Gait, val load: Load, val indoors: Boolean, val byPlayer: Boolean, val leftFoot: Boolean) : Fx()
    data class DoorEvent(val x: Int, val y: Int, val action: DoorAction, val actorId: Int, val byPlayer: Boolean) : Fx()
    /** Someone died. [angle] is the way the killing shot travelled (or the way they faced if they bled out). */
    data class BodyFall(
        val actorId: Int, val x: Float, val y: Float, val angle: Float, val part: Part, val fall: DeathFall,
        val load: Load, val surface: Surface, val indoors: Boolean, val faction: Faction,
    ) : Fx()
    data class ReloadBeat(val actorId: Int, val weaponId: String, val step: ReloadStep, val x: Float, val y: Float, val indoors: Boolean) : Fx()
    data class HealStart(val actorId: Int, val itemId: String, val seconds: Float) : Fx()
    /** [completed] is false when the use was interrupted or the item was gone. */
    data class HealEnd(val actorId: Int, val itemId: String, val completed: Boolean) : Fx()
    /** One more item in an open container became visible. [index] counts from 0. */
    data class SearchReveal(val boxId: Int, val kind: ContainerKind, val itemId: String, val index: Int, val x: Float, val y: Float) : Fx()
    /** The sluice wheel was turned: lights that need power come on. */
    data class PowerOn(val x: Float, val y: Float) : Fx()
    data class HitMarker(val kill: Boolean, val head: Boolean, val armor: Boolean) : Fx()
    data class PlayerHurt(val fromAngle: Float, val amount: Float) : Fx()
    data class Message(val text: String) : Fx()
    object ReloadDone : Fx()
    object DryFire : Fx()

    // ── Added for the finished game (docs/CONTENT.md). Presentation may rely on all of them. ──
    /** A wordless voice. Fired by bots when they spot, hear, lose, reload, hurt, lose a friend, search, give up or gasp. */
    data class Bark(val actorId: Int, val x: Float, val y: Float, val kind: BarkKind) : Fx()
    /** The Lockkeeper's handbell: heard over the whole map. [actorId] rings it. Later task: the simulation fires it. */
    data class Bell(val x: Float, val y: Float, val actorId: Int) : Fx()
    /** The Lockkeeper opened the sluice: lamps near the Pump House go out. Later task: the simulation fires it. */
    data class SluiceOpen(val x: Float, val y: Float) : Fx()
    /** An actor sprinted until the last stamina was gone. Fired by [World]. */
    data class StaminaOut(val actorId: Int) : Fx()
    /** A badly hurt Wader dropped his gun and walked away. Later task: the simulation fires it. */
    data class GiveUp(val actorId: Int) : Fx()
    /** The player stepped into an open exit; [seconds] is how long to stay. */
    data class ExtractStarted(val exitId: String, val name: String, val seconds: Float) : Fx()
    /** The player left the exit zone before the time was up. */
    data class ExtractAborted(val exitId: String) : Fx()
    /** The countdown finished; [status] is how the raid ends. */
    data class ExtractFinished(val exitId: String, val name: String, val status: RaidStatus) : Fx()
    /** Something landed on the ground: dropped by [actorId] (-1 when nobody in particular, such as spilled ammo). */
    data class ItemDropped(val actorId: Int, val itemId: String, val count: Int, val x: Float, val y: Float) : Fx()
    /** The player opened a box ([x], [y] is the box). Fired once per opening, not per search step. */
    data class ContainerOpened(val boxId: Int, val kind: ContainerKind, val x: Float, val y: Float, val fullySearched: Boolean) : Fx()
    data class ContainerClosed(val boxId: Int, val kind: ContainerKind, val x: Float, val y: Float) : Fx()
    /** An actor switched between primary and holster. */
    data class WeaponSwap(val actorId: Int, val fromId: String, val toId: String) : Fx()
    /** A worn plate or helmet lost its last durability. */
    data class ArmorBroken(val actorId: Int, val itemId: String, val slot: Slot) : Fx()
}

/** What a bark says, for the voice to pick. See `docs/CONTENT.md` section 1. */
enum class BarkKind { SPOTTED, HEARD, LOST, RELOADING, HURT, ALLY_DOWN, SEARCHING, GIVE_UP, BREATHLESS }

class Bullet(
    var x: Float, var y: Float, val vx: Float, val vy: Float,
    val ammo: AmmoSpec, val damageMult: Float, val owner: Actor,
    var travelled: Float = 0f,
    val weaponId: String = "",
    val ammoId: String = "",
) {
    /** Set once a near-miss has been reported for this bullet. */
    var missReported = false
}

/**
 * Something bots can hear. A [bark] says what the voice meant, and [aboutX], [aboutY] is where the barker saw the enemy
 * (allies go there). [bell] is the Lockkeeper's handbell: [aboutX], [aboutY] is the bell itself.
 */
class Noise(
    val x: Float, val y: Float, val radius: Float, val source: Actor, val gunshot: Boolean,
    val bark: BarkKind? = null, val aboutX: Float = x, val aboutY: Float = y, val bell: Boolean = false,
)

/** A searchable container (crate, safe, dropped items). Items are revealed one by one while searching. */
class LootBox(val id: Int, val kind: ContainerKind, val x: Float, val y: Float) {
    val grid = Grid(kind.gw, kind.gh)
    var revealed = 0
    var searchProgress = 0f
    val fullySearched get() = revealed >= grid.items.size
    /** The player has had it open. A box opened and then emptied has nothing more to search. */
    var opened = false
    val emptied get() = opened && grid.items.isEmpty()
}

/** [label] is what the results screen says. */
enum class RaidStatus(val label: String) {
    IN_PROGRESS("In raid"), SURVIVED("Got out"), RUN_THROUGH("Left early"), KIA("Lost"), MIA("Left behind")
}

/** Something the USE button would act on right now. */
/** [key] names the target and action, so a tap can be checked against what the player saw. */
sealed class Interactable(val label: String, val key: String) {
    class DoorI(val door: Door, label: String) : Interactable(label, "door:${door.x},${door.y}:$label")
    class BoxI(val box: LootBox) : Interactable("Search ${box.kind.label}", "box:${box.id}")
    class BodyI(val body: Actor) : Interactable("Loot ${body.name}", "body:${body.id}")
    class PowerI : Interactable("Turn sluice wheel", "power")
    class PayI(val extract: ExtractDef) : Interactable("Pay ${Words.marks(extract.cost)}: ${extract.name}", "pay:${extract.id}")
}

/**
 * One raid. Call [update] at a fixed step from a single game thread; read state
 * from the same thread (the app copies what the HUD needs into snapshots).
 */
class World(val map: GameMap, val rng: Random = Random(System.nanoTime())) {
    val actors = ArrayList<Actor>()
    val boxes = ArrayList<LootBox>()
    val bullets = ArrayList<Bullet>()
    /** What the bots hear this tick: everything made since the last tick's brains ran. See [update]. */
    val noises = ArrayList<Noise>()
    /** Collects every noise as it is made, whenever: commands before [update], bots after the bots before them, bullets after the loop. */
    private val noisesMade = ArrayList<Noise>()
    val fx = ArrayList<Fx>()
    lateinit var player: Actor

    /** Who stands where in cover, and what the bots may spend this tick on searching. See [Brain]. */
    val cover = CoverBook()
    val ai = AiBudget()
    internal val bulletBlock: (Int, Int) -> Boolean = map::stopsBullets
    private var tick = 0
    /** After the Lockkeeper opens the sluice, lamps within [Tuning.SLUICE_BLACKOUT_RADIUS] of ([blackoutX], [blackoutY]) are out until [blackoutUntil]. */
    var blackoutUntil = -1f
    var blackoutX = 0f
    var blackoutY = 0f
    val blackout get() = time < blackoutUntil
    /** The renderer asks this for every lamp: true while the sluice is open and the lamp is near the Pump House. */
    fun lampOut(l: PointLight) = blackout && hypot(l.x - blackoutX, l.y - blackoutY) <= Tuning.SLUICE_BLACKOUT_RADIUS

    /** Weather and light for this raid. */
    var mood = Mood.LOW_TIDE
    /** Debug: the player cannot be hurt (hits still flinch and show). */
    var godMode = false
    /** The player's screen, width over height; the raid view sets the real one (core/ViewBox.kt). */
    var viewAspect = Tuning.VIEW_ASPECT_MIN
    /** Debug: plays the player (walks, fights, loots, extracts). Runs at the start of each update. */
    var autopilot: Autopilot? = null

    var time = 0f
    var raidLength = 25f * 60f
    val timeLeft get() = (raidLength - time).coerceAtLeast(0f)
    var status = RaidStatus.IN_PROGRESS

    val extractActive = HashMap<String, Boolean>()
    val extractPaid = HashSet<String>()
    var powerOn = false
    var extractTimer = 0f
    var extractingAt: ExtractDef? = null
    val extractSeconds = 7f

    /** Box or body the player has open in the loot screen, or null. */
    var openBox: LootBox? = null
        set(v) { field = v; v?.opened = true }
    var openBody: Actor? = null

    var kills = ArrayList<String>()
    var xp = 0
    /** What this raid did that progression counts: kills, areas, searches, the wheel, the exit. */
    val log = RaidLog()
    /** From the forecast: the Lockkeeper walks this raid. */
    var keeperOut = false
    /** The first raid: no reinforcements, and [runnersLeft] Runners arrive at [runnersAt]. */
    var firstRaid = false
    var runnersLeft = 0
    var runnersAt = 0f
    /** The first raid's near Wader until the player has had him on screen; after [Tuning.FIRST_RAID_MEET_SEC] he is sent to have a look where the player is. */
    var meetWader: Actor? = null
    /** When the first raid's near Wader comes out (once nobody could see him do it); negative once he has. */
    var nearWaderAt = -1f
    private var nextId = 1
    private var nextWaveAt = 240f

    fun newId() = nextId++

    private val leaving = ArrayList<Actor>()

    /** A bot reached an exit: it leaves the raid with its loot. */
    fun leaveRaid(a: Actor) { if (!a.isPlayer && a !in leaving) leaving += a }

    // ───────────────────────────────── setup ─────────────────────────────────

    fun addActor(a: Actor) { actors += a }

    fun rollExtracts() {
        for (e in map.extracts) extractActive[e.id] = when (e.kind) {
            ExtractKind.CHANCE -> rng.nextFloat() < e.chance
            else -> true
        }
    }

    /** Opens exactly the chance exits the radio promised, and takes the Lockkeeper's day from it. */
    fun applyForecast(f: Forecast) {
        for (e in map.extracts) extractActive[e.id] = if (e.kind == ExtractKind.CHANCE) e.id in f.openChanceExits else true
        mood = f.mood
        keeperOut = f.keeperOut
    }

    fun extractOpen(e: ExtractDef): Boolean = extractActive[e.id] == true && when (e.kind) {
        ExtractKind.POWER -> powerOn
        ExtractKind.PAID -> e.id in extractPaid
        else -> true
    }

    // ───────────────────────────────── update ────────────────────────────────

    fun update(dt: Float) {
        if (status != RaidStatus.IN_PROGRESS) return
        time += dt
        ai.reset()
        if (player.alive) autopilot?.update(this, dt)
        for (a in actors) if (a.alive) updateActor(a, dt)
        separateActors()
        // Hand the bots what was made since they last listened: nothing is lost to a clear at the top of the tick.
        noises.clear(); noises.addAll(noisesMade); noisesMade.clear()
        // The first bot in the list must not always get the searches: start one further along every tick.
        val n = actors.size
        val start = if (n == 0) 0 else tick++ % n
        for (k in 0 until n) { val a = actors[(start + k) % n]; if (a.alive && !a.isPlayer) a.brain?.update(this, a, dt) }
        if (leaving.isNotEmpty()) { actors.removeAll(leaving); leaving.clear() }
        updateBullets(dt)
        updateSearch(dt)
        updateExtraction(dt)
        if (time >= nextWaveAt) { nextWaveAt += 300f; if (!firstRaid) Spawner.scavWave(this) }
        if (nearWaderAt in 0f..time) nearWaderStart()?.let { from ->
            nearWaderAt = -1f // The pistol and few rounds: the first man a beginner meets must not be one who can kill him before he has learned to shoot.
            meetWader = Spawner.spawnScav(this, listOf(from) + Tuning.FIRST_RAID_NEAR_ROUTE.drop(1), Catalog.P9).also { m ->
                val a = m.weapon!!.magAmmo!!
                m.equipment.takeAmmo(a, m.weapon!!.magCount + m.equipment.countAmmo(a.ammo!!.caliber) - Tuning.FIRST_RAID_NEAR_ROUNDS)
            }
        }
        meetWader?.let { m -> meetTheWader(m) }
        if (runnersLeft > 0 && time >= runnersAt) { Spawner.spawnRunners(this, runnersLeft); runnersLeft = 0 }
        if (!player.alive) status = RaidStatus.KIA
        else {
            map.areaAt(player.x, player.y)?.let { log.areasVisited += it }
            if (timeLeft <= 0f && status == RaidStatus.IN_PROGRESS) status = RaidStatus.MIA
        }
        if (status != RaidStatus.IN_PROGRESS) log.carriedKg = player.equipment.totalWeight()
    }

    /** [a] meets a wall pushing along ([mx], [my]) with an open door close beside it: it slides toward the door's middle at a share of its speed. */
    private fun leadToDoor(a: Actor, mx: Float, my: Float, sp: Float, dt: Float, blockedX: Boolean, blockedY: Boolean) {
        val vertical = abs(my) >= abs(mx)
        if (vertical && !blockedY || !vertical && !blockedX) return
        val door = map.openDoorBeside(a.x, a.y, mx, my) ?: return
        val step = sp * Tuning.DOOR_LEAD_SPEED_SHARE * dt
        if (vertical) {
            val to = (door.first - a.x).coerceIn(-step, step)
            if (map.circleFree(a.x + to, a.y, a.radius)) a.x += to
        } else {
            val to = (door.second - a.y).coerceIn(-step, step)
            if (map.circleFree(a.x, a.y + to, a.radius)) a.y += to
        }
    }

    /** On the player's screen with no wall between: a room's walls hide what is outside, even when it is within the picture. */
    private fun inClearView(x: Float, y: Float) = ViewBox.sees(player, viewAspect, x, y) && map.hasLos(player.x, player.y, x, y)

    /** Where the near Wader comes from, never in front of the player's eyes. One who stays by the usual place gets him from the nearest round out of sight, once it is time to be met. */
    private fun nearWaderStart(): Pair<Float, Float>? {
        val usual = Tuning.FIRST_RAID_NEAR_ROUTE[0]
        if (!inClearView(usual.first, usual.second)) return usual
        if (time < Tuning.FIRST_RAID_MEET_SEC) return null
        return map.scavRoutes.map { it[0] }.filter { !inClearView(it.first, it.second) }.minByOrNull { dist(it.first, it.second, player.x, player.y) }
    }

    private fun meetTheWader(m: Actor) {
        if (!m.alive || inClearView(m.x, m.y)) { meetWader = null; return }
        if (time >= Tuning.FIRST_RAID_MEET_SEC) m.brain?.lookAt(this, m, player.x, player.y)
    }

    private fun updateActor(a: Actor, dt: Float) {
        // Movement with axis-separated collision so actors slide along walls.
        val len = hypot(a.moveX, a.moveY)
        val mx = if (len > 1f) a.moveX / len else a.moveX
        val my = if (len > 1f) a.moveY / len else a.moveY
        val wasSprinting = a.sprinting
        if (Stamina.update(a, a.sprintHeld && len > MOVING, dt)) fx += Fx.StaminaOut(a.id)
        if (wasSprinting && !a.sprinting) a.fireCooldown = maxOf(a.fireCooldown, Tuning.GUN_UP_SEC)
        if (a.breathless) {
            a.breathTimer -= dt
            if (a.breathTimer <= 0f) { a.breathTimer = Tuning.BREATH_NOISE_INTERVAL_SEC; noisesMade += Noise(a.x, a.y, Tuning.BREATH_NOISE_RADIUS, a, false) }
        }
        val sp = a.maxSpeed() * (if (a.sprinting) Tuning.SPRINT_MULT else 1f)
        a.speedNow = hypot(mx, my) * sp
        val ox = a.x; val oy = a.y
        val nx = a.x + mx * sp * dt
        if (map.circleFree(nx, a.y, a.radius)) a.x = nx
        val ny = a.y + my * sp * dt
        if (map.circleFree(a.x, ny, a.radius)) a.y = ny
        val blockedX = a.x != nx; val blockedY = a.y != ny
        // A door jamb or a post stops both axes at once; the player slides round the corner instead (bots walk exact paths).
        if (a.isPlayer && (a.x != nx || a.y != ny)) map.pushedOut(nx, ny, a.radius)?.let { (px, py) ->
            if ((px - ox) * mx + (py - oy) * my > (a.x - ox) * mx + (a.y - oy) * my) { a.x = px; a.y = py }
        }
        // Pushing straight at the wall beside an open door: the door is not hit by chance, the player is led along the wall to it.
        if (a.isPlayer && len > MOVING && (blockedX || blockedY)) leadToDoor(a, mx, my, sp, dt, blockedX, blockedY)
        if (a.speedNow > Tuning.SPRINT_SPEED && !a.crouch) {
            a.footstepTimer -= dt
            if (a.footstepTimer <= 0f) { a.footstepTimer = Tuning.STEP_NOISE_INTERVAL_SEC; noisesMade += Noise(a.x, a.y, Tuning.STEP_NOISE_RADIUS, a, false) }
        }
        updatePresentation(a, hypot(a.x - ox, a.y - oy), atan2(a.y - oy, a.x - ox), dt)

        // Recoil recovery.
        val wep = a.weapon
        val spec = wep?.def?.weapon
        a.sinceShot += dt
        if (spec != null && a.sinceShot > 60f / spec.rpm + 0.1f) a.bloom = (a.bloom - spec.recoilRecovery * dt).coerceAtLeast(0f)
        if (a.fireCooldown > 0f) a.fireCooldown -= dt

        // Reload.
        if (a.reloadLeft > 0f) {
            a.reloadLeft -= dt
            val done = a.reloadLeft <= 0f
            emitReloadSteps(a, if (done) 1f else 1f - a.reloadLeft / a.reloadTotal)
            if (done) { a.clearReload(); finishReload(a) }
        }
        // Healing.
        if (a.healLeft > 0f) {
            a.healLeft -= dt
            if (a.healLeft <= 0f) { a.healLeft = 0f; finishHeal(a) }
        }
        // Bleeding drains the stomach and spreads once it is blacked.
        if (a.health.bleeding) {
            if (a.health.damage(Part.STOMACH, 0.9f * dt)) kill(a, a.lastDamagedBy, Part.STOMACH, bleed = true, weaponId = a.lastDamageWeaponId)
        }

        // Trigger.
        // A press the gun cannot act on yet (sprinting, reloading, gun coming up) stays pending until it can, so it is not lost.
        if (!a.triggerHeld) a.triggerWasHeld = false
        else if (wep != null && spec != null && !a.reloading && !a.healing && !a.sprinting && a.fireCooldown <= 0f) {
            if (wep.fireMode == FireMode.AUTO || !a.triggerWasHeld) {
                if (wep.magCount > 0) fire(a, wep, spec)
                else if (!a.triggerWasHeld) { if (a.isPlayer) fx += Fx.DryFire; startReload(a) }
            }
            a.triggerWasHeld = true
        }
    }

    /** Surface, roof, stride, footsteps and the hit reaction: everything the renderer derives its pose from. */
    private fun updatePresentation(a: Actor, moved: Float, heading: Float, dt: Float) {
        a.surface = map.surfaceAt(a.x, a.y)
        a.indoors = map.indoors(a.x, a.y)
        if (a.flinch > 0f) a.flinch = (a.flinch - dt).coerceAtLeast(0f)
        if (moved <= 0f) return
        a.moveAngle = heading
        a.walkDist += moved
        a.strideLeft -= moved
        if (a.strideLeft > 0f) return
        a.strideLeft += when (a.gait) { Gait.CREEP -> Tuning.STRIDE_CREEP; Gait.WALK -> Tuning.STRIDE_WALK; Gait.SPRINT -> Tuning.STRIDE_SPRINT }
        a.leftFoot = !a.leftFoot
        fx += Fx.Footstep(a.id, a.x, a.y, a.surface, a.gait, Load.ofKg(a.equipment.totalWeight()), a.indoors, a.isPlayer, a.leftFoot)
    }

    private fun emitReloadSteps(a: Actor, frac: Float) {
        val id = a.weapon?.def?.id ?: return
        while (a.reloadPlanIdx < a.reloadPlan.size && a.reloadPlan[a.reloadPlanIdx].first <= frac) {
            fx += Fx.ReloadBeat(a.id, id, a.reloadPlan[a.reloadPlanIdx].second, a.x, a.y, a.indoors)
            a.reloadPlanIdx++
        }
    }

    private fun separateActors() {
        for (i in actors.indices) {
            val a = actors[i]; if (!a.alive) continue
            for (j in i + 1 until actors.size) {
                val b = actors[j]; if (!b.alive) continue
                val dx = b.x - a.x; val dy = b.y - a.y
                val d2 = dx * dx + dy * dy
                val base = a.radius + b.radius
                // They are drawn at 1.45 times life size: two bots on one side are kept a figure apart, gently.
                val friends = !a.isPlayer && !b.isPlayer && !a.hostileTo(b)
                val min = if (friends) maxOf(base, Tuning.FRIEND_APART_TILES) else base
                if (d2 < min * min && d2 > 1e-6f) {
                    val d = sqrt(d2); val push = (min - d) / 2f * (if (friends && d >= base) Tuning.FRIEND_APART_PUSH else 1f)
                    val px = dx / d * push; val py = dy / d * push
                    if (map.circleFree(a.x - px, a.y - py, a.radius)) { a.x -= px; a.y -= py }
                    if (map.circleFree(b.x + px, b.y + py, b.radius)) { b.x += px; b.y += py }
                }
            }
        }
    }

    // ───────────────────────────────── gunplay ───────────────────────────────

    /** Current cone half-angle in degrees for [a]. Exposed so the HUD can draw a spread indicator. */
    fun spreadDeg(a: Actor): Float {
        val spec = a.weapon?.def?.weapon ?: return 0f
        var s = spec.baseSpread + a.bloom
        s += (a.speedNow / 4.4f) * (2.5f + spec.baseSpread)
        if (a.crouch) s *= 0.65f
        if (a.health.blacked(Part.LARM) || a.health.blacked(Part.RARM)) s *= 1.6f
        return s
    }

    private fun fire(a: Actor, wep: ItemStack, spec: WeaponSpec) {
        val ammoDef = wep.magAmmo ?: return
        val ammo = ammoDef.ammo ?: return
        wep.magCount--
        if (wep.magCount == 0) wep.magAmmo = ammoDef // keep type for next reload preference
        a.fireCooldown = 60f / spec.rpm
        a.sinceShot = 0f
        val spreadRad = Math.toRadians(spreadDeg(a).toDouble()).toFloat()
        val mx = a.x + cos(a.aim) * Tuning.MUZZLE_OFFSET
        val my = a.y + sin(a.aim) * Tuning.MUZZLE_OFFSET
        repeat(spec.pellets) {
            // Triangular distribution: most shots near the centre, some at the edge of the cone.
            val off = (rng.nextFloat() - rng.nextFloat()) * spreadRad * (if (spec.pellets > 1) 1.3f else 1f)
            val ang = a.aim + off
            val round = if (a.penBonus > 0f) ammo.copy(penetration = ammo.penetration + a.penBonus) else ammo
            bullets += Bullet(a.x, a.y, cos(ang) * ammo.speed, sin(ang) * ammo.speed, round, spec.damageMult, a, weaponId = wep.def.id, ammoId = ammoDef.id)
        }
        if (!a.isPlayer && player.alive && a.brain?.target === player) {
            val last = lastShotAtPlayer[a.id]
            if (last == null || time - last > Tuning.ENGAGEMENT_GAP_SEC) log.engagements += EngagementRecord(time, a.id)
            lastShotAtPlayer[a.id] = time
        }
        a.bloom = (a.bloom + spec.recoilKick * (if (a.crouch) 0.7f else 1f)).coerceAtMost(spec.recoilMax)
        noisesMade += Noise(a.x, a.y, spec.loudness, a, true)
        fx += Fx.Shot(mx, my, a.aim, a.isPlayer, spec.loudness, wep.def.id, a.id, a.indoors)
        fx += Fx.Eject(a.x, a.y, a.aim + PI.toFloat() / 2f, wep.def.id, a.id, spec.caliber, if (spec.pump) Tuning.PUMP_EJECT_DELAY_SEC else 0f)
        if (a.healing) cancelHeal(a)
    }

    private val lastShotAtPlayer = HashMap<Int, Float>()

    /** Reloads with [want], or with what is loaded, or with what there is most of. */
    fun startReload(a: Actor, want: ItemDef? = null): Boolean {
        val wep = a.weapon ?: return false
        val spec = wep.def.weapon ?: return false
        if (a.reloading || a.healing) return false
        val ammo = a.equipment.bestAmmo(spec.caliber, want ?: wep.magAmmo) ?: run {
            if (a.isPlayer) fx += Fx.Message("No ${spec.caliber.label} ammo")
            return false
        }
        if (wep.magCount >= spec.magSize && ammo === wep.magAmmo) return false
        a.reloadWith = want
        a.reloadTotal = spec.reloadSec + if (wep.magCount == 0) spec.emptyReloadExtraSec else 0f
        a.reloadLeft = a.reloadTotal
        a.reloadPlan = ReloadPlan.steps(spec, wep.magCount)
        a.reloadPlanIdx = 0
        return true
    }

    private fun finishReload(a: Actor) {
        val wep = a.weapon ?: return
        val spec = wep.def.weapon ?: return
        val ammo = a.equipment.bestAmmo(spec.caliber, a.reloadWith ?: wep.magAmmo) ?: return
        if (wep.magAmmo !== ammo && wep.magCount > 0) {
            // Unload the old type back into the inventory before switching.
            val old = ItemStack(wep.magAmmo!!, wep.magCount)
            if (a.equipment.pickUp(old) > 0) dropOnGround(a.x, a.y, old, a.id)
            wep.magCount = 0
        }
        val got = a.equipment.takeAmmo(ammo, spec.magSize - wep.magCount)
        wep.magCount += got
        wep.magAmmo = ammo
        if (a.isPlayer) fx += Fx.ReloadDone
    }

    fun cancelReload(a: Actor) = a.clearReload()

    fun swapWeapon(a: Actor) {
        val other = if (a.activeSlot == Slot.PRIMARY) Slot.HOLSTER else Slot.PRIMARY
        val to = a.equipment[other] ?: return
        fx += Fx.WeaponSwap(a.id, a.weapon?.def?.id ?: "", to.def.id)
        a.activeSlot = other
        a.clearReload()
        a.fireCooldown = 0.4f
        a.bloom = 0f
    }

    fun toggleFireMode(a: Actor) {
        val w = a.weapon ?: return
        val modes = w.def.weapon?.modes ?: return
        w.modeIndex = (w.modeIndex + 1) % modes.size
        if (a.isPlayer) fx += Fx.Message(if (w.fireMode == FireMode.AUTO) "Auto" else "Single")
    }

    private fun updateBullets(dt: Float) {
        val it = bullets.iterator()
        while (it.hasNext()) {
            val b = it.next()
            val ex = b.x + b.vx * dt; val ey = b.y + b.vy * dt
            val wallT = map.raycast(b.x, b.y, ex, ey, map::stopsBullets) ?: 2f
            var hitT = 2f; var hitActor: Actor? = null
            for (a in actors) {
                if (!a.alive || a === b.owner) continue
                val t = segCircle(b.x, b.y, ex, ey, a.x, a.y, a.radius) ?: continue
                if (t < hitT) { hitT = t; hitActor = a }
            }
            val t = minOf(wallT, hitT).coerceAtMost(1f)
            val hx = b.x + (ex - b.x) * t; val hy = b.y + (ey - b.y) * t
            fx += Fx.Tracer(b.x, b.y, hx, hy, b.owner.id, b.weaponId)
            val target = hitActor?.takeIf { hitT <= wallT && hitT <= 1f }
            if (target !== player) reportNearMiss(b, hx, hy)
            b.travelled += hypot(hx - b.x, hy - b.y)
            when {
                target != null -> { hit(b, target); it.remove() }
                wallT <= 1f -> {
                    val angle = atan2(b.vy, b.vx)
                    val surface = map.surfaceAt(hx + cos(angle) * Tuning.IMPACT_PROBE, hy + sin(angle) * Tuning.IMPACT_PROBE)
                    fx += Fx.Impact(hx, hy, surface, angle, b.weaponId, b.owner.id)
                    it.remove()
                }
                b.travelled > Tuning.BULLET_RANGE -> it.remove()
                else -> { b.x = ex; b.y = ey }
            }
        }
    }

    /** Reports a bullet that flew within [Tuning.NEAR_MISS_RADIUS] of the player's centre without hitting them, once. */
    private fun reportNearMiss(b: Bullet, x1: Float, y1: Float) {
        if (b.missReported || !player.alive || b.owner === player) return
        val dx = x1 - b.x; val dy = y1 - b.y
        val len2 = dx * dx + dy * dy
        val u = if (len2 < 1e-9f) 0f else (((player.x - b.x) * dx + (player.y - b.y) * dy) / len2).coerceIn(0f, 1f)
        val cx = b.x + dx * u; val cy = b.y + dy * u
        val d = hypot(cx - player.x, cy - player.y)
        if (d >= Tuning.NEAR_MISS_RADIUS) return
        b.missReported = true
        fx += Fx.NearMiss(cx, cy, atan2(b.vy, b.vx), d, b.owner.id, b.weaponId)
    }

    /** Parametric t (0..1) where the segment first enters the circle, or null. */
    private fun segCircle(x0: Float, y0: Float, x1: Float, y1: Float, cx: Float, cy: Float, r: Float): Float? {
        val dx = x1 - x0; val dy = y1 - y0
        val fx0 = x0 - cx; val fy0 = y0 - cy
        val a = dx * dx + dy * dy; if (a < 1e-9f) return null
        val bb = 2 * (fx0 * dx + fy0 * dy)
        val c = fx0 * fx0 + fy0 * fy0 - r * r
        val disc = bb * bb - 4 * a * c
        if (disc < 0) return null
        val s = sqrt(disc)
        val t1 = (-bb - s) / (2 * a)
        val t2 = (-bb + s) / (2 * a)
        return when { t1 in 0f..1f -> t1; c < 0 -> 0f; t2 in 0f..1f -> t2; else -> null }
    }

    private fun hit(b: Bullet, v: Actor) {
        if (v.isPlayer && godMode) {
            v.flinch = Tuning.HIT_FLINCH_SEC; v.flinchAngle = atan2(b.vy, b.vx)
            fx += Fx.PlayerHurt(v.flinchAngle + PI.toFloat(), 0f)
            return
        }
        val part = Part.roll(rng.nextFloat())
        val armorSlot = when (part) { Part.HEAD -> Slot.HELMET; Part.THORAX, Part.STOMACH -> Slot.ARMOR; else -> null }
        val armor = armorSlot?.let { v.equipment[it] }
        var dmg = b.ammo.damage * b.damageMult
        var blocked = false
        val aspec = armor?.def?.armor
        if (armor != null && aspec != null && armor.durability > 0f) {
            val durFrac = armor.durability / aspec.maxDurability
            val chance = Combat.penChance(b.ammo.penetration, aspec.armorClass, durFrac)
            blocked = rng.nextFloat() > chance
            armor.durability = (armor.durability - b.ammo.armorDamage * (if (blocked) 10f else 6f)).coerceAtLeast(0f)
            if (armor.durability <= 0f && armorSlot != null) fx += Fx.ArmorBroken(v.id, armor.def.id, armorSlot)
            dmg = if (blocked) dmg * Tuning.BLOCKED_DAMAGE else dmg * (0.85f - 0.05f * aspec.armorClass).coerceAtLeast(0.5f)
        }
        if (!blocked && rng.nextFloat() < b.ammo.bleedChance) v.health.bleeding = true
        v.lastDamagedBy = b.owner
        v.lastDamageWeaponId = b.weaponId
        v.lastDamageTime = time
        v.bloom += Tuning.AIM_PUNCH_DEG
        val ang = atan2(b.vy, b.vx)
        v.flinch = Tuning.HIT_FLINCH_SEC; v.flinchAngle = ang
        fx += Fx.Blood(v.x, v.y, ang, v.id, part, blocked)
        val killed = v.health.damage(part, dmg)
        if (b.owner.isPlayer) fx += Fx.HitMarker(killed, part == Part.HEAD, blocked)
        if (v.isPlayer) {
            fx += Fx.PlayerHurt(ang + PI.toFloat(), dmg)
            log.hitsOnPlayer += HitRecord(time, b.owner.id, b.owner.faction, b.weaponId, dist(b.owner.x, b.owner.y, v.x, v.y), dmg, killed)
        }
        v.brain?.onDamaged(this, v, b.owner)
        if (killed) kill(v, b.owner, part, shotAngle = ang, weaponId = b.weaponId)
    }

    /** [shotAngle] is the way the killing bullet travelled; null when they bled out. */
    fun kill(v: Actor, by: Actor?, part: Part, bleed: Boolean = false, shotAngle: Float? = null, weaponId: String = "") {
        if (!v.alive) return
        v.alive = false
        v.triggerHeld = false
        val fall = DeathFall.of(v.aim, shotAngle)
        v.deathFall = fall
        v.deathAngle = shotAngle ?: v.aim
        fx += Fx.BodyFall(v.id, v.x, v.y, v.deathAngle, part, fall, Load.ofKg(v.equipment.totalWeight()), v.surface, v.indoors, v.faction)
        v.killedBy = when { bleed && by == null -> "Blood loss"; by == null -> "Unknown"; else -> by.name }
        v.killedPart = part
        if (by != null) {
            v.killedWeapon = weaponId.ifEmpty { null }
            v.killedDistance = dist(by.x, by.y, v.x, v.y)
            v.killedFromAngle = atan2(by.y - v.y, by.x - v.x)
        }
        if (v.surrendered && by != null && by.isPlayer) { log.goodwillLost = true; fx += Fx.Message("A Wader with his hands up. Mira will hear of it.") }
        for (o in actors) if (o.alive && o !== v) o.brain?.onAllyDown(this, o, v, by)
        if (by != null && by.isPlayer && !v.isPlayer) {
            log.kills += KillRecord(v.name, v.faction, weaponId, map.areaAt(v.x, v.y), dist(by.x, by.y, v.x, v.y), part)
            val base = if (v.faction == Faction.PMC || v.faction == Faction.KEEPER) 450 else 150
            xp += if (part == Part.HEAD) (base * 1.5f).toInt() else base
            kills += "${v.name} (${part.label})"
            fx += Fx.Message("Killed ${v.name}")
        }
        if (openBody === v) openBody = null
    }

    // ───────────────────────────────── healing ───────────────────────────────

    /** A bot's voice: an event for the sound, and a noise other bots hear. [aboutX], [aboutY] is the enemy it saw, if any. */
    fun bark(a: Actor, kind: BarkKind, radius: Float, aboutX: Float = a.x, aboutY: Float = a.y) {
        fx += Fx.Bark(a.id, a.x, a.y, kind)
        log.barks += BarkRecord(time, a.id, kind, dist(a.x, a.y, player.x, player.y))
        noisesMade += Noise(a.x, a.y, radius, a, false, bark = kind, aboutX = aboutX, aboutY = aboutY)
    }

    /** The Lockkeeper's handbell: heard over the whole map, and every keeper comes to it. */
    fun ringBell(a: Actor) {
        fx += Fx.Bell(a.x, a.y, a.id)
        log.barks += BarkRecord(time, a.id, BarkKind.SPOTTED, dist(a.x, a.y, player.x, player.y))
        noisesMade += Noise(a.x, a.y, Tuning.BELL_RADIUS, a, true, aboutX = a.x, aboutY = a.y, bell = true)
    }

    /** The Lockkeeper opened the sluice at ([x], [y]): the lamps near it go out for a while. */
    fun openSluice(x: Float, y: Float) {
        blackoutUntil = time + Tuning.SLUICE_BLACKOUT_SEC; blackoutX = x; blackoutY = y
        fx += Fx.SluiceOpen(x, y)
    }

    /** Picks the right med for the situation and starts using it. */
    fun startHeal(a: Actor): Boolean {
        if (a.healing || a.reloading) return false
        val needsHp = Part.values().any { a.health[it] < a.health.max[it.ordinal] }
        val blacked = Part.values().any { a.health.blacked(it) }
        // Hit points go to parts that still work: a medkit does nothing for a dead limb.
        val canMend = Part.values().any { !a.health.blacked(it) && a.health[it] < a.health.max[it.ordinal] }
        val pick = when {
            // Bleeding comes first: it eats whatever a splint or a surgery kit just put back.
            a.health.bleeding && (!needsHp || blacked) ->
                (if (blacked) a.equipment.findMed { it.stopsBleed && it.fixesBlacked } else null)
                    ?: a.equipment.findMed { it.stopsBleed && it.healPool == 0 } ?: a.equipment.findMed { it.stopsBleed }
            blacked -> a.equipment.findMed { it.restoresLimb > 0f } ?: a.equipment.findMed { it.fixesBlacked } ?: (if (canMend) a.equipment.findMed { it.healPool > 0 } else null)
            needsHp -> a.equipment.findMed { it.healPool > 0 }
            else -> null
        } ?: (if (a.health.bleeding) a.equipment.findMed { it.stopsBleed } else null)
        if (pick == null) { if (a.isPlayer) fx += Fx.Message(when { a.health.bleeding || canMend -> "No meds"; blacked -> "Needs a splint"; else -> "Healthy" }); return false }
        a.healItem = pick.second
        a.healTotal = pick.second.def.med!!.useSec
        a.healLeft = a.healTotal
        fx += Fx.HealStart(a.id, pick.second.def.id, a.healTotal)
        return true
    }

    fun cancelHeal(a: Actor) {
        val item = a.healItem
        if (a.healing && item != null) fx += Fx.HealEnd(a.id, item.def.id, false)
        a.healLeft = 0f; a.healItem = null
    }

    private fun finishHeal(a: Actor) {
        val item = a.healItem ?: return
        val med = item.def.med ?: return
        a.healItem = null
        if (!a.equipment.removeAnywhere(item)) { fx += Fx.HealEnd(a.id, item.def.id, false); return }
        fx += Fx.HealEnd(a.id, item.def.id, true)
        if (med.stopsBleed) a.health.bleeding = false
        a.health.heal(med.healPool.toFloat(), med.fixesBlacked)
        if (med.restoresLimb > 0f) a.health.restoreLimb(med.restoresLimb)
        if (med.staminaBack > 0) a.stamina = minOf(a.staminaMax, a.stamina + med.staminaBack)
        if (a.isPlayer) fx += Fx.Message("Used ${item.def.short}")
    }

    // ───────────────────────────────── interaction ───────────────────────────

    fun nearestInteractable(a: Actor = player): Interactable? {
        val r = Tuning.INTERACT_RADIUS
        var best: Interactable? = null; var bestD = r
        fun consider(d: Float, i: () -> Interactable) { if (d < bestD) { bestD = d; best = i() } }
        for (e in map.extracts) if (e.kind == ExtractKind.PAID && e.id !in extractPaid && e.contains(a.x, a.y)) return Interactable.PayI(e)
        for (b in boxes) if (!b.emptied) consider(dist(a.x, a.y, b.x, b.y)) { Interactable.BoxI(b) }
        for (o in actors) if (!o.alive && o !== a) consider(dist(a.x, a.y, o.x, o.y)) { Interactable.BodyI(o) }
        // There is one wheel and it is a way out: somebody lying dead in front of it must not hide its key.
        val wheel = dist(a.x, a.y, map.powerSwitch.first, map.powerSwitch.second)
        if (!powerOn && wheel < r) consider(wheel * Tuning.WHEEL_PREFERENCE) { Interactable.PowerI() }
        for (d in map.doors.values) {
            val dd = dist(a.x, a.y, d.x + 0.5f, d.y + 0.5f)
            consider(dd + Tuning.DOOR_PREFERENCE_PENALTY) { Interactable.DoorI(d, doorLabel(a, d)) }
        }
        return best
    }

    private fun doorLabel(a: Actor, d: Door): String = when {
        d.open -> "Close door"
        d.locked && hasKey(a, d.lockId) -> "Unlock door"
        d.locked -> "Locked"
        else -> "Open door"
    }

    fun hasKey(a: Actor, lock: String?) = lock != null && a.equipment.allStacks().any { it.def.opensLock == lock }

    fun interact(a: Actor = player) {
        when (val i = nearestInteractable(a)) {
            is Interactable.DoorI -> toggleDoor(a, i.door)
            is Interactable.BoxI -> {
                if (openBox !== i.box) fx += Fx.ContainerOpened(i.box.id, i.box.kind, i.box.x, i.box.y, i.box.fullySearched)
                openBox = i.box; openBody = null
            }
            is Interactable.BodyI -> { openBody = i.body; openBox = null }
            is Interactable.PowerI -> { powerOn = true; log.wheelTurned = true; fx += Fx.Message("Sluice wheel turned: the Sluice Gate is open"); fx += Fx.PowerOn(map.powerSwitch.first, map.powerSwitch.second); noisesMade += Noise(map.powerSwitch.first, map.powerSwitch.second, Tuning.SWITCH_NOISE_RADIUS, a, true) }
            is Interactable.PayI -> pay(a, i.extract)
            null -> {}
        }
    }

    fun toggleDoor(a: Actor, d: Door): Boolean {
        if (d.locked) {
            if (!hasKey(a, d.lockId)) {
                if (a.isPlayer) fx += Fx.Message("Locked: needs a key")
                fx += Fx.DoorEvent(d.x, d.y, DoorAction.RATTLE, a.id, a.isPlayer)
                return false
            }
            d.locked = false
            fx += Fx.DoorEvent(d.x, d.y, DoorAction.UNLOCK, a.id, a.isPlayer)
            if (a.isPlayer) fx += Fx.Message("Unlocked")
        }
        if (d.open) {
            // Don't close a door on someone standing in it.
            if (actors.any { it.alive && overlapsTile(it, d.x, d.y) }) return false
            d.open = false
        } else d.open = true
        fx += Fx.DoorEvent(d.x, d.y, if (d.open) DoorAction.OPEN else DoorAction.CLOSE, a.id, a.isPlayer)
        noisesMade += Noise(d.x + 0.5f, d.y + 0.5f, Tuning.DOOR_NOISE_RADIUS, a, false)
        return true
    }

    /** True if [a]'s body overlaps tile ([tx], [ty]): a door must not close on someone's shoulder and wall them in. */
    private fun overlapsTile(a: Actor, tx: Int, ty: Int): Boolean {
        val nx = a.x.coerceIn(tx.toFloat(), tx + 1f); val ny = a.y.coerceIn(ty.toFloat(), ty + 1f)
        return (a.x - nx) * (a.x - nx) + (a.y - ny) * (a.y - ny) < a.radius * a.radius
    }

    private fun pay(a: Actor, e: ExtractDef) {
        val have = a.equipment.carryGrids(true).sumOf { it.count(Catalog.MONEY) }
        if (have < e.cost) { fx += Fx.Message("Need ${Words.marks(e.cost)} in your bag"); return }
        var left = e.cost
        for (g in a.equipment.carryGrids(true)) { left -= g.take(Catalog.MONEY, left); if (left == 0) break }
        extractPaid += e.id
        fx += Fx.Message("Paid. Wait at ${e.name}")
    }

    fun closeLoot() {
        openBox?.let { fx += Fx.ContainerClosed(it.id, it.kind, it.x, it.y) }
        openBox = null; openBody = null
    }

    private fun countSearched(b: LootBox) {
        if (b.kind != ContainerKind.GROUND && b.fullySearched) log.noteSearched(b.id, map.areaAt(b.x, b.y))
    }

    private fun updateSearch(dt: Float) {
        openBody?.let { if (dist(player.x, player.y, it.x, it.y) > Tuning.LOOT_CLOSE_RADIUS) closeLoot() }
        val b = openBox ?: return
        if (dist(player.x, player.y, b.x, b.y) > Tuning.LOOT_CLOSE_RADIUS || !player.alive) { closeLoot(); return }
        if (b.fullySearched) { countSearched(b); return }
        b.searchProgress += dt
        val per = b.kind.searchPerItem
        while (b.searchProgress >= per && !b.fullySearched) {
            b.searchProgress -= per
            b.revealed++
            xp += Tuning.SEARCH_XP_PER_ITEM
            fx += Fx.SearchReveal(b.id, b.kind, b.grid.items[b.revealed - 1].stack.def.id, b.revealed - 1, b.x, b.y)
        }
        countSearched(b)
    }

    /** Visible items of a box: only the revealed ones. */
    fun visibleItems(b: LootBox): List<Placed> = b.grid.items.take(b.revealed)

    /** Move an item from the open box/body onto the player. Returns true on success. */
    fun takeFromOpen(stack: ItemStack): Boolean {
        val box = openBox
        val body = openBody
        if (box != null) {
            if (box.grid.items.indexOfFirst { it.stack === stack }.let { it < 0 || it >= box.revealed }) return false
            val before = stack.count
            val left = player.equipment.pickUp(stack)
            if (left == before) { fx += Fx.Message("No room"); return false }
            if (left == 0) { box.grid.remove(stack); box.revealed-- }
            return true
        }
        if (body != null && !body.alive) {
            if (!body.equipment.allStacks().any { it === stack }) return false
            val before = stack.count
            val wasSlot = body.equipment.slots.entries.firstOrNull { it.value === stack }?.key
            // What lies in a rig or a bag comes with it, so it is found too.
            val newlyFound = (listOf(stack) + stack.grid?.items.orEmpty().map { it.stack }).filter { !it.foundInRaid }
            newlyFound.forEach { it.foundInRaid = true }
            body.equipment.removeAnywhere(stack)
            val left = player.equipment.pickUp(stack)
            if (left == 0) return true
            if (left == before) newlyFound.forEach { it.foundInRaid = false }
            // Put back whatever did not fit.
            if (wasSlot != null && left == before) body.equipment.slots[wasSlot] = stack
            else if (body.equipment.carryGrids(true).none { it.add(stack) == 0 }) dropOnGround(body.x, body.y, stack)
            if (left == before) { fx += Fx.Message("No room"); return false }
            return true
        }
        return false
    }

    /** Move an item from the player into the open box (or onto the ground if nothing is open). */
    fun putFromPlayer(stack: ItemStack): Boolean {
        if (player.healItem === stack) return false
        // Filled rigs/backpacks can't nest in other grids (ground included), so they'd vanish.
        if (stack.grid?.isEmpty() == false) { fx += Fx.Message("Empty it first"); return false }
        val target = openBox?.grid
        if (target != null) {
            if (!openBox!!.fullySearched) { fx += Fx.Message("Finish searching first"); return false }
            val undo = player.equipment.detach(stack) ?: return false
            if (!target.tryAdd(stack)) { undo(); fx += Fx.Message("No room"); return false }
            openBox!!.revealed = target.items.size
            return true
        }
        if (!player.equipment.removeAnywhere(stack)) return false
        dropOnGround(player.x, player.y, stack, player.id)
        return true
    }

    fun dropOnGround(x: Float, y: Float, stack: ItemStack, byId: Int = -1) {
        // A gun a Wader gave up or swapped out is a find for whoever lifts it; what the player drops himself stays what it was.
        if (byId >= 0 && byId != player.id) stack.foundInRaid = true
        fx += Fx.ItemDropped(byId, stack.def.id, stack.count, x, y)
        val near = boxes.firstOrNull { it.kind == ContainerKind.GROUND && dist(it.x, it.y, x, y) < 1.2f }
        val box = near ?: LootBox(newId(), ContainerKind.GROUND, x, y).also { boxes += it }
        if (box.grid.add(stack) > 0) { val extra = LootBox(newId(), ContainerKind.GROUND, x + 0.3f, y + 0.3f); boxes += extra; extra.grid.add(stack); extra.revealed = extra.grid.items.size }
        box.revealed = box.grid.items.size
    }

    /** Moves an item into the secure container, or back out of it into the bags. */
    fun toggleSecure(stack: ItemStack): Boolean {
        val e = player.equipment
        if (player.healItem === stack) return false
        if (e.secure.contains(stack)) {
            val undo = e.detach(stack)!!
            if (!tryAddAcross(e.carryGrids(), stack)) { undo(); fx += Fx.Message("No room in your bags"); return false }
            return true
        }
        val undo = if (stack.grid == null) e.detach(stack) else null
        if (undo == null) { fx += Fx.Message("Can't go in the lockbox"); return false }
        if (!e.secure.tryAdd(stack)) { undo(); fx += Fx.Message("The lockbox is full"); return false }
        return true
    }

    /** Drag-and-drop: put an item on an exact cell of one of the player's trays, from another tray or the open box. */
    fun placeInPlayerGrid(stack: ItemStack, target: Grid, x: Int, y: Int, rotated: Boolean): Boolean {
        if (player.healItem === stack) return false
        // A worn bag or rig dropped on its own tray would be removed and then placed inside itself, and be gone.
        if (stack.grid === target) return false
        val box = openBox
        val inBox = box != null && box.grid.items.indexOfFirst { it.stack === stack }.let { it in 0 until box.revealed }
        val wasRotated = stack.rotated
        if (inBox) {
            stack.rotated = rotated
            // Place before removing: what is revealed goes by order in the box, so a refused item must never leave it.
            if (!target.placeAt(stack, x, y)) { stack.rotated = wasRotated; fx += Fx.Message(NO_ROOM_THERE); return false }
            box!!.grid.remove(stack); box.revealed--
            return true
        }
        val undo = player.equipment.detach(stack) ?: return false
        stack.rotated = rotated
        if (!target.placeAt(stack, x, y)) { stack.rotated = wasRotated; undo(); fx += Fx.Message(NO_ROOM_THERE); return false }
        return true
    }

    /** Uses a med from the inventory screen. */
    fun useItem(stack: ItemStack) {
        stack.def.ammo?.let { a ->
            if (player.weapon?.def?.weapon?.caliber != a.caliber) fx += Fx.Message("Does not fit the gun in your hands")
            else startReload(player, stack.def)
            return
        }
        val med = stack.def.med ?: return
        if (player.healing || player.reloading) return
        if (med.restoresLimb > 0f && Part.values().none { !it.isVital && player.health.blacked(it) }) { fx += Fx.Message("No broken limb"); return }
        if (med.staminaBack > 0 && player.stamina >= player.staminaMax) { fx += Fx.Message("You are not tired"); return }
        val h = player.health
        val hurt = Part.values().filter { h[it] < h.max[it.ordinal] }
        val helps = med.restoresLimb > 0f || med.staminaBack > 0 || (med.stopsBleed && h.bleeding) ||
            (med.healPool > 0 && hurt.any { !h.blacked(it) }) || (med.fixesBlacked && hurt.any { !it.isVital && h.blacked(it) })
        if (!helps) { fx += Fx.Message(if (hurt.isEmpty()) "Healthy" else "That would not help"); return }
        player.healItem = stack
        player.healTotal = med.useSec
        player.healLeft = med.useSec
        fx += Fx.HealStart(player.id, stack.def.id, med.useSec)
    }

    // ───────────────────────────────── extraction ────────────────────────────

    private fun updateExtraction(dt: Float) {
        val e = map.extracts.firstOrNull { it.contains(player.x, player.y) && extractOpen(it) }
        if (e == null) {
            extractingAt?.let { fx += Fx.ExtractAborted(it.id) }
            extractingAt = null; extractTimer = 0f; return
        }
        if (extractingAt !== e) {
            extractingAt?.let { fx += Fx.ExtractAborted(it.id) }
            extractingAt = e; extractTimer = 0f
            fx += Fx.ExtractStarted(e.id, e.name, extractSeconds)
        }
        extractTimer += dt
        if (extractTimer >= extractSeconds) {
            status = if (time >= Tuning.SURVIVE_TIME_SEC || xp >= Tuning.SURVIVE_XP) RaidStatus.SURVIVED else RaidStatus.RUN_THROUGH
            if (status == RaidStatus.SURVIVED) xp += 300
            log.exitId = e.id
            fx += Fx.ExtractFinished(e.id, e.name, status)
        }
    }

    companion object {
        private const val NO_ROOM_THERE = "No room there"
        /** A stick or move vector shorter than this is not moving. */
        private const val MOVING = 0.1f

        fun angleDiff(a: Float, b: Float): Float {
            var d = (a - b) % (2 * PI.toFloat())
            if (d > PI) d -= 2 * PI.toFloat()
            if (d < -PI) d += 2 * PI.toFloat()
            return abs(d)
        }
    }
}

object Combat {
    /**
     * Chance a round penetrates armor. Armor class n stops rounds with
     * penetration below ~10n while durability is high; wear lowers the bar.
     */
    fun penChance(pen: Float, armorClass: Int, durFrac: Float): Float {
        val effective = armorClass * 10f * (0.45f + 0.55f * durFrac)
        return when {
            pen >= effective + 15f -> 0.95f
            pen >= effective -> 0.6f + 0.35f * (pen - effective) / 15f
            pen >= effective - 15f -> 0.6f * (pen - (effective - 15f)) / 15f
            else -> 0.02f
        }
    }
}
