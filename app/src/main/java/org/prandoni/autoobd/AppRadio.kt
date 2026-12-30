package org.prandoni.autoobd

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Base64
import androidx.core.graphics.drawable.toBitmap
import java.io.ByteArrayOutputStream

/** Elenco di "am stack list" → app aperte su uno schermo, quella davanti per prima. Provato da MusicaTest. */
object AppAperte {
    private val APP = Regex("taskId=(\\d+): ([\\w.]+)/")
    fun leggi(testo: String, schermo: Int): List<Pair<Int, String>> {
        var dentro = false
        return testo.lines().mapNotNull { r -> if (r.startsWith("RootTask")) dentro = "displayId=$schermo " in r; if (dentro) APP.find(r)?.let { it.groupValues[1].toInt() to it.groupValues[2] } else null }
    }
}

/** Le app del telefono che si possono aprire dalla radio. */
object AppRadio {
    data class App(val pkg: String, val nome: String, val attivita: String)

    /** Prima volta: navigatori, musica e video che ci sono. */
    private val PRIME = setOf("com.google.android.apps.maps", "com.waze", "com.spotify.music", "com.google.android.apps.youtube.music", "tunein.player", "com.google.android.youtube")

    fun tutte(ctx: Context): List<App> = ctx.packageManager.run {
        queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo to it.loadLabel(this).toString() }
            .filter { (a, _) -> a.packageName != ctx.packageName }.distinctBy { it.first.packageName }
            .map { (a, n) -> App(a.packageName, n, "${a.packageName}/${a.name}") }.sortedBy { it.nome.lowercase() }
    }
    fun scelti(imp: Impostazioni) = imp.appRadio ?: PRIME
    fun scelte(ctx: Context, imp: Impostazioni) = scelti(imp).let { s -> tutte(ctx).filter { it.pkg in s } }

    fun icona(ctx: Context, a: App): String = try {
        val b = ctx.packageManager.getApplicationIcon(a.pkg).toBitmap(96, 96)
        Base64.encodeToString(ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(), Base64.NO_WRAP)
    } catch (_: Exception) { "" }
}
