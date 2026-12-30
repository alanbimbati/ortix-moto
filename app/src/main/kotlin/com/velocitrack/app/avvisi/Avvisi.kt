package com.velocitrack.app.avvisi

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import com.velocitrack.app.condivisi.DatiCondivisi
import com.velocitrack.app.location.LocationSample
import com.velocitrack.app.mappe.PonteMappe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Le scelte sugli avvisi. Sono poche e servono subito: stanno nelle preferenze semplici. */
data class ScelteAvvisi(
    val autovelox: Boolean = true,
    val segnalazioni: Boolean = true,
    val suono: Boolean = true,
    val vibrazione: Boolean = true,
    val distanzaM: Int = Avvisatore.DISTANZA_PREDEFINITA,
)

/** Che cosa si sa degli autovelox fissi: quanti, oppure perché non ci sono. */
data class StatoAutovelox(val quanti: Int? = null, val frase: String = "Non ancora cercati.")

/**
 * Autovelox fissi (da Ortix Mappe) e segnalazioni proprie: li tiene in memoria, decide quando avvisare e
 * fa suonare e vibrare il telefono. Vive con l'app, così avvisa anche a schermo spento durante la registrazione.
 */
class Avvisi(private val context: Context, private val scope: CoroutineScope, private val condivisi: DatiCondivisi) {
    private val preferenze = context.getSharedPreferences("avvisi", Context.MODE_PRIVATE)
    private val _scelte = MutableStateFlow(
        ScelteAvvisi(
            autovelox = preferenze.getBoolean("autovelox", true),
            segnalazioni = preferenze.getBoolean("segnalazioni", true),
            suono = preferenze.getBoolean("suono", true),
            vibrazione = preferenze.getBoolean("vibrazione", true),
            distanzaM = preferenze.getInt("distanza", Avvisatore.DISTANZA_PREDEFINITA).takeIf { it in Avvisatore.DISTANZE } ?: Avvisatore.DISTANZA_PREDEFINITA,
        )
    )
    val scelte: StateFlow<ScelteAvvisi> = _scelte.asStateFlow()

    private val _autovelox = MutableStateFlow(StatoAutovelox())
    val autovelox: StateFlow<StatoAutovelox> = _autovelox.asStateFlow()

    private val _vivo = MutableStateFlow<AvvisoVivo?>(null)
    /** La fascia da mostrare nella schermata di registrazione. */
    val vivo: StateFlow<AvvisoVivo?> = _vivo.asStateFlow()

    /** Per regione: ultima modifica e autovelox. Toccato solo dal filo principale. */
    private var perRegione: Map<String, Pair<Long, List<Pericolo>>> = emptyMap()
    private var fissi: List<Pericolo> = emptyList()
    private val avvisatore = Avvisatore()
    private var ultimaRicerca = 0L
    private var inCorso = false

    fun cambia(nuove: ScelteAvvisi) {
        _scelte.value = nuove
        preferenze.edit().putBoolean("autovelox", nuove.autovelox).putBoolean("segnalazioni", nuove.segnalazioni)
            .putBoolean("suono", nuove.suono).putBoolean("vibrazione", nuove.vibrazione).putInt("distanza", nuove.distanzaM).apply()
        if (!nuove.autovelox && !nuove.segnalazioni) _vivo.value = null
    }

