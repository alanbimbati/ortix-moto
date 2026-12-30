# Ortix Moto

Inclinometro e registratore di giri per moto, per Android. Mostra piega, accelerazione e
velocità da un sensore Bluetooth **Witmotion BWT901CL** (oppure solo dal GPS del telefono),
registra il giro e lo salva come file leggibile in una cartella tua.

- Nessun account, nessun server, nessuna pubblicità, nessun acquisto: tutte le funzioni sono libere.
- Nessun Google Play Services. L'app non ha il permesso di rete.
- I giri stanno in `Ortix/Moto/sessioni/`, un file JSON per giro: li sincronizza l'app
  **Ortix** (che ha Syncthing dentro). Formato in [docs/formato-dati.md](docs/formato-dati.md).
- La mappa di **Ortix Mappe** si vede dentro l'app mentre si registra (attorno alla posizione, anche prima di
  partire) e poi in ogni giro salvato, anche senza rete: le mappe già scaricate lì non si
  scaricano una seconda volta ([docs/ponte-mappe.md](docs/ponte-mappe.md), serve Ortix Mappe 0.1.3). Vale per le **regioni intere**
  scaricate in Ortix Mappe; senza, il tracciato si vede lo stesso su sfondo neutro con la scala. Esportazione GPX e CSV.
- **Parcheggio**: «Salva parcheggio» alla fine del giro o dalla schermata principale (posizione, ora,
  nota e foto a scelta); «Dov'è la moto» la mostra sulla mappa con distanza e direzione e la apre in Ortix Mappe.
  Sta in `Ortix/Moto/parcheggio/`, quindi viaggia con la cartella.
- **Autovelox fissi**: presi da Ortix Mappe quando li passa (serve una sua versione che li esponga, vedi
  [docs/ponte-mappe.md](docs/ponte-mappe.md)); si vedono sulla mappa e l'app avvisa in avvicinamento con suono e
  vibrazione regolabili. I tutor non ci sono.
- **Posti di controllo**: segnalazioni proprie con un tocco durante il giro, valide 2 ore, salvate in
  `Ortix/Moto/segnalazioni/`: le vede solo chi condivide la cartella. Non sono dati in tempo reale di altri utenti.
- Widget «Ultimo giro» e «Parcheggio».

Testi dell'app in italiano. Provata su emulatore, non ancora su una moto vera con questa versione.

## Compilare

Servono JDK 17 e Android SDK 37.2 (compila), 36 (destinazione), 25 (minimo: Android 7.1).

```sh
./gradlew :app:testDebugUnitTest :app:assembleRelease
strumenti/controlla-pubblico.sh
```

L'APK esce senza firma in `app/build/outputs/apk/release/`. Per firmarlo: `strumenti/compila-release.sh`
(vedi [docs/MANUTENZIONE.md](docs/MANUTENZIONE.md)). Un APK firmato con un'altra chiave si installa
solo dopo aver disinstallato quello ufficiale.

## Il sensore (BWT901CL)

È **Bluetooth classico 2.0 (SPP, modulo HC-06)**, non BLE. Si accoppia una volta dalle impostazioni
Bluetooth di Android («HC-06», PIN `1234`), poi si sceglie nell'app. Va montato con l'etichetta in alto
e la freccia X verso la ruota davanti; se destra e sinistra sono scambiate: Impostazioni → Avanzate →
«Inverti destra/sinistra». Alla connessione l'app imposta accelerazione, giroscopio e angoli a 50 Hz.
Le varianti BLE (BWT901BLECL) passano dallo stesso decodificatore.

Senza sensore: «Solo GPS» registra percorso e velocità, senza piega.

## Come è fatto

```
sensor/     trasporto (SPP o BLE) -> WitFrameDecoder -> MotoSignalProcessor (segno, tara,
            G senza gravità, passa-basso contro le vibrazioni) -> TelemetrySource
            (sensore | solo GPS | simulatore con i sensori del telefono)
recording/  SessionRecorder (regole pure: piega e G contano solo da 10 km/h in su)
            RideController (vive con l'app; il servizio in primo piano la tiene accesa)
location/   GPS di Android (LocationManager), niente servizi Google
data/       Room: sessions + telemetry_samples (archivio di lavoro sul telefono)
cartella/   formato dei file, unione con la cartella, tramite Ortix o cartella scelta a mano
mappe/      mappa del giro: MapLibre con le tessere lette da Ortix Mappe (PonteMappe, Pmtiles,
            TessereLocali), tracciato di riserva con scala, diagnosi, apertura in Ortix Mappe
history/    elenco, dettaglio con grafici, analisi delle curve, GPX/CSV
parcheggio/ dove sta la moto: formato del file, schermata «Dov'è la moto»
avvisi/     autovelox letti dal ponte, segnalazioni proprie, regole dell'avviso in avvicinamento
condivisi/  parcheggio e segnalazioni: copia sul telefono e unione con la cartella
widget/     «Ultimo giro», «Parcheggio»
it/ortix/centro/  client di Ortix, copiato com'è (docs/componenti.json)
```

Il nome del pacchetto resta `com.velocitrack.app`: l'app è nata come VelociTrack e così
si aggiorna sopra la 0.1.0 tenendo le sessioni.

## Licenza

GPL-3.0, testo in [LICENSE](LICENSE). Librerie AndroidX, Kotlin, kotlinx e OkHttp: Apache 2.0. MapLibre Native: BSD a 2 clausole.

`prove/ponte-finto` è un'app di sola prova che si finge Ortix Mappe con una mappa inventata: non va pubblicata né installata su un telefono vero.

## English

Ortix Moto is a lean-angle dashboard and ride logger for motorcycles on Android. It reads a Witmotion BWT901CL
Bluetooth sensor (or GPS only), records each ride as a readable JSON file in your own folder, shows it on the maps
already downloaded by Ortix Mappe, and exports GPX and CSV. No account, no server, no ads, no purchases, no Google
Play Services, no network permission. In-app text is in Italian. Tested on an emulator only. Licensed under GPL-3.0.
