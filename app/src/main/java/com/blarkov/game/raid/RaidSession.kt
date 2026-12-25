package com.blarkov.game.raid

import com.blarkov.game.core.Actor
import com.blarkov.game.core.Coach
import com.blarkov.game.core.ExtractKind
import com.blarkov.game.core.Fx
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Interactable
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Part
import com.blarkov.game.core.Placed
import com.blarkov.game.core.RaidStatus
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Spawner
import com.blarkov.game.core.Words
import com.blarkov.game.core.Ripple
import com.blarkov.game.core.RippleTracker
import com.blarkov.game.core.Forecast
import com.blarkov.game.core.KillRecord
import com.blarkov.game.core.RaidLog
import com.blarkov.game.core.TaskChange
import com.blarkov.game.core.Tuning
import com.blarkov.game.core.World
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentLinkedQueue

/** What the Compose HUD shows. Immutable; published by the game thread ~15 times a second. */
data class HudState(
    val timeLeft: Int = 0,
    val timeTotal: Int = 1,
    /** Where the player faces, radians, world axes (+y south). */
    val aim: Float = 0f,
    val exits: List<ExitMark> = emptyList(),
    val area: String = "",
    val hp: List<Float> = List(Part.values().size) { 1f },
    val bleeding: Boolean = false,
    val weaponName: String = "",
    val mag: Int = 0,
    val magSize: Int = 0,
    val reserve: Int = 0,
    val ammoName: String = "",
    val fireMode: String = "",
    val reloadFrac: Float = 0f,
    val healFrac: Float = 0f,
    val crouch: Boolean = false,
    val interactLabel: String? = null,
    val interactKey: String? = null,
    val extractName: String? = null,
    val extractFrac: Float = 0f,
    val extracts: List<String> = emptyList(),
    val messages: List<String> = emptyList(),
    val lootOpen: Boolean = false,
    val status: RaidStatus = RaidStatus.IN_PROGRESS,
    /** Stamina as a share of the player's maximum, 0..1. */
    val stamina: Float = 1f,
    val sprinting: Boolean = false,
    /** Out of breath: no sprinting until stamina is back. */
    val breathless: Boolean = false,
    /** Sounds from outside sight as faint pulses at the screen edge, strongest first. */
    val ripples: List<Ripple> = emptyList(),
    /** A line from the Coach (first raid only), or null. Set through [RaidSession.coach]. */
    val coach: String? = null,
)

/** One exit for the compass strip: bearing from the player (radians, +y south), distance in tiles. */
data class ExitMark(val name: String, val open: Boolean, val note: String, val bearing: Float, val tiles: Float)

/** Loot/inventory view. Holds live ItemStack references: the UI only reads them and sends commands back. */
data class LootState(
    val version: Int = 0,
    val title: String = "",
    val searching: Boolean = false,
    val containerW: Int = 0,
    val containerH: Int = 0,
    val containerItems: List<UiItem> = emptyList(),
    val bodySlots: List<Pair<Slot, ItemStack>> = emptyList(),
    val bodyGrids: List<UiGrid> = emptyList(),
    val player: PlayerInv = PlayerInv(),
    /** Items in the open container and how many the search has uncovered so far. */
    val searchTotal: Int = 0,
    val searchDone: Int = 0,
    /** The latest message, for example why an item would not move. */
    val notice: String? = null,
    /** What each stack shown is worth, by [ItemStack.uid], worked out on the game thread: the stacks themselves change under the UI. */
    val worth: Map<Long, Int> = emptyMap(),
)

data class UiItem(val stack: ItemStack, val x: Int, val y: Int, val w: Int, val h: Int, val label: String, val count: Int)
data class UiGrid(val name: String, val w: Int, val h: Int, val items: List<UiItem>)
data class PlayerInv(val slots: Map<Slot, ItemStack> = emptyMap(), val grids: List<UiGrid> = emptyList(), val weight: Float = 0f, val value: Int = 0, val atRisk: Int = 0)

/** Joystick and button state, written from the UI thread, read on the game thread. */
class InputState {
    @Volatile var moveX = 0f
    @Volatile var moveY = 0f
    @Volatile var aimX = 0f
    @Volatile var aimY = 0f
    @Volatile var stickFire = false
    @Volatile var buttonFire = false
}

