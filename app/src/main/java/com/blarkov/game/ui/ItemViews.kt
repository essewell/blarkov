package com.blarkov.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blarkov.game.core.Category
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Slot

/** A placed item for display: grid position plus the live stack. */
data class GridItem(val stack: ItemStack, val x: Int, val y: Int)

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

/** Short status shown under the name: count, rounds in the mag, or armor durability. */
fun itemSubtitle(s: ItemStack): String = when {
    s.def.maxStack > 1 -> if (s.count >= 1000) "${s.count / 1000}k" else "${s.count}"
    s.def.weapon != null -> "${s.magCount}/${s.def.weapon.magSize}"
    s.def.armor != null -> "${s.durability.toInt()}/${s.def.armor.maxDurability.toInt()}"
    s.grid != null && !s.grid.isEmpty() -> "${s.grid.items.size} items"
    else -> ""
}

/** Tetris-style grid. Unused cells show as dark squares; [hidden] cells show as "searching". */
@Composable
fun ItemGridView(
    w: Int, h: Int, items: List<GridItem>, cell: Dp = 30.dp,
    hiddenFrom: Int = Int.MAX_VALUE, selected: ItemStack? = null,
    onTap: (ItemStack) -> Unit,
) {
    Box(Modifier.size(cell * w, cell * h).background(Color(0xFF151515)).border(1.dp, Color(0xFF3A3A3A))) {
        for (y in 0 until h) for (x in 0 until w) {
            Box(Modifier.offset(cell * x, cell * y).size(cell).border(0.5.dp, Color(0xFF262626)))
        }
        items.forEachIndexed { i, it ->
            if (i >= hiddenFrom) return@forEachIndexed
            val s = it.stack
            Box(
                Modifier.offset(cell * it.x, cell * it.y).size(cell * s.w, cell * s.h).padding(1.dp)
                    .background(categoryColor(s.def.category), RoundedCornerShape(3.dp))
                    .border(if (s === selected) 2.dp else 0.5.dp, if (s === selected) Color(0xFFE0B050) else Color(0x55FFFFFF), RoundedCornerShape(3.dp))
                    .clickable { onTap(s) }
                    .padding(2.dp),
            ) {
                Text(s.def.short, color = Color(0xFFE8E0C8), fontSize = 9.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 10.sp)
                val sub = itemSubtitle(s)
                if (sub.isNotEmpty()) Text(sub, color = Color(0xFFB0A880), fontSize = 8.sp, modifier = Modifier.align(Alignment.BottomEnd))
            }
        }
    }
}

/** One equipment slot box. */
@Composable
fun SlotView(slot: Slot, stack: ItemStack?, width: Dp = 76.dp, selected: Boolean = false, onTap: (ItemStack) -> Unit) {
    Column(
        Modifier.width(width).padding(2.dp)
            .background(if (stack != null) categoryColor(stack.def.category) else Color(0xFF1A1A1A), RoundedCornerShape(4.dp))
            .border(if (selected) 2.dp else 1.dp, if (selected) Color(0xFFE0B050) else Color(0xFF3A3A3A), RoundedCornerShape(4.dp))
            .clickable(enabled = stack != null) { stack?.let(onTap) }
            .padding(4.dp),
    ) {
        Text(slot.name.lowercase().replaceFirstChar { it.uppercase() }, color = Color(0xFF8A8270), fontSize = 8.sp)
        Text(stack?.def?.short ?: "-", color = Color(0xFFE8E0C8), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (stack != null) Text(itemSubtitle(stack), color = Color(0xFFB0A880), fontSize = 8.sp)
    }
}
