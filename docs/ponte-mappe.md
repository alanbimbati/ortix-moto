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

## Come Moto sceglie le tessere

Per ogni tessera chiesta da MapLibre, Moto guarda le regioni non `mondo` il cui rettangolo la tocca,
dalla più piccola alla più grande, e prende la prima che la contiene; poi l'archivio `mondo`. Nessuna = tessera vuota.
Così un giro a cavallo di due regioni scaricate si vede intero. Lo zoom massimo della sorgente è il più alto fra le regioni usate.

## Quando qualcosa manca

Moto non resta mai senza niente da mostrare: la **sagoma del giro** (disegnata da Moto, colorata per
velocità) e il tasto **«Apri in Ortix Mappe»** ci sono sempre, la mappa si aggiunge quando può.

| Caso | Come Moto lo riconosce | Che cosa mostra |
|---|---|---|
| Ortix Mappe non installata | pacchetto assente | sagoma; «Installa Ortix Mappe per vedere la mappa» (il tasto «Apri in Ortix Mappe» è spento) |
| Ortix Mappe vecchia (fino alla 0.1.2) | authority assente | sagoma, tasto; «Aggiorna Ortix Mappe (serve la 0.1.3)» |
| Firma o pacchetto non attesi | controllo dell'impronta | sagoma; nessun uso del ponte |
| Moto non in elenco | `SecurityException` | sagoma, tasto; «Aggiorna Ortix Mappe» |
| Contratto più nuovo (`versione` > 1) | colonna `versione` | sagoma, tasto; «Aggiorna Ortix Moto» |
| Nessuna regione, o nessuna che tocca il giro | `/regioni` | sagoma, tasto; «Scarica la mappa di questa zona in Ortix Mappe» |
| Solo `mondo` sul giro | `/regioni` | mappa a bassa definizione, con lo stesso avviso |
| Caratteri non scaricati | `caratteri` = 0 | mappa senza scritte |
| Archivio rovinato o errore di lettura | eccezione | sagoma, tasto; «La mappa non si legge» |

## Cambi futuri

Aggiunte (colonne, file, regioni di altro tipo) non cambiano `versione`: chi legge ignora ciò che non conosce.
Un cambio che rompe chi legge alza `versione`; Moto che non la conosce torna alla sagoma.

## Prove

- Ortix Moto si prova con un **ponte finto**: un'app di prova con pacchetto `it.ortix.mappe` e la stessa authority,
  che serve un archivio PMTiles inventato nella zona finta. Poiché la firma non è quella vera, il ponte finto
  è accettato solo dalla compilazione di prova (`debug`) di Moto; l'APK di rilascio deve rifiutarlo (prova negativa).
- La prova con Ortix Mappe 0.1.3 vera e una regione scaricata va fatta quando il ponte esiste.

## Note per chi scrive il ponte in Ortix Mappe

- Gli archivi stanno in `basemap/*.pmtiles` sotto `StorageLocation.root` (anche su scheda SD), i caratteri in `glyphs/<pila>/<intervallo>.pbf`,
  i simboli in `assets/sprites`. Lo stile giusto è quello che esce da `OfflineStyleJson.fromFiles` (sorgente unica `openmaptiles`, nomi Noto).
- Rettangolo e zoom di ogni archivio si leggono dall'intestazione PMTiles (`PmtilesReader`).
- Il ponte non deve avviare scaricamenti né toccare la rete.
