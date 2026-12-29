package com.velocitrack.app.sensor

data class AccelSample(val xG: Float, val yG: Float, val zG: Float)
data class GyroSample(val xDegPerSec: Float, val yDegPerSec: Float, val zDegPerSec: Float)
data class AngleSample(val rollDeg: Float, val pitchDeg: Float, val yawDeg: Float)

sealed interface WitFrame {
    data class Accel(val sample: AccelSample) : WitFrame
    data class Gyro(val sample: GyroSample) : WitFrame
    data class Angle(val sample: AngleSample) : WitFrame
}

/**
 * Stream decoder for WitMotion sensors. Bytes arrive in arbitrary chunks
 * (RFCOMM reads, BLE notifications), so a frame split across two chunks is
 * kept in [pending] until the rest arrives.
 * - WIT standard protocol (BWT901CL, Classic SPP): 0x55 TYPE d0..d7 SUM, 11 bytes.
 * - WitMotion BLE 5.0 protocol (BWT901BLECL): 0x55 0x61 + 9 int16, 20 bytes, no checksum.
 */
class WitFrameDecoder {
    private var pending = ByteArray(0)

    fun feed(chunk: ByteArray): List<WitFrame> {
        val buffer = pending + chunk
        val frames = mutableListOf<WitFrame>()
        var i = 0
        while (i < buffer.size) {
            if (u8(buffer[i]) != HEADER) { i++; continue }
            if (i + 1 >= buffer.size) break
            val type = u8(buffer[i + 1])
            val size = when (type) {
                in 0x50..0x5F -> STANDARD_FRAME
                TYPE_BLE_COMBINED, TYPE_BLE_REGISTER -> BLE_FRAME
                else -> { i++; continue }
            }
            if (i + size > buffer.size) break
            if (size == STANDARD_FRAME) {
                if (checksumValid(buffer, i)) {
                    decodeStandard(buffer, i, type)?.let(frames::add)
                    i += STANDARD_FRAME
                } else {
                    i++
                }
            } else {
                if (type == TYPE_BLE_COMBINED) frames += decodeBleCombined(buffer, i)
                i += BLE_FRAME
            }
        }
        pending = buffer.copyOfRange(i, buffer.size).takeLastBytes(MAX_PENDING)
        return frames
    }

    fun reset() { pending = ByteArray(0) }

    private fun ByteArray.takeLastBytes(n: Int) = if (size <= n) this else copyOfRange(size - n, size)

    private fun checksumValid(b: ByteArray, o: Int): Boolean {
        var sum = 0
        for (j in 0 until STANDARD_FRAME - 1) sum += u8(b[o + j])
        return (sum and 0xFF) == u8(b[o + STANDARD_FRAME - 1])
    }

    private fun decodeStandard(b: ByteArray, o: Int, type: Int): WitFrame? {
        val x = int16(b, o + 2); val y = int16(b, o + 4); val z = int16(b, o + 6)
        return when (type) {
            TYPE_ACCEL -> WitFrame.Accel(AccelSample(x * ACC, y * ACC, z * ACC))
            TYPE_GYRO -> WitFrame.Gyro(GyroSample(x * GYR, y * GYR, z * GYR))
            TYPE_ANGLE -> WitFrame.Angle(AngleSample(x * ANG, y * ANG, z * ANG))
            else -> null
        }
    }

    private fun decodeBleCombined(b: ByteArray, o: Int): List<WitFrame> {
        fun v(k: Int) = int16(b, o + 2 + 2 * k)
        return listOf(
            WitFrame.Accel(AccelSample(v(0) * ACC, v(1) * ACC, v(2) * ACC)),
            WitFrame.Gyro(GyroSample(v(3) * GYR, v(4) * GYR, v(5) * GYR)),
            WitFrame.Angle(AngleSample(v(6) * ANG, v(7) * ANG, v(8) * ANG)),
        )
    }

    private fun u8(b: Byte) = b.toInt() and 0xFF
    private fun int16(b: ByteArray, o: Int) = ((b[o + 1].toInt() shl 8) or (b[o].toInt() and 0xFF)).toShort().toInt()

    companion object {
        private const val HEADER = 0x55
        private const val STANDARD_FRAME = 11
        private const val BLE_FRAME = 20
        private const val MAX_PENDING = 64
        private const val TYPE_ACCEL = 0x51
        private const val TYPE_GYRO = 0x52
        private const val TYPE_ANGLE = 0x53
        private const val TYPE_BLE_COMBINED = 0x61
        private const val TYPE_BLE_REGISTER = 0x71
        private const val ACC = 16f / 32768f
        private const val GYR = 2000f / 32768f
        private const val ANG = 180f / 32768f
    }
}

/** Configuration commands (FF AA ADDR DATAL DATAH) from the BWT901CL datasheet. */
object WitCommands {
    val UNLOCK = byteArrayOf(0xFF.toByte(), 0xAA.toByte(), 0x69, 0x88.toByte(), 0xB5.toByte())
    val SAVE = byteArrayOf(0xFF.toByte(), 0xAA.toByte(), 0x00, 0x00, 0x00)
    /** RSW bitmask: acceleration (bit1) + angular velocity (bit2) + angle (bit3). */
    val OUTPUT_ACC_GYRO_ANGLE = byteArrayOf(0xFF.toByte(), 0xAA.toByte(), 0x02, 0x0E, 0x00)
    /** Register 0x03 = 0x08 -> 50 Hz; 3 frames x 50 Hz x 11 B fits the fixed 115200 baud link easily. */
    val RATE_50HZ = byteArrayOf(0xFF.toByte(), 0xAA.toByte(), 0x03, 0x08, 0x00)

    val CONFIGURE_FOR_RIDING = listOf(UNLOCK, OUTPUT_ACC_GYRO_ANGLE, RATE_50HZ, SAVE)
}
