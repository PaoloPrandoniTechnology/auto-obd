package org.prandoni.autoobd.ui

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.lifecycle.Observer
import org.prandoni.autoobd.Istante
import org.prandoni.autoobd.Griglia
import org.prandoni.autoobd.Pagina
import org.prandoni.autoobd.Plance
import org.prandoni.autoobd.Sensore
import org.prandoni.autoobd.Sensori
import org.prandoni.autoobd.Strumento
import org.prandoni.autoobd.Tipo
import java.io.File
import kotlin.math.roundToInt

fun misuraPredefinita(t: Tipo) = when (t) {
    Tipo.LANCETTA -> 6 to 6; Tipo.NUMERICO -> 4 to 3; Tipo.BARRA -> 6 to 2; Tipo.GRAFICO -> 12 to 3; Tipo.SPIA -> 4 to 2
}

/**
 * La plancia: pagine di strumenti che si spostano e si allargano col dito. La usano il telefono e l'autoradio, ognuno con la sua in [dir].
 * [modifica]: chi la mostra può accenderla da un suo pulsante; [testata] = nome della pagina e pulsanti in cima.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun PlanciaScheda(dir: File, sensori: List<Sensore>, istante: Istante, paginaIniziale: Int, onPagina: (Int) -> Unit, intero: Boolean = false,
                  modificato: MutableState<Boolean> = remember { mutableStateOf(false) }, testata: Boolean = true, soloDaFermo: Boolean = true,
                  partenza: () -> List<Pagina> = Plance::partenza, onHud: () -> Unit = {}, on3D: () -> Unit = {}, onIntero: (Boolean) -> Unit = {}) {
    val a = LocalContext.current
    var pagine by remember { mutableStateOf(Plance.leggi(dir, partenza)) }
    fun cambia(n: List<Pagina>) { pagine = n; Plance.salva(dir, n) }
    fun cambiaPagina(i: Int, f: (Pagina) -> Pagina) = cambia(pagine.mapIndexed { j, p -> if (j == i) f(p) else p })

    var modifica by modificato
    var editor by remember { mutableStateOf<Strumento?>(null) }
    var nuovo by remember { mutableStateOf(false) }
    var rinomina by remember { mutableStateOf(false) }
    var eliminaPagina by remember { mutableStateOf(false) }
    var ripristina by remember { mutableStateOf(false) }
    var stilePagina by remember { mutableStateOf(false) }
    val fermo = !soloDaFermo || !istante.inViaggio || (istante.valori["velocita"] ?: 0.0) < 1
    LaunchedEffect(fermo) { if (!fermo) { modifica = false; editor = null; nuovo = false } }

    val pager = rememberPagerState(paginaIniziale.coerceIn(0, (pagine.size - 1).coerceAtLeast(0))) { pagine.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager.currentPage) { onPagina(pager.currentPage) }
    val corrente = pager.currentPage.coerceIn(0, pagine.size - 1)

    // schermo sempre acceso mentre la plancia è aperta durante un viaggio
    val vista = LocalView.current
    DisposableEffect(istante.inViaggio) { vista.keepScreenOn = istante.inViaggio; onDispose { vista.keepScreenOn = false } }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        // intestazione: nome pagina e modi di guardarla (nascosta a tutto schermo)
        if (!intero && testata) Row(Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(pagine[corrente].nome, Modifier.weight(1f).padding(start = 20.dp), color = C.testo, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                letterSpacing = (-0.02).em, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!modifica) {
                Capsula("3D", onClick = on3D); Spacer(Modifier.width(8.dp)); Capsula("HUD", onClick = onHud)
                IconButton(onClick = { onIntero(true) }) { Icon(Intero, "Tutto schermo", tint = C.azzurro) }
            }
            IconButton(onClick = {
                if (modifica) modifica = false
                else if (fermo) modifica = true
                else Toast.makeText(a, "La plancia si modifica solo da fermo", Toast.LENGTH_SHORT).show()
            }) { Icon(if (modifica) Icons.Default.Check else Icons.Default.Edit, if (modifica) "Fine" else "Modifica", tint = C.azzurro, modifier = Modifier.size(22.dp)) }
        }
        if (modifica) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip({ nuovo = true }, { Text("Aggiungi strumento") })
            AssistChip({
                val n = pagine + Pagina("Pagina ${pagine.size + 1}", emptyList()); cambia(n)
                scope.launch { pager.animateScrollToPage(n.size - 1) }
            }, { Text("Aggiungi pagina") })
            AssistChip({ stilePagina = true }, { Text("Stile pagina") })
            AssistChip({ rinomina = true }, { Text("Rinomina") })
            AssistChip({ if (corrente > 0) { cambia(pagine.toMutableList().apply { add(corrente - 1, removeAt(corrente)) }); scope.launch { pager.scrollToPage(corrente - 1) } } }, { Text("Sposta a sinistra") })
            AssistChip({ if (corrente < pagine.size - 1) { cambia(pagine.toMutableList().apply { add(corrente + 1, removeAt(corrente)) }); scope.launch { pager.scrollToPage(corrente + 1) } } }, { Text("Sposta a destra") })
            if (pagine.size > 1) AssistChip({ eliminaPagina = true }, { Text("Elimina pagina", color = C.rosso) })
            AssistChip({ ripristina = true }, { Text("Ripristina") })
        }
        if (!istante.inViaggio && !modifica && !intero && testata) Text("I valori compaiono durante il viaggio.",
            color = C.tenue, fontSize = 14.sp, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp))

        if (intero && testata) Spacer(Modifier.height(44.dp))   // spazio per puntini e ✕ nell'angolo
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = !modifica, key = { pagine.getOrNull(it)?.id ?: it }) { i ->
            val pagina = pagine.getOrNull(i) ?: return@HorizontalPager
            PaginaVista(pagina, istante, modifica,
                onCambia = { s -> cambiaPagina(i) { p -> p.copy(strumenti = p.strumenti.map { if (it.id == s.id) s else it }) } },
                onTogli = { s -> cambiaPagina(i) { p -> p.copy(strumenti = p.strumenti.filter { it.id != s.id }) } },
                onTocca = { editor = it },
                onPremiLungo = { if (fermo) { onIntero(false); modifica = true } else Toast.makeText(a, "La plancia si modifica solo da fermo", Toast.LENGTH_SHORT).show() })
        }
        if (!intero && pagine.size > 1) Row(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp)) {
            pagine.indices.forEach { i -> Box(Modifier.padding(horizontal = 4.dp).size(7.dp).background(if (i == corrente) C.testo else C.grigio, CircleShape)) }
        }
    }
    // a tutto schermo: puntini delle pagine e pulsante per uscire, discreti nell'angolo
    if (intero && testata) Row(Modifier.align(Alignment.TopEnd).padding(6.dp).background(C.scheda.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
        .padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        pagine.indices.forEach { i ->
            Box(Modifier.padding(2.dp).size(if (i == corrente) 7.dp else 5.dp).background(if (i == corrente) C.testo else C.grigio, CircleShape))
        }
        TextButton(on3D) { Text("3D", color = C.tenue, fontSize = 13.sp) }
        TextButton(onHud) { Text("HUD", color = C.tenue, fontSize = 13.sp) }
        IconButton(onClick = { onIntero(false) }) { Icon(Icons.Default.Close, "Esci dal tutto schermo", tint = C.tenue) }
    }
    }

    if (nuovo || editor != null) EditorStrumento(editor, sensori, pagine[corrente].stile, onAnnulla = { nuovo = false; editor = null },
        onElimina = editor?.let { e -> { cambiaPagina(corrente) { p -> p.copy(strumenti = p.strumenti.filter { it.id != e.id }) }; editor = null } },
        onSalva = { s ->
            if (editor == null) {
                val altri = pagine[corrente].strumenti
                val (w, h) = misuraPredefinita(s.tipo)
                val (x, y) = Griglia.libero(altri, w, h)
                cambiaPagina(corrente) { p -> p.copy(strumenti = p.strumenti + s.copy(x = x, y = y, w = w, h = h)) }
            } else cambiaPagina(corrente) { p -> p.copy(strumenti = p.strumenti.map { if (it.id == s.id) s else it }) }
            nuovo = false; editor = null
        })

    if (stilePagina) {
        val p = pagine[corrente]
        val velocita = Sensori.di("velocita")!!
        AlertDialog({ stilePagina = false }, title = { Text("Stile di \"${p.nome}\"") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Vale per gli strumenti della pagina che non hanno uno stile loro.", color = C.tenue, fontSize = 13.sp)
                SceltaStile(Stili.di(p.stile).id, Tipo.LANCETTA, velocita, null, griglia = true) { id -> cambiaPagina(corrente) { it.copy(stile = id) } }
                if (p.strumenti.any { it.stile != null }) TextButton({
                    cambiaPagina(corrente) { it.copy(strumenti = it.strumenti.map { s -> s.copy(stile = null) }) }
                }) { Text("Usa lo stile della pagina per tutti gli strumenti") }
            }
        }, confirmButton = { TextButton({ stilePagina = false }) { Text("Fatto") } })
    }

    if (rinomina) {
        var nome by remember { mutableStateOf(pagine[corrente].nome) }
        AlertDialog({ rinomina = false }, title = { Text("Nome della pagina") },
            text = { CampoTesto(nome, { nome = it.take(24) }, "Nome") },
            confirmButton = { TextButton({ if (nome.isNotBlank()) cambiaPagina(corrente) { it.copy(nome = nome.trim()) }; rinomina = false }) { Text("Salva") } },
            dismissButton = { TextButton({ rinomina = false }) { Text("Annulla") } })
    }
    if (eliminaPagina) AlertDialog({ eliminaPagina = false }, title = { Text("Eliminare \"${pagine[corrente].nome}\"?") },
        text = { Text("La pagina e i suoi strumenti vengono tolti dalla plancia.") },
        confirmButton = { TextButton({ cambia(pagine.filterIndexed { j, _ -> j != corrente }); eliminaPagina = false }) { Text("Elimina", color = C.rosso) } },
        dismissButton = { TextButton({ eliminaPagina = false }) { Text("Annulla") } })
    if (ripristina) AlertDialog({ ripristina = false }, title = { Text("Tornare alla plancia di partenza?") },
        text = { Text("Pagine e strumenti scelti da te vengono tolti, e non si possono riavere.") },
        confirmButton = { TextButton({ cambia(partenza()); scope.launch { pager.scrollToPage(0) }; ripristina = false }) { Text("Ripristina", color = C.rosso) } },
        dismissButton = { TextButton({ ripristina = false }) { Text("Annulla") } })
}

@Composable
private fun PaginaVista(p: Pagina, istante: Istante, modifica: Boolean, onCambia: (Strumento) -> Unit,
                        onTogli: (Strumento) -> Unit, onTocca: (Strumento) -> Unit, onPremiLungo: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 5.dp)) {
        // sull'autoradio la pagina sta tutta nello schermo: le celle si rimpiccioliscono invece di scorrere
        val piene = Griglia.righe(p.strumenti).coerceAtLeast(1)
        val cella = if (Griglia.adattaAltezza && !modifica) minOf(maxWidth / Griglia.COLONNE, maxHeight / piene) else maxWidth / Griglia.COLONNE
        val righe = if (Griglia.adattaAltezza && !modifica) piene else Griglia.righe(p.strumenti) + if (modifica) 4 else 1
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
            Box(Modifier.width(cella * Griglia.COLONNE).height(cella * righe)) {
                if (p.strumenti.isEmpty()) Text(if (modifica) "Pagina vuota: aggiungi uno strumento con Aggiungi strumento" else "Pagina vuota: tieni premuto qui per modificarla",
                    color = C.tenue, modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp)
                        .pointerInput(modifica) { detectTapGestures(onLongPress = { if (!modifica) onPremiLungo() }) })
                p.strumenti.forEach { s ->
                    val sens = Sensori.di(s.sensore) ?: return@forEach
                    StrumentoSullaGriglia(s, sens, Stili.di(s.stile ?: p.stile), p.strumenti, cella.value, istante, modifica, onCambia, onTogli, onTocca, onPremiLungo)
                }
            }
        }
    }
}

@Composable
private fun StrumentoSullaGriglia(s: Strumento, sens: Sensore, stile: Stile, tutti: List<Strumento>, cellaDp: Float, istante: Istante,
                                  modifica: Boolean, onCambia: (Strumento) -> Unit, onTogli: (Strumento) -> Unit,
                                  onTocca: (Strumento) -> Unit, onPremiLungo: () -> Unit) {
    val densita = LocalDensity.current
    val cella = with(densita) { cellaDp.dp.toPx() }
    var sposta by remember(s) { mutableStateOf(Offset.Zero) }
    var allarga by remember(s) { mutableStateOf(Offset.Zero) }
    val altri = tutti.filter { it.id != s.id }
    // anteprima del posto in cui finirebbe: azzurro se libero, rosso se occupato
    fun destinazione() = s.copy(x = (s.x + (sposta.x / cella).roundToInt()).coerceAtLeast(0), y = (s.y + (sposta.y / cella).roundToInt()).coerceAtLeast(0),
        w = (s.w + (allarga.x / cella).roundToInt()).coerceIn(Griglia.MIN, Griglia.COLONNE),
        h = (s.h + (allarga.y / cella).roundToInt()).coerceIn(Griglia.MIN, 12))
    val meta = destinazione()
    val inMovimento = sposta != Offset.Zero || allarga != Offset.Zero
    if (inMovimento) Box(Modifier.offset { IntOffset((meta.x * cella).roundToInt(), (meta.y * cella).roundToInt()) }
        .size((meta.w * cellaDp).dp, (meta.h * cellaDp).dp).padding(3.dp)
        .border(2.dp, if (Griglia.valido(meta, altri)) C.azzurro else C.rosso, RoundedCornerShape(16.dp)))

    val larg = with(densita) { (s.w * cella + allarga.x).coerceAtLeast(Griglia.MIN * cella).toDp() }
    val alt = with(densita) { (s.h * cella + allarga.y).coerceAtLeast(Griglia.MIN * cella).toDp() }
    Box(Modifier.offset { IntOffset((s.x * cella + sposta.x).roundToInt(), (s.y * cella + sposta.y).roundToInt()) }.size(larg, alt)
        .pointerInput(s, modifica, tutti) {
            if (modifica) detectDragGestures(
                onDragEnd = { val n = destinazione().copy(w = s.w, h = s.h); if (Griglia.valido(n, altri)) onCambia(n); sposta = Offset.Zero },
                onDragCancel = { sposta = Offset.Zero }) { c, d -> c.consume(); sposta += d }
        }
        .pointerInput(s, modifica) {
            detectTapGestures(onTap = { if (modifica) onTocca(s) }, onLongPress = { if (!modifica) onPremiLungo() })
        }) {
        ComeStrumenti { StrumentoVista(s, if (Stili.perRadio) Sensori.breve(sens) else sens, istante.valori[s.sensore], istante.ora, s.sensore in istante.allarmi, modifica, stile) }
        if (modifica) {
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp).background(C.schedaAlta, CircleShape)
                .border(1.dp, C.bordo, CircleShape).clickable { onTogli(s) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Close, "Togli", tint = C.tenue, modifier = Modifier.size(16.dp))
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(30.dp).background(C.azzurro, RoundedCornerShape(topStart = 14.dp, bottomEnd = 12.dp))
                .pointerInput(s, tutti) {
                    detectDragGestures(
                        onDragEnd = { val n = destinazione().copy(x = s.x, y = s.y); if (Griglia.valido(n, altri)) onCambia(n); allarga = Offset.Zero },
                        onDragCancel = { allarga = Offset.Zero }) { c, d -> c.consume(); allarga += d }
                }, contentAlignment = Alignment.Center) { Text("⤡", color = C.fondo, fontSize = 16.sp) }
        }
    }
}

/** Finestra per creare o configurare uno strumento. [iniziale] null = nuovo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorStrumento(iniziale: Strumento?, sensori: List<Sensore>, stilePagina: String?, onAnnulla: () -> Unit, onElimina: (() -> Unit)?, onSalva: (Strumento) -> Unit) {
    var sensore by remember { mutableStateOf(iniziale?.let { Sensori.di(it.sensore) } ?: sensori.first()) }
    var tipo by remember { mutableStateOf(iniziale?.tipo ?: Tipo.NUMERICO) }
    var min by remember { mutableStateOf(iniziale?.min?.let(::etichettaCampo) ?: "") }
    var max by remember { mutableStateOf(iniziale?.max?.let(::etichettaCampo) ?: "") }
    var rosso by remember { mutableStateOf(iniziale?.rossoDa?.let(::etichettaCampo) ?: "") }
    var dec by remember { mutableStateOf(iniziale?.dec?.toString() ?: "") }
    var stile by remember { mutableStateOf(iniziale?.stile) }
    var scegliSensore by remember { mutableStateOf(false) }
    val tipi = if (sensore.sino) listOf(Tipo.SPIA) else Tipo.entries.filter { it != Tipo.SPIA }
    if (tipo !in tipi) tipo = tipi.first()
    fun num(t: String) = t.replace(',', '.').toDoubleOrNull()

    if (scegliSensore) AlertDialog(onAnnulla, title = { Text("Sensore") }, text = {
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(sensori) { s ->
                Row(Modifier.fillMaxWidth().clickable { sensore = s; scegliSensore = false; min = ""; max = ""; rosso = ""; dec = "" }
                    .padding(vertical = 10.dp)) {
                    Text(s.nome, color = if (s == sensore) C.azzurro else C.testo, modifier = Modifier.weight(1f))
                    Text(s.unita, color = C.tenue)
                }
            }
        }
    }, confirmButton = { TextButton({ scegliSensore = false }) { Text("Chiudi") } })
    else AlertDialog(onAnnulla, title = { Text(if (iniziale == null) "Nuovo strumento" else "Strumento") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Sensore", style = androidx.compose.material3.MaterialTheme.typography.labelSmall, color = C.tenue)
            Row(Modifier.fillMaxWidth().background(C.schedaAlta, RoundedCornerShape(12.dp))
                .clickable { scegliSensore = true }.padding(14.dp)) {
                Text(sensore.nome, modifier = Modifier.weight(1f)); Text(sensore.unita, color = C.tenue)
            }
            Text("Tipo", style = androidx.compose.material3.MaterialTheme.typography.labelSmall, color = C.tenue)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tipi.forEach { t -> FilterChip(tipo == t, { tipo = t }, { Text(t.nome) }) }
            }
            Text("Stile", style = androidx.compose.material3.MaterialTheme.typography.labelSmall, color = C.tenue)
            SceltaStile(stile, tipo, sensore, num(rosso), comePagina = Stili.di(stilePagina)) { stile = it }
            if (!sensore.sino) {
                Text("Scala (vuoto = predefinito)", style = androidx.compose.material3.MaterialTheme.typography.labelSmall, color = C.tenue)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Campo("Minimo", min, etichettaCampo(sensore.min), Modifier.weight(1f)) { min = it }
                    Campo("Massimo", max, etichettaCampo(sensore.max), Modifier.weight(1f)) { max = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Campo("Zona rossa da", rosso, "nessuna", Modifier.weight(1f)) { rosso = it }
                    Campo("Decimali", dec, sensore.dec.toString(), Modifier.weight(1f)) { dec = it.filter(Char::isDigit).take(1) }
                }
            }
            if (onElimina != null) TextButton(onElimina) { Text("Togli dalla plancia", color = C.rosso) }
        }
    }, confirmButton = {
        TextButton({
            val base = iniziale ?: Strumento(sensore.id, tipo, 0, 0, 2, 2)
            onSalva(base.copy(sensore = sensore.id, tipo = tipo, min = num(min), max = num(max), rossoDa = num(rosso), dec = dec.toIntOrNull(), stile = stile))
        }) { Text(if (iniziale == null) "Aggiungi" else "Salva") }
    }, dismissButton = { TextButton(onAnnulla) { Text("Annulla") } })
}

private fun etichettaCampo(v: Double) = if (v % 1.0 == 0.0) "%.0f".format(v) else v.toString()

@Composable
private fun Campo(etichetta: String, valore: String, suggerimento: String, m: Modifier, onCambia: (String) -> Unit) =
    CampoTesto(valore, onCambia, etichetta, m, Numeri, suggerimento = suggerimento)

/**
 * Anteprime degli stili da toccare. [scelto] null = "come la pagina" (solo se c'è [comePagina]).
 * In fila da scorrere nella finestra dello strumento, a griglia per la pagina.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SceltaStile(scelto: String?, tipo: Tipo, sens: Sensore, rossoDa: Double?, comePagina: Stile? = null,
                        griglia: Boolean = false, onScegli: (String?) -> Unit) {
    val voci = (if (comePagina != null) listOf<Pair<String?, Stile>>(null to comePagina) else emptyList()) + Stili.tutti.map { it.id to it }
    val alto = when (tipo) { Tipo.LANCETTA, Tipo.NUMERICO -> 104.dp; Tipo.GRAFICO -> 96.dp; else -> 80.dp }
    val largo = when (tipo) { Tipo.LANCETTA, Tipo.SPIA -> 104.dp; Tipo.NUMERICO -> 120.dp; else -> 160.dp }
    @Composable fun voce(id: String?, st: Stile) {
        val sì = id == scelto
        Column(Modifier.width(largo).clickable { onScegli(id) }, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(largo, alto).border(if (sì) 2.dp else 0.dp, if (sì) C.azzurro else C.scheda, RoundedCornerShape(18.dp)).padding(2.dp)) {
                ComeStrumenti { AnteprimaStile(st, tipo, sens, rossoDa) }
            }
            Text(if (id == null) "Come la pagina" else st.nome, color = if (sì) C.azzurro else C.testo, fontSize = 12.sp,
                maxLines = 2, textAlign = TextAlign.Center, lineHeight = 13.sp)
        }
    }
    if (griglia) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        voci.forEach { (id, st) -> voce(id, st) }
    } else LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(voci) { (id, st) -> voce(id, st) } }
    (if (scelto == null) comePagina else Stili.di(scelto))?.let { Text(it.descrizione, color = C.tenue, fontSize = 12.sp) }
}
