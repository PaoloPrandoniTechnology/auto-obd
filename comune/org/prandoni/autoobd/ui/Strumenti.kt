package org.prandoni.autoobd.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.prandoni.autoobd.Sensore
import org.prandoni.autoobd.Strumento
import org.prandoni.autoobd.Tipo
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Parametri effettivi di uno strumento: quelli scelti o, se mancano, quelli del sensore. */
class Scala(val s: Strumento, val sens: Sensore) {
    val min = s.min ?: sens.min
    val max = (s.max ?: sens.max).let { if (it <= min) min + 1 else it }
    val dec = s.dec ?: sens.dec
    val rosso = s.rossoDa
    fun frazione(v: Double) = ((v - min) / (max - min)).coerceIn(0.0, 1.0).toFloat()
    fun testo(v: Double?) = v?.let { "%.${dec}f".format(Locale.ITALY, it) } ?: "–"
}

/** Passo "tondo" (1, 2 o 5 per una potenza di 10) per non più di 12 divisioni. */
fun passoTondo(campo: Double): Double {
    val grezzo = campo / 12
    val p = 10.0.pow(floor(log10(grezzo)))
    return listOf(1.0, 2.0, 5.0, 10.0).map { it * p }.first { it >= grezzo * 0.99 }
}

fun etichetta(v: Double): String = when {
    abs(v) < 1e-9 -> "0"
    abs(v) >= 1000 -> (if ((v / 1000) % 1.0 == 0.0) "%.0f" else "%.1f").format(Locale.ITALY, v / 1000) + "k"
    v % 1.0 == 0.0 -> "%.0f".format(Locale.ITALY, v)
    else -> "%.1f".format(Locale.ITALY, v)
}

/** Carattere Android dello stile (sans-serif-condensed, serif, monospace…). */
private fun famiglia(st: Stile) = carattereApp.takeIf { st.carattere == Carattere.APP } ?: FontFamily(android.graphics.Typeface.create(st.carattere.famiglia, android.graphics.Typeface.NORMAL))

/** Il carattere dell'app che ospita la plancia, per gli stili [Carattere.APP]. */
var carattereApp: FontFamily? = null

private fun scrittura(st: Stile, f: FontFamily, colore: Color, dim: TextUnit, luce: Boolean = st.bagliore) = TextStyle(
    color = colore, fontSize = dim, fontFamily = f, fontWeight = if (st.grassetto) FontWeight.Bold else FontWeight.Medium,
    fontStyle = if (st.corsivo) FontStyle.Italic else FontStyle.Normal, fontFeatureSettings = "tnum",
    shadow = if (luce) Shadow(colore.copy(alpha = 0.75f), blurRadius = 14f) else null)

/** Disegna lo strumento nel riquadro che gli dà la plancia, con lo stile [st]. [allarme] = bordo rosso. */
@Composable
fun StrumentoVista(s: Strumento, sens: Sensore, valore: Double?, ora: Long, allarme: Boolean, modifica: Boolean, st: Stile) {
    val sc = remember(s, sens) { Scala(s, sens) }
    val f = remember(st) { famiglia(st) }
    val inRosso = allarme || (valore != null && sc.rosso != null && valore >= sc.rosso)
    val bordo = when { allarme -> st.rosso; modifica -> C.azzurro.copy(alpha = 0.6f); else -> st.bordo }
    val forma = RoundedCornerShape(16.dp)
    Box(
        Modifier.fillMaxSize().padding(3.dp).background(Brush.verticalGradient(st.scheda), forma)
            .border(if (allarme) 2.dp else 1.dp, bordo, forma).padding(if (s.tipo == Tipo.LANCETTA) 4.dp else 8.dp)
    ) {
        when (s.tipo) {
            Tipo.LANCETTA -> Lancetta(sc, sens, valore, inRosso, st, f)
            Tipo.NUMERICO -> Numerico(sc, sens, valore, ora, inRosso, st, f)
            Tipo.BARRA -> Barra(sc, sens, valore, inRosso, st, f)
            Tipo.GRAFICO -> Grafico(sc, sens, valore, ora, st, f)
            Tipo.SPIA -> Spia(sens, valore, st, f)
        }
    }
}

