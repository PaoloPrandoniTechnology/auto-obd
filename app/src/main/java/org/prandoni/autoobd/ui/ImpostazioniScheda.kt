package org.prandoni.autoobd.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import org.prandoni.autoobd.Codici
import org.prandoni.autoobd.R
import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.prandoni.autoobd.Allarme
import org.prandoni.autoobd.Allarmi
import org.prandoni.autoobd.Coda
import org.prandoni.autoobd.DatiAuto
import org.prandoni.autoobd.Diario
import org.prandoni.autoobd.Identita
import org.prandoni.autoobd.Impostazioni
import org.prandoni.autoobd.daInserire
import org.prandoni.autoobd.MainActivity
import org.prandoni.autoobd.NavigatoreListener
import org.prandoni.autoobd.Quieto
import org.prandoni.autoobd.Riallineo
import org.prandoni.autoobd.Rifornimento
import org.prandoni.autoobd.Sensori
import org.prandoni.autoobd.ViaggioService
import org.prandoni.autoobd.Voce
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Testata delle sottopagine: si torna da qui o con Indietro. */
@Composable
private fun Testata(titolo: String, indietro: () -> Unit) {
    Row(Modifier.clickable(role = Role.Button, onClick = indietro).padding(start = 10.dp, end = 20.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, tint = C.azzurro)
        Text("Impostazioni", color = C.azzurro, fontSize = 17.sp)
    }
    Titolone(titolo)
}

/** Km del cruscotto contro quelli dell'app: si vede la differenza prima di confermare. */
@Composable
private fun RiallineaDialogo(a: MainActivity, chiudi: () -> Unit) {
    val mostrati = remember { Riallineo.mostrati(Impostazioni(a)) }
    var testo by remember { mutableStateOf("") }
    var segna by remember { mutableStateOf(true) }
    val letti = Rifornimento.km(testo)?.takeIf { it > 0 }
    val diff = if (letti != null && mostrati != null) letti - mostrati else null
    fun km(x: Double) = "%,.0f km".format(Locale.ITALY, x)
    AlertDialog(chiudi, title = { Text("Riallinea i km") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("L'app segna " + (mostrati?.let { km(it) } ?: "niente") + ".", color = C.testo, fontSize = 14.sp)
            CampoTesto(testo, { testo = it }, "Km sul cruscotto", tastiera = Numeri)
            if (diff != null) Text("Differenza: %+,.0f km".format(Locale.ITALY, diff), color = if (kotlin.math.abs(diff) > 500) C.ambra else C.verde, fontSize = 16.sp)
            if (diff != null && kotlin.math.abs(diff) > 500) Text("È tanta: ricontrolla il numero.", color = C.ambra, fontSize = 13.sp)
            if (diff != null && diff >= Riallineo.DA_SEGNARE) Interruttore("Segnali come viaggio non registrato", "con la benzina stimata: contano nei consumi e nei costi", segna) { segna = it }
        }
    }, confirmButton = { TextButton({ Riallineo.manuale(a, letti!!, segna); chiudi(); a.avviso("Km riallineati") }, enabled = letti != null) { Text("Riallinea") } },
        dismissButton = { TextButton(chiudi) { Text("Annulla") } })
}

/** Controlli che servono perché l'app parta da sola in auto. */
private fun controlli(a: MainActivity, imp: Impostazioni) = listOf(
    a.permessiOk() to "Permessi Bluetooth, posizione, notifiche",
    a.ha(Manifest.permission.ACCESS_BACKGROUND_LOCATION) to "Posizione \"Consenti sempre\"",
    a.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(a.packageName) to "Batteria senza restrizioni",
    imp.dongle.isNotEmpty() to "Dongle scelto",
    imp.autoradio.isNotEmpty() to "Autoradio scelta",
    (imp.url.isEmpty() || imp.token.isNotEmpty()) to "Token",
)

private fun notificheConcesse(a: MainActivity) = a.getSystemService(android.app.NotificationManager::class.java)
    .isNotificationListenerAccessGranted(android.content.ComponentName(a, NavigatoreListener::class.java))

