package com.blarkov.game.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blarkov.game.config.ColorPalette
import com.blarkov.game.game.GameState
import com.blarkov.game.game.Screen

@Composable
fun TradersScreen(gameState: GameState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ColorPalette.PANEL_BG)
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { gameState.setScreen(Screen.MAIN_MENU) }) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = ColorPalette.AMBER_PRIMARY)
            }
            Text("TRADERS", color = ColorPalette.AMBER_PRIMARY, fontSize = 20.sp)
        }

        Spacer(Modifier.height(16.dp))

        TraderCard("GRAVIK", "Arms Dealer", gameState.traderRep["gravik"] ?: 0f, gameState.traderLevel["gravik"] ?: 1,
            "Sells weapons, ammo, and mods.")
        Spacer(Modifier.height(12.dp))
        TraderCard("MIRA", "Medical Supplies", gameState.traderRep["mira"] ?: 0f, gameState.traderLevel["mira"] ?: 1,
            "Sells meds, food, and utilities.")
        Spacer(Modifier.height(12.dp))
        TraderCard("BROKER", "Black Market Gear", gameState.traderRep["broker"] ?: 0f, gameState.traderLevel["broker"] ?: 1,
            "Sells armor, helmets, keys. Higher buy prices.")
    }
}

@Composable
private fun TraderCard(name: String, specialty: String, rep: Float, level: Int, description: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ColorPalette.PANEL_BG.copy(alpha = 0.6f))
            .border(1.dp, ColorPalette.PANEL_BORDER)
            .padding(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Column {
                Text(name, color = ColorPalette.AMBER_PRIMARY, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Text(specialty, color = ColorPalette.AMBER_DARK, fontSize = 11.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("LL$level", color = ColorPalette.AMBER_PRIMARY, fontSize = 14.sp)
                Text("Rep: ${"%.2f".format(rep)}", color = ColorPalette.TAN_TEXT, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(description, color = ColorPalette.TAN_TEXT.copy(alpha = 0.7f), fontSize = 11.sp)
    }
}
