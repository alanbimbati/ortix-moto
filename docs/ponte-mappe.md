# Ponte mappe: contratto fra Ortix Mappe e Ortix Moto

Versione del contratto: **1**. Stato: proposta di Ortix Moto 0.2.0, da realizzare in Ortix Mappe 0.1.3.

Ortix Mappe ha già sul telefono le mappe scaricate (archivi PMTiles per regione), i caratteri
delle scritte e i simboli. Il ponte le fa leggere a Ortix Moto senza scaricarle una seconda volta:
Ortix Moto disegna con MapLibre la stessa mappa, con sopra il giro.

Chi fa che cosa:

- **Ortix Mappe** espone un `ContentProvider` in sola lettura. Non disegna niente per Moto.
- **Ortix Moto** apre i file che il ponte gli dà, legge da sé le tessere dagli archivi e le passa a MapLibre
  dall'interno del proprio cliente HTTP (un intercettore, come fa già Ortix Mappe con `LocalBasemapTiles`):
  nessuna connessione, nessun permesso di rete.

## Indirizzo

Authority: `it.ortix.mappe.ponte`, dichiarata nel manifesto di Ortix Mappe con `android:exported="true"`,
senza `grantUriPermissions` e senza permessi dichiarati: il controllo è nel codice (sotto).

Ortix Moto dichiara `<queries><package android:name="it.ortix.mappe" /></queries>`.

## Chi può chiamare

A ogni chiamata (`query` e `openFile`) il ponte prende `Binder.getCallingUid()`, ne ricava i pacchetti e
accetta solo se **pacchetto e impronta SHA-256 del certificato di firma** stanno entrambi nel suo elenco,
come fa Ortix con `app_ortix.json`. Con più firmatari o una firma ruotata conta il certificato attuale.
Altrimenti `SecurityException`. Elenco iniziale:

| App | Pacchetto | Impronta SHA-256 del certificato |
|---|---|---|
| Ortix Moto | `com.velocitrack.app` | `1518d6a770bd4414783054aa29794559351c022815922c09e27cd012bb680bb7` |

Dall'altra parte Ortix Moto usa il ponte solo se l'authority appartiene al pacchetto `it.ortix.mappe` firmato con
`90d6f3adcc7f0a87640e8d44ae9df6261d25c6d75fe6d2a2252ebad0ebe575bd` (il certificato di Ortix Mappe 0.1.2):
un'altra app che dichiara la stessa authority viene ignorata.

## Che cosa espone

Tutto in sola lettura: `insert`, `update`, `delete` e ogni modo di apertura diverso da `"r"` falliscono.
I nomi delle colonne sono fissi; colonne in più vanno ignorate da chi legge.

### `content://it.ortix.mappe.ponte/stato` (query, una riga)

| Colonna | Tipo | Significato |
|---|---|---|
| `versione` | intero | versione del contratto: `1` |
| `app` | testo | versione di Ortix Mappe, per i messaggi (es. `0.1.3`) |
| `caratteri` | 0/1 | i caratteri delle scritte sono sul telefono |
| `simboli` | 0/1 | i simboli sono disponibili |
| `attribuzione` | testo | riga da mostrare sulla mappa (es. `© OpenStreetMap · OpenMapTiles · OpenFreeMap`) |

### `content://it.ortix.mappe.ponte/regioni` (query, una riga per archivio scaricato e completo)

| Colonna | Tipo | Significato |
|---|---|---|
| `id` | testo | nome stabile dell'archivio, solo `[a-z0-9_-]` (es. `lombardia`, `world`) |
| `nome` | testo | nome da mostrare |
| `sud`, `ovest`, `nord`, `est` | reale | rettangolo coperto, in gradi |
| `zoom_min`, `zoom_max` | intero | zoom presenti nell'archivio |
| `mondo` | 0/1 | 1 per l'archivio del mondo intero a bassa definizione |
| `byte` | intero | grandezza del file |
| `modificata` | intero | ultima modifica, millisecondi Unix |

Gli archivi a metà scaricamento non compaiono. Nessuna regione = nessuna riga (non un errore).

### File (`openFile`, modo `"r"`)

