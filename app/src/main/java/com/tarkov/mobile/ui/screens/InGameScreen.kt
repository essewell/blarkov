package com.tarkov.mobile.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.tarkov.mobile.config.ColorPalette
import com.tarkov.mobile.config.GameConfig
import com.tarkov.mobile.game.GameState
import com.tarkov.mobile.game.Screen
import com.tarkov.mobile.rendering.GameSurfaceView
import com.tarkov.mobile.ui.components.BodyDiagram
import com.tarkov.mobile.ui.theme.TarkovTheme
import kotlinx.coroutines.delay

/**
 * In-game screen with the SurfaceView game world and Compose HUD overlay.
 * The HUD is positioned for landscape orientation:
 * - Left side: movement joystick, stance button, body diagram
 * - Right side: aim joystick, fire/reload buttons
 * - Top: weapon info, raid timer, minimap
 * - Bottom-center: ammo counter
 */
@Composable
fun InGameScreen(gameState: GameState) {
    val context = LocalContext.current
    val raidTimer by gameState.raidTimerSeconds.collectAsState()
    val isExtracting by gameState.isExtracting.collectAsState()
    val extractProgress by gameState.extractProgress.collectAsState()
    val notifications by gameState.notifications.collectAsState()

    // Format timer
    val minutes = raidTimer / 60
    val seconds = raidTimer % 60
    val timerText = "%02d:%02d".format(minutes, seconds)
    val timerWarning = raidTimer < 180 // Under 3 minutes

    // Player health
    val player = gameState.player
    val health = player.health

    // Weapon info
    val weapon = player.equippedWeapon
    val currentMag = weapon?.currentMagazine ?: 0
    val reserve = weapon?.reserveAmmo ?: 0

    Box(modifier = Modifier.fillMaxSize()) {
        // Game SurfaceView
        AndroidView(
            factory = {
                GameSurfaceView(context).apply {
                    init(gameState)
                    // Start the game loop
                    gameState.currentScreen.value
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // HUD Overlay
        Box(modifier = Modifier.fillMaxSize()) {
            // ─── TOP BAR ─────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(ColorPalette.PANEL_BG)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Weapon name (top-left)
                Column {
                    Text(
                        text = weapon?.weapon?.displayName ?: "No Weapon",
                        color = ColorPalette.TAN_TEXT,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = weapon?.weapon?.fireMode?.name ?: "",
                        color = ColorPalette.AMBER_DARK,
                        fontSize = 9.sp,
                        letterSpacing = 2.sp
                    )
                }

                // Raid timer (top-center)
                Box(
                    modifier = Modifier
                        .background(
                            if (timerWarning) ColorPalette.RED_DANGER.copy(alpha = 0.3f)
                            else Color.Transparent,
                            shape = MaterialTheme.shapes.small
                        )
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = timerText,
                        color = if (timerWarning) ColorPalette.RED_DANGER else ColorPalette.AMBER_PRIMARY,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        letterSpacing = 3.sp
                    )
                }

                // Minimap placeholder (top-right)
                Minimap(gameState, modifier = Modifier.size(48.dp))
            }

            // ─── BODY DIAGRAM (left-center) ────────────────────────────────
            Box(
                modifier = Modifier
                    .padding(start = 8.dp, top = 80.dp)
                    .size(70.dp, 100.dp)
                    .background(ColorPalette.PANEL_BG.copy(alpha = 0.5f), MaterialTheme.shapes.small)
                    .padding(4.dp)
            ) {
                BodyDiagram(
                    headHp = health.fraction(com.tarkov.mobile.data.models.BodyPart.HEAD),
                    thoraxHp = health.fraction(com.tarkov.mobile.data.models.BodyPart.THORAX),
                    stomachHp = health.fraction(com.tarkov.mobile.data.models.BodyPart.STOMACH),
                    leftArmHp = health.fraction(com.tarkov.mobile.data.models.BodyPart.LEFT_ARM),
                    rightArmHp = health.fraction(com.tarkov.mobile.data.models.BodyPart.RIGHT_ARM),
                    leftLegHp = health.fraction(com.tarkov.mobile.data.models.BodyPart.LEFT_LEG),
                    rightLegHp = health.fraction(com.tarkov.mobile.data.models.BodyPart.RIGHT_LEG)
                )
            }

            // ─── AMMO COUNTER (bottom-center) ──────────────────────────────
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 100.dp)
                    .background(ColorPalette.PANEL_BG.copy(alpha = 0.6f), MaterialTheme.shapes.small)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "$currentMag / $reserve",
                    color = if (currentMag <= 5) ColorPalette.RED_DANGER else ColorPalette.AMBER_PRIMARY,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                )
                if (player.isReloading) {
                    LinearProgressIndicator(
                        progress = 1f - (player.reloadTimerMs.toFloat() / (weapon?.weapon?.reloadTimeMs?.toFloat() ?: 1f)),
                        modifier = Modifier.width(80.dp).height(3.dp).padding(top = 4.dp),
                        color = ColorPalette.AMBER_PRIMARY,
                        trackColor = ColorPalette.PANEL_BORDER
                    )
                }
            }

            // ─── EXTRACTION PROGRESS (right-center) ────────────────────────
            if (isExtracting) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 16.dp)
                        .background(ColorPalette.GREEN_EXTRACT.copy(alpha = 0.2f), MaterialTheme.shapes.small)
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "EXTRACTING",
                        color = ColorPalette.GREEN_EXTRACT,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )
                    Text(
                        text = "${(extractProgress * 100).toInt()}%",
                        color = ColorPalette.GREEN_EXTRACT,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    LinearProgressIndicator(
                        progress = extractProgress,
                        modifier = Modifier.width(80.dp).height(4.dp).padding(top = 4.dp),
                        color = ColorPalette.GREEN_EXTRACT,
                        trackColor = ColorPalette.PANEL_BORDER
                    )
                }
            }

            // ─── CONTROLS ──────────────────────────────────────────────────
            // Left joystick zone indicator
            JoystickZone(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 32.dp, bottom = 24.dp)
                    .size(140.dp),
                isLeft = true
            )

            // Right joystick zone indicator
            JoystickZone(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 140.dp, bottom = 24.dp)
                    .size(140.dp),
                isLeft = false
            )

            // Fire button
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 32.dp, bottom = 140.dp)
                    .size(72.dp)
                    .background(ColorPalette.RED_DANGER.copy(alpha = 0.4f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("FIRE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }

            // Reload button
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 120.dp, bottom = 220.dp)
                    .size(48.dp)
                    .background(ColorPalette.AMBER_DARK.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("R", color = ColorPalette.AMBER_PRIMARY, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }

            // Stance button
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 180.dp, bottom = 140.dp)
                    .size(44.dp)
                    .background(ColorPalette.AMBER_DARK.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (player.stance == com.tarkov.mobile.data.models.Stance.CROUCH) "C" else "S",
                    color = ColorPalette.AMBER_PRIMARY,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // Interact button
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
                    .size(56.dp)
                    .background(Color(0xFF2A6B2A).copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("USE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }

            // Quest reminder (right-center, small)
            if (gameState.activeQuestText.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 16.dp, top = 40.dp)
                        .background(ColorPalette.PANEL_BG.copy(alpha = 0.6f), MaterialTheme.shapes.small)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = gameState.activeQuestText,
                        color = ColorPalette.AMBER_PRIMARY,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }
            }

            // ─── NOTIFICATIONS ─────────────────────────────────────────────
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                notifications.forEach { notif ->
                    Text(
                        text = notif.text,
                        color = ColorPalette.AMBER_PRIMARY,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .background(ColorPalette.PANEL_BG.copy(alpha = 0.7f), MaterialTheme.shapes.small)
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            // ─── LOW HEALTH WARNING ────────────────────────────────────────
            if (health.overallFraction() < 0.3f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ColorPalette.RED_DANGER.copy(alpha = 0.1f + (1f - health.overallFraction()) * 0.15f))
                )
            }
        }
    }
}

