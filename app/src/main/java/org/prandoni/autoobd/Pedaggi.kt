package org.prandoni.autoobd

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

/** Un passaggio della Golf preso da una fattura UnipolMove. [ms] è l'uscita (o l'unico casello). */
data class Addebito(val ms: Long, val entrata: String, val uscita: String, val servizio: String, val euro: Double) {
    val tratta get() = when {
        entrata.startsWith("DIREZIONE") || entrata.startsWith("PROVENIENZA") -> Pedaggi.bello(uscita)
        else -> "${Pedaggi.bello(entrata)} → ${Pedaggi.bello(uscita)}"
    }
}

/** Una fattura letta dal server di casa (POST /fattura, GET /pedaggi). Dell'altra auto c'è solo il totale. */
data class Fattura(val numero: String, val data: String, val dal: String, val al: String, val golf: List<Addebito>,
                   val altraAuto: Double, val canone: Double) {
    val totaleGolf get() = golf.sumOf { it.euro }
    fun copre(ms: Long) = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(ms)) in dal..al
}

/** Un casello della mappa. [fattura] è il nome usato nelle fatture. */
data class Varco(val nome: String, val fattura: String, val lat: Double, val lon: Double)
data class Attraversato(val ms: Long, val varco: Varco)
/** Casello appena passato, da mostrare; [euro] null se non si sa o si paga all'uscita ([nota] dice quale dei due). */
data class Passaggio(val nome: String, val euro: Double?, val nota: String, val ms: Long)

/** Un pedaggio riconosciuto dal GPS; [euro] è l'ultimo prezzo pagato per quella tratta, null se mai fatta. [caselli]: uno, o entrata e uscita. */
data class Stima(val ms: Long, val tratta: String, val euro: Double?, val caselli: List<Attraversato>)

/**
 * Pedaggi autostradali: il GPS riconosce i caselli (stima), la fattura UnipolMove conferma il costo. Il PDF lo legge il
 * server di casa; qui restano solo i passaggi già letti, in files/pedaggi.json.
 */
object Pedaggi {
    /** Distanza massima dal casello: provata sui viaggi veri, a 90 m prende anche chi passa sulla strada accanto. */
    const val RAGGIO = 60.0

    /** Cresce quando arriva una fattura: la scheda Viaggi si ridisegna. */
    var versione by mutableStateOf(0)
        private set

    // ---------- nomi ----------
    private val DI_TROPPO = setOf("INTER", "INTERC", "BARRIERA", "BARRIE", "DI")

    /** "Inter. A8/A36" e "Interc. A8/A36", "BARRIERA"/"BARRIE", accenti e punteggiatura non contano. */
    fun chiave(s: String): String = Normalizer.normalize(s.uppercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        .split(Regex("[^A-Z0-9]+")).filter { it.isNotEmpty() && it !in DI_TROPPO }.joinToString(" ")

    private fun coppia(a: String, b: String) = listOf(chiave(a), chiave(b)).sorted().joinToString("|")

    /** Chiave della tariffa: il casello da solo (barriera aperta), la coppia entrata/uscita, o il tratto di Pedemontana. */
    fun chiave(a: Addebito): String = when {
        a.entrata.startsWith("DIREZIONE") -> chiave(a.uscita)
        a.entrata.startsWith("PROVENIENZA") -> a.uscita.split(" - ").let { if (it.size == 2) coppia(it[0], it[1]) else chiave(a.uscita) }
        else -> coppia(a.entrata, a.uscita)
    }

    private fun chiave(v: Varco) = v.fattura.split("|").let { if (it.size == 2) coppia(it[0], it[1]) else chiave(v.fattura) }

    /** "NAPOLI NORD BARRIERA" → "Napoli Nord"; i nomi già scritti bene restano. */
    fun bello(s: String): String = if (s != s.uppercase(Locale.ROOT)) s.replace("Interc. ", "").replace("Inter. ", "") else
        s.lowercase(Locale.ITALY).split(" ").filter { it != "barriera" && it != "barrie" }.joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }

