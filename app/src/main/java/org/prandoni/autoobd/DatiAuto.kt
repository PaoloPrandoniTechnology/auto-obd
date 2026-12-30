package org.prandoni.autoobd

import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * Dati della Golf che l'OBD non dà (Impostazioni → Dati dell'auto). Le date sono "AAAA-MM-GG".
 * Il contachilometri parte dal valore letto sul cruscotto e cresce con i km di ogni viaggio chiuso.
 */
data class DatiAuto(
    val kmTotali: Double? = null, val kmData: Long? = null,
    val serbatoio: Double = 50.0, val riserva: Double = 7.0, val carburante: String = "benzina 95",
    val tagliandoData: String? = null, val tagliandoKm: Double? = null,
    val tagliandoOgniKm: Double? = null, val tagliandoOgniMesi: Int? = null,
    val revisione: String? = null, val bollo: String? = null, val assicurazione: String? = null,
    val batteria: String? = null,
) {
    fun conViaggio(km: Double) = if (kmTotali == null) this else copy(kmTotali = kmTotali + km)

    /** Soglia dell'allarme riserva in percento del serbatoio. */
    fun sogliaRiserva() = riserva / serbatoio * 100

    /** I km dell'ultimo tagliando stanno tra quelli di oggi e 60.000 prima (3.000 su 158.000 era un errore di battitura). */
    fun tagliandoPlausibile() = tagliandoKm == null || kmTotali == null || kmTotali - tagliandoKm in -1.0..60_000.0

    private fun campi(): Map<String, Any?> = linkedMapOf(
        "km_totali" to kmTotali, "km_data" to kmData?.toDouble(), "serbatoio" to serbatoio, "riserva" to riserva,
        "carburante" to carburante, "tagliando_data" to tagliandoData, "tagliando_km" to tagliandoKm,
        "tagliando_ogni_km" to tagliandoOgniKm, "tagliando_ogni_mesi" to tagliandoOgniMesi?.toDouble(),
        "scadenza_revisione" to revisione, "scadenza_bollo" to bollo, "scadenza_assicurazione" to assicurazione,
        "batteria_data" to batteria)

    /** Riga "auto_dati" con lo stato completo: l'ultima basta a sapere tutto. */
    fun riga(autoTag: String, ms: Long) = Linea.riga("auto_dati", mapOf("auto" to autoTag), campi(), ms)

    fun aJson(): String = JSONObject().apply { campi().forEach { (k, v) -> putOpt(k, v) } }.toString()

    companion object {
        fun daJson(t: String): DatiAuto {
            if (t.isBlank()) return DatiAuto()
            val o = JSONObject(t)
            fun d(k: String) = if (o.has(k) && !o.isNull(k)) o.getDouble(k) else null
            fun s(k: String) = if (o.has(k) && !o.isNull(k)) o.getString(k) else null
            return DatiAuto(d("km_totali"), d("km_data")?.toLong(), d("serbatoio") ?: 50.0, d("riserva") ?: 7.0,
                s("carburante") ?: "benzina 95", s("tagliando_data"), d("tagliando_km"), d("tagliando_ogni_km"),
                d("tagliando_ogni_mesi")?.toInt(), s("scadenza_revisione"), s("scadenza_bollo"),
                s("scadenza_assicurazione"), s("batteria_data"))
        }

        fun dataValida(s: String) = try { LocalDate.parse(s); true } catch (e: DateTimeParseException) { false }
    }
}
