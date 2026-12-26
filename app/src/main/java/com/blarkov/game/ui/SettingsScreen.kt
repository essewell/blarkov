package com.blarkov.game.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.LocalFeedback
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.Tex
import com.blarkov.game.ui.theme.TideGauge
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.arrives
import kotlin.math.roundToInt

private const val HOLD_MS = 1500

/** Settings: one enamel plate, 420 wide, on the left; the room stays visible on the right (docs/SCREENS.md 14). Changes count at once. */
@Composable
fun SettingsPlate(game: GameState, onClose: () -> Unit, onStartOver: () -> Unit, allowStartOver: Boolean = true) {
    val s = game.settings
    var asking by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)) {
        SafeFrame {
            Plate(
                Modifier.align(Alignment.CenterStart).widthIn(max = 640.dp).fillMaxWidth(0.9f).fillMaxHeight().arrives()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                contentPadding = PaddingValues(16.dp),
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconKey("back", "Close settings", onClose)
                        Text("Settings", style = Type.Heading)
                    }
                    val scroll = rememberScrollState()
                    // Two columns of whole rows: sliders left, switches and the way out right, so nothing is cut across the foot.
                    Row(Modifier.weight(1f).edgeFade(scroll).verticalScroll(scroll).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(Modifier.weight(1f)) {
                        SlideRow("Sound", s.sound) { game.update(s.copy(sound = it)) }
                        SlideRow("Music", s.music) { game.update(s.copy(music = it)) }
                        SlideRow("Vibration", s.vibration) { game.update(s.copy(vibration = it)) }
                        SlideRow("Shake", s.shake) { game.update(s.copy(shake = it)) }
                    }
                    Column(Modifier.weight(1f)) {
                        // Asked "Start over?", the question has the column: below the other rows its "Keep it" fell off the plate.
                        if (!asking) SwitchRow("Left-handed layout", s.leftHanded) { game.update(s.copy(leftHanded = it)) }
                        // Not in a raid: the Coach reads it when the raid starts, and saving the profile while the gear is out of it would write an empty lockbox.
                        if (allowStartOver && !asking) SwitchRow("Hints", game.profile.hints) { game.setHints(it) }
                        if (!asking) ChoiceRow("HUD size", Settings.HUD_WORDS, s.hudSize) { game.update(s.copy(hudSize = it)) }
                        if (allowStartOver) Box(Modifier.padding(top = if (asking) 0.dp else 24.dp)) {
                            if (!asking) HoldRow("Start over", "Hold to start over", { asking = true }, onConfirm = null)
                            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Start over? The cottage, the stash and every mark are gone.", style = Type.Body)
                                HoldRow("Hold for 1.5 seconds", "Hold to start over", {}, onConfirm = { asking = false; onStartOver() })
                                com.blarkov.game.ui.theme.EnamelButton("Keep it", { asking = false }, Modifier.height(48.dp), texture = Tex.Steel)
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}

/** The label and its control share a line; when a large font leaves no room the control drops under the label instead of crushing it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RowShell(label: String, content: @Composable () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().heightIn(min = 56.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Type.Label)
        content()
    }
}

/** A brass slide on a tide line, five notches, 160 wide. Tap a notch or drag along. */
@Composable
fun SlideRow(label: String, value: Int, onChange: (Int) -> Unit) {
    val fb = LocalFeedback.current
    val cur by rememberUpdatedState(value)
    val density = LocalDensity.current
    RowShell(label) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Settings.NOTCH_WORDS[value.coerceIn(0, Settings.NOTCHES)], style = Type.Note.copy(color = Ink.PewterLight), modifier = Modifier.widthIn(min = 36.dp))
            Box(
                Modifier.size(160.dp, 48.dp)
                    .semantics { contentDescription = label; stateDescription = Settings.NOTCH_WORDS[value.coerceIn(0, Settings.NOTCHES)]; role = Role.Button
                        // A screen reader cannot drag: it steps the notches with its own volume gestures.
                        progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..Settings.NOTCHES.toFloat(), Settings.NOTCHES - 1)
                        setProgress { v -> onChange(v.roundToInt().coerceIn(0, Settings.NOTCHES)); true }
                    }
                    .pointerInput(Unit) {
                        fun at(x: Float): Int = ((x - 12.dp.toPx()) / (size.width - 24.dp.toPx()) * Settings.NOTCHES).roundToInt().coerceIn(0, Settings.NOTCHES)
                        detectTapGestures { p -> at(p.x).let { if (it != cur) { fb.tick(); onChange(it) } } }
                    }
                    .pointerInput(Unit) {
                        fun at(x: Float): Int = ((x - 12.dp.toPx()) / (size.width - 24.dp.toPx()) * Settings.NOTCHES).roundToInt().coerceIn(0, Settings.NOTCHES)
                        detectHorizontalDragGestures { change, _ -> at(change.position.x).let { if (it != cur) { fb.tick(); onChange(it) } } }
                    },
            ) {
                TideGauge(value / Settings.NOTCHES.toFloat(), Modifier.align(Alignment.Center).fillMaxWidth().height(12.dp).padding(horizontal = 12.dp), still = true)
                // The brass thumb rides the line.
                val x = with(density) { 12.dp.toPx() + (160.dp.toPx() - 24.dp.toPx()) * value / Settings.NOTCHES }
                Box(
                    Modifier.offset { androidx.compose.ui.unit.IntOffset((x - 8.dp.toPx()).roundToInt(), 8.dp.roundToPx()) }.size(16.dp, 32.dp).drawBehind {
                        drawRoundRect(Color(0xFFB08D3C), cornerRadius = CornerRadius(3.dp.toPx()))
                        drawRoundRect(Ink.Soot, cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(1.dp.toPx()))
                        drawLine(Ink.Soot, Offset(size.width / 2, 6.dp.toPx()), Offset(size.width / 2, size.height - 6.dp.toPx()), 1.5.dp.toPx())
                    },
                )
            }
        }
    }
}

