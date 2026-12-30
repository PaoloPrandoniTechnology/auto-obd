package org.prandoni.autoobd.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.prandoni.autoobd.BuildConfig
import org.prandoni.autoobd.Punto
import org.prandoni.autoobd.Esito
import org.prandoni.autoobd.Segnale
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val oraPassaggio = SimpleDateFormat("HH:mm", Locale.ITALY)
fun coloreEsito(e: Esito) = when (e) { Esito.DA_CONFERMARE -> C.ambra; Esito.CONFERMATO -> C.verde; Esito.NON_IN_FATTURA -> C.rosso }

/**
 * Percorso del viaggio sopra la mappa di OpenStreetMap (scurita per il tema dell'app), colorato per velocità come
 * il disegno senza mappa; si sposta e si ingrandisce col dito. Senza rete resta il percorso su fondo scuro.
 */
@SuppressLint("ClickableViewAccessibility")
private fun mappaBase(ctx: Context): MapView {
        Configuration.getInstance().apply {
            userAgentValue = "AutoOBD/${BuildConfig.VERSION_NAME} (app privata)"   // richiesto dalle regole dei tile di OSM
            osmdroidBasePath = File(ctx.cacheDir, "osmdroid")                     // cache delle mappe nella cache dell'app
            osmdroidTileCache = File(ctx.cacheDir, "osmdroid/tile")
        }
        return MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            // mappa scura: grigi invertiti con una punta di blu del tema (senza colori il percorso risalta)
            if (!C.chiaro) overlayManager.tilesOverlay.setColorFilter(android.graphics.ColorMatrixColorFilter(floatArrayOf(
                -0.22f, -0.44f, -0.09f, 0f, 200f,
                -0.22f, -0.44f, -0.09f, 0f, 208f,
                -0.22f, -0.44f, -0.09f, 0f, 225f,
                0f, 0f, 0f, 1f, 0f)))
            overlayManager.tilesOverlay.loadingBackgroundColor = C.fondo.toArgb()
            setBackgroundColor(C.fondo.toArgb())
            // dentro una pagina che scorre: il dito sulla mappa muove la mappa, non la pagina
            setOnTouchListener { v, _ -> v.parent?.requestDisallowInterceptTouchEvent(true); false }
        }
}

