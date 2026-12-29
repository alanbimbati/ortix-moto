package com.velocitrack.app.sensor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

fun bluetoothAdapter(context: Context): BluetoothAdapter? =
    (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

/**
 * Looks for the sensor in range (Classic inquiry for the HC-06, BLE scan for the BLE
 * variants); a paired sensor that never shows up is still returned so the connect
 * attempt can tell whether it is really off.
 */
@SuppressLint("MissingPermission")
suspend fun findSensor(context: Context, timeoutMs: Long = 12_000): SensorCandidate? {
    val adapter = bluetoothAdapter(context)?.takeIf { it.isEnabled } ?: return null
    val paired = bondedCandidates(context).firstOrNull { looksLikeWitMotion(it.name) }
    val seen = withTimeoutOrNull(timeoutMs) { scanForSensor(context, adapter).first() }
    return seen ?: paired
}

@SuppressLint("MissingPermission")
private fun scanForSensor(context: Context, adapter: BluetoothAdapter): Flow<SensorCandidate> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            @Suppress("DEPRECATION")
            val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
            val name = intent.getStringExtra(BluetoothDevice.EXTRA_NAME) ?: device.name
            if (looksLikeWitMotion(name)) trySend(SensorCandidate(device, name!!, transportOf(device)))
        }
    }
    val bleCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: result.device.name
            if (looksLikeWitMotion(name)) trySend(SensorCandidate(result.device, name!!, transportOf(result.device)))
        }
    }
    ContextCompat.registerReceiver(context, receiver, IntentFilter(BluetoothDevice.ACTION_FOUND), ContextCompat.RECEIVER_EXPORTED)
    adapter.cancelDiscovery()
    adapter.startDiscovery()
    val bleScanner = adapter.bluetoothLeScanner
    runCatching { bleScanner?.startScan(bleCallback) }
    awaitClose {
        runCatching { adapter.cancelDiscovery() }
        runCatching { bleScanner?.stopScan(bleCallback) }
        runCatching { context.unregisterReceiver(receiver) }
    }
}

// Dual-mode HC-06 modules also advertise over BLE but carry the sensor data only on SPP.
@SuppressLint("MissingPermission")
fun transportOf(device: BluetoothDevice): TransportKind =
    if (device.type == BluetoothDevice.DEVICE_TYPE_LE) TransportKind.BLE else TransportKind.SPP
