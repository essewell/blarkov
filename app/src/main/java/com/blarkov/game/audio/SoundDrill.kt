package com.blarkov.game.audio

import com.blarkov.game.core.Actor
import com.blarkov.game.core.Catalog
import com.blarkov.game.core.BarkKind
import com.blarkov.game.core.Caliber
import com.blarkov.game.core.ContainerKind
import com.blarkov.game.core.DeathFall
import com.blarkov.game.core.DoorAction
import com.blarkov.game.core.Faction
import com.blarkov.game.core.Fx
import com.blarkov.game.core.Gait
import com.blarkov.game.core.Load
import com.blarkov.game.core.Part
import com.blarkov.game.core.RaidStatus
import com.blarkov.game.core.ReloadStep
import com.blarkov.game.core.Surface
import com.blarkov.game.core.World

/**
 * Debug only (`--es sounddrill all` on a debug launch, see docs/SOUND_ENGINE.md): a scripted run of every sound event of a
 * raid, injected where the simulation would have put it, so the trace in logcat can show that each one reaches a cue at the
 * right place. It never touches the world except to lower the player's health and stamina for a while (run it with `--ez god true`).
 */
class SoundDrill private constructor(private val steps: List<Step>) {
    class Step(val at: Float, val label: String, val run: (Ctx) -> Unit)

    /** What a step can use. The player is stood where the step says, so distance, walls and rooms are the real ones. */
    class Ctx(val audio: RaidAudio, val w: World, val drill: SoundDrill) {
        val x get() = w.player.x
        val y get() = w.player.y
        val me get() = w.player.id
        fun fx(f: Fx) = audio.inject(w, f)
        fun moveTo(px: Float, py: Float, indoors: Boolean) { w.player.x = px; w.player.y = py; audio.listenAt(w, indoors) }
        fun place(id: Int, px: Float, py: Float) { audio.drillActors[id]?.let { it.x = px; it.y = py } }
        fun body(health: Float, stamina: Float, sinceSprint: Float) = drill.pin(w.player, health, stamina, sinceSprint)
    }

    private var t = 0f
    private var next = 0
    private var armed = false
    private var done = false
    private var saved: FloatArray? = null
    private var savedStamina = 0f
    private var pinned: ((Actor) -> Unit)? = null

    internal fun pin(p: Actor, health: Float, stamina: Float, sinceSprint: Float) {
        if (saved == null) { saved = p.health.hp.copyOf(); savedStamina = p.stamina }
        pinned = { a ->
            for (i in a.health.hp.indices) a.health.hp[i] = a.health.max[i] * health
            a.stamina = a.staminaMax * stamina; a.breathless = stamina < 0.2f; a.sinceSprint = sinceSprint
        }
    }

    fun step(audio: RaidAudio, w: World, dt: Float) {
        if (!armed) { armed = true; for (a in actors()) audio.drillActors[a.id] = a }
        if (!audio.soundReady()) return
        t += dt
        while (next < steps.size && steps[next].at <= t) {
            val s = steps[next++]
            audio.mark(s.label)
            s.run(Ctx(audio, w, this))
        }
        pinned?.invoke(w.player)
        if (next == steps.size && !done) {
            done = true; pinned = null
            saved?.let { s -> for (i in s.indices) w.player.health.hp[i] = s[i]; w.player.stamina = savedStamina; w.player.breathless = false }
            audio.mark("end")
        }
    }

