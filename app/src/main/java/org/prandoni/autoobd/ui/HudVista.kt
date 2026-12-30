package org.prandoni.autoobd.ui

import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.LifecycleStartEffect
import org.prandoni.autoobd.Istante
import org.prandoni.autoobd.Gps
import org.prandoni.autoobd.DalVivo
import org.prandoni.autoobd.Svolta
import org.prandoni.autoobd.Limiti
import org.prandoni.autoobd.Navigatore
import org.prandoni.autoobd.Hud
import org.prandoni.autoobd.Impostazioni
import org.prandoni.autoobd.MainActivity
import org.prandoni.autoobd.Quieto
import org.prandoni.autoobd.Sensori
import org.prandoni.autoobd.Suono

val COLORI_HUD = listOf("Bianco" to Color.White, "Verde" to Color(0xFF69F0AE), "Azzurro" to Color(0xFF4FC3F7))

/**
 * Modalità HUD: il telefono sotto il parabrezza, l'immagine riflessa sul vetro. Sfondo nero puro (sul vetro non si vede),
 * cifre enormi, immagine specchiata. Esce con Indietro o tenendo premuto.
 */
@Composable
fun HudVista(a: MainActivity, istante: Istante, onEsci: () -> Unit) {
    val imp = remember { Impostazioni(a) }
    val principale = remember { Sensori.di(imp.hudPrincipale) ?: Sensori.di("velocita")!! }
    val secondari = remember { (imp.hudSecondari + if (imp.hudCosto) listOf("costo_viaggio") else emptyList()).distinct().mapNotNull { Sensori.di(it) } }
    val colore = COLORI_HUD.getOrElse(imp.hudColore) { COLORI_HUD[0] }.second
    val specchio = imp.hudSpecchio; val ruota = imp.hudRuota

    // orizzontale, luminosità al massimo, schermo acceso: tutto torna com'era all'uscita
    val vista = LocalView.current
    DisposableEffect(Unit) {
        val prima = a.requestedOrientation
        a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        a.window.attributes = a.window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL }
        vista.keepScreenOn = true
        onDispose {
            a.requestedOrientation = prima
            a.window.attributes = a.window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
            vista.keepScreenOn = false
        }
    }
    // Samsung a volte stacca il lettore di notifiche e Android non lo riattacca: senza, la freccia di Maps non arriva
    LaunchedEffect(Unit) {
        runCatching { android.service.notification.NotificationListenerService.requestRebind(
            android.content.ComponentName(a, org.prandoni.autoobd.NavigatoreListener::class.java)) }
    }
    BackHandler { onEsci() }
    var suggerimento by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(4000); suggerimento = false }
    val limite by Limiti.attuale.collectAsState()
    val limitiPronti by Limiti.pronto.collectAsState()
    val svolta by Navigatore.svolta.collectAsState()
    // casello appena passato: nome e prezzo per 12 secondi
    val passato by DalVivo.passaggio.collectAsState()
    var casello by remember { mutableStateOf<org.prandoni.autoobd.Passaggio?>(null) }
    LaunchedEffect(passato) { casello = passato?.takeIf { System.currentTimeMillis() - it.ms < 12_000 }; delay(12_000); casello = null }
    // GPS proprio dell'HUD: cartello e velocità anche senza viaggio in corso (prima che si colleghi il dongle, o senza dongle)
    var velGps by remember { mutableStateOf<Double?>(null) }
    LifecycleStartEffect(Unit) {
        val gps = Gps(a) { p, ms, dir -> velGps = ms * 3.6; Limiti.posizione(p.latitude, p.longitude, dir, ms, p.accuracy, p.time) }
        gps.avvia()
        // niente sopra l'HUD: né avvisi né finestrelle di altre app
        Quieto.imposta(a, true); a.window.setHideOverlayWindows(true)
        onStopOrDispose { gps.ferma(); Quieto.imposta(a, false); a.window.setHideOverlayWindows(false) }
    }
    val vel = istante.valori["velocita"] ?: istante.valori["vel_gps"] ?: velGps
    val eccesso = Hud.eccesso(vel, limite)
    // si anima solo quando serve: un'animazione sempre accesa ridisegna 60 volte al secondo e scalda il telefono al sole
    val lampeggio = if (istante.allarmi.isNotEmpty() || eccesso) rememberInfiniteTransition(label = "allarme").animateFloat(1f, 0.15f,
        infiniteRepeatable(tween(450), RepeatMode.Reverse), label = "allarme").value else 1f
    // un avviso a ogni superamento: si riarma solo tornando sotto il limite (non basta oscillare attorno alla soglia)
    val tono = remember { try { Suono.traccia() } catch (_: Exception) { null } }
    DisposableEffect(Unit) { onDispose { tono?.release() } }
    var armato by remember { mutableStateOf(true) }
    val sotto = vel != null && limite != null && vel < limite!!
    LaunchedEffect(eccesso, sotto) {
        if (eccesso && armato) { tono?.let(Suono::suona); armato = false }
        else if (sotto) armato = true
    }

    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures(onLongPress = { onEsci() }) }) {
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { scaleX = if (specchio) -1f else 1f; rotationZ = if (ruota) 180f else 0f }
            .padding(horizontal = 24.dp, vertical = 12.dp)) {
            val h = maxHeight.value
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (istante.allarmi.isNotEmpty()) Text(istante.allarmi.mapNotNull { Sensori.di(it)?.nome }.joinToString(" · ").uppercase(),
                    color = Color(0xFFEF5350).copy(alpha = lampeggio), fontSize = (h * 0.09f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Row(verticalAlignment = Alignment.Bottom) {
                    val rosso = eccesso && principale.id in setOf("velocita", "vel_gps")
                    Text(Hud.testo(istante.valori[principale.id] ?: if (principale.id in setOf("velocita", "vel_gps")) vel else null, principale.dec), color = if (rosso) Color(0xFFEF5350) else colore, fontSize = (h * 0.42f).sp,
                        fontWeight = FontWeight.Bold, style = Cifre, lineHeight = (h * 0.44f).sp)
                    Text(" " + principale.unita, color = colore.copy(alpha = 0.7f), fontSize = (h * 0.08f).sp, modifier = Modifier.padding(bottom = (h * 0.07f).dp))
                }
                istante.valori["giri"]?.let { g ->
                    Canvas(Modifier.fillMaxWidth(0.8f).height((h * 0.05f).dp)) {
                        val r = CornerRadius(size.height / 2)
                        drawRoundRect(Color(0xFF202020), cornerRadius = r)
                        val c = when (Hud.fasciaGiri(g)) { 0 -> Color(0xFF69F0AE); 1 -> Color(0xFFFFB74D); else -> Color(0xFFEF5350) }
                        val w = (g / Hud.GIRI_MAX).coerceIn(0.0, 1.0).toFloat() * size.width
                        drawRoundRect(c, Offset.Zero, Size(w, size.height), r)
                        val xr = (Hud.GIRI_ROSSO / Hud.GIRI_MAX).toFloat() * size.width
                        drawLine(Color(0xFFEF5350), Offset(xr, 0f), Offset(xr, size.height), 2.dp.toPx())
                    }
                }
                if (secondari.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = (h * 0.04f).dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    secondari.forEach { s ->
                        val rosso = s.id in istante.allarmi
                        Text("${Hud.testo(istante.valori[s.id], s.dec)} ${s.unita}", color = if (rosso) Color(0xFFEF5350) else colore.copy(alpha = 0.85f),
                            fontSize = (h * 0.11f).sp, fontWeight = FontWeight.SemiBold, style = Cifre)
                    }
                }
                casello?.let { p -> Text("Casello ${p.nome}" + (p.euro?.let { " · %.2f €".format(java.util.Locale.ITALY, it) } ?: ""), color = Color(0xFFFFB74D), fontSize = (h * 0.09f).sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = (h * 0.02f).dp)) }
                if (!istante.inViaggio) Text("in attesa dei dati", color = colore.copy(alpha = 0.5f), fontSize = (h * 0.05f).sp)
            }
            Cartello(limite, limitiPronti, eccesso, lampeggio, (h * 0.3f).dp, Modifier.align(Alignment.TopStart))
            svolta?.let { PannelloSvolta(it, colore, h, Modifier.align(Alignment.TopEnd)) }
        }
        // per chi guarda il telefono direttamente: non specchiato, sparisce dopo 4 s
        if (suggerimento) Text("Tieni premuto o premi Indietro per uscire", color = Color(0xFF808080), fontSize = 13.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp))
    }
}

