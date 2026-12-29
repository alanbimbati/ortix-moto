package com.velocitrack.app.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.atan2
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow

/**
 * Test mode without the BWT901CL: lean from the phone accelerometer (hold it
 * flat and rock it left/right), speed and G a synthetic ride that dips to
 * 0 km/h so the 10 km/h gate can be exercised at a desk.
 */
class PhoneSensorSource(context: Context) : TelemetrySource {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val leanFilter = ButterworthLowPass(cutoffHz = 3f, sampleRateHz = 50f)

    @Volatile private var lastRawDeg = 0f
    @Volatile private var offsetDeg = 0f

    override val label = "Simulatore (telefono)"
    private val _status = MutableStateFlow<SourceStatus>(
        if (accelerometer != null) SourceStatus.Live else SourceStatus.Unavailable("Accelerometro non disponibile")
    )
    override val status: StateFlow<SourceStatus> = _status.asStateFlow()

    override val frames: Flow<SensorFrame> = tilt().combine(syntheticSpeedAndAccel()) { lean, (speed, accel) ->
        SensorFrame(leanAngleDeg = lean, accelG = accel, speedKmh = speed)
    }

    override fun calibrate(): TareResult {
        offsetDeg = lastRawDeg
        leanFilter.reset()
        return TareResult.Success(TareOffsets(rollDeg = offsetDeg))
    }

    private fun tilt(): Flow<Float> = callbackFlow {
        val sensor = accelerometer
        if (sensor == null) { awaitClose { }; return@callbackFlow }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val rawDeg = Math.toDegrees(atan2(-event.values[0].toDouble(), event.values[2].toDouble())).toFloat()
                lastRawDeg = rawDeg
                trySend(leanFilter.filter(rawDeg - offsetDeg))
            }
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        awaitClose { sensorManager.unregisterListener(listener) }
    }

    private fun syntheticSpeedAndAccel(): Flow<Pair<Float, Float>> = flow {
        var t = 0f
        val random = Random(seed = 42)
        while (true) {
            val speedKmh = (55f + 65f * sin(t * 0.25f)).coerceIn(0f, 120f)
            val accelG = 0.3f * sin(t * 0.7f) + if (random.nextFloat() > 0.985f) (if (random.nextBoolean()) 0.9f else -1.0f) else 0f
            emit(speedKmh to accelG)
            t += 0.1f
            delay(100L)
        }
    }
}
