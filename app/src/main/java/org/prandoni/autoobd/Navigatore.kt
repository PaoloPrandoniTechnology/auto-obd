package org.prandoni.autoobd

import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import androidx.core.graphics.drawable.toBitmap
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

enum class Direzione { DRITTO, DESTRA, SINISTRA, LEGG_DESTRA, LEGG_SINISTRA, INVERSIONE, ROTONDA, ARRIVO }

/** Prossima manovra del navigatore: direzione e metri che mancano (null se la notifica non li dice); icona della manovra se c'è. */
/** [uscita] = quale uscita prendere alla rotonda. */
data class Svolta(val direzione: Direzione, val metri: Int?, val icona: Bitmap? = null, val inizio: Int? = null, val uscita: Int? = null) {
    /** Barra sotto la distanza: piena all'inizio della manovra (al massimo dagli ultimi [BARRA] m), vuota alla svolta. */
    fun barra(): Float? {
        val m = metri ?: return null; val i = minOf(inizio ?: m, BARRA)
        return if (i <= 0) 0f else (m.toFloat() / i).coerceIn(0f, 1f)
    }
    companion object { const val BARRA = 1000 }
}

/**
 * Legge la manovra dalla notifica di guida di Google Maps ("300 m · Svolta a destra e prendi Via …", con l'icona della freccia).
 * Waze no: la sua notifica dice solo "In funzione" (provato il 16/12/2026), la manovra la dà solo ad Android Auto.
 */
object Navigatore {
    val APP = setOf("com.google.android.apps.maps", "com.waze")

    private val _svolta = MutableStateFlow<Svolta?>(null)
    val svolta: StateFlow<Svolta?> = _svolta
    @Volatile private var chiave: String? = null

    fun pubblica(k: String, s: Svolta) { chiave = k; _svolta.value = conInizio(_svolta.value, s) }

    /** Distanza da cui parte la barra: si riparte quando cambia manovra (altra direzione o distanza che risale). */
    fun conInizio(prima: Svolta?, s: Svolta): Svolta {
        val m = s.metri ?: return s.copy(inizio = prima?.inizio)
        val nuova = prima?.metri == null || prima.inizio == null || prima.direzione != s.direzione || m > prima.metri + 30
        return s.copy(inizio = if (nuova) m else prima!!.inizio)
    }
    fun togli(k: String) { if (k == chiave) { chiave = null; _svolta.value = null } }

    fun azzera() { chiave = null; _svolta.value = null }

    // l'ordine conta: "leggermente a destra" prima di "destra", "rotonda" prima delle uscite
    private val PAROLE = listOf(
        Direzione.INVERSIONE to Regex("inversione|inverti|u-turn|make a u"),
        Direzione.ROTONDA to Regex("rotonda|roundabout"),
        Direzione.LEGG_DESTRA to Regex("leggermente a destra|tieni la destra|mantieni la destra|slight right|keep right"),
        Direzione.LEGG_SINISTRA to Regex("leggermente a sinistra|tieni la sinistra|mantieni la sinistra|slight left|keep left"),
        Direzione.DESTRA to Regex("destra|right"),
        Direzione.SINISTRA to Regex("sinistra|left"),
        Direzione.LEGG_DESTRA to Regex("uscita|esci|exit"),
        // dopo le svolte e senza "arrivo": "arrivo previsto alle 15:30" c'è in quasi tutte le notifiche
        Direzione.ARRIVO to Regex("sei arrivat|la destinazione è|you have arrived|destination on the"),
        Direzione.DRITTO to Regex("dritto|prosegui|procedi|continua|straight|continue|head"),
    )
    private val DISTANZA = Regex("(\\d+(?:[.,]\\d+)?)[\\s\u00A0]*(km|m)\\b"   /* Maps scrive "60\u00A0m" */, RegexOption.IGNORE_CASE)

    private val ORDINALI = listOf("prima", "seconda", "terza", "quarta", "quinta", "sesta")
    private val USCITA = Regex("(\\d)[\\s\u00A0]*(?:ª|a|°)?[\\s\u00A0]*uscita|(\\d)(?:st|nd|rd|th) exit|(${ORDINALI.joinToString("|")}) uscita")
    private fun uscita(t: String) = USCITA.find(t)?.let { m -> (m.groupValues[1] + m.groupValues[2]).toIntOrNull() ?: (ORDINALI.indexOf(m.groupValues[3]) + 1) }?.takeIf { it > 0 }

    /** Testo della notifica → manovra; null se non sembra una notifica di guida. */
    fun leggi(testo: String): Svolta? {
        val t = testo.lowercase(Locale.ITALY)
        val dir = PAROLE.firstOrNull { it.second.containsMatchIn(t) }?.first
        val metri = DISTANZA.find(t)?.let { m ->
            val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return@let null
            (if (m.groupValues[2].equals("km", true)) n * 1000 else n).toInt()
        }
        if (dir == null && metri == null) return null
        val d = dir ?: Direzione.DRITTO
        return Svolta(d, metri.takeIf { it != 0 || d != Direzione.DRITTO }, uscita = if (d == Direzione.ROTONDA) uscita(t) else null)      // alla partenza Maps scrive "0 m · Procedi verso …"
    }

    /** "350 m", "1,2 km". */
    fun distanza(m: Int) = if (m < 1000) "${m / 10 * 10} m" else "%.1f km".format(Locale.ITALY, m / 1000.0)
}

