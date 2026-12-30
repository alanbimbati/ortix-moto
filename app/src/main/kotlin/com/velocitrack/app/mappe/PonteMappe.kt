package com.velocitrack.app.mappe

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import com.velocitrack.app.BuildConfig
import java.io.Closeable
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.security.MessageDigest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject

/** Una regione scaricata in Ortix Mappe, come la descrive il ponte. */
data class Regione(
    val id: String, val nome: String,
    val sud: Double, val ovest: Double, val nord: Double, val est: Double,
    val zoomMin: Int, val zoomMax: Int, val mondo: Boolean,
) {
    val area get() = (nord - sud) * (est - ovest)
    fun tocca(s: Double, o: Double, n: Double, e: Double) = sud <= n && nord >= s && ovest <= e && est >= o
}

/** Che cosa si può mostrare. Il contratto è in docs/ponte-mappe.md. */
sealed interface StatoMappa {
    /** La riga che l'utente può leggerci quando la mappa non si vede. */
    val diagnosi: String

    /** Perché la mappa non c'è: [avviso] va mostrato sotto il tracciato. [apribile]: ha senso il tasto che apre Ortix Mappe. */
    data class Assente(val avviso: String, val ortixMappeInstallata: Boolean, override val diagnosi: String = "", val apribile: Boolean = ortixMappeInstallata) : StatoMappa
    class Pronta(val mappa: MappaPronta, override val diagnosi: String = "") : StatoMappa
}

/** Ciò che si è capito di Ortix Mappe, per la riga di diagnosi. Pura: si prova senza telefono. */
data class Diagnosi(
    val trovata: Boolean, val versione: String? = null, val ponte: Int? = null,
    val disponibili: List<String>? = null, val perIlGiro: Int? = null, val motivo: String = "",
) {
    fun riga(): String = buildList {
        add("Mappe: " + if (trovata) "trovata" else "non trovata")
        if (trovata) add("versione " + (versione ?: "sconosciuta"))
        if (trovata) add("ponte " + (ponte?.toString() ?: "assente"))
        disponibili?.let { add("mappe disponibili: ${it.size}" + if (it.isEmpty()) "" else " (${it.take(6).joinToString(", ")}${if (it.size > 6) ", …" else ""})") }
        perIlGiro?.let { add("per questo giro: $it") }
        add("motivo: $motivo")
    }.joinToString(", ")
}

/** Stile già pronto per MapLibre e file aperti: va chiusa quando la mappa esce dallo schermo. */
class MappaPronta internal constructor(
    val stile: JSONObject, val attribuzione: String, val avviso: String?, val zoomMax: Int,
    private val chiave: String, private val aperti: List<Closeable>,
) : Closeable {
    override fun close() {
        TessereLocali.togli(chiave)
        aperti.forEach { runCatching { it.close() } }
    }
}

object PonteMappe {
    const val AUTHORITY = "it.ortix.mappe.ponte"
    const val VERSIONE = 1
    /** Certificato con cui è firmata Ortix Mappe. */
    const val FIRMA = "90d6f3adcc7f0a87640e8d44ae9df6261d25c6d75fe6d2a2252ebad0ebe575bd"
    private const val SORGENTE = "openmaptiles"
    private val base: Uri = Uri.parse("content://$AUTHORITY")

    internal const val COME_SCARICARE = "In Ortix Mappe: Impostazioni, Mappe offline, «Scarica l'area che stai visualizzando», " +
        "lasciando la spunta su «Scarica anche» la regione. È grande, anche più di 1 GB. Un'area salvata da sola e i numeri civici non bastano."

