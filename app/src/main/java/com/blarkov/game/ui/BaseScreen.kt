package com.blarkov.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Leveling
import com.blarkov.game.core.Profile
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Trader
import com.blarkov.game.core.Traders

private val Amber = Color(0xFFE0B050)
private val Tan = Color(0xFFD8CCA8)
private val Dim = Color(0xFF8A8270)
private val Bg = Color(0xFF0C0C0A)

private enum class Tab { GEAR, TRADERS, INFO }

/**
 * The hideout between raids: gear up from the stash, trade, then deploy.
 * [onChanged] is called after every change so the caller can save.
 */
@Composable
fun BaseScreen(profile: Profile, onChanged: () -> Unit, onDeploy: () -> Unit) {
    var rev by remember { mutableStateOf(0) }
    var tab by remember { mutableStateOf(Tab.GEAR) }
    var note by remember { mutableStateOf("") }
    val changed: (String?) -> Unit = { msg -> note = msg ?: ""; rev++; onChanged() }

    // Profile is plain mutable data: reading rev here makes every change recompose the screen.
    @Suppress("UNUSED_VARIABLE") val revision = rev
    run {
        Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 14.dp, vertical = 8.dp)) {
            // ── Header ──
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("BLARKOV", color = Amber, fontSize = 24.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, letterSpacing = 4.sp)
                val next = Leveling.xpForNext(profile.level)
                Text("Lvl ${profile.level}" + (next?.let { "  ${profile.xp}/$it xp" } ?: "  max"), color = Tan, fontSize = 13.sp)
                Text("%,d RUB".format(profile.roubles), color = Amber, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text("Raids ${profile.raids}  Survived ${profile.survived}  Kills ${profile.kills}", color = Dim, fontSize = 12.sp)
                Box(Modifier.weight(1f))
                for (t in Tab.values()) Chip(t.name, tab == t) { tab = t; note = "" }
                Text("DEPLOY", color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.background(Amber, RoundedCornerShape(6.dp)).clickable(onClick = onDeploy).padding(horizontal = 18.dp, vertical = 8.dp))
            }
            if (note.isNotEmpty()) Text(note, color = Amber, fontSize = 12.sp, modifier = Modifier.padding(vertical = 2.dp))
            when (tab) {
                Tab.GEAR -> GearTab(profile, changed)
                Tab.TRADERS -> TradersTab(profile, changed)
                Tab.INFO -> InfoTab()
            }
        }
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onTap: () -> Unit) {
    Text(label, color = if (on) Color.Black else Tan, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.background(if (on) Tan else Color(0xFF2A2A26), RoundedCornerShape(6.dp)).clickable(onClick = onTap).padding(horizontal = 10.dp, vertical = 6.dp))
}

@Composable
private fun LoadoutColumn(profile: Profile, modifier: Modifier, onTap: (ItemStack) -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState())) {
        Text("LOADOUT  (${"%.1f".format(profile.loadout.totalWeight())} kg, ${profile.loadout.totalValue() / 1000}k RUB)", color = Tan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row { for (s in listOf(Slot.PRIMARY, Slot.HOLSTER, Slot.ARMOR)) SlotView(s, profile.loadout[s], width = 74.dp, onTap = onTap) }
        Row { for (s in listOf(Slot.HELMET, Slot.RIG, Slot.BACKPACK)) SlotView(s, profile.loadout[s], width = 74.dp, onTap = onTap) }
        val grids = buildList {
            profile.loadout[Slot.RIG]?.grid?.let { add("Rig" to it) }
            add("Pockets" to profile.loadout.pockets)
            profile.loadout[Slot.BACKPACK]?.grid?.let { add("Backpack" to it) }
            add("Secure container (kept if you die)" to profile.loadout.secure)
        }
        for ((name, g) in grids) {
            Text(name, color = Dim, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
            ItemGridView(g.w, g.h, g.items.map { GridItem(it.stack, it.x, it.y) }, cell = 28.dp, onTap = onTap)
        }
    }
}

@Composable
private fun StashGrid(profile: Profile, selected: ItemStack?, onTap: (ItemStack) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text("STASH", color = Tan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        ItemGridView(profile.stash.w, profile.stash.h, profile.stash.items.map { GridItem(it.stack, it.x, it.y) }, cell = 30.dp, selected = selected, onTap = onTap)
    }
}

@Composable
private fun GearTab(profile: Profile, changed: (String?) -> Unit) {
    var secureMode by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Chip("MOVE", !secureMode) { secureMode = false }
                Chip("TO SECURE", secureMode) { secureMode = true }
                Chip("TAKE 10K CASH", false) { changed(if (profile.takeCash(10_000)) "10,000 RUB packed (for the Smuggler's Boat)" else "Not enough money or no room") }
                if (profile.needsCharity()) Chip("FREE PISTOL KIT", false) { profile.giveCharity(); changed("The Broker takes pity on you") }
            }
            Text(if (secureMode) "Tap an item to put it in the secure container." else "Tap loadout items to send them to the stash, stash items to equip or pack them.", color = Dim, fontSize = 11.sp)
            LoadoutColumn(profile, Modifier.fillMaxWidth()) { s ->
                if (secureMode) changed(if (profile.toSecure(s)) null else "Can't go in the secure container")
                else changed(if (profile.loadoutToStash(s)) null else "Stash is full")
            }
        }
        Box(Modifier.width(310.dp).fillMaxHeight()) {
            StashGrid(profile, null) { s ->
                if (secureMode) changed(if (profile.toSecure(s)) null else "Can't go in the secure container")
                else changed(if (profile.stashToLoadout(s)) null else "No room on your loadout (equip a rig or backpack)")
            }
        }
    }
}

