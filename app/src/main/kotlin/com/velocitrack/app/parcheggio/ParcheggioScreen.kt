package com.velocitrack.app.parcheggio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.velocitrack.app.R
import com.velocitrack.app.avvisi.Geo
import com.velocitrack.app.condivisi.DatiCondivisi
import com.velocitrack.app.condivisi.attivo
import com.velocitrack.app.location.LocationSample
import com.velocitrack.app.mappe.MappaDalVivo
import com.velocitrack.app.mappe.OrtixMappe
import com.velocitrack.app.mappe.PuntoGiro
import com.velocitrack.app.recording.RideController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Una posizione vale per salvare il parcheggio se è arrivata da poco. */
private const val POSIZIONE_FRESCA_MS = 30_000L

/** «oggi alle 18:42», «ieri alle 9:05», «lunedì 28 dicembre alle 18:42». */
internal fun quandoAParole(oraMs: Long, adessoMs: Long): String {
    val ora = SimpleDateFormat("H:mm", Locale.ITALIAN).format(oraMs)
    fun giorno(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }.let { it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR) }
    return when (giorno(oraMs)) {
        giorno(adessoMs) -> "oggi alle $ora"
        giorno(adessoMs - 24 * 3600 * 1000L) -> "ieri alle $ora"
        else -> SimpleDateFormat("EEEE d MMMM", Locale.ITALIAN).format(oraMs) + " alle $ora"
    }
}

