# Formato dei dati di Ortix Moto

Versione del formato: **1**. Vale per ogni programma che legge o scrive la cartella, anche su Linux.

## Cartella

```
Moto/
  .stfolder/                         segnale di Syncthing: non si tocca
  sessioni/
    20261229T101500.123Z.json        una sessione
    20261229T101500.123Z.eliminata   segnala che quella sessione è stata eliminata
```

- Il nome è l'istante di inizio in UTC, con i millisecondi. È anche l'identità della sessione.
- Un file di sessione non si modifica più dopo la scrittura. Così due dispositivi non possono cambiarlo in modo
  diverso, e le copie `*.sync-conflict-*` di Syncthing sono per forza uguali all'originale: si ignorano.
- La scrittura avviene in un file temporaneo `.syncthing.<nome>.tmp` (Syncthing non lo invia) e poi con una rinomina.
- Tutto il resto nella cartella viene lasciato com'è.

## File di sessione

JSON UTF-8. I campioni stanno uno per riga, così il file si legge anche a occhio e con `grep`.

```json
{
"formato": "ortix-moto-sessione",
"versione": 1,
"id": "20261229T101500.123Z",
"inizio_ms": 1798539300123,
"fine_ms": 1798542900123,
"durata_ms": 3400000,
"distanza_km": 42.5,
"velocita_max_kmh": 97.0,
"velocita_media_kmh": 51.2,
"piega_max_destra_gradi": 38.0,
"piega_max_sinistra_gradi": 41.0,
"accelerazione_max_g": 0.62,
"frenata_max_g": 0.91,
"scritto_da": "Ortix Moto 0.2.0",
"colonne": ["t_ms", "lat", "lon", "velocita_kmh", "piega_gradi", "accel_g"],
"campioni": [
[0,45.1,9.2,12.5,null,null],
[200,45.10001,9.20002,13.1,2.5,0.04]
]
}
```

| Campo | Significato |
|---|---|
| `inizio_ms`, `fine_ms` | Millisecondi dal 1970, UTC |
| `durata_ms` | Tempo in registrazione, senza le pause |
| `piega_*` | Gradi; nei campioni positivo è destra, negativo sinistra |
| `accel_g` | Positivo accelerazione, negativo frenata |
| `t_ms` | Millisecondi dall'inizio della sessione |
| `lat`, `lon` | Gradi WGS84; `null` se in quel momento non c'era una posizione valida |
| `piega_gradi`, `accel_g` | `null` sotto i 10 km/h: lì non si registrano |

## Regole per chi legge

1. `formato` diverso o `versione` maggiore di quella conosciuta: il file non si legge, non si modifica e non si
   elimina. Si segnala e si va avanti con gli altri.
2. Campi sconosciuti si ignorano. Le colonne si leggono per nome, da `colonne`: possono aumentare.
3. Un file che non si riesce a leggere (rovinato, a metà) si lascia dov'è e si segnala.
4. File più grandi di 32 MB non si leggono e non si scrivono.

## Eliminazioni

Chi elimina una sessione toglie il file `.json` e scrive accanto il file `.eliminata` (contenuto: `{"versione": 1,
"eliminata_ms": …}`). Gli altri dispositivi, quando lo ricevono, tolgono la sessione dal proprio elenco.

Un file `.json` che manca **senza** il suo `.eliminata` non è un'eliminazione: chi ha la sessione la riscrive.
Così una cartella vuota, nuova o non ancora arrivata non cancella niente. I file `.eliminata` restano per sempre:
sono pochi byte.

## Unione

All'apertura dell'app, al ritorno in primo piano e dopo ogni salvataggio:

1. per ogni `.eliminata`: via la sessione dal telefono e l'eventuale `.json`;
2. per ogni `.json` che il telefono non ha: si aggiunge all'elenco;
3. per ogni sessione del telefono senza `.json` e senza `.eliminata`: si scrive il file.

Il telefono tiene anche una copia propria (database dell'app), quindi l'app funziona senza cartella.

## Che cosa non c'è nella cartella

Impostazioni, sensore scelto, tara: riguardano il singolo telefono. Nessun nome di dispositivo o di persona.
