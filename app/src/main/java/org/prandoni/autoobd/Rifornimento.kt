package org.prandoni.autoobd

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs
import kotlin.math.round

/**
 * Un rifornimento ("Ho fatto benzina"). [ms] è anche l'identità: correggere = stessa riga con lo stesso istante
 * (in Influx sovrascrive), annullare = stessa riga con annullato=true (Grafana e HA la scartano).
 */
data class Rifornimento(
    val ms: Long, val litri: Double, val euro: Double, val prezzo: Double, val pieno: Boolean, val fonte: String,
    val carburantePrima: Double? = null, val kmTotali: Double? = null, val lat: Double? = null, val lon: Double? = null,
    val annullato: Boolean = false, val pp: PienoPieno? = null,
) {
    fun riga(autoTag: String) = Linea.riga("rifornimento", mapOf("auto" to autoTag), linkedMapOf(
        "litri" to litri, "euro" to euro, "prezzo" to prezzo, "pieno" to pieno, "fonte" to fonte,
        "carburante_prima" to carburantePrima, "km_totali" to kmTotali, "lat" to lat, "lon" to lon,
        "annullato" to annullato, "km_pieno" to pp?.km, "litri_pieno" to pp?.litri, "km_l_pieno" to pp?.kmL,
        "fattore_litri" to pp?.fattore), ms)

    fun aJson(): String = JSONObject().put("ms", ms).put("litri", litri).put("euro", euro).put("prezzo", prezzo)
        .put("pieno", pieno).put("fonte", fonte).putOpt("carburante_prima", carburantePrima).putOpt("km_totali", kmTotali)
        .putOpt("lat", lat).putOpt("lon", lon).put("annullato", annullato)
        .apply { pp?.let { put("km_pieno", it.km).put("litri_pieno", it.litri).put("litri_stimati", it.litriStimati) } }.toString()

    companion object {
        fun daJson(t: String): Rifornimento = JSONObject(t).let { o ->
            fun d(k: String) = if (o.has(k) && !o.isNull(k)) o.getDouble(k) else null
            Rifornimento(o.getLong("ms"), o.getDouble("litri"), o.getDouble("euro"), o.getDouble("prezzo"), o.getBoolean("pieno"),
                o.getString("fonte"), d("carburante_prima"), d("km_totali"), d("lat"), d("lon"), o.optBoolean("annullato"),
                d("km_pieno")?.let { PienoPieno(it, d("litri_pieno")!!, d("litri_stimati") ?: 0.0) })
        }

        /** "1,839", "1.839", "50,00", "1.234,5" → numero; il punto è decimale se è l'unico separatore. */
        fun numero(s: String): Double? {
            val t = s.trim().replace(" ", "").replace("€", "")
            if (t.isEmpty()) return null
            val n = if (t.contains(',')) t.replace(".", "").replace(',', '.') else t
            return n.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
        }

        /** Km scritti a mano: "87.500", "87 500", "158.241,3" → numero intero. Punti, spazi e apostrofi separano le migliaia
         *  (l'app stessa mostra i km così); dopo la virgola si lascia perdere, il contachilometri non ha decimali. */
        fun km(s: String): Double? = s.substringBefore(',').filter { it !in " .'\u00a0\u202f" }.trim()
            .takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toLongOrNull()?.toDouble()

        private fun r(x: Double, cifre: Int) = Math.pow(10.0, cifre.toDouble()).let { k -> round(x * k) / k }

        /** Con due numeri su tre si calcola il terzo; ne servono almeno due. */
        fun completa(litri: Double?, euro: Double?, prezzo: Double?): Triple<Double, Double, Double>? = when {
            litri != null && euro != null && prezzo != null -> Triple(litri, euro, prezzo)
            litri == null && euro != null && prezzo != null && prezzo > 0 -> Triple(r(euro / prezzo, 2), euro, prezzo)
            euro == null && litri != null && prezzo != null -> Triple(litri, r(litri * prezzo, 2), prezzo)
            prezzo == null && litri != null && euro != null && litri > 0 -> Triple(litri, euro, r(euro / litri, 3))
            else -> null
        }

        /** Numeri impossibili o quasi (litri a zero, prezzo senza virgola, più litri del serbatoio): il motivo, o null se vanno bene. */
        fun strano(litri: Double, euro: Double, prezzo: Double, serbatoio: Double): String? = when {
            litri <= 0 -> "Litri a zero: controlla."
            euro <= 0 -> "Euro a zero: controlla."
            prezzo !in 1.0..3.0 -> "Prezzo di ${"%.3f".format(java.util.Locale.ITALY, prezzo)} €/l: fuori dal normale (1-3 €/l). Manca la virgola?"
            litri > serbatoio + 3 -> "${"%.2f".format(java.util.Locale.ITALY, litri)} litri: più del serbatoio (${"%.0f".format(java.util.Locale.ITALY, serbatoio)} l). Controlla."
            else -> null
        }

        /** litri × prezzo ≈ euro, entro il 2%. */
        fun coerente(litri: Double, euro: Double, prezzo: Double) = euro > 0 && abs(litri * prezzo - euro) / euro <= 0.02

        /**
         * Consumo vero dal pieno precedente a questo: km dei viaggi finiti in mezzo ÷ litri messi dopo il pieno
         * precedente, questo compreso. Null se non è un pieno, se manca un pieno prima o se in mezzo non c'è strada.
         */
        fun pienoPieno(r: Rifornimento, altri: List<Rifornimento>, viaggi: List<ViaggioSalvato>,
                       punti: (ViaggioSalvato) -> List<Punto> = { emptyList() }): PienoPieno? {
            if (!r.pieno || r.annullato) return null
            val validi = altri.filter { !it.annullato && it.ms != r.ms }
            val prec = pienoPrima(r, altri) ?: return null
            val litri = validi.filter { it.ms > prec.ms && it.ms < r.ms }.sumOf { it.litri } + r.litri
            // un viaggio con la sosta al distributore dentro si divide all'ora del rifornimento, coi punti GPS
            val quote = viaggi.filter { it.fine > prec.ms && it.inizio < r.ms }.map { v ->
                val p = if (v.fine > r.ms || v.inizio < prec.ms) punti(v) else emptyList()
                v to (fatto(v, p, r.ms) - fatto(v, p, prec.ms))
            }.filter { it.second > 0 }
            val km = quote.sumOf { (v, q) -> v.km * q }
            return if (km < 1 || litri <= 0) null else PienoPieno(km, litri, quote.sumOf { (v, q) -> v.litri * q })
        }

        /** Parte di [v] fatta entro [t], da 0 a 1: dai punti GPS se [t] cade dentro il viaggio; senza punti conta dove finisce. */
        fun fatto(v: ViaggioSalvato, p: List<Punto>, t: Long): Double {
            if (t >= v.fine) return 1.0
            if (t <= v.inizio || p.size < 2) return 0.0
            var prima = 0.0; var tutto = 0.0
            for (i in 1 until p.size) {
                val a = p[i - 1]; val b = p[i]
                val d = kotlin.math.hypot((b.lat - a.lat) * 111_320, (b.lon - a.lon) * 111_320 * kotlin.math.cos(Math.toRadians(a.lat)))
                tutto += d; if (b.t <= t) prima += d
            }
            return if (tutto > 0) prima / tutto else 0.0
        }

        private fun pienoPrima(r: Rifornimento, altri: List<Rifornimento>) =
            altri.filter { !it.annullato && it.pieno && it.ms < r.ms }.maxByOrNull { it.ms }

        /**
         * Dopo un rifornimento nuovo, corretto o annullato alle [t]: si rifà il consumo dal pieno al pieno di quello delle [t] e del
         * pieno dopo (il suo tratto cambia), e i litri dei viaggi senza dongle in quei tratti: dal pieno che li copre, se no di nuovo
         * stimati ([alKmStima]). Così anche annullare un pieno, o togliergli "pieno", rimette i viaggi come prima.
         * [tutti] = i rifornimenti validi, già col cambiamento. Ritorna solo quelli cambiati.
         */
        fun ricalcola(t: Long, tutti: List<Rifornimento>, viaggi: List<ViaggioSalvato>, punti: (ViaggioSalvato) -> List<Punto>,
                      alKmStima: Double): Pair<List<Rifornimento>, List<ViaggioSalvato>> {
            val pieni = tutti.filter { !it.annullato && it.pieno }.sortedBy { it.ms }
            val toccati = listOfNotNull(pieni.firstOrNull { it.ms == t }, pieni.firstOrNull { it.ms > t })
            val nuovi = toccati.map { it.copy(pp = pienoPieno(it, tutti, viaggi, punti)) }
            val dopo = pieni.map { p -> nuovi.firstOrNull { it.ms == p.ms } ?: p }
            val da = pieni.lastOrNull { it.ms < t }?.ms ?: t       // prima del primo pieno non c'è niente da correggere
            val a = toccati.maxOfOrNull { it.ms } ?: Long.MAX_VALUE
            val viaggiNuovi = viaggi.filter { it.tipo.isNotEmpty() && it.fine > da && it.fine <= a }.mapNotNull { v ->
                val copre = dopo.firstOrNull { it.ms >= v.fine }?.takeIf { p -> dopo.any { it.ms < v.fine } && p.pp != null }
                val alKm = copre?.pp?.let { it.litri / it.km } ?: alKmStima
                v.copy(litri = v.km * alKm, consumo = alKm * 100).takeIf { abs(it.litri - v.litri) > 1e-6 }
            }
            return nuovi.filter { n -> tutti.first { it.ms == n.ms }.pp != n.pp } to viaggiNuovi
        }

        /** Dove si era alle [t] (rifornimento scritto dopo): il punto GPS più vicino nel tempo, entro mezz'ora. */
        fun posizioneAlle(viaggi: List<ViaggioSalvato>, punti: (ViaggioSalvato) -> List<Punto>, t: Long): Punto? =
            viaggi.filter { it.inizio - MEZZORA <= t && it.fine + MEZZORA >= t }.flatMap(punti)
                .minByOrNull { abs(it.t - t) }?.takeIf { abs(it.t - t) <= MEZZORA }

        /** Il contachilometri alle [t]: quello di adesso meno i viaggi finiti dopo. */
        fun kmAlle(kmOra: Double?, viaggi: List<ViaggioSalvato>, t: Long) = kmOra?.minus(viaggi.filter { it.fine > t }.sumOf { it.km })

        private const val MEZZORA = 1_800_000L

        /** Risposta di POST /foto-rifornimento: litri, euro, prezzo (o null) e i dubbi di chi ha letto la foto. */
        data class Lettura(val litri: Double?, val euro: Double?, val prezzo: Double?, val dubbi: String)

        fun leggiRisposta(t: String): Lettura = JSONObject(t).let { o ->
            fun d(k: String) = if (o.has(k) && !o.isNull(k)) o.getDouble(k) else null
            Lettura(d("litri"), d("euro"), d("prezzo"), o.optString("dubbi", ""))
        }

        /** Manda la foto al ricevitore di casa (che la fa leggere a Claude). Eccezione se non risponde 200. */
        fun leggiFoto(url: String, token: String, jpeg: ByteArray): Lettura {
            val c = URL("$url/foto-rifornimento").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10000; c.readTimeout = 60000
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Authorization", "Bearer $token")
                c.setRequestProperty("Content-Type", "image/jpeg")
                c.setFixedLengthStreamingMode(jpeg.size)
                c.outputStream.use { it.write(jpeg) }
                if (c.responseCode != 200) throw IllegalStateException("risposta ${c.responseCode}")
                return leggiRisposta(c.inputStream.bufferedReader().readText())
            } finally { c.disconnect() }
        }

        private fun file(dir: File) = File(dir, "rifornimenti")

        /** La foto del display letta da Claude, una per rifornimento: Android/data dell'app, così si può anche rimettere da adb. */
        fun foto(ctx: Context, ms: Long) = File(ctx.getExternalFilesDir("foto-rifornimenti"), "$ms.jpg")

        /** Ultimi rifornimenti sul telefono, il più recente prima; una correzione sostituisce la riga con lo stesso ms. */
        fun elenco(dir: File): List<Rifornimento> = file(dir).takeIf { it.exists() }?.readLines()
            ?.mapNotNull { try { daJson(it) } catch (e: Exception) { null } }
            ?.associateBy { it.ms }?.values?.filter { !it.annullato }?.sortedByDescending { it.ms } ?: emptyList()

        fun salva(dir: File, r: Rifornimento) {
            val righe = (file(dir).takeIf { it.exists() }?.readLines() ?: emptyList()) + r.aJson()
            file(dir).writeText(righe.takeLast(200).joinToString("\n"))
        }
    }
}

/** Tratto tra due pieni: [litriStimati] sono quelli che l'app ha calcolato dai sensori negli stessi viaggi. */
data class PienoPieno(val km: Double, val litri: Double, val litriStimati: Double) {
    val kmL get() = km / litri
    /** litri veri ÷ litri stimati: per tarare la stima (decisione rimandata a 2-3 pieni) */
    val fattore get() = if (litriStimati > 0) litri / litriStimati else null
}
