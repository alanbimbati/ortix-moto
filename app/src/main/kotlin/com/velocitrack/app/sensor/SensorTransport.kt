package com.velocitrack.app.sensor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

/** A byte pipe to the sensor. [open] connects on collection and closes on cancellation. */
interface SensorTransport {
    fun open(): Flow<ByteArray>
    suspend fun write(bytes: ByteArray)
}

/**
 * Classic Bluetooth 2.0 SPP over RFCOMM — what the BWT901CL (HC-06 module,
 * PIN 1234) actually speaks. BLE GATT does not work with this model.
 */
@SuppressLint("MissingPermission")
class SppTransport(private val context: Context, private val device: BluetoothDevice) : SensorTransport {
    @Volatile private var socket: BluetoothSocket? = null

    override fun open(): Flow<ByteArray> = flow {
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.cancelDiscovery()
        val s = connectSocket()
        socket = s
        try {
            for (command in WitCommands.CONFIGURE_FOR_RIDING) {
                s.outputStream.write(command)
                delay(COMMAND_GAP_MS)
            }
            val input = s.inputStream
            val buffer = ByteArray(1024)
            while (currentCoroutineContext().isActive) {
                val n = input.read(buffer)
                if (n < 0) throw IOException("Sensor stream closed")
                if (n > 0) emit(buffer.copyOf(n))
            }
        } finally {
            socket = null
            runCatching { s.close() }
        }
    }.flowOn(Dispatchers.IO)

    // Some phones refuse the SDP-based secure socket to an HC-06; the insecure and the raw
    // channel-1 sockets are the usual fallbacks.
    private fun connectSocket(): BluetoothSocket {
        val factories = listOf<() -> BluetoothSocket>(
            { device.createRfcommSocketToServiceRecord(SPP_UUID) },
            { device.createInsecureRfcommSocketToServiceRecord(SPP_UUID) },
            { device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType).invoke(device, 1) as BluetoothSocket },
        )
        var last: Exception? = null
        for (make in factories) {
            val s = try { make() } catch (e: Exception) { last = e; continue }
            try {
                s.connect()
                return s
            } catch (e: IOException) {
                last = e
                runCatching { s.close() }
            }
        }
        throw IOException("RFCOMM connect failed: ${last?.message}", last)
    }

    override suspend fun write(bytes: ByteArray) {
        socket?.outputStream?.write(bytes)
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val COMMAND_GAP_MS = 100L
    }
}

/** BLE 5.0 WitMotion variants (e.g. BWT901BLECL): notify on ffe4, write on ffe9. */
@SuppressLint("MissingPermission")
class BleTransport(private val context: Context, private val device: BluetoothDevice) : SensorTransport {
    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var writeChar: BluetoothGattCharacteristic? = null

    override fun open(): Flow<ByteArray> = callbackFlow {
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> g.discoverServices()
                    BluetoothProfile.STATE_DISCONNECTED -> close(IOException("BLE disconnected (status $status)"))
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                val wit = g.getService(SERVICE_UUID)
                val serial = g.getService(SERIAL_SERVICE_UUID)?.getCharacteristic(SERIAL_CHAR_UUID)
                val notify = wit?.getCharacteristic(NOTIFY_UUID) ?: serial
                writeChar = wit?.getCharacteristic(WRITE_UUID) ?: serial
                if (notify == null) {
                    val found = g.services.joinToString { it.uuid.toString().substring(4, 8) }
                    close(IOException("BLE: servizio dati non trovato (servizi: $found)"))
                    return
                }
                g.setCharacteristicNotification(notify, true)
                val cccd = notify.getDescriptor(CCCD_UUID) ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    g.writeDescriptor(cccd)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                @Suppress("DEPRECATION")
                characteristic.value?.let { trySend(it.copyOf()) }
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
                trySend(value.copyOf())
            }
        }
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        awaitClose {
            gatt?.disconnect(); gatt?.close(); gatt = null; writeChar = null
        }
    }

    override suspend fun write(bytes: ByteArray) {
        val g = gatt ?: return
        val c = writeChar ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(c, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        } else {
            @Suppress("DEPRECATION")
            c.value = bytes
            @Suppress("DEPRECATION")
            g.writeCharacteristic(c)
        }
    }

    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("0000ffe5-0000-1000-8000-00805f9a34fb")
        val NOTIFY_UUID: UUID = UUID.fromString("0000ffe4-0000-1000-8000-00805f9a34fb")
        val WRITE_UUID: UUID = UUID.fromString("0000ffe9-0000-1000-8000-00805f9a34fb")
        // Generic BLE-UART used by HC-08/JDY-style modules: one characteristic for notify and write.
        val SERIAL_SERVICE_UUID: UUID = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")
        val SERIAL_CHAR_UUID: UUID = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
