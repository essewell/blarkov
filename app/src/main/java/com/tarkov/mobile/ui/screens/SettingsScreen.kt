package com.tarkov.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tarkov.mobile.config.ColorPalette
import com.tarkov.mobile.game.GameState
import com.tarkov.mobile.game.Screen

@Composable
fun SettingsScreen(gameState: GameState) {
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
            Text("SETTINGS", color = ColorPalette.AMBER_PRIMARY, fontSize = 20.sp)
        }

        Spacer(Modifier.height(24.dp))

        // Debug mode toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Debug Mode", color = ColorPalette.TAN_TEXT, fontSize = 14.sp)
            Switch(
                checked = gameState.debugMode,
                onCheckedChange = { gameState.debugMode = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = ColorPalette.AMBER_PRIMARY,
                    checkedTrackColor = ColorPalette.AMBER_DARK
                )
            )
        }

        Spacer(Modifier.height(16.dp))

        Text("AUDIO", color = ColorPalette.AMBER_DARK, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("SFX Volume", color = ColorPalette.TAN_TEXT, fontSize = 12.sp, modifier = Modifier.width(100.dp))
            Slider(
                value = gameState.sfxVolume,
                onValueChange = { gameState.sfxVolume = it },
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = ColorPalette.AMBER_PRIMARY,
                    activeTrackColor = ColorPalette.AMBER_PRIMARY
                )
            )
        }

        Spacer(Modifier.height(16.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Music Volume", color = ColorPalette.TAN_TEXT, fontSize = 12.sp, modifier = Modifier.width(100.dp))
            Slider(
                value = gameState.musicVolume,
                onValueChange = { gameState.musicVolume = it },
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = ColorPalette.AMBER_PRIMARY,
                    activeTrackColor = ColorPalette.AMBER_PRIMARY
                )
            )
        }

        Spacer(Modifier.height(24.dp))

        Text("Reset progression to start a fresh account?", color = ColorPalette.TAN_TEXT.copy(alpha = 0.6f), fontSize = 11.sp)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                gameState.playerLevel = 1
                gameState.playerXp = 0
                gameState.totalRoubles = 15000
                gameState.totalRaidsRun = 0
                gameState.totalSurvived = 0
                gameState.totalKia = 0
                gameState.stashItems.clear()
                gameState.secureContainer.clear()
            },
            colors = ButtonDefaults.outlinedButtonColors(contentColor = ColorPalette.RED_DANGER),
            border = androidx.compose.foundation.BorderStroke(1.dp, ColorPalette.RED_DANGER)
        ) {
            Text("RESET PROGRESS", fontSize = 12.sp)
        }
    }
}