    // ---------- caselli attraversati ----------
    fun leggiVarchi(righe: Sequence<String>): List<Varco> = righe.mapNotNull { r ->
        r.split(";").takeIf { it.size == 4 }?.let { Varco(it[0], it[1].ifEmpty { it[0] }, it[2].toDouble(), it[3].toDouble()) }
    }.toList()

    /** Caselli sul percorso, in ordine. Tra due punti si guarda il segmento: ai portali si passa a 130 km/h, un punto ogni 180 m. */
    fun attraversati(p: List<Punto>, varchi: List<Varco>): List<Attraversato> {
        if (p.size < 2) return emptyList()
        val m = 0.002
        val la0 = p.minOf { it.lat } - m; val la1 = p.maxOf { it.lat } + m
        val lo0 = p.minOf { it.lon } - m; val lo1 = p.maxOf { it.lon } + m
        val vicini = varchi.filter { it.lat in la0..la1 && it.lon in lo0..lo1 }
        val fuori = ArrayList<Attraversato>(); val visto = HashMap<String, Long>()
        for (i in 1 until p.size) {
            val a = p[i - 1]; val b = p[i]
            if (b.t - a.t > 30_000) continue          // GPS perso: la linea retta può passare dove non si è passati
            val (v, d) = vicini.map { it to distanza(it, a, b) }.minByOrNull { it.second } ?: return emptyList()
            if (d > RAGGIO) continue
            val k = chiave(v)
            if (visto[k]?.let { b.t - it <= 120_000 } != true) fuori += Attraversato(b.t, v)     // corsie e punti vicini dello stesso casello
            visto[k] = b.t
        }
        return fuori
    }

    private fun distanza(v: Varco, a: Punto, b: Punto): Double {
        val ky = 111_320.0; val kx = ky * cos(Math.toRadians(v.lat))
        val ax = (a.lon - v.lon) * kx; val ay = (a.lat - v.lat) * ky
        val dx = (b.lon - v.lon) * kx - ax; val dy = (b.lat - v.lat) * ky - ay
        val l2 = dx * dx + dy * dy
        val t = if (l2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / l2).coerceIn(0.0, 1.0)
        return hypot(ax + t * dx, ay + t * dy)
    }

    /** Ultimo prezzo pagato per ogni tratta. */
    fun tariffe(f: List<Fattura>): Map<String, Double> =
        f.flatMap { it.golf }.filter { it.servizio == "PED" }.sortedBy { it.ms }.associate { chiave(it) to it.euro }

    /** Entrata e uscita consecutive con un prezzo di coppia = un pedaggio; se no ogni casello fa per sé. */
    fun stima(a: List<Attraversato>, tariffe: Map<String, Double>): List<Stima> {
        val fuori = ArrayList<Stima>(); var i = 0
        while (i < a.size) {
            val v = a[i].varco; val dopo = a.getOrNull(i + 1)
            val insieme = dopo?.let { tariffe[coppia(v.fattura, it.varco.fattura)] }
            if (dopo != null && insieme != null) { fuori += Stima(dopo.ms, "${v.nome} → ${dopo.varco.nome}", insieme, listOf(a[i], dopo)); i += 2 }
            else { fuori += Stima(a[i].ms, v.nome, tariffe[chiave(v)], listOf(a[i])); i++ }
        }
        return fuori
    }

    // ---------- fatture ----------
    fun leggiFatture(t: String): List<Fattura> = JSONObject(t).getJSONArray("fatture").let { l ->
        (0 until l.length()).map { i ->
            val o = l.getJSONObject(i); val g = o.getJSONArray("golf")
            val nostri = (0 until g.length()).map { g.getJSONObject(it) }.map {
                    Addebito(it.getLong("ms"), it.getString("entrata"), it.getString("uscita"), it.getString("servizio"), it.getDouble("euro")) }
            // l'altra auto sulla stessa fattura: quello che resta del totale
            val altra = Math.round((o.getDouble("totale") - nostri.sumOf { it.euro } - o.getDouble("altro")) * 100) / 100.0
            Fattura(o.getString("numero"), o.getString("data"), o.getString("dal"), o.getString("al"), nostri, altra, o.getDouble("altro"))
        }
    }.sortedBy { it.al }

