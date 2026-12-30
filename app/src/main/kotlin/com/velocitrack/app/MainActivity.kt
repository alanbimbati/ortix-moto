package com.velocitrack.app

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.toMutableStateList
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import com.velocitrack.app.history.HistoryScreen
import com.velocitrack.app.history.HistoryViewModel
import com.velocitrack.app.avvisi.AvvisiScreen
import com.velocitrack.app.condivisi.attivo
import com.velocitrack.app.parcheggio.Parcheggio
import com.velocitrack.app.parcheggio.ParcheggioScreen
import com.velocitrack.app.parcheggio.quandoAParole
import com.velocitrack.app.widget.ParcheggioWidget
import com.velocitrack.app.history.SessionDetailScreen
import com.velocitrack.app.history.SessionDetailViewModel
import com.velocitrack.app.recording.RecorderPhase
import com.velocitrack.app.sensor.PhoneSensorSource
import com.velocitrack.app.sensor.SavedSensor
import com.velocitrack.app.sensor.SensorCandidate
import com.velocitrack.app.sensor.SensorPickerScreen
import com.velocitrack.app.sensor.SoloGpsSource
import com.velocitrack.app.sensor.SourceStatus
import com.velocitrack.app.sensor.bluetoothAdapter
import com.velocitrack.app.sensor.createSensorSource
import com.velocitrack.app.sensor.findSensor
import com.velocitrack.app.ui.AutoConnectDialog
import com.velocitrack.app.ui.AutoConnectUi
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import com.velocitrack.app.settings.SettingsRepository
import com.velocitrack.app.settings.SettingsScreen
import com.velocitrack.app.settings.SettingsViewModel
import com.velocitrack.app.ui.dashboard.DashboardScreen
import com.velocitrack.app.ui.theme.OrtixMotoTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private fun bluetoothPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

/** GPS speed is mandatory for the 10 km/h rule; the notification makes the recording visible on Android 13+. */
private const val SENSOR_LIVE_TIMEOUT_MS = 20_000L

private fun recordingPermissions(): Array<String> = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

class MainActivity : ComponentActivity() {