/**
 * Cartello come quello vero (Codice della strada, Regolamento art. 116): "limite massimo di velocità" (fig. II 50) con
 * bordino bianco, corona rossa larga circa 1/10 del diametro, disco bianco e cifre nere strette; senza limite
 * "via libera" (fig. II 75): disco bianco, bordino nero sottile, fascia di righe nere oblique. Sopra il limite lampeggia.
 * Limite non scritto in OSM ma dedotto (50 in paese, 90 fuori…): corona rossa sbiadita, perché lì può esserci un cartello diverso.
 */
private val ROSSO_CARTELLO = Color(0xFFC1121F)       // rosso segnaletico (RAL 3020)
private val NERO_CARTELLO = Color(0xFF1C1C1C)        // nero segnaletico (RAL 9017)
private val CIFRE_CARTELLO = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
    typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)   // il più vicino all'alfabeto stradale
    color = android.graphics.Color.rgb(0x1C, 0x1C, 0x1C); textAlign = android.graphics.Paint.Align.CENTER
}

@Composable
private fun Cartello(limite: Int?, pronto: Boolean, eccesso: Boolean, lampeggio: Float, lato: androidx.compose.ui.unit.Dp, m: Modifier) {
    Canvas(m.size(lato).graphicsLayer { alpha = if (eccesso) lampeggio else 1f }) {
        val r = size.minDimension / 2; val c = center
        if (!pronto) {
            // dati non ancora arrivati: niente cartello vero (il cerchio rosso vuoto sarebbe "divieto di transito"),
            // solo un cerchio grigio tratteggiato con "– –"
            drawCircle(Color.Gray, r * 0.92f, style = Stroke(r * 0.06f,
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(r * 0.25f, r * 0.17f))))
            CIFRE_CARTELLO.textSize = r * 0.7f; CIFRE_CARTELLO.textScaleX = 1f
            CIFRE_CARTELLO.color = android.graphics.Color.GRAY
            val alto = CIFRE_CARTELLO.fontMetrics.let { it.ascent + it.descent }
            drawContext.canvas.nativeCanvas.drawText("– –", c.x, c.y - alto / 2, CIFRE_CARTELLO)
            return@Canvas
        }
        CIFRE_CARTELLO.color = android.graphics.Color.rgb(0x1C, 0x1C, 0x1C)
        drawCircle(Color.White, r)
        if (limite != null) {
            // pieno anche quando è il limite di legge (OSM senza maxspeed, 4 punti su 5 del viaggio del 17/12): senza cartelli vale quello
            drawCircle(ROSSO_CARTELLO, r * 0.97f)
            drawCircle(Color.White, r * 0.78f)
            val t = limite.toString()
            CIFRE_CARTELLO.textSize = r * (if (t.length >= 3) 0.82f else 0.98f)
            CIFRE_CARTELLO.textScaleX = if (t.length >= 3) 0.82f else 1f
            val alto = CIFRE_CARTELLO.fontMetrics.let { it.ascent + it.descent }   // centratura verticale delle cifre
            drawContext.canvas.nativeCanvas.drawText(t, c.x, c.y - alto / 2, CIFRE_CARTELLO)
        } else {
            drawCircle(NERO_CARTELLO, r * 0.95f, style = Stroke(r * 0.04f))
            val s = r * 0.66f
            for (k in -2..2) {             // cinque righe oblique parallele, da in basso a sinistra a in alto a destra
                val o = k * r * 0.12f
                drawLine(NERO_CARTELLO, Offset(c.x - s + o, c.y + s + o), Offset(c.x + s + o, c.y - s + o), r * 0.055f)
            }
        }
    }
}

