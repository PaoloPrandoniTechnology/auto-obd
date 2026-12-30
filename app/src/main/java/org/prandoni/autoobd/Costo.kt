package org.prandoni.autoobd

import java.util.Locale

/**
 * Quanto costa un viaggio: benzina (litri stimati × prezzo del giorno) e pedaggi, dalla fattura o ([certo] = false) dal GPS.
 * Stessa regola del server, che fa gli stessi conti per Home Assistant e Grafana.
 */
data class Costo(val benzina: Double?, val pedaggi: Double, val certo: Boolean, val ignoti: Int) {
    val totale get() = (benzina ?: 0.0) + pedaggi
    private val conPedaggi get() = pedaggi > 0 || ignoti > 0
    private val parziale get() = listOfNotNull(if (pedaggi > 0) (if (certo) "" else "~") + n(pedaggi) else null,
        when (ignoti) { 0 -> null; 1 -> "casello senza prezzo"; else -> "$ignoti caselli senza prezzo" }).joinToString(" + ")

    /** "~3,62 € (benzina 2,42 + pedaggi ~1,20)", "0,97 € di benzina", "pedaggi ~1,20 € + casello senza prezzo", null se non si sa niente. */
    val testo: String? get() = when {
        !conPedaggi -> benzina?.let { n(it) + " € di benzina" }
        benzina == null -> "pedaggi " + parziale.replaceFirst(n(pedaggi), n(pedaggi) + " €")
        else -> "${if (certo) "" else "~"}${n(totale)} € (benzina ${n(benzina)} + pedaggi $parziale)"
    }

    companion object {
        private fun n(x: Double) = "%.2f".format(Locale.ITALY, x)

        /** Prezzo dell'ultimo giorno noto prima della fine del viaggio, o il primo che c'è. [prezzi]: (ms, €/l) in ordine. */
        fun alLitro(fine: Long, prezzi: List<Pair<Long, Double>>) = (prezzi.lastOrNull { it.first <= fine } ?: prezzi.firstOrNull())?.second

        fun di(litri: Double, fine: Long, addebiti: List<Addebito>, stime: List<Stima>, fatturato: Boolean, prezzi: List<Pair<Long, Double>>): Costo {
            val b = alLitro(fine, prezzi)?.let { it * litri }
            return when {
                addebiti.isNotEmpty() -> Costo(b, addebiti.sumOf { it.euro }, true, 0)
                stime.isEmpty() || fatturato -> Costo(b, 0.0, true, 0)
                else -> Costo(b, stime.sumOf { it.euro ?: 0.0 }, false, stime.count { it.euro == null })
            }
        }

        fun somma(l: List<Costo>) = Costo(l.mapNotNull { it.benzina }.takeIf { it.isNotEmpty() }?.sum(), l.sumOf { it.pedaggi }, l.all { it.certo }, l.sumOf { it.ignoti })
    }
}

enum class Esito { DA_CONFERMARE, CONFERMATO, NON_IN_FATTURA }

/** Un casello da segnare sulla mappa; [euro] manca all'entrata (si paga all'uscita) e dove non si sa il prezzo. */
data class Segnale(val ms: Long, val varco: Varco, val entrata: Boolean, val euro: Double?, val esito: Esito) {
    val etichetta get() = when { entrata -> "entrata"; euro == null -> "? €"
        else -> (if (esito == Esito.CONFERMATO) "" else "~") + "%.2f €".format(Locale.ITALY, euro) }
}
