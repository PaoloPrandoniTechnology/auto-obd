package org.prandoni.autoobd

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Km guidati a dongle spento. La centralina conta da sé i km dall'ultima cancellazione degli errori (PID 31, km interi) e quel
 * contatore avanza anche se l'app non ascolta: se al collegamento è più avanti del previsto, la differenza è strada non registrata.
 */
object Riallineo {
    const val DA_SEGNARE = 2.0     // sotto è l'arrotondamento: si ritocca solo il totale

    /**
     * [atteso] = dove il contatore dovrebbe essere, [c] = quello che dice. Ritorna il nuovo atteso e la correzione ai km totali.
     * Il contatore tronca: il valore vero sta tra c e c+1. Tornato indietro = errori cancellati: si riparte da lì.
     */
    fun allinea(atteso: Double?, c: Double): Pair<Double, Double> {
        if (atteso == null || c < atteso - 5) return c + 0.5 to 0.0
        val giusto = atteso.coerceIn(c, c + 1)
        return giusto to giusto - atteso
    }

    /** Litri per km degli ultimi 20 viaggi misurati, per stimare la benzina di quelli senza dongle. */
    fun litriAlKm(viaggi: List<ViaggioSalvato>) = viaggi.filter { it.tipo.isEmpty() && it.km > 1 }.take(20)
        .let { l -> if (l.isEmpty()) 0.07 else l.sumOf { it.litri } / l.sumOf { it.km } }

    /** Strada fatta senza registrazione tra l'ultimo viaggio e [fine]: una voce nell'archivio e a casa. Il totale è già corretto. */
    fun perso(ctx: Context, km: Double, fine: Long) {
        val imp = Impostazioni(ctx)
        val l = Archivio.elenco(ctx.filesDir)
        val litri = km * litriAlKm(l)
        val v = ViaggioSalvato(SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date(fine)), l.map { it.fine }.filter { it <= fine }.maxOrNull() ?: fine, fine,
            km, 0.0, 0.0, 0.0, 0, litri, litri / km * 100, 0.0, null, 0.0, null, null, null, null, tipo = "perso")
        Archivio.salva(ctx.filesDir, v, emptyList())
        // solo_archivio: per Home Assistant non è "l'ultimo viaggio", il ricevitore non lo annuncia
        Linea.riga("viaggio", mapOf("auto" to imp.autoTag, "viaggio" to v.id), mapOf("km" to km, "litri" to litri, "consumo_medio" to v.consumo,
            "durata_s" to 0.0, "km_totali" to imp.datiAuto.kmTotali, "dongle" to 0.0, "solo_archivio" to 1.0), fine)?.let { Coda.aggiungi(ctx, it) }
        imp.datiAuto.riga(imp.autoTag, System.currentTimeMillis())?.let { Coda.aggiungi(ctx, it) }
    }

    /** Km del viaggio aperto adesso: si sommano al totale solo alla fine. */
    private fun inCorso() = if (ViaggioService.attivo) DalVivo.stato.value.valori["km_viaggio"] ?: 0.0 else 0.0

    /** Quello che segnerebbe il cruscotto secondo l'app. */
    fun mostrati(imp: Impostazioni) = imp.datiAuto.kmTotali?.plus(inCorso())

    /** Impostazioni → Riallinea: [letti] sul cruscotto adesso; [segna] = la differenza diventa un viaggio non registrato. */
    fun manuale(ctx: Context, letti: Double, segna: Boolean) {
        val imp = Impostazioni(ctx)
        val diff = letti - (mostrati(imp) ?: letti)
        imposta(imp, letti)
        Diario.scrivi(ctx, "km riallineati a mano: %.0f (%+.1f)".format(Locale.ITALY, letti, diff))
        if (segna && diff >= DA_SEGNARE) perso(ctx, diff, System.currentTimeMillis())
        else imp.datiAuto.riga(imp.autoTag, System.currentTimeMillis())?.let { Coda.aggiungi(ctx, it) }
        Coda.salva(ctx); Coda.programma(ctx)
    }

    /** Il contatore dell'auto riparte dalla prossima lettura: la strada persa fin qui è già nei km scritti a mano. */
    fun imposta(imp: Impostazioni, letti: Double) {
        imp.datiAuto = imp.datiAuto.copy(kmTotali = letti - inCorso(), kmData = System.currentTimeMillis())
        imp.contatore = null
    }
}
