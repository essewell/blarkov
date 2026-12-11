package com.blarkov.game.raid

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blarkov.game.core.Slot
import com.blarkov.game.ui.GridItem
import com.blarkov.game.ui.ItemGridView
import com.blarkov.game.ui.SlotView

private val Tan = Color(0xFFD8CCA8)
private val Dim = Color(0xFF8A8270)

/**
 * Loot screen over the raid (the raid keeps running underneath!).
 * Left: the container or body. Right: your gear. Tap to move an item across.
 * With nothing open (BAG button): tap meds to use them, other items to drop them.
 */
@Composable
fun LootPanel(loot: LootState, session: RaidSession) {
    val inventoryOnly = loot.title == "Inventory"
    var secureMode by remember { mutableStateOf(false) }
    // The pointerInput makes this overlay a touch target, so the joysticks underneath stop getting touches.
    Box(Modifier.fillMaxSize().background(Color(0xCC000000)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }.padding(10.dp)) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // ── Left: what you're looting ──
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                Text(loot.title.uppercase(), color = Tan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                when {
                    inventoryOnly -> {
                        Text(if (secureMode) "Tap an item to move it in or out of your secure container (kept when you die)."
                            else "Tap a med to use it. Tap anything else to drop it on the ground.", color = Dim, fontSize = 11.sp)
                        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((label, on) in listOf("USE / DROP" to false, "SECURE" to true)) {
                                Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.background(if (secureMode == on) Color(0xFF5A6A3A) else Color(0xFF2A2A2A), RoundedCornerShape(6.dp))
                                        .clickable { secureMode = on }.padding(horizontal = 10.dp, vertical = 6.dp))
                            }
                        }
                        Text("Weight ${"%.1f".format(loot.player.weight)} kg   Value ${loot.player.value / 1000}k RUB", color = Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                    loot.bodySlots.isNotEmpty() || loot.bodyGrids.isNotEmpty() -> {
                        Text("Tap to take", color = Dim, fontSize = 11.sp)
                        // Three per row so all six slots fit the narrow corpse column.
                        for (row in loot.bodySlots.chunked(3)) Row { for ((slot, st) in row) SlotView(slot, st, width = 70.dp) { session.send(Cmd.Take(it)) } }
                        for (g in loot.bodyGrids) {
                            Text(g.name, color = Dim, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                            ItemGridView(g.w, g.h, g.items.map { GridItem(it.stack, it.x, it.y) }, cell = 28.dp) { session.send(Cmd.Take(it)) }
                        }
                    }
                    else -> {
                        Text(if (loot.searching) "Searching..." else "Tap to take", color = if (loot.searching) Color(0xFFE0B050) else Dim, fontSize = 11.sp)
                        ItemGridView(loot.containerW, loot.containerH, loot.containerItems.map { GridItem(it.stack, it.x, it.y) }, cell = 34.dp) { session.send(Cmd.Take(it)) }
                    }
                }
            }
            // ── Right: your gear ──
            Column(Modifier.weight(1.2f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("YOU", color = Tan, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("CLOSE", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.background(Color(0xFF7A2A2A), RoundedCornerShape(6.dp)).clickable { session.send(Cmd.CloseLoot) }.padding(horizontal = 14.dp, vertical = 6.dp))
                }
                val onMine: (com.blarkov.game.core.ItemStack) -> Unit = { st ->
                    when {
                        inventoryOnly && secureMode -> session.send(Cmd.Secure(st))
                        inventoryOnly && st.def.med != null -> session.send(Cmd.Use(st))
                        else -> session.send(Cmd.Put(st))
                    }
                }
                Row { for (s in listOf(Slot.PRIMARY, Slot.HOLSTER, Slot.ARMOR)) SlotView(s, loot.player.slots[s], width = 70.dp, onTap = onMine) }
                Row { for (s in listOf(Slot.HELMET, Slot.RIG, Slot.BACKPACK)) SlotView(s, loot.player.slots[s], width = 70.dp, onTap = onMine) }
                for (g in loot.player.grids) {
                    Text(g.name + if (g.name == "Secure") " (kept if you die)" else "", color = Dim, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                    ItemGridView(g.w, g.h, g.items.map { GridItem(it.stack, it.x, it.y) }, cell = 28.dp, onTap = onMine)
                }
            }
        }
    }
}
