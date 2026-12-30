package org.prandoni.autoobd

/** Regole della modalità HUD che non dipendono dallo schermo (provate nei test). */
object Hud {
    val PREDEFINITI = listOf("temp_liquido", "km_l")
    /** dalla 2.4 i consumi si leggono in km/l: questi sensori vengono sostituiti una volta, nelle scelte già salvate */
    val IN_KML = mapOf("consumo_l100" to "km_l", "consumo_medio" to "km_l_medio")

    fun inKmLitro(nome: String) = IN_KML[nome] ?: nome
    const val GIRI_MAX = 7000.0
    const val GIRI_ROSSO = 5500.0

    /** "a,b" → al massimo due sensori esistenti; vuoto o rovinato → predefiniti. */
    fun secondari(t: String?): List<String> {
        if (t == null) return PREDEFINITI
        return t.split(",").map { it.trim() }.filter { it.isNotEmpty() && Sensori.di(it) != null }.distinct().take(2)
    }

    /** Fascia della barra dei giri: 0 verde, 1 ambra (da 4000), 2 rosso (da [GIRI_ROSSO]). */
    fun fasciaGiri(giri: Double) = when { giri >= GIRI_ROSSO -> 2; giri >= 4000 -> 1; else -> 0 }

    /** Testo del valore principale: niente decimali sopra 10, "–" se manca. */
    fun testo(v: Double?, dec: Int) = v?.let { "%.${dec}f".format(java.util.Locale.ITALY, it) } ?: "–"

    /** Eccesso di velocità: sopra il limite di oltre 1 km/h (la lettura OBD oscilla di un'unità). */
    fun eccesso(vel: Double?, limite: Int?) = vel != null && limite != null && vel > limite + 1
}
