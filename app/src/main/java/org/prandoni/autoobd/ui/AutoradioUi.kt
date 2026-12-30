package org.prandoni.autoobd.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.prandoni.autoobd.AppRadio
import org.prandoni.autoobd.Abbina
import org.prandoni.autoobd.Avvio
import org.prandoni.autoobd.Guscio
import org.prandoni.autoobd.Impostazioni
import org.prandoni.autoobd.MainActivity
import org.prandoni.autoobd.Musica
import org.prandoni.autoobd.RadioService

/** Pagina Impostazioni → App dell'autoradio: abbinamento, musica e internet automatici. */
@Composable
internal fun Autoradio(a: MainActivity, imp: Impostazioni, tick: Int) {
    @Suppress("UNUSED_EXPRESSION") tick
    val stato by RadioService.stato.collectAsStateWithLifecycle()
    var attiva by remember(imp.radioAttiva) { mutableStateOf(imp.radioAttiva) }
    val abbinata = imp.radioChiave != null

    Sezione("Collegamento") {
        RigaValore("Radio", if (abbinata) "abbinata" else "da abbinare", if (abbinata) C.verde else C.ambra)
        RigaValore("Adesso", stato, C.tenue)
        Interruttore("Usa l'app Golf in auto", "Android Auto si spegne da solo, e torna quando spegni questa voce", attiva) {
            attiva = it; imp.radioAttiva = it; if (!it) RadioService.ferma(a); Guscio.androidAuto(a, imp)
        }
        Pulsante(if (abbinata) "Abbina un'altra radio" else "Abbina la radio") { RadioService.abbina(a); a.avviso("Sulla radio tocca Abbina: hai 3 minuti") }
        if (abbinata) {
            PulsanteTenue("Prova il collegamento adesso") { RadioService.avvia(a, "prova dalle impostazioni", true) }
            PulsanteTenue("Dimentica la radio", colore = C.rosso) { imp.radioChiave = null; imp.radioAttiva = false; attiva = false; RadioService.scollega(); RadioService.ferma(a); Guscio.androidAuto(a, imp) }
        }
    }

    var elenco by remember { mutableStateOf(false) }
    var scelti by remember { mutableStateOf(AppRadio.scelti(imp)) }
    var audio by remember { mutableStateOf(imp.audioRadio) }
    val manca = remember(tick) { Guscio.manca(a) }
    Sezione("App del telefono sulla radio") {
        val nostra = remember(tick) { Guscio.nostra() }
        val abbinato = remember(tick) { Avvio.abbinato(a) }
        RigaValore("Permessi della radio", when { manca != null -> "da sistemare"; nostra -> "pronti"; else -> "pronti con Shizuku" }, if (manca == null) C.verde else C.ambra, manca)
        if (!abbinato) PulsanteTenue("Abbina il debug wireless", colore = C.ambra) { Abbina.inizia(a) }
        else if (manca != null) PulsanteTenue("Riprova adesso", colore = C.ambra) {
            Guscio.fai(a) { g -> a.runOnUiThread { a.avviso(if (g != null) "Permessi pronti" else Guscio.manca(a) ?: "Permessi non partiti") } }
        }
        if (manca != null || !abbinato) Nota("Servono per mostrare le app sulla radio, accendere l'hotspot, spegnere Android Auto e tenere il telefono " +
            "sveglio. L'abbinamento col debug wireless si fa una volta sola; dopo un riavvio del telefono ripartono da soli al primo Wi-Fi.")
        PulsanteTenue("Scegli le app (${scelti.size})") { elenco = true }
        Interruttore("Audio tramite l'app", "musica e navigatore escono dalla radio via Wi-Fi; spento, via Bluetooth. Le telefonate usano sempre il Bluetooth", audio) { audio = it; imp.audioRadio = it; RadioService.aggiorna() }
    }
    if (elenco) AlertDialog({ elenco = false }, title = { Text("App sulla radio") }, text = {
        val tutte = remember { AppRadio.tutte(a) }
        LazyColumn(Modifier.heightIn(max = 480.dp)) {
            items(tutte, key = { it.pkg }) { x ->
                fun cambia(si: Boolean) { scelti = if (si) scelti + x.pkg else scelti - x.pkg; imp.appRadio = scelti }
                Row(Modifier.fillMaxWidth().toggleable(x.pkg in scelti, role = Role.Checkbox, onValueChange = ::cambia), verticalAlignment = Alignment.CenterVertically) {
                    Text(x.nome, Modifier.weight(1f).padding(vertical = 12.dp), color = C.testo, fontSize = 17.sp); Checkbox(x.pkg in scelti, null)
                }
            }
        }
    }, confirmButton = { TextButton({ elenco = false; RadioService.aggiorna() }) { Text("Fatto") } })

    var auto by remember { mutableStateOf(imp.musicaAuto) }
    var fissa by remember { mutableStateOf(imp.musicaFissa) }
    var ritardo by remember { mutableStateOf(imp.musicaRitardo) }
    var volume by remember { mutableStateOf(imp.musicaVolume) }
    var scegli by remember { mutableStateOf(false) }
    Sezione("Musica all'accensione") {
        Interruttore("Riparti da sola", "appena il telefono si collega all'auto, come fa Android Auto", auto) { auto = it; imp.musicaAuto = it }
        if (auto) {
            RigaValore("App", if (fissa.isEmpty()) "ultima usata" else Musica.nome(a, fissa), C.tenue,
                if (fissa.isEmpty()) imp.musicaUltima.ifEmpty { null }?.let { "adesso: ${Musica.nome(a, it)}" } else null)
            PulsanteTenue("Scegli l'app") { scegli = true }
            Text("Dopo quanto", fontSize = 16.sp)
            val tempi = listOf(0, 3, 8, 15)
            Segmenti(listOf("subito", "3 s", "8 s", "15 s"), tempi.indexOf(ritardo), Modifier.fillMaxWidth()) { ritardo = tempi[it]; imp.musicaRitardo = ritardo }
            Text("Volume del telefono alla partenza", fontSize = 16.sp)
            val livelli = listOf(-1, 50, 75, 100)
            Segmenti(listOf("com'è", "50 %", "75 %", "100 %"), livelli.indexOf(volume), Modifier.fillMaxWidth()) { volume = livelli[it]; imp.musicaVolume = volume }
        }
    }

    var internet by remember { mutableStateOf(imp.internetAuto) }
    var avvisi by remember { mutableStateOf(imp.avvisiRadio) }
    Sezione("Internet e avvisi") {
        Interruttore("Internet automatico", "accende l'hotspot quando sali e lo spegne quando scendi", internet) { internet = it; imp.internetAuto = it }
        Interruttore("Messaggi e avvisi sulla radio", "messaggi, Home Assistant e allarmi della Golf", avvisi) { avvisi = it; imp.avvisiRadio = it }
    }

    if (scegli) AlertDialog({ scegli = false }, title = { Text("Cosa far partire") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for ((p, n) in listOf("" to "Ultima usata in auto") + remember { Musica.app(a) })
                TextButton({ fissa = p; imp.musicaFissa = p; scegli = false }, Modifier.fillMaxWidth()) { Text(n, Modifier.fillMaxWidth().padding(vertical = 4.dp), color = if (p == fissa) C.azzurro else C.testo, fontSize = 17.sp) }
        }
    }, confirmButton = { TextButton({ scegli = false }) { Text("Chiudi") } })
}

/** Il numero dell'abbinamento, sopra qualunque scheda dell'app. */
@Composable
fun ConfermaRadio() {
    val n by RadioService.numero.collectAsStateWithLifecycle()
    n?.let {
        AlertDialog({}, title = { Text("È lo stesso numero?") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${it.take(3)} ${it.drop(3)}", style = Cifre, fontSize = 44.sp, color = C.testo)
                Nota("Conferma solo se sull'autoradio c'è lo stesso numero.")
            }
        }, confirmButton = { TextButton({ RadioService.rispondiNumero(true) }) { Text("Sì, abbina") } },
            dismissButton = { TextButton({ RadioService.rispondiNumero(false) }) { Text("No") } })
    }
}
