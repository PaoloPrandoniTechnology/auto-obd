package org.prandoni.autoobd

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.sqrt

/** GPS a 1 Hz per HUD e vista 3D; [su] riceve posizione, velocità (m/s) e direzione (null se non si sa). */
class Gps(ctx: Context, private val su: (Location, Float, Float?) -> Unit) : LocationListener {
    private val lm = ctx.getSystemService(LocationManager::class.java)
    private var prima: Location? = null

    fun avvia() = try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper()) } catch (_: SecurityException) {}
    fun ferma() = lm.removeUpdates(this)

    override fun onLocationChanged(p: Location) {
        val pr = prima; prima = p
        val dt = pr?.let { (p.time - it.time) / 1000f } ?: 0f
        // posizioni senza velocità né direzione (GPS simulato, alcuni fix): si ricavano dalla posizione precedente
        val ms = if (p.hasSpeed()) p.speed else if (pr != null && dt in 0.5f..5f) pr.distanceTo(p) / dt else 0f
        su(p, ms, if (p.hasBearing() && ms > 3) p.bearing else if (pr != null && ms > 3) (pr.bearingTo(p) + 360) % 360 else null)
    }
}

/** Conti della vista 3D senza Android, provati da Vista3DTest. */
object Vista3DConti {
    /** Km che restano, a decine, dal livello in percento e dal consumo medio (l/100 km); null se manca qualcosa. */
    fun autonomia(carburante: Double?, serbatoio: Double, consumo: Double?): Int? =
        if (carburante == null || consumo == null || consumo <= 0) null else (carburante / 100 * serbatoio / consumo * 100 / 10).toInt() * 10

    /** Rotazione attorno alla verticale (rad/s, positiva a sinistra): vale comunque sia girato il telefono. */
    fun imbardata(giro: FloatArray, su: FloatArray): Float {
        val n = norma(su); if (n < 5) return 0f
        return (giro[0] * su[0] + giro[1] * su[1] + giro[2] * su[2]) / n
    }

    /** Spinta in avanti (m/s²) col telefono in piedi sul cruscotto, schermo verso chi guida; null se è sdraiato. */
    fun avanti(acc: FloatArray, su: FloatArray): Float? {
        val n = norma(su); if (n < 5) return null
        val z = su[2] / n; if (kotlin.math.abs(z) > 0.85f) return null
        val o = floatArrayOf(-z * su[0] / n, -z * su[1] / n, 1 - z * su[2] / n)      // asse dello schermo, senza la parte verticale
        return -(acc[0] * o[0] + acc[1] * o[1] + acc[2] * o[2]) / norma(o)
    }

    private fun norma(v: FloatArray) = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
}

/**
 * Quello che la pagina 3D deve sapere, come chiamate JavaScript passate a [js]: GPS, sensori del telefono, dati dell'auto, limite, svolta, caselli.
 * Lo usano la vista sul telefono e su Android Auto ([Vista3D]) e l'autoradio, che riceve le stesse chiamate dal canale (RadioService).
 * [display] = true lontano dalle mani di chi guida: senza accelerometro (il telefono può stare ovunque).
 */
class Alimentatore(private val app: Context, private val display: Boolean, private val js: (String) -> Unit) {
    private val imp = Impostazioni(app)
    private var ambito: CoroutineScope? = null
    private var pronta = false
    @Volatile private var replay = 0L            // ultimo punto del viaggio rivisto: intanto il GPS vero non tocca il limite
    private var icona: Bitmap? = null; private var iconaTesto: String? = null
    @Volatile private var consumo: Double? = null      // medio degli ultimi 60 giorni, letto in disparte: sono centinaia di file

    private val gps = Gps(app) { p, ms, dir ->
        if (SystemClock.elapsedRealtime() - replay > 3000) Limiti.posizione(p.latitude, p.longitude, dir, ms, p.accuracy, p.time)
        val eta = ((SystemClock.elapsedRealtimeNanos() - p.elapsedRealtimeNanos) / 1e9).coerceIn(0.0, 3.0)
        js("posGps(${p.latitude},${p.longitude},$ms,$dir,${p.accuracy},$eta)")
        if (SystemClock.elapsedRealtime() - replay > 3000) guarda(p.latitude, p.longitude, p.time, ms, false)
    }

