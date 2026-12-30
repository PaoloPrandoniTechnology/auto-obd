package org.prandoni.autoobd

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.BatteryManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Servizio in primo piano: attende il dongle, registra il viaggio (con le soste a quadro spento), lo chiude quando ci si scollega dall'autoradio. */
@SuppressLint("MissingPermission")
class ViaggioService : Service(), LocationListener {
    companion object {
        const val AVVIA = "avvia"
        const val FERMA = "ferma"
        @Volatile var attivo = false
        @Volatile var salvati = 0       // viaggi archiviati da quando gira l'app: la radio collegata ne riceve l'elenco nuovo
        /** Il percorso del viaggio in corso, copiato a ogni punto nuovo: la radio lo disegna man mano. */
        @Volatile var percorsoOra: List<Punto> = emptyList()
        @Volatile var stato = "fermo"
        @Volatile var cancellaErrori = false   // chiesto dall'app, lo fa il giro di letture col dongle già collegato
        @Volatile var leggiGuasti = false      // idem: rilegge subito i guasti di tutte le centraline
        /** Un viaggio aperto adesso; false mentre il servizio aspetta solo il dongle. */
        @Volatile var inViaggio = false
        @Volatile private var fineViaggio = false   // chiude il viaggio, ma con la radio collegata il servizio resta in attesa del prossimo
        @Volatile private var subito = false        // nuovo viaggio chiesto dalla radio: niente attese
        /** Fermato a mano con la radio collegata: niente ripartenze da sole finché non si ricollega la radio o non lo riavvia lui. */
        @Volatile var fermatoAMano = false

        fun avvia(ctx: Context, motivo: String) {
            fermatoAMano = false
            ctx.startForegroundService(Intent(ctx, ViaggioService::class.java).setAction(AVVIA).putExtra("motivo", motivo))
        }

        /**
         * "Sono in auto?": la radio è collegata e il servizio non gira, quindi parte. Lo chiamano l'app aperta, il riavvio del telefono,
         * l'aggiornamento dell'app e il collegamento della radio, oltre al Bluetooth ([Innesco]): se un segnale si perde, c'è l'altro.
         */
        fun seInAuto(ctx: Context, motivo: String): Boolean {
            val imp = Impostazioni(ctx)
            if (attivo || fermatoAMano || imp.dongle.isEmpty() || imp.autoradio.isEmpty() || !RadioService.inAuto(ctx, imp)) return false
            return try { avvia(ctx, "collegato all'autoradio ($motivo)"); true } catch (e: Exception) { Diario.scrivi(ctx, "viaggio non avviato ($motivo): $e"); false }
        }

        /** Tasto "Nuovo viaggio" della radio: chiude quello aperto e ne comincia un altro. Il testo è l'esito da mostrare sulla radio. */
        fun nuovoViaggio(ctx: Context): String = when {
            !attivo -> try { avvia(ctx, "nuovo viaggio dalla radio"); "Viaggio avviato" } catch (e: Exception) { "Viaggio non avviato: ${e.message}" }
            inViaggio -> { subito = true; fineViaggio = true; "Viaggio chiuso: il nuovo parte adesso" }
            else -> { subito = true; "Il viaggio parte appena risponde il dongle" }
        }

        /** Un viaggio rimasto aperto da un crash e troppo vecchio per riprenderlo: si chiude all'ora dell'ultimo salvataggio. */
        @Synchronized fun chiudiVecchio(ctx: Context) {
            val r = Ripresa.leggi(ctx.filesDir) ?: return
            if (inViaggio || r.recente(Impostazioni(ctx).sostaMax, System.currentTimeMillis())) return
            archivia(ctx, r, r.ultimo, "interrotto, chiuso all'ultimo salvataggio")
            Coda.salva(ctx); Coda.programma(ctx)
        }

        /** Un avviso per tipo ([titolo]): "Viaggio finito" non copre più "Errori delle centraline". */
        fun avvisa(ctx: Context, titolo: String, testo: String) {
            canali(ctx)
            val apri = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            ctx.getSystemService(NotificationManager::class.java).notify(titolo, 2, Notification.Builder(ctx, "avvisi")
                .setSmallIcon(R.drawable.avviso).setContentTitle(titolo).setContentText(testo).setStyle(Notification.BigTextStyle().bigText(testo)).setContentIntent(apri).setAutoCancel(true).build())
        }

        /**
         * Fine del viaggio: riga per casa, pedaggi, archivio del telefono, totale dei km. Serve sia alla fine normale sia a un viaggio
         * interrotto da un crash; il viaggio salvato su disco si toglie comunque, così un errore qui non si ripete a ogni avvio.
         */
        @Synchronized fun archivia(ctx: Context, r: Ripresa, arrivo: Long, motivo: String) { try {
            val imp = Impostazioni(ctx)
            val tag = mapOf("auto" to imp.autoTag, "viaggio" to r.id)
            val durata = (arrivo - r.inizio) / 1000.0
            val guida = durata - r.tempoSosta / 1000.0
            val km = r.km; val litri = r.litri
            r.carbFine?.let { imp.ultimoCarburante = it }
            val datiDopo = imp.datiAuto.conViaggio(km).also { imp.datiAuto = it }
            imp.contatore = imp.contatore?.plus(km)
            Linea.riga("viaggio", tag, mapOf("km" to km, "durata_s" to durata, "durata_guida_s" to guida, "durata_sosta_s" to r.tempoSosta / 1000.0,
                "soste" to r.soste.toDouble(), "litri" to litri,
                "consumo_medio" to (if (km > 0.5) litri / km * 100 else null), "vel_max" to r.velMax,
                "vel_media" to (if (guida > 0) km / (guida / 3600) else null), "giri_max" to r.giriMax.takeIf { it > 0 }, "dongle" to r.conDongle,
                "temp_max_liquido" to r.tempMax, "tensione_min" to r.tensMin, "carburante" to r.carbFine, "km_totali" to datiDopo.kmTotali,
                "lat_fine" to r.latFine, "lon_fine" to r.lonFine), arrivo)?.let { Coda.aggiungi(ctx, it) }
            val percorso = r.percorso.filter { it.t <= arrivo }
            val stime = try { Pedaggi.stima(ctx, percorso) } catch (e: Exception) { Diario.scrivi(ctx, "pedaggi non stimati: $e"); emptyList() }
            Pedaggi.righe(tag, stime, arrivo).forEach { Coda.aggiungi(ctx, it) }
            val costo = try { Costo.di(litri, arrivo, emptyList(), stime, false, Pedaggi.prezzi(ctx)).testo } catch (_: Exception) { null }
            val riepilogo = "%s · %.1f km · %.0f min · %s".format(Locale.ITALY,
                SimpleDateFormat("dd/MM HH:mm", Locale.ITALY).format(Date(r.inizio)), km, durata / 60,
                Consumo.kmLitroMedio(km, litri)?.let { "%.1f km/l".format(Locale.ITALY, it) } ?: "consumo n.d.") +
                (if (r.soste > 0) " · ${r.soste} ${if (r.soste == 1) "sosta" else "soste"}" else "") + (if (r.conDongle) "" else " · senza dongle")
            val conCosto = listOfNotNull(riepilogo, costo).joinToString(" · ")
            imp.ultimoViaggio = conCosto
            if (km > 0.05 || percorso.size > 1) try {
                Archivio.salva(ctx.filesDir, ViaggioSalvato(r.id, r.inizio, arrivo, km, durata, guida, r.tempoSosta / 1000.0, r.soste, litri,
                    if (km > 0.5) litri / km * 100 else null, r.velMax, if (guida > 0) km / (guida / 3600) else null, r.giriMax, r.tempMax, r.tensMin,
                    r.carbInizio, r.carbFine, r.allarmi, r.luoghiSoste, if (r.conDongle) "" else "gps"), percorso)
                salvati++
            } catch (e: Exception) { Diario.scrivi(ctx, "archivio del viaggio non salvato: $e") }
            Diario.scrivi(ctx, "viaggio ${r.id} finito ($motivo): $riepilogo")
            if (km > 0.2) avvisa(ctx, "Viaggio finito", conCosto)
        } catch (e: Exception) { Diario.scrivi(ctx, "chiusura del viaggio ${r.id} non riuscita: $e") }
        finally { Ripresa.togli(ctx.filesDir) } }

        fun canali(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).run {
            createNotificationChannel(NotificationChannel("viaggio", "Viaggio in corso", NotificationManager.IMPORTANCE_LOW))
            createNotificationChannel(NotificationChannel("avvisi", "Avvisi", NotificationManager.IMPORTANCE_DEFAULT))
            createNotificationChannel(NotificationChannel("allarmi", "Allarmi di guida", NotificationManager.IMPORTANCE_HIGH))
            createNotificationChannel(NotificationChannel("abbinamento", "Abbinamento dei permessi", NotificationManager.IMPORTANCE_HIGH))   // si vede sopra la pagina del codice
        }

        private const val ATTESA_DONGLE = 10 * 60_000L
        private const val RIPETI_DONGLE = 60_000L
        private const val SILENZIO = 15_000L          // centralina muta per 15 s: quadro spento o dongle inceppato, decide il GPS (Silenzio)
        private const val TOLLERANZA = 30_000L        // l'autoradio può sparire per qualche secondo senza chiudere il viaggio
        // 0x42 a ogni giro: dopo uno Start&Stop la tensione dell'avviamento non deve restare in memoria per 10 s
        // 0x44 (lambda comandata) a ogni giro dalla 2.4: dice quando l'iniezione è tagliata, serve al consumo
        private val VELOCI = listOf(0x0C, 0x0D, 0x04, 0x11, 0x49, 0x10, 0x0B, 0x42, 0x44)
        private val LENTI = listOf(0x05, 0x0F, 0x46, 0x2F, 0x0E, 0x06, 0x07, 0x33, 0x5C, 0x1F,
            0x23, 0x3C, 0x43, 0x4C, 0x14, 0x15)
        private val CAMPI = mapOf(
            0x0C to "giri", 0x0D to "velocita", 0x04 to "carico", 0x11 to "farfalla", 0x10 to "maf", 0x0B to "map",
            0x05 to "temp_liquido", 0x0F to "temp_aria", 0x46 to "temp_esterna", 0x2F to "carburante", 0x42 to "tensione_ecu",
            0x0E to "anticipo", 0x06 to "trim_breve", 0x07 to "trim_lungo", 0x33 to "pressione_baro", 0x5C to "temp_olio",
            0x1F to "tempo_avvio", 0x31 to "km_da_cancellazione", 0x21 to "km_con_spia",
            0x49 to "pedale", 0x4C to "farfalla_comandata", 0x23 to "pressione_benzina", 0x3C to "temp_catalizzatore",
            0x43 to "carico_assoluto", 0x44 to "lambda", 0x14 to "sonda1_v", 0x15 to "sonda2_v", 0x30 to "avviamenti_da_cancellazione",
        )
    }

