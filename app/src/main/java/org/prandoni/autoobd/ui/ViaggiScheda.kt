package org.prandoni.autoobd.ui

import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.em
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.prandoni.autoobd.Addebito
import org.prandoni.autoobd.Archivio
import org.prandoni.autoobd.Consumo
import org.prandoni.autoobd.Costo
import org.prandoni.autoobd.Esito
import org.prandoni.autoobd.Fattura
import org.prandoni.autoobd.MainActivity
import org.prandoni.autoobd.Pedaggi
import org.prandoni.autoobd.Punto
import org.prandoni.autoobd.Rifornimento
import org.prandoni.autoobd.Stima
import org.prandoni.autoobd.ViaggioSalvato
import org.prandoni.autoobd.ViaggioService
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos

private val giorno = SimpleDateFormat("EEEE d MMMM", Locale.ITALY)
private val nomeMese = SimpleDateFormat("MMMM", Locale.ITALY)
private val oraMin = SimpleDateFormat("HH:mm", Locale.ITALY)
private fun f1(v: Double) = "%.1f".format(Locale.ITALY, v)
private fun f0(v: Double) = "%.0f".format(Locale.ITALY, v)
private fun durata(s: Double) = (s / 60).toInt().let { m -> if (m >= 60) "%d h %02d min".format(m / 60, m % 60) else "$m min" }

/** Colore del percorso per velocità, come in Grafana: verde lento, ambra, rosso veloce. */
fun coloreVelocita(v: Double): Color = when { v < 50 -> C.verde; v < 90 -> C.ambra; else -> C.rosso }

private fun mezzanotte(c: Calendar) = c.apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
fun inizioSettimana(ora: Long = System.currentTimeMillis()) = mezzanotte(Calendar.getInstance(Locale.ITALY).apply {
    timeInMillis = ora; firstDayOfWeek = Calendar.MONDAY; set(Calendar.DAY_OF_WEEK, Calendar.MONDAY) }).timeInMillis
fun inizioMese(ora: Long = System.currentTimeMillis()) = mezzanotte(Calendar.getInstance(Locale.ITALY).apply {
    timeInMillis = ora; set(Calendar.DAY_OF_MONTH, 1) }).timeInMillis

fun inizioGiorno(ora: Long = System.currentTimeMillis()) = mezzanotte(Calendar.getInstance(Locale.ITALY).apply { timeInMillis = ora }).timeInMillis

/** Quanti giorni di calendario da [da] a [ora]: col cambio dell'ora un giorno dura 23 o 25 ore, non si divide per 24. */
fun indiceGiorno(da: Long, ora: Long): Int {
    val c = Calendar.getInstance(Locale.ITALY).apply { timeInMillis = da }
    var i = 0; while (true) { c.add(Calendar.DAY_OF_MONTH, 1); if (c.timeInMillis > ora) return i; i++ }
}

/** Km per giorno da [da] (mezzanotte) per [giorni] giorni; un viaggio conta nel giorno in cui parte. */
fun kmPerGiorno(l: List<ViaggioSalvato>, da: Long, giorni: Int): List<Double> {
    val c = Calendar.getInstance(Locale.ITALY)
    val inizi = (0..giorni).map { i -> c.timeInMillis = da; c.add(Calendar.DAY_OF_MONTH, i); c.timeInMillis }   // ora legale: giorni non tutti di 24 h
    return (0 until giorni).map { i -> l.filter { it.inizio >= inizi[i] && it.inizio < inizi[i + 1] }.sumOf { it.km } }
}

/** "Oggi", "Ieri" o "Mercoledì 16 dicembre". */
fun titoloGiorno(ms: Long, ora: Long = System.currentTimeMillis()): String {
    val oggi = mezzanotte(Calendar.getInstance(Locale.ITALY).apply { timeInMillis = ora }).timeInMillis
    val ieri = mezzanotte(Calendar.getInstance(Locale.ITALY).apply { timeInMillis = ora; add(Calendar.DAY_OF_MONTH, -1) }).timeInMillis
    return when { ms >= oggi -> "Oggi"; ms >= ieri -> "Ieri"; else -> giorno.format(Date(ms)).replaceFirstChar { it.uppercase() } }
}

