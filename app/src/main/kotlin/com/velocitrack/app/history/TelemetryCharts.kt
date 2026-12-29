package com.velocitrack.app.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.velocitrack.app.data.TelemetrySampleEntity
import com.velocitrack.app.ui.theme.DataVizColors

/**
 * Three small multiples on one shared time axis (never a dual-axis chart):
 * speed, signed lean (+DX / −SX) and longitudinal G (+acc / −brake). Drag or
 * tap to scrub; the readout above shows all three values at that instant.
 */
@Composable
fun TelemetryCharts(samples: List<TelemetrySampleEntity>, corners: List<Corner>?, modifier: Modifier = Modifier) {
    if (samples.size < 2) {
        Text("Troppi pochi dati per i grafici", style = MaterialTheme.typography.bodySmall, modifier = modifier)
        return
    }
    val t0 = samples.first().timestampMs
    val speed = remember(samples) { TelemetryAnalysis.downsample(samples.map { ChartPoint((it.timestampMs - t0) / 1000f, it.speedKmh) }) }
    val lean = remember(samples) { TelemetryAnalysis.downsample(samples.map { ChartPoint((it.timestampMs - t0) / 1000f, it.leanAngleDeg) }) }
    val accel = remember(samples) { TelemetryAnalysis.downsample(samples.map { ChartPoint((it.timestampMs - t0) / 1000f, it.accelG) }) }
    val totalS = (samples.last().timestampMs - t0) / 1000f
    var cursorFraction by remember { mutableStateOf<Float?>(null) }

    val cursorT = cursorFraction?.let { it * totalS }
    val nearest = cursorT?.let { t -> samples.minBy { kotlin.math.abs((it.timestampMs - t0) / 1000f - t) } }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            nearest?.let {
                "t %s · %.0f km/h · piega %s · %s".format(
                    formatElapsed((it.timestampMs - t0) / 1000f), it.speedKmh,
                    it.leanAngleDeg?.let { l -> "%+.0f°".format(l) } ?: "n.r.",
                    it.accelG?.let { g -> "%+.2f G".format(g) } ?: "G n.r.",
                )
            } ?: "Trascina sui grafici per leggere i valori",
            style = MaterialTheme.typography.labelMedium,
        )
        ChartCard("Velocità (km/h)", speed, symmetric = false, floor = 20f, color = DataVizColors.SequentialBlueMid, totalS, cursorFraction, { cursorFraction = it })
        ChartCard(
            "Piega (+ destra, − sinistra)", lean, symmetric = true, floor = 20f, color = DataVizColors.StatusWarning, totalS, cursorFraction, { cursorFraction = it },
            markers = corners?.map { it.startS to it.peakDeg },
        )
        ChartCard("Forza G (+ accelerazione, − frenata)", accel, symmetric = true, floor = 0.5f, color = DataVizColors.SequentialRedMid, totalS, cursorFraction, { cursorFraction = it })
        Text("n.r. = non registrato (sotto 10 km/h)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChartCard(
    title: String,
    points: List<ChartPoint>,
    symmetric: Boolean,
    floor: Float,
    color: Color,
    totalS: Float,
    cursorFraction: Float?,
    onCursor: (Float?) -> Unit,
    markers: List<Pair<Float, Float>>? = null,
) {
    val axis = MaterialTheme.colorScheme.onSurfaceVariant
    val range = TelemetryAnalysis.niceMax(points.map { it.value }, floor)
    Card {
        Column(Modifier.padding(10.dp)) {
            Text("$title  ·  max ${"%.1f".format(range)}", style = MaterialTheme.typography.labelMedium)
            Canvas(
                modifier = Modifier.fillMaxWidth().height(120.dp).padding(top = 6.dp)
                    .pointerInput(totalS) {
                        detectDragGestures(onDragEnd = {}) { change, _ -> onCursor((change.position.x / size.width).coerceIn(0f, 1f)) }
                    }
                    .pointerInput(totalS) { detectTapGestures { onCursor((it.x / size.width).coerceIn(0f, 1f)) } },
            ) {
                val w = size.width; val h = size.height
                fun x(t: Float) = if (totalS <= 0f) 0f else t / totalS * w
                fun y(v: Float) = if (symmetric) h / 2f - v / range * (h / 2f) else h - v / range * h
                val baseline = if (symmetric) h / 2f else h
                drawLine(axis.copy(alpha = 0.4f), Offset(0f, baseline), Offset(w, baseline), strokeWidth = 1.dp.toPx())

                val path = Path()
                var penDown = false
                for (p in points) {
                    val v = p.value
                    if (v == null) { penDown = false; continue }
                    if (!penDown) { path.moveTo(x(p.tSeconds), y(v)); penDown = true } else path.lineTo(x(p.tSeconds), y(v))
                }
                drawPath(path, color, style = Stroke(width = 2.dp.toPx()))

                markers?.forEach { (t, peak) ->
                    drawCircle(DataVizColors.statusColorForFraction(kotlin.math.abs(peak) / 60f), 4.dp.toPx(), Offset(x(t), y(peak)))
                }
                cursorFraction?.let { f -> drawLine(axis, Offset(f * w, 0f), Offset(f * w, h), strokeWidth = 1.dp.toPx()) }
            }
        }
    }
}

internal fun formatElapsed(s: Float): String {
    val total = s.toInt()
    return "%d:%02d".format(total / 60, total % 60)
}
