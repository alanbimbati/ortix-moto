# Prove di Ortix Moto 0.2.0

Fatte il 29 dicembre 2026 in un emulatore AOSP senza servizi Google (Android 15, x86_64), con dati finti:
sessioni inventate e percorsi GPS simulati nella zona finta (lat 45.00–45.20, lon 9.00–9.40).
Script: `emulatore.sh`, `dati-finti.sh`, `tocca.sh`. Schermate in `schermate/`.

## Passate

| Prova | Come | Esito |
|---|---|---|
| Prove automatiche | `./gradlew :app:testDebugUnitTest` | 52 prove, 0 fallite (formato dei file, unione con la cartella, lettore PMTiles, regole di registrazione, sensore, esportazione) |
| Aggiornamento dalla 0.1.0 | 0.1.0 installata, 3 sessioni finte (360 campioni) nell'archivio, poi `adb install -r` della 0.2.0 | si installa sopra (stessa firma), 3 sessioni e 360 campioni ancora lì, elenco e dettaglio si aprono (01–04) |
| Installazione pulita | disinstalla, installa, avvia | parte, nessun arresto (07) |
| Registrazione | «Solo GPS», Avvia, percorso simulato di 90 s, Salva | 5,75 km, 497 campioni, velocità massima 90 km/h; in Solo GPS piega e accelerazione restano vuote (08) |
| Eliminazione | cestino, conferma | sessione tolta; nella cartella compare il segnale `.eliminata` |
| Esportazione | Esporta GPX, Esporta CSV | file corretti (504 righe GPX, 498 CSV), si apre la scelta dell'app (09) |
| Impostazioni | schermata | in vista cartella, sensore, tema; il resto sotto «Avanzate» (10) |
| Cartella scelta a mano | cartella con `.stfolder` scelta dal selettore di Android | riconosciuta come cartella di Syncthing; scritta `sessioni/<id>.json` (11) |
| Arrivo da un altro dispositivo | file di sessione copiato a mano nella cartella, più un file rotto e un `sync-conflict` | 1 arrivata; file rotto lasciato dov'è; conflitto ignorato (12) |
| Eliminazione da un altro dispositivo | file `.eliminata` copiato a mano | la sessione sparisce anche qui |
| Cartella su installazione nuova | app reinstallata, stessa cartella | la sessione torna dalla cartella |
| Widget «Ultimo giro» | aggiunto alla schermata iniziale | mostra ultimo giro e totali (13) |
| Mappa senza rete | modo aereo, compilazione di prova + ponte finto (`ponte-finto`) | la mappa si disegna sotto il giro, anche colorato per velocità; nessuna richiesta esce dall'app (14, 15) |
| Ponte che manca o non va | Ortix Mappe assente; ponte finto nei modi `vuoto`, `lontano`, `nuovo`, `rifiuta`, `rovinato` | sempre la sagoma del giro con l'avviso giusto, nessun arresto (05) |
| Ponte con firma sbagliata | APK di rilascio + ponte finto | rifiutato: «non è la Ortix Mappe attesa» (06) |
| «Apri in Ortix Mappe» | tasto, con il ponte finto che riceve | arriva un GPX (`application/gpx+xml`) |
| APK pubblico | `strumenti/controlla-pubblico.sh` su APK e sorgenti | nessun servizio Google, nessun acquisto, nessun permesso di rete, firma attesa, niente percorsi o nomi di questo computer |

## Non provate

- Un telefono vero, e il sensore Witmotion vero: in questa versione il codice del sensore non è cambiato, ma non è stato riprovato.
- Ortix Mappe 0.1.3 vera con una regione scaricata: la mappa è provata solo con il ponte finto (niente scritte né simboli veri).
- L'app Ortix vera (cartella `Ortix/Moto` data da Ortix, stato «Sincronizzato»): provata solo la cartella scelta a mano.
- Syncthing vero fra due dispositivi: l'arrivo e l'eliminazione sono simulati copiando i file.
- Telefoni ARM: l'emulatore è x86_64; le librerie ARM a 64 e 32 bit sono nell'APK ma non sono state eseguite.
- Giri lunghi (ore), tema chiaro e schermo in orizzontale: non guardati in questa tornata.
- Lo zip dei sorgenti non è stato ricompilato per prova.
