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
import com.blarkov.game.data.models.QuestState
import com.blarkov.game.game.GameState
import com.blarkov.game.game.Screen

@Composable
fun QuestsScreen(gameState: GameState) {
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
            Text("QUESTS", color = ColorPalette.AMBER_PRIMARY, fontSize = 20.sp)
        }

        Spacer(Modifier.height(16.dp))

        // Gravik quests
        QuestSection("GRAVIK - ARMS DEALER") {
            QuestItem("Debut", "Kill 5 Scavs", QuestState.ACTIVE, "0/5")
            QuestItem("Proof of Combat", "Kill 2 PMCs", QuestState.LOCKED, "")
            QuestItem("The Dealer", "Kill Reshank", QuestState.LOCKED, "")
        }

        Spacer(Modifier.height(16.dp))

        QuestSection("MIRA - MEDICAL") {
            QuestItem("First Aid", "Find 3 bandages FIR", QuestState.AVAILABLE, "")
            QuestItem("Field Medicine", "Survive with blacked limb", QuestState.LOCKED, "")
            QuestItem("The Package", "Extract with fuel canister", QuestState.LOCKED, "")
        }

        Spacer(Modifier.height(16.dp))

        QuestSection("BROKER - BLACK MARKET") {
            QuestItem("Dorms Run", "Loot Dorms room 204", QuestState.AVAILABLE, "")
            QuestItem("Warehouse Sweep", "Kill 3 scavs in warehouse", QuestState.LOCKED, "")
            QuestItem("The Evidence", "Find military document FIR", QuestState.LOCKED, "")
        }
    }
}

@Composable
private fun QuestSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, color = ColorPalette.AMBER_DARK, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Column { content() }
}

@Composable
private fun QuestItem(name: String, description: String, state: QuestState, progress: String) {
    val (statusColor, statusText) = when (state) {
        QuestState.LOCKED -> Pair(ColorPalette.AMBER_DARK, "LOCKED")
        QuestState.AVAILABLE -> Pair(ColorPalette.AMBER_PRIMARY, "AVAILABLE")
        QuestState.ACTIVE -> Pair(ColorPalette.HEALTH_GREEN, "ACTIVE")
        QuestState.COMPLETED -> Pair(ColorPalette.GREEN_EXTRACT, "COMPLETED")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(ColorPalette.PANEL_BG.copy(alpha = 0.5f))
            .border(1.dp, ColorPalette.PANEL_BORDER)
            .padding(8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(name, color = ColorPalette.TAN_TEXT, fontSize = 12.sp)
            Text(description, color = ColorPalette.TAN_TEXT.copy(alpha = 0.6f), fontSize = 10.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(statusText, color = statusColor, fontSize = 9.sp)
            if (progress.isNotEmpty()) {
                Text(progress, color = ColorPalette.TAN_TEXT, fontSize = 9.sp)
            }
        }
    }
}