/** Two halves that both show their word, so the state is never only a colour. */
@Composable
fun SwitchRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val fb = LocalFeedback.current
    RowShell(label) { TwoWay(listOf("Off", "On"), if (on) 1 else 0, label, thrown = { fb.latch(it == 1) }) { onChange(it == 1) } }
}

@Composable
fun ChoiceRow(label: String, words: List<String>, selected: Int, onChange: (Int) -> Unit) {
    RowShell(label) { TwoWay(words, selected, label, onChange = onChange) }
}

@Composable
private fun TwoWay(words: List<String>, selected: Int, label: String, thrown: ((Int) -> Unit)? = null, onChange: (Int) -> Unit) {
    val fb = LocalFeedback.current
    Row(Modifier.semantics { contentDescription = label; stateDescription = words[selected] }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for ((i, w) in words.withIndex()) com.blarkov.game.ui.theme.BrassTab(w, i == selected, { if (i != selected) { if (thrown != null) thrown(i) else fb.thunk(); onChange(i) } })
    }
}

/** Hold for 1.5 s with a tide line. [onConfirm] null means a plain press that only asks. */
@Composable
private fun HoldRow(label: String, description: String, onPress: () -> Unit, onConfirm: (() -> Unit)?) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    var frac by remember { mutableFloatStateOf(0f) }
    val confirm by rememberUpdatedState(onConfirm)
    LaunchedEffect(pressed) {
        if (confirm == null) return@LaunchedEffect
        if (!pressed) { frac = 0f; return@LaunchedEffect }
        // Counted from the frame clock, not animateTo: with Remove animations on, Compose finishes an animation at once, and the
        // hold is the safeguard, so it must still take its 1.5 s.
        val t0 = withFrameNanos { it }
        while (frac < 1f) withFrameNanos { frac = ((it - t0) / 1_000_000f / HOLD_MS).coerceAtMost(1f) }
        confirm?.invoke()
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Plate(
            Modifier.fillMaxWidth().height(56.dp).semantics { contentDescription = description; role = Role.Button }
                .clickable(interactionSource = src, indication = null) { if (confirm == null) onPress() },
            texture = Tex.Oxide, fixings = false, pressed = pressed, contentPadding = PaddingValues(horizontal = 14.dp),
        ) {
            Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.blarkov.game.ui.theme.Glyph("warning", size = 22.dp)
                Text(label, style = Type.Label)
            }
        }
        if (onConfirm != null) TideGauge(frac, Modifier.fillMaxWidth().height(10.dp), still = true)
    }
}
