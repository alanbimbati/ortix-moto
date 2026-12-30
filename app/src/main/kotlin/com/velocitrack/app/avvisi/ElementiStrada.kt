package com.velocitrack.app.avvisi

import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

/** Un punto di cui avvisare: un autovelox fisso di OpenStreetMap o una segnalazione propria. */
data class Pericolo(val id: String, val tipo: Tipo, val lat: Double, val lon: Double) {
    enum class Tipo(val nome: String) { AUTOVELOX("Autovelox"), CONTROLLO("Posto di controllo") }
}

/**
 * Gli «elementi della strada» di Ortix Mappe (docs/ponte-mappe.md): testo compresso con gzip, una riga per
 * elemento, `lat<TAB>lon<TAB>tipo[<TAB>altro]`. Qui servono solo gli autovelox fissi, tipo `C`.
 */
object ElementiStrada {
    const val MASSIMO_BYTE = 64 * 1024 * 1024

    fun autovelox(compresso: ByteArray, regione: String): List<Pericolo> = try {
        val testo = GZIPInputStream(ByteArrayInputStream(compresso)).use { flusso ->
            val uscita = java.io.ByteArrayOutputStream()
            val pezzo = ByteArray(1 shl 16)
            while (true) {
                val letti = flusso.read(pezzo)
                if (letti < 0) break
                uscita.write(pezzo, 0, letti)
                if (uscita.size() > MASSIMO_BYTE) return emptyList()
            }
            uscita.toString("UTF-8")
        }
        righe(testo, regione)
    } catch (e: Exception) {
        emptyList()
    }

    internal fun righe(testo: String, regione: String): List<Pericolo> {
        val trovati = ArrayList<Pericolo>()
        for (riga in testo.lineSequence()) {
            val campi = riga.split('\t')
            if (campi.size < 3 || campi[2] != "C") continue
            val lat = campi[0].toDoubleOrNull() ?: continue
            val lon = campi[1].toDoubleOrNull() ?: continue
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
            trovati += Pericolo("$regione:${campi[0]},${campi[1]}", Pericolo.Tipo.AUTOVELOX, lat, lon)
        }
        return trovati
    }
}
