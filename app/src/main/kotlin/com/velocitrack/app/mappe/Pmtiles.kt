package com.velocitrack.app.mappe

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream

/** Lettura a salti: [quanti] byte a partire da [da]. */
fun interface Salti {
    fun leggi(da: Long, quanti: Int): ByteArray
}

/**
 * Lettore di un archivio PMTiles versione 3 (https://github.com/protomaps/PMTiles, spec v3):
 * intestazione di 127 byte, elenchi compressi, tessere trovate per numero lungo la curva di Hilbert.
 * Sa leggere solo ciò che serve qui: elenchi e tessere non compressi o gzip.
 */
class Pmtiles(private val file: Salti) {

    val zoomMin: Int
    val zoomMax: Int
    val ovest: Double
    val sud: Double
    val est: Double
    val nord: Double

    private val inizioElenchi: Long
    private val inizioTessere: Long
    private val compressioneElenchi: Int
    private val compressioneTessere: Int
    private val radice: Elenco
    /** Pochi elenchi secondari tenuti in memoria: un giro ne tocca uno o due. */
    private val foglie = object : LinkedHashMap<Long, Elenco>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Elenco>?) = size > 8
    }

    private class Elenco(val id: LongArray, val corsa: LongArray, val lunghezza: LongArray, val posto: LongArray)

    init {
        val t = ByteBuffer.wrap(file.leggi(0, INTESTAZIONE)).order(ByteOrder.LITTLE_ENDIAN)
        if (t.remaining() < INTESTAZIONE) throw IOException("file troppo corto")
        val firma = ByteArray(7).also { t.get(it) }
        if (!firma.contentEquals("PMTiles".toByteArray())) throw IOException("non è un archivio PMTiles")
        if (t.get().toInt() != 3) throw IOException("versione PMTiles non conosciuta")
        val postoRadice = t.getLong(8)
        val lungaRadice = t.getLong(16)
        inizioElenchi = t.getLong(40)
        inizioTessere = t.getLong(56)
        compressioneElenchi = t.get(97).toInt()
        compressioneTessere = t.get(98).toInt()
        if (t.get(99).toInt() != 1) throw IOException("le tessere non sono vettoriali")
        zoomMin = t.get(100).toInt()
        zoomMax = t.get(101).toInt()
        ovest = t.getInt(102) / 1e7
        sud = t.getInt(106) / 1e7
        est = t.getInt(110) / 1e7
        nord = t.getInt(114) / 1e7
        if (lungaRadice <= 0 || lungaRadice > MASSIMO_ELENCO) throw IOException("elenco principale non valido")
        radice = elenco(postoRadice, lungaRadice.toInt())
    }

    /** La tessera già decompressa, o null se l'archivio non la contiene. */
    @Synchronized
    fun tessera(z: Int, x: Int, y: Int): ByteArray? {
        if (z < zoomMin || z > zoomMax || x < 0 || y < 0 || x >= (1 shl z) || y >= (1 shl z)) return null
        val numero = numero(z, x, y)
        var elenco = radice
        repeat(4) {
            val i = ultimoFinoA(elenco.id, numero)
            if (i < 0) return null
            if (elenco.corsa[i] > 0) {
                if (numero >= elenco.id[i] + elenco.corsa[i]) return null
                val lunga = elenco.lunghezza[i]
                if (lunga <= 0 || lunga > MASSIMA_TESSERA) return null
                return apri(file.leggi(inizioTessere + elenco.posto[i], lunga.toInt()), compressioneTessere)
            }
            val posto = inizioElenchi + elenco.posto[i]
            val lunga = elenco.lunghezza[i]
            if (lunga <= 0 || lunga > MASSIMO_ELENCO) throw IOException("elenco secondario non valido")
            elenco = foglie.getOrPut(posto) { elenco(posto, lunga.toInt()) }
        }
        throw IOException("elenchi troppo annidati")
    }

    private fun elenco(posto: Long, lunga: Int): Elenco {
        val b = ByteBuffer.wrap(apri(file.leggi(posto, lunga), compressioneElenchi))
        val n = variabile(b)
        if (n < 0 || n > b.remaining()) throw IOException("elenco non valido")
        val quante = n.toInt()
        val id = LongArray(quante); val corsa = LongArray(quante); val lunghezza = LongArray(quante); val dove = LongArray(quante)
        var ultimo = 0L
        for (i in 0 until quante) { ultimo += variabile(b); id[i] = ultimo }
        for (i in 0 until quante) corsa[i] = variabile(b)
        for (i in 0 until quante) lunghezza[i] = variabile(b)
        for (i in 0 until quante) {
            val v = variabile(b)
            // Zero vuol dire «subito dopo la voce precedente».
            dove[i] = if (v == 0L && i > 0) dove[i - 1] + lunghezza[i - 1] else v - 1
        }
        return Elenco(id, corsa, lunghezza, dove)
    }

    companion object {
        const val INTESTAZIONE = 127
        private const val MASSIMO_ELENCO = 16L * 1024 * 1024
        private const val MASSIMA_TESSERA = 16L * 1024 * 1024

        /** Numero della tessera: tutte quelle degli zoom più bassi, poi il posto lungo la curva di Hilbert. */
        fun numero(z: Int, x: Int, y: Int): Long {
            var prima = 0L
            for (t in 0 until z) prima += 1L shl (2 * t)
            val n = 1L shl z
            var xx = x.toLong(); var yy = y.toLong(); var d = 0L
            var s = n / 2
            while (s > 0) {
                val rx = if (xx and s > 0L) 1L else 0L
                val ry = if (yy and s > 0L) 1L else 0L
                d += s * s * ((3L * rx) xor ry)
                if (ry == 0L) {
                    if (rx == 1L) { xx = n - 1 - xx; yy = n - 1 - yy }
                    val t = xx; xx = yy; yy = t
                }
                s /= 2
            }
            return prima + d
        }

        private fun ultimoFinoA(ordinati: LongArray, valore: Long): Int {
            var basso = 0; var alto = ordinati.size - 1; var trovato = -1
            while (basso <= alto) {
                val mezzo = (basso + alto) ushr 1
                if (ordinati[mezzo] <= valore) { trovato = mezzo; basso = mezzo + 1 } else alto = mezzo - 1
            }
            return trovato
        }

        private fun variabile(b: ByteBuffer): Long {
            var valore = 0L; var passo = 0
            while (true) {
                if (!b.hasRemaining() || passo > 63) throw IOException("numero non valido nell'elenco")
                val byte = b.get().toInt()
                valore = valore or ((byte and 0x7f).toLong() shl passo)
                if (byte and 0x80 == 0) return valore
                passo += 7
            }
        }

        private fun apri(dati: ByteArray, compressione: Int): ByteArray = when (compressione) {
            1 -> dati
            2 -> GZIPInputStream(ByteArrayInputStream(dati)).use { ingresso ->
                val uscita = ByteArrayOutputStream(dati.size * 4)
                val pezzo = ByteArray(16 * 1024)
                while (true) {
                    val letti = ingresso.read(pezzo)
                    if (letti < 0) break
                    uscita.write(pezzo, 0, letti)
                    if (uscita.size() > 64 * 1024 * 1024) throw IOException("dati troppo grandi")
                }
                uscita.toByteArray()
            }
            // 0 = non dichiarata: si guarda se comincia come gzip.
            0 -> if (dati.size > 2 && dati[0] == 0x1f.toByte() && dati[1] == 0x8b.toByte()) apri(dati, 2) else dati
            else -> throw IOException("compressione non gestita ($compressione)")
        }
    }
}