/** "revisione tra 24 giorni", "bollo scaduto da 3 giorni": la scadenza più vicina dei dati dell'auto, o null. */
fun prossimaScadenza(d: DatiAuto, oggi: LocalDate): String? {
    fun data(s: String?) = s?.trim()?.takeIf { DatiAuto.dataValida(it) }?.let(LocalDate::parse)
    val tagliando = data(d.tagliandoData)?.let { t -> d.tagliandoOgniMesi?.let { t.plusMonths(it.toLong()) } }
    val (nome, quando) = listOfNotNull(data(d.revisione)?.let { "revisione" to it }, data(d.bollo)?.let { "bollo" to it },
        data(d.assicurazione)?.let { "assicurazione" to it }, tagliando?.let { "tagliando" to it })
        .minByOrNull { it.second } ?: return null
    val g = ChronoUnit.DAYS.between(oggi, quando)
    return when {
        g == 0L -> "$nome oggi"
        g == 1L -> "$nome domani"
        g > 1 -> "$nome tra $g giorni"
        else -> "$nome ${if (nome == "revisione" || nome == "assicurazione") "scaduta" else "scaduto"} da ${-g} ${if (g == -1L) "giorno" else "giorni"}"
    }
}

@Composable
fun ImpostazioniScheda(a: MainActivity, tick: Int) {
    val imp = remember { Impostazioni(a) }
    var pagina by rememberSaveable { mutableStateOf<String?>(null) }
    var allarmi by remember { mutableStateOf(Allarmi.leggi(a.filesDir)) }
    var modificaAllarme by remember { mutableStateOf<Allarme?>(null) }
    @Suppress("UNUSED_EXPRESSION") tick   // rilegge permessi, coda e diario ogni secondo
    BackHandler(pagina != null) { pagina = null }

    // ogni sottopagina si apre dall'inizio; tornando, l'elenco è dov'era
    val scorriElenco = rememberScrollState()
    val scorriPagina = remember(pagina) { ScrollState(0) }
    Column(Modifier.fillMaxSize().verticalScroll(if (pagina == null) scorriElenco else scorriPagina).padding(bottom = 28.dp)) {
        when (pagina) {
            null -> Elenco(a, imp, allarmi, tick) { pagina = it }
            "auto" -> { Testata("La Golf") { pagina = null }; Auto(a, imp, tick) }
            "allarmi" -> { Testata("Allarmi") { pagina = null }; AllarmiPagina(a, imp, allarmi, { allarmi = it }) { modificaAllarme = it } }
            "errori" -> { Testata("Errori delle centraline") { pagina = null }; Errori(a, imp) }
            "hud" -> { Testata("HUD") { pagina = null }; Hud(a, imp) }
            "radio" -> { Testata("App dell'autoradio") { pagina = null }; Autoradio(a, imp, tick) }
            "casa" -> { Testata("Invio a casa") { pagina = null }; Casa(a, imp) }
            "controlli" -> { Testata("Controlli") { pagina = null }; Controlli(a, imp, tick) }
            "diario" -> {
                Testata("Diario") { pagina = null }
                Sezione("Ultimi eventi") {
                    Text(Diario.leggi(a).ifEmpty { "nessun evento" }, fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                        color = C.tenue, lineHeight = 16.sp, letterSpacing = 0.sp)
                }
            }
        }
    }

    modificaAllarme?.let { al ->
        var soglia by remember(al) { mutableStateOf(fmt(al.soglia)) }
        var cond by remember(al) { mutableStateOf(fmt(al.condSoglia)) }
        val s = Sensori.di(al.sensore)
        val c = al.condSensore?.let { Sensori.di(it) }
        AlertDialog({ modificaAllarme = null }, title = { Text(al.nome) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (s?.sino != true) CampoTesto(soglia, { soglia = it }, "${s?.nome ?: al.sensore} ${if (al.sopra) "sopra" else "sotto"} (${s?.unita})", tastiera = Numeri)
                else Text("Scatta quando la ${s.nome.lowercase()} si accende.")
                if (c != null) CampoTesto(cond, { cond = it }, "solo con ${c.nome.lowercase()} ${if (al.condSopra) "sopra" else "sotto"} (${c.unita})", tastiera = Numeri)
                Text("Suona se la condizione dura 3 secondi; non si ripete prima di 5 minuti.", color = C.tenue, fontSize = 12.sp)
            }
        }, confirmButton = {
            TextButton({
                val n = al.copy(soglia = soglia.replace(',', '.').toDoubleOrNull() ?: al.soglia,
                    condSoglia = cond.replace(',', '.').toDoubleOrNull() ?: al.condSoglia)
                allarmi = allarmi.map { if (it.id == al.id) n else it }; Allarmi.salva(a.filesDir, allarmi); modificaAllarme = null
            }) { Text("Salva") }
        }, dismissButton = { TextButton({ modificaAllarme = null }) { Text("Annulla") } })
    }
}

