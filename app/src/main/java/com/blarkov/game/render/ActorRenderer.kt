package com.blarkov.game.render

import com.blarkov.game.core.Actor
import com.blarkov.game.core.DeathFall
import com.blarkov.game.core.Slot
import kotlin.math.cos
import kotlin.math.sin

/** Where things attach, read from the arms picture: x and y in tiles from the middle of the person, then a turn in degrees. */
private class Anchors {
    val chest = FloatArray(3)
    val head = FloatArray(3)
    val grip = FloatArray(3)
    val mag = FloatArray(3)
    var hasGrip = false
    var hasMag = false

    fun read(s: Sprite, alt: Sprite?) {
        fill(chest, s.anchor("chest") ?: alt?.anchor("chest"), 0f, 0f)
        fill(head, s.anchor("head") ?: alt?.anchor("head"), 0.035f, 0.045f)
        val g = s.anchor("grip") ?: alt?.anchor("grip")
        hasGrip = g != null
        fill(grip, g, 0.2f, 0.1f)
        val m = s.anchor("mag")
        hasMag = m != null
        fill(mag, m, 0f, 0f)
    }

    fun mix(a: Anchors, b: Anchors, t: Float) {
        for (i in 0..2) {
            chest[i] = lerp(a.chest[i], b.chest[i], t); head[i] = lerp(a.head[i], b.head[i], t)
            grip[i] = lerp(if (a.hasGrip) a.grip[i] else b.grip[i], if (b.hasGrip) b.grip[i] else a.grip[i], t)
            mag[i] = lerp(if (a.hasMag) a.mag[i] else b.mag[i], if (b.hasMag) b.mag[i] else a.mag[i], t)
        }
        hasGrip = a.hasGrip || b.hasGrip; hasMag = if (t > 0.5f) b.hasMag else a.hasMag
    }

    private fun fill(out: FloatArray, src: FloatArray?, dx: Float, dy: Float) {
        out[0] = src?.get(0) ?: dx; out[1] = src?.get(1) ?: dy; out[2] = if (src != null && src.size > 2) src[2] else 0f
    }
}

/**
 * Puts a person together from atlas layers, all facing east in the art and turned here: legs by movement, then torso,
 * vest, rig and pack, arms, the gun with its magazine, hands, head and helmet. Pose changes are crossfaded; recoil, sway,
 * weight, wall and hit reactions are procedural. Layer order and anchors: art/characters/people.py.
 */
class ActorRenderer(private val atlas: Atlas) {
    private val wardrobes = HashMap<String, Wardrobe>()
    private val cur = Anchors()
    private val old = Anchors()
    private val mix = Anchors()
    private val slung = FloatArray(3)
    private val spans = HashMap<Anim, IntArray>()
    /** The size of the person being drawn: life size times [PERSON_SCALE] times what the look asks for. */
    private var ps = PERSON_SCALE

    private fun wardrobe(a: Actor): Wardrobe { val look = Outfits.lookOf(a); return wardrobes[look] ?: Wardrobe(atlas, look).also { wardrobes[look] = it } }
    private val guns = HashMap<String, Array<Sprite?>>()

    /** Weapon, its empty-magazine-well picture, and its magazine, found once and quietly. */
    private fun gun(id: String): Array<Sprite?> = guns.getOrPut(id) { arrayOf(atlas.find("wpn/$id"), atlas.find("wpn/${id}_empty"), atlas.find("mag/$id")) }