    /** Da chiamare fuori dal filo principale. Il rettangolo è quello del giro. */
    fun prepara(context: Context, sud: Double, ovest: Double, nord: Double, est: Double, scuro: Boolean): StatoMappa {
        if (!OrtixMappe.installata(context)) {
            return StatoMappa.Assente(
                "Per vedere la mappa sotto il giro serve l'app Ortix Mappe, con la regione scaricata.", false,
                Diagnosi(false, motivo = "Ortix Mappe non è installata").riga(),
            )
        }
        var d = Diagnosi(true, versione = OrtixMappe.versione(context))
        fun assente(avviso: String, motivo: String, apribile: Boolean = true) = StatoMappa.Assente(avviso, true, d.copy(motivo = motivo).riga(), apribile)
        val fornitore = context.packageManager.resolveContentProvider(AUTHORITY, 0)
            ?: return assente("Questa Ortix Mappe è vecchia e non passa le mappe a Ortix Moto: aggiornala alla 0.1.3 o successiva.", "questa versione non ha il ponte", apribile = false)
        if (fornitore.packageName != OrtixMappe.PACCHETTO || !firmaAttesa(context)) {
            return assente("L'app che offre le mappe non è la Ortix Mappe attesa: la mappa non viene usata.", "firma di Ortix Mappe diversa da quella attesa", apribile = false)
        }
        val aperti = ArrayList<Closeable>()
        try {
            // Un telefono che tiene ferme le app può non avviare subito quella delle mappe: si riprova una volta.
            val stato = (righe(context, "stato") ?: run { Thread.sleep(700); righe(context, "stato") })?.firstOrNull()
                ?: return assente(
                    "Ortix Mappe non ha risposto: il telefono la tiene ferma. Aprila una volta con il tasto qui sotto, poi torna qui.",
                    "Ortix Mappe non risponde (fornitore non avviato)",
                )
            val versione = stato["versione"]?.toIntOrNull() ?: 0
            d = d.copy(ponte = versione, versione = stato["app"]?.ifBlank { null } ?: d.versione)
            if (versione > VERSIONE) return assente("Aggiorna Ortix Moto: questa Ortix Mappe usa un ponte più nuovo.", "ponte più nuovo di quello che Moto conosce", apribile = false)
            val tutte = righe(context, "regioni").orEmpty().mapNotNull(::regione)
            val regioni = tutte.filter { it.tocca(sud, ovest, nord, est) }.sortedWith(compareBy<Regione> { it.mondo }.thenBy { it.area })
            d = d.copy(disponibili = tutte.map { it.nome }, perIlGiro = regioni.count { !it.mondo })
            when {
                tutte.none { !it.mondo } -> return assente(
                    "In Ortix Mappe non c'è ancora la mappa scaricata di una regione, e Moto usa solo quella. $COME_SCARICARE",
                    if (tutte.isEmpty()) "nessuna mappa scaricata in Ortix Mappe" else "c'è solo la mappa del mondo a bassa definizione",
                )
                regioni.none { !it.mondo } -> return assente(
                    "Le mappe scaricate in Ortix Mappe (${tutte.filter { !it.mondo }.take(4).joinToString(", ") { it.nome }}) non coprono questo giro. " +
                        "Scarica la regione del giro. $COME_SCARICARE",
                    "nessuna mappa scaricata copre il giro",
                )
            }

            val archivi = regioni.mapNotNull { r ->
                val descrittore = context.contentResolver.openFileDescriptor(base.buildUpon().appendPath("regioni").appendPath(r.id).build(), "r")
                    ?: return@mapNotNull null
                aperti += descrittore
                val canale = FileInputStream(descrittore.fileDescriptor).channel
                runCatching {
                    r to Pmtiles { da, quanti ->
                        val b = ByteBuffer.allocate(quanti)
                        var posto = da
                        while (b.hasRemaining()) { val letti = canale.read(b, posto); if (letti <= 0) break; posto += letti }
                        if (b.hasRemaining()) b.array().copyOf(b.position()) else b.array()
                    }
                }.getOrNull()
            }
            if (archivi.none { !it.first.mondo }) {
                aperti.forEach { runCatching { it.close() } }
                return assente("La mappa scaricata in Ortix Mappe non si legge: prova ad aggiornarla da Ortix Mappe.", "l'archivio della regione non si apre")
            }
            val testo = (if (scuro) leggi(context, "stile/scuro") else null) ?: leggi(context, "stile")
                ?: run { aperti.forEach { it.close() }; return assente("Ortix Mappe non ha dato lo stile della mappa.", "lo stile della mappa non si legge") }

            val chiave = java.util.UUID.randomUUID().toString().replace("-", "")
            val zoomMax = archivi.maxOf { it.first.zoomMax }
            val stile = adatta(
                JSONObject(String(testo)), chiave, archivi.minOf { it.first.zoomMin }, zoomMax,
                caratteri = stato["caratteri"] == "1", simboli = stato["simboli"] == "1",
            )
            TessereLocali.metti(context, chiave, archivi.map { it.second })
            return StatoMappa.Pronta(
                MappaPronta(stile, stato["attribuzione"].orEmpty().ifBlank { "© OpenStreetMap" }, null, zoomMax, chiave, aperti),
                d.copy(motivo = "mappa letta" + if (stato["caratteri"] == "1") "" else ", senza scritte").riga(),
            )
        } catch (e: SecurityException) {
            aperti.forEach { runCatching { it.close() } }
            return assente("Ortix Mappe non dà le mappe a questa Ortix Moto: aggiorna tutte e due le app.", "Ortix Mappe ha rifiutato la richiesta (firma di Moto non ammessa)", apribile = false)
        } catch (e: Exception) {
            aperti.forEach { runCatching { it.close() } }
            return assente("La mappa di Ortix Mappe non si legge.", "errore di lettura: ${e.javaClass.simpleName}")
        }
    }

