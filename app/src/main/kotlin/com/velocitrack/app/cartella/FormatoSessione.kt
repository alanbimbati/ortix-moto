package com.velocitrack.app.cartella

import com.velocitrack.app.data.SessionEntity
import com.velocitrack.app.data.TelemetrySampleEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Che cosa è uscito dalla lettura di un file di sessione. */
sealed interface Letta {
    data class Sessione(val sessione: SessionEntity, val campioni: List<TelemetrySampleEntity>) : Letta
    /** Scritto da una versione più nuova, o non è un file di sessione: non si tocca. */
    data class NonNostra(val motivo: String) : Letta
    data class Rovinata(val motivo: String) : Letta
}

/**
 * Il formato dei file nella cartella dei dati, descritto in docs/formato-dati.md.
 * Chi alza [VERSIONE] deve continuare a leggere i file precedenti e aggiungere un test.
 */
object FormatoSessione {
    const val VERSIONE = 1
    const val NOME = "ortix-moto-sessione"
    const val SOTTOCARTELLA = "sessioni"
    const val ESTENSIONE = ".json"
    const val ELIMINATA = ".eliminata"
    const val MASSIMO_BYTE = 32L * 1024 * 1024

    private val COLONNE = listOf("t_ms", "lat", "lon", "velocita_kmh", "piega_gradi", "accel_g")
    private val ID = Regex("""\d{8}T\d{6}\.\d{3}Z""")
    private val json = Json { ignoreUnknownKeys = true }

