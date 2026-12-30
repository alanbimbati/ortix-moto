package com.velocitrack.app.parcheggio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ParcheggioTest {
    private val t0 = 1_800_000_000_000L

    @Test fun `scritto e riletto resta uguale`() {
        val p = Parcheggio(45.12345, 9.23456, t0, 6.5f, "Fila B, vicino all'uscita", Parcheggio.nomeFoto(t0 + 9), t0 + 10)
        assertEquals(p, Parcheggio.leggi(Parcheggio.scrivi(p, "Ortix Moto 0.3.0")))
        val nudo = Parcheggio(45.0, 9.0, t0)
        assertEquals(nudo, Parcheggio.leggi(Parcheggio.scrivi(nudo, "x")))
    }

    @Test fun `tolto e un dato che si scrive e si rilegge`() {
        val tolto = Parcheggio(45.0, 9.0, t0, modificatoMs = t0 + 5, tolto = true)
        assertTrue(Parcheggio.leggi(Parcheggio.scrivi(tolto, "x"))!!.tolto)
    }

    @Test fun `file non nostri, piu nuovi o rovinati non si leggono`() {
        val buono = Parcheggio.scrivi(Parcheggio(45.0, 9.0, t0), "x").toString(Charsets.UTF_8)
        assertNull(Parcheggio.leggi("{".toByteArray()))
        assertNull(Parcheggio.leggi(buono.replace("ortix-moto-parcheggio", "altro").toByteArray()))
        assertNull(Parcheggio.leggi(buono.replace("\"versione\": 1", "\"versione\": 2").toByteArray()))
        assertNull(Parcheggio.leggi(buono.replace("\"lat\": 45.0", "\"lat\": 450.0").toByteArray()))
    }

    @Test fun `il nome della foto non puo uscire dalla cartella`() {
        val cattivo = Parcheggio.scrivi(Parcheggio(45.0, 9.0, t0, foto = "foto-1.jpg"), "x").toString(Charsets.UTF_8).replace("foto-1.jpg", "../sessioni/x.json")
        assertNull(Parcheggio.leggi(cattivo.toByteArray())!!.foto)
        assertTrue(Parcheggio.fotoValida(Parcheggio.nomeFoto(t0)))
    }

    @Test fun `fra due dispositivi vince il piu recente`() {
        val vecchio = Parcheggio(45.0, 9.0, t0)
        val nuovo = Parcheggio(45.1, 9.1, t0 + 1000)
        assertSame(nuovo, Parcheggio.piuRecente(vecchio, nuovo))
        assertSame(nuovo, Parcheggio.piuRecente(nuovo, vecchio))
        assertSame(vecchio, Parcheggio.piuRecente(vecchio, null))
        assertSame(nuovo, Parcheggio.piuRecente(null, nuovo))
        assertNull(Parcheggio.piuRecente(null, null))
        // Un «tolto» più recente batte il parcheggio che un altro dispositivo ha ancora.
        val tolto = vecchio.copy(tolto = true, modificatoMs = t0 + 5000)
        assertSame(tolto, Parcheggio.piuRecente(nuovo, tolto))
        // A parità resta quello del telefono.
        val gemello = vecchio.copy(nota = "altra")
        assertSame(vecchio, Parcheggio.piuRecente(vecchio, gemello))
    }
}
