package com.blarkov.game.core

/** What the Lockkeeper is doing in a fight. He walks in all of them. */
internal enum class BossState { ADVANCE, RETREAT, HOLD }

/**
 * The Lockkeeper's fight (docs/CONTENT.md section 2). He rings the handbell when he first sees someone or hears a shot,
 * advances slowly firing long bursts, falls back into the Pump House under half health (shuts the doors, heals once at the
 * wheel, 6 s, and a hit interrupts it), and under a quarter opens the sluice, which puts the lamps out, and comes on.
 */
internal class BossPlan {
    var state = BossState.ADVANCE
        private set
    var retreated = false
        private set
    var healUsed = false
        private set
    var sluiceOpened = false
        private set
    private var bellUntil = -1f
    private var lastRing = -1000f
    private var holdFrom = 0f
    private val skipDoors = HashSet<Int>()
    private var doorTryFrom = 0f
    private var tryingDoor = -1

    /** He is ringing: he stands and does not shoot. */
    fun pausing(w: World) = w.time < bellUntil

    /** Rings unless he rang lately. */
    fun ring(w: World, me: Actor): Boolean {
        if (w.time - lastRing < Tuning.BELL_COOLDOWN_SEC) return false
        lastRing = w.time
        bellUntil = w.time + Tuning.BELL_PAUSE_SEC
        w.ringBell(me)
        return true
    }

    /** He keeps firing on where the target was last seen while he advances (it pins the player behind cover). */
    fun pins(b: Brain, w: World): Boolean = state == BossState.ADVANCE && !b.s.sees && w.time - b.s.lastSeen < PIN_SEC

    fun onDamaged(w: World, me: Actor) { if (me.healing) w.cancelHeal(me) }

    fun combatMove(w: World, me: Actor, b: Brain, dt: Float) {
        val hp = left(me.health)
        if (state != BossState.RETREAT) {
            if (!sluiceOpened && hp < Tuning.BOSS_SLUICE_AT) state = BossState.RETREAT
            else if (!retreated && hp < Tuning.BOSS_RETREAT_AT) { retreated = true; state = BossState.RETREAT }
        }
        when (state) {
            BossState.ADVANCE -> advance(w, me, b, dt)
            BossState.RETREAT -> retreat(w, me, b, dt, hp)
            BossState.HOLD -> hold(w, me, b, hp)
        }
    }

    private fun advance(w: World, me: Actor, b: Brain, dt: Float) {
        val s = b.s
        if (s.sees) {
            val t = s.target ?: return
            if (dist(me.x, me.y, t.x, t.y) > HOLD_RANGE) b.moveTo(w, me, t.x, t.y, b.profile.walk, dt) else b.stop(me)
        } else b.moveTo(w, me, s.lastX, s.lastY, b.profile.walk, dt)
    }

    private fun retreat(w: World, me: Actor, b: Brain, dt: Float, hp: Float) {
        val house = house(w)
        if (house != null && house.contains(me.x, me.y) && shutDoors(w, me, b, house, dt)) return
        val wheel = wheel(w)
        if (!b.moveTo(w, me, wheel.first, wheel.second, b.profile.walk, dt)) return
        if (b.unreachable) { state = BossState.ADVANCE; return }
        if (!sluiceOpened && hp < Tuning.BOSS_SLUICE_AT) {
            sluiceOpened = true
            w.openSluice(w.map.powerSwitch.first, w.map.powerSwitch.second)
            retreated = true
            // He still has a kit to use if he never fell back before; otherwise he comes on straight away.
            if (healUsed) state = BossState.ADVANCE else { state = BossState.HOLD; holdFrom = w.time }
        } else { state = BossState.HOLD; holdFrom = w.time }
    }

    private fun hold(w: World, me: Actor, b: Brain, hp: Float) {
        b.stop(me)
        val s = b.s
        if (!healUsed && !me.healing && !(s.sees && dist(me.x, me.y, s.lastX, s.lastY) < NO_HEAL_RANGE)) startHeal(w, me)
        if (healUsed && !me.healing && (hp >= Tuning.BOSS_RETREAT_AT || w.time - holdFrom > HOLD_MAX_SEC)) state = BossState.ADVANCE
    }

    private fun startHeal(w: World, me: Actor) {
        healUsed = true
        val kit = me.equipment.findMed { it.healPool > 0 }?.second ?: return
        me.healItem = kit
        me.healTotal = Tuning.BOSS_HEAL_SEC
        me.healLeft = Tuning.BOSS_HEAL_SEC
        w.fx += Fx.HealStart(me.id, kit.def.id, Tuning.BOSS_HEAL_SEC)
    }

    /** Walks to each open door of the room and closes it from inside. True while there is still one to do. */
    private fun shutDoors(w: World, me: Actor, b: Brain, house: Area, dt: Float): Boolean {
        val door = w.map.doors.values.firstOrNull { d ->
            d.open && !d.locked && d.x * 1000 + d.y !in skipDoors && d.x >= house.x - 1 && d.x <= house.x + house.w && d.y >= house.y - 1 && d.y <= house.y + house.h
        } ?: return false
        val key = door.x * 1000 + door.y
        val inside = INSIDE.map { door.x + it[0] to door.y + it[1] }.firstOrNull { (x, y) -> house.contains(x, y) && w.map.walkable(x, y) && w.map[x, y] != Tile.DOOR }
        if (inside == null) { skipDoors += key; return true }
        if (dist(me.x, me.y, inside.first + 0.5f, inside.second + 0.5f) > REACH) {
            if (b.moveTo(w, me, inside.first + 0.5f, inside.second + 0.5f, b.profile.walk, dt, arrive = REACH) && b.unreachable) skipDoors += key
            return true
        }
        b.stop(me)
        if (tryingDoor != key) { tryingDoor = key; doorTryFrom = w.time }
        // Someone standing in the doorway keeps it open; give up on that door after a few seconds of trying.
        if (!w.toggleDoor(me, door) && w.time - doorTryFrom > DOOR_TRY_SEC) skipDoors += key
        return true
    }

