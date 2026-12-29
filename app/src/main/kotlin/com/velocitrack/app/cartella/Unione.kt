package com.velocitrack.app.cartella

import com.velocitrack.app.data.SessionEntity
import com.velocitrack.app.data.TelemetrySampleEntity

/** Le sessioni che stanno sul telefono, viste dall'unione. L'identità è l'inizio in millisecondi. */
interface Archivio {
    suspend fun inizi(): List<Long>
    suspend fun sessione(inizioMs: Long): Pair<SessionEntity, List<TelemetrySampleEntity>>?
    suspend fun aggiungi(sessione: SessionEntity, campioni: List<TelemetrySampleEntity>)
    suspend fun togli(inizioMs: Long)
    /** Identità delle sessioni eliminate su questo telefono: restano per sempre, sono poche. */
    suspend fun eliminate(): Set<String>
}

data class Esito(
    val scritte: Int = 0,
    val arrivate: Int = 0,
    val eliminate: Int = 0,
    /** File lasciati dove sono, con il motivo: versione più nuova, rovinati, non scrivibili. */
    val saltati: List<String> = emptyList(),
) {
    val cambiato get() = scritte + arrivate + eliminate > 0
}

/**
 * Tiene uguali telefono e cartella. Le regole sono in docs/formato-dati.md; in breve:
 * un file che manca non è un'eliminazione, lo è solo il suo `.eliminata`.
 */
object Unione {

    /** Null se la cartella non si legge: allora non si è fatto niente. */
    suspend fun unisci(archivio: Archivio, cartella: Cartella, scrittoDa: String, adessoMs: Long): Esito? {
        val voci = cartella.voci() ?: return null
        val file = HashSet<String>()
        val segnali = HashSet<String>()
        for (voce in voci) {
            val nome = voce.nome
            // Le copie di conflitto di Syncthing sono uguali all'originale: i file non cambiano mai.
            if (nome.startsWith(".") || ".sync-conflict-" in nome) continue
            when {
                nome.endsWith(FormatoSessione.ESTENSIONE) ->
                    nome.removeSuffix(FormatoSessione.ESTENSIONE).takeIf { FormatoSessione.inizio(it) != null }?.let { file += it }
                nome.endsWith(FormatoSessione.ELIMINATA) ->
                    nome.removeSuffix(FormatoSessione.ELIMINATA).takeIf { FormatoSessione.inizio(it) != null }?.let { segnali += it }
            }
        }

        var scritte = 0; var arrivate = 0; var eliminate = 0
        val saltati = mutableListOf<String>()

        // 1. Le eliminazioni fatte qui diventano segnali nella cartella.
        for (id in archivio.eliminate()) {
            if (id in segnali || FormatoSessione.inizio(id) == null) continue
            if (cartella.scrivi(id + FormatoSessione.ELIMINATA, FormatoSessione.segnaleEliminata(adessoMs))) segnali += id
            else saltati += "$id: segnale di eliminazione non scritto"
        }

        // 2. Ogni segnale toglie la sessione dal telefono e il file dalla cartella.
        val sulTelefono = archivio.inizi().toMutableSet()
        for (id in segnali) {
            val inizio = FormatoSessione.inizio(id) ?: continue
            if (sulTelefono.remove(inizio)) { archivio.togli(inizio); eliminate++ }
            if (id in file && cartella.elimina(id + FormatoSessione.ESTENSIONE)) file -= id
        }

        // 3. I file che il telefono non ha.
        for (id in file) {
            val inizio = FormatoSessione.inizio(id) ?: continue
            if (id in segnali || inizio in sulTelefono) continue
            val nome = id + FormatoSessione.ESTENSIONE
            val contenuto = cartella.leggi(nome)
            if (contenuto == null) { saltati += "$nome: non si legge"; continue }
            when (val letta = FormatoSessione.leggi(contenuto)) {
                is Letta.NonNostra -> saltati += "$nome: ${letta.motivo}"
                is Letta.Rovinata -> saltati += "$nome: ${letta.motivo}"
                is Letta.Sessione ->
                    if (letta.sessione.startedAtMs != inizio) saltati += "$nome: nome e contenuto non coincidono"
                    else { archivio.aggiungi(letta.sessione, letta.campioni); sulTelefono += inizio; arrivate++ }
            }
        }

        // 4. Le sessioni del telefono che nella cartella non ci sono.
        for (inizio in sulTelefono) {
            val id = FormatoSessione.id(inizio)
            if (id in file || id in segnali) continue
            val (sessione, campioni) = archivio.sessione(inizio) ?: continue
            val testo = FormatoSessione.scrivi(sessione, campioni, scrittoDa).toByteArray()
            when {
                testo.size > FormatoSessione.MASSIMO_BYTE -> saltati += "$id: sessione troppo grande per la cartella"
                cartella.scrivi(id + FormatoSessione.ESTENSIONE, testo) -> scritte++
                else -> saltati += "$id: non scritta"
            }
        }
        return Esito(scritte, arrivate, eliminate, saltati)
    }
}
