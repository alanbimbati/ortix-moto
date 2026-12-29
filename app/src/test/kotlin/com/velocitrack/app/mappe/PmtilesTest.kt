package com.velocitrack.app.mappe

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PmtilesTest {

    private fun salti(dati: ByteArray) = Salti { da, quanti ->
        val inizio = da.toInt().coerceAtMost(dati.size)
        dati.copyOfRange(inizio, (inizio + quanti).coerceAtMost(dati.size))
    }

    private fun gzip(dati: ByteArray) = ByteArrayOutputStream().also { GZIPOutputStream(it).use { g -> g.write(dati) } }.toByteArray()

    private fun variabile(o: ByteArrayOutputStream, valore: Long) {
        var v = valore
        while (true) {
            val b = (v and 0x7f).toInt(); v = v ushr 7
            if (v == 0L) { o.write(b); return }
            o.write(b or 0x80)
        }
    }

    /** voci: numero, corsa, lunghezza, posto (posto = -1 vuol dire «subito dopo la precedente»). */
    private fun elenco(voci: List<LongArray>): ByteArray {
        val o = ByteArrayOutputStream()
        variabile(o, voci.size.toLong())
        var ultimo = 0L
        voci.forEach { variabile(o, it[0] - ultimo); ultimo = it[0] }
        voci.forEach { variabile(o, it[1]) }
        voci.forEach { variabile(o, it[2]) }
        voci.forEach { variabile(o, if (it[3] < 0) 0 else it[3] + 1) }
        return gzip(o.toByteArray())
    }

    /** Un archivio piccolo con un elenco secondario: z0 nell'elenco principale, z1 in quello secondario. */
    private fun archivio(tipo: Int = 1): ByteArray {
        val a = gzip("zero".toByteArray()); val b = gzip("uno-due".toByteArray()); val c = gzip("quattro".toByteArray())
        val tessere = a + b + c
        // Numeri: z0 = 0; z1 = 1..4. Il numero 1 vale per due tessere (corsa 2), il 3 manca.
        val foglia = elenco(listOf(longArrayOf(1, 2, b.size.toLong(), a.size.toLong()), longArrayOf(4, 1, c.size.toLong(), -1)))
        val radice = elenco(listOf(longArrayOf(0, 1, a.size.toLong(), 0), longArrayOf(1, 0, foglia.size.toLong(), 0)))
        val t = ByteBuffer.allocate(127).order(ByteOrder.LITTLE_ENDIAN)
        t.put("PMTiles".toByteArray()).put(3)
        val postoFoglie = 127L + radice.size
        val postoTessere = postoFoglie + foglia.size
        t.putLong(127).putLong(radice.size.toLong()).putLong(0).putLong(0)
        t.putLong(postoFoglie).putLong(foglia.size.toLong()).putLong(postoTessere).putLong(tessere.size.toLong())
        t.putLong(4).putLong(3).putLong(3)
        t.put(1).put(2).put(2).put(tipo.toByte()).put(0).put(1)
        t.putInt(90_000_000).putInt(450_000_000).putInt(94_000_000).putInt(452_000_000)
        t.put(0).putInt(0).putInt(0)
        return t.array() + radice + foglia + tessere
    }

    @Test fun `i numeri delle tessere seguono la curva di Hilbert della specifica`() {
        assertEquals(0L, Pmtiles.numero(0, 0, 0))
        assertEquals(listOf(1L, 2L, 3L, 4L), listOf(Pmtiles.numero(1, 0, 0), Pmtiles.numero(1, 0, 1), Pmtiles.numero(1, 1, 1), Pmtiles.numero(1, 1, 0)))
        assertEquals(5L, Pmtiles.numero(2, 0, 0))
        assertEquals(19_078_479L, Pmtiles.numero(12, 3423, 1763))
    }

    @Test fun `legge intestazione, elenco principale ed elenco secondario`() {
        val p = Pmtiles(salti(archivio()))
        assertEquals(0, p.zoomMin); assertEquals(1, p.zoomMax)
        assertEquals(9.0, p.ovest, 1e-9); assertEquals(45.0, p.sud, 1e-9); assertEquals(9.4, p.est, 1e-9); assertEquals(45.2, p.nord, 1e-9)
        assertArrayEquals("zero".toByteArray(), p.tessera(0, 0, 0))
        assertArrayEquals("uno-due".toByteArray(), p.tessera(1, 0, 0))
        assertArrayEquals("la corsa copre anche la tessera dopo", "uno-due".toByteArray(), p.tessera(1, 0, 1))
        assertNull("la tessera 3 non c'è", p.tessera(1, 1, 1))
        assertArrayEquals("posto zero = subito dopo la precedente", "quattro".toByteArray(), p.tessera(1, 1, 0))
    }

    @Test fun `fuori dagli zoom o dai bordi non c'e niente`() {
        val p = Pmtiles(salti(archivio()))
        assertNull(p.tessera(2, 0, 0)); assertNull(p.tessera(1, 2, 0)); assertNull(p.tessera(1, 0, -1))
    }

    @Test fun `un file che non e un archivio viene rifiutato`() {
        assertThrows(IOException::class.java) { Pmtiles(salti("{\"version\":8}".toByteArray())) }
        assertThrows(IOException::class.java) { Pmtiles(salti(ByteArray(200))) }
        assertThrows("tessere non vettoriali", IOException::class.java) { Pmtiles(salti(archivio(tipo = 2))) }
        val tronco = archivio().copyOf(140)
        assertThrows(Exception::class.java) { Pmtiles(salti(tronco)) }
    }

    /** L'archivio del ponte finto è scritto da un programma Python con un'altra formula per i numeri: devono andare d'accordo. */
    @Test fun `legge la mappa inventata del ponte finto`() {
        val file = File("../prove/ponte-finto/src/main/assets/finta.pmtiles")
        assertTrue("manca ${file.path}: lancia prove/ponte-finto/genera.py", file.isFile)
        val p = Pmtiles(salti(file.readBytes()))
        assertEquals(14, p.zoomMax)
        assertNotNull(p.tessera(0, 0, 0))
        // La tessera di zoom 14 che contiene il punto finto 45.12 N, 9.25 E.
        val n = 1 shl 14
        val x = ((9.25 + 180) / 360 * n).toInt()
        val y = ((1 - Math.log(Math.tan(Math.toRadians(45.12)) + 1 / Math.cos(Math.toRadians(45.12))) / Math.PI) / 2 * n).toInt()
        val tessera = p.tessera(14, x, y)
        assertNotNull(tessera)
        assertTrue("dentro ci sono le strade", String(tessera!!, Charsets.ISO_8859_1).contains("transportation"))
        assertNull("lontano dalla zona finta non c'è niente", p.tessera(14, 0, 0))
    }
}
