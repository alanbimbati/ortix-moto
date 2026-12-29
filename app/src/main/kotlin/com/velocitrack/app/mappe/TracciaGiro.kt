package com.velocitrack.app.mappe

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.velocitrack.app.ui.theme.DataVizColors
import kotlin.math.cos
import kotlin.math.max

/** Un punto del giro: longitudine, latitudine, velocità. */
data class PuntoGiro(val lon: Double, val lat: Double, val kmh: Float = 0f)

/** Fasce di velocità della traccia colorata. Sono colori con un significato: non seguono il tema. */
val FASCE_VELOCITA = listOf(
    30f to Color(0xFF3E9CFF), 60f to Color(0xFF4CAF50), 90f to Color(0xFFFAB219), 130f to Color(0xFFEC835A), Float.MAX_VALUE to Color(0xFFD03B3B),
)
val ETICHETTE_FASCE = listOf("<30", "30-60", "60-90", "90-130", ">130")

internal fun fascia(kmh: Float) = FASCE_VELOCITA.indexOfFirst { kmh < it.first }.coerceAtLeast(0)

/** Dove finisce ogni punto in un riquadro, tenendo le proporzioni vere del terreno. Nord in alto. */
internal fun proietta(punti: List<PuntoGiro>, larghezza: Float, altezza: Float, margine: Float): List<Offset> {
    if (punti.isEmpty()) return emptyList()
    val latMedia = punti.sumOf { it.lat } / punti.size
    val k = cos(Math.toRadians(latMedia)).coerceAtLeast(0.01)
    val xs = punti.map { it.lon * k }
    val ys = punti.map { it.lat }
    val minX = xs.min(); val maxY = ys.max()
    val ampiezzaX = max(xs.max() - minX, 1e-9); val ampiezzaY = max(maxY - ys.min(), 1e-9)
    val utileL = (larghezza - 2 * margine).coerceAtLeast(1f); val utileA = (altezza - 2 * margine).coerceAtLeast(1f)
    val scala = minOf(utileL / ampiezzaX, utileA / ampiezzaY)
    val dx = margine + (utileL - ampiezzaX * scala).toFloat() / 2f
    val dy = margine + (utileA - ampiezzaY * scala).toFloat() / 2f
    return List(punti.size) { i -> Offset(dx + ((xs[i] - minX) * scala).toFloat(), dy + ((maxY - ys[i]) * scala).toFloat()) }
}

/**
 * La sagoma del giro, disegnata dall'app senza mappa sotto: funziona sempre, anche senza rete.
 * Partenza con un cerchio pieno, arrivo con un cerchio vuoto: non si distinguono dal solo colore.
 */
@Composable
fun TracciaGiro(punti: List<PuntoGiro>, modifier: Modifier = Modifier, perVelocita: Boolean = false, vuota: String = "Nessuna traccia GPS") {
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(DataVizColors.ChartSurfaceDark), contentAlignment = Alignment.Center) {
        if (punti.size < 2) {
            Text(vuota, style = MaterialTheme.typography.labelMedium, color = DataVizColors.ChartMutedInk, modifier = Modifier.padding(12.dp))
            return@Box
        }
        val linea = Color(0xFF8FD86E)
        val disegno = remember(punti) { if (punti.size > 3000) punti.filterIndexed { i, _ -> i % (punti.size / 3000 + 1) == 0 } + punti.last() else punti }
        Canvas(Modifier.fillMaxSize()) {
            val p = proietta(disegno, size.width, size.height, 18.dp.toPx())
            val spessore = 4.dp.toPx()
            for (i in 0 until p.size - 1) {
                drawLine(if (perVelocita) FASCE_VELOCITA[fascia(disegno[i].kmh)].second else linea, p[i], p[i + 1], spessore, StrokeCap.Round)
            }
            drawCircle(Color.White, 7.dp.toPx(), p.first())
            drawCircle(Color(0xFF111113), 3.dp.toPx(), p.first())
            drawCircle(Color.White, 7.dp.toPx(), p.last())
            drawCircle(Color(0xFF111113), 5.dp.toPx(), p.last())
            drawCircle(Color.White, 2.dp.toPx(), p.last())
        }
        Text("N ↑", style = MaterialTheme.typography.labelSmall, color = DataVizColors.ChartMutedInk, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
    }
}
