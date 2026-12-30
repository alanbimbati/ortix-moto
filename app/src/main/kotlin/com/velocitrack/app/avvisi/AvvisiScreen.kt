package com.velocitrack.app.avvisi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.velocitrack.app.R
import com.velocitrack.app.condivisi.DatiCondivisi
import com.velocitrack.app.location.LocationSample
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Locale

/** Le frasi oneste sulle segnalazioni: le stesse in ogni punto dell'app. */
const val SEGNALAZIONI_ONESTE =
    "Sono segnalazioni tue e di chi condivide con te la cartella dell'app: non sono dati in tempo reale di altri utenti. " +
        "Arrivano quando Syncthing copia i file, quindi anche in ritardo, e un posto di controllo può essersi già spostato. " +
        "Ogni segnalazione vale 2 ore, poi sparisce da sola."

/** Autovelox fissi, segnalazioni attive e scelte sugli avvisi. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AvvisiScreen(avvisi: Avvisi, condivisi: DatiCondivisi, qui: LocationSample?, onBack: () -> Unit) {
    val scelte by avvisi.scelte.collectAsState()
    val autovelox by avvisi.autovelox.collectAsState()
    val segnalazioni by condivisi.segnalazioni.collectAsState()
    LaunchedEffect(Unit) { avvisi.cerca(subito = true) }
    val adesso by produceState(System.currentTimeMillis()) { while (true) { delay(30_000); value = System.currentTimeMillis() } }
    val ora = SimpleDateFormat("H:mm", Locale.ITALIAN)

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Autovelox e segnalazioni") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_indietro), contentDescription = "Indietro") } },
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Autovelox fissi", style = MaterialTheme.typography.titleMedium)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(autovelox.frase, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Ortix Moto non scarica niente: usa i dati che Ortix Mappe ha già sul telefono. Possono mancare autovelox nuovi o non ancora mappati; i tutor non ci sono.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Interruttore("Avvisa degli autovelox", scelte.autovelox) { avvisi.cambia(scelte.copy(autovelox = it)) }
                }
            }

            Text("Posti di controllo segnalati", style = MaterialTheme.typography.titleMedium)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(SEGNALAZIONI_ONESTE, style = MaterialTheme.typography.bodyMedium)
                    Text("Per segnalare: tasto «Segnala controllo» nella schermata del giro.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Interruttore("Avvisa delle segnalazioni", scelte.segnalazioni) { avvisi.cambia(scelte.copy(segnalazioni = it)) }
                    val attive = segnalazioni.filter { it.attiva(adesso) }
                    if (attive.isEmpty()) Text("Nessuna segnalazione attiva.", style = MaterialTheme.typography.bodyMedium)
                    attive.forEach { s ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Posto di controllo, alle ${ora.format(s.creataMs)}", style = MaterialTheme.typography.bodyLarge)
                                val dista = qui?.let { " · a " + Geo.distanzaAParole(Geo.distanzaM(it.latitude, it.longitude, s.lat, s.lon)) }.orEmpty()
                                Text("vale fino alle ${ora.format(s.scadeMs)}$dista", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { condivisi.togliSegnalazione(s.id) }) { Text("Togli") }
                        }
                    }
                }
            }

            Text("Come avvisa", style = MaterialTheme.typography.titleMedium)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Durante il giro, quando un autovelox o una segnalazione è davanti a te: una fascia con la distanza, un suono e una vibrazione, una volta sola. Sotto i 15 km/h non avvisa.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Interruttore("Suono", scelte.suono) { avvisi.cambia(scelte.copy(suono = it)) }
                    Interruttore("Vibrazione", scelte.vibrazione) { avvisi.cambia(scelte.copy(vibrazione = it)) }
                    Text("Quanto prima", style = MaterialTheme.typography.bodyMedium)
                    Avvisatore.DISTANZE.forEach { metri ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = scelte.distanzaM == metri, role = Role.RadioButton) { avvisi.cambia(scelte.copy(distanzaM = metri)) }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = scelte.distanzaM == metri, onClick = null)
                            Text(if (metri >= 1000) "  1 km prima" else "  $metri m prima", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    OutlinedButton(onClick = { avvisi.fatti() }, modifier = Modifier.fillMaxWidth()) { Text("Prova l'avviso") }
                    Text("Il suono esce sul volume della musica, quindi anche dall'interfono.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Riga intera che si tocca, con lo stato detto anche a parole da chi legge lo schermo. */
@Composable
private fun Interruttore(testo: String, acceso: Boolean, cambia: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = acceso, role = Role.Switch, onValueChange = cambia).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(testo, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = acceso, onCheckedChange = null)
    }
}
