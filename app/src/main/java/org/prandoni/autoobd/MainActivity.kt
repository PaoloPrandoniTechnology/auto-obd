package org.prandoni.autoobd

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import org.prandoni.autoobd.ui.C
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.location.LocationManager
import java.io.ByteArrayOutputStream
import java.io.File
import org.prandoni.autoobd.ui.App
import org.prandoni.autoobd.ui.Tema
import java.util.Locale

/** Schermata dell'app (Compose): plancia e impostazioni. Qui restano solo le azioni che hanno bisogno dell'Activity. */
@SuppressLint("MissingPermission")
class MainActivity : ComponentActivity() {
    private lateinit var imp: Impostazioni
    private val h = Handler(Looper.getMainLooper())
    private var voce: TextToSpeech? = null
    private var voceOk = false

    private val PERMESSI = arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS)

    private var dopoFoto: ((ByteArray?) -> Unit)? = null
    private val fotoFile by lazy { File(cacheDir, "foto/distributore.jpg").apply { parentFile!!.mkdirs() } }
    /** Foto scattata mentre Android aveva chiuso l'app: la raccoglie la scheda Viaggi quando si riapre. */
    val fotoOrfana = mutableStateOf<ByteArray?>(null)
    private val scatta = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = dopoFoto; dopoFoto = null
        Thread { val b = if (ok) try { riduci(fotoFile) } catch (e: Exception) { null } else null
            runOnUiThread {
                if (ok && b == null) avviso("Foto non leggibile: rifalla o scrivi i numeri a mano")
                if (f != null) f(b) else if (b != null) fotoOrfana.value = b
            } }.start()
    }

    /** Foto del display del distributore con la fotocamera di sistema; [fatto] riceve il JPEG ridotto o null se annullata. */
    fun fotografa(fatto: (ByteArray?) -> Unit) {
        dopoFoto = fatto
        scatta.launch(FileProvider.getUriForFile(this, "$packageName.foto", fotoFile))
    }

    /** Lato lungo ~1600 px, JPEG 80%, girata dritta (il JPEG nuovo perde l'orientamento della fotocamera): basta per leggere
     *  le cifre e sta molto sotto i 5 MB del ricevitore. */
    private fun riduci(f: File): ByteArray {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
        var campione = 1; while (maxOf(o.outWidth, o.outHeight) / (campione * 2) >= 1600) campione *= 2
        val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = campione })
        val k = 1600.0 / maxOf(b.width, b.height)
        val giro = when (ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f }
        val r = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { if (k < 1) postScale(k.toFloat(), k.toFloat()); postRotate(giro) }, true)
        return ByteArrayOutputStream().also { r.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    }

    /** Ultima posizione nota del telefono (per il rifornimento), senza accendere il GPS. */
    fun ultimaPosizione() = if (!ha(Manifest.permission.ACCESS_FINE_LOCATION)) null else getSystemService(LocationManager::class.java).let { lm ->
        listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: Exception) { null } }.maxByOrNull { it.time }
    }

    /** Già in auto ma col collegamento alla radio fermo (app aggiornata o chiusa da Android a metà viaggio): riparte aprendo l'app. */
    override fun onStart() {
        super.onStart()
        if (imp.radioAttiva && RadioService.inAuto(this, imp)) try { RadioService.avvia(this, "app aperta in auto") } catch (e: Exception) { Diario.scrivi(this, "autoradio: $e") }
        ViaggioService.seInAuto(this, "app aperta in auto")      // anche il viaggio, se il segnale del Bluetooth si era perso
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        imp = Impostazioni(this); tema = imp.tema
        ViaggioService.canali(this)
        Orologio.decidiPresto(this)
        // arrivato con la 2.56: fa parte di "Dispositivi vicini", già concesso, e Android lo dà senza domande, ma solo se l'app lo chiede
        if (ha(Manifest.permission.BLUETOOTH_SCAN) && !ha(Manifest.permission.BLUETOOTH_ADVERTISE)) requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_ADVERTISE), 3)
        Quieto.imposta(this, false)     // se l'app era stata chiusa di colpo con l'HUD aperto
        setContent {
            val chiaro = when (tema) { 2 -> true; 1 -> false; else -> !isSystemInDarkTheme() }
            // i colori si leggono da C.chiaro: va cambiato prima di disegnare, non durante
            if (C.chiaro != chiaro) SideEffect { C.chiaro = chiaro }
            LaunchedEffect(chiaro) {
                val f = C.fondo.toArgb()
                if (chiaro) enableEdgeToEdge(SystemBarStyle.light(f, Color.BLACK), SystemBarStyle.light(f, Color.BLACK))
                else enableEdgeToEdge(SystemBarStyle.dark(Color.BLACK), SystemBarStyle.dark(Color.BLACK))
            }
            Tema { App(this); org.prandoni.autoobd.ui.ConfermaRadio() }
        }
    }

    override fun onDestroy() { voce?.shutdown(); super.onDestroy() }

    fun avviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private var tema by mutableIntStateOf(1)
    fun cambiaTema(t: Int) { imp.tema = t; tema = t }
    fun ha(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    fun permessiOk() = PERMESSI.all { ha(it) }
    fun chiediPermessi() = requestPermissions(PERMESSI, 1)
    fun chiediPosizioneSempre() = requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 2)
    fun versione(): String = packageManager.getPackageInfo(packageName, 0).versionName ?: ""

    fun avviaViaggio() = ViaggioService.avvia(this, "tasto nell'app")
    fun fermaViaggio() { startService(Intent(this, ViaggioService::class.java).setAction(ViaggioService.FERMA)) }
    fun inviaCoda() = Thread {
        val ok = try { Coda.invia(this) } catch (e: Exception) { false }
        runOnUiThread { avviso(if (ok) "Coda inviata" else "Invio non riuscito, riprovo più tardi") }
    }.start()

    fun provaAllarme() {
        Suono.bip()
        if (!imp.voce) return
        val frase = Frasi.di(Allarmi.partenza().first { it.id == "liquido" }, 108.0)
        conVoce { t -> Voce.imposta(this, t); t.speak(frase, TextToSpeech.QUEUE_FLUSH, null, "prova") }
    }

    /** La sintesi vocale dell'app (per la prova e per il menu delle voci), creata alla prima richiesta. */
    fun conVoce(fai: (TextToSpeech) -> Unit) {
        voce?.let { if (voceOk) fai(it); return }
        voce = Voce.crea(this) { t -> runOnUiThread { voceOk = t != null; if (t != null) fai(t) else avviso("Voce italiana non disponibile sul telefono") } }
    }

    private fun abbinati(): List<BluetoothDevice> =
        if (!ha(Manifest.permission.BLUETOOTH_CONNECT)) emptyList()
        else getSystemService(BluetoothManager::class.java).adapter.bondedDevices.sortedBy { it.name ?: "" }

    fun scegliAutoradio() {
        val l = abbinati()
        if (l.isEmpty()) return avviso("Prima concedi i permessi e abbina l'auto nel Bluetooth")
        AlertDialog.Builder(this).setTitle("Bluetooth dell'auto").setItems(l.map { it.name ?: it.address }.toTypedArray()) { _, i ->
            imp.autoradio = l[i].address; imp.autoradioNome = l[i].name ?: l[i].address
        }.show()
    }

    /** L'autoradio può scaricare la rubrica? true/false, null se non si sa. Il metodo c'è ma non è nell'SDK pubblico. */
    fun rubricaCondivisa(): Boolean? = try {
        val d = abbinati().first { it.address == imp.autoradio }
        when (BluetoothDevice::class.java.getMethod("getPhonebookAccessPermission").invoke(d)) { 1 -> true; 2 -> false; else -> null }
    } catch (_: Exception) { null }

    /** Pagina dell'autoradio nelle impostazioni del telefono: spegnere l'interruttore è permesso solo al sistema. */
    fun apriRubrica() {
        val dove = Bundle().apply { putString("device_address", imp.autoradio) }
        try {
            startActivity(Intent("com.samsung.settings.DEVICE_PROFILES_SETTINGS").putExtras(dove).putExtra(":settings:show_fragment_args", dove))
            avviso("Spegni \"Accesso alla Rubrica\" e torna indietro")
        } catch (_: Exception) {                                  // telefono non Samsung, o pagina cambiata con un aggiornamento
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            avviso("Tocca l'ingranaggio di ${imp.autoradioNome} e spegni la rubrica")
        }
    }

    fun scegliDongle() {
        val l = abbinati()
        val nomi = l.map { (it.name ?: it.address) + "  (abbinato)" } + "Cerca dongle BLE (non abbinato)…"
        AlertDialog.Builder(this).setTitle("Dongle OBD").setItems(nomi.toTypedArray()) { _, i ->
            if (i < l.size) { imp.dongle = l[i].address; imp.dongleNome = l[i].name ?: l[i].address; imp.dongleBle = l[i].type == BluetoothDevice.DEVICE_TYPE_LE }
            else cercaBle()
        }.show()
    }

    /** Ricerca BLE di 8 secondi (il dongle deve essere acceso). */
    private fun cercaBle() {
        if (!ha(Manifest.permission.BLUETOOTH_SCAN)) return avviso("Prima concedi i permessi")
        val trovati = LinkedHashMap<String, BluetoothDevice>()
        val sc = getSystemService(BluetoothManager::class.java).adapter.bluetoothLeScanner ?: return avviso("Bluetooth spento")
        val cb = object : ScanCallback() {
            override fun onScanResult(t: Int, r: ScanResult) { trovati[r.device.address] = r.device }
        }
        avviso("Cerco per 8 secondi: tieni acceso il dongle…")
        sc.startScan(cb)
        h.postDelayed({
            try { sc.stopScan(cb) } catch (_: Exception) {}        // Bluetooth spento durante la ricerca
            if (isFinishing || isDestroyed) return@postDelayed
            val l = trovati.values.sortedBy { if (it.name == null) 1 else 0 }
            if (l.isEmpty()) return@postDelayed avviso("Nessun dispositivo BLE trovato")
            AlertDialog.Builder(this).setTitle("Dispositivi BLE").setItems(l.map { "${it.name ?: "(senza nome)"}  ${it.address}" }.toTypedArray()) { _, i ->
                imp.dongle = l[i].address; imp.dongleNome = l[i].name ?: l[i].address; imp.dongleBle = true
            }.show()
        }, 8000)
    }

    fun prova() {
        Thread {
            val r = try {
                val riga = Linea.riga("log", mapOf("auto" to imp.autoTag), mapOf("msg" to "prova connessione dall'app"), System.currentTimeMillis())!!
                when (val c = Coda.posta(imp.url + "/scrivi", imp.token, riga.toByteArray())) {
                    204 -> "Connessione a casa OK"
                    401 -> "Token sbagliato (401)"
                    else -> "Risposta inattesa: $c"
                }
            } catch (e: Exception) { "Casa non raggiungibile: ${e.message}" }
            runOnUiThread { avviso(r) }
        }.start()
    }
}
