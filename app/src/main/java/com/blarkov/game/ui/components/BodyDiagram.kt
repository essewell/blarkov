package com.blarkov.game.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.blarkov.game.config.ColorPalette
import com.blarkov.game.config.GameConfig
import com.blarkov.game.data.models.BodyPart
import com.blarkov.game.ui.theme.BlarkovTheme

/**
 * Body part health diagram for the HUD.
 * Draws an anatomical outline with each part colored by HP %.
 * Size: 60x90dp as specified.
 */
@Composable
fun BodyDiagram(
    headHp: Float = 1f,
    thoraxHp: Float = 1f,
    stomachHp: Float = 1f,
    leftArmHp: Float = 1f,
    rightArmHp: Float = 1f,
    leftLegHp: Float = 1f,
    rightLegHp: Float = 1f,
    modifier: Modifier = Modifier
) {
    val w = GameConfig.BODY_DIAGRAM_WIDTH_DP.dp
    val h = GameConfig.BODY_DIAGRAM_HEIGHT_DP.dp

    Canvas(modifier = modifier.size(w, h)) {
        val cw = size.width
        val ch = size.height
        val outlinePaint = Paint().apply {
            color = ColorPalette.TAN_TEXT
            alpha = 0.6f
            strokeWidth = 1f
            style = PaintingStyle.Stroke
        }

        // Head (oval at top)
        val headColor = hpColor(headHp)
        drawHead(cw * 0.5f, ch * 0.12f, cw * 0.18f, ch * 0.12f, headColor, outlinePaint)

        // Thorax (trapezoid below head)
        val thoraxColor = hpColor(thoraxHp)
        drawThorax(cw * 0.5f, ch * 0.28f, cw * 0.35f, ch * 0.22f, thoraxColor, outlinePaint)

        // Stomach (rectangle below thorax)
        val stomachColor = hpColor(stomachHp)
        drawStomach(cw * 0.5f, ch * 0.5f, cw * 0.28f, ch * 0.14f, stomachColor, outlinePaint)

        // Left Arm (angled outward)
        val leftArmColor = hpColor(leftArmHp)
        drawArm(cw * 0.15f, ch * 0.28f, cw * 0.1f, ch * 0.3f, leftArmColor, outlinePaint, isLeft = true)

        // Right Arm
        val rightArmColor = hpColor(rightArmHp)
        drawArm(cw * 0.85f, ch * 0.28f, cw * 0.1f, ch * 0.3f, rightArmColor, outlinePaint, isLeft = false)

        // Left Leg
        val leftLegColor = hpColor(leftLegHp)
        drawLeg(cw * 0.38f, ch * 0.72f, cw * 0.12f, ch * 0.25f, leftLegColor, outlinePaint)

        // Right Leg
        val rightLegColor = hpColor(rightLegHp)
        drawLeg(cw * 0.62f, ch * 0.72f, cw * 0.12f, ch * 0.25f, rightLegColor, outlinePaint)
    }
}

private fun DrawScope.drawHead(cx: Float, cy: Float, rw: Float, rh: Float, color: Color, outline: Paint) {
    drawOval(
        topLeft = Offset(cx - rw, cy - rh),
        size = androidx.compose.ui.geometry.Size(rw * 2f, rh * 2f),
        color = color
    )
    drawOval(
        topLeft = Offset(cx - rw, cy - rh),
        size = androidx.compose.ui.geometry.Size(rw * 2f, rh * 2f),
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f),
        color = outline.color.copy(alpha = outline.alpha)
    )
    if (color == ColorPalette.HEALTH_BLACK) {
        // Draw X for blacked
        drawLine(Color.Red, Offset(cx - rw * 0.5f, cy - rh * 0.5f), Offset(cx + rw * 0.5f, cy + rh * 0.5f), strokeWidth = 2f)
        drawLine(Color.Red, Offset(cx + rw * 0.5f, cy - rh * 0.5f), Offset(cx - rw * 0.5f, cy + rh * 0.5f), strokeWidth = 2f)
    }
}

private fun DrawScope.drawThorax(cx: Float, cy: Float, w: Float, h: Float, color: Color, outline: Paint) {
    val path = Path().apply {
        moveTo(cx - w * 0.7f, cy - h * 0.3f)
        lineTo(cx + w * 0.7f, cy - h * 0.3f)
        lineTo(cx + w * 0.8f, cy + h * 0.7f)
        lineTo(cx - w * 0.8f, cy + h * 0.7f)
        close()
    }
    drawPath(path, color)
    drawPath(path, color = outline.color.copy(alpha = outline.alpha), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f))
}

private fun DrawScope.drawStomach(cx: Float, cy: Float, w: Float, h: Float, color: Color, outline: Paint) {
    drawRect(
        color = color,
        topLeft = Offset(cx - w * 0.5f, cy - h * 0.5f),
        size = androidx.compose.ui.geometry.Size(w, h)
    )
    drawRect(
        color = outline.color.copy(alpha = outline.alpha),
        topLeft = Offset(cx - w * 0.5f, cy - h * 0.5f),
        size = androidx.compose.ui.geometry.Size(w, h),
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f)
    )
}

private fun DrawScope.drawArm(cx: Float, cy: Float, w: Float, h: Float, color: Color, outline: Paint, isLeft: Boolean) {
    val angle = if (isLeft) 20f else -20f
    val path = Path().apply {
        val rad = Math.toRadians(angle.toDouble())
        val cos = kotlin.math.cos(rad).toFloat()
        val sin = kotlin.math.sin(rad).toFloat()
        moveTo(cx - w * 0.3f, cy - h * 0.4f)
        lineTo(cx + w * 0.3f, cy - h * 0.4f)
        lineTo(cx + w * cos, cy + h * sin)
        lineTo(cx - w * 0.1f, cy + h * sin)
        close()
    }
    drawPath(path, color)
    drawPath(path, color = outline.color.copy(alpha = outline.alpha), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f))
}

private fun DrawScope.drawLeg(cx: Float, cy: Float, w: Float, h: Float, color: Color, outline: Paint) {
    drawRect(
        color = color,
        topLeft = Offset(cx - w * 0.5f, cy - h * 0.4f),
        size = androidx.compose.ui.geometry.Size(w, h)
    )
    drawRect(
        color = outline.color.copy(alpha = outline.alpha),
        topLeft = Offset(cx - w * 0.5f, cy - h * 0.4f),
        size = androidx.compose.ui.geometry.Size(w, h),
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f)
    )
}

/** Get color based on HP fraction. */
private fun hpColor(fraction: Float): Color = when {
    fraction <= 0f -> ColorPalette.HEALTH_BLACK
    fraction < 0.25f -> ColorPalette.HEALTH_RED
    fraction < 0.5f -> ColorPalette.HEALTH_ORANGE
    fraction < 0.75f -> ColorPalette.HEALTH_YELLOW
    else -> ColorPalette.HEALTH_GREEN
}

@Preview
@Composable
fun BodyDiagramPreview() {
    BlarkovTheme {
        BodyDiagram(
            headHp = 1f, thoraxHp = 0.8f, stomachHp = 0.5f,
            leftArmHp = 0.3f, rightArmHp = 0f, leftLegHp = 1f, rightLegHp = 0.6f
        )
    }
}
