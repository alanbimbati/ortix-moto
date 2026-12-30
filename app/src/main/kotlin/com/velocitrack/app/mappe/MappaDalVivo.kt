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
import com.velocitrack.app.ui.theme.DataVizColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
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
fun MappaDalVivo(qui: PuntoGiro?, punti: List<PuntoGiro>, modifier: Modifier = Modifier, vuota: String) {
    val context = LocalContext.current
    val scuro = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val ritorni = ritorniInPrimoPiano()
    val conPosizione = qui != null
    // La mappa si cerca una volta, quando arriva la prima posizione, e di nuovo tornando da Ortix Mappe.
    val stato by produceState<StatoMappa?>(null, conPosizione, scuro, ritorni) {
        val p = qui ?: run { value = null; return@produceState }
        if (value is StatoMappa.Pronta) return@produceState
        value = withContext(Dispatchers.IO) { PonteMappe.prepara(context.applicationContext, p.lat, p.lon, p.lat, p.lon, scuro) }
    }
    val pronta = (stato as? StatoMappa.Pronta)?.mappa
    DisposableEffect(pronta) { onDispose { pronta?.close() } }
    var fallita by remember(pronta) { mutableStateOf<String?>(null) }

    Box(modifier) {
        if (qui == null || pronta == null || fallita != null) {
            TracciaGiro(punti, Modifier.fillMaxSize(), vuota = vuota)
            val avviso = when {
                qui == null -> null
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
            Viva(pronta, punti, qui, MaterialTheme.colorScheme.primary, Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)), suErrore = { fallita = it })
            Text(
                pronta.attribuzione, style = MaterialTheme.typography.labelSmall, color = Color(0xFF101410), maxLines = 1,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    .background(Color(0xCCFFFFFF), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun Viva(pronta: MappaPronta, punti: List<PuntoGiro>, qui: PuntoGiro, colore: Color, modifier: Modifier, suErrore: (String) -> Unit) {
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
                    // La mappa segue la posizione: si ingrandisce e si rimpicciolisce, non si sposta a mano.
                    isScrollGesturesEnabled = false
                }
                mappa.setMaxZoomPreference(20.0)
                mappa.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(qui.lat, qui.lon), ZOOM_INIZIALE))
                mappa.setStyle(Style.Builder().fromJson(stile))
            }
        }
    }
    CicloDellaMappa(vista)
    // Cambiano solo i dati del percorso: lo stile e le tessere restano quelli, la mappa non si ricarica.
    val dati = remember(punti, qui) { datiDalVivo(punti, qui).toString() }
    AndroidView(factory = { vista }, modifier = modifier, update = { v ->
        if (v.tag != dati) {
            v.tag = dati
            v.getMapAsync { mappa ->
                mappa.getStyle { stile -> stile.getSourceAs<GeoJsonSource>("giro")?.setGeoJson(dati) }
                mappa.animateCamera(CameraUpdateFactory.newLatLng(LatLng(qui.lat, qui.lon)), 600)
            }
        }
    })
}

/** Il percorso fatto finora, la partenza e la posizione di adesso, come dati per la mappa. */
internal fun datiDalVivo(punti: List<PuntoGiro>, qui: PuntoGiro): JSONObject {
    val elementi = JSONArray()
    fun punto(p: PuntoGiro, tipo: String) = elementi.put(
        JSONObject().put("type", "Feature").put("properties", JSONObject().put("tipo", tipo))
            .put("geometry", JSONObject().put("type", "Point").put("coordinates", JSONArray().put(p.lon).put(p.lat)))
    )
    if (punti.size >= 2) {
        val coordinate = JSONArray()
        punti.forEach { coordinate.put(JSONArray().put(it.lon).put(it.lat)) }
        elementi.put(
            JSONObject().put("type", "Feature").put("properties", JSONObject().put("tipo", "percorso"))
                .put("geometry", JSONObject().put("type", "LineString").put("coordinates", coordinate))
        )
    }
    punti.firstOrNull()?.let { punto(it, "partenza") }
    punto(qui, "qui")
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
