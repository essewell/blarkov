package com.blarkov.game.ui

import android.content.SharedPreferences
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.blarkov.game.core.Forecast
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Mood
import com.blarkov.game.core.Profile
import com.blarkov.game.ui.theme.Notices

/**
 * What the menus share. The [profile] is plain data and only the UI thread touches it, so Compose cannot see it change:
 * screens read [rev] first, and every change goes through [changed], which bumps it and saves.
 * Debug scenes pass `persist = false`, so they never touch the real save.
 */
@Stable
class GameState(
    profile: Profile,
    val map: GameMap,
    private val persist: Boolean,
    private val prefs: SharedPreferences,
    private val saveProfile: (Profile) -> Unit,
) {
    private var current = profile

    /** Reading it subscribes the reader to [rev], so a child handed `game` redraws after an action even though the Profile instance is the same. */
    val profile: Profile get() { rev; return current }

    var rev by mutableIntStateOf(0)
        private set

    var settings by mutableStateOf(if (persist) Settings.decode(prefs.getString(KEY_SETTINGS, null)) else Settings())
        private set

    /** The mood of the raid last started: what the window shows until the radio is built. */
    var lastMood: Mood by mutableStateOf(if (persist) prefs.getString(KEY_MOOD, null)?.let { Mood.byId(it) } ?: Mood.LOW_TIDE else Mood.LOW_TIDE)
        private set

    /** The last raid was cut short (the app was killed): shown once on the title. */
    var cutShort by mutableStateOf(persist && prefs.getBoolean(KEY_CUT_SHORT, false))
        private set

    /** The raid cut short was the first: Gravik fishes the kit out, so the slip must not say it is lost. */
    var cutShortReturned by mutableStateOf(persist && prefs.getBoolean(KEY_CUT_RETURNED, false))
        private set

    val notices = Notices()

    /** Call after every change to [profile]. */
    fun changed() { rev++; saveProfile(current) }

    fun update(s: Settings) {
        settings = s
        if (persist) prefs.edit().putString(KEY_SETTINGS, s.encode()).apply()
    }

    /** The hints switch lives in the save, because the first raid's Coach reads [Profile.hints]. */
    fun setHints(on: Boolean) {
        if (current.hints == on) return
        current.hints = on
        changed()
    }

    /** What the window shows now. */
    fun windowMood(): Mood = if (profile.hideout.level(com.blarkov.game.core.Station.RADIO) >= 1) profile.nextForecast(map).mood else lastMood

    /** What the radio said of the raid that is on. The chart in a raid reads it, so that opening it rolls nothing and leaves the profile alone. */
    var raidForecast: Forecast? = null
        private set

    fun raidStarted(forecast: Forecast) {
        val mood = forecast.mood
        raidForecast = forecast
        lastMood = mood
        cutShortReturned = current.firstRaidRescue(emptyList()) != null
        if (persist) prefs.edit().putString(KEY_MOOD, mood.id).putBoolean(KEY_CUT_SHORT, true).putBoolean(KEY_CUT_RETURNED, cutShortReturned).apply()
    }

    /** The last raid ended in a loss (killed, or left behind): the traders greet you differently. */
    var lastRaidLost by mutableStateOf(persist && prefs.getBoolean(KEY_LAST_LOST, false))
        private set

    fun raidEnded(lost: Boolean) {
        raidForecast = null
        lastRaidLost = lost
        if (persist) prefs.edit().putBoolean(KEY_CUT_SHORT, false).putBoolean(KEY_LAST_LOST, lost).apply()
    }

    fun cutShortSeen() {
        cutShort = false
        if (persist) prefs.edit().putBoolean(KEY_CUT_SHORT, false).apply()
    }

    /** Wipes the save: the cottage, the stash and every mark. */
    fun startOver() {
        current = Profile.fresh()
        lastMood = Mood.LOW_TIDE
        if (persist) prefs.edit().putString(KEY_MOOD, Mood.LOW_TIDE.id).apply()
        changed()
    }

    private companion object {
        const val KEY_SETTINGS = "ui_settings"
        const val KEY_MOOD = "ui_last_mood"
        const val KEY_CUT_SHORT = "ui_cut_short"
        const val KEY_CUT_RETURNED = "ui_cut_returned"
        const val KEY_LAST_LOST = "ui_last_lost"
    }
}

/** Where the player is, as something Compose can watch. */
@Stable
class Router(start: Dest) {
    private val nav = NavStack(start)
    var rev by mutableIntStateOf(0)
        private set

    val top: Dest get() { rev; return nav.top }
    val base: Dest get() { rev; return nav.base }
    val overlay: Dest? get() { rev; return nav.overlay }
    val depth: Int get() { rev; return nav.depth }
    /** The screen under the current base, for "back to ...". */
    val before: Dest? get() { rev; return nav.snapshot().filter { !it.overlay }.dropLast(1).lastOrNull() }

    fun push(d: Dest) { nav.push(d); rev++ }
    fun back(): Boolean = nav.back().also { rev++ }
    fun replace(d: Dest) { nav.replace(d); rev++ }
    fun reset(vararg d: Dest) { nav.reset(*d); rev++ }
}
