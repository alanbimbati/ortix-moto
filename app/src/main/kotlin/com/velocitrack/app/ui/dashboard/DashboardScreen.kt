package com.velocitrack.app.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import com.velocitrack.app.R
import com.velocitrack.app.mappe.OrtixMappe
import com.velocitrack.app.mappe.PuntoGiro
import com.velocitrack.app.mappe.MappaDalVivo
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.velocitrack.app.recording.RecorderPhase
import com.velocitrack.app.recording.RideController
import com.velocitrack.app.recording.RideState
import com.velocitrack.app.sensor.SourceStatus
import kotlin.math.max

@Composable
fun DashboardScreen(
    ride: RideController,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onStartRequested: () -> Unit,
) {
    val state by ride.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var confirmDiscard by remember { mutableStateOf(false) }

    // Riders glance at it: never let the screen time out mid-ride.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); ride.clearMessage() }
    }

    val controls = SessionControls(
        onStart = onStartRequested,
        onPause = ride::pause,
        onResume = ride::resume,
        onSave = ride::save,
        onDiscard = { confirmDiscard = true },
        onCalibrate = ride::calibrate,
    )

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp, vertical = 8.dp)) {
            val landscape = maxWidth > maxHeight
            Column(modifier = Modifier.fillMaxSize()) {
                TopBar(state, onOpenHistory, onOpenSettings)
                if (landscape) LandscapeLayout(state, controls) else PortraitLayout(state, controls)
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Scartare la sessione?") },
            text = { Text("I dati registrati finora andranno persi.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; ride.discard() }) { Text("Scarta") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Annulla") } },
        )
    }
}

private class SessionControls(
    val onStart: () -> Unit,
    val onPause: () -> Unit,
    val onResume: () -> Unit,
    val onSave: () -> Unit,
    val onDiscard: () -> Unit,
    val onCalibrate: () -> Unit,
)

internal fun recordingLabel(state: RideState): String = when (state.phase) {
    RecorderPhase.IDLE -> "Pronta"
    RecorderPhase.PAUSED -> "In pausa"
    RecorderPhase.RECORDING -> if (state.gateOpen) "● In registrazione" else "In attesa (< 10 km/h): piega non registrata"
}

@Composable
private fun TopBar(state: RideState, onOpenHistory: () -> Unit, onOpenSettings: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                recordingLabel(state),
                style = MaterialTheme.typography.titleSmall,
                color = when {
                    state.phase == RecorderPhase.RECORDING && state.gateOpen -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
            Text(
                "${state.sourceLabel} · " + when (val s = state.sourceStatus) {
                    SourceStatus.Live -> "collegato"
                    SourceStatus.Connecting -> "connessione…"
                    is SourceStatus.Reconnecting -> "riconnessione… (${s.reason})"
                    is SourceStatus.Unavailable -> s.reason
                } + (state.speedKmh?.let { "" } ?: " · GPS in attesa"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (state.phase != RecorderPhase.IDLE) {
            Text(formatDuration(state.durationMs), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(end = 8.dp))
        }
        IconButton(onClick = onOpenHistory) { Icon(painterResource(R.drawable.ic_elenco), contentDescription = "Sessioni") }
        IconButton(onClick = onOpenSettings) { Icon(painterResource(R.drawable.ic_impostazioni), contentDescription = "Impostazioni") }
    }
}

@Composable
private fun PortraitLayout(state: RideState, controls: SessionControls) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val barWidth = 48.dp
            val gauge = min(maxWidth - barWidth * 2 - 24.dp, 420.dp)
            val barHeight = gauge / GAUGE_ASPECT * 1.15f
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SpeedBar(state.speedKmh ?: 0f, modifier = Modifier.width(barWidth).height(barHeight))
                LeanGauge(state.leanDeg, state.stats.maxLeanRightDeg, state.stats.maxLeanLeftDeg, modifier = Modifier.width(gauge))
                BrakeBar(max(0f, -state.accelG), modifier = Modifier.width(barWidth).height(barHeight))
            }
        }
        PeakTiles(state)
        ControlsRow(state, controls)
        PannelloPercorso(state, modifier = Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun LandscapeLayout(state: RideState, controls: SessionControls) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PannelloPercorso(state, modifier = Modifier.fillMaxHeight().weight(1f))
        Column(modifier = Modifier.fillMaxHeight().weight(1.15f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                val barWidth = 44.dp
                val gauge = min(maxHeight * GAUGE_ASPECT, maxWidth - barWidth * 2 - 24.dp)
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SpeedBar(state.speedKmh ?: 0f, modifier = Modifier.width(barWidth).fillMaxHeight())
                    LeanGauge(state.leanDeg, state.stats.maxLeanRightDeg, state.stats.maxLeanLeftDeg, modifier = Modifier.width(gauge))
                    BrakeBar(max(0f, -state.accelG), modifier = Modifier.width(barWidth).fillMaxHeight())
                }
            }
            PeakTiles(state)
            ControlsRow(state, controls)
        }
    }
}

