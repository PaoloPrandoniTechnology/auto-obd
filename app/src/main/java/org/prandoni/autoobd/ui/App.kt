package org.prandoni.autoobd.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.delay
import org.prandoni.autoobd.Sensori
import org.prandoni.autoobd.DalVivo
import org.prandoni.autoobd.Impostazioni
import org.prandoni.autoobd.MainActivity
import org.prandoni.autoobd.Quieto
import org.prandoni.autoobd.ViaggioService

private data class Scheda(val nome: String, val icona: ImageVector)
private val SCHEDE by lazy { listOf(Scheda("Plancia", Icone.tachimetro), Scheda("Viaggi", Icone.percorso), Scheda("Impostazioni", Icons.Default.Settings)) }

@Composable
fun App(a: MainActivity) {
    var scheda by rememberSaveable { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }
    val istante by DalVivo.stato.collectAsState()
    val imp = remember { Impostazioni(a) }
    val sensori = remember { Sensori.disponibili(imp.supportati) }
    var intero by rememberSaveable { mutableStateOf(false) }
    var hud by rememberSaveable { mutableStateOf(false) }
    var tre by rememberSaveable { mutableStateOf(false) }       // vista di guida 3D

    // tutto schermo: niente barre di sistema (riappaiono per un attimo scorrendo dal bordo), Indietro esce
    val vista = LocalView.current
    DisposableEffect(intero || hud || tre) {
        val c = WindowCompat.getInsetsController(a.window, vista)
        if (intero || hud || tre) { c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; c.hide(WindowInsetsCompat.Type.systemBars()) }
        else c.show(WindowInsetsCompat.Type.systemBars())
        onDispose { }
    }
    BackHandler(intero) { intero = false }
    if (tre) { Vista3DSchermo(a) { tre = false }; return }
    if (hud) { ComeStrumenti { HudVista(a, istante) { hud = false } }; return }
    if (intero) {
        // specchio per usare la plancia come HUD (riflessa sul parabrezza); i tocchi seguono il disegno
        val specchio = remember { Impostazioni(a).planciaSpecchio }
        if (specchio) LifecycleStartEffect(Unit) { Quieto.imposta(a, true); a.window.setHideOverlayWindows(true); onStopOrDispose { Quieto.imposta(a, false); a.window.setHideOverlayWindows(false) } }
        Box(Modifier.fillMaxSize().background(C.fondo).graphicsLayer { scaleX = if (specchio) -1f else 1f }) { PlanciaScheda(a.filesDir, sensori, istante, imp.paginaPlancia, { imp.paginaPlancia = it }, true, onHud = { hud = true }, on3D = { tre = true }) { intero = it } }
        return
    }

    Scaffold(containerColor = C.fondo,
        topBar = { BarraStato(a, tick) },
        bottomBar = {
            BarraSchede(scheda) { scheda = it }
        }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (scheda) {
                0 -> PlanciaScheda(a.filesDir, sensori, istante, imp.paginaPlancia, { imp.paginaPlancia = it }, false, onHud = { hud = true }, on3D = { tre = true }) { intero = it }
                1 -> ViaggiScheda(a)
                else -> ImpostazioniScheda(a, tick / 5)      // Bluetooth, rubrica, coda, permessi: ogni 5 s basta
            }
        }
    }
}

/** In basso: icona e nome, quella aperta nel colore dell'app. */
@Composable
private fun BarraSchede(scelta: Int, scegli: (Int) -> Unit) = Column(Modifier.fillMaxWidth().background(C.scheda).navigationBarsPadding()) {
    HorizontalDivider(thickness = 0.5.dp, color = C.bordo)
    Row(Modifier.fillMaxWidth()) {
        SCHEDE.forEachIndexed { i, s ->
            val colore = if (i == scelta) C.azzurro else C.tenue
            Column(Modifier.weight(1f).selectable(i == scelta, role = Role.Tab) { scegli(i) }.padding(top = 8.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(s.icona, null, Modifier.size(26.dp), tint = colore)
                Text(s.nome, color = colore, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

/** Barra sottile in alto: stato del viaggio e pulsante Avvia/Ferma. */
@Composable
private fun BarraStato(a: MainActivity, tick: Int) {
    @Suppress("UNUSED_EXPRESSION") tick
    val st = ViaggioService.stato
    val attivo = ViaggioService.attivo
    val (colore, titolo) = when {
        st.startsWith("Viaggio ·") -> C.verde to "In viaggio"
        st.startsWith("Sosta ·") -> C.azzurro to "In sosta"
        attivo -> C.ambra to "In attesa del dongle"
        else -> C.grigio to "Nessun viaggio in corso"
    }
    Row(Modifier.fillMaxWidth().background(C.fondo).statusBarsPadding().heightIn(min = 52.dp).padding(start = 20.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(colore, CircleShape))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(titolo, fontSize = 15.sp, color = if (attivo) C.testo else C.tenue, fontWeight = FontWeight.Medium)
            if (attivo) Text(st, fontSize = 13.sp, color = C.tenue, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Capsula(if (attivo) "Ferma" else "Avvia", if (attivo) C.rosso else C.azzurro) { if (attivo) a.fermaViaggio() else a.avviaViaggio() }
    }
}
