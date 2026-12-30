package com.velocitrack.app.condivisi

import android.content.Context
import com.velocitrack.app.avvisi.Segnalazione
import com.velocitrack.app.cartella.Cartella
import com.velocitrack.app.parcheggio.Parcheggio
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import kotlin.random.Random

/**
 * Il parcheggio e le segnalazioni: stanno sul telefono (funzionano anche senza cartella) e, quando una cartella
 * dei dati c'è, sono tenuti uguali ai file in `parcheggio/` e `segnalazioni/`. I file sono piccoli e pochi.
 */
class DatiCondivisi(cartellaLocale: File, private val suCambio: () -> Unit = {}) {
    constructor(context: Context, suCambio: () -> Unit = {}) : this(File(context.filesDir, "condivisi"), suCambio)

    private val dir = cartellaLocale.apply { mkdirs() }
    private val fileParcheggio = File(dir, Parcheggio.FILE)
    private val dirSegnalazioni = File(dir, Segnalazione.SOTTOCARTELLA).apply { mkdirs() }

    private val _parcheggio = MutableStateFlow(runCatching { fileParcheggio.takeIf { it.isFile }?.readBytes()?.let(Parcheggio::leggi) }.getOrNull())
    /** Anche quello tolto resta qui, per dirlo agli altri dispositivi: chi mostra usa [attivo]. */
    val parcheggio: StateFlow<Parcheggio?> = _parcheggio.asStateFlow()

    private val _segnalazioni = MutableStateFlow(leggiSegnalazioni())
    val segnalazioni: StateFlow<List<Segnalazione>> = _segnalazioni.asStateFlow()

    private fun leggiSegnalazioni(): List<Segnalazione> = runCatching {
        dirSegnalazioni.listFiles().orEmpty().filter { it.name.endsWith(Segnalazione.ESTENSIONE) }
            .mapNotNull { Segnalazione.leggi(it.name.removeSuffix(Segnalazione.ESTENSIONE), it.readBytes()) }
            .sortedByDescending { it.creataMs }
    }.getOrDefault(emptyList())

    // ---- parcheggio ----

    @Synchronized
    private fun imposta(nuovo: Parcheggio?) {
        _parcheggio.value = nuovo
        runCatching {
            if (nuovo == null) fileParcheggio.delete() else scriviIntero(fileParcheggio, Parcheggio.scrivi(nuovo, "Ortix Moto"))
            // Sul telefono resta solo la foto del parcheggio di adesso.
            dir.listFiles().orEmpty().filter { Parcheggio.fotoValida(it.name) && it.name != nuovo?.foto }.forEach { it.delete() }
        }
    }

    fun salvaParcheggio(lat: Double, lon: Double, precisioneM: Float?, adessoMs: Long = System.currentTimeMillis()) {
        imposta(Parcheggio(lat, lon, adessoMs, precisioneM)); suCambio()
    }

    fun nota(testo: String, adessoMs: Long = System.currentTimeMillis()) {
        val p = _parcheggio.value?.takeIf { !it.tolto } ?: return
        imposta(p.copy(nota = testo.trim().take(Parcheggio.NOTA_MASSIMA), modificatoMs = maxOf(adessoMs, p.modificatoMs + 1))); suCambio()
    }

    /** [jpeg] è già rimpicciolita. */
    fun foto(jpeg: ByteArray, adessoMs: Long = System.currentTimeMillis()) {
        val p = _parcheggio.value?.takeIf { !it.tolto } ?: return
        val nome = Parcheggio.nomeFoto(adessoMs)
        if (!runCatching { scriviIntero(File(dir, nome), jpeg) }.isSuccess) return
        imposta(p.copy(foto = nome, modificatoMs = maxOf(adessoMs, p.modificatoMs + 1))); suCambio()
    }

    fun togliParcheggio(adessoMs: Long = System.currentTimeMillis()) {
        val p = _parcheggio.value ?: return
        imposta(p.copy(tolto = true, foto = null, nota = "", modificatoMs = maxOf(adessoMs, p.modificatoMs + 1))); suCambio()
    }

    fun fileFoto(p: Parcheggio?): File? = p?.foto?.let { File(dir, it) }?.takeIf { it.isFile }

    // ---- segnalazioni ----

    @Synchronized
    private fun impostaSegnalazioni(nuove: List<Segnalazione>) {
        val prima = _segnalazioni.value
        if (prima == nuove) return
        _segnalazioni.value = nuove
        runCatching {
            val nomi = nuove.map { it.id + Segnalazione.ESTENSIONE }.toSet()
            dirSegnalazioni.listFiles().orEmpty().filter { it.name !in nomi }.forEach { it.delete() }
            val vecchie = prima.associateBy { it.id }
            nuove.filter { vecchie[it.id] != it }.forEach { scriviIntero(File(dirSegnalazioni, it.id + Segnalazione.ESTENSIONE), Segnalazione.scrivi(it, "Ortix Moto")) }
        }
    }