/** La pagina principale: stato in cima, poi le voci a gruppi. */
@Composable
private fun Elenco(a: MainActivity, imp: Impostazioni, allarmi: List<Allarme>, tick: Int, apri: (String) -> Unit) {
    @Suppress("UNUSED_EXPRESSION") tick   // senza, Compose la salta e lo stato resta quello di quando si è aperta
    Titolone("Impostazioni")

    // stato dell'invio a casa: verde se tutto è partito, ambra se c'è qualcosa in coda (toccando si invia)
    val coda = Coda.inAttesa(a)
    val scartati = Coda.scartati(a).list()?.size ?: 0
    Row(Modifier.scheda().clickable { a.inviaCoda() }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        val ok = coda == 0
        Icon(if (ok) Icons.Default.CheckCircle else Icons.Default.Refresh, null, Modifier.size(30.dp), tint = if (ok) C.verde else C.ambra)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(if (imp.url.isEmpty()) "Dati solo sul telefono" else if (ok) "Tutto inviato a casa" else "$coda file da inviare a casa", color = C.testo, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text("Ultimo viaggio ${imp.ultimoViaggio}".replace("km/l", "km/\u2060l") + if (scartati > 0) " · $scartati scartati" else "", color = C.tenue, fontSize = 14.sp)
        }
        if (!ok) Text("Invia", color = C.azzurro, fontWeight = FontWeight.SemiBold)
    }

    Gruppo("Collegamenti") {
        RigaVoce(Icone.bluetooth, C.azzurro, "Dongle OBD",
            if (imp.dongle.isEmpty()) "da scegliere" else imp.dongleNome + " · " + if (imp.dongleBle) "BLE" else "Bluetooth classico") { a.scegliDongle() }
        Linea()
        RigaVoce(Icone.musica, C.rosso, "Autoradio", imp.autoradioNome.ifEmpty { "da scegliere" } + " · avvia il viaggio da sola") { a.scegliAutoradio() }
        Linea()
        RigaVoce(Icone.tachimetro, C.indaco, "App dell'autoradio", if (imp.radioAttiva) "accesa al posto di Android Auto · musica e internet automatici" else "spenta · abbinamento, musica e internet automatici") { apri("radio") }
        Linea()
        var orologio by remember { mutableStateOf(imp.orologio) }
        Column(Modifier.padding(16.dp)) {
            val visto = if (imp.orologioVisto == 0L) "mai collegato" else "ultimo " + java.text.SimpleDateFormat("dd/MM HH:mm", Locale.ITALY).format(java.util.Date(imp.orologioVisto))
            Interruttore("Orologio", (if (!orologio) "spento" else if (!a.ha(android.Manifest.permission.BLUETOOTH_ADVERTISE)) "manca il permesso per le notifiche" else "casa, notifiche e chiamate") + " · " + visto, orologio) { orologio = it; imp.orologio = it; org.prandoni.autoobd.Orologio.decidiPresto(a) }
        }
        Linea()
        if (imp.autoradio.isNotEmpty()) {
            val rubrica = a.rubricaCondivisa()
            RigaVoce(Icons.Default.Person, if (rubrica == false) C.verde else C.ambra, "Rubrica all'autoradio", when (rubrica) {
                false -> "spenta · il dongle non viene disturbato"
                true -> "accesa, fa cadere il dongle · tocca per spegnerla"
                null -> "stato non leggibile · tocca per controllare"
            }) { a.apriRubrica() }
            Linea()
        }
        var sosta by remember { mutableStateOf(imp.sostaMax) }
        Column(Modifier.padding(16.dp)) {
            Text("Sosta a quadro spento", color = C.testo, fontSize = 17.sp)
            Nota("Quanto il viaggio resta aperto se sei ancora collegato all'autoradio.")
            val tempi = listOf(10, 30, 60, 120)
            Segmenti(listOf("10 min", "30 min", "1 h", "2 h"), tempi.indexOf(sosta), Modifier.fillMaxWidth().padding(top = 12.dp)) { sosta = tempi[it]; imp.sostaMax = sosta }
        }
    }

    Gruppo("La Golf") {
        val d = imp.datiAuto
        RigaVoce(Icone.auto, C.grigio, "Dati dell'auto e scadenze",
            listOfNotNull(d.kmTotali?.let { "%,.0f km".format(Locale.ITALY, it) }, "serbatoio ${fmt(d.serbatoio)} l",
                prossimaScadenza(d, LocalDate.now()),
                d.daInserire(LocalDate.now()).size.takeIf { it > 0 }?.let { "$it da controllare" }).joinToString(" · ")) { apri("auto") }
        Linea()
        var riallinea by remember { mutableStateOf(false) }
        RigaVoce(Icons.Default.Refresh, C.ottanio, "Riallinea i km", "se il dongle era spento: scrivi i km del cruscotto") { riallinea = true }
        if (riallinea) RiallineaDialogo(a) { riallinea = false }
        Linea()
        val attivi = allarmi.filter { it.attivo }
        RigaVoce(Icons.Default.Notifications, C.rosso, "Allarmi",
            if (attivi.isEmpty()) "tutti spenti" else "${attivi.size} attivi su ${allarmi.size} · voce ${if (imp.voce) "accesa" else "spenta"}") { apri("allarmi") }
        Linea()
        val g = imp.guasti
        RigaVoce(Icons.Default.Warning, if (g.isEmpty()) C.verde else C.ambra, "Errori delle centraline",
            when {
                imp.guastiOra == 0L -> "si leggono al prossimo viaggio"
                g.isEmpty() -> "nessuno all'ultima lettura"
                else -> "${g.size} in memoria · " + g.map { it.centralina }.distinct().joinToString(", ").lowercase()
            }) { apri("errori") }
    }

    Gruppo("Guida") {
        RigaVoce(Icone.tachimetro, C.indaco, "HUD sul parabrezza",
            (Sensori.di(imp.hudPrincipale)?.nome ?: imp.hudPrincipale) + " · " + COLORI_HUD.getOrNull(imp.hudColore)?.first?.lowercase() +
                if (notificheConcesse(a)) " · svolte di Maps" else "") { apri("hud") }
    }

    Gruppo("Aspetto") {
        var tema by remember { mutableStateOf(imp.tema) }
        Column(Modifier.padding(16.dp)) {
            Text("Tema", color = C.testo, fontSize = 17.sp)
            Nota("HUD e vista 3D restano sempre scuri.")
            val temi = listOf(1, 2, 0)
            Segmenti(listOf("Scuro", "Chiaro", "Come il telefono"), temi.indexOf(tema), Modifier.fillMaxWidth().padding(top = 12.dp)) { tema = temi[it]; a.cambiaTema(tema) }
        }
    }

    Gruppo("Casa e sistema") {
        RigaVoce(Icons.Default.Home, C.azzurro, "Invio a casa", imp.url.removePrefix("https://").removePrefix("http://").ifEmpty { "da impostare" }) { apri("casa") }
        Linea()
        val mancano = controlli(a, imp).count { !it.first }
        RigaVoce(if (mancano == 0) Icons.Default.CheckCircle else Icons.Default.Warning, if (mancano == 0) C.verde else C.rosso,
            "Controlli", if (mancano == 0) "tutto a posto" else "$mancano da sistemare") { apri("controlli") }
        Linea()
        RigaVoce(Icons.AutoMirrored.Filled.List, C.grigio, "Diario", "ultimi eventi dell'app") { apri("diario") }
        Linea()
        RigaVoce(Icons.Default.Settings, C.grigio, "Impostazioni di Android", "permessi, batteria, notifiche dell'app") {
            a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}")))
        }
    }
    // di chi è l'app
    Column(Modifier.fillMaxWidth().padding(top = 36.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(15.dp))) {
            for (strato in listOf(R.drawable.icona_fondo, R.drawable.icona_segno)) Image(painterResource(strato), null, Modifier.fillMaxSize().scale(1.45f))
        }
        Text("Auto OBD", color = C.testo, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
        Nota("Versione ${a.versione()}")
        Nota("© 2026 Paolo Prandoni. Tutti i diritti riservati.", Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun Auto(a: MainActivity, imp: Impostazioni, tick: Int) {
    @Suppress("UNUSED_EXPRESSION") tick
    val mancano = imp.datiAuto.daInserire(LocalDate.now())
    if (mancano.isNotEmpty()) Sezione("Da inserire a mano") {
        Nota("Questi dati non si possono leggere dall'auto né da internet. Scrivili qui sotto in \"Dati dell'auto\".")
        mancano.forEach { (dato, dove) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, "manca", Modifier.size(22.dp), tint = C.ambra)
                Column(Modifier.padding(start = 12.dp)) { Text(dato, color = C.testo, fontSize = 16.sp); Text(dove, color = C.tenue, fontSize = 13.sp) }
            }
        }
    }
    if (imp.vin.isNotEmpty() || imp.supportati.isNotEmpty()) Sezione("Letti dall'auto") {
        Identita.daTelaio(imp.vin).forEach { (nome, v) -> RigaValore(nome, v) }
        val centraline = Identita.daCentraline(imp.identita.orEmpty(), "Cambio" in imp.mute)
        centraline.forEach { (nome, v) -> RigaValore(nome, v) }
        if (centraline.none { it.first == "Motore" }) RigaValore("Motore", if (imp.identita == null) "al prossimo viaggio" else "non dichiarato", C.tenue)
        if (imp.vin.isNotEmpty()) RigaValore("Telaio", imp.vin, C.tenue)
        if (imp.supportati.isNotEmpty()) RigaValore("Sensori disponibili", "${imp.supportati.size}", C.tenue)
    }
    DatiAutoSezione(a)
}