@Composable
fun ViaggiScheda(a: MainActivity) {
    var elenco by remember { mutableStateOf<List<ViaggioSalvato>?>(null) }
    var aperto by remember { mutableStateOf<ViaggioSalvato?>(null) }
    var distributore by remember { mutableStateOf<String?>(null) }           // id del distributore aperto
    var ricarica by remember { mutableStateOf(0) }
    val miniature = remember { mutableStateMapOf<String, List<Punto>>() }    // percorsi sfoltiti, letti una volta sola
    val stime = remember { mutableStateMapOf<String, List<Stima>>() }        // caselli riconosciuti dal GPS, per viaggio
    var fatture by remember { mutableStateOf<List<Fattura>>(emptyList()) }
    var prezzi by remember { mutableStateOf<List<Pair<Long, Double>>>(emptyList()) }   // benzina, giorno per giorno
    var distributori by remember { mutableStateOf<Pedaggi.Distributori?>(null) }
    val lista = rememberLazyListState()          // tornando da un viaggio aperto, l'elenco resta dov'era
    val attivo = ViaggioService.attivo
    LaunchedEffect(ricarica, attivo) { elenco = withContext(Dispatchers.IO) { Archivio.elenco(a.filesDir) } }
    LaunchedEffect(elenco, Pedaggi.versione) {
        val l = elenco ?: return@LaunchedEffect
        suspend fun leggi() {
            val f = withContext(Dispatchers.IO) { Pedaggi.fatture(a) }
            prezzi = withContext(Dispatchers.IO) { Pedaggi.prezzi(a) }
            distributori = withContext(Dispatchers.IO) { Pedaggi.distributori(a) }
            if (f != fatture) { fatture = f; stime.clear() }              // prezzi nuovi: si ricalcola
            val t = Pedaggi.tariffe(f)
            stime.putAll(withContext(Dispatchers.IO) { l.filter { it.id !in stime }.associate { it.id to Pedaggi.stima(a, it, t) } })   // una volta sola, non viaggio per viaggio
        }
        leggi()                                                           // subito quello che c'è nel telefono, anche senza rete
        if (withContext(Dispatchers.IO) { try { Pedaggi.aggiorna(a) } catch (e: Exception) { false } }) leggi()
    }

    val veri = remember(elenco, fatture) { Pedaggi.perViaggio(elenco ?: emptyList(), fatture) }
    fun costo(v: ViaggioSalvato) = Costo.di(v.litri, v.fine, veri[v.id] ?: emptyList(), stime[v.id] ?: emptyList(), fatture.any { it.copre(v.fine) }, prezzi)

    distributori?.let { d -> d.elenco.find { it.id == distributore }?.let { s ->
        BackHandler { distributore = null }
        DistributoreDettaglio(a, d, s) { distributore = null }
        return
    } }
    aperto?.let { v ->
        BackHandler { aperto = null }
        Dettaglio(a, v, costo(v), veri[v.id] ?: emptyList(), stime[v.id] ?: emptyList(), fatture.any { it.copre(v.fine) }, onChiudi = { aperto = null }, onEliminato = { aperto = null; miniature.remove(v.id); ricarica++ })
        return
    }
    val l = elenco ?: return
    val mediaMese = Archivio.totali(l, inizioMese()).consumo?.let { Consumo.daL100(it) }
    LazyColumn(Modifier.fillMaxSize(), state = lista) {
        item { Titolone("Viaggi") }
        item { Riepilogo(l, ::costo) }
        item { Rifornimenti(a, distributori) }
        distributori?.takeIf { it.elenco.isNotEmpty() }?.let { item { DistributoriSezione(it) { s -> distributore = s.id } } }
        if (fatture.isNotEmpty()) item { PedaggiSezione(l, fatture, stime, veri) }
        if (l.isEmpty()) item {
            Text("Nessun viaggio salvato sul telefono. Ogni viaggio finito compare qui; quelli di prima della 2.2 sono nel cruscotto Grafana Auto.",
                color = C.tenue, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
        }
        // un gruppo per giorno: angoli tondi solo in cima e in fondo
        l.forEachIndexed { i, v ->
            val g = titoloGiorno(v.inizio)
            val primo = i == 0 || titoloGiorno(l[i - 1].inizio) != g
            val ultimo = i == l.lastIndex || titoloGiorno(l[i + 1].inizio) != g
            if (primo) item(key = "g${v.inizio}") { Titoletto(g) }
            item(key = v.id) {
                LaunchedEffect(v.id) {
                    if (v.id !in miniature) miniature[v.id] = withContext(Dispatchers.IO) {
                        Archivio.punti(a.filesDir, v.id).let { p -> p.filterIndexed { i, _ -> i % (p.size / 80 + 1) == 0 || i == p.lastIndex } }
                    }
                }
                val su = if (primo) 20.dp else 0.dp; val giu = if (ultimo) 20.dp else 0.dp
                Column(Modifier.fillMaxWidth().padding(horizontal = Rientro).clip(RoundedCornerShape(su, su, giu, giu)).background(C.scheda)) {
                    SchedaViaggio(v, miniature[v.id], mediaMese, costo(v)) { aperto = v }
                    if (!ultimo) Linea(86)
                }
            }
        }
        item { Spacer(Modifier.height(28.dp)) }
    }
}

/** Riepilogo in cima: km del periodo, media km/l e una barra per giorno (settimana o mese). */
@Composable
private fun Riepilogo(l: List<ViaggioSalvato>, costo: (ViaggioSalvato) -> Costo) {
    var mese by remember { mutableStateOf(false) }
    // cambia solo a mezzanotte: con l'app aperta oltre, settimana, mese e barra di oggi passano al giorno nuovo
    val adesso by produceState(inizioGiorno()) { while (true) { delay(30_000); value = inizioGiorno() } }
    val da = if (mese) inizioMese(adesso) else inizioSettimana(adesso)
    val giorni = if (mese) Calendar.getInstance(Locale.ITALY).apply { timeInMillis = adesso }.getActualMaximum(Calendar.DAY_OF_MONTH) else 7
    val km = remember(l, mese, da) { kmPerGiorno(l, da, giorni) }
    val t = Archivio.totali(l, da)
    val oggi = indiceGiorno(da, adesso)
    val misura = rememberTextMeasurer()
    Column(Modifier.scheda().padding(16.dp)) {
        Segmenti(listOf("Settimana", nomeMese.format(Date(adesso)).replaceFirstChar { it.uppercase() }), if (mese) 1 else 0, Modifier.fillMaxWidth()) { mese = it == 1 }
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 18.dp)) {
            Grande(f1(t.km), "km", Modifier.weight(1f), dim = 44)
            Grande(Consumo.daL100(t.consumo)?.let { f1(it) } ?: "–", "km/l", dim = 26)
        }
        Text("${t.viaggi} ${if (t.viaggi == 1) "viaggio" else "viaggi"} · ${durata(t.guidaS)} alla guida · ${f1(t.litri)} l",
            color = C.tenue, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        Costo.somma(l.filter { it.inizio >= da }.map(costo)).testo?.let { Text("Spesa $it", color = C.testo, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp)) }
        // barre: oggi in azzurro pieno, giorni passati azzurro tenue, futuri appena accennati
        val etichette = if (mese) List(giorni) { if (it % 7 == 0 || it == giorni - 1) "${it + 1}" else "" }
                        else listOf("L", "M", "M", "G", "V", "S", "D")
        Canvas(Modifier.fillMaxWidth().height(112.dp).padding(top = 18.dp)) {
            val massimo = (km.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
            val passo = size.width / giorni
            val larga = passo * if (mese) 0.62f else 0.56f
            val basso = size.height - 22.dp.toPx()
            km.forEachIndexed { i, v ->
                val x = i * passo + (passo - larga) / 2
                val h = if (v > 0) ((v / massimo) * basso).toFloat().coerceAtLeast(4.dp.toPx()) else 2.dp.toPx()
                val col = when { i == oggi -> C.azzurro; i > oggi -> C.bordo.copy(alpha = 0.5f); v > 0 -> C.azzurro.copy(alpha = 0.4f); else -> C.bordo }
                drawRoundRect(col, Offset(x, basso - h), Size(larga, h), CornerRadius(minOf(larga / 3, 5.dp.toPx())))
                if (etichette[i].isNotEmpty()) {
                    val m = misura.measure(etichette[i], TextStyle(color = if (i == oggi) C.testo else C.tenue, fontSize = 12.sp))
                    drawText(m, topLeft = Offset(i * passo + (passo - m.size.width) / 2, size.height - m.size.height))
                }
            }
        }
    }
}

