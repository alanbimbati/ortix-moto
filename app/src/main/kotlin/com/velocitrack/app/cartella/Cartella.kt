package com.velocitrack.app.cartella

import java.io.File

/** Un file di una sottocartella della cartella dei dati. */
data class Voce(val nome: String, val dimensione: Long)

/**
 * Una sottocartella della cartella dei dati (`sessioni`, `parcheggio`, `segnalazioni`), comunque ci si arrivi
 * (percorso o documenti).
 * Nessuna funzione lancia eccezioni: una cartella che sparisce a metà non deve fermare l'app.
 */
interface Cartella {
    /** Null se la cartella non si riesce a leggere: è diverso da «vuota». */
    fun voci(): List<Voce>?
    fun leggi(nome: String): ByteArray?
    /** Scrive in un file temporaneo e poi rinomina: gli altri dispositivi non vedono mai un file a metà. */
    fun scrivi(nome: String, contenuto: ByteArray): Boolean
    fun elimina(nome: String): Boolean
    /** Vero se la cartella dei dati contiene `.stfolder`, il segnale di Syncthing. */
    fun diSyncthing(): Boolean
}

/** Syncthing non invia i file che cominciano così. */
internal fun temporaneo(nome: String) = ".syncthing.$nome.tmp"

/** Cartella raggiunta con un percorso: sul PC, nei test, o quando l'app ha accesso ai file. */
class CartellaFile(private val radice: File, sottocartella: String = FormatoSessione.SOTTOCARTELLA) : Cartella {
    private val sessioni = File(radice, sottocartella)

    override fun voci(): List<Voce>? {
        if (!radice.isDirectory) return null
        if (!sessioni.exists()) return emptyList()
        return sessioni.listFiles()?.filter { it.isFile }?.map { Voce(it.name, it.length()) }
    }

    override fun leggi(nome: String): ByteArray? = try {
        File(sessioni, nome).takeIf { it.isFile && it.length() <= FormatoSessione.MASSIMO_BYTE }?.readBytes()
    } catch (e: Exception) {
        null
    }

    override fun scrivi(nome: String, contenuto: ByteArray): Boolean = try {
        sessioni.mkdirs()
        val provvisorio = File(sessioni, temporaneo(nome))
        provvisorio.writeBytes(contenuto)
        provvisorio.renameTo(File(sessioni, nome)).also { if (!it) provvisorio.delete() }
    } catch (e: Exception) {
        false
    }

    override fun elimina(nome: String): Boolean = try {
        val file = File(sessioni, nome)
        !file.exists() || file.delete()
    } catch (e: Exception) {
        false
    }

    override fun diSyncthing(): Boolean = File(radice, ".stfolder").exists()
}
