package org.prandoni.autoobd.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.prandoni.autoobd.Archivio
import org.prandoni.autoobd.Coda
import org.prandoni.autoobd.DatiAuto
import org.prandoni.autoobd.Diario
import org.prandoni.autoobd.Impostazioni
import org.prandoni.autoobd.Linea
import org.prandoni.autoobd.MainActivity
import org.prandoni.autoobd.Riallineo
import org.prandoni.autoobd.Pedaggi
import org.prandoni.autoobd.Rifornimento
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val quando = SimpleDateFormat("d MMM HH:mm", Locale.ITALY)
private val oraMinuti = SimpleDateFormat("HH:mm", Locale.ITALY)
private fun n(v: Double?, cifre: Int) = v?.let { "%.${cifre}f".format(Locale.ITALY, it) } ?: ""

/** Pulsante "Ho fatto benzina" e ultimi rifornimenti, in cima alla scheda Viaggi. */
@Composable
fun Rifornimenti(a: MainActivity, distributori: Pedaggi.Distributori? = null) {
    var elenco by remember { mutableStateOf(Rifornimento.elenco(a.filesDir)) }
    var scelta by remember { mutableStateOf(false) }          // foglio foto / a mano
    var attesa by remember { mutableStateOf(false) }          // la foto è a casa da Claude
    var bozza by remember { mutableStateOf<Bozza?>(null) }    // schermata di conferma
    var annulla by remember { mutableStateOf<Rifornimento?>(null) }
    var foto by remember { mutableStateOf<ByteArray?>(null) }   // la foto letta, si salva col rifornimento
    var aperto by remember { mutableStateOf<Rifornimento?>(null) }
    val imp = remember { Impostazioni(a) }

    /** Salvataggio e conti che ne dipendono, fuori dal disegno dello schermo: poi l'elenco si ricarica. */
    fun inDisparte(fai: () -> Unit) = Thread {
        try { synchronized(Rifornimento) { fai() } } catch (e: Exception) { Diario.scrivi(a, "rifornimento: $e") }
        a.runOnUiThread { elenco = Rifornimento.elenco(a.filesDir) }
    }.start()

    fun leggi(jpeg: ByteArray) {
        foto = jpeg; attesa = true
        Thread {
            val (l, errore) = try { Rifornimento.leggiFoto(imp.url, imp.token, jpeg) to null } catch (e: Exception) { null to perche(e) }
            a.runOnUiThread {
                attesa = false
                bozza = if (l == null) Bozza(fonte = "foto", dubbi = "$errore Scrivi i numeri a mano.")
                else Bozza(n(l.litri, 2), n(l.euro, 2), n(l.prezzo, 3), fonte = "foto", dubbi = l.dubbi)
            }
        }.start()
    }
    // foto arrivata dopo che Android aveva chiuso l'app mentre c'era la fotocamera
    val orfana = a.fotoOrfana.value
    LaunchedEffect(orfana) { if (orfana != null) { a.fotoOrfana.value = null; leggi(orfana) } }

    Sezione("Rifornimenti") {
        // in evidenza: spesa del mese, prezzo medio e l'ultimo consumo vero dal pieno al pieno
        val mese = elenco.filter { it.ms >= inizioMese() }
        if (mese.isNotEmpty()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
            Column { Text("Questo mese", color = C.tenue, fontSize = 13.sp)
                Text("${n(mese.sumOf { it.euro }, 2)} €", style = Cifre, color = C.testo, fontSize = 24.sp) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("Prezzo medio", color = C.tenue, fontSize = 13.sp)
                Text("${n(mese.sumOf { it.euro } / mese.sumOf { it.litri }.coerceAtLeast(0.01), 3)} €/l", style = Cifre, color = C.testo, fontSize = 18.sp) }
            elenco.firstNotNullOfOrNull { it.pp }?.let { p -> Column(horizontalAlignment = Alignment.End) {
                Text("Consumo vero", color = C.tenue, fontSize = 13.sp)
                Text("${n(p.kmL, 1)} km/l", style = Cifre, color = C.verde, fontSize = 18.sp) } }
        }
        Pulsante("Ho fatto benzina", icona = Icone.pompa) { scelta = true }
        elenco.take(10).forEachIndexed { i, r ->
            if (i > 0) Linea(0)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { aperto = r }) {
                    Text("${quando.format(Date(r.ms))}${if (r.pieno) " · pieno" else ""}", color = C.testo, fontSize = 16.sp)
                    r.pp?.let { Text("dal pieno prima: ${n(it.km, 0)} km · ${n(it.kmL, 1)} km/l veri", color = C.verde, fontSize = 13.sp) }
                    Text("${n(r.litri, 2)} l · ${n(r.prezzo, 3)} €/l", color = C.tenue, fontSize = 13.sp)
                    distributori?.perRifornimento?.get(r.ms)?.let { Text("${it.nome}, ${it.comune}", color = C.tenue, fontSize = 13.sp) }
                }
                Text("${n(r.euro, 2)} €", style = Cifre, color = C.testo, fontSize = 17.sp)
                if (i == 0) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Modifica o annulla", tint = C.tenue) }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Modifica") }, { menu = false; bozza = Bozza.da(r) })
                            DropdownMenuItem({ Text("Annulla rifornimento", color = C.rosso) }, { menu = false; annulla = r })
                        }
                    }
                }
            }
        }
    }

    if (scelta) AlertDialog({ scelta = false }, title = { Text("Ho fatto benzina") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Pulsante("Fotografa il distributore", icona = Icone.fotocamera) {
                scelta = false
                a.fotografa { jpeg -> if (jpeg != null) leggi(jpeg) }
            }
            PulsanteTenue("Inserisci a mano") { scelta = false; foto = null; bozza = Bozza(fonte = "mano") }
            Text("La foto va a casa e la legge Claude: poi controlli i numeri prima di salvare. Resta nel telefono: toccando il rifornimento la rivedi.", color = C.tenue, fontSize = 14.sp)
        }
    }, confirmButton = { TextButton({ scelta = false }) { Text("Chiudi") } })

    if (attesa) AlertDialog({}, title = { Text("Leggo la foto…") }, text = {
        Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(); Text("  pochi secondi", color = C.tenue) }
    }, confirmButton = {})

    bozza?.let { b -> Conferma(b, onChiudi = { bozza = null; foto = null }) { litri, euro, prezzo, pieno, alle ->
        val adesso = kotlin.math.abs(System.currentTimeMillis() - alle) < 10 * 60_000L
        val pos = if (b.ms == null && adesso) a.ultimaPosizione() else null
        val jpeg = foto
        bozza = null; foto = null
        inDisparte {
            val dir = a.filesDir
            val vecchio = Rifornimento.elenco(dir).firstOrNull { it.ms == b.ms }
            val r = vecchio?.copy(litri = litri, euro = euro, prezzo = prezzo, pieno = pieno)
                ?: if (adesso) Rifornimento(System.currentTimeMillis(), litri, euro, prezzo, pieno, b.fonte, imp.ultimoCarburante,
                    imp.datiAuto.kmTotali, pos?.latitude, pos?.longitude)
                else Archivio.elenco(dir).let { v ->     // scritto dopo: posto e km di quell'ora, dai viaggi
                    val p = Rifornimento.posizioneAlle(v, { Archivio.punti(dir, it.id) }, alle)
                    Rifornimento(alle, litri, euro, prezzo, pieno, b.fonte, null, Rifornimento.kmAlle(imp.datiAuto.kmTotali, v, alle), p?.lat, p?.lon)
                }
            jpeg?.let { j -> try { Rifornimento.foto(a, r.ms).writeBytes(j) } catch (e: Exception) { Diario.scrivi(a, "foto del rifornimento non salvata: $e") } }
            registra(a, imp, r)
        }
        a.avviso("Rifornimento salvato")
    } }

    annulla?.let { r ->
        AlertDialog({ annulla = null }, title = { Text("Annullare il rifornimento?") },
            text = { Text("${quando.format(Date(r.ms))} · ${n(r.euro, 2)} €. Sparisce anche da Grafana e Home Assistant.") },
            confirmButton = { TextButton({ annulla = null; inDisparte { registra(a, imp, r.copy(annullato = true)); Rifornimento.foto(a, r.ms).delete() } }) { Text("Annulla rifornimento", color = C.rosso) } },
            dismissButton = { TextButton({ annulla = null }) { Text("Tieni") } })
    }

    aperto?.let { r -> RifornimentoDettaglio(a, r, distributori?.perRifornimento?.get(r.ms)) { aperto = null } }
}