    /** Lies in the order of the fall: legs, torso, vest, rig, pack, arms, `over` (the Lockkeeper's cape, the player's painted bar, a rival's yoke), head, helmet; on the back the pack is under everything, face down it is on top. */
    fun drawBody(v: ActorView, b: SpriteBatch) {
        val a = v.actor
        val wd = wardrobe(a)
        ps = PERSON_SCALE * wd.size * lerp(1f, BODY_SCALE, (v.deadFor * 2f).coerceIn(0f, 1f))
        val fall = (a.deathFall ?: DeathFall.SIDE).ordinal
        val slide = (v.deadFor * 3f).coerceIn(0f, 1f)
        // The bullet's push is still in the springs; a little more slide goes along its path.
        val x = v.x + v.fallX * slide + v.hitX.pos + cos(a.deathAngle) * HIT_SLIDE * slide
        val y = v.y + v.fallY * slide + v.hitY.pos + sin(a.deathAngle) * HIT_SLIDE * slide
        val c = cos(v.body); val s = sin(v.body)
        // The feet are where he was walking; they turn to the body over the first moments of the fall.
        val lt = lerpAngle(v.legsAngle, v.body, (v.deadFor / LEGS_TURN_SEC).coerceIn(0f, 1f))
        val lc = cos(lt); val ls = sin(lt)
        val h = lerp(1.4f, 0.3f, (v.deadFor * 2f).coerceIn(0f, 1f))
        val arms = wd.deathArms[fall]; val legs = wd.deathLegs[fall]
        if (!wd.layeredDeath || arms == null || legs == null) {
            val an = wd.bodies[fall]
            b.draw(an.at((v.deadFor * DEATH_FPS / DEATH_FRAMES).coerceIn(0f, 0.999f)), x, y, c, s, ps, h)
            return
        }
        val t = (v.deadFor * DEATH_FPS / DEATH_FRAMES).coerceIn(0f, 0.999f)
        val arm = arms.at(t)
        val k = (t * ViewSet.STAGES).toInt().coerceIn(0, ViewSet.STAGES - 1)
        cur.read(arm, null)
        b.draw(legs.at(t), x, y, lc, ls, ps, h)
        val onBack = fall == DeathFall.BACK.ordinal; val onFront = fall == DeathFall.FRONT.ordinal
        fun worn(slot: Slot) { val it = a.equipment[slot] ?: return; layer(b, wd.gear(it.def.id).falls[fall][k], x, y, c, s, cur.chest, h + 0.02f) }
        if (onBack) worn(Slot.BACKPACK)
        layer(b, wd.torso.falls[fall][k], x, y, c, s, cur.chest, h)
        for (slot in WORN) if (slot != Slot.BACKPACK || !(onBack || onFront)) worn(slot)
        if (onFront) worn(Slot.BACKPACK)
        b.draw(arm, x, y, c, s, ps, h + 0.03f)
        // The gun he was holding stays in his hand where the art puts it.
        if (cur.hasGrip) a.weapon?.let { layer(b, gun(it.def.id)[0], x, y, c, s, cur.grip, h + 0.04f) }
        layer(b, wd.over.falls[fall][k], x, y, c, s, cur.chest, h + 0.05f)
        val hat = a.equipment[Slot.HELMET]
        val head = (if (hat != null) wd.bare.falls[fall][k] else null) ?: wd.head.falls[fall][k]
        layer(b, head, x, y, c, s, cur.head, h + 0.1f)
        if (hat != null) layer(b, wd.gear(hat.def.id).falls[fall][k], x, y, c, s, cur.head, h + 0.12f)
    }

    /** A rigid piece at an anchor of the body, turned with the body and by the anchor's own angle. */
    private fun layer(b: SpriteBatch, s: Sprite?, x: Float, y: Float, c: Float, sn: Float, at: FloatArray, h: Float, opacity: Float = 1f, extra: Float = 0f) {
        if (s == null) return
        val ax = at[0] * ps; val ay = at[1] * ps
        val turn = at[2] * DEG + extra
        val keep = b.opacity
        b.opacity = keep * opacity
        b.draw(s, x + ax * c - ay * sn, y + ax * sn + ay * c, c * cos(turn) - sn * sin(turn), sn * cos(turn) + c * sin(turn), ps, h)
        b.opacity = keep
    }

