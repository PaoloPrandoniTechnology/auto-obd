package org.prandoni.autoobd

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.GZIPOutputStream

/** Impostazioni dell'app (SharedPreferences). */
class Impostazioni(ctx: Context) {
    val p: SharedPreferences = ctx.getSharedPreferences("impostazioni", Context.MODE_PRIVATE)
    var dongle get() = p.getString("dongle", "")!!; set(v) = p.edit().putString("dongle", v).apply()
    /** Guasti dell'ultima lettura di tutte le centraline, una riga per guasto: centralina, codice, 1 se presente. */
    var guasti: List<Obd.Guasto>
        get() = p.getString("guasti", "")!!.lines().mapNotNull { r -> r.split('\t').takeIf { it.size == 3 }?.let { Obd.Guasto(it[0], it[1], it[2] == "1") } }
        set(v) = p.edit().putString("guasti", v.joinToString("\n") { "${it.centralina}\t${it.codice}\t${if (it.presente) 1 else 0}" }).apply()
    /** Centraline che non hanno risposto all'ultima lettura. */
    var mute get() = p.getString("mute", "")!!.split('\t').filter { it.isNotEmpty() }; set(v) = p.edit().putString("mute", v.joinToString("\t")).apply()
    /** Motore e cambio letti dalle centraline ("Motore F197" → testo); null = mai letti. */
    var identita: Map<String, String>?
        get() = p.getString("identita", null)?.split("\n")?.mapNotNull { it.split('\t').takeIf { c -> c.size == 2 }?.let { (k, v) -> k to v } }?.toMap()
        set(v) = p.edit().putString("identita", v?.entries?.joinToString("\n") { "${it.key}\t${it.value}" }).apply()
    var guastiOra get() = p.getLong("guasti_ora", 0L); set(v) = p.edit().putLong("guasti_ora", v).apply()
    var dongleNome get() = p.getString("dongle_nome", "")!!; set(v) = p.edit().putString("dongle_nome", v).apply()
    var dongleBle get() = p.getBoolean("dongle_ble", false); set(v) = p.edit().putBoolean("dongle_ble", v).apply()
    var voceNome get() = p.getString("voce_nome", "")!!; set(v) = p.edit().putString("voce_nome", v).apply()   // "" = la scelgo io
    var autoradio get() = p.getString("autoradio", "")!!; set(v) = p.edit().putString("autoradio", v).apply()
    var autoradioNome get() = p.getString("autoradio_nome", "")!!; set(v) = p.edit().putString("autoradio_nome", v).apply()
    var url get() = p.getString("url", BuildConfig.CASA)!!; set(v) = p.edit().putString("url", v).apply()
    /** orologio T-Watch collegato in Bluetooth: chiede i dati al server di casa, senza server parte spento */
    var orologio get() = p.getBoolean("orologio", BuildConfig.CASA.isNotEmpty()); set(v) = p.edit().putBoolean("orologio", v).apply()
    var orologioVisto get() = p.getLong("orologio_visto", 0L); set(v) = p.edit().putLong("orologio_visto", v).apply()
    var token get() = p.getString("token", BuildConfig.TOKEN)!!; set(v) = p.edit().putString("token", v).apply()
    var cilindrata get() = p.getInt("cilindrata", 1395); set(v) = p.edit().putInt("cilindrata", v).apply()
    var protocollo get() = p.getString("protocollo", "")!!; set(v) = p.edit().putString("protocollo", v).apply()
    var vin get() = p.getString("vin", "")!!; set(v) = p.edit().putString("vin", v).apply()
    var ultimoViaggio get() = p.getString("ultimo_viaggio", "nessuno")!!; set(v) = p.edit().putString("ultimo_viaggio", v).apply()
    val autoTag get() = vin.ifEmpty { "golf7" }
    var supportati: Set<Int>
        get() = p.getString("supportati", "")!!.split(",").mapNotNull { it.toIntOrNull() }.toSet()
        set(v) = p.edit().putString("supportati", v.sorted().joinToString(",")).apply()
    var datiAuto get() = DatiAuto.daJson(p.getString("dati_auto", "")!!); set(v) = p.edit().putString("dati_auto", v.aJson()).apply()
    /** Dove dovrebbe essere il contatore km della centralina a fine ultimo viaggio (Riallineo); null = riparte dalla prossima lettura. */
    var contatore get() = p.getString("contatore", null)?.toDoubleOrNull(); set(v) = p.edit().putString("contatore", v?.toString()).apply()
    /** ultimo livello del carburante (%) letto a fine viaggio: va nel rifornimento come "carburante_prima" */
    var ultimoCarburante get() = p.getFloat("ultimo_carburante", -1f).toDouble().takeIf { it >= 0 }
        set(v) = p.edit().putFloat("ultimo_carburante", (v ?: -1.0).toFloat()).apply()
    var voce get() = p.getBoolean("voce", true); set(v) = p.edit().putBoolean("voce", v).apply()
    /** partiti a dongle spento: il promemoria a voce torna ogni minuto finché non si collega */
    var ripetiDongle get() = p.getBoolean("ripeti_dongle", true); set(v) = p.edit().putBoolean("ripeti_dongle", v).apply()
    var paginaPlancia get() = p.getInt("pagina_plancia", 0); set(v) = p.edit().putInt("pagina_plancia", v).apply()
    /** minuti di quadro spento con l'autoradio ancora collegata prima di chiudere comunque il viaggio */
    var sostaMax get() = p.getInt("sosta_max", 30); set(v) = p.edit().putInt("sosta_max", v).apply()
    /** Aspetto dell'app: 1 scuro (come sempre), 2 chiaro, 0 come il telefono. HUD e vista 3D restano scuri. */
    var tema get() = p.getInt("tema", 1); set(v) = p.edit().putInt("tema", v).apply()
    // modalità HUD (riflesso sul parabrezza)
    var hudPrincipale get() = Hud.inKmLitro(p.getString("hud_principale", "velocita")!!); set(v) = p.edit().putString("hud_principale", v).apply()
    var hudSecondari: List<String>
        get() = Hud.secondari(p.getString("hud_secondari", null)?.split(",")?.joinToString(",") { Hud.inKmLitro(it.trim()) })
        set(v) = p.edit().putString("hud_secondari", v.joinToString(",")).apply()
    var hudSpecchio get() = p.getBoolean("hud_specchio", true); set(v) = p.edit().putBoolean("hud_specchio", v).apply()
    var planciaSpecchio get() = p.getBoolean("plancia_specchio", false); set(v) = p.edit().putBoolean("plancia_specchio", v).apply()
    var hudRuota get() = p.getBoolean("hud_ruota", false); set(v) = p.edit().putBoolean("hud_ruota", v).apply()
    var hudCosto get() = p.getBoolean("hud_costo", true); set(v) = p.edit().putBoolean("hud_costo", v).apply()
    var hudColore get() = p.getInt("hud_colore", 0); set(v) = p.edit().putInt("hud_colore", v).apply()
    // autoradio con l'app Golf al posto di Android Auto (RadioService)
    var radioAttiva get() = p.getBoolean("radio_attiva", false); set(v) = p.edit().putBoolean("radio_attiva", v).apply()
    var radioChiave: ByteArray?
        get() = p.getString("radio_chiave", null)?.let(org.prandoni.comune.Canale::bytes)
        set(v) = p.edit().putString("radio_chiave", v?.let(org.prandoni.comune.Canale::hex)).apply()
    /** Android Auto l'abbiamo spento noi (Shizuku) */
    var aaSpenta get() = p.getBoolean("aa_spenta", false); set(v) = p.edit().putBoolean("aa_spenta", v).apply()
    /** la musica e le voci del telefono escono dalla radio tramite l'app Golf; false = Bluetooth */
    var audioRadio get() = p.getBoolean("audio_radio", true); set(v) = p.edit().putBoolean("audio_radio", v).apply()
    /** app del telefono da mostrare sulla radio; null = mai scelte */
    var appRadio: Set<String>?
        get() = p.getStringSet("app_radio", null)?.toSet(); set(v) = p.edit().putStringSet("app_radio", v).apply()
    /** L'hotspot l'ha acceso Auto OBD, quindi va anche spento: resta scritto, se l'app cade a metà viaggio. */
    var hotspotNostro get() = p.getBoolean("hotspot_nostro", false); set(v) = p.edit().putBoolean("hotspot_nostro", v).apply()
    var internetAuto get() = p.getBoolean("internet_auto", true); set(v) = p.edit().putBoolean("internet_auto", v).apply()
    var avvisiRadio get() = p.getBoolean("avvisi_radio", true); set(v) = p.edit().putBoolean("avvisi_radio", v).apply()
    var musicaAuto get() = p.getBoolean("musica_auto", true); set(v) = p.edit().putBoolean("musica_auto", v).apply()
    /** pacchetto dell'app da far partire sempre; "" = l'ultima sentita in auto */
    var musicaFissa get() = p.getString("musica_fissa", "")!!; set(v) = p.edit().putString("musica_fissa", v).apply()
    var musicaUltima get() = p.getString("musica_ultima", "")!!; set(v) = p.edit().putString("musica_ultima", v).apply()
    var musicaRitardo get() = p.getInt("musica_ritardo", 3); set(v) = p.edit().putInt("musica_ritardo", v).apply()
    /** volume alla partenza in percento; -1 = com'è */
    var musicaVolume get() = p.getInt("musica_volume", -1); set(v) = p.edit().putInt("musica_volume", v).apply()
    /** ultima suonata di ogni allarme ("id=ms,..."): la pausa vale anche tra un viaggio e l'altro */
    var suonate: Map<String, Long>
        get() = p.getString("suonate", "")!!.split(",").mapNotNull { it.split("=").takeIf { x -> x.size == 2 }?.let { (k, t) -> t.toLongOrNull()?.let { k to it } } }.toMap()
        set(v) = p.edit().putString("suonate", v.entries.joinToString(",") { "${it.key}=${it.value}" }).apply()
}

