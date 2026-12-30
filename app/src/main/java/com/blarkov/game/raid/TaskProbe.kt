package com.blarkov.game.raid

import com.blarkov.game.core.Equipment
import com.blarkov.game.core.Objective
import com.blarkov.game.core.Profile
import com.blarkov.game.core.RaidLog
import com.blarkov.game.core.Tasks

/**
 * Where the accepted tasks stood when the raid began, so the HUD can say "Stock take, 4 of 6" as the raid's log moves.
 * It never changes the profile: [Tasks.applyRaid] still does the real counting when the raid ends.
 * Hand-ins read the stash, and leaving-related goals only count at an exit, so neither is ticked in the raid.
 */
class TaskProbe private constructor(private val lines: List<Line>) {
    class Line(val key: String, val title: String, val objective: Objective, val before: Int)
    class Now(val key: String, val tick: TaskTick)

    fun now(log: RaidLog): List<Now> = lines.map { l ->
        val gained = Tasks.gained(l.objective, log, true, NOTHING)
        Now(l.key, TaskTick(l.title, minOf(l.objective.target, l.before + gained), l.objective.target))
    }

    companion object {
        private val NOTHING = Equipment()
        private fun ticks(o: Objective) = o is Objective.Search || o is Objective.Kill || o is Objective.VisitAll

        fun of(p: Profile): TaskProbe = TaskProbe(buildList {
            for (def in Tasks.active(p)) def.objectives.forEachIndexed { i, o ->
                if (ticks(o)) add(Line("${def.id}:$i", def.title, o, Tasks.progress(p, def, i)))
            }
        })
    }
}