    /** Both ends of a crossfade between two standing views: the upright one, and the bent one drawn over it as [lean] rises. */
    private fun views(b: SpriteBatch, set: ViewSet, x: Float, y: Float, c: Float, s: Float, at: FloatArray, h: Float, lean: Float, turn: Float = 0f) {
        layer(b, set.up, x, y, c, s, at, h, extra = turn)
        if (lean > 0.02f && set.lean !== set.up) layer(b, set.lean, x, y, c, s, at, h, lean, turn)
    }

    /** 0 upright, 1 bent over: only while breathless, healing or looting, with a crossfade as the pose changes. */
    private fun leanView(v: ActorView): Float {
        val now = if (Pose.leans(v.pose)) 1f else 0f
        if (v.poseFade.done) return now
        return lerp(if (Pose.leans(v.prevPose)) 1f else 0f, now, v.poseFade.eased)
    }

    /** True when the frame is between the first and the last of its animation that show the magazine leaving or entering the gun. */
    private fun magOut(an: Anim?, frame: Sprite?): Boolean {
        if (an == null || frame == null) return false
        val span = spans.getOrPut(an) {
            val has = an.frames.indices.filter { an.frames[it].anchor("mag") != null }
            if (has.isEmpty()) intArrayOf(1, 0) else intArrayOf(has.first(), has.last())
        }
        val i = an.frames.indexOf(frame)
        return i >= span[0] && i <= span[1]
    }