/**
 * Prossima svolta: icona di Google Maps dentro un anello che fa da indicatore di distanza. L'arco luminoso parte da ore 12
 * e si consuma in senso orario avvicinandosi alla svolta (piena all'inizio della manovra, al massimo dagli ultimi 1000 m),
 * scorrendo fluido mentre cala; quando si riempie (nuova manovra) lo fa di colpo, perché una ricarica lenta sembrerebbe
 * un'altra indicazione. Sotto i [VICINA] m arco, freccia e distanza diventano ambra, fermi: niente lampeggi, l'arco deve
 * leggersi bene proprio lì. Sotto, la distanza. Solo linee e cifre su nero: sul parabrezza le superfici piene fanno macchia.
 */
private const val VICINA = 100

@Composable
private fun PannelloSvolta(sv: Svolta, colore: Color, h: Float, m: Modifier) {
    val vicina = (sv.metri ?: Int.MAX_VALUE) < VICINA
    val tinta = if (vicina) Color(0xFFFFB74D) else colore
    val arco = remember { androidx.compose.animation.core.Animatable(sv.barra() ?: 1f) }
    val meta = sv.barra() ?: 1f
    LaunchedEffect(meta) {
        if (meta > arco.value) arco.snapTo(meta)           // nuova manovra: piena subito
        else arco.animateTo(meta, tween(900, easing = androidx.compose.animation.core.LinearEasing))
    }
    val quota = arco.value
    val lato = (h * 0.44f).dp          // senza la barra c'è posto: la freccia è la cosa che si guarda di sfuggita
    Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(lato), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2; val spessore = r * 0.09f
                val dentro = Size(2 * (r - spessore), 2 * (r - spessore)); val da = Offset(spessore, spessore)
                drawCircle(tinta.copy(alpha = 0.2f), r - spessore, style = Stroke(spessore))
                if (sv.metri == null) return@Canvas         // senza distanza: solo l'anello tenue
                if (quota > 0.005f) drawArc(tinta, -90f, 360f * quota, false, da, dentro,
                    style = Stroke(spessore, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }
            sv.icona?.let { androidx.compose.foundation.Image(it.asImageBitmap(), null, Modifier.size(lato * 0.66f), colorFilter = ColorFilter.tint(tinta)) }
        }
        sv.metri?.let { metri ->
            val (n, u) = Navigatore.distanza(metri).split(' ').let { it[0] to it.getOrElse(1) { "" } }
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = (h * 0.015f).dp)) {
                Text(n, color = tinta, fontSize = (h * 0.09f).sp, fontWeight = FontWeight.Bold, style = Cifre)
                Text(" $u", color = tinta.copy(alpha = 0.7f), fontSize = (h * 0.05f).sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = (h * 0.012f).dp))
            }
        }
    }
}
