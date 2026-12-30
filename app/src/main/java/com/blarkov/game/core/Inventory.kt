package com.blarkov.game.core

import java.util.concurrent.atomic.AtomicLong

/**
 * One item instance. Mutable; owned by exactly one Grid or equipment slot at a time.
 * Thread-safety: mutate only on the game thread.
 */
class ItemStack(val def: ItemDef, var count: Int = 1) {
    val uid: Long = nextUid.incrementAndGet()
    var rotated: Boolean = false

    /** Armor/helmet durability. */
    var durability: Float = def.armor?.maxDurability ?: 0f

    /** Weapon state: rounds in the magazine and which ammo they are. */
    var magCount: Int = 0
    var magAmmo: ItemDef? = null
    var modeIndex: Int = 0

    /** Inner storage for rigs and backpacks. */
    val grid: Grid? = def.grid?.let { Grid(it.w, it.h) }

    /** Whether this item was found in the current raid (for XP and quests). */
    var foundInRaid: Boolean = false

    val w: Int get() = if (rotated) def.h else def.w
    val h: Int get() = if (rotated) def.w else def.h

    val fireMode: FireMode get() = def.weapon?.modes?.getOrElse(modeIndex) { FireMode.SEMI } ?: FireMode.SEMI

    /** Value for selling, counting stack size, contents and loaded rounds. */
    fun totalValue(): Int {
        var v = def.price * count
        def.armor?.let { v = (v * (0.3f + 0.7f * durability / it.maxDurability)).toInt() }
        magAmmo?.let { v += it.price * magCount }
        grid?.let { g -> v += g.items.sumOf { it.stack.totalValue() } }
        return v
    }

    companion object {
        private val nextUid = AtomicLong(0)

        /** A weapon with a full magazine of the given (or cheapest matching) ammo. */
        fun loadedWeapon(def: ItemDef, ammo: ItemDef? = null): ItemStack {
            val spec = requireNotNull(def.weapon) { "${def.id} is not a weapon" }
            val a = ammo ?: Catalog.ammoFor(spec.caliber).minByOrNull { it.price }
            return ItemStack(def).also { it.magAmmo = a; it.magCount = if (a == null) 0 else spec.magSize }
        }
    }
}

/** A separate stack with the same state, and copies of what it holds (a rig or pack keeps its place for every item). */
fun ItemStack.deepCopy(): ItemStack {
    val c = ItemStack(def, count)
    c.rotated = rotated; c.durability = durability; c.magCount = magCount; c.magAmmo = magAmmo; c.modeIndex = modeIndex
    c.foundInRaid = foundInRaid
    grid?.let { g -> for (pl in g.items) c.grid?.placeAt(pl.stack.deepCopy(), pl.x, pl.y) }
    return c
}

data class Placed(val stack: ItemStack, val x: Int, val y: Int)

/**
 * A Tetris-style grid. Small (at most a few hundred cells), so occupancy is
 * computed by scanning items: O(n) per query, n = items in the grid.
 */
class Grid(w: Int, h: Int) {
    var w: Int = w; private set
    var h: Int = h; private set
    private val _items = ArrayList<Placed>()
    val items: List<Placed> get() = _items

    fun isEmpty() = _items.isEmpty()

    /** Makes the grid at least [newW] x [newH]. Never shrinks, so nothing placed is ever left outside. */
    fun grow(newW: Int, newH: Int) { w = maxOf(w, newW); h = maxOf(h, newH) }

    fun fits(sw: Int, sh: Int, x: Int, y: Int, ignore: ItemStack? = null): Boolean {
        if (x < 0 || y < 0 || x + sw > w || y + sh > h) return false
        for (p in _items) {
            if (p.stack === ignore) continue
            if (x < p.x + p.stack.w && x + sw > p.x && y < p.y + p.stack.h && y + sh > p.y) return false
        }
        return true
    }

    /** Place at an exact cell. Returns false (and changes nothing) if it does not fit. */
    fun placeAt(stack: ItemStack, x: Int, y: Int): Boolean {
        if (!acceptsNested(stack) || !fits(stack.w, stack.h, x, y)) return false
        _items.add(Placed(stack, x, y)); return true
    }