@Composable
private fun Grande(v: String, u: String, m: Modifier = Modifier, dim: Int = 34) = Row(m, verticalAlignment = Alignment.Bottom) {
    Text(v, style = Cifre, color = C.testo, fontSize = dim.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.1.em)
    if (u.isNotEmpty()) Text(" $u", color = C.tenue, fontSize = (dim * 0.45f).sp, modifier = Modifier.padding(bottom = (dim * 0.12f).dp))
}

private val quando = SimpleDateFormat("d MMM HH:mm", Locale.ITALY)
private fun senzaDongle(v: ViaggioSalvato) = if (v.tipo == "gps") "senza dongle: km dal GPS, benzina stimata"
    else (if (v.inizio < v.fine) "tra il ${quando.format(Date(v.inizio))} e il ${quando.format(Date(v.fine))}" else quando.format(Date(v.fine))) + ", benzina stimata"

/** Un viaggio come scheda: miniatura del percorso, orari, durata e soste, km e km/l (verde se meglio della media del mese). */
@Composable
private fun SchedaViaggio(v: ViaggioSalvato, punti: List<Punto>?, mediaMese: Double?, costo: Costo, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(58.dp).background(C.schedaAlta, RoundedCornerShape(12.dp))) {
        if (punti != null && punti.size >= 2) Percorso(punti, emptyList(), Modifier.fillMaxSize(), sottile = true)
        else Text("–", color = C.tenue, modifier = Modifier.align(Alignment.Center))
    }
    Column(Modifier.weight(1f).padding(start = 12.dp)) {
        Text(if (v.tipo == "perso") "Non registrato" else "${oraMin.format(Date(v.inizio))} – ${oraMin.format(Date(v.fine))}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = C.testo)
        if (v.tipo.isNotEmpty()) Text(senzaDongle(v), fontSize = 13.sp, color = C.ambra)
        if (v.tipo != "perso") Text(listOfNotNull(durata(v.durataS), if (v.soste > 0) "${v.soste} ${if (v.soste == 1) "sosta" else "soste"}" else null,
            "max ${f0(v.velMax)} km/h").joinToString(" · "), fontSize = 13.sp, color = C.tenue)
        costo.testo?.let { Text(it, fontSize = 13.sp, color = if (costo.certo) C.tenue else C.ambra) }
        if (v.allarmi.isNotEmpty()) Text("${v.allarmi.size} ${if (v.allarmi.size == 1) "allarme" else "allarmi"}", fontSize = 13.sp, color = C.rosso)
    }
    Column(horizontalAlignment = Alignment.End) {
        Grande(f1(v.km), "km", dim = 22)
        Consumo.daL100(v.consumo)?.let { k ->
            Text("${f1(k)} km/l", fontSize = 13.sp, color = if (mediaMese == null || k >= mediaMese) C.verde else C.ambra)
        }
    }
}

