package org.prandoni.autoobd

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.Condition
import android.service.notification.ZenPolicy

/**
 * "Non disturbare" solo mentre l'HUD (o la plancia specchiata) è sullo schermo: nessun avviso sopra l'immagine riflessa. Lasciano
 * passare il suono chiamate, sveglie e contenuti multimediali (voce di Maps e avvisi dell'app). Serve l'accesso a "Non disturbare".
 * Si fermano anche i canali "ignora Non disturbare" (provato il 19/12/2026: il fumetto Samsung copriva l'HUD). Tra quelli c'è però
 * il preavviso dei terremoti: le emergenze le riconosce e le rilancia [NavigatoreListener].
 */
object Quieto {
    private val CONDIZIONE: Uri = Uri.parse("condition://org.prandoni.autoobd/hud")
    /** C'è un HUD sullo schermo. */
    @Volatile var attivo = false; private set

    fun concesso(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    fun imposta(ctx: Context, acceso: Boolean) {
        // la seconda condizione: l'app era stata chiusa di colpo con l'HUD aperto e le notifiche a comparsa erano rimaste spente
        if (attivo != acceso || !acceso && Settings.Global.getInt(ctx.contentResolver, "heads_up_notifications_enabled", 1) == 0) Guscio.fai(ctx) { it?.hud(acceso) }      // con la radio collegata il pannello del telefono non si spegne sotto l'HUD
        attivo = acceso
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) { if (acceso) Diario.scrivi(ctx, "HUD: manca l'accesso a Non disturbare, gli avvisi possono coprirlo"); return }
        try {
            val voce = nm.automaticZenRules.entries.firstOrNull { it.value.conditionId == CONDIZIONE }
            if (voce == null && !acceso) return
            // una regola creata da una versione precedente tiene la sua politica vecchia: si aggiorna
            val id = voce?.key ?: nm.addAutomaticZenRule(regola(ctx))
            if (acceso && voce != null && (voce.value.zenPolicy != politica() || !voce.value.isEnabled)) nm.updateAutomaticZenRule(id, regola(ctx))
            val st = if (acceso) Condition.STATE_TRUE else Condition.STATE_FALSE
            // aprire l'HUD è un gesto dell'utente: vince anche se prima aveva spento la regola a mano
            nm.setAutomaticZenRuleState(id, if (Build.VERSION.SDK_INT >= 35) Condition(CONDIZIONE, "HUD", st, Condition.SOURCE_USER_ACTION) else Condition(CONDIZIONE, "HUD", st))
            if (acceso) Handler(Looper.getMainLooper()).postDelayed({
                if (attivo) Diario.scrivi(ctx, "HUD aperto: Non disturbare " + if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) "acceso" else "SPENTO")
            }, 1500)
        } catch (e: Exception) { Diario.scrivi(ctx, "HUD: Non disturbare non riuscito: $e") }
    }

    private fun politica() = ZenPolicy.Builder().disallowAllSounds().allowCalls(ZenPolicy.PEOPLE_TYPE_ANYONE).allowAlarms(true).allowMedia(true)
        .hideAllVisualEffects().apply { if (Build.VERSION.SDK_INT >= 35) allowPriorityChannels(false) }.build()

    private fun regola(ctx: Context) = AutomaticZenRule("HUD di Auto OBD", null, ComponentName(ctx, MainActivity::class.java), CONDIZIONE,
        politica(), NotificationManager.INTERRUPTION_FILTER_PRIORITY, true)
}
