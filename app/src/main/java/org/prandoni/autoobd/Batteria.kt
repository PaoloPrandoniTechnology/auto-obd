package org.prandoni.autoobd

/** Tensione della batteria letta dal dongle (ATRV), corretta, e quando vale come misura "a riposo". */
object Batteria {
    /** Il dongle legge meno della centralina: 13,47 contro 14,34 V in media su 15.621 letture (16–19/12/2026), uguale a motore spento. */
    private const val SCARTO = 0.9
    private const val FERMA_DA = 2 * 60_000L

    /** Volt corretti; null se la risposta è illeggibile o impossibile (il dongle ha dato anche 3,3 V e 1.140.080 V). */
    fun daDongle(risposta: String?): Double? = risposta?.trim()?.removeSuffix("V")?.toDoubleOrNull()
        ?.let { Math.round((it + SCARTO) * 10) / 10.0 }?.takeIf { it in 9.0..16.0 }

    /** A riposo: auto ferma e quadro spento da almeno 2 minuti, e l'alternatore non sta caricando (motore acceso col dongle muto). */
    fun aRiposo(volt: Double, fermaDa: Long) = fermaDa >= FERMA_DA && volt < 13.3
}
