package com.blarkov.game.core

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bots do not shoot through their own side, and do not stand inside each other. */
class FriendlyFireTest {
    @Test fun aFriendOnTheLineHoldsTheShot() {
        val a = Arena()
        val rear = a.bot(BrainProfile.SCAV, 28.5f, 15.5f)
        val front = a.bot(BrainProfile.SCAV, 33.5f, 15.5f)
        val s = Senses(BrainProfile.SCAV)
        s.look(a.w, rear, false)
        assertTrue(s.sees)
        assertTrue("a friend stands between him and the target", s.friendInLine)
        assertFalse(s.clearShot)
        front.y = 18.5f
        s.look(a.w, rear, false)
        assertFalse(s.friendInLine)
        assertTrue(s.clearShot)
        // A friend beyond the target is not in the way, and an enemy is not a friend.
        front.x = 45f; front.y = 15.5f
        s.look(a.w, rear, false)
        assertTrue("behind the target does not count", s.clearShot)
        val enemy = a.bot(BrainProfile.PMC, 33.5f, 15.5f)
        s.look(a.w, rear, false)
        assertFalse("an enemy in the line is not a friend", s.friendInLine)
        assertTrue(enemy.alive)
    }

    @Test fun aFriendNearTheLineHoldsAnAutomaticGunBecauseItsBulletsSpread() {
        val a = Arena()
        val rear = a.bot(BrainProfile.SCAV, 28.5f, 15.5f, gun = Catalog.KORD)
        a.bot(BrainProfile.SCAV, 31.5f, 16.1f)
        val s = Senses(BrainProfile.SCAV)
        s.look(a.w, rear, false)
        assertTrue("0.6 tiles off the line at 3 tiles is in the way of a burst", s.friendInLine)
    }

    @Test fun botsOfOneSideKeepAFigureApartButNotFromThePlayer() {
        val a = Arena()
        val x = Actor(300, "A", Faction.SCAV, 20f, 10f); val y = Actor(301, "B", Faction.SCAV, 20.8f, 10f)
        val enemy = Actor(302, "C", Faction.PMC, 30f, 10f); val player = a.player
        for (o in listOf(x, y, enemy)) { o.health = Health(1f); a.w.addActor(o) }
        player.x = 30.7f; player.y = 10f
        repeat(300) { a.w.update(DT) }
        assertTrue("two Waders end a figure apart: ${dist(x.x, x.y, y.x, y.y)}", dist(x.x, x.y, y.x, y.y) > Tuning.FRIEND_APART_TILES - 0.05f)
        assertTrue("an enemy and the player stay as near as bodies allow", dist(enemy.x, enemy.y, player.x, player.y) < Tuning.FRIEND_APART_TILES - 0.1f)
    }

    @Test fun rarelyHitByTheirOwn() {
        val map = Brackwater.build()
        var friend = 0; var player = 0; var onTop = 0f
        for (seed in 5000 until 5036) {
            val seen = HashMap<Int, Float>()
            RaidSim.play(map, Kit.MIDDLE, seed, 3, forceKeeper = seed % 4 == 0, probe = { w, _ ->
                for (o in w.actors) {
                    // A flanker who walks on into the man he is flanking, legs running against him.
                    if (o.alive && !o.isPlayer && o.brain?.debugState()?.contains("FLANK") == true && dist(o.x, o.y, w.player.x, w.player.y) < 1.0f) onTop += RaidSim.STEP
                    if (o.lastDamageTime == seen[o.id] || o.lastDamageTime < 0f) continue
                    seen[o.id] = o.lastDamageTime
                    val by = o.lastDamagedBy ?: continue
                    if (o.isPlayer) player++ else if (!by.hostileTo(o)) friend++
                }
            }, probeEvery = RaidSim.STEP)
        }
        println("FRIENDLY FIRE: friend=$friend player=$player flankersOnTop=${onTop}s")
        assertTrue("flankers stood on the player for ${onTop}s", onTop < 3f)
        assertTrue("friend=$friend player=$player", friend * 20 <= player)
    }
}
