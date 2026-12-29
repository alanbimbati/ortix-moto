package com.velocitrack.app.cartella

import com.velocitrack.app.data.SessionEntity
import com.velocitrack.app.data.TelemetrySampleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dati finti: 29 dicembre 2026, 10:15:00.123 UTC, in un punto inventato. */
internal const val INIZIO = 1798539300123L

internal fun sessioneFinta(inizio: Long = INIZIO) = SessionEntity(
    startedAtMs = inizio, endedAtMs = inizio + 3_600_000, durationMs = 3_400_000, distanceKm = 42.5f,
    maxSpeedKmh = 97f, avgSpeedKmh = 51.2f, maxLeanRightDeg = 38f, maxLeanLeftDeg = 41f, maxAccelG = 0.62f, maxBrakeG = 0.91f,
)

internal fun campioniFinti(inizio: Long = INIZIO) = listOf(
    TelemetrySampleEntity(sessionId = 0, timestampMs = inizio, latitude = 45.1, longitude = 9.2, speedKmh = 5f, leanAngleDeg = null, accelG = null),
    TelemetrySampleEntity(sessionId = 0, timestampMs = inizio + 200, latitude = 45.1000123, longitude = 9.2000456, speedKmh = 13.1f, leanAngleDeg = -2.5f, accelG = 0.042f),
    TelemetrySampleEntity(sessionId = 0, timestampMs = inizio + 400, latitude = null, longitude = null, speedKmh = 14f, leanAngleDeg = 12f, accelG = -0.3f),
)

class FormatoSessioneTest {

    @Test fun `l'identita e l'inizio in UTC con i millisecondi, e si rilegge`() {
        assertEquals("20261229T101500.123Z", FormatoSessione.id(INIZIO))
        assertEquals(INIZIO, FormatoSessione.inizio("20261229T101500.123Z"))
        assertNull(FormatoSessione.inizio("20261329T101500.123Z"))
        assertNull(FormatoSessione.inizio("../../altro"))
    }

    @Test fun `una sessione scritta si rilegge uguale`() {
        val testo = FormatoSessione.scrivi(sessioneFinta(), campioniFinti(), "Ortix Moto 0.2.0")
        val letta = FormatoSessione.leggi(testo.toByteArray()) as Letta.Sessione
        assertEquals(sessioneFinta(), letta.sessione)
        assertEquals(3, letta.campioni.size)
        val (fermo, mosso, senzaGps) = letta.campioni
        assertNull(fermo.leanAngleDeg); assertNull(fermo.accelG)
        assertEquals(INIZIO + 200, mosso.timestampMs)
        assertEquals(45.1000123, mosso.latitude!!, 1e-7)
        assertEquals(-2.5f, mosso.leanAngleDeg!!, 0.05f)
        assertEquals(0.042f, mosso.accelG!!, 0.0005f)
        assertNull(senzaGps.latitude); assertNull(senzaGps.longitude)
        assertEquals(12f, senzaGps.leanAngleDeg!!, 0.05f)
    }

    @Test fun `un campione per riga, leggibile a occhio`() {
        val righe = FormatoSessione.scrivi(sessioneFinta(), campioniFinti(), "prova").lines()
        assertTrue(righe.contains("[0,45.1000000,9.2000000,5.0,null,null],"))
        assertTrue(righe.contains("\"versione\": 1,"))
    }

    /** Il file della versione 1 scritto a mano: se questo test si rompe, i file già nelle cartelle non si leggono più. */
    @Test fun `si legge un file della versione 1, con campi e colonne in piu`() {
        val file = """
            {"formato": "ortix-moto-sessione", "versione": 1, "id": "20261229T101500.123Z",
             "inizio_ms": $INIZIO, "fine_ms": ${INIZIO + 60_000}, "durata_ms": 60000, "distanza_km": 1.5,
             "velocita_max_kmh": 60.0, "velocita_media_kmh": 40.0, "piega_max_destra_gradi": 20.0,
             "piega_max_sinistra_gradi": 22.0, "accelerazione_max_g": 0.3, "frenata_max_g": 0.5,
             "campo_del_futuro": {"a": 1},
             "colonne": ["t_ms", "quota_m", "lat", "lon", "velocita_kmh", "piega_gradi", "accel_g"],
             "campioni": [[0, 120.5, 45.1, 9.2, 30.0, 5.0, 0.1], [200, 121.0, null, null, 31.0, null, null]]}
        """.trimIndent()
        val letta = FormatoSessione.leggi(file.toByteArray()) as Letta.Sessione
        assertEquals(1.5f, letta.sessione.distanceKm)
        assertEquals(30f, letta.campioni[0].speedKmh)
        assertEquals(9.2, letta.campioni[0].longitude!!, 1e-9)
        assertNull(letta.campioni[1].latitude)
    }

    @Test fun `una versione piu nuova o un altro formato non sono nostri`() {
        val nuova = FormatoSessione.scrivi(sessioneFinta(), campioniFinti(), "prova").replace("\"versione\": 1", "\"versione\": 2")
        assertTrue(FormatoSessione.leggi(nuova.toByteArray()) is Letta.NonNostra)
        assertTrue(FormatoSessione.leggi("""{"formato": "altro", "versione": 1}""".toByteArray()) is Letta.NonNostra)
    }

    @Test fun `un file a meta o senza senso e rovinato, non fa cadere l'app`() {
        val intero = FormatoSessione.scrivi(sessioneFinta(), campioniFinti(), "prova")
        assertTrue(FormatoSessione.leggi(intero.take(intero.length / 2).toByteArray()) is Letta.Rovinata)
        assertTrue(FormatoSessione.leggi(ByteArray(0)) is Letta.Rovinata)
        assertTrue(FormatoSessione.leggi("[1, 2]".toByteArray()) is Letta.Rovinata)
        assertTrue(FormatoSessione.leggi(byteArrayOf(0, -1, 7, 99)) is Letta.Rovinata)
        val senzaDate = intero.replace("\"inizio_ms\": $INIZIO", "\"inizio_ms\": \"ieri\"")
        assertTrue(FormatoSessione.leggi(senzaDate.toByteArray()) is Letta.Rovinata)
    }

    @Test fun `posizioni impossibili diventano assenti`() {
        val strano = FormatoSessione.scrivi(sessioneFinta(), campioniFinti(), "prova").replace("45.1000000,9.2000000", "945.1,9.2")
        val letta = FormatoSessione.leggi(strano.toByteArray()) as Letta.Sessione
        assertNull(letta.campioni[0].latitude); assertNull(letta.campioni[0].longitude)
    }
}