@Composable
private fun TradersTab(profile: Profile, changed: (String?) -> Unit) {
    var trader by remember { mutableStateOf<Trader>(Traders.GRAVIK) }
    var selected by remember { mutableStateOf<ItemStack?>(null) }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (t in Traders.ALL) Chip(t.name, t === trader) { trader = t; selected = null } }
            Text(trader.blurb + "  Pays ${(trader.buyRate * 100).toInt()}% of value.", color = Dim, fontSize = 11.sp, modifier = Modifier.padding(vertical = 4.dp))
            val sel = selected
            if (sel != null && profile.stash.contains(sel)) {
                val price = trader.sellPrice(sel)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(sel.def.name, color = Tan, fontSize = 12.sp)
                    if (price > 0) Chip("SELL FOR %,d".format(price), true) { changed(Traders.sell(profile, trader, sel) ?: "Sold ${sel.def.name}"); selected = null }
                    else Text("${trader.name} won't buy this", color = Dim, fontSize = 11.sp)
                }
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (o in trader.offers) {
                    val locked = profile.level < o.minLevel
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp).background(Color(0xFF1A1A16), RoundedCornerShape(4.dp))
                            .clickable { changed(Traders.buy(profile, o) ?: "Bought ${o.def.name}") }.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(o.def.name + if (o.count > 1) " x${o.count}" else "", color = if (locked) Dim else Tan, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(if (locked) "Lvl ${o.minLevel}" else "%,d".format(o.price), color = if (locked) Dim else if (o.price > profile.roubles) Color(0xFFD04040) else Amber, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
        Box(Modifier.width(310.dp).fillMaxHeight()) {
            Column {
                Text("Tap a stash item to see what ${trader.name} pays", color = Dim, fontSize = 10.sp)
                StashGrid(profile, selected) { s -> selected = s; changed(null) }
            }
        }
    }
}

@Composable
private fun InfoTab() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (line in listOf(
            "Brackwater: a river splits the town. Cross at the road bridge (north), the footbridge (middle) or the rail bridge (south).",
            "West bank: gas station (locked back room), Dorm A (room 104 locked), Dorm B (room 212 locked), sheds. East bank: two warehouses (locked office), container yard, power station.",
            "Exits: Old Checkpoint (west) and Crane Gap (north-east) are always open. The Culvert (north) is open in some raids. Rail Yard Gate (east) opens once someone flips the switch in the power station. The Smuggler's Boat (south) costs 7,000 RUB: pack cash first.",
            "Controls: left stick moves. Right stick aims; push it to the edge to fire. FIRE on the left shoots while you move. RELOAD, SWAP (primary/pistol), MODE (auto/semi), HEAL (bandage if bleeding, medkit if hurt), CROUCH (steadier aim, quieter, harder to spot).",
            "Looting: the green button searches containers and bodies. Items appear one at a time. Tap to take. The raid keeps going while you loot, so check your corners.",
            "Gunplay: recoil builds while you hold the trigger and settles when you stop. Moving widens your spread; crouching tightens it. Armor stops rounds with low penetration: use AP ammo against PMCs.",
            "Bots: scavs wander in groups of one and fight anything that isn't a scav. PMC bots (red ring) are well geared, push your position, and hear gunshots from far away.",
            "Dying loses everything except the secure container. Run out of the 25-minute timer and you're missing in action.",
        )) Text(line, color = Tan, fontSize = 12.sp)
    }
}