    private lateinit var imp: Impostazioni
    @Volatile private var ferma = false
    private var lavoro: Thread? = null
    private var gpsThread: HandlerThread? = null
    @Volatile private var posizione: Location? = null
    @Volatile private var ultimaMarcia = 0L
    private val inSilenzio = java.util.concurrent.ConcurrentLinkedQueue<Location>()   // posizioni con la centralina muta
    @Volatile private var silenzio = false
    private var gpsAttivo = false
    @Volatile private var caselli: Pedaggi.DalVivo? = null      // del viaggio in corso
    // l'autoradio si è scollegata (quadro spento o sceso dall'auto): niente più attese lunghe del dongle
    @Volatile private var trasporto: Trasporto? = null   // il dongle aperto adesso
    @Volatile private var apertoDa = 0L
    @Volatile private var autoradioVia = false
    @Volatile private var autoradioViaDa = 0L
    private fun autoradioPersa() = autoradioVia && System.currentTimeMillis() - autoradioViaDa > TOLLERANZA
    /** La radio è collegata, o è sparita da meno di 30 s: finché è così il servizio aspetta il prossimo viaggio, senza limiti di tempo. */
    private fun conRadio() = autoradioCollegata || (autoradioVia && !autoradioPersa())
    private var voce: TextToSpeech? = null
    @Volatile private var voceOk = false
    @Volatile private var autoradioCollegata = false   // la voce esce dall'autoradio: la si alza al massimo
    private var volumePrima = -1; private var frasiInCorso = 0; private var fuoco: AudioFocusRequest? = null   // sotto synchronized(this)
    // come le frasi lette dalla radio (RadioService): la musica si abbassa da sola mentre parla la voce
    private val usoVoce = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    /**
     * Con l'autoradio collegata il volume media va al massimo per la frase e torna com'era dopo l'ultima in coda; intanto la musica è
     * abbassata. Ogni frase conta, anche senza radio: prima una frase non contata faceva tornare giù il volume a metà della successiva.
     */
    private fun parla(testo: String, id: String) {
        val am = getSystemService(AudioManager::class.java)
        synchronized(this) {
            if (frasiInCorso++ == 0) {
                fuoco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(usoVoce).build().also { am.requestAudioFocus(it) }
                if (autoradioCollegata) try {
                    volumePrima = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
                } catch (e: Exception) { log("volume non alzato: $e") }
            }
        }
        val t = voce ?: return fineFrase()
        Voce.imposta(this, t)   // la voce scelta può essere cambiata durante il viaggio
        t.setAudioAttributes(usoVoce)
        if (t.speak(testo, TextToSpeech.QUEUE_ADD, null, id) != TextToSpeech.SUCCESS) fineFrase()
    }

    private fun fineFrase() = synchronized(this) {
        if (frasiInCorso > 0) frasiInCorso--
        if (frasiInCorso == 0) {
            val am = getSystemService(AudioManager::class.java)
            if (volumePrima >= 0) { try { am.setStreamVolume(AudioManager.STREAM_MUSIC, volumePrima, 0) } catch (_: Exception) {}; volumePrima = -1 }
            fuoco?.let { am.abandonAudioFocusRequest(it) }; fuoco = null
        }
    }