    private fun formatoId() = SimpleDateFormat("yyyyMMdd'T'HHmmss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC"); isLenient = false
    }

    /** L'identità di una sessione: il suo inizio in UTC, per esempio `20261229T101500.123Z`. */
    fun id(inizioMs: Long): String = formatoId().format(inizioMs)

    /** L'inizio in millisecondi, o null se [id] non è un'identità valida. */
    fun inizio(id: String): Long? =
        if (!ID.matches(id)) null else runCatching { formatoId().parse(id)?.time }.getOrNull()

    fun scrivi(s: SessionEntity, campioni: List<TelemetrySampleEntity>, scrittoDa: String): String = buildString {
        append("{\n")
        campo("formato", "\"$NOME\"")
        campo("versione", VERSIONE)
        campo("id", "\"${id(s.startedAtMs)}\"")
        campo("inizio_ms", s.startedAtMs)
        campo("fine_ms", s.endedAtMs)
        campo("durata_ms", s.durationMs)
        campo("distanza_km", numero(s.distanceKm))
        campo("velocita_max_kmh", numero(s.maxSpeedKmh))
        campo("velocita_media_kmh", numero(s.avgSpeedKmh))
        campo("piega_max_destra_gradi", numero(s.maxLeanRightDeg))
        campo("piega_max_sinistra_gradi", numero(s.maxLeanLeftDeg))
        campo("accelerazione_max_g", numero(s.maxAccelG))
        campo("frenata_max_g", numero(s.maxBrakeG))
        campo("scritto_da", "\"${scrittoDa.filter { it.isLetterOrDigit() || it in " .-_" }}\"")
        campo("colonne", COLONNE.joinToString(", ", "[", "]") { "\"$it\"" })
        append("\"campioni\": [")
        campioni.forEachIndexed { i, c ->
            append(if (i == 0) "\n[" else ",\n[")
            append(c.timestampMs - s.startedAtMs).append(',')
            append(c.latitude?.let { decimali(it, 7) } ?: "null").append(',')
            append(c.longitude?.let { decimali(it, 7) } ?: "null").append(',')
            append(decimali(c.speedKmh.toDouble(), 1)).append(',')
            append(c.leanAngleDeg?.let { decimali(it.toDouble(), 1) } ?: "null").append(',')
            append(c.accelG?.let { decimali(it.toDouble(), 3) } ?: "null")
            append(']')
        }
        append("\n]\n}\n")
    }

    private fun StringBuilder.campo(nome: String, valore: Any) {
        append('"').append(nome).append("\": ").append(valore).append(",\n")
    }

    /** JSON non ha NaN né infinito. */
    private fun numero(v: Float): String = if (v.isNaN() || v.isInfinite()) "0" else v.toString()

    private fun decimali(v: Double, cifre: Int): String =
        if (v.isNaN() || v.isInfinite()) "null" else String.format(Locale.US, "%.${cifre}f", v)

    fun leggi(contenuto: ByteArray): Letta {
        if (contenuto.size > MASSIMO_BYTE) return Letta.Rovinata("file troppo grande")
        val radice = try {
            json.parseToJsonElement(contenuto.toString(Charsets.UTF_8)) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: return Letta.Rovinata("non è JSON valido")

        if (radice.testo("formato") != NOME) return Letta.NonNostra("non è una sessione di Ortix Moto")
        val versione = radice.primitivo("versione")?.intOrNull ?: return Letta.Rovinata("manca la versione")
        if (versione > VERSIONE) return Letta.NonNostra("scritto da una versione più nuova ($versione)")
        if (versione < 1) return Letta.Rovinata("versione non valida")

        val inizio = radice.primitivo("inizio_ms")?.longOrNull ?: return Letta.Rovinata("manca inizio_ms")
        val fine = radice.primitivo("fine_ms")?.longOrNull ?: return Letta.Rovinata("manca fine_ms")
        if (inizio <= 0 || fine < inizio) return Letta.Rovinata("date non valide")

        val colonne = (radice["colonne"] as? JsonArray)?.map { (it as? JsonPrimitive)?.content }
            ?: return Letta.Rovinata("mancano le colonne")
        fun posizione(nome: String) = colonne.indexOf(nome)
        val iT = posizione("t_ms"); val iLat = posizione("lat"); val iLon = posizione("lon")
        val iV = posizione("velocita_kmh"); val iPiega = posizione("piega_gradi"); val iG = posizione("accel_g")
        if (iT < 0 || iV < 0) return Letta.Rovinata("mancano le colonne t_ms o velocita_kmh")

        val righe = radice["campioni"] as? JsonArray ?: return Letta.Rovinata("mancano i campioni")
        val campioni = ArrayList<TelemetrySampleEntity>(righe.size)
        for (riga in righe) {
            val valori = riga as? JsonArray ?: return Letta.Rovinata("campione non valido")
            fun valore(i: Int) = (valori.getOrNull(i) as? JsonPrimitive)?.takeIf { it !is JsonNull }
            val t = valore(iT)?.longOrNull ?: return Letta.Rovinata("campione senza tempo")
            val lat = valore(iLat)?.doubleOrNull?.takeIf { it in -90.0..90.0 }
            val lon = valore(iLon)?.doubleOrNull?.takeIf { it in -180.0..180.0 }
            campioni += TelemetrySampleEntity(
                sessionId = 0,
                timestampMs = inizio + t,
                // Una posizione a metà non serve a niente.
                latitude = lat.takeIf { lon != null },
                longitude = lon.takeIf { lat != null },
                speedKmh = valore(iV)?.floatOrNull?.takeIf { it.isFinite() } ?: 0f,
                leanAngleDeg = valore(iPiega)?.floatOrNull?.takeIf { it.isFinite() },
                accelG = valore(iG)?.floatOrNull?.takeIf { it.isFinite() },
            )
        }

        fun misura(nome: String) = radice.primitivo(nome)?.floatOrNull?.takeIf { it.isFinite() } ?: 0f
        return Letta.Sessione(
            SessionEntity(
                startedAtMs = inizio,
                endedAtMs = fine,
                durationMs = radice.primitivo("durata_ms")?.longOrNull?.coerceAtLeast(0) ?: (fine - inizio),
                distanceKm = misura("distanza_km"),
                maxSpeedKmh = misura("velocita_max_kmh"),
                avgSpeedKmh = misura("velocita_media_kmh"),
                maxLeanRightDeg = misura("piega_max_destra_gradi"),
                maxLeanLeftDeg = misura("piega_max_sinistra_gradi"),
                maxAccelG = misura("accelerazione_max_g"),
                maxBrakeG = misura("frenata_max_g"),
            ),
            campioni,
        )
    }

    fun segnaleEliminata(quandoMs: Long): ByteArray =
        "{\"versione\": $VERSIONE, \"eliminata_ms\": $quandoMs}\n".toByteArray()

    private fun JsonObject.primitivo(nome: String) = (this[nome] as? JsonPrimitive)?.takeIf { it !is JsonNull }
    private fun JsonObject.testo(nome: String) = primitivo(nome)?.takeIf { it.isString }?.content
}
