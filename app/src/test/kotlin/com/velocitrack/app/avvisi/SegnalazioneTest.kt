package com.velocitrack.app.avvisi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SegnalazioneTest {
    private val t0 = 1_800_000_000_000L
    private val ora = 60 * 60 * 1000L
    private fun s(id: String, creata: Long = t0, tolta: Boolean = false) = Segnalazione(id, 45.1, 9.2, creata, creata + Segnalazione.DURATA_MS, tolta)

    @Test fun `scritta e riletta resta uguale`() {
        val nuova = Segnalazione.nuova(45.12345, 9.23456, t0, "ab12")
        assertEquals("$t0-ab12", nuova.id)
        assertEquals(nuova, Segnalazione.leggi(nuova.id, Segnalazione.scrivi(nuova, "Ortix Moto 0.3.0")))
    }

    @Test fun `vale due ore`() {
        val x = s("$t0-aaaa")
        assertTrue(x.attiva(t0 + 2 * ora - 1))
        assertFalse(x.attiva(t0 + 2 * ora))
        assertFalse(x.copy(tolta = true).attiva(t0 + 1))
    }

    @Test fun `file non nostri o rovinati non si leggono`() {
        val buona = Segnalazione.scrivi(s("$t0-aaaa"), "x").toString(Charsets.UTF_8)
        assertNull(Segnalazione.leggi("$t0-aaaa", "non è json".toByteArray()))
        assertNull(Segnalazione.leggi("nome-strano", buona.toByteArray()))
        assertNull(Segnalazione.leggi("$t0-aaaa", buona.replace("\"versione\":1", "\"versione\":2").toByteArray()))
        assertNull(Segnalazione.leggi("$t0-aaaa", buona.replace("ortix-moto-segnalazione", "altro").toByteArray()))
        assertNull(Segnalazione.leggi("$t0-aaaa", buona.replace("\"lat\":45.1", "\"lat\":145.1").toByteArray()))
    }

    @Test fun `una scadenza troppo lunga viene accorciata`() {
        val lunga = Segnalazione.scrivi(s("$t0-aaaa").copy(scadeMs = t0 + 99 * ora), "x")
        assertEquals(t0 + Segnalazione.DURATA_MS, Segnalazione.leggi("$t0-aaaa", lunga)!!.scadeMs)
    }

    @Test fun `unione porta nella cartella le nuove del telefono e sul telefono quelle della cartella`() {
        val mia = s("$t0-mia0"); val sua = s("${t0 + 5}-sua0")
        val u = Segnalazione.unisci(listOf(mia), listOf(sua), t0 + 1000)
        assertEquals(setOf(mia, sua), u.tenute.toSet())
        assertEquals(listOf(mia), u.daScrivere)
        assertTrue(u.daEliminare.isEmpty())
    }

    @Test fun `tolta da una parte vale per tutti e viene riscritta nella cartella`() {
        val qui = s("$t0-aaaa", tolta = true); val la = s("$t0-aaaa")
        val u = Segnalazione.unisci(listOf(qui), listOf(la), t0 + 1000)
        assertTrue(u.tenute.single().tolta)
        assertEquals(listOf(qui), u.daScrivere)
        val contrario = Segnalazione.unisci(listOf(la), listOf(qui), t0 + 1000)
        assertTrue(contrario.tenute.single().tolta)
        assertTrue(contrario.daScrivere.isEmpty())
    }

    @Test fun `scaduta da piu di un'ora sparisce da telefono e cartella`() {
        val vecchia = s("$t0-aaaa")
        val appena = Segnalazione.unisci(listOf(vecchia), listOf(vecchia), t0 + 2 * ora + 1000)
        assertEquals(listOf(vecchia), appena.tenute)
        assertTrue(appena.daScrivere.isEmpty() && appena.daEliminare.isEmpty())
        val dopo = Segnalazione.unisci(listOf(vecchia), listOf(vecchia), t0 + 3 * ora)
        assertTrue(dopo.tenute.isEmpty())
        assertEquals(listOf(vecchia.id), dopo.daEliminare)
    }

    @Test fun `senza cartella si tolgono solo le scadute`() {
        val vecchia = s("$t0-aaaa"); val nuova = s("${t0 + 3 * ora}-bbbb", creata = t0 + 3 * ora)
        val u = Segnalazione.unisci(listOf(vecchia, nuova), emptyList(), t0 + 3 * ora + 1)
        assertEquals(listOf(nuova), u.tenute)
        assertTrue(u.daEliminare.isEmpty())
    }
}
