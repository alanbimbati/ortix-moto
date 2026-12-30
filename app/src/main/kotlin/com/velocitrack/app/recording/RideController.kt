package com.velocitrack.app.recording

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.velocitrack.app.data.SessionDao
import com.velocitrack.app.data.SessionEntity
import com.velocitrack.app.data.TelemetrySampleEntity
import com.velocitrack.app.location.LocationRepository
import com.velocitrack.app.location.LocationSample
import com.velocitrack.app.location.RecordingForegroundService
import com.velocitrack.app.sensor.SourceStatus
import com.velocitrack.app.sensor.TareResult
import com.velocitrack.app.sensor.TelemetrySource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class RideState(
    val sourceLabel: String = "",
    val sourceStatus: SourceStatus = SourceStatus.Unavailable("Nessuna sorgente"),
    val leanDeg: Float = 0f,
    val accelG: Float = 0f,
    val speedKmh: Float? = null,
    val phase: RecorderPhase = RecorderPhase.IDLE,
    val gateOpen: Boolean = false,
    val stats: RecorderStats = RecorderStats(),
    val durationMs: Long = 0L,
    val location: LocationSample? = null,
    val message: String? = null,
    val saving: Boolean = false,
    /** Posizioni della sessione in corso (longitudine, latitudine), sfoltite: per il disegno dal vivo. */
    val percorso: List<Pair<Double, Double>> = emptyList(),
    /** Il giro è appena stato salvato: la schermata propone di salvare il parcheggio. */
    val fineGiro: Boolean = false,
)

/**
 * App-scoped owner of the live ride: one telemetry source, GPS, and the
 * [SessionRecorder]. Lives in the Application (not an Activity ViewModel) so
 * a recording survives the screen being closed while the foreground service
 * keeps the process alive. All state is touched on the main thread only.
 */
