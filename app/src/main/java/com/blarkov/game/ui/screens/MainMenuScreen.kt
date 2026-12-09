package com.blarkov.game.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blarkov.game.config.ColorPalette
import com.blarkov.game.game.GameState
import com.blarkov.game.game.Screen
import com.blarkov.game.ui.theme.BlarkovTheme
import kotlinx.coroutines.delay

/**
 * Main menu screen — dark, industrial, amber-accented.
 * Entry point to the game. Shows title, menu options, and player stats.
 */
@Composable
fun MainMenuScreen(gameState: GameState) {
    var showLoadingTip by remember { mutableStateOf(false) }
    var selectedTip by remember { mutableStateOf(loadingTips.random()) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ColorPalette.PANEL_BG.copy(alpha = 0.95f))
    ) {
        // Background atmospheric elements
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(
                            ColorPalette.PANEL_BG,
                            Color(0xFF0D0D0D),
                            ColorPalette.PANEL_BG
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(32.dp))

            // Game title
            Text(
                text = "BLARKOV",
                fontSize = 56.sp,
                fontWeight = FontWeight.Bold,
                color = ColorPalette.AMBER_PRIMARY,
                letterSpacing = 12.sp,
                textAlign = TextAlign.Center
            )
            Text(
                text = "MOBILE",
                fontSize = 24.sp,
                fontWeight = FontWeight.Light,
                color = ColorPalette.TAN_TEXT,
                letterSpacing = 16.sp,
                textAlign = TextAlign.Center
            )

            // Decorative line
            Box(
                modifier = Modifier
                    .width(200.dp)
                    .height(2.dp)
                    .padding(vertical = 8.dp)
                    .background(ColorPalette.AMBER_DARK)
            )

            Spacer(modifier = Modifier.height(48.dp))

            // Menu buttons
            MenuButton("DEPLOY TO RAID", ColorPalette.AMBER_PRIMARY) {
                selectedTip = loadingTips.random()
                showLoadingTip = true
                gameState.loadoutWeapon?.let {
                    gameState.setScreen(Screen.IN_GAME)
                } ?: run {
                    gameState.setScreen(Screen.LOADOUT)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            MenuButton("CHARACTER", ColorPalette.TAN_TEXT) {
                gameState.setScreen(Screen.CHARACTER)
            }

            Spacer(modifier = Modifier.height(12.dp))

            MenuButton("STASH", ColorPalette.TAN_TEXT) {
                gameState.setScreen(Screen.STASH)
            }

            Spacer(modifier = Modifier.height(12.dp))

            MenuButton("TRADERS", ColorPalette.TAN_TEXT) {
                gameState.setScreen(Screen.TRADERS)
            }

            Spacer(modifier = Modifier.height(12.dp))

            MenuButton("QUESTS", ColorPalette.TAN_TEXT) {
                gameState.setScreen(Screen.QUESTS)
            }

            Spacer(modifier = Modifier.height(12.dp))

            MenuButton("SETTINGS", ColorPalette.AMBER_DARK) {
                gameState.setScreen(Screen.SETTINGS)
            }

            Spacer(modifier = Modifier.weight(1f))

            // Player stats footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatColumn("LEVEL", "${gameState.playerLevel}")
                StatColumn("ROUBLES", "${gameState.totalRoubles}")
                StatColumn("RAIDS", "${gameState.totalRaidsRun}")
                StatColumn("SURVIVED", "${gameState.totalSurvived}")
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "v1.0.0 | Offline Mode",
                fontSize = 10.sp,
                color = ColorPalette.AMBER_DARK,
                letterSpacing = 2.sp
            )
        }

        // Loading tip overlay (shown briefly when deploying)
        if (showLoadingTip) {
            LaunchedEffect(Unit) {
                delay(2000)
                showLoadingTip = false
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.9f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = ColorPalette.AMBER_PRIMARY,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = "Loading...",
                        color = ColorPalette.AMBER_PRIMARY,
                        fontSize = 18.sp,
                        letterSpacing = 4.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = selectedTip,
                        color = ColorPalette.TAN_TEXT.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 48.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuButton(text: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .width(260.dp)
            .height(48.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = ColorPalette.PANEL_BG.copy(alpha = 0.6f),
            contentColor = color
        ),
        shape = MaterialTheme.shapes.small,
        border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            letterSpacing = 3.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun StatColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontSize = 18.sp,
            color = ColorPalette.AMBER_PRIMARY,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            fontSize = 9.sp,
            color = ColorPalette.AMBER_DARK,
            letterSpacing = 2.sp
        )
    }
}

private val loadingTips = listOf(
    "Armor durability significantly reduces its effective protection.",
    "Crouching reduces noise and improves accuracy.",
    "Head and thorax hits are lethal. Protect them at all costs.",
    "Items in your secure container survive death.",
    "Extract requires standing still for 4 seconds with no enemies nearby.",
    "Boss guards are heavily armored. Flank them.",
    "Wood walls can be penetrated by high-penetration rounds.",
    "Check your corners. Scavs patrol set routes.",
    "The RUAF Gate extract is always active but far from loot.",
    "Secure container items are always safe, even on death."
)