/** Va abilitato a mano: Impostazioni di Android → Accesso alle notifiche → Auto OBD (pulsante nella scheda Impostazioni). */
class NavigatoreListener : NotificationListenerService() {
    private val radio = object : android.content.BroadcastReceiver() {      // Bluetooth spento e riacceso: la ricerca dell'orologio va rifatta
        override fun onReceive(c: android.content.Context, i: android.content.Intent) { if (i.getIntExtra(android.bluetooth.BluetoothAdapter.EXTRA_STATE, 0) == android.bluetooth.BluetoothAdapter.STATE_ON) Orologio.decidiPresto(c) } }
    private var ascolta = false
    override fun onListenerConnected() { vivo = this; if (!ascolta) { ascolta = true; registerReceiver(radio, android.content.IntentFilter(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED), RECEIVER_EXPORTED) }; Orologio.decidiPresto(this); Diario.scrivi(this, "lettore notifiche collegato"); activeNotifications?.forEach(::onNotificationPosted) }
    override fun onListenerDisconnected() { vivo = null; Diario.scrivi(this, "lettore notifiche scollegato"); Navigatore.azzera()
        requestRebind(android.content.ComponentName(this, NavigatoreListener::class.java)) }

    override fun onDestroy() { if (ascolta) { ascolta = false; unregisterReceiver(radio) }; super.onDestroy() }

    private val EMERGENZE = Regex("cellbroadcast| eew|emergency|safetyhub|personalsafety", RegexOption.IGNORE_CASE)

    /** Con l'HUD aperto Android tace tutto: un'emergenza (terremoto, IT-alert) spegne il silenzio e si rilancia con suono e avviso. */
    private fun emergenza(sbn: StatusBarNotification) {
        if (!Quieto.attivo || !EMERGENZE.containsMatchIn("${sbn.packageName} ${sbn.notification.channelId}")) return
        val r = Ranking()
        if (!currentRanking.getRanking(sbn.key, r) || r.importance < NotificationManager.IMPORTANCE_HIGH) return
        Diario.scrivi(this, "HUD: emergenza da ${sbn.packageName} canale=${sbn.notification.channelId}, tolgo il silenzio")
        Quieto.imposta(this, false); Suono.bip(); ViaggioService.canali(this)
        val e = sbn.notification.extras
        // mezzo secondo: il tempo che Android tolga davvero il silenzio
        android.os.Handler(mainLooper).postDelayed({
            getSystemService(NotificationManager::class.java).notify("emergenza", 11, Notification.Builder(this, "allarmi").setSmallIcon(R.drawable.avviso)
                .setContentTitle(e.getCharSequence(Notification.EXTRA_TITLE)).setContentText(e.getCharSequence(Notification.EXTRA_TEXT))
                .setContentIntent(sbn.notification.contentIntent).setAutoCancel(true).build())
        }, 500)
    }

    private val viste = mutableSetOf<String>()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        emergenza(sbn)
        RadioService.notifica(this, sbn)
        Orologio.notifica(this, sbn, Ranking().takeIf { currentRanking?.getRanking(sbn.key, it) == true })
        // anche ogni notifica di navigazione di altre app: con Android Auto vero Maps non ne ha pubblicate (viaggio del 17/12)
        if (sbn.packageName in Navigatore.APP || sbn.packageName == GEARHEAD || sbn.notification.category == Notification.CATEGORY_NAVIGATION) annota(sbn)
        if (sbn.packageName !in Navigatore.APP || !sbn.isOngoing) return
        val e = sbn.notification.extras
        // "android.shortCriticalText" = la sola distanza ("50 m"): Maps la mette anche quando il titolo non la dice
        val testo = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_SUB_TEXT, Notification.EXTRA_BIG_TEXT,
            "android.shortCriticalText", "android.ongoingActivityNoti.primaryInfo", "android.ongoingActivityNoti.chipExpandedText")
            .mapNotNull { e.getCharSequence(it)?.toString() }.joinToString(" · ")
        // l'icona di Maps è la freccia vera (uscite delle rotonde comprese): nell'HUD vince sul disegno ricavato dal testo
        // prima la versione da 126 px della "now bar" Samsung (più nitida ingrandita), poi l'icona grande standard da 85 px
        val icona = listOf("android.ongoingActivityNoti.nowbarIcon", Notification.EXTRA_LARGE_ICON).firstNotNullOfOrNull { k ->
            try { e.getParcelable(k, Icon::class.java)?.loadDrawable(this)?.toBitmap() } catch (_: Exception) { null }
        }
        val s = Navigatore.leggi(testo) ?: icona?.let { Svolta(Direzione.DRITTO, null) } ?: return
        Navigatore.pubblica(sbn.key, s.copy(icona = icona))
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) { Navigatore.togli(sbn.key); Orologio.tolta(this, sbn.key) }

    /** Diagnosi della navigazione avviata da Android Auto: una riga nel diario per ogni notifica nuova di Maps/Waze/Android Auto. */
    private fun annota(sbn: StatusBarNotification) {
        val e = sbn.notification.extras
        if (!viste.add("${sbn.key}|${sbn.isOngoing}|${sbn.notification.channelId}")) return
        val titolo = e.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.take(60)
        Diario.scrivi(this, "notifica ${sbn.packageName} ongoing=${sbn.isOngoing} canale=${sbn.notification.channelId} cat=${sbn.notification.category} " +
            "titolo=«$titolo»")
    }

    companion object {
        const val GEARHEAD = "com.google.android.projection.gearhead"
        @Volatile private var vivo: NavigatoreListener? = null

        /** L'immagine nella notifica del lettore di [p]. */
        fun copertina(p: String): Bitmap? = try {
            vivo?.let { l -> l.activeNotifications.firstOrNull { it.packageName == p && it.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) }?.notification?.getLargeIcon()?.loadDrawable(l)?.toBitmap() }
        } catch (_: Exception) { null }
    }
}
