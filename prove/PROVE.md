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

## Tornata della 0.2.1 (30 dicembre 2026): la mappa che non si vedeva

Emulatore mio, Android 15 con l'immagine che esegue anche le app arm64, APK **pubblicati esatti**: Ortix Moto 0.2.0
e poi 0.2.1 (installate con `--abi arm64-v8a`, quindi con le librerie ARM a 64 bit), Ortix Mappe 0.1.3 e 0.1.2.
Giri finti seminati nell'archivio. Dentro Ortix Mappe gli archivi di mappa sono stati messi a mano nella sua
cartella `files/basemap/` (adb root): quello inventato delle prove, e due archivi veri e pubblici dello stesso
formato delle regioni (uno di 0,4 MB e la mappa del mondo di 11 MB), con un giro inventato sopra. Nessuna regione
italiana è stata scaricata (centinaia di megabyte).

| Prova | Come | Esito |
|---|---|---|
| Causa: firme diverse e visibilità | 0.2.0 + Mappe 0.1.3 appena installate, Mappe mai aperta | il ponte risponde: nessun blocco |
| Causa: che cosa scarica Mappe | in Mappe «Scarica l'area che stai visualizzando» senza la regione (1 MB) | finisce in `mbgl-offline.db`; `basemap/` non nasce; il ponte dà 0 regioni |
| Causa: difetto della 0.2.0 | in Mappe solo la mappa del mondo | **riprodotto**: riquadro chiaro vuoto e giro ridotto a un puntino |
| 0.2.1 sopra la 0.2.0 | `adb install -r` | 4 sessioni e 480 campioni conservati |
| 0.2.1 sopra la 0.1.0 | 0.1.0, 3 sessioni finte, poi `install -r` | 3 sessioni e 360 campioni conservati, il giro si apre |
| Solo mappa del mondo | come sopra, con la 0.2.1 | tracciato su sfondo neutro con scala, frase e diagnosi «c'è solo la mappa del mondo» |
| Regione che non copre il giro | archivio vero altrove, giro nella zona finta | tracciato, «Le mappe scaricate (…) non coprono questo giro», diagnosi con i nomi (16) |
| Nessuna mappa in Mappe | `basemap/` assente | tracciato, come scaricare la regione, diagnosi «mappe disponibili: 0» |
| Mappa vera | archivio vero di regione, giro inventato sopra | mappa disegnata sotto il giro, giro a tutto riquadro; diagnosi «mappa letta, senza scritte» (schermata non messa qui: mostra una mappa vera) |
| Mappe fermata | `am force-stop` di Mappe, poi si apre il giro | il ponte risponde lo stesso |
| Ritorno da un'altra app | giro aperto senza mappa, archivio aggiunto mentre Moto è in secondo piano, ritorno | la mappa compare senza uscire dal giro |
| Tasto «Apri Ortix Mappe sul giro» | tocco | Mappe si apre con la scheda del giro e lo inquadra |
| Mappe vecchia | Ortix Mappe 0.1.2 | tracciato, «aggiornala alla 0.1.3», diagnosi «ponte assente» |
| Mappe non installata | disinstallata | tracciato, «serve l'app Ortix Mappe», diagnosi «non trovata» (17) |
| Prove automatiche | `./gradlew :app:testDebugUnitTest` | 59 prove, 0 fallite (aggiunte riga di diagnosi e scala) |

Non provato in questa tornata: Mappe che non risponde perché il telefono la tiene ferma (la frase c'è, il caso non
si riesce a provocare in emulatore); mappa che non finisce di caricarsi; una regione italiana vera scaricata da
Mappe, con scritte; il ponte finto con la 0.2.1; registrazione, cartella e widget, che non sono cambiati.

### Telefono vero con Android 7.1.2 (arm64, senza Google), utente di prova, 30 dicembre 2026

APK firmato 0.2.1 con minSdk 25. Solo dati finti; alla fine app e file tolti.

