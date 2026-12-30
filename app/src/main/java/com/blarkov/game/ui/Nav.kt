package com.blarkov.game.ui

import com.blarkov.game.core.Station

enum class TraderTab { GOODS, SELL, TASKS }

/** Where the player is. Overlays are drawn over the screen under them and close first on back. */
sealed interface Dest {
    val overlay: Boolean get() = false

    object Title : Dest
    object Hideout : Dest
    object Stash : Dest
    object Deploy : Dest
    /** The one line before the very first raid. */
    object Intro : Dest
    data class Trader(val id: String, val tab: TraderTab = TraderTab.GOODS) : Dest
    data class StationSheet(val station: Station) : Dest { override val overlay get() = true }
    object Settings : Dest { override val overlay get() = true }
    object Credits : Dest { override val overlay get() = true }
    object Chart : Dest { override val overlay get() = true }
}

/** The path the player took. Back pops one step, and at the first screen it says so, so the app can leave. */
class NavStack(start: Dest) {
    private val path = arrayListOf(start)

    val top: Dest get() = path.last()
    /** The screen under any overlays on top. */
    val base: Dest get() = path.last { !it.overlay }
    val overlay: Dest? get() = top.takeIf { it.overlay }
    val depth: Int get() = path.size

    fun push(d: Dest) {
        if (d.overlay && top.overlay) path.removeAt(path.lastIndex) // overlays do not stack: the new one replaces the old
        if (d != top) path.add(d)
    }

    /** Pops one step. False when there was nothing to go back to. */
    fun back(): Boolean {
        if (path.size == 1) return false
        path.removeAt(path.lastIndex)
        return true
    }

    /** Swaps the screen on top for [d]: from one trader to the next, back still goes to the cottage. */
    fun replace(d: Dest) { path[path.lastIndex] = d }

    /** Starts the path again, for example after a raid. */
    fun reset(vararg d: Dest) { path.clear(); path.addAll(d) }

    fun snapshot(): List<Dest> = path.toList()
}