    /** Rilegge gli autovelox da Ortix Mappe, al più una volta al minuto se non è [subito]. */
    fun cerca(subito: Boolean = false) {
        val adesso = System.currentTimeMillis()
        if (inCorso || (!subito && adesso - ultimaRicerca < 60_000)) return
        inCorso = true; ultimaRicerca = adesso
        val prima = perRegione
        val gia = prima.mapValues { it.value.first }
        scope.launch {
            try {
                val (nuove, stato) = withContext(Dispatchers.IO) {
                    when (val letta = PonteMappe.strada(context.applicationContext, gia)) {
                        is PonteMappe.Strada.Assente -> null to StatoAutovelox(null, letta.motivo)
                        is PonteMappe.Strada.Letta -> {
                            val mappa = letta.file.associate { (id, modificata, contenuto) ->
                                id to (modificata to (if (contenuto.isEmpty()) prima[id]?.second.orEmpty() else ElementiStrada.autovelox(contenuto, id)))
                            }
                            val quanti = mappa.values.sumOf { it.second.size }
                            mappa to StatoAutovelox(
                                quanti,
                                when {
                                    mappa.isEmpty() -> "Ortix Mappe non ha ancora i dati della strada per nessuna zona: aprila e usala una volta nella zona del giro."
                                    quanti == 1 -> "1 autovelox fisso, dai dati OpenStreetMap di Ortix Mappe."
                                    else -> "$quanti autovelox fissi, dai dati OpenStreetMap di Ortix Mappe."
                                },
                            )
                        }
                    }
                }
                if (nuove != null) { perRegione = nuove; fissi = nuove.values.flatMap { it.second } }
                _autovelox.value = stato
            } finally {
                inCorso = false
            }
        }
    }

    /** Autovelox e segnalazioni attive entro [raggioM], per disegnarli sulla mappa. */
    fun vicini(lat: Double, lon: Double, raggioM: Double = 20_000.0): List<Pericolo> {
        val s = _scelte.value
        val gradi = raggioM / 111_000.0
        val f = if (s.autovelox) fissi.filter { kotlin.math.abs(it.lat - lat) < gradi && kotlin.math.abs(it.lon - lon) < gradi * 1.6 } else emptyList()
        return f + if (s.segnalazioni) segnalate() else emptyList()
    }

    private fun segnalate(): List<Pericolo> {
        val adesso = System.currentTimeMillis()
        return condivisi.segnalazioni.value.filter { it.attiva(adesso) }.map { Pericolo(it.id, Pericolo.Tipo.CONTROLLO, it.lat, it.lon) }
    }

    /** A ogni posizione del GPS. Chi ha appena segnalato non viene avvisato della propria segnalazione: è già lì. */
    fun suPosizione(fix: LocationSample) {
        val s = _scelte.value
        if (!s.autovelox && !s.segnalazioni) { _vivo.value = null; return }
        val pericoli = vicini(fix.latitude, fix.longitude, s.distanzaM * 3.0)
        // Non tutti i ricevitori danno la rotta: allora la si ricava dagli ultimi metri fatti.
        val da = ultimo
        if (da == null || Geo.distanzaM(da.first, da.second, fix.latitude, fix.longitude) >= 10.0) {
            if (da != null) rottaCalcolata = Geo.rottaGradi(da.first, da.second, fix.latitude, fix.longitude)
            ultimo = fix.latitude to fix.longitude
        }
        val rotta = fix.bearingDeg?.toDouble() ?: rottaCalcolata
        val passo = avvisatore.passo(fix.latitude, fix.longitude, rotta, fix.speedKmh ?: 0f, s.distanzaM, pericoli)
        _vivo.update { passo.vivo }
        if (passo.suona) fatti(s)
    }

    fun appenaSegnalato(id: String) = avvisatore.appenaSegnalato(id)

    private var ultimo: Pair<Double, Double>? = null
    private var rottaCalcolata: Double? = null

    fun ferma() { _vivo.value = null; avvisatore.azzera(); ultimo = null; rottaCalcolata = null }

    /** Suono e vibrazione dell'avviso, secondo le scelte. Serve anche a «Prova l'avviso». */
    fun fatti(s: ScelteAvvisi = _scelte.value) {
        if (s.suono) runCatching {
            // Sul canale della musica: esce anche dall'interfono, al volume che si regola con i tasti.
            val tono = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
            tono.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 900)
            scope.launch { kotlinx.coroutines.delay(1500); runCatching { tono.release() } }
        }
        if (s.vibrazione) runCatching {
            @Suppress("DEPRECATION")
            val vibratore = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return@runCatching
            val ritmo = longArrayOf(0, 350, 150, 350, 150, 350)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) vibratore.vibrate(VibrationEffect.createWaveform(ritmo, -1))
            else @Suppress("DEPRECATION") vibratore.vibrate(ritmo, -1)
        }
    }
}
