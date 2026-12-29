package com.velocitrack.app.ui.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velocitrack.app.ui.theme.DataVizColors
import kotlin.math.abs

/** Fills bottom-up like a thermometer; shared by [SpeedBar] and [BrakeBar] so both read the same way. */
@Composable
private fun VerticalFillBar(
    value: Float,
    maxValue: Float,
    unitLabel: String,
    gradientColors: List<Color>,
    valueText: String,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = DataVizColors.ChartMutedInk

    Canvas(modifier = modifier.width(56.dp).fillMaxHeight()) {
        val corner = CornerRadius(size.width / 2.2f)
        val trackTopLeft = Offset(0f, 0f)
        val trackSize = Size(size.width, size.height)

        drawRoundRect(color = DataVizColors.ChartTrackDark, topLeft = trackTopLeft, size = trackSize, cornerRadius = corner)

        val fraction = (value / maxValue).coerceIn(0f, 1f)
        val fillHeight = size.height * fraction
        val gradient = Brush.verticalGradient(colors = gradientColors, startY = 0f, endY = size.height)
        if (fillHeight > 0f) {
            drawRoundRect(
                brush = gradient,
                topLeft = Offset(0f, size.height - fillHeight),
                size = Size(size.width, fillHeight),
                cornerRadius = corner,
            )
        }

        drawRoundRect(color = muted, topLeft = trackTopLeft, size = trackSize, cornerRadius = corner, style = Stroke(width = 2f))

        val text = textMeasurer.measure(valueText, TextStyle(color = onSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold))
        drawText(
            text,
            topLeft = Offset((size.width - text.size.width) / 2f, size.height - fillHeight.coerceAtLeast(28.dp.toPx()) + 4.dp.toPx()),
        )

        val unitText = textMeasurer.measure(unitLabel, TextStyle(color = muted, fontSize = 10.sp))
        drawText(unitText, topLeft = Offset((size.width - unitText.size.width) / 2f, 6.dp.toPx()))
    }
}

/**
 * Speed is a plain magnitude, not a safe/dangerous state, so it gets the
 * one-hue sequential ramp rather than the lean gauge's status colors — a
 * fast highway cruise shouldn't read as "critical" the way a deep lean does.
 */
@Composable
fun SpeedBar(speedKmh: Float, modifier: Modifier = Modifier) {
    VerticalFillBar(
        value = speedKmh,
        maxValue = 200f,
        unitLabel = "km/h",
        gradientColors = listOf(DataVizColors.SequentialBlueVivid, DataVizColors.SequentialBlueMid, DataVizColors.SequentialBlueDim),
        valueText = "${speedKmh.toInt()}",
        modifier = modifier,
    )
}

/** Braking force, own red ramp (distinct from the lean gauge's status red) so a full bar doesn't impersonate "danger." */
@Composable
fun BrakeBar(brakeG: Float, modifier: Modifier = Modifier) {
    VerticalFillBar(
        value = abs(brakeG),
        maxValue = 2f,
        unitLabel = "G",
        gradientColors = listOf(DataVizColors.SequentialRedVivid, DataVizColors.SequentialRedMid, DataVizColors.SequentialRedDim),
        valueText = "%.1f".format(abs(brakeG)),
        modifier = modifier,
    )
}
