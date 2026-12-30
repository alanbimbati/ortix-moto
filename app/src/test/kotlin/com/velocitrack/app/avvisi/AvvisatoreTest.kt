package com.velocitrack.app.avvisi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Posizioni inventate nella zona finta delle prove. Un grado di latitudine sono circa 111 km. */
class AvvisatoreTest {
    private val velox = Pericolo("v1", Pericolo.Tipo.AUTOVELOX, 45.1000, 9.2000)
    private fun sud(metri: Double) = 45.1000 - metri / 111_195.0

    @Test fun `avvisa una volta sola avvicinandosi da sud verso nord`() {
        val a = Avvisatore()
        assertNull(a.passo(sud(800.0), 9.2, 0.0, 60f, 500, listOf(velox)).vivo)
        val primo = a.passo(sud(450.0), 9.2, 0.0, 60f, 500, listOf(velox))
        assertTrue(primo.suona)
        assertEquals(450.0, primo.vivo!!.distanzaM.toDouble(), 3.0)
        val secondo = a.passo(sud(300.0), 9.2, 0.0, 60f, 500, listOf(velox))
        assertFalse(secondo.suona)
        assertEquals(300.0, secondo.vivo!!.distanzaM.toDouble(), 3.0)
    }

    @Test fun `non avvisa di cio che sta dietro o di lato`() {
        val a = Avvisatore()
        // Si va verso sud: l'autovelox è alle spalle.
        assertNull(a.passo(sud(300.0), 9.2, 180.0, 60f, 500, listOf(velox)).vivo)
        // Si va verso est: è a sinistra, a novanta gradi.
        assertNull(a.passo(sud(300.0), 9.2, 90.0, 60f, 500, listOf(velox)).vivo)
    }

    @Test fun `superato sparisce e al passaggio successivo suona di nuovo`() {
        val a = Avvisatore()
        assertTrue(a.passo(sud(400.0), 9.2, 0.0, 60f, 500, listOf(velox)).suona)
        // Oltre l'autovelox, sempre verso nord: è dietro.
        assertNull(a.passo(sud(-200.0), 9.2, 0.0, 60f, 500, listOf(velox)).vivo)
        // Ci si allontana di parecchio e si torna indietro.
        a.passo(sud(-3000.0), 9.2, 0.0, 60f, 500, listOf(velox))
        assertTrue(a.passo(sud(-400.0), 9.2, 180.0, 60f, 500, listOf(velox)).suona)
    }

    @Test fun `tornando subito indietro non suona due volte`() {
        val a = Avvisatore()
        assertTrue(a.passo(sud(400.0), 9.2, 0.0, 60f, 500, listOf(velox)).suona)
        a.passo(sud(-300.0), 9.2, 0.0, 60f, 500, listOf(velox))
        val ritorno = a.passo(sud(-250.0), 9.2, 180.0, 60f, 500, listOf(velox))
        assertFalse(ritorno.suona)
        assertEquals("v1", ritorno.vivo!!.pericolo.id)
    }

    @Test fun `da fermi o senza direzione non avvisa`() {
        val a = Avvisatore()
        assertNull(a.passo(sud(300.0), 9.2, 0.0, 5f, 500, listOf(velox)).vivo)
        assertNull(a.passo(sud(300.0), 9.2, null, 60f, 500, listOf(velox)).vivo)
        // Ripartendo l'avviso arriva.
        assertTrue(a.passo(sud(280.0), 9.2, 0.0, 30f, 500, listOf(velox)).suona)
    }

    @Test fun `fra due sceglie il piu vicino e la distanza scelta conta`() {
        val a = Avvisatore()
        val lontano = Pericolo("s1", Pericolo.Tipo.CONTROLLO, sud(-300.0), 9.2)
        val passo = a.passo(sud(250.0), 9.2, 0.0, 60f, 1000, listOf(lontano, velox))
        assertEquals("v1", passo.vivo!!.pericolo.id)
        assertNull(Avvisatore().passo(sud(450.0), 9.2, 0.0, 60f, 300, listOf(velox)).vivo)
    }

    @Test fun `vicinissimo basta la distanza`() {
        // A trenta metri la direzione verso il punto non è affidabile.
        assertTrue(Avvisatore().passo(sud(30.0), 9.2, 120.0, 40f, 500, listOf(velox)).suona)
    }

    @Test fun `la segnalazione appena fatta tace finche non ci si allontana`() {
        val a = Avvisatore()
        val mia = Pericolo("s9", Pericolo.Tipo.CONTROLLO, 45.1000, 9.2000)
        a.appenaSegnalato("s9")
        assertNull(a.passo(sud(-20.0), 9.2, 0.0, 60f, 500, listOf(mia)).vivo)
        // Ci si allontana di due chilometri, poi si torna indietro: adesso avvisa.
        assertNull(a.passo(sud(-2000.0), 9.2, 0.0, 60f, 500, listOf(mia)).vivo)
        assertTrue(a.passo(sud(-400.0), 9.2, 180.0, 60f, 500, listOf(mia)).suona)
    }
}