    fun leggiPrezzi(t: String): List<Pair<Long, Double>> = JSONObject(t).optJSONArray("prezzi")?.let { l ->
        (0 until l.length()).map { l.getJSONArray(it) }.map { it.getLong(0) to it.getDouble(1) } } ?: emptyList()

    /** Un distributore dove si è fatto benzina (lo trova il server): kmL = km/l dei viaggi fatti con la sua benzina;
     *  oggi = prezzo della benzina self e servito di oggi lì, dal Ministero, e giorno in cui il distributore l'ha comunicato. */
    class Distributore(val id: String, val nome: String, val indirizzo: String, val comune: String, val rifornimenti: Int, val prezzo: Double?,
                       val km: Double, val kmL: Double?, val scarto: Double?, val pieni: Int, val kmLPieno: Double?,
                       val lat: Double? = null, val lon: Double? = null, val gestore: String = "", val tipo: String = "",
                       val oggiSelf: Double? = null, val oggiServito: Double? = null, val oggiGiorno: String? = null)
    /** perRifornimento: istante del rifornimento (ms) → il suo distributore (uno di [elenco]); dopo: ms → km fatti con quella benzina
     *  e i loro km/l; zona: benzina self di oggi vicino a casa e in Italia, del listino del giorno [zonaGiorno]. */
    class Distributori(val media: Double?, val ignoti: Int, val perRifornimento: Map<Long, Distributore>, val elenco: List<Distributore>,
                       val dopo: Map<Long, Pair<Double, Double?>> = emptyMap(), val zona: Double? = null, val italia: Double? = null,
                       val zonaGiorno: String? = null)

    fun leggiDistributori(t: String): Distributori? = JSONObject(t).optJSONObject("distributori")?.takeIf { it.has("elenco") }?.let { d ->
        fun JSONObject.num(k: String) = if (isNull(k)) null else optDouble(k).takeUnless { it.isNaN() }
        fun JSONArray.num(i: Int) = if (isNull(i)) null else optDouble(i).takeUnless { it.isNaN() }
        val l = d.getJSONArray("elenco").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        val elenco = l.map { val o = it.optJSONArray("oggi")
            Distributore(it.getString("id"), it.getString("nome"), it.getString("indirizzo"), it.getString("comune"), it.getInt("rifornimenti"), it.num("prezzo"),
                it.optDouble("km", 0.0), it.num("km_l"), it.num("scarto"), it.optInt("pieni"), it.num("km_l_pieno"),
                it.num("lat"), it.num("lon"), it.optString("gestore"), it.optString("tipo"), o?.num(0), o?.num(1), o?.optString(2)?.ifBlank { null }) }
        val perId = elenco.associateBy { it.id }
        val r = d.optJSONObject("rifornimenti") ?: JSONObject()
        val v = d.optJSONObject("viaggi") ?: JSONObject()
        val z = d.optJSONObject("zona")
        Distributori(d.num("media"), d.optInt("ignoti"), r.keys().asSequence().mapNotNull { k -> perId[r.getString(k)]?.let { k.toLong() to it } }.toMap(), elenco,
            v.keys().asSequence().associate { k -> v.getJSONArray(k).let { k.toLong() to (it.getDouble(0) to it.num(1)) } },
            z?.num("media"), z?.num("italia"), z?.optString("data")?.ifBlank { null })
    }

    private const val TOLLERANZA = 300_000L

    /** Addebiti ufficiali per viaggio: ognuno va a un viaggio solo, quello all'ora più vicina (entro 5 minuti). */
    fun perViaggio(viaggi: List<ViaggioSalvato>, f: List<Fattura>): Map<String, List<Addebito>> = f.flatMap { it.golf }.sortedBy { it.ms }.mapNotNull { a ->
        fun lontano(v: ViaggioSalvato) = maxOf(v.inizio - a.ms, a.ms - v.fine, 0L)
        viaggi.minByOrNull { lontano(it) }?.takeIf { lontano(it) <= TOLLERANZA }?.let { it.id to a }
    }.groupBy({ it.first }, { it.second })

