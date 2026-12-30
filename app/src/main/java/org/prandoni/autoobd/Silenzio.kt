package org.prandoni.autoobd

import kotlin.math.cos
import kotlin.math.hypot

/** La centralina tace: se è una sosta lo dice il GPS, perché il dongle ogni tanto ammutolisce anche in marcia. */
object Silenzio {
    const val MARCIA = 15.0               // km/h: più di così non si va a piedi
    private const val FERMO = 120_000L    // tanto senza superarli = sosta, meno = semaforo o coda

    /** [soste] = inizio e fine; [marcia] = punti fatti in auto; [arrivo] = ultimo momento in marcia (se il viaggio finisce qui). */
    class Esito(val soste: List<Pair<Long, Long>>, val marcia: List<Punto>, val km: Double, val arrivo: Long)

    /** [finito] = il viaggio si chiude in questo silenzio: quel che segue l'ultimo tratto in marcia è l'arrivo, non una sosta. */
    fun leggi(da: Long, a: Long, punti: List<Punto>, finito: Boolean): Esito {
        val veloci = punti.filter { it.vel >= MARCIA }.map { it.t }
        val arrivo = veloci.lastOrNull() ?: da
        if (veloci.isEmpty()) return Esito(if (finito) emptyList() else listOf(da to a), emptyList(), 0.0, arrivo)
        val soste = (listOf(da) + veloci + if (finito) emptyList() else listOf(a)).zipWithNext().filter { (x, y) -> y - x >= FERMO }
        val marcia = punti.filter { p -> (!finito || p.t <= arrivo) && soste.none { (x, y) -> p.t > x && p.t < y } }
        val km = marcia.zipWithNext().sumOf { (p, q) -> km(p, q) }
        return Esito(soste, marcia, km, arrivo)
    }

    private fun km(p: Punto, q: Punto) = hypot((q.lat - p.lat) * 111.32, (q.lon - p.lon) * 111.32 * cos(Math.toRadians(p.lat)))

    /**
     * L'auto è partita (si aspetta il dongle col GPS acceso): 5 posizioni di fila sopra [MARCIA] e almeno 200 m fatti, così un GPS che
     * salta da fermo non fa partire un viaggio finto. L'ora del primo punto del tratto, null se non c'è.
     */
    fun partenza(punti: List<Punto>): Long? {
        var da = -1
        for (i in punti.indices) {
            if (punti[i].vel < MARCIA) { da = -1; continue }
            if (da < 0) da = i
            if (i - da >= 4 && km(punti[da], punti[i]) >= 0.2) return punti[da].t
        }
        return null
    }
}