sealed class Cmd {
    object Reload : Cmd(); object Swap : Cmd(); object Mode : Cmd(); object Crouch : Cmd(); object Heal : Cmd()
    /** Carries the target the player saw ([Interactable.key]), so a stale tap can't act on something else (e.g. pay). */
    class Interact(val key: String) : Cmd()
    object CloseLoot : Cmd(); object OpenInventory : Cmd()
    class Take(val stack: ItemStack) : Cmd()
    class Put(val stack: ItemStack) : Cmd()
    class Use(val stack: ItemStack) : Cmd()
    class Secure(val stack: ItemStack) : Cmd()
    /** Drop an item on an exact cell of one of the player's trays ("Rig", "Pockets", "Backpack", "Secure"), turned or not. */
    class Place(val stack: ItemStack, val grid: String, val x: Int, val y: Int, val rotated: Boolean) : Cmd()
}

data class RaidResult(
    val status: RaidStatus,
    val seconds: Int,
    val xp: Int,
    val kills: List<String>,
    val killedBy: String?,
    val killedPart: String?,
    /** The player's equipment at the end (everything if alive, only the secure container if dead). */
    val survivor: Actor,
    val lootValue: Int,
    /** What the raid did, for tasks and the result screen. */
    val log: RaidLog = RaidLog(),
    /** Who or what finished the player, when [status] is KIA. */
    val killer: KillerInfo? = null,
    /** Task progress this raid changed. Filled in by the app after [com.blarkov.game.core.Profile.applyRaid]. */
    val taskChanges: List<TaskChange> = emptyList(),
    /** The first raid was lost and the gear came back ([com.blarkov.game.core.Words.GEAR_RETURNED]). Set by the app after applying the raid. */
    val gearReturned: Boolean = false,
)

/**
 * The death screen's facts. [angle] is the bearing from the player to the killer in radians (+y south); [distance] is in
 * tiles; [weaponId] is an item id, empty when unknown (bleeding out, for instance); [part] is the part hit last.
 */
data class KillerInfo(val name: String, val weaponId: String, val distance: Float, val angle: Float, val part: String)

/**
 * Owns one raid. [step] and [world] access happen only on the render/game
 * thread (RaidView's thread); the UI talks to it through [input] and [send].
 */
