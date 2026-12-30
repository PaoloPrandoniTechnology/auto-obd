package org.prandoni.autoobd

import android.annotation.SuppressLint
import android.app.Presentation
import android.content.Intent
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * Vista 3D sul display dell'auto. Per Android Auto è un'app di navigazione: solo quelle ricevono uno schermo su cui disegnare.
 * Non dice mai di stare guidando un percorso, così la navigazione di Google Maps resta attiva.
 */
class AutoService : CarAppService() {
    /** Solo Android Auto vero (firma di Google) può collegarsi. */
    @SuppressLint("PrivateResource")
    override fun createHostValidator() =
        HostValidator.Builder(applicationContext).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession() = object : Session() { override fun onCreateScreen(intent: Intent): Screen = VistaAuto(carContext) }
}

private class VistaAuto(ctx: CarContext) : Screen(ctx), SurfaceCallback, DefaultLifecycleObserver {
    private var schermo: VirtualDisplay? = null
    private var finestra: Presentation? = null
    private var vista: Vista3D? = null
    private var area: Rect? = null

    init { lifecycle.addObserver(this) }

    override fun onCreate(owner: LifecycleOwner) { carContext.getCarService(AppManager::class.java).setSurfaceCallback(this) }
    override fun onDestroy(owner: LifecycleOwner) { contenitore = null; chiudi() }

    private var contenitore: SurfaceContainer? = null
    private var cadute = 0; private var ultimaCaduta = 0L

    /** Il disegno si è fermato (memoria): si riparte da soli, al massimo 3 volte in 5 minuti. */
    private fun riparti() {
        chiudi()
        val ora = android.os.SystemClock.elapsedRealtime()
        if (ora - ultimaCaduta > 300_000) cadute = 0
        ultimaCaduta = ora
        if (++cadute <= 3) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ contenitore?.let { if (schermo == null) onSurfaceAvailable(it) } }, 1000)
    }

    override fun onSurfaceAvailable(c: SurfaceContainer) {
        chiudi(); contenitore = c
        val s = c.surface ?: return
        try {
            val d = carContext.getSystemService(DisplayManager::class.java).createVirtualDisplay("vista3d", c.width, c.height, c.dpi, s,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION)
            schermo = d
            finestra = Presentation(carContext, d.display).also { p ->
                vista = Vista3D(p.context, true) { riparti() }.also { p.setContentView(it) }
                p.show()
            }
            vista?.avvia(); area?.let(::onVisibleAreaChanged)
            Diario.scrivi(carContext, "Android Auto: vista 3D su ${c.width}×${c.height} (${c.dpi} dpi)")
        } catch (e: Exception) { Diario.scrivi(carContext, "Android Auto: vista 3D non partita: $e"); chiudi() }
    }

    override fun onVisibleAreaChanged(r: Rect) {
        area = r
        val d = schermo?.display ?: return
        val m = android.graphics.Point().also { @Suppress("DEPRECATION") d.getRealSize(it) }
        if (!r.isEmpty) vista?.margini(r.left, r.top, m.x - r.right, m.y - r.bottom)
    }

    override fun onSurfaceDestroyed(c: SurfaceContainer) { contenitore = null; chiudi() }

    private fun chiudi() {
        vista?.chiudi(); vista = null
        finestra?.dismiss(); finestra = null
        schermo?.release(); schermo = null
    }

    private fun tasto(nome: String, k: String) = Action.Builder().setTitle(nome).setOnClickListener { vista?.comando(k) }.build()

    override fun onGetTemplate(): Template = NavigationTemplate.Builder()
        .setActionStrip(ActionStrip.Builder().addAction(tasto("Vista", "c")).addAction(tasto("Luce", "a")).addAction(tasto("Meteo", "m")).build())
        .build()
}
