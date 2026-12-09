package com.blarkov.game.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blarkov.game.config.ColorPalette
import com.blarkov.game.data.models.ExtractionStatus
import com.blarkov.game.game.GameState
import com.blarkov.game.game.Screen

@Composable
fun PostRaidScreen(gameState: GameState) {
    val status = gameState.extractionStatus.value ?: ExtractionStatus.KIA

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ColorPalette.PANEL_BG)
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(32.dp))

        // Status text
        val (statusText, statusColor) = when (status) {
            ExtractionStatus.SURVIVED -> Pair("SURVIVED", ColorPalette.GREEN_EXTRACT)
            ExtractionStatus.RUN_THROUGH -> Pair("RUN THROUGH", ColorPalette.HEALTH_YELLOW)
            ExtractionStatus.KIA -> Pair("KIA", ColorPalette.RED_DANGER)
            ExtractionStatus.MIA -> Pair("MIA", ColorPalette.RED_DANGER)
        }

        Text(
            text = statusText,
            color = statusColor,
            fontSize = 36.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            letterSpacing = 8.sp
        )

        Spacer(Modifier.height(24.dp))

        // Raid stats
        Box(
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .background(ColorPalette.PANEL_BG.copy(alpha = 0.6f))
                .border(1.dp, ColorPalette.PANEL_BORDER)
                .padding(16.dp)
        ) {
            Column {
                StatLine("Raid Time", "${gameState.extractionTimeSeconds / 60}m ${gameState.extractionTimeSeconds % 60}s")
                StatLine("XP Earned", "${gameState.raidXp}")
                StatLine("Scavs Killed", "${gameState.killsScav}")
                StatLine("PMCs Killed", "${gameState.killsPmc}")
                StatLine("Items Looted", "${gameState.itemsLooted}")
            }
        }

        Spacer(Modifier.height(24.dp))

        // Loot summary
        if (status == ExtractionStatus.SURVIVED || status == ExtractionStatus.RUN_THROUGH) {
            Text("GEAR EXTRACTED", color = ColorPalette.AMBER_DARK, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            gameState.loadoutWeapon?.let {
                Text(it.weapon.displayName, color = ColorPalette.TAN_TEXT, fontSize = 12.sp)
            }
            gameState.loadoutArmor?.let {
                Text(it.displayName, color = ColorPalette.TAN_TEXT, fontSize = 12.sp)
            }
        } else {
            Text("ALL GEAR LOST", color = ColorPalette.RED_DANGER, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            Text(
                "Secure container items preserved.",
                color = ColorPalette.TAN_TEXT.copy(alpha = 0.6f),
                fontSize = 11.sp
            )
        }

        Spacer(Modifier.height(32.dp))

        Button(
            onClick = {
                // Transfer looted items to stash (if survived)
                if (status == ExtractionStatus.SURVIVED) {
                    // Already added during looting
                }
                gameState.setScreen(Screen.MAIN_MENU)
            },
            colors = ButtonDefaults.buttonColors(containerColor = ColorPalette.AMBER_PRIMARY),
            modifier = Modifier.width(200.dp)
        ) {
            Text("CONTINUE", color = Color.Black, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        }
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = ColorPalette.TAN_TEXT, fontSize = 12.sp)
        Text(value, color = ColorPalette.AMBER_PRIMARY, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    }
}