class RaidSession(
    map: GameMap,
    player: Actor,
    /** Called on the game thread whenever the secure container's contents change, so the app can checkpoint them. */
    private val onSecureChanged: (List<Placed>) -> Unit = {},
    /** A prebuilt world, for debug scenes that need a seeded or staged raid. */
    val world: World = Spawner.newRaid(map, player),
    private val onEnd: (RaidResult) -> Unit,
    /** The first raid's Coach speaks only when hints are on (a setting). */
    hints: Boolean = true,
) {
    private val coachAi: Coach? = if (world.firstRaid) Coach(hints) else null
    val input = InputState()
    private val cmds = ConcurrentLinkedQueue<Cmd>()
    private val _hud = MutableStateFlow(HudState())
    val hud: StateFlow<HudState> = _hud
    private val _loot = MutableStateFlow<LootState?>(null)
    val loot: StateFlow<LootState?> = _loot

    private var invOpen = false
    private var hudTimer = 0f
    private var lootVersion = 0
    private var lootDirty = true
    private val messages = ArrayDeque<Pair<String, Float>>()
    private var ended = false
    /** The renderer turns to the killer for this long before the result comes up. */
    private var sinceDeath = 0f
    private val ripples = RippleTracker()
    /** The Coach's line shown on the HUD until cleared (null) or replaced. Set from the game thread only. */
    var coach: String? = null
    private val startValue = player.equipment.totalValue()
    private var secureSig = secureSignature()

    private fun secureSignature() = world.player.equipment.secure.items.map { Triple(it.stack.uid, it.stack.count, it.x * 100 + it.y) }

    fun send(c: Cmd) { cmds.add(c) }

    /** Advance the simulation. Called on the game thread with a fixed dt. */
    fun step(dt: Float) {
        if (ended) return
        val w = world
        val p = w.player
        while (true) {
            val c = cmds.poll() ?: break
            lootDirty = true
            when (c) {
                Cmd.Reload -> w.startReload(p)
                Cmd.Swap -> w.swapWeapon(p)
                Cmd.Mode -> w.toggleFireMode(p)
                Cmd.Crouch -> p.crouch = !p.crouch
                Cmd.Heal -> w.startHeal(p)
                is Cmd.Interact -> if (w.nearestInteractable()?.key == c.key) w.interact()
                Cmd.CloseLoot -> { w.closeLoot(); invOpen = false }
                Cmd.OpenInventory -> { invOpen = true; w.closeLoot() }
                is Cmd.Take -> w.takeFromOpen(c.stack)
                is Cmd.Put -> w.putFromPlayer(c.stack)
                is Cmd.Use -> w.useItem(c.stack)
                is Cmd.Secure -> w.toggleSecure(c.stack)
                is Cmd.Place -> world.player.equipment.gridNamed(c.grid)?.let { g -> w.placeInPlayerGrid(c.stack, g, c.x, c.y, c.rotated) }
            }
        }
        val looting = w.openBox != null || w.openBody != null || invOpen
        if (p.alive && looting) { p.moveX = 0f; p.moveY = 0f; p.triggerHeld = false }
        else if (p.alive) {
            p.moveX = input.moveX; p.moveY = input.moveY
            if (input.aimX * input.aimX + input.aimY * input.aimY > 0.04f) p.aim = kotlin.math.atan2(input.aimY, input.aimX)
            else if (p.moveX * p.moveX + p.moveY * p.moveY > 0.04f && !input.buttonFire) p.aim = kotlin.math.atan2(p.moveY, p.moveX)
            p.triggerHeld = input.stickFire || input.buttonFire
            p.sprintHeld = kotlin.math.hypot(input.moveX, input.moveY) > Tuning.SPRINT_STICK
        }
        if (!p.alive || looting) p.sprintHeld = false
        val fxFrom = w.fx.size
        w.update(dt)
        coachAi?.let { coach = it.update(w, dt) }
        ripples.advance(dt)
        ripples.consume(w, fxFrom)
        // After update, so healing that uses a secure-container med is checkpointed too.
        secureSignature().let { if (it != secureSig) { secureSig = it; onSecureChanged(w.player.equipment.secure.items) } }
        for (f in w.fx) if (f is Fx.Message) { messages.addLast(f.text to 2.5f); if (messages.size > 4) messages.removeFirst() }
        for (i in messages.indices) messages[i] = messages[i].first to messages[i].second - dt
        while (messages.isNotEmpty() && messages.first().second <= 0f) messages.removeFirst()

        val lootOpen = w.openBox != null || w.openBody != null || invOpen
        hudTimer -= dt
        if (hudTimer <= 0f) {
            hudTimer = 1f / 15f
            publishHud()
            if (lootOpen) lootDirty = true
        }
        if (lootDirty) { lootDirty = false; publishLoot(lootOpen) }
        if (w.status == RaidStatus.KIA && (sinceDeath + dt).also { sinceDeath = it } < DEATH_LINGER_SEC) return
        if (w.status != RaidStatus.IN_PROGRESS) finish()
    }

    private fun publishHud() {
        val w = world; val p = w.player
        val wep = p.weapon
        val spec = wep?.def?.weapon
        val near = w.nearestInteractable()
        _hud.value = HudState(
            timeLeft = w.timeLeft.toInt(),
            timeTotal = w.raidLength.toInt().coerceAtLeast(1),
            aim = p.aim,
            exits = w.map.extracts.map { e ->
                val state = exitState(w, e)
                ExitMark(e.name, state == "open", state, kotlin.math.atan2(e.cy - p.y, e.cx - p.x), kotlin.math.hypot(e.cx - p.x, e.cy - p.y))
            },
            area = w.map.areaAt(p.x, p.y) ?: "Brackwater",
            hp = Part.values().map { p.health[it] / p.health.max[it.ordinal] },
            bleeding = p.health.bleeding,
            weaponName = wep?.def?.name ?: "Unarmed",
            mag = wep?.magCount ?: 0,
            magSize = spec?.magSize ?: 0,
            reserve = spec?.let { p.equipment.countAmmo(it.caliber) } ?: 0,
            ammoName = wep?.magAmmo?.short ?: "",
            fireMode = wep?.fireMode?.name ?: "",
            reloadFrac = if (p.reloading) 1f - p.reloadLeft / p.reloadTotal else 0f,
            healFrac = if (p.healing) 1f - p.healLeft / p.healTotal else 0f,
            crouch = p.crouch,
            interactLabel = near?.label,
            interactKey = near?.key,
            extractName = w.extractingAt?.name,
            extractFrac = (w.extractTimer / w.extractSeconds).coerceIn(0f, 1f),
            extracts = w.map.extracts.map { "${it.name}: ${exitState(w, it)}" },
            messages = messages.map { it.first },
            lootOpen = w.openBox != null || w.openBody != null || invOpen,
            status = w.status,
            stamina = (p.stamina / p.staminaMax).coerceIn(0f, 1f),
            sprinting = p.sprinting,
            breathless = p.breathless,
            ripples = ripples.snapshot(),
            coach = coach,
        )
    }

    private fun exitState(w: World, e: com.blarkov.game.core.ExtractDef) = when {
        w.extractActive[e.id] != true -> "closed"
        e.kind == ExtractKind.POWER && !w.powerOn -> "needs power"
        e.kind == ExtractKind.PAID && e.id !in w.extractPaid -> Words.marksShort(e.cost)
        else -> "open"
    }

    private fun publishLoot(open: Boolean) {
        if (!open) { if (_loot.value != null) _loot.value = null; return }
        val w = world
        val p = w.player
        val box = w.openBox
        val body = w.openBody
        val playerInv = PlayerInv(
            slots = HashMap(p.equipment.slots),
            grids = p.equipment.namedGrids().map { (n, g) -> uiGrid(n, g) },
            weight = p.equipment.totalWeight(),
            value = p.equipment.totalValue(),
            atRisk = p.equipment.valueAtRisk(),
        )
        lootVersion++
        val worth = HashMap<Long, Int>()
        fun note(s: ItemStack) { worth[s.uid] = s.totalValue(); s.grid?.items?.forEach { note(it.stack) } }
        p.equipment.allStacks().forEach(::note)
        box?.let { w.visibleItems(it).forEach { pl -> note(pl.stack) } }
        body?.equipment?.allStacks()?.forEach(::note)
        val notice = messages.lastOrNull()?.first
        _loot.value = when {
            box != null -> LootState(
                version = lootVersion, notice = notice, title = box.kind.label, searching = !box.fullySearched,
                containerW = box.grid.w, containerH = box.grid.h,
                containerItems = w.visibleItems(box).map { uiItem(it.stack, it.x, it.y) },
                searchTotal = box.grid.items.size, searchDone = box.revealed,
                player = playerInv, worth = worth,
            )
            body != null -> LootState(
                version = lootVersion, notice = notice, title = body.name,
                bodySlots = body.equipment.slots.entries.sortedBy { it.key.ordinal }.map { it.key to it.value },
                bodyGrids = buildList {
                    body.equipment[Slot.RIG]?.grid?.let { add(uiGrid("Rig", it)) }
                    add(uiGrid("Pockets", body.equipment.pockets))
                    body.equipment[Slot.BACKPACK]?.grid?.let { add(uiGrid("Backpack", it)) }
                },
                player = playerInv, worth = worth,
            )
            else -> LootState(version = lootVersion, notice = notice, title = "Inventory", player = playerInv, worth = worth)
        }
    }

    private fun uiGrid(name: String, g: com.blarkov.game.core.Grid) = UiGrid(name, g.w, g.h, g.items.map { uiItem(it.stack, it.x, it.y) })
    private fun uiItem(s: ItemStack, x: Int, y: Int) = UiItem(s, x, y, s.w, s.h, s.def.short, s.count)

    private fun finish() {
        if (ended) return
        ended = true
        publishHud()
        val w = world
        val p = w.player
        if (!p.alive || w.status == RaidStatus.MIA) {
            // Lose everything except the secure container.
            p.equipment.loseAllButSecure()
        }
        val endValue = p.equipment.totalValue()
        onEnd(
            RaidResult(
                status = w.status, seconds = w.time.toInt(), xp = w.xp, kills = w.kills.toList(),
                killedBy = p.killedBy, killedPart = p.killedPart?.label, survivor = p,
                lootValue = (endValue - startValue).coerceAtLeast(0),
                log = w.log,
                killer = if (!p.alive) KillerInfo(
                    p.killedBy ?: "Nothing you saw", p.killedWeapon ?: "", p.killedDistance, p.killedFromAngle, p.killedPart?.label ?: "",
                ) else null,
            )
        )
    }

    /** Leave the raid early from the pause menu: counts as MIA. */
    fun abandon() { send(Cmd.CloseLoot); world.status = RaidStatus.MIA }

    fun interactable(): Interactable? = world.nearestInteractable()

    private companion object { const val DEATH_LINGER_SEC = 2.6f }
}
