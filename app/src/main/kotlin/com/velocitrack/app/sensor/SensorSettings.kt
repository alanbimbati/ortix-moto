package com.velocitrack.app.sensor

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.sensorDataStore by preferencesDataStore(name = "sensor")
private val ADDRESS = stringPreferencesKey("device_address")
private val TRANSPORT = stringPreferencesKey("transport")
private val INVERT_ROLL = booleanPreferencesKey("invert_roll")
private val TARE_ROLL = floatPreferencesKey("tare_roll")
private val TARE_PITCH = floatPreferencesKey("tare_pitch")
private val TARE_BIAS = floatPreferencesKey("tare_bias")

enum class TransportKind { SPP, BLE }

data class SavedSensor(val address: String, val transport: TransportKind)

/** Remembers the chosen sensor, mounting direction and last tare so they survive restarts. */
class SensorSettings(private val context: Context) {
    val savedSensor: Flow<SavedSensor?> = context.sensorDataStore.data.map { p ->
        val address = p[ADDRESS] ?: return@map null
        SavedSensor(address, p[TRANSPORT]?.let { runCatching { TransportKind.valueOf(it) }.getOrNull() } ?: TransportKind.SPP)
    }
    /** Come dirlo nelle impostazioni: tipo di collegamento e ultime cifre dell'indirizzo. */
    val savedSensorLabel: Flow<String?> = savedSensor.map { s ->
        s?.let { (if (it.transport == TransportKind.SPP) "Bluetooth classico" else "Bluetooth LE") + " …" + it.address.takeLast(5) }
    }
    val invertRoll: Flow<Boolean> = context.sensorDataStore.data.map { it[INVERT_ROLL] ?: false }

    suspend fun saveSensor(sensor: SavedSensor) = context.sensorDataStore.edit {
        it[ADDRESS] = sensor.address; it[TRANSPORT] = sensor.transport.name
    }

    suspend fun setInvertRoll(invert: Boolean) = context.sensorDataStore.edit { it[INVERT_ROLL] = invert }

    suspend fun saveTare(o: TareOffsets) = context.sensorDataStore.edit {
        it[TARE_ROLL] = o.rollDeg; it[TARE_PITCH] = o.pitchDeg; it[TARE_BIAS] = o.longitudinalBiasG
    }

    suspend fun loadTare(): TareOffsets {
        val p = context.sensorDataStore.data.first()
        return TareOffsets(p[TARE_ROLL] ?: 0f, p[TARE_PITCH] ?: 0f, p[TARE_BIAS] ?: 0f)
    }
}
