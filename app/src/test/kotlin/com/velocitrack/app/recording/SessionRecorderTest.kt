package com.velocitrack.app.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRecorderTest {

    @Test fun `nothing accumulates while idle`() {
        val r = SessionRecorder()
        r.onFrame(45f, 1f, 80f, 0)
        assertEquals(RecorderStats(), r.stats)
    }

    @Test fun `below 10 kmh lean and G do not touch the maxima and are not stored`() {
        val r = SessionRecorder(sampleIntervalMs = 0)
        r.start(0)
        r.onFrame(leanDeg = 50f, accelG = 0.9f, speedKmh = 9.9f, nowMs = 10)
        r.onFrame(leanDeg = -40f, accelG = -1.2f, speedKmh = 5f, nowMs = 20)
        assertEquals(0f, r.stats.maxLeanRightDeg); assertEquals(0f, r.stats.maxLeanLeftDeg)
        assertEquals(0f, r.stats.maxAccelG); assertEquals(0f, r.stats.maxBrakeG)
        val s = r.finish(30).samples
        assertEquals(2, s.size)
        assertTrue(s.all { it.leanAngleDeg == null && it.accelG == null })
        assertEquals(9.9f, s[0].speedKmh) // speed still stored for the route/speed chart
    }

    @Test fun `from 10 kmh up lean and G are recorded`() {
        val r = SessionRecorder(sampleIntervalMs = 0)
        r.start(0)
        r.onFrame(30f, 0.4f, 10f, 10)
        r.onFrame(-25f, -0.7f, 60f, 20)
        assertEquals(30f, r.stats.maxLeanRightDeg); assertEquals(25f, r.stats.maxLeanLeftDeg)
        assertEquals(0.4f, r.stats.maxAccelG); assertEquals(0.7f, r.stats.maxBrakeG, 1e-6f)
        assertEquals(30f, r.finish(30).samples.first().leanAngleDeg)
    }

    @Test fun `unknown speed keeps the gate closed`() {
        val r = SessionRecorder(sampleIntervalMs = 0)
        r.start(0)
        r.onFrame(40f, 0.5f, null, 10)
        assertEquals(0f, r.stats.maxLeanRightDeg)
        assertNull(r.finish(20).samples.single().leanAngleDeg)
    }

    @Test fun `paused time and paused frames are excluded`() {
        val r = SessionRecorder(sampleIntervalMs = 0)
        r.start(0)
        r.pause(10_000)
        r.onFrame(55f, 1f, 90f, 12_000)
        r.resume(20_000)
        assertEquals(15_000, r.durationMs(25_000))
        assertEquals(0f, r.stats.maxLeanRightDeg)
    }

    @Test fun `distance counts only while recording and restarts after a pause`() {
        val r = SessionRecorder()
        r.onLocation(45.0, 10.0, 50f, 5f, 0) // before start: ignored for distance
        r.start(0)
        r.onLocation(45.0, 10.0, 50f, 5f, 1_000)
        r.onLocation(45.01, 10.0, 50f, 5f, 2_000) // ~1.11 km
        r.pause(3_000)
        r.onLocation(46.0, 10.0, 50f, 5f, 4_000) // paused: ignored
        r.resume(5_000)
        r.onLocation(46.0, 10.0, 50f, 5f, 6_000) // new segment start, no jump
        assertEquals(1.11f, r.stats.distanceKm, 0.02f)
    }

    @Test fun `inaccurate fixes are dropped`() {
        val r = SessionRecorder()
        r.start(0)
        r.onLocation(45.0, 10.0, 50f, 5f, 1_000)
        r.onLocation(45.1, 10.0, 50f, 200f, 2_000)
        assertEquals(0f, r.stats.distanceKm)
    }

    @Test fun `stale GPS speed becomes unknown`() {
        val r = SessionRecorder(gpsStaleAfterMs = 3_000)
        r.onLocation(45.0, 10.0, 40f, 5f, 0)
        assertEquals(40f, r.gpsSpeedKmh(2_000))
        assertNull(r.gpsSpeedKmh(4_000))
    }

    @Test fun `a new session starts from clean stats`() {
        val r = SessionRecorder(sampleIntervalMs = 0)
        r.start(0); r.onFrame(40f, 0f, 50f, 1); r.finish(2)
        r.start(3)
        assertEquals(RecorderStats(), r.stats)
    }

    @Test fun `samples are throttled to the sample interval`() {
        val r = SessionRecorder(sampleIntervalMs = 200)
        r.start(0)
        (0 until 50).forEach { r.onFrame(10f, 0f, 30f, it * 20L) } // 50 Hz for 1 s
        assertEquals(5, r.finish(1_000).samples.size)
    }
}
