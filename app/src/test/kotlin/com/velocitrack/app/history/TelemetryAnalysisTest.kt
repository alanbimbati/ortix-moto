package com.velocitrack.app.history

import com.velocitrack.app.data.TelemetrySampleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryAnalysisTest {

    private fun series(vararg v: Float?) = v.mapIndexed { i, x -> ChartPoint(i.toFloat(), x) }

    @Test fun `detects and classifies corners on both sides`() {
        val corners = TelemetryAnalysis.detectCorners(series(0f, 20f, 38f, 20f, 0f, -18f, -25f, -10f, 0f))
        assertEquals(2, corners.size)
        assertEquals(CornerKind.SPORTY, corners[0].kind); assertEquals(38f, corners[0].peakDeg)
        assertEquals(CornerKind.MODERATE, corners[1].kind); assertTrue(!corners[1].isRight)
    }

    @Test fun `an unrecorded gap ends a corner`() {
        assertEquals(2, TelemetryAnalysis.detectCorners(series(20f, 25f, null, 22f, 18f)).size)
    }

    @Test fun `direct right to left flip is two corners`() {
        assertEquals(2, TelemetryAnalysis.detectCorners(series(30f, 30f, -30f, -30f)).size)
    }

    @Test fun `downsampling keeps peaks and gaps`() {
        val pts = (0 until 10_000).map { ChartPoint(it.toFloat(), if (it == 5_000) 62f else if (it in 7_000..7_100) null else 10f) }
        val d = TelemetryAnalysis.downsample(pts, maxPoints = 600)
        assertTrue(d.size <= 602)
        assertTrue(d.any { it.value == 62f })
        assertTrue(d.any { it.value == null })
    }

    @Test fun `csv leaves lean and G empty when not recorded`() {
        val csv = SessionExporter.buildCsv(
            listOf(
                TelemetrySampleEntity(sessionId = 1, timestampMs = 1_000, latitude = 45.0, longitude = 10.0, speedKmh = 5f, leanAngleDeg = null, accelG = null),
                TelemetrySampleEntity(sessionId = 1, timestampMs = 2_000, latitude = null, longitude = null, speedKmh = 50f, leanAngleDeg = 31.5f, accelG = -0.4f),
            )
        ).lines()
        assertEquals("timestamp_ms,elapsed_s,latitude,longitude,speed_kmh,lean_deg,accel_g", csv[0])
        assertEquals("1000,0.0,45.0,10.0,5.0,,", csv[1])
        assertEquals("2000,1.0,,,50.0,31.5,-0.400", csv[2])
    }
}