    private val sm = app.getSystemService(SensorManager::class.java)
    private val sensori = object : SensorEventListener {
        private val su = FloatArray(3); private val acc = FloatArray(3); private var ultimo = 0L
        override fun onSensorChanged(e: SensorEvent) {
            when (e.sensor.type) {
                Sensor.TYPE_GRAVITY -> e.values.copyInto(su, 0, 0, 3)
                Sensor.TYPE_LINEAR_ACCELERATION -> for (i in 0..2) acc[i] += (e.values[i] - acc[i]) * 0.3f
                Sensor.TYPE_GYROSCOPE -> {
                    if (e.timestamp - ultimo < 50_000_000) return
                    ultimo = e.timestamp
                    js("sensiGps(${Vista3DConti.imbardata(e.values, su)},${if (display) null else Vista3DConti.avanti(acc, su)})")
                }
            }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    // ---------- caselli ----------
    private var miei: Pedaggi.DalVivo? = null; private var delFilm = false
    private var centro: Pair<Double, Double>? = null; private var entrata: Varco? = null

    /** Disegna i caselli dei dintorni e annuncia quello appena passato: nel film sempre da qui, guidando solo se non lo fa già il viaggio. */
    private fun guarda(lat: Double, lon: Double, t: Long, v: Float, film: Boolean) {
        ambito?.launch(CASELLI) { try {
            if (miei == null || film != delFilm) { miei = Pedaggi.DalVivo(app); delFilm = film; centro = null }
            val p = miei!!.punto(Punto(t, lat, lon, v * 3.6))
            if (p != null && (film || !ViaggioService.attivo)) annuncia(p)
            val c = centro
            if (c == null || miei!!.ultimo != entrata || kotlin.math.abs(c.first - lat) + kotlin.math.abs(c.second - lon) > 0.01) {
                centro = lat to lon; entrata = miei!!.ultimo
                val l = Pedaggi.dintorni(app, entrata, lat, lon); principale.post { js("caselli($l)") }
            }
        } catch (e: Exception) { Diario.scrivi(app, "caselli nella vista 3D: $e") } }
    }

    private fun annuncia(p: Passaggio) { val o = JSONObject().put("nome", p.nome).put("euro", p.euro ?: JSONObject.NULL).put("nota", p.nota); principale.post { js("passaggio($o)") } }

    /** Prima che il GPS risponda (garage, casa) l'auto sta all'ultima posizione nota. */
    @SuppressLint("MissingPermission")
    private fun partenza() {
        val lm = app.getSystemService(LocationManager::class.java)
        val p = listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: Exception) { null } }.maxByOrNull { it.time } ?: return
        js("posGps(${p.latitude},${p.longitude},0,null,20,0)")
    }

    /** La pagina è (ri)caricata: riparte da zero. */
    fun paginaPronta() { pronta = true; centro = null; partenza(); ambito?.let(::ascolta) }
    fun paginaPersa() { pronta = false }

    /** Punto del viaggio rivisto, chiesto dalla pagina (arriva su un altro thread). */
    fun rivisto(lat: Double, lon: Double, dir: Double, v: Double) {
        replay = SystemClock.elapsedRealtime()
        guarda(lat, lon, System.currentTimeMillis(), v.toFloat(), true)
        principale.post { Limiti.posizione(lat, lon, dir.toFloat().takeIf { it >= 0 }, v.toFloat(), 5f, System.currentTimeMillis()) }
    }

