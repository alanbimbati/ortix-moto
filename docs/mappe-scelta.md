# Mappe: tre vie a confronto

Studio del 29 dicembre 2026 su Ortix Mappe (`99934092c`), letto e non eseguito.

## Che cosa fa oggi Ortix Mappe

- Le mappe offline sono file PMTiles per macro-regione (da 163 a 466 MB l'una) nella memoria privata dell'app:
  nessun'altra app può leggerli e non c'è un provider che li offra.
- Per disegnarle servono anche i caratteri (62 MB da scaricare, circa 200 MB sul telefono) e uno stile che in
  parte è nel file `liberty-roboto.json` e in parte è dipinto dal codice.
- Accetta da altre app un file **GPX** (`VIEW` o `SEND`, `application/gpx+xml`) e un punto **`geo:`** con etichetta.
  Il GPX viene disegnato sulla mappa, ma insieme si apre la scelta del percorso in bici: non è un semplice visore.

## Le tre vie

| | A. Provider delle mappe offline | B. Aprire traccia e posizione in Ortix Mappe | C. MapLibre dentro Ortix Moto |
|---|---|---|---|
| Mappa dentro Ortix Moto | sì | no: sagoma del giro senza sfondo, mappa vera in Ortix Mappe | sì |
| Senza rete | sì, con le regioni di Ortix Mappe | sì, con le regioni di Ortix Mappe | solo riscaricando regioni e caratteri anche in Moto |
| Scaricamenti in più | nessuno | nessuno | da 225 a 530 MB per regione, una seconda volta |
| Modifiche a Ortix Mappe | sì: provider nuovo, protetto per firma | nessuna per partire | nessuna |
| Peso dell'APK | circa 16 MB per architettura | circa 3 MB | circa 16 MB per architettura |
| Permesso Internet in Moto | sì (mappa in linea) | **no** | sì |
| Lavoro e manutenzione | alto: MapLibre non legge PMTiles da un'altra app, serve un ponte da scrivere e tenere allineato a due app | basso: un file GPX e due intent | medio-alto: MapLibre, stile e caratteri da tenere uguali a mano |
| Rischi | due app da pubblicare insieme; stile mai identico | il GPX oggi apre anche la scelta del percorso in bici | due copie delle mappe; lo stile si allontana col tempo |

## Proposta: B

Ortix Moto non contiene mappe. Nel dettaglio del giro disegna la traccia da sola (anche colorata per velocità),
e con un tocco la apre in Ortix Mappe, che la mostra sulle sue mappe, offline comprese. Dal cruscotto un tasto
apre in Ortix Mappe la posizione attuale. Se Ortix Mappe non è installata, l'app lo dice e propone di condividere
il GPX con un'altra app.

Perché: sono davvero «le stesse mappe» senza scaricarle due volte sulla SIM, l'app resta piccola, senza Internet
e senza una seconda copia di MapLibre da aggiornare ogni venerdì.

Che cosa si perde: la mappa in piccolo nel cruscotto mentre si guida e la mappa sotto la traccia dentro Moto.

Miglioria possibile dopo, in Ortix Mappe (non in questo lavoro): riconoscere i GPX di Ortix Moto e mostrarli come
semplice traccia, senza la scelta del percorso in bici. Con quella, la via A non serve più.

## Scelta di Alan (29 dicembre 2026): A

Alan ha scelto la via A, «dentro Moto, mappa condivisa»: MapLibre dentro Ortix Moto, che legge le mappe già
scaricate da Ortix Mappe attraverso un ponte in sola lettura, senza secondo scaricamento.
Il contratto è in [ponte-mappe.md](ponte-mappe.md); il ponte arriva con Ortix Mappe 0.1.3.

Della via B restano la sagoma del giro (quando la mappa manca) e il tasto «Apri in Ortix Mappe».
Costo accettato: l'APK cresce per il codice nativo di MapLibre e c'è una libreria in più da tenere aggiornata.
Il permesso di rete continua a non esserci: MapLibre riceve le tessere dall'interno dell'app.
