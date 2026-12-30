package com.velocitrack.app.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.velocitrack.app.R
import com.velocitrack.app.cartella.CartellaDati
import com.velocitrack.app.cartella.StatoCartella
import com.velocitrack.app.data.SessionDao
import com.velocitrack.app.data.SessionEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class HistoryViewModel(sessionDao: SessionDao, private val cartella: CartellaDati) : ViewModel() {
    val sessions: StateFlow<List<SessionEntity>> = sessionDao.observeSessions()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val stato: StateFlow<StatoCartella> = cartella.stato

    fun delete(session: SessionEntity) {
        viewModelScope.launch { cartella.elimina(session) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(viewModel: HistoryViewModel, onBack: () -> Unit, onOpenSession: (Long) -> Unit, onOpenFolder: () -> Unit) {
    val sessions by viewModel.sessions.collectAsState()
    val stato by viewModel.stato.collectAsState()
    var daEliminare by remember { mutableStateOf<SessionEntity?>(null) }
    val dateFormat = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ITALIAN) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sessioni") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_indietro), contentDescription = "Indietro") } },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Card(onClick = onOpenFolder, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(titoloCartella(stato), style = MaterialTheme.typography.titleSmall)
                        Text(stato.frase, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (sessions.isEmpty()) {
                item {
                    Text(
                        "Nessuna sessione salvata ancora. La mappa si vede già mentre registri, nella schermata del giro; " +
                            "dopo aver salvato, ogni giro ha la sua nella scheda «Percorso».",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(4.dp),
                    )
                }
            }
            items(sessions, key = { it.id }) { session ->
                SessionRow(dateFormat.format(java.util.Date(session.startedAtMs)), session, onClick = { onOpenSession(session.id) }, onDelete = { daEliminare = session })
            }
        }
    }

    daEliminare?.let { session ->
        AlertDialog(
            onDismissRequest = { daEliminare = null },
            title = { Text("Eliminare la sessione?") },
            text = {
                Text(
                    "Il giro del ${dateFormat.format(java.util.Date(session.startedAtMs))} viene eliminato da questo telefono" +
                        if (stato.origine == com.velocitrack.app.cartella.Origine.NESSUNA) "." else " e dalla cartella dei dati: sparirà anche dagli altri dispositivi."
                )
            },
            confirmButton = { TextButton(onClick = { viewModel.delete(session); daEliminare = null }) { Text("Elimina", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { daEliminare = null }) { Text("Annulla") } },
        )
    }
}

/** Sempre a parole: lo stato non si capisce dal solo colore. */
internal fun titoloCartella(stato: StatoCartella): String = when {
    stato.origine == com.velocitrack.app.cartella.Origine.NESSUNA -> if (stato.ortix) "Nessuna cartella" else "Solo su questo telefono"
    !stato.leggibile -> "Cartella dei dati: non si legge"
    stato.origine == com.velocitrack.app.cartella.Origine.ORTIX -> com.velocitrack.app.cartella.titoloCodice(stato.codice)
    else -> "Cartella dei dati scelta a mano"
}

@Composable
private fun SessionRow(data: String, session: SessionEntity, onClick: () -> Unit, onDelete: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(data, style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = onDelete) { Icon(painterResource(R.drawable.ic_elimina), contentDescription = "Elimina") }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatMini("Durata", formatDuration(session.durationMs))
                StatMini("Distanza", "%.1f km".format(session.distanceKm))
                StatMini("Max", "%.0f km/h".format(session.maxSpeedKmh))
                StatMini("Piega", "%.0f°".format(maxOf(session.maxLeanRightDeg, session.maxLeanLeftDeg)))
            }
        }
    }
}

@Composable
private fun StatMini(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.bodyMedium)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun formatDuration(ms: Long): String {
    val totalMinutes = ms / 60000
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}