/** Scrive tutto o niente: prima un file accanto, poi lo scambio. Un crash a metà lascia il file com'era, non troncato. */
fun File.scriviSicuro(testo: String) {
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeText(testo)
    if (!tmp.renameTo(this)) { delete(); tmp.renameTo(this) }
}

/** Registro diagnostico: resta sul telefono (ultime righe, visibili nell'app) e va a casa come measurement "log". */
object Diario {
    private val ora = SimpleDateFormat("dd/MM HH:mm:ss", Locale.ITALY)
    private var ultimo = 0L   // due righe nello stesso millisecondo si sovrascriverebbero in Influx

    @Synchronized fun scrivi(ctx: Context, msg: String) {
        val f = File(ctx.filesDir, "diario.txt")
        try {
            val righe = (if (f.exists()) f.readLines().takeLast(299) else emptyList()) + "${ora.format(Date())}  $msg"
            f.writeText(righe.joinToString("\n"))
        } catch (e: java.io.IOException) { android.util.Log.w("AutoOBD", "diario non scritto: $e") }     // memoria piena: va almeno a casa
        ultimo = maxOf(System.currentTimeMillis(), ultimo + 1)
        Linea.riga("log", mapOf("auto" to Impostazioni(ctx).autoTag), mapOf("msg" to msg), ultimo)
            ?.let { Coda.aggiungi(ctx, it) }
        if (!ViaggioService.attivo) Coda.salva(ctx)     // fuori dai viaggi nessuno salva la coda: se Android chiude l'app, la riga resta
    }