    private val allarmiViaggio = mutableListOf<String>()   // per l'archivio sul telefono

    private fun suonaAllarme(a: Allarme, valore: Double?) {
        val s = Sensori.di(a.sensore)
        val testo = a.nome + (if (s != null && !s.sino && valore != null) ", %.${s.dec}f %s".format(Locale.ITALY, valore, s.unita) else "")
        log("ALLARME: $testo")
        allarmiViaggio += testo
        Suono.bip()
        if (voceOk && Impostazioni(this).voce) parla(Frasi.di(a, valore), a.id)
        val apri = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        getSystemService(NotificationManager::class.java).notify(a.id, 10, Notification.Builder(this, if (Quieto.attivo) "viaggio" else "allarmi")   // con l'HUD aperto l'allarme è già lì
            
            .setSmallIcon(R.drawable.avviso).setContentTitle("⚠ " + a.nome).setContentText(Allarmi.testo(a))
            .setContentIntent(apri).setAutoCancel(true).build())
    }
    // si risale in auto mentre il viaggio di prima si sta ancora inviando: se ne apre subito un altro
    @Volatile private var inChiusura = false
    @Volatile private var ricomincia = false
    private val ricevitore = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
            // caduto: chi aspetta una risposta lo sa subito e ricollega. Un avviso arrivato in ritardo non deve chiudere il collegamento appena riaperto
            if (d.address == imp.dongle && i.action == BluetoothDevice.ACTION_ACL_DISCONNECTED && SystemClock.elapsedRealtime() - apertoDa > 3000) trasporto?.chiudi()
            if (d.address != imp.autoradio) return
            autoradioVia = i.action == BluetoothDevice.ACTION_ACL_DISCONNECTED
            if (autoradioVia) autoradioViaDa = System.currentTimeMillis()
            autoradioCollegata = !autoradioVia
            if (inChiusura) ricomincia = !autoradioVia
            log(if (autoradioVia) "autoradio scollegata" else "autoradio ricollegata")
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        imp = Impostazioni(this)
        if (intent?.action == FERMA) {
            // con la radio collegata "Ferma" chiude il viaggio e il servizio aspetta il prossimo; senza viaggio, o senza radio, si spegne
            if (inViaggio && conRadio()) fineViaggio = true
            else { ferma = true; if (conRadio()) fermatoAMano = true }
            if (lavoro?.isAlive != true) stopSelf(); return START_NOT_STICKY
        }
        // riaperto da Android dopo averlo chiuso: si riparte solo in auto o con un viaggio da riprendere
        if (intent == null && !RadioService.inAuto(this, imp) && Ripresa.leggi(filesDir)?.recente(imp.sostaMax, System.currentTimeMillis()) != true) {
            if (lavoro?.isAlive != true) { Thread { chiudiVecchio(this) }.start(); stopSelf() }
            return START_NOT_STICKY
        }
        canali(this)
        if (!primoPiano()) { stopSelf(); return START_NOT_STICKY }
        if (lavoro?.isAlive == true) return START_STICKY
        attivo = true; ferma = false
        val motivo = intent?.getStringExtra("motivo") ?: "riaperto da Android"
        lavoro = Thread {
            try { esegui(motivo); while (ricomincia && !ferma) esegui("collegato all'autoradio durante l'invio") } catch (e: Throwable) { log("errore imprevisto: $e") }
            finally { chiudi() }
        }.apply { start() }
        return START_STICKY      // se Android chiude l'app a metà viaggio la riapre, e il viaggio salvato si riprende
    }

    /** Avvio in primo piano; se Android non concede la posizione dal background, si parte senza GPS. */
    private fun primoPiano(): Boolean {
        val n = notifica("In attesa del dongle OBD… premi il pulsante")
        val bt = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        try {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                startForeground(1, n, bt or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION); gpsAttivo = true; return true
            }
        } catch (e: Exception) { log("GPS non concesso in background ($e): viaggio senza posizione") }
        return try { startForeground(1, n, bt); gpsAttivo = false; true }
        catch (e: Exception) { log("Android non permette il servizio: $e"); false }
    }

    private fun log(m: String) = Diario.scrivi(this, m)

    /**
     * Legge i guasti di tutte le centraline, li salva per la scheda Impostazioni → Errori e li manda a casa ("dtc" con
     * la centralina nel codice). Avvisa dei guasti nuovi; se la lettura è stata chiesta a mano ([chiesto]) avvisa comunque con l'esito.
     */
    private fun controllaGuasti(obd: Obd, tag: Map<String, String>, chiesto: Boolean) {
        val (letti, risposte, mute) = obd.guasti(aFondo = chiesto) ?: return
        if (risposte == 0) { if (chiesto) avviso("Errori delle centraline", "Nessuna centralina ha risposto"); return }
        val ora = System.currentTimeMillis()
        val prima = imp.guasti.map { it.centralina to it.codice }.toSet()
        // chi stavolta non ha risposto non è guarito: i suoi guasti restano in elenco, non presenti adesso
        val g = letti + imp.guasti.filter { it.centralina in mute }.map { it.copy(presente = false) }
        imp.guasti = g; imp.guastiOra = ora; imp.mute = mute
        g.forEach {
            Linea.riga("dtc", tag + mapOf("codice" to "${it.centralina} ${it.codice}", "stato" to if (it.centralina in mute) "non riletto" else if (it.presente) "presente" else "memorizzato"),
                mapOf("presente" to 1.0), ora)?.let { r -> Coda.aggiungi(this, r) }
        }
        val nuovi = g.filter { (it.centralina to it.codice) !in prima }
        if (nuovi.isNotEmpty() || chiesto) avviso("Errori delle centraline",
            if (g.isEmpty()) "Nessun errore in $risposte centraline" + if (chiesto && mute.isNotEmpty()) ". Senza risposta: ${mute.joinToString()}" else ""
            else (if (nuovi.isNotEmpty() && !chiesto) "Nuovi: " else "") + (nuovi.ifEmpty { g }).joinToString("\n") { "${it.centralina}: ${Codici.di(this).spiega(it.centralina, it.codice).titolo}" })
    }

    private fun notifica(testo: String): Notification {
        val apri = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, ViaggioService::class.java).setAction(FERMA), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "viaggio").setSmallIcon(R.drawable.avviso).setContentTitle("Auto OBD")
            .setContentText(testo).setOngoing(true).setContentIntent(apri)
            .addAction(Notification.Action.Builder(null, "Ferma", stop).build()).build()
    }

    private fun avviso(titolo: String, testo: String) = avvisa(this, titolo, testo)

    private fun aggiorna(testo: String) {
        stato = testo
        getSystemService(NotificationManager::class.java).notify(1, notifica(testo))
    }

    private fun apri(): Trasporto {
        val ad = getSystemService(BluetoothManager::class.java).adapter
        try { ad.cancelDiscovery() } catch (_: SecurityException) {}
        return apriTrasporto(this, ad.getRemoteDevice(imp.dongle), imp.dongleBle).also { trasporto = it; apertoDa = SystemClock.elapsedRealtime() }
    }

    /**
     * Aspetta l'auto accesa. Il dongle resta aperto e a quadro spento gli si chiede ogni 3 s se la centralina risponde, col protocollo
     * già noto: il viaggio si aggancia in pochi secondi e il Bluetooth non si riapre di continuo mentre si collega la radio. Se il dongle
     * non si apre si riprova con pause che si allungano fino a 30 s. [Muto] se il GPS dice che l'auto va e il dongle tace.
     * [serveSpento]: dopo "fermato a mano" il viaggio nuovo aspetta un giro di quadro (o che l'auto si muova).
     */
    private fun attendi(serveSpento: Boolean, ancora: () -> Boolean): Pair<Trasporto, Obd>? {
        if (imp.dongle.isEmpty()) return Muto to Obd(Muto, ::log)      // solo nella build di prova, vedi esegui()
        var spento = !serveSpento
        var pausa = 5_000L; var n = 0
        var o: Obd? = null
        try {
            while (!ferma && !autoradioPersa() && ancora()) {
                val mossa = partita() != null
                if (subito) { subito = false; spento = true; pausa = 5_000L }
                try {
                    val obd = o ?: Obd(apri(), ::log).also { n++; log("collegato al dongle via ${trasporto?.nome} (tentativo $n)"); it.prepara(imp.protocollo) }
                    o = obd; pausa = 5_000L
                    if (obd.quadroAcceso()) {
                        if (spento || mossa) {
                            o = null
                            if (obd.inizializza(imp.protocollo)) return trasporto!! to obd
                            trasporto?.chiudi()                                 // si riprova da capo, col protocollo fisso
                        }
                    } else spento = true
                    aggiorna(if (spento) "Dongle collegato, accendi il quadro…" else "Viaggio fermato: il prossimo parte quando riaccendi il motore")
                } catch (e: InterruptedException) { throw e
                } catch (e: Exception) {
                    trasporto?.chiudi(); o = null; n++
                    if (n == 1 || n % 12 == 0) log("dongle non raggiungibile (tentativo $n): ${e.message}")
                    aggiorna(if (conRadio()) "In attesa del dongle OBD…" else "In attesa del dongle OBD… (fino a 10 min)")
                }
                if (mossa) return Muto to Obd(Muto, ::log)            // in marcia col dongle muto: si segue il GPS
                Thread.sleep(if (o != null) 3000 else pausa)
                if (o == null) pausa = minOf(pausa * 2, 30_000L)
            }
            return if (!ferma && partita() != null) Muto to Obd(Muto, ::log) else null
        } finally { if (o != null) trasporto?.chiudi() }
    }

    /** Si aspetta il dongle col GPS acceso: da quando l'auto è in marcia ([Silenzio.partenza]), null se è ferma o il telefono non è in auto. */
    private fun partita(): Long? = if (!silenzio || !(autoradioCollegata || autoradioVia)) null
        else Silenzio.partenza(inSilenzio.map { Punto(it.time, it.latitude, it.longitude, it.speed * 3.6) })

    private fun aspettaLaPartenza() { inSilenzio.clear(); silenzio = true; avviaGps() }

    private fun esegui(motivo: String) {
        // la build di prova senza dongle registra col solo GPS: così si prova un viaggio sull'emulatore, col GPS finto
        if (imp.dongle.isEmpty() && !BuildConfig.DEBUG) { log("nessun dongle scelto nell'app"); return }
        ricomincia = false
        log("avvio ($motivo): cerco ${imp.dongleNome}")
        if (voce == null) voce = Voce.crea(this) { t ->
            voceOk = t != null
            t?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) = fineFrase()
                @Deprecated("") override fun onError(id: String?) = fineFrase()
                override fun onStop(id: String?, interrupted: Boolean) = fineFrase()
            })
        }
        // partito dall'autoradio (anche col tocco sulla notifica dell'avvio bloccato) o già collegato; se no lo dirà il prossimo collegamento
        autoradioCollegata = motivo.startsWith("collegato all'autoradio") || motivo == "tocco sulla notifica" || RadioService.inAuto(this, imp)
        autoradioVia = false
        registerReceiver(ricevitore, IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED); addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }, RECEIVER_EXPORTED)
        val uploader = Thread { while (!ferma) { try { Thread.sleep(30_000); Coda.invia(this) } catch (_: InterruptedException) { break } catch (e: Exception) { } } }
        uploader.start()
        // a schermo spento il processore si addormenta tra una domanda e l'altra e le risposte aspettano
        val sveglio = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "autoobd:viaggio").apply { acquire() }
        try {
            chiudiVecchio(this)
            // con la radio collegata si aspetta senza limiti (quadro acceso dopo 12 minuti, ripartenza dopo una sosta lunga o dopo "Ferma");
            // senza radio (tasto, Android Auto) 10 minuti, e 3 dopo ogni viaggio
            var limite = System.currentTimeMillis() + ATTESA_DONGLE
            var viaggi = 0; var serveSpento = false
            aspettaLaPartenza()
            while (!ferma) {
                val (t, obd) = attendi(serveSpento) { conRadio() || System.currentTimeMillis() < limite } ?: break
                val come = viaggio(t, obd)
                viaggi++
                if (ferma) return
                serveSpento = come == "fermato a mano"
                limite = System.currentTimeMillis() + 3 * 60_000L
                aggiorna(if (conRadio()) "Viaggio finito: il prossimo parte da solo" else "Viaggio finito, attendo un'eventuale ripartenza…")
                aspettaLaPartenza()
            }
            if (autoradioPersa() && !ferma) return log("autoradio scollegata" + (if (viaggi > 0) "" else " prima del dongle") + ": servizio fermato")
            if (viaggi > 0) return log(if (ferma) "fermato a mano" else "nessuna ripartenza: servizio fermato")
            log(if (ferma) "fermato a mano" else "dongle o centralina non trovati in 10 minuti")
            if (!ferma) avviso("Dongle OBD non trovato", "Nessun viaggio registrato. Tocca per aprire l'app.")
        } finally {
            inChiusura = true
            uploader.interrupt()
            try { Coda.salva(this); if (!Coda.invia(this)) Coda.programma(this) }
            finally { sveglio.release(); try { unregisterReceiver(ricevitore) } catch (_: Exception) {}; inChiusura = false }
        }
    }

    /** Un viaggio, dall'aggancio alla fine; ritorna il motivo della fine. */
    private fun viaggio(primo: Trasporto, primoObd: Obd): String {
        var t = primo
        var obd = primoObd
        val senza = primo === Muto
        if (!senza) {
            silenzio = false
            imp.protocollo = obd.protocollo
            if (imp.vin.isEmpty()) obd.vin()?.let { imp.vin = it; log("VIN $it") }
            getSystemService(NotificationManager::class.java).cancel("Il dongle è spento", 2)
        }
        // un viaggio lasciato a metà da un crash o da un riavvio, salvato da meno della sosta massima: si continua quello
        val r = Ripresa.leggi(filesDir)?.takeIf { it.recente(imp.sostaMax, System.currentTimeMillis()) }
        var conDongle = !senza || r?.conDongle == true
        inViaggio = true; fineViaggio = false

        val inizio = r?.inizio ?: (if (senza) partita() else null) ?: System.currentTimeMillis()
        val id = r?.id ?: SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date(inizio))
        val tag = mapOf("auto" to imp.autoTag, "viaggio" to id)
        if (r != null) log("viaggio $id ripreso dopo un'interruzione (%.1f km fin qui)".format(Locale.ITALY, r.km))
        else log("viaggio $id iniziato" + if (senza) " senza dongle: seguo il GPS" else "")
        if (senza && r == null) {
            avviso("Il dongle è spento", "Registro il viaggio col solo GPS. Quando sei fermo premi il pulsante del dongle.")
            if (voceOk && imp.voce) parla("Il dongle è spento. Registro il viaggio col solo GPS. Quando sei fermo, premi il pulsante.", "dongle")
        }
        var ricordato = System.currentTimeMillis()
        /** Ogni minuto finché il dongle non si collega; zitto durante una telefonata e se si è già scesi dall'auto. */
        fun ricordaDongle() {
            val ora = System.currentTimeMillis()
            if (conDongle || autoradioVia || ora - ricordato < RIPETI_DONGLE || !voceOk || !imp.voce || !imp.ripetiDongle ||
                getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) return
            ricordato = ora
            log("promemoria: dongle ancora spento")
            parla("Il dongle è ancora spento. Quando sei fermo, premi il pulsante.", "dongle")
        }
        avviaGps()

        val v = HashMap<Int, Double>()
        val letto = HashMap<Int, Long>()                     // ultima lettura buona di ogni PID (Obd.ora)
        var batteria: Double? = null
        var km = r?.km ?: 0.0; var litri = r?.litri ?: 0.0; var velMax = r?.velMax ?: 0.0; var giriMax = r?.giriMax ?: 0.0
        var tempMax: Double? = r?.tempMax; var tensMin: Double? = r?.tensMin
        val dati = imp.datiAuto
        // la riserva segue i litri della spia sul serbatoio della Golf (Impostazioni → Dati dell'auto)
        val allarmi = Allarmi.leggi(filesDir).map { if (it.id == "riserva") it.copy(soglia = dati.sogliaRiserva()) else it }
        val valutatore = Valutatore(imp.suonate)
        var spia: Double? = null
        var battTelefono: Double? = null
        if (!senza) imp.supportati = obd.supportati
        val alKm = Riallineo.litriAlKm(Archivio.elenco(filesDir))
        var ultimoContatore = 0L; var contatoreLetto = r?.contatoreLetto ?: false
        var ultimaRiga = 0L; var ultimiLenti = 0L; var ultimiRari = 0L; var ultimaApp = 0L; var ultimaNotifica = 0L
        // motore acceso/spento (lo Start&Stop spegne il motore con la centralina sveglia) e avviamenti
        var accesoDa = 0L; var spentoDa = 0L; var mossa = false; var riposo: Double? = null
        // posizione dell'auto: l'ultima presa con la centralina sveglia, non il telefono che scende e si allontana
        var auto: Location? = r?.latFine?.let { la -> Location("salvata").apply { latitude = la; longitude = r.lonFine ?: 0.0 } }
        val tensioni = ArrayDeque<Pair<Long, Double>>()      // 0x42 degli ultimi 6 s: il minimo è il calo all'avviamento
        val carburante = ArrayDeque<Double>()                // ultime 6 letture (1 min): la benzina sbatte nel serbatoio
        var soste = r?.soste ?: 0; var tempoSosta = r?.tempoSosta ?: 0L
        val percorso = ArrayList(r?.percorso.orEmpty()); percorsoOra = percorso.toList(); val luoghiSoste = ArrayList(r?.luoghiSoste.orEmpty()); var carbInizio: Double? = r?.carbInizio
        allarmiViaggio.clear(); r?.let { allarmiViaggio += it.allarmi }
        // il tempo in cui l'app è rimasta chiusa: oltre 2 minuti è una sosta (quadro spento), se no strada che il contatore ritroverà
        r?.let { val buco = System.currentTimeMillis() - it.ultimo
            if (buco >= 120_000) { soste++; tempoSosta += buco; it.latFine?.let { la -> luoghiSoste += Punto(it.ultimo, la, it.lonFine ?: 0.0, buco / 1000.0) } } }
        var guastiLetti = false                              // a ogni viaggio si leggono una volta tutte le centraline

        // costo che cresce: benzina consumata al prezzo dell'ultimo giorno noto, più i caselli passati
        val alLitro = Costo.alLitro(inizio, Pedaggi.prezzi(this))
        val miei = try { Pedaggi.DalVivo(this) } catch (e: Exception) { log("caselli non letti: $e"); null }
        caselli = miei
        fun costo() = alLitro?.let { litri * it + (miei?.euro ?: 0.0) }

        fun gps(p: Location) = Linea.riga("gps", tag, mapOf("lat" to p.latitude, "lon" to p.longitude, "alt" to p.altitude,
            "velocita" to p.speed * 3.6, "direzione" to p.bearing, "precisione" to p.accuracy), p.time)?.let { Coda.aggiungi(this, it) }

        /** Strada fatta con la centralina muta: la benzina si stima col consumo del viaggio fin lì, o degli ultimi viaggi. */
        fun aCentralinaMuta(d: Double) { litri += d * (if (km > 0.5) litri / km else alKm); km += d }

        /** Confronta i km col contatore dell'auto, che avanza anche a dongle spento (Riallineo). */
        fun contatore() {
            val c = (if (0x31 in obd.supportati) obd.leggi(0x31) else null)?.takeIf { it < 65_535 } ?: return
            v[0x31] = c
            val (atteso, corr) = Riallineo.allinea(imp.contatore?.let { it + km }, c)
            // persi dentro questo viaggio (GPS assente, o app chiusa da Android); partiti col solo GPS, i km che il GPS non ha contato
            // sono di questo viaggio, non di uno perso prima
            if (corr >= Riallineo.DA_SEGNARE && (contatoreLetto || (senza && corr <= maxOf(km, 2.0)))) {
                contatoreLetto = true
                aCentralinaMuta(corr); imp.contatore = atteso - km; return log("contatore dell'auto: +%.1f km in questo viaggio".format(Locale.ITALY, corr))
            }
            contatoreLetto = true
            imp.contatore = atteso - km                                   // i km di questo viaggio si sommano alla fine, insieme al totale
            if (corr != 0.0) imp.datiAuto = imp.datiAuto.conViaggio(corr)
            if (corr < Riallineo.DA_SEGNARE) return
            log("contatore dell'auto: %.1f km guidati senza registrazione".format(Locale.ITALY, corr))
            Riallineo.perso(this, corr, inizio - 1000)
            avviso("Km riallineati", "L'auto ha fatto %.0f km senza registrazione: li ho aggiunti al totale e ai viaggi.".format(Locale.ITALY, corr))
        }

        fun motore(ora: Long) {
            val giri = v[0x0C] ?: return
            if (giri > 400) {
                if (accesoDa == 0L) {
                    accesoDa = ora
                    Linea.riga("avviamento", tag, mapOf("tensione_min" to tensioni.filter { ora - it.first < 6000 }.minOfOrNull { it.second },
                        "tensione_riposo" to riposo, "start_stop" to if (mossa && spentoDa > 0) 1.0 else 0.0), ora)?.let { Coda.aggiungi(this, it) }
                }
                spentoDa = 0L
            } else { if (spentoDa == 0L) spentoDa = ora; accesoDa = 0L }
            if ((v[0x0D] ?: 0.0) > 5) mossa = true
        }

        val serbatoio = imp.datiAuto.serbatoio
        /** I totali del viaggio per le plance, anche in sosta. */
        fun totali(km: Double, ora: Long): Map<String, Double> {
            val guida = (ora - inizio - tempoSosta) / 3_600_000.0
            return listOfNotNull("km_viaggio" to km, "durata_min" to (ora - inizio) / 60_000.0, "litri_viaggio" to litri, "vel_max" to velMax,
                (km / guida).takeIf { km > 0.5 && guida > 0.01 }?.let { "vel_media" to it }, Consumo.kmLitroMedio(km, litri)?.let { "km_l_medio" to it }, costo()?.let { "costo_viaggio" to it },
                Vista3DConti.autonomia(v[0x2F] ?: imp.ultimoCarburante, serbatoio, alKm * 100)?.let { "autonomia" to it.toDouble() }).toMap()
        }

        var salvato = 0L
        /** P2: ogni minuto il viaggio in corso va su disco, per riprenderlo se Android chiude l'app o il telefono si riavvia. */
        fun salvaInCorso(ora: Long) {
            if (ora - salvato < 60_000) return
            salvato = ora
            try {
                Ripresa.salva(filesDir, Ripresa(id, inizio, ora, km, litri, velMax, giriMax, tempMax, tensMin, soste, tempoSosta, carbInizio,
                    v[0x2F] ?: carburante.lastOrNull() ?: r?.carbFine, conDongle, contatoreLetto, allarmiViaggio.toList(), luoghiSoste.toList(),
                    percorso.toList(), auto?.latitude, auto?.longitude))
            } catch (e: Exception) { log("viaggio in corso non salvato: $e") }
        }

        var lunga = false
        fun riga() {
            val ora = System.currentTimeMillis()
            if (ora - ultimaRiga < 1000) return
            // dopo una lettura lunga (guasti) il buco si copre con l'ultima velocità e l'ultimo consumo; se no al più 5 s
            val dt = if (ultimaRiga == 0L) 0L else minOf(ora - ultimaRiga, if (lunga) 300_000L else 5000L)
            ultimaRiga = ora
            motore(ora)
            val lh = Consumo.litriOra(v[0x10], v[0x0B], v[0x0F], v[0x0C], imp.cilindrata, v[0x44])
            val vel = v[0x0D]
            val velGps = posizione?.takeIf(::fresca)?.let { it.speed * 3.6 }
            // senza consumo i litri si stimano col consumo del viaggio fin lì: km senza litri gonfierebbero i km/l
            val d = (vel ?: velGps ?: 0.0) * dt / 3_600_000
            if (lh == null) aCentralinaMuta(d) else { km += d; litri += lh * dt / 3_600_000 }
            vel?.let { velMax = maxOf(velMax, it) }; v[0x0C]?.let { giriMax = maxOf(giriMax, it) }
            v[0x05]?.let { tempMax = maxOf(tempMax ?: it, it) }
            if (accesoDa > 0 && ora - accesoDa > 30_000) v[0x42]?.let { tensMin = minOf(tensMin ?: it, it) }   // non l'avviamento
            val campi = CAMPI.entries.associate { (pid, nome) -> nome to v[pid] } +
                mapOf("consumo_lh" to lh, "consumo_l100" to Consumo.litri100(lh, vel), "tensione_batteria" to batteria)
            Linea.riga("obd", tag, campi, ora)?.let { Coda.aggiungi(this, it) }
            val turbo = v[0x0B]?.let { m -> v[0x33]?.let { b -> (m - b) / 100 } }
            val vivo = HashMap<String, Double>()
            campi.forEach { (k, x) -> if (x is Double) vivo[k] = x }
            turbo?.let { vivo["turbo"] = it }
            vivo += totali(km, ora)
            if (km > 0.5) vivo["consumo_medio"] = litri / km * 100
            Consumo.kmLitro(lh, vel)?.let { vivo["km_l"] = it }
            vivo["motore_acceso_s"] = if (accesoDa > 0) (ora - accesoDa) / 1000.0 else 0.0
            vivo["motore_spento_s"] = if (spentoDa > 0) (ora - spentoDa) / 1000.0 else 0.0
            velGps?.let { vivo["vel_gps"] = it }
            battTelefono?.let { vivo["batteria_telefono"] = it }
            spia?.let { vivo["spia"] = it }
            vivo["dongle"] = 1.0
            valutatore.valuta(allarmi, vivo, ora).forEach { suonaAllarme(it, vivo[it.sensore]) }
            val inCorso = valutatore.inCorso
            vivo["allarme"] = if (inCorso.isEmpty()) 0.0 else 1.0
            DalVivo.pubblica(Istante(vivo, inCorso.mapNotNull { id -> allarmi.find { it.id == id }?.sensore }.toSet(), ora, true))
            posizione?.takeIf(::fresca)?.let(::gps)
            posizione?.takeIf { fresca(it) && (percorso.isEmpty() || it.time - percorso.last().t >= 5000) }
                ?.let { percorso += Punto(it.time, it.latitude, it.longitude, vel ?: it.speed * 3.6); percorsoOra = percorso.toList() }
            if (ora - ultimaApp >= 60_000) {
                ultimaApp = ora
                val batt = getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                battTelefono = batt.toDouble()
                Linea.riga("app", mapOf("auto" to imp.autoTag), mapOf("batteria_telefono" to batt, "coda_file" to Coda.inAttesa(this),
                    "tensione_batteria" to batteria, "gps" to (posizione != null)), ora)?.let { Coda.aggiungi(this, it) }
            }
            if (ora - ultimaNotifica >= 5000) {
                ultimaNotifica = ora
                aggiorna("Viaggio · %.1f km · %.0f giri · %s °C".format(Locale.ITALY, km, v[0x0C] ?: 0.0, v[0x05]?.let { "%.0f".format(it) } ?: "–"))
            }
            salvaInCorso(ora)
        }

        /** Una lettura che ferma le domande di marcia per decine di secondi: prima e dopo si conta la strada. */
        fun lunga(f: () -> Unit) { riga(); try { f() } finally { lunga = true; riga(); lunga = false } }

        fun rari() {
            obd.spia()?.also { (mil, _) -> spia = if (mil) 1.0 else 0.0 }?.let { (mil, n) -> if (mil || n > 0) log("spia motore ${if (mil) "ACCESA" else "spenta"}, $n codici") }
            for (memo in listOf(true, false)) obd.codici(memo)?.forEach { c ->
                Linea.riga("dtc", tag + mapOf("codice" to c, "stato" to if (memo) "memorizzato" else "in_sospeso"),
                    mapOf("presente" to 1.0), System.currentTimeMillis())?.let { Coda.aggiungi(this, it) }
                log("codice errore $c (${if (memo) "memorizzato" else "in sospeso"})")
            }
            for (pid in listOf(0x21, 0x30)) if (pid in obd.supportati) obd.leggi(pid)?.let { v[pid] = it }
        }

        fun leggi(pid: Int) {
            val x = obd.leggi(pid)
            // una lettura persa tiene l'ultimo valore buono per 30 s: un consumo che sparisce farebbe contare km senza litri
            if (x == null) { if (letto[pid]?.let { Obd.ora() - it > 30_000 } != false) v.remove(pid); return }
            letto[pid] = Obd.ora()
            if (pid == 0x2F) { if (carbInizio == null) carbInizio = x; carburante.addLast(x); if (carburante.size > 6) carburante.removeFirst(); v[pid] = carburante.sorted()[carburante.size / 2]; return }
            if (pid == 0x42) { tensioni.addLast(System.currentTimeMillis() to x); if (tensioni.size > 10) tensioni.removeFirst() }
            v[pid] = x
        }

        var fineGuida = 0L      // se il viaggio finisce in sosta, l'arrivo è l'inizio della sosta

        /** Centralina muta o dongle perso con l'autoradio collegata: il viaggio resta aperto. Ritorna il motivo di fine, null se si riparte. */
        fun sosta(perche: String, trasportoVivo: Boolean): String? {
            val da = if (silenzio) inizio else System.currentTimeMillis()
            fun inMarcia() = System.currentTimeMillis() - ultimaMarcia < 10_000
            log((if (inMarcia()) "in marcia: " else "sosta: ") + perche)
            if (!silenzio) inSilenzio.clear()
            silenzio = true      // il GPS resta acceso: dice lui se l'auto è ferma
            fun punti() = inSilenzio.map { Punto(it.time, it.latitude, it.longitude, it.speed * 3.6) }
            var o: Obd? = if (trasportoVivo) obd else { t.chiudi(); null }
            var ultimaTensione = 0L
            var ultimaMappa = 0L
            var fine: String? = null
            while (true) {
                val ora = System.currentTimeMillis()
                val kmOra = km + Silenzio.leggi(da, ora, punti(), true).km
                // senza dongle la velocità la dà il GPS: sulla radio e sull'HUD resta il dato più utile a chi guida
                val gpsOra = inSilenzio.lastOrNull()?.takeIf { fresca(it) && it.hasSpeed() }?.let { it.speed * 3.6 }
                DalVivo.pubblica(Istante(totali(kmOra, ora) + ("dongle" to 0.0) + listOfNotNull(gpsOra?.let { "velocita" to it }, gpsOra?.let { "vel_gps" to it }), emptySet(), ora, false))
                // la mappa del viaggio in corso cresce anche col solo GPS: un punto ogni 5 s, come in marcia col dongle
                if (ora - ultimaMappa >= 10_000) { ultimaMappa = ora
                    percorsoOra = percorso + punti().filter { it.t > (percorso.lastOrNull()?.t ?: 0L) && it.vel >= Silenzio.MARCIA }.let { m -> m.filterIndexed { i, _ -> i % 5 == 0 || i == m.size - 1 } } }
                if (ferma || fineViaggio) { fine = if (subito) "nuovo viaggio dalla radio" else "fermato a mano"; break }
                if (autoradioPersa()) { fine = "autoradio scollegata"; break }
                salvaInCorso(ora)
                ricordaDongle()
                if (ora - maxOf(da, ultimaMarcia) > imp.sostaMax * 60_000L) { fine = "sosta oltre ${imp.sostaMax} min"; break }
                aggiorna(if (inMarcia()) "Dongle ${if (conDongle) "muto" else "spento"}, seguo il GPS · %.1f km".format(Locale.ITALY, kmOra)
                    else "Sosta · quadro spento da %d min · %.1f km".format(Locale.ITALY, (ora - maxOf(da, ultimaMarcia)) / 60_000, kmOra))
                try {
                    if (o == null) {
                        val nuovo = apri()
                        val n = Obd(nuovo, ::log)
                        t = nuovo; o = n
                        if (n.inizializza(imp.protocollo)) { obd = n; break }   // la centralina risponde già
                    } else if (inMarcia() || o.risponde()) {                     // in marcia la centralina è sveglia: è il dongle da riavviare
                        if (o.inizializza(imp.protocollo)) { obd = o; break }
                    }
                    if (!inMarcia() && ora - ultimaTensione >= 30_000) {                      // tensione a riposo: l'ELM la misura anche a quadro spento
                        ultimaTensione = ora
                        o?.tensioneBatteria()?.let { x -> batteria = x
                            if (!Batteria.aRiposo(x, ora - maxOf(da, ultimaMarcia))) return@let
                            riposo = x
                            Linea.riga("riposo", tag, mapOf("tensione" to x), ora)?.let { Coda.aggiungi(this, it) } }
                    }
                } catch (e: InterruptedException) { fine = "fermato a mano"; break
                } catch (e: Exception) { t.chiudi(); o = null }               // dongle spento o fuori portata: si riprova
                try { Thread.sleep(if (inMarcia()) 1000 else 5000) } catch (_: InterruptedException) { fine = "fermato a mano"; break }
            }
            silenzio = false
            val posti = inSilenzio.toList()
            val e = Silenzio.leggi(da, System.currentTimeMillis(), punti(), fine != null)
            fun luogo(t: Long) = posti.lastOrNull { it.time <= t } ?: auto
            for ((x, y) in e.soste) {
                soste++; tempoSosta += y - x
                val p = if (x == da) auto else luogo(x)
                p?.let { luoghiSoste += Punto(x, it.latitude, it.longitude, (y - x) / 1000.0) }   // vel = durata della sosta in s
                Linea.riga("sosta", tag, mapOf("durata_s" to (y - x) / 1000.0, "lat" to p?.latitude, "lon" to p?.longitude), x)?.let { Coda.aggiungi(this, it) }
            }
            if (e.marcia.isNotEmpty()) {
                val tempi = e.marcia.mapTo(HashSet()) { it.t }
                posti.filter { it.time in tempi }.forEach(::gps)
                for (p in e.marcia) if (percorso.isEmpty() || p.t - percorso.last().t >= 5000) percorso += p
                percorsoOra = percorso.toList()
                velMax = maxOf(velMax, e.marcia.maxOf { it.vel })
                aCentralinaMuta(e.km); auto = luogo(e.marcia.last().t)
                log("con la centralina muta: %.1f km dal GPS".format(Locale.ITALY, e.km))
            }
            if (fine != null) { fineGuida = e.arrivo; return fine }
            log(if (e.soste.isEmpty()) "centralina ritrovata dopo %d s, senza soste".format((System.currentTimeMillis() - da) / 1000)
                else "ripartito dopo %d s di sosta".format(e.soste.sumOf { (x, y) -> y - x } / 1000))
            conDongle = true; ultimoContatore = 0L; imp.protocollo = obd.protocollo
            getSystemService(NotificationManager::class.java).cancel("Il dongle è spento", 2)
            // valori di prima della sosta da buttare, e letture lente subito: senza la temperatura dell'aria niente consumo
            v.clear(); letto.clear(); ultimaRiga = 0L; ultimiLenti = 0L; accesoDa = 0L; spentoDa = 0L; mossa = false
            imp.supportati = obd.supportati
            return null
        }

        var motivo = "fermato a mano"
        var errori = 0
        try { while (!ferma && !fineViaggio) {
            val veloci = VELOCI.filter { it in obd.supportati }
            val lenti = LENTI.filter { it in obd.supportati }
            var perche: String? = null; var trasportoVivo = true
            fun muta() = Obd.ora() - obd.ultimaRisposta > SILENZIO      // muta: basta domande, ognuna aspetta quasi 2 s
            try {
                for (pid in veloci) { if (muta()) break; leggi(pid); riga() }
                val ora = System.currentTimeMillis()
                if (ora - ultimiLenti >= 10_000) {
                    ultimiLenti = ora; for (pid in lenti) { if (muta()) break; leggi(pid); riga() }
                    obd.tensioneBatteria()?.let { batteria = it; if (accesoDa == 0L) riposo = it }
                }
                if (!muta() && ora - ultimoContatore >= 60_000) { ultimoContatore = ora; contatore() }
                if (!muta() && ora - ultimiRari >= 300_000) { ultimiRari = ora; rari() }
                if (cancellaErrori) {
                    cancellaErrori = false
                    lunga { val esito = obd.cancellaErrori(); imp.contatore = null; log("cancellazione errori: $esito"); avviso("Cancellazione errori", esito)
                        controllaGuasti(obd, tag, false) }
                }
                if (!muta() && (leggiGuasti || (!guastiLetti && ora - inizio > 20_000))) {   // 20 s: prima si aggancia il viaggio
                    val chiesto = leggiGuasti
                    leggiGuasti = false; guastiLetti = true
                    lunga { controllaGuasti(obd, tag, chiesto); if (imp.identita == null) obd.identita()?.let { imp.identita = it } }
                }
                if (veloci.isEmpty()) Thread.sleep(500)
                riga()
                if (Obd.ora() - obd.ultimaRisposta < 2000) posizione?.let { auto = it }
                if (muta()) perche = "centralina muta"
                errori = 0
            } catch (e: InterruptedException) { break
            } catch (e: java.io.IOException) { perche = "collegamento col dongle perso: $e"; trasportoVivo = false
            } catch (e: Exception) {
                // un errore del programma non è il dongle perso: si scrive e si va avanti; se si ripete, si riapre il collegamento
                if (++errori % 60 == 1) log("errore nel giro di letture: $e")
                if (errori >= 5) { perche = "errori ripetuti nel giro di letture: $e"; trasportoVivo = false; errori = 0 } else Thread.sleep(1000)
            }
            if (perche != null) {
                val fine = sosta(perche, trasportoVivo)
                if (fine != null) { motivo = fine; break }
            }
        } } catch (e: Throwable) { motivo = "errore imprevisto"; log("errore imprevisto nel viaggio: $e") }      // il viaggio si salva lo stesso
        if (fineViaggio) motivo = if (subito) "nuovo viaggio dalla radio" else "fermato a mano"
        fineViaggio = false; inViaggio = false
        t.chiudi()
        fermaGps(); caselli = null
        DalVivo.azzera()
        imp.suonate = valutatore.suonate
        val arrivo = if (fineGuida > 0) fineGuida else System.currentTimeMillis()
        archivia(this, Ripresa(id, inizio, arrivo, km, litri, velMax, giriMax, tempMax, tensMin, soste, tempoSosta, carbInizio,
            v[0x2F] ?: carburante.lastOrNull() ?: r?.carbFine, conDongle, contatoreLetto, allarmiViaggio.toList(), luoghiSoste.toList(),
            percorso.toList(), auto?.latitude, auto?.longitude), arrivo, motivo)
        return motivo
    }

    /** Posizione di meno di 5 s fa, misurata con l'orologio del GPS: l'ora del telefono può essere sfasata o cambiare di colpo. */
    private fun fresca(l: Location) = SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos < 5_000_000_000L

    private fun avviaGps() {
        if (!gpsAttivo || gpsThread != null) return
        try {
            gpsThread = HandlerThread("gps").apply { start() }
            getSystemService(LocationManager::class.java)
                .requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, gpsThread!!.looper)
        } catch (e: Exception) { log("GPS non disponibile: $e") }
    }

    private fun fermaGps() {
        try { getSystemService(LocationManager::class.java).removeUpdates(this) } catch (_: Exception) {}
        gpsThread?.quitSafely(); gpsThread = null
    }

    override fun onLocationChanged(l: Location) {
        posizione = l
        if (l.speed * 3.6 >= Silenzio.MARCIA) ultimaMarcia = System.currentTimeMillis()
        if (silenzio) {
            inSilenzio.add(l)
            // in attesa con la radio collegata il GPS può restare acceso per ore: per la partenza bastano gli ultimi 10 minuti
            if (!inViaggio) while ((inSilenzio.peek()?.time ?: l.time) < l.time - 600_000) inSilenzio.poll()
        }
        caselli?.punto(Punto(l.time, l.latitude, l.longitude, l.speed * 3.6))?.let { p ->
            log("casello ${p.nome}: ${p.euro ?: "?"} € (${p.nota})"); DalVivo.passaggio.value = p.copy(ms = System.currentTimeMillis()); InAuto.casello(this, p)
        }
        Limiti.posizione(l.latitude, l.longitude, if (l.hasBearing() && l.speed > 3) l.bearing else null, l.speed, l.accuracy, l.time)
    }

    private fun chiudi() {
        silenzio = false; inSilenzio.clear()
        attivo = false; inViaggio = false; fineViaggio = false; subito = false; stato = "fermo"; cancellaErrori = false; leggiGuasti = false
        DalVivo.azzera(); Limiti.azzera()
        voce?.shutdown(); voce = null; voceOk = false
        synchronized(this) { frasiInCorso = 1; fineFrase() }   // frase interrotta dallo spegnimento: volume com'era
        fermaGps()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
}
