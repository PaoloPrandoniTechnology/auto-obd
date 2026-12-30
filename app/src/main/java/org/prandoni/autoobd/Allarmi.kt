package org.prandoni.autoobd

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** "sensore sopra/sotto soglia", con una condizione facoltativa sullo stesso schema (sensore assente = 0). */
data class Allarme(val id: String, val nome: String, val sensore: String, val sopra: Boolean, val soglia: Double,
                   val condSensore: String? = null, val condSopra: Boolean = true, val condSoglia: Double = 0.0,
                   val attivo: Boolean = true, val durata: Long = Allarmi.DURATA, val pausa: Long = Allarmi.PAUSA)

object Allarmi {
    const val DURATA = 3_000L        // la condizione deve restare vera per 3 s
    const val PAUSA = 5 * 60_000L    // lo stesso allarme non risuona prima di 5 minuti

    fun partenza() = listOf(
        Allarme("liquido", "Liquido troppo caldo", "temp_liquido", true, 105.0),
        // col motore acceso l'alternatore dà 14,5 V: sotto 12,8 per 30 s, a motore acceso da 30 s (non dopo lo Start&Stop)
        Allarme("carica", "Batteria non in carica", "tensione_ecu", false, 12.8, "motore_acceso_s", true, 30.0, durata = 30_000),
        // a riposo: solo col motore spento da oltre un minuto, così l'avviamento e lo Start&Stop non contano
        Allarme("scarica", "Batteria scarica", "tensione_batteria", false, 11.8, "motore_spento_s", true, 60.0, durata = 10_000),
        Allarme("spia", "Spia motore accesa", "spia", true, 0.5),
        Allarme("freddo", "Giri alti a motore freddo", "giri", true, 4000.0, "temp_liquido", false, 60.0),
        Allarme("riserva", "Riserva carburante", "carburante", false, 10.0, attivo = false, pausa = 12 * 3_600_000L),
    )

    fun aJson(l: List<Allarme>) = JSONArray().apply {
        l.forEach { a ->
            put(JSONObject().put("id", a.id).put("nome", a.nome).put("sensore", a.sensore).put("sopra", a.sopra)
                .put("soglia", a.soglia).putOpt("condSensore", a.condSensore).put("condSopra", a.condSopra)
                .put("condSoglia", a.condSoglia).put("attivo", a.attivo).put("durata", a.durata).put("pausa", a.pausa))
        }
    }.toString(1)

    fun daJson(t: String): List<Allarme> {
        val a = JSONArray(t)
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Allarme(o.getString("id"), o.getString("nome"), o.getString("sensore"), o.getBoolean("sopra"), o.getDouble("soglia"),
                if (o.isNull("condSensore") || !o.has("condSensore")) null else o.getString("condSensore"),
                o.getBoolean("condSopra"), o.getDouble("condSoglia"), o.getBoolean("attivo"),
                o.optLong("durata", DURATA), o.optLong("pausa", PAUSA))
        }
    }

    fun leggi(dir: File): List<Allarme> = (try { File(dir, "allarmi.json").takeIf { it.exists() }?.let { daJson(it.readText()) } }
        catch (e: Exception) { null } ?: partenza()).let(::aggiorna)

    /** Regole della 2.0 salvate sul telefono: quelle della batteria (davano falsi allarmi) diventano le nuove, tenendo acceso/spento. */
    fun aggiorna(l: List<Allarme>): List<Allarme> {
        val nuove = partenza().associateBy { it.id }
        return l.map { a ->
            if (a.id in setOf("carica", "scarica") && a.condSensore == "giri") nuove.getValue(a.id).copy(attivo = a.attivo)
            else if (a.id == "riserva") a.copy(pausa = nuove.getValue("riserva").pausa)
            else a
        }
    }

    fun salva(dir: File, l: List<Allarme>) = File(dir, "allarmi.json").scriviSicuro(aJson(l))

    fun testo(a: Allarme): String {
        val s = Sensori.di(a.sensore)
        val base = if (s?.sino == true) "${s.nome} accesa" else "${s?.nome ?: a.sensore} ${if (a.sopra) ">" else "<"} ${fmt(a.soglia)} ${s?.unita ?: ""}"
        val c = a.condSensore?.let { Sensori.di(it) }
        return base + (c?.let { " con ${it.nome.lowercase()} ${if (a.condSopra) ">" else "<"} ${fmt(a.condSoglia)} ${it.unita}" } ?: "")
    }
    private fun fmt(v: Double) = if (v % 1.0 == 0.0) "%.0f".format(v) else "%.1f".format(v)
}

/** Stato degli allarmi tra un secondo e l'altro: durata minima, isteresi del 3 % del campo, pausa tra due suonate. */
class Valutatore(suonate: Map<String, Long> = emptyMap()) {
    private val daQuando = HashMap<String, Long>()
    private val attivi = HashSet<String>()
    private val ultimaSuonata = HashMap(suonate)
    val suonate: Map<String, Long> get() = ultimaSuonata

    val inCorso: Set<String> get() = attivi

    /** Restituisce gli allarmi che devono suonare adesso. */
    fun valuta(allarmi: List<Allarme>, v: Map<String, Double>, ora: Long): List<Allarme> {
        val suona = ArrayList<Allarme>()
        for (a in allarmi) {
            val x = v[a.sensore]
            if (!a.attivo || x == null) { daQuando.remove(a.id); attivi.remove(a.id); continue }
            val s = Sensori.di(a.sensore)
            val margine = if (s == null || s.sino) 0.0 else (s.max - s.min) * 0.03
            val cond = a.condSensore?.let { c -> val y = v[c] ?: 0.0; if (a.condSopra) y > a.condSoglia else y < a.condSoglia } ?: true
            val oltre = cond && if (a.sopra) x > a.soglia else x < a.soglia
            val rientrato = !cond || if (a.sopra) x < a.soglia - margine else x > a.soglia + margine
            if (a.id in attivi) { if (rientrato) { attivi.remove(a.id); daQuando.remove(a.id) }; continue }
            if (!oltre) { daQuando.remove(a.id); continue }
            val t0 = daQuando.getOrPut(a.id) { ora }
            if (ora - t0 >= a.durata) {
                attivi += a.id
                if (ora - (ultimaSuonata[a.id] ?: Long.MIN_VALUE / 2) >= a.pausa) { ultimaSuonata[a.id] = ora; suona += a }
            }
        }
        return suona
    }
}