    fun draw(v: ActorView, b: SpriteBatch) {
        val a = v.actor
        val wd = wardrobe(a)
        ps = PERSON_SCALE * wd.size * (1f + v.rise.pos)
        val cur = wd.pose(v.pose) ?: return
        val fading = !v.poseFade.done
        val before = if (fading) wd.pose(v.prevPose) else null
        val down = if (a.crouch) CROUCH_HEIGHT else 1f
        val keep = b.opacity

        // Legs follow the movement, not the aim; a change of gait is crossfaded at the same stride.
        if (!v.legsFade.done) b.draw(wd.legs.of(v.prevLegs).at(v.stride), v.x, v.y, cos(v.legsAngle + v.legsOffset), sin(v.legsAngle + v.legsOffset), ps, 0.7f * down)
        b.opacity = keep * (if (v.legsFade.done) 1f else v.legsFade.eased)
        b.draw(wd.legs.of(v.legs).at(v.stride), v.x, v.y, cos(v.legsAngle), sin(v.legsAngle), ps, 0.7f * down)
        b.opacity = keep

        val armsNow = frame(cur.arms, v.pose, v.poseTime, v.progress, v)
        val armsThen = if (before != null) frame(before.arms, v.prevPose, v.prevPoseTime, v.prevProgress, v) else null
        read(this.cur, armsNow, cur.torso, v)
        if (armsThen != null && before != null) read(old, armsThen, before.torso, v)
        val t = v.poseFade.eased
        val anchors = if (armsThen != null) mix.also { it.mix(old, this.cur, t) } else this.cur

        // Where the body is: a lean and bob into the walk, the push of a hit, the dip of a heavy step, the shove of recoil.
        val heavy = 1f + 1.6f * v.load
        val bob = sin(v.stride * 4f * PI_F) * 0.012f * heavy * v.moving
        // Someone who has just seen you goes stiff: no swing in the shoulders, no breath.
        val still = 1f - v.notice.mark
        val swayAmp = (0.035f + 0.02f * v.load) * v.moving * still
        val sway = sin(v.stride * 2f * PI_F) * swayAmp
        // Breathing is slow when rested and quick and deep when spent; a heavy pack steadies it a little and swings it wider.
        val breathRate = lerp(1.9f, 4.2f, v.tired) * (1f - 0.18f * v.load)
        val breath = sin(v.time * breathRate) * (0.012f + 0.016f * v.tired + 0.006f * v.load) * still
        val a0 = v.body + sway * (1f - 0.6f * v.raised) + breath + v.twist.pos * 0.35f - v.blade
        val lead = v.lean * LEAN_FORWARD
        val bent = leanView(v)
        val back = v.kick.pos * 0.5f - v.blocked * 0.10f + lead + v.dip.pos * 0.05f
        val c0 = cos(a0); val s0 = sin(a0)
        val x = v.x + cos(a.moveAngle) * 0.05f * v.moving + v.hitX.pos + c0 * (back + bob)
        val y = v.y + sin(a.moveAngle) * 0.05f * v.moving + v.hitY.pos + s0 * (back + bob)
        val h = TORSO_HEIGHT * down
        val squash = 1f - v.dip.pos * 0.04f

        // Torso: rigid in the newer art, a frame of the pose in the older.
        if (wd.rigid) {
            views(b, wd.torso, x, y, c0, s0, anchors.chest, h, bent)
            for (slot in BACK_TO_FRONT) { val it = a.equipment[slot] ?: continue; views(b, wd.gear(it.def.id), x, y, c0, s0, anchors.chest, h + 0.01f * (slot.ordinal), bent) }
        } else {
            crossfade(b, cur.torso, before?.torso, v, t, x, y, c0, s0, h, squash)
            for (slot in BACK_TO_FRONT) { val it = a.equipment[slot] ?: continue; layer(b, wd.gear(it.def.id).up, x, y, c0, s0, anchors.chest, h + 0.01f * (slot.ordinal)) }
        }
        val g = gun(a.weapon?.def?.id ?: "")
        val spec = a.weapon?.def?.weapon
        // The hands hold the gun, or are busy with something else and a long gun hangs on the back; a pistol is then holstered and not drawn.
        val holding = if (Pose.handsFree(v.pose)) 0f else 1f
        val was = if (fading) (if (Pose.handsFree(v.prevPose)) 0f else 1f) else holding
        val show = lerp(was, holding, t)
        // A long gun that is not in the hands hangs on the back: the one in use while the hands are busy, and the other one when a pistol is out.
        val long = a.equipment[Slot.PRIMARY]?.takeIf { it.def.weapon != null && it.def.w > PISTOL_CELLS }
        val hung = if (long == null) null else gun(long.def.id)[0]
        val hangs = if (long === a.weapon) 1f - show else 1f
        if (hung != null && hangs > 0.01f) {
            val turn = anchors.chest[2] * DEG
            slung[0] = anchors.chest[0] + SLUNG_X * cos(turn) - SLUNG_Y * sin(turn)
            slung[1] = anchors.chest[1] + SLUNG_X * sin(turn) + SLUNG_Y * cos(turn)
            slung[2] = anchors.chest[2] + SLUNG_TURN
            layer(b, hung, x, y, c0, s0, slung, h + 0.015f, hangs)
        }
        crossfade(b, cur.arms, before?.arms, v, t, x, y, c0, s0, h, squash, anchors)
        views(b, wd.over, x, y, c0, s0, anchors.chest, h + 0.05f, bent)

        if (spec != null && g[0] != null && anchors.hasGrip) {
            // Close to a wall the gun comes back and swings aside. Recoil moves it further than the arms; a pump gun racks.
            val rack = if (v.pumpClock >= 0f) -PUMP_BACK * sin(PI_F * ((v.pumpClock - PUMP_AT) / PUMP_LEN).coerceIn(0f, 1f)) else 0f
            val bareHands = (v.raised < 0.5f)
            val ga = a0 + anchors.grip[2] * DEG + v.blocked * BLOCKED_TURN + v.twist.pos * 0.5f + (if (bareHands) sin(v.time * (1.3f - 0.4f * v.load)) * (0.015f + 0.01f * v.load) else 0f)
            val gc = cos(ga); val gs = sin(ga)
            val gx = (anchors.grip[0] + v.kick.pos * 0.8f - v.blocked * 0.12f + rack) * ps; val gy = anchors.grip[1] * ps
            val wx = x + gx * c0 - gy * s0; val wy = y + gx * s0 + gy * c0
            val out = if (armsThen != null && t < 0.5f) magOut(before?.arms, armsThen) else magOut(cur.arms, armsNow)
            val emptied = out && g[1] != null
            if (show > 0.01f) { b.opacity = keep * show; b.draw(if (emptied) g[1]!! else g[0]!!, wx, wy, gc, gs, ps, h); b.opacity = keep }
            // Changing guns: the one put away lets go over the first half of the raise.
            val put = v.oldGun?.let { gun(it)[0] }
            if (put != null && v.oldGunFade > 0f) { b.opacity = keep * v.oldGunFade; b.draw(put, wx, wy, gc, gs, ps, h - 0.005f); b.opacity = keep }
            val m = g[0]!!.anchor("muzzle") ?: DEFAULT_MUZZLE; val e = g[0]!!.anchor("eject") ?: DEFAULT_GRIP
            v.muzzleX = wx + (m[0] * gc - m[1] * gs) * ps; v.muzzleY = wy + (m[0] * gs + m[1] * gc) * ps
            v.ejectX = wx + (e[0] * gc - e[1] * gs) * ps; v.ejectY = wy + (e[0] * gs + e[1] * gc) * ps
            v.muzzleDist = hypotF(v.muzzleX - v.x, v.muzzleY - v.y)
            // The spare magazine is in the left hand from the moment it leaves the gun.
            if (emptied && anchors.hasMag && g[2] != null) layer(b, g[2], x, y, c0, s0, anchors.mag, h + 0.04f)
        }
        crossfade(b, cur.hands, before?.hands, v, t, x, y, c0, s0, h + 0.05f, squash, anchors, swapHands = true)

        // Head: tilted into the aim in the rigid art; the older art draws it with each pose.
        val hat = a.equipment[Slot.HELMET]
        // Under a helmet the look's own head (a cap, a hood) is not worn: the bare head is.
        if (wd.rigid) views(b, if (hat != null && wd.bare.up != null) wd.bare else wd.head, x, y, c0, s0, anchors.head, h + 0.2f, bent, v.look + v.blade)
        else crossfade(b, cur.head, before?.head, v, t, x, y, c0, s0, h + 0.2f, squash)
        if (hat != null) {
            val set = wd.gear(hat.def.id)
            if (wd.rigid) views(b, set, x, y, c0, s0, anchors.head, h + 0.22f, bent, v.look + v.blade) else layer(b, set.up, x, y, c0, s0, anchors.head, h + 0.22f)
        }
        lantern(v, wd, anchors, x, y, a0)
        b.opacity = keep
    }