@Composable
private fun Dettaglio(a: MainActivity, v: ViaggioSalvato, costo: Costo, addebiti: List<Addebito>, stime: List<Stima>, fatturato: Boolean, onChiudi: () -> Unit, onEliminato: () -> Unit) {
    var punti by remember { mutableStateOf<List<Punto>>(emptyList()) }
    var elimina by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var tecnici by remember { mutableStateOf(false) }
    val serbatoio = remember { org.prandoni.autoobd.Impostazioni(a).datiAuto.serbatoio }
    val segnali = remember(stime, addebiti, fatturato) { Pedaggi.segnali(stime, addebiti, fatturato) }
    LaunchedEffect(v.id) { punti = withContext(Dispatchers.IO) { Archivio.punti(a.filesDir, v.id) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clickable(role = Role.Button, onClick = onChiudi).padding(start = 6.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, tint = C.azzurro); Text("Viaggi", color = C.azzurro, fontSize = 17.sp)
            }
            Spacer(Modifier.weight(1f))
            Box {
                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Altro", tint = C.tenue) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Elimina dal telefono", color = C.rosso) }, { menu = false; elimina = true })
                }
            }
        }
        Titolone(titoloGiorno(v.inizio))
        Nota(if (v.tipo == "perso") "Non registrato, ${senzaDongle(v)}" else "${oraMin.format(Date(v.inizio))} – ${oraMin.format(Date(v.fine))}" + if (v.tipo == "gps") " · ${senzaDongle(v)}" else "",
            Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp))
        // mappa grande in cima
        Box(Modifier.scheda().height(300.dp)) {
            if (punti.size < 2) Text(if (v.tipo == "perso") "Strada fatta senza registrazione: ci sono solo i km." else "Percorso non registrato (GPS spento o viaggio troppo breve).", color = C.tenue, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.Center).padding(20.dp))
            else MappaViaggio(punti, v.luoghiSoste, segnali, Modifier.fillMaxSize())
        }
        if (punti.size >= 2) Row(Modifier.padding(start = 20.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Legenda(C.testo, "partenza"); Legenda(C.azzurro, "arrivo")
            Legenda(C.verde, "< 50"); Legenda(C.ambra, "50–90"); Legenda(C.rosso, "> 90")
            if (v.luoghiSoste.isNotEmpty()) Legenda(Color(0xFFFFEB3B), "soste")
        }
        if (punti.size >= 2 && segnali.isNotEmpty()) Row(Modifier.padding(start = 20.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            segnali.map { it.esito }.distinct().forEach { Legenda(coloreEsito(it), when (it) { Esito.DA_CONFERMARE -> "casello da confermare"
                Esito.CONFERMATO -> "casello in fattura"; Esito.NON_IN_FATTURA -> "casello non in fattura" }) }
        }
        // tre numeri chiave
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chiave("Distanza", f1(v.km), "km", Modifier.weight(1f))
            Chiave("Durata", durata(v.durataS), "", Modifier.weight(1f))
            Chiave("Consumo", Consumo.daL100(v.consumo)?.let { f1(it) } ?: "–", "km/l", Modifier.weight(1f))
        }
        if (costo.testo != null) CostoDelViaggio(costo, v.litri, addebiti, stime, segnali, fatturato)
        if (punti.size >= 2) Sezione("Velocità") { GraficoVelocita(punti, v.velMedia, Modifier.fillMaxWidth().height(170.dp)) }
        Sezione("Il viaggio") {
            Coppia("Alla guida", durata(v.guidaS), "Soste", if (v.soste == 0) "nessuna" else "${v.soste} · ${durata(v.sostaS)}")
            Coppia("Velocità media", v.velMedia?.let { "${f0(it)} km/h" } ?: "–", "Velocità massima", "${f0(v.velMax)} km/h")
            Coppia("Benzina usata", "${f1(v.litri)} l (stima)", "Carburante",
                listOf(v.carbInizio, v.carbFine).joinToString(" → ") { it?.let { x -> f0(x) + " %" } ?: "–" } +
                    (v.carbFine?.let { "\n" + f0(it * serbatoio / 100) + " l nel serbatoio" } ?: ""))
            Apri(if (tecnici) "Nascondi i dati tecnici" else "Mostra i dati tecnici") { tecnici = !tecnici }
            if (tecnici) {
                Coppia("Giri massimi", if (v.giriMax > 0) f0(v.giriMax) else "–", "Liquido massimo", v.tempMax?.let { "${f0(it)} °C" } ?: "–")
                Coppia("Tensione minima", v.tensMin?.let { "${f1(it)} V" } ?: "–", "Punti GPS", "${punti.size}")
            }
        }
        if (v.allarmi.isNotEmpty()) Sezione("Allarmi") { v.allarmi.forEach { Text(it, color = C.rosso, fontSize = 14.sp) } }
        if (punti.size >= 2) PulsanteTenue("Apri in Google Maps", Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 28.dp)) {
            val p = punti.first(); val q = punti.last()
            a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(
                "https://www.google.com/maps/dir/?api=1&origin=${p.lat},${p.lon}&destination=${q.lat},${q.lon}&travelmode=driving")))
        }
    }
    if (elimina) AlertDialog({ elimina = false }, title = { Text("Eliminare il viaggio dal telefono?") },
        text = { Text("Lo togli solo da qui: i dati inviati a casa restano nel cruscotto Grafana.") },
        confirmButton = { TextButton({ Archivio.elimina(a.filesDir, v.id); elimina = false; onEliminato() }) { Text("Elimina", color = C.rosso) } },
        dismissButton = { TextButton({ elimina = false }) { Text("Annulla") } })
}