/** Piccola anteprima di uno stile per la finestra di scelta: lo strumento con un valore di prova al 60 %. */
@Composable
fun AnteprimaStile(st: Stile, tipo: Tipo, sens: Sensore, rossoDa: Double?) {
    val prova = remember(tipo, sens, rossoDa) { Strumento(sens.id, tipo, 0, 0, 2, 2, rossoDa = rossoDa, id = "anteprima") }
    val v = if (sens.sino) 1.0 else sens.min + (sens.max - sens.min) * 0.6
    StrumentoVista(prova, sens, v, 0, false, false, st)
}

/** Sulla radio nessuna scritta sotto 20 (si legge guidando): quella che non ci sta finisce coi puntini. */
private fun Float.leggibile() = if (Stili.perRadio) maxOf(this, 20f) else this

@Composable
private fun Titolo(t: String, dim: Dp, st: Stile, f: FontFamily, m: Modifier = Modifier) = Text(if (st.maiuscolo) t.uppercase() else t, m, color = st.tenue, fontFamily = f,
    // maiuscolo su una riga: si rimpicciolisce se il nome è lungo (lettera maiuscola ≈ 0,68 em più la spaziatura)
    fontSize = if (st.maiuscolo) minOf((dim.value * 0.075f).coerceIn(9f, 13f), ((dim.value - 28f) / t.length.coerceAtLeast(1) - 0.8f) / 0.68f).coerceAtLeast(7f).sp else (dim.value * 0.1f).coerceIn(16f, 20f).leggibile().sp, letterSpacing = if (st.maiuscolo) 0.8.sp else 0.sp, maxLines = if (st.maiuscolo) 1 else 2, lineHeight = if (st.maiuscolo) TextUnit.Unspecified else ((dim.value * 0.1f).coerceIn(16f, 20f).leggibile() * 1.15f).sp, overflow = TextOverflow.Ellipsis)

@Composable
private fun Lancetta(sc: Scala, sens: Sensore, valore: Double?, inRosso: Boolean, st: Stile, f: FontFamily) {
    val misura = rememberTextMeasurer()
    val fr by animateFloatAsState(valore?.let { sc.frazione(it) } ?: 0f, tween(300), label = "lancetta")
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val lato = min(maxWidth.value, maxHeight.value)
        Canvas(Modifier.size(lato.dp)) { quadrante(st, f, misura, sc, sens, valore, fr, inRosso) }
    }
}