    /**
     * Merge into existing stacks first, then find the first free spot (trying
     * rotation too). Returns the count that could NOT be stored (0 = all stored).
     */
    fun add(stack: ItemStack): Int {
        if (!acceptsNested(stack)) return stack.count
        if (stack.def.maxStack > 1) {
            for (p in _items) {
                val s = p.stack
                // Found-in-raid is part of what an item is: a task wants the ones from the raid, not the ones from a trader.
                if (s.def === stack.def && s.count < s.def.maxStack && s.foundInRaid == stack.foundInRaid) {
                    val moved = minOf(stack.count, s.def.maxStack - s.count)
                    s.count += moved; stack.count -= moved
                    if (stack.count == 0) return 0
                }
            }
        }
        for (rot in listOf(false, true)) {
            if (rot && stack.def.w == stack.def.h) continue
            stack.rotated = rot
            for (y in 0 until h) for (x in 0 until w) {
                if (fits(stack.w, stack.h, x, y)) { _items.add(Placed(stack, x, y)); return 0 }
            }
        }
        stack.rotated = false
        return stack.count
    }

    fun remove(stack: ItemStack): Boolean = _items.removeAll { it.stack === stack }

    /** All-or-nothing [add]: on failure every count (and the stack's rotation) is put back. */
    fun tryAdd(stack: ItemStack): Boolean {
        val before = _items.map { it.stack to it.stack.count }
        val count = stack.count; val rot = stack.rotated
        if (add(stack) == 0) return true
        remove(stack); before.forEach { (s, c) -> s.count = c }; stack.count = count; stack.rotated = rot
        return false
    }

    fun contains(stack: ItemStack) = _items.any { it.stack === stack }

    /** Remembers every stack, its count, turn and cell; the returned function puts exactly that back. */
    fun snapshot(): () -> Unit {
        val saved = _items.map { Triple(it, it.stack.count, it.stack.rotated) }
        return { _items.clear(); for ((p, n, r) in saved) { p.stack.count = n; p.stack.rotated = r; _items.add(p) } }
    }

    /** Remove up to n units of an item definition; returns how many were removed. */
    fun take(def: ItemDef, n: Int): Int {
        var left = n
        val it = _items.iterator()
        while (it.hasNext() && left > 0) {
            val s = it.next().stack
            if (s.def !== def) continue
            val t = minOf(left, s.count)
            s.count -= t; left -= t
            if (s.count == 0) it.remove()
        }
        return n - left
    }

    fun count(def: ItemDef): Int = _items.filter { it.stack.def === def }.sumOf { it.stack.count }

    /** Found-in-raid units of [def] in this grid. */
    fun countFir(def: ItemDef): Int = _items.filter { it.stack.def === def && it.stack.foundInRaid }.sumOf { it.stack.count }

    /** Like [take], but only found-in-raid units. */
    fun takeFir(def: ItemDef, n: Int): Int {
        var left = n
        val it = _items.iterator()
        while (it.hasNext() && left > 0) {
            val s = it.next().stack
            if (s.def !== def || !s.foundInRaid) continue
            val t = minOf(left, s.count)
            s.count -= t; left -= t
            if (s.count == 0) it.remove()
        }
        return n - left
    }

    fun clear() = _items.clear()

    /** Rigs/backpacks may only go inside another grid when empty (keeps nesting one level deep). */
    private fun acceptsNested(stack: ItemStack) = stack.grid?.isEmpty() ?: true
}

/** All-or-nothing add that may split [stack] across [grids]; on failure every grid and the stack are put back. */
fun tryAddAcross(grids: List<Grid>, stack: ItemStack): Boolean {
    val before = grids.flatMap { g -> g.items.map { it.stack to it.stack.count } }
    val count = stack.count; val rot = stack.rotated
    if (grids.fold(stack.count) { left, g -> if (left == 0) 0 else g.add(stack) } == 0) return true
    grids.forEach { it.remove(stack) }; before.forEach { (s, c) -> s.count = c }; stack.count = count; stack.rotated = rot
    return false
}

enum class Slot { PRIMARY, HOLSTER, ARMOR, HELMET, RIG, BACKPACK }

/** What a character wears and carries. Shared by player, AI and corpses. */
class Equipment {
    val slots = HashMap<Slot, ItemStack>()
    val pockets = Grid(4, 1)
    val secure = Grid(2, 2)

    operator fun get(s: Slot): ItemStack? = slots[s]

    fun accepts(slot: Slot, stack: ItemStack): Boolean = when (slot) {
        Slot.PRIMARY -> stack.def.weapon != null && stack.def.w >= 3
        Slot.HOLSTER -> stack.def.weapon != null && stack.def.w <= 2
        Slot.ARMOR -> stack.def.category == Category.ARMOR
        Slot.HELMET -> stack.def.category == Category.HELMET
        Slot.RIG -> stack.def.category == Category.RIG
        Slot.BACKPACK -> stack.def.category == Category.BACKPACK
    }

    fun slotFor(stack: ItemStack): Slot? = Slot.values().firstOrNull { accepts(it, stack) }

    /** Equip into an empty matching slot. */
    fun equip(stack: ItemStack): Boolean {
        val slot = Slot.values().firstOrNull { accepts(it, stack) && slots[it] == null } ?: return false
        slots[slot] = stack; return true
    }