    private val container get() = (application as VelociTrackApp).container
    private val phoneSource by lazy { PhoneSensorSource(applicationContext) }
    private val soloGps by lazy { SoloGpsSource() }
    private var osservatore: Any? = null
    /** Schermata chiesta da fuori (il widget «Parcheggio»). */
    private var richiesta by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        richiesta = intent.getStringExtra(ParcheggioWidget.APRI)
    }

    /** A ogni ritorno in primo piano si guarda se nella cartella è arrivato qualcosa. */
    override fun onStart() {
        super.onStart()
        container.cartella.sincronizza()
        osservatore = container.cartella.osserva()
    }

    override fun onStop() {
        container.cartella.smetti(osservatore); osservatore = null
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ride = container.ride
        if (savedInstanceState == null) richiesta = intent?.getStringExtra(ParcheggioWidget.APRI)

        setContent {
            // Navigazione piccola e senza librerie: una pila di schermate.
            val pila = rememberSaveable(saver = listSaver(save = { it.toList() }, restore = { it.toMutableStateList() })) {
                mutableStateListOf(if (ride.state.value.phase != RecorderPhase.IDLE) "dashboard" else "home")
            }
            fun vai(schermata: String) { if (pila.lastOrNull() != schermata) pila += schermata }
            fun indietro() { if (pila.size > 1) pila.removeAt(pila.lastIndex) }
            fun cruscotto() { pila.clear(); pila += "home"; pila += "dashboard" }
            BackHandler(enabled = pila.size > 1) { indietro() }
            LaunchedEffect(richiesta) { if (richiesta == ParcheggioWidget.PARCHEGGIO) { vai("parcheggio"); richiesta = null } }
            var permessoPosizione by remember { mutableStateOf(granted(Manifest.permission.ACCESS_FINE_LOCATION)) }
            val posizioneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                permessoPosizione = granted(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            val parcheggio by container.condivisi.parcheggio.collectAsState()
            val scope = rememberCoroutineScope()
            val settingsVm: SettingsViewModel = viewModel(factory = factory {
                SettingsViewModel(SettingsRepository(applicationContext), container.sensorSettings, container.cartella)
            })
            val themeMode by settingsVm.themeMode.collectAsState()

            val btLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
                if (grants.values.all { it }) vai("sensors")
            }
            // Background location is a separate, later request (Android 11+ refuses it bundled with foreground).
            val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ride.start() }
            val recordingLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                if (!ride.hasLocationPermission()) { ride.start(); return@rememberLauncherForActivityResult }
                ride.startGps()
                if (needsBackgroundLocation()) backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else ride.start()
            }

            fun openSensorPicker() {
                if (bluetoothPermissions().all(::granted)) vai("sensors") else btLauncher.launch(bluetoothPermissions())
            }

            suspend fun attachSensor(candidate: SensorCandidate): Boolean {
                if (ride.state.value.phase != RecorderPhase.IDLE) return false
                val settings = container.sensorSettings
                settings.saveSensor(SavedSensor(candidate.device.address, candidate.transport))
                val source = createSensorSource(
                    context = applicationContext,
                    device = candidate.device,
                    name = candidate.name,
                    transport = candidate.transport,
                    invertRoll = settings.invertRoll.first(),
                    tare = settings.loadTare(),
                    onTared = { offsets -> scope.launch { settings.saveTare(offsets) } },
                )
                ride.attach(source)
                return true
            }

            fun useSensor(candidate: SensorCandidate) = scope.launch {
                if (attachSensor(candidate)) cruscotto()
            }

            var autoUi by remember { mutableStateOf<AutoConnectUi>(AutoConnectUi.Hidden) }
            var autoJob by remember { mutableStateOf<Job?>(null) }
            var autoStarted by rememberSaveable { mutableStateOf(false) }

            fun runSearch() {
                autoJob?.cancel()
                autoUi = AutoConnectUi.Searching
                autoJob = scope.launch {
                    val found = findSensor(applicationContext)
                    autoUi = found?.let { AutoConnectUi.Found(it) }
                        ?: AutoConnectUi.NotFound("Nessun sensore HC-06 rilevato: è acceso e vicino al telefono?")
                }
            }

            val enableBtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                if (bluetoothAdapter(applicationContext)?.isEnabled == true) runSearch()
                else autoUi = AutoConnectUi.NotFound("Il Bluetooth è spento.")
            }

            fun startAutoConnect() {
                val adapter = bluetoothAdapter(applicationContext)
                when {
                    adapter == null -> autoUi = AutoConnectUi.NotFound("Questo telefono non ha il Bluetooth.")
                    !adapter.isEnabled -> enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    else -> runSearch()
                }
            }

            val autoPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
                if (grants.values.all { it }) startAutoConnect()
                else autoUi = AutoConnectUi.NotFound("Senza il permesso Bluetooth non posso cercare il sensore.")
            }

            fun connectAndOpen(candidate: SensorCandidate) {
                autoJob?.cancel()
                autoUi = AutoConnectUi.Connecting(candidate)
                autoJob = scope.launch {
                    if (!attachSensor(candidate)) { autoUi = AutoConnectUi.Hidden; return@launch }
                    val live = withTimeoutOrNull(SENSOR_LIVE_TIMEOUT_MS) { ride.state.first { it.sourceStatus == SourceStatus.Live } }
                    if (live != null) {
                        autoUi = AutoConnectUi.Hidden
                        cruscotto()
                    } else {
                        autoUi = AutoConnectUi.Failed(
                            when (val st = ride.state.value.sourceStatus) {
                                is SourceStatus.Reconnecting -> "Connessione non riuscita: ${st.reason}"
                                is SourceStatus.Unavailable -> "Sensore: ${st.reason}"
                                else -> "Il sensore non ha inviato dati entro ${SENSOR_LIVE_TIMEOUT_MS / 1000} secondi."
                            }
                        )
                    }
                }
            }

            fun apriCon(sorgente: com.velocitrack.app.sensor.TelemetrySource) {
                autoJob?.cancel()
                autoUi = AutoConnectUi.Hidden
                if (ride.state.value.phase == RecorderPhase.IDLE) ride.attach(sorgente)
                cruscotto()
            }

            LaunchedEffect(Unit) {
                val idle = ride.state.value.phase == RecorderPhase.IDLE && ride.state.value.sourceStatus != SourceStatus.Live
                if (autoStarted || !idle) return@LaunchedEffect
                autoStarted = true
                // Chi non ha mai collegato un sensore non viene fermato a ogni avvio da una ricerca.
                if (container.sensorSettings.savedSensor.first() == null) return@LaunchedEffect
                if (bluetoothPermissions().all(::granted)) startAutoConnect() else autoPermLauncher.launch(bluetoothPermissions())
            }

            OrtixMotoTheme(themeMode = themeMode) {
                val schermata = pila.last()
                when {
                    schermata == "home" -> HomeScreen(
                        cartella = container.cartella,
                        parcheggio = parcheggio.attivo,
                        onParcheggio = { vai("parcheggio") },
                        onAvvisi = { vai("avvisi") },
                        onSensor = ::openSensorPicker,
                        onGpsOnly = { apriCon(soloGps) },
                        onHistory = { vai("history") },
                        onSettings = { vai("settings") },
                    )
                    schermata == "parcheggio" -> ParcheggioScreen(
                        condivisi = container.condivisi, ride = ride,
                        permesso = permessoPosizione,
                        chiediPermesso = { posizioneLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
                        onBack = ::indietro,
                    )
                    schermata == "avvisi" -> {
                        val stato by ride.state.collectAsState()
                        AvvisiScreen(container.avvisi, container.condivisi, stato.location, onBack = ::indietro)
                    }
                    schermata == "sensors" -> SensorPickerScreen(onBack = ::indietro, onPicked = { useSensor(it) })
                    schermata == "dashboard" -> {
                        LaunchedEffect(Unit) { ride.startGps() }
                        DashboardScreen(
                            ride = ride,
                            onOpenSettings = { vai("settings") },
                            onOpenHistory = { vai("history") },
                            avvisi = container.avvisi,
                            condivisi = container.condivisi,
                            onParcheggio = { vai("parcheggio") },
                            onStartRequested = {
                                when {
                                    !recordingPermissions().all(::granted) -> recordingLauncher.launch(recordingPermissions())
                                    needsBackgroundLocation() -> backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                                    else -> ride.start()
                                }
                            },
                        )
                    }
                    schermata == "settings" -> SettingsScreen(
                        viewModel = settingsVm,
                        onBack = ::indietro,
                        onPickSensor = ::openSensorPicker,
                        onGpsOnly = { apriCon(soloGps) },
                        onSimulator = { apriCon(phoneSource) },
                    )
                    schermata == "history" -> {
                        val vm: HistoryViewModel = viewModel(factory = factory { HistoryViewModel(container.sessionDao, container.cartella) })
                        HistoryScreen(vm, onBack = ::indietro, onOpenSession = { vai("session/$it") }, onOpenFolder = { vai("settings") })
                    }
                    schermata.startsWith("session/") -> {
                        val vm: SessionDetailViewModel = viewModel(factory = factory { SessionDetailViewModel(container.sessionDao) })
                        SessionDetailScreen(vm, schermata.substringAfter('/').toLongOrNull() ?: 0L, onBack = ::indietro)
                    }
                }
                AutoConnectDialog(
                    ui = autoUi,
                    onConfirm = ::connectAndOpen,
                    onRetry = ::startAutoConnect,
                    onSimulator = { apriCon(soloGps) },
                    onDismiss = { autoJob?.cancel(); autoUi = AutoConnectUi.Hidden },
                )
            }
        }
    }

    private fun granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun needsBackgroundLocation() =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
}

