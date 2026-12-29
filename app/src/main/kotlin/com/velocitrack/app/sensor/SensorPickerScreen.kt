package com.velocitrack.app.sensor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.res.painterResource
import com.velocitrack.app.R
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

data class SensorCandidate(val device: BluetoothDevice, val name: String, val transport: TransportKind)

fun looksLikeWitMotion(name: String?) = name != null && listOf("HC-", "WT", "BWT").any { name.contains(it, ignoreCase = true) }

@SuppressLint("MissingPermission")
fun bondedCandidates(context: Context): List<SensorCandidate> {
    val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return emptyList()
    return adapter.bondedDevices.orEmpty()
        .sortedByDescending { looksLikeWitMotion(it.name) }
        .map { SensorCandidate(it, it.name ?: it.address, transportOf(it)) }
}

/**
 * The BWT901CL is Classic Bluetooth (HC-06): pair it once in Android's
 * Bluetooth settings with PIN 1234, then pick it here. BLE WitMotion variants
 * show up in the scan list instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("MissingPermission")
@Composable
fun SensorPickerScreen(onBack: () -> Unit, onPicked: (SensorCandidate) -> Unit) {
    val context = LocalContext.current
    var bonded by remember { mutableStateOf(bondedCandidates(context)) }
    val bleFound = remember { mutableStateListOf<SensorCandidate>() }
    var scanning by remember { mutableStateOf(false) }

    DisposableEffect(scanning) {
        val scanner = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.bluetoothLeScanner
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.device.name
                if (looksLikeWitMotion(name) && bleFound.none { it.device.address == result.device.address }) {
                    bleFound += SensorCandidate(result.device, name ?: result.device.address, TransportKind.BLE)
                }
            }
        }
        if (scanning) scanner?.startScan(callback)
        onDispose { if (scanning) runCatching { scanner?.stopScan(callback) } }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Sensore BWT901CL") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_indietro), contentDescription = "Indietro") } },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "1. Accendi il sensore e associalo nelle impostazioni Bluetooth di Android (nome \"HC-06\", PIN 1234).\n" +
                    "2. Torna qui e scegli il dispositivo.\n" +
                    "Montaggio: etichetta verso l'alto, freccia X verso la ruota anteriore.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) {
                Text("Apri impostazioni Bluetooth")
            }
            OutlinedButton(onClick = { bonded = bondedCandidates(context) }, modifier = Modifier.fillMaxWidth()) { Text("Aggiorna dispositivi associati") }
            OutlinedButton(onClick = { scanning = !scanning }, modifier = Modifier.fillMaxWidth()) {
                Text(if (scanning) "Ferma ricerca BLE" else "Cerca varianti BLE")
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(bonded + bleFound, key = { it.device.address + it.transport }) { c ->
                    Card(onClick = { onPicked(c) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(c.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${c.device.address} · " + if (c.transport == TransportKind.SPP) "Bluetooth classico (SPP)" else "BLE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (bonded.isEmpty() && bleFound.isEmpty()) {
                Text("Nessun dispositivo associato trovato.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

fun createSensorSource(
    context: Context,
    device: BluetoothDevice,
    name: String,
    transport: TransportKind,
    invertRoll: Boolean,
    tare: TareOffsets,
    onTared: (TareOffsets) -> Unit,
): WitMotionSensorSource {
    val t = if (transport == TransportKind.SPP) SppTransport(context, device) else BleTransport(context, device)
    val processor = MotoSignalProcessor(invertRoll = invertRoll).apply { offsets = tare }
    return WitMotionSensorSource(label = name, transport = t, processor = processor, onTared = onTared)
}