/** Scheda di un distributore: dov'è (mappa, Google Maps e Street View), quanto costa oggi, quanto rende la sua benzina,
 *  e i rifornimenti fatti lì con i km fatti dopo ognuno. Nome, gestore e prezzi dal Ministero (Osservaprezzi carburanti). */
@Composable
private fun DistributoreDettaglio(a: MainActivity, d: Pedaggi.Distributori, s: Pedaggi.Distributore, onChiudi: () -> Unit) {
    val qui = remember(s.id) { Rifornimento.elenco(a.filesDir).filter { d.perRifornimento[it.ms]?.id == s.id } }
    fun n(v: Double, c: Int) = "%.${c}f".format(Locale.ITALY, v)
    fun giorno(iso: String?) = iso?.take(10)?.split("-")?.takeIf { it.size == 3 }?.let { (_, m, g) -> g.toIntOrNull()?.let { gg -> m.toIntOrNull()?.let { "$gg/$it" } } }
    fun apri(u: String) = try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } catch (e: Exception) { a.avviso("Manca un'app per aprirlo") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.clickable(role = Role.Button, onClick = onChiudi).padding(start = 10.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, tint = C.azzurro); Text("Viaggi", color = C.azzurro, fontSize = 17.sp)
        }
        Titolone(s.nome)
        Nota(listOfNotNull(listOf(s.indirizzo, s.comune).filter { it.isNotBlank() }.joinToString(", "),
            if (s.tipo == "Autostradale") "in autostrada" else null,
            s.gestore.ifBlank { null }?.let { "gestore " + it.lowercase().split(" ").joinToString(" ") { w -> w.replaceFirstChar(Char::titlecase) } })
            .joinToString(" · "), Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp))
        if (s.lat != null && s.lon != null) {
            Box(Modifier.scheda().height(240.dp)) { MappaPunto(s.lat, s.lon, Modifier.fillMaxSize()) }
            // foto, orari e recensioni stanno in Google Maps: si apre lì (una foto dentro l'app vorrebbe una chiave a pagamento di Google); Street View si apre sul punto, girato a caso
            val cerca = Uri.encode("${if (s.nome == "Pompa bianca") "distributore" else s.nome} ${s.indirizzo} ${s.comune}")
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PulsanteTenue("Google Maps", Modifier.weight(1f)) { apri("https://www.google.com/maps/search/?api=1&query=$cerca") }
                PulsanteTenue("Street View", Modifier.weight(1f)) { apri("https://www.google.com/maps/@?api=1&map_action=pano&viewpoint=${s.lat},${s.lon}") }
            }
        }
        // litri e spesa solo se tutti i rifornimenti fatti qui sono ancora nel telefono: se no sarebbero conti a metà
        val tutti = qui.size >= s.rifornimenti
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chiave("Rifornimenti", "${maxOf(qui.size, s.rifornimenti)}", "", Modifier.weight(1f))
            Chiave("Litri", if (tutti) n(qui.sumOf { it.litri }, 1) else "–", if (tutti) "l" else "", Modifier.weight(1f))
            Chiave("Spesa", if (tutti) n(qui.sumOf { it.euro }, 2) else "–", if (tutti) "€" else "", Modifier.weight(1f))
        }
        Sezione("Prezzo della benzina") {
            val zona = d.zona
            fun colore(p: Double) = when { zona == null -> C.testo; p <= zona - 0.01 -> C.verde; p >= zona + 0.01 -> C.rosso; else -> C.testo }
            s.oggiSelf?.let { RigaValore("Qui, self", "${n(it, 3)} €/l", colore(it), giorno(s.oggiGiorno)?.let { g -> "comunicato dal distributore il $g" }) }
            s.oggiServito?.let { RigaValore("Qui, servito", "${n(it, 3)} €/l", sotto = "con il benzinaio") }
            if (s.oggiSelf == null && s.oggiServito == null) Nota("Il Ministero non ha il prezzo di oggi per questo distributore.")
            zona?.let { RigaValore("Media vicino a casa", "${n(it, 3)} €/l", sotto = listOfNotNull(d.italia?.let { i -> "Italia ${n(i, 3)} €/l" },
                giorno(d.zonaGiorno)?.let { g -> "self, listino del $g" }).joinToString(" · ")) }
            s.prezzo?.let { RigaValore("Pagato da te, in media", "${n(it, 3)} €/l") }
        }
        Sezione("Resa della sua benzina") {
            RigaValore("Km fatti con la sua benzina", "${n(s.km, 0)} km", sotto = "dai rifornimenti fatti qui fino a quello dopo")
            RigaValore("Consumo", s.kmL?.let { "${n(it, 1)} km/l" } ?: "–",
                when { s.scarto == null -> C.testo; s.scarto <= -5 -> C.rosso; s.scarto >= 5 -> C.verde; else -> C.testo },
                listOfNotNull(d.media?.let { "media di tutti i distributori ${n(it, 1)} km/l" },
                    s.scarto?.let { "%+.0f %%".format(Locale.ITALY, it) } ?: "il confronto conta da 300 km").joinToString(" · "))
            s.kmLPieno?.let { RigaValore("Dal pieno al pieno", "${n(it, 1)} km/l", C.verde, if (s.pieni == 1) "1 pieno misurato" else "${s.pieni} pieni misurati") }
        }
        Sezione("Rifornimenti fatti qui") {
            if (qui.isEmpty()) Nota("I rifornimenti fatti qui non sono più in questo telefono.")
            var aperto by remember { mutableStateOf<Rifornimento?>(null) }
            aperto?.let { r -> RifornimentoDettaglio(a, r, s) { aperto = null } }
            qui.forEachIndexed { i, r ->
                if (i > 0) Linea(0)
                Row(Modifier.clickable { aperto = r }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.ITALY).format(Date(r.ms)).replaceFirstChar(Char::titlecase)}${if (r.pieno) " · pieno" else ""}",
                            color = C.testo, fontSize = 16.sp)
                        Text("${n(r.litri, 2)} l · ${n(r.prezzo, 3)} €/l", color = C.tenue, fontSize = 13.sp)
                        d.dopo[r.ms]?.let { (km, kmL) -> Text(if (km < 1) "nessun viaggio col dongle dopo" else "poi ${n(km, 0)} km" + (kmL?.let { " a ${n(it, 1)} km/l" } ?: ""),
                            color = C.tenue, fontSize = 13.sp) }
                        r.pp?.let { Text("dal pieno prima: ${n(it.km, 0)} km · ${n(it.kmL, 1)} km/l veri", color = C.verde, fontSize = 13.sp) }
                    }
                    Text("${n(r.euro, 2)} €", style = Cifre, color = C.testo, fontSize = 17.sp)
                }
            }
        }
        Nota("Nome, gestore e prezzi di oggi: Ministero delle Imprese (Osservaprezzi carburanti). Foto, orari e recensioni: in Google Maps.",
            Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp))
    }
}