/** Perché la foto non è stata letta, in parole che dicono cosa fare. */
private fun perche(e: Exception): String {
    val codice = Regex("risposta (\\d+)").find(e.message ?: "")?.groupValues?.get(1)?.toInt()
    return when {
        codice == 401 || codice == 403 -> "Casa non accetta il token: controllalo in Impostazioni, Invio a casa."
        codice != null -> "Il server di casa non ha letto la foto (errore $codice)."
        e is java.net.SocketTimeoutException -> "Casa non ha risposto in tempo."
        else -> "Casa non raggiungibile: controlla la rete."
    }
}

/**
 * Salva il rifornimento e rifà i conti che ne dipendono: consumo dal pieno al pieno di questo e del pieno dopo, litri dei viaggi
 * senza dongle in quei tratti. Manda tutto a casa. Lavora sui file: chiamarla fuori dal disegno dello schermo.
 */
private fun registra(a: MainActivity, imp: Impostazioni, nuovo: Rifornimento) {
    val dir = a.filesDir; val viaggi = Archivio.elenco(dir)
    Rifornimento.salva(dir, nuovo)
    val (rif, cambiati) = Rifornimento.ricalcola(nuovo.ms, Rifornimento.elenco(dir), viaggi, { Archivio.punti(dir, it.id) }, Riallineo.litriAlKm(viaggi))
    rif.forEach { Rifornimento.salva(dir, it) }
    cambiati.forEach { v ->
        Archivio.salva(dir, v, Archivio.punti(dir, v.id))
        Linea.riga("viaggio", mapOf("auto" to imp.autoTag, "viaggio" to v.id), mapOf("litri" to v.litri, "consumo_medio" to v.consumo, "solo_archivio" to 1.0), v.fine)?.let { Coda.aggiungi(a, it) }
    }
    (listOf(rif.firstOrNull { it.ms == nuovo.ms } ?: nuovo) + rif.filter { it.ms != nuovo.ms }).forEach { r -> r.riga(imp.autoTag)?.let { Coda.aggiungi(a, it) } }
    Coda.salva(a); Coda.programma(a)
}

