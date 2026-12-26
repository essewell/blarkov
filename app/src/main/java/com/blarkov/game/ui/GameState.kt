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
import com.blarkov.game.core.Tasks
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

    /** The phone closed the game while it was in the background: the kit is back, what was found is not (see RaidCheckpoint). */
    val cutShortKept = persist && prefs.getBoolean(KEY_CUT_KEPT, false)

    /** What the slip on the title says of a raid that was cut short. */
    fun cutShortLine(): String = when {
        cutShortKept -> "The phone closed the game during your last raid. What you took in is back. What you found there is not."
        cutShortReturned -> "The last raid was cut short. Gravik fished your things out."
        else -> "The last raid was cut short. What you carried is lost."
    }

    val notices = Notices()

    /** Call after every change to [profile]. The next raid is rolled first, so closing the app cannot change what the radio said. */
    fun changed() { current.nextForecast(map); rev++; saveProfile(current) }

    // A raid that was cut short left a save with no next raid in it.
    init { if (persist && current.raids > 0 && current.forecast == null) { current.nextForecast(map); saveProfile(current) } }

    fun update(s: Settings) {
        settings = s
        if (persist) prefs.edit().putString(KEY_SETTINGS, s.encode()).apply()
    }

    /** Gravik's first line is the one raid he asks for: it is already on the books when the first raid starts, and the result says to go and see him. */
    fun takeFirstTask() { if (Tasks.accept(current, FIRST_TASK) == null) changed() }

    /** The hints switch lives in the save, because the first raid's Coach reads [Profile.hints]. */
    fun setHints(on: Boolean) {
        if (current.hints == on) return
        current.hints = on
        // In a raid the save belongs to its checkpoint (the kit is not in the profile then); the raid's end saves this too.
        if (raidForecast == null) changed() else rev++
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

    /** The raid that was lost was the first, and Gravik brought the kit back: nobody says "you lost it all". */
    var lastRaidRescued by mutableStateOf(persist && prefs.getBoolean(KEY_LAST_RESCUED, false))
        private set

    fun raidEnded(lost: Boolean, rescued: Boolean = false) {
        raidForecast = null
        lastRaidLost = lost
        lastRaidRescued = lost && rescued
        if (persist) prefs.edit().putBoolean(KEY_CUT_SHORT, false).putBoolean(KEY_LAST_LOST, lost).putBoolean(KEY_LAST_RESCUED, lastRaidRescued).apply()
    }

    fun cutShortSeen() {
        cutShort = false
        if (persist) prefs.edit().putBoolean(KEY_CUT_SHORT, false).apply()
    }

    /** Wipes the save: the cottage, the stash and every mark. */
    fun startOver() {
        // Hints are a setting, not progress; the slip and the greeting are about the raid that is now gone.
        val hints = current.hints
        current = Profile.fresh().also { it.hints = hints }
        lastMood = Mood.LOW_TIDE
        cutShort = false
        lastRaidLost = false
        lastRaidRescued = false
        if (persist) prefs.edit().putString(KEY_MOOD, Mood.LOW_TIDE.id).putBoolean(KEY_CUT_SHORT, false).putBoolean(KEY_LAST_LOST, false).putBoolean(KEY_LAST_RESCUED, false).apply()
        changed()
    }

    companion object {
        /** Written together with the save by the raid's checkpoint. */
        const val FIRST_TASK = "t_firstout"
        const val KEY_CUT_KEPT = "ui_cut_kept"
        private const val KEY_SETTINGS = "ui_settings"
        private const val KEY_MOOD = "ui_last_mood"
        private const val KEY_CUT_SHORT = "ui_cut_short"
        private const val KEY_CUT_RETURNED = "ui_cut_returned"
        private const val KEY_LAST_LOST = "ui_last_lost"
        private const val KEY_LAST_RESCUED = "ui_last_rescued"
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
