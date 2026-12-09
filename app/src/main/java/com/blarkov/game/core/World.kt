package com.blarkov.game.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Things the renderer and HUD react to. Drained once per frame by the app. */
sealed class Fx {
    data class Shot(val x: Float, val y: Float, val angle: Float, val byPlayer: Boolean, val loud: Float) : Fx()
    data class Tracer(val x0: Float, val y0: Float, val x1: Float, val y1: Float) : Fx()
    data class Impact(val x: Float, val y: Float) : Fx()
    data class Blood(val x: Float, val y: Float, val angle: Float) : Fx()
    data class HitMarker(val kill: Boolean, val head: Boolean, val armor: Boolean) : Fx()
    data class PlayerHurt(val fromAngle: Float, val amount: Float) : Fx()
    data class Message(val text: String) : Fx()
    object ReloadDone : Fx()
    object DryFire : Fx()
}

class Bullet(
    var x: Float, var y: Float, val vx: Float, val vy: Float,
    val ammo: AmmoSpec, val damageMult: Float, val owner: Actor,
    var travelled: Float = 0f,
)

class Noise(val x: Float, val y: Float, val radius: Float, val source: Actor, val gunshot: Boolean)

/** A searchable container (crate, safe, dropped items). Items are revealed one by one while searching. */
class LootBox(val id: Int, val kind: ContainerKind, val x: Float, val y: Float) {
    val grid = Grid(kind.gw, kind.gh)
    var revealed = 0
    var searchProgress = 0f
    val fullySearched get() = revealed >= grid.items.size
}

enum class RaidStatus { IN_PROGRESS, SURVIVED, RUN_THROUGH, KIA, MIA }

/** Something the USE button would act on right now. */
/** [key] names the target and action, so a tap can be checked against what the player saw. */
sealed class Interactable(val label: String, val key: String) {
    class DoorI(val door: Door, label: String) : Interactable(label, "door:${door.x},${door.y}:$label")
    class BoxI(val box: LootBox) : Interactable("Search ${box.kind.label}", "box:${box.id}")
    class BodyI(val body: Actor) : Interactable("Loot ${body.name}", "body:${body.id}")
    class PowerI : Interactable("Turn on power", "power")
    class PayI(val extract: ExtractDef) : Interactable("Pay ${extract.cost} RUB: ${extract.name}", "pay:${extract.id}")
}

/**
 * One raid. Call [update] at a fixed step from a single game thread; read state
 * from the same thread (the app copies what the HUD needs into snapshots).
 */
class World(val map: GameMap, val rng: Random = Random(System.nanoTime())) {
    val actors = ArrayList<Actor>()
    val boxes = ArrayList<LootBox>()
    val bullets = ArrayList<Bullet>()
    val noises = ArrayList<Noise>()
    val fx = ArrayList<Fx>()
    lateinit var player: Actor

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
    var openBody: Actor? = null

    var kills = ArrayList<String>()
    var xp = 0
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

    fun extractOpen(e: ExtractDef): Boolean = extractActive[e.id] == true && when (e.kind) {
        ExtractKind.POWER -> powerOn
        ExtractKind.PAID -> e.id in extractPaid
        else -> true
    }

    // ───────────────────────────────── update ────────────────────────────────

    fun update(dt: Float) {
        if (status != RaidStatus.IN_PROGRESS) return
        time += dt
        noises.clear()
        for (a in actors) if (a.alive) updateActor(a, dt)
        separateActors()
        for (i in actors.indices) { val a = actors[i]; if (a.alive && !a.isPlayer) a.brain?.update(this, a, dt) }
        if (leaving.isNotEmpty()) { actors.removeAll(leaving); leaving.clear() }
        updateBullets(dt)
        updateSearch(dt)
        updateExtraction(dt)
        if (time >= nextWaveAt) { nextWaveAt += 300f; Spawner.scavWave(this) }
        if (!player.alive) status = RaidStatus.KIA
        else if (timeLeft <= 0f && status == RaidStatus.IN_PROGRESS) status = RaidStatus.MIA
    }

