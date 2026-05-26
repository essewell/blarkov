package com.tarkov.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tarkov.mobile.config.ColorPalette
import com.tarkov.mobile.data.models.Items
import com.tarkov.mobile.game.GameState
import com.tarkov.mobile.game.Screen

@Composable
fun StashScreen(gameState: GameState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ColorPalette.PANEL_BG)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { gameState.setScreen(Screen.MAIN_MENU) }) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = ColorPalette.AMBER_PRIMARY)
            }
            Text("STASH", color = ColorPalette.AMBER_PRIMARY, fontSize = 20.sp)
            Spacer(Modifier.weight(1f))
            Text("${gameState.totalRoubles} RUB", color = ColorPalette.AMBER_PRIMARY, fontSize = 14.sp)
        }

        Spacer(Modifier.height(16.dp))

        // Stash grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(10),
            modifier = Modifier.weight(1f)
        ) {
            items(gameState.stashItems) { item ->
                val itemData = Items.ALL[item.itemId]
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            when (itemData?.rarity) {
                                com.tarkov.mobile.data.models.ItemRarity.JUNK -> ColorPalette.RARITY_JUNK
                                com.tarkov.mobile.data.models.ItemRarity.COMMON -> ColorPalette.RARITY_COMMON
                                com.tarkov.mobile.data.models.ItemRarity.VALUABLE -> ColorPalette.RARITY_VALUABLE
                                com.tarkov.mobile.data.models.ItemRarity.RARE -> ColorPalette.RARITY_RARE
                                com.tarkov.mobile.data.models.ItemRarity.UNIQUE -> ColorPalette.RARITY_UNIQUE
                                else -> ColorPalette.RARITY_COMMON
                            }
                        )
                        .border(0.5.dp, ColorPalette.PANEL_BORDER),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = itemData?.displayName?.take(2) ?: "?",
                        color = ColorPalette.TAN_TEXT,
                        fontSize = 8.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Secure container
        Text("SECURE CONTAINER (2x3)", color = ColorPalette.AMBER_DARK, fontSize = 11.sp)
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.height(120.dp)) {
            items(gameState.secureContainer) { item ->
                val itemData = Items.ALL[item.itemId]
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(ColorPalette.RARITY_UNIQUE)
                        .border(0.5.dp, ColorPalette.RARITY_UNIQUE_BORDER),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = itemData?.displayName?.take(2) ?: "?",
                        color = ColorPalette.TAN_TEXT,
                        fontSize = 8.sp
                    )
                }
            }
        }
    }
}
