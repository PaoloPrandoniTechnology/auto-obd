# Auto OBD — il computer di bordo sul telefono

<p align="center">
  <img src="docs/schermate/plancia-guida-scuro.png" width="230" alt="Plancia con velocità e giri">
  <img src="docs/schermate/viaggio-scuro.png" width="230" alt="Un viaggio sulla mappa">
  <img src="docs/schermate/viaggi-chiaro.png" width="230" alt="Elenco dei viaggi, tema chiaro">
</p>

**Auto OBD** è un'app Android che legge i dati del motore da una piccola presa che tutte le auto recenti hanno sotto il volante (la presa
**OBD**). Sali in auto e parte da sola: registra il viaggio, mostra gli strumenti, avvisa se qualcosa non va e tiene il conto di consumi e spese.

È nata per una **Volkswagen Golf 7 1.4 TSI** a benzina. Non raccoglie dati per nessuno: tutto resta sul tuo telefono, a meno che tu non scelga
di mandarlo a un **tuo** server.

**Indice:** [Cosa fa](#cosa-fa) · [Cosa serve](#cosa-serve) · [Va bene per la mia auto?](#va-bene-per-la-mia-auto) · [Installarla](#installarla-passo-per-passo) ·
[Prima accensione](#prima-accensione) · [Uso di tutti i giorni](#uso-di-tutti-i-giorni) · [Schermate](#schermate) · [Problemi](#se-qualcosa-non-va) ·
[Sicurezza](#sicurezza) · [Privacy](#privacy) · [Parole difficili](#parole-difficili) · [Per chi programma](#per-chi-programma)

## Cosa fa

- **Plancia.** Lancette, numeri, barre e grafici dal vivo, da spostare e ridimensionare col dito. Venti stili, dal quadro della Golf al cronografo.
- **Viaggi.** Percorso sulla mappa colorato per velocità, km, durata, soste, consumo in **km al litro** e costo.
- **Rifornimenti.** Litri, spesa e il consumo vero «dal pieno al pieno».
- **Guasti.** Legge gli errori di tutte le centraline, airbag e ABS compresi, li spiega in parole semplici e può cancellarli.
- **Allarmi a voce.** Motore troppo caldo, batteria che non si carica, spia motore, giri alti a freddo, riserva.
- **HUD.** Velocità e limite riflessi sul parabrezza, con la prossima svolta di Google Maps.
- **Vista 3D.** La tua auto sulla strada vera, con palazzi, luce e meteo.
- **Pedaggi.** Riconosce i caselli dal GPS.
- **Scadenze.** Revisione, bollo, assicurazione, tagliando.
- **Autoradio Android.** Con l'app [**Golf**](https://github.com/PaoloPrandoniTechnology/golf-autoradio) la radio mostra le app del telefono al posto di Android Auto.
- **Orologio.** Porta notifiche e chiamate su un [orologio T-Watch](https://github.com/PaoloPrandoniTechnology/orologio-t-watch).

<p align="center">
  <img src="docs/schermate/hud.png" width="420" alt="HUD da riflettere sul parabrezza">
  <img src="docs/schermate/vista3d.png" width="420" alt="Vista 3D su una strada di Roma">
</p>

## Cosa serve

| Cosa | A cosa serve | Obbligatorio? |
|---|---|---|
| Telefono con **Android 13** o più nuovo | ci gira l'app | sì |
| **Dongle OBD** Bluetooth di tipo **ELM327** (provato un Vgate vLink) | legge l'auto; si infila nella presa OBD | sì, per i dati del motore. Senza, l'app registra il viaggio col solo GPS |
| Autoradio o vivavoce **Bluetooth** | l'app capisce che sei salito in auto e parte da sola | no: c'è il tasto **Avvia** |
| Un **computer** con Android Studio | prepara l'app da installare | sì, una volta |
| Un **server** in casa | archivio, grafici, Home Assistant | no: [come farlo](docs/server.md) |

I dongle molto economici sono spesso copie che rispondono male: se i valori mancano o si fermano, il primo sospettato è lui.

## Va bene per la mia auto?

- **Golf 7 1.4 TSI:** sì, è l'auto su cui è provata.
- **Altre auto a benzina dopo il 2001:** giri, velocità, temperature e viaggi sono valori standard e dovrebbero arrivare, ma non è provato. Consumo,
  pedale e carburante sono tarati sulla Golf e possono essere sbagliati.
- **Diesel ed elettriche:** il consumo non è giusto.
- **Errori di tutte le centraline:** solo gruppo Volkswagen della stessa famiglia (piattaforma MQB). Sulle altre usa solo la lettura, **mai la cancellazione**.

## Installarla, passo per passo

Non c'è sul Play Store e non c'è un file pronto da scaricare: va preparata sul computer. È lungo solo la prima volta.

1. **Installa Android Studio** dal [sito ufficiale](https://developer.android.com/studio). Alla prima apertura accetta quello che propone: scarica tutto da solo.
2. **Scarica il progetto:** in questa pagina, tasto verde **Code → Download ZIP**, poi estrai la cartella e chiamala `auto-obd`.
3. *(Solo se hai un'autoradio Android)* scarica allo stesso modo [`golf-autoradio`](https://github.com/PaoloPrandoniTechnology/golf-autoradio) e mettila **accanto**, così:

   ```
   progetti/
   ├── auto-obd/
   └── golf-autoradio/
   ```

   e segui prima [la sua guida](https://github.com/PaoloPrandoniTechnology/golf-autoradio#installarla-passo-per-passo).
4. In Android Studio: **File → Open**, scegli la cartella `auto-obd` e aspetta che in basso finisca di caricare (la prima volta anche 10 minuti).
5. **Prepara il telefono:** Impostazioni → Informazioni sul telefono → Informazioni software → tocca **sette volte** «Numero build». Compaiono le *Opzioni
   sviluppatore*: dentro, accendi **Debug USB**.
6. **Collega il telefono** col cavo e tocca **Consenti** sul suo schermo.
7. In Android Studio scegli il telefono in alto e premi il triangolo verde **Run**. L'app si installa e si apre.

Chi preferisce il terminale, da dentro la cartella (su Windows `gradlew.bat`):

```bash
./gradlew assembleRelease
```

L'app pronta è `app/build/outputs/apk/release/app-release.apk`.

> **Aggiornamenti:** Android accetta la versione nuova solo se è firmata con la stessa chiave. Senza una chiave tua si usa quella di prova di Android Studio, diversa su
> ogni computer: aggiorna sempre dallo stesso. Per usarne una tua vedi [Per chi programma](#per-chi-programma).

## Prima accensione

1. **Trova la presa OBD** (di solito sotto il volante, a sinistra), infila il dongle e accendi il **quadro**.
2. Nel telefono, Impostazioni Android → **Bluetooth**: abbina il dongle. Se chiede un codice, di solito è `1234` o `0000`.
3. Apri Auto OBD e **dai i permessi**: Bluetooth e posizione servono per il viaggio, le notifiche per gli avvisi.
4. **Impostazioni → Dongle OBD:** scegli il dongle. **Impostazioni → Autoradio:** scegli il vivavoce dell'auto.
5. **Impostazioni → Controlli:** tocca le voci rosse finché diventano verdi. Servono «Posizione: consenti sempre» e «Batteria senza restrizioni», se no Android ferma l'app.
6. **Impostazioni → Dati dell'auto e scadenze:** scrivi i km del cruscotto e le scadenze.
7. Torna alla **Plancia**, accendi il motore: le lancette si muovono.

## Uso di tutti i giorni

1. Sali: il telefono si collega all'autoradio e l'app parte da sola.
2. Se il dongle ha un pulsante, premilo. Se lo dimentichi, te lo ricorda la voce e intanto il viaggio si registra col GPS.
3. Guida. Per un rifornimento o un'attesa il viaggio resta aperto.
4. Scendi: il viaggio si chiude e arriva il riepilogo.
5. Dopo un pieno: **Viaggi → Ho fatto benzina**.

Ogni funzione, nei particolari: [**manuale completo**](docs/manuale.md).

## Schermate

Fatte con un telefono simulato e due viaggi finti a Roma: senza un'auto vera gli strumenti segnano «–».

<table>
<tr><th>Tema scuro</th><th>Tema chiaro</th></tr>
<tr><td colspan="2"><b>Plancia, pagina Guida</b>: velocità, giri, consumo, carburante</td></tr>
<tr><td><img src="docs/schermate/plancia-guida-scuro.png" width="260" alt="Plancia, pagina Guida, tema scuro"></td><td><img src="docs/schermate/plancia-guida-chiaro.png" width="260" alt="Plancia, pagina Guida, tema chiaro"></td></tr>
<tr><td colspan="2"><b>Plancia, pagina Motore</b>: turbo, carico, pedale, farfalla</td></tr>
<tr><td><img src="docs/schermate/plancia-motore-scuro.png" width="260" alt="Plancia, pagina Motore, tema scuro"></td><td><img src="docs/schermate/plancia-motore-chiaro.png" width="260" alt="Plancia, pagina Motore, tema chiaro"></td></tr>
<tr><td colspan="2"><b>Plancia, pagina Diagnosi</b>: tensioni, temperature, sonde lambda</td></tr>
<tr><td><img src="docs/schermate/plancia-diagnosi-scuro.png" width="260" alt="Plancia, pagina Diagnosi, tema scuro"></td><td><img src="docs/schermate/plancia-diagnosi-chiaro.png" width="260" alt="Plancia, pagina Diagnosi, tema chiaro"></td></tr>
<tr><td colspan="2"><b>Viaggi</b>: riepilogo, rifornimenti ed elenco</td></tr>
<tr><td><img src="docs/schermate/viaggi-scuro.png" width="260" alt="Viaggi, tema scuro"></td><td><img src="docs/schermate/viaggi-chiaro.png" width="260" alt="Viaggi, tema chiaro"></td></tr>
<tr><td colspan="2"><b>Un viaggio</b>: percorso colorato per velocità, km, durata, consumo</td></tr>
<tr><td><img src="docs/schermate/viaggio-scuro.png" width="260" alt="Un viaggio, tema scuro"></td><td><img src="docs/schermate/viaggio-chiaro.png" width="260" alt="Un viaggio, tema chiaro"></td></tr>
<tr><td colspan="2"><b>Un viaggio, più in basso</b>: grafico della velocità e numeri</td></tr>
<tr><td><img src="docs/schermate/viaggio-dati-scuro.png" width="260" alt="Un viaggio, più in basso, tema scuro"></td><td><img src="docs/schermate/viaggio-dati-chiaro.png" width="260" alt="Un viaggio, più in basso, tema chiaro"></td></tr>
<tr><td colspan="2"><b>Impostazioni</b>: collegamenti e stato</td></tr>
<tr><td><img src="docs/schermate/impostazioni-scuro.png" width="260" alt="Impostazioni, tema scuro"></td><td><img src="docs/schermate/impostazioni-chiaro.png" width="260" alt="Impostazioni, tema chiaro"></td></tr>
<tr><td colspan="2"><b>Dati dell'auto</b>: scadenze e cose da scrivere a mano</td></tr>
<tr><td><img src="docs/schermate/la-golf-scuro.png" width="260" alt="Dati dell'auto, tema scuro"></td><td><img src="docs/schermate/la-golf-chiaro.png" width="260" alt="Dati dell'auto, tema chiaro"></td></tr>
<tr><td colspan="2"><b>Allarmi</b>: soglie da accendere e regolare</td></tr>
<tr><td><img src="docs/schermate/allarmi-scuro.png" width="260" alt="Allarmi, tema scuro"></td><td><img src="docs/schermate/allarmi-chiaro.png" width="260" alt="Allarmi, tema chiaro"></td></tr>
<tr><td colspan="2"><b>Errori delle centraline</b>: lettura e cancellazione dei guasti</td></tr>
<tr><td><img src="docs/schermate/errori-scuro.png" width="260" alt="Errori delle centraline, tema scuro"></td><td><img src="docs/schermate/errori-chiaro.png" width="260" alt="Errori delle centraline, tema chiaro"></td></tr>
<tr><td colspan="2"><b>HUD</b>: cosa mostrare sul parabrezza</td></tr>
<tr><td><img src="docs/schermate/hud-scelte-scuro.png" width="260" alt="HUD, tema scuro"></td><td><img src="docs/schermate/hud-scelte-chiaro.png" width="260" alt="HUD, tema chiaro"></td></tr>
<tr><td colspan="2"><b>App dell'autoradio</b>: abbinamento e app da mostrare sulla radio</td></tr>
<tr><td><img src="docs/schermate/autoradio-scuro.png" width="260" alt="App dell'autoradio, tema scuro"></td><td><img src="docs/schermate/autoradio-chiaro.png" width="260" alt="App dell'autoradio, tema chiaro"></td></tr>
<tr><td colspan="2"><b>Controlli</b>: che cosa manca perché parta da sola</td></tr>
<tr><td><img src="docs/schermate/controlli-scuro.png" width="260" alt="Controlli, tema scuro"></td><td><img src="docs/schermate/controlli-chiaro.png" width="260" alt="Controlli, tema chiaro"></td></tr>
</table>

## Se qualcosa non va

| Problema | Cosa fare |
|---|---|
| Non parte da sola salendo in auto | Impostazioni → Controlli: tutto verde? Impostazioni → Autoradio: è quella giusta? |
| «In attesa del dongle» e non cambia | Quadro acceso? Pulsante del dongle premuto? Nessun'altra app OBD aperta? |
| «La centralina non risponde» | Accendi il quadro e spingi bene il dongle nella presa |
| Il dongle cade durante il viaggio | Spesso è l'autoradio che scarica la rubrica: Impostazioni → Rubrica all'autoradio, spegnila |
| Uno strumento segna sempre «–» | La tua auto non manda quel valore |
| Il limite di velocità manca | Serve internet, e che qualcuno abbia segnato quella strada su OpenStreetMap |
| La svolta non compare sull'HUD | Funziona solo con Google Maps, avviato dal telefono, con l'accesso alle notifiche concesso |
| «Dati solo sul telefono» | È normale: non hai impostato un server |
| La foto del display o le fatture dei pedaggi non funzionano | Queste due hanno bisogno del [server](docs/server.md) |
| Android Studio dice che manca l'SDK | File → Sync Project with Gradle Files e accetta quello che propone |

Impostazioni → **Diario** racconta che cosa ha fatto l'app. Prima di mandarlo a qualcuno rileggilo: contiene orari e nomi dei tuoi dispositivi.
Altri casi nel [manuale](docs/manuale.md#se-qualcosa-non-va).

## Sicurezza

- **Non toccare il telefono mentre guidi.** Sistema strumenti e impostazioni da fermo.
- Limiti, consumi e avvisi possono essere sbagliati: valgono i cartelli, il cruscotto e il meccanico.
- **«Cancella tutti gli errori» scrive nelle centraline dell'auto.** È l'unico comando che lo fa. Usalo solo a guasto riparato, col quadro acceso e il motore spento. Non ripara nulla,
  e una spia dell'airbag o dell'ABS va fatta vedere a un'officina.
- Il dongle può restare acceso e, in molti giorni di sosta, scaricare la batteria dell'auto: spegnilo o staccalo.

## Privacy

Viaggi, posizioni, telaio e rifornimenti stanno nella memoria dell'app. Niente pubblicità né statistiche. Verso internet vanno solo:

- la zona in cui ti trovi, a **OpenStreetMap/Overpass**, **OpenFreeMap** e **Open-Meteo**, per mappe, limiti e meteo;
- **tutto**, al tuo server, solo se scrivi il suo indirizzo.

L'app dell'autoradio e l'orologio parlano direttamente col telefono, con un collegamento cifrato.

## Parole difficili

| Parola | Significato |
|---|---|
| **OBD** | la presa di diagnosi dell'auto, quella che usa il meccanico |
| **Dongle** | l'apparecchietto che si infila nella presa e parla in Bluetooth |
| **ELM327** | il tipo di chip più comune nei dongle |
| **Centralina** | un piccolo computer dell'auto: ce n'è uno per il motore, uno per l'airbag, uno per l'ABS… |
| **HUD** | immagine riflessa sul parabrezza |
| **APK** | il file di un'app Android |
| **Token** | una parola segreta che fa riconoscere l'app al server |

## Per chi programma

Kotlin e Jetpack Compose, Gradle, JDK 17. Test: `./gradlew testReleaseUnitTest`.

| Cosa | Dove |
|---|---|
| Manuale, sensori e file del programma | [`docs/manuale.md`](docs/manuale.md) |
| Protocollo del server | [`docs/server.md`](docs/server.md) |
| Codice in comune con l'app della radio | `comune/` |
| Pagina della vista 3D | `vista3d/` (`npm ci` e `npm run build`) |
| Elenco dei caselli | `caselli/genera.py` |

**Impostazioni facoltative**, tutte fuori da git:

- `local.properties`: `casa.url=https\://auto.esempio.it`, l'indirizzo del server;
- `../chiavi/auto-obd-token.txt`: il token del server;
- `../chiavi/`: la propria chiave di firma, coi nomi letti in `app/build.gradle.kts`.

> **Con token o indirizzo compilati dentro, l'APK è personale:** non pubblicarlo e non darlo a nessuno.

L'APK della radio viene incluso da solo se `golf-autoradio` è già compilata nella cartella accanto.

## Progetti collegati

- [`golf-autoradio`](https://github.com/PaoloPrandoniTechnology/golf-autoradio): l'app per l'autoradio Android, al posto di Android Auto.
- [`orologio-t-watch`](https://github.com/PaoloPrandoniTechnology/orologio-t-watch): un orologio da polso programmabile che riceve notifiche e dati tramite Auto OBD.

## Licenza e crediti

© 2026 Paolo Prandoni, [licenza MIT](LICENSE): puoi usarlo, modificarlo e ridistribuirlo, anche per lavoro, lasciando la nota di copyright. È fornito così com'è, senza garanzie.

Le parti di altri restano con la loro licenza:

- Mappe, limiti e caselli: © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, licenza ODbL (anche per `app/src/main/assets/caselli.csv`).
- Icone: [Material Icons](https://github.com/google/material-design-icons), licenza Apache 2.0.
- Vista 3D: [three.js](https://threejs.org) (licenza MIT, testo dentro `vista3d.html`) e [OpenFreeMap](https://openfreemap.org); meteo di [Open-Meteo](https://open-meteo.com).
- Permessi della radio: [Shizuku](https://shizuku.rikka.app/), come riserva.

Volkswagen, Golf, Android Auto, Google Maps, Waze e UnipolMove sono marchi dei rispettivi proprietari: questo progetto non ha legami con loro.
