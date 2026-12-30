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

Prima domanda: **dove** la si cerca. Dalla 0.2.2 la mappa c'è in due punti: nella schermata di registrazione
(`mappe/MappaDalVivo.kt`, appena il GPS dà la posizione, anche prima di «Avvia») e nella scheda «Percorso» di un
giro salvato (`mappe/MappaGiro.kt`). Nella 0.2.1 c'era solo la seconda, e chi non aveva giri salvati non vedeva
mai una mappa: è la storia di `docs/0.2.2-intento.md`.

Chiedere la riga «Diagnosi» sotto il riquadro del giro (si seleziona e si copia). I casi e le frasi sono in
`docs/ponte-mappe.md`; la storia della 0.2.1 in `docs/0.2.1-intento.md`. Il ponte vede solo le regioni intere di
Ortix Mappe (`basemap/*.pmtiles`), non le aree salvate né i civici.

## Stato di sincronizzazione (contratto 2 di Ortix)

`it/ortix/centro/CentroOrtix.kt` è una copia da non modificare: somma e regole in
`stile-ortix/CONTRATTO-ORTIX-2.md`. Titoli e frasi comuni stanno in `cartella/CartellaDati.kt`
(`titoloCodice`, `statoDispositivo`, `ORTIX_…`) e hanno i loro test. Una build di debug è rifiutata da Ortix per la
firma: lo stato si prova solo con la build firmata. La mappa dal vivo cerca la mappa una volta, alla prima posizione:
se durante il giro si esce dalla regione scaricata, la mappa resta vuota fino al rientro nella schermata.

## Parcheggio, autovelox, segnalazioni (dalla 0.3.0)

- **Dove stanno i dati**: `condivisi/DatiCondivisi` tiene una copia sul telefono (`files/condivisi/`) e la unisce con
  la cartella a ogni unione dei giri (`CartellaDati.unisci`). Formati in `docs/formato-dati.md`. Il parcheggio è uno
  solo: vince `modificato_ms` più alto. Le segnalazioni sono un file ciascuna, così due telefoni non si pestano.
- **Autovelox**: Moto non ha dati suoi. Li chiede al ponte di Ortix Mappe (`/strada`, vedi `docs/ponte-mappe.md`).
  Finché Mappe non lo espone, la schermata «Autovelox e segnalazioni» lo dice con una frase e il resto funziona.
  Si prova con `prove/ponte-finto` (due autovelox inventati) e `prove/guida-finta.py`.
- **Quando avvisa**: tutte le regole sono in `avvisi/Avvisatore` e in `AvvisatoreTest`. Se il GPS non dà la rotta la
  si ricava dagli ultimi dieci metri (`Avvisi.suPosizione`). Il suono esce sul canale della musica.
- **Lettere sulla mappa** (V, C, P): usano la prima pila di caratteri che trovano nello stile di Ortix Mappe. Se lo
  stile non ne ha restano i cerchi (giallo autovelox, azzurro controllo, bianco moto).
- **Foto del parcheggio**: rimpicciolita e riscritta senza i dati EXIF (niente posizione dentro l'immagine).
- **Cartella predefinita**: la proposta di `Ortix/Moto` sta nella schermata principale (`PropostaCartella` in
  `MainActivity`). «Non ora» si ricorda in `proposta_cartella`. I giri restano anche nel database del telefono.
- **Da sapere**: giri, parcheggio e segnalazioni stanno nella stessa cartella. Condividerla con un amico per le
  segnalazioni gli mostra anche percorsi e parcheggio: l'app lo scrive accanto a «Condividi».
