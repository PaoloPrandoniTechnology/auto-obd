# Ricevere i dati a casa (facoltativo)

Auto OBD funziona da sola: viaggi, rifornimenti, allarmi e guasti restano sul telefono. Se hai un server in casa può mandargli tutto, per
esempio per fare grafici con Grafana o mostrare l'auto in Home Assistant. Il server **non è compreso** in questa repository: qui c'è quello che
deve saper fare, così puoi scriverne uno tuo.

In breve: un piccolo programma web, raggiungibile in **HTTPS**, che controlla un token e passa le righe a **InfluxDB**.

## Collegarlo all'app

Impostazioni → Invio a casa: scrivi l'indirizzo (per esempio `https://auto.esempio.it`) e il token, poi **Salva e prova**. Il token è una parola
lunga e casuale che inventi tu e metti uguale sul server. Non riusare una password.

Chi compila l'app può metterli dentro in partenza:

- indirizzo: in `local.properties`, la riga `casa.url=https\://auto.esempio.it`;
- token: nel file `../chiavi/auto-obd-token.txt`, accanto alla cartella del progetto.

> **Attenzione:** così il token finisce **dentro l'APK**. Quell'APK non va dato a nessuno. Nessuno dei due file va su git.

## Le chiamate

Tutte portano l'intestazione `Authorization: Bearer <token>`. Serve solo la prima: le altre accendono le funzioni in più.

| Chiamata | Cosa manda l'app | Cosa si aspetta |
|---|---|---|
| `POST /scrivi` | righe InfluxDB *line protocol* compresse con gzip, tempi in **millisecondi** | `204`. Con `401` riprova più tardi; con `400`, `413` o `422` mette il file da parte; con ogni altra risposta lo tiene e riprova |
| `POST /foto-rifornimento` | la foto JPEG del display del distributore | `200` con `{"litri", "euro", "prezzo", "dubbi"}`, letti dalla foto come preferisci |
| `POST /fattura` | il PDF di una fattura UnipolMove | `200` come `/pedaggi`, più `"registrata": "<numero>"`; `422` con la spiegazione se non è leggibile |
| `GET /pedaggi` | niente | `200` con fatture, prezzi della benzina e distributori ([sotto](#la-risposta-di-pedaggi)) |
| `POST /comando` | `{"nome": "cancello"}`, chiesto dalla radio | `204` se il comando è partito |
| `POST /orologio` | la domanda dell'[orologio](https://github.com/PaoloPrandoniTechnology/orologio-t-watch) | `200` con lo stato della casa; il formato è spiegato in quella repository |

## Le righe scritte

Ogni riga porta l'etichetta `auto`, quelle di un viaggio anche `viaggio`.

| Nome | Contenuto |
|---|---|
| `obd` | i valori del motore, circa una volta al secondo |
| `gps` | posizione, quota, velocità |
| `viaggio` | riepilogo: km, durata, guida, soste, litri, consumo medio |
| `sosta`, `riposo`, `avviamento` | soste, tensione a motore spento, tensione minima all'avviamento |
| `dtc` | guasti delle centraline, col loro stato |
| `rifornimento` | litri, euro, prezzo, km |
| `casello`, `pedaggio_stimato` | caselli riconosciuti e loro costo |
| `auto_dati` | contachilometri e scadenze scritti nell'app |
| `log`, `app` | diario dell'app, batteria del telefono, file in coda |

> **Dentro ci sono i percorsi dei tuoi viaggi.** Tieni il server chiuso a chi non deve vederli.

## La risposta di pedaggi

```json
{
  "fatture": [
    {"numero": "123456", "data": "2026-08-01", "dal": "2026-06-28", "al": "2026-07-27", "totale": 7.40, "altro": 1.50,
     "golf": [{"ms": 1783000000000, "entrata": "DIREZIONE NORD", "uscita": "NOCERA BARRIERA", "servizio": "PED", "euro": 3.90}]}
  ],
  "prezzi": [[1782900000000, 1.689]],
  "distributori": {}
}
```

- `golf`: i passaggi dell'auto dell'app; `altro`: canone meno sconti. Quello che avanza dal `totale` è mostrato come «Altra auto»;
- `prezzi`: euro al litro da una certa ora in poi, serve per il costo dei viaggi;
- `distributori`: facoltativo, i campi letti sono in `leggiDistributori` dentro `Pedaggi.kt`.

## Consigli di sicurezza

- Solo HTTPS, token lungo, confronto a tempo costante, un limite alla grandezza di quello che arriva.
- `/comando` deve accettare **un elenco chiuso di nomi**: mai passare a Home Assistant quello che arriva così com'è.
- Un secondo comando del cancello entro pochi secondi va scartato: su molti cancelli lo ferma a metà.
