package org.prandoni.autoobd

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobScheduler
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelUuid
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.text.Normalizer
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * L'orologio T-Watch (repository orologio-t-watch): si annuncia in Bluetooth quando ha bisogno della casa, il telefono si collega, porta la domanda al ricevitore
 * (POST /orologio) e riporta la risposta, con le notifiche del telefono. Pensato per non consumare: la ricerca la fa il chip Bluetooth ([cerca]).
 */
@Suppress("MissingPermission")
object Orologio {
    val SERVIZIO: UUID = UUID.fromString("7a1e0001-6f72-6f6c-6f67-696f64697061")
    val SCRIVI: UUID = UUID.fromString("7a1e0002-6f72-6f6c-6f67-696f64697061")
    val LEGGI: UUID = UUID.fromString("7a1e0003-6f72-6f6c-6f67-696f64697061")
    val AVVISA: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private val caso = SecureRandom()
    fun aCaso(n: Int) = ByteArray(n).also(caso::nextBytes)

    /** La stessa che ha l'orologio: ricavata dal token, che così non deve stare anche lì. */
    fun chiave(token: String): ByteArray = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(token.toByteArray(), "HmacSHA256")); doFinal("orologio-ble".toByteArray()).copyOf(16) }
    /** Lega il messaggio a questo collegamento e a questo giro: registrato e ripetuto non vale. */
    private fun lega(chi: Char, np: ByteArray, nw: ByteArray, giro: Int) = byteArrayOf(chi.code.toByte()) + np + nw + byteArrayOf(giro.toByte())
    private fun gcm(modo: Int, k: ByteArray, nonce: ByteArray, lega: ByteArray, x: ByteArray) =
        Cipher.getInstance("AES/GCM/NoPadding").run { init(modo, SecretKeySpec(k, "AES"), GCMParameterSpec(128, nonce)); updateAAD(lega); doFinal(x) }
    /** Domanda dell'orologio: 16 byte a caso, 12 di nonce, testo cifrato e firma. Un'eccezione se non è la sua. */
    fun apri(k: ByteArray, np: ByteArray, giro: Int, m: ByteArray): Pair<ByteArray, String> {
        require(m.size > 44) { "messaggio corto" }
        val nw = m.copyOf(16)
        return nw to String(gcm(Cipher.DECRYPT_MODE, k, m.copyOfRange(16, 28), lega('O', np, nw, giro), m.copyOfRange(28, m.size)))
    }
    fun chiudi(k: ByteArray, np: ByteArray, nw: ByteArray, giro: Int, testo: String): ByteArray = aCaso(12).let { it + gcm(Cipher.ENCRYPT_MODE, k, it, lega('T', np, nw, giro), testo.toByteArray()) }
    /** Primo byte: 0 continua, 1 ultimo. */
    fun pezzi(m: ByteArray, max: Int) = m.indices.step(max).map { i -> byteArrayOf(if (i + max >= m.size) 1 else 0) + m.copyOfRange(i, minOf(m.size, i + max)) }

    private fun esito(ctx: Context) = PendingIntent.getBroadcast(ctx, 30, Intent(ctx, OrologioRicevitore::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
    private fun radio(ctx: Context): BluetoothLeScanner? = ctx.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner

    /** La ricerca vive nel sistema, non nell'app: il chip guarda solo il nostro servizio e sveglia l'app quando lo sente. */
    private fun cerca(ctx: Context) {
        val s = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build()
        val e = radio(ctx)?.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVIZIO)).build()), s, esito(ctx))
        if (e != null && e != 0 && e != 1) Diario.scrivi(ctx, "orologio: ricerca non partita ($e)")      // 1 = c'era già
    }
    private fun smetti(ctx: Context) { radio(ctx)?.stopScan(esito(ctx)) }

    /** Cerca sempre, in casa e fuori: l'orologio usa il Wi-Fi solo se il telefono manca. Da chiamare fuori dal thread principale. */
    @Synchronized fun decidi(ctx: Context) {
        ctx.getSystemService(JobScheduler::class.java).cancel(4)       // fino alla 2.55 cambiava con la rete
        try { if (Impostazioni(ctx).orologio) cerca(ctx) else { smetti(ctx); tutteVia(ctx) } }
        catch (e: Exception) { Diario.scrivi(ctx, "orologio: ricerca non cambiata: $e") }
    }
    fun decidiPresto(ctx: Context) = ctx.applicationContext.let { Thread { decidi(it) }.start() }

    // ---------- notifiche del telefono sull'orologio ----------
    // Restano qui, in memoria, finché l'orologio non le prende: vanno solo a lui, cifrate. Al ricevitore di casa non arrivano mai.
    val FISCHIO: UUID = UUID.fromString("7a1e0004-6f72-6f6c-6f67-696f64697061")
    data class Nota(val chiave: String, val app: String, val titolo: String, val testo: String, val tipo: String, val nata: Long = System.currentTimeMillis())
    private val note = ArrayList<Nota>(); private val viste = LinkedHashMap<String, String>(); private var chiamata: String? = null; private var annuncio: AdvertiseCallback? = null
    private const val VECCHIA = 2 * 3_600_000L

    /** L'orologio conosce le lettere latine e poco altro: via faccine e segni invisibili, il resto si semplifica. */
    fun pulito(s: String?, max: Int): String {
        val b = StringBuilder()
        for (c in Normalizer.normalize(s.orEmpty(), Normalizer.Form.NFC)) when {
            c == '\n' || c in ' '..'~' || c in "àèéìòùÀÈÉÌÒÙ°·€→←↑↓–’“”«»…²³×√" -> b.append(c)
            c.isWhitespace() || c == '\u00A0' -> b.append(' ')
            c.isLetter() -> b.append(Normalizer.normalize(c.toString(), Normalizer.Form.NFD).filter { it in ' '..'~' })
        }
        val t = b.toString().replace(Regex(" {2,}"), " ").replace(Regex("\n\\s*\n+"), "\n").trim()
        return if (t.length <= max) t else t.take(max - 1).trimEnd() + "…"
    }

    /** Da [NavigatoreListener], per ogni notifica: passano quelle che suonerebbero, non quelle fisse, di servizio, di musica o silenziate. */
    fun notifica(ctx: Context, n: StatusBarNotification, r: NotificationListenerService.Ranking?) {
        if (!Impostazioni(ctx).orologio) return
        val x = n.notification; val e = x.extras
        if (x.category == Notification.CATEGORY_CALL) {
            val suona = e.getInt("android.callType", if (x.fullScreenIntent != null) 1 else 0) == 1
            if (suona && chiamata != n.key) { chiamata = n.key; metti(ctx, Nota(n.key, "Telefono", pulito(e.getCharSequence(Notification.EXTRA_TITLE)?.toString(), 60).ifEmpty { "Sconosciuto" }, "", "chiamata")) }
            else if (!suona) finita(ctx, n.key)
            return
        }
        if (n.isOngoing || x.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_LOCAL_ONLY) != 0 || n.packageName == ctx.packageName || e.containsKey(Notification.EXTRA_MEDIA_SESSION)
            || x.category == Notification.CATEGORY_TRANSPORT || x.category == Notification.CATEGORY_PROGRESS || x.category == Notification.CATEGORY_SERVICE) return
        if (r == null || r.importance < NotificationManager.IMPORTANCE_DEFAULT || !r.matchesInterruptionFilter() || System.currentTimeMillis() - n.postTime > 15_000) return
        val titolo = pulito(e.getCharSequence(Notification.EXTRA_TITLE)?.toString(), 60)
        val testo = pulito((e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString(), 400)
        if (titolo.isEmpty() && testo.isEmpty()) return
        synchronized(note) { if (viste.put(n.key, "$titolo|$testo") == "$titolo|$testo") return; if (viste.size > 60) viste.remove(viste.keys.first()) }
        metti(ctx, Nota(n.key, pulito(Musica.nome(ctx, n.packageName), 24), titolo, testo, ""))
    }
    /** Letta o tolta dal telefono: se l'orologio non l'ha ancora presa non serve più. */
    fun tolta(ctx: Context, chiave: String) { synchronized(note) { note.removeAll { it.chiave == chiave && it.tipo == "" }; viste.remove(chiave) }; finita(ctx, chiave) }
    private fun finita(ctx: Context, chiave: String) {
        if (chiamata != chiave) return
        chiamata = null
        val mai = synchronized(note) { note.removeAll { it.tipo == "chiamata" } }        // l'orologio non l'aveva ancora saputa
        if (!mai) metti(ctx, Nota(chiave, "", "", "", "fine"))
    }
    private fun metti(ctx: Context, n: Nota) { synchronized(note) { note.add(n); while (note.size > 8) note.removeAt(0) }; if (!OrologioService.squilla()) fischia(ctx.applicationContext) }
    /** Quelle da portare adesso, le chiamate per prime; se il messaggio non arriva tornano con [rimetti]. */
    fun prendi(): List<Nota> = synchronized(note) { note.removeAll { System.currentTimeMillis() - it.nata > (if (it.tipo == "") VECCHIA else 60_000L) }; note.sortedByDescending { it.tipo != "" }.take(4).also { note.removeAll(it.toSet()) } }
    fun rimetti(l: List<Nota>) = synchronized(note) { note.addAll(0, l) }
    fun restano() = synchronized(note) { note.isNotEmpty() }
    private fun tutteVia(ctx: Context) { synchronized(note) { note.clear() }; zitto(ctx) }

    /** Il telefono si annuncia solo se ha qualcosa da dare, al massimo due minuti: l'orologio ascolta un attimo ogni dieci secondi. */
    @Synchronized private fun fischia(ctx: Context) {
        if (ctx.checkSelfPermission(android.Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED) return
        val a = ctx.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeAdvertiser ?: return
        zitto(ctx)
        val c = object : AdvertiseCallback() { override fun onStartFailure(e: Int) { Diario.scrivi(ctx, "orologio: avviso non partito ($e)") } }
        try {
            a.startAdvertising(AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY).setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM).setConnectable(false).setTimeout(120_000).build(),
                AdvertiseData.Builder().addServiceUuid(ParcelUuid(FISCHIO)).build(), c)
            annuncio = c
        } catch (e: Exception) { Diario.scrivi(ctx, "orologio: avviso non partito: $e") }
    }
    @Synchronized fun zitto(ctx: Context) { annuncio?.let { try { ctx.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeAdvertiser?.stopAdvertising(it) } catch (_: Exception) {} }; annuncio = null }

    /** Risposta per l'orologio: quella di casa, più le notifiche. "solo" = sveglio per una notifica, la casa non gli serve e non si aspetta la rete. */
    fun rispondi(imp: Impostazioni, domanda: String, note: List<Nota>): String {
        val r = if (JSONObject(domanda).has("solo")) JSONObject().put("solo", 1).put("t", System.currentTimeMillis()) else porta(imp, domanda)
        if (note.isNotEmpty()) r.put("n", JSONArray().apply { note.forEach { put(JSONObject().put("a", it.app).put("t", it.titolo).put("x", it.testo).put("k", it.tipo)) } })
        return r.toString()
    }

    /** Domanda al ricevitore di casa; senza casa risponde almeno l'ora esatta. */
    private fun porta(imp: Impostazioni, domanda: String): JSONObject {
        val r = try {
            val c = URL(imp.url + "/orologio").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 6000; c.readTimeout = 8000; c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Authorization", "Bearer ${imp.token}"); c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(domanda.toByteArray()) }
                if (c.responseCode == 200) JSONObject(c.inputStream.use { it.readBytes() }.decodeToString()) else JSONObject().put("e", c.responseCode)
            } finally { c.disconnect() }
        } catch (_: Exception) { JSONObject().put("e", 0) }
        return r.put("t", System.currentTimeMillis())
    }
}

