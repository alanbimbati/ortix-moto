package com.velocitrack.app.settings

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.velocitrack.app.BuildConfig
import com.velocitrack.app.R
import com.velocitrack.app.cartella.CartellaDati
import com.velocitrack.app.cartella.Origine
import com.velocitrack.app.cartella.ORTIX_NON_APERTO
import com.velocitrack.app.cartella.StatoCartella
import it.ortix.centro.CentroOrtix
import com.velocitrack.app.history.titoloCartella
import com.velocitrack.app.sensor.SensorSettings
import com.velocitrack.app.ui.findActivity
import com.velocitrack.app.ui.theme.VtThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val repository: SettingsRepository,
    private val sensorSettings: SensorSettings,
    private val cartella: CartellaDati,
) : ViewModel() {
    val themeMode: StateFlow<VtThemeMode> = repository.themeMode.stateIn(viewModelScope, SharingStarted.Eagerly, VtThemeMode.DARK)
    val invertRoll: StateFlow<Boolean> = sensorSettings.invertRoll.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val sensore: StateFlow<String?> = sensorSettings.savedSensorLabel.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val stato: StateFlow<StatoCartella> = cartella.stato

    fun setThemeMode(mode: VtThemeMode) { viewModelScope.launch { repository.setThemeMode(mode) } }
    fun setInvertRoll(v: Boolean) { viewModelScope.launch { sensorSettings.setInvertRoll(v) } }
    fun sincronizza() = cartella.sincronizza()
    fun scegli(albero: android.net.Uri) { viewModelScope.launch { cartella.scegli(albero) } }
    fun dimenticaScelta() { viewModelScope.launch { cartella.dimenticaScelta() } }
    fun chiediAOrtix(activity: Activity) = cartella.chiediAOrtix(activity)
    fun condividi(activity: Activity) = cartella.condividi(activity)
    fun smettiDiCondividere(activity: Activity) = cartella.smettiDiCondividere(activity)
}

