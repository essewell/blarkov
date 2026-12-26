package com.blarkov.game.render

import com.blarkov.game.core.Actor
import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.Catalog
import com.blarkov.game.core.DebugScene
import com.blarkov.game.core.DebugSetup
import com.blarkov.game.core.Faction
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.SceneName
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Tuning
import com.blarkov.game.core.World
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Who wears what, which pose they are in and how poses blend: everything about people that needs no GL. */
class PeopleTest {
    private fun sprite(name: String, anchors: String = "{}") =
        "\"$name\":{\"page\":0,\"x\":0,\"y\":0,\"w\":64,\"h\":64,\"px\":32,\"py\":32,\"ppt\":128,\"height\":1.0,\"anchors\":$anchors}"

    private fun atlas(vararg names: String, anims: Map<String, List<String>> = emptyMap(), said: MutableList<String> = ArrayList()): Atlas {
        val sprites = (names.toList() + anims.values.flatten()).distinct().joinToString(",") { sprite(it, if (it.startsWith("arms/")) "{\"chest\":[0.01,0.02,3],\"grip\":[0.2,0.1,-4],\"head\":[0.03,0.05]}" else "{}") }
        val an = anims.entries.joinToString(",") { (k, v) -> "\"$k\":{\"frames\":[${v.joinToString(",") { "\"$it\"" }}],\"fps\":10,\"loop\":true}" }
        return Atlas("""{"version":1,"pages":[{"albedo":"a","surface":"s","w":128,"h":128}],"sprites":{$sprites},"anims":{$an}}""") { said += it }
    }

    private fun actor(id: Int, faction: Faction, boss: Boolean = false) = Actor(id, "n$id", faction, 5f, 5f).also { it.isBoss = boss }

    @Test fun everyoneHasALookAndEveryLookAFamily() {
        assertEquals("player", Outfits.lookOf(actor(0, Faction.PLAYER)))
        assertEquals(setOf("rival", "rival_b"), (0..9).map { Outfits.lookOf(actor(it, Faction.PMC)) }.toSet())
        assertEquals(setOf("wader", "wader_b", "wader_c"), (0..9).map { Outfits.lookOf(actor(it, Faction.SCAV)) }.toSet())
        assertEquals("keeper", Outfits.lookOf(actor(3, Faction.KEEPER)))
        assertEquals("lockkeeper", Outfits.lookOf(actor(3, Faction.KEEPER, boss = true)))
        assertEquals("wader", Outfits.familyOf("wader_c")); assertEquals("runner", Outfits.familyOf("player")); assertEquals("rival", Outfits.familyOf("rival_b")); assertEquals("keeper", Outfits.familyOf("lockkeeper"))
        assertEquals("guard", Outfits.legsOf("keeper")); assertEquals("keeper", Outfits.legsOf("lockkeeper")); assertEquals("runner", Outfits.legsOf("rival_b"))
    }

    @Test fun aMissingLookFallsBackQuietlyToItsBaseThenItsFamily() {
        assertEquals(listOf("wader_c", "wader", "runner"), Outfits.candidates("wader_c"))
        assertEquals(listOf("lockkeeper", "keeper", "wader", "runner"), Outfits.candidates("lockkeeper"))
        assertEquals(listOf("player", "runner"), Outfits.candidates("player"))
        assertEquals(listOf("rival_b", "rival", "runner"), Outfits.candidates("rival_b"))
        val said = ArrayList<String>()
        val a = atlas(
            "torso/runner/up", "legs/runner/walk#00", "arms/runner/ready#00", anims = mapOf("legs/runner/walk" to listOf("legs/runner/walk#00"), "arms/runner/ready" to listOf("arms/runner/ready#00"), "legs/runner/crouch" to listOf("legs/runner/walk#00")),
            said = said,
        )
        val w = Wardrobe(a, "wader_b")
        assertEquals("runner", w.look); assertEquals("runner", w.armsFamily); assertEquals("runner", w.legsFamily)
        assertNotNull(w.pose("ready"))
        assertNotNull("a pose that was never drawn borrows the nearest one", w.pose("pistol_sprint"))
        assertSame(w.pose("ready")!!.arms, w.pose("pistol_aim")!!.arms)
        assertTrue("falling back is silent: $said", said.isEmpty())
    }

    @Test fun newerArtIsRigidTorsoPlusPosedArms() {
        val a = atlas(
            "torso/wader/up", "torso/wader/lean", "head/wader/up", "gear/ar_soft/up", "over/player/up", "legs/wader/idle",
            anims = mapOf(
                "legs/wader/walk" to listOf("legs/wader/walk#00", "legs/wader/walk#01"), "legs/wader/crouch" to listOf("legs/wader/crouch#00"),
                "arms/wader/ready" to listOf("arms/wader/ready#00"), "hands/wader/ready" to listOf("hands/wader/ready#00"),
            ),
        )
        val w = Wardrobe(a, "wader")
        assertTrue(w.rigid)
        assertNotNull(w.torso.up); assertNotNull(w.head.up); assertNotNull(w.gear("ar_soft").up); assertNull(w.gear("ar_heavy").up)
        assertNotSame("drawn lean picture is its own", w.torso.up, w.torso.lean)
        assertSame("no lean picture drawn: the upright one stands in", w.head.up, w.head.lean)
        val p = w.pose("ready")!!
        assertNull(p.torso); assertNotNull(p.hands)
        val arms = p.arms.frames[0]
        assertEquals(3f, arms.anchor("chest")!![2], 0f)
        assertEquals(2, arms.anchor("head")!!.size)
        assertEquals("a drawn stance is its own picture", "legs/wader/idle", w.legs.idle.frames[0].name)
        assertEquals("a crouched stance not drawn is the first step of the crouch", "legs/wader/crouch#00", w.legs.crouchIdle.frames[0].name)
    }

    @Test fun aRivalWearsTheSameItemsHisOwnWayAndThePlayerDoesNot() {
        val names = arrayOf("torso/runner/up", "torso/rival/up", "gear/bag_sling/up", "gear/rig_chest/up", "kit/rival/bag_sling/up", "legs/runner/idle")
        val a = atlas(*names, anims = mapOf(
            "legs/runner/walk" to listOf("legs/runner/walk#00"), "legs/runner/crouch" to listOf("legs/runner/walk#00"),
            "arms/runner/ready" to listOf("arms/runner/ready#00"), "arms/rival/ready" to listOf("arms/rival/ready#00"),
        ))
        val rival = Wardrobe(a, "rival"); val player = Wardrobe(a, "player")
        assertEquals("rival", rival.armsFamily); assertEquals("runner", rival.legsFamily)
        assertEquals("kit/rival/bag_sling/up", rival.gear("bag_sling").up!!.name)
        assertEquals("no version of his own: the item as on anyone", "gear/rig_chest/up", rival.gear("rig_chest").up!!.name)
        assertEquals("gear/bag_sling/up", player.gear("bag_sling").up!!.name)
    }

    @Test fun olderArtKeepsTheTorsoInEachPose() {
        val a = atlas(
            "legs/runner/walk#00", "death/runner_back",
            anims = mapOf(
                "legs/runner/walk" to listOf("legs/runner/walk#00"), "legs/runner/crouch" to listOf("legs/runner/walk#00"),
                "torso/runner/ready" to listOf("torso/runner/ready#00"), "arms/runner/ready" to listOf("arms/runner/ready#00"), "head/runner/ready" to listOf("head/runner/ready#00"),
            ),
        )
        val w = Wardrobe(a, "runner")
        assertFalse(w.rigid)
        val p = w.pose("ready")!!
        assertNotNull(p.torso); assertNotNull(p.head); assertNull(p.hands)
        assertFalse("no layered death in the older art", w.layeredDeath)
    }

    @Test fun helmetsSitOnTheBareHeadOfTheirFamilyAndTheLockkeeperIsBiggerWithALamp() {
        assertEquals("runner_bare", Outfits.bareOf("player")); assertEquals("rival_bare", Outfits.bareOf("rival_b"))
        assertEquals("wader_bare", Outfits.bareOf("wader_c")); assertEquals("wader_bare", Outfits.bareOf("keeper")); assertEquals("wader_bare", Outfits.bareOf("lockkeeper"))
        assertEquals(1.08f, Outfits.sizeOf("lockkeeper"), 0f); assertEquals(1f, Outfits.sizeOf("keeper"), 0f)
        val a = atlas("torso/lockkeeper/up", "head/lockkeeper/up", "head/wader_bare/up", "head/runner_bare/up", "legs/keeper/idle")
        val w = Wardrobe(a, "lockkeeper")
        assertNotNull(w.bare.up); assertEquals("head/wader_bare/up", w.bare.up!!.name)
        assertEquals(1.08f, w.size, 0f)
        assertNull("no lamp anchor drawn on this torso", w.lamp)
    }

    @Test fun onlyTheBentOverPosesUseTheLeanView() {
        assertTrue(Pose.leans(Pose.BREATHLESS)); assertTrue(Pose.leans(Pose.HEAL)); assertTrue(Pose.leans(Pose.LOOT))
        assertFalse("a sprint stays upright", Pose.leans(Pose.SPRINT)); assertFalse(Pose.leans(Pose.EMPTY_SPRINT)); assertFalse(Pose.leans(Pose.READY))
    }

    @Test fun poseFollowsWhatThePersonIsDoing() {
        val i = PoseInput()
        assertEquals(Pose.READY, Pose.choose(i))
        i.pistol = true; assertEquals(Pose.PISTOL_READY, Pose.choose(i))
        i.sprinting = true; assertEquals(Pose.PISTOL_SPRINT, Pose.choose(i))
        i.sprinting = false; i.raised = 1f; assertEquals(Pose.PISTOL_AIM, Pose.choose(i))
        i.raiseLeft = 0.1f; assertEquals("coming out of a sprint takes the raise", Pose.PISTOL_RAISE, Pose.choose(i))
        i.raiseLeft = 0f; i.flinching = true; i.raised = 0f; assertEquals(Pose.PISTOL_HIT, Pose.choose(i))
        i.pistol = false; i.flinching = false; i.breathless = true; assertEquals(Pose.BREATHLESS, Pose.choose(i))
        i.reloading = true; assertEquals(Pose.RELOAD, Pose.choose(i))
        i.pump = true; assertEquals(Pose.RELOAD_SHELL, Pose.choose(i))
        i.pump = false; i.pistol = true; assertEquals(Pose.RELOAD_PISTOL, Pose.choose(i))
        i.reloading = false; i.armed = false; assertEquals(Pose.EMPTY, Pose.choose(i))
        i.sprinting = true; assertEquals(Pose.EMPTY_SPRINT, Pose.choose(i))
        i.surrendered = true; assertEquals(Pose.SURRENDER, Pose.choose(i))
        i.ringing = true; assertEquals(Pose.BELL, Pose.choose(i))
        i.healing = true; assertEquals(Pose.HEAL, Pose.choose(i))
        i.looting = true; assertEquals(Pose.LOOT, Pose.choose(i))
        assertTrue(Pose.handsFree(Pose.LOOT)); assertFalse(Pose.handsFree(Pose.RELOAD))
    }

    @Test fun anArmedPersonTakesTheRaiseOutOfASprintAndKeepsBothPosesWhileBlending() {
        val a = actor(1, Faction.SCAV).also { it.equipment.equip(ItemStack.loadedWeapon(Catalog.VK74)) }
        val map = Brackwater.build()
        val w = World(map, Random(1)).also { val p = actor(0, Faction.PLAYER); it.player = p; it.addActor(p); it.addActor(a) }
        val grid = RayGrid(map); val fx = Effects(grid); val v = ActorView(a)
        v.step(w, grid, fx, 40f, 1f / 60f)
        assertEquals(Pose.READY, v.pose)
        assertTrue("a fresh person is not mid-fade", v.poseFade.done)
        a.speedNow = Tuning.WALK_SPEED * 1.4f
        repeat(30) { v.step(w, grid, fx, 40f, 1f / 60f) }
        assertEquals(Pose.SPRINT, v.pose)
        assertEquals("the pose it left is still known, so it can be drawn under the new one", Pose.READY, v.prevPose)
        a.speedNow = 0f
        v.step(w, grid, fx, 40f, 1f / 60f)
        assertEquals(Pose.RAISE, v.pose)
        assertFalse(v.poseFade.done)
        repeat(40) { v.step(w, grid, fx, 40f, 1f / 60f) }
        assertEquals(Pose.READY, v.pose)
        assertTrue(v.poseFade.done)
    }

    @Test fun fadesRunFromZeroToOneWithoutCorners() {
        val f = Fade(0.1f)
        assertTrue(f.done)
        f.restart(); assertEquals(0f, f.eased, 0f)
        var last = 0f
        repeat(10) { f.step(0.01f); assertTrue(f.eased >= last); last = f.eased }
        assertTrue(f.done); assertEquals(1f, f.eased, 1e-5f)
        f.restart(); f.step(0.05f); assertEquals(0.5f, f.eased, 1e-4f)
    }

    @Test fun loadAndBreathShowInTheBody() {
        assertEquals(0f, Burden.load(0f), 0f)
        assertEquals(1f, Burden.load(Tuning.LOAD_FREE_KG * 2f), 0f)
        assertTrue(Burden.load(Tuning.LOAD_FREE_KG / 2f) < Burden.load(Tuning.LOAD_FREE_KG))
        assertEquals(0f, Burden.tired(100f, 100f, false), 0f)
        assertEquals(1f, Burden.tired(80f, 100f, true), 0f)
        assertTrue("tiredness comes on late and hard", Burden.tired(50f, 100f, false) < 0.3f && Burden.tired(10f, 100f, false) > 0.7f)
        assertTrue("a heavy gun settles slower", Burden.gunStiffness(4.3f) < Burden.gunStiffness(0.8f))
    }

    @Test fun heavierGunsKickHarder() {
        val order = listOf(Catalog.P9, Catalog.KORD, Catalog.VK74, Catalog.BOAR, Catalog.STRELOK).map { Recoil.punch(it) }
        assertTrue("$order", order.zipWithNext().all { (a, b) -> a < b + 0.001f } || order.first() < order.last())
        assertTrue("a shotgun throws more than a rifle of its mass", Recoil.punch(Catalog.ROOK) > Recoil.punch(Catalog.VK74))
        assertEquals(1f, Recoil.punch(null), 0f)
    }

    @Test fun gaitPicksTheLegs() {
        assertEquals(LegsSet.IDLE, legsKind(false, false, 0f))
        assertEquals(LegsSet.WALK, legsKind(false, false, 1f))
        assertEquals(LegsSet.SPRINT, legsKind(false, true, 1f))
        assertEquals(LegsSet.CROUCH_IDLE, legsKind(true, false, 0f))
        assertEquals(LegsSet.CROUCH, legsKind(true, false, 1f))
        assertTrue(isBackwards(PI_F, 0f, 1.9f)); assertFalse(isBackwards(0.5f, 0f, 1.9f))
    }

    @Test fun shakeSettingToleratesWhateverWasStored() {
        assertEquals(1f, RenderConfig.shakeFrom(null), 0f)
        assertEquals(0.25f, RenderConfig.shakeFrom(0.25f), 0f)
        assertEquals(0f, RenderConfig.shakeFrom(0), 0f)
        assertEquals(1f, RenderConfig.shakeFrom(3), 0f)
        assertEquals(0.5f, RenderConfig.shakeFrom(" 0.5 "), 0f)
        assertEquals(1f, RenderConfig.shakeFrom("loud"), 0f)
        assertEquals(0f, RenderConfig.shakeFrom(false), 0f)
        assertEquals(1f, RenderConfig.shakeFrom(Float.NaN), 0f)
        assertEquals(0f, RenderConfig.shakeFrom(-2f), 0f)
    }

    @Test fun theCameraTurnsTowardTheKillerAndHoldsStill() {
        val c = Camera()
        c.update(20f, 20f, 0f, false, false, 1f, 1f / 60f)
        c.addTrauma(1f)
        c.mourn(PI_F / 2f, 10f)
        repeat(240) { c.update(20f, 20f, 0f, false, false, 1f, 1f / 60f) }
        assertTrue("looks south, toward the killer at +y", c.y > 21.5f)
        assertEquals("not sideways", 20f, c.x, 0.1f)
        assertTrue("drawn in", c.tiles < Camera.REST - 1f)
        val before = c.x
        repeat(10) { c.update(20f, 20f, 0f, false, false, 1f, 1f / 60f); assertEquals("no shake over a body", before, c.x, 1e-4f) }
        c.revive()
        repeat(300) { c.update(20f, 20f, 0f, false, false, 1f, 1f / 60f) }
        assertEquals(Camera.REST, c.tiles, 0.1f)
    }

    @Test fun aHitPushesTheBodyTheWayTheBulletWentAndTwistsTheShouldersToItsSide() {
        val a = actor(0, Faction.PLAYER).also { it.aim = 0f }
        val map = Brackwater.build()
        val w = World(map, Random(1)).also { it.player = a; it.addActor(a) }
        val grid = RayGrid(map); val fx = Effects(grid); val v = ActorView(a)
        a.flinch = Tuning.HIT_FLINCH_SEC; a.flinchAngle = PI_F / 2f
        v.step(w, grid, fx, 40f, 1f / 60f)
        assertTrue("pushed south, not east", v.hitY.vel > 0.5f && kotlin.math.abs(v.hitX.vel) < 0.1f)
        assertTrue("turned toward the hit side", kotlin.math.abs(v.twist.vel) > 1f)
        a.flinch = 0f; a.flinchAngle = -PI_F / 2f
        val first = v.twist.vel
        a.flinch = Tuning.HIT_FLINCH_SEC
        v.step(w, grid, fx, 40f, 1f / 60f)
        assertTrue("from the other side the twist goes the other way", v.twist.vel < first)
    }

    @Test fun aNearMissLeavesAStreakAndAGunKicksTheCamera() {
        val map = Brackwater.build()
        val a = actor(0, Faction.PLAYER).also { it.equipment.equip(ItemStack.loadedWeapon(Catalog.BOAR)) }
        val w = World(map, Random(1)).also { it.player = a; it.addActor(a) }
        val grid = RayGrid(map); val fx = Effects(grid); val cam = Camera(); val views = ActorViews()
        w.fx += com.blarkov.game.core.Fx.NearMiss(5f, 5f, 0.3f, 0.5f, 99, "w_boar")
        fx.consume(w, views, cam, 1f / 60f)
        var live = 0; fx.streaks.each { if (fx.streaks.data[it] > 0f) live++ }
        assertEquals(1, live)
        val small = Camera(); val big = Camera()
        for ((cam2, gun) in listOf(small to Catalog.P9, big to Catalog.BOAR)) {
            val shooter = actor(0, Faction.PLAYER).also { it.equipment.equip(ItemStack.loadedWeapon(gun)); it.activeSlot = if (gun.w >= 3) Slot.PRIMARY else Slot.HOLSTER }
            val w2 = World(map, Random(1)).also { it.player = shooter; it.addActor(shooter) }
            val views2 = ActorViews(); views2.of(shooter)
            w2.fx += com.blarkov.game.core.Fx.Shot(5f, 5f, 0f, true, 60f, gun.id, 0)
            Effects(grid).consume(w2, views2, cam2, 1f / 60f)
            cam2.update(5f, 5f, 0f, false, false, 1f, 1f / 60f)
        }
        assertTrue("a rifle moves the picture further than a pistol", hypotF(big.x - 5f, big.y - 5f) > hypotF(small.x - 5f, small.y - 5f))
    }

    @Test fun aShotAfterAFlickLeavesFromTheGunAndTheFlashFollowsIt() {
        val map = Brackwater.build()
        val a = actor(0, Faction.PLAYER).also { it.equipment.equip(ItemStack.loadedWeapon(Catalog.VK74)); it.aim = 0f }
        val w = World(map, Random(1)).also { it.player = a; it.addActor(a) }
        val grid = RayGrid(map); val fx = Effects(grid); val views = ActorViews(); val v = views.of(a)
        // The body was last drawn facing east with the muzzle a tile out; then the stick was flicked south.
        v.muzzleX = a.x + 1f; v.muzzleY = a.y
        a.aim = PI_F / 2f
        w.fx += com.blarkov.game.core.Fx.Shot(a.x, a.y, a.aim, true, 60f, Catalog.VK74.id, a.id)
        fx.consume(w, views, Camera(), 1f / 60f)
        assertEquals("the muzzle is south of him now", a.x, v.muzzleX, 1e-3f); assertEquals(a.y + 1f, v.muzzleY, 1e-3f)
        assertEquals("the body is drawn at the aim for the shot", a.aim, v.body, 1e-4f)
        var at = -1f; fx.flashes.each { if (fx.flashes.data[it] > 0f) at = fx.flashes.data[it + 2] }
        assertEquals("the flash is on the muzzle", a.y + 1f, at, 1e-3f)
        // The gun kicks back and the flash goes with it for the next frames.
        v.muzzleX = a.x; v.muzzleY = a.y + 0.9f
        fx.consume(w.also { it.fx.clear() }, views, Camera(), 1f / 60f)
        fx.flashes.each { if (fx.flashes.data[it] > 0f) at = fx.flashes.data[it + 2] }
        assertEquals(a.y + 0.9f, at, 1e-3f)
    }

    @Test fun anAutomaticGunKicksHarderAndSettlesQuickerThanASingleShotOne() {
        assertTrue(Burden.gunStiffness(2.7f, true) > Burden.gunStiffness(2.7f, false) * 2f)
        val map = Brackwater.build()
        fun kickOf(gun: com.blarkov.game.core.ItemDef): Float {
            val a = actor(0, Faction.PLAYER).also { it.equipment.equip(ItemStack.loadedWeapon(gun)); it.activeSlot = if (gun.w >= 3) Slot.PRIMARY else Slot.HOLSTER }
            val w = World(map, Random(1)).also { it.player = a; it.addActor(a) }
            val v = ActorView(a); v.step(w, RayGrid(map), Effects(RayGrid(map)), 40f, 1f / 60f); v.fired()
            return -v.kick.vel
        }
        assertTrue("an automatic rifle shows each round more than its single-shot kick would", kickOf(Catalog.VK74) > 1.5f * (1.6f + 0.9f * Recoil.punch(Catalog.VK74)).coerceAtMost(7f) * 0.99f)
    }

    @Test fun theRestOfABurstShovesHimHalfAsHard() {
        val map = Brackwater.build()
        val a = actor(1, Faction.SCAV).also { it.equipment.equip(ItemStack.loadedWeapon(Catalog.VK74)); it.aim = 0f }
        val w = World(map, Random(1)).also { it.player = actor(0, Faction.PLAYER).also { p -> it.player = p; it.addActor(p) }; it.addActor(a) }
        val grid = RayGrid(map); val fx = Effects(grid); val v = ActorView(a)
        a.flinchAngle = 0f; a.flinch = Tuning.HIT_FLINCH_SEC
        v.step(w, grid, fx, 40f, 1f / 60f)
        val first = v.hitX.vel
        v.hitX.vel = 0f
        a.flinch = Tuning.HIT_FLINCH_SEC + 0.01f
        v.step(w, grid, fx, 40f, 1f / 60f)
        assertTrue("first $first then ${v.hitX.vel}", v.hitX.vel < first * 0.6f && v.hitX.vel > 0f)
    }

    @Test fun aBotsRaiseIsTheTellBeforeItsFirstShot() {
        assertEquals("nothing raised, nothing noticed", 0f, raisedTarget(false, 0f, false), 0f)
        assertEquals("half way through the bot's reaction", 0.5f, raisedTarget(false, 0.5f, false), 0f)
        assertEquals("shooting is full up whatever the tell says", 1f, raisedTarget(true, 0f, false), 0f)
        assertEquals("a reload or a bandage lowers it", 0f, raisedTarget(false, 1f, true), 0f)
        assertEquals("a wild value is held to 0..1", 1f, raisedTarget(false, 7f, false), 0f)
    }

    @Test fun aPersonNoticingYouRaisesTheGunBeforeFiring() {
        val a = actor(1, Faction.SCAV).also { it.equipment.equip(ItemStack.loadedWeapon(Catalog.VK74)) }
        val map = Brackwater.build()
        val w = World(map, Random(1)).also { val p = actor(0, Faction.PLAYER); it.player = p; it.addActor(p); it.addActor(a) }
        val grid = RayGrid(map); val fx = Effects(grid); val v = ActorView(a)
        repeat(30) { v.step(w, grid, fx, 40f, 1f / 60f) }
        assertEquals(Pose.READY, v.pose)
        a.raise = 1f
        repeat(30) { v.step(w, grid, fx, 40f, 1f / 60f) }
        assertEquals("aim, with no shot fired", Pose.AIM, v.pose)
    }

    @Test fun noticingRunsOnceFromFirstSightToTheGunBeingUp() {
        val n = Notice(); val dt = 1f / 60f
        assertFalse(n.step(false, 0f, dt)); assertFalse(n.on); assertEquals(0f, n.mark, 0f)
        assertTrue("the first moment", n.step(true, 0.02f, dt)); assertTrue(n.on)
        repeat(10) { assertFalse("only once", n.step(true, 0.4f, dt)) }
        assertEquals(0.4f, n.tell, 0f); assertEquals(1f, n.mark, 0f)
        n.step(true, 1f, dt); assertFalse("the gun is up", n.on)
        repeat(30) { n.step(true, 0.1f, dt) }
        assertFalse("lost and seen again in the same fight is no surprise", n.on); assertEquals(0f, n.mark, 0f)
        n.step(false, 0f, dt)
        assertTrue("a new fight is", n.step(true, 0f, dt))
        repeat(150) { n.step(true, 0f, dt) }
        assertFalse("shot by someone unseen: he does not stand like that for ever", n.on)
    }

    @Test fun theGunGoesAcrossTheChestAndComesOutBeforeTheAim() {
        val i = PoseInput()
        i.tell = 0f; assertEquals(Pose.RAISE, Pose.choose(i)); assertEquals(0f, Pose.tellProgress(0.2f), 0f)
        i.tell = 0.6f; i.raised = 0.6f; assertEquals("still coming out", Pose.RAISE, Pose.choose(i)); assertTrue(Pose.tellProgress(0.6f) in 0.3f..0.9f)
        i.tell = 0.9f; i.raised = 0.9f; assertEquals(Pose.AIM, Pose.choose(i)); assertEquals(1f, Pose.tellProgress(0.9f), 0f)
        i.tell = 0.2f; i.pistol = true; assertEquals(Pose.PISTOL_RAISE, Pose.choose(i))
        i.sprinting = true; i.raised = 0f; assertEquals("running for cover he runs", Pose.PISTOL_SPRINT, Pose.choose(i))
    }

    @Test fun theMarkIsOnlyOverSomeoneInSightWhoSawThePlayer() {
        val map = Brackwater.build(); val grid = RayGrid(map); val fx = Effects(grid)
        /** The most the mark ever shows while the Wader sees the player, with the player's own sight reaching [sight] tiles. */
        fun shown(sight: Float): Pair<Float, Float> {
            val w = DebugSetup.raidWorld(DebugScene(SceneName.NOTICE, seed = 1), map, Actor(0, "You", Faction.PLAYER, 5f, 5f))
            val views = w.actors.filter { !it.isPlayer }.map { ActorView(it) }
            var mark = 0f; var look = 0f
            repeat(20 * 60) {
                w.update(1f / 60f)
                for (v in views) { v.remember(); v.step(w, grid, fx, sight, 1f / 60f); mark = maxOf(mark, v.mark); look = maxOf(look, kotlin.math.abs(v.look)) }
            }
            return mark to look
        }
        val (mark, look) = shown(40f)
        assertEquals(1f, mark, 0.01f); assertTrue("the head leads the shoulders: $look", look > 0.3f)
        assertEquals("noticed by someone he cannot see: nothing", 0f, shown(0.5f).first, 0f)
    }

    @Test fun aNewGunPlaysTheRaiseAndTheOldOneLetsGo() {
        val a = actor(1, Faction.SCAV).also { it.equipment.equip(ItemStack.loadedWeapon(Catalog.VK74)); it.equipment.equip(ItemStack.loadedWeapon(Catalog.P9)) }
        val map = Brackwater.build()
        val w = World(map, Random(1)).also { val p = actor(0, Faction.PLAYER); it.player = p; it.addActor(p); it.addActor(a) }
        val grid = RayGrid(map); val fx = Effects(grid); val v = ActorView(a)
        a.activeSlot = Slot.PRIMARY
        repeat(5) { v.step(w, grid, fx, 40f, 1f / 60f) }
        assertNull(v.oldGun)
        a.activeSlot = Slot.HOLSTER
        v.step(w, grid, fx, 40f, 1f / 60f)
        assertEquals(Pose.PISTOL_RAISE, v.pose)
        assertEquals(Catalog.VK74.id, v.oldGun); assertTrue(v.oldGunFade > 0.5f)
        repeat(20) { v.step(w, grid, fx, 40f, 1f / 60f) }
        assertEquals(0f, v.oldGunFade, 0f)
        assertEquals(Pose.PISTOL_READY, v.pose)
    }

    @Test fun aBodyIsFoundOnceAndOnlyThenBleeds() {
        val map = Brackwater.build()
        val a = Actor(3, "Stas", Faction.SCAV, 39.5f, 20.5f).also { it.alive = false; it.aim = 0f }
        val me = Actor(0, "You", Faction.PLAYER, 80f, 80f)
        val w = World(map, Random(1)).also { it.player = me; it.addActor(me); it.addActor(a) }
        val grid = RayGrid(map); val fx = Effects(grid); val v = ActorView(a)
        fun pools(): Int { var n = 0; fx.marks.each { if (fx.marks.data[it] == Effects.MARK_POOL) n++ }; return n }
        repeat(120) { v.step(w, grid, fx, 40f, 1f / 60f) }
        assertFalse(v.foundDead); assertEquals("blood on an empty floor is what gave the body away", 0, pools())
        me.x = 37.5f; me.y = 20.5f
        repeat(30) { v.step(w, grid, fx, 40f, 1f / 60f) }
        assertTrue(v.foundDead); assertEquals(1, pools())
        me.x = 80f; me.y = 80f
        repeat(120) { v.step(w, grid, fx, 40f, 1f / 60f) }
        assertTrue("once found, a body stays found", v.foundDead); assertEquals(1, pools())
    }

    @Test fun aPelletVolleyIsOneNearMissAndWaterTakesNoBlood() {
        val g = Gate(4, 0.1f)
        assertTrue(g.allow(7, 0f)); assertFalse(g.allow(7, 0.05f)); assertTrue(g.allow(8, 0.05f)); assertTrue(g.allow(7, 0.11f))
        repeat(10) { assertTrue(g.allow(100 + it, 1f)) }
        val map = Brackwater.build()
        val water = (0 until map.w * map.h).first { map.surfaceAt(it % map.w + 0.5f, it / map.w + 0.5f) == com.blarkov.game.core.Surface.SHALLOW_WATER }
        val fx = Effects(RayGrid(map), map::surfaceAt)
        fx.pool((water % map.w) + 0.5f, (water / map.w) + 0.5f)
        var marks = 0; fx.marks.each { marks++ }
        assertEquals(0, marks)
        val dry = (0 until map.w * map.h).first { map.surfaceAt(it % map.w + 0.5f, it / map.w + 0.5f) != com.blarkov.game.core.Surface.SHALLOW_WATER }
        fx.pool((dry % map.w) + 0.5f, (dry / map.w) + 0.5f)
        fx.marks.each { marks++ }
        assertEquals("on dry ground the pool is laid", 1, marks)
    }

    @Test fun flashesAreShapedByTheGun() {
        assertTrue(FlashLook.of(com.blarkov.game.core.Caliber.C9).length < FlashLook.of(com.blarkov.game.core.Caliber.C556).length)
        assertTrue(FlashLook.of(com.blarkov.game.core.Caliber.C12).width > FlashLook.of(com.blarkov.game.core.Caliber.C556).width)
        assertTrue(FlashLook.of(com.blarkov.game.core.Caliber.C762R).length > FlashLook.of(com.blarkov.game.core.Caliber.C12).length)
        assertEquals(1f, FlashLook.of(null).length, 0f)
    }

    @Test fun aBodyIsPushedOutFromUnderTheEaves() {
        val none = pushFromRect(5f, 5f, 0f, 0f, 10f, 10f, 0.8f)
        assertEquals("inside stays inside", 0f, none[0] + none[1], 0f)
        val out = pushFromRect(10.3f, 5f, 0f, 0f, 10f, 10f, 0.8f)
        assertEquals(0.5f, out[0], 1e-4f); assertEquals(0f, out[1], 1e-4f)
        val far = pushFromRect(12f, 5f, 0f, 0f, 10f, 10f, 0.8f)
        assertEquals("clear already", 0f, far[0], 0f)
    }

    @Test fun aRoofLiftsOnlyForSomeoneWellInsideIt() {
        assertTrue(RaidScene.deepInside(10f, 10f, 5f, 5f, 15f, 15f))
        assertFalse("the strip at the eaves is covered-people's", RaidScene.deepInside(4.8f, 10f, 5f, 5f, 15f, 15f))
        assertFalse("in the wall line he is not yet inside", RaidScene.deepInside(5.1f, 10f, 5f, 5f, 15f, 15f))
        assertTrue("a man in a doorway is in the building", RaidScene.deepInside(5.4f, 10f, 5f, 5f, 15f, 15f))
        assertFalse(RaidScene.deepInside(20f, 10f, 5f, 5f, 15f, 15f))
    }

    @Test fun backwardsStartsLateAndEndsEarly() {
        val enter = 1.9f; val leave = 1.45f
        assertFalse("1.7 rad off the aim is still a strafe", stillBackwards(false, 1.7f, 0f, enter, leave))
        assertTrue(stillBackwards(false, 2.0f, 0f, enter, leave))
        assertTrue("once backwards he stays so down to the leave angle", stillBackwards(true, 1.7f, 0f, enter, leave))
        assertFalse(stillBackwards(true, 1.4f, 0f, enter, leave))
        // The sweep that used to swap the feet every few frames: wobbling about the old single limit changes nothing now.
        var back = false; var swaps = 0
        for (m in floatArrayOf(1.85f, 1.95f, 1.85f, 1.95f, 1.8f, 1.92f)) { val now = stillBackwards(back, m, 0f, enter, leave); if (now != back) swaps++; back = now }
        assertEquals(1, swaps)
    }

    @Test fun aHitShowsOnAManWhoseGunIsUpOnlyForTheFirstMoments() {
        val i = PoseInput()
        i.raised = 1f; i.flinching = true
        assertEquals("a gun that is up stays up", Pose.AIM, Pose.choose(i))
        i.freshHit = true
        assertEquals(Pose.HIT, Pose.choose(i))
        i.pistol = true; assertEquals(Pose.PISTOL_HIT, Pose.choose(i))
        i.freshHit = false; assertEquals(Pose.PISTOL_AIM, Pose.choose(i))
    }

    @Test fun theGunComesUpWithTheAimStick() {
        assertEquals(1f, raisedTarget(false, 1f, false), 0f)
        assertEquals(0f, raisedTarget(false, 0f, false), 0f)
        assertEquals("healing lowers it", 0f, raisedTarget(true, 1f, true), 0f)
    }
}