@Composable
private fun AllarmiPagina(a: MainActivity, imp: Impostazioni, allarmi: List<Allarme>, cambia: (List<Allarme>) -> Unit, modifica: (Allarme) -> Unit) {
    var voce by remember { mutableStateOf(imp.voce) }
    var ripeti by remember { mutableStateOf(imp.ripetiDongle) }
    Sezione("Quali allarmi") {
        Nota("Tocca un allarme per cambiare la soglia.")
        allarmi.forEach { al ->
            Row(Modifier.fillMaxWidth().clickable { modifica(al) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(al.nome, color = if (al.attivo) C.testo else C.tenue)
                    Text(Allarmi.testo(al), color = C.tenue, fontSize = 13.sp)
                }
                Levetta(al.attivo) { on -> val n = allarmi.map { if (it.id == al.id) it.copy(attivo = on) else it }; Allarmi.salva(a.filesDir, n); cambia(n) }
            }
        }
    }
    Sezione("Voce") {
        Interruttore("Voce in italiano", "Oltre al suono e alla notifica", voce) { voce = it; imp.voce = it }
        Interruttore("Ripeti se il dongle è spento", "Promemoria ogni minuto, finché non si collega", ripeti) { ripeti = it; imp.ripetiDongle = it }
        var voci by remember { mutableStateOf(emptyList<android.speech.tts.Voice>()) }
        var voceNome by remember { mutableStateOf(imp.voceNome) }
        var aperto by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { a.conVoce { voci = Voce.italiane(it) } }
        Box {
            Row(Modifier.fillMaxWidth().clickable { aperto = true }.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Voce", Modifier.padding(end = 12.dp), fontSize = 16.sp)
                Text(voci.firstOrNull { it.name == voceNome }?.let(Voce::etichetta) ?: "Automatica", Modifier.weight(1f), color = C.tenue, fontSize = 16.sp, textAlign = TextAlign.End)
            }
            DropdownMenu(aperto, { aperto = false }) {
                DropdownMenuItem({ Text("Automatica (la migliore senza internet)") }, { voceNome = ""; imp.voceNome = ""; aperto = false; a.provaAllarme() })
                voci.forEach { v ->
                    DropdownMenuItem({ Text(Voce.etichetta(v), color = if (v.name == voceNome) C.azzurro else C.testo) },
                        { voceNome = v.name; imp.voceNome = v.name; aperto = false; a.provaAllarme() })
                }
            }
        }
        Nota("Scegliendo una voce la senti subito. Quelle che chiedono internet in auto possono restare mute senza linea.")
        PulsanteTenue("Prova suono e voce") { a.provaAllarme() }
    }
}

