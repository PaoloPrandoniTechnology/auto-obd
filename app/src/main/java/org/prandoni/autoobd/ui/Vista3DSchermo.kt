package org.prandoni.autoobd.ui

import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import org.prandoni.autoobd.MainActivity
import org.prandoni.autoobd.Vista3D

/** Vista di guida 3D a tutto schermo, telefono in verticale o in orizzontale: gira da sola anche con la rotazione bloccata. Si tocca per il menu; Indietro esce. */
@Composable
fun Vista3DSchermo(a: MainActivity, onEsci: () -> Unit) {
    val vista = remember { Vista3D(a, false, onEsci) }
    DisposableEffect(Unit) {
        val prima = a.requestedOrientation
        a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
        vista.keepScreenOn = true
        onDispose { a.requestedOrientation = prima }
    }
    LifecycleStartEffect(Unit) { vista.avvia(); onStopOrDispose { vista.ferma() } }
    BackHandler { onEsci() }
    AndroidView({ vista }, Modifier.fillMaxSize(), onRelease = { it.chiudi() })
}