private inline fun <T : ViewModel> factory(crossinline build: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        override fun <U : ViewModel> create(modelClass: Class<U>, extras: CreationExtras): U {
            @Suppress("UNCHECKED_CAST")
            return build() as U
        }
    }

@Composable
private fun HomeScreen(
    cartella: com.velocitrack.app.cartella.CartellaDati,
    parcheggio: Parcheggio?, onParcheggio: () -> Unit, onAvvisi: () -> Unit,
    onSensor: () -> Unit, onGpsOnly: () -> Unit, onHistory: () -> Unit, onSettings: () -> Unit,
) {
    val big = Modifier.fillMaxWidth().heightIn(min = 64.dp)
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text("Collega il sensore Witmotion BWT901CL per la piega, oppure registra il giro con il solo GPS.", style = MaterialTheme.typography.bodyMedium)
            PropostaCartella(cartella)
            Button(onClick = onSensor, modifier = big) { Text("Collega sensore BWT901CL") }
            OutlinedButton(onClick = onGpsOnly, modifier = big) { Text("Solo GPS, senza sensore") }
            if (parcheggio == null) OutlinedButton(onClick = onParcheggio, modifier = big) { Text("Salva parcheggio") }
            else Button(onClick = onParcheggio, modifier = big) {
                Text("Dov'è la moto · parcheggiata ${quandoAParole(parcheggio.oraMs, System.currentTimeMillis())}", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            OutlinedButton(onClick = onAvvisi, modifier = big) { Text("Autovelox e segnalazioni") }
            OutlinedButton(onClick = onHistory, modifier = big) { Text("Sessioni salvate") }
            OutlinedButton(onClick = onSettings, modifier = big) { Text("Impostazioni") }
        }
    }
}

