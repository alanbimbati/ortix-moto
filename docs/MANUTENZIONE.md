# Manutenzione

Progetto originale, non un fork: non c'è un `upstream` da cui riportare novità.

**Compilare e provare**, con un comando:

```sh
./gradlew :app:testDebugUnitTest :app:assembleRelease && strumenti/controlla-pubblico.sh
```

Servono JDK 17, SDK Android 37.2 (compila), 36 (destinazione), 25 (minimo, Android 7.1, dalla 0.2.1).
Android 7 non ha le icone adattive: dopo aver rigenerato l'icona (`strumenti/icona/moto.py`) va lanciato anche
`strumenti/icona/vecchi-android.py`, che rifà i PNG in `res/mipmap-*dpi/`. Niente `java.time` nel codice: su
Android 7 non c'è (il lint `NewApi` con minSdk 25 lo segnala).

**Firma**: `strumenti/compila-release.sh` allinea e firma l'APK. Legge `ORTIX_MOTO_CHIAVE` (file .jks),
`ORTIX_MOTO_PASSWORD_FILE` (file con la password) e `ORTIX_MOTO_ALIAS`. Chiave e password stanno fuori dal repo.
È la stessa chiave di VelociTrack 0.1.0 (impronta in `strumenti/controlla-pubblico.sh`): senza quella gli
aggiornamenti non si installano, serve una copia al sicuro.

**Versioni**: tutte fisse in `gradle/libs.versions.toml`; Gradle in `gradle/wrapper/gradle-wrapper.properties`.
Le librerie Compose senza numero lo prendono da `composeBom`. Ciò che è copiato senza passare da Gradle
sta in `docs/componenti.json`.

**Prima di pubblicare**: alza `versionCode` e `versionName`, installa sopra la versione precedente con dei
giri dentro, lancia `strumenti/controlla-pubblico.sh <apk>`. Prove e schermate solo con dati finti.

## Punti fragili

- **Nome del pacchetto** `com.velocitrack.app`, classi `VelociTrackApp` e `MainActivity`, archivio
  `velocitrack.db`: restano quelli della 0.1.0. Cambiarli fa perdere sessioni e collegamenti a chi aggiorna.
- **Archivio Room** (`data/`, versione 2): ogni cambio di tabella vuole una migrazione e una prova di
  aggiornamento con dati. Le prove non coprono le migrazioni: va fatto a mano nell'emulatore.
- **Formato dei file** (`cartella/FormatoSessione.kt`, `docs/formato-dati.md`): i file non si riscrivono mai.
  Campi nuovi solo facoltativi; un cambio che rompe i lettori vecchi alza `versione`, e chi non la conosce
  lascia stare il file. Da provare con file scritti dalla versione precedente.
- **Unione** (`cartella/Unione.kt`): un file che manca senza il suo segnale `.eliminata` viene riscritto,
  mai preso per una cancellazione. Se cambia, un telefono con la cartella vuota cancella i giri degli altri.
- **Ortix** (`it/ortix/centro/CentroOrtix.kt`): Ortix riconosce l'app da pacchetto e firma e le dà la
  cartella `Moto`. Il file si aggiorna ricopiandolo da Ortix, senza ritocchi.
- **Mappa** (`mappe/`, `docs/ponte-mappe.md`): le tessere arrivano da Ortix Mappe tramite il ponte e MapLibre le riceve
  da `TessereLocali`, dentro il suo cliente HTTP. A ogni MapLibre nuova: riprovare la mappa in modo aereo e controllare
  che l'APK non chieda `INTERNET` (il manifesto toglie i permessi che MapLibre aggiunge). La firma attesa di Ortix Mappe
  è in `PonteMappe.FIRMA`. Prova: `./gradlew :ponte-finto:assembleDebug :app:assembleDebug` e i due APK nell'emulatore.
- **Apri in Ortix Mappe** (`mappe/OrtixMappe.kt`): la traccia passa come GPX con `ACTION_VIEW`.
- **GPS** (`location/LocationRepository.kt`): solo `LocationManager.GPS_PROVIDER`. Al chiuso il primo
  punto può tardare; non c'è la posizione da rete.
- **Sensore** (`sensor/`): protocollo Witmotion a 11 byte ricavato dal manuale; provato solo con BWT901CL.

## Quando «la mappa non si vede»

Chiedere la riga «Diagnosi» sotto il riquadro del giro (si seleziona e si copia). I casi e le frasi sono in
`docs/ponte-mappe.md`; la storia della 0.2.1 in `docs/0.2.1-intento.md`. Il ponte vede solo le regioni intere di
Ortix Mappe (`basemap/*.pmtiles`), non le aree salvate né i civici.
