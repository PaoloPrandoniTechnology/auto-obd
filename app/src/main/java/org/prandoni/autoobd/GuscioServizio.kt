package org.prandoni.autoobd

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.hardware.input.InputManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import java.io.DataOutputStream
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.function.Supplier
import kotlin.system.exitProcess

/**
 * Gira in un processo a parte coi permessi del terminale (utente "shell"), avviato da Auto OBD stessa ([GuscioMain]) o, come riserva, da Shizuku: crea lo schermo in più dove le app del telefono
 * si vedono sulla radio, ne manda il video, ci riporta i tocchi, cattura l'audio e comanda hotspot e Android Auto. Muore con Auto OBD.
 * Qui ci sono molte chiamate nascoste di Android: un aggiornamento del telefono può cambiarle, e ogni metodo dice perché non va.
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi", "BlockedPrivateApi", "WrongConstant", "MissingPermission")
class GuscioServizio : IGuscio.Stub() {
    /** Android controlla che il nome del pacchetto sia quello dell'utente che chiama: qui è il terminale, non Auto OBD. */
    private class Guscio(b: Context) : ContextWrapper(b) {
        override fun getPackageName() = SHELL
        override fun getOpPackageName() = SHELL
        override fun getApplicationContext(): Context = this
        override fun getAttributionSource() = AttributionSource.Builder(2000).setPackageName(SHELL).build()
    }

    private val ctx: Context by lazy {
        val t = Class.forName("android.app.ActivityThread")
        val attuale = t.getMethod("currentActivityThread").invoke(null) ?: t.getMethod("systemMain").invoke(null)
        Guscio(t.getMethod("getSystemContext").invoke(attuale) as Context)
    }

    override fun destroy() { if (hud) hud(false); schermoVia(); display?.release(); exitProcess(0) }

    /** Nel nostro processo ([GuscioMain]) il contesto va preso subito, sul thread principale. */
    fun prepara() { ctx }

    /** Auto OBD si è chiusa o la radio non serve più: tutto spento, ma il processo resta, perché riavviarlo vuole il Wi-Fi. */
    @Synchronized override fun riposa() { if (hud) hud(false); audioVia(); schermoVia(); display?.release(); display = null; if (inAuto) tieniSveglio(false) }

    // ---------- schermo ----------

    private var display: VirtualDisplay? = null
    private var misura = Triple(0, 0, 0)
    private var video: Video? = null

    private fun numero() = display?.display?.displayId ?: -1

    @Synchronized override fun schermo(larghezza: Int, altezza: Int, dpi: Int): ParcelFileDescriptor {
        video?.ferma(); video = null
        val dormiva = !energia.isInteractive
        // agganciato mentre il telefono si sta svegliando, Maps resta con la cartina grigia (3 volte su 8 su un Samsung)
        if (!energia.isInteractive) { sveglia(); Thread.sleep(700) }
        val d = display ?: DisplayManager::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(ctx)
            .createVirtualDisplay("Golf", larghezza, altezza, dpi, null, SCHERMO)!!.also { display = it; misura = Triple(larghezza, altezza, dpi); tastieraQui(it.display.displayId); orizzontale(it.display.displayId) }
        if (misura != Triple(larghezza, altezza, dpi)) { d.resize(larghezza, altezza, dpi); misura = Triple(larghezza, altezza, dpi) }
        val (leggo, scrivo) = ParcelFileDescriptor.createPipe()
        video = Video(larghezza, altezza, d, scrivo).apply { start() }
        pannello.guarda(dormiva)
        return leggo
    }

    /** Lo schermo si spegne ma resta, con le app dentro com'erano: un navigatore continua a guidare. */
    @Synchronized override fun schermoVia() { video?.ferma(); video = null; if (!inAuto) pannello.smetti() }

    @Volatile private var inAuto = false
    @Synchronized override fun tieniSveglio(su: Boolean) {
        inAuto = su
        if (su) { if (!energia.isInteractive) sveglia(); pannello.guarda(true) } else { if (hud) hud(false); if (video == null) pannello.smetti() }
    }

    @Volatile private var hud = false
    // Samsung fa comparire le notifiche di Maps sopra l'HUD anche con "Non disturbare" (21/12/2026): si spengono le finestrelle in tutto il telefono
    override fun hud(su: Boolean) { hud = su; comando("settings", "put", "global", "heads_up_notifications_enabled", if (su) "0" else "1") }

    @Synchronized override fun schermoNuovo() { schermoVia(); display?.release(); display = null }

    override fun stato(): String {
        val qui = "displayId=${numero()} "; var dentro = false
        val app = comando("am", "stack", "list").lines().filter { if (it.startsWith("RootTask")) dentro = qui in it; dentro && "taskId=" in it }.map { it.trim().take(140) }
        return "telefono ${if (energia.isInteractive) "sveglio" else "addormentato"}, schermo ${numero()} stato ${display?.display?.state}, dentro: ${app.ifEmpty { "niente" }}" +
            (pannello.guasto?.let { "; $PANNELLO_GUASTO: $it" } ?: "")
    }

    private fun tastieraQui(id: Int) = try {      // se no la tastiera si aprirebbe sul telefono
        val wm = Class.forName("android.view.IWindowManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, servizio("window"))
        wm.javaClass.getMethod("setDisplayImePolicy", Int::class.java, Int::class.java).invoke(wm, id, 0)
    } catch (_: Exception) {}

    /** La radio non si gira: un'app che chiede il verticale (video a tutto schermo) resta in orizzontale, con le bande ai lati se serve. */
    private fun orizzontale(id: Int) {
        comando("wm", "user-rotation", "-d", "$id", "lock", "0"); comando("wm", "fixed-to-user-rotation", "-d", "$id", "enabled")
        comando("wm", "set-ignore-orientation-request", "-d", "$id", "true")
    }

    private val pannello = Pannello({ energia.isInteractive }, { !hud && ctx.getSystemService(android.media.AudioManager::class.java).mode == android.media.AudioManager.MODE_NORMAL }, { premi(KeyEvent.KEYCODE_SLEEP) })

    /**
     * Mentre la radio mostra un'app il telefono deve restare sveglio, ma il suo pannello no: si spegne da solo quando nessuno lo tocca da [QUIETE] ms.
     * Il tasto laterale lo riaccende, come una telefonata. Con la radio collegata il telefono non dorme mai ([tieniSveglio]); scollegata, dorme.
     */
    internal class Pannello(private val sveglio: () -> Boolean, private val libero: () -> Boolean, private val dormi: () -> Unit) {
        @Volatile private var giro: Thread? = null
        @Volatile private var mano = 0L
        @Volatile private var spento = false
        private var dita: Process? = null

        /** [buio]: il telefono dormiva, il pannello si rispegne subito. */
        @Synchronized fun guarda(buio: Boolean) {
            if (giro != null) return
            mano = if (buio) -QUIETE else SystemClock.elapsedRealtime()
            // i tocchi veri del telefono e i suoi tasti; quelli della radio non passano di qui
            val p = try { ProcessBuilder("getevent", "-q").redirectErrorStream(true).start() } catch (_: Exception) { null }; dita = p
            if (p != null) Thread({ try { p.inputStream.bufferedReader().use { r -> while (true) { val l = r.readLine() ?: break; if (vale(l, spento)) mano = SystemClock.elapsedRealtime() } } } catch (_: Exception) {} }, "dita").start()
            giro = Thread({ while (giro === Thread.currentThread()) { passo(); try { Thread.sleep(500) } catch (_: InterruptedException) {} } }, "pannello").apply { start() }
        }
        @Synchronized fun smetti() { giro = null; dita?.destroy(); dita = null; if (spento) { dormi(); spento = false } }

        /** Perché il pannello non si spegne (un aggiornamento del telefono può cambiare le chiamate nascoste), null se va. */
        @Volatile var guasto: String? = null; private set
        private var giri = 0

        @Synchronized private fun passo() {
            if (giro == null) return
            if (!sveglio()) { spento = false; return }              // addormentato del tutto: al risveglio Android lo riaccende da solo
            val su = SystemClock.elapsedRealtime() - mano < QUIETE || !libero()
            if (su == spento) luce(su)
            // un risveglio più breve di un giro lo riaccende senza che si veda da qui: resterebbe acceso in tasca
            else if (spento && ++giri % 6 == 0) luce(false)
        }
        private fun luce(su: Boolean) { spento = !su; guasto = try { Luce.metti(su); null } catch (e: Throwable) { android.util.Log.w("AutoOBD", "pannello del telefono", e); "$e".take(200) } }
        companion object {
            const val QUIETE = 15_000L
            /** Una riga di getevent riaccende il pannello? A pannello spento solo un tasto vero (laterale, volume): in tasca la stoffa sfiora lo schermo e lo accenderebbe. */
            fun vale(l: String, spento: Boolean): Boolean {
                val p = l.substringAfter(": ").split(' '); if (p.size < 2) return false
                val tocco = p[0] == "0003" || (p[0] == "0001" && (p[1] == "014a" || p[1] == "0145"))
                return if (spento) p[0] == "0001" && !tocco else tocco || p[0] == "0001"
            }
        }
    }

    /** Accende e spegne i pannelli del telefono senza addormentarlo, come fa scrcpy. */
    private object Luce {
        private val controllo: Class<*> by lazy {
            val f = Class.forName("com.android.internal.os.ClassLoaderFactory").getDeclaredMethod("createClassLoader", String::class.java, String::class.java, String::class.java, ClassLoader::class.java, Int::class.java, Boolean::class.java, String::class.java)
            val l = f.invoke(null, System.getenv("SYSTEMSERVERCLASSPATH"), null, null, ClassLoader.getSystemClassLoader(), 0, true, null) as ClassLoader
            l.loadClass("com.android.server.display.DisplayControl").also { c ->
                Runtime::class.java.getDeclaredMethod("loadLibrary0", Class::class.java, String::class.java).apply { isAccessible = true }.invoke(Runtime.getRuntime(), c, "android_servers") }
        }
        fun metti(su: Boolean) {
            val modo = Class.forName("android.view.SurfaceControl").getMethod("setDisplayPowerMode", IBinder::class.java, Int::class.java)
            for (id in controllo.getMethod("getPhysicalDisplayIds").invoke(null) as LongArray)
                modo.invoke(null, controllo.getMethod("getPhysicalDisplayToken", Long::class.java).invoke(null, id), if (su) 2 else 0)
        }
    }

    private class Video(private val l: Int, private val a: Int, private val d: VirtualDisplay, private val esce: ParcelFileDescriptor) : Thread("video") {
        @Volatile private var fine = false
        fun ferma() { fine = true; interrupt(); join(1500) }

        override fun run() {
            val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC); var s: Surface? = null
            try {
                c.configure(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, l, a).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    // 3 Mbit/s bastano per Maps a 1024×600 e lasciano posto a tocchi e comandi sullo stesso collegamento
                    setInteger(MediaFormat.KEY_BIT_RATE, 3_000_000); setInteger(MediaFormat.KEY_FRAME_RATE, 30); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 5)
                    // niente KEY_PREPEND_HEADER_TO_SYNC_FRAMES: alcuni codificatori lo rifiutano e il video non parte; la radio tiene il formato e lo riusa
                    setFloat("max-fps-to-encoder", 30f); setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000)
                    // senza fotogrammi all'indietro: il decodificatore della radio non deve aspettare
                    setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline); setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel4)
                    setInteger(MediaFormat.KEY_LATENCY, 1); setInteger(MediaFormat.KEY_PRIORITY, 0)
                }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                s = c.createInputSurface(); c.start(); d.surface = s
                val o = DataOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(esce).buffered(64 * 1024)); val i = MediaCodec.BufferInfo()
                o.use {
                    while (!fine) {
                        val n = c.dequeueOutputBuffer(i, 200_000); if (n < 0) continue
                        val b = ByteArray(i.size); c.getOutputBuffer(n)!!.apply { position(i.offset) }.get(b); c.releaseOutputBuffer(n, false)
                        val formato = i.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        o.writeInt(b.size + if (formato) 5 else 1); o.writeByte(if (formato) 1 else 0)
                        if (formato) { o.writeShort(l); o.writeShort(a) }
                        o.write(b); o.flush()
                    }
                }
            } catch (e: Exception) { if (!fine) android.util.Log.w("AutoOBD", "video per la radio fermo: $e") }       // di solito la radio si è scollegata
            finally { if (d.surface === s) d.surface = null; try { c.stop() } catch (_: Exception) {}; c.release(); s?.release(); try { esce.close() } catch (_: Exception) {} }
        }
    }

    override fun apri(attivita: String): String {
        val id = numero(); if (id < 0) return "schermo assente"
        svegliati()
        // già aperta sulla radio: torna davanti com'era, come dalle app recenti; rilanciata, Maps chiederebbe di riprendere la navigazione
        AppAperte.leggi(comando("am", "stack", "list"), id).firstOrNull { it.second == attivita.substringBefore('/') }?.let { (task, _) -> if (davanti(task)) return "" }
        val r = comando("am", "start", "--display", "$id", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", "-f", "0x10200000", "-n", attivita)
        return r.lines().firstOrNull { it.startsWith("Error") } ?: ""
    }

    private fun davanti(task: Int) = try {
        val atm = Class.forName("android.app.IActivityTaskManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, servizio("activity_task"))
        atm.javaClass.methods.first { it.name == "moveTaskToFront" && it.parameterTypes.size == 5 }.invoke(atm, null, "com.android.shell", task, 0, null); true
    } catch (e: Exception) { android.util.Log.w("AutoOBD", "app davanti", e); false }

    /** Tornando indietro dalla prima pagina l'app si chiude e resterebbe il nero. */
    override fun vuoto(): Boolean {
        val qui = "displayId=${numero()} "; var dentro = false
        return comando("am", "stack", "list").lines().none { if (it.startsWith("RootTask")) dentro = qui in it; dentro && "visible=true" in it }
    }

    override fun aperte(): String = AppAperte.leggi(comando("am", "stack", "list"), numero()).joinToString("\n") { (n, p) -> "$n $p" }
    /**
     * Chiusa come dalle app recenti; quello che l'app lascia in sottofondo (navigazione, musica) si ferma con lei.
     * [numero] negativo: l'app va solo tolta dallo schermo della radio, senza fermarla (WhatsApp fermato non riceverebbe più i messaggi).
     */
    override fun chiudi(numero: Int) {
        val p = AppAperte.leggi(comando("am", "stack", "list"), numero()).firstOrNull { it.first == kotlin.math.abs(numero) }?.second ?: return
        comando("am", "stack", "remove", "${kotlin.math.abs(numero)}"); if (numero > 0) comando("am", "force-stop", p)
    }

    // ---------- tocchi ----------

    private val inserisci by lazy {
        val im = ctx.getSystemService(InputManager::class.java); val m = InputManager::class.java.getMethod("injectInputEvent", InputEvent::class.java, Int::class.java)
        val su = InputEvent::class.java.getMethod("setDisplayId", Int::class.java);
        { e: InputEvent -> su.invoke(e, numero()); m.invoke(im, e, 0); Unit }
    }
    private var giu = 0L

    private val energia by lazy { ctx.getSystemService(android.os.PowerManager::class.java) }
    /** Col telefono addormentato Android scarta i tocchi anche sullo schermo della radio: lo si sveglia, resta bloccato e si riaddormenta da solo. */
    private fun sveglia() {
        premi(KeyEvent.KEYCODE_WAKEUP)
        for (i in 1..50) { if (energia.isInteractive) break; Thread.sleep(10) }
        Thread.sleep(80)        // chi smista i tocchi lo sa un attimo dopo
    }
    private fun premi(tasto: Int) {
        val im = ctx.getSystemService(InputManager::class.java); val m = InputManager::class.java.getMethod("injectInputEvent", InputEvent::class.java, Int::class.java); val ora = SystemClock.uptimeMillis()
        for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) m.invoke(im, KeyEvent(ora, ora, a, tasto, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD), 0)
    }

    override fun svegliati() { if (!energia.isInteractive) sveglia() }

    override fun tocco(azione: Int, punti: IntArray) {
        if (video == null || punti.size < 3) return
        if (azione == MotionEvent.ACTION_DOWN && !energia.isInteractive) sveglia()
        val ora = SystemClock.uptimeMillis(); val n = punti.size / 3
        if (azione == MotionEvent.ACTION_DOWN) giu = ora
        val chi = Array(n) { MotionEvent.PointerProperties().apply { id = punti[it * 3]; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val dove = Array(n) { MotionEvent.PointerCoords().apply { x = punti[it * 3 + 1] * misura.first / 10_000f; y = punti[it * 3 + 2] * misura.second / 10_000f; pressure = 1f; size = 1f } }
        val e = MotionEvent.obtain(giu, ora, azione, n, chi, dove, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { inserisci(e) } finally { e.recycle() }
    }

    override fun tasto(codice: Int) {
        if (numero() < 0) return
        val ora = SystemClock.uptimeMillis()
        for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) inserisci(KeyEvent(ora, ora, a, codice, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD))
    }

    // ---------- audio ----------

    @Volatile private var suono: Suona? = null

    /** Tutto quello che il telefono suonerebbe (musica, navigatore, avvisi), che intanto tace: 16 bit, 48 kHz, stereo. Le telefonate restano fuori. */
    @Synchronized override fun audio(): ParcelFileDescriptor {
        audioVia()
        val r = AudioRecord.Builder().apply { AudioRecord.Builder::class.java.getMethod("setContext", Context::class.java).invoke(this, ctx) }.setAudioSource(8 /* REMOTE_SUBMIX */)
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(48_000).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build())
            .setBufferSizeInBytes(PEZZO * 25).build()
        r.startRecording()
        val (leggo, scrivo) = ParcelFileDescriptor.createPipe()
        suono = Suona(r, scrivo).apply { start() }
        return leggo
    }
    @Synchronized override fun audioVia() { suono?.ferma(); suono = null }

    private class Suona(private val r: AudioRecord, private val esce: ParcelFileDescriptor) : Thread("audio") {
        @Volatile private var fine = false
        fun ferma() { fine = true; join(1000) }
        override fun run() {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
            try { ParcelFileDescriptor.AutoCloseOutputStream(esce).use { o ->
                val b = ByteArray(PEZZO)
                while (!fine) { val n = r.read(b, 0, PEZZO); if (n < 0) break; o.write(b, 0, n) }
            } } catch (_: Exception) {} finally { try { r.stop() } catch (_: Exception) {}; r.release() }
        }
    }

    // ---------- hotspot e Android Auto ----------

    override fun hotspot(banda: Int): String = try {
        val w = ctx.getSystemService(WifiManager::class.java); val stato = WifiManager::class.java.getMethod("getWifiApState"); val su = banda > 0
        if ((stato.invoke(w) == 13 /* acceso */) == su) GIA else {
            // finché non è spento del tutto non riparte; e la banda va scelta dopo, perché spegnendolo Samsung rimette la sua
            var n = 0; while (su && stato.invoke(w) != 11 /* spento */ && n++ < 50) Thread.sleep(100)
            if (su) scegli(w, banda)
            condividi(su).ifEmpty { null }?.let { e -> if (banda == 2) { scegli(w, 1); Thread.sleep(1000); condividi(true) } else e } ?: ""        // meglio a 2,4 che niente
        }
    } catch (e: Exception) { "${(e as? java.lang.reflect.InvocationTargetException)?.targetException ?: e}" }

    /**
     * A 2,4 GHz c'è tutto il Bluetooth dell'auto e l'audio salta: meglio 5. Nome e password restano quelli scelti nel telefono.
     * Si chiede al servizio e non a WifiManager, che da qui si presenterebbe come "android" e verrebbe rifiutato.
     */
    private fun scegli(w: WifiManager, banda: Int) = try {
        val c = WifiManager::class.java.getMethod("getSoftApConfiguration").invoke(w)!!
        val b = Class.forName("android.net.wifi.SoftApConfiguration\$Builder").getConstructor(c.javaClass).newInstance(c)
        b.javaClass.getMethod("setBand", Int::class.java).invoke(b, banda)
        val s = Class.forName("android.net.wifi.IWifiManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, servizio("wifi"))!!
        s.javaClass.getMethod("setSoftApConfiguration", c.javaClass, String::class.java).invoke(s, b.javaClass.getMethod("build").invoke(b)!!, SHELL)
    } catch (e: Exception) { android.util.Log.w("AutoOBD", "banda dell'hotspot non cambiata", e) }

    private fun condividi(su: Boolean): String {
        val base = "android.net.TetheringManager"
        val m = Class.forName(base).getDeclaredConstructor(Context::class.java, Supplier::class.java).apply { isAccessible = true }.newInstance(ctx, Supplier { servizio("tethering") })
        val richiesta = Class.forName("$base\$TetheringRequest\$Builder").run { getConstructor(Int::class.java).newInstance(0 /* Wi-Fi */).let { getMethod("build").invoke(it) } }
        val cb = Class.forName("$base\$${if (su) "Start" else "Stop"}TetheringCallback")
        val fatto = CountDownLatch(1); var r = "nessuna risposta dal telefono"
        val p = Proxy.newProxyInstance(GuscioServizio::class.java.classLoader, arrayOf(cb)) { me, f, a ->
            when (f.name) {
                "onTetheringStarted", "onStopTetheringSucceeded" -> { r = ""; fatto.countDown(); null }
                "onTetheringFailed", "onStopTetheringFailed" -> { r = "rifiutato dal telefono (errore ${a?.firstOrNull()})"; fatto.countDown(); null }
                "hashCode" -> System.identityHashCode(me)
                "equals" -> me === a?.firstOrNull()
                "toString" -> "esito"
                else -> null
            }
        }
        m.javaClass.getMethod(if (su) "startTethering" else "stopTethering", richiesta.javaClass, Executor::class.java, cb).invoke(m, richiesta, Executor { it.run() }, p)
        fatto.await(15, TimeUnit.SECONDS); return r
    }

    override fun androidAuto(su: Boolean): String {
        val r = if (su) comando("pm", "enable", AA) else comando("pm", "disable-user", "--user", "0", AA)
        return if ("new state" in r) "" else r.take(200).ifBlank { "nessuna risposta" }
    }

    private fun servizio(nome: String) = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, nome) as IBinder
    private fun comando(vararg c: String) = ProcessBuilder(*c).redirectErrorStream(true).start().run { inputStream.bufferedReader().readText().also { waitFor() } }

    companion object {
        private const val SHELL = "com.android.shell"
        private const val AA = "com.google.android.projection.gearhead"
        /** L'hotspot era già com'è richiesto: non è nostro, non va spento. */
        const val GIA = "già così"
        /** In [stato]: il pannello del telefono non si spegne. */
        const val PANNELLO_GUASTO = "pannello del telefono che non si spegne"
        /** 20 ms di audio. */
        const val PEZZO = 3840
        // pubblico, presentazione, solo contenuto proprio, tocchi, fidato, gruppo proprio, sempre sbloccato, senza cerchietti dei tocchi, fuoco proprio.
        // Non 256 ("chiude le app quando sparisce"): buttando lo schermo Maps si chiudeva a metà navigazione; così passa allo schermo del telefono
        private const val SCHERMO = 1 or 2 or 8 or 64 or 1024 or 2048 or 4096 or 8192 or 16384
    }
}
