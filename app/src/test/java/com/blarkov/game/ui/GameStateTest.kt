package com.blarkov.game.ui

import android.content.SharedPreferences
import androidx.compose.runtime.snapshots.Snapshot
import com.blarkov.game.core.GameMap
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
}