| Prova | Esito |
|---|---|
| Installazione e avvio | si installa e parte, icona PNG presente, nessun arresto nel registro |
| Cartella scelta a mano con `.stfolder` e un file di sessione finto | «di Syncthing», «1 arrivate»: il giro compare nell'elenco |
| Dettaglio del giro | dati, tracciato su sfondo neutro con scala «1 km», frase e diagnosi «Mappe: non trovata»; grafici |
| Avvio di una registrazione «Solo GPS» | parte, servizio in primo piano attivo, «In attesa del GPS» (al chiuso); scartata |

Non provato su quel telefono: la mappa (Ortix Mappe chiede Android 8), un giro vero con il GPS, il sensore, il widget.
La ROM ha mostrato una sua richiesta di permesso «SafeMessage», lasciata scadere senza accettare.

## Tornata della 0.2.2 (30 dicembre 2026): la mappa dove la si cerca

Fatta sul telefono principale (Android 16, arm64), con Ortix Mappe 0.1.3 e la sua regione italiana vera già
scaricata, Ortix 0.9.0. Nessuna schermata conservata: mostrerebbero posti veri. I riquadri sono stati controllati
leggendo i testi a schermo e contando le forme e i colori in memoria. I giri di prova sono stati eliminati dall'app.

### Che cosa si è visto con la 0.2.1 (la causa)

| Controllo | Esito |
|---|---|
| Elenco delle sessioni | «Nessuna sessione salvata ancora»: nessun punto dell'app in cui vedere una mappa |
| Schermata di registrazione | riquadro del percorso senza mappa («GPS pronto. Qui compare il percorso del giro.») |
| Giro di prova di un minuto e mezzo, scheda «Percorso» | «Mappa di Ortix Mappe, letta dal telefono senza rete.», diagnosi «versione 0.1.3, ponte 1, mappe disponibili: 2 (…, Mondo), per questo giro: 1, motivo: mappa letta»; nel riquadro le forme della mappa; nessun errore del motore della mappa |

È la prima prova con una regione vera scaricata da Ortix Mappe, con le scritte: il ponte funziona.

### 0.2.2

| Prova | Esito |
|---|---|
| Aggiornamento sopra la 0.2.1 (stessa firma, codice 4) | riuscito, permessi tenuti |
| Schermata di registrazione al chiuso, prima della posizione | «In attesa del GPS…» |
| Arrivata la posizione, prima di «Avvia» | mappa nel riquadro: strade, scritte, segno della posizione al centro, attribuzione in alto |
| 40 secondi di registrazione | la mappa resta, nessun errore né arresto nel registro; «Salva» torna a «Pronta» con la mappa |
| Prove automatiche | 62 prove, 0 fallite (aggiunti i titoli comuni di Ortix) |
| Elenco vuoto delle sessioni | la frase dice che la mappa si vede mentre si registra e poi nella scheda «Percorso» |
| Impostazioni, «Sincronizzazione» con Ortix 0.9.0 senza cartella assegnata | «Nessuna cartella», la frase, tasto «Usa la cartella di Ortix» (non toccato: cambierebbe la cartella su un telefono con dati veri) |

Non provato: un giro vero in movimento (percorso che cresce sulla mappa, uscita dalla regione), l'orientamento
orizzontale, i casi senza mappa nella schermata di registrazione (stesso codice del dettaglio, provato nella 0.2.1),
gli altri stati di sincronizzazione (cartella assegnata, dispositivi, «Ortix non risponde»), il sensore, Android 7.1
con questa versione.

## Tornata della 0.3.0 (30 dicembre 2026): parcheggio, autovelox, segnalazioni

### Emulatore Android 15 senza Google, compilazione di prova con il ponte finto, posizioni inventate

