package com.velocitrack.app.cartella

import com.velocitrack.app.data.SessionEntity
import com.velocitrack.app.data.TelemetrySampleEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private class Telefono : Archivio {
    val sessioni = LinkedHashMap<Long, Pair<SessionEntity, List<TelemetrySampleEntity>>>()
    val cestino = HashSet<String>()
    override suspend fun inizi() = sessioni.keys.toList()
    override suspend fun sessione(inizioMs: Long) = sessioni[inizioMs]
    override suspend fun aggiungi(sessione: SessionEntity, campioni: List<TelemetrySampleEntity>) { sessioni[sessione.startedAtMs] = sessione to campioni }
    override suspend fun togli(inizioMs: Long) { sessioni.remove(inizioMs) }
    override suspend fun eliminate() = cestino

    fun registra(inizio: Long) { sessioni[inizio] = sessioneFinta(inizio) to campioniFinti(inizio) }
    fun elimina(inizio: Long) { sessioni.remove(inizio); cestino += FormatoSessione.id(inizio) }
}

/** Due telefoni e una cartella che Syncthing terrebbe uguale: qui è la stessa cartella. */
class UnioneTest {
    @get:Rule val temporanea = TemporaryFolder()

    private val radice get() = temporanea.root
    private val cartella get() = CartellaFile(radice)
    private fun file(nome: String) = File(File(radice, "sessioni"), nome)
    private suspend fun Telefono.unisci() = Unione.unisci(this, cartella, "prova", adessoMs = 1L)!!

    private val A = INIZIO
    private val B = INIZIO + 86_400_000

    @Test fun `le sessioni del telefono diventano file, una volta sola`() = runTest {
        val telefono = Telefono().apply { registra(A); registra(B) }
        assertEquals(Esito(scritte = 2), telefono.unisci())
        assertTrue(file("20261229T101500.123Z.json").isFile)
        assertTrue(file("20261230T101500.123Z.json").isFile)
        assertEquals(Esito(), telefono.unisci())
        assertEquals(listOf("20261229T101500.123Z.json", "20261230T101500.123Z.json"), File(radice, "sessioni").list()!!.sorted())
    }

    @Test fun `un file arrivato da un altro telefono entra nell'elenco, con i campioni`() = runTest {
        Telefono().apply { registra(A) }.unisci()
        val altro = Telefono()
        assertEquals(Esito(arrivate = 1), altro.unisci())
        val (sessione, campioni) = altro.sessioni.getValue(A)
        assertEquals(sessioneFinta(A), sessione)
        assertEquals(3, campioni.size)
        assertEquals(Esito(), altro.unisci())
    }

    @Test fun `un'eliminazione arriva all'altro telefono e non torna indietro`() = runTest {
        val primo = Telefono().apply { registra(A); registra(B) }
        val secondo = Telefono()
        primo.unisci(); secondo.unisci()
        assertEquals(2, secondo.sessioni.size)

        primo.elimina(A)
        assertEquals(Esito(), primo.unisci())
        assertFalse(file("20261229T101500.123Z.json").exists())
        assertTrue(file("20261229T101500.123Z.eliminata").isFile)

        assertEquals(Esito(eliminate = 1), secondo.unisci())
        assertEquals(setOf(B), secondo.sessioni.keys)
        // Nessuno dei due la riscrive.
        assertEquals(Esito(), primo.unisci()); assertEquals(Esito(), secondo.unisci())
        assertFalse(file("20261229T101500.123Z.json").exists())
    }

    @Test fun `un file che manca senza segnale non e un'eliminazione - si riscrive`() = runTest {
        val telefono = Telefono().apply { registra(A) }
        telefono.unisci()
        file("20261229T101500.123Z.json").delete()
        assertEquals(Esito(scritte = 1), telefono.unisci())
        assertEquals(1, telefono.sessioni.size)
    }

    @Test fun `una cartella nuova e vuota non cancella niente`() = runTest {
        val telefono = Telefono().apply { registra(A); registra(B) }
        assertEquals(Esito(scritte = 2), telefono.unisci())
        File(radice, "sessioni").deleteRecursively()
        assertEquals(Esito(scritte = 2), telefono.unisci())
        assertEquals(2, telefono.sessioni.size)
    }

    @Test fun `una cartella che non si legge non fa niente`() = runTest {
        val telefono = Telefono().apply { registra(A) }
        assertNull(Unione.unisci(telefono, CartellaFile(File(radice, "non-esiste")), "prova", 1L))
        assertEquals(1, telefono.sessioni.size)
    }

    @Test fun `un file eliminato qui mentre la cartella non c'era resta eliminato`() = runTest {
        val primo = Telefono().apply { registra(A) }
        primo.unisci()
        val secondo = Telefono().apply { unisci() }
        // Il secondo elimina senza cartella: il segnale parte alla prossima unione.
        secondo.elimina(A)
        assertEquals(Esito(), secondo.unisci())
        assertTrue(file("20261229T101500.123Z.eliminata").isFile)
        assertEquals(Esito(eliminate = 1), primo.unisci())
        assertTrue(primo.sessioni.isEmpty())
    }

    @Test fun `file rovinati, piu nuovi o estranei restano dove sono e non fermano gli altri`() = runTest {
        Telefono().apply { registra(A) }.unisci()
        val buono = file("20261229T101500.123Z.json").readText()
        file("20261231T000000.000Z.json").writeText(buono.take(200))
        file("20270101T000000.000Z.json").writeText(buono.replace("\"versione\": 1", "\"versione\": 9"))
        file("20270102T000000.000Z.json").writeText(buono)          // nome e contenuto diversi
        file("appunti.txt").writeText("non c'entra")
        file("20261229T101500.123Z.sync-conflict-20261230-101010-ABCDEFG.json").writeText(buono)
        file(".syncthing.20270103T000000.000Z.json.tmp").writeText("a meta")

        val telefono = Telefono()
        val esito = telefono.unisci()
        assertEquals(1, esito.arrivate)
        assertEquals(3, esito.saltati.size)
        assertEquals(setOf(A), telefono.sessioni.keys)
        assertEquals(buono.take(200), file("20261231T000000.000Z.json").readText())
        assertTrue(file("20270101T000000.000Z.json").readText().contains("\"versione\": 9"))
        assertTrue(file("appunti.txt").isFile)
        assertEquals(7, File(radice, "sessioni").list()!!.size)
    }

    @Test fun `la scrittura non lascia file temporanei e riconosce la cartella di Syncthing`() = runTest {
        assertFalse(cartella.diSyncthing())
        File(radice, ".stfolder").mkdir()
        assertTrue(cartella.diSyncthing())
        Telefono().apply { registra(A) }.unisci()
        assertTrue(File(radice, "sessioni").list()!!.none { it.startsWith(".") })
    }
}
