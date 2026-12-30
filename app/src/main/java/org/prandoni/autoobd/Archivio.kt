package org.prandoni.autoobd

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Un punto del percorso salvato sul telefono (uno ogni 5 s circa). */
data class Punto(val t: Long, val lat: Double, val lon: Double, val vel: Double)

/** Riepilogo di un viaggio come resta nell'archivio del telefono. */
data class ViaggioSalvato(
    val id: String, val inizio: Long, val fine: Long, val km: Double,
    val durataS: Double, val guidaS: Double, val sostaS: Double, val soste: Int, val litri: Double,
    val consumo: Double?, val velMax: Double, val velMedia: Double?, val giriMax: Double, val tempMax: Double?,
    val tensMin: Double?, val carbInizio: Double?, val carbFine: Double?,
    val allarmi: List<String> = emptyList(), val luoghiSoste: List<Punto> = emptyList(),
    val tipo: String = "",      // "gps" = dongle spento, solo GPS; "perso" = km trovati dal contatore dell'auto o scritti a mano
    val caselli: List<Attraversato>? = null, val caselliDi: Int = 0,   // caselli trovati nel percorso, e su quanti varchi cercati
)

data class Totali(val viaggi: Int, val km: Double, val guidaS: Double, val litri: Double) {
    val consumo get() = if (km > 0.5) litri / km * 100 else null
}

/**
 * Archivio dei viaggi in files/viaggi: <id>.json (riepilogo) e <id>.punti (percorso, "t,lat,lon,vel" per riga).
 * Resta sul telefono anche dopo l'invio a casa; tiene gli ultimi [MAX] viaggi.
 */
object Archivio {
    const val MAX = 500

    fun cartella(dir: File) = File(dir, "viaggi").apply { mkdirs() }

    fun aJson(v: ViaggioSalvato): String = JSONObject().put("id", v.id).put("inizio", v.inizio).put("fine", v.fine)
        .put("km", v.km).put("durata_s", v.durataS).put("guida_s", v.guidaS).put("sosta_s", v.sostaS).put("soste", v.soste)
        .put("litri", v.litri).putOpt("consumo", v.consumo).put("vel_max", v.velMax).putOpt("vel_media", v.velMedia)
        .put("giri_max", v.giriMax).putOpt("temp_max", v.tempMax).putOpt("tens_min", v.tensMin)
        .putOpt("carb_inizio", v.carbInizio).putOpt("carb_fine", v.carbFine)
        .putOpt("tipo", v.tipo.ifEmpty { null }).put("allarmi", JSONArray(v.allarmi))
        .put("luoghi_soste", JSONArray().apply { v.luoghiSoste.forEach { put(JSONArray().put(it.t).put(it.lat).put(it.lon).put(it.vel)) } })
        .apply { v.caselli?.let { c -> put("caselli_di", v.caselliDi).put("caselli", JSONArray().apply {
            c.forEach { put(JSONArray().put(it.ms).put(it.varco.nome).put(it.varco.fattura).put(it.varco.lat).put(it.varco.lon)) } }) } }
        .toString()

    /** Fine dei viaggi registrati prima della 2.6.4 (17/12/2026 08:30): lì il carburante era in litri (serbatoio da 50 l). */
    const val CARB_IN_LITRI_FINO = 1_797_492_600_000L

    fun daJson(t: String): ViaggioSalvato {
        val o = JSONObject(t)
        val inLitri = o.getLong("fine") < CARB_IN_LITRI_FINO
        fun carb(k: String) = (if (o.has(k) && !o.isNull(k)) o.getDouble(k) else null)?.let { if (inLitri) (it * 2).coerceAtMost(100.0) else it }
        fun d(k: String) = if (o.has(k) && !o.isNull(k)) o.getDouble(k) else null
        val al = o.optJSONArray("allarmi") ?: JSONArray()
        val ls = o.optJSONArray("luoghi_soste") ?: JSONArray()
        val cs = o.optJSONArray("caselli")
        return ViaggioSalvato(o.getString("id"), o.getLong("inizio"), o.getLong("fine"), o.getDouble("km"),
            o.getDouble("durata_s"), o.getDouble("guida_s"), o.getDouble("sosta_s"), o.getInt("soste"), o.getDouble("litri"),
            d("consumo"), o.getDouble("vel_max"), d("vel_media"), o.getDouble("giri_max"), d("temp_max"), d("tens_min"),
            carb("carb_inizio"), carb("carb_fine"),
            (0 until al.length()).map { al.getString(it) },
            (0 until ls.length()).map { ls.getJSONArray(it).let { p -> Punto(p.getLong(0), p.getDouble(1), p.getDouble(2), p.getDouble(3)) } }, o.optString("tipo"),
            cs?.let { (0 until it.length()).map { i -> it.getJSONArray(i).let { c -> Attraversato(c.getLong(0), Varco(c.getString(1), c.getString(2), c.getDouble(3), c.getDouble(4))) } } },
            o.optInt("caselli_di"))
    }

    /** Scrive riepilogo e percorso (prima su .tmp: un viaggio a metà non compare) e toglie i più vecchi oltre [MAX]. */
    @Synchronized fun salva(dir: File, v: ViaggioSalvato, punti: List<Punto>) {
        val c = cartella(dir)
        File(c, "${v.id}.punti").scriviSicuro(punti.joinToString("\n") { "${it.t},${it.lat},${it.lon},${"%.1f".format(java.util.Locale.ROOT, it.vel)}" })
        val tmp = File(c, "${v.id}.json.tmp")
        tmp.writeText(aJson(v)); tmp.renameTo(File(c, "${v.id}.json"))
        val tutti = c.listFiles { f -> f.name.endsWith(".json") }!!.sortedByDescending { it.name }
        tutti.drop(MAX).forEach { elimina(dir, it.name.removeSuffix(".json")) }
    }

    /** Riscrive solo il riepilogo di un viaggio già salvato (il percorso resta com'è). */
    @Synchronized fun riscrivi(dir: File, v: ViaggioSalvato) {
        val c = cartella(dir); if (!File(c, "${v.id}.json").exists()) return
        val tmp = File(c, "${v.id}.json.tmp"); tmp.writeText(aJson(v))
        java.nio.file.Files.move(tmp.toPath(), File(c, "${v.id}.json").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    /** Tutti i viaggi, dal più recente. Un file rovinato si salta. */
    fun elenco(dir: File): List<ViaggioSalvato> = cartella(dir).listFiles { f -> f.name.endsWith(".json") }!!
        .mapNotNull { try { daJson(it.readText()) } catch (e: Exception) { null } }
        .sortedByDescending { it.inizio }

    fun punti(dir: File, id: String): List<Punto> {
        val f = File(cartella(dir), "$id.punti")
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull { r ->
            r.split(",").takeIf { it.size == 4 }?.let { (t, la, lo, ve) ->
                val tt = t.toLongOrNull(); val a = la.toDoubleOrNull(); val b = lo.toDoubleOrNull(); val c = ve.toDoubleOrNull()
                if (tt != null && a != null && b != null && c != null) Punto(tt, a, b, c) else null
            }
        }
    }

    fun elimina(dir: File, id: String) {
        File(cartella(dir), "$id.json").delete(); File(cartella(dir), "$id.punti").delete()
    }

    /** Totali dei viaggi iniziati da [da] in poi (ms). */
    fun totali(l: List<ViaggioSalvato>, da: Long) = l.filter { it.inizio >= da }.let { s ->
        Totali(s.size, s.sumOf { it.km }, s.sumOf { it.guidaS }, s.sumOf { it.litri })
    }
}
