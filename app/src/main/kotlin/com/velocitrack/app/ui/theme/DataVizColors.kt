package com.velocitrack.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * Validated status/sequential ramp (dataviz skill), not hand-picked: lean
 * angle is a state (safe -> critical) so it gets the fixed status scale;
 * speed is a plain magnitude so it gets the one-hue sequential blue ramp.
 * Same hex values in light and dark — both already clear 3:1 on the dark
 * chart surface these gauges render on.
 */
object DataVizColors {
    val StatusGood = Color(0xFF0CA30C)
    val StatusWarning = Color(0xFFFAB219)
    val StatusSerious = Color(0xFFEC835A)
    val StatusCritical = Color(0xFFD03B3B)

    // Sequential blue, dim->vivid: on a dark surface the low end recedes
    // toward the surface and the high end should pop, so this reads bottom
    // (dim) to top (vivid) rather than the light-mode light->dark order.
    val SequentialBlueDim = Color(0xFF104281)
    val SequentialBlueMid = Color(0xFF256ABF)
    val SequentialBlueVivid = Color(0xFF9EC5F4)

    // Same dim->vivid progression, red family — the brake bar's own magnitude
    // ramp, distinct from StatusCritical so a full brake bar never reads as
    // the lean gauge's "danger" red.
    val SequentialRedDim = Color(0xFF7A1D1D)
    val SequentialRedMid = Color(0xFFC13F3F)
    val SequentialRedVivid = Color(0xFFFF8A80)

    val ChartTrackDark = Color(0xFF383835)
    val ChartMutedInk = Color(0xFF898781)
    val ChartSurfaceDark = Color(0xFF1A1A19)

    private val statusStops = listOf(0f to StatusGood, 1f / 3f to StatusWarning, 2f / 3f to StatusSerious, 1f to StatusCritical)

    /** Same green->red status scale everywhere a gauge/bar reads intensity 0..1 (lean angle, G-force). */
    fun statusColorForFraction(fraction: Float): Color {
        val clamped = fraction.coerceIn(0f, 1f)
        for (i in 0 until statusStops.size - 1) {
            val (f0, c0) = statusStops[i]
            val (f1, c1) = statusStops[i + 1]
            if (clamped <= f1) return lerp(c0, c1, (clamped - f0) / (f1 - f0))
        }
        return statusStops.last().second
    }
}
