package com.velocitrack.app.sensor

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalProcessingTest {

    @Test fun `low-pass removes engine-like vibration`() {
        val f = ButterworthLowPass(cutoffHz = 3f, sampleRateHz = 50f)
        // 20 Hz, ±5° vibration on top of a steady 30° lean.
        val out = (0 until 500).map { n -> f.filter(30f + 5f * sin(2 * PI * 20.0 * n / 50.0).toFloat()) }
        val tail = out.drop(200)
        assertTrue("residual ripple ${tail.max() - tail.min()}", tail.max() - tail.min() < 0.6f)
        assertEquals(30f, tail.average().toFloat(), 0.2f)
    }

    @Test fun `low-pass follows a real lean change quickly`() {
        val f = ButterworthLowPass(cutoffHz = 3f, sampleRateHz = 50f)
        f.filter(0f)
        val out = (0 until 25).map { f.filter(40f) } // 0.5 s
        assertTrue("after 0.5 s: ${out.last()}", abs(out.last() - 40f) < 1f)
    }

    @Test fun `low-pass primes on the first sample`() {
        assertEquals(12f, ButterworthLowPass(3f, 50f).filter(12f), 1e-4f)
    }

    @Test fun `longitudinal G gravity compensation`() {
        assertEquals(0f, longitudinalG(0f, 0f), 1e-5f) // stationary, level
        for (pitch in listOf(-30f, -8f, 8f, 30f)) { // stationary at any tilt: no G
            assertEquals(0f, longitudinalG(-sin(Math.toRadians(pitch.toDouble())).toFloat(), pitch), 1e-5f)
        }
        assertEquals(0.5f, longitudinalG(0.5f - sin(Math.toRadians(10.0)).toFloat(), 10f), 1e-5f) // accelerating downhill
        assertEquals(0.5f, longitudinalG(0.5f, 0f), 1e-5f) // accelerating
        assertEquals(-0.8f, longitudinalG(-0.8f, 0f), 1e-5f) // braking
    }

    @Test fun `tare averages a still window and zeroes lean`() {
        val p = MotoSignalProcessor()
        repeat(60) { p.process(rollDeg = 4f, pitchDeg = 2f, forwardSpecificForceG = -sin(Math.toRadians(2.0)).toFloat() + 0.03f, gyroMagnitudeDegPerSec = 0.5f) }
        val r = p.applyTare()
        assertTrue(r is TareResult.Success)
        var last = SensorFrame(0f, 0f)
        repeat(60) { last = p.process(4f, 2f, -sin(Math.toRadians(2.0)).toFloat() + 0.03f, 0.5f) }
        assertEquals(0f, last.leanAngleDeg, 0.05f)
        assertEquals(0f, last.accelG, 0.01f)
        // Tilting the sensor after the tare must not show up as G.
        repeat(100) { last = p.process(4f, 20f, -sin(Math.toRadians(20.0)).toFloat() + 0.03f, 0.5f) }
        assertEquals(0f, last.accelG, 0.01f)
    }

    @Test fun `tare refuses while the bike moves`() {
        val p = MotoSignalProcessor()
        repeat(60) { i -> p.process(rollDeg = (i % 20).toFloat(), pitchDeg = 0f, forwardSpecificForceG = 0f, gyroMagnitudeDegPerSec = 30f) }
        assertEquals(TareResult.NotStill, p.applyTare())
    }

    @Test fun `tare needs enough samples`() {
        assertEquals(TareResult.NotEnoughSamples, MotoSignalProcessor().applyTare())
    }

    @Test fun `inverted mounting flips lean sign`() {
        val p = MotoSignalProcessor(invertRoll = true)
        assertEquals(-20f, p.process(20f, 0f, 0f, 0f).leanAngleDeg, 1e-3f)
    }
}
