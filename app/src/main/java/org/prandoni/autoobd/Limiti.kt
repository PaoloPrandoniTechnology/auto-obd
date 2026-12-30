package org.prandoni.autoobd

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Limite di velocità della strada percorsa, da OpenStreetMap (Overpass). A Overpass non va mai la posizione: si chiedono le strade di
 * zone fisse di circa 1 km ([PASSO]), quella dove si è e quelle dove si sarà tra 30 e 60 s (Overpass può metterci 40 s a rispondere).
 * Le zone scaricate restano in memoria. A ogni posizione GPS si sceglie, sul telefono, la strada più vicina e allineata alla marcia.
 */
object Limiti {
    private const val VICINA = 30.0          // oltre 30 m dalla strada non si abbina niente
    private const val TIENI = 15_000L        // senza abbinamento si tiene l'ultimo limite per 15 s (incroci, GPS che salta)
    private const val PASSO = 0.01           // lato della zona in gradi: circa 1,1 km × 0,8 km
    private const val BORDO = 0.003          // le strade fino a ~300 m fuori dalla zona: servono vicino al bordo e per "centro abitato"
    // il principale è spesso "al completo" (502): si passa a quello di riserva. Niente server fuori dall'Europa occidentale (mail.ru tolto)
    private val SERVER = listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter")

    /** [limite] = quello scritto in OSM (null se manca), [tipo] = highway: serve per il limite di legge quando manca. */
    data class Strada(val limite: Int?, val punti: List<Pair<Double, Double>>, val tipo: String = "")

    private val _attuale = MutableStateFlow<Int?>(null)
    val attuale: StateFlow<Int?> = _attuale
    /** false finché non sono arrivate le strade intorno: l'HUD mostra il cartello vuoto, non "via libera". */
    private val _pronto = MutableStateFlow(false)
    val pronto: StateFlow<Boolean> = _pronto