const val CARTELLA_POSIZIONI = "Nella cartella ci sono i percorsi dei giri e il posto dove parcheggi: condividila con i tuoi dispositivi, e con altre persone solo se vuoi che li vedano."

/**
 * La cartella predefinita è Ortix/Moto: la si propone qui, al primo avvio, e non solo nelle impostazioni.
 * Dopo la conferma in Ortix si propone di condividerla. Chi dice «Non ora» non viene più disturbato.
 */
@Composable
private fun PropostaCartella(cartella: com.velocitrack.app.cartella.CartellaDati) {
    val stato by cartella.stato.collectAsState()
    val contesto = LocalContext.current
    val activity = contesto as? android.app.Activity
    val scelte = remember { contesto.getSharedPreferences("proposta_cartella", android.content.Context.MODE_PRIVATE) }
    var rifiutata by remember { mutableStateOf(scelte.getBoolean("rifiutata", false)) }
    var condivisioneVista by remember { mutableStateOf(scelte.getBoolean("condivisione_vista", false)) }
    val proponi = stato.origine == com.velocitrack.app.cartella.Origine.NESSUNA && stato.ortix && !rifiutata
    val condividi = stato.origine == com.velocitrack.app.cartella.Origine.ORTIX && stato.dispositivi.isEmpty() && !condivisioneVista
    if (!proponi && !condividi) return
    androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (proponi) {
                Text("Tieni i dati in Ortix/Moto", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Giri, parcheggio e segnalazioni vanno nella cartella Ortix/Moto, che puoi poi condividere con un altro tuo telefono. " +
                        "Quelli che hai già restano anche qui sul telefono. Lo confermi in Ortix.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (stato.richiestaFallita) Text(com.velocitrack.app.cartella.ORTIX_NON_APERTO, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { activity?.let(cartella::chiediAOrtix) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Usa la cartella di Ortix") }
                androidx.compose.material3.TextButton(onClick = { scelte.edit().putBoolean("rifiutata", true).apply(); rifiutata = true }) { Text("Non ora") }
            } else {
                Text("I dati sono in Ortix/Moto", style = MaterialTheme.typography.titleMedium)
                Text("Per vederli su un altro dispositivo condividi la cartella da Ortix. $CARTELLA_POSIZIONI", style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { activity?.let(cartella::condividi) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Condividi") }
                androidx.compose.material3.TextButton(onClick = { scelte.edit().putBoolean("condivisione_vista", true).apply(); condivisioneVista = true }) { Text("Non ora") }
            }
        }
    }
}
