package com.velocitrack.app.mappe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosiEScalaTest {
    @Test fun `riga quando Ortix Mappe manca`() {
        assertEquals("Mappe: non trovata, motivo: Ortix Mappe non è installata", Diagnosi(false, motivo = "Ortix Mappe non è installata").riga())
    }

    @Test fun `riga con mappe che non coprono il giro`() {
        val riga = Diagnosi(true, "0.1.3", 1, listOf("Prova", "Mondo"), 0, "nessuna mappa scaricata copre il giro").riga()
        assertEquals("Mappe: trovata, versione 0.1.3, ponte 1, mappe disponibili: 2 (Prova, Mondo), per questo giro: 0, motivo: nessuna mappa scaricata copre il giro", riga)
    }

    @Test fun `riga senza ponte e senza elenco`() {
        assertEquals("Mappe: trovata, versione 0.1.2, ponte assente, motivo: questa versione non ha il ponte", Diagnosi(true, "0.1.2", motivo = "questa versione non ha il ponte").riga())
    }

    @Test fun `riga con molte mappe ne nomina sei`() {
        val riga = Diagnosi(true, "0.1.3", 1, (1..9).map { "R$it" }, 1, "mappa letta").riga()
        assertTrue(riga.contains("mappe disponibili: 9 (R1, R2, R3, R4, R5, R6, …)"))
    }

    @Test fun `la scala sceglie la misura tonda che ci sta`() {
        assertEquals(500 to "500 m", trattoScala(0.1, 60f))       // ci stanno 600 m
        assertEquals(2000 to "2 km", trattoScala(0.01, 25f))      // ci stanno 2500 m
        assertEquals(10 to "10 m", trattoScala(5.0, 99f))         // ci stanno 19,8 m
        assertEquals(50_000 to "50 km", trattoScala(0.001, 99f))  // ci stanno 99 km
    }

    @Test fun `niente scala quando non si può misurare`() {
        assertNull(trattoScala(0.0, 100f))
        assertNull(trattoScala(1000.0, 0.5f))
    }

    @Test fun `i pixel per metro seguono il lato che limita`() {
        // Un grado di latitudine (circa 111,32 km) in 1000 px utili: circa 0,00898 px per metro.
        val punti = listOf(PuntoGiro(9.0, 45.0), PuntoGiro(9.0001, 46.0))
        assertEquals(1000.0 / 111_320.0, pixelPerMetro(punti, 1040f, 1040f, 20f), 1e-9)
        assertEquals(0.0, pixelPerMetro(punti.take(1), 1040f, 1040f, 20f), 0.0)
    }
}