    /** Zone già scaricate (le ultime 30): passando di nuovo di lì non si richiede niente. */
    private val zone = object : LinkedHashMap<Long, List<Strada>>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Long, List<Strada>>) = size > 30
    }
    private val riprova = HashMap<Long, Long>()            // zona non scaricata → quando riprovare
    @Volatile private var scaricando = false
    private var strade: List<Strada> = emptyList()         // delle zone intorno, senza doppioni
    private var scaricate = 0                              // zone arrivate finora: una nuova fa rifare l'elenco
    private var unite = Long.MIN_VALUE to -1               // zona e [scaricate] con cui l'elenco è stato fatto
    private var ultimoAbbinato = 0L

    private var ultimaOra = 0L

    /** Zona di un punto: indici della griglia di [PASSO] gradi. */
    fun zona(lat: Double, lon: Double): Long = (Math.floor(lat / PASSO).toLong() shl 32) or (Math.floor(lon / PASSO).toLong() and 0xFFFFFFFFL)
    private fun la(z: Long) = (z shr 32).toInt()
    private fun lo(z: Long) = z.toInt()

    /** Il riquadro chiesto a Overpass per una zona (sud, ovest, nord, est): angoli fissi della griglia, mai la posizione vera. */
    fun riquadro(z: Long) = "%.3f,%.3f,%.3f,%.3f".format(java.util.Locale.ROOT,
        la(z) * PASSO - BORDO, lo(z) * PASSO - BORDO, (la(z) + 1) * PASSO + BORDO, (lo(z) + 1) * PASSO + BORDO)

    /** Dal GPS di servizio, HUD e vista 3D (anche insieme, su thread diversi): lo stesso punto si guarda una volta sola. */
    @Synchronized fun posizione(lat: Double, lon: Double, direzione: Float?, velMs: Float, precisione: Float, ora: Long) {
        if (ora == ultimaOra) return
        ultimaOra = ora
        val qui = zona(lat, lon)
        if (!scaricando) {
            val b = Math.toRadians((direzione ?: 0f).toDouble())
            val avanti = if (direzione == null) 0.0 else velMs.toDouble()
            val adesso = System.currentTimeMillis()
            listOf(0.0, 30.0, 60.0).map { s -> zona(lat + avanti * s * cos(b) / 110_540.0, lon + avanti * s * kotlin.math.sin(b) / (111_320.0 * cos(Math.toRadians(lat)))) }
                .distinct().firstOrNull { it !in zone && (riprova[it] ?: 0L) < adesso }?.let(::scarica)
        }
        if (unite.first != qui || unite.second != scaricate) {      // zona nuova o zone scaricate intanto: si rifà l'elenco
            strade = (-1..1).flatMap { dl -> (-1..1).mapNotNull { dm -> zone[((la(qui) + dl).toLong() shl 32) or ((lo(qui) + dm).toLong() and 0xFFFFFFFFL)] } }.flatten().distinct()
            unite = qui to scaricate
            _pronto.value = qui in zone
        }
        if (precisione > 25) return
        val s = abbina(strade, lat, lon, direzione)
        if (s != null) { _attuale.value = limiteDi(s, strade, lat, lon); ultimoAbbinato = ora }
        else if (ora - ultimoAbbinato > TIENI) _attuale.value = null
    }

    @Synchronized fun azzera() { _attuale.value = null; _pronto.value = false; strade = emptyList(); unite = Long.MIN_VALUE to -1 }

    private val URBANE = setOf("residential", "living_street")

    /**
     * Limite della strada: quello di OSM, se no quello generale di legge (Codice della strada art. 142): 50 nei centri
     * abitati, 90 fuori, 110 sulle superstrade, 130 in autostrada. "Centro abitato" = almeno 3 vie residenziali entro 250 m.
     */
    fun limiteDi(s: Strada, l: List<Strada>, lat: Double, lon: Double): Int = s.limite ?: when {
        s.tipo.startsWith("motorway") -> 130
        s.tipo in URBANE -> 50
        s.tipo.startsWith("trunk") -> 110
        l.count { it.tipo in URBANE && it.punti.any { p -> metri(lat, lon, p.first, p.second) < 250 } } >= 3 -> 50
        else -> 90
    }

    private fun scarica(z: Long) {
        scaricando = true
        Thread {
            // niente "service" (parcheggi, passi carrai): sono tanti, senza cartello, e si abbinerebbero al posto della strada vera
            val q = "[out:json][timeout:60];way(${riquadro(z)})[highway~\"^(motorway|trunk|primary|secondary|tertiary|" +
                "unclassified|residential|living_street|road|(motorway|trunk|primary|secondary|tertiary)_link)$\"];out tags geom;"
            val l = SERVER.firstNotNullOfOrNull { url ->
                try {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.connectTimeout = 10_000; c.readTimeout = 70_000; c.requestMethod = "POST"; c.doOutput = true
                    c.setRequestProperty("User-Agent", "AutoOBD/2.5")
                    c.outputStream.use { it.write(("data=" + URLEncoder.encode(q, "UTF-8")).toByteArray()) }
                    val t = c.inputStream.bufferedReader().use { it.readText() }; c.disconnect()
                    leggi(t)       // una pagina d'errore non è JSON: si passa al server dopo
                } catch (e: Exception) { null }
            }
            synchronized(this) { if (l != null) { zone[z] = l; riprova.remove(z); scaricate++ } else riprova[z] = System.currentTimeMillis() + 30_000; scaricando = false }
        }.start()
    }

    fun leggi(json: String): List<Strada> {
        val o = JSONObject(json); val el = o.getJSONArray("elements")
        // server sovraccarico: risponde 200 con un elenco vuoto e l'errore in "remark"; non vuol dire "nessuna strada"
        if (el.length() == 0 && o.has("remark")) throw java.io.IOException(o.optString("remark"))
        return (0 until el.length()).mapNotNull { i ->
            val w = el.getJSONObject(i)
            val g = w.optJSONArray("geometry") ?: return@mapNotNull null
            val t = w.optJSONObject("tags") ?: JSONObject()
            // il numero se c'è, se no la categoria che a volte i mappatori scrivono a parte (maxspeed:type=IT:urban…)
            val lim = sequenceOf("maxspeed", "maxspeed:type", "source:maxspeed", "zone:maxspeed").firstNotNullOfOrNull { limite(t.optString(it, "")) }
            Strada(lim, (0 until g.length()).map { g.getJSONObject(it).let { p -> p.getDouble("lat") to p.getDouble("lon") } },
                t.optString("highway"))
        }
    }

    /** "50", "50 mph", "IT:urban"… → km/h; "none", "signals", vuoto → null (cartello non mostrato). */
    fun limite(t: String): Int? {
        val s = t.trim().lowercase()
        s.toIntOrNull()?.let { return it }
        Regex("^(\\d+) ?mph$").find(s)?.let { return Math.round(it.groupValues[1].toInt() * 1.609).toInt() }
        return when (s.substringAfter(':')) {
            "urban" -> 50; "rural" -> 90; "trunk" -> 110; "motorway" -> 130; "living_street" -> 30; else -> null
        }
    }

    /** Strada più vicina entro [VICINA] m; in marcia scarta i tratti storti di oltre 45° rispetto alla direzione (in entrambi i versi). */
    fun abbina(l: List<Strada>, lat: Double, lon: Double, direzione: Float?): Strada? {
        var meglio: Strada? = null; var dMin = VICINA
        val kx = 111_320.0 * cos(Math.toRadians(lat)); val ky = 110_540.0
        for (s in l) for (i in 0 until s.punti.size - 1) {
            val (ax, ay) = (s.punti[i].second - lon) * kx to (s.punti[i].first - lat) * ky
            val (bx, by) = (s.punti[i + 1].second - lon) * kx to (s.punti[i + 1].first - lat) * ky
            val dx = bx - ax; val dy = by - ay; val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val d = hypot(ax + t * dx, ay + t * dy)
            if (d >= dMin) continue
            if (direzione != null) {
                val rotta = Math.toDegrees(atan2(dx, dy))            // 0 = nord, come Location.bearing
                val diff = abs(((direzione - rotta) % 180 + 270) % 180 - 90)   // 0..90, senza badare al verso
                if (diff > 45) continue
            }
            dMin = d; meglio = s
        }
        return meglio
    }

    private fun metri(a1: Double, o1: Double, a2: Double, o2: Double) =
        hypot((o2 - o1) * 111_320.0 * cos(Math.toRadians(a1)), (a2 - a1) * 110_540.0)
}