/**
 * «Salva parcheggio» e «Dov'è la moto» nella stessa schermata: senza parcheggio offre di salvarlo qui,
 * con il parcheggio lo mostra sulla mappa con distanza, direzione, nota e foto.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParcheggioScreen(condivisi: DatiCondivisi, ride: RideController, permesso: Boolean, chiediPermesso: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val parcheggio = condivisi.parcheggio.collectAsState().value.attivo
    val stato by ride.state.collectAsState()
    LaunchedEffect(permesso) { if (permesso) ride.startGps() }
    // L'orologio serve a dire se la posizione è fresca e a scrivere «oggi» o «ieri».
    val adesso by produceState(System.currentTimeMillis()) { while (true) { delay(2000); value = System.currentTimeMillis() } }
    val qui: LocationSample? = stato.location?.takeIf { adesso - it.timestampMs < POSIZIONE_FRESCA_MS }
    var conferma by remember { mutableStateOf<String?>(null) }
    val big = Modifier.fillMaxWidth().heightIn(min = 64.dp)

    val scatto = remember { File(context.cacheDir, "foto").apply { mkdirs() }.let { File(it, "scatto.jpg") } }
    var erroreFoto by remember { mutableStateOf<String?>(null) }
    val fotocamera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { riuscita ->
        if (riuscita) scope.launch {
            val jpeg = withContext(Dispatchers.IO) { rimpicciolita(scatto) }
            scatto.delete()
            if (jpeg != null) condivisi.foto(jpeg) else erroreFoto = "La foto non si è potuta salvare."
        }
    }
    fun scatta() {
        erroreFoto = null
        try {
            fotocamera.launch(FileProvider.getUriForFile(context, context.packageName + ".fileprovider", scatto))
        } catch (e: Exception) {
            erroreFoto = "Su questo telefono non c'è un'app della fotocamera che si possa aprire da qui."
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (parcheggio == null) "Salva parcheggio" else "Dov'è la moto") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_indietro), contentDescription = "Indietro") } },
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val frasePosizione = when {
                !permesso -> "Per sapere dove sei serve il permesso di posizione."
                qui == null -> "In attesa del GPS… All'aperto arriva in pochi secondi."
                else -> "Posizione trovata" + (qui.accuracyM?.let { ", precisa entro ${it.toInt().coerceAtLeast(1)} m." } ?: ".")
            }
            if (parcheggio == null) {
                Text("Salva dove lasci la moto: poi «Dov'è la moto» te la mostra sulla mappa, con la distanza e la direzione.", style = MaterialTheme.typography.bodyMedium)
                Text(frasePosizione, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!permesso) Button(onClick = chiediPermesso, modifier = big) { Text("Dai il permesso di posizione") }
                Button(onClick = { qui?.let { condivisi.salvaParcheggio(it.latitude, it.longitude, it.accuracyM) } }, enabled = qui != null, modifier = big) {
                    Text("Salva parcheggio qui", fontSize = 18.sp)
                }
                Text(
                    "Il parcheggio sta nella cartella dell'app: se la condividi con Syncthing lo vedi anche sugli altri tuoi dispositivi.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                MappaDalVivo(
                    qui?.let { PuntoGiro(it.longitude, it.latitude) }, emptyList(), Modifier.fillMaxWidth().height(300.dp),
                    vuota = "La moto è segnata, ma qui non c'è una mappa da mostrare.", moto = PuntoGiro(parcheggio.lon, parcheggio.lat),
                )
                Text("Parcheggiata ${quandoAParole(parcheggio.oraMs, adesso)}", style = MaterialTheme.typography.titleMedium)
                if (qui != null) {
                    val metri = Geo.distanzaM(qui.latitude, qui.longitude, parcheggio.lat, parcheggio.lon)
                    val rotta = Geo.rottaGradi(qui.latitude, qui.longitude, parcheggio.lat, parcheggio.lon)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        // La freccia è riferita al nord (in alto), come la mappa: il telefono non usa la bussola.
                        if (metri >= 15) Text("↑", fontSize = 44.sp, modifier = Modifier.rotate(rotta.toFloat()).clearAndSetSemantics { })
                        Column {
                            Text(
                                if (metri < 15) "Sei accanto alla moto" else "${Geo.distanzaAParole(metri)} verso ${Geo.cardinale(rotta)}",
                                style = MaterialTheme.typography.headlineSmall,
                            )
                            Text("In linea d'aria. La freccia è riferita al nord, in alto come sulla mappa.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    Text("$frasePosizione Appena c'è ti dico quanto dista.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!permesso) OutlinedButton(onClick = chiediPermesso, modifier = big) { Text("Dai il permesso di posizione") }
                }
                Button(
                    onClick = {
                        if (!OrtixMappe.apriPosizione(context, parcheggio.lat, parcheggio.lon, "Moto parcheggiata")) {
                            android.widget.Toast.makeText(context, "Ortix Mappe non è installata", android.widget.Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = big,
                ) { Text("Apri in Ortix Mappe", fontSize = 18.sp) }

                var nota by rememberSaveable(parcheggio.oraMs, parcheggio.nota) { mutableStateOf(parcheggio.nota) }
                OutlinedTextField(
                    value = nota, onValueChange = { nota = it.take(Parcheggio.NOTA_MASSIMA) }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Nota (piano, fila, via…)") }, maxLines = 3,
                )
                if (nota.trim() != parcheggio.nota) OutlinedButton(onClick = { condivisi.nota(nota) }, modifier = Modifier.fillMaxWidth()) { Text("Salva la nota") }

                val file = condivisi.fileFoto(parcheggio)
                val immagine by produceState<Bitmap?>(null, file?.path) {
                    value = file?.let { withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() } }
                }
                immagine?.let {
                    Image(it.asImageBitmap(), contentDescription = "Foto del parcheggio", modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit)
                }
                if (parcheggio.foto != null && file == null) Text("La foto è stata scattata su un altro dispositivo e non è ancora arrivata.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = ::scatta, modifier = Modifier.fillMaxWidth()) { Text(if (parcheggio.foto == null) "Scatta una foto" else "Rifai la foto") }
                erroreFoto?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }

                OutlinedButton(onClick = { conferma = "nuovo" }, enabled = qui != null, modifier = Modifier.fillMaxWidth()) { Text("Salva qui di nuovo") }
                OutlinedButton(onClick = { conferma = "togli" }, modifier = Modifier.fillMaxWidth()) { Text("Togli il parcheggio") }
            }
        }
    }

    when (conferma) {
        "togli" -> AlertDialog(
            onDismissRequest = { conferma = null },
            title = { Text("Togliere il parcheggio?") },
            text = { Text("Posizione, nota e foto vengono tolte, anche dagli altri dispositivi che condividono la cartella.") },
            confirmButton = { TextButton(onClick = { condivisi.togliParcheggio(); conferma = null }) { Text("Togli") } },
            dismissButton = { TextButton(onClick = { conferma = null }) { Text("Annulla") } },
        )
        "nuovo" -> AlertDialog(
            onDismissRequest = { conferma = null },
            title = { Text("Salvare il parcheggio qui?") },
            text = { Text("Prende il posto di quello di prima, con la sua nota e la sua foto.") },
            confirmButton = { TextButton(onClick = { qui?.let { condivisi.salvaParcheggio(it.latitude, it.longitude, it.accuracyM) }; conferma = null }) { Text("Salva qui") } },
            dismissButton = { TextButton(onClick = { conferma = null }) { Text("Annulla") } },
        )
    }
}

/** La foto scattata, dritta e con il lato lungo di al più 1600 punti: pesa poco e viaggia in fretta. */
private fun rimpicciolita(file: File): ByteArray? = try {
    val misure = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, misure)
    var passo = 1
    while (maxOf(misure.outWidth, misure.outHeight) / (passo * 2) >= 1600) passo *= 2
    val grande = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = passo })
    val gradi = when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    val scala = minOf(1f, 1600f / maxOf(grande.width, grande.height))
    val dritta = Bitmap.createBitmap(grande, 0, 0, grande.width, grande.height, Matrix().apply { postScale(scala, scala); postRotate(gradi) }, true)
    // Ricomprimendo spariscono anche i dati EXIF dello scatto (ora, modello del telefono, posizione).
    ByteArrayOutputStream().also { dritta.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
} catch (e: Exception) {
    null
} catch (e: OutOfMemoryError) {
    null
}
