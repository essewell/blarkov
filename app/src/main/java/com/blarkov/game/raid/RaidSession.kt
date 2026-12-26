package com.blarkov.game.raid

import com.blarkov.game.core.Actor
import com.blarkov.game.core.Catalog
import com.blarkov.game.core.ContainerKind
import com.blarkov.game.core.Coach
import com.blarkov.game.core.ExtractKind
import com.blarkov.game.core.Fx
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Interactable
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Part
import com.blarkov.game.core.Placed
import com.blarkov.game.core.RaidStatus
import com.blarkov.game.core.RunWatch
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
import kotlin.math.abs
import kotlin.math.hypot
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
    /** False until the game thread has stepped the raid once: the picture is up and the clock is real. The HUD stays hidden before that. */
    val ready: Boolean = false,
    /** The weapon has more than one fire mode / there is a second weapon to swap to / a reload or a heal would do something. */
    val hasModes: Boolean = false,
    val canSwap: Boolean = false,
    val canReload: Boolean = false,
    val canHeal: Boolean = false,
    /** Kilograms carried, and whether that slows the player down (the weight cue). */
    val weightKg: Float = 0f,
    val heavy: Boolean = false,
    /** Value of what a death would take; the pause menu says it before you leave. */
    val atRisk: Int = 0,
    /** Objectives of accepted tasks that moved in this raid, newest last, shown for a few seconds. */
    val taskTicks: List<TaskTick> = emptyList(),
    /** A limb is gone (hit points at zero): the body figure says which. */
    val brokenLimb: String? = null,
    /** Something hostile is seen, or has hit you or been shot at lately: the keys stay at full strength. */
    val threat: Boolean = false,
    /** Hostile men in the player's sight, as ([HudRules.spotsOnScreen]): how far from the middle of the screen, in screen heights. The keys under one of them fade. */
    val hostiles: List<Pair<Float, Float>> = emptyList(),
)

/** "Stock take, 4 of 6": [done] when the objective is met. */
data class TaskTick(val title: String, val have: Int, val target: Int) {
    val done get() = have >= target
    fun text() = if (target <= 1) title else "$title, $have of $target"
}

/** One exit for the compass strip: bearing from the player (radians, +y south), distance in tiles. */
data class ExitMark(val name: String, val open: Boolean, val note: String, val bearing: Float, val tiles: Float, val payable: Boolean = true)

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
    /** Places of what the search has not uncovered yet: drawn as folded cloth of that size, never as the item. */
    val hidden: List<HiddenCell> = emptyList(),
    /** The latest message, for example why an item would not move. */
    val notice: String? = null,
    /** What each stack shown is worth, by [ItemStack.uid], worked out on the game thread: the stacks themselves change under the UI. */
    val worth: Map<Long, Int> = emptyMap(),
)

