package com.velocitrack.app.sensor

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * 2nd-order Butterworth low-pass (bilinear transform, direct form I).
 * Lean/longitudinal-G dynamics on a bike stay under ~2 Hz, engine and road
 * vibration sits well above 20 Hz, so a few-Hz cutoff removes vibration
 * without adding noticeable lag.
 */
class ButterworthLowPass(cutoffHz: Float, sampleRateHz: Float) {
    private val b0: Double; private val b1: Double; private val b2: Double
    private val a1: Double; private val a2: Double
    private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
    private var primed = false

    init {
        require(cutoffHz > 0f && cutoffHz < sampleRateHz / 2f) { "cutoff must be below Nyquist" }
        val k = tan(PI * cutoffHz / sampleRateHz)
        val q = 1.0 / sqrt(2.0)
        val norm = 1.0 / (1.0 + k / q + k * k)
        b0 = k * k * norm; b1 = 2.0 * b0; b2 = b0
        a1 = 2.0 * (k * k - 1.0) * norm
        a2 = (1.0 - k / q + k * k) * norm
    }

    fun filter(x: Float): Float {
        // Start from the first sample instead of 0 so the output doesn't ramp up from zero.
        if (!primed) { x1 = x.toDouble(); x2 = x1; y1 = x1; y2 = x1; primed = true }
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x.toDouble(); y2 = y1; y1 = y
        return y.toFloat()
    }

    fun reset() { primed = false }
}

// WitMotion is right-handed with Z up, so positive pitch is nose DOWN and gravity reads
// −sin(pitch) on X; subtracting instead of adding doubled it and G tracked the tilt.
fun longitudinalG(forwardSpecificForceG: Float, pitchDeg: Float): Float =
    forwardSpecificForceG + sin(Math.toRadians(pitchDeg.toDouble())).toFloat()

data class TareOffsets(val rollDeg: Float = 0f, val pitchDeg: Float = 0f, val longitudinalBiasG: Float = 0f)

sealed interface TareResult {
    data class Success(val offsets: TareOffsets) : TareResult
    data object NotEnoughSamples : TareResult
    data object NotStill : TareResult
}

/** Averages a window of raw readings taken at standstill; refuses if the bike is being moved. */
class TareCalculator(private val windowSize: Int = 50) {
    private data class Raw(val roll: Float, val pitch: Float, val longG: Float, val gyroMag: Float)
    private val window = ArrayDeque<Raw>()

    fun add(rollDeg: Float, pitchDeg: Float, longitudinalG: Float, gyroMagnitudeDegPerSec: Float) {
        window.addLast(Raw(rollDeg, pitchDeg, longitudinalG, gyroMagnitudeDegPerSec))
        while (window.size > windowSize) window.removeFirst()
    }

    fun compute(): TareResult {
        if (window.size < windowSize / 2) return TareResult.NotEnoughSamples
        val rolls = window.map { it.roll }
        val spread = rolls.max() - rolls.min()
        if (spread > MAX_ROLL_SPREAD_DEG || window.any { it.gyroMag > MAX_GYRO_DEG_PER_SEC }) return TareResult.NotStill
        return TareResult.Success(
            TareOffsets(
                rollDeg = rolls.average().toFloat(),
                pitchDeg = window.map { it.pitch }.average().toFloat(),
                longitudinalBiasG = window.map { it.longG }.average().toFloat(),
            )
        )
    }

    companion object {
        const val MAX_ROLL_SPREAD_DEG = 2f
        const val MAX_GYRO_DEG_PER_SEC = 5f
    }
}

/**
 * Turns raw sensor angles/accel into dashboard frames: mounting sign, tare,
 * gravity compensation, then vibration filtering. Pure, so it's unit-tested.
 */
class MotoSignalProcessor(sampleRateHz: Float = 50f, var invertRoll: Boolean = false) {
    private val leanFilter = ButterworthLowPass(cutoffHz = 3f, sampleRateHz = sampleRateHz)
    private val longGFilter = ButterworthLowPass(cutoffHz = 2f, sampleRateHz = sampleRateHz)
    var offsets = TareOffsets()
    val tare = TareCalculator()

    fun process(rollDeg: Float, pitchDeg: Float, forwardSpecificForceG: Float, gyroMagnitudeDegPerSec: Float): SensorFrame {
        val roll = if (invertRoll) -rollDeg else rollDeg
        // Sensor pitch is already relative to gravity, so it compensates as-is; a mounting
        // misalignment only leaves a constant bias, which the tare removes.
        val longG = longitudinalG(forwardSpecificForceG, pitchDeg)
        tare.add(roll, pitchDeg, longG, gyroMagnitudeDegPerSec)
        return SensorFrame(
            leanAngleDeg = leanFilter.filter(roll - offsets.rollDeg),
            accelG = longGFilter.filter(longG - offsets.longitudinalBiasG),
        )
    }

    fun applyTare(): TareResult = tare.compute().also {
        if (it is TareResult.Success) {
            offsets = it.offsets
            leanFilter.reset(); longGFilter.reset()
        }
    }
}

internal fun magnitude(x: Float, y: Float, z: Float) = sqrt(x * x + y * y + z * z)
