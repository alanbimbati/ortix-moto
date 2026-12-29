package com.velocitrack.app.sensor

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow

/**
 * Senza sensore: si registrano percorso e velocità dal GPS. Piega e accelerazione non sono
 * misurate e restano a zero.
 */
class SoloGpsSource : TelemetrySource {
    override val label = "Solo GPS (piega non misurata)"
    override val status: StateFlow<SourceStatus> = MutableStateFlow(SourceStatus.Live)
    override val frames: Flow<SensorFrame> = flow {
        while (true) {
            emit(SensorFrame(leanAngleDeg = 0f, accelG = 0f, speedKmh = null))
            delay(200L)
        }
    }
    override fun calibrate(): TareResult = TareResult.NotEnoughSamples
}