@Composable
private fun JoystickZone(modifier: Modifier = Modifier, isLeft: Boolean) {
    Canvas(modifier = modifier) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val radius = size.width / 2f

        // Outer circle
        drawCircle(
            color = ColorPalette.AMBER_DARK.copy(alpha = 0.2f),
            radius = radius,
            center = Offset(centerX, centerY),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
        )

        // Inner dot
        drawCircle(
            color = ColorPalette.AMBER_PRIMARY.copy(alpha = 0.4f),
            radius = radius * 0.25f,
            center = Offset(centerX, centerY)
        )
    }
}

@Composable
private fun Minimap(gameState: GameState, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.background(ColorPalette.PANEL_BG.copy(alpha = 0.8f), MaterialTheme.shapes.small)) {
        val mapW = GameConfig.MAP_WIDTH_TILES.toFloat()
        val mapH = GameConfig.MAP_HEIGHT_TILES.toFloat()
        val scaleX = size.width / mapW
        val scaleY = size.height / mapH

        // Draw terrain (simplified)
        drawRect(Color(0xFF1A1A1A))

        // Draw extraction zones
        gameState.extractionZones.forEach { extract ->
            val ex = extract.x * scaleX
            val ey = extract.y * scaleY
            val ew = extract.width * scaleX
            val eh = extract.height * scaleY
            drawRect(
                color = if (extract.isActive) ColorPalette.GREEN_EXTRACT.copy(alpha = 0.7f)
                        else Color.Gray.copy(alpha = 0.4f),
                topLeft = Offset(ex, ey),
                size = androidx.compose.ui.geometry.Size(ew, eh)
            )
        }

        // Draw player position
        val px = gameState.player.x * scaleX
        val py = gameState.player.y * scaleY
        drawCircle(ColorPalette.AMBER_PRIMARY, radius = 3f, center = Offset(px, py))

        // Draw AI entities
        gameState.entities.value.filter { it.isAlive }.forEach { entity ->
            val ex = entity.x * scaleX
            val ey = entity.y * scaleY
            val color = when (entity.type) {
                com.tarkov.mobile.data.models.AIType.SCAV -> ColorPalette.SCAV_BODY
                com.tarkov.mobile.data.models.AIType.AI_PMC -> ColorPalette.PMC_ARMOR
                com.tarkov.mobile.data.models.AIType.BOSS -> ColorPalette.BOSS_ACCENT
                com.tarkov.mobile.data.models.AIType.BOSS_GUARD -> ColorPalette.GUARD_ARMOR
                null -> Color.Transparent
            }
            drawCircle(color, radius = 2f, center = Offset(ex, ey))
        }

        // Border
        drawRect(
            color = ColorPalette.AMBER_DARK.copy(alpha = 0.5f),
            size = size,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f)
        )
    }
}
