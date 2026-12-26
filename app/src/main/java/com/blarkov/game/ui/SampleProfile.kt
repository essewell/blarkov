package com.blarkov.game.ui

import com.blarkov.game.core.Catalog
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.ItemDef
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Profile
import com.blarkov.game.core.Station
import com.blarkov.game.core.TaskState
import com.blarkov.game.core.TaskStatus
import kotlin.random.Random

/** A well-filled profile for the debug scenes, so every screen can be looked at full. Same seed, same profile. Never saved. */
object SampleProfile {
    /** `--es profile empty`: a player who lost everything, to look at the dead end. No weapon, no marks, nothing in the stash. */
    fun empty(map: GameMap, seed: Int): Profile = Profile.fresh().also { p ->
        p.roubles = 0
        p.raids = 5; p.deaths = 5
        p.loadout.slots.clear(); p.loadout.pockets.clear(); p.loadout.secure.clear()
        p.stash.clear()
        p.nextForecast(map, Random(seed))
    }

    /** `--es profile fresh`: what a new player has, with the money at home and nothing in the bag. */
    fun fresh(map: GameMap, seed: Int): Profile = Profile.fresh().also { it.nextForecast(map, Random(seed)) }

    fun build(map: GameMap, seed: Int): Profile {
        val p = Profile.fresh()
        p.roubles = 61_250
        p.xp = 4_100
        p.raids = 11; p.survived = 7; p.deaths = 4; p.kills = 23
        for ((s, l) in listOf(Station.SHELVES to 2, Station.STRONGBOX to 1, Station.BENCH to 1, Station.STOVE to 2, Station.RADIO to 1)) p.hideout.setLevel(s, l)
        p.applyHideout()

        fun fir(d: ItemDef, n: Int = 1) = ItemStack(d, n).also { it.foundInRaid = true }
        val c = Catalog
        val stash = listOf(
            ItemStack.loadedWeapon(c.KORD, c.A9_FMJ), ItemStack.loadedWeapon(c.BOAR, c.A762_FMJ), ItemStack.loadedWeapon(c.STRELOK),
            ItemStack(c.VEST_POLICE).also { it.durability = it.def.armor!!.maxDurability * 0.4f }, ItemStack(c.HELM_COMBAT), ItemStack(c.RIG_TAC), ItemStack(c.BAG_DAY),
            ItemStack(c.A9_FMJ, 60), ItemStack(c.A9_AP, 24), ItemStack(c.A762_FMJ, 60), ItemStack(c.A762R, 20), ItemStack(c.A12_SLUG, 10),
            fir(c.BANDAGE, 3), fir(c.MEDKIT), ItemStack(c.SPLINT), ItemStack(c.FLASK), ItemStack(c.CANNED), ItemStack(c.WATER),
            fir(c.BOLTS, 5), fir(c.WIRES, 4), fir(c.CIGS, 3), ItemStack(c.ROPE, 2), ItemStack(c.FUEL), fir(c.BATTERY), ItemStack(c.LAMP),
            fir(c.WATCH), fir(c.CHAIN), fir(c.BOARD, 1), fir(c.LEDGER), fir(c.EELSKINS, 2), fir(c.BELL),
            ItemStack(c.KEY_OFFICE), fir(c.KEY_DORM_104),
        )
        for (s in stash) p.stash.add(s)

        p.taskLog.states["t_firstout"] = TaskState("t_firstout", TaskStatus.DONE, intArrayOf(1))
        p.taskLog.states["t_shelves"] = TaskState("t_shelves", TaskStatus.ACTIVE, intArrayOf(4))
        p.taskLog.states["t_bandage"] = TaskState("t_bandage", TaskStatus.ACTIVE, intArrayOf(0, 0))
        p.taskLog.states["t_waders"] = TaskState("t_waders", TaskStatus.ACTIVE, intArrayOf(3))
        p.loadout.secure.add(ItemStack(c.MONEY, 12_000))
        p.nextForecast(map, Random(seed))
        return p
    }
}