    /** Caselli del viaggio da segnare sulla mappa, confrontati con gli addebiti veri (se la fattura c'è già). */
    fun segnali(stime: List<Stima>, addebiti: List<Addebito>, fatturato: Boolean): List<Segnale> {
        val pagati = addebiti.mapNotNull { a -> stime.minByOrNull { abs(it.ms - a.ms) }?.takeIf { abs(it.ms - a.ms) <= TOLLERANZA }?.let { it to a.euro } }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
        return stime.flatMap { s ->
            val esito = when { s in pagati -> Esito.CONFERMATO; fatturato || addebiti.isNotEmpty() -> Esito.NON_IN_FATTURA; else -> Esito.DA_CONFERMARE }
            s.caselli.map { c -> (c !== s.caselli.last()).let { entrata -> Segnale(c.ms, c.varco, entrata, if (entrata) null else pagati[s] ?: s.euro, esito) } }
        }
    }

    private fun file(ctx: Context) = File(ctx.filesDir, "pedaggi.json")
    fun fatture(ctx: Context): List<Fattura> = try { leggiFatture(file(ctx).readText()) } catch (e: Exception) { emptyList() }
    fun prezzi(ctx: Context): List<Pair<Long, Double>> = try { leggiPrezzi(file(ctx).readText()) } catch (e: Exception) { emptyList() }
    fun distributori(ctx: Context): Distributori? = try { leggiDistributori(file(ctx).readText()) } catch (e: Exception) { null }

    /** Si riscarica una volta al giorno; subito se mancano i prezzi o i distributori (primo giro dopo la 2.16 o la 2.44); ogni 2 minuti
     *  se l'ultimo rifornimento, delle ultime 3 ore, non ha ancora il suo distributore (il server lo collega pochi secondi dopo che gli
     *  arriva). Più vecchio di così, il distributore non riconosciuto resta tale: si riprova col giro di ogni giorno. */
    fun daScaricare(testo: String?, eta: Long, ultimo: Long?, ora: Long): Boolean = try {
        val o = JSONObject(testo ?: "")
        eta >= 86_400_000L || leggiPrezzi(o.toString()).isEmpty() || o.optJSONObject("distributori")?.has("viaggi") != true ||   // senza "viaggi": dati di prima della 2.48
            ultimo != null && ultimo > ora - 3 * 3_600_000L && eta > 120_000L &&
            leggiDistributori(o.toString())?.perRifornimento?.containsKey(ultimo) != true
    } catch (e: Exception) { true }

    private fun salva(ctx: Context, testo: String): List<Fattura> {
        val l = leggiFatture(testo)          // se non si legge, il file di prima resta
        val tmp = File(ctx.filesDir, "pedaggi.tmp"); tmp.writeText(testo); tmp.renameTo(file(ctx))
        return l
    }

    @Volatile private var varchi: List<Varco>? = null
    private fun varchi(ctx: Context) = varchi ?: ctx.assets.open("caselli.csv").bufferedReader().useLines { leggiVarchi(it) }.also { varchi = it }