    /** How much fight is left in him. A chest wound kills with the limbs still whole, so the worse of the two counts. */
    private fun left(h: Health) = minOf(h.total / h.maxTotal, h[Part.HEAD] / h.max[Part.HEAD.ordinal], h[Part.THORAX] / h.max[Part.THORAX.ordinal])

    private fun house(w: World) = w.map.areas.firstOrNull { it.name == HOUSE }
    private fun wheel(w: World) = w.map.nearestWalkable(w.map.powerSwitch.first, w.map.powerSwitch.second)
    private fun Area.contains(x: Int, y: Int) = x >= this.x && x < this.x + w && y >= this.y && y < this.y + h
    private fun Area.contains(x: Float, y: Float) = contains(x.toInt(), y.toInt())

    companion object {
        const val HOUSE = "Pump House"
        const val HOLD_RANGE = 8f
        const val PIN_SEC = 5f
        const val NO_HEAL_RANGE = 6f
        const val HOLD_MAX_SEC = 40f
        const val REACH = 0.15f
        const val DOOR_TRY_SEC = 4f
        private val INSIDE = arrayOf(intArrayOf(0, 1), intArrayOf(0, -1), intArrayOf(1, 0), intArrayOf(-1, 0))
    }
}

/** The Lockkeeper and his two hands, set out at the Pump House. */
object Lockkeeper {
    const val NAME = "The Lockkeeper"
    private val handNames = listOf("Osip", "Tikhon", "Ilya", "Matvey", "Savva", "Foka")

    /** Adds him and two Waders in Authority oilskins to [w] and returns him. Safe on any map: it falls back to the wheel. */
    fun spawn(w: World): Actor {
        val map = w.map
        val rng = w.rng
        val house = map.areas.firstOrNull { it.name == BossPlan.HOUSE }
        val home = if (house != null) map.nearestWalkable(house.x + house.w / 2f, house.y + house.h / 2f) else map.nearestWalkable(map.powerSwitch.first, map.powerSwitch.second)
        val route = ArrayList<Pair<Float, Float>>()
        route += home
        route += map.nearestWalkable(map.powerSwitch.first, map.powerSwitch.second)
        map.extracts.firstOrNull { it.kind == ExtractKind.POWER }?.let { route += map.nearestWalkable(it.cx, it.cy) }
        map.areas.firstOrNull { it.name == "Freight Quay" }?.let { route += map.nearestWalkable(it.x + it.w / 2f, it.y + it.h / 2f) }

        val boss = Actor(w.newId(), NAME, Faction.KEEPER, home.first, home.second)
        boss.isBoss = true
        boss.penBonus = Tuning.BOSS_PEN_BONUS
        boss.health = Health(Tuning.BOSS_HEALTH_MULT)
        val e = boss.equipment
        e.equip(ItemStack.loadedWeapon(Catalog.BOAR, Catalog.A762_FMJ))
        e.equip(ItemStack.loadedWeapon(Catalog.P9, Catalog.A9_FMJ))
        e.equip(ItemStack(Catalog.VEST_CARRIER)); e.equip(ItemStack(Catalog.HELM_COMBAT))
        e.equip(ItemStack(Catalog.RIG_TAC)); e.equip(ItemStack(Catalog.BAG_SLING))
        e.pickUp(ItemStack(Catalog.A762_FMJ, 60)); e.pickUp(ItemStack(Catalog.A762_FMJ, 30))
        e.pickUp(ItemStack(Catalog.MEDKIT)); e.pickUp(ItemStack(Catalog.BELL))
        e.pickUp(ItemStack(Catalog.MONEY, 30_000 + rng.nextInt(30_000)))
        e.pickUp(ItemStack(Catalog.KEY_LOCK)); e.pickUp(ItemStack(Catalog.TIDEBOOK))
        e.allStacks().forEach { it.foundInRaid = true }
        boss.activeSlot = Slot.PRIMARY
        boss.brain = Brain(BrainProfile.KEEPER, route)
        w.addActor(boss)

        repeat(2) { i ->
            val a = Actor(w.newId(), handNames[rng.nextInt(handNames.size)] + " (${Faction.KEEPER.label})", Faction.KEEPER, home.first + (if (i == 0) -1.5f else 1.5f), home.second)
            val at = map.nearestWalkable(a.x, a.y); a.x = at.first; a.y = at.second
            a.health = Health(0.85f)
            val gun = if (rng.nextBoolean()) Catalog.ROOK else Catalog.P9
            val wep = ItemStack.loadedWeapon(gun)
            a.equipment.equip(wep)
            a.equipment.pickUp(ItemStack(wep.magAmmo ?: Catalog.A9_FMJ, gun.weapon?.magSize?.times(2) ?: 16))
            a.equipment.pickUp(ItemStack(Catalog.BANDAGE))
            a.activeSlot = if (a.equipment[Slot.PRIMARY] != null) Slot.PRIMARY else Slot.HOLSTER
            a.brain = Brain(BrainProfile.SCAV, route.shuffled(rng))
            w.addActor(a)
        }
        return boss
    }
}