/** Il chip Bluetooth ha sentito l'orologio. */
class OrologioRicevitore : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (OrologioService.attivo) return
        val d = i.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT, ScanResult::class.java)?.firstOrNull()?.device ?: return
        try { ctx.startForegroundService(Intent(ctx, OrologioService::class.java).putExtra("chi", d)) }
        catch (e: Exception) { if (System.currentTimeMillis() - detto > 3_600_000) { detto = System.currentTimeMillis(); Diario.scrivi(ctx, "orologio: Android non permette il collegamento: $e") } }
    }
    companion object { private var detto = 0L }
}

/** Vive solo mentre l'orologio parla: di solito pochi secondi, e si chiude da solo dopo 30 di silenzio. */
@Suppress("MissingPermission")
class OrologioService : Service() {
    companion object {
        @Volatile var attivo = false
        @Volatile private var vivo: OrologioService? = null
        /** C'è una notifica nuova e l'orologio è già collegato: gli si dice di domandare. Falso se non è collegato. */
        fun squilla(): Boolean { val s = vivo ?: return false; s.mano.post { if (s.pronto && s.coda.isEmpty()) { s.coda.add(byteArrayOf(3)); s.gatt?.let(s::prossimo) } }; return s.pronto }
    }
    private var pronto = false; private var scrive = false; private var inviate: List<Orologio.Nota> = emptyList()
    private val mano = Handler(Looper.getMainLooper())
    private val rete = Executors.newSingleThreadExecutor()
    private var gatt: BluetoothGatt? = null
    private var np = ByteArray(16); private var giro = 0; private var mtu = 23
    private val arrivo = ByteArrayOutputStream(); private val coda = ArrayDeque<ByteArray>()
    private val basta = Runnable { fine() }
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        ViaggioService.canali(this)
        val n = Notification.Builder(this, "viaggio").setSmallIcon(R.drawable.avviso).setContentTitle("Orologio collegato").setOngoing(true).build()
        try { startForeground(30, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) } catch (e: Exception) { Diario.scrivi(this, "orologio: servizio non avviato: $e"); stopSelf(); return START_NOT_STICKY }
        val d = i?.getParcelableExtra("chi", BluetoothDevice::class.java)
        if (gatt == null) { if (d == null) { fine(); return START_NOT_STICKY }; attivo = true; vivo = this; aspetta(10_000); gatt = d.connectGatt(this, false, filo, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, mano) }
        return START_NOT_STICKY
    }
    private fun aspetta(ms: Long) { mano.removeCallbacks(basta); mano.postDelayed(basta, ms) }
    private fun fine() { mano.removeCallbacks(basta); vivo = null; pronto = false; if (inviate.isNotEmpty()) { Orologio.rimetti(inviate); inviate = emptyList() }; scrive = false; coda.clear(); gatt?.run { disconnect(); close() }; gatt = null; attivo = false; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    override fun onDestroy() { fine(); rete.shutdown(); super.onDestroy() }

    private fun prossimo(g: BluetoothGatt) { if (scrive) return; val p = coda.peek() ?: return; val c = g.getService(Orologio.SERVIZIO)?.getCharacteristic(Orologio.SCRIVI) ?: return fine()
        if (g.writeCharacteristic(c, p, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == 0) scrive = true else mano.postDelayed({ gatt?.let(::prossimo) }, 20) }

    private val filo = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, e: Int, s: Int) { if (s == BluetoothProfile.STATE_CONNECTED && e == 0) { if (!g.requestMtu(517)) g.discoverServices() } else fine() }
        override fun onMtuChanged(g: BluetoothGatt, m: Int, e: Int) { if (e == 0) mtu = m; g.discoverServices() }
        override fun onServicesDiscovered(g: BluetoothGatt, e: Int) {
            val c = g.getService(Orologio.SERVIZIO)?.getCharacteristic(Orologio.LEGGI) ?: return fine()
            g.setCharacteristicNotification(c, true); g.writeDescriptor(c.getDescriptor(Orologio.AVVISA) ?: return fine(), BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, e: Int) { if (e != 0) return fine(); np = Orologio.aCaso(16); giro = 0; coda.add(byteArrayOf(2) + np); prossimo(g) }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, e: Int) {
            scrive = false; if (e != 0) return fine(); coda.poll()
            if (coda.isEmpty()) { pronto = true; inviate = emptyList(); if (Orologio.restano()) { if (giro > 0) coda.add(byteArrayOf(3)) } else Orologio.zitto(this@OrologioService) }
            prossimo(g)
        }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, v: ByteArray) {
            if (v.isEmpty() || arrivo.size() > 8000) return fine()
            arrivo.write(v, 1, v.size - 1); if (v[0].toInt() != 1) return
            val m = arrivo.toByteArray(); arrivo.reset(); aspetta(30_000)
            val imp = Impostazioni(this@OrologioService); val k = Orologio.chiave(imp.token); val n = giro++; val p = np
            val (nw, domanda) = try { Orologio.apri(k, p, n, m) } catch (_: Exception) { return fine() }        // non è il nostro orologio
            imp.orologioVisto = System.currentTimeMillis()
            rete.execute { val note = Orologio.prendi(); val r = Orologio.chiudi(k, p, nw, n, Orologio.rispondi(imp, domanda, note)); mano.post { if (gatt == null) Orologio.rimetti(note) else inviate = note; gatt?.let { coda.addAll(Orologio.pezzi(r, minOf(mtu - 4, 500))); prossimo(it) } } }
        }
    }
}