    /** Caselli entro [raggio] m da disegnare nella vista 3D: {n: nome, e: prezzo noto o null, portale, p: [[lat, lon]…] corsie}. */
    fun dintorni(varchi: List<Varco>, tariffe: Map<String, Double>, entrata: Varco?, lat: Double, lon: Double, raggio: Double = 4000.0): JSONArray {
        fun metri(a: Varco, la: Double, lo: Double) = hypot((a.lat - la) * 111_320, (a.lon - lo) * 111_320 * cos(Math.toRadians(la)))
        val gruppi = ArrayList<MutableList<Varco>>()
        varchi.filter { metri(it, lat, lon) < raggio }.forEach { v -> (gruppi.find { g -> g[0].nome == v.nome && metri(g[0], v.lat, v.lon) < 150 } ?: ArrayList<Varco>().also { gruppi += it }) += v }
        return JSONArray(gruppi.map { g -> JSONObject().put("n", g[0].nome).put("portale", '|' in g[0].fattura).put("p", JSONArray(g.map { JSONArray(listOf(it.lat, it.lon)) }))
            .put("e", prezzo(g[0], tariffe, entrata) ?: JSONObject.NULL) })
    }
    fun dintorni(ctx: Context, entrata: Varco?, lat: Double, lon: Double) = dintorni(varchi(ctx), tariffe(fatture(ctx)), entrata, lat, lon)

    private fun prezzo(v: Varco, tariffe: Map<String, Double>, entrata: Varco?) = entrata?.let { tariffe[coppia(it.fattura, v.fattura)] } ?: tariffe[chiave(v)]

    /** Cosa dire passando all'ultimo casello di [a]. */
    fun passaggio(a: List<Attraversato>, tariffe: Map<String, Double>): Passaggio {
        val s = stima(a, tariffe).last(); val v = a.last(); val k = chiave(v.varco)
        return Passaggio(v.varco.nome, s.euro, when {
            s.caselli.size == 2 -> "da ${s.caselli[0].varco.nome} · come l'ultima volta"
            s.euro != null -> "come l'ultima volta"
            tariffe.keys.any { '|' in it && k in it.split("|") } -> "entrata: si paga all'uscita"
            else -> "prezzo ancora sconosciuto: arriva con la fattura"
        }, v.ms)
    }

    /** Caselli riconosciuti mentre si guida, un punto GPS alla volta. Stesse regole di [attraversati] e [stima], così il totale torna. */
    class DalVivo(private val varchi: List<Varco>, private val tariffe: Map<String, Double>) {
        constructor(ctx: Context) : this(varchi(ctx), tariffe(fatture(ctx)))
        private var prima: Punto? = null
        private val visti = ArrayList<Attraversato>(); private val quando = HashMap<String, Long>()
        @Volatile var euro = 0.0; private set
        val ultimo: Varco? @Synchronized get() = visti.lastOrNull()?.varco

        /** Non null solo al momento del passaggio. */
        @Synchronized fun punto(p: Punto): Passaggio? {
            val a = prima; if (a != null && p.t <= a.t) return null
            prima = p
            val c = attraversati(listOfNotNull(a, p), varchi).firstOrNull() ?: return null
            val k = chiave(c.varco); val gia = quando[k]?.let { p.t - it <= 120_000 } == true
            quando[k] = p.t
            if (gia) return null
            visti += c; euro = stima(visti, tariffe).sumOf { it.euro ?: 0.0 }
            return passaggio(visti, tariffe)
        }
    }

    fun stima(ctx: Context, p: List<Punto>, f: List<Fattura> = fatture(ctx)) = stima(attraversati(p, varchi(ctx)), tariffe(f))

    /** Pedaggi di un viaggio dell'archivio. I caselli attraversati si cercano nel percorso una volta sola e restano nel viaggio
     *  (si rifanno se cambia l'elenco dei caselli): la scheda Viaggi non rilegge tutti i percorsi a ogni apertura. */
    fun stima(ctx: Context, v: ViaggioSalvato, tariffe: Map<String, Double>): List<Stima> {
        val vv = varchi(ctx)
        val a = v.caselli?.takeIf { v.caselliDi == vv.size } ?: attraversati(Archivio.punti(ctx.filesDir, v.id), vv).also {
            try { Archivio.riscrivi(ctx.filesDir, v.copy(caselli = it, caselliDi = vv.size)) } catch (e: Exception) { }
        }
        return stima(a, tariffe)
    }

