package com.velocitrack.app.cartella

import it.ortix.centro.CentroOrtix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** I titoli comuni del contratto 2 di Ortix. */
class TitoliOrtixTest {
    @Test fun `sincronizzata si scrive solo con il codice aggiornata`() {
        val codici = listOf(
            CentroOrtix.Codici.NON_DISPONIBILE, CentroOrtix.Codici.NON_ASSEGNATA, CentroOrtix.Codici.NON_COLLEGATA,
            CentroOrtix.Codici.COLLEGATA, CentroOrtix.Codici.SPENTO, CentroOrtix.Codici.ATTESA, CentroOrtix.Codici.IN_CORSO,
            CentroOrtix.Codici.ERRORE, CentroOrtix.Codici.IGNORATA, CentroOrtix.Codici.SCONOSCIUTO, null, "codice_nuovo",
        )
        codici.forEach { assertFalse("$it", titoloCodice(it).contains("Sincronizzata")) }
        assertEquals("✓ Sincronizzata", titoloCodice(CentroOrtix.Codici.AGGIORNATA))
    }

    @Test fun `titoli brevi dei codici`() {
        assertEquals("Nessuna cartella", titoloCodice("non_assegnata"))
        assertEquals("Non collegata", titoloCodice("non_collegata"))
        assertEquals("Condivisa · in attesa", titoloCodice("collegata"))
        assertEquals("Sincronizzazione in corso", titoloCodice("in_corso"))
        assertEquals("Sincronizzazione spenta", titoloCodice("spento"))
        assertEquals("Sincronizzazione in attesa", titoloCodice("attesa"))
        assertEquals("Problema con la sincronizzazione", titoloCodice("errore"))
        assertEquals("Esclusa dalla sincronizzazione", titoloCodice("ignorata"))
        assertEquals("Stato non disponibile", titoloCodice("sconosciuto"))
        assertEquals("Stato non disponibile", titoloCodice("codice_nuovo"))
    }

    @Test fun `stato dei dispositivi a parole`() {
        assertEquals("allineato adesso", statoDispositivo(collegato = true, aggiornato = true))
        assertEquals("collegato, non ancora allineato", statoDispositivo(collegato = true, aggiornato = false))
        assertEquals("non collegato", statoDispositivo(collegato = false, aggiornato = false))
    }
}
