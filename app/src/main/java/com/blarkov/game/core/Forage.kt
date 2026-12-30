package com.blarkov.game.core

/**
 * What a calm bot does with its time besides walking its route: take a better gun off a body or the ground, loot boxes,
 * and (Runners) leave by an exit once the bag is full. Waders only pick up what lies close to their route; Runners follow a
 * plan of boxes.
 */
internal class Forager(private val brain: Brain) {
    private class Goal(val x: Float, val y: Float, val body: Actor? = null, val box: LootBox? = null, val exit: ExtractDef? = null)

    private var goal: Goal? = null
    private var wait = 0f
    private var scanIn = 0f
    private val looted = HashSet<Int>()
    private var exitDef: ExtractDef? = null
    private var done = false

    /** True while it has the bot's legs: the patrol route waits. */
    fun step(w: World, me: Actor, dt: Float): Boolean {
        if (me.faction == Faction.KEEPER || done) return false
        if (wait > 0f) { wait -= dt; brain.stop(me); return true }
        val g = goal ?: run {
            scanIn -= dt
            if (scanIn > 0f) return false
            scanIn = SCAN_SEC + w.rng.nextFloat() * 0.5f
            choose(w, me)?.also { goal = it } ?: return false
        }
        if (!brain.moveTo(w, me, g.x, g.y, brain.profile.walk, dt)) return true
        goal = null
        if (brain.unreachable) { g.box?.let { looted += it.id }; g.body?.let { looted += it.id }; return false }
        when {
            g.exit != null -> if (g.exit.contains(me.x, me.y)) w.leaveRaid(me) else exitDef = null
            g.body != null -> { takeFromBody(w, me, g.body); looted += g.body.id; wait = TAKE_WAIT_SEC }
            g.box != null -> { takeFromBox(w, me, g.box); looted += g.box.id; wait = SEARCH_WAIT_SEC }
        }
        return true
    }

    private fun choose(w: World, me: Actor): Goal? {
        betterGun(w, me)?.let { return it }
        if (brain.profile == BrainProfile.PMC) return runnerGoal(w, me)
        if (looted.size >= WADER_MAX_LOOTS) return null
        val box = w.boxes.filter { it.kind != ContainerKind.GROUND && it.id !in looted && w.openBox !== it && dist(me.x, me.y, it.x, it.y) < WADER_BOX_RADIUS }
            .minByOrNull { dist(me.x, me.y, it.x, it.y) } ?: return null
        // Rolled once per box: a Wader walks past most of what he sees.
        if (w.rng.nextFloat() > WADER_LOOT_CHANCE) { looted += box.id; return null }
        return Goal(box.x, box.y, box = box)
    }

    private fun runnerGoal(w: World, me: Actor): Goal? {
        if (w.time < RUNNER_START_SEC) return null
        if (!bagFull(me) && looted.size < RUNNER_MAX_LOOTS) {
            val box = w.boxes.filter { it.kind != ContainerKind.GROUND && it.id !in looted && w.openBox !== it }
                .minByOrNull { dist(me.x, me.y, it.x, it.y) }
            if (box != null) return Goal(box.x, box.y, box = box)
        }
        val ex = exitDef ?: w.map.extracts.filter { it.kind == ExtractKind.ALWAYS }.randomOrNull(w.rng)?.also { exitDef = it } ?: run { done = true; return null }
        return Goal(ex.cx, ex.cy, exit = ex)
    }

    private fun betterGun(w: World, me: Actor): Goal? {
        for (o in w.actors) {
            if (o.alive || o === me || o.id in looted || dist(me.x, me.y, o.x, o.y) > GUN_RADIUS) continue
            if (o.equipment.slots.values.any { wants(me, it) }) return Goal(o.x, o.y, body = o)
        }
        for (b in w.boxes) {
            if (b.kind != ContainerKind.GROUND || b.id in looted || dist(me.x, me.y, b.x, b.y) > GUN_RADIUS) continue
            if (b.grid.items.any { wants(me, it.stack) }) return Goal(b.x, b.y, box = b)
        }
        return null
    }

    /** A gun in a slot it fits, worth more than what the bot holds there, with rounds to shoot (loaded, or ammo in the bag). */
    private fun wants(me: Actor, s: ItemStack): Boolean {
        val spec = s.def.weapon ?: return false
        val slot = me.equipment.slotFor(s) ?: return false
        if (slot != Slot.PRIMARY && slot != Slot.HOLSTER) return false
        if (s.def.price <= (me.equipment[slot]?.def?.price ?: 0)) return false
        return s.magCount >= MIN_ROUNDS || me.equipment.countAmmo(spec.caliber) >= MIN_ROUNDS
    }

    private fun takeFromBody(w: World, me: Actor, body: Actor) {
        val gun = body.equipment.slots.values.firstOrNull { wants(me, it) } ?: return
        body.equipment.removeAnywhere(gun)
        swapIn(w, me, gun)
    }

    private fun takeFromBox(w: World, me: Actor, box: LootBox) {
        if (w.openBox === box) return
        if (box.kind == ContainerKind.GROUND) {
            box.grid.items.map { it.stack }.firstOrNull { wants(me, it) }?.let { box.grid.remove(it); swapIn(w, me, it) }
            return
        }
        // The unrevealed things first, so a box the player is about to open is not emptied from under his eyes.
        repeat(ITEMS_PER_BOX) {
            val pool = box.grid.items.drop(box.revealed).ifEmpty { box.grid.items }
            val best = pool.maxByOrNull { it.stack.totalValue() }?.stack ?: return
            box.grid.remove(best)
            if (me.equipment.pickUp(best) > 0) { box.grid.add(best); return }
        }
        box.revealed = box.revealed.coerceAtMost(box.grid.items.size)
    }

    private fun swapIn(w: World, me: Actor, gun: ItemStack) {
        val slot = me.equipment.slotFor(gun) ?: return
        me.equipment.slots.remove(slot)?.let { w.dropOnGround(me.x, me.y, it, me.id) }
        me.equipment.slots[slot] = gun
        w.fx += Fx.WeaponSwap(me.id, me.weapon?.def?.id ?: "", gun.def.id)
        me.activeSlot = slot
        me.clearReload()
    }

    companion object {
        const val SCAN_SEC = 1.5f
        const val GUN_RADIUS = 12f
        const val MIN_ROUNDS = 15
        const val WADER_BOX_RADIUS = 7f
        const val WADER_LOOT_CHANCE = 0.35f
        const val WADER_MAX_LOOTS = 3
        /** Runners start their plan after a couple of minutes so they do not all rush the loot at once. */
        const val RUNNER_START_SEC = 90f
        const val RUNNER_MAX_LOOTS = 6
        const val ITEMS_PER_BOX = 2
        const val SEARCH_WAIT_SEC = 3f
        const val TAKE_WAIT_SEC = 2f
        /** A bag with this few free cells left is full. */
        const val FULL_BAG_CELLS = 3

        fun freeCells(e: Equipment): Int = e.carryGrids().sumOf { g -> g.w * g.h - g.items.sumOf { it.stack.w * it.stack.h } }
        fun bagFull(me: Actor) = freeCells(me.equipment) <= FULL_BAG_CELLS
    }
}