    /** Numeri da guardare a casa: solo nel database, con chi li ha misurati ([da]). */
    @Synchronized fun misure(ctx: Context, da: String, campi: Map<String, Any?>) {
        ultimo = maxOf(System.currentTimeMillis(), ultimo + 1)
        Linea.riga("log", mapOf("auto" to Impostazioni(ctx).autoTag, "da" to da), campi, ultimo)?.let { Coda.aggiungi(ctx, it) }
    }

    fun leggi(ctx: Context, n: Int = 60): String =
        File(ctx.filesDir, "diario.txt").takeIf { it.exists() }?.readLines()?.takeLast(n)?.reversed()?.joinToString("\n") ?: ""
}

/**
 * Coda su disco: le righe si accumulano in memoria e ogni [salva] diventano un file in files/coda.
 * [invia] manda i file più vecchi al ricevitore e li cancella solo dopo la risposta 204.
 */
object Coda {
    private val buffer = StringBuilder()
    private const val LIMITE = 200L * 1024 * 1024

    fun cartella(ctx: Context) = File(ctx.filesDir, "coda").apply { mkdirs() }
    fun scartati(ctx: Context) = File(ctx.filesDir, "scartati").apply { mkdirs() }

    @Synchronized fun aggiungi(ctx: Context, riga: String) {
        buffer.append(riga).append('\n')
        if (buffer.length > 256 * 1024) salva(ctx)
    }