| Indirizzo | Contenuto |
|---|---|
| `…/regioni/<id>` | l'archivio **PMTiles v3** della regione, schema OpenMapTiles, tessere vettoriali (MVT). Il descrittore deve essere quello di un file vero (`ParcelFileDescriptor.open(file, MODE_READ_ONLY)`), non una pipe: Moto legge a salti. |
| `…/caratteri/<pila>/<da>-<a>.pbf` | caratteri in formato glyph PBF, es. `…/caratteri/Noto%20Sans%20Regular/0-255.pbf`. `<pila>` è un solo nome, quello usato nello stile. |
| `…/simboli/<nome>` | `ofm.json`, `ofm.png`, `ofm@2x.json`, `ofm@2x.png` |
| `…/stile` | lo stile MapLibre (JSON) con cui Ortix Mappe disegna la mappa scaricata, tema chiaro |
| `…/stile/scuro` | lo stesso per il tema scuro. Facoltativo: se manca, Moto usa `…/stile`. |

Un file che non c'è dà `FileNotFoundException`. I nomi sono presi da un elenco chiuso o controllati con
un'espressione regolare: niente `..`, niente `/` in più, nessun percorso scelto da chi chiama.

Il descrittore resta valido anche se poi Ortix Mappe chiude, o cancella o sostituisce l'archivio:
Moto rilegge `/regioni` a ogni apertura della mappa e riapre i file.

### Lo stile

Lo stile che il ponte consegna deve:

1. avere **una sola sorgente**, vettoriale, di nome `openmaptiles`; le sorgenti che vogliono la rete
   (rilievo, traffico) e i loro livelli sono già tolti;
2. usare in `text-font` **un solo nome per livello**, uguale a una cartella sotto `/caratteri`
   (oggi `Noto Sans Regular`, `Noto Sans Italic`, `Noto Sans Bold`);
3. non contenere altri indirizzi `http(s)` da cui dipenda il disegno.

Moto sostituisce sempre tre cose e non guarda che cosa c'era: `sources.openmaptiles` (con la propria
sorgente a tessere), `glyphs` e `sprite`. Se `caratteri` è 0 toglie le scritte (`text-field`);
se `simboli` è 0 toglie `sprite`. Poi aggiunge i propri livelli del giro.

## Elementi della strada (aggiunta chiesta da Ortix Moto 0.3.0)

Serve a mostrare gli **autovelox fissi** e ad avvisare in avvicinamento. Le tessere non li contengono (lo schema
OpenMapTiles non ha `highway=speed_camera`), ma Ortix Mappe li ha già sul telefono: i file `road-features`, uno per
regione del catalogo, in `files/roadfeatures/<id>.bin`. Il ponte deve solo farli leggere. È un'aggiunta: `versione`
resta `1`, e una Ortix Mappe che non la conosce risponde «indirizzo sconosciuto», che Moto capisce.

### `content://it.ortix.mappe.ponte/strada` (query, una riga per file presente sul telefono)

| Colonna | Tipo | Significato |
|---|---|---|
| `id` | testo | nome stabile del file, solo `[a-z0-9_-]` |
| `sud`, `ovest`, `nord`, `est` | reale | rettangolo coperto, in gradi (0 se non si sa) |
| `byte` | intero | grandezza del file |
| `modificata` | intero | ultima modifica, millisecondi Unix: Moto rilegge il file solo se cambia |

### `…/strada/<id>` (`openFile`, modo `"r"`)

Il file così com'è: testo UTF-8 compresso con **gzip**, una riga per elemento,
`lat<TAB>lon<TAB>tipo[<TAB>altro]`. Moto usa solo le righe con tipo `C` (autovelox fisso) e ignora le altre
(`S` semaforo, `T` stop, `R` passaggio a livello, `H` dosso) e ogni colonna in più. File oltre 32 MB vengono saltati.

### Che cosa serve in Ortix Mappe

1. Esporre i due indirizzi qui sopra, con lo stesso controllo del chiamante del resto del ponte.
2. Scaricare il file `road-features` di una regione **insieme alla regione** («Scarica anche…»): oggi arriva solo
   quando si usa Mappe in quella zona, quindi chi scarica la mappa per Moto può non averlo.
3. Facoltativo: aggiungere i **tutor** (relazioni `type=enforcement` con `enforcement=average_speed`: inizio e fine
   tratto) con un tipo nuovo, per esempio `A`. Moto oggi lo ignorerebbe senza rompersi.

Finché il punto 1 manca, Moto scrive «Questa Ortix Mappe non passa ancora gli autovelox a Ortix Moto» e il resto
funziona. Con il punto 1 ma senza file: «Ortix Mappe non ha ancora i dati della strada per nessuna zona».

## Come Moto sceglie le tessere