/** Un rifornimento rivisto: la foto del display letta da Claude (il centro, toccandola intera), i numeri e il distributore. */
@Composable
fun RifornimentoDettaglio(a: MainActivity, r: Rifornimento, distributore: Pedaggi.Distributore?, onChiudi: () -> Unit) {
    val file = remember(r.ms) { Rifornimento.foto(a, r.ms).takeIf { it.exists() } }
    // a metà grandezza (800 px): basta per lo schermo e pesa un quarto in memoria
    val foto by produceState<ImageBitmap?>(null, file) {
        value = file?.let { f -> withContext(Dispatchers.IO) { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap() } }
    }
    var intera by remember { mutableStateOf(false) }
    AlertDialog(onChiudi, title = { Text("${quando.format(Date(r.ms))}${if (r.pieno) " · pieno" else ""}") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val f = foto
            if (f != null) {
                Image(f, "Foto del distributore", Modifier.fillMaxWidth().aspectRatio(if (intera) f.width / f.height.toFloat() else 1f)
                    .clip(RoundedCornerShape(8.dp)).clickable { intera = !intera }, contentScale = if (intera) ContentScale.Fit else ContentScale.Crop)
                Text(if (intera) "Tocca la foto per tornare al centro." else "Il centro della foto letta da Claude: toccala per vederla intera.",
                    color = C.tenue, fontSize = 13.sp)
            } else if (file != null) Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(C.schedaAlta))
            else Text(if (r.fonte == "foto") "La foto di questo rifornimento non è nel telefono." else "Scritto a mano, senza foto.",
                color = C.tenue, fontSize = 14.sp)
            RigaValore("Spesa", "${n(r.euro, 2)} €")
            RigaValore("Litri", "${n(r.litri, 2)} l")
            RigaValore("Prezzo", "${n(r.prezzo, 3)} €/l")
            distributore?.let { RigaValore("Distributore", it.nome, sotto = listOf(it.indirizzo, it.comune).filter(String::isNotBlank).joinToString(", ")) }
            r.pp?.let { RigaValore("Dal pieno prima", "${n(it.kmL, 1)} km/l", C.verde, sotto = "${n(it.km, 0)} km") }
        }
    }, confirmButton = { TextButton(onChiudi) { Text("Chiudi") } })
}