/** Quadrante completo: cassa, cornice, fondo, decoro, archi, tacche, numeri, scritte, lancetta, perno, vetro. */
private fun DrawScope.quadrante(st: Stile, f: FontFamily, misura: TextMeasurer, sc: Scala, sens: Sensore,
                                valore: Double?, fr: Float, inRosso: Boolean) {
    val r = size.minDimension / 2
    val c = center
    fun pt(rr: Float, x: Float): Offset { val a = Math.toRadians(135.0 + 270.0 * x); return Offset(c.x + rr * cos(a).toFloat(), c.y + rr * sin(a).toFloat()) }
    fun arco(col: Color, rr: Float, da: Float, a: Float, w: Float, tondo: Boolean = false) {
        if (a > da) drawArc(col, 135f + 270f * da, 270f * (a - da), false, Offset(c.x - rr, c.y - rr), Size(2 * rr, 2 * rr),
            style = Stroke(w, cap = if (tondo) StrokeCap.Round else StrokeCap.Butt))
    }
    // largo = spazio massimo: il testo si rimpicciolisce (fino a metà) e poi si tronca con "…"
    fun testo(t: String, centro: Offset, stile: TextStyle, largo: Float = Float.MAX_VALUE) {
        var st2 = stile
        var m = misura.measure(t, st2)
        if (m.size.width > largo) {
            st2 = stile.copy(fontSize = stile.fontSize * (largo / m.size.width * 0.94f).coerceAtLeast(0.4f))   // 0.94: l'arrotondamento non deve far scattare i puntini
            m = misura.measure(t, st2, overflow = TextOverflow.Ellipsis, maxLines = 1,
                constraints = androidx.compose.ui.unit.Constraints(maxWidth = largo.toInt().coerceAtLeast(1)))
        }
        drawText(m, topLeft = Offset(centro.x - m.size.width / 2, centro.y - m.size.height / 2))
    }

    // cassa e cornice
    val rq: Float
    if (st.quadrata) {
        drawRoundRect(Brush.linearGradient(st.cornice, Offset.Zero, Offset(size.width, size.height)), cornerRadius = CornerRadius(r * 0.16f))
        listOf(-1 to -1, 1 to -1, -1 to 1, 1 to 1).forEach { (dx, dy) ->
            val p = Offset(c.x + dx * r * 0.84f, c.y + dy * r * 0.84f)
            drawCircle(Color(0xFF5D615A), r * 0.06f, p)
            drawLine(Color(0xFF1A1B18), p + Offset(-r * 0.042f, -r * 0.016f), p + Offset(r * 0.042f, r * 0.016f), r * 0.016f)
        }
        rq = r * 0.9f
        drawCircle(Color(0xFF050505), rq + r * 0.03f, c)
    } else if (st.cornice.isNotEmpty()) {
        drawCircle(Brush.linearGradient(st.cornice, Offset(c.x - r, c.y - r), Offset(c.x + r * 0.4f, c.y + r)), r, c)
        rq = r * 0.92f
    } else rq = r * 0.98f

    // fondo del quadrante e decoro
    drawCircle(Brush.radialGradient(st.quadrante, Offset(c.x, c.y - rq * 0.15f), rq * 1.15f), rq, c)
    clipPath(Path().apply { addOval(Rect(c, rq)) }) {
        when (st.decoro) {
            Decoro.GUILLOCHE -> { var k = rq * 0.12f; while (k < rq) { drawCircle(st.tenue.copy(alpha = 0.35f), k, c, style = Stroke(0.7f)); k += rq * 0.028f } }
            Decoro.SPAZZOLATO -> { var k = 2f; var i = 0; while (k < rq) { drawCircle((if (i % 2 == 0) Color.White else Color.Black).copy(alpha = 0.04f), k, c, style = Stroke(1f)); k += 1.6f; i++ } }
            Decoro.CARBONIO -> {
                val p = rq * 0.055f; var y = c.y - rq; var riga = 0
                while (y < c.y + rq) {
                    var x = c.x - rq + if (riga % 2 == 0) 0f else p
                    while (x < c.x + rq) { drawRect(Color.White.copy(alpha = 0.045f), Offset(x, y), Size(p, p)); x += 2 * p }
                    y += p; riga++
                }
            }
            Decoro.GRIGLIA -> {
                val g = st.tenue.copy(alpha = 0.3f)
                for (k in -3..3) {
                    drawLine(g, Offset(c.x + k * rq / 4, c.y - rq), Offset(c.x + k * rq / 4, c.y + rq), 0.8f)
                    drawLine(g, Offset(c.x - rq, c.y + k * rq / 4), Offset(c.x + rq, c.y + k * rq / 4), 0.8f)
                }
                drawCircle(g, rq * 0.5f, c, style = Stroke(0.8f))
            }
            Decoro.NESSUNO -> {}
        }
    }
    st.anello?.let { drawCircle(it, rq - r * 0.014f, c, style = Stroke(r * 0.028f)) }

    val rossoF = sc.rosso?.let { sc.frazione(it) }
    val mille = sc.max >= 1000                         // contagiri: numeri in migliaia e "x1000" sotto, come sui quadri veri
    val colValore = if (inRosso) st.rosso else st.numeri
    val dimMin = 30.dp.toPx()

    if (st.numeroCentrale) {
        // stile digitale: arco spesso che si riempie (a tacche se lo stile le ha), numero grande al centro
        val ra = rq * 0.84f; val w = rq * 0.11f
        if (st.segmenti > 0) {
            val n = st.segmenti + 10
            for (i in 0 until n) {
                val x0 = i.toFloat() / n; val x1 = (i + 0.72f) / n
                val acceso = valore != null && (i + 0.5f) / n <= fr
                val rosso = rossoF != null && (i + 0.5f) / n >= rossoF
                arco(when { acceso && rosso -> st.rosso; acceso -> st.accento; rosso -> st.rosso.copy(alpha = 0.22f); else -> st.tacche.copy(alpha = 0.16f) }, ra, x0, x1, w)
            }
        } else {
            arco(st.tacche.copy(alpha = 0.25f), ra, 0f, 1f, w, true)
            rossoF?.let { arco(st.rosso.copy(alpha = 0.35f), ra, it, 1f, w) }
            if (valore != null) arco(if (inRosso) st.rosso else st.accento, ra, 0f, fr, w, true)
        }
        if (rq > dimMin) testo(if (st.maiuscolo) sens.nome.uppercase() else sens.nome, Offset(c.x, c.y - rq * 0.36f), scrittura(st, f, st.tenue, (rq * if (st.maiuscolo) 0.085f else 0.12f).toSp(), false), rq * 1.1f)
        testo(sc.testo(valore), Offset(c.x, c.y + rq * 0.04f), scrittura(st, f, if (inRosso) st.rosso else st.testo, (rq * 0.34f).toSp()))
        testo(sens.unita, Offset(c.x, c.y + rq * 0.36f), scrittura(st, f, st.tenue, (rq * if (st.maiuscolo) 0.09f else 0.12f).toSp(), false))
        if (st.vetro > 0) drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = st.vetro), Color.Transparent), c.y - rq, c.y), rq, c)
        return
    }

    // archi colorati: bande d'aereo, zona rossa, scia che segue la lancetta
    val rb = rq * 0.935f; val wb = rq * 0.055f
    if (st.bande) {
        arco(Color(0xFF2FBF4A), rb, 0f, 0.45f, wb)
        arco(Color(0xFFF2C230), rb, 0.45f, rossoF ?: 0.85f, wb)
    }
    rossoF?.let { arco(st.rosso, rb, it, 1f, wb) }
    if (st.scia && valore != null) arco(st.accento.copy(alpha = 0.55f), rb, 0f, fr, wb * 0.8f, true)

    // tacche (1, 2, 5 × 10^n) e numeri; i numeri si diradano se non ci stanno
    val passo = passoTondo(sc.max - sc.min)
    val minori = if ((passo / 10.0.pow(floor(log10(passo)))).roundToInt() == 2) 4 else 5
    val rt = rq * 0.885f
    val principali = mutableListOf<Double>()
    var k = ceil(sc.min / (passo / minori) - 1e-9).toLong()
    while (k * passo / minori <= sc.max + 1e-9) {
        val x = k * passo / minori
        val fx = sc.frazione(x)
        val principale = k % minori == 0L
        val mezzo = !principale && minori == 4 && k % 2 == 0L
        val lung = rq * when { principale -> 0.12f; mezzo -> 0.08f; else -> 0.05f }
        val rossa = rossoF != null && fx >= rossoF - 1e-4f
        drawLine(if (rossa) st.rosso else st.tacche.copy(alpha = if (principale) 1f else 0.8f), pt(rt, fx), pt(rt - lung, fx),
            strokeWidth = rq * if (principale) 0.024f else 0.011f)
        if (principale) principali += x
        k++
    }
    if (rq > dimMin && principali.size > 1) {
        val stNum = scrittura(st, f, st.numeri, (rq * if (st.grassetto || st.carattere == Carattere.NERO) 0.14f else 0.15f).toSp(), false)
        fun lab(x: Double) = etichetta(if (mille) x / 1000 else x)
        val rn = rq * 0.64f
        val largo = principali.maxOf { misura.measure(lab(it), stNum).size.width }.toFloat()
        val spazio = rn * Math.toRadians(270.0 * (principali[1] - principali[0]) / (sc.max - sc.min)).toFloat()
        var ogni = 1
        while (largo > spazio * ogni * 0.85f && ogni < 4) ogni++
        principali.forEachIndexed { i, x ->
            if (i % ogni != 0) return@forEachIndexed
            val fx = sc.frazione(x)
            val rossa = rossoF != null && fx >= rossoF - 1e-4f
            testo(lab(x), pt(rn, fx), if (rossa) stNum.copy(color = st.rosso) else stNum)
        }
        // nome del sensore in alto, valore e unità in basso
        val tenueQ = st.numeri.copy(alpha = 0.7f)
        testo(if (st.maiuscolo) sens.nome.uppercase() else sens.nome, Offset(c.x, c.y - rq * 0.26f), scrittura(st, f, tenueQ, (rq * 0.08f).toSp(), false).copy(letterSpacing = 0.5.sp), rq * 0.82f)
        testo(sc.testo(valore), Offset(c.x, c.y + rq * 0.42f), scrittura(st, f, colValore, (rq * 0.15f).toSp()))
        testo((if (mille) "x1000 " else "") + sens.unita, Offset(c.x, c.y + rq * 0.6f), scrittura(st, f, tenueQ, (rq * 0.075f).toSp(), false))
    } else testo(sc.testo(valore), Offset(c.x, c.y + rq * 0.45f), scrittura(st, f, colValore, (rq * 0.22f).toSp()))

    // lancetta: sagoma per stile, ombra sotto, bagliore se lo stile è luminoso
    if (st.ago != Ago.NESSUNO) {
        val L = rq * 0.86f
        fun sagoma() = Path().apply {
            fun p(x: Float, y: Float) = Offset(c.x + x * L, c.y + y * rq)
            val punti = when (st.ago) {
                Ago.SOTTILE -> listOf(p(-0.12f, -0.026f), p(0.9f, -0.008f), p(1f, 0f), p(0.9f, 0.008f), p(-0.12f, 0.026f))
                Ago.LARGO -> listOf(p(-0.22f, -0.05f), p(0.6f, -0.045f), p(0.93f, 0f), p(0.6f, 0.045f), p(-0.22f, 0.05f))
                Ago.CODINO -> listOf(p(-0.3f, -0.024f), p(0.88f, -0.024f), p(1f, 0f), p(0.88f, 0.024f), p(-0.3f, 0.024f))
                Ago.BASTONE -> listOf(p(-0.05f, -0.019f), p(0.97f, -0.019f), p(0.97f, 0.019f), p(-0.05f, 0.019f))
                Ago.FRECCIA -> listOf(p(-0.15f, -0.02f), p(0.55f, -0.012f), p(0.66f, -0.045f), p(1f, 0f), p(0.66f, 0.045f), p(0.55f, 0.012f), p(-0.15f, 0.02f))
                Ago.NESSUNO -> emptyList()
            }
            moveTo(punti[0].x, punti[0].y); punti.drop(1).forEach { lineTo(it.x, it.y) }; close()
            if (st.ago == Ago.BASTONE) addOval(Rect(Offset(c.x - 0.18f * L, c.y), rq * 0.055f))
        }
        val ago = sagoma()
        val gradi = 135f + 270f * fr
        // ombra spostata in basso a destra (sullo schermo, non ruotata)
        translate(rq * 0.015f, rq * 0.025f) { rotate(gradi, c) { drawPath(ago, Color.Black.copy(alpha = 0.35f)) } }
        rotate(gradi, c) {
            if (st.bagliore) drawPath(ago, st.accento.copy(alpha = 0.35f), style = Stroke(rq * 0.045f))
            drawPath(ago, st.accento)
        }
        val rp = rq * if (st.ago == Ago.LARGO) 0.11f else 0.095f
        drawCircle(st.perno, rp, c)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent), Offset(c.x - rp * 0.35f, c.y - rp * 0.4f), rp), rp, c)
        drawCircle(st.tenue.copy(alpha = 0.45f), rp, c, style = Stroke(rq * 0.012f))
    }
    if (st.vetro > 0) drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = st.vetro), Color.Transparent), c.y - rq, c.y - rq * 0.05f), rq, c)
}

