package org.prandoni.autoobd

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import io.github.muntashirakon.adb.android.AdbMdns

/**
 * L'abbinamento col debug wireless, una volta sola: Auto OBD apre la pagina del debug wireless, chi guarda tocca "Abbina dispositivo con
 * codice di abbinamento" e scrive le sei cifre nella notifica. Fatto quello, la parte coi permessi parte subito e da lì in poi da sola.
 */
object Abbina {
    private const val ID = 22
    @Volatile private var porta = -1
    @Volatile private var host: String? = null
    private var cerca: AdbMdns? = null
    private val h = Handler(Looper.getMainLooper())
    private val basta = Runnable { cerca?.stop(); cerca = null }

    fun inizia(ctx: Context) {
        val c = ctx.applicationContext
        if (!Avvio.debugAcceso(c) && Avvio.puoAccendere(c)) Avvio.accendiDebug(c, true)
        porta = -1
        cerca?.stop()
        // la porta dell'abbinamento cambia ogni volta che si apre la finestra col codice: la si sente arrivare in rete
        cerca = AdbMdns(c, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { a, p ->
            Log.i("AutoOBD", "abbinamento: porta $p")
            if (p > 0 && p != porta) { host = a?.hostAddress; porta = p; avvisa(c, CIFRE, true, nuovo = true) }
        }.also { it.start() }
        h.removeCallbacks(basta); h.postDelayed(basta, 10 * 60_000L)
        avvisa(c, "In Debug wireless tocca \"Abbina dispositivo con codice di abbinamento\", poi scrivi qui il codice.", true)
        try {
            c.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { avvisa(c, "Apri Impostazioni, Opzioni sviluppatore, Debug wireless: lì tocca \"Abbina dispositivo con codice di abbinamento\".", true) }
    }

    /** Il codice scritto nella notifica. */
    fun codice(ctx: Context, codice: String) = Thread {
        val c = ctx.applicationContext; val cifre = codice.filter(Char::isDigit)
        try {
            // la finestra col codice può essersi aperta un attimo fa: se la porta non è ancora nota la si cerca adesso
            val (h0, p) = porta.takeIf { it > 0 }?.let { host to it } ?: Avvio.trova(c, AdbMdns.SERVICE_TYPE_TLS_PAIRING, 20_000)
                ?: run { avvisa(c, "Non vedo la finestra col codice: tocca \"Abbina dispositivo con codice di abbinamento\" e riscrivilo.", true); return@Thread }
            Avvio.prova(Avvio.indirizzi(c, h0)) { h -> Avvio.Adb(c).use { it.pair(h, p, cifre) } }
            Avvio.segna(c, true); basta.run()
            Diario.scrivi(c, "permessi: abbinato al debug wireless")
            avvisa(c, "Abbinato. Avvio i permessi…", false)
            val e = Avvio.avvia(c, subito = true)
            avvisa(c, if (e == null) "Fatto: Auto OBD ha i permessi della radio, e dopo un riavvio li riprende da sola al primo Wi-Fi." else "Abbinato, ma i permessi non sono partiti: $e", false)
        } catch (e: Exception) {
            Diario.scrivi(c, "permessi: abbinamento non riuscito: $e")
            porta = -1
            avvisa(c, "Codice non accettato: riapri la finestra col codice e riscrivilo.", true)
        }
    }.start()

    private const val CIFRE = "Scrivi qui le sei cifre, toccando \"Scrivi il codice\" in questo avviso: se abbassi la tendina la finestra del codice " +
        "si può chiudere. In quel caso riaprila: l'avviso ricompare."

    /** [nuovo]: tolta e ripubblicata, così ricompare in alto anche se il testo è lo stesso di prima. */
    private fun avvisa(c: Context, testo: String, chiedi: Boolean, nuovo: Boolean = false) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nuovo) nm.cancel(ID)
        val b = Notification.Builder(c, "abbinamento").setSmallIcon(R.drawable.avviso).setContentTitle("Permessi della radio")
            .setContentText(testo).setStyle(Notification.BigTextStyle().bigText(testo)).setOnlyAlertOnce(false)
        if (chiedi) {
            val pi = PendingIntent.getBroadcast(c, ID, Intent(c, AbbinaRicevitore::class.java), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            b.addAction(Notification.Action.Builder(null, "Scrivi il codice", pi).addRemoteInput(RemoteInput.Builder("codice").setLabel("Codice di abbinamento").build()).build())
            // con l'intento a schermo intero l'avviso resta in alto finché non lo si usa: quello normale sparisce in 5 secondi, troppo pochi
            if (nuovo) b.setFullScreenIntent(PendingIntent.getActivity(c, ID, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE), true)
        } else b.setAutoCancel(true)
        nm.notify(ID, b.build())
    }
}

class AbbinaRicevitore : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        RemoteInput.getResultsFromIntent(i)?.getCharSequence("codice")?.toString()?.let { Abbina.codice(ctx, it) }
    }
}