Per ogni tessera chiesta da MapLibre, Moto guarda le regioni non `mondo` il cui rettangolo la tocca,
dalla più piccola alla più grande, e prende la prima che la contiene; poi l'archivio `mondo`. Nessuna = tessera vuota.
Così un giro a cavallo di due regioni scaricate si vede intero. Lo zoom massimo della sorgente è il più alto fra le regioni usate.

## Quando qualcosa manca

Moto non resta mai senza niente da mostrare: la **sagoma del giro** (disegnata da Moto, colorata per
velocità) e il tasto **«Apri in Ortix Mappe»** ci sono sempre, la mappa si aggiunge quando può.

| Caso | Come Moto lo riconosce | Che cosa mostra |
|---|---|---|
| Ortix Mappe non installata | pacchetto assente | tracciato; «serve l'app Ortix Mappe, con la regione scaricata» |
| Ortix Mappe vecchia (fino alla 0.1.2) | authority assente | tracciato; «aggiornala alla 0.1.3 o successiva» |
| Firma o pacchetto non attesi | controllo dell'impronta | tracciato; nessun uso del ponte |
| Moto non in elenco | `SecurityException` | tracciato; «aggiorna tutte e due le app» |
| Contratto più nuovo (`versione` > 1) | colonna `versione` | tracciato; «Aggiorna Ortix Moto» |
| Ortix Mappe non risponde (dalla 0.2.1) | `query` restituisce null anche al secondo tentativo | tracciato, tasto; «il telefono la tiene ferma: aprila una volta» |
| Nessuna regione scaricata, o solo `mondo` (dalla 0.2.1) | `/regioni` | tracciato, tasto; come scaricare la regione intera |
| Regioni che non toccano il giro | `/regioni` | tracciato, tasto; i nomi delle regioni che ci sono e come scaricare quella del giro |
| La mappa non finisce di caricarsi (dalla 0.2.1) | `onDidFailLoadingMap` | tracciato, tasto; «la mappa non si è caricata» |
| Archivio rovinato o errore di lettura | eccezione | tracciato, tasto; «la mappa non si legge» |

## Cambi futuri

Aggiunte (colonne, file, regioni di altro tipo) non cambiano `versione`: chi legge ignora ciò che non conosce.
Dalla 0.2.1 il «tracciato» è il giro su sfondo neutro con la scala e il nord, il tasto è «Apri Ortix Mappe sul giro»
(manda il GPX, così Mappe inquadra la zona da scaricare) e sotto c'è sempre la riga di diagnosi
(«Mappe: trovata, versione …, ponte …, mappe disponibili: N (nomi), per questo giro: N, motivo: …»).
La regione `mondo` da sola non conta come mappa del giro: a quello zoom è un riquadro vuoto. Tornando su Moto
da un'altra app la richiesta al ponte viene rifatta.

**Che cosa vede il ponte.** Solo le regioni intere (`basemap/*.pmtiles`). Le «aree salvate» di Ortix Mappe e ciò che
si è guardato con la rete stanno nell'archivio interno di MapLibre (`mbgl-offline.db`) e il ponte non le espone;
i «Numeri civici» sono un altro archivio. Provato il 30/12/2026 con Ortix Mappe 0.1.3 pubblicata.

Un cambio che rompe chi legge alza `versione`; Moto che non la conosce torna alla sagoma.

## Prove

- Ortix Moto si prova con un **ponte finto**: un'app di prova con pacchetto `it.ortix.mappe` e la stessa authority,
  che serve un archivio PMTiles inventato nella zona finta. Poiché la firma non è quella vera, il ponte finto
  è accettato solo dalla compilazione di prova (`debug`) di Moto; l'APK di rilascio deve rifiutarlo (prova negativa).
- Provato con Ortix Mappe 0.1.3 pubblicata e un archivio vero piccolo messo a mano nella sua cartella (emulatore): non con una regione italiana scaricata dall'app, che pesa centinaia di megabyte.

## Note per chi scrive il ponte in Ortix Mappe

- Gli archivi stanno in `basemap/*.pmtiles` sotto `StorageLocation.root` (anche su scheda SD), i caratteri in `glyphs/<pila>/<intervallo>.pbf`,
  i simboli in `assets/sprites`. Lo stile giusto è quello che esce da `OfflineStyleJson.fromFiles` (sorgente unica `openmaptiles`, nomi Noto).
- Rettangolo e zoom di ogni archivio si leggono dall'intestazione PMTiles (`PmtilesReader`).
- Il ponte non deve avviare scaricamenti né toccare la rete.
