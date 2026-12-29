package com.velocitrack.app.ui.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.velocitrack.app.ui.theme.DataVizColors
import kotlin.math.abs
import kotlin.math.min

private const val GAUGE_MAX_DEG = 60f
const val GAUGE_ASPECT = 1.6f

private fun statusColorFor(absDeg: Float): Color =
    DataVizColors.statusColorForFraction(absDeg.coerceIn(0f, GAUGE_MAX_DEG) / GAUGE_MAX_DEG)

/**
 * Radial progress, not a needle: the arc on the active side grows toward the
 * current lean angle, and its color at each point is fixed by position
 * (green near 0, red near 60) — so a shallow lean shows a short green arc, a
 * deep one a long arc reaching into orange/red. MAX DX/MAX SX stay visible
 * as thin ticks at their own angle (requirement #3), and the current value
 * is one big centered number rather than a ring of tick labels.
 */
@Composable
fun LeanGauge(
    currentAngleDeg: Float,
    maxRightDeg: Float,
    maxLeftDeg: Float,
    modifier: Modifier = Modifier,
) {
    val trackColor = DataVizColors.ChartTrackDark
    val textMeasurer = rememberTextMeasurer()
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = DataVizColors.ChartMutedInk

    // Only the ±60° top arc is drawn, so the box is wider than tall and the pivot sits low.
    Canvas(modifier = modifier.aspectRatio(GAUGE_ASPECT)) {
        val radius = min(size.width * 0.44f, size.height * 0.72f)
        val center = Offset(size.width / 2f, radius * 1.12f)
        val strokeWidth = radius * 0.16f
        val arcBounds = Size(radius * 2f, radius * 2f)
        val arcTopLeft = Offset(center.x - radius, center.y - radius)
        val stroke = Stroke(width = strokeWidth, cap = androidx.compose.ui.graphics.StrokeCap.Round)

        // Background tracks, both sides, full range — always-visible context.
        drawArc(color = trackColor, startAngle = -90f, sweepAngle = GAUGE_MAX_DEG, useCenter = false, topLeft = arcTopLeft, size = arcBounds, style = stroke)
        drawArc(color = trackColor, startAngle = -90f, sweepAngle = -GAUGE_MAX_DEG, useCenter = false, topLeft = arcTopLeft, size = arcBounds, style = stroke)

        // Active fill: many short solid segments so color tracks position, not a rescaled brush.
        val side = if (currentAngleDeg >= 0f) 1f else -1f
        val fillDeg = abs(currentAngleDeg).coerceIn(0f, GAUGE_MAX_DEG)
        var d = 0f
        val step = 1.5f
        while (d < fillDeg) {
            val segEnd = (d + step).coerceAtMost(fillDeg)
            drawArc(
                color = statusColorFor((d + segEnd) / 2f),
                startAngle = -90f + side * d,
                sweepAngle = side * (segEnd - d),
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcBounds,
                style = stroke,
            )
            d += step
        }

        // Permanent MAX DX/MAX SX ticks (requirement #3).
        listOf(maxRightDeg.coerceIn(0f, GAUGE_MAX_DEG) to 1f, maxLeftDeg.coerceIn(0f, GAUGE_MAX_DEG) to -1f).forEach { (maxDeg, s) ->
            if (maxDeg > 0.5f) {
                val angleRad = Math.toRadians((-90f + s * maxDeg).toDouble())
                val p1 = Offset(
                    center.x + (radius - strokeWidth).toFloat() * kotlin.math.cos(angleRad).toFloat(),
                    center.y + (radius - strokeWidth).toFloat() * kotlin.math.sin(angleRad).toFloat(),
                )
                val p2 = Offset(
                    center.x + (radius + strokeWidth).toFloat() * kotlin.math.cos(angleRad).toFloat(),
                    center.y + (radius + strokeWidth).toFloat() * kotlin.math.sin(angleRad).toFloat(),
                )
                drawLine(color = onSurface, start = p1, end = p2, strokeWidth = 4.dp.toPx())
            }
        }

        // One big centered number instead of a ring of tick labels.
        val valueText = textMeasurer.measure(
            "${abs(currentAngleDeg).toInt()}°",
            TextStyle(color = onSurface, fontSize = (radius * 0.34f).toSp(), fontWeight = FontWeight.Bold),
        )
        drawText(valueText, topLeft = Offset(center.x - valueText.size.width / 2f, center.y - valueText.size.height * 0.8f))

        val sideLabel = textMeasurer.measure(
            if (abs(currentAngleDeg) < 1f) "" else if (currentAngleDeg > 0f) "DX" else "SX",
            TextStyle(color = muted, fontSize = (radius * 0.11f).toSp()),
        )
        drawText(
            sideLabel,
            topLeft = Offset(center.x - sideLabel.size.width / 2f, center.y + valueText.size.height * 0.2f),
        )
    }
}
