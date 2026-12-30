package com.velocitrack.app.cartella

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.velocitrack.app.BuildConfig
import com.velocitrack.app.data.SessionDao
import com.velocitrack.app.data.SessionEntity
import com.velocitrack.app.data.TelemetrySampleEntity
import it.ortix.centro.CentroOrtix
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val Context.cartellaDataStore by preferencesDataStore(name = "cartella")
private val SCELTA = stringPreferencesKey("cartella_scelta")
private val ELIMINATE = stringSetPreferencesKey("eliminate")

enum class Origine { NESSUNA, ORTIX, SCELTA }

/** Che cosa mostrare della cartella dei dati. Lo stato non è mai detto dal solo colore: c'è sempre la frase. */
data class StatoCartella(
    val origine: Origine = Origine.NESSUNA,
    /** Ortix c'è e riconosce quest'app. */
    val ortix: Boolean = false,
    /** Vero solo se Ortix dice che in questo momento un altro dispositivo ha tutto. */
    val sincronizzata: Boolean = false,
    val frase: String = "Le sessioni stanno solo su questo telefono.",
    val conflitti: Int = 0,
    val ultima: Esito? = null,
    val leggibile: Boolean = true,
    val inCorso: Boolean = false,
    /** Codice di stato di Ortix (contratto 2), solo con la cartella di Ortix. */
    val codice: String? = null,
    /** Ortix è installato, anche se non risponde. */
    val installato: Boolean = false,
    /** Altri dispositivi della cartella di Ortix: nome e stato a parole. */
    val dispositivi: List<Pair<String, String>> = emptyList(),
    /** L'ultima richiesta a Ortix non è riuscita ad aprirlo. */
    val richiestaFallita: Boolean = false,
)

/** Titoli brevi comuni a tutte le app Ortix (contratto 2). «Sincronizzata» solo con il codice `aggiornata`. */
fun titoloCodice(codice: String?): String = when (codice) {
    CentroOrtix.Codici.NON_ASSEGNATA -> "Nessuna cartella"
    CentroOrtix.Codici.NON_COLLEGATA -> "Non collegata"
    CentroOrtix.Codici.COLLEGATA -> "Condivisa · in attesa"
    CentroOrtix.Codici.IN_CORSO -> "Sincronizzazione in corso"
    CentroOrtix.Codici.AGGIORNATA -> "✓ Sincronizzata"
    CentroOrtix.Codici.SPENTO -> "Sincronizzazione spenta"
    CentroOrtix.Codici.ATTESA -> "Sincronizzazione in attesa"
    CentroOrtix.Codici.ERRORE -> "Problema con la sincronizzazione"
    CentroOrtix.Codici.IGNORATA -> "Esclusa dalla sincronizzazione"
    else -> "Stato non disponibile"
}

/** Lo stato di un dispositivo a parole, uguale in tutte le app Ortix. */
fun statoDispositivo(collegato: Boolean, aggiornato: Boolean): String = when {
    aggiornato -> "allineato adesso"
    collegato -> "collegato, non ancora allineato"
    else -> "non collegato"
}

const val ORTIX_MANCA = "Per tenere questi dati uguali sui tuoi dispositivi serve l'app Ortix."
const val ORTIX_NON_RISPONDE = "Ortix non risponde. Aprilo una volta e torna qui; se non basta, aggiornalo."
const val ORTIX_NON_APERTO = "Non sono riuscito ad aprire Ortix. Aprilo e riprova."

/**
 * La cartella dei dati: quella che assegna Ortix, altrimenti una scelta a mano. Dopo ogni
 * salvataggio, eliminazione e ritorno in primo piano tiene uguali telefono e cartella.
 */
