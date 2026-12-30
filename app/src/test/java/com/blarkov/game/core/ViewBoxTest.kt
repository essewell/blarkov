package com.blarkov.game.core

import com.blarkov.game.render.Camera
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewBoxTest {
    private val aspect = Tuning.VIEW_ASPECT_MIN

    private fun player(aim: Float) = Actor(0, "You", Faction.PLAYER, 40.5f, 15.5f).also { it.aim = aim }

    @Test fun theCameraConstantsAreTheCamerasOwn() {
        assertEquals(Camera.REST, Tuning.CAMERA_REST_TILES, 0f)
        assertEquals(Camera.AIM, Tuning.CAMERA_AIM_TILES, 0f)
    }

    @Test fun aManNextToThePlayerIsSeenAndOneFarAwayIsNot() {
        val p = player(0f)
        assertTrue(ViewBox.sees(p, aspect, p.x + 4f, p.y + 2f))
        assertFalse(ViewBox.sees(p, aspect, p.x, p.y + 6f))
        assertFalse(ViewBox.sees(p, aspect, p.x - 20f, p.y))
    }

    @Test fun aManUnderTheExitStripIsNotSeenAndOneBesideItIs() {
        // Facing north, so the view reaches that far and only the strip hides what is straight above.
        val p = player(-PI.toFloat() / 2f)
        assertFalse(ViewBox.sees(p, aspect, p.x, p.y - 4.2f))
        // The same height, well to the side, is clear of it.
        assertTrue(ViewBox.sees(p, aspect, p.x + 8f, p.y - 4.2f))
        // South of the player there is no strip.
        assertTrue(ViewBox.sees(p, aspect, p.x, p.y + 1.5f))
    }

    @Test fun aWiderScreenSeesMoreToTheSide() {
        val p = player(0f)
        assertFalse(ViewBox.sees(p, 1.78f, p.x + 12.5f, p.y))
        assertTrue(ViewBox.sees(p, 2.3f, p.x + 12.5f, p.y))
    }

    /** Men all round the player, who stands, aims and turns while the real camera follows him: nobody fires from outside what it shows. */
    @Test fun noOneFiresFromOutsideTheCamerasRectangle() {
        val spots = ArrayList<Pair<Float, Float>>()
        for (k in 0 until 16) {
            val a = k * PI.toFloat() / 8f
            for (r in listOf(6f, 9f, 12.5f)) spots += cos(a) * r to sin(a) * r * 0.75f
        }
        var shots = 0
        for (aspectNow in listOf(1.78f, 2.22f)) for (seed in 1..6) {
            val a = Arena(seed = seed, aspect = aspectNow)
            a.w.godMode = true
            val p = a.player
            val bots = spots.filterIndexed { i, _ -> i % 6 == seed % 6 || i % 7 == 0 }.map { (dx, dy) ->
                a.bot(BrainProfile.PMC, p.x + dx, p.y + dy, faction = Faction.SCAV, gun = Catalog.VK74)
            }
            val cam = Camera()
            var aiming = false
            var t = 0f
            val seen = HashMap<Int, Int>()
            a.run(30f) { w ->
                t += DT
                // A turn and a change of mind every second and a half, so the camera is mostly in between.
                if ((t * 60).toInt() % 90 == 0) { p.aim = (p.aim + 1.9f) % (2 * PI.toFloat()); aiming = !aiming }
                cam.update(p.x, p.y, p.aim, aiming, false, 1f, DT)
                for (b in bots) {
                    val n = a.shotsBy(b).size
                    if (n > (seen[b.id] ?: 0)) {
                        shots += n - (seen[b.id] ?: 0)
                        val halfH = cam.tiles / 2f
                        val inside = abs(b.x - cam.x) <= halfH * aspectNow && abs(b.y - cam.y) <= halfH
                        assertTrue("seed $seed aspect $aspectNow: a shot from ${b.x - p.x},${b.y - p.y} (camera at ${cam.x - p.x},${cam.y - p.y}, ${cam.tiles} tiles)", inside)
                        seen[b.id] = n
                    }
                }
            }
        }
        assertTrue("the men did shoot ($shots shots)", shots > 40)
    }

    @Test fun aManOffTheScreenClosesInInsteadOfStandingStill() {
        for (seed in 1..20) {
            val a = Arena(seed = seed, aspect = aspect)
            a.w.godMode = true
            val b = a.bot(BrainProfile.PMC, a.player.x + 14.5f, a.player.y - 4f, gun = Catalog.VK74)
            var shotsOff = 0; var seen = 0; var came = false; var wasInside = false
            a.run(20f) { _ ->
                val inside = ViewBox.sees(a.player, a.w.viewAspect, b.x, b.y)
                val n = a.shotsBy(b).size
                if (inside) came = true else if (n > seen && !wasInside) shotsOff += n - seen
                seen = n; wasInside = inside
            }
            assertEquals("seed $seed: shots from off the screen", 0, shotsOff)
            assertTrue("seed $seed: he never came onto the screen", came)
        }
    }

    @Test fun thePinnedPlayerIsNotShotAtFromOffTheScreen() {
        for (seed in 1..20) {
            val a = Arena(seed = seed, aspect = aspect)
            a.w.godMode = true
            val b = a.bot(BrainProfile.PMC, a.player.x - 17f, a.player.y, gun = Catalog.VK74)
            var shotsOff = 0; var seen = 0; var wasInside = false
            a.run(15f) { _ ->
                val n = a.shotsBy(b).size
                val inside = ViewBox.sees(a.player, a.w.viewAspect, b.x, b.y)
                // He moved a step in the tick he fired: one who was on the screen a tick ago was on it.
                if (!inside && !wasInside && n > seen) shotsOff += n - seen
                seen = n; wasInside = inside
            }
            assertEquals("seed $seed", 0, shotsOff)
        }
    }

    @Test fun theFirstRaidSendsOneRunnerAndOneWaderInSightOfTheStart() {
        val map = Brackwater.build()
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        player.equipment.moveAllFrom(starterEquipment())
        player.activeSlot = Slot.PRIMARY
        val w = Spawner.newRaid(map, player, kotlin.random.Random(3), Forecast.roll(kotlin.random.Random(3), map, 0, false))
        assertEquals(Tuning.FIRST_RAID_RUNNERS, w.runnersLeft)
        assertEquals("nobody yet on the forecourt", Tuning.FIRST_RAID_WADERS, w.actors.count { it.faction == Faction.SCAV })
        assertNull(w.meetWader)
        w.godMode = true
        repeat(((Tuning.FIRST_RAID_NEAR_SEC + 0.5f) * 60).toInt()) { w.update(1f / 60f) }
        val near = w.meetWader
        assertNotNull("he came out", near)
        assertEquals(Tuning.FIRST_RAID_WADERS + 1, w.actors.count { it.faction == Faction.SCAV })
        assertTrue("out of the picture when he came out", dist(near!!.x, near.y, player.x, player.y) in Tuning.FIRST_RAID_NEAR_MIN..Tuning.FIRST_RAID_NEAR_MAX)
        assertTrue("fewer than two boxes in the Chandlery", w.boxes.count { map.areaAt(it.x, it.y) == "Chandlery" } >= 2)
    }
}