    private fun updateActor(a: Actor, dt: Float) {
        // Movement with axis-separated collision so actors slide along walls.
        val len = hypot(a.moveX, a.moveY)
        val mx = if (len > 1f) a.moveX / len else a.moveX
        val my = if (len > 1f) a.moveY / len else a.moveY
        val sp = a.maxSpeed()
        a.speedNow = hypot(mx, my) * sp
        val nx = a.x + mx * sp * dt
        if (map.circleFree(nx, a.y, a.radius)) a.x = nx
        val ny = a.y + my * sp * dt
        if (map.circleFree(a.x, ny, a.radius)) a.y = ny
        if (a.speedNow > 3f && !a.crouch) {
            a.footstepTimer -= dt
            if (a.footstepTimer <= 0f) { a.footstepTimer = 0.45f; noises += Noise(a.x, a.y, 7f, a, false) }
        }

        // Recoil recovery.
        val wep = a.weapon
        val spec = wep?.def?.weapon
        a.sinceShot += dt
        if (spec != null && a.sinceShot > 60f / spec.rpm + 0.1f) a.bloom = (a.bloom - spec.recoilRecovery * dt).coerceAtLeast(0f)
        if (a.fireCooldown > 0f) a.fireCooldown -= dt

        // Reload.
        if (a.reloadLeft > 0f) {
            a.reloadLeft -= dt
            if (a.reloadLeft <= 0f) { a.reloadLeft = 0f; finishReload(a) }
        }
        // Healing.
        if (a.healLeft > 0f) {
            a.healLeft -= dt
            if (a.healLeft <= 0f) { a.healLeft = 0f; finishHeal(a) }
        }
        // Bleeding drains the stomach and spreads once it is blacked.
        if (a.health.bleeding) {
            if (a.health.damage(Part.STOMACH, 0.9f * dt)) kill(a, a.lastDamagedBy, Part.STOMACH, bleed = true)
        }

        // Trigger.
        if (a.triggerHeld && wep != null && spec != null && !a.reloading && !a.healing) {
            val auto = wep.fireMode == FireMode.AUTO
            if ((auto || !a.triggerWasHeld) && a.fireCooldown <= 0f) {
                if (wep.magCount > 0) fire(a, wep, spec)
                else if (!a.triggerWasHeld) { if (a.isPlayer) fx += Fx.DryFire; startReload(a) }
            }
        }
        a.triggerWasHeld = a.triggerHeld
    }