data class HiddenCell(val x: Int, val y: Int, val w: Int, val h: Int, val searching: Boolean)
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
    /** Wear or wield [stack] in [slot]: from your bags, or from the box or body that is open (the thing already worn goes to the bags). */
    /** Drop [stack] on [onto], one of your own stacks of the same thing: they join, up to the stack limit. */
    class Merge(val stack: ItemStack, val onto: ItemStack) : Cmd()
    class Equip(val stack: ItemStack, val slot: Slot) : Cmd()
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
    /** Name of the exit used, or null. */
    val exitName: String? = null,
    /** What the player carried and lost (value, and the things themselves), and what the lockbox kept. Zero or empty when they got out. */
    val lostValue: Int = 0,
    val lockboxValue: Int = 0,
    val lost: List<ItemStack> = emptyList(),
    /** The tide ran out before the player did anything about it. */
    val timedOut: Boolean = false,
    /** True the first time the player is lost: Gravik has a word. Filled in by the app. */
    val firstLoss: Boolean = false,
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
    /** What accepted tasks asked for before this raid: the HUD ticks them as the raid's log moves. Null in debug scenes. */
    private val tasks: TaskProbe? = null,
    private val onEnd: (RaidResult) -> Unit,
    /** The first raid's Coach speaks only when hints are on (a setting). */
    hints: Boolean = true,
    /** The kit is gone for good: called the moment the player dies, is left behind or leaves. On either thread. */
    private val onLost: () -> Unit = {},
    /** Debug: follows a raid that plays itself, see [RunWatch]. */
    val watch: RunWatch? = null,
    /** The radio told which of the exits that open by chance are open. Without it the player has to go and look. */
    private val exitsKnown: Boolean = true,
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
    private var lootMark = 0
    private val seenExits = HashSet<String>()
    private var lootDirty = true
    private val messages = ArrayDeque<Pair<String, Float>>()
    private var ended = false
    private var lostTold = false
    /** Set from the UI thread: the pause menu stands the raid still. The renderer keeps drawing. */
    @Volatile var paused = false
    /** Set from the UI thread: the chart hides the picture, so nothing has to be drawn while the raid goes on. */
    @Volatile var covered = false
    @Volatile private var leaving = false
    private val tickKnown = HashMap<String, Int>()
    private val liveTicks = ArrayList<Pair<TaskTick, Float>>()
    private var slowTimer = 0f
    private var weightKg = 0f
    private var atRisk = 0
    private var stepped = false
    /** The renderer turns to the killer for this long before the result comes up. */
    private var sinceDeath = 0f
    private val ripples = RippleTracker()
    /** The Coach's line shown on the HUD until cleared (null) or replaced. Set from the game thread only. */
    var coach: String? = null
    /** Where the camera looks (centre and view height in tiles), written by the view's render thread after each frame and read by the game thread to say where men stand on the screen. */
    @Volatile var camX = 0f
    @Volatile var camY = 0f
    /** The view's height in tiles; 0 until the first frame. */
    @Volatile var camTiles = 0f
    /** How far the picture has got in loading, 0..1; written by the view's render thread, read by the loading card. */
    @Volatile var loadFrac = 0f
    private val startValue = player.equipment.totalValue()
    private var secureSig = secureSignature()

    private fun secureSignature() = world.player.equipment.secure.items.map { Triple(it.stack.uid, it.stack.count, it.x * 100 + it.y) }

    private fun underThreat(w: World, p: Actor): Boolean {
        val recent = HudRules.THREAT_MEMORY_SEC
        if (w.log.hitsOnPlayer.lastOrNull()?.let { w.time - it.time < recent } == true) return true
        if (w.log.engagements.lastOrNull()?.let { w.time - it.time < recent } == true) return true
        return w.actors.any { a -> a.alive && !a.surrendered && p.hostileTo(a) && hypot(a.x - p.x, a.y - p.y) < HudRules.THREAT_SIGHT_TILES && w.map.hasLos(p.x, p.y, a.x, a.y) }
    }

    private fun hostilesOnScreen(w: World, p: Actor): List<Pair<Float, Float>> {
        val tiles = camTiles
        if (tiles <= 0f) return emptyList()
        return w.actors.filter { a -> a.alive && !a.surrendered && p.hostileTo(a) && w.map.hasLos(p.x, p.y, a.x, a.y) }
            .map { a -> (a.x - camX) / tiles to (a.y - camY) / tiles }
            .filter { (u, v) -> abs(u) <= HudRules.SPOT_MAX_U && abs(v) <= HudRules.SPOT_MAX_V }
    }

    fun send(c: Cmd) { cmds.add(c) }

    /** Advance the simulation. Called on the game thread with a fixed dt. */
    fun step(dt: Float) {
        if (ended || paused) return
        val w = world
        val p = w.player
        if (leaving) { leaving = false; w.closeLoot(); invOpen = false; if (w.status == RaidStatus.IN_PROGRESS) w.status = RaidStatus.MIA }
        stepped = true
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
                is Cmd.Equip -> equip(c.stack, c.slot)
                is Cmd.Merge -> merge(c.stack, c.onto)
                is Cmd.Place -> world.player.equipment.gridNamed(c.grid)?.let { g -> w.placeInPlayerGrid(c.stack, g, c.x, c.y, c.rotated) }
            }
        }
        val looting = w.openBox != null || w.openBody != null || invOpen
        if (p.alive && looting) { p.moveX = 0f; p.moveY = 0f; p.triggerHeld = false }
        else if (p.alive) {
            p.moveX = input.moveX; p.moveY = input.moveY
            // The gun comes up with the aim stick, before the first shot; the picture raises the arms from this.
            val aiming = input.aimX * input.aimX + input.aimY * input.aimY > 0.04f
            p.raise = if (aiming) 1f else 0f
            if (aiming) p.aim = kotlin.math.atan2(input.aimY, input.aimX)
            else if (p.moveX * p.moveX + p.moveY * p.moveY > 0.04f && !input.buttonFire) p.aim = kotlin.math.atan2(p.moveY, p.moveX)
            p.triggerHeld = input.stickFire || input.buttonFire
            p.sprintHeld = kotlin.math.hypot(input.moveX, input.moveY) > Tuning.SPRINT_STICK
        }
        if (!p.alive || looting) { p.sprintHeld = false; p.raise = 0f }
        val fxFrom = w.fx.size
        w.update(dt)
        if (!lostTold && (!p.alive || w.status == RaidStatus.MIA)) { lostTold = true; onLost() }
        watch?.step(w, dt)
        coachAi?.let { coach = it.update(w, dt) }
        ripples.advance(dt)
        ripples.consume(w, fxFrom)
        // After update, so healing that uses a secure-container med is checkpointed too.
        secureSignature().let { if (it != secureSig) { secureSig = it; onSecureChanged(w.player.equipment.secure.items) } }
        for (f in w.fx) if (f is Fx.Message) {
            // The same words again (tapping an empty gun) stay up longer instead of filling the screen with copies.
            messages.removeAll { it.first == f.text }
            messages.addLast(f.text to 2.5f); lootDirty = true; if (messages.size > 4) messages.removeFirst()
        }
        for (i in messages.indices) messages[i] = messages[i].first to messages[i].second - dt
        while (messages.isNotEmpty() && messages.first().second <= 0f) messages.removeFirst()

        updateTicks(dt)
        slowTimer -= dt
        if (slowTimer <= 0f) { slowTimer = SLOW_SEC; weightKg = p.equipment.totalWeight(); atRisk = p.equipment.valueAtRisk() }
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
        if (!exitsKnown) for (e in w.map.extracts) if (hypot(e.cx - p.x, e.cy - p.y) < EXIT_SEEN_TILES) seenExits += e.id
        _hud.value = HudState(
            timeLeft = w.timeLeft.toInt(),
            timeTotal = w.raidLength.toInt().coerceAtLeast(1),
            aim = p.aim,
            exits = w.map.extracts.map { e ->
                val state = exitState(w, e)
                // An exit that wants money the bag does not hold is no use to him, and the strip must not lead him to it.
                val payable = e.kind != ExtractKind.PAID || e.id in w.extractPaid || p.equipment.carryGrids(true).sumOf { it.count(Catalog.MONEY) } >= e.cost
                ExitMark(e.name, state == "open", state, kotlin.math.atan2(e.cy - p.y, e.cx - p.x), kotlin.math.hypot(e.cx - p.x, e.cy - p.y), payable)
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
            threat = underThreat(w, p),
            hostiles = hostilesOnScreen(w, p),
            ready = stepped,
            hasModes = (spec?.modes?.size ?: 0) > 1,
            canSwap = p.equipment[if (p.activeSlot == Slot.PRIMARY) Slot.HOLSTER else Slot.PRIMARY] != null,
            canReload = wep != null && spec != null && wep.magCount < spec.magSize && p.equipment.countAmmo(spec.caliber) > 0,
            canHeal = p.health.bleeding || Part.values().any { p.health[it] < p.health.max[it.ordinal] },
            weightKg = weightKg,
            heavy = weightKg >= Tuning.LOAD_FREE_KG,
            atRisk = atRisk,
            taskTicks = liveTicks.map { it.first },
            brokenLimb = Part.values().firstOrNull { it.isLimb() && p.health[it] <= 0f }?.label,
        )
    }

    private fun Part.isLimb() = this == Part.LARM || this == Part.RARM || this == Part.LLEG || this == Part.RLEG

    /** A task line comes up for a few seconds whenever its count rose. The first look only learns what was already there. */
    private fun updateTicks(dt: Float) {
        for (i in liveTicks.indices) liveTicks[i] = liveTicks[i].first to liveTicks[i].second - dt
        liveTicks.removeAll { it.second <= 0f }
        val probe = tasks ?: return
        for (t in probe.now(world.log)) {
            val old = tickKnown.put(t.key, t.tick.have)
            if (old != null && t.tick.have > old) {
                liveTicks.removeAll { it.first.title == t.tick.title }
                liveTicks += t.tick to TICK_SEC
                if (liveTicks.size > 2) liveTicks.removeAt(0)
            }
        }
    }

    private fun exitState(w: World, e: com.blarkov.game.core.ExtractDef) = when {
        e.kind == ExtractKind.CHANCE && !exitsKnown && e.id !in seenExits -> "not known"
        w.extractActive[e.id] != true -> "closed"
        e.kind == ExtractKind.POWER && !w.powerOn -> "turn the wheel"
        e.kind == ExtractKind.PAID && e.id !in w.extractPaid -> Words.marks(e.cost)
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
        val worth = HashMap<Long, Int>()
        // The stacks are live and compare as themselves, so what can change inside one is summed up here.
        var mark = 0
        fun note(s: ItemStack) { worth[s.uid] = s.totalValue(); mark = 31 * mark + listOf(s.uid, s.magCount, s.magAmmo?.id, s.durability, s.modeIndex, s.foundInRaid).hashCode(); s.grid?.items?.forEach { note(it.stack) } }
        p.equipment.allStacks().forEach(::note)
        box?.let { w.visibleItems(it).forEach { pl -> note(pl.stack) } }
        body?.equipment?.allStacks()?.forEach(::note)
        val notice = messages.lastOrNull()?.first
        val next = when {
            box != null -> LootState(
                version = lootVersion, notice = notice, title = box.kind.label, searching = !box.fullySearched,
                containerW = box.grid.w, containerH = box.grid.h,
                containerItems = w.visibleItems(box).map { uiItem(it.stack, it.x, it.y) },
                searchTotal = box.grid.items.size, searchDone = box.revealed,
                hidden = box.grid.items.drop(box.revealed).mapIndexed { i, it -> HiddenCell(it.x, it.y, it.stack.w, it.stack.h, searching = i == 0) },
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
        // This runs 15 times a second while a box is open; the panel is drawn again only when it has something new to show.
        if (next == _loot.value && mark == lootMark) return
        lootMark = mark
        _loot.value = next.copy(version = ++lootVersion)
    }

    /** Takes it from the box or body if it is there, then puts it in the slot, sending what was worn to the bags. A refusal says why. */
    private fun equip(stack: ItemStack, slot: Slot) {
        val w = world
        val eq = w.player.equipment
        if (!eq.accepts(slot, stack)) { w.fx += Fx.Message("Does not go there"); return }
        if (w.player.healItem === stack) return
        val worn = eq.slots[slot]
        if (worn === stack) return
        if (worn?.grid?.isEmpty() == false) { w.fx += Fx.Message("Empty it first"); return }
        if (eq.allStacks().none { it === stack } && !w.takeFromOpen(stack)) return
        if (eq.slots[slot] === stack) return // taking it already wore it
        val undoNew = eq.detach(stack) ?: return
        val old = eq.slots.remove(slot)
        eq.slots[slot] = stack
        if (old != null && eq.pickUp(old) != 0) {
            // No room for what was worn: put everything back as it was.
            eq.slots[slot] = old; undoNew()
            w.fx += Fx.Message("No room for what you wear")
        }
    }

    private fun merge(src: ItemStack, onto: ItemStack) {
        val w = world
        val eq = w.player.equipment
        val box = w.openBox
        val body = w.openBody
        if (src === onto || eq.allStacks().none { it === onto }) return
        val inMine = eq.allStacks().any { it === src }
        val inBox = box != null && box.grid.items.indexOfFirst { it.stack === src }.let { it in 0 until box.revealed }
        val inBody = body != null && !body.alive && body.equipment.allStacks().any { it === src }
        if (!inMine && !inBox && !inBody) return
        if (src.def !== onto.def || src.def.maxStack <= 1) { w.fx += Fx.Message("Those do not stack"); return }
        // Anything taken from a box or a body becomes found in the raid, as it would have by taking it.
        val found = src.foundInRaid || inBody || (inBox && box?.kind != ContainerKind.GROUND)
        if (found != onto.foundInRaid) { w.fx += Fx.Message("Found and brought stay apart"); return }
        val moved = minOf(src.count, onto.def.maxStack - onto.count)
        if (moved <= 0) { w.fx += Fx.Message("That stack is full"); return }
        onto.count += moved; src.count -= moved
        if (src.count > 0) return
        when {
            inMine -> eq.removeAnywhere(src)
            inBox -> { box?.grid?.remove(src); box?.let { it.revealed-- } }
            else -> body?.equipment?.removeAnywhere(src)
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
        val lostStacks = ArrayList<ItemStack>()
        var lostValue = 0
        val lockboxValue = p.equipment.secure.items.sumOf { it.stack.totalValue() }
        if (!p.alive || w.status == RaidStatus.MIA) {
            // Lose everything except the secure container.
            lostValue = p.equipment.valueAtRisk()
            for (s in p.equipment.slots.values) { lostStacks += s; s.grid?.items?.forEach { lostStacks += it.stack } }
            p.equipment.pockets.items.forEach { lostStacks += it.stack }
            p.equipment.loseAllButSecure()
        }
        val endValue = p.equipment.totalValue()
        onEnd(
            RaidResult(
                status = w.status, seconds = w.time.toInt(), xp = w.xp, kills = w.kills.toList(),
                killedBy = p.killedBy, killedPart = p.killedPart?.label, survivor = p,
                lootValue = (endValue - startValue).coerceAtLeast(0),
                log = w.log,
                exitName = w.map.extracts.firstOrNull { it.id == w.log.exitId }?.name,
                lostValue = lostValue,
                lockboxValue = lockboxValue,
                lost = lostStacks,
                timedOut = w.timeLeft <= 0f,
                killer = if (!p.alive) KillerInfo(
                    p.killedBy ?: "Nothing you saw", p.killedWeapon ?: "", p.killedDistance, p.killedFromAngle, p.killedPart?.label ?: "",
                ) else null,
            )
        )
    }

    /** Leave the raid from the pause menu: everything carried stays, the lockbox comes home (MIA). Safe from the UI thread. */
    fun abandon() { onLost(); leaving = true; paused = false }

    fun interactable(): Interactable? = world.nearestInteractable()

    private companion object { const val DEATH_LINGER_SEC = 2.6f; const val SLOW_SEC = 0.4f; const val TICK_SEC = 5f; const val EXIT_SEEN_TILES = 12f }
}