    fun segnala(lat: Double, lon: Double, adessoMs: Long = System.currentTimeMillis()): Segnalazione {
        val caso = (1..4).map { "abcdefghijklmnopqrstuvwxyz0123456789"[Random.nextInt(36)] }.joinToString("")
        val nuova = Segnalazione.nuova(lat, lon, adessoMs, caso)
        synchronized(this) { impostaSegnalazioni(listOf(nuova) + _segnalazioni.value) }
        suCambio()
        return nuova
    }

    fun togliSegnalazione(id: String) {
        synchronized(this) { impostaSegnalazioni(_segnalazioni.value.map { if (it.id == id) it.copy(tolta = true) else it }) }
        suCambio()
    }

    // ---- unione con la cartella ----

    /** Da chiamare fuori dal filo principale. [apri] è null quando non c'è una cartella dei dati. */
    fun unisci(apri: ((String) -> Cartella)?, scrittoDa: String, adessoMs: Long) {
        runCatching { unisciParcheggio(apri?.invoke(Parcheggio.SOTTOCARTELLA), scrittoDa) }
        runCatching { unisciSegnalazioni(apri?.invoke(Segnalazione.SOTTOCARTELLA), scrittoDa, adessoMs) }
    }

    private fun unisciParcheggio(cartella: Cartella?, scrittoDa: String) {
        val voci = cartella?.voci() ?: return
        val remoto = if (voci.any { it.nome == Parcheggio.FILE }) cartella.leggi(Parcheggio.FILE)?.let(Parcheggio::leggi) else null
        // C'è un file che non si capisce (versione più nuova, rovinato): non lo si sovrascrive.
        if (remoto == null && voci.any { it.nome == Parcheggio.FILE }) return
        val locale = _parcheggio.value
        val vince = Parcheggio.piuRecente(locale, remoto)
        if (vince != null && vince !== locale) {
            vince.foto?.let { nome ->
                val file = File(dir, nome)
                if (!file.isFile) cartella.leggi(nome)?.let { runCatching { scriviIntero(file, it) } }
            }
            // Se nel frattempo il parcheggio è cambiato qui, vale quello: alla prossima unione si riconfronta.
            synchronized(this) { if (_parcheggio.value === locale) imposta(vince) }
        } else if (locale != null && remoto != locale) {
            locale.foto?.let { nome ->
                if (voci.none { it.nome == nome }) File(dir, nome).takeIf { it.isFile }?.let { cartella.scrivi(nome, it.readBytes()) }
            }
            cartella.scrivi(Parcheggio.FILE, Parcheggio.scrivi(locale, scrittoDa))
        }
        val tenuta = _parcheggio.value?.takeIf { !it.tolto }?.foto
        voci.filter { Parcheggio.fotoValida(it.nome) && it.nome != tenuta }.forEach { cartella.elimina(it.nome) }
    }

    private fun unisciSegnalazioni(cartella: Cartella?, scrittoDa: String, adessoMs: Long) {
        val voci = cartella?.voci()
        val remote = voci.orEmpty()
            .filter { it.nome.endsWith(Segnalazione.ESTENSIONE) && !it.nome.startsWith(".") && ".sync-conflict-" !in it.nome && it.dimensione < 4096 }
            .mapNotNull { voce -> cartella?.leggi(voce.nome)?.let { Segnalazione.leggi(voce.nome.removeSuffix(Segnalazione.ESTENSIONE), it) } }
        val unite = synchronized(this) {
            Segnalazione.unisci(_segnalazioni.value, remote, adessoMs).also { impostaSegnalazioni(it.tenute) }
        }
        if (cartella == null || voci == null) return
        unite.daScrivere.forEach { cartella.scrivi(it.id + Segnalazione.ESTENSIONE, Segnalazione.scrivi(it, scrittoDa)) }
        unite.daEliminare.forEach { cartella.elimina(it + Segnalazione.ESTENSIONE) }
    }

    private fun scriviIntero(file: File, contenuto: ByteArray) {
        val provvisorio = File(file.parentFile, file.name + ".tmp")
        provvisorio.writeBytes(contenuto)
        if (!provvisorio.renameTo(file)) { provvisorio.delete(); error("scrittura non riuscita") }
    }
}

/** Il parcheggio da mostrare: quello tolto non conta. */
val Parcheggio?.attivo: Parcheggio? get() = this?.takeIf { !it.tolto }
