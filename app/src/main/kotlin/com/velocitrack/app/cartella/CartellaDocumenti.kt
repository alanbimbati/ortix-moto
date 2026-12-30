package com.velocitrack.app.cartella

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

/**
 * Cartella raggiunta come documento: quella data da Ortix, o quella scelta a mano con la finestra
 * di Android. Da Android 11 conoscere il percorso non basta per leggere i file scritti da altri.
 */
class CartellaDocumenti(context: Context, private val albero: Uri, private val sottocartella: String = FormatoSessione.SOTTOCARTELLA) : Cartella {
    private val risolutore = context.applicationContext.contentResolver
    private val radice: String = DocumentsContract.getTreeDocumentId(albero)

    private class Figlio(val id: String, val nome: String, val cartella: Boolean, val dimensione: Long)

    private fun documento(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(albero, id)

    private fun figli(id: String): List<Figlio>? = try {
        risolutore.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(albero, id),
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE),
            null, null, null,
        )?.use { c ->
            val elenco = ArrayList<Figlio>(c.count)
            while (c.moveToNext()) {
                elenco += Figlio(c.getString(0), c.getString(1) ?: continue, c.getString(2) == Document.MIME_TYPE_DIR, if (c.isNull(3)) 0 else c.getLong(3))
            }
            elenco
        }
    } catch (e: Exception) {
        // Accesso tolto, cartella spostata, fornitore fermo: per chi chiama è «non si legge».
        null
    }

    private fun sessioni(crea: Boolean): String? {
        val presenti = figli(radice) ?: return null
        presenti.firstOrNull { it.cartella && it.nome == sottocartella }?.let { return it.id }
        if (!crea) return null
        return try {
            DocumentsContract.createDocument(risolutore, documento(radice), Document.MIME_TYPE_DIR, sottocartella)
                ?.let { DocumentsContract.getDocumentId(it) }
        } catch (e: Exception) {
            null
        }
    }

    private fun trova(nome: String): Figlio? = sessioni(false)?.let { figli(it) }?.firstOrNull { !it.cartella && it.nome == nome }

    override fun voci(): List<Voce>? {
        val presenti = figli(radice) ?: return null
        val id = presenti.firstOrNull { it.cartella && it.nome == sottocartella }?.id ?: return emptyList()
        return figli(id)?.filter { !it.cartella }?.map { Voce(it.nome, it.dimensione) }
    }

    override fun leggi(nome: String): ByteArray? = try {
        trova(nome)?.takeIf { it.dimensione <= FormatoSessione.MASSIMO_BYTE }
            ?.let { risolutore.openInputStream(documento(it.id))?.use { flusso -> flusso.readBytes() } }
    } catch (e: Exception) {
        null
    }

    override fun scrivi(nome: String, contenuto: ByteArray): Boolean {
        val cartella = sessioni(true) ?: return false
        var provvisorio: Uri? = null
        return try {
            // "octet-stream": con un tipo conosciuto Android aggiunge un'estensione al nome.
            provvisorio = DocumentsContract.createDocument(risolutore, documento(cartella), "application/octet-stream", temporaneo(nome)) ?: return false
            risolutore.openOutputStream(provvisorio, "wt")?.use { it.write(contenuto) } ?: return false
            val finale = DocumentsContract.renameDocument(risolutore, provvisorio, nome)
            // Alcuni fornitori rinominano aggiungendo « (1)» invece di rifiutare: quello non è il nostro file.
            (finale != null && figli(cartella)?.any { it.nome == nome } == true).also { riuscito -> if (riuscito) provvisorio = null }
        } catch (e: Exception) {
            false
        } finally {
            provvisorio?.let { runCatching { DocumentsContract.deleteDocument(risolutore, it) } }
        }
    }

    override fun elimina(nome: String): Boolean = try {
        val file = trova(nome)
        file == null || DocumentsContract.deleteDocument(risolutore, documento(file.id))
    } catch (e: Exception) {
        false
    }

    override fun diSyncthing(): Boolean = figli(radice)?.any { it.nome == ".stfolder" } == true
}
