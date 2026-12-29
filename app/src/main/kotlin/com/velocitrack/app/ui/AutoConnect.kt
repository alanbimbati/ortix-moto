package com.velocitrack.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.velocitrack.app.sensor.SensorCandidate

sealed interface AutoConnectUi {
    data object Hidden : AutoConnectUi
    data object Searching : AutoConnectUi
    data class Found(val candidate: SensorCandidate) : AutoConnectUi
    data class Connecting(val candidate: SensorCandidate) : AutoConnectUi
    data class Failed(val reason: String) : AutoConnectUi
    data class NotFound(val reason: String) : AutoConnectUi
}

@Composable
fun AutoConnectDialog(
    ui: AutoConnectUi,
    onConfirm: (SensorCandidate) -> Unit,
    onRetry: () -> Unit,
    onSimulator: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (ui) {
        AutoConnectUi.Hidden -> Unit
        AutoConnectUi.Searching -> ProgressDialog("Ricerca sensore…", "Cerco il sensore HC-06 nelle vicinanze.", onDismiss)
        is AutoConnectUi.Connecting -> ProgressDialog("Connessione…", "Mi collego a ${ui.candidate.name} e attendo i primi dati.", onDismiss)
        is AutoConnectUi.Found -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Sensore trovato") },
            text = {
                Text(
                    "${ui.candidate.name} (${ui.candidate.device.address}). Vuoi collegarti?" +
                        if (ui.candidate.device.bondState != android.bluetooth.BluetoothDevice.BOND_BONDED) "\nSe Android chiede un PIN, inserisci 1234." else ""
                )
            },
            confirmButton = { TextButton(onClick = { onConfirm(ui.candidate) }) { Text("Collega") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("No") } },
        )
        is AutoConnectUi.NotFound -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Sensore non trovato") },
            text = { Text("${ui.reason}\nPuoi riprovare, oppure registrare il giro con il solo GPS: percorso e velocità, senza piega.") },
            confirmButton = { TextButton(onClick = onSimulator) { Text("Solo GPS") } },
            dismissButton = {
                Row {
                    TextButton(onClick = onRetry) { Text("Riprova") }
                    TextButton(onClick = onDismiss) { Text("Chiudi") }
                }
            },
        )
        is AutoConnectUi.Failed -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Nessun dato dal sensore") },
            text = { Text("${ui.reason}\nControlla che sia acceso e non collegato ad un'altra app (es. WitMotion), poi riprova, oppure usa il solo GPS.") },
            confirmButton = { TextButton(onClick = onSimulator) { Text("Solo GPS") } },
            dismissButton = {
                Row {
                    TextButton(onClick = onRetry) { Text("Riprova") }
                    TextButton(onClick = onDismiss) { Text("Chiudi") }
                }
            },
        )
    }
}

@Composable
private fun ProgressDialog(title: String, message: String, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(title) },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator()
                Text(message)
            }
        },
        confirmButton = { TextButton(onClick = onCancel) { Text("Annulla") } },
    )
}
