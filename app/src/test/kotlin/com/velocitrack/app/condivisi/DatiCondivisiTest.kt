package com.velocitrack.app.condivisi

import com.velocitrack.app.cartella.Cartella
import com.velocitrack.app.cartella.CartellaFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Due telefoni finti e una cartella in comune, come farebbe Syncthing quando ha finito di copiare. */
class DatiCondivisiTest {
    @get:Rule val tmp = TemporaryFolder()
    private val t0 = 1_800_000_000_000L
    private val ora = 60 * 60 * 1000L

    private fun telefono(nome: String) = DatiCondivisi(tmp.newFolder(nome))
    private fun apri(radice: File): (String) -> Cartella = { sotto -> CartellaFile(radice, sotto) }

    @Test fun `il parcheggio salvato su un telefono arriva all'altro, con nota e foto`() {
        val cartella = tmp.newFolder("Moto")
        val a = telefono("a"); val b = telefono("b")
        a.salvaParcheggio(45.1, 9.2, 5f, t0)
        a.nota("Fila B", t0 + 10)
        a.foto(byteArrayOf(1, 2, 3), t0 + 20)
        a.unisci(apri(cartella), "A", t0 + 30)
        assertTrue(File(cartella, "parcheggio/parcheggio.json").isFile)
        b.unisci(apri(cartella), "B", t0 + 40)
        val arrivato = b.parcheggio.value.attivo!!
        assertEquals(45.1, arrivato.lat, 1e-9); assertEquals("Fila B", arrivato.nota)
        assertEquals(listOf<Byte>(1, 2, 3), b.fileFoto(arrivato)!!.readBytes().toList())
    }

    @Test fun `tolto su un telefono sparisce anche dall'altro e la foto se ne va dalla cartella`() {
        val cartella = tmp.newFolder("Moto")
        val a = telefono("a"); val b = telefono("b")
        a.salvaParcheggio(45.1, 9.2, null, t0); a.foto(byteArrayOf(9), t0 + 1)
        a.unisci(apri(cartella), "A", t0 + 2); b.unisci(apri(cartella), "B", t0 + 3)
        assertNotNull(b.parcheggio.value.attivo)
        b.togliParcheggio(t0 + 100)
        b.unisci(apri(cartella), "B", t0 + 101)
        assertTrue(File(cartella, "parcheggio").listFiles()!!.none { it.name.startsWith("foto-") })
        a.unisci(apri(cartella), "A", t0 + 102)
        assertNull(a.parcheggio.value.attivo)
        assertNull(a.fileFoto(a.parcheggio.value))
    }

    @Test fun `un parcheggio piu vecchio nella cartella non cancella quello nuovo del telefono`() {
        val cartella = tmp.newFolder("Moto")
        val a = telefono("a"); val b = telefono("b")
        a.salvaParcheggio(45.1, 9.2, null, t0); a.unisci(apri(cartella), "A", t0 + 1)
        b.salvaParcheggio(45.15, 9.3, null, t0 + 5000)
        b.unisci(apri(cartella), "B", t0 + 5001)
        assertEquals(45.15, b.parcheggio.value!!.lat, 1e-9)
        a.unisci(apri(cartella), "A", t0 + 5002)
        assertEquals(45.15, a.parcheggio.value!!.lat, 1e-9)
    }

    @Test fun `un file di parcheggio che non si capisce non viene sovrascritto`() {
        val cartella = tmp.newFolder("Moto")
        File(cartella, "parcheggio").mkdirs()
        val strano = File(cartella, "parcheggio/parcheggio.json").apply { writeText("{\"formato\":\"ortix-moto-parcheggio\",\"versione\":9}") }
        val a = telefono("a")
        a.salvaParcheggio(45.1, 9.2, null, t0)
        a.unisci(apri(cartella), "A", t0 + 1)
        assertTrue(strano.readText().contains("\"versione\":9"))
    }

    @Test fun `senza cartella il parcheggio resta sul telefono e si rilegge al riavvio`() {
        val dir = tmp.newFolder("solo")
        DatiCondivisi(dir).apply { salvaParcheggio(45.1, 9.2, 4f, t0); unisci(null, "A", t0 + 1) }
        assertEquals(45.1, DatiCondivisi(dir).parcheggio.value.attivo!!.lat, 1e-9)
    }

    @Test fun `una segnalazione arriva all'altro telefono, tolta la toglie a tutti, scaduta sparisce`() {
        val cartella = tmp.newFolder("Moto")
        val a = telefono("a"); val b = telefono("b")
        val s = a.segnala(45.1, 9.2, t0)
        a.unisci(apri(cartella), "A", t0 + 1)
        b.unisci(apri(cartella), "B", t0 + 2)
        assertEquals(listOf(s), b.segnalazioni.value)
        val altra = b.segnala(45.11, 9.21, t0 + 10)
        b.togliSegnalazione(s.id)
        b.unisci(apri(cartella), "B", t0 + 11)
        a.unisci(apri(cartella), "A", t0 + 12)
        assertFalse(a.segnalazioni.value.first { it.id == s.id }.attiva(t0 + 13))
        assertTrue(a.segnalazioni.value.first { it.id == altra.id }.attiva(t0 + 13))
        // Tre ore e passa dopo: via da telefoni e cartella.
        a.unisci(apri(cartella), "A", t0 + 4 * ora); b.unisci(apri(cartella), "B", t0 + 4 * ora)
        assertTrue(a.segnalazioni.value.isEmpty() && b.segnalazioni.value.isEmpty())
        assertTrue(File(cartella, "segnalazioni").listFiles()!!.isEmpty())
    }

    @Test fun `copie di conflitto e file estranei nella cartella vengono lasciati stare`() {
        val cartella = tmp.newFolder("Moto")
        val sotto = File(cartella, "segnalazioni").apply { mkdirs() }
        val estraneo = File(sotto, "appunti.txt").apply { writeText("miei") }
        val conflitto = File(sotto, "$t0-aaaa.sync-conflict-20261230-101010-ABCDEFG.json").apply { writeText("{}") }
        val a = telefono("a"); a.segnala(45.1, 9.2, t0)
        a.unisci(apri(cartella), "A", t0 + 4 * ora)
        assertTrue(estraneo.isFile && conflitto.isFile)
    }
}
