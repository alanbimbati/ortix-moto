package com.velocitrack.app.mappe

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.velocitrack.app.avvisi.Pericolo
import com.velocitrack.app.ui.theme.DataVizColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource

/** Zoom con cui la mappa si apre sulla posizione: si vedono le strade attorno. */
private const val ZOOM_INIZIALE = 15.0

/**
 * La schermata di registrazione: la mappa di Ortix Mappe attorno a [qui], anche prima di «Avvia», e sopra il
 * percorso del giro che cresce. Se la mappa non c'è o non si carica resta il tracciato su sfondo neutro, con la
 * frase che dice che cosa manca.
 */
@Composable
fun MappaDalVivo(
    qui: PuntoGiro?, punti: List<PuntoGiro>, modifier: Modifier = Modifier, vuota: String,
    /** Dov'è parcheggiata la moto: allora la mappa inquadra moto e posizione e si può spostare a mano. */
    moto: PuntoGiro? = null,
    /** Autovelox e segnalazioni da disegnare. */
    pericoli: List<Pericolo> = emptyList(),
) {
    val context = LocalContext.current
    val scuro = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val ritorni = ritorniInPrimoPiano()
    val riferimento = qui ?: moto
    val conPosizione = riferimento != null
    // La mappa si cerca una volta, quando arriva la prima posizione, e di nuovo tornando da Ortix Mappe.
    val stato by produceState<StatoMappa?>(null, conPosizione, scuro, ritorni) {
        val p = riferimento ?: run { value = null; return@produceState }
        if (value is StatoMappa.Pronta) return@produceState
        value = withContext(Dispatchers.IO) { PonteMappe.prepara(context.applicationContext, p.lat, p.lon, p.lat, p.lon, scuro) }
    }
    val pronta = (stato as? StatoMappa.Pronta)?.mappa
    DisposableEffect(pronta) { onDispose { pronta?.close() } }
    var fallita by remember(pronta) { mutableStateOf<String?>(null) }

    Box(modifier) {
        if (riferimento == null || pronta == null || fallita != null) {
            TracciaGiro(punti, Modifier.fillMaxSize(), vuota = vuota)
            val avviso = when {
                riferimento == null -> null
                fallita != null -> "La mappa di Ortix Mappe non si è caricata."
                else -> (stato as? StatoMappa.Assente)?.avviso
            }
            if (avviso != null) {
                Text(
                    "Senza mappa sotto. $avviso", style = MaterialTheme.typography.labelSmall, color = DataVizColors.ChartMutedInk,
                    maxLines = 5, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.TopStart).padding(start = 10.dp, top = 8.dp, end = 56.dp),
                )
            }
        } else {
            Viva(pronta, punti, qui, moto, pericoli, MaterialTheme.colorScheme.primary, Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)), suErrore = { fallita = it })
            Text(
                pronta.attribuzione, style = MaterialTheme.typography.labelSmall, color = Color(0xFF101410), maxLines = 1,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    .background(Color(0xCCFFFFFF), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun Viva(
    pronta: MappaPronta, punti: List<PuntoGiro>, qui: PuntoGiro?, moto: PuntoGiro?, pericoli: List<Pericolo>,
    colore: Color, modifier: Modifier, suErrore: (String) -> Unit,
) {
    val context = LocalContext.current
    val vista = remember(pronta) {
        avviaMapLibre(context)
        val stile = stileDalVivo(pronta.stile, esadecimale(colore)).toString()
        MapView(context).apply {
            onCreate(null)
            addOnDidFailLoadingMapListener { messaggio -> suErrore(messaggio?.take(120) ?: "errore senza testo") }
            getMapAsync { mappa ->
                mappa.uiSettings.apply {
                    isLogoEnabled = false; isAttributionEnabled = false; isCompassEnabled = false
                    isRotateGesturesEnabled = false; isTiltGesturesEnabled = false
                    // In registrazione la mappa segue la posizione: si ingrandisce e si rimpicciolisce, non si
                    // sposta a mano. Cercando la moto invece la si guarda con calma, e si sposta.
                    isScrollGesturesEnabled = moto != null
                }
                mappa.setMaxZoomPreference(20.0)
                val centro = moto ?: qui
                if (centro != null) mappa.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(centro.lat, centro.lon), if (moto != null) 16.0 else ZOOM_INIZIALE))
                mappa.setStyle(Style.Builder().fromJson(stile))
            }
        }
    }
    CicloDellaMappa(vista)
    // Cambiano solo i dati del percorso: lo stile e le tessere restano quelli, la mappa non si ricarica.
    val dati = remember(punti, qui, moto, pericoli) { datiDalVivo(punti, qui, moto, pericoli).toString() }
    // Cercando la moto: si inquadrano la moto e la propria posizione.
    var inquadrataIn by remember(pronta) { mutableStateOf<LatLng?>(null) }
    AndroidView(factory = { vista }, modifier = modifier, update = { v ->
        if (v.tag != dati) {
            v.tag = dati
            v.getMapAsync { mappa ->
                mappa.getStyle { stile -> stile.getSourceAs<GeoJsonSource>("giro")?.setGeoJson(dati) }
                when {
                    moto == null -> qui?.let { mappa.animateCamera(CameraUpdateFactory.newLatLng(LatLng(it.lat, it.lon)), 600) }
                    qui != null -> {
                        // Si inquadrano tutti e due la prima volta, e di nuovo quando ci si è spostati fuori dal riquadro.
                        val lontani = kotlin.math.abs(qui.lat - moto.lat) > 0.0003 || kotlin.math.abs(qui.lon - moto.lon) > 0.0004
                        val posizione = LatLng(qui.lat, qui.lon)
                        val fuori = runCatching { !mappa.projection.visibleRegion.latLngBounds.contains(posizione) }.getOrDefault(false)
                        val spostato = inquadrataIn?.let { it.distanceTo(posizione) > 50.0 } ?: true
                        if (lontani && spostato && (inquadrataIn == null || fuori)) {
                            inquadrataIn = posizione
                            v.post {
                                runCatching {
                                    val confini = LatLngBounds.Builder().include(posizione).include(LatLng(moto.lat, moto.lon)).build()
                                    mappa.animateCamera(CameraUpdateFactory.newLatLngBounds(confini, 110), 600)
                                }
                            }
                        }
                    }
                }
            }
        }
    })
}