@Composable
fun MappaViaggio(p: List<Punto>, soste: List<Punto>, caselli: List<Segnale>, m: Modifier) {
    val ctx = LocalContext.current
    val mappa = remember {
        mappaBase(ctx).apply {
            val geo = p.map { GeoPoint(it.lat, it.lon) }
            fun linea(punti: List<GeoPoint>, colore: Int, larga: Float) = Polyline(this).apply {
                setPoints(punti)
                outlinePaint.color = colore; outlinePaint.strokeWidth = larga; outlinePaint.strokeCap = Paint.Cap.ROUND
                isEnabled = true; infoWindow = null
            }
            val d = resources.displayMetrics.density
            overlays += linea(geo, android.graphics.Color.argb(150, 0, 0, 0), 9 * d)     // bordo scuro sotto
            // un tratto per ogni sequenza dello stesso colore
            // il tratto i-1 → i prende il colore della velocità in i, come nel disegno senza mappa
            var da = 0
            for (i in 1 until p.size) {
                if (i == p.size - 1 || coloreVelocita(p[i + 1].vel) != coloreVelocita(p[i].vel)) {
                    overlays += linea(geo.subList(da, i + 1), coloreVelocita(p[i].vel).toArgb(), 5 * d)
                    da = i
                }
            }
            fun punto(g: GeoPoint, colore: Int, lato: Int, quadrato: Boolean = false) = Marker(this).apply {
                position = g; setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER); infoWindow = null
                icon = GradientDrawable().apply {
                    shape = if (quadrato) GradientDrawable.RECTANGLE else GradientDrawable.OVAL
                    setColor(colore); setStroke((2 * d).toInt(), android.graphics.Color.BLACK); setSize((lato * d).toInt(), (lato * d).toInt())
                }
                setOnMarkerClickListener { _, _ -> true }
            }
            soste.forEach { overlays += punto(GeoPoint(it.lat, it.lon), 0xFFFFEB3B.toInt(), 12, true) }
            // andata e ritorno (partenza e arrivo a meno di 100 m): la partenza diventa un anello attorno all'arrivo
            val giro = geo.first().distanceToAsDouble(geo.last()) < 100
            overlays += punto(geo.first(), C.testo.toArgb(), if (giro) 26 else 14)
            overlays += punto(geo.last(), C.azzurro.toArgb(), 16)
            // inquadra il percorso appena la mappa ha le sue misure
            addOnFirstLayoutListener { _, _, _, _, _ ->
                zoomToBoundingBox(BoundingBox.fromGeoPointsSafe(geo).increaseByScale(1.25f), false)
            }
        }
    }
    // i caselli arrivano dopo il percorso (si calcolano a parte): si rimettono ogni volta che cambiano
    DisposableEffect(mappa, caselli) {
        val segni = caselli.map { s -> Marker(mappa).apply {
            position = GeoPoint(s.varco.lat, s.varco.lon); infoWindow = null
            // l'entrata sta sotto il punto, il prezzo sopra: due caselli vicini non si coprono
            setAnchor(Marker.ANCHOR_CENTER, if (s.entrata) Marker.ANCHOR_TOP else Marker.ANCHOR_BOTTOM)
            icon = cartellino(ctx, s.etichetta, coloreEsito(s.esito).toArgb(), s.entrata)
            setOnMarkerClickListener { _, _ -> Toast.makeText(ctx, "${s.varco.nome}, ${oraPassaggio.format(Date(s.ms))}: ${s.etichetta}", Toast.LENGTH_LONG).show(); true }
        } }
        mappa.overlays.addAll(segni); mappa.invalidate()
        onDispose { mappa.overlays.removeAll(segni) }
    }
    DisposableEffect(mappa) { mappa.onResume(); onDispose { mappa.onPause(); mappa.onDetach() } }
    AndroidView({ mappa }, m)
}

/** Un punto solo (un distributore) al centro della mappa, da vicino. */
@Composable
fun MappaPunto(lat: Double, lon: Double, m: Modifier) {
    val ctx = LocalContext.current
    val mappa = remember(lat, lon) { mappaBase(ctx).apply {
        val g = GeoPoint(lat, lon)
        controller.setZoom(17.0); controller.setCenter(g)
        val d = resources.displayMetrics.density
        overlays += Marker(this).apply {
            position = g; setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER); infoWindow = null
            icon = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(C.azzurro.toArgb())
                setStroke((3 * d).toInt(), android.graphics.Color.WHITE); setSize((22 * d).toInt(), (22 * d).toInt()) }
            setOnMarkerClickListener { _, _ -> true }
        }
    } }
    DisposableEffect(mappa) { mappa.onResume(); onDispose { mappa.onPause(); mappa.onDetach() } }
    AndroidView({ mappa }, m)
}

/** Cartellino con la punta sul punto esatto del casello: in basso, o in alto se sta [sotto] il punto. */
private fun cartellino(ctx: Context, testo: String, colore: Int, sotto: Boolean): BitmapDrawable {
    val d = ctx.resources.displayMetrics.density
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12 * d; isFakeBoldText = true }
    val w = p.measureText(testo) + 14 * d; val h = 20 * d; val punta = 7 * d
    val b = Bitmap.createBitmap(w.toInt() + 1, (h + punta).toInt() + 1, Bitmap.Config.ARGB_8888)
    Canvas(b).apply {
        p.color = colore
        if (sotto) { save(); rotate(180f, w / 2, (h + punta) / 2) }
        drawRoundRect(0f, 0f, w, h, 6 * d, 6 * d, p)
        drawPath(android.graphics.Path().apply { moveTo(w / 2 - 5 * d, h - 1); lineTo(w / 2 + 5 * d, h - 1); lineTo(w / 2, h + punta); close() }, p)
        if (sotto) restore()
        p.color = android.graphics.Color.BLACK
        drawText(testo, 7 * d, h / 2 + (if (sotto) punta else 0f) - (p.ascent() + p.descent()) / 2, p)
    }
    return BitmapDrawable(ctx.resources, b)
}