    companion object {
        const val WEATHER_STEP_SEC = 14f
        const val WADER_A = 9003; const val WADER_B = 9001; const val WADER = WADER_B; const val WADER_C = 9002; const val RUNNER = 9004; const val RUNNER_B = 9005; const val KEEPER = 9006
        private fun actors() = listOf(
            Actor(WADER_A, "wader a", Faction.SCAV, 0f, 0f), Actor(WADER_B, "wader b", Faction.SCAV, 0f, 0f), Actor(WADER_C, "wader c", Faction.SCAV, 0f, 0f),
            Actor(RUNNER, "runner a", Faction.PMC, 0f, 0f), Actor(RUNNER_B, "runner b", Faction.PMC, 0f, 0f), Actor(KEEPER, "keeper", Faction.KEEPER, 0f, 0f),
        )

        private val GUNS = listOf("w_p9", "w_kord", "w_rook", "w_vk74", "w_kestrel", "w_boar", "w_strelok")
        private val CALIBERS = listOf(Caliber.C9, Caliber.C9, Caliber.C12, Caliber.C545, Caliber.C556, Caliber.C762, Caliber.C762R)

        // Brackwater: open road by the Toll Arch, the Chandlery's two rooms, the Cold Store (steel doors) and the Pump House.
        private const val OUT_X = 4.5f; private const val OUT_Y = 14.5f
        private const val ROOM_X = 20.5f; private const val ROOM_Y = 6.5f
        private const val NEXT_ROOM_X = 27.5f
        private const val COLD_X = 90.5f; private const val COLD_Y = 31.5f
        private const val PUMP_X = 92.5f; private const val PUMP_Y = 59.5f
        private const val CORNER_X = 3.5f; private const val CORNER_Y = 3.5f

        /** Where each kind of ground a case can land on is, on Brackwater: road, steel container, floorboards, gravel, mud. */
        private val GROUNDS = listOf("concrete" to (4.5f to 14.5f), "metal" to (9.5f to 12.5f), "timber" to (8.5f to 23.5f), "gravel" to (14.5f to 13.5f), "mud" to (10.5f to 3.5f))

        val GROUPS = listOf("guns", "hits", "people", "world", "player")

        fun byName(name: String): SoundDrill? = when {
            name == "all" -> SoundDrill(build(GROUPS))
            name in GROUPS -> SoundDrill(build(listOf(name)))
            name == "weather" -> SoundDrill(build(listOf(name)))
            else -> null
        }

        private fun build(groups: List<String>): List<Step> {
            val s = ArrayList<Step>()
            var t = 6f
            fun at(label: String, gap: Float = 1.0f, run: Ctx.() -> Unit) { s += Step(t, label) { it.run() }; t += gap }
            fun out(c: Ctx) = c.moveTo(OUT_X, OUT_Y, false)
            fun shot(c: Ctx, gun: Int, byPlayer: Boolean, sx: Float, sy: Float, indoors: Boolean = false) =
                c.fx(Fx.Shot(sx, sy, 0f, byPlayer, 1f, GUNS[gun], if (byPlayer) c.me else WADER, indoors))

            if ("guns" in groups) {
                for ((i, g) in GUNS.withIndex()) at("shot.own.$g", 1.2f) { out(this); shot(this, i, true, x, y) }
                for ((i, g) in GUNS.withIndex()) at("shot.enemy.d12.$g", 1.2f) { out(this); shot(this, i, false, x + 12f, y) }
                for ((i, g) in GUNS.withIndex()) at("shot.enemy.d45.$g", 1.2f) { out(this); shot(this, i, false, x + 45f, y) }
                for ((i, g) in GUNS.withIndex()) at("shot.enemy.d122.$g", 1.5f) { moveTo(CORNER_X, CORNER_Y, false); shot(this, i, false, 105.5f, 72.5f) }
                for ((i, g) in GUNS.withIndex()) at("shot.own.indoors.$g", 1.2f) { moveTo(ROOM_X, ROOM_Y, true); shot(this, i, true, x, y, indoors = true) }
                for ((i, g) in GUNS.withIndex()) at("shot.enemy.indoors.nextroom.$g", 1.2f) { moveTo(ROOM_X, ROOM_Y, true); shot(this, i, false, NEXT_ROOM_X, ROOM_Y, indoors = true) }
                for ((i, g) in GUNS.withIndex()) at("shot.enemy.outside.heard.inside.$g", 1.2f) { moveTo(ROOM_X, ROOM_Y, true); shot(this, i, false, ROOM_X, 14.5f) }
                for ((i, g) in GUNS.withIndex()) at("shot.enemy.inside.heard.outside.$g", 1.2f) { moveTo(ROOM_X, 14.5f, false); shot(this, i, false, ROOM_X, ROOM_Y, indoors = true) }
                at("shot.enemy.d3.w_vk74", 1.5f) { out(this); shot(this, 3, false, x + 3f, y) }
                for (g in GUNS) at("dry.$g", 0.8f) { out(this); audio.injectNamed("DryFire($g)") { audio.dryFireOf(g) } }
                for (g in GUNS) at("select.$g", 0.8f) { out(this); fx(Fx.WeaponSwap(me, "", g)) }
                for ((i, g) in GUNS.withIndex()) {
                    val beats = if (g == "w_rook") listOf(ReloadStep.SHELL_IN, ReloadStep.SHELL_IN, ReloadStep.PUMP) else listOf(ReloadStep.MAG_OUT, ReloadStep.MAG_IN, ReloadStep.CHARGE)
                    for (st in beats) at("reload.player.$g.${st.name}", 0.6f) { out(this); fx(Fx.ReloadBeat(me, g, st, x, y, false)) }
                }
                for (st in listOf(ReloadStep.MAG_OUT, ReloadStep.MAG_IN, ReloadStep.CHARGE)) at("reload.enemy.d8.w_vk74.${st.name}", 0.6f) { out(this); fx(Fx.ReloadBeat(WADER, "w_vk74", st, x + 8f, y, false)) }
                // the case lands on whatever is in front of the muzzle, so the player is stood on each kind of ground in turn
                for ((i, g) in GUNS.withIndex()) for ((name, spot) in GROUNDS) at("eject.${CALIBERS[i]}.$name.$g", 0.45f) {
                    moveTo(spot.first, spot.second, name == "timber"); fx(Fx.Eject(x, y, 0f, g, me, CALIBERS[i], if (g == "w_rook") 0.4f else 0f))
                }
            }

            if ("hits" in groups) {
                for (surf in Surface.values()) at("impact.${surf.id}", 0.9f) {
                    out(this); audio.ricochetChance = 1f; fx(Fx.Impact(x + 6f, y, surf, 0f, GUNS[3], WADER)); audio.ricochetChance = 0.3f
                }
                at("nearmiss.tern", 0.8f) { out(this); fx(Fx.NearMiss(x + 2f, y, 3.14f, 0.8f, WADER, GUNS[0])) }
                at("nearmiss.harrier", 0.8f) { out(this); fx(Fx.NearMiss(x + 2f, y, 3.14f, 0.8f, WADER, GUNS[3])) }
                at("nearmiss.rook", 0.8f) { out(this); fx(Fx.NearMiss(x + 2f, y, 3.14f, 0.8f, WADER, GUNS[2])) }
                at("nearmiss.far", 0.8f) { out(this); fx(Fx.NearMiss(x + 2f, y, 3.14f, 4f, WADER, GUNS[3])) }
                for (p in listOf(Part.HEAD, Part.THORAX, Part.STOMACH, Part.LARM)) at("blood.${p.name}", 0.7f) { out(this); fx(Fx.Blood(x + 9f, y, 0f, WADER, p, false)) }
                at("blood.armor", 0.7f) { out(this); fx(Fx.Blood(x + 9f, y, 0f, WADER, Part.THORAX, true)) }
                at("armor.broken", 0.9f) { out(this); fx(Fx.ArmorBroken(WADER, "a_vest_soft", com.blarkov.game.core.Slot.ARMOR)) }
                at("hitmarker.body", 0.6f) { fx(Fx.HitMarker(false, false, false)) }
                at("hitmarker.head", 0.6f) { fx(Fx.HitMarker(false, true, false)) }
                at("hitmarker.armor", 0.6f) { fx(Fx.HitMarker(false, false, true)) }
                at("hitmarker.kill", 0.9f) { fx(Fx.HitMarker(true, false, false)) }
                at("hurt.small", 1.5f) { fx(Fx.PlayerHurt(0f, 10f)) }
                at("hurt.big", 2.0f) { fx(Fx.PlayerHurt(1.5f, 45f)) }
                for (fall in DeathFall.values()) for (surf in listOf(Surface.MUD, Surface.CONCRETE, Surface.SHALLOW_WATER)) at("bodyfall.${fall.name}.${surf.id}", 1.1f) {
                    out(this); fx(Fx.BodyFall(WADER, x + 7f, y, 0f, Part.THORAX, fall, Load.MEDIUM, surf, false, Faction.SCAV))
                }
                at("bodyfall.light", 1.1f) { out(this); fx(Fx.BodyFall(WADER, x + 7f, y, 0f, Part.HEAD, DeathFall.FRONT, Load.LIGHT, Surface.GRASS, false, Faction.SCAV)) }
                at("bodyfall.keeper", 3.0f) { out(this); fx(Fx.BodyFall(KEEPER, x + 9f, y, 0f, Part.HEAD, DeathFall.BACK, Load.HEAVY, Surface.CONCRETE, false, Faction.KEEPER)) }
            }

            if ("people" in groups) {
                // the voice is the actor's id: three Wader voices, two runner voices
                for ((voice, id) in listOf("wader_a" to WADER_A, "wader_b" to WADER, "wader_c" to WADER_C, "runner_a" to RUNNER, "runner_b" to RUNNER_B))
                    for (kind in BarkKind.values()) at("bark.$voice.${kind.name}", 1.1f) { out(this); fx(Fx.Bark(id, x + 14f, y, kind)) }
                at("bark.wader.SPOTTED.d30", 1.3f) { out(this); fx(Fx.Bark(WADER, x + 30f, y, BarkKind.SPOTTED)) }
                at("bark.wader.SPOTTED.d50.outofrange", 1.3f) { out(this); fx(Fx.Bark(WADER, x + 50f, y, BarkKind.SPOTTED)) }
                for (kind in BarkKind.values()) at("bark.keeper.${kind.name}", 1.5f) { out(this); fx(Fx.Bark(KEEPER, x + 14f, y, kind)) }
                at("stamina.out.player", 1.0f) { fx(Fx.StaminaOut(me)) }
                at("stamina.out.bot", 1.5f) { out(this); place(WADER, x + 8f, y); fx(Fx.StaminaOut(WADER)) }
                at("giveup", 1.0f) { out(this); place(WADER, x + 8f, y); fx(Fx.GiveUp(WADER)) }
                for (surf in Surface.values()) for (gait in Gait.values()) at("step.player.${surf.id}.${gait.name}", 0.5f) {
                    out(this); fx(Fx.Footstep(me, x, y, surf, gait, Load.MEDIUM, false, true, true)); fx(Fx.Footstep(me, x, y, surf, gait, Load.MEDIUM, false, true, false))
                }
                for (load in Load.values()) for (gait in Gait.values()) at("step.player.${load.name}.${gait.name}", 0.55f) {
                    out(this); fx(Fx.Footstep(me, x, y, Surface.CONCRETE, gait, load, false, true, true)); fx(Fx.Footstep(me, x, y, Surface.CONCRETE, gait, load, false, true, false))
                }
                for (surf in Surface.values()) at("step.enemy.behind4.${surf.id}", 0.7f) {
                    out(this); fx(Fx.Footstep(WADER, x - 4f, y, surf, Gait.WALK, Load.MEDIUM, false, false, true)); fx(Fx.Footstep(WADER, x - 4f, y, surf, Gait.WALK, Load.MEDIUM, false, false, false))
                }
                at("step.enemy.sprint.behind3", 0.7f) { out(this); fx(Fx.Footstep(WADER, x - 3f, y, Surface.GRAVEL, Gait.SPRINT, Load.HEAVY, false, false, true)) }
                at("step.enemy.creep.d6", 0.7f) { out(this); fx(Fx.Footstep(WADER, x + 6f, y, Surface.CONCRETE, Gait.CREEP, Load.LIGHT, false, false, true)) }
                at("step.enemy.walk.d20", 0.7f) { out(this); fx(Fx.Footstep(WADER, x + 20f, y, Surface.CONCRETE, Gait.WALK, Load.LIGHT, false, false, true)) }
                at("step.enemy.walk.d40.outofrange", 0.7f) { out(this); fx(Fx.Footstep(WADER, x + 40f, y, Surface.CONCRETE, Gait.WALK, Load.LIGHT, false, false, true)) }
                at("step.enemy.insideWall.d8", 0.7f) { moveTo(ROOM_X, 14.5f, false); fx(Fx.Footstep(WADER, ROOM_X, 8.5f, Surface.CONCRETE, Gait.WALK, Load.MEDIUM, true, false, true)) }
            }

            if ("world" in groups) {
                for (a in DoorAction.values()) at("door.timber.${a.name}", 1.0f) { moveTo(ROOM_X, ROOM_Y, true); fx(Fx.DoorEvent(24, 6, a, me, true)) }
                for (a in DoorAction.values()) at("door.steel.${a.name}", 1.0f) { moveTo(COLD_X, COLD_Y, true); fx(Fx.DoorEvent(88, 30, a, me, true)) }
                at("door.timber.enemy.d12", 1.0f) { out(this); fx(Fx.DoorEvent(x.toInt() + 12, y.toInt(), DoorAction.OPEN, WADER, false)) }
                for (k in ContainerKind.values()) {
                    at("box.open.${k.name}", 0.8f) { moveTo(ROOM_X, ROOM_Y, true); fx(Fx.ContainerOpened(1, k, x + 1f, y, false)) }
                    at("search.rustle.${k.name}", 0.6f) { audio.injectNamed("SearchRustle(${k.name})") { audio.searchTick(k) } }
                    at("box.close.${k.name}", 0.8f) { fx(Fx.ContainerClosed(1, k, x + 1f, y)) }
                }
                for ((n, item) in listOf("common" to "v_cigs", "uncommon" to "v_watch", "rare" to "v_board", "key" to "k_office")) at("search.reveal.$n", 0.8f) { moveTo(ROOM_X, ROOM_Y, true); fx(Fx.SearchReveal(1, ContainerKind.CRATE, item, 0, x + 1f, y)) }
                for (item in listOf("w_vk74", "a_vest_soft", "f_canned", "m_bandage", "v_cigs", "v_lamp", "a_556", "v_sextant", "v_intel", "v_eelskins")) at("itemdropped.$item", 0.7f) { out(this); fx(Fx.ItemDropped(me, item, 1, x + 1f, y)) }
                for (item in listOf("m_bandage", "m_kit", "m_surgery")) {
                    at("heal.start.$item", 1.2f) { out(this); fx(Fx.HealStart(me, item, 3f)) }
                    at("heal.done.$item", 0.9f) { fx(Fx.HealEnd(me, item, true)) }
                }
                at("heal.cancelled.start", 0.8f) { out(this); fx(Fx.HealStart(me, "m_kit", 3f)) }
                at("heal.cancelled", 0.9f) { fx(Fx.HealEnd(me, "m_kit", false)) }
                at("heal.bot.start.d8", 1.0f) { out(this); place(WADER, x + 8f, y); fx(Fx.HealStart(WADER, "m_bandage", 3f)) }
                at("heal.bot.end.d8", 1.0f) { fx(Fx.HealEnd(WADER, "m_bandage", true)) }
                at("power.on", 6f) { moveTo(PUMP_X, PUMP_Y, true); fx(Fx.PowerOn(93.5f, 59.5f)) }
                at("sluice.open", 8f) { moveTo(PUMP_X, PUMP_Y, true); fx(Fx.SluiceOpen(93.5f, 59.5f)) }
                at("bell.d25", 8f) { out(this); fx(Fx.Bell(x + 25f, y, KEEPER)) }
                at("bell.d95", 8f) { out(this); fx(Fx.Bell(x + 95f, y, KEEPER)) }
                at("extract.started", 3f) { out(this); fx(Fx.ExtractStarted("checkpoint", "Toll Arch", 7f)) }
                at("extract.aborted", 1.5f) { fx(Fx.ExtractAborted("checkpoint")) }
                at("extract.started.again", 3f) { fx(Fx.ExtractStarted("checkpoint", "Toll Arch", 7f)) }
                at("extract.finished.SURVIVED", 6f) { fx(Fx.ExtractFinished("checkpoint", "Toll Arch", RaidStatus.SURVIVED)) }
            }

            if ("player" in groups) {
                at("body.low-health.heartbeat", 7f) { out(this); body(0.2f, 1f, 10f) }
                at("body.winded.breath", 7f) { body(1f, 0.05f, 10f) }
                at("body.after-sprint.light-breath", 6f) { body(1f, 1f, 1f) }
                at("body.well.silence", 4f) { body(1f, 1f, 10f) }
                at("music.last3.by.clock", 12f) { w.time = w.raidLength - 175f }
                at("music.death", 6f) { audio.injectNamed("Music(death)") { audio.music("music.death") } }
            }
            // Not part of "all": the beds, gulls, ropes and ripples are not events, they follow the mood and the room, so this stands the player
            // in every kind of room Brackwater has and every mood and counts what starts (see drill_report.py --by-step).
            if ("weather" in groups) {
                var savedMood: com.blarkov.game.core.Mood? = null
                var savedPower = false
                at("weather.begin", 1f) { savedMood = w.mood; savedPower = w.powerOn }
                for (m in com.blarkov.game.core.Mood.values()) at("weather.mood.${m.name}", WEATHER_STEP_SEC) { w.mood = m; out(this) }
                at("weather.rooms.begin", 1f) { w.mood = com.blarkov.game.core.Mood.EBB_RAIN }
                for (place in Place.values()) at("weather.place.${place.name}", WEATHER_STEP_SEC) {
                    val spot = audio.spotFor(w, place)
                    if (spot != null) moveTo(spot[0], spot[1], place.indoors) else audio.mark("weather.place.${place.name}.NOT_ON_THIS_MAP")
                }
                // the rain under the player's feet is by ground
                for (ground in listOf(Surface.GRASS, Surface.MUD, Surface.SHALLOW_WATER, Surface.GRAVEL, Surface.TIMBER)) at("weather.rain.${ground.name}", WEATHER_STEP_SEC) {
                    val spot = audio.spotOn(w, ground)
                    if (spot != null) moveTo(spot[0], spot[1], false) else audio.mark("weather.rain.${ground.name}.NOT_ON_THIS_MAP")
                }
                at("weather.pumphouse.power", WEATHER_STEP_SEC) { w.powerOn = true; moveTo(92.5f, 59.5f, true) }
                at("weather.dead_water", WEATHER_STEP_SEC * 2) { w.powerOn = false; w.mood = com.blarkov.game.core.Mood.DEAD_WATER; out(this) }
                at("weather.restore", 1f) { savedMood?.let { w.mood = it }; w.powerOn = savedPower }
            }
            s += Step(t + 2f, "last") { }
            return s
        }
    }
}
