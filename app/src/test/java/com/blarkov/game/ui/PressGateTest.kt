package com.blarkov.game.ui

import com.blarkov.game.ui.theme.PressGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PressGateTest {
    private var t = 1_000L
    private val gate = PressGate(gapMs = 450) { t }

    @Test fun firstPressGoesThrough() = assertTrue(gate.pass())

    @Test fun aDoubleTapActsOnce() {
        assertTrue(gate.pass())
        t += 120
        assertFalse(gate.pass())
    }

    @Test fun aRefusedPressDoesNotExtendTheWait() {
        assertTrue(gate.pass())
        t += 300; assertFalse(gate.pass())
        t += 200; assertTrue(gate.pass())
    }

    @Test fun aSecondPressAfterTheGapActsAgain() {
        assertTrue(gate.pass())
        t += 450
        assertTrue(gate.pass())
    }

    @Test fun twoKeysDoNotShareAGate() {
        val other = PressGate(gapMs = 450) { t }
        assertTrue(gate.pass()); assertTrue(other.pass())
    }
}
