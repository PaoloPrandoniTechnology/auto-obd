package org.prandoni.autoobd.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.prandoni.autoobd.Addebito
import org.prandoni.autoobd.Fattura
import org.prandoni.autoobd.Costo
import org.prandoni.autoobd.Esito
import org.prandoni.autoobd.Segnale
import org.prandoni.autoobd.Stima
import org.prandoni.autoobd.ViaggioSalvato
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val giornoOra = SimpleDateFormat("d MMM HH:mm", Locale.ITALY)
private val giornoBreve = SimpleDateFormat("d MMM", Locale.ITALY)
private fun data(d: String) = try { giornoBreve.format(SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(d)!!) } catch (e: Exception) { d }   // formato nuovo del server: si mostra com'è
fun euro(x: Double) = "%.2f €".format(Locale.ITALY, x)

@Composable
private fun Riga(sinistra: String, destra: String, colore: Color = C.testo) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(sinistra, color = C.testo, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(end = 10.dp))
    Text(destra, style = Cifre, color = colore, fontSize = 15.sp)
}

/** Pedaggi della Golf nella scheda Viaggi: fatture UnipolMove (costo vero) e caselli visti dal GPS dopo l'ultima fattura. */
@Composable
fun PedaggiSezione(viaggi: List<ViaggioSalvato>, fatture: List<Fattura>, stime: Map<String, List<Stima>>, veri: Map<String, List<Addebito>>) = Sezione("Pedaggi") {
    var aperto by remember { mutableStateOf(false) }
    val ultima = fatture.last()
    val inizioAnno = Calendar.getInstance(Locale.ITALY).apply { clear(); set(Calendar.getInstance().get(Calendar.YEAR), 0, 1) }.timeInMillis
    val attesa = viaggi.filter { v -> fatture.none { it.copre(v.fine) } }.flatMap { stime[it.id] ?: emptyList() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
        Column { Text("Quest'anno, da fattura", color = C.tenue, fontSize = 13.sp)
            Text(euro(fatture.flatMap { it.golf }.filter { it.ms >= inizioAnno }.sumOf { it.euro }), style = Cifre, color = C.testo, fontSize = 24.sp) }
        Column(horizontalAlignment = Alignment.End) { Text("Da confermare", color = C.tenue, fontSize = 13.sp)
            Text(if (attesa.isEmpty()) "–" else "~" + euro(attesa.sumOf { it.euro ?: 0.0 }), style = Cifre, color = C.ambra, fontSize = 18.sp) }
    }
    val ignoti = attesa.count { it.euro == null }
    if (ignoti > 0) Text("$ignoti ${if (ignoti == 1) "casello" else "caselli"} senza prezzo: lo dirà la fattura.", color = C.tenue, fontSize = 14.sp)
    Text("Ultima fattura: ${data(ultima.dal)} – ${data(ultima.al)}, ${euro(ultima.totaleGolf)}. Per caricarne una: aprila nel lettore PDF, Condividi → Auto OBD.",
        color = C.tenue, fontSize = 14.sp)
    Apri(if (aperto) "Nascondi fatture e passaggi" else "Mostra fatture e passaggi") { aperto = !aperto }
    if (aperto) {
        fatture.reversed().forEach { Riga("${data(it.dal)} – ${data(it.al)} ${it.al.take(4)}", euro(it.totaleGolf)) }
        Text("Passaggi dell'ultima fattura", color = C.tenue, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        val primo = viaggi.minOfOrNull { it.inizio } ?: Long.MAX_VALUE
        val abbinati = veri.values.flatten().toSet()
        ultima.golf.sortedByDescending { it.ms }.forEach { x ->
            // addebito in un periodo in cui l'app registrava già, ma senza un viaggio a quell'ora: da controllare
            val strano = x.ms > primo && x !in abbinati
            Riga("${giornoOra.format(Date(x.ms))} · ${x.tratta}${if (strano) "\nnessun viaggio registrato a quest'ora" else ""}", euro(x.euro),
                if (strano) C.rosso else C.testo)
        }
    }
}

/** Nel dettaglio di un viaggio: benzina, pedaggi (veri se c'è la fattura, se no i caselli riconosciuti dal GPS) e totale. */
@Composable
fun CostoDelViaggio(costo: Costo, litri: Double, addebiti: List<Addebito>, stime: List<Stima>, segnali: List<Segnale>, fatturato: Boolean) = Sezione("Costo del viaggio") {
    costo.benzina?.let { Riga("Benzina · %.2f l a %.3f €/l".format(Locale.ITALY, litri, if (litri > 0) it / litri else 0.0), euro(it)) }
    if (addebiti.isNotEmpty()) addebiti.forEach { Riga("Pedaggio ${it.tratta}", euro(it.euro), C.verde) }
    else stime.forEach { Riga("Pedaggio ${it.tratta}", it.euro?.let { e -> "~" + euro(e) } ?: "?", if (fatturato) C.rosso else C.ambra) }
    if (addebiti.isNotEmpty() || stime.isNotEmpty()) {
        Riga("Totale", (if (costo.certo) "" else "~") + euro(costo.totale))
        val persi = segnali.filter { it.esito == Esito.NON_IN_FATTURA && !it.entrata }
        Text(when {
            addebiti.isNotEmpty() && persi.isEmpty() -> "Pedaggi confermati dalla fattura."
            addebiti.isNotEmpty() -> "Pedaggi dalla fattura. Il GPS ha visto anche ${persi.joinToString { it.varco.nome }}, che in fattura non c'è."
            fatturato -> "La fattura di questo periodo non ha questi passaggi: possono arrivare con la prossima, per ora non contano nel totale."
            else -> "Pedaggi da confermare: riconosciuti dal GPS, col prezzo dell'ultima volta. Il costo vero arriva con la fattura."
        }, color = C.tenue, fontSize = 14.sp)
    }
}
