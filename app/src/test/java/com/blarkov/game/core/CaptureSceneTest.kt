package com.blarkov.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The scenes `tools/capture.sh` opens. */
class CaptureSceneTest {
    private fun build(scene: DebugScene): World {
        val p = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        Spawner.starterKit().forEach { p.equipment.pickUp(it) }
        return DebugSetup.raidWorld(scene, Brackwater.build(), p)
    }

    @Test fun keeperExtraIsParsed() {
        assertTrue(DebugScene.parse(mapOf("scene" to "raid", "keeper" to "true"))!!.keeper)
        assertFalse(DebugScene.parse(mapOf("scene" to "raid"))!!.keeper)
    }

    @Test fun keeperSceneSetsOutTheLockkeeperOnce() {
        val w = build(DebugScene(SceneName.RAID, keeper = true))
        assertTrue(w.keeperOut)
        assertEquals(1, w.actors.count { it.isBoss })
        assertEquals(1, w.actors.count { it.name == Lockkeeper.NAME })
    }

    @Test fun noKeeperByDefault() {
        assertEquals(0, build(DebugScene(SceneName.RAID)).actors.count { it.isBoss })
    }
}