    private fun separateActors() {
        for (i in actors.indices) {
            val a = actors[i]; if (!a.alive) continue
            for (j in i + 1 until actors.size) {
                val b = actors[j]; if (!b.alive) continue
                val dx = b.x - a.x; val dy = b.y - a.y
                val d2 = dx * dx + dy * dy
                val min = a.radius + b.radius
                if (d2 < min * min && d2 > 1e-6f) {
                    val d = sqrt(d2); val push = (min - d) / 2f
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
        val mx = a.x + cos(a.aim) * 0.55f
        val my = a.y + sin(a.aim) * 0.55f
        repeat(spec.pellets) {
            // Triangular distribution: most shots near the centre, some at the edge of the cone.
            val off = (rng.nextFloat() - rng.nextFloat()) * spreadRad * (if (spec.pellets > 1) 1.3f else 1f)
            val ang = a.aim + off
            bullets += Bullet(a.x, a.y, cos(ang) * ammo.speed, sin(ang) * ammo.speed, ammo, spec.damageMult, a)
        }
        a.bloom = (a.bloom + spec.recoilKick * (if (a.crouch) 0.7f else 1f)).coerceAtMost(spec.recoilMax)
        noises += Noise(a.x, a.y, spec.loudness, a, true)
        fx += Fx.Shot(mx, my, a.aim, a.isPlayer, spec.loudness)
        if (a.healing) cancelHeal(a)
    }

    fun startReload(a: Actor): Boolean {
        val wep = a.weapon ?: return false
        val spec = wep.def.weapon ?: return false
        if (a.reloading || a.healing) return false
        val ammo = a.equipment.bestAmmo(spec.caliber, wep.magAmmo) ?: run {
            if (a.isPlayer) fx += Fx.Message("No ${spec.caliber.label} ammo")
            return false
        }
        if (wep.magCount >= spec.magSize && ammo === wep.magAmmo) return false
        a.reloadTotal = spec.reloadSec + if (wep.magCount == 0) spec.emptyReloadExtraSec else 0f
        a.reloadLeft = a.reloadTotal
        return true
    }

    private fun finishReload(a: Actor) {
        val wep = a.weapon ?: return
        val spec = wep.def.weapon ?: return
        val ammo = a.equipment.bestAmmo(spec.caliber, wep.magAmmo) ?: return
        if (wep.magAmmo !== ammo && wep.magCount > 0) {
            // Unload the old type back into the inventory before switching.
            val old = ItemStack(wep.magAmmo!!, wep.magCount)
            if (a.equipment.pickUp(old) > 0) dropOnGround(a.x, a.y, old)
            wep.magCount = 0
        }
        val got = a.equipment.takeAmmo(ammo, spec.magSize - wep.magCount)
        wep.magCount += got
        wep.magAmmo = ammo
        if (a.isPlayer) fx += Fx.ReloadDone
    }

    fun cancelReload(a: Actor) { a.reloadLeft = 0f }

    fun swapWeapon(a: Actor) {
        val other = if (a.activeSlot == Slot.PRIMARY) Slot.HOLSTER else Slot.PRIMARY
        if (a.equipment[other] == null) return
        a.activeSlot = other
        a.reloadLeft = 0f
        a.fireCooldown = 0.4f
        a.bloom = 0f
    }

    fun toggleFireMode(a: Actor) {
        val w = a.weapon ?: return
        val modes = w.def.weapon?.modes ?: return
        w.modeIndex = (w.modeIndex + 1) % modes.size
        if (a.isPlayer) fx += Fx.Message(w.fireMode.name)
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
            fx += Fx.Tracer(b.x, b.y, hx, hy)
            b.travelled += hypot(hx - b.x, hy - b.y)
            when {
                hitActor != null && hitT <= wallT && hitT <= 1f -> { hit(b, hitActor); it.remove() }
                wallT <= 1f -> { fx += Fx.Impact(hx, hy); it.remove() }
                b.travelled > 70f -> it.remove()
                else -> { b.x = ex; b.y = ey }
            }
        }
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
            dmg = if (blocked) dmg * 0.22f else dmg * (0.85f - 0.05f * aspec.armorClass).coerceAtLeast(0.5f)
        }
        if (!blocked && rng.nextFloat() < b.ammo.bleedChance) v.health.bleeding = true
        v.lastDamagedBy = b.owner
        v.lastDamageTime = time
        v.bloom += 3f // aim punch
        val ang = atan2(b.vy, b.vx)
        fx += Fx.Blood(v.x, v.y, ang)
        val killed = v.health.damage(part, dmg)
        if (b.owner.isPlayer) fx += Fx.HitMarker(killed, part == Part.HEAD, blocked)
        if (v.isPlayer) fx += Fx.PlayerHurt(ang + PI.toFloat(), dmg)
        v.brain?.onDamaged(this, v, b.owner)
        if (killed) kill(v, b.owner, part)
    }

    fun kill(v: Actor, by: Actor?, part: Part, bleed: Boolean = false) {
        if (!v.alive) return
        v.alive = false
        v.triggerHeld = false
        v.killedBy = when { bleed && by == null -> "Blood loss"; by == null -> "Unknown"; else -> by.name }
        v.killedPart = part
        if (by != null && by.isPlayer && !v.isPlayer) {
            val base = if (v.faction == Faction.PMC) 450 else 150
            xp += if (part == Part.HEAD) (base * 1.5f).toInt() else base
            kills += "${v.name} (${part.label})"
            fx += Fx.Message("Killed ${v.name}")
        }
        if (openBody === v) openBody = null
    }

    // ───────────────────────────────── healing ───────────────────────────────

    /** Picks the right med for the situation and starts using it. */
    fun startHeal(a: Actor): Boolean {
        if (a.healing || a.reloading) return false
        val needsHp = Part.values().any { a.health[it] < a.health.max[it.ordinal] }
        val pick = when {
            a.health.bleeding && !needsHp -> a.equipment.findMed { it.stopsBleed && it.healPool == 0 } ?: a.equipment.findMed { it.stopsBleed }
            Part.values().any { a.health.blacked(it) } -> a.equipment.findMed { it.fixesBlacked } ?: a.equipment.findMed { it.healPool > 0 }
            needsHp -> a.equipment.findMed { it.healPool > 0 }
            else -> null
        } ?: (if (a.health.bleeding) a.equipment.findMed { it.stopsBleed } else null)
        if (pick == null) { if (a.isPlayer) fx += Fx.Message(if (needsHp || a.health.bleeding) "No meds" else "Healthy"); return false }
        a.healItem = pick.second
        a.healTotal = pick.second.def.med!!.useSec
        a.healLeft = a.healTotal
        return true
    }

    fun cancelHeal(a: Actor) { a.healLeft = 0f; a.healItem = null }

    private fun finishHeal(a: Actor) {
        val item = a.healItem ?: return
        val med = item.def.med ?: return
        a.healItem = null
        if (!a.equipment.removeAnywhere(item)) return
        if (med.stopsBleed) a.health.bleeding = false
        a.health.heal(med.healPool.toFloat(), med.fixesBlacked)
        if (a.isPlayer) fx += Fx.Message("Used ${item.def.short}")
    }

    // ───────────────────────────────── interaction ───────────────────────────

    fun nearestInteractable(a: Actor = player): Interactable? {
        val r = 1.6f
        var best: Interactable? = null; var bestD = r
        fun consider(d: Float, i: () -> Interactable) { if (d < bestD) { bestD = d; best = i() } }
        for (e in map.extracts) if (e.kind == ExtractKind.PAID && e.id !in extractPaid && e.contains(a.x, a.y)) return Interactable.PayI(e)
        for (b in boxes) consider(dist(a.x, a.y, b.x, b.y)) { Interactable.BoxI(b) }
        for (o in actors) if (!o.alive && o !== a) consider(dist(a.x, a.y, o.x, o.y)) { Interactable.BodyI(o) }
        if (!powerOn) consider(dist(a.x, a.y, map.powerSwitch.first, map.powerSwitch.second)) { Interactable.PowerI() }
        for (d in map.doors.values) {
            val dd = dist(a.x, a.y, d.x + 0.5f, d.y + 0.5f)
            consider(dd + 0.3f) { Interactable.DoorI(d, doorLabel(a, d)) }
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
            is Interactable.BoxI -> { openBox = i.box; openBody = null }
            is Interactable.BodyI -> { openBody = i.body; openBox = null }
            is Interactable.PowerI -> { powerOn = true; fx += Fx.Message("Power on: Rail Yard Gate is open"); noises += Noise(map.powerSwitch.first, map.powerSwitch.second, 25f, a, true) }
            is Interactable.PayI -> pay(a, i.extract)
            null -> {}
        }
    }

    fun toggleDoor(a: Actor, d: Door): Boolean {
        if (d.locked) {
            if (!hasKey(a, d.lockId)) { if (a.isPlayer) fx += Fx.Message("Locked: needs a key"); return false }
            d.locked = false
            if (a.isPlayer) fx += Fx.Message("Unlocked")
        }
        if (d.open) {
            // Don't close a door on someone standing in it.
            if (actors.any { it.alive && it.x.toInt() == d.x && it.y.toInt() == d.y }) return false
            d.open = false
        } else d.open = true
        noises += Noise(d.x + 0.5f, d.y + 0.5f, 5f, a, false)
        return true
    }

    private fun pay(a: Actor, e: ExtractDef) {
        val have = a.equipment.carryGrids(true).sumOf { it.count(Catalog.MONEY) }
        if (have < e.cost) { fx += Fx.Message("Need ${e.cost} RUB in your inventory"); return }
        var left = e.cost
        for (g in a.equipment.carryGrids(true)) { left -= g.take(Catalog.MONEY, left); if (left == 0) break }
        extractPaid += e.id
        fx += Fx.Message("Paid. Wait at ${e.name}")
    }

    fun closeLoot() { openBox = null; openBody = null }

    private fun updateSearch(dt: Float) {
        openBody?.let { if (dist(player.x, player.y, it.x, it.y) > 2.2f) closeLoot() }
        val b = openBox ?: return
        if (dist(player.x, player.y, b.x, b.y) > 2.2f || !player.alive) { closeLoot(); return }
        if (b.fullySearched) return
        b.searchProgress += dt
        val per = b.kind.searchPerItem
        while (b.searchProgress >= per && !b.fullySearched) {
            b.searchProgress -= per
            b.revealed++
            xp += 5
        }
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
            body.equipment.removeAnywhere(stack)
            val left = player.equipment.pickUp(stack)
            if (left == 0) return true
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
        dropOnGround(player.x, player.y, stack)
        return true
    }

    fun dropOnGround(x: Float, y: Float, stack: ItemStack) {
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
            e.secure.remove(stack)
            val left = e.carryGrids().fold(stack.count) { acc, g -> if (acc == 0) 0 else g.add(stack) }
            if (left > 0) { e.secure.add(stack); fx += Fx.Message("No room in your bags"); return false }
            return true
        }
        val undo = if (stack.grid == null) e.detach(stack) else null
        if (undo == null) { fx += Fx.Message("Can't go in the secure container"); return false }
        if (!e.secure.tryAdd(stack)) { undo(); fx += Fx.Message("Secure container is full"); return false }
        return true
    }

    /** Uses a med from the inventory screen. */
    fun useItem(stack: ItemStack) {
        val med = stack.def.med ?: return
        if (player.healing || player.reloading) return
        player.healItem = stack
        player.healTotal = med.useSec
        player.healLeft = med.useSec
    }

    // ───────────────────────────────── extraction ────────────────────────────

    private fun updateExtraction(dt: Float) {
        val e = map.extracts.firstOrNull { it.contains(player.x, player.y) && extractOpen(it) }
        if (e == null) { extractingAt = null; extractTimer = 0f; return }
        if (extractingAt !== e) { extractingAt = e; extractTimer = 0f }
        extractTimer += dt
        if (extractTimer >= extractSeconds) {
            status = if (time >= 7 * 60f || xp >= 300) RaidStatus.SURVIVED else RaidStatus.RUN_THROUGH
            if (status == RaidStatus.SURVIVED) xp += 300
        }
    }

    companion object {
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
