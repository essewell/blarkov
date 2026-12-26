package com.blarkov.game.raid

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.draw.alpha
import com.blarkov.game.core.Mood
import com.blarkov.game.ui.DeployInfo
import com.blarkov.game.ui.ScenicCard
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.TideGauge
import com.blarkov.game.ui.theme.Type
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.blarkov.game.ui.ChartScreen
import com.blarkov.game.ui.GameState
import com.blarkov.game.ui.SettingsPlate
import com.blarkov.game.ui.theme.rememberReduceMotion
import kotlinx.coroutines.delay

private enum class Over { NONE, PAUSE, SETTINGS, CHART }

/** Text in the raid grows with the system font size only up to this much: a key must never outgrow its plate. */
private const val MAX_FONT_SCALE = 1.15f
private const val COVER_FADE_MS = 400
private const val LOAD_POLL_MS = 100L

/** The mood card, held until the first frame is drawn. Its tide is the renderer's own count of sprite pages and chunks that are up. */
@Composable
private fun LoadingCard(mood: Mood, session: RaidSession, modifier: Modifier) {
    var frac by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(session) { while (true) { frac = session.loadFrac; delay(LOAD_POLL_MS) } }
    val rise by animateFloatAsState(frac, tween(LOAD_POLL_MS.toInt() * 2), label = "rise")
    // Taps must not fall through to the raid underneath.
    ScenicCard(mood, mood.title, DeployInfo.moodLine(mood), "The marsh is being laid out.", modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }, gauge = rise)
}

/**
 * The in-raid screen: the game view, the two sticks and the HUD (docs/SCREENS.md 11), the loot panel (12), the chart (13)
 * and the pause plate (14). The picture is the renderer's; everything else is drawn here. Back opens the pause plate.
 */
@Composable
fun RaidScreen(session: RaidSession, game: GameState, onBroken: () -> Unit = {}) {
    val hud by session.hud.collectAsState()
    val loot by session.loot.collectAsState()
    val settings = game.settings
    var over by remember { mutableStateOf(Over.NONE) }
    var faded by remember { mutableStateOf(false) }
    val lastTouch = remember { longArrayOf(System.nanoTime()) }
    val live = HudRules.live(hud)
    val reduce = rememberReduceMotion()

    // The pause plate stands the raid still. Whatever happens to this screen, the raid is let go again.
    val context = androidx.compose.ui.platform.LocalContext.current
    val debuggable = remember { context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 }
    // Debug builds say what the raid is doing, so a drill on the test phone can check it from logcat (tag BlarkovRaid).
    fun note(what: String) { if (debuggable) android.util.Log.i("BlarkovRaid", what) }
    LaunchedEffect(over) {
        note("over=$over")
        session.paused = over == Over.PAUSE || over == Over.SETTINGS
        session.covered = over == Over.CHART
        // However the player comes back to the raid (the key, Back, the start of it), the sound comes back with them.
        if (over == Over.NONE) com.blarkov.game.audio.AudioEngine.get(context.applicationContext).retakeFocus()
    }
    DisposableEffect(session) { onDispose { session.paused = false; session.covered = false } }
    // A call, another player's sound or pulled headphones take the sound away: the raid stands still until the player lets it go.
    val liveNow by rememberUpdatedState(live)
    DisposableEffect(Unit) {
        val engine = com.blarkov.game.audio.AudioEngine.get(context.applicationContext)
        engine.onInterrupt = { if (liveNow && over != Over.SETTINGS) over = Over.PAUSE }
        onDispose { engine.onInterrupt = null }
    }
    // Coming back to the app finds the raid standing still, not a fight already going on.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { note("stopped"); if (HudRules.live(session.hud.value)) { over = Over.PAUSE; session.paused = true } }
    // The same when something else takes the window while the raid stays visible: the notification shade, a system dialog, the other half of a split screen.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) { note("focused=$focused"); if (!focused && over != Over.SETTINGS && HudRules.live(session.hud.value)) over = Over.PAUSE }
    // Keys sink to 75% after four quiet seconds, never under fire; any touch brings them back in one frame.
    val latest by rememberUpdatedState(hud)
    LaunchedEffect(Unit) {
        while (true) {
            delay(250)
            val idle = (System.nanoTime() - lastTouch[0]) / 1_000_000L
            val should = HudRules.keysFade(idle, latest)
            if (should != faded) faded = should
        }
    }

    BackHandler {
        when {
            over == Over.SETTINGS -> over = Over.PAUSE
            over != Over.NONE -> over = Over.NONE
            loot != null -> session.send(Cmd.CloseLoot)
            live -> over = Over.PAUSE
        }
    }

    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(MAX_FONT_SCALE))) {
        run {
            Box(
                Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) { awaitPointerEvent(PointerEventPass.Initial); lastTouch[0] = System.nanoTime(); if (faded) faded = false }
                    }
                },
            ) {
                AndroidView(factory = { ctx -> RaidView(ctx, session, onBroken) }, modifier = Modifier.fillMaxSize(), update = { it.keepScreenOn = over == Over.NONE || over == Over.CHART })
                // The map takes a few seconds to build. Until the first frame the deploy screen's card stays up, so it never looks like a crash.
                val cover by animateFloatAsState(if (hud.ready) 0f else 1f, tween(if (reduce) 0 else COVER_FADE_MS), label = "cover")
                if (cover > 0f) LoadingCard(game.lastMood, session, Modifier.alpha(cover))

                if (live) {
                    // Sticks first, so the keys sit on top and take their own touches. The thumb that aims is the one you write with.
                    val moveSide = if (settings.leftHanded) Alignment.CenterEnd else Alignment.CenterStart
                    val aimSide = if (settings.leftHanded) Alignment.CenterStart else Alignment.CenterEnd
                    Stick(Modifier.align(moveSide).fillMaxHeight().fillMaxWidth(HudRules.SIDE_FRACTION), fire = false) { x, y, _ ->
                        session.input.moveX = x; session.input.moveY = y
                    }
                    Stick(Modifier.align(aimSide).fillMaxHeight().fillMaxWidth(HudRules.SIDE_FRACTION), fire = true) { x, y, firing ->
                        session.input.aimX = x; session.input.aimY = y; session.input.stickFire = firing
                    }
                }

                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    AnimatedVisibility(live, enter = fadeIn(tween(if (reduce) 0 else 400)), exit = fadeOut(tween(if (reduce) 0 else 300))) {
                        RaidHud(
                            hud, session, settings, faded, lootOpen = loot != null,
                            onPause = { over = Over.PAUSE }, onChart = { over = Over.CHART },
                        )
                    }
                }

                loot?.let { LootPanel(it, session, hud) }

                when (over) {
                    Over.CHART -> {
                        ChartScreen(game, onClose = { over = Over.NONE })
                        // The raid goes on under the chart: the clock stays on top of it.
                        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
                            Box(Modifier.align(Alignment.TopEnd)) { RaidClock(hud) }
                        }
                    }
                    Over.PAUSE -> PausePlate(hud, onGo = { over = Over.NONE }, onSettings = { over = Over.SETTINGS }, onLeave = { over = Over.NONE; session.abandon() })
                    Over.SETTINGS -> SettingsPlate(game, onClose = { over = Over.PAUSE }, onStartOver = {}, allowStartOver = false)
                    Over.NONE -> {}
                }
            }
        }
    }
}
