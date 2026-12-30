package com.blarkov.game.ui.theme

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.blarkov.game.R

/** Art bible section 9. Signal is for extraction and the one primary action only; Arterial is for injury only. */
object Ink {
    val Bottle = Color(0xFF1F4A40)
    val BottleDeep = Color(0xFF143229)
    val Chalk = Color(0xFFE4E6DF)
    val Pewter = Color(0xFF8B9293)
    /** Pewter for text on dark plates: 3.4 to 1 became 5.6 to 1. Pewter itself stays for rules and borders. */
    val PewterLight = Color(0xFFB4BABA)
    val Oxide = Color(0xFF8A4B35)
    /** Oxide for text on dark plates: Oxide itself is 1.5 to 1 there. Surfaces stay Oxide. */
    val OxideLight = Color(0xFFE8A184)
    val Signal = Color(0xFFD8D23A)
    val Arterial = Color(0xFF9E1B1E)
    val Steel = Color(0xFF3B4244)
    val SteelDark = Color(0xFF22282A)
    val Soot = Color(0xFF14181A)
    val Tide = Color(0xFF5E8794)
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun sofia(res: Int, w: Int) = Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

/** Extra Condensed for plate headings and numbers, Semi Condensed for everything else. */
object Face {
    val Display = FontFamily(sofia(R.font.sofia_sans_extra_condensed, 700), sofia(R.font.sofia_sans_extra_condensed, 800))
    val Text = FontFamily(sofia(R.font.sofia_sans_semi_condensed, 400), sofia(R.font.sofia_sans_semi_condensed, 600), sofia(R.font.sofia_sans_semi_condensed, 700))
}

/** Tabular figures so counters and the clock do not jitter. */
private const val TNUM = "tnum"

object Type {
    val Heading = TextStyle(textDirection = TextDirection.Ltr, fontFamily = Face.Display, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 26.sp, color = Ink.Chalk)
    val Title = TextStyle(textDirection = TextDirection.Ltr, fontFamily = Face.Display, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 20.sp, color = Ink.Chalk)
    val Number = TextStyle(textDirection = TextDirection.Ltr, fontFamily = Face.Display, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 28.sp, color = Ink.Chalk, fontFeatureSettings = TNUM)
    val Body = TextStyle(textDirection = TextDirection.Ltr, fontFamily = Face.Text, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 18.sp, color = Ink.Chalk, fontFeatureSettings = TNUM)
    val Label = TextStyle(textDirection = TextDirection.Ltr, fontFamily = Face.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 16.sp, color = Ink.Chalk, fontFeatureSettings = TNUM)
    /** Smallest size anywhere in the raid: 12 sp. */
    val Small = TextStyle(textDirection = TextDirection.Ltr, fontFamily = Face.Text, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 14.sp, color = Ink.Chalk, fontFeatureSettings = TNUM)
    /** Notes and secondary lines in menus: 14 sp, the art bible minimum there. The HUD keeps [Small]. */
    val Note = TextStyle(textDirection = TextDirection.Ltr, fontFamily = Face.Text, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 16.sp, color = Ink.Chalk, fontFeatureSettings = TNUM)
    val Tag = TextStyle(textDirection = TextDirection.Ltr, fontFamily = Face.Display, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 12.sp, color = Ink.Chalk, fontFeatureSettings = TNUM)
}

/**
 * Sound and haptic hooks; the audio lane fills them in (UiSounds), the defaults do nothing.
 * [tick] a press, [thunk] a plate arriving or a key taken, [rustle] paper or cloth, [stamp] a stamp (`deploy`, `extract` or `dead`),
 * [hammer] a build, [buy] and [sell] marks moving, [deny] a refusal, [tag] a price tag marked, [leave] a slip put away,
 * [latch] a switch thrown, [pick] and [drop] an item taken or left (by catalog id), [progress] the scratch of work under way.
 */
@Immutable
class Feedback(
    val tick: () -> Unit = {}, val thunk: () -> Unit = {}, val rustle: () -> Unit = {},
    val stamp: (String) -> Unit = {}, val hammer: () -> Unit = {}, val buy: () -> Unit = {}, val sell: () -> Unit = {},
    val deny: () -> Unit = {}, val tag: () -> Unit = {}, val leave: () -> Unit = {}, val latch: (Boolean) -> Unit = {},
    val pick: (String) -> Unit = {}, val drop: (String) -> Unit = {}, val progress: (Boolean) -> Unit = {},
)

val LocalFeedback = compositionLocalOf { Feedback() }

/** With [vibrate] the platform's touch feedback is used as a fallback; the game turns it off because [Feedback.tick] already vibrates, and obeys the Vibration setting. */
@Composable
fun ProvideFeedback(extra: Feedback = Feedback(), vibrate: Boolean = true, content: @Composable () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val fb = remember(extra, haptic, vibrate) {
        Feedback(
            tick = { if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); extra.tick() },
            thunk = { if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress); extra.thunk() },
            rustle = extra.rustle,
            stamp = { kind -> if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress); extra.stamp(kind) },
            hammer = extra.hammer, buy = extra.buy, sell = extra.sell, deny = extra.deny, tag = extra.tag, leave = extra.leave,
            latch = extra.latch, pick = extra.pick, drop = extra.drop, progress = extra.progress,
        )
    }
    CompositionLocalProvider(LocalFeedback provides fb, content = content)
}

/** True when the system Remove animations switch is on (animator scale 0). */
@Composable
fun rememberReduceMotion(): Boolean {
    val ctx = LocalContext.current
    fun off() = Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var reduce by remember { mutableStateOf(off()) }
    // The switch lives in system settings, so it can only change while the game is in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { reduce = off() }
    return reduce
}