    /** Lo stile del ponte con le nostre tre sostituzioni: sorgente, caratteri e simboli. */
    internal fun adatta(stile: JSONObject, chiave: String, zoomMin: Int, zoomMax: Int, caratteri: Boolean, simboli: Boolean): JSONObject {
        val sorgenti = stile.optJSONObject("sources") ?: JSONObject().also { stile.put("sources", it) }
        sorgenti.put(
            SORGENTE,
            JSONObject().put("type", "vector").put("minzoom", zoomMin).put("maxzoom", zoomMax)
                .put("tiles", JSONArray().put("${TessereLocali.BASE}/$chiave/tessere/{z}/{x}/{y}.pbf")),
        )
        // Solo la nostra sorgente: tutto il resto vorrebbe la rete.
        for (nome in sorgenti.keys().asSequence().toList()) if (nome != SORGENTE) sorgenti.remove(nome)
        val livelli = stile.optJSONArray("layers") ?: JSONArray()
        val tenuti = JSONArray()
        for (i in 0 until livelli.length()) {
            val livello = livelli.getJSONObject(i)
            val sorgente = livello.optString("source")
            if (sorgente.isNotEmpty() && sorgente != SORGENTE) continue
            val disposizione = livello.optJSONObject("layout")
            if (!caratteri) disposizione?.remove("text-field")
            if (!simboli) disposizione?.let { it.remove("icon-image"); it.remove("fill-pattern") }
            if (!simboli) livello.optJSONObject("paint")?.let { it.remove("fill-pattern"); it.remove("line-pattern"); it.remove("background-pattern") }
            tenuti.put(livello)
        }
        stile.put("layers", tenuti)
        if (caratteri) stile.put("glyphs", "${TessereLocali.BASE}/caratteri/{fontstack}/{range}.pbf") else stile.remove("glyphs")
        if (simboli) stile.put("sprite", "${TessereLocali.BASE}/simboli/ofm") else stile.remove("sprite")
        return stile
    }

    private fun regione(r: Map<String, String>): Regione? {
        val id = r["id"]?.takeIf { Regex("[a-z0-9_-]+").matches(it) } ?: return null
        return Regione(
            id, r["nome"] ?: id,
            r["sud"]?.toDoubleOrNull() ?: return null, r["ovest"]?.toDoubleOrNull() ?: return null,
            r["nord"]?.toDoubleOrNull() ?: return null, r["est"]?.toDoubleOrNull() ?: return null,
            r["zoom_min"]?.toIntOrNull() ?: 0, r["zoom_max"]?.toIntOrNull() ?: 14, r["mondo"] == "1",
        )
    }