/** Numeri in modifica: testo come li scrive chi guida; [ms] presente se si corregge un rifornimento già salvato. */
data class Bozza(val litri: String = "", val euro: String = "", val prezzo: String = "", val pieno: Boolean = false,
                 val fonte: String, val dubbi: String = "", val ms: Long? = null) {
    companion object {
        fun da(r: Rifornimento) = Bozza(n(r.litri, 2), n(r.euro, 2), n(r.prezzo, 3), r.pieno, r.fonte, ms = r.ms)
    }
}

/** Dove si fa benzina e quanto rende: km/l dei viaggi fatti con la benzina di ogni distributore, contro la media.
 *  Toccandone uno si apre la sua scheda ([onApri]). */
@Composable
fun DistributoriSezione(d: Pedaggi.Distributori, onApri: (Pedaggi.Distributore) -> Unit) = Sezione("Distributori") {
    d.elenco.forEachIndexed { i, s ->
        if (i > 0) Linea(0)
        val scarto = s.scarto?.let { "%+.0f %% sulla media".format(Locale.ITALY, it) }
        Box(Modifier.clickable { onApri(s) }) { RigaValore("${s.nome}, ${s.comune}", s.kmL?.let { "${n(it, 1)} km/l" } ?: "–",
            colore = when { s.scarto == null -> C.testo; s.scarto <= -5 -> C.rosso; s.scarto >= 5 -> C.verde; else -> C.testo },
            sotto = listOfNotNull(s.indirizzo.ifBlank { null }, if (s.rifornimenti == 1) "1 rifornimento" else "${s.rifornimenti} rifornimenti",
                s.prezzo?.let { "${n(it, 3)} €/l" }, "${n(s.km, 0)} km", scarto,
                s.kmLPieno?.let { "dal pieno al pieno ${n(it, 1)} km/l" }).joinToString(" · ")) }
    }
    Nota("Tocca un distributore per la sua scheda: mappa, Google Maps, prezzo di oggi e rifornimenti fatti lì. " +
        "km/l dei viaggi fatti con la benzina presa lì, fino al rifornimento dopo" + (d.media?.let { "; media di tutti: ${n(it, 1)} km/l" } ?: "") +
        ". Il confronto conta da 300 km: con pochi pieni pesa più la strada (città, autostrada, freddo) che la benzina." +
        when (d.ignoti) { 0 -> ""; 1 -> " 1 rifornimento senza distributore riconosciuto."; else -> " ${d.ignoti} rifornimenti senza distributore riconosciuto." })
}

@Composable
private fun Conferma(b: Bozza, onChiudi: () -> Unit, onSalva: (Double, Double, Double, Boolean, Long) -> Unit) {
    var litri by remember { mutableStateOf(b.litri) }
    var euro by remember { mutableStateOf(b.euro) }
    var prezzo by remember { mutableStateOf(b.prezzo) }
    var pieno by remember { mutableStateOf(b.pieno) }
    var alle by remember { mutableStateOf(System.currentTimeMillis()) }
    val serbatoio = LocalContext.current.let { remember { Impostazioni(it).datiAuto.serbatoio } }
    val tre = Rifornimento.completa(Rifornimento.numero(litri), Rifornimento.numero(euro), Rifornimento.numero(prezzo))
    val tutti = listOf(litri, euro, prezzo).all { Rifornimento.numero(it) != null }
    val strano = tre?.let { Rifornimento.strano(it.first, it.second, it.third, serbatoio) }
    // un tocco fuori non chiude: si perderebbero la foto e i numeri letti (Indietro e Annulla sì)
    AlertDialog(onChiudi, properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(if (b.ms == null) "Controlla i numeri" else "Correggi il rifornimento") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (b.dubbi.isNotBlank()) Text(b.dubbi, color = C.ambra, fontSize = 13.sp)
            CampoTesto(euro, { euro = it }, "Euro", tastiera = Numeri)
            CampoTesto(litri, { litri = it }, "Litri", tastiera = Numeri)
            CampoTesto(prezzo, { prezzo = it }, "Prezzo €/l", tastiera = Numeri)
            Interruttore("Pieno", "Serbatoio riempito fino allo scatto", pieno) { pieno = it }
            if (b.ms == null) CampoQuando(alle) { alle = it }
            @Composable fun avviso(t: String) = Text(t, color = C.ambra, fontSize = 13.sp,
                modifier = Modifier.background(C.ambra.copy(alpha = 0.12f), RoundedCornerShape(8.dp)).padding(8.dp))
            when {
                tre == null -> Text("Scrivine almeno due: il terzo lo calcolo io.", color = C.tenue, fontSize = 14.sp)
                strano != null -> avviso(strano)
                tutti && !Rifornimento.coerente(tre.first, tre.second, tre.third) ->
                    avviso("I numeri non tornano (litri × prezzo ≠ euro): controlla. Puoi salvare lo stesso.")
                !tutti -> Text("Calcolato: ${n(tre.first, 2)} l · ${n(tre.second, 2)} € · ${n(tre.third, 3)} €/l", color = C.tenue, fontSize = 14.sp)
            }
        }
    }, confirmButton = {
        val ok = tre != null && tre.first > 0 && tre.second > 0
        TextButton({ tre?.let { onSalva(it.first, it.second, it.third, pieno, alle) } }, enabled = ok) { Text("Salva") }
    }, dismissButton = { TextButton(onChiudi) { Text("Annulla") } })
}

