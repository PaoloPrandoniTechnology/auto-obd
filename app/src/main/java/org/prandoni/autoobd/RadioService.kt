package org.prandoni.autoobd

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.ParcelFileDescriptor
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import androidx.car.app.connection.CarConnection
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.prandoni.autoobd.ui.prossimaScadenza
import org.prandoni.comune.Canale
import java.io.DataInputStream
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Telefono ↔ app Golf dell'autoradio. Parte quando il telefono si collega al Bluetooth dell'auto ([Innesco]) e si ferma un minuto dopo che
 * si scollega: accende l'hotspot, fa ripartire la musica e ascolta la radio, a cui manda dati dell'auto, musica, avvisi e, con
 * Shizuku ([Guscio]), lo schermo delle app del telefono e il loro audio.
 * Indipendente dal viaggio ([ViaggioService]): funziona anche senza dongle.
 */
@SuppressLint("MissingPermission")
/**
 * Un comando ripetuto entro [ogni] millisecondi non passa: il cancello va a impulsi, il secondo lo fermerebbe.
 * Finché casa non ha risposto ([fatto]) non passa niente: la richiesta può durare 20 s, più dei 10 del blocco.
 */
class UnaVolta(private val ogni: Long) {
    private var ultimo = Long.MIN_VALUE / 2
    private var inVolo = false
    @Synchronized fun passa(ora: Long): Boolean { if (inVolo || ora - ultimo < ogni) return false; ultimo = ora; inVolo = true; return true }
    /** Casa ha risposto (o non risponderà più): altri [ogni] ms da adesso. */
    @Synchronized fun fatto(ora: Long) { ultimo = ora; inVolo = false }
}

/** Una scadenza per la radio (M4): [data] per bollo, revisione, assicurazione e tagliando a tempo, [km] mancanti al tagliando a km. */
data class Scadenza(val nome: String, val data: LocalDate?, val km: Double? = null)

/** Tutte le scadenze con una data o coi km, la più vicina prima; quelle solo a km in fondo. Il tagliando a km solo se i suoi km sono plausibili. */
fun scadenze(d: DatiAuto): List<Scadenza> {
    fun data(s: String?) = s?.trim()?.takeIf { DatiAuto.dataValida(it) }?.let(LocalDate::parse)
    val tData = data(d.tagliandoData)?.let { t -> d.tagliandoOgniMesi?.let { t.plusMonths(it.toLong()) } }
    val tKm = if (!d.tagliandoPlausibile()) null else d.tagliandoKm?.let { k -> d.tagliandoOgniKm?.let { o -> d.kmTotali?.let { k + o - it } } }
    return (listOfNotNull(data(d.bollo)?.let { Scadenza("Bollo", it) }, data(d.revisione)?.let { Scadenza("Revisione", it) },
        data(d.assicurazione)?.let { Scadenza("Assicurazione", it) }) + listOfNotNull(if (tData != null || tKm != null) Scadenza("Tagliando", tData, tKm) else null))
        .sortedWith(compareBy(nullsLast()) { it.data })
}

class RadioService : Service() {
    companion object {
        private const val PROVA = "prova"
        private const val TOLLERANZA = 60_000L
        private const val DURATA_PROVA = 30 * 60_000L
        /** Finestre di sistema che un'app scelta può aprire sullo schermo della radio: scelta della condivisione, permessi, accesso Google. */
        private val DI_SISTEMA = setOf("android", "com.android.systemui", "com.android.intentresolver", "com.android.permissioncontroller",
            "com.google.android.permissioncontroller", "com.google.android.gms")
        @Volatile private var vivo: RadioService? = null

        /** "ferma", "in attesa della radio", "radio collegata": per la scheda Impostazioni. */
        val stato = MutableStateFlow("ferma")
        /** Numero da confrontare con quello sulla radio, finché non si risponde. */
        val numero = MutableStateFlow<String?>(null)
        private var risposta: CompletableFuture<Boolean>? = null
        /** Fino a quando si accetta una radio nuova. */
        @Volatile private var abbinaFino = 0L

        fun avvia(ctx: Context, motivo: String, prova: Boolean = false) =
            ctx.startForegroundService(Intent(ctx, RadioService::class.java).putExtra("motivo", motivo).putExtra(PROVA, prova))
        /** Il telefono è collegato al Bluetooth dell'auto in questo momento. */
        fun inAuto(ctx: Context, imp: Impostazioni) = try {
            val d = ctx.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter.getRemoteDevice(imp.autoradio)
            d.javaClass.getMethod("isConnected").invoke(d) == true
        } catch (_: Exception) { false }
        fun ferma(ctx: Context) { ctx.stopService(Intent(ctx, RadioService::class.java)) }

        fun abbina(ctx: Context) { abbinaFino = System.currentTimeMillis() + 180_000; avvia(ctx, "abbinamento", true) }
        fun rispondiNumero(ok: Boolean) { risposta?.complete(ok) }
        fun scollega() { vivo?.client?.chiudi() }
        /** Le scelte sulla radio sono cambiate: vale da subito. */
        fun aggiorna() { vivo?.let { s -> s.client?.let { it.mandaApp(); it.suono() }; s.musica?.tutto() } }

        /** Dal lettore delle notifiche: messaggi e avvisi di casa vanno sulla radio. */
        fun notifica(ctx: Context, n: StatusBarNotification) { vivo?.let { s ->
            if (n.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) s.musica?.notifica(n.packageName)
            s.avviso(ctx, n) } }
    }

    private lateinit var imp: Impostazioni
    private val h = Handler(Looper.getMainLooper())
    private var ascolto: ServerSocket? = null
    @Volatile private var client: Client? = null
    @Volatile private var chiuso = false
    private var musica: Musica? = null
    private var voce: TextToSpeech? = null
    private var proiezione: androidx.lifecycle.LiveData<Int>? = null
    private val guardaAuto = androidx.lifecycle.Observer<Int> { inAndroidAuto = it == CarConnection.CONNECTION_TYPE_PROJECTION; if (inAndroidAuto) inDisparte() }
    @Volatile private var inAndroidAuto = false
    private var partito = false
    private var automatico = false
    /** Quando è partito il servizio, di solito col Bluetooth dell'auto: i tempi della partenza nel diario si contano da qui. */
    private var partenza = 0L
    private fun dopoS() = (SystemClock.elapsedRealtime() - partenza + 500) / 1000