/** Permanent session peaks: MAX SX / MAX DX lean, and G in acceleration / braking. */
@Composable
private fun PeakTiles(state: RideState) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PeakTile("MAX SX", "%.0f°".format(state.stats.maxLeanLeftDeg), Modifier.weight(1f))
        PeakTile("MAX DX", "%.0f°".format(state.stats.maxLeanRightDeg), Modifier.weight(1f))
        PeakTile("ACC MAX", "%.2f G".format(state.stats.maxAccelG), Modifier.weight(1f))
        PeakTile("FRENATA MAX", "%.2f G".format(state.stats.maxBrakeG), Modifier.weight(1f))
    }
}

@Composable
private fun PeakTile(label: String, value: String, modifier: Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** Glove-friendly: every button is at least 64dp tall and shares the row width. */
@Composable
private fun ControlsRow(state: RideState, c: SessionControls) {
    val big = Modifier.heightIn(min = 64.dp)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        when (state.phase) {
            RecorderPhase.IDLE -> {
                Button(onClick = c.onStart, modifier = big.weight(2f)) {
                    Icon(painterResource(R.drawable.ic_avvia), contentDescription = null); Text(" Avvia", fontSize = 18.sp)
                }
                OutlinedButton(onClick = c.onCalibrate, modifier = big.weight(1f)) { Text("TARA", fontSize = 16.sp) }
            }
            RecorderPhase.RECORDING, RecorderPhase.PAUSED -> {
                val recording = state.phase == RecorderPhase.RECORDING
                Button(onClick = if (recording) c.onPause else c.onResume, modifier = big.weight(1f)) {
                    Text(if (recording) "Pausa" else "Riprendi", fontSize = 18.sp)
                }
                Button(
                    onClick = c.onSave,
                    enabled = !state.saving,
                    modifier = big.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary),
                ) {
                    Icon(painterResource(R.drawable.ic_fatto), contentDescription = null); Text(" Salva", fontSize = 18.sp)
                }
                OutlinedButton(onClick = c.onDiscard, modifier = big) { Icon(painterResource(R.drawable.ic_chiudi), contentDescription = "Scarta") }
            }
        }
    }
}

internal fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/**
 * Il giro in corso sulla mappa di Ortix Mappe, che c'è già prima di «Avvia». Senza mappa resta il tracciato
 * disegnato dall'app. Il tasto apre Ortix Mappe sulla posizione di adesso.
 */
@Composable
private fun PannelloPercorso(state: RideState, modifier: Modifier) {
    val context = LocalContext.current
    val punti = remember(state.percorso) { state.percorso.map { PuntoGiro(it.first, it.second) } }
    Box(modifier) {
        MappaDalVivo(
            state.location?.let { PuntoGiro(it.longitude, it.latitude) }, punti, Modifier.fillMaxSize(),
            vuota = when {
                state.location == null -> "In attesa del GPS…"
                state.phase == RecorderPhase.IDLE -> "GPS pronto. Qui compare il percorso del giro."
                else -> "Il percorso compare appena ti muovi."
            },
        )
        val qui = state.location
        if (qui != null) {
            OutlinedButton(
                onClick = {
                    if (!OrtixMappe.apriPosizione(context, qui.latitude, qui.longitude, "Sono qui")) {
                        android.widget.Toast.makeText(context, "Ortix Mappe non è installata", android.widget.Toast.LENGTH_LONG).show()
                    }
                },
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
            ) { Text("Apri in Ortix Mappe") }
        }
    }
}