| Prova | Esito |
|---|---|
| Prove automatiche | 94 prove, 0 fallite (32 nuove: regole dell'avviso, formati, unione fra due telefoni finti) |
| «Salva parcheggio» dalla schermata principale | attende il GPS, poi salva; file `parcheggio.json` con posizione, ora, precisione |
| «Dov'è la moto» dopo essersi spostati di 370 m | «370 m verso sud-ovest», freccia girata, mappa che inquadra moto e posizione |
| Nota | salvata nel file; il tasto della schermata principale diventa «Dov'è la moto · parcheggiata oggi alle …» |
| «Apri in Ortix Mappe» | il ponte finto riceve l'indirizzo `geo:` |
| Autovelox dal ponte | «2 autovelox fissi, dai dati OpenStreetMap di Ortix Mappe.»; cerchio giallo sulla mappa del giro |
| Guida finta a 60 km/h verso l'autovelox (`prove/guida-finta.py`) | fascia «⚠ Autovelox fra 480 m», poi 230, 200 |
| Ponte senza `/strada` (modo `senzastrada`) | «Questa Ortix Mappe non passa ancora gli autovelox a Ortix Moto: serve una versione più nuova.» |
| «Segnala controllo» in registrazione | «Posto di controllo segnalato qui. Vale 2 ore.» con «Annulla»; file nella cartella `segnalazioni`; cerchio azzurro |
| Schermata «Autovelox e segnalazioni» | testo onesto, segnalazione «vale fino alle …», «Togli» la toglie |
| Fine del giro | finestra «Giro salvato» con «Salva parcheggio qui» e «Non ora»; il parcheggio si salva |

Trovato e corretto durante la prova: la mappa del parcheggio non tornava a inquadrare dopo essersi spostati; l'emulatore
non dà la rotta, quindi ora la si ricava dal movimento; la propria segnalazione appena fatta faceva comparire la fascia.

Non visto: le lettere V, C, P sui cerchi (lo stile del ponte finto non ha caratteri), il suono e la vibrazione
(emulatore senza audio), la foto, il widget.

### Telefono di prova con Android 7.1.2, utente di prova, APK firmato

| Prova | Esito |
|---|---|
| Giro finto registrato con la 0.2.2, poi aggiornamento alla 0.3.0 (stessa firma, codice 5) | riuscito; il giro c'è ancora nell'elenco, permessi tenuti |
| Schermata principale | «Salva parcheggio», «Autovelox e segnalazioni» presenti |
| «Salva parcheggio» al chiuso | «In attesa del GPS…», il tasto non salva senza posizione |
| «Autovelox e segnalazioni» senza Ortix Mappe | «Ortix Mappe non è installata.», testo onesto sulle segnalazioni, scelte e distanze |
| «Prova l'avviso» | la vibrazione parte (vista nel registro del vibratore); suono non ascoltato |
| Proposta della cartella, con Ortix 0.9.0 aperto una volta | scheda «Tieni i dati in Ortix/Moto» nella schermata principale; «Usa la cartella di Ortix» apre Ortix |
| «Non ora» | la scheda sparisce e non torna |
| Arresti nel registro | nessuno dell'app |

Non fatto: in Ortix la cartella di Moto risulta «Da preparare» e l'unico tasto è «Prepara tutte (10)», che avrebbe
preparato le cartelle di tutte le altre app dell'utente di prova: non l'ho premuto. Quindi su un telefono vero non
si è visto l'arrivo di giri, parcheggio e segnalazioni nella cartella di Ortix né la scheda «Condividi»; l'unione è
coperta dalle prove automatiche con due telefoni finti. Finché Ortix non è mai stato aperto («Ortix non risponde»)
la scheda non compare: lo dice solo Impostazioni.

Il giro finto è stato eliminato dall'app. La 0.2.2 pubblicata non si è potuta rimettere (Android rifiuta il ritorno
a una versione più vecchia senza disinstallare): sul telefono di prova resta la 0.3.0.