    /** Where the Lockkeeper's lantern hangs now, for the light the world renderer puts there. */
    private fun lantern(v: ActorView, wd: Wardrobe, at: Anchors, x: Float, y: Float, aim: Float) {
        val lamp = wd.lamp ?: return
        val body = aim + at.chest[2] * DEG
        val px = x + (at.chest[0] * cos(aim) - at.chest[1] * sin(aim)) * ps
        val py = y + (at.chest[0] * sin(aim) + at.chest[1] * cos(aim)) * ps
        v.lampX = px + (lamp[0] * cos(body) - lamp[1] * sin(body)) * ps
        v.lampY = py + (lamp[0] * sin(body) + lamp[1] * cos(body)) * ps
    }

    /**
     * The arms (or hands) of the pose being left, then those of the pose entered over them, so nothing pops. [mixed] is where the gun is held now: each picture is moved by the difference between that grip and its own, so arms and hands stay on the gun while the poses blend.
     * [swap] draws one pose and then the other, both whole: a hand is not blended, or a loose white hand floats beside the barrel.
     */
    private fun crossfade(b: SpriteBatch, now: Anim?, then: Anim?, v: ActorView, t: Float, x: Float, y: Float, c: Float, s: Float, h: Float, squash: Float, mixed: Anchors? = null, swapHands: Boolean = false) {
        val keep = b.opacity
        val blending = then != null && t < 1f
        // Two pictures moved to one grip but far apart in their own show their shoulder pads twice: past that they are swapped, like hands.
        val swap = swapHands || (blending && mixed != null && gripsApart(old, cur) > SWAP_GRIPS_APART)
        val thenFirst = blending && (!swap || t < 0.5f)
        if (thenFirst) {
            val dx = shift(mixed, old, c, s, 0); val dy = shift(mixed, old, c, s, 1)
            b.draw(frame(then!!, v.prevPose, v.prevPoseTime, v.prevProgress, v), x + dx, y + dy, c, s, ps * squash, h)
        }
        if (now != null && !(swap && blending && t < 0.5f)) {
            b.opacity = keep * (if (blending && !swap) t else 1f)
            val dx = shift(mixed, if (blending) this.cur else null, c, s, 0); val dy = shift(mixed, if (blending) this.cur else null, c, s, 1)
            b.draw(frame(now, v.pose, v.poseTime, v.progress, v), x + dx, y + dy, c, s, ps * squash, h)
            b.opacity = keep
        }
    }