    private var ultimoNome = 0L     // due salvataggi nello stesso millisecondo non devono finire nello stesso file

    /**
     * Scrive il buffer in un nuovo file (prima .tmp poi rinomina: mai file a metà). Con la memoria del telefono piena le righe restano in
     * memoria (al più 4 MB, le più vecchie vanno via) e si riprova al prossimo giro: l'errore non deve fermare il viaggio.
     */
    @Synchronized fun salva(ctx: Context) {
        if (Impostazioni(ctx).url.isEmpty()) buffer.setLength(0)      // nessun server: i viaggi restano comunque nell'archivio del telefono
        if (buffer.isEmpty()) return
        val dir = cartella(ctx)
        ultimoNome = maxOf(System.currentTimeMillis(), ultimoNome + 1)
        val tmp = File(dir, "$ultimoNome.tmp")
        try { tmp.writeText(buffer.toString()) } catch (e: java.io.IOException) {
            tmp.delete()
            if (buffer.length > 4 * 1024 * 1024) buffer.delete(0, buffer.indexOf("\n", buffer.length / 2) + 1)
            android.util.Log.w("AutoOBD", "coda non salvata: $e"); return
        }
        tmp.renameTo(File(dir, tmp.name.replace(".tmp", ".lp")))
        buffer.setLength(0)
        // shortcut: limite grezzo sui file più vecchi, basta per mesi di guida offline
        val file = dir.listFiles { f -> f.name.endsWith(".lp") }!!.sortedBy { it.name }
        var tot = file.sumOf { it.length() }
        for (f in file) { if (tot <= LIMITE) break; tot -= f.length(); f.delete() }
    }

    fun inAttesa(ctx: Context) = cartella(ctx).listFiles { f -> f.name.endsWith(".lp") }!!.size

    /** Invia tutti i file. Ritorna true se la coda è vuota. */
    private val invio = Any()   // un invio alla volta (lock separato: aggiungi() non deve aspettare la rete)

    fun invia(ctx: Context): Boolean = synchronized(invio) {
        salva(ctx)
        recupera(cartella(ctx))
        val imp = Impostazioni(ctx)
        if (imp.url.isEmpty()) return true
        for (f in cartella(ctx).listFiles { x -> x.name.endsWith(".lp") }!!.sortedBy { it.name }) {
            val codice = try { posta(imp.url + "/scrivi", imp.token, f.readBytes()) } catch (e: Exception) { return false }
            when (codice) {
                204 -> f.delete()
                401 -> { Diario.scrivi(ctx, "invio: token rifiutato (401), riprovo più tardi"); return false }
                400, 413, 422 -> {   // non migliorerà riprovando: lo metto da parte, così non blocca la coda
                    f.renameTo(File(scartati(ctx), f.name))
                    Diario.scrivi(ctx, "invio rifiutato ($codice): file ${f.name} messo negli scartati")
                }
                else -> return false
            }
        }
        true
    }

    /**
     * File .tmp rimasti da un crash a metà scrittura (quelli buoni si rinominano subito): si tengono le righe intere e si mandano.
     */
    fun recupera(dir: File, ora: Long = System.currentTimeMillis()) {
        for (f in dir.listFiles { x -> x.name.endsWith(".tmp") && ora - x.lastModified() > 60_000 }.orEmpty()) try {
            val t = f.readText(); val fine = t.lastIndexOf('\n')
            if (fine < 0) { f.delete(); continue }
            f.writeText(t.substring(0, fine + 1)); f.renameTo(File(dir, f.name.replace(".tmp", ".lp")))
        } catch (_: Exception) {}
    }

    fun posta(url: String, token: String, corpo: ByteArray): Int {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 20000
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Content-Encoding", "gzip")
        c.setRequestProperty("Content-Type", "text/plain")
        GZIPOutputStream(c.outputStream).use { it.write(corpo) }
        return c.responseCode.also { c.disconnect() }
    }

    /** Affida al sistema l'invio di quel che resta: riprova da solo quando c'è rete, anche dopo un riavvio. */
    fun programma(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java)
        js.schedule(JobInfo.Builder(1, ComponentName(ctx, InvioJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setBackoffCriteria(60_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .build())
    }
}

class InvioJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            val vuota = try { Coda.invia(this) } catch (e: Exception) { false }
            jobFinished(params, !vuota)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters) = true
}