@Composable
private fun Numerico(sc: Scala, sens: Sensore, valore: Double?, ora: Long, inRosso: Boolean, st: Stile, f: FontFamily) {
    val storia = remember { mutableStateListOf<Double>() }
    LaunchedEffect(ora) { valore?.let { storia += it; if (storia.size > 5) storia.removeAt(0) } }
    val tendenza = if (storia.size >= 2 && valore != null) storia.last() - storia.first() else 0.0
    val soglia = (sc.max - sc.min) * 0.01
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val mw = maxWidth; val mh = maxHeight
        val dim = min(mw.value, mh.value * 1.6f)
        // sulla radio, nei riquadri bassi, titolo e unità a 20 sp sulla stessa riga: sopra e sotto la cifra resterebbe alta un dito
        val compatto = Stili.perRadio && mh.value < 110f
        val unita = @Composable { m: Modifier -> Text(sens.unita, color = st.tenue, fontFamily = f, fontSize = (dim * 0.08f).coerceIn(10f, 16f).leggibile().sp, modifier = m, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        val freccia = @Composable { if (abs(tendenza) > soglia) Text(if (tendenza > 0) "▲" else "▼", color = st.accento, fontSize = (dim * 0.08f).coerceIn(10f, 16f).leggibile().sp) }
        Column(Modifier.fillMaxSize()) {
            if (compatto) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Titolo(sens.nome, dim.dp, st, f) }
                if (!sens.nome.contains(sens.unita, ignoreCase = true)) unita(Modifier.padding(start = 6.dp))     // "Km/l viaggio" non ripete km/l: resta su una riga
                freccia()
            } else Titolo(sens.nome, dim.dp, st, f)
            // la cifra si misura sullo spazio che le lasciano titolo e unità (sulla radio il titolo va su due righe)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val t = sc.testo(valore)
                Text(t, style = scrittura(st, f, if (inRosso) st.rosso else st.testo,
                    minOf(mh.value * 0.42f, maxHeight.value * 0.75f, mw.value / (t.length.coerceAtLeast(2) * 0.62f)).sp), maxLines = 1)
            }
            if (!compatto) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { unita(Modifier.weight(1f)); freccia() }
        }
    }
}

