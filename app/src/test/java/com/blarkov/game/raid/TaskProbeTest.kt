package com.blarkov.game.raid

import com.blarkov.game.core.Profile
import com.blarkov.game.core.RaidLog
import com.blarkov.game.core.Tasks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskProbeTest {
    @Test fun theProbeSaysHowFarASearchTaskIsAsTheRaidGoes() {
        val p = Profile.fresh()
        assertNull(Tasks.accept(p, "t_shelves"))
        val probe = TaskProbe.of(p)
        val log = RaidLog()
        assertEquals(0, probe.now(log).single().tick.have)
        log.noteSearched(1, "Chandlery"); log.noteSearched(2, "Chandlery"); log.noteSearched(2, "Chandlery")
        val tick = probe.now(log).single().tick
        assertEquals("Stock take, 2 of 6", tick.text())
        assertTrue(!tick.done)
    }

    @Test fun whatIsAskedAtTheExitIsNotTickedInTheRaid() {
        val p = Profile.fresh()
        assertNull(Tasks.accept(p, "t_firstout"))
        assertTrue(TaskProbe.of(p).now(RaidLog()).isEmpty())
    }

    @Test fun aTaskCannotTickPastItsTarget() {
        val p = Profile.fresh()
        Tasks.accept(p, "t_shelves")
        val log = RaidLog()
        for (i in 1..9) log.noteSearched(i, "Chandlery")
        val tick = TaskProbe.of(p).now(log).single().tick
        assertEquals(6, tick.have)
        assertTrue(tick.done)
        assertEquals("Stock take, 6 of 6", tick.text())
    }
}
