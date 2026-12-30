package com.velocitrack.app.mappe

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.offline.OfflineManager

/**
 * Il giro sulla mappa di Ortix Mappe, letta dal telefono senza rete (docs/ponte-mappe.md).
 * Se la mappa non c'è, o non si carica, resta il tracciato su sfondo neutro con la scala, la frase che dice
 * che cosa manca e la riga di diagnosi.
 * [suStato] riceve lo stato quando è noto, per il tasto «Apri in Ortix Mappe».
 */
@Composable
fun MappaGiro(
    punti: List<PuntoGiro>, perVelocita: Boolean, modifier: Modifier = Modifier,
    vuota: String = "Nessuna traccia GPS", suStato: (StatoMappa) -> Unit = {}, apriMappe: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scuro = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // Tornando qui da Ortix Mappe (dopo aver scaricato la regione) la mappa viene cercata di nuovo.
    val ritorni = ritorniInPrimoPiano()
    val stato by produceState<StatoMappa?>(null, punti, scuro, ritorni) {
        if (punti.size < 2) { value = null; return@produceState }
        // Se la mappa è già a schermo e funziona, tornare qui non la ricarica.
        if (value is StatoMappa.Pronta) return@produceState
        val pronto = withContext(Dispatchers.IO) {
            PonteMappe.prepara(
                context.applicationContext,
                punti.minOf { it.lat }, punti.minOf { it.lon }, punti.maxOf { it.lat }, punti.maxOf { it.lon }, scuro,
            )
        }
        value = pronto
        suStato(pronto)
    }
    val pronta = (stato as? StatoMappa.Pronta)?.mappa
    DisposableEffect(pronta) { onDispose { pronta?.close() } }
    // La mappa c'è ma non è riuscita a caricarsi: si torna al tracciato, mai un riquadro vuoto.
    var fallita by remember(pronta) { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val piccolo = MaterialTheme.typography.bodySmall
        val tenue = MaterialTheme.colorScheme.onSurfaceVariant
        if (pronta == null || fallita != null) {
            TracciaGiro(punti, modifier, perVelocita = perVelocita, vuota = vuota)
            if (punti.size >= 2) {
                val assente = stato as? StatoMappa.Assente
                val avviso = when {
                    fallita != null -> "La mappa di Ortix Mappe non si è caricata."
                    assente != null -> assente.avviso
                    else -> null
                }
                if (avviso != null) Text("Qui c'è il tracciato del giro, senza mappa sotto. $avviso", style = piccolo, color = tenue)
                if (apriMappe != null && (fallita != null || assente?.apribile == true)) {
                    OutlinedButton(onClick = apriMappe, modifier = Modifier.fillMaxWidth()) { Text("Apri Ortix Mappe sul giro") }
                }
            }
        } else {
            val colore = MaterialTheme.colorScheme.primary
            Mappa(pronta, punti, perVelocita, colore, modifier.clip(RoundedCornerShape(12.dp)), suErrore = { fallita = it })
            Text("Mappa di Ortix Mappe, letta dal telefono senza rete. ${pronta.attribuzione}", style = piccolo, color = tenue)
        }
        val diagnosi = stato?.diagnosi?.let { if (fallita != null) "$it; poi la mappa non si è caricata: $fallita" else it }
        if (!diagnosi.isNullOrBlank() && punti.size >= 2) {
            SelectionContainer { Text("Diagnosi. $diagnosi", style = MaterialTheme.typography.labelSmall, color = tenue) }
        }
    }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun Mappa(pronta: MappaPronta, punti: List<PuntoGiro>, perVelocita: Boolean, colore: Color, modifier: Modifier, suErrore: (String) -> Unit) {
    val context = LocalContext.current
    val vista = remember(pronta) {
        avviaMapLibre(context)
        MapView(context).apply {
            onCreate(null)
            // Dentro una pagina che scorre: mentre si tocca la mappa, la pagina resta ferma.
            addOnDidFailLoadingMapListener { messaggio -> suErrore(messaggio?.take(120) ?: "errore senza testo") }
            setOnTouchListener { v, evento ->
                if (evento.actionMasked == MotionEvent.ACTION_DOWN) v.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
            getMapAsync { mappa ->
                mappa.uiSettings.apply {
                    isLogoEnabled = false; isAttributionEnabled = false; isCompassEnabled = false
                    isRotateGesturesEnabled = false; isTiltGesturesEnabled = false
                }
                // Le tessere vettoriali si ingrandiscono oltre il loro zoom: un giro corto deve riempire il riquadro.
                mappa.setMaxZoomPreference(20.0)
                val confini = LatLngBounds.Builder().apply { punti.forEach { include(LatLng(it.lat, it.lon)) } }.build()
                post { runCatching { mappa.moveCamera(CameraUpdateFactory.newLatLngBounds(confini, 64)) } }
            }
        }
    }
    CicloDellaMappa(vista)
    val stile = remember(pronta, punti, perVelocita, colore) { conGiro(pronta.stile, punti, perVelocita, colore).toString() }
    AndroidView(factory = { vista }, modifier = modifier, update = { v ->
        if (v.tag != stile) {
            v.tag = stile
            v.getMapAsync { it.setStyle(Style.Builder().fromJson(stile)) }
        }
    })
}

/** Quante volte la schermata è tornata in primo piano: serve a cercare di nuovo la mappa dopo un giro in Ortix Mappe. */
@Composable
internal fun ritorniInPrimoPiano(): Int {
    val ciclo = LocalLifecycleOwner.current.lifecycle
    var ritorni by remember { mutableIntStateOf(0) }
    DisposableEffect(ciclo) {
        var prima = true
        val osservatore = LifecycleEventObserver { _, evento ->
            if (evento == Lifecycle.Event.ON_START) { if (prima) prima = false else ritorni++ }
        }
        ciclo.addObserver(osservatore)
        onDispose { ciclo.removeObserver(osservatore) }
    }
    return ritorni
}

/** La vista della mappa segue la schermata: parte, si ferma e si chiude con lei. */
@Composable
internal fun CicloDellaMappa(vista: MapView) {
    val ciclo = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(vista, ciclo) {
        val osservatore = LifecycleEventObserver { _, evento ->
            when (evento) {
                Lifecycle.Event.ON_START -> vista.onStart()
                Lifecycle.Event.ON_RESUME -> vista.onResume()
                Lifecycle.Event.ON_PAUSE -> vista.onPause()
                Lifecycle.Event.ON_STOP -> vista.onStop()
                else -> Unit
            }
        }
        ciclo.addObserver(osservatore)
        onDispose {
            ciclo.removeObserver(osservatore)
            if (ciclo.currentState.isAtLeast(Lifecycle.State.RESUMED)) vista.onPause()
            if (ciclo.currentState.isAtLeast(Lifecycle.State.STARTED)) vista.onStop()
            vista.onDestroy()
        }
    }
}

@Volatile private var avviato = false

/** MapLibre senza rete: il suo cliente HTTP risponde solo da [TessereLocali] e non tiene copie. */
internal fun avviaMapLibre(context: Context) {
    MapLibre.getInstance(context.applicationContext)
    if (avviato) return
    avviato = true
    MapLibre.setConnected(true)
    HttpRequestUtil.setOkHttpClient(OkHttpClient.Builder().addInterceptor(TessereLocali).build())
    runCatching { OfflineManager.getInstance(context.applicationContext).setMaximumAmbientCacheSize(0, null) }
}

internal fun esadecimale(c: Color) = String.format("#%06X", c.toArgb() and 0xFFFFFF)

/** Lo stile della mappa con sopra il giro: bordo scuro, linea (a fasce di velocità o di un colore), partenza e arrivo. */
internal fun conGiro(base: JSONObject, punti: List<PuntoGiro>, perVelocita: Boolean, colore: Color): JSONObject {
    val stile = JSONObject(base.toString())
    val elementi = JSONArray()
    fun linea(da: Int, a: Int, tinta: String) {
        val coordinate = JSONArray()
        for (i in da..a) coordinate.put(JSONArray().put(punti[i].lon).put(punti[i].lat))
        elementi.put(
            JSONObject().put("type", "Feature").put("properties", JSONObject().put("colore", tinta))
                .put("geometry", JSONObject().put("type", "LineString").put("coordinates", coordinate))
        )
    }
    if (perVelocita) {
        var inizio = 0
        for (i in 1 until punti.size) {
            if (i == punti.size - 1 || fascia(punti[i].kmh) != fascia(punti[inizio].kmh)) {
                linea(inizio, i, esadecimale(FASCE_VELOCITA[fascia(punti[inizio].kmh)].second))
                inizio = i
            }
        }
    } else {
        linea(0, punti.size - 1, esadecimale(colore))
    }
    fun punto(p: PuntoGiro, pieno: Boolean) = elementi.put(
        JSONObject().put("type", "Feature").put("properties", JSONObject().put("pieno", pieno))
            .put("geometry", JSONObject().put("type", "Point").put("coordinates", JSONArray().put(p.lon).put(p.lat)))
    )
    punto(punti.first(), true); punto(punti.last(), false)

    stile.getJSONObject("sources").put("giro", JSONObject().put("type", "geojson").put("data", JSONObject().put("type", "FeatureCollection").put("features", elementi)))
    val livelli = stile.getJSONArray("layers")
    val soloLinee = JSONArray().put("==").put(JSONArray().put("geometry-type")).put("LineString")
    val soloPunti = JSONArray().put("==").put(JSONArray().put("geometry-type")).put("Point")
    val arrotondata = JSONObject().put("line-cap", "round").put("line-join", "round")
    livelli.put(
        JSONObject().put("id", "giro-bordo").put("type", "line").put("source", "giro").put("filter", soloLinee).put("layout", arrotondata)
            .put("paint", JSONObject().put("line-color", "#101410").put("line-width", 7.5))
    )
    livelli.put(
        JSONObject().put("id", "giro").put("type", "line").put("source", "giro").put("filter", soloLinee).put("layout", arrotondata)
            .put("paint", JSONObject().put("line-color", JSONArray().put("to-color").put(JSONArray().put("get").put("colore"))).put("line-width", 4.5))
    )
    // Partenza piena, arrivo vuoto: lo stesso segno della sagoma, non solo un colore.
    livelli.put(
        JSONObject().put("id", "giro-estremi").put("type", "circle").put("source", "giro").put("filter", soloPunti)
            .put(
                "paint",
                JSONObject().put("circle-radius", JSONArray().put("case").put(JSONArray().put("get").put("pieno")).put(9).put(5)).put("circle-stroke-width", 3).put("circle-stroke-color", "#101410")
                    .put("circle-color", JSONArray().put("case").put(JSONArray().put("get").put("pieno")).put("#101410").put("#FFFFFF")),
            )
    )
    return stile
}