    /** Grids that loose loot goes into, in preference order. Secure container last and only if asked. */
    /** The trays the player sees, in screen order. */
    fun namedGrids(): List<Pair<String, Grid>> = buildList {
        slots[Slot.RIG]?.grid?.let { add("Rig" to it) }
        add("Pockets" to pockets)
        slots[Slot.BACKPACK]?.grid?.let { add("Backpack" to it) }
        add("Secure" to secure)
    }

    fun gridNamed(name: String): Grid? = namedGrids().firstOrNull { it.first == name }?.second

    fun carryGrids(includeSecure: Boolean = false): List<Grid> = buildList {
        slots[Slot.RIG]?.grid?.let { add(it) }
        add(pockets)
        slots[Slot.BACKPACK]?.grid?.let { add(it) }
        if (includeSecure) add(secure)
    }

    /** Put an item on the character: equip if a slot is free, else into grids. Returns leftover count. */
    fun pickUp(stack: ItemStack): Int {
        if (stack.def.maxStack == 1 && equip(stack)) return 0
        var left = stack.count
        for (g in carryGrids()) {
            left = g.add(stack)
            if (left == 0) return 0
        }
        return left
    }

    fun countAmmo(cal: Caliber): Int = carryGrids(true).sumOf { g -> g.items.filter { it.stack.def.ammo?.caliber == cal }.sumOf { it.stack.count } }

    /** Best ammo type of a caliber available in the carry grids (the most numerous). */
    fun bestAmmo(cal: Caliber, prefer: ItemDef?): ItemDef? {
        val counts = HashMap<ItemDef, Int>()
        for (g in carryGrids(true)) for (p in g.items) if (p.stack.def.ammo?.caliber == cal) counts.merge(p.stack.def, p.stack.count, Int::plus)
        if (prefer != null && (counts[prefer] ?: 0) > 0) return prefer
        return counts.maxByOrNull { it.value }?.key
    }

    fun takeAmmo(def: ItemDef, n: Int): Int {
        var got = 0
        for (g in carryGrids(true)) { got += g.take(def, n - got); if (got == n) break }
        return got
    }

    fun findMed(pred: (MedSpec) -> Boolean): Pair<Grid, ItemStack>? {
        for (g in carryGrids(true)) for (p in g.items) { val m = p.stack.def.med; if (m != null && pred(m)) return g to p.stack }
        return null
    }

    fun removeAnywhere(stack: ItemStack): Boolean = detach(stack) != null

    /** Remove [stack] and return an undo that puts it back exactly where it was (slot or grid cell), or null if not carried. */
    fun detach(stack: ItemStack): (() -> Unit)? {
        slots.entries.firstOrNull { it.value === stack }?.let { val k = it.key; slots.remove(k); return { slots[k] = stack } }
        for (g in carryGrids(true)) {
            val p = g.items.firstOrNull { it.stack === stack } ?: continue
            val rot = stack.rotated
            g.remove(stack)
            return { stack.rotated = rot; g.placeAt(stack, p.x, p.y) }
        }
        return null
    }

    fun totalWeight(): Float {
        var w = 0f
        for (s in slots.values) { w += s.def.weight * s.count; s.grid?.items?.forEach { w += it.stack.def.weight * it.stack.count } }
        pockets.items.forEach { w += it.stack.def.weight * it.stack.count }
        return w
    }

    fun allStacks(): List<ItemStack> = buildList {
        addAll(slots.values)
        for (g in carryGrids(true)) g.items.forEach { add(it.stack) }
    }

    /** Moves everything from [o] onto this (empty) equipment, keeping grid positions. */
    fun moveAllFrom(o: Equipment) {
        secure.grow(o.secure.w, o.secure.h)
        slots.putAll(o.slots); o.slots.clear()
        for (p in o.pockets.items) pockets.placeAt(p.stack, p.x, p.y)
        for (p in o.secure.items) secure.placeAt(p.stack, p.x, p.y)
        o.pockets.clear(); o.secure.clear()
    }

    /** Clears everything except the secure container (what dying does). */
    fun loseAllButSecure() { slots.clear(); pockets.clear() }

    /** Everything except the secure container is lost on death. */
    fun valueAtRisk(): Int = slots.values.sumOf { it.totalValue() } + pockets.items.sumOf { it.stack.totalValue() }

    fun totalValue(): Int = valueAtRisk() + secure.items.sumOf { it.stack.totalValue() }
}

fun starterEquipment(): Equipment = Equipment().also { e -> com.blarkov.game.core.Spawner.starterKit().forEach { e.pickUp(it) } }