/** Riempimento di una barra: continuo con sfumatura, o a tacche luminose se lo stile le ha. */
private fun DrawScope.riempimento(st: Stile, sc: Scala, fr: Float, acceso: Boolean, inRosso: Boolean, orizzontale: Boolean) {
    val lungo = if (orizzontale) size.width else size.height
    val corto = if (orizzontale) size.height else size.width
    fun rett(da: Float, a: Float, col: Color, raggio: Float) {
        if (orizzontale) drawRoundRect(col, Offset(lungo * da, 0f), Size(lungo * (a - da), corto), CornerRadius(raggio))
        else drawRoundRect(col, Offset(0f, lungo * (1 - a)), Size(corto, lungo * (a - da)), CornerRadius(raggio))
    }
    val rossoF = sc.rosso?.let { sc.frazione(it) }
    val spento = st.tacche.copy(alpha = 0.15f)
    if (st.segmenti > 0) {
        val n = st.segmenti
        for (i in 0 until n) {
            val m = (i + 0.5f) / n
            val zonaRossa = rossoF != null && m >= rossoF
            val luce = acceso && m <= fr
            val col = when { luce && (zonaRossa || inRosso) -> st.rosso; luce -> st.barra; zonaRossa -> st.rosso.copy(alpha = 0.25f); else -> spento }
            rett(i.toFloat() / n, (i + 0.78f) / n, col, corto * 0.12f)
        }
    } else {
        rett(0f, 1f, spento, corto / 2)
        rossoF?.let { rett(it, 1f, st.rosso.copy(alpha = 0.3f), corto / 2) }
        if (acceso && fr > 0) {
            val col = if (inRosso) st.rosso else st.barra
            val b = if (orizzontale) Brush.horizontalGradient(listOf(col.copy(alpha = 0.55f), col), 0f, lungo * fr)
                    else Brush.verticalGradient(listOf(col, col.copy(alpha = 0.55f)), lungo * (1 - fr), lungo)
            if (orizzontale) drawRoundRect(b, Offset.Zero, Size(lungo * fr, corto), CornerRadius(corto / 2))
            else drawRoundRect(b, Offset(0f, lungo * (1 - fr)), Size(corto, lungo * fr), CornerRadius(corto / 2))
        }
    }
}