    private fun gripsApart(a: Anchors, b: Anchors): Float =
        if (!a.hasGrip || !b.hasGrip) 0f else hypotF(a.grip[0] - b.grip[0], a.grip[1] - b.grip[1])

    /** One component of the world offset that puts a picture whose own grip is [own] onto the grip [mixed]; none when either has no grip. */
    private fun shift(mixed: Anchors?, own: Anchors?, c: Float, s: Float, axis: Int): Float {
        if (mixed == null || own == null || !mixed.hasGrip || !own.hasGrip) return 0f
        val gx = (mixed.grip[0] - own.grip[0]) * ps; val gy = (mixed.grip[1] - own.grip[1]) * ps
        return if (axis == 0) gx * c - gy * s else gx * s + gy * c
    }

    /** The picture of an animation at this moment: by progress for reloads and reactions, else by its own clock, breathing slower when rested. */
    private fun frame(an: Anim, pose: String, time: Float, progress: Float, v: ActorView): Sprite {
        if (Pose.followsProgress(pose)) return an.at(progress)
        val rate = if (Pose.breathes(pose)) lerp(BREATH_LOOPS, BREATH_LOOPS_TIRED, v.tired) else 1f
        return an.atTime(time * rate)
    }

    private fun read(into: Anchors, arms: Sprite, torso: Anim?, v: ActorView) = into.read(arms, torso?.frames?.get(0))

    private companion object {
        val WORN = arrayOf(Slot.BACKPACK, Slot.ARMOR, Slot.RIG)
        val BACK_TO_FRONT = WORN
        const val DEG = 0.017453292f
        /** Tiles between the grips of two poses beyond which their arms are not blended. */
        const val SWAP_GRIPS_APART = 0.12f
        const val CROUCH_HEIGHT = 0.62f
        const val TORSO_HEIGHT = 1.4f
        const val DEATH_FPS = 30f
        const val DEATH_FRAMES = 18f
        /** A body lies about 2.5 tiles long beside a standing man 1.1 wide: drawn a little smaller it stops looking giant. */
        const val BODY_SCALE = 0.86f
        const val HIT_SLIDE = 0.25f
        const val LEGS_TURN_SEC = 0.15f
        const val BREATH_LOOPS = 0.35f
        const val BREATH_LOOPS_TIRED = 0.9f
        const val BLOCKED_TURN = 0.55f
        const val LEAN_FORWARD = 0.07f
        /** A long gun that is not in hand hangs here, from the chest anchor: x and y in tiles and a turn in degrees (art/characters/sheet.py SLUNG). */
        const val SLUNG_X = -0.12f
        const val SLUNG_Y = -0.13f
        const val SLUNG_TURN = 104f
        const val PISTOL_CELLS = 2
        const val PUMP_AT = 0.2f
        const val PUMP_LEN = 0.4f
        const val PUMP_BACK = 0.07f
        val DEFAULT_GRIP = floatArrayOf(0.2f, 0.1f)
        val DEFAULT_MUZZLE = floatArrayOf(0.4f, 0f)
    }
}