    fun avvia() {
        if (ambito != null) return
        gps.avvia()
        for (t in listOf(Sensor.TYPE_GRAVITY, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_LINEAR_ACCELERATION))
            sm.getDefaultSensor(t)?.let { sm.registerListener(sensori, it, SensorManager.SENSOR_DELAY_GAME) }
        ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main).also {
            it.launch(Dispatchers.IO) { consumo = try { Archivio.totali(Archivio.elenco(app.filesDir), System.currentTimeMillis() - 60 * 86_400_000L).consumo } catch (_: Exception) { null } }
            if (pronta) ascolta(it)
        }
    }

    fun ferma() { ambito?.cancel(); ambito = null; gps.ferma(); sm.unregisterListener(sensori) }

    private fun ascolta(s: CoroutineScope) {
        s.launch { DalVivo.passaggio.collect { p -> if (p != null && System.currentTimeMillis() - p.ms < 10_000) annuncia(p) } }
        s.launch { combine(DalVivo.stato, Limiti.attuale, Navigatore.svolta) { i, l, n -> Triple(i, l, n) }.collect { (i, l, n) -> js("dati(${dati(i, l, n)})") } }
    }

    private fun dati(i: Istante, limite: Int?, sv: Svolta?): JSONObject {
        if (sv?.icona !== icona) {
            icona = sv?.icona
            iconaTesto = icona?.let { b -> ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() }
                ?.let { "data:image/png;base64," + Base64.encodeToString(it, Base64.NO_WRAP) }
        }
        val o = JSONObject()
        fun metti(k: String, v: Any?) = o.put(k, v ?: JSONObject.NULL)
        metti("v", i.valori["velocita"])
        metti("est", i.valori["temp_esterna"])
        val d = imp.datiAuto
        metti("aut", Vista3DConti.autonomia(i.valori["carburante"] ?: imp.ultimoCarburante, d.serbatoio, consumo))
        metti("lim", limite)
        metti("allarme", i.allarmi.firstNotNullOfOrNull { Sensori.di(it)?.nome })
        metti("svolta", when (sv?.direzione) {
            Direzione.DESTRA, Direzione.LEGG_DESTRA -> 1
            Direzione.SINISTRA, Direzione.LEGG_SINISTRA, Direzione.INVERSIONE -> -1
            else -> 0
        })
        // angolo della svolta (+ a sinistra) per disegnarla sulla strada; la rotonda non dice l'uscita: solo la strada fin lì
        metti("ang", when (sv?.direzione) {
            Direzione.DESTRA -> -1.57; Direzione.SINISTRA -> 1.57; Direzione.LEGG_DESTRA -> -0.6; Direzione.LEGG_SINISTRA -> 0.6; Direzione.INVERSIONE -> 3.14; else -> 0
        })
        metti("usc", sv?.uscita)
        metti("costo", i.valori["costo_viaggio"]?.let { "%.2f €".format(Locale.ITALY, it) })
        metti("metri", sv?.metri); metti("metriT", sv?.metri?.let(Navigatore::distanza)); metti("icona", iconaTesto)
        return o
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private companion object { val CASELLI = Dispatchers.IO.limitedParallelism(1); val principale = android.os.Handler(Looper.getMainLooper()) }
}

/**
 * Vista di guida 3D: la pagina assets/vista3d.html (sorgenti in vista3d/) disegnata da una WebView; qui le si passano
 * GPS, sensori del telefono, dati dell'auto, limite e prossima svolta. La usano lo schermo del telefono e Android Auto.
 * [display] = true sul display dell'auto: senza menu a tocco e senza accelerometro (il telefono può stare ovunque).
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class Vista3D(ctx: Context, private val display: Boolean, private val onEsci: () -> Unit) : WebView(ctx) {
    private val app = ctx.applicationContext
    private var pronta = false
    private val dati = Alimentatore(app, display, ::js)

    init {
        setBackgroundColor(android.graphics.Color.BLACK)
        layoutParams = android.view.ViewGroup.LayoutParams(-1, -1)     // con wrap_content la pagina si crede alta 0, cioè orizzontale
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? =
                if (r.url.host != HOST) null
                else if (r.url.path == "/") WebResourceResponse("text/html", "utf-8", app.assets.open("vista3d.html"))
                else WebResourceResponse("text/plain", "utf-8", 404, "Not found", null, "".byteInputStream())
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = true       // solo la nostra pagina
            override fun onPageFinished(v: WebView, url: String) { pronta = true; dati.paginaPronta() }
            override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean {
                Diario.scrivi(app, "vista 3D: il disegno si è fermato (memoria=${!d.didCrash()})"); pronta = false; dati.paginaPersa(); onEsci(); return true
            }
        }
        addJavascriptInterface(Casa(), "Casa")
        loadUrl("https://$HOST/" + if (display) "?auto" else "")
    }

    /** Chiamate dalla pagina (arrivano su un altro thread). */
    private inner class Casa {
        @JavascriptInterface fun esci() { post { onEsci() } }
        @JavascriptInterface fun posizione(lat: Double, lon: Double, dir: Double, v: Double) = dati.rivisto(lat, lon, dir, v)
        /** Percorso dell'ultimo viaggio con abbastanza punti: "t,lat,lon,vel" per riga. */
        @JavascriptInterface fun ultimoViaggio(): String = Archivio.elenco(app.filesDir).asSequence()
            .map { Archivio.punti(app.filesDir, it.id) }.firstOrNull { it.size >= 20 }.orEmpty().joinToString("\n") { "${it.t},${it.lat},${it.lon},${it.vel}" }
    }

    private fun js(s: String) { if (pronta) evaluateJavascript(s, null) }

    fun avvia() { onResume(); dati.avvia() }

    fun ferma() { dati.ferma(); onPause() }

    fun chiudi() { ferma(); pronta = false; destroy() }

    fun comando(k: String) = js("comando('$k')")
    fun margini(l: Int, t: Int, r: Int, b: Int) = js("margini($l,$t,$r,$b)")

    private companion object { const val HOST = "autoobd.invalid" }     // indirizzo finto: la pagina esce dagli asset, mai dalla rete
}
