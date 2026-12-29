package com.velocitrack.app.sensor

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.retryWhen

/**
 * transport bytes -> [WitFrameDecoder] -> [MotoSignalProcessor] -> frames.
 * One frame per angle packet, using the latest accel/gyro seen. Reconnects
 * automatically so a dropped link mid-ride doesn't end the session.
 */
class WitMotionSensorSource(
    override val label: String,
    private val transport: SensorTransport,
    private val processor: MotoSignalProcessor = MotoSignalProcessor(),
    private val onTared: (TareOffsets) -> Unit = {},
) : TelemetrySource {

    private val _status = MutableStateFlow<SourceStatus>(SourceStatus.Connecting)
    override val status: StateFlow<SourceStatus> = _status.asStateFlow()

    override val frames: Flow<SensorFrame> = flow {
        val decoder = WitFrameDecoder()
        var accel = AccelSample(0f, 0f, 1f)
        var gyro = GyroSample(0f, 0f, 0f)
        _status.value = SourceStatus.Connecting
        var bytesWithoutAngle = 0
        transport.open().collect { chunk ->
            bytesWithoutAngle += chunk.size
            if (bytesWithoutAngle > UNRECOGNISED_BYTES && _status.value != SourceStatus.Live) {
                _status.value = SourceStatus.Unavailable("dati ricevuti ma non riconosciuti")
            }
            for (frame in decoder.feed(chunk)) {
                when (frame) {
                    is WitFrame.Accel -> accel = frame.sample
                    is WitFrame.Gyro -> gyro = frame.sample
                    is WitFrame.Angle -> {
                        bytesWithoutAngle = 0
                        _status.value = SourceStatus.Live
                        emit(
                            processor.process(
                                rollDeg = frame.sample.rollDeg,
                                pitchDeg = frame.sample.pitchDeg,
                                forwardSpecificForceG = accel.xG,
                                gyroMagnitudeDegPerSec = magnitude(gyro.xDegPerSec, gyro.yDegPerSec, gyro.zDegPerSec),
                            )
                        )
                    }
                }
            }
        }
    }.retryWhen { cause, attempt ->
        _status.value = SourceStatus.Reconnecting(cause.message ?: cause.javaClass.simpleName)
        delay((1_000L * (attempt + 1)).coerceAtMost(5_000L))
        true
    }

    override fun calibrate(): TareResult = processor.applyTare().also {
        if (it is TareResult.Success) onTared(it.offsets)
    }

    private companion object {
        const val UNRECOGNISED_BYTES = 500
    }
}
