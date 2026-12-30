package org.prandoni.autoobd

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.util.Log
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbPairingRequiredException
import android.net.nsd.NsdManager
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.net.nsd.NsdServiceInfo
import io.github.muntashirakon.adb.android.AdbMdns
import java.net.NetworkInterface
import java.net.ConnectException
import java.net.Inet4Address
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec

/**
 * Avvia la parte coi permessi ([GuscioMain]) senza l'app Shizuku: Auto OBD si collega al debug wireless del suo stesso telefono, come farebbe
 * un PC con adb. Va abbinato una volta sola ([Abbina]); dopo, a ogni riavvio del telefono basta un Wi-Fi qualsiasi: il debug wireless lo
 * accende e lo rispegne Auto OBD, col permesso che la parte coi permessi le ha dato la prima volta.
 */
object Avvio {
    private const val WIFI_ADB = "adb_wifi_enabled"

    /** Chi si presenta al debug wireless: chiave e certificato nostri, fatti la prima volta e tenuti nei file dell'app. */
    class Adb(ctx: Context) : AbsAdbConnectionManager() {
        private val chiave: PrivateKey
        private val certificato: Certificate
        init {
            setApi(Build.VERSION.SDK_INT)
            val dir = File(ctx.noBackupFilesDir, "adb"); val k = File(dir, "chiave.der"); val c = File(dir, "certificato.der")
            if (k.exists() && c.exists()) {
                chiave = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(k.readBytes()))
                certificato = c.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
            } else {
                val coppia = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
                chiave = coppia.private; certificato = Certificato.crea(coppia)
                dir.mkdirs(); k.writeBytes(chiave.encoded); c.writeBytes(certificato.encoded)
            }
        }
        override fun getPrivateKey() = chiave
        override fun getCertificate() = certificato
        override fun getDeviceName() = "Auto OBD"
    }

    private fun pref(ctx: Context) = ctx.getSharedPreferences("avvio", Context.MODE_PRIVATE)
    fun abbinato(ctx: Context) = pref(ctx).getBoolean("abbinato", false)
    fun segna(ctx: Context, si: Boolean) = pref(ctx).edit().putBoolean("abbinato", si).apply()
    /** Il permesso di accendere da sola il debug wireless: lo dà la parte coi permessi appena parte la prima volta. */
    fun puoAccendere(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    fun wifi(ctx: Context) = ctx.getSystemService(ConnectivityManager::class.java).let { cm ->
        @Suppress("DEPRECATION") cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true } }
    fun debugAcceso(ctx: Context) = Settings.Global.getInt(ctx.contentResolver, WIFI_ADB, 0) == 1
    fun accendiDebug(ctx: Context, su: Boolean) = try { Settings.Global.putInt(ctx.contentResolver, WIFI_ADB, if (su) 1 else 0) } catch (_: Exception) { false }

    /** Cosa manca per partire da sola, detto a chi legge; null se può provarci adesso. */
    fun manca(ctx: Context): String? = when {
        !abbinato(ctx) -> "da abbinare al debug wireless, una volta sola"
        !wifi(ctx) -> "aspetta un Wi-Fi per partire"
        !debugAcceso(ctx) && !puoAccendere(ctx) -> "accendi Debug wireless nelle Opzioni sviluppatore"
        else -> null
    }

    private var provato = 0L

    /**
     * Fa partire la parte coi permessi e aspetta che si presenti ([Guscio.arrivato]). Null se è arrivata, se no il motivo.
     * Se il debug wireless era spento lo accende per il tempo che serve e lo rispegne.
     */
    @Synchronized fun avvia(ctx: Context, subito: Boolean = false): String? {
        manca(ctx)?.let { return it }
        if (!subito && System.currentTimeMillis() - provato < 45_000) return "appena provato, riprovo tra poco"
        provato = System.currentTimeMillis()
        val acceso = debugAcceso(ctx)
        if (!acceso) accendiDebug(ctx, true)
        try {
            Adb(ctx).use { a ->
                val (h, p) = trova(ctx, AdbMdns.SERVICE_TYPE_TLS_CONNECT, 15_000)
                    ?: return if (!acceso && !debugAcceso(ctx)) "Android chiede di confermare il debug wireless su questa rete" else "debug wireless non trovato"
                val ok = try { prova(indirizzi(ctx, h)) { a.connect(it, p) } } catch (_: AdbPairingRequiredException) { segna(ctx, false); return "l'abbinamento non vale più: va rifatto" }
                if (!ok) return "debug wireless: collegamento rifiutato"
                // il terminale resta aperto finché la parte coi permessi non si presenta: chiudendolo subito, la chiusura la uccideva sul nascere
                a.openStream("shell:" + comando(ctx)).use { s -> s.openInputStream().bufferedReader().readLine(); return if (Guscio.aspetta(10_000) != null) null else "la parte coi permessi non si è presentata" }
            }
        } catch (e: Exception) {
            return "debug wireless: ${e.message ?: e}"
        } finally {
            if (!acceso) accendiDebug(ctx, false)
            Diario.scrivi(ctx, "permessi: avvio col debug wireless" + if (Guscio.pronto() != null) " riuscito" else " non riuscito")
        }
    }

    /**
     * Un collegamento al debug wireless e via: Android rinnova la nostra autorizzazione, che senza collegamenti scade dopo 30 giorni
     * ([GuscioMain]). Lo chiama [AvvioJob] col telefono in carica su un Wi-Fi senza limiti, di solito di notte a casa.
     */
    @Synchronized fun rinnova(ctx: Context) {
        if (manca(ctx) != null) return
        val acceso = debugAcceso(ctx)
        if (!acceso) accendiDebug(ctx, true)
        try {
            Adb(ctx).use { a -> val (h, p) = trova(ctx, AdbMdns.SERVICE_TYPE_TLS_CONNECT, 15_000) ?: return
                if (!prova(indirizzi(ctx, h)) { a.connect(it, p) }) Diario.scrivi(ctx, "permessi: rinnovo del debug wireless rifiutato") }
        } catch (_: AdbPairingRequiredException) { segna(ctx, false); Diario.scrivi(ctx, "permessi: l'abbinamento del debug wireless non vale più: va rifatto") }
        catch (e: Exception) { Diario.scrivi(ctx, "permessi: rinnovo del debug wireless non riuscito: ${e.message ?: e}") }
        finally { if (!acceso) accendiDebug(ctx, false) }
    }

    /**
     * La rete propria della radio, imparata in un collegamento normale e data ad Android come rete suggerita: quando la radio la apre
     * (il telefono è senza permessi e non accende l'hotspot) Android ci si collega da solo, e da lì i permessi ripartono.
     */
    fun reteRadio(ctx: Context, nome: String, chiave: String) = try { ricordaRete(ctx, nome, chiave) } catch (e: Exception) { Diario.scrivi(ctx, "permessi: rete della radio non ricordata: $e") }

    private fun ricordaRete(ctx: Context, nome: String, chiave: String) {
        val ssid = nome.removeSurrounding("\""); val chi = chiave.removeSurrounding("\"")
        if (ssid.isBlank() || pref(ctx).getString("rete", null) == "$ssid\n$chi") return
        val wm = ctx.getSystemService(WifiManager::class.java)
        val s = WifiNetworkSuggestion.Builder().setSsid(ssid).apply { if (chi.length >= 8) setWpa2Passphrase(chi) }.setIsAppInteractionRequired(false).build()
        try { wm.removeNetworkSuggestions(wm.networkSuggestions) } catch (_: Exception) {}
        val r = wm.addNetworkSuggestions(listOf(s))
        if (r == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS) pref(ctx).edit().putString("rete", "$ssid\n$chi").apply()
        Diario.scrivi(ctx, "permessi: rete della radio «$ssid» " + if (r == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS) "ricordata" else "non ricordata ($r)")
    }

    /** Il servizio del debug wireless annunciato in rete: indirizzo e porta, che cambia a ogni accensione. */
    fun trova(ctx: Context, tipo: String, ms: Long): Pair<String?, Int>? {
        val nsd = ctx.getSystemService(NsdManager::class.java)
        val miei = NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.mapNotNull { it.hostAddress }.toSet()
        val q = ArrayBlockingQueue<Pair<String?, Int>>(8)
        val l = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(s: NsdServiceInfo) {
                Log.i("AutoOBD", "debug wireless in rete: ${s.serviceName}")
                @Suppress("DEPRECATION") nsd.resolveService(s, object : NsdManager.ResolveListener {
                    override fun onServiceResolved(r: NsdServiceInfo) {
                        val h = r.host?.hostAddress
                        Log.i("AutoOBD", "debug wireless: ${r.serviceName} su $h:${r.port}")
                        if (h in miei) q.offer(h to r.port)                  // solo quello di questo telefono
                    }
                    override fun onResolveFailed(r: NsdServiceInfo, e: Int) { Log.i("AutoOBD", "debug wireless: ${r.serviceName} non risolto ($e)") }
                })
            }
            override fun onStartDiscoveryFailed(t: String, e: Int) { Log.i("AutoOBD", "ricerca in rete non partita ($e)") }
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onServiceLost(s: NsdServiceInfo) {}
        }
        nsd.discoverServices("_$tipo._tcp", NsdManager.PROTOCOL_DNS_SD, l)
        try { return q.poll(ms, TimeUnit.MILLISECONDS) } finally { try { nsd.stopServiceDiscovery(l) } catch (_: Exception) {} }
    }

    /** Dove provare: l'indirizzo annunciato, poi quelli del telefono sul Wi-Fi (con due interfacce l'annuncio può indicare quella sbagliata). */
    fun indirizzi(ctx: Context, primo: String?): List<String> {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION") val wifi = cm.allNetworks.filter { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
            .flatMap { cm.getLinkProperties(it)?.linkAddresses.orEmpty() }.map { it.address }.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
        return (listOfNotNull(primo) + wifi).distinct()
    }

    /** [f] sul primo indirizzo che risponde; rifiutato da tutti, l'ultimo errore. */
    fun <T> prova(dove: List<String>, f: (String) -> T): T {
        var e: Exception = ConnectException("nessun indirizzo Wi-Fi")
        for (h in dove) try { return f(h) } catch (x: ConnectException) { e = x }
        throw e
    }

    /**
     * Il comando per il terminale: il processo vecchio va via, il nuovo si stacca dal terminale e resta acceso fino al riavvio.
     * Il terminale resta vivo 3 secondi: se finisce subito, porta con sé il processo nuovo prima che si stacchi.
     */
    fun comando(ctx: Context): String {
        val nome = if (ctx.packageName.endsWith(".prova")) "guscio_prova" else "autoobd_guscio"
        // il nome del processo vecchio lo trova pidof (pkill -x guarda il nome del thread, che è "main")
        return "kill \$(pidof $nome) 2>/dev/null; CLASSPATH='${ctx.applicationInfo.sourceDir}' nohup setsid app_process /system/bin --nice-name=$nome " +
            "${GuscioMain::class.java.name} ${ctx.packageName} ${BuildConfig.VERSION_CODE} </dev/null >/dev/null 2>&1 & echo partito; sleep 3"
    }
}
