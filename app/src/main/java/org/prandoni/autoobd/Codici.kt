package org.prandoni.autoobd

import android.content.Context

/**
 * I codici di errore in parole semplici, dalla stessa tabella del ricevitore di casa (assets/codici.csv, copia di
 * la stessa tabella che usa il server): codice esatto, se no stesso pezzo, se no la riga generica "*" della centralina.
 */
class Codici(righe: Sequence<String>) {
    data class Voce(val titolo: String, val effetto: String, val cosaFare: String, val nota: String = "")

    private val voci = righe.drop(1).filter { it.isNotBlank() }.map { it.split(';') }.associate { r ->
        (r[0] to r[1]) to Voce(r[3] + if (r[4].isEmpty()) "" else " (${r[4]})", r[5], r[6])
    }
    private val numeri = voci.keys.filter { it.second.toIntOrNull() != null }.groupBy { it.first to (it.second.toInt() shr 8) }
    val quanti get() = voci.size

    fun spiega(centralina: String, codice: String): Voce {
        val c = if (centralina.startsWith("Porta")) "Porte" else centralina
        val n = codice.toIntOrNull()
        voci[c to codice]?.let { return if (c == "Motore" && n != null) it.copy(nota = "Significato preso da altri motori Volkswagen: da confermare in officina.") else it }
        // elettronica centrale 03 xx yy e clima 05 xx yy: xx = pezzo, yy = tipo di guasto
        if (n != null && n shr 16 == PEZZI[c]) numeri[c to (n shr 8)]?.first()?.let { voci[it] }
            ?.let { return it.copy(titolo = it.titolo.substringBefore(" ("), nota = "Pezzo riconosciuto dal numero, tipo di guasto non noto.") }
        return (voci[c to "*"] ?: Voce("Guasto non ancora tradotto", "Non si sa che cosa comporta.", "Serve una lettura in officina o con VCDS/OBDeleven."))
            .copy(nota = "Codice non ancora in tabella.")
    }

    companion object {
        private val PEZZI = mapOf("Elettronica centrale" to 3, "Clima" to 5)
        @Volatile private var pronti: Codici? = null
        fun di(ctx: Context) = pronti ?: ctx.assets.open("codici.csv").bufferedReader().useLines { Codici(it) }.also { pronti = it }
    }
}