    /** Null se il fornitore non ha risposto affatto (app delle mappe non avviata dal sistema). */
    private fun righe(context: Context, tabella: String): List<Map<String, String>>? {
        val righe = ArrayList<Map<String, String>>()
        val cursore = context.contentResolver.query(base.buildUpon().appendPath(tabella).build(), null, null, null, null) ?: return null
        cursore.use { c ->
            while (c.moveToNext()) {
                righe += (0 until c.columnCount).associate { c.getColumnName(it) to (c.getString(it) ?: "") }
            }
        }
        return righe
    }

    internal fun leggi(context: Context, percorso: String): ByteArray? = try {
        val uri = base.buildUpon().apply { percorso.split('/').forEach { appendPath(it) } }.build()
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    } catch (e: FileNotFoundException) {
        null
    }

    /** Che cosa si è riusciti a leggere degli elementi della strada (docs/ponte-mappe.md). */
    sealed interface Strada {
        /** Un file per regione: identità, ultima modifica e contenuto compresso. */
        data class Letta(val file: List<Triple<String, Long, ByteArray>>) : Strada
        data class Assente(val motivo: String) : Strada
    }

    /**
     * Gli elementi della strada che Ortix Mappe ha sul telefono, se questa Ortix Mappe li offre.
     * Da chiamare fuori dal filo principale. [gia] dice quali file (identità e ultima modifica) si hanno già:
     * per quelli il contenuto torna vuoto e non viene riletto.
     */
    fun strada(context: Context, gia: Map<String, Long> = emptyMap()): Strada {
        if (!OrtixMappe.installata(context)) return Strada.Assente("Ortix Mappe non è installata.")
        val fornitore = context.packageManager.resolveContentProvider(AUTHORITY, 0)
        if (fornitore == null || fornitore.packageName != OrtixMappe.PACCHETTO || !firmaAttesa(context)) {
            return Strada.Assente("Questa Ortix Mappe non passa i suoi dati a Ortix Moto.")
        }
        return try {
            val righe = righe(context, "strada") ?: return Strada.Assente("Ortix Mappe non ha risposto: aprila una volta e torna qui.")
            val file = ArrayList<Triple<String, Long, ByteArray>>()
            for (riga in righe) {
                val id = riga["id"]?.takeIf { Regex("^[a-z0-9_-]{1,64}$").matches(it) } ?: continue
                val modificata = riga["modificata"]?.toLongOrNull() ?: 0L
                if ((riga["byte"]?.toLongOrNull() ?: 0L) > 32L * 1024 * 1024) continue
                if (gia[id] == modificata) { file += Triple(id, modificata, ByteArray(0)); continue }
                leggi(context, "strada/$id")?.let { file += Triple(id, modificata, it) }
            }
            Strada.Letta(file)
        } catch (e: IllegalArgumentException) {
            // «indirizzo sconosciuto»: è una Ortix Mappe che non conosce ancora questa parte del ponte.
            Strada.Assente("Questa Ortix Mappe non passa ancora gli autovelox a Ortix Moto: serve una versione più nuova.")
        } catch (e: SecurityException) {
            Strada.Assente("Ortix Mappe non riconosce questa Ortix Moto: aggiorna tutte e due le app.")
        } catch (e: Exception) {
            Strada.Assente("Gli autovelox di Ortix Mappe non si leggono (${e.javaClass.simpleName}).")
        }
    }