    /** Per casa: il totale stimato del viaggio e un "casello" per ogni punto riconosciuto (mappa della plancia Golf, Grafana). */
    fun righe(tag: Map<String, String>, s: List<Stima>, ms: Long): List<String> = if (s.isEmpty()) emptyList() else
        (segnali(s, emptyList(), false).map { Linea.riga("casello", tag, mapOf("lat" to it.varco.lat, "lon" to it.varco.lon,
            "nome" to it.varco.nome + if (it.entrata) " (entrata)" else "", "euro" to it.euro), it.ms) } +
        Linea.riga("pedaggio_stimato", tag, mapOf("euro" to s.sumOf { it.euro ?: 0.0 }, "passaggi" to s.size,
            "senza_prezzo" to s.count { it.euro == null }), ms)).filterNotNull()

    /** Viaggi non ancora in fattura: rimanda a casa le stime coi prezzi aggiornati (stesso istante = stessa riga, niente doppioni). */
    private fun rimanda(ctx: Context, f: List<Fattura>) {
        val auto = Impostazioni(ctx).autoTag
        Archivio.elenco(ctx.filesDir).filter { v -> f.none { it.copre(v.fine) } }.forEach { v ->
            righe(mapOf("auto" to auto, "viaggio" to v.id), stima(ctx, Archivio.punti(ctx.filesDir, v.id), f), v.fine).forEach { Coda.aggiungi(ctx, it) }
        }
        Coda.salva(ctx); Coda.programma(ctx)
    }

    private fun chiama(ctx: Context, percorso: String, pdf: ByteArray?): String {
        val imp = Impostazioni(ctx)
        val c = URL(imp.url + percorso).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 60_000
            c.setRequestProperty("Authorization", "Bearer ${imp.token}")
            if (pdf != null) {
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/pdf")
                c.setFixedLengthStreamingMode(pdf.size)
                c.outputStream.use { it.write(pdf) }
            }
            if (c.responseCode == 422) throw Rifiutata(c.errorStream?.bufferedReader()?.readText() ?: "")
            if (c.responseCode != 200) throw IllegalStateException("risposta ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    /** Il server ha letto il PDF ma non lo accetta (non è una fattura UnipolMove, o i conti non tornano). */
    class Rifiutata(m: String) : Exception(m)

    /** Manda il PDF a casa; ritorna la fattura registrata. Registrata a casa = registrata: un errore dopo (file, rete) finisce
     *  solo nel diario, se no l'app direbbe "non riuscito" per una fattura che c'è. */
    fun manda(ctx: Context, pdf: ByteArray): Fattura {
        val t = JSONObject(chiama(ctx, "/fattura", pdf))
        val n = t.getString("registrata")
        return try {
            // la risposta non ha i distributori: si tengono quelli di prima, se no la loro sezione sparisce fino al prossimo scarico
            if (!t.has("distributori")) JSONObject(file(ctx).readText()).optJSONObject("distributori")?.let { t.put("distributori", it) }
            val l = salva(ctx, t.toString()); versione++; rimanda(ctx, l)
            l.first { it.numero == n }
        } catch (e: Exception) {
            Diario.scrivi(ctx, "fattura $n registrata a casa, copia nel telefono non aggiornata: $e")
            Fattura(n, "", "", "", emptyList(), 0.0, 0.0)
        }
    }

    /** Riprende da casa le fatture registrate, al massimo una volta al giorno. True se ha scaricato. */
    fun aggiorna(ctx: Context): Boolean {
        val testo = try { file(ctx).readText() } catch (e: Exception) { null }
        val ultimo = Rifornimento.elenco(ctx.filesDir).filter { !it.annullato }.maxOfOrNull { it.ms }
        val ora = System.currentTimeMillis()
        if (!daScaricare(testo, ora - file(ctx).lastModified(), ultimo, ora)) return false
        val senzaPrezzi = prezzi(ctx).isEmpty()          // prima volta con la 2.16: servono i prezzi, e i caselli vanno mandati a casa
        val prima = fatture(ctx)
        val l = salva(ctx, chiama(ctx, "/pedaggi", null))
        if (l != prima || senzaPrezzi && prezzi(ctx).isNotEmpty()) rimanda(ctx, l)
        return true
    }
}
