package com.blarkov.game.core

/**
 * Bots of one faction fighting the same target share out the work without talking: the one with the second-lowest id goes
 * round the side, the others hold and, while he moves, fire on where the target was last seen.
 */
internal object Squad {
    enum class Role { SOLO, ANCHOR, FLANKER }

    fun role(w: World, me: Actor, target: Actor): Role {
        var mates = 0
        var lower = 0
        for (o in w.actors) {
            if (o === me || !o.alive || o.isPlayer || o.faction != me.faction) continue
            if (o.brain?.fights(target) != true || dist(me.x, me.y, o.x, o.y) > Tuning.SQUAD_TILES) continue
            mates++
            if (o.id < me.id) lower++
        }
        return when { mates == 0 -> Role.SOLO; lower == 1 -> Role.FLANKER; else -> Role.ANCHOR }
    }

    /** A mate is going round the side of [target] right now. */
    fun flankerMoving(w: World, me: Actor, target: Actor): Boolean = w.actors.any { o ->
        o !== me && o.alive && o.faction == me.faction && o.brain?.let { it.fights(target) && it.flanking } == true
    }
}