/** Ogni errore in parole semplici (tabella codici.csv): che pezzo è, cosa comporta, cosa fare. */
@Composable
private fun Errori(a: MainActivity, imp: Impostazioni) {
    val guasti = imp.guasti
    val quando = imp.guastiOra
    val mute = imp.mute
    val tabella = remember { Codici.di(a) }
    Nota(if (quando == 0L) "Ancora nessuna lettura: si fa da sola a ogni viaggio, 20 secondi dopo il collegamento al dongle."
        else "Ultima lettura: " + java.text.SimpleDateFormat("d MMMM 'alle' HH:mm", Locale.ITALY).format(java.util.Date(quando)), Modifier.padding(horizontal = 20.dp))
    if (quando != 0L && guasti.isEmpty()) Sezione("Nessun errore") { Nota("Nessun guasto nelle centraline che hanno risposto.") }
    guasti.groupBy { it.centralina }.forEach { (centralina, g) ->
        Gruppo(centralina) {
            g.forEachIndexed { i, e ->
                val v = remember(e) { tabella.spiega(e.centralina, e.codice) }
                if (i > 0) Linea(16)
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(when { centralina in mute -> "Non riletto"; e.presente -> "Presente adesso"; else -> "Memorizzato" },
                        color = if (e.presente) C.rosso else C.ambra, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(v.titolo, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(v.effetto, color = C.tenue, fontSize = 15.sp)
                    Text("Cosa fare", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                    Text(v.cosaFare, color = C.tenue, fontSize = 15.sp)
                    Text("Codice ${e.codice}" + if (v.nota.isEmpty()) "" else ". ${v.nota}", color = C.tenue, fontSize = 13.sp)
                }
            }
        }
    }
    if (mute.isNotEmpty()) Sezione("Senza risposta") {
        Text(mute.joinToString(", "), fontSize = 16.sp)
        Nota("Qui gli errori non si sono potuti leggere: la Golf può non avere quella centralina, oppure era occupata. «Leggi adesso» insiste con tutte.")
    }
    Column(Modifier.padding(start = Rientro, end = Rientro, top = 24.dp)) {
        Pulsante("Leggi adesso") {
            if (ViaggioService.attivo) { ViaggioService.leggiGuasti = true; a.avviso("Lettura chiesta al dongle: l'esito arriva in una notifica") }
            else a.avviso("Prima accendi il quadro e aspetta che il viaggio sia collegato al dongle")
        }
    }
    Sezione("Cancella la memoria guasti") {
        var chiedi by remember { mutableStateOf(false) }
        Nota("Per tutte le centraline che hanno errori. Serve il quadro acceso e il motore spento. Solo a guasto riparato: se c'è ancora, la spia torna subito. " +
            "L'airbag (per esempio dopo aver staccato e riattaccato un connettore) spegne la spia al giro di quadro successivo.")
        PulsanteTenue("Cancella tutti gli errori", colore = C.rosso) {
            if (ViaggioService.attivo) chiedi = true
            else a.avviso("Prima accendi il quadro (motore spento) e aspetta che il viaggio sia collegato al dongle")
        }
        if (chiedi) AlertDialog({ chiedi = false }, title = { Text("Cancellare tutti gli errori?") },
            text = { Text("Quadro acceso e motore spento, se no la cancellazione può non riuscire. Ci vuole circa un minuto; l'esito, centralina per centralina, arriva in una notifica.") },
            confirmButton = { TextButton({ chiedi = false; ViaggioService.cancellaErrori = true; a.avviso("Richiesta inviata al dongle") }) { Text("Cancella", color = C.rosso) } },
            dismissButton = { TextButton({ chiedi = false }) { Text("Annulla") } })
    }
    Sezione("Pressione delle gomme") {
        Nota("La Golf 7 controlla le gomme dalla velocità delle ruote, senza sensori nelle valvole. L'avviso di pressione bassa non è un " +
            "errore di centralina: non si legge e non si cancella dall'OBD, e non va cancellato da qui. Si gonfiano le quattro gomme " +
            "alla pressione giusta (etichetta nello sportello del carburante), poi si memorizza dal menu dell'auto: Impostazioni → " +
            "Pneumatici (o Controllo pressione) → SET → Conferma. Memorizzare con una gomma sgonfia fa prendere al sistema la pressione sbagliata come giusta.")
        Nota("Se invece la spia lampeggia e poi resta accesa, è un guasto del sistema: compare qui sopra, in ABS/ESP.")
    }
}

@Composable
private fun Hud(a: MainActivity, imp: Impostazioni) {
    var principale by remember { mutableStateOf(imp.hudPrincipale) }
    var secondari by remember { mutableStateOf(imp.hudSecondari) }
    var specchio by remember { mutableStateOf(imp.hudSpecchio) }
    var ruota by remember { mutableStateOf(imp.hudRuota) }
    var specchioPlancia by remember { mutableStateOf(imp.planciaSpecchio) }
    var colore by remember { mutableStateOf(imp.hudColore) }
    var costo by remember { mutableStateOf(imp.hudCosto) }
    var scegli by remember { mutableStateOf<Int?>(null) }     // 0 = principale, 1 = secondari
    Nota("Appoggia il telefono sotto il parabrezza e aprilo dal pulsante HUD della plancia.", Modifier.padding(horizontal = 20.dp))
    Gruppo("Cosa mostra") {
        RigaVoce(Icone.tachimetro, C.indaco, "Valore grande", Sensori.di(principale)?.nome ?: principale) { scegli = 0 }
        Linea()
        RigaVoce(Icons.AutoMirrored.Filled.List, C.indaco, "Valori piccoli", secondari.mapNotNull { Sensori.di(it)?.nome }.joinToString(" · ").ifEmpty { "nessuno" }) { scegli = 1 }
        Linea()
        val notifiche = notificheConcesse(a)
        RigaVoce(Icons.Default.Notifications, if (notifiche) C.verde else C.ambra, "Prossima svolta da Maps o Waze",
            if (notifiche) "accesso alle notifiche concesso" else "serve l'accesso alle notifiche: tocca per concederlo") {
            a.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        Linea()
        val quieto = Quieto.concesso(a)
        RigaVoce(Icons.Default.Notifications, if (quieto) C.verde else C.ambra, "Nessun avviso sopra l'HUD",
            if (quieto) "\"Non disturbare\" si accende solo con l'HUD aperto; le chiamate passano" else "serve l'accesso a \"Non disturbare\": tocca per concederlo") {
            a.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }
    }
    Sezione("Costo del viaggio") {
        Interruttore("Contatore in euro", "Cresce mentre guidi: benzina consumata e caselli passati", costo) { costo = it; imp.hudCosto = it }
    }
    Sezione("Sul vetro") {
        Interruttore("Specchia destra-sinistra", "Così sul vetro si legge dritto", specchio) { specchio = it; imp.hudSpecchio = it }
        Interruttore("Capovolgi", "Se sul vetro lo vedi sottosopra", ruota) { ruota = it; imp.hudRuota = it }
        Interruttore("Specchia la plancia a tutto schermo", "Per usare le tue plance strumenti come HUD", specchioPlancia) { specchioPlancia = it; imp.planciaSpecchio = it }
        Text("Colore", fontSize = 16.sp)
        Segmenti(COLORI_HUD.map { it.first }, colore, Modifier.fillMaxWidth()) { colore = it; imp.hudColore = it }
    }
    Nota("Il limite di velocità arriva da OpenStreetMap durante il viaggio: oltre il limite il cartello lampeggia e suona un bip.",
        Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
    scegli?.let { quale ->
        val adatti = Sensori.disponibili(imp.supportati).filter { !it.sino }
        AlertDialog({ scegli = null }, title = { Text(if (quale == 0) "Valore grande" else "Valori piccoli (al massimo due)") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                adatti.forEach { s ->
                    val scelto = if (quale == 0) s.id == principale else s.id in secondari
                    Row(Modifier.fillMaxWidth().clickable {
                            if (quale == 0) { principale = s.id; imp.hudPrincipale = s.id; scegli = null }
                            else { secondari = if (scelto) secondari - s.id else (secondari + s.id).takeLast(2); imp.hudSecondari = secondari }
                        }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(s.nome, Modifier.weight(1f), color = C.testo)
                        if (scelto) Icon(Icons.Default.Check, "scelto", tint = C.azzurro)
                    }
                }
            }
        }, confirmButton = { TextButton({ scegli = null }) { Text("Fatto") } })
    }
}

@Composable
private fun Casa(a: MainActivity, imp: Impostazioni) = Sezione("Home Assistant") {
    var url by remember { mutableStateOf(imp.url) }
    var token by remember { mutableStateOf(imp.token) }
    var cc by remember { mutableStateOf(imp.cilindrata.toString()) }
    Nota("Dove l'app manda viaggi, rifornimenti e dati dell'auto. Facoltativo: senza indirizzo resta tutto sul telefono.")
    CampoTesto(url, { url = it }, "Indirizzo")
    CampoTesto(token, { token = it }, "Token", aspetto = PasswordVisualTransformation())
    CampoTesto(cc, { cc = it.filter(Char::isDigit) }, "Cilindrata in cc", tastiera = Numeri)
    Nota("La cilindrata serve solo se manca il sensore MAF.")
    PulsanteTenue("Incolla token") { a.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.let { token = it.toString().trim() } }
    Pulsante("Salva e prova") {
        imp.url = url.trim().trimEnd('/'); imp.token = token.trim(); imp.cilindrata = cc.toIntOrNull() ?: 1395
        a.prova()
    }
}

@Composable
private fun Controlli(a: MainActivity, imp: Impostazioni, tick: Int) = Sezione("Perché parta da sola in auto") {
    @Suppress("UNUSED_EXPRESSION") tick
    val voci = controlli(a, imp)
    voci.forEach { (ok, t) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (ok) Icons.Default.CheckCircle else Icons.Default.Warning, if (ok) "a posto" else "manca", Modifier.size(22.dp), tint = if (ok) C.verde else C.rosso)
            Text(t, Modifier.padding(start = 12.dp), fontSize = 16.sp)
        }
    }
    if (voci.any { !it.first }) {
        PulsanteTenue("Concedi permessi") { a.chiediPermessi() }
        PulsanteTenue("Posizione \"Consenti sempre\"") { a.chiediPosizioneSempre() }
        PulsanteTenue("Batteria senza restrizioni") { a.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${a.packageName}"))) }
    }
}

private fun fmt(v: Double) = if (v % 1.0 == 0.0) "%.0f".format(Locale.ITALY, v) else "%.1f".format(Locale.ITALY, v)
