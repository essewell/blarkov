package com.blarkov.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.blarkov.game.ui.theme.rememberReduceMotion
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A 2560 x 1440 picture laid on a screen: it fills the width and crops top and bottom only (docs/SCREENS.md 5).
 * Everything is in pixels of the screen; [bias] is where the crop sits (0.5 is the middle).
 */
class SceneFit(val screenW: Float, val screenH: Float, val bias: Float = 0.5f) {
    private val k = maxOf(screenW / HideoutArt.W, screenH / HideoutArt.H)
    val w = HideoutArt.W * k
    val h = HideoutArt.H * k
    val dx = (screenW - w) / 2f
    val dy = (screenH - h) * bias
    fun x(n: Float) = dx + n * w
    fun y(n: Float) = dy + n * h
    fun point(n: Offset) = Offset(x(n.x), y(n.y))
    fun box(b: FloatArray) = Rect(x(b[0]), y(b[1]), x(b[0] + b[2]), y(b[1] + b[3]))
}

/** Seconds since the screen opened, read inside a draw block so only the drawing repeats. Stays at 0 with Remove animations. */
@Composable
fun rememberClock(): androidx.compose.runtime.State<Float> {
    val reduce = rememberReduceMotion()
    val t = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reduce) {
        if (reduce) return@LaunchedEffect
        val t0 = withFrame0()
        while (true) androidx.compose.runtime.withFrameNanos { t.floatValue = (it - t0) / 1e9f }
    }
    return t
}

private suspend fun withFrame0(): Long = androidx.compose.runtime.withFrameNanos { it }

/** The flicker curves: all sums of slow sines, so there is nothing to seed and the same second looks the same. */
object Flicker {
    /** Firelight strength, 0.85 to 1. */
    fun fire(t: Float): Float {
        val s = 0.5f * sin(t * 7.3f) + 0.3f * sin(t * 13.1f + 1f) + 0.2f * sin(t * 23f + 2f)
        return (0.925f + 0.075f * s).coerceIn(0.85f, 1f)
    }

    /** How much black the lamp's flicker lays over the room, 0 to 0.06. */
    fun lamp(t: Float): Float {
        val s = 0.5f * sin(t * 5.1f) + 0.3f * sin(t * 11.7f + 0.5f) + 0.2f * sin(t * 2.3f)
        return (0.03f + 0.03f * s).coerceIn(0f, 0.06f)
    }

    /** Title drift: a sine of [seconds], -1 to 1. */
    fun drift(t: Float, seconds: Float = 24f): Float = sin(t / seconds * 2f * PI.toFloat())
}

private fun DrawScope.image(img: ImageBitmap, dst: Rect, alpha: Float = 1f, filter: ColorFilter? = null, blend: BlendMode = BlendMode.SrcOver) {
    drawImage(
        img, dstOffset = IntOffset(dst.left.roundToInt(), dst.top.roundToInt()),
        dstSize = IntSize(dst.width.roundToInt().coerceAtLeast(1), dst.height.roundToInt().coerceAtLeast(1)),
        alpha = alpha, colorFilter = filter, blendMode = blend,
    )
}

/** The cottage: the baked room, the fire flickering on top, and the lamp's flicker over everything but the window. */
@Composable
fun HideoutScene(baked: HideoutArt.Baked?, zoom: Float, pivot: Offset, modifier: Modifier = Modifier, bias: Float = 0.5f) {
    val clock = rememberClock()
    Canvas(modifier.fillMaxSize()) {
        drawRect(Color.Black)
        val b = baked ?: return@Canvas
        val fit = SceneFit(size.width, size.height, bias)
        val px = pivot.let { Offset(fit.x(it.x), fit.y(it.y)) }
        scale(zoom, zoom, if (zoom == 1f) Offset.Zero else px) {
            image(b.scene, Rect(fit.dx, fit.dy, fit.dx + fit.w, fit.dy + fit.h))
            val t = clock.value
            if (b.fire != null && b.fireAt != null) image(b.fire, fit.box(b.fireAt), alpha = Flicker.fire(t), blend = BlendMode.Plus)
            val win = fit.box(b.meta.window)
            clipRect(win.left, win.top, win.right, win.bottom, ClipOp.Difference) {
                drawRect(Color.Black.copy(alpha = Flicker.lamp(t)))
            }
        }
    }
}

/** The title: far, hall, mist, front, drifting very slowly (docs/SCREENS.md 5). The drift is in dp. */
@Composable
fun TitleScene(far: ImageBitmap?, hall: ImageBitmap?, front: ImageBitmap?, mist: ImageBitmap?, at: Pair<FloatArray, FloatArray>?, modifier: Modifier = Modifier) {
    val clock = rememberClock()
    Canvas(modifier.fillMaxSize()) {
        drawRect(Color.Black)
        val fit = SceneFit(size.width, size.height)
        val dp = density
        val t = clock.value
        val d = Flicker.drift(t)
        far?.let { image(it, Rect(fit.dx, fit.dy, fit.dx + fit.w, fit.dy + fit.h)) }
        if (hall != null && at != null) {
            val r = fit.box(at.first)
            image(hall, r.translate(-d * 4f * dp, 0f))
        }
        if (mist != null) {
            // Alpha only: tinted, half strength, as wide as the screen at 46% of the height, sliding and wrapping.
            val top = fit.y(0.46f)
            val hh = fit.h * 330f / HideoutArt.H
            val slide = (t * 1.5f * dp) % fit.w
            val tint = ColorFilter.tint(Color(0xFFA9A890), BlendMode.SrcIn)
            for (i in -1..1) image(mist, Rect(fit.dx - slide + i * fit.w, top, fit.dx - slide + (i + 1) * fit.w, top + hh), alpha = 0.5f, filter = tint)
        }
        if (front != null && at != null) {
            val r = fit.box(at.second)
            val cx = size.width / 2f
            val wide = Rect(cx + (r.left - cx) * 1.03f, r.top, cx + (r.right - cx) * 1.03f, r.bottom)
            image(front, wide.translate(-d * 10f * dp, 0f))
        }
    }
}
