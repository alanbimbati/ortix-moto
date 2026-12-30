package com.velocitrack.app.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class LocationSample(
    val latitude: Double,
    val longitude: Double,
    /** null when the fix carries no Doppler speed. */
    val speedKmh: Float?,
    val accuracyM: Float?,
    val timestampMs: Long,
    /** Direzione di marcia in gradi dal nord; null quando il GPS non la dà (da fermi). */
    val bearingDeg: Float? = null,
)

/** GPS del telefono tramite Android, senza i servizi di Google. */
class LocationRepository(context: Context) {

    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    /** Caller must hold ACCESS_FINE_LOCATION. */
    @SuppressLint("MissingPermission")
    fun locationUpdates(intervalMs: Long = 1000L): Flow<LocationSample> = callbackFlow {
        if (!manager.allProviders.contains(LocationManager.GPS_PROVIDER)) {
            close(IllegalStateException("questo telefono non ha il GPS"))
            return@callbackFlow
        }
        val listener = LocationListener { location ->
            trySend(
                LocationSample(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    speedKmh = if (location.hasSpeed()) location.speed * 3.6f else null,
                    accuracyM = if (location.hasAccuracy()) location.accuracy else null,
                    timestampMs = System.currentTimeMillis(),
                    bearingDeg = if (location.hasBearing()) location.bearing else null,
                )
            )
        }
        manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, intervalMs, 0f, listener, Looper.getMainLooper())
        awaitClose { manager.removeUpdates(listener) }
    }
}
