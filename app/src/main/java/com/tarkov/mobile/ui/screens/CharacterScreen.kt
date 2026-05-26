package com.tarkov.mobile.ui.screens

import androidx.compose.foundation.background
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
import com.tarkov.mobile.config.ColorPalette
import com.tarkov.mobile.game.GameState
import com.tarkov.mobile.game.Screen
import com.tarkov.mobile.ui.components.BodyDiagram

@Composable
fun CharacterScreen(gameState: GameState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ColorPalette.PANEL_BG)
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { gameState.setScreen(Screen.MAIN_MENU) }) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = ColorPalette.AMBER_PRIMARY)
            }
            Text("CHARACTER", color = ColorPalette.AMBER_PRIMARY, fontSize = 20.sp)
        }

        Spacer(Modifier.height(16.dp))

        // Stats
        StatRow("Level", "${gameState.playerLevel}")
        StatRow("XP", "${gameState.playerXp} / ${gameState.getXpForNextLevel()}")
        StatRow("Total Roubles", "${gameState.totalRoubles}")
        StatRow("Raids Run", "${gameState.totalRaidsRun}")
        StatRow("Survived", "${gameState.totalSurvived}")
        StatRow("KIA", "${gameState.totalKia}")

        Spacer(Modifier.height(24.dp))

        Text("HEALTH STATUS", color = ColorPalette.AMBER_DARK, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        BodyDiagram(
            headHp = gameState.player.health.fraction(com.tarkov.mobile.data.models.BodyPart.HEAD),
            thoraxHp = gameState.player.health.fraction(com.tarkov.mobile.data.models.BodyPart.THORAX),
            stomachHp = gameState.player.health.fraction(com.tarkov.mobile.data.models.BodyPart.STOMACH),
            leftArmHp = gameState.player.health.fraction(com.tarkov.mobile.data.models.BodyPart.LEFT_ARM),
            rightArmHp = gameState.player.health.fraction(com.tarkov.mobile.data.models.BodyPart.RIGHT_ARM),
            leftLegHp = gameState.player.health.fraction(com.tarkov.mobile.data.models.BodyPart.LEFT_LEG),
            rightLegHp = gameState.player.health.fraction(com.tarkov.mobile.data.models.BodyPart.RIGHT_LEG),
            modifier = Modifier.size(120.dp, 160.dp)
        )
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(ColorPalette.PANEL_BG.copy(alpha = 0.5f))
            .padding(8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = ColorPalette.TAN_TEXT, fontSize = 12.sp)
        Text(value, color = ColorPalette.AMBER_PRIMARY, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    }
}
