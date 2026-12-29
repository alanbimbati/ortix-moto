# Ortix Moto: intento e criteri di accettazione

Scritto il 29 dicembre 2026, prima del codice. Base: VelociTrack 0.1.0.

## Intento

VelociTrack («Inclinometro Moto PRO») diventa **Ortix Moto**: inclinometro e registratore di giri in moto che
usa solo app Ortix. I dati sono di chi guida, stanno sul telefono in file leggibili e si copiano sugli altri
dispositivi con Syncthing, tramite Ortix. Niente Google Play Services, niente acquisti, niente account, niente
server. Le mappe sono quelle di Ortix Mappe, anche senza rete.

Chi ha la 0.1.0 aggiorna sopra e ritrova le sue sessioni.

## Che cosa cambia

1. **Nome e aspetto.** «Ortix Moto», icona con il germoglio Ortix, colori di `stile-ortix/colori.json`.
   I colori con un significato restano: scala verde-rosso della piega, blu della velocità, rosso della frenata.
2. **Tutto libero.** Sessioni illimitate, esportazione GPX e CSV, analisi delle curve e traccia colorata per
   velocità senza limiti. Spariscono Play Billing, posizione di Google, account, client HTTP e la cartella `server/`.
3. **Dati in una cartella.** Un file per sessione nella cartella che Ortix assegna all'app (proposta: `Ortix/Moto`),
   chiesta con il client `CentroOrtix`. Senza Ortix si sceglie una cartella a mano e l'app riconosce `.stfolder`.
   Formato in [formato-dati.md](formato-dati.md), con numero di versione, pensato anche per un'app su Linux.
4. **Mappe.** Via A scelta da Alan ([mappe-scelta.md](mappe-scelta.md)): MapLibre dentro Moto, mappe lette da Ortix Mappe
   attraverso il ponte ([ponte-mappe.md](ponte-mappe.md)). Senza ponte: sagoma del giro e «Apri in Ortix Mappe».
5. **Impostazioni semplici.** In vista: cartella dei dati, sensore, tema. Il resto sotto «Avanzate».
6. **Un widget** con l'ultimo giro e il tasto per aprire il cruscotto.

## Criteri di accettazione

Ogni criterio dice come si prova. «Emulatore» vuol dire AVD AOSP senza Google, dati e percorsi finti.

| N | Criterio | Prova |
|---|---|---|
| 1 | Stesso pacchetto `com.velocitrack.app` e stessa firma della 0.1.0 | `apksigner verify --print-certs` sui due APK |
| 2 | L'APK 0.2.0 si installa sopra la 0.1.0 e le sessioni finte ci sono tutte, con campioni e statistiche | emulatore |
| 3 | Installazione pulita: si apre, registra, salva | emulatore |
| 4 | Si registra una sessione con un percorso GPS simulato, senza Google Play Services nel sistema | emulatore AOSP |
| 5 | Nessun limite a 5 sessioni; GPX e CSV si esportano; nessuna voce «PRO» | emulatore, test |
| 6 | Nell'APK non ci sono classi `com.google.android.gms`, `com.android.billingclient`, `io.ktor`, né il permesso `BILLING` | script sull'APK |
| 7 | Ogni sessione salvata diventa un file nella cartella; un file arrivato da un altro dispositivo compare nell'elenco; un'eliminazione si propaga e non torna indietro | test automatici, emulatore |
| 8 | Un file di una versione più nuova o rovinato non viene toccato e non blocca gli altri | test automatici |
| 9 | Senza Ortix l'app funziona come prima; con una cartella scelta a mano dice se c'è `.stfolder` | emulatore |
| 10 | «Sincronizzato» compare solo se lo dice Ortix (`stato.aggiornata`), mai indicato dal solo colore | lettura del codice, emulatore se c'è Ortix |
| 11 | La mappa del giro si vede senza rete (modo aereo) leggendo dal ponte; se il ponte manca, è vecchio, rifiuta o non ha regioni resta la sagoma con l'avviso giusto; l'APK di rilascio rifiuta un ponte con firma diversa | emulatore, ponte finto |
| 12 | Impostazioni: tre voci in vista, il resto in «Avanzate»; le scelte fatte nella 0.1.0 (tema, sensore, tara) restano | emulatore |
| 13 | Il widget si aggiunge, mostra l'ultimo giro e apre l'app | emulatore |
| 14 | Nome «Ortix Moto», icona con germoglio anche a tema, colori Ortix in chiaro e scuro | schermate |
| 15 | Niente chiavi, percorsi della home, nome utente del PC o posizioni vere in APK, sorgenti, prove e schermate | `strumenti/controlla-pubblico.sh` |
| 16 | Test unitari tutti verdi: regole di registrazione, formato dei file, unione, eliminazioni | `./gradlew :app:testDebugUnitTest` |

## Fuori da questo lavoro

Pubblicazione (GitHub, Zapstore, canale, `app.json`), modifiche a Ortix e a Ortix Mappe, app per Linux,
navigazione con indicazioni, prove su un telefono vero e con il sensore Witmotion vero.