/** Quando si è fatto benzina: oggi adesso, se no si sceglie giorno e ora (mai nel futuro). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CampoQuando(ms: Long, cambia: (Long) -> Unit) {
    var passo by remember { mutableStateOf(0) }          // 1 = giorno, 2 = ora
    val z = ZoneId.systemDefault(); val t = Instant.ofEpochMilli(ms).atZone(z)
    fun scegli(x: java.time.ZonedDateTime) = cambia(minOf(x.toInstant().toEpochMilli(), System.currentTimeMillis()))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { passo = 1 }.background(C.schedaAlta).heightIn(min = 52.dp)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Quando", Modifier.weight(1f), color = C.testo, fontSize = 16.sp)
        Text("${titoloGiorno(ms)}, ${oraMinuti.format(Date(ms))}", color = C.azzurro, fontSize = 16.sp)
    }
    if (passo == 1) {
        val s = rememberDatePickerState(t.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog({ passo = 0 }, confirmButton = {
            TextButton({ s.selectedDateMillis?.let { d -> scegli(Instant.ofEpochMilli(d).atZone(ZoneOffset.UTC).toLocalDate().atTime(t.toLocalTime()).atZone(z)) }; passo = 2 }) { Text("Avanti") }
        }, dismissButton = { TextButton({ passo = 0 }) { Text("Annulla") } },
            colors = DatePickerDefaults.colors(containerColor = C.scheda)) { DatePicker(s, colors = DatePickerDefaults.colors(containerColor = C.scheda), showModeToggle = false) }
    }
    if (passo == 2) {
        val s = rememberTimePickerState(t.hour, t.minute, is24Hour = true)
        AlertDialog({ passo = 0 }, text = { TimePicker(s) }, containerColor = C.scheda,
            confirmButton = { TextButton({ scegli(t.withHour(s.hour).withMinute(s.minute).withSecond(0).withNano(0)); passo = 0 }) { Text("Fatto") } },
            dismissButton = { TextButton({ passo = 0 }) { Text("Annulla") } })
    }
}

/** Impostazioni → Dati dell'auto: quello che l'OBD non dice. Ogni salvataggio manda a casa lo stato completo. */
@Composable
fun DatiAutoSezione(a: MainActivity) = Sezione("Dati dell'auto") {
    val imp = remember { Impostazioni(a) }
    val d = remember { imp.datiAuto }
    val kmPrima = remember { n(Riallineo.mostrati(imp), 0) }
    var km by remember { mutableStateOf(kmPrima) }
    var serbatoio by remember { mutableStateOf(n(d.serbatoio, 0)) }
    var riserva by remember { mutableStateOf(n(d.riserva, 0)) }
    var carburante by remember { mutableStateOf(d.carburante) }
    var tagData by remember { mutableStateOf(d.tagliandoData ?: "") }
    var tagKm by remember { mutableStateOf(n(d.tagliandoKm, 0)) }
    var ogniKm by remember { mutableStateOf(n(d.tagliandoOgniKm, 0)) }
    var ogniMesi by remember { mutableStateOf(d.tagliandoOgniMesi?.toString() ?: "") }
    var revisione by remember { mutableStateOf(d.revisione ?: "") }
    var bollo by remember { mutableStateOf(d.bollo ?: "") }
    var assicurazione by remember { mutableStateOf(d.assicurazione ?: "") }
    var batteria by remember { mutableStateOf(d.batteria ?: "") }
    @Composable fun campo(v: String, cambia: (String) -> Unit, etichetta: String, tastiera: KeyboardOptions = Numeri) =
        CampoTesto(v, cambia, etichetta, tastiera = tastiera)

    Text("Quello che la centralina non dice. Il contachilometri poi cresce da solo con i km di ogni viaggio.", color = C.tenue, fontSize = 14.sp)
    campo(km, { km = it }, "Contachilometri (km)" + (d.kmData?.let { " · letto il " + SimpleDateFormat("d/M/yy", Locale.ITALY).format(Date(it)) } ?: ""))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) { campo(serbatoio, { serbatoio = it }, "Serbatoio (l)") }
        Column(Modifier.weight(1f)) { campo(riserva, { riserva = it }, "Riserva (l)") }
    }
    Nota("Serbatoio: 50 l, verificato col rifornimento. La riserva di 7 l è un valore tipico: controlla sul libretto.")
    campo(carburante, { carburante = it }, "Carburante", KeyboardOptions.Default)
    CampoData(tagData, { tagData = it }, "Ultimo tagliando")
    campo(tagKm, { tagKm = it }, "Km all'ultimo tagliando")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) { campo(ogniKm, { ogniKm = it }, "Tagliando ogni km") }
        Column(Modifier.weight(1f)) { campo(ogniMesi, { ogniMesi = it.filter(Char::isDigit) }, "o ogni mesi", KeyboardOptions(keyboardType = KeyboardType.Number)) }
    }
    CampoData(revisione, { revisione = it }, "Scadenza revisione")
    CampoData(bollo, { bollo = it }, "Scadenza bollo")
    CampoData(assicurazione, { assicurazione = it }, "Scadenza assicurazione")
    CampoData(batteria, { batteria = it }, "Batteria cambiata il")
    Pulsante("Salva") {
        val date = listOf(tagData, revisione, bollo, assicurazione, batteria).map { it.trim() }
        if (date.any { it.isNotEmpty() && !DatiAuto.dataValida(it) }) return@Pulsante a.avviso("Date nel formato 2027-03-31")
        fun dt(s: String) = s.trim().ifEmpty { null }
        val kmNuovo = Rifornimento.km(km)
        val ora = imp.datiAuto   // il contachilometri può essere cresciuto con un viaggio mentre la schermata era aperta
        val nuovo = DatiAuto(
            kmTotali = ora.kmTotali, kmData = ora.kmData,
            serbatoio = Rifornimento.numero(serbatoio)?.takeIf { it > 0 } ?: 50.0, riserva = Rifornimento.numero(riserva) ?: 7.0,
            carburante = carburante.trim().ifEmpty { "benzina 95" }, tagliandoData = dt(tagData), tagliandoKm = Rifornimento.km(tagKm),
            tagliandoOgniKm = Rifornimento.km(ogniKm), tagliandoOgniMesi = ogniMesi.toIntOrNull(),
            revisione = dt(revisione), bollo = dt(bollo), assicurazione = dt(assicurazione), batteria = dt(batteria))
        if (!nuovo.copy(kmTotali = kmNuovo).tagliandoPlausibile())
            return@Pulsante a.avviso("Km all'ultimo tagliando: scrivi quelli del contachilometri di quel giorno, o lascia vuoto")
        imp.datiAuto = nuovo
        if (km != kmPrima) if (kmNuovo == null) imp.datiAuto = nuovo.copy(kmTotali = null, kmData = null) else Riallineo.imposta(imp, kmNuovo)
        imp.datiAuto.riga(imp.autoTag, System.currentTimeMillis())?.let { Coda.aggiungi(a, it); Coda.salva(a); Coda.programma(a) }
        a.avviso("Dati dell'auto salvati")
    }
}
