package com.blarkov.game.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.Category
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Slot
import com.blarkov.game.ui.theme.GridTray
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.ItemTile
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.Type

/** A placed item for display: grid position plus the live stack. */
data class GridItem(val stack: ItemStack, val x: Int, val y: Int)

/** Kept for callers that tint by category; the trays themselves show the item's icon instead. */
fun categoryColor(c: Category): Color = when (c) {
    Category.WEAPON -> Color(0xFF3E4A3A)
    Category.AMMO -> Color(0xFF5A4A2A)
    Category.ARMOR, Category.HELMET -> Color(0xFF3A4450)
    Category.RIG, Category.BACKPACK -> Color(0xFF45503A)
    Category.MEDS -> Color(0xFF6A3A3A)
    Category.KEY -> Color(0xFF6A5A20)
    Category.VALUABLE -> Color(0xFF5A3A6A)
    Category.BARTER -> Color(0xFF4A4A4A)
    Category.FOOD -> Color(0xFF3A5A5A)
    Category.MONEY -> Color(0xFF2F5A3A)
}

/** Short status for the stamped tag: count, rounds in the mag, or armor condition. */
fun itemSubtitle(s: ItemStack): String = when {
    s.def.maxStack > 1 -> if (s.count >= 1000) "${s.count / 1000}k" else if (s.count > 1) "${s.count}" else ""
    s.def.weapon != null -> "${s.magCount}"
    s.def.armor != null -> "${(100 * s.durability / s.def.armor.maxDurability).toInt()}%"
    s.grid != null && !s.grid.isEmpty() -> "${s.grid.items.size}"
    else -> ""
}

/** Sheet-steel tray. Items show their icon; [hiddenFrom] and later items are not drawn (still being searched). */
@Composable
fun ItemGridView(
    w: Int, h: Int, items: List<GridItem>, cell: Dp = 30.dp,
    hiddenFrom: Int = Int.MAX_VALUE, selected: ItemStack? = null,
    onTap: (ItemStack) -> Unit,
) {
    GridTray(w, h, cell) {
        items.forEachIndexed { i, it ->
            if (i >= hiddenFrom) return@forEachIndexed
            val s = it.stack
            ItemTile(
                s, itemSubtitle(s), selected = s === selected,
                modifier = Modifier.offset(cell * it.x, cell * it.y).size(cell * s.w, cell * s.h).clickable { onTap(s) },
            )
        }
    }
}

/** One equipment slot: a small plate with the item's icon, or the slot's name when empty. */
@Composable
fun SlotView(slot: Slot, stack: ItemStack?, width: Dp = 76.dp, selected: Boolean = false, onTap: (ItemStack) -> Unit) {
    Column(Modifier.width(width).padding(2.dp)) {
        Text(slot.label(), style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        GridTray(1, 1, width - 8.dp) {
            if (stack != null) ItemTile(
                stack, itemSubtitle(stack), selected = selected,
                modifier = Modifier.size(width - 8.dp).clickable { onTap(stack) },
            ) else Box(Modifier.size(width - 8.dp))
        }
    }
}

fun Slot.label(): String = when (this) {
    Slot.PRIMARY -> "Primary"; Slot.HOLSTER -> "Sidearm"; Slot.ARMOR -> "Armor"
    Slot.HELMET -> "Helmet"; Slot.RIG -> "Rig"; Slot.BACKPACK -> "Bag"
}