class RideController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val sessionDao: SessionDao,
    private val locationRepository: LocationRepository,
    private val avvisi: com.velocitrack.app.avvisi.Avvisi? = null,
    private val dopoSalvataggio: () -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val recorder = SessionRecorder()
    private val _state = MutableStateFlow(RideState())
    val state: StateFlow<RideState> = _state.asStateFlow()

    private var source: TelemetrySource? = null
    private var sourceJob: Job? = null
    private var statusJob: Job? = null
    private var gpsJob: Job? = null
    private var tickerJob: Job? = null
    private var sourceHasOwnSpeed = false

    fun attach(newSource: TelemetrySource) {
        if (newSource === source) return
        check(recorder.phase == RecorderPhase.IDLE) { "Salva o scarta la sessione prima di cambiare sensore" }
        sourceJob?.cancel(); statusJob?.cancel()
        source = newSource
        _state.update { it.copy(sourceLabel = newSource.label, sourceStatus = newSource.status.value) }
        statusJob = scope.launch { newSource.status.collect { s -> _state.update { it.copy(sourceStatus = s) } } }
        sourceJob = scope.launch {
            newSource.frames
                .catch { e -> _state.update { it.copy(sourceStatus = SourceStatus.Unavailable(e.message ?: "Errore sensore")) } }
                .collect { frame ->
                    sourceHasOwnSpeed = frame.speedKmh != null
                    val t = now()
                    val speed = frame.speedKmh ?: recorder.gpsSpeedKmh(t)
                    recorder.onFrame(frame.leanAngleDeg, frame.accelG, speed, t)
                    _state.update {
                        it.copy(
                            leanDeg = frame.leanAngleDeg,
                            accelG = frame.accelG,
                            speedKmh = speed,
                            gateOpen = recorder.isGateOpen(speed),
                            stats = recorder.stats,
                            phase = recorder.phase,
                        )
                    }
                }
        }
    }

    val currentSource: TelemetrySource? get() = source

    fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Idempotent; call once location permission is granted. */
    fun startGps() {
        avvisi?.cerca()
        if (gpsJob != null || !hasLocationPermission()) return
        gpsJob = scope.launch {
            locationRepository.locationUpdates()
                .catch { e -> message("GPS non disponibile: ${e.message}") }
                .collect { fix ->
                    recorder.onLocation(fix.latitude, fix.longitude, fix.speedKmh ?: 0f, fix.accuracyM, now())
                    _state.update { it.copy(location = fix, stats = recorder.stats, percorso = allunga(it.percorso, fix)) }
                    avvisi?.suPosizione(fix)
                }
        }
    }

    fun start() {
        if (recorder.phase != RecorderPhase.IDLE) return
        if (!hasLocationPermission()) { message("Serve il permesso di posizione: la velocità arriva dal GPS"); return }
        scope.launch {
            startGps()
            recorder.start(now())
            _state.update { it.copy(percorso = emptyList()) }
            RecordingForegroundService.start(context)
            startTicker()
            publish()
        }
    }

    fun pause() {
        recorder.pause(now())
        RecordingForegroundService.start(context, "Sessione in pausa")
        publish()
    }

    fun resume() {
        recorder.resume(now())
        RecordingForegroundService.start(context)
        publish()
    }

    fun discard() {
        recorder.discard()
        stopRecordingInfra()
        publish()
    }

    fun save() {
        if (recorder.phase == RecorderPhase.IDLE || _state.value.saving) return
        val finished = recorder.finish(now())
        stopRecordingInfra()
        _state.update { it.copy(saving = true) }
        publish()
        scope.launch {
            val entity = SessionEntity(
                startedAtMs = finished.startedAtMs,
                endedAtMs = finished.endedAtMs,
                durationMs = finished.durationMs,
                distanceKm = finished.stats.distanceKm,
                maxSpeedKmh = finished.stats.maxSpeedKmh,
                avgSpeedKmh = finished.stats.avgSpeedKmh,
                maxLeanRightDeg = finished.stats.maxLeanRightDeg,
                maxLeanLeftDeg = finished.stats.maxLeanLeftDeg,
                maxAccelG = finished.stats.maxAccelG,
                maxBrakeG = finished.stats.maxBrakeG,
            )
            // Solo GPS: piega e accelerazione non sono misurate, quindi non si scrive uno zero finto.
            val misurata = source !is com.velocitrack.app.sensor.SoloGpsSource
            val samples = finished.samples.map {
                TelemetrySampleEntity(
                    sessionId = 0, timestampMs = it.timestampMs, latitude = it.latitude, longitude = it.longitude,
                    speedKmh = it.speedKmh, leanAngleDeg = it.leanAngleDeg.takeIf { misurata }, accelG = it.accelG.takeIf { misurata },
                )
            }
            sessionDao.insertSessionWithSamples(entity, samples)
            _state.update { it.copy(saving = false, fineGiro = true) }
            dopoSalvataggio()
        }
    }

    /** "a moto ferma": refused while GPS says we're moving (the simulator has no real standstill). */
    fun calibrate() {
        val src = source ?: return
        val gps = recorder.gpsSpeedKmh(now())
        if (!sourceHasOwnSpeed && gps != null && gps > MAX_TARE_SPEED_KMH) {
            message("Tara possibile solo a moto ferma"); return
        }
        message(
            when (src.calibrate()) {
                is TareResult.Success -> "Tara eseguita: moto dritta = 0°"
                TareResult.NotStill -> "Moto in movimento o instabile: tienila ferma e dritta e riprova"
                TareResult.NotEnoughSamples -> "Dati sensore insufficienti: attendi un istante e riprova"
            }
        )
    }

    private fun allunga(percorso: List<Pair<Double, Double>>, fix: LocationSample): List<Pair<Double, Double>> {
        if (recorder.phase != RecorderPhase.RECORDING) return percorso
        if (fix.accuracyM != null && fix.accuracyM > 30f) return percorso
        val punto = fix.longitude to fix.latitude
        // Oltre il limite se ne tiene uno ogni due: il disegno resta leggero anche dopo ore.
        val base = if (percorso.size >= MAX_PUNTI) percorso.filterIndexed { i, _ -> i % 2 == 0 } else percorso
        return base + punto
    }

    fun chiudiFineGiro() = _state.update { it.copy(fineGiro = false) }

    fun clearMessage() = _state.update { it.copy(message = null) }

    private fun message(text: String) = _state.update { it.copy(message = text) }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                _state.update { it.copy(durationMs = recorder.durationMs(now())) }
                delay(500)
            }
        }
    }

    private fun stopRecordingInfra() {
        tickerJob?.cancel(); tickerJob = null
        RecordingForegroundService.stop(context)
    }

    private fun publish() = _state.update {
        it.copy(phase = recorder.phase, stats = recorder.stats, durationMs = recorder.durationMs(now()))
    }

    companion object {
        const val MAX_TARE_SPEED_KMH = 3f
        const val MAX_PUNTI = 1500
    }
}
