package org.prandoni.autoobd

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Il viaggio in corso, salvato su disco ogni minuto: se Android chiude l'app o il telefono si riavvia a metà viaggio, alla ripartenza
 * il viaggio continua con i suoi numeri; se intanto è passato troppo tempo, si chiude all'ora dell'ultimo salvataggio.
 */
data class Ripresa(
    val id: String, val inizio: Long, val ultimo: Long, val km: Double, val litri: Double, val velMax: Double, val giriMax: Double,
    val tempMax: Double?, val tensMin: Double?, val soste: Int, val tempoSosta: Long, val carbInizio: Double?, val carbFine: Double?,
    val conDongle: Boolean, val contatoreLetto: Boolean, val allarmi: List<String>, val luoghiSoste: List<Punto>, val percorso: List<Punto>,
    val latFine: Double?, val lonFine: Double?,
) {
    /** Si riprende solo se l'ultimo salvataggio è più vicino della sosta massima: oltre, il viaggio sarebbe finito comunque. */
    fun recente(sostaMaxMin: Int, ora: Long) = ora - ultimo < sostaMaxMin * 60_000L

    fun aJson(): String = JSONObject().put("id", id).put("inizio", inizio).put("ultimo", ultimo).put("km", km).put("litri", litri)
        .put("velMax", velMax).put("giriMax", giriMax).put("tempMax", tempMax ?: JSONObject.NULL).put("tensMin", tensMin ?: JSONObject.NULL)
        .put("soste", soste).put("tempoSosta", tempoSosta).put("carbInizio", carbInizio ?: JSONObject.NULL).put("carbFine", carbFine ?: JSONObject.NULL)
        .put("conDongle", conDongle).put("contatoreLetto", contatoreLetto).put("allarmi", JSONArray(allarmi))
        .put("luoghiSoste", punti(luoghiSoste)).put("percorso", punti(percorso))
        .put("latFine", latFine ?: JSONObject.NULL).put("lonFine", lonFine ?: JSONObject.NULL).toString()

    companion object {
        private const val NOME = "viaggio_in_corso.json"

        private fun punti(l: List<Punto>) = JSONArray().apply { l.forEach { put(it.t).put(it.lat).put(it.lon).put(it.vel) } }
        private fun punti(a: JSONArray?) = (0 until (a?.length() ?: 0) / 4).map { Punto(a!!.getLong(it * 4), a.getDouble(it * 4 + 1), a.getDouble(it * 4 + 2), a.getDouble(it * 4 + 3)) }
        private fun JSONObject.num(k: String) = if (isNull(k)) null else getDouble(k)

        fun daJson(s: String): Ripresa = JSONObject(s).run {
            Ripresa(getString("id"), getLong("inizio"), getLong("ultimo"), getDouble("km"), getDouble("litri"), getDouble("velMax"), getDouble("giriMax"),
                num("tempMax"), num("tensMin"), getInt("soste"), getLong("tempoSosta"), num("carbInizio"), num("carbFine"),
                getBoolean("conDongle"), optBoolean("contatoreLetto"), optJSONArray("allarmi").let { a -> (0 until (a?.length() ?: 0)).map { a!!.getString(it) } },
                punti(optJSONArray("luoghiSoste")), punti(optJSONArray("percorso")), num("latFine"), num("lonFine"))
        }

        /** Il viaggio rimasto aperto, o null; un file illeggibile si butta (non deve bloccare i viaggi dopo). */
        fun leggi(dir: File): Ripresa? = File(dir, NOME).takeIf { it.exists() }?.let { f ->
            try { daJson(f.readText()) } catch (_: Exception) { f.delete(); null }
        }

        fun salva(dir: File, r: Ripresa) = File(dir, NOME).scriviSicuro(r.aJson())
        fun togli(dir: File) { File(dir, NOME).delete() }
    }
}
