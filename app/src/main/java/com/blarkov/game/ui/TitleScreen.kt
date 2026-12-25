package com.blarkov.game.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.Profile
import com.blarkov.game.ui.theme.EnamelButton
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.PaperPlate
import com.blarkov.game.ui.theme.Paper
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.Tex
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.UiArt
import com.blarkov.game.ui.theme.arrives
import com.blarkov.game.ui.theme.rememberReduceMotion
import com.blarkov.game.ui.theme.rememberUiBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset

/** "Level 4. Out of Brackwater 11 times." Before the first raid there is nothing to count yet. */
fun saveLine(p: Profile): String = when {
    p.raids == 0 -> "Nothing in the ledger yet."
    // Going in is not coming out: only raids that ended well count.
    p.survived == 0 -> "Level ${p.level}. Not out of Brackwater yet."
    p.survived == 1 -> "Level ${p.level}. Out of Brackwater once."
    else -> "Level ${p.level}. Out of Brackwater ${p.survived} times."
}

@Composable
fun TitleScreen(game: GameState, onPlay: () -> Unit, onSettings: () -> Unit, onCredits: () -> Unit) {
    game.rev
    val ctx = LocalContext.current
    val far = rememberUiBitmap("ui/title_far.webp")
    val hall = rememberUiBitmap("ui/title_hall.webp")
    val front = rememberUiBitmap("ui/title_front.webp")
    val mist = rememberUiBitmap("ui/mist.webp")
    val wordmark = rememberUiBitmap("ui/wordmark.webp")
    val boxes by produceState<Pair<FloatArray, FloatArray>?>(null) {
        value = withContext(Dispatchers.IO) {
            UiArt.json(ctx, "ui/title.json")?.let { j ->
                fun a(k: String) = j.getJSONArray(k).let { arr -> FloatArray(arr.length()) { arr.getDouble(it).toFloat() } }
                a("hall") to a("front")
            }
        }
    }
    val reduce = rememberReduceMotion()
    // The primary arrives 600 ms after the picture; a tap anywhere before that brings it at once.
    var ready by remember { mutableStateOf(reduce) }
    LaunchedEffect(Unit) { if (!ready) { delay(600); ready = true } }
    var credits by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { ready = true }) {
        TitleScene(far, hall, front, mist, boxes)
        SafeFrame {
            wordmark?.let { Image(it, "Blarkov", Modifier.align(Alignment.TopStart).padding(top = 12.dp).size(264.dp, 82.dp)) }
            Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LabelledKey("settings", "Settings", onSettings)
                LabelledKey("seal", "Credits", onCredits)
            }
            Column(Modifier.align(Alignment.BottomStart), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (game.cutShort) Box(Modifier.arrives()) {
                    PaperPlate(Modifier.width(300.dp), turn = -0.5f) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (game.cutShortReturned) "The last raid was cut short. Gravik fished your things out." else "The last raid was cut short. What you carried is lost.", style = Paper.Body)
                            EnamelButton("Understood", { game.cutShortSeen() }, Modifier.align(Alignment.End))
                        }
                    }
                }
                Text(saveLine(game.profile), style = Type.Body.copy(shadow = Shadow(Color.Black, Offset(0f, 2f), 6f)))
            }
            if (ready) Box(Modifier.align(Alignment.BottomEnd).arrives()) {
                EnamelButton(if (game.profile.raids == 0) "Go in" else "Go to the cottage", onPlay, Modifier.size(208.dp, 56.dp), primary = true)
            }
        }
    }
}

/** A 48 key with its word beneath it, upper right of the title. */
@Composable
private fun LabelledKey(glyph: String, word: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconKey(glyph, word, onClick)
        Text(word, style = Type.Small.copy(shadow = Shadow(Color.Black, Offset(0f, 2f), 6f)), modifier = Modifier.padding(top = 2.dp))
    }
}

/** One sheet of paper, 420 wide, centred, scrolling. The licence texts are the files in `assets/licenses`, as CREDITS.md says. */
@Composable
fun CreditsSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    val licences = remember { listOf("OFL-SofiaSans.txt", "Apache-2.0.txt").map { name -> context.assets.open("licenses/$name").bufferedReader().use { it.readText() } } }
    PaperSheetCentre(onClose, 420.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.height(280.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Blarkov", style = Paper.Title)
                Text("A shooter for the phone, played offline. Every picture, sound and piece of music was made by the scripts in the game's own repository: nothing was drawn, recorded or taken from another game or from a library of sounds or pictures.", style = Paper.Body)
                Text("Type", style = Paper.Label)
                Text("Sofia Sans Semi Condensed and Extra Condensed, copyright 2019 The Sofia Sans Project Authors. SIL Open Font License 1.1, unmodified. Full text below.", style = Paper.Body)
                Text("Code", style = Paper.Label)
                Text("Kotlin, kotlinx.coroutines and kotlinx.serialization, AndroidX (core, lifecycle, activity) and Jetpack Compose with Material 3. Apache License 2.0, full text below.", style = Paper.Body)
                Text("Made with", style = Paper.Label)
                Text("Blender, Python with NumPy, SciPy and Pillow, and FFmpeg with libvorbis. They made the game and are not in it.", style = Paper.Body)
                Text("Brackwater, the cottage and everyone in them are invented. If you know them, that is the lock keeper's doing.", style = Paper.Small)
                Text("Licences", style = Paper.Label)
                for (text in licences) Text(text.trim(), style = Paper.Small)
            }
            EnamelButton("Close", onClose, Modifier.align(Alignment.End))
        }
    }
}

/** Paper in the middle of the screen with the room dimmed behind it. */
@Composable
fun PaperSheetCentre(onDismiss: () -> Unit, width: androidx.compose.ui.unit.Dp, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.arrives().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}) {
            PaperPlate(Modifier.width(width), contentPadding = PaddingValues(16.dp), content = content)
        }
    }
}
