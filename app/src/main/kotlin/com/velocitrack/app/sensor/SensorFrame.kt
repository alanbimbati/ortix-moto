package com.velocitrack.app.sensor

/**
 * One filtered, tared reading. Positive lean = right, negative = left;
 * positive accelG = acceleration, negative = braking. speedKmh is null when
 * the source has no speed of its own (real sensor: speed comes from GPS).
 */
data class SensorFrame(
    val leanAngleDeg: Float,
    val accelG: Float,
    val speedKmh: Float? = null,
)