/** Il percorso fatto finora, la partenza, la posizione di adesso, la moto parcheggiata e i pericoli, come dati per la mappa. */
internal fun datiDalVivo(punti: List<PuntoGiro>, qui: PuntoGiro?, moto: PuntoGiro? = null, pericoli: List<Pericolo> = emptyList()): JSONObject {
    val elementi = JSONArray()
    fun punto(lat: Double, lon: Double, tipo: String, lettera: String = "") = elementi.put(
        JSONObject().put("type", "Feature").put("properties", JSONObject().put("tipo", tipo).put("lettera", lettera))
            .put("geometry", JSONObject().put("type", "Point").put("coordinates", JSONArray().put(lon).put(lat)))
    )
    if (punti.size >= 2) {
        val coordinate = JSONArray()
        punti.forEach { coordinate.put(JSONArray().put(it.lon).put(it.lat)) }
        elementi.put(
            JSONObject().put("type", "Feature").put("properties", JSONObject().put("tipo", "percorso"))
                .put("geometry", JSONObject().put("type", "LineString").put("coordinates", coordinate))
        )
    }
    // I pericoli sotto, la posizione sopra a tutto.
    pericoli.forEach { punto(it.lat, it.lon, if (it.tipo == Pericolo.Tipo.AUTOVELOX) "autovelox" else "controllo", if (it.tipo == Pericolo.Tipo.AUTOVELOX) "V" else "C") }
    punti.firstOrNull()?.let { punto(it.lat, it.lon, "partenza") }
    moto?.let { punto(it.lat, it.lon, "moto", "P") }
    qui?.let { punto(it.lat, it.lon, "qui") }
    return JSONObject().put("type", "FeatureCollection").put("features", elementi)
}