class CartellaDati(
    private val context: Context,
    private val dao: SessionDao,
    private val scope: CoroutineScope,
    private val condivisi: com.velocitrack.app.condivisi.DatiCondivisi? = null,
    private val dopoUnione: () -> Unit = {},
) {
    private val centro = CentroOrtix(context)
    private val uno = Mutex()
    private val _stato = MutableStateFlow(StatoCartella())
    val stato: StateFlow<StatoCartella> = _stato.asStateFlow()

    private val archivio = object : Archivio {
        override suspend fun inizi() = dao.startTimes()
        override suspend fun sessione(inizioMs: Long) = dao.getSessionByStart(inizioMs)?.let { it to dao.getSamples(it.id) }
        override suspend fun aggiungi(sessione: SessionEntity, campioni: List<TelemetrySampleEntity>) {
            dao.insertSessionWithSamples(sessione.copy(id = 0), campioni.map { it.copy(id = 0) })
        }
        override suspend fun togli(inizioMs: Long) = dao.deleteByStart(inizioMs)
        override suspend fun eliminate(): Set<String> = context.cartellaDataStore.data.first()[ELIMINATE].orEmpty()
    }

    fun sincronizza() { scope.launch { unisci() } }

    /** Elimina sul telefono e lascia il segnale per gli altri dispositivi. */
    suspend fun elimina(sessione: SessionEntity) {
        context.cartellaDataStore.edit { it[ELIMINATE] = it[ELIMINATE].orEmpty() + FormatoSessione.id(sessione.startedAtMs) }
        dao.deleteSession(sessione)
        dopoUnione()
        unisci()
    }

    suspend fun unisci() = uno.withLock {
        _stato.value = _stato.value.copy(inCorso = true)
        val nuovo = withContext(Dispatchers.IO) {
            val (apri, base) = apri()
            // Parcheggio e segnalazioni: con la cartella si uniscono, senza si tolgono solo le scadute.
            runCatching { condivisi?.unisci(apri, "Ortix Moto ${BuildConfig.VERSION_NAME}", System.currentTimeMillis()) }
            val cartella = apri?.invoke(FormatoSessione.SOTTOCARTELLA) ?: return@withContext base
            val esito = try {
                Unione.unisci(archivio, cartella, "Ortix Moto ${BuildConfig.VERSION_NAME}", System.currentTimeMillis())
            } catch (e: Exception) {
                null
            }
            when {
                esito == null -> base.copy(leggibile = false, sincronizzata = false, frase = "La cartella dei dati non si riesce a leggere. " + base.frase)
                base.origine == Origine.SCELTA -> base.copy(
                    ultima = esito,
                    frase = if (cartella.diSyncthing()) "Cartella scelta a mano, di Syncthing (contiene .stfolder). L'app non sa se gli altri dispositivi hanno ricevuto i file."
                    else "Cartella scelta a mano. Non contiene .stfolder: Syncthing non la sta copiando altrove.",
                )
                else -> base.copy(ultima = esito)
            }
        }
        _stato.value = nuovo
        if (nuovo.ultima?.cambiato == true) dopoUnione()
    }

    /** Il modo di aprire una sottocartella della cartella dei dati, o null se una cartella non c'è. */
    private suspend fun apri(): Pair<((String) -> Cartella)?, StatoCartella> {
        val installato = CentroOrtix.impronta(context, CentroOrtix.PACCHETTO) != null
        val stato = centro.stato()
        if (stato.disponibile && stato.assegnata) {
            val accesso = centro.accesso(stato)
            val cartella: ((String) -> Cartella)? = accesso?.cartella?.let { radice -> { sotto: String -> CartellaFile(radice, sotto) } }
                ?: accesso?.uri?.let { uri -> { sotto: String -> CartellaDocumenti(context, uri, sotto) } }
            val base = StatoCartella(
                Origine.ORTIX, ortix = true, sincronizzata = stato.aggiornata, frase = stato.spiegazione, conflitti = stato.conflitti,
                codice = stato.codice, installato = true,
                dispositivi = centro.dispositivi().map { it.nome to statoDispositivo(it.collegato, it.aggiornato) },
            )
            if (cartella != null) return cartella to base
        }
        val scelta = context.cartellaDataStore.data.first()[SCELTA]
        if (scelta != null) return { sotto: String -> CartellaDocumenti(context, Uri.parse(scelta), sotto) } to StatoCartella(Origine.SCELTA, ortix = stato.disponibile, installato = installato)
        return null to StatoCartella(
            Origine.NESSUNA, ortix = stato.disponibile, installato = installato,
            // Se Ortix è installato ma non risponde, la sua spiegazione («versione vecchia…») non va mostrata.
            frase = when {
                stato.disponibile -> "Ortix non ha ancora assegnato una cartella a Ortix Moto. Le sessioni stanno solo su questo telefono."
                installato -> "$ORTIX_NON_RISPONDE Le sessioni stanno solo su questo telefono."
                else -> "$ORTIX_MANCA Le sessioni stanno solo su questo telefono; in alternativa puoi scegliere a mano una cartella di Syncthing."
            },
        )
    }

    fun chiediAOrtix(activity: Activity) = esito(centro.richiediCartella(activity))
    fun condividi(activity: Activity) = esito(centro.richiediCondivisione(activity))
    fun smettiDiCondividere(activity: Activity) = esito(centro.richiediRevoca(activity))

    /** Se Ortix non si apre lo si dice: l'esito vero si rilegge al ritorno in primo piano. */
    private fun esito(aperto: Boolean): Boolean {
        _stato.value = _stato.value.copy(richiestaFallita = !aperto)
        return aperto
    }

    /** Cartella scelta con la finestra di Android: l'accesso resta anche dopo un riavvio. */
    suspend fun scegli(albero: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(albero, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        context.cartellaDataStore.edit { it[SCELTA] = albero.toString() }
        unisci()
    }

    /** I file restano nella cartella; le sessioni restano sul telefono. */
    suspend fun dimenticaScelta() {
        val scelta = context.cartellaDataStore.data.first()[SCELTA] ?: return
        runCatching {
            context.contentResolver.releasePersistableUriPermission(Uri.parse(scelta), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        context.cartellaDataStore.edit { it.remove(SCELTA) }
        unisci()
    }

    fun osserva(): Any? = centro.osserva { sincronizza() }
    fun smetti(osservatore: Any?) = centro.smetti(osservatore)
}
