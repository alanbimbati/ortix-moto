package com.velocitrack.app.sensor

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

sealed interface SourceStatus {
    data object Connecting : SourceStatus
    data object Live : SourceStatus
    data class Reconnecting(val reason: String) : SourceStatus
    data class Unavailable(val reason: String) : SourceStatus
}

/** What the dashboard and recorder consume: either the real WitMotion sensor or the phone simulator. */
interface TelemetrySource {
    val label: String
    val frames: Flow<SensorFrame>
    val status: StateFlow<SourceStatus>
    /** Tare at standstill; the real sensor refuses if the bike is moving. */
    fun calibrate(): TareResult
}