@Composable
private fun Chiave(titolo: String, valore: String, unita: String, m: Modifier) = Column(
    m.background(C.scheda, RoundedCornerShape(16.dp)).padding(14.dp)) {
    Text(titolo, color = C.tenue, fontSize = 13.sp)
    Grande(valore, unita, dim = if (valore.length > 6) 17 else 24)
}

@Composable
private fun Coppia(e1: String, v1: String, e2: String, v2: String) = Row(Modifier.fillMaxWidth()) {
    for ((e, v) in listOf(e1 to v1, e2 to v2)) Column(Modifier.weight(1f)) {
        Text(e, color = C.tenue, fontSize = 13.sp); Text(v, color = C.testo, style = Cifre, fontSize = 17.sp, lineHeight = 1.3.em)
    }
}

@Composable
private fun Legenda(c: Color, t: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(8.dp).background(c, CircleShape)); Text(" $t", color = C.tenue, fontSize = 12.sp)
}

/** Forma del percorso senza mappa sotto: lat/lon in metri locali, adattati al riquadro mantenendo le proporzioni. */
@Composable
private fun Percorso(p: List<Punto>, soste: List<Punto>, m: Modifier, sottile: Boolean = false) = Canvas(m) {
    val lat0 = p.map { it.lat }.average()
    val k = cos(Math.toRadians(lat0))
    fun xy(q: Punto) = q.lon * k to q.lat
    val xs = p.map { xy(it).first }; val ys = p.map { xy(it).second }
    val minX = xs.min(); val maxX = xs.max(); val minY = ys.min(); val maxY = ys.max()
    val bordo = (if (sottile) 9 else 22).dp.toPx()
    val scala = minOf((size.width - 2 * bordo) / (maxX - minX).coerceAtLeast(1e-6), (size.height - 2 * bordo) / (maxY - minY).coerceAtLeast(1e-6))
    val ox = (size.width - (maxX - minX) * scala) / 2; val oy = (size.height - (maxY - minY) * scala) / 2
    fun pt(q: Punto) = xy(q).let { (x, y) -> Offset((ox + (x - minX) * scala).toFloat(), (size.height - oy - (y - minY) * scala).toFloat()) }
    val spessore = (if (sottile) 2.5f else 4.5f).dp.toPx()
    // alone scuro sotto la linea: il percorso si stacca dal fondo
    if (!sottile) for (i in 1 until p.size) drawLine(Color.Black.copy(alpha = 0.45f), pt(p[i - 1]), pt(p[i]), spessore * 2.2f, StrokeCap.Round)
    for (i in 1 until p.size) drawLine(coloreVelocita(p[i].vel), pt(p[i - 1]), pt(p[i]), spessore, StrokeCap.Round)
    soste.forEach { s -> val c = pt(s); val l = 6.dp.toPx(); drawRect(Color(0xFFFFEB3B), Offset(c.x - l, c.y - l), Size(2 * l, 2 * l)) }
    val r = (if (sottile) 3.5f else 7f).dp.toPx()
    drawCircle(C.testo, r, pt(p.first())); drawCircle(C.fondo, r * 0.45f, pt(p.first()))
    drawCircle(C.azzurro, r * 1.15f, pt(p.last())); drawCircle(Color.White, r * 0.45f, pt(p.last()))
}

