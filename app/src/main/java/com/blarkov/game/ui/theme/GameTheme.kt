package com.blarkov.game.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import com.blarkov.game.config.ColorPalette

/**
 * Compose theme using the Blarkov color palette.
 * Dark theme only — the game is grim and desaturated.
 */
private val DarkColorScheme = darkColorScheme(
    primary = ColorPalette.AMBER_PRIMARY,
    onPrimary = Color.Black,
    secondary = ColorPalette.AMBER_DARK,
    onSecondary = Color.Black,
    background = Color(0xFF0A0A0A),
    onBackground = ColorPalette.TAN_TEXT,
    surface = ColorPalette.PANEL_BG,
    onSurface = ColorPalette.TAN_TEXT,
    error = ColorPalette.RED_DANGER,
    onError = Color.White
)

@Composable
fun BlarkovTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography(
            displayLarge = MaterialTheme.typography.displayLarge.copy(
                fontFamily = FontFamily.Monospace,
                color = ColorPalette.AMBER_PRIMARY
            ),
            headlineLarge = MaterialTheme.typography.headlineLarge.copy(
                fontFamily = FontFamily.Monospace,
                color = ColorPalette.AMBER_PRIMARY
            ),
            titleLarge = MaterialTheme.typography.titleLarge.copy(
                fontFamily = FontFamily.Monospace,
                color = ColorPalette.TAN_TEXT
            ),
            bodyLarge = MaterialTheme.typography.bodyLarge.copy(
                fontFamily = FontFamily.Monospace,
                color = ColorPalette.TAN_TEXT
            ),
            bodyMedium = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = FontFamily.Monospace,
                color = ColorPalette.TAN_TEXT
            ),
            labelSmall = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                color = ColorPalette.AMBER_DARK
            )
        ),
        content = content
    )
}
