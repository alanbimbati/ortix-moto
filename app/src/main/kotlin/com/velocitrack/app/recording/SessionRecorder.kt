package com.velocitrack.app.recording

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

enum class RecorderPhase { IDLE, RECORDING, PAUSED }

data class RecordedSample(
    val timestampMs: Long,
    val latitude: Double?,
    val longitude: Double?,
    val speedKmh: Float,
    /** null = below the recording threshold, deliberately not stored. */
    val leanAngleDeg: Float?,
    val accelG: Float?,
)

data class RecorderStats(
    val maxLeanRightDeg: Float = 0f,
    val maxLeanLeftDeg: Float = 0f,
    val maxAccelG: Float = 0f,
    val maxBrakeG: Float = 0f,
    val maxSpeedKmh: Float = 0f,
    val avgSpeedKmh: Float = 0f,
    val distanceKm: Float = 0f,
)

data class FinishedSession(
    val startedAtMs: Long,
    val endedAtMs: Long,
    val durationMs: Long,
    val stats: RecorderStats,
    val samples: List<RecordedSample>,
)

/**
 * Session recording rules, kept free of Android so they're unit-tested:
 * - nothing accumulates unless RECORDING;
 * - lean and G affect the maxima and are stored ONLY at >= [thresholdKmh];
 *   below it the sample keeps position/speed (route and speed chart stay
 *   continuous) but lean/G are null;
 * - distance only counts while RECORDING, and a pause starts a new segment.
 */
class SessionRecorder(
    private val thresholdKmh: Float = 10f,
    private val sampleIntervalMs: Long = 200L,
    private val gpsStaleAfterMs: Long = 3_000L,
    private val maxAccuracyM: Float = 30f,
) {
    var phase = RecorderPhase.IDLE; private set
    var stats = RecorderStats(); private set

    private var startedAtMs = 0L
    private var accumulatedMs = 0L
    private var segmentStartMs = 0L
    private var speedSum = 0.0
    private var speedCount = 0L
    private var lastSampleMs = Long.MIN_VALUE
    private var lastFix: Fix? = null
    private var lastDistanceFix: Fix? = null
    private val samples = mutableListOf<RecordedSample>()

    private data class Fix(val lat: Double, val lon: Double, val speedKmh: Float, val atMs: Long)

    fun durationMs(nowMs: Long): Long =
        accumulatedMs + if (phase == RecorderPhase.RECORDING) nowMs - segmentStartMs else 0L

    /** GPS speed if the fix is fresh, otherwise null (unknown speed keeps the gate closed). */
    fun gpsSpeedKmh(nowMs: Long): Float? = lastFix?.takeIf { nowMs - it.atMs <= gpsStaleAfterMs }?.speedKmh

    fun isGateOpen(speedKmh: Float?): Boolean =
        phase == RecorderPhase.RECORDING && speedKmh != null && speedKmh >= thresholdKmh

    fun start(nowMs: Long) {
        check(phase == RecorderPhase.IDLE) { "already started" }
        reset()
        phase = RecorderPhase.RECORDING
        startedAtMs = nowMs
        segmentStartMs = nowMs
    }

    fun pause(nowMs: Long) {
        if (phase != RecorderPhase.RECORDING) return
        accumulatedMs += nowMs - segmentStartMs
        phase = RecorderPhase.PAUSED
        lastDistanceFix = null
    }

    fun resume(nowMs: Long) {
        if (phase != RecorderPhase.PAUSED) return
        phase = RecorderPhase.RECORDING
        segmentStartMs = nowMs
    }

    fun finish(nowMs: Long): FinishedSession {
        check(phase != RecorderPhase.IDLE) { "nothing to finish" }
        val duration = durationMs(nowMs)
        val result = FinishedSession(startedAtMs, nowMs, duration, stats, samples.toList())
        reset()
        return result
    }

    fun discard() = reset()

    fun onLocation(lat: Double, lon: Double, speedKmh: Float, accuracyM: Float?, nowMs: Long) {
        if (accuracyM != null && accuracyM > maxAccuracyM) return
        val fix = Fix(lat, lon, speedKmh, nowMs)
        lastFix = fix
        if (phase != RecorderPhase.RECORDING) return
        lastDistanceFix?.let { prev ->
            stats = stats.copy(distanceKm = stats.distanceKm + haversineKm(prev.lat, prev.lon, lat, lon).toFloat())
        }
        lastDistanceFix = fix
    }

    /**
     * One filtered sensor frame. [speedKmh] comes from the source when it has
     * its own (simulator) — otherwise pass [gpsSpeedKmh].
     */
    fun onFrame(leanDeg: Float, accelG: Float, speedKmh: Float?, nowMs: Long) {
        if (phase != RecorderPhase.RECORDING) return
        val speed = speedKmh ?: 0f
        speedSum += speed; speedCount++
        var s = stats.copy(
            maxSpeedKmh = max(stats.maxSpeedKmh, speed),
            avgSpeedKmh = (speedSum / speedCount).toFloat(),
        )
        val gate = isGateOpen(speedKmh)
        if (gate) {
            s = s.copy(
                maxLeanRightDeg = max(s.maxLeanRightDeg, leanDeg),
                maxLeanLeftDeg = max(s.maxLeanLeftDeg, -leanDeg),
                maxAccelG = max(s.maxAccelG, accelG),
                maxBrakeG = max(s.maxBrakeG, -accelG),
            )
        }
        stats = s
        if (lastSampleMs == Long.MIN_VALUE || nowMs - lastSampleMs >= sampleIntervalMs) {
            lastSampleMs = nowMs
            val fix = lastFix?.takeIf { nowMs - it.atMs <= gpsStaleAfterMs }
            samples += RecordedSample(
                timestampMs = nowMs,
                latitude = fix?.lat,
                longitude = fix?.lon,
                speedKmh = speed,
                leanAngleDeg = if (gate) leanDeg else null,
                accelG = if (gate) accelG else null,
            )
        }
    }

    private fun reset() {
        phase = RecorderPhase.IDLE
        stats = RecorderStats()
        startedAtMs = 0L; accumulatedMs = 0L; segmentStartMs = 0L
        speedSum = 0.0; speedCount = 0L
        lastSampleMs = Long.MIN_VALUE
        lastDistanceFix = null
        samples.clear()
    }

    companion object {
        fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6371.0088
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2).let { it * it } +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).let { it * it }
            return 2 * r * asin(sqrt(a))
        }
    }
}