/** Velocità nel tempo, con le righe a 50/90/130, la media tratteggiata e gli orari sotto. */
@Composable
private fun GraficoVelocita(p: List<Punto>, media: Double?, m: Modifier) {
    val misura = rememberTextMeasurer()
    val massima = maxOf(60.0, p.maxOf { it.vel } * 1.1)
    Canvas(m) {
        val sx = 30.dp.toPx(); val sotto = 16.dp.toPx()
        val w = size.width - sx; val h = size.height - sotto
        val t0 = p.first().t; val t1 = p.last().t.coerceAtLeast(t0 + 1)
        fun y(v: Double) = h - (v / massima).toFloat() * h
        fun o(q: Punto) = Offset(sx + ((q.t - t0).toFloat() / (t1 - t0)) * w, y(q.vel))
        val st = TextStyle(color = C.tenue, fontSize = 10.sp)
        for (lim in listOf(0.0, 50.0, 90.0, 130.0)) if (lim < massima) {
            drawLine(C.bordo, Offset(sx, y(lim)), Offset(size.width, y(lim)), 1.dp.toPx())
            val t = misura.measure(f0(lim), st); drawText(t, topLeft = Offset(sx - t.size.width - 4.dp.toPx(), y(lim) - t.size.height / 2))
        }
        val linea = Path().apply { moveTo(o(p.first()).x, o(p.first()).y); p.drop(1).forEach { lineTo(o(it).x, o(it).y) } }
        val area = Path().apply { addPath(linea); lineTo(o(p.last()).x, h); lineTo(sx, h); close() }
        drawPath(area, Brush.verticalGradient(listOf(C.azzurro.copy(alpha = 0.35f), Color.Transparent), 0f, h))
        drawPath(linea, C.azzurro, style = Stroke(2.dp.toPx()))
        media?.let {
            drawLine(C.ambra, Offset(sx, y(it)), Offset(size.width, y(it)), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
            val t = misura.measure("media ${f0(it)}", TextStyle(color = C.ambra, fontSize = 10.sp))
            val tl = Offset(size.width - t.size.width - 4.dp.toPx(), y(it) - t.size.height / 2)
            drawRoundRect(C.scheda, tl - Offset(4.dp.toPx(), 1.dp.toPx()), Size(t.size.width + 8.dp.toPx(), t.size.height + 2.dp.toPx()), CornerRadius(6.dp.toPx()))
            drawText(t, topLeft = tl)
        }
        listOf(0f to t0, 0.5f to (t0 + t1) / 2, 1f to t1).forEach { (f, t) ->
            val m2 = misura.measure(oraMin.format(Date(t)), st)
            drawText(m2, topLeft = Offset((sx + f * w - m2.size.width * f).coerceAtLeast(sx), size.height - m2.size.height))
        }
    }
}
