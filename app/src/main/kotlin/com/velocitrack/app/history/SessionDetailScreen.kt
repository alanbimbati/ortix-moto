package com.velocitrack.app.history

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.velocitrack.app.R
import com.velocitrack.app.data.SessionDao
import com.velocitrack.app.data.SessionEntity
import com.velocitrack.app.data.TelemetrySampleEntity
import com.velocitrack.app.mappe.ETICHETTE_FASCE
import com.velocitrack.app.mappe.OrtixMappe
import com.velocitrack.app.mappe.PuntoGiro
import com.velocitrack.app.mappe.MappaGiro
import com.velocitrack.app.mappe.StatoMappa
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SessionDetailViewModel(private val sessionDao: SessionDao) : ViewModel() {
    private val _session = MutableStateFlow<SessionEntity?>(null)
    val session: StateFlow<SessionEntity?> = _session.asStateFlow()

    private val _samples = MutableStateFlow<List<TelemetrySampleEntity>>(emptyList())
    val samples: StateFlow<List<TelemetrySampleEntity>> = _samples.asStateFlow()

    fun load(sessionId: Long) {
        if (_session.value?.id == sessionId) return
        _session.value = null; _samples.value = emptyList()
        viewModelScope.launch {
            _session.value = sessionDao.getSession(sessionId)
            _samples.value = sessionDao.getSamples(sessionId)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailScreen(viewModel: SessionDetailViewModel, sessionId: Long, onBack: () -> Unit) {
    LaunchedEffect(sessionId) { viewModel.load(sessionId) }
    val session by viewModel.session.collectAsState()
    val samples by viewModel.samples.collectAsState()
    var tab by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Dettaglio sessione") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_indietro), contentDescription = "Indietro") } },
            )
        },
    ) { padding ->
        val current = session ?: run {
            Text("Caricamento...", modifier = Modifier.padding(padding).padding(16.dp)); return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                listOf("Dati sessione", "Percorso", "Grafici").forEachIndexed { i, title ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
                }
            }
            when (tab) {
                0 -> StatsTab(current)
                1 -> RouteTab(current, samples)
                else -> ChartsTab(samples)
            }
        }
    }
}

@Composable
private fun StatsTab(s: SessionEntity) {
    val tiles = listOf(
        "Velocità massima" to "%.0f km/h".format(s.maxSpeedKmh),
        "Velocità media" to "%.0f km/h".format(s.avgSpeedKmh),
        "Durata" to formatDurationLong(s.durationMs),
        "Distanza" to "%.1f km".format(s.distanceKm),
        "Piega max destra" to "%.0f°".format(s.maxLeanRightDeg),
        "Piega max sinistra" to "%.0f°".format(s.maxLeanLeftDeg),
        "Accelerazione max" to "%.2f G".format(s.maxAccelG),
        "Frenata massima" to "%.2f G".format(s.maxBrakeG),
    )
    LazyVerticalGrid(columns = GridCells.Adaptive(160.dp), modifier = Modifier.fillMaxSize().padding(12.dp)) {
        items(tiles) { (label, value) ->
            Card(modifier = Modifier.padding(6.dp)) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(value, style = MaterialTheme.typography.headlineSmall)
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun RouteTab(session: SessionEntity, samples: List<TelemetrySampleEntity>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var perVelocita by remember { mutableStateOf(false) }
    var ortixMappe by remember { mutableStateOf(true) }
    var tastoSopra by remember { mutableStateOf(false) }
    val punti = remember(samples) {
        samples.mapNotNull { s -> val lat = s.latitude; val lon = s.longitude; if (lat != null && lon != null) PuntoGiro(lon, lat, s.speedKmh) else null }
    }
    val haTraccia = punti.size >= 2

    fun condividi(format: ExportFormat) {
        scope.launch {
            SessionExporter.file(context, session, samples, format)?.let {
                context.startActivity(Intent.createChooser(SessionExporter.share(it, format), "Esporta ${format.name}"))
            }
        }
    }

    /** Ortix Mappe riceve il GPX e inquadra il giro: da lì si scarica la mappa della zona. */
    fun apriInMappe() {
        scope.launch {
            val gpx = SessionExporter.file(context, session, samples, ExportFormat.GPX)
            if (gpx == null || !OrtixMappe.apriTraccia(context, gpx)) {
                if (!OrtixMappe.apri(context)) {
                    Toast.makeText(context, "Ortix Mappe non è installata: puoi esportare il GPX verso un'altra app.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !perVelocita, onClick = { perVelocita = false }, label = { Text("Traccia") })
            FilterChip(selected = perVelocita, onClick = { perVelocita = true }, label = { Text("Colori per velocità") })
        }
        MappaGiro(
            punti, perVelocita, Modifier.fillMaxWidth().height(320.dp), vuota = "Nessuna traccia GPS per questa sessione",
            suStato = { ortixMappe = it !is StatoMappa.Assente || it.ortixMappeInstallata; tastoSopra = it is StatoMappa.Assente && it.apribile },
            apriMappe = if (haTraccia) ::apriInMappe else null,
        )
        if (perVelocita && haTraccia) {
            Text("Velocità (km/h), dal blu al rosso: " + ETICHETTE_FASCE.joinToString("  "), style = MaterialTheme.typography.labelSmall)
        }
        Text(
            "Cerchio pieno: partenza. Cerchio vuoto: arrivo.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Quando la mappa manca, il tasto che apre Ortix Mappe sta già sotto la spiegazione: non se ne mostrano due.
        if (!tastoSopra) Button(onClick = ::apriInMappe, enabled = haTraccia && ortixMappe, modifier = Modifier.fillMaxWidth()) { Text("Apri in Ortix Mappe") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { condividi(ExportFormat.GPX) }, enabled = haTraccia, modifier = Modifier.weight(1f)) { Text("Esporta GPX") }
            OutlinedButton(onClick = { condividi(ExportFormat.CSV) }, enabled = samples.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Esporta CSV") }
        }
    }
}

@Composable
private fun ChartsTab(samples: List<TelemetrySampleEntity>) {
    val corners = remember(samples) {
        val t0 = samples.firstOrNull()?.timestampMs ?: 0L
        TelemetryAnalysis.detectCorners(samples.map { ChartPoint((it.timestampMs - t0) / 1000f, it.leanAngleDeg) })
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Analisi curve", style = MaterialTheme.typography.titleSmall)
                val sporty = corners.count { it.kind == CornerKind.SPORTY }
                Text(
                    "Curve sportive (≥ ${TelemetryAnalysis.SPORTY_DEG.toInt()}°): $sporty · moderate: ${corners.size - sporty}\n" +
                        "Destra: ${corners.count { it.isRight }} · Sinistra: ${corners.count { !it.isRight }}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        TelemetryCharts(samples, corners = corners, modifier = Modifier.fillMaxWidth())
    }
}

private fun formatDurationLong(ms: Long): String {
    val totalMinutes = ms / 60000
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m ${(ms / 1000) % 60}s"
}
