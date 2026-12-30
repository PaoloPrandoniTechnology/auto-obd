# Auto OBD: il manuale completo

Ogni funzione nei particolari. Per cominciare basta il [README](../README.md); per ricevere i dati a casa c'è [il server](server.md).

- [Scheda tecnica](#scheda-tecnica)
- [Come funziona nell'uso di tutti i giorni](#come-funziona-nelluso-di-tutti-i-giorni)
- [Plancia (dalla 2.0)](#plancia-dalla-20)
- [Modalità HUD (dalla 2.2)](#modalità-hud-dalla-22)
- [Vista 3D e Android Auto (dalla 2.17)](#vista-3d-e-android-auto-dalla-217)
- [App dell'autoradio (dalla 2.31)](#app-dellautoradio-dalla-231)
- [Viaggi nell'app (dalla 2.2)](#viaggi-nellapp-dalla-22)
- [Impostazioni (grafica dalla 2.26)](#impostazioni-grafica-dalla-226)
- [Orologio (dalla 2.55)](#orologio-dalla-255)
- [Allarmi (dalla 2.0)](#allarmi-dalla-20)
- [Errori delle centraline: leggere e cancellare](#errori-delle-centraline-leggere-e-cancellare)
- [Consumo in km al litro (dalla 2.4)](#consumo-in-km-al-litro-dalla-24)
- [Sensori della Golf 7 1.4 TSI](#sensori-della-golf-7-14-tsi)
- [I file del programma](#i-file-del-programma)
- [Se qualcosa non va](#se-qualcosa-non-va)

## Scheda tecnica

Versione descritta: 2.56.

| | |
|---|---|
| **Pacchetto** | `org.prandoni.autoobd`, nome "Auto OBD" |
| **Android** | minimo 13 (API 33), compilata per Android 15 (API 35); provata su un Samsung recente |
| **Linguaggio e interfaccia** | Kotlin 2.0.21, Jetpack Compose (Material 3, BOM 2024.12.01), tema scuro o chiaro; circa 6 600 righe |
| **Librerie** | AndroidX (Compose, Activity, Lifecycle, Car App per Android Auto); la vista 3D usa three.js dentro una pagina inclusa nell'app |
| **Compilazione** | Gradle 8.9, Android Gradle Plugin 8.7.2, JDK 17; APK firmato con chiave propria facoltativa |
| **Test** | 151 test JUnit (identità dell'auto, dongle lento o muto, tabella dei codici, lettura guasti con dongle finto, traduzione ELM327, righe InfluxDB, allarmi, archivio, frasi, HUD, limiti e navigatore, plancia, suono) |
| **Auto** | VW Golf 7 1.4 TSI benzina (piattaforma MQB), CAN 11 bit 500 kbit/s (protocollo 6), 38 PID del modo 01 |
| **Dongle** | Vgate **vLink** (ELM327, pulsante di accensione), Bluetooth classico SPP; BLE supportato |
| **Avvio automatico** | collegamento Bluetooth all'autoradio (Android Auto wireless, `ACL_CONNECTED`) |
| **Letture** | motore circa 1 al secondo (giri, velocità e lambda a ogni giro, il resto a rotazione), GPS 1 al secondo |
| **Invio a casa** | ogni 30 s, HTTPS con token, formato InfluxDB line protocol, coda su disco se manca la rete |
| **Dati sul telefono** | coda di invio, diario, `plancia.json`, ultimi 500 viaggi in `files/viaggi/` (circa 5 MB) |
| **Servizi esterni** | OpenStreetMap / Overpass (limiti di velocità con HUD o 3D aperti; strisce, semafori, autovelox); OpenFreeMap (strade e case della vista 3D); Open-Meteo (meteo della vista 3D); notifiche di Google Maps (svolta) |
| **Scrive sull'auto** | solo il comando "Cancella tutti gli errori" (UDS su 15 centraline MQB); tutto il resto è in sola lettura |

**Permessi** e perché servono:

| Permesso | Serve per |
|---|---|
| `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN` | parlare col dongle e accorgersi dell'autoradio |
| `ACCESS_FINE_LOCATION`, `ACCESS_BACKGROUND_LOCATION` | percorso del viaggio e limite di velocità, anche a schermo spento |
| `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `FOREGROUND_SERVICE_LOCATION` | il servizio del viaggio resta vivo con la notifica |
| `POST_NOTIFICATIONS` | stato del viaggio, allarmi, riepilogo di fine viaggio |
| `INTERNET`, `ACCESS_NETWORK_STATE` | invio a casa e download dei limiti |
| `RECEIVE_BOOT_COMPLETED` | riprendere l'invio della coda dopo un riavvio |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | evitare che Android sospenda l'app in viaggio |
| Accesso alle notifiche (a mano) | leggere la prossima svolta dalla notifica di Google Maps |

## Come funziona nell'uso di tutti i giorni

1. Sali in auto: il telefono si collega all'autoradio (Android Auto wireless) e l'app parte da sola.
   Compare la notifica *"In attesa del dongle OBD… premi il pulsante"*.
2. **Premi il pulsante del vLink.** Hai 10 minuti; l'ordine dongle/quadro non conta.
3. Durante il viaggio la notifica mostra km, giri e temperatura. Ogni 30 s i dati vanno a casa; senza rete restano
   in coda sul telefono e partono appena torna.
4. **Soste (dalla 2.1).** Se spegni il quadro ma il telefono resta collegato all'autoradio (rifornimento, attesa), il
   viaggio non si chiude: dopo 15 s senza risposte dalla centralina, se l'auto è ferma, passa in **"Sosta"** (pallino azzurro nell'app,
   notifica "Sosta · quadro spento da N min"). L'app continua a cercare la centralina ogni 5 s e misura la batteria
   a riposo (dalla 2.25 solo dopo 2 minuti, con 0,9 V di correzione del dongle). Il punto della sosta e quello di arrivo sono dove sta l'auto, non il telefono che scende e si allontana.
   **Dongle muto in marcia (dalla 2.22):** il vLink ogni tanto smette di rispondere mentre guidi. Ora il GPS resta acceso e decide lui: sopra 15 km/h si è in marcia, quindi niente
   sosta, percorso e km presi dal GPS, benzina stimata col consumo del viaggio, e il dongle viene riavviato subito. Conta come
   sosta solo un tratto di almeno 2 minuti senza superare i 15 km/h (o tutto il silenzio, se l'auto non si è mossa). Quando riaccendi il viaggio continua con gli stessi km. Anche un dongle che
   cade per qualche secondo è una sosta, non la fine del viaggio.
5. **Pulsante del dongle dimenticato (dalla 2.23).** Se il telefono è collegato all'autoradio e l'auto parte senza dongle, l'app lo
   dice a voce e con un avviso, e registra il viaggio **col solo GPS**: percorso, km, caselli, benzina stimata (scritta "senza dongle").
   Se lo accendi a metà strada, da lì arrivano i dati completi.
   - **Promemoria ripetuto (dalla 2.24):** la voce lo ricorda ogni minuto finché il dongle non si collega, e tace durante una telefonata
     o quando l'autoradio si scollega. Si spegne in Impostazioni → Allarmi → Voce → **Ripeti se il dongle è spento** (resta solo il primo avviso).
   - **Km riallineati da soli:** la centralina conta i km dall'ultima cancellazione degli errori, anche a dongle spento. Al collegamento
     l'app confronta quel contatore con i propri km: se mancano almeno 2 km li aggiunge al totale e crea un viaggio **"Non registrato"**;
     sotto i 2 km ritocca solo il totale. Se gli errori sono stati cancellati si riparte dal nuovo valore.
   - **Benzina:** stimata col consumo degli ultimi 20 viaggi; al pieno successivo quei viaggi prendono il consumo vero.
   - **A mano:** Impostazioni → La Golf → **Riallinea i km**: scrivi i km del cruscotto, vedi la differenza e confermi.
   - Giri, temperature ed errori di un viaggio a dongle spento non si recuperano.

   ![Viaggio senza dongle, Riallinea i km e viaggio non registrato (dati finti)](schermate/20-riallinea.jpg)
6. **Fine del viaggio:** quando ti scolleghi dall'autoradio (scendi dall'auto; 30 s di tolleranza per i brevi buchi
   del Bluetooth), con **Ferma**, oppure se la sosta supera il massimo scelto in Impostazioni → Collegamenti
   (10 min, 30 min, 1 h o 2 h; di base 30 min). L'ultima sosta prima dell'arrivo non conta nella durata.
   L'app scrive il riepilogo (km, minuti, l/100 km, soste), manda una notifica e lascia libero il Bluetooth del dongle.

Lo Start&Stop non chiude il viaggio (la centralina resta sveglia) e da solo non fa scattare gli allarmi della batteria.

## Plancia (dalla 2.0)

La scheda **Plancia** mostra gli strumenti dal vivo (un aggiornamento al secondo), su più pagine da scorrere col dito.
Durante il viaggio lo schermo resta acceso finché la plancia è aperta. Pagine di partenza: **Guida**, **Motore**, **Diagnosi**.

**Tutto schermo**: il pulsante ⛶ in alto nasconde barre e schede; si scorre tra le pagine come sempre. Per uscire: ✕
nell'angolo in alto a destra, tasto Indietro, oppure una pressione lunga (che apre anche la modifica).

- **Modificare** (solo da fermo): tieni premuto uno strumento o tocca la matita in alto.
  - trascina uno strumento per spostarlo (riquadro azzurro = posto libero, rosso = occupato);
  - trascina la maniglia azzurra in basso a destra per ridimensionarlo;
  - tocca uno strumento per cambiare sensore, tipo, minimo, massimo, zona rossa e decimali;
  - ✕ lo toglie; in alto: ＋ Strumento, ＋ Pagina, Rinomina, Sposta, Elimina pagina, Ripristina.
- **Tipi di strumento**: lancetta, numerico (con freccia di tendenza), barra, grafico degli ultimi 60 s, spia.
- **Stili (dalla 2.8)**: 20 aspetti diversi, validi per tutti i tipi di strumento. La lancetta diventa un quadrante
  vero (cornice, tacche, numeri, lancetta sagomata, perno, riflesso del vetro); numerici, barre, grafici e spie
  prendono colori, caratteri e luci dello stesso stile. Ogni pagina ha il suo stile (in modifica: **Stile pagina**,
  con le anteprime) e ogni strumento può averne uno suo (tocca lo strumento in modifica → **Stile**, oppure "Come la
  pagina"). Predefinito: **Volkswagen Golf 7** (nero, cromo satinato, lancetta rossa luminosa, contagiri in migliaia
  con le tacche rosse, carburante a tacche come sul quadro della Golf).
  - Volkswagen: Golf 7, Golf GTI (filetto rosso), VW Active Info (il quadro digitale blu);
  - lusso: Lusso avorio (guilloché, lancetta blu), Cronografo, Classica inglese, Nautico ottone, Radica e avorio;
  - sportivi: Sportivo carbonio, Contagiri giallo, Pista arancio, Titanio;
  - altri: Aeronautico (cassa con le viti, archi verde/giallo/rosso), Cabina notturna, Retrò anni '70, Bianco minimal
    (di giorno), Moderno (numero grande al centro), Neon, Fosforo verde, LCD anni '80.
  - Gli stili stanno in `ui/Stili.kt` (un elenco di colori e scelte: aggiungerne uno è una voce in più); il disegno
    in `ui/Strumenti.kt`. Uno stile tolto in futuro torna da solo al Golf 7.
- **Sensori**: quelli che la Golf dichiara supportati, più turbo (collettore − atmosferica), consumi, km e durata del
  viaggio, velocità GPS, batteria del telefono, spia motore, dongle collegato, allarme attivo.
- La disposizione sta in `files/plancia.json` sul telefono (se il file si rovina l'app riparte dalle pagine di partenza).

## Modalità HUD (dalla 2.2)

Per leggere velocità e giri riflessi sul parabrezza: appoggia il telefono sul cruscotto sotto il vetro, apri la plancia
e premi **HUD** (in alto, accanto al tutto schermo). Sfondo nero puro (sul vetro non si vede), velocità enorme, barra
dei giri (verde, ambra da 4000, rossa da 5500), due valori piccoli e, se scatta un allarme, una scritta rossa che
lampeggia. Lo schermo va in orizzontale, alla luminosità massima e resta acceso; all'uscita torna tutto com'era.
Si esce con **Indietro** o **tenendo premuto** lo schermo.

Impostazioni → HUD: valore grande (di base la velocità), due valori piccoli (di base temperatura del liquido e consumo
istantaneo), **Specchia destra-sinistra** (acceso di base: serve per leggere dritto sul vetro), **Capovolgi** (se sul
vetro lo vedi sottosopra, dipende da come appoggi il telefono) e colore delle cifre. Di giorno il riflesso è debole:
l'HUD rende al meglio con poca luce.

**Niente sopra l'HUD (dalla 2.18).** Finché l'HUD è aperto l'app accende una regola «Non disturbare» sua ("HUD di Auto OBD"): nessun
avviso a comparsa né finestre di altre app; chiamate, sveglie e musica passano. Uscendo dall'HUD si spegne. Stato in Impostazioni → HUD.
Dalla **2.20** restano fuori anche le notifiche col permesso di "ignorare Non disturbare", che prima coprivano l'HUD (riprodotto e
corretto sul telefono vero). Dalla **2.41**, con Shizuku avviato, si spengono anche le notifiche a comparsa di tutto il telefono
(impostazione `heads_up_notifications_enabled`): Samsung lasciava passare quelle di navigazione di Maps. Uscendo dall'HUD tornano;
se l'app si chiude di colpo, le riaccende alla riapertura. Fanno eccezione gli **allarmi di emergenza** (terremoto, protezione civile): spengono il silenzio e si fanno sentire.

**Costo del viaggio (dalla 2.20).** Accanto ai valori piccoli c'è un contatore in euro che cresce durante il viaggio: benzina consumata
all'ultimo prezzo pagato, più i caselli riconosciuti. È una stima. Si toglie con Impostazioni → HUD → **Contatore in euro**. Al passaggio
da un casello compare per 12 secondi il nome col prezzo.

Dalla **2.14** c'è anche **Specchia la plancia a tutto schermo** (spento di base): le plance strumenti aperte con ⛶
si disegnano specchiate, così anche una plancia fatta a mano si usa come HUD. Si esce sempre con Indietro.

### Limite di velocità e prossima svolta (dalla 2.5)

- **Cartello del limite**, in alto a sinistra, sempre visibile, disegnato come quello vero (dalla 2.5.7): *limite
  massimo di velocità* (bordino bianco, corona rossa, cifre nere strette) col limite della strada che stai percorrendo;
  dove OSM non scrive il limite vale quello **di legge** (art. 142, dalla 2.5.8): 50 sulle vie residenziali e sulle
  altre strade in centro abitato (almeno 3 vie residenziali entro 250 m), 90 fuori, 110 sulle superstrade, 130 in
  autostrada. *Via libera* (disco bianco con le righe nere oblique) solo quando non sei su una strada. Finché le strade
  non sono arrivate c'è un **cerchio grigio tratteggiato con "– –"**, che non è un cartello (il cerchio rosso vuoto
  sarebbe "divieto di transito").
- **Limite scritto o di legge:** se OpenStreetMap non scrive il limite, l'app usa quello di legge per il tipo di strada.
  Dalla 2.6.7 alla 2.12 questo limite dedotto si disegnava con la corona sbiadita. Dalla **2.13** la corona è sempre
  piena, perché in OSM il limite è scritto solo su una parte delle strade. Dove OSM non scrive il limite può esserci un cartello diverso (per esempio 70 su una provinciale fuori paese, dove l'app mostra 90): fidati del cartello vero.
  Oltre a `maxspeed` l'app legge anche le categorie che i mappatori scrivono a parte (`maxspeed:type`,
  `source:maxspeed`, `zone:maxspeed`, per esempio `IT:urban` = 50).
- **Da dove arriva il limite:** da **OpenStreetMap** (server Overpass), mentre l'HUD è aperto: l'HUD accende un suo GPS,
  quindi funziona anche prima che si colleghi il dongle o senza dongle (`Limiti.kt`). L'app scarica le strade intorno (zona
  spostata in avanti e larga in proporzione alla velocità: basta un download ogni minuto o più) e a ogni secondo sceglie
  quella più vicina e allineata alla marcia. Le autostrade senza cartello in OSM valgono 130. Il server principale è
  spesso "al completo" o lento: l'app passa da sola a maps.mail.ru e poi a
  kumi.systems; se sono giù tutti riprova dopo 30 s. Per questo all'apertura dell'HUD il limite può arrivare dopo
  mezzo minuto o un minuto; poi i download successivi partono in anticipo e non si nota.
- **Sopra il limite** (di oltre 1 km/h; velocità dell'auto, se manca quella del GPS): il **cartello lampeggia**, la
  **velocità diventa rossa** (fissa) e suona un **avviso** morbido, due note che salgono (`Suono.kt`, dalla 2.5.5),
  che esce come le indicazioni del navigatore (abbassa la musica). Suona **a ogni superamento**: per risentirlo bisogna
  tornare sotto il limite e risuperarlo.
- **Prossima svolta**, in alto a destra, dalla **notifica di guida di Google Maps** (`Navigatore.kt`): l'**icona della
  manovra di Maps** (rotonde e uscite comprese), grande (anello al 44 % dell'altezza) e nitida (versione da 126 px), e
  sotto la **distanza**. Dalla 2.6 l'**anello attorno alla freccia è l'indicatore di distanza**: un arco luminoso che
  parte da ore 12 e si consuma in senso orario avvicinandosi alla svolta (pieno all'inizio della manovra, al massimo
  dagli ultimi 1000 m), scorrendo fluido mentre cala; la barra sotto non c'è più. Alla manovra successiva l'anello torna
  pieno **di colpo** (dalla 2.6.1: una ricarica lenta sembrerebbe un'altra indicazione). **Sotto i 100 m** arco, freccia
  e distanza diventano ambra, **fermi** (dalla 2.6.1 niente lampeggio: l'arco deve leggersi bene proprio lì). Solo linee e cifre su nero: sul vetro le superfici piene fanno
  macchia. La distanza si legge dal titolo della notifica o, se il titolo non la dice ("Usa le 2 corsie di sinistra…"),
  dagli altri campi in cui Maps la mette.
- **Waze non funziona**: durante la navigazione la sua notifica dice solo "In funzione. Clicca per aprire." (provato), le manovre le passa solo ad Android Auto e nessun'altra app può leggerle. Riprovato
  con Waze avviato dal display di Android Auto: stessa notifica, nessuna manovra.
- **Avvia la navigazione dall'app Google Maps sul telefono**, non dal display dell'auto: provato in auto,
  dal telefono la freccia arriva all'HUD (e Android Auto mostra lo stesso percorso sul display), dal display dell'auto
  Maps non pubblica nessuna notifica sul telefono e l'HUD resta senza svolte.
- **Navigazione avviata dal display di Android Auto** (provato con l'emulatore Desktop Head Unit
  dell'SDK collegato al telefono): Maps pubblica sul telefono la stessa notifica di guida e la freccia compare
  nell'HUD. Dalla 2.6.5 l'HUD, quando si apre, chiede ad Android di ricollegare il lettore delle notifiche (Samsung a
  volte lo stacca e Android non lo ricollega da solo) e il diario scrive "lettore notifiche collegato/scollegato" e
  le notifiche nuove di Maps, Waze e Android Auto.
- Permesso per la svolta: Impostazioni → HUD → **Prossima svolta… → Concedi**, poi attiva Auto OBD in "Accesso alle
  notifiche".

## Vista 3D e Android Auto (dalla 2.17)

La Golf vista da dietro o dall'alto sulla strada vera, con case, lampioni, alberi e strisce presi da OpenStreetMap.
Si apre dalla Plancia con **3D**, accanto a HUD. Un tocco sullo schermo mostra i comandi, che spariscono da soli.
Dalla 2.26 si vede **in verticale e in orizzontale**: gira da sola con il telefono, anche se la rotazione automatica è spenta.

![Vista 3D su una strada vera](schermate/vista3d.png)

- **Grafica (dalla 2.19)**: ombre vere dei palazzi anche dall'alto, ombra morbida ai piedi dei muri, strade illuminate di notte,
  luce calda verso il sole e fredda dalla parte opposta, ombre delle nuvole, tetti con comignoli, lucernari e pannelli, campi
  coltivati, alberi nei giardini, davanzali, acqua mossa; i palazzi nuovi salgono da terra quando si caricano. Sono dettagli
  **inventati** attorno a strade e case vere. Anche i **fari che scorrono di notte** sulle strade principali sono decorazione, non traffico.
- **Niente foto aeree**: strade e case vengono dalle mappe libere.
- **Cambio di vista, luce o meteo dal display (dalla 2.18)**: per 4 secondi il nome della modalità in grande, con sotto tutte le voci.
- **Auto sempre sulla carreggiata (dalla 2.20)**: la posizione del GPS viene agganciata alla strada più adatta (distanza e direzione di
  marcia). Nei viaggi rifatti al banco l'auto era fuori carreggiata dal 20–42 % del tempo, ora fino al 2,4 %. I muri che OpenStreetMap
  mette sopra la strada vengono spostati; dove un'autostrada passa sotto qualcosa si disegna una tettoia, non un palazzo.
- **Sfarfallii (dalla 2.20)**: corretti i fotogrammi neri e le finestre che lampeggiavano dall'alto; niente più comparse di colpo.
- **Inquadratura**: Vicino e Panorama (quella di partenza). Lontano e Città tolte con la 2.20.
- **Luce**: Automatico segue il sole vero; oppure Alba, Giorno, Tramonto, Notte, Plastico.
- **Meteo**: Meteo vero (Open-Meteo, ogni 10 minuti) oppure Sereno, Nuvoloso, Pioggia, Nebbia, Neve.
- **Svolte sulla strada**: nastro azzurro sulla corsia fin dentro la via nuova e tre frecce in piedi dove si gira, ambra sotto i
  100 m. Dalla 2.20 il nastro si allarga avvicinandosi, si intravede dietro i palazzi, la camera si alza e guarda verso la svolta
  e sotto i 150 m l'icona diventa grande. Vengono dalla notifica di Google Maps: la navigazione va **avviata dal telefono**, non dal display dell'auto.
  Alle rotonde il nastro gira fino all'uscita giusta se Maps ne scrive il numero, altrimenti si ferma all'ingresso.
- **Caselli (dalla 2.20)**: quelli conosciuti dall'app sono disegnati sulla strada (tettoia, isole, cabine, semafori verdi, nome e
  prezzo; un portale sottile dove il pedaggio è senza barriera). Al passaggio un riquadro mostra per 10 secondi **nome e prezzo**, con un
  avviso anche sul display dell'auto. Il prezzo è quello dell'ultima volta, preso dalle fatture: quello vero lo conferma la fattura.
- **Costo del viaggio (dalla 2.20)**: lo stesso contatore in euro dell'HUD, in basso.
- **Ultimo viaggio** rifà il percorso dell'ultimo viaggio salvato.
- **Android Auto**: la vista si apre sul display come un navigatore, coi pulsanti Vista, Luce e Meteo. Il telefono intanto può
  fare da **HUD**: le due cose funzionano insieme.
- **L'icona non c'è nel menu dell'auto (verificato).** Android Auto mostra le app di navigazione solo se vengono dal Play
  Store: il suo registro scrive `CAR.VALIDATOR: Package DENIED`, sia installando via cavo sia aprendo l'APK sul telefono, e "Origini
  sconosciute" [non vale per questo tipo di app](https://developer.android.com/training/cars/testing). Col simulatore collegato invece
  l'icona compare: ecco perché le prove al PC riuscivano. Quando ti colleghi, Android Auto può riaprire da sola l'ultima app di navigazione usata;
  chiusa la vista, dal menu non si riapre.
- **Limiti**: le frecce di direzione sono dedotte (la centralina non le dice); niente incidenti o traffico dal vivo; se i server
  Overpass sono giù strisce, semafori e autovelox arrivano dopo. Le mappe già viste restano sul telefono.

## App dell'autoradio (dalla 2.31)

Al posto di Android Auto, sulla radio si può installare l'app [**Golf**](https://github.com/PaoloPrandoniTechnology/golf-autoradio), con la sua guida per la prima installazione.
Auto OBD le manda dati dell'auto, musica, messaggi e posizione, e le dà internet con l'hotspot.
**Dalla 2.32 le manda anche le app del telefono** (Maps, Waze, Spotify, YouTube…): video e audio vanno alla radio, i tocchi tornano indietro.
Per questo servono permessi che un'app normale non ha: **dalla 2.42 li prende Auto OBD da sola** (sezione sotto); prima serviva Shizuku.

### Permessi della radio senza Shizuku (dalla 2.42)

Auto OBD si collega al **debug wireless** del suo stesso telefono, come farebbe un PC con adb, e avvia la parte che lavora coi permessi
del terminale (`GuscioMain` → `GuscioServizio`). Quella parte resta accesa fino al riavvio del telefono, anche se Auto OBD si chiude:
ogni volta che Auto OBD riparte le riconsegna il suo collegamento in un secondo.

- **Una volta sola:** Impostazioni → App dell'autoradio → **Abbina il debug wireless**. Si aprono le Opzioni sviluppatore: tocca
  *Debug wireless* → *Abbina dispositivo con codice di abbinamento*. In alto compare l'avviso **Permessi della radio**, che resta fermo:
  tocca **Scrivi il codice**, scrivi le sei cifre e invia, **senza abbassare la tendina** (su alcuni telefoni chiude la finestra del codice;
  se succede, riaprila e l'avviso ricompare). Fatto questo, l'avviso dice "Fatto".
- **Dopo un riavvio** non serve niente: appena c'è un Wi-Fi qualsiasi (anche a schermo spento) Auto OBD accende il debug wireless,
  avvia i permessi e lo rispegne. La prima volta su una rete nuova Android chiede "Consentire il debug wireless su questa rete?": *Consenti sempre*.
- **In auto senza Wi-Fi** (telefono riavviato lontano da casa): la Golf 2.9, dopo un minuto senza rete, apre per 90 secondi la propria
  rete; se in un collegamento precedente ha potuto dire al telefono nome e password, Android ci si collega da solo (rete suggerita da
  Auto OBD: la prima volta chiede il consenso) e i permessi ripartono. Se la radio non lascia leggere nome e password, lo scrive nel diario.
- La riga **Permessi della radio** dice cosa manca; **Riprova adesso** riprova subito. **Shizuku**, se installato e avviato, resta come riserva.
- Chiave e certificato con cui Auto OBD si presenta al debug wireless sono creati la prima volta e restano nei file dell'app (`no_backup/adb`).
- Codice: `Avvio.kt` (collegamento al debug wireless), `Abbina.kt` (abbinamento con l'avviso), `AvvioJob.kt` (riavvio al primo Wi-Fi),
  `GuscioMain.kt` e `GuscioPorta.kt` (avvio e consegna), `Certificato.kt` (certificato fatto a mano, con test).

- **Impostazioni → App dell'autoradio:** abbinamento (numero uguale sui due schermi), musica automatica (ultima app usata o una fissa,
  attesa, volume iniziale), hotspot automatico, messaggi sulla radio, "Dimentica la radio".
- Parte quando il telefono si collega al Bluetooth dell'auto e si ferma un minuto dopo che si scollega; anche senza dongle.
  Se Android l'ha chiusa a metà viaggio, riparte aprendo Auto OBD.
- **Scegli le app:** sulla radio compaiono solo quelle spuntate.
- **Usa l'app Golf in auto:** finché è acceso, Android Auto è disattivato sul telefono; spegnendolo torna. Senza permessi, se parte Android Auto la nostra app resta in disparte.
- **Hotspot:** lo accende Auto OBD salendo in auto e lo spegne alla fine, solo se l'aveva acceso lui.
- Finché non si abbina una radio non cambia niente rispetto a prima.
- Codice: `RadioService.kt` (collegamento), `Guscio.kt` e `GuscioServizio.kt` (la parte che gira coi permessi del terminale), `AppRadio.kt` (app scelte),
  `Musica.kt`, `DalVivo.kt`, `ui/AutoradioUi.kt`. In `comune/` c'è quello che compilano tutte e due le app: canale cifrato, plancia, strumenti, stili, tema.
- L'APK della radio sta dentro Auto OBD: compila prima `golf-autoradio`, poi questa. Se manca, si compila lo stesso senza.

## Viaggi nell'app (dalla 2.2)

Scheda **Viaggi** nella barra in basso. A fine viaggio l'app salva sul telefono il riepilogo e il percorso (un punto
ogni 5 s), in `files/viaggi/`: restano anche senza rete e dopo l'invio a casa. Si tengono gli ultimi 500 viaggi
(circa 5 MB), i più vecchi si cancellano da soli.

Grafica rifatta nella 2.9 (ispirata alle app delle attività come Strava):

- In alto il **riepilogo** della settimana o del mese (si sceglie con **Settimana** / **Mese**): km grandi, media km/l,
  viaggi, tempo alla guida, litri e una barra per giorno (oggi in azzurro).
- Poi i **rifornimenti**: spesa del mese, prezzo medio al litro e l'ultimo consumo vero dal pieno al pieno, il
  pulsante **Ho fatto benzina** e l'elenco; sotto ogni rifornimento il **distributore** (dalla 2.44).
- **Toccando un rifornimento (dalla 2.51)**, qui o nella scheda del distributore: la **foto del display** che ha letto Claude, ritagliata
  al centro (toccandola si vede intera), con spesa, litri, prezzo, distributore e consumo dal pieno prima. La foto resta nel telefono
  (`Android/data/org.prandoni.autoobd/files/foto-rifornimenti/<ms>.jpg`) e sparisce se il rifornimento si annulla.
- **Distributori (dalla 2.44):** per ognuno nome, comune, indirizzo, quante volte, prezzo medio pagato, km fatti con la sua benzina e i
  **km/l** di quei viaggi; in rosso se rende almeno il 5 % in meno della media, in verde se il 5 % in più (il confronto parte da 300 km),
  e il consumo vero "dal pieno al pieno" quando due pieni di fila sono allo stesso distributore. Come funziona: l'app salva la posizione
  del telefono col rifornimento (lo faceva già); il server di casa
  cerca il distributore più vicino, entro 150 m, nell'anagrafica ufficiale del Ministero (Osservaprezzi, scaricata una volta a
  settimana); se la posizione manca o è lontana (rifornimento scritto più tardi) usa le soste del GPS nelle 3 ore prima, entro 60 m.
  La benzina di un rifornimento si consuma nei viaggi fino al rifornimento dopo: i loro km/l (stima del dongle) vanno a quel distributore.
  Vale anche per i rifornimenti di prima. L'app chiede i dati a casa aprendo
  la scheda Viaggi: subito se non li ha, poi una volta al giorno, e dopo un rifornimento nuovo ogni 2 minuti finché il server non l'ha
  collegato al suo distributore (dalla 2.45). **Toccando un distributore** si apre la sua **scheda** (dalla 2.48): mappa col punto,
  pulsanti **Google Maps** (foto, orari, recensioni, indicazioni) e **Street View** (si apre sul punto, ma girato a caso: ci si gira col
  dito), gestore, rifornimenti/litri/spesa, **prezzo di oggi** lì (self e servito, con il giorno in cui il distributore l'ha comunicato,
  verde se sotto la media vicino a casa, rosso se sopra) contro la media vicino a casa e in Italia, resa della sua benzina e l'elenco dei
  rifornimenti fatti lì, ognuno con i km fatti dopo e i loro km/l. Dati dal Ministero (anagrafica e prezzi di Osservaprezzi); una foto
  dentro l'app vorrebbe una chiave a pagamento di Google, per questo si passa da Google Maps.
- L'elenco dei viaggi è diviso per giorno (Oggi, Ieri, poi la data). Ogni viaggio è una scheda con la **miniatura del
  percorso**, orari, durata, soste, velocità massima, km e km/l: verde se meglio della media del mese, ambra se peggio.
  Bordo rosso = durante il viaggio è scattato un allarme.
- Toccando un viaggio: **percorso grande sulla mappa** (OpenStreetMap scurita, dalla 2.10; si sposta e si ingrandisce
  col dito; senza rete resta il percorso su fondo scuro), colorato per velocità (pallino bianco partenza, azzurro arrivo,
  quadrati gialli le soste; se si parte e si torna nello stesso posto la partenza è un anello bianco attorno all'arrivo), **tre numeri chiave** (distanza, durata, km/l), **grafico della velocità** con la scala
  (0, 50, 90, 130), gli orari e la media tratteggiata, poi guida e soste, velocità, benzina e carburante (percentuale
  alla partenza e all'arrivo, più i litri rimasti; i viaggi registrati prima della 2.6.4, quando l'app scambiava i litri
  per percentuale, vengono convertiti in lettura);
  **Dati tecnici** apre giri, temperatura, tensione minima. **Apri in Google Maps** in fondo; **Elimina** sta nel
  menu ⋮ in alto (solo dal telefono: i dati a casa restano).

### Pedaggi (dalla 2.15)

Sezione **Pedaggi** nella scheda Viaggi: spesa dell'anno da fattura, stima ancora da confermare, ultima fattura; con
**Fatture e passaggi** si vede l'elenco.

- **Caricare una fattura UnipolMove:** aprirla nel lettore PDF del telefono, **Condividi → Auto OBD** (Samsung la mette sotto *Altro*
  finché non la si usa spesso). Va bene anche con più PDF insieme. Una finestrella dice cosa è stato registrato, poi si torna al lettore.
  Serve la rete: se manca, **Riprova**. Mandarla due volte non crea doppioni.
- **Caselli dal GPS:** a fine viaggio l'app controlla se il percorso passa a meno di 60 m da un casello (`assets/caselli.csv`,
  circa 1.000 varchi da OpenStreetMap, © OpenStreetMap contributors, ODbL; si rifà con [`caselli/genera.py`](../caselli/genera.py))
  e usa l'ultimo prezzo pagato per quella tratta. Il costo ha la tilde (~2,00 €) finché non arriva la fattura; una tratta mai fatta resta
  senza prezzo.
- **Nel viaggio:** i pedaggi compaiono sulla scheda (🛣) e nel dettaglio, veri se c'è la fattura. Un addebito in un'ora senza viaggi
  registrati è segnato in rosso: da controllare, UnipolMove accetta contestazioni entro 60 giorni.
- **Costo del viaggio (2.16):** benzina + pedaggi sull'elenco, nel dettaglio, nel riepilogo e nell'avviso di fine viaggio. I prezzi della
  benzina arrivano dal ricevitore insieme alle fatture (`"prezzi"` in `pedaggi.json`). Un addebito va al viaggio più vicino, entro 5 minuti.
- **Caselli sulla mappa del viaggio (2.16):** cartellino ambra da confermare, verde in fattura, rosso se la fattura non lo riporta; toccandolo
  dice nome e ora. L'entrata sta sotto il punto e non ha prezzo, l'uscita sopra col prezzo della tratta.
- Codice: `Costo.kt` (conto), `Pedaggi.kt` (caselli, prezzi, fatture), `FatturaActivity.kt` (Condividi), `ui/PedaggiUi.kt`.

## Impostazioni (grafica dalla 2.26)

In fondo alla pagina: icona, versione e autore. Elenco a gruppi: icona, titolo e valore attuale; le voci con › aprono una
sottopagina, da cui si torna con **‹ Impostazioni** o col tasto indietro.

- In cima lo **stato dell'invio a casa**: verde "Tutto inviato a casa", oppure ambra con i file in coda (toccando si
  inviano subito), e l'ultimo viaggio.
- **Collegamenti**: orologio (acceso o spento, ultimo contatto), dongle OBD e autoradio (toccando si sceglie dall'elenco del Bluetooth), sosta massima a quadro spento.
- **La Golf**: dati dell'auto e scadenze (nella riga la più vicina, per esempio "revisione tra 24 giorni"; dentro il
  telaio e i sensori della centralina), allarmi, errori delle centraline.
- **Guida**: HUD sul parabrezza.
- **Casa e sistema**: invio a casa (indirizzo, token, cilindrata), controlli dei permessi (verde se è tutto a posto),
  diario, impostazioni di Android dell'app.

## Orologio (dalla 2.55)

L'app fa da ponte tra l'[orologio T-Watch](https://github.com/PaoloPrandoniTechnology/orologio-t-watch) e la casa, dalla 2.56 anche in casa, e gli passa le notifiche e le chiamate del telefono.
È fatta per non pesare sulla batteria:

- **Tra una volta e l'altra l'app è chiusa.** La ricerca la fa il chip Bluetooth, con la modalità più lenta di Android e un filtro solo per questo orologio; l'app si sveglia quando lo sente.
- **Il telefono si annuncia solo se ha qualcosa da consegnare**, per due minuti al massimo, e smette appena consegnato.
- Il collegamento dura il tempo delle domande e si chiude dopo 30 secondi di silenzio. Nessun uso del GPS.

**Notifiche**: passano quelle che suonano, non le silenziose, fisse, di musica, di servizio o fermate da Non disturbare. Restano in memoria finché l'orologio non le prende (le ultime 8, due ore al massimo) e vanno
solo a lui, cifrate: al server non arrivano. Si usa l'accesso alle notifiche che l'app ha già. Serve anche il permesso di annunciarsi in Bluetooth, che fa parte di «Dispositivi vicini»: l'app lo chiede **alla prima apertura dopo l'aggiornamento**.

Il server deve rispondere su `/orologio` ([formato](server.md)). Codice in `Orologio.kt` e `Navigatore.kt`, con test.

## Allarmi (dalla 2.0)

Controllati dal servizio una volta al secondo, anche ad app chiusa: suono, voce in italiano, notifica, strumento con
bordo rosso e riga nel diario. Suonano se la condizione dura
3 s (30 s per la carica della batteria) e non si ripetono prima di 5 minuti (12 ore per la riserva), anche tra un
viaggio e l'altro; si spengono quando il valore rientra con un margine del 3 %. Si attivano, disattivano e regolano in
Impostazioni → Allarmi. Nella 2.1 le regole vecchie della batteria salvate sul telefono vengono sostituite da sole.

Voce (dalla 2.4.2, `Voce.kt`): motore di sintesi Google (voci neurali) se installato. Dalla 2.4.3 la voce si sceglie in
Impostazioni → Allarmi dal menu "Voce" (le voci italiane installate: sui Samsung "-local" senza internet e "-network" online;
scegliendola la si sente subito); "automatica" = la migliore senza internet; frasi parlate in `Frasi` ("Attenzione, il motore si sta scaldando troppo: il liquido è a 108 gradi…"), gli
allarmi aggiunti a mano hanno una frase generica. Con l'autoradio collegata il volume media va al massimo per la
frase e poi torna com'era.

| Allarme | Condizione | Di partenza |
|---|---|---|
| Liquido troppo caldo | temperatura liquido > 105 °C | attivo |
| Batteria non in carica | tensione centralina < 12,8 V per 30 s, col motore acceso da almeno 30 s (in marcia è 14,5 V) | attivo |
| Batteria scarica | tensione batteria < 11,8 V col motore spento da oltre 1 minuto | attivo |
| Spia motore accesa | spia accesa | attivo |
| Giri alti a motore freddo | giri > 4000 con liquido < 60 °C | attivo |
| Riserva carburante | carburante < 10 % (media dell'ultimo minuto: la benzina sbatte nel serbatoio) | spento |

## Errori delle centraline: leggere e cancellare

**Perché prima l'airbag non si vedeva (fino alla 2.11).** Durante il viaggio l'app leggeva solo i codici OBD standard
(`03` e `07`), che arrivano **solo dalla centralina motore**: airbag, ABS, quadro e le altre non rispondono a quelle
domande. La spia motore (PID 01) è anche lei solo del motore.

**Lettura (dalla 2.12).** A ogni viaggio, 20 secondi dopo il collegamento al dongle, l'app interroga in UDS tutte le
centraline VW MQB di `Obd.CENTRALINE` (motore, cambio, ABS/ESP, airbag, quadro, gateway, elettronica centrale, sterzo,
clima, parcheggio, radar, infotainment, porte) con `19 02 09`: guasti presenti adesso o memorizzati. Quelle che l'auto
non ha rispondono NO DATA e si saltano. Si può rileggere quando si vuole: Impostazioni → **Errori delle centraline** →
"Leggi adesso" (con il viaggio collegato). La pagina mostra l'ultima lettura per centralina: dalla 2.26 il pezzo e il
guasto in parole semplici, cosa comporta, cosa fare, il codice e "presente adesso", "memorizzato" o "non riletto"; un guasto nuovo arriva in una
notifica. A casa i guasti finiscono in `dtc` con la centralina nel codice (dalla 2.14 con il numero VW come lo mostra VCDS, per esempio `Clima 328964`).

**Airbag e ABS letti davvero (dalla 2.26).** Il diario mostrava che l'airbag rispondeva solo a circa 3 letture su 20 e
l'ABS spesso diceva "occupata" e poi taceva: il dongle accorcia da solo l'attesa (`ATAT1`) e perdeva le centraline lente,
che sembravano senza guasti. Ora per ABS/ESP e airbag (per tutte con "Leggi adesso" e prima di cancellare) l'app riprova con l'attesa
massima (`ATAT0`, `ATSTFF`), poi rimette i tempi normali. Chi non risponde è elencato in **Senza risposta** e i suoi
guasti già noti restano, segnati "non riletto", invece di sparire. Provato con un dongle finto.

**La tabella dei codici** è in `app/src/main/assets/codici.csv`: per aggiungere un guasto basta una riga.

**Come leggere i codici (dalla 2.14).** Le centraline VW in UDS danno un numero interno a 24 bit: VCDS e OBDeleven lo
mostrano in decimale (per esempio `535060 Databus U1123 00`) e prendono descrizione e codice SAE da tabelle del
costruttore che non sono pubbliche. Fino alla 2.13 l'app ci metteva davanti la lettera dei codici OBD del motore
(`P0304`, `P0505`…): sigle finte, che sembravano guasti al motore. Ora l'app li
spiega con la sua tabella; per un numero che non c'è serve VCDS o OBDeleven. **ABS/ESP:** fino alla 2.13 rispondeva
sempre "occupata, riprova" (rifiuto 0x21) e non veniva mai letta; dalla 2.14 l'app riprova fino a 5 volte. Il diario
scrive i byte grezzi di ogni centralina con guasti ("risposta guasti «…»").

Le risposte con più guasti arrivano in più pezzi CAN: l'ELM deve mandare il "continua" (flow control) alla centralina
giusta (`ATFCSH` uguale alla domanda, `ATFCSM1`), altrimenti lo manderebbe all'indirizzo della risposta meno 8, che va
bene solo per il motore. Fino alla 2.11 non era impostato, perciò ogni risposta lunga si perdeva.

**Cancellazione.** "Cancella tutti gli errori", con il quadro acceso, il motore spento e il viaggio collegato. È l'unico
comando che scrive sull'auto. Per ogni centralina con guasti manda `14 FF FF FF` (se rifiutato riprova dopo la sessione
estesa `10 03`; se la centralina risponde "ci sto lavorando", `7F 14 78`, aspetta) e rilegge. L'esito per centralina
arriva in una notifica e nel diario, con il motivo in italiano se la centralina rifiuta (per esempio "condizioni non
adatte" o "serve un accesso protetto"). Un guasto ancora presente la centralina lo rimette subito: va prima riparato.
L'**airbag**, dopo un connettore staccato e riattaccato, di solito si cancella così; la spia si spegne al giro di quadro
dopo. La cancellazione azzera anche i test antinquinamento del motore (readiness), che si rifanno guidando.

**Pressione delle gomme.** La Golf 7 la controlla dalla velocità delle ruote (nessun sensore nelle valvole). L'avviso di
pressione bassa **non è un errore di centralina**: non si legge e non si cancella con l'OBD, e l'app non lo fa apposta.
Si gonfiano le quattro gomme alla pressione dell'etichetta nello sportello del carburante, poi dal menu dell'auto:
Impostazioni → Pneumatici (o Controllo pressione) → **SET** → Conferma. Memorizzare con una gomma sgonfia farebbe
prendere quella pressione come giusta. Se la spia lampeggia e poi resta accesa è un guasto del sistema, e allora compare
nella lettura sotto ABS/ESP.

## Consumo in km al litro (dalla 2.4)

L'app mostra il consumo in **km al litro** in tutti questi posti:
- gli strumenti nuovi "Km al litro" e "Km al litro del viaggio";
- la plancia di partenza e l'HUD;
- la notifica di fine viaggio;
- la scheda Viaggi.

Al primo avvio della 2.4, gli strumenti in l/100 km delle pagine già sistemate e dell'HUD diventano km/l. Dopo, chi
vuole può rimettere i vecchi strumenti in l/100 km. Nel database e in Home Assistant restano litri e l/100 km
(km/l = 100 ÷ l/100 km). Da fermo lo strumento mostra "–"; in rilascio mostra 99,9.

Come si stima la benzina (`Consumo` in `Elm.kt`, con test):
- l'aria aspirata si calcola dalla pressione del collettore, dai giri e dalla temperatura;
- benzina = aria ÷ (14,7 × λ), con λ la lambda comandata dalla centralina (PID 44);
- da λ 1,9 in su, a motore acceso, l'iniezione è tagliata (rilascio sopra circa 1300 giri, la centralina dichiara
  λ 2,0) e la benzina è **zero**.

Fino alla 2.3 si usava sempre λ = 1, e la lambda veniva letta solo ogni 10 s. Nei viaggi di prova questo
contava circa l'8,5 % di benzina in più, tutta nei rilasci. Dalla 2.4 la lambda si legge a ogni giro, insieme a giri
e velocità: un PID in più, quindi il giro è circa il 12 % più lento. I viaggi registrati prima non sono ricalcolati.
La stima usa un rendimento volumetrico tipico (0,85) che non è mai stato tarato con un pieno.

## Sensori della Golf 7 1.4 TSI

La centralina risponde a questi PID del modo 01: 01 03 04 05 06 07 0B 0C 0D 0E 0F 11 13 14 15 1C 1F 20 21 23 2E 2F 30 31
33 3C 40 41 42 43 44 45 46 47 49 4A 4C 56. **Mancano il flusso d'aria (MAF, 10) e la temperatura dell'olio (5C)**: il consumo
è stimato dalla pressione del collettore (speed-density) e il grafico dell'olio resta vuoto. Dalla 1.3 l'app legge anche
pedale (49), farfalla comandata (4C), carico assoluto (43), pressione benzina dell'iniezione diretta (23), temperatura del
catalizzatore (3C), lambda comandata (44) e le due sonde lambda (14, 15). Esclusi perché poco utili: 03, 13, 1C, 2E, 41, 45,
47, 4A, 56.

**Pedale (49) e farfalla (11) dalla 2.6.3.** Questi due PID non danno la corsa ma la tensione del sensore (0–5 V in
byte 0–255): la formula standard A·100/255 sulla Golf dava 15% a pedale alzato e 81% a fondo. Dai campioni dei
primi viaggi: pedale a riposo = 38, a fondo = 205 (il kickdown arriva a 224), farfalla chiusa = 32, tutta aperta = 225.
L'app ora riporta questi estremi a 0–100% (kickdown e rilascio restano dentro 0–100). Il PID 5A (pedale relativo,
già in percentuale) su questa centralina non c'è. I dati scritti prima della 2.6.3 restano nella vecchia scala.

**Carburante (2F) dalla 2.6.4.** La Golf non manda la percentuale ma i litri (A·100/255 = litri).
Ora l'app riporta la vera percentuale (litri × 2, al massimo 100%), quindi anche l'autonomia in Home Assistant è
giusta. Il viaggio scritto prima della 2.6.4 dà la metà.

**Controllati gli altri sensori.** Sono giusti con le formule SAE: velocità (combacia col
GPS: rapporto 1,001), giri, carico (anche oltre 100% quello assoluto, normale col turbo), pressione del collettore
(fino a 168 kPa con la turbo), temperature (aria aspirata a 0 °C solo nella partenza a freddo con −3 °C fuori),
anticipo (anche negativo quando il motore scalda il catalizzatore), correzioni della miscela, lambda (2 = iniezione
tagliata in rilascio), sonde, tensioni, farfalla comandata (4C, già 0–100%). Pressione benzina: andamento coerente
(140 bar al minimo, 197 a pieno carico, resta in pressione a motore spento), valore assoluto non confrontato con
un dato ufficiale del motore.

## I file del programma

| File | Cosa fa |
|---|---|
| `Elm.kt` | traduce le risposte dell'ELM327 (PID, maschere, VIN, codici errore) e stima il consumo — con test |
| `Linea.kt` | compone le righe InfluxDB — con test |
| `Obd.kt` | sessione col dongle: inizializzazione (ATZ, ATE0, ATSP0/ATSPA, ATSH7E0), letture |
| `Trasporto.kt` | Bluetooth classico (SPP) e BLE |
| `Voce.kt` | sintesi vocale (motore Google, voce italiana migliore) e frasi degli allarmi |
| `ViaggioService.kt` | servizio in primo piano: attesa dongle, ciclo di lettura, GPS, fine viaggio |
| `Coda.kt` | impostazioni, diario, coda su disco e invio (più JobScheduler per gli avanzi) |
| `Innesco.kt` | si accorge del collegamento all'autoradio e avvia il servizio |
| `Sensori.kt` (in `comune/`) | elenco dei sensori da mettere sulla plancia e valori dal vivo pubblicati ogni secondo |
| `Plancia.kt` (in `comune/`) | griglia degli strumenti (12 colonne) e salvataggio in `files/plancia.json` — con test |
| `Allarmi.kt` | regole e stato degli allarmi: durata minima, isteresi del 3 %, pausa tra due suonate — con test |
| `Archivio.kt` | viaggi salvati sul telefono in `files/viaggi/` (riepilogo `.json` + percorso `.punti`) — con test |
| `Hud.kt` (in `comune/`) | regole dell'HUD che non dipendono dallo schermo — con test |
| `Limiti.kt` | limite di velocità da OpenStreetMap (Overpass), strada più vicina e allineata alla marcia — con test |
| `Navigatore.kt` | prossima svolta dalla notifica di Google Maps (icona e distanza) — con test |
| `Orologio.kt` | ponte Bluetooth per l'orologio, notifiche e chiamate — con test |
| `Suono.kt` | avviso di eccesso di velocità generato al volo (due note morbide) — con test |
| `MainActivity.kt` | apre l'interfaccia |
| `ui/App.kt` | barra in alto (stato, Avvia/Ferma) e schede in basso |
| `ui/PlanciaScheda.kt`, `ui/Strumenti.kt` (in `comune/`) | plancia, modifica e disegno degli strumenti (lancetta, numero, barra, grafico, spia) |
| `ui/HudVista.kt` | la modalità HUD |
| `Vista3D.kt`, `ui/Vista3DSchermo.kt` | vista 3D: passa alla pagina GPS, sensori, dati dell'auto e svolta — i conti con test |
| `AutoService.kt` | la stessa vista sul display dell'auto con Android Auto |
| `InAuto.kt` | avvisi sul display dell'auto: riapri la vista 3D, casello passato |
| `Quieto.kt` | regola «Non disturbare» mentre l'HUD è aperto |
| `vista3d/` | sorgenti della pagina 3D; `npm ci` e `npm run build` la provano e la scrivono in `app/src/main/assets/vista3d.html` |
| `ui/ViaggiScheda.kt` | elenco e dettaglio dei viaggi, disegno del percorso |
| `ui/ImpostazioniScheda.kt` | impostazioni, allarmi, errori, controlli |
| `ui/Tema.kt` (in `comune/`) | colori, caratteri e cifre a larghezza fissa |
| `ui/Componenti.kt` | i pezzi comuni delle schermate: titoli, schede, righe, interruttori, pulsanti, campi, calendario |
| `ui/Icone.kt` | icone disegnate apposta (quadrante, percorso, auto, pompa, Bluetooth…) |
| `Codici.kt` | spiega i codici di errore con `assets/codici.csv` — con test |

## Se qualcosa non va

| Sintomo | Cosa fare |
|---|---|
| Pedaggi: casello non riconosciuto | GPS perso per più di 30 s in quel punto, o casello senza nome in OpenStreetMap: il costo arriva comunque con la fattura |
| In auto non c'è l'icona di Auto OBD | Android Auto ammette nel menu solo app del Play Store: vedi [Vista 3D e Android Auto](#vista-3d-e-android-auto-dalla-217) |
| HUD: c'è sempre il cartello di fine limiti | Serve il GPS e un viaggio in corso; la strada può non avere il limite in OpenStreetMap; il server Overpass a volte risponde in 40 s o è giù (si riprova dopo 30 s) |
| HUD: la freccia della svolta non compare | Serve Google Maps (con Waze non si può); permesso "Accesso alle notifiche" (Impostazioni → HUD); Maps deve essere in navigazione. Se non compare con Android Auto: chiudi e riapri l'HUD (ricollega il lettore delle notifiche, dalla 2.6.5) e guarda nel diario le righe "lettore notifiche …" e "notifica com.google.android.apps.maps …" |
| "Casa non raggiungibile" | Il server è spento, o l'indirizzo in Impostazioni → Invio a casa è sbagliato |
| Il dongle si scollega in viaggio | Vedi [Il dongle si scollega](#il-dongle-si-scollega-dalla-228): di solito è l'autoradio che scarica la rubrica |
| Salgo in auto e non succede niente | Diario dell'app: c'è "avvio (collegato all'autoradio …)"? Se no: autoradio giusta? batteria "senza restrizioni" e "mai in sospensione"? |
| Notifica "Sei in auto? Tocca per avviare" | Android ha bloccato l'avvio dal background: toccala. Se succede sempre, ricontrolla i punti batteria |
| "Dongle OBD non trovato" | Il pulsante del vLink è stato premuto? Dongle abbinato (o scelto come BLE)? Nel diario c'è l'errore del collegamento |
| "la centralina non risponde a 0100" | Quadro spento o dongle mal inserito; l'app riprova da sola per 10 minuti |
| "Token sbagliato (401)" | Il token nell'app non è quello del server |
| Batteria dell'auto scarica | Il vLink resta acceso se non lo spegni col pulsante: spegnilo quando lasci l'auto ferma a lungo |
| L'airbag (o un'altra centralina) ha la spia accesa ma l'app non la vede | Dalla 2.12 la lettura si fa a ogni viaggio e con "Leggi adesso" (Impostazioni → Errori delle centraline). Se la centralina non compare nemmeno così, nel diario c'è la riga "lettura guasti «…»" con la risposta: il dongle deve accettare `ATFCSH`/`ATFCSM1` |
| "Cancella tutti gli errori" non cancella l'airbag | Leggi l'esito nella notifica: "guasto ancora presente" = il connettore non fa contatto (va controllato); "condizioni non adatte" = quadro acceso, motore spento; "serve un accesso protetto" = quella centralina vuole un tester con il codice, l'app non lo fa. Dopo la cancellazione spegni e riaccendi il quadro |
| Avviso di pressione bassa delle gomme | Non è un errore di centralina e non si cancella dall'app: gonfia le gomme, poi menu dell'auto → Pneumatici → SET |
| Il viaggio resta aperto dopo che sono sceso | Il telefono è ancora collegato all'autoradio (succede se l'autoradio resta accesa): si chiude da solo dopo la sosta massima (Impostazioni → Collegamenti) o con Ferma |
| Uno strumento ha un aspetto diverso dagli altri della pagina | Ha uno stile suo: in modifica toccalo e scegli "Come la pagina" (o in Stile pagina: "Usa lo stile della pagina per tutti gli strumenti") |
| Un viaggio spezzato in due | Ti sei scollegato dall'autoradio durante la sosta (per esempio portando via il telefono): è il comportamento voluto |

### Il dongle si scollega (dalla 2.28)

**Causa, dal registro Bluetooth del telefono** (`adb shell dumpsys bluetooth_manager`). Nelle cadute in marcia Android
scrive `CONNECTION_TIMEOUT` con segnale forte (da −39 a −55): non è la distanza. Nella maggior parte dei casi l'autoradio
stava **scaricando la rubrica** (PBAP, 20–30 s, qualche minuto dopo la partenza): occupa il Bluetooth, il dongle
rallenta da 0,1 a oltre 1 s a risposta e a volte cade. Le cadute con segnale −95/−100 sono normali: si è scesi dall'auto.

**Cosa fa l'app:**
- una risposta in ritardo si aspetta, e non viene più scambiata per quella della domanda dopo;
- una lettura lenta, fino a 4 s, vale lo stesso;
- se il dongle tace per 10 s, o Android dice che è caduto, si riapre subito il collegamento; in marcia si riprova ogni secondo invece di 5;
- durante il viaggio il processore resta sveglio anche a schermo spento.

**Controllo nell'app (dalla 2.29):** Impostazioni → Collegamenti → **Rubrica all'autoradio**, verde se spenta, ambra se accesa. Toccandola si apre
la pagina di quell'autoradio con l'interruttore. L'app non può spegnerlo da sola: Android lo riserva al sistema (`BLUETOOTH_PRIVILEGED`, provato).
Lo stato viene da `BluetoothDevice.getPhonebookAccessPermission()`, la pagina dall'azione Samsung `DEVICE_PROFILES_SETTINGS`; se un
aggiornamento le toglie, la voce dice "stato non leggibile" e si apre l'elenco Bluetooth.

### Che auto è e cosa va scritto a mano (dalla 2.30)

In Impostazioni → Dati dell'auto e scadenze:

- **Letti dall'auto:** modello, anno modello e fabbrica dal telaio (decodifica nel telefono: il telaio non va a nessun sito); motore e cambio dalle
  centraline, una volta sola, al primo viaggio in cui il motore risponde (UDS `22`, sola lettura: F1AD sigla, F197 sistema, F187 pezzo).
  Il telaio delle VW europee non contiene motore, cambio né allestimento. Cambio "manuale (dedotto)": la centralina del cambio non ha mai risposto.
- **Da inserire a mano:** i dati mancanti o che non tornano, con dove trovarli. Spariscono quando sono compilati. Una scadenza passata, o un bollo che non
  cade a fine mese, viene segnalato.
- **Non automatizzabili:** revisione (Portale dell'Automobilista, con captcha), assicurazione (per targa solo se è attiva), bollo.

Corretto anche un falso errore dell'ABS (11184810): era il riempitivo del CAN, letto quando prima della risposta arrivava un "occupata".