/** Lo stile della mappa con i livelli del giro in corso; i dati arrivano dopo, da [datiDalVivo]. */
internal fun stileDalVivo(base: JSONObject, colore: String): JSONObject {
    val stile = JSONObject(base.toString())
    val vuoto = JSONObject().put("type", "FeatureCollection").put("features", JSONArray())
    stile.getJSONObject("sources").put("giro", JSONObject().put("type", "geojson").put("data", vuoto))
    val livelli = stile.getJSONArray("layers")
    fun tipo(valore: String) = JSONArray().put("==").put(JSONArray().put("get").put("tipo")).put(valore)
    val arrotondata = JSONObject().put("line-cap", "round").put("line-join", "round")
    livelli.put(
        JSONObject().put("id", "giro-bordo").put("type", "line").put("source", "giro").put("filter", tipo("percorso")).put("layout", arrotondata)
            .put("paint", JSONObject().put("line-color", "#101410").put("line-width", 7.5))
    )
    livelli.put(
        JSONObject().put("id", "giro").put("type", "line").put("source", "giro").put("filter", tipo("percorso")).put("layout", arrotondata)
            .put("paint", JSONObject().put("line-color", colore).put("line-width", 4.5))
    )
    // Partenza: cerchio scuro pieno, come nel dettaglio del giro.
    livelli.put(
        JSONObject().put("id", "giro-partenza").put("type", "circle").put("source", "giro").put("filter", tipo("partenza"))
            .put("paint", JSONObject().put("circle-radius", 7).put("circle-color", "#101410").put("circle-stroke-width", 2).put("circle-stroke-color", "#FFFFFF"))
    )
    // Autovelox (V, giallo), posti di controllo segnalati (C, azzurro), moto parcheggiata (P): il segno è la lettera,
    // il colore aiuta soltanto. Le lettere usano i caratteri di Ortix Mappe; se mancano restano i cerchi con il bordo.
    fun tra(vararg tipi: String) = JSONArray().put("in").put(JSONArray().put("get").put("tipo")).put(JSONArray().put("literal").put(JSONArray(tipi.toList())))
    val perTipo = JSONArray().put("match").put(JSONArray().put("get").put("tipo")).put("autovelox").put("#FFC400").put("controllo").put("#7FD4FF").put("#FFFFFF")
    livelli.put(
        JSONObject().put("id", "giro-segni").put("type", "circle").put("source", "giro").put("filter", tra("autovelox", "controllo", "moto"))
            .put("paint", JSONObject().put("circle-radius", 13).put("circle-color", perTipo).put("circle-stroke-width", 3).put("circle-stroke-color", "#101410"))
    )
    carattere(livelli)?.let { pila ->
        livelli.put(
            JSONObject().put("id", "giro-lettere").put("type", "symbol").put("source", "giro").put("filter", tra("autovelox", "controllo", "moto"))
                .put(
                    "layout",
                    JSONObject().put("text-field", JSONArray().put("get").put("lettera")).put("text-font", pila).put("text-size", 15)
                        .put("text-allow-overlap", true).put("text-ignore-placement", true),
                )
                .put("paint", JSONObject().put("text-color", "#101410"))
        )
    }
    // Posizione di adesso: cerchio del colore dell'app con doppio bordo, si distingue anche senza colori.
    livelli.put(
        JSONObject().put("id", "giro-qui-alone").put("type", "circle").put("source", "giro").put("filter", tipo("qui"))
            .put("paint", JSONObject().put("circle-radius", 14).put("circle-color", "#101410"))
    )
    livelli.put(
        JSONObject().put("id", "giro-qui").put("type", "circle").put("source", "giro").put("filter", tipo("qui"))
            .put("paint", JSONObject().put("circle-radius", 9).put("circle-color", colore).put("circle-stroke-width", 3).put("circle-stroke-color", "#FFFFFF"))
    )
    return stile
}

/** La pila di caratteri che lo stile di Ortix Mappe usa già per le sue scritte, o null se non ne ha. */
private fun carattere(livelli: JSONArray): JSONArray? {
    for (i in 0 until livelli.length()) {
        val pila = livelli.optJSONObject(i)?.optJSONObject("layout")?.optJSONArray("text-font")
        // Solo pile scritte per esteso: un'espressione qui non si può riusare così com'è.
        if (pila != null && pila.length() > 0 && (0 until pila.length()).all { pila.opt(it) is String }) return pila
    }
    return null
}