    /** La compilazione di prova accetta anche il ponte finto, che non può avere la firma vera. */
    private fun firmaAttesa(context: Context): Boolean {
        if (BuildConfig.DEBUG) return true
        return try {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val firme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(OrtixMappe.PACCHETTO, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo ?: return false
                if (info.hasMultipleSigners()) return false
                info.signingCertificateHistory?.takeLast(1)
            } else {
                pm.getPackageInfo(OrtixMappe.PACCHETTO, PackageManager.GET_SIGNATURES).signatures?.takeIf { it.size == 1 }?.toList()
            }
            val firma = firme?.singleOrNull() ?: return false
            MessageDigest.getInstance("SHA-256").digest(firma.toByteArray()).joinToString("") { "%02x".format(it) } == FIRMA
        } catch (e: Exception) {
            false
        }
    }
}

/**
 * Risponde a MapLibre dall'interno del suo cliente HTTP, senza mai aprire una connessione:
 * le tessere dagli archivi aperti, caratteri e simboli dal ponte. Tutto il resto riceve «non c'è».
 * L'app non ha il permesso di rete, e non le serve.
 */
object TessereLocali : Interceptor {
    const val BASE = "https://ponte.invalid"
    private val TESSERA = Regex("^/([0-9a-f]+)/tessere/(\\d+)/(\\d+)/(\\d+)\\.pbf$")
    private val CARATTERI = Regex("^/caratteri/([^/]+)/(\\d+-\\d+)\\.pbf$")
    private val SIMBOLI = Regex("^/simboli/(ofm(?:@2x)?\\.(?:json|png))$")
    private val archivi = java.util.concurrent.ConcurrentHashMap<String, List<Pmtiles>>()
    @Volatile private var contesto: Context? = null

    fun metti(context: Context, chiave: String, lista: List<Pmtiles>) { contesto = context.applicationContext; archivi[chiave] = lista }
    fun togli(chiave: String) { archivi.remove(chiave) }

    override fun intercept(chain: Interceptor.Chain): Response {
        val richiesta = chain.request()
        fun risposta(codice: Int, corpo: ByteArray, tipo: String) = Response.Builder()
            .request(richiesta).protocol(Protocol.HTTP_1_1).code(codice).message(if (codice == 200) "OK" else "No")
            .header("Cache-Control", "no-store")
            .body(corpo.toResponseBody(tipo.toMediaType())).build()
        val vuota = risposta(204, ByteArray(0), "application/octet-stream")
        if (richiesta.url.host != "ponte.invalid") return risposta(404, ByteArray(0), "application/octet-stream")
        // encodedPath tiene %20 e simili: il nome dei caratteri va decodificato a parte.
        val percorso = richiesta.url.encodedPath
        return try {
            TESSERA.matchEntire(percorso)?.let { m ->
                val (chiave, z, x, y) = m.destructured
                val dati = archivi[chiave]?.firstNotNullOfOrNull { it.tessera(z.toInt(), x.toInt(), y.toInt()) }
                return if (dati == null) vuota else risposta(200, dati, "application/x-protobuf")
            }
            val context = contesto ?: return vuota
            CARATTERI.matchEntire(percorso)?.let { m ->
                val pila = Uri.decode(m.groupValues[1]).substringBefore(',')
                // Un intervallo che manca è un file di caratteri vuoto, non un errore: le scritte non devono fermarsi.
                val dati = if (pila.contains('/') || pila.contains("..")) null else PonteMappe.leggi(context, "caratteri/$pila/${m.groupValues[2]}.pbf")
                return risposta(200, dati ?: ByteArray(0), "application/x-protobuf")
            }
            SIMBOLI.matchEntire(Uri.decode(percorso))?.let { m ->
                val nome = m.groupValues[1]
                val dati = PonteMappe.leggi(context, "simboli/$nome") ?: return risposta(404, ByteArray(0), "application/octet-stream")
                return risposta(200, dati, if (nome.endsWith(".png")) "image/png" else "application/json")
            }
            risposta(404, ByteArray(0), "application/octet-stream")
        } catch (e: Exception) {
            risposta(404, ByteArray(0), "application/octet-stream")
        }
    }
}