/**
 * Tre voci in vista: cartella dei dati, sensore, tema. Tutto il resto sta sotto «Avanzate».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onPickSensor: () -> Unit,
    onGpsOnly: () -> Unit,
    onSimulator: () -> Unit,
) {
    val themeMode by viewModel.themeMode.collectAsState()
    val invertRoll by viewModel.invertRoll.collectAsState()
    val sensore by viewModel.sensore.collectAsState()
    val stato by viewModel.stato.collectAsState()
    var avanzate by rememberSaveable { mutableStateOf(false) }
    val activity = LocalContext.current.findActivity()

    val sceltaCartella = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { albero ->
        if (albero != null) viewModel.scegli(albero)
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Impostazioni") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_indietro), contentDescription = "Indietro") } },
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Titolo("Sincronizzazione")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(titoloCartella(stato), style = MaterialTheme.typography.titleSmall)
                    Text(stato.frase, style = MaterialTheme.typography.bodyMedium)
                    if (stato.conflitti > 0) Text("Copie di conflitto nella cartella: ${stato.conflitti}. Le sessioni non ne risentono.", style = MaterialTheme.typography.bodySmall)
                    stato.ultima?.let { ultima ->
                        Text(
                            "Ultimo controllo: ${ultima.scritte} scritte, ${ultima.arrivate} arrivate, ${ultima.eliminate} eliminate" +
                                if (ultima.saltati.isEmpty()) "." else ", ${ultima.saltati.size} file lasciati dove sono.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (stato.origine == Origine.ORTIX) {
                        stato.dispositivi.forEach { (nome, come) -> Text("$nome: $come", style = MaterialTheme.typography.bodySmall) }
                        Text(
                            "Non è una copia di sicurezza: quello che elimini qui sparisce anche di là.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (stato.richiestaFallita) Text(ORTIX_NON_APERTO, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    when {
                        stato.origine == Origine.ORTIX -> {
                            Text(com.velocitrack.app.CARTELLA_POSIZIONI, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedButton(onClick = { activity?.let(viewModel::condividi) }, modifier = Modifier.fillMaxWidth()) { Text("Condividi") }
                            OutlinedButton(onClick = { activity?.let(viewModel::smettiDiCondividere) }, modifier = Modifier.fillMaxWidth()) { Text("Smetti di condividere") }
                        }
                        stato.ortix ->
                            Button(onClick = { activity?.let(viewModel::chiediAOrtix) }, modifier = Modifier.fillMaxWidth()) { Text("Usa la cartella di Ortix") }
                        stato.origine == Origine.NESSUNA ->
                            OutlinedButton(onClick = { sceltaCartella.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text("Scegli una cartella a mano") }
                    }
                    // Ortix c'è ma non risponde, oppure non si è aperto: lo si apre a mano, poi si torna qui.
                    if (stato.installato && (!stato.ortix || stato.richiestaFallita)) {
                        val contesto = LocalContext.current
                        OutlinedButton(
                            onClick = { contesto.packageManager.getLaunchIntentForPackage(CentroOrtix.PACCHETTO)?.let { runCatching { contesto.startActivity(it) } } },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Apri Ortix") }
                    }
                    if (stato.origine != Origine.NESSUNA) {
                        OutlinedButton(onClick = viewModel::sincronizza, enabled = !stato.inCorso, modifier = Modifier.fillMaxWidth()) { Text("Controlla adesso") }
                    }
                }
            }

            Titolo("Sensore")
            Text(sensore?.let { "Sensore scelto: $it" } ?: "Nessun sensore scelto.", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onPickSensor, modifier = Modifier.fillMaxWidth()) { Text(if (sensore == null) "Collega il sensore" else "Cambia sensore") }

            Titolo("Tema")
            ThemeOption("Scuro", VtThemeMode.DARK, themeMode, viewModel::setThemeMode)
            ThemeOption("Chiaro", VtThemeMode.LIGHT, themeMode, viewModel::setThemeMode)
            ThemeOption("Come il telefono", VtThemeMode.SYSTEM, themeMode, viewModel::setThemeMode)

            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { avanzate = !avanzate }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Avanzate", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(if (avanzate) "Nascondi" else "Mostra", color = MaterialTheme.colorScheme.primary)
            }
            if (avanzate) {
                SwitchRow("Inverti destra e sinistra (sensore montato al contrario)", invertRoll, viewModel::setInvertRoll)
                OutlinedButton(onClick = onGpsOnly, modifier = Modifier.fillMaxWidth()) { Text("Usa senza sensore: solo GPS") }
                OutlinedButton(onClick = onSimulator, modifier = Modifier.fillMaxWidth()) { Text("Simulatore (dati finti, per provare)") }
                if (stato.origine != Origine.SCELTA) {
                    OutlinedButton(onClick = { sceltaCartella.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text("Scegli una cartella a mano") }
                } else {
                    OutlinedButton(onClick = viewModel::dimenticaScelta, modifier = Modifier.fillMaxWidth()) { Text("Smetti di usare la cartella scelta") }
                }
                Text(
                    "Con Ortix si usa sempre la cartella che assegna Ortix. Ogni sessione è un file .json leggibile nella " +
                        "sottocartella «sessioni»; il formato è descritto nei sorgenti (docs/formato-dati.md).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Ortix Moto ${BuildConfig.VERSION_NAME}. Software libero, senza servizi di Google, senza account e senza accesso a Internet.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Titolo(testo: String) = Text(testo, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ThemeOption(label: String, value: VtThemeMode, selected: VtThemeMode, onSelect: (VtThemeMode) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().selectable(selected = value == selected, role = Role.RadioButton, onClick = { onSelect(value) }).padding(vertical = 4.dp),
    ) {
        RadioButton(selected = value == selected, onClick = null)
        Text(label)
    }
}
