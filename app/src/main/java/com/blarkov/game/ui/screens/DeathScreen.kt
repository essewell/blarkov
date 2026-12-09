package com.blarkov.game.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
fun DeathScreen(gameState: GameState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ColorPalette.PANEL_BG),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "YOU DIED",
            color = ColorPalette.RED_DANGER,
            fontSize = 48.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            letterSpacing = 12.sp
        )

        Spacer(Modifier.height(16.dp))

        Text(
            text = "All gear lost. Only secure container items survive.",
            color = ColorPalette.TAN_TEXT.copy(alpha = 0.6f),
            fontSize = 12.sp
        )

        Spacer(Modifier.height(32.dp))

        Button(
            onClick = { gameState.setScreen(Screen.MAIN_MENU) },
            colors = ButtonDefaults.buttonColors(containerColor = ColorPalette.RED_DANGER),
            modifier = Modifier.width(180.dp)
        ) {
            Text("MAIN MENU", color = Color.White)
        }
    }
}
