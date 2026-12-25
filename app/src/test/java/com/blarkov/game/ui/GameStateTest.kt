package com.blarkov.game.ui

import android.content.SharedPreferences
import androidx.compose.runtime.snapshots.Snapshot
import com.blarkov.game.core.Forecast
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Mood
import com.blarkov.game.core.Profile
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameStateTest {
    private fun game(): GameState {
        val prefs = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, _, _ -> null } as SharedPreferences
        return GameState(Profile.fresh(), GameMap(4, 4), persist = false, prefs = prefs, saveProfile = {})
    }

    @Test fun readingTheProfileWatchesRev() {
        val g = game()
        val seen = mutableSetOf<Any>()
        val snap = Snapshot.takeSnapshot(readObserver = { seen.add(it) })
        snap.enter { g.profile }
        snap.dispose()
        assertTrue("A child that reads game.profile must be redrawn by changed()", seen.isNotEmpty())
    }

    @Test fun changedBumpsRevAndKeepsTheInstance() {
        val g = game()
        val p = g.profile
        p.roubles += 500
        g.changed()
        assertEquals(1, g.rev)
        assertTrue(p === g.profile)
    }

    @Test fun theFirstRaidStartsWithGraviksTaskOnTheBooksOnce() {
        val g = game()
        g.takeFirstTask()
        val st = g.profile.taskLog.state(GameState.FIRST_TASK)
        assertTrue(st != null && st.status == com.blarkov.game.core.TaskStatus.ACTIVE)
        assertEquals(1, g.rev)
        g.takeFirstTask()
        assertEquals("a second tap changes nothing", 1, g.rev)
    }

    @Test fun startingOverKeepsTheHintsChoiceAndWipesTheRest() {
        val g = game()
        g.setHints(false)
        g.profile.roubles = 1
        g.startOver()
        assertEquals(false, g.profile.hints)
        assertEquals(Profile.fresh().roubles, g.profile.roubles)
    }

    @Test fun theNextRaidIsRolledBeforeTheSaveIsWritten() {
        val map = com.blarkov.game.core.Brackwater.build()
        val prefs = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, m, _ -> if (m.name == "getBoolean") false else null } as SharedPreferences
        val saved = ArrayList<Forecast?>()
        val p = Profile.fresh().also { it.raids = 2 }   // what a raid cut short leaves: raids done, no next one
        val g = GameState(p, map, persist = true, prefs = prefs, saveProfile = { saved += it.forecast })
        assertEquals(1, saved.size); assertTrue(saved[0] != null)
        g.changed()
        assertEquals("and it stays the one the radio spoke of", saved[0], saved[1])
        p.forecast = null; g.changed()
        assertTrue(saved[2] != null)
    }

    @Test fun hintsSwitchReachesTheProfile() {
        val g = game()
        assertTrue(g.profile.hints)
        g.setHints(false)
        assertEquals(false, g.profile.hints)
    }

    @Test fun theSlipSaysWhatIsTrueOfTheSave() {
        fun line(vararg on: String): String {
            val prefs = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, m, a -> if (m.name == "getBoolean") a[0] in on else null } as SharedPreferences
            return GameState(Profile.fresh(), GameMap(4, 4), persist = true, prefs = prefs, saveProfile = {}).cutShortLine()
        }
        assertTrue(line("ui_cut_short").endsWith("is lost."))
        assertTrue(line("ui_cut_short", "ui_cut_returned").contains("Gravik"))
        // Killed in the background during the first raid: the raid does not count, so Gravik has nothing to do with it.
        assertTrue(line("ui_cut_short", "ui_cut_returned", "ui_cut_kept").contains("What you took in is back"))
    }

    @Test fun theChartInARaidRollsNothingNew() {
        val g = game()
        g.profile.forecast = null
        g.raidStarted(Forecast(1, Mood.EBB_RAIN, emptySet(), false, 0))
        exitMarks(g)
        assertEquals("opening the chart must not put a new forecast into the profile", null, g.profile.forecast)
        g.raidEnded(lost = false)
        assertEquals(null, g.raidForecast)
    }
}