    private val ferma: Runnable = Runnable {
        if (client != null) return@Runnable dopo(TOLLERANZA)       // il Bluetooth dell'auto può cadere con la radio ancora collegata
        Diario.scrivi(this, "autoradio: servizio fermato"); stopSelf()
    }
    private var riprendi = false
    /** Il Bluetooth dell'auto si è staccato. La radio resta sveglia ancora un po' e cercherebbe di ricollegarsi: si terrebbe audio e hotspot mentre si va via a piedi. Chi è già collegato resta. */
    @Volatile private var parcheggiata = false
    private val veglia by lazy { getSystemService(android.os.PowerManager::class.java).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "autoobd:sosta").apply { setReferenceCounted(false) } }
    /** In auto, finché il servizio vive: rimette in piedi quello che si fosse fermato (hotspot spento, Shizuku avviato tardi, audio non ripreso). */
    private var senzaAuto = 0L
    private val guarda: Runnable = object : Runnable { override fun run() {
        val c = client; val qui = inAuto(this@RadioService, imp)
        if (c != null) c.suono() else if (qui) internet()
        // Bluetooth spento a mano o caduto senza avviso: nessuno fermerebbe il servizio, e l'hotspot resterebbe acceso in tasca
        if (c != null || qui) senzaAuto = 0L else if (senzaAuto == 0L) senzaAuto = SystemClock.elapsedRealtime()
        else if (SystemClock.elapsedRealtime() - senzaAuto >= 120_000) { Diario.scrivi(this@RadioService, "autoradio: né radio né Bluetooth da 2 minuti, servizio fermato"); stopSelf(); return }
        h.postDelayed(this, 20_000)
    } }
    private fun dopo(ms: Long) { h.postDelayed(ferma, ms) }
    private val telefonata = AudioManager.OnModeChangedListener { client?.suono() }
    private val bluetooth = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
            if (d.address != imp.autoradio) return
            h.removeCallbacks(ferma); parcheggiata = i.action == BluetoothDevice.ACTION_ACL_DISCONNECTED
            if (i.action == BluetoothDevice.ACTION_ACL_DISCONNECTED) {
                riprendi = musica?.suonaOra() == true; dopo(TOLLERANZA)
                veglia.acquire(TOLLERANZA + 30_000)       // se il telefono dormisse il conto si fermerebbe, con l'hotspot acceso in tasca
            } else if (riprendi) { riprendi = false; musica?.automatica() }      // sosta breve: il servizio è ancora questo
        }
    }

    /** Finché la radio è collegata il telefono resta sveglio, col pannello spento da GuscioServizio: da addormentato Android ne ferma il disegno e Maps resterebbe immobile. */
    @Suppress("DEPRECATION") private val acceso by lazy { getSystemService(android.os.PowerManager::class.java).newWakeLock(android.os.PowerManager.SCREEN_DIM_WAKE_LOCK, "autoobd:app").apply { setReferenceCounted(false) } }
    // Mai insieme a PROXIMITY_SCREEN_OFF_WAKE_LOCK: in tasca, a sensore coperto, Samsung annulla ogni risveglio (Maps fermo 40 s il 22/12/2026)
    @SuppressLint("WakelockTimeout") private fun tieniAcceso() { if (!acceso.isHeld) acceso.acquire() }
    private fun lasciaAcceso() { if (acceso.isHeld) acceso.release() }
    private val spento = object : BroadcastReceiver() {
        // tasto laterale premuto, o interfaccia di Samsung ripartita, mentre la radio mostra un'app: si riaccende dopo un attimo
        override fun onReceive(c: Context, i: Intent) { if (acceso.isHeld) h.postDelayed({ if (acceso.isHeld) {
            client?.rifai()
            h.postDelayed({ if (acceso.isHeld) Diario.scrivi(this@RadioService, "autoradio: telefono addormentato con la radio collegata, " +
                if (getSystemService(android.os.PowerManager::class.java).isInteractive) "risvegliato" else "NON si risveglia") }, 3000)
        } }, 1500) }
    }

    override fun onBind(i: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        imp = Impostazioni(this); vivo = this
        ViaggioService.canali(this)
        registerReceiver(bluetooth, IntentFilter().apply { addAction(BluetoothDevice.ACTION_ACL_CONNECTED); addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED) }, RECEIVER_EXPORTED)
        registerReceiver(spento, IntentFilter(Intent.ACTION_SCREEN_OFF))
        getSystemService(AudioManager::class.java).addOnModeChangedListener(mainExecutor, telefonata)
        proiezione = Proiettato(this).also { it.observeForever(guardaAuto) }
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (!primoPiano()) { stopSelf(); return START_NOT_STICKY }
        if (i == null && !inAuto(this, imp)) { spegniInternet(); stopSelf(); return START_NOT_STICKY }       // ripartito da Android dopo una caduta, ma il viaggio è finito
        h.removeCallbacks(ferma); parcheggiata = false
        val prova = i?.getBooleanExtra(PROVA, false) == true
        if (prova && !inAuto(this, imp)) dopo(DURATA_PROVA)      // senza Bluetooth nessuno dice quando smettere
        // Android Auto di solito si fa vivo dopo: se arriva, ci pensa inDisparte()
        if (!prova && !automatico) { automatico = true; h.postDelayed({ if (!inAndroidAuto) { musica?.automatica(); internet() } }, 1500); h.postDelayed(guarda, 30_000) }
        if (partito) return START_STICKY
        partito = true; partenza = SystemClock.elapsedRealtime()
        Diario.scrivi(this, "autoradio: servizio avviato (${if (i == null) "dopo una caduta" else i.getStringExtra("motivo")})")
        Guscio.androidAuto(this, imp)
        musica = Musica(this, { client?.inRadio == true }) { client?.manda(it) }.also { it.avvia() }
        Thread(::ascolta, "autoradio").start()
        stato.value = "in attesa della radio"
        return START_STICKY
    }

    private fun primoPiano(): Boolean {
        val apri = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "viaggio").setSmallIcon(R.drawable.avviso).setContentTitle("Autoradio")
            .setContentText("Collegamento con l'app Golf").setOngoing(true).setContentIntent(apri).build()
        val bt = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
            try { startForeground(20, n, bt or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION); return true } catch (_: Exception) {}
        return try { startForeground(20, n, bt); true } catch (e: Exception) { Diario.scrivi(this, "autoradio: Android non permette il servizio: $e"); false }
    }

    private var banda = 2                 // quella voluta: 2 = 5 GHz, 1 = 2,4 GHz
    private var detto: String? = null      // null: la prima volta si scrive sempre, anche l'accensione riuscita
    private var subito = 0
    private val riprova = Runnable { internet() }

    /** L'hotspot acceso, se non lo è già. Si ripassa di qui ogni 20 secondi finché la radio non c'è: nel diario va solo quello che cambia. */
    private fun internet() {
        if (!imp.internetAuto || inAndroidAuto) return
        Guscio.faiRete(this) { g ->
            if (chiuso || inAndroidAuto) return@faiRete
            if (g == null) { if (detto != "shizuku") { detto = "shizuku"; avvisaShizuku() }; return@faiRete }
            val e = accendi(g)
            if (detto == "shizuku") getSystemService(NotificationManager::class.java).cancel(21)
            if (e != detto) Diario.scrivi(this, "autoradio: hotspot " + (if (e.isEmpty()) "acceso" else if (e == GuscioServizio.GIA) "già acceso" else "non acceso: $e") + ", ${dopoS()} s dall'avvio")
            detto = if (e.isEmpty()) GuscioServizio.GIA else e
            // non acceso al primo colpo: si riprova dopo 5 s invece di aspettare il giro dei 20
            if (e.isEmpty() || e == GuscioServizio.GIA) subito = 0 else if (subito++ < 3) { h.removeCallbacks(riprova); h.postDelayed(riprova, 5000) }
            if (inAndroidAuto) h.post(::inDisparte)
        }
    }

    private fun accendi(g: IGuscio): String {
        val e = g.hotspot(banda)
        if (e != GuscioServizio.GIA) imp.hotspotNostro = true         // anche se ha risposto tardi: può accendersi dopo
        if (e.isEmpty() && banda == 2) { h.removeCallbacks(torna); h.postDelayed(torna, 150_000) }
        return e
    }
    private val torna = Runnable { if (client == null && !chiuso && inAuto(this, imp)) riaccendi(1, "a 5 GHz la radio non si è collegata") }

    private fun spegniInternet() = Guscio.faiRete(this) { g -> if (imp.hotspotNostro && g != null && g.hotspot(0).let { it.isEmpty() || it == GuscioServizio.GIA }) imp.hotspotNostro = false }

    private var riaccensioni = 0
    /** L'hotspot riparte su un'altra banda: la radio si ricollega da sola. Al massimo due volte per viaggio, e il ritorno a 2,4 GHz è l'ultima. */
    private fun riaccendi(b: Int, perche: String) {
        if (b == 2 && (banda == 1 || riaccensioni++ >= 2)) return
        banda = b
        Guscio.faiRete(this) { g -> if (g != null && !chiuso) { g.hotspot(0); Diario.scrivi(this, "autoradio: hotspot riacceso a ${if (b == 2) "5" else "2,4"} GHz, $perche ${accendi(g)}") } }
    }

    @Volatile private var verso5 = false

    /**
     * Partendo da casa il telefono è ancora sul suo Wi-Fi e l'hotspot deve stare a 2,4: quando lo lascia si passa a 5. Non con la radio
     * collegata, però: riaccendere l'hotspot la scollega, e Maps resterebbe fermo 10-30 s. Si fa quando la radio si è già scollegata.
     */
    private fun banda(mhz: Double) {
        if (!imp.internetAuto || mhz !in 2400.0..2500.0) return
        val cm = getSystemService(android.net.ConnectivityManager::class.java)
        @Suppress("DEPRECATION") val suWifi = cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true }
        if (!suWifi) verso5 = true
    }

    /** Senza i permessi la radio resta senza internet: si dice subito, e toccando si apre Auto OBD. */
    private fun avvisaShizuku() {
        val perche = Guscio.manca(this) ?: "i permessi della radio non rispondono"
        Diario.scrivi(this, "autoradio: $perche")
        val apri = Intent(this, MainActivity::class.java)
        getSystemService(NotificationManager::class.java).notify(21, Notification.Builder(this, "avvisi").setSmallIcon(R.drawable.avviso).setContentTitle("La radio non può usare il telefono")
            .setStyle(Notification.BigTextStyle().bigText("$perche. Finché non parte, hotspot e app del telefono sulla radio non vanno: accendi l'hotspot a mano."))
            .setContentText(perche).setContentIntent(PendingIntent.getActivity(this, 21, apri, PendingIntent.FLAG_IMMUTABLE)).setAutoCancel(true).build())
    }

    /** C'è Android Auto: il Wi-Fi e la musica sono suoi. */
    private fun inDisparte() {
        Diario.scrivi(this, "autoradio: c'è Android Auto, resto in disparte")
        musica?.annulla()
        spegniInternet()
    }

    override fun onDestroy() {
        chiuso = true; vivo = null; h.removeCallbacksAndMessages(null)
        risposta?.complete(false); numero.value = null
        try { ascolto?.close() } catch (_: Exception) {}
        client?.chiudi(); musica?.chiudi(); voce?.shutdown()
        proiezione?.removeObserver(guardaAuto)
        unregisterReceiver(bluetooth); unregisterReceiver(spento); lasciaAcceso()
        getSystemService(AudioManager::class.java).removeOnModeChangedListener(telefonata)
        if (partito) spegniInternet()        // se Android non ci ha lasciati partire, la radio può starlo usando
        Guscio.lascia(); if (veglia.isHeld) veglia.release()
        stato.value = "ferma"
        super.onDestroy()
    }

    // ---------- collegamento ----------

    private val inPresentazione = java.util.concurrent.atomic.AtomicInteger()

    private fun ascolta() {
        while (!chiuso) try {
            ServerSocket(Canale.PORTA).use { ss -> ascolto = ss; while (!chiuso) { val s = ss.accept()
                // chi apre collegamenti e poi tace terrebbe un thread ciascuno: al più 3 insieme, e solo dall'hotspot
                if (parcheggiata || inPresentazione.get() >= 3 || estranea(s)) { try { s.close() } catch (_: Exception) {}; continue }
                inPresentazione.incrementAndGet(); Thread({ accogli(s) }, "radio").start() } }
        } catch (e: Exception) { if (!chiuso) { Diario.scrivi(this, "autoradio: ascolto interrotto: $e"); Thread.sleep(3000) } }
    }

    /**
     * Collegamento arrivato da una rete a cui il telefono è collegato con internet (Wi-Fi di altri, rete mobile) e non dal suo hotspot,
     * che per Android non è una rete del telefono. La rete propria della radio, senza internet, passa.
     */
    private fun estranea(s: Socket): Boolean {
        if (BuildConfig.DEBUG) return false        // il banco passa dalla rete degli emulatori
        val cm = getSystemService(android.net.ConnectivityManager::class.java)
        @Suppress("DEPRECATION") return cm.allNetworks.any { n -> cm.getNetworkCapabilities(n)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            cm.getLinkProperties(n)?.linkAddresses.orEmpty().any { it.address == s.localAddress } }
    }

    private fun accogli(s: Socket) {
        try {
            val aperto = System.currentTimeMillis() < abbinaFino
            val c = try { Canale.rispondi(s, imp.radioChiave, if (aperto) ::conferma else null) { k ->
                abbinaFino = 0; imp.radioChiave = k; imp.radioAttiva = true; Guscio.androidAuto(this, imp); Diario.scrivi(this, "autoradio: radio abbinata")
            } } finally { inPresentazione.decrementAndGet() } ?: return s.close()
            if (c.uso == Canale.SOLO_AUDIO) return client?.audio(c) ?: c.close()
            client?.chiudi()
            Client(c).also { client = it }.gira()
        } catch (e: Exception) { try { s.close() } catch (_: Exception) {}; if (e is Canale.Rifiutato) Diario.scrivi(this, "autoradio: collegamento rifiutato: ${e.message}") }
    }

    private val staAbbinando = java.util.concurrent.atomic.AtomicBoolean()

    /** Un abbinamento alla volta: se no un secondo apparecchio cambierebbe il numero sotto il dito. */
    private fun conferma(n: String): Boolean {
        if (!staAbbinando.compareAndSet(false, true)) return false
        val f = CompletableFuture<Boolean>(); risposta = f; numero.value = n
        return try { f.get(100, TimeUnit.SECONDS) } catch (_: Exception) { false } finally { numero.value = null; risposta = null; staAbbinando.set(false) }
    }

    /** Una radio collegata: un thread scrive dalla coda, questo legge i comandi, un altro batte il secondo. */
    private inner class Client(private val c: Canale) {
        private val coda = LinkedBlockingQueue<JSONObject>(400)
        @Volatile private var fine = false
        private val sveglio = getSystemService(android.os.PowerManager::class.java).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "autoobd:radio")

        /** L'audio del telefono sta uscendo dalla radio tramite l'app. */
        @Volatile var inRadio = false; private set
        @Volatile private var catture = 0
        @Volatile private var canaleAudio: Canale? = null
        private val audio = AudioRadio()
        // il peggio dell'ultimo minuto, in millisecondi
        @Volatile private var fermoAudio = 0.0; @Volatile private var attesaAudio = 0.0; @Volatile private var fermoVideo = 0.0
        private var persiPrima = 0; private var bytePrima = 0L

        private fun misure() {
            val b = registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            Diario.misure(this@RadioService, "telefono", mapOf("audio_persi_ms" to (audio.persi - persiPrima) * 21.3, "audio_fermo" to fermoAudio, "audio_attesa" to attesaAudio, "video_fermo" to fermoVideo,
                "kb" to (c.passati - bytePrima) / 1024, "gradi" to b?.getIntExtra("temperature", 0)?.div(10.0), "carica" to b?.getIntExtra("level", 0),
                "scalda" to getSystemService(android.os.PowerManager::class.java).currentThermalStatus))
            Coda.salva(this@RadioService)        // senza un viaggio in corso nessun altro lo fa
            persiPrima = audio.persi; bytePrima = c.passati; fermoAudio = 0.0; attesaAudio = 0.0; fermoVideo = 0.0
            // un aggiornamento del telefono può rompere lo spegnimento del pannello: lo si scrive
            if (acceso.isHeld) Guscio.fai(this@RadioService) { g -> g?.stato()?.substringAfter("${GuscioServizio.PANNELLO_GUASTO}: ", "")?.takeIf { it.isNotEmpty() && it != pannello }?.let {
                pannello = it; Diario.scrivi(this@RadioService, "autoradio: ${GuscioServizio.PANNELLO_GUASTO}: $it") } }
        }
        private var pannello = ""
        @Volatile private var schermo: ParcelFileDescriptor? = null

        fun manda(m: JSONObject) { if (!fine && !coda.offer(m)) chiudi() }      // coda piena: la radio non legge più
        fun chiudi() { fine = true; try { c.close() } catch (_: Exception) {} }
        /** Lavoro lungo per un messaggio della radio, fuori dal thread che legge: un errore va nel diario e non chiude l'app. */
        private fun lavora(cosa: String, f: () -> Unit) = Thread { try { f() } catch (e: Exception) { Diario.scrivi(this@RadioService, "autoradio: $cosa non riuscito: $e") } }.start()

        @SuppressLint("WakelockTimeout")
        fun gira() {
            sveglio.acquire()      // a schermo spento la CPU dormirebbe e la radio crederebbe caduto il collegamento
            stato.value = "radio collegata"; Diario.scrivi(this@RadioService, "autoradio: radio collegata" + if (primaVolta) ", ${dopoS()} s dall'avvio" else ""); primaVolta = false
            ViaggioService.seInAuto(this@RadioService, "radio collegata")      // se il segnale del Bluetooth si era perso, parte da qui
            // per tutto il collegamento il telefono resta sveglio a pannello spento; senza Shizuku no, se no lo schermo resterebbe acceso
            Guscio.fai(this@RadioService) { g -> if (g != null && !fine) { tieniAcceso(); g.tieniSveglio(true) } }
            val scrive = Thread({ try { while (!fine) coda.poll(1, TimeUnit.SECONDS)?.let(c::invia) } catch (_: Exception) {} finally { chiudi() } }, "radio-scrive").apply { start() }
            val batte = Thread({ var n = 0; var salvati = ViaggioService.salvati; while (!fine) { try { manda(attimo()); if (++n % 60 == 0) misure(); if (n % 5 == 0 && schermo != null) togliEstranee()
                if (salvati != ViaggioService.salvati) { salvati = ViaggioService.salvati; manda(saluto()); lavora("dati") { mandaDati() } }     // viaggio finito con la radio accesa
                // guasti appena letti (anche chiesti dalla radio): subito; il resto (km, scadenze, riepilogo) ogni 30 s, se è cambiato
                if (imp.guastiOra != letti || n % 30 == 0) { letti = imp.guastiOra; lavora("dati") { mandaDati() } }
                Thread.sleep(1000) } catch (_: InterruptedException) { break } } }, "radio-batte").apply { start() }
            manda(saluto()); lavora("dati") { mandaDati() }; mandaApp(); h.post { musica?.tutto() }
            val gps = Gps(applicationContext) { p, ms, dir -> manda(JSONObject().put("t", "gps").put("lat", p.latitude).put("lon", p.longitude).put("vel", ms.toDouble())
                .put("dir", dir?.toDouble() ?: JSONObject.NULL).put("prec", p.accuracy.toDouble()).put("alt", p.altitude)) }
            h.post { if (!fine) gps.avvia() }
            try { while (!fine) { val m = c.leggi()
                // un messaggio con un campo mancante o di un'altra versione salta da solo, senza far cadere il collegamento con video e audio
                try { ricevi(m) } catch (e: Exception) { Diario.scrivi(this@RadioService, "autoradio: messaggio «${m.optString("t").take(20)}» della radio saltato: $e") } } }
            catch (e: Exception) { if (!chiuso) Diario.scrivi(this@RadioService, "autoradio: radio scollegata (${e.message ?: e.javaClass.simpleName})") }
            finally {
                Coda.salva(this@RadioService); Coda.programma(this@RadioService)
                chiudi(); canaleAudio?.close(); scrive.interrupt(); batte.interrupt(); sveglio.release()
                h.post { gps.ferma() }
                if (inRadio && client === this && !inAuto(this@RadioService, imp)) h.post { riprendi = riprendi || musica?.suonaOra() == true; musica?.pausa() }      // auto spenta: se no la musica uscirebbe dal telefono
                Guscio.fai(this@RadioService) { g -> val altro = client
                    if (altro == null || altro === this) { lasciaAcceso(); if (inRadio || schermo != null) { g?.audioVia(); g?.schermoVia() }; g?.tieniSveglio(false) }; inRadio = false }
                if (client === this) { client = null; if (!chiuso) stato.value = "in attesa della radio" }
                // l'hotspot a 5 GHz aspettava che la radio non fosse più collegata (K3)
                if (verso5 && !chiuso && client == null) { verso5 = false; h.post { riaccendi(2, "il telefono ha lasciato il Wi-Fi") } }
            }
        }

        private fun ricevi(m: JSONObject) {
            when (m.optString("t")) {
                "musica" -> h.post { try { musica?.comando(m) } catch (e: Exception) { Diario.scrivi(this@RadioService, "autoradio: comando musica: $e") } }
                "schermo" -> schermo(m)
                "apri" -> apri(m.getString("p"))
                "aperte" -> aperte(m.optInt("chiudi"))
                // il decodificatore della radio è ripartito: formato e immagine completa, al più ogni 3 s
                "chiave" -> SystemClock.elapsedRealtime().let { t -> if (rifaiVideo.passa(t)) { rifaiVideo.fatto(t); rifai() } }
                "viaggio" -> lavora("viaggio") { manda(if (m.optLong("inizio") == 0L) percorsoOra() else viaggio(m.optLong("inizio"))) }
                "tocco" -> Guscio.pronto()?.let { g -> val p = m.getJSONArray("p"); g.tocco(m.getInt("a"), IntArray(p.length()) { p.getInt(it) }) }
                "tasto" -> {
                    val k = m.getInt("k"); Guscio.pronto()?.tasto(k)
                    if (k == android.view.KeyEvent.KEYCODE_BACK) { h.removeCallbacks(vuoto); h.postDelayed(vuoto, 700) }
                }
                "casa" -> { val nome = m.optString("nome"); lavora("comando $nome") {
                    val e = when { nome != "cancello" -> casa(nome)
                        !cancello.passa(SystemClock.elapsedRealtime()) -> "Cancello già comandato: aspetta qualche secondo"
                        else -> try { casa(nome) } finally { cancello.fatto(SystemClock.elapsedRealtime()) } }
                    manda(JSONObject().put("t", "esito").put("ok", e == null).put("testo", e ?: "Fatto")) } }
                "leggi" -> h.post { leggi(m.optString("testo").take(600)) }
                "eco" -> manda(m)
                "misure" -> m.getJSONObject("v").let { v -> banda(v.optDouble("mhz")); Diario.misure(this@RadioService, "radio", v.keys().asSequence().filter { it.matches(Regex("[a-z_]{1,20}")) }.associateWith { v.optDouble(it) }) }
                "log" -> Diario.scrivi(this@RadioService, "radio: ${m.optString("m").take(500)}")
                "rete" -> Avvio.reteRadio(this@RadioService, m.optString("nome"), m.optString("chiave"))
                "apk" -> lavora("aggiornamento") { mandaApk() }
                "rifornimenti" -> lavora("rifornimenti") { manda(rifornimenti()) }
                "foto" -> m.optLong("quando").let { q -> lavora("foto") { manda(JSONObject().put("t", "foto").put("quando", q).put("jpg", foto(q))) } }
                "leggiGuasti" -> dongle().let { su -> if (su) ViaggioService.leggiGuasti = true; manda(esito(if (su) "Lettura dei guasti avviata" else "Dongle non collegato", su)) }
                // il servizio con la radio collegata resta acceso anche fra un viaggio e l'altro: nuovoViaggio chiude quello aperto o fa partire il prossimo
                "nuovoViaggio" -> lavora("nuovo viaggio") { val t = ViaggioService.nuovoViaggio(this@RadioService); val ok = !t.startsWith("Viaggio non avviato")
                    if (!ok) Diario.scrivi(this@RadioService, "autoradio: $t")
                    manda(esito(if (ok) t else "Android non lo lascia partire da qui: tocca Avvia sul telefono", ok)) }
                Canale.NON_VALIDO -> Diario.scrivi(this@RadioService, "autoradio: messaggio della radio non leggibile: ${m.optString("errore").take(200)}")
            }
        }
        private val rifaiVideo = UnaVolta(3000)
        @Volatile private var letti = imp.guastiOra
        private var datiMandati = ""
        /** Guasti, scadenze, km e riepilogo per la radio (P3, M3-M5): mandati solo se cambiano. */
        @Synchronized private fun mandaDati() { val d = dati(); if (d.toString() != datiMandati) { datiMandati = d.toString(); manda(d) } }

        /**
         * Sullo schermo della radio solo le app scelte: da Maps ("Condividi") o da un link se ne aprono altre (WhatsApp, Gmail, il browser),
         * e un passeggero le leggerebbe senza PIN. Vengono tolte dallo schermo della radio, non fermate.
         */
        private fun togliEstranee() = Guscio.fai(this@RadioService) { g ->
            if (g == null || schermo == null || fine) return@fai
            val scelte = AppRadio.scelti(imp)
            g.aperte().lines().mapNotNull { r -> r.split(' ').takeIf { it.size == 2 } }.filter { (_, p) -> p !in scelte && p !in DI_SISTEMA }.forEach { (n, p) ->
                n.toIntOrNull()?.let { g.chiudi(-it); Diario.scrivi(this@RadioService, "autoradio: $p tolta dallo schermo della radio, non è tra le app scelte") } }
        }

        // ---------- app del telefono sulla radio ----------

        private val vuoto = Runnable { Guscio.fai(this@RadioService) { g -> if (g != null && schermo != null && g.vuoto()) manda(JSONObject().put("t", "schermo").put("fine", true)) } }

        fun mandaApp() { Thread { manda(JSONObject().put("t", "telefono").put("l", JSONArray().apply {
            AppRadio.scelte(this@RadioService, imp).forEach { put(JSONObject().put("p", it.pkg).put("n", it.nome).put("i", AppRadio.icona(this@RadioService, it))) } })) }.start() }

        /** La radio mostra un'app ([p]) nel suo riquadro, o non guarda più (larghezza 0). */
        /** [tentativo]: 0 come chiesto dalla radio, 1 ridisegno sullo stesso schermo (le app restano dov'erano), 2 schermo nuovo. */
        private fun schermo(m: JSONObject, tentativo: Int = 0): Unit = Guscio.fai(this@RadioService) { g ->
            val l = m.optInt("l") and -8; val a = m.optInt("a") and -8
            if (fine) return@fai
            if (l < 320 || a < 240 || l > 2560 || a > 1600) { schermo = null; g?.schermoVia(); return@fai }
            if (g == null) return@fai manda(JSONObject().put("t", "schermo").put("no", Guscio.manca(this@RadioService) ?: "i permessi del telefono non rispondono"))
            riquadro = l to a
            if (tentativo == 2) g.schermoNuovo()
            val f = g.schermo(l, a, (minOf(l, a) * 200 / 720).coerceIn(120, 320)); schermo = f; tieniAcceso()
            Thread({ passa(f) { i -> val b = ByteArray(i.readInt() + 1); visto = f; b[0] = Canale.VIDEO; i.readFully(b, 1, b.size - 1); val t = System.nanoTime(); c.invia(b); fermoVideo = maxOf(fermoVideo, (System.nanoTime() - t) / 1e6) }
                // finito senza che nessuno l'abbia chiesto: si riprende, con l'app dov'era
                h.postDelayed({ if (!fine && schermo === f) { Diario.scrivi(this@RadioService, "autoradio: video fermo, riparte"); schermo(JSONObject().put("l", l).put("a", a)) } }, 2000)
            }, "radio-video").start()
            m.optString("p").ifEmpty { null }?.let { lancia(g, it) }
            // nessuna immagine: si scrive perché, si ridisegna, e solo se non basta si rifà lo schermo da capo (le app passano al telefono e tornano)
            h.postDelayed({ if (!fine && schermo === f && visto !== f) Guscio.fai(this@RadioService) { x -> if (schermo === f && visto !== f) {
                Diario.scrivi(this@RadioService, "autoradio: nessuna immagine da ${ultima.ifEmpty { "app" }}${when (tentativo) { 0 -> ", ridisegno"; 1 -> ", rifaccio lo schermo"; else -> " neanche rifacendo lo schermo" }}: ${x?.stato()}")
                if (tentativo < 2) schermo(JSONObject().put("l", l).put("a", a).apply { if (tentativo == 1) put("p", ultima) }, tentativo + 1)
            } } }, 6000)
        }

        /** Lo stesso schermo da capo, con l'app dov'era. */
        fun rifai() { val (l, a) = riquadro; if (schermo != null) schermo(JSONObject().put("l", l).put("a", a)) else Guscio.fai(this@RadioService) { g -> g?.tieniSveglio(true) } }

        private fun apri(p: String) = Guscio.fai(this@RadioService) { g -> if (g != null) lancia(g, p) }

        /** Le app aperte sullo schermo della radio, la prima è quella davanti; [chiudi] = numero di quella da chiudere, -1 tutte, 0 nessuna. */
        private fun aperte(chiudi: Int) = Guscio.fai(this@RadioService) { g ->
            if (chiudi != 0) g?.aperte()?.lines()?.mapNotNull { it.substringBefore(' ').toIntOrNull() }?.filter { chiudi == -1 || it == chiudi }?.forEach(g::chiudi)
            val l = g?.aperte()?.lines()?.filter { ' ' in it }.orEmpty()
            manda(JSONObject().put("t", "aperte").put("l", JSONArray().apply { l.forEach { r -> val (n, p) = r.split(' ')
                put(JSONObject().put("id", n.toInt()).put("p", p).put("n", Musica.nome(this@RadioService, p))) } }))
            if (chiudi != 0) { h.removeCallbacks(vuoto); h.postDelayed(vuoto, 700) }
        }

        @Volatile private var visto: ParcelFileDescriptor? = null
        @Volatile private var riquadro = 0 to 0
        private var ultima = ""

        private fun lancia(g: IGuscio, p: String) {
            ultima = p
            val x = AppRadio.scelte(this@RadioService, imp).firstOrNull { it.pkg == p }       // la radio apre solo le app scelte sul telefono
            val e = if (x == null) "non è tra le app scelte sul telefono" else g.apri(x.attivita)
            if (e.isNotEmpty()) { Diario.scrivi(this@RadioService, "autoradio: $p non aperta: $e"); manda(JSONObject().put("t", "esito").put("ok", false).put("testo", "App non aperta: $e")) }
        }

        /** La radio ha aperto il collegamento dell'audio: finché dura, l'audio va lì. */
        fun audio(c: Canale) {
            canaleAudio?.close(); canaleAudio = c; audio.svuota(); suono()
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
            try { while (!fine && canaleAudio === c) { val b = audio.prossimo(); val t = System.nanoTime(); c.invia(b); fermoAudio = maxOf(fermoAudio, (System.nanoTime() - t) / 1e6); attesaAudio = maxOf(attesaAudio, audio.attesa) } } catch (_: Exception) {}
            c.close()
            // la radio richiama entro un secondo: intanto il telefono non si mette a suonare da solo
            if (canaleAudio === c) h.postDelayed({ if (canaleAudio === c) { canaleAudio = null; suono() } }, 5000)
        }

        /** Audio del telefono verso la radio: fermo durante le telefonate, che passano dal vivavoce Bluetooth. */
        fun suono(): Unit = Guscio.fai(this@RadioService) { g ->
            val su = !fine && canaleAudio != null && imp.audioRadio && g != null && getSystemService(AudioManager::class.java).mode == AudioManager.MODE_NORMAL
            if (su == inRadio) return@fai
            if (!su) { inRadio = false; return@fai g?.audioVia() ?: Unit }
            val f = g!!.audio(); inRadio = true; val mia = ++catture; Diario.scrivi(this@RadioService, "autoradio: audio del telefono sulla radio")
            Thread({
                val prima = audio.persi
                try { ParcelFileDescriptor.AutoCloseInputStream(f).use(audio::codifica) } catch (e: Exception) { Diario.scrivi(this@RadioService, "autoradio: audio fermo: $e") }
                if (audio.persi > prima) Diario.scrivi(this@RadioService, "autoradio: audio perso per la rete: ${(audio.persi - prima) * 21 / 1000.0} s")
                // finito senza che nessuno l'abbia chiesto: si ricomincia
                h.postDelayed({ if (!fine && inRadio && catture == mia) Guscio.fai(this@RadioService) { if (inRadio && catture == mia) { inRadio = false; Diario.scrivi(this@RadioService, "autoradio: cattura dell'audio fermata, riparte"); suono() } } }, 2000)
            }, "radio-audio").start()
        }

        private fun passa(f: ParcelFileDescriptor, pezzo: (DataInputStream) -> Unit) =
            try { DataInputStream(ParcelFileDescriptor.AutoCloseInputStream(f).buffered(64 * 1024)).use { i -> while (!fine) pezzo(i) } } catch (_: Exception) {}

        /** L'app della radio viaggia dentro Auto OBD (assets/autoradio.apk): si aggiorna da qui, senza chiavetta. */
        private fun mandaApk() = try {
            assets.open("autoradio.apk").use { i ->
                val tot = i.available(); val b = ByteArray(96 * 1024); var da = 0
                while (!fine) {
                    val n = i.readNBytes(b, 0, b.size); if (n == 0) break
                    while (!fine && coda.size > 4) Thread.sleep(50)      // a pezzi: dietro a decine di MB in fila battito e cancello aspetterebbero
                    coda.put(JSONObject().put("t", "apk").put("da", da).put("tot", tot).put("b", Base64.encodeToString(b, 0, n, Base64.NO_WRAP))); da += n
                }
            }
        } catch (e: Exception) { Diario.scrivi(this@RadioService, "autoradio: aggiornamento non inviato: $e") }
    }

    private fun saluto(): JSONObject {
        val tabella = Codici.di(this)
        return JSONObject().put("t", "info").put("audio", 1).put("app", packageManager.getPackageInfo(packageName, 0).versionName)
            .put("apk", try { assets.open("autoradio.versione").bufferedReader().readText().trim().toInt() } catch (_: Exception) { 0 })
            .put("scadenza", prossimaScadenza(imp.datiAuto, java.time.LocalDate.now()) ?: "").put("km", imp.datiAuto.kmTotali ?: JSONObject.NULL)
            .put("guasti", JSONArray().apply { imp.guasti.forEach { put(JSONObject().put("dove", it.centralina).put("codice", it.codice).put("presente", it.presente)
                .put("testo", tabella.spiega(it.centralina, it.codice).titolo)) } })
            .put("viaggi", ultimi(Archivio.elenco(filesDir)))
    }

    private fun ultimi(l: List<ViaggioSalvato>) = JSONArray().apply { l.take(20).forEach { v -> put(JSONObject().put("inizio", v.inizio).put("fine", v.fine).put("km", n(v.km))
        .put("kml", n(Consumo.kmLitroMedio(v.km, v.litri)))) } }
    /** JSON non accetta NaN e infiniti: diventano null. */
    private fun n(x: Double?): Any = x?.takeIf { it.isFinite() } ?: JSONObject.NULL
    private fun esito(testo: String, ok: Boolean) = JSONObject().put("t", "esito").put("ok", ok).put("testo", testo)
    /** Il dongle risponde adesso (non un viaggio col solo GPS). */
    private fun dongle() = ViaggioService.inViaggio && DalVivo.stato.value.let { it.inViaggio && System.currentTimeMillis() - it.ora < 15_000 }

    /** Il messaggio `dati` per la radio: guasti spiegati, tutte le scadenze, km, riepilogo della settimana e del mese, ultimi viaggi. */
    private fun dati(): JSONObject {
        val tabella = Codici.di(this); val d = imp.datiAuto; val viaggi = Archivio.elenco(filesDir); val oggi = LocalDate.now()
        return JSONObject().put("t", "dati").put("km", n(d.kmTotali)).put("letti", imp.guastiOra)
            .put("guasti", JSONArray().apply { imp.guasti.forEach { val v = tabella.spiega(it.centralina, it.codice)
                put(JSONObject().put("dove", it.centralina).put("codice", it.codice).put("presente", it.presente).put("testo", v.titolo).put("effetto", v.effetto).put("cosa", v.cosaFare)) } })
            .put("scadenze", JSONArray().apply { scadenze(d).forEach { s -> put(JSONObject().put("nome", s.nome).apply {
                s.data?.let { put("data", it.toString()).put("giorni", ChronoUnit.DAYS.between(oggi, it)) }; s.km?.let { put("km", n(it)) } }) } })
            .put("riepilogo", riepilogo(viaggi)).put("viaggi", ultimi(viaggi))
    }

    private var riepilogoChiave = ""
    private var riepilogoFatto = JSONObject()
    /** Km, litri e spesa (benzina + pedaggi, come nella scheda Viaggi) della settimana e del mese: si rifà solo se cambiano viaggi, giorno o fatture. */
    @Synchronized private fun riepilogo(viaggi: List<ViaggioSalvato>): JSONObject {
        val settimana = org.prandoni.autoobd.ui.inizioSettimana(); val mese = org.prandoni.autoobd.ui.inizioMese()
        val f = Pedaggi.fatture(this)
        val chiave = "${viaggi.firstOrNull()?.id}|${viaggi.size}|$settimana|$mese|${f.size}"
        if (chiave == riepilogoChiave) return riepilogoFatto
        val prezzi = Pedaggi.prezzi(this); val veri = Pedaggi.perViaggio(viaggi, f)
        val dentro = viaggi.filter { it.inizio >= minOf(settimana, mese) }
        val euro = dentro.associate { v -> val fatt = f.any { it.copre(v.fine) }      // un viaggio illeggibile conta 0, non ferma il riepilogo
            v.id to try { Costo.di(v.litri, v.fine, veri[v.id] ?: emptyList(), if (fatt) emptyList() else Pedaggi.stima(this, Archivio.punti(filesDir, v.id), f), fatt, prezzi).totale } catch (_: Exception) { 0.0 } }
        fun periodo(da: Long) = dentro.filter { it.inizio >= da }.let { l -> JSONObject().put("km", n(l.sumOf { it.km })).put("litri", n(l.sumOf { it.litri })).put("euro", n(l.sumOf { euro[it.id] ?: 0.0 })) }
        return JSONObject().put("settimana", periodo(settimana)).put("mese", periodo(mese)).also { riepilogoFatto = it; riepilogoChiave = chiave }
    }

    /** Gli ultimi 30 rifornimenti per la radio (M6); la foto si chiede a parte, una alla volta. */
    private fun rifornimenti(): JSONObject {
        val d = Pedaggi.distributori(this)
        return JSONObject().put("t", "rifornimenti").put("l", JSONArray().apply { Rifornimento.elenco(filesDir).take(30).forEach { r ->
            put(JSONObject().put("quando", r.ms).put("litri", n(r.litri)).put("euro", n(r.euro)).put("prezzo", n(r.prezzo)).put("km", n(r.kmTotali)).put("pieno", r.pieno)
                .put("distributore", d?.perRifornimento?.get(r.ms)?.let { "${it.nome}, ${it.comune}" } ?: "").put("foto", Rifornimento.foto(this@RadioService, r.ms).exists())) } })
    }

    /** La foto del display del rifornimento, ridotta per la radio: lato lungo 800 px, al più ~150 KB. "" se non c'è. */
    private fun foto(quando: Long): String {
        val f = Rifornimento.foto(this, quando); if (!f.exists()) return ""
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeFile(f.path, o)
        var campione = 1; while (maxOf(o.outWidth, o.outHeight) / (campione * 2) >= 800) campione *= 2
        val b = android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = campione }) ?: return ""
        val k = 800f / maxOf(b.width, b.height)
        val r = if (k < 1) android.graphics.Bitmap.createScaledBitmap(b, (b.width * k).toInt(), (b.height * k).toInt(), true) else b
        var q = 70; var jpg: ByteArray
        do { jpg = java.io.ByteArrayOutputStream().also { r.compress(android.graphics.Bitmap.CompressFormat.JPEG, q, it) }.toByteArray(); q -= 15 } while (jpg.size > 150_000 && q > 20)
        return Base64.encodeToString(jpg, Base64.NO_WRAP)
    }

    /** Un viaggio dell'archivio per la radio: i numeri, la spesa e il percorso sfoltito (al più 800 punti). */
    /** Il percorso del viaggio in corso (inizio 0), sfoltito a 600 punti: per la mappa che cresce nella Home della radio. */
    private fun percorsoOra(): JSONObject {
        val p = ViaggioService.percorsoOra; val passo = (p.size + 599) / 600
        return JSONObject().put("t", "viaggio").put("inizio", 0).put("ok", p.size > 1)
            .put("p", JSONArray().apply { p.filterIndexed { i, _ -> i % passo.coerceAtLeast(1) == 0 || i == p.size - 1 }.forEach { put(it.lat).put(it.lon).put(it.vel) } })
    }

    private fun viaggio(inizio: Long): JSONObject {
        val o = JSONObject().put("t", "viaggio").put("inizio", inizio)
        val v = Archivio.elenco(filesDir).firstOrNull { it.inizio == inizio } ?: return o.put("ok", false)
        val p = Archivio.punti(filesDir, v.id); val passo = (p.size + 799) / 800
        val c = try { Costo.di(v.litri, v.fine, emptyList(), Pedaggi.stima(this, p), false, Pedaggi.prezzi(this)) } catch (_: Exception) { null }
        val costo = c?.testo
        return o.put("ok", true).put("benzina", n(c?.benzina)).put("caselli", n(c?.pedaggi)).put("fine", v.fine).put("km", v.km).put("durata", v.durataS).put("guida", v.guidaS).put("sosta", v.sostaS).put("soste", v.soste)
            .put("litri", v.litri).put("kml", n(Consumo.kmLitroMedio(v.km, v.litri))).put("velMax", v.velMax).put("velMedia", n(v.velMedia)).put("giriMax", v.giriMax)
            .put("tempMax", n(v.tempMax)).put("carbInizio", n(v.carbInizio)).put("carbFine", n(v.carbFine)).put("costo", costo ?: "").put("tipo", v.tipo)
            .put("allarmi", JSONArray(v.allarmi)).put("p", JSONArray().apply { p.filterIndexed { i, _ -> i % passo == 0 || i == p.size - 1 }.forEach { put(it.lat).put(it.lon).put(it.vel) } })
            .put("soste_dove", JSONArray().apply { v.luoghiSoste.forEach { put(it.lat).put(it.lon) } })
    }

    /** Una volta al secondo: valori dell'auto, limite, svolta. Tiene vivo il collegamento. */
    private fun attimo(): JSONObject {
        val i = DalVivo.stato.value; val s = Navigatore.svolta.value
        return JSONObject().put("t", "vivo").put("viaggio", i.inViaggio).put("chiamata", getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL).put("v", JSONObject().apply { i.valori.forEach { (k, v) -> if (v.isFinite()) put(k, v) } })
            .put("allarmi", JSONArray(i.allarmi.mapNotNull { Sensori.di(it)?.nome })).put("allarmiId", JSONArray(i.allarmi)).put("lim", Limiti.attuale.value ?: JSONObject.NULL)
            .apply { registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))?.let { b ->      // come la barra di stato del telefono
                val l = b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1); val sc = b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
                put("batt", if (l < 0 || sc <= 0) -1 else l * 100 / sc).put("carica", b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0) } }
            // tacche 0–4 della rete mobile, -1 senza rete (modalità aereo, nessuna SIM)
            .put("segnale", try { if (android.provider.Settings.Global.getInt(contentResolver, android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) == 1) -1
                else getSystemService(android.telephony.TelephonyManager::class.java).signalStrength?.level ?: -1 } catch (_: Exception) { -1 })
            .put("svolta", s?.let { JSONObject().put("dir", it.direzione.name).put("metri", it.metri ?: JSONObject.NULL) } ?: JSONObject.NULL)
    }

    private val cancello = UnaVolta(10_000)
    private var primaVolta = true

    /** Comando di casa tramite il ricevitore, che ne accetta solo alcuni. Null se è andato, se no il motivo. */
    private fun casa(nome: String): String? = if (imp.url.isEmpty()) "Manca l'indirizzo di casa in Auto OBD" else try {
        val c = URL(imp.url + "/comando").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 12000; c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Authorization", "Bearer ${imp.token}"); c.setRequestProperty("Content-Type", "application/json")
        val corpo = JSONObject().put("nome", nome).toString().toByteArray()
        c.setFixedLengthStreamingMode(corpo.size)      // se no, a rete caduta, Android rimanda da solo la richiesta: il cancello riceverebbe due impulsi
        c.outputStream.use { it.write(corpo) }
        val r = c.responseCode; c.disconnect()
        Diario.scrivi(this, "autoradio: comando $nome → $r")
        if (r == 204) null else "Casa non ha accettato il comando ($r)"
    } catch (e: Exception) { Diario.scrivi(this, "autoradio: comando $nome: $e"); "Casa non ha risposto: guarda se si è mosso prima di riprovare" }

    // ---------- avvisi e lettura a voce ----------

    private val visti = LinkedHashMap<String, String>()

    private fun avviso(ctx: Context, n: StatusBarNotification) {
        val cl = client ?: return
        if (!imp.avvisiRadio || n.isOngoing || n.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0 || System.currentTimeMillis() - n.postTime > 15_000) return
        val messaggio = n.notification.category == Notification.CATEGORY_MESSAGE || n.notification.extras.getString(Notification.EXTRA_TEMPLATE)?.endsWith("MessagingStyle") == true
        val casa = n.packageName == "io.homeassistant.companion.android"
        if (!messaggio && !casa && n.packageName != packageName) return
        val e = n.notification.extras
        val da = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(); val testo = e.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (testo.isBlank() && da.isBlank() || visti.put(n.key, "$da|$testo") == "$da|$testo") return
        if (visti.size > 50) visti.remove(visti.keys.first())
        cl.manda(JSONObject().put("t", "avviso").put("app", Musica.nome(ctx, n.packageName)).put("da", da.take(80)).put("testo", testo.take(600)).put("messaggio", messaggio))
    }

    private fun leggi(testo: String) {
        val am = getSystemService(AudioManager::class.java)
        val uso = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val fuoco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(uso).build()
        fun di(t: TextToSpeech) {
            t.setAudioAttributes(uso)
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { am.abandonAudioFocusRequest(fuoco) }
                @Deprecated("") override fun onError(id: String?) { am.abandonAudioFocusRequest(fuoco) }
            })
            am.requestAudioFocus(fuoco); Voce.imposta(this, t)
            if (t.speak(testo, TextToSpeech.QUEUE_FLUSH, null, "radio") != TextToSpeech.SUCCESS) am.abandonAudioFocusRequest(fuoco)
        }
        voce?.let { return di(it) }
        voce = Voce.crea(this) { t -> h.post { if (t != null) di(t) else { voce = null; Diario.scrivi(this, "autoradio: voce italiana non disponibile") } } }
    }
}
