package com.velocitrack.app.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WitFrameDecoderTest {

    private fun frame(type: Int, x: Int, y: Int = 0, z: Int = 0, t: Int = 0): ByteArray {
        val b = ByteArray(11)
        b[0] = 0x55; b[1] = type.toByte()
        listOf(x, y, z, t).forEachIndexed { i, v -> b[2 + 2 * i] = (v and 0xFF).toByte(); b[3 + 2 * i] = ((v shr 8) and 0xFF).toByte() }
        b[10] = (b.take(10).sumOf { it.toInt() and 0xFF } and 0xFF).toByte()
        return b
    }

    private fun raw(deg: Float) = (deg / 180f * 32768f).toInt()

    @Test fun `decodes roll and pitch from an angle frame`() {
        val a = (WitFrameDecoder().feed(frame(0x53, raw(45f), raw(-10f))).single() as WitFrame.Angle).sample
        assertEquals(45f, a.rollDeg, 0.01f)
        assertEquals(-10f, a.pitchDeg, 0.01f)
    }

    @Test fun `decodes acceleration in g`() {
        val a = (WitFrameDecoder().feed(frame(0x51, 0, 0, (1f / 16f * 32768f).toInt())).single() as WitFrame.Accel).sample
        assertEquals(1f, a.zG, 0.001f)
    }

    @Test fun `reassembles a frame split across two chunks`() {
        val d = WitFrameDecoder()
        val f = frame(0x53, raw(30f))
        assertTrue(d.feed(f.copyOfRange(0, 4)).isEmpty())
        val out = d.feed(f.copyOfRange(4, 11))
        assertEquals(30f, (out.single() as WitFrame.Angle).sample.rollDeg, 0.01f)
    }

    @Test fun `byte by byte stream yields every frame`() {
        val d = WitFrameDecoder()
        val stream = frame(0x51, 100) + frame(0x52, 200) + frame(0x53, raw(12f))
        val out = stream.flatMap { d.feed(byteArrayOf(it)) }
        assertEquals(3, out.size)
    }

    @Test fun `rejects corrupted checksum and resyncs on the next frame`() {
        val bad = frame(0x53, raw(5f)).also { it[10] = (it[10] + 1).toByte() }
        val out = WitFrameDecoder().feed(byteArrayOf(0x01, 0x55) + bad + frame(0x53, raw(7f)))
        assertEquals(7f, (out.single() as WitFrame.Angle).sample.rollDeg, 0.01f)
    }

    @Test fun `ignores standard frames it does not use (magnetometer)`() {
        assertTrue(WitFrameDecoder().feed(frame(0x54, 1, 2, 3)).isEmpty())
    }

    @Test fun `decodes the BLE 5 combined 0x61 frame`() {
        val b = ByteArray(20)
        b[0] = 0x55; b[1] = 0x61
        val values = listOf((0.5f / 16f * 32768f).toInt(), 0, 0, 0, 0, 0, raw(20f), raw(-3f), 0)
        values.forEachIndexed { i, v -> b[2 + 2 * i] = (v and 0xFF).toByte(); b[3 + 2 * i] = ((v shr 8) and 0xFF).toByte() }
        val out = WitFrameDecoder().feed(b)
        assertEquals(3, out.size)
        assertEquals(0.5f, (out[0] as WitFrame.Accel).sample.xG, 0.001f)
        assertEquals(20f, (out[2] as WitFrame.Angle).sample.rollDeg, 0.01f)
    }

    @Test fun `configuration commands match the datasheet bytes`() {
        assertEquals(listOf(0xFF, 0xAA, 0x69, 0x88, 0xB5), WitCommands.UNLOCK.map { it.toInt() and 0xFF })
        assertEquals(listOf(0xFF, 0xAA, 0x03, 0x08, 0x00), WitCommands.RATE_50HZ.map { it.toInt() and 0xFF })
        assertEquals(listOf(0xFF, 0xAA, 0x02, 0x0E, 0x00), WitCommands.OUTPUT_ACC_GYRO_ANGLE.map { it.toInt() and 0xFF })
        assertEquals(listOf(0xFF, 0xAA, 0x00, 0x00, 0x00), WitCommands.SAVE.map { it.toInt() and 0xFF })
    }
}