@Composable
private fun Barra(sc: Scala, sens: Sensore, valore: Double?, inRosso: Boolean, st: Stile, f: FontFamily) {
    val fr by animateFloatAsState(valore?.let { sc.frazione(it) } ?: 0f, tween(300), label = "barra")
    val colTesto = if (inRosso) st.rosso else st.testo
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val mw = maxWidth; val mh = maxHeight
        if (mw >= mh) Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Titolo(sens.nome, mw, st, f, Modifier.weight(1f))
                Text(sc.testo(valore) + " " + sens.unita, style = scrittura(st, f, colTesto, (mh.value * 0.28f).coerceIn(12f, 30f).leggibile().sp), maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            Canvas(Modifier.fillMaxWidth().height((mh.value * 0.32f).coerceIn(8f, 40f).dp)) { riempimento(st, sc, fr, valore != null, inRosso, true) }
        } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Titolo(sens.nome, mw, st, f)
            Text(sc.testo(valore), style = scrittura(st, f, colTesto, (mw.value * 0.22f).coerceIn(12f, 34f).leggibile().sp), maxLines = 1)
            Canvas(Modifier.weight(1f).width((mw.value * 0.35f).coerceIn(10f, 48f).dp).padding(vertical = 4.dp)) { riempimento(st, sc, fr, valore != null, inRosso, false) }
            Text(sens.unita, color = st.tenue, fontFamily = f, fontSize = 11f.leggibile().sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Grafico(sc: Scala, sens: Sensore, valore: Double?, ora: Long, st: Stile, f: FontFamily) {
    val punti = remember { mutableStateListOf<Double?>() }
    LaunchedEffect(ora) { if (ora > 0) { punti += valore; if (punti.size > 60) punti.removeAt(0) } }
    // anteprima dello stile (ora = 0 con un valore): curva di prova, altrimenti il riquadro sarebbe vuoto
    val serie: List<Double?> = if (ora == 0L && valore != null && punti.isEmpty())
        List(60) { valore + (sc.max - sc.min) * 0.18 * sin(it / 6.0) } else punti
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val mw = maxWidth; val mh = maxHeight
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Titolo(sens.nome + " · 60 s", mw, st, f, Modifier.weight(1f))
                Text(sc.testo(valore) + " " + sens.unita, style = scrittura(st, f, st.testo, (mh.value * 0.16f).coerceIn(12f, 26f).leggibile().sp), maxLines = 1)
            }
            Canvas(Modifier.fillMaxWidth().weight(1f).padding(top = 4.dp)) {
                val griglia = st.tacche.copy(alpha = 0.18f)
                for (k in 1..3) drawLine(griglia, Offset(0f, size.height * k / 4), Offset(size.width, size.height * k / 4), 1f)
                for (k in 1..5) drawLine(griglia, Offset(size.width * k / 6, 0f), Offset(size.width * k / 6, size.height), 1f)
                sc.rosso?.let { val y = size.height * (1 - sc.frazione(it)); drawLine(st.rosso.copy(alpha = 0.6f), Offset(0f, y), Offset(size.width, y), 1.5f) }
                // linea e area sotto, un tratto per ogni sequenza senza buchi
                val linea = Path(); val area = Path(); var su = false; var primoX = 0f; var ultimoX = 0f
                fun chiudi() { if (su) { area.lineTo(ultimoX, size.height); area.lineTo(primoX, size.height); area.close() } }
                serie.forEachIndexed { i, v ->
                    if (v == null) { chiudi(); su = false; return@forEachIndexed }
                    val x = size.width * i / 59f
                    val y = size.height * (1 - sc.frazione(v))
                    if (su) { linea.lineTo(x, y); area.lineTo(x, y) } else { linea.moveTo(x, y); area.moveTo(x, size.height); area.lineTo(x, y); primoX = x }
                    ultimoX = x; su = true
                }
                chiudi()
                drawPath(area, Brush.verticalGradient(listOf(st.accento.copy(alpha = 0.35f), Color.Transparent)))
                if (st.bagliore) drawPath(linea, st.accento.copy(alpha = 0.3f), style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
                drawPath(linea, st.accento, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
private fun Spia(sens: Sensore, valore: Double?, st: Stile, f: FontFamily) {
    val acceso = (valore ?: 0.0) >= 0.5
    val colore = when { valore == null -> st.tenue.copy(alpha = 0.3f); !acceso -> st.tenue.copy(alpha = 0.45f); sens.id == "dongle" -> Color(0xFF4CAF50); else -> st.rosso }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val mw = maxWidth; val mh = maxHeight
        val d = min(mw.value, mh.value) * 0.45f
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(d.dp)) {
                val r = size.minDimension / 2
                if (acceso) drawCircle(colore.copy(alpha = 0.25f), r, center)
                drawCircle(Brush.radialGradient(listOf(if (acceso) Color.White.copy(alpha = 0.85f) else colore, colore), Offset(center.x - r * 0.2f, center.y - r * 0.25f), r * 0.8f), r * 0.74f, center)
                drawCircle(st.bordo, r * 0.74f, center, style = Stroke(r * 0.08f))
            }
            Column(Modifier.padding(start = 10.dp)) {
                Text(sens.nome, color = st.testo, fontFamily = f, fontSize = (mh.value * 0.16f).coerceIn(11f, 18f).leggibile().sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Start)
                Text(when { valore == null -> "–"; sens.id == "dongle" -> if (acceso) "sì" else "no"; acceso -> "ACCESA"; else -> "spenta" },
                    color = if (acceso && sens.id != "dongle") st.rosso else st.tenue, fontFamily = f, fontSize = (mh.value * 0.13f).coerceIn(10f, 15f).leggibile().sp)
            }
        }
    }
}
