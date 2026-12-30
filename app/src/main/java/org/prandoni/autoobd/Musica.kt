package org.prandoni.autoobd

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.media.MediaBrowserService
import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject

/** Scelte della musica automatica, senza Android: provate da MusicaTest. */
object MusicaConti {
    /** Chi comandare: chi suona (il più recente, come li ordina Android), se no l'ultima app usata in auto, se no la prima. */
    fun <T> scegli(l: List<T>, suona: (T) -> Boolean, pkg: (T) -> String, ultima: String): T? =
        l.firstOrNull(suona) ?: l.firstOrNull { pkg(it) == ultima } ?: l.firstOrNull()

    /** App da far partire all'accensione: quella fissa se scelta, se no l'ultima sentita in auto; null = niente. */
    fun daAvviare(accesa: Boolean, fissa: String, ultima: String) = if (!accesa) null else fissa.ifEmpty { ultima }.ifEmpty { null }
}

/**
 * La musica del telefono vista dall'autoradio: cosa suona, comandi, elenchi delle app (stazioni, preferiti) e ripartenza automatica.
 * Le sessioni si leggono grazie all'Accesso alle notifiche già dato a [NavigatoreListener]. Tutto sul thread principale.
 */
class Musica(private val ctx: Context, private val inRadio: () -> Boolean, private val manda: (JSONObject) -> Unit) {
    private val imp = Impostazioni(ctx)
    private val h = Handler(Looper.getMainLooper())
    private val msm = ctx.getSystemService(MediaSessionManager::class.java)
    private val am = ctx.getSystemService(AudioManager::class.java)
    private val chi = ComponentName(ctx, NavigatoreListener::class.java)
    private var attuale: MediaController? = null
    private var copertina: Any? = null
    private var senzaFoto = false
    /** Tutte le sessioni aperte: una che comincia a suonare dentro la sua app deve farsi sentire anche se non è [attuale]. */
    private val ascoltate = HashMap<MediaSession.Token, MediaController>()
    private var sfoglia: MediaBrowser? = null
    /** Aperto per far ripartire l'ultimo ascolto: i suoi elenchi avrebbero solo quello. */
    private var sfogliaRecente = false
    private var chiuso = false

    private val sessioni = MediaSessionManager.OnActiveSessionsChangedListener { segui() }
    private val ascolta = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(s: PlaybackState?) { ricorda(); segui(); stato() }
        override fun onMetadataChanged(m: MediaMetadata?) = stato()
        override fun onSessionDestroyed() = segui()
    }

    fun avvia() = try { msm.addOnActiveSessionsChangedListener(sessioni, chi, h); segui(); true }
        catch (e: SecurityException) { Diario.scrivi(ctx, "autoradio: musica non leggibile, manca l'Accesso alle notifiche"); false }

    fun chiudi() {
        chiuso = true; h.removeCallbacksAndMessages(null)
        msm.removeOnActiveSessionsChangedListener(sessioni); ascoltate.values.forEach { it.unregisterCallback(ascolta) }; ascoltate.clear(); attuale = null
        sfoglia?.disconnect(); sfoglia = null
    }

    private fun attive() = try { msm.getActiveSessions(chi).filter { it.packageName !in ESCLUSE && it.packageName != ctx.packageName } } catch (_: SecurityException) { emptyList() }
    private fun suona(c: MediaController) = c.playbackState?.state in setOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING)

    private fun segui() {
        if (chiuso) return
        val l = attive(); val ora = l.mapTo(HashSet()) { it.sessionToken }
        ascoltate.keys.filter { it !in ora }.forEach { ascoltate.remove(it)?.unregisterCallback(ascolta) }
        l.forEach { c -> ascoltate.getOrPut(c.sessionToken) { c.also { it.registerCallback(ascolta, h) } } }
        val c = MusicaConti.scegli(l, ::suona, { it.packageName }, imp.musicaUltima)?.let { ascoltate[it.sessionToken] }
        if (c?.sessionToken == attuale?.sessionToken) return
        attuale = c; copertina = null; ricorda(); stato()
    }

    private fun ricorda() { attuale?.let { if (suona(it) && it.packageName != imp.musicaUltima) imp.musicaUltima = it.packageName } }

    /** Manda tutto da capo: la radio si è appena collegata. */
    fun tutto() { copertina = null; stato(); manda(JSONObject().put("t", "app").put("l", JSONArray().apply { app(ctx).filter { it.first in AppRadio.scelti(imp) }.forEach { (p, n) -> put(JSONObject().put("p", p).put("n", n)) } })) }

    private fun stato() {
        if (chiuso) return
        val c = attuale; val m = c?.metadata; val s = c?.playbackState
        val o = JSONObject().put("t", "musica").put("pkg", c?.packageName ?: "").put("app", c?.let { nome(ctx, it.packageName) } ?: "")
        fun testo(vararg k: String) = k.firstNotNullOfOrNull { m?.getText(it)?.toString()?.takeIf(String::isNotBlank) } ?: ""
        o.put("titolo", testo(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, MediaMetadata.METADATA_KEY_TITLE))
        o.put("artista", testo(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, MediaMetadata.METADATA_KEY_ALBUM_ARTIST))
        o.put("suona", c != null && suona(c)).put("durata", (m?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0))
        // posizione riportata a adesso: i due orologi non c'entrano, la radio conta da quando riceve
        val pos = if (s == null) 0L else s.position + if (s.state == PlaybackState.STATE_PLAYING) ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong() else 0L
        o.put("pos", pos.coerceAtLeast(0))
        val a = s?.actions ?: 0L
        o.put("avanti", a and PlaybackState.ACTION_SKIP_TO_NEXT != 0L).put("indietro", a and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L)
        o.put("cerca", a and PlaybackState.ACTION_SEEK_TO != 0L)
        o.put("vol", am.getStreamVolume(AudioManager.STREAM_MUSIC)).put("volMax", am.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
        manda(o)
        val b = m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m?.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: m?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val dove = testo(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
        val firma = "${c?.packageName}|${o["titolo"]}|" + (b?.let { "${it.width}x${it.height}|${it.generationId}" } ?: dove)
        if (firma == copertina) return
        copertina = firma; senzaFoto = b == null
        fun foto(x: Bitmap?) = manda(JSONObject().put("t", "copertina").put("jpg", x?.let(::jpeg) ?: ""))
        foto(b)
        // molte app (le radio soprattutto) non danno l'immagine ma solo dov'è, o la mettono soltanto nella notifica
        if (b == null && c != null) Thread({ val x = scarica(dove) ?: NavigatoreListener.copertina(c.packageName)
            if (x != null) h.post { if (!chiuso && copertina == firma) { senzaFoto = false; foto(x) } } }, "copertina").start()
    }

    /** La notifica dell'app che suona è cambiata: se manca la copertina, può essere arrivata lì. */
    fun notifica(p: String) { h.post { if (senzaFoto && attuale?.packageName == p) { copertina = null; stato() } } }

    private fun scarica(dove: String): Bitmap? = try {
        val u = android.net.Uri.parse(dove)
        val b = when (u.scheme) {
            "http", "https" -> (java.net.URL(dove).openConnection() as java.net.HttpURLConnection).run { connectTimeout = 6000; readTimeout = 8000; try { inputStream.use { it.readNBytes(MASSIMA) } } finally { disconnect() } }
            "content", "android.resource" -> ctx.contentResolver.openInputStream(u)?.use { it.readNBytes(MASSIMA) }
            else -> null
        }
        b?.let { x -> val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(x, 0, x.size, o)
            BitmapFactory.decodeByteArray(x, 0, x.size, BitmapFactory.Options().apply { inSampleSize = (maxOf(o.outWidth, o.outHeight) / 640).coerceAtLeast(1) }) }
    } catch (_: Exception) { null }

    private fun jpeg(b: Bitmap): String = try {
        val sw = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
        val k = 320f / maxOf(sw.width, sw.height)
        val r = if (k < 1) Bitmap.createScaledBitmap(sw, (sw.width * k).toInt().coerceAtLeast(1), (sw.height * k).toInt().coerceAtLeast(1), true) else sw
        android.util.Base64.encodeToString(java.io.ByteArrayOutputStream().also { r.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray(), android.util.Base64.NO_WRAP)
    } catch (_: Exception) { "" }

    /** Cambia a ogni scelta: una ripartenza rimasta a metà non deve coprire l'ultima. */
    private var giro = 0
    fun annulla() { giro++ }
    fun suonaOra() = attuale?.let(::suona) == true
    fun pausa() { annulla(); attuale?.transportControls?.pause() }

    fun comando(c: JSONObject) {
        val t = attuale?.transportControls
        if (c.optString("a") in setOf("play", "pausa", "app", "suona")) annulla()
        when (c.optString("a")) {
            "play" -> if (t != null) t.play() else riparti("richiesta dalla radio")
            "pausa" -> t?.pause()
            "avanti" -> t?.skipToNext()
            "indietro" -> t?.skipToPrevious()
            "vai" -> t?.seekTo(c.optLong("ms"))
            "volume" -> { am.setStreamVolume(AudioManager.STREAM_MUSIC, c.optInt("v").coerceIn(0, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0); stato() }
            "app" -> fai(c.getString("p"), "scelta sulla radio")
            "sfoglia" -> elenco(c.getString("p"), c.optString("id"))
            "suona" -> suonaVoce(c.getString("p"), c.getString("id"))
        }
    }

    // ---------- ripartenza ----------

    /** All'accensione dell'auto, dopo il ritardo scelto; non fa niente se qualcosa suona già o c'è una telefonata. */
    fun automatica(tentativo: Int = 0, mio: Int = giro) {
        val p = MusicaConti.daAvviare(imp.musicaAuto, imp.musicaFissa, imp.musicaUltima) ?: return
        h.postDelayed({
            if (chiuso || mio != giro || am.isMusicActive || attive().any(::suona)) return@postDelayed
            val pronta = inRadio() || am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
            if (am.mode != AudioManager.MODE_NORMAL) return@postDelayed automatica(maxOf(tentativo, 1), mio)      // telefonata: si aspetta che finisca
            if (!pronta && tentativo < 20) return@postDelayed automatica(tentativo + 1, mio)                       // audio dell'auto non ancora pronto
            if (!pronta) return@postDelayed Diario.scrivi(ctx, "autoradio: musica non avviata, l'audio dell'auto non si è collegato")
            if (imp.musicaVolume >= 0) am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * imp.musicaVolume / 100, 0)
            fai(p, "musica automatica")
        }, if (tentativo == 0) imp.musicaRitardo * 1000L else 3000L)
    }

    private fun riparti(perche: String) { MusicaConti.daAvviare(true, imp.musicaFissa, imp.musicaUltima)?.let { fai(it, perche) } }

    /** Tre strade, una dopo l'altra finché suona: la sessione già aperta, il servizio musicale dell'app, il tasto Play. */
    private fun fai(p: String, perche: String) {
        val mio = ++giro
        val passi = listOf<Pair<String, () -> Unit>>(
            "sessione" to { attive().firstOrNull { it.packageName == p }?.transportControls?.play() },
            "servizio" to { collega(p, true) { b -> if (mio == giro) MediaController(ctx, b.sessionToken).transportControls.play() } },
            "tasto" to { tasto(p) })
        fun prova(i: Int) {
            if (chiuso || mio != giro) return
            if (i > 0 && attive().any { it.packageName == p && suona(it) }) return Diario.scrivi(ctx, "autoradio: ${nome(ctx, p)} suona (${passi[i - 1].first}, $perche)")
            if (i == passi.size) {
                Diario.scrivi(ctx, "autoradio: ${nome(ctx, p)} non è ripartita ($perche)")
                manda(JSONObject().put("t", "esito").put("ok", false).put("testo", "${nome(ctx, p)} non riparte da sola: aprila una volta sul telefono")); return
            }
            try { passi[i].second() } catch (e: Exception) { Diario.scrivi(ctx, "autoradio: ${passi[i].first} di ${nome(ctx, p)}: $e") }
            h.postDelayed({ prova(i + 1) }, 5000)
        }
        prova(0)
    }

    private fun tasto(p: String) {
        val r = ctx.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(p), 0).firstOrNull()?.activityInfo ?: return
        for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) ctx.sendBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).setClassName(p, r.name)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(a, KeyEvent.KEYCODE_MEDIA_PLAY)))
    }

    // ---------- elenchi (stazioni, preferiti, playlist) ----------

    /** Apre il servizio musicale di un'app; molte app accettano solo Android Auto: allora [fatto] non viene chiamato e la radio lo dice. */
    private fun collega(p: String, recente: Boolean = false, no: () -> Unit = {}, fatto: (MediaBrowser) -> Unit) {
        sfoglia?.let { if (it.isConnected && it.serviceComponent.packageName == p && !recente && !sfogliaRecente) return fatto(it) else it.disconnect() }
        val s = servizi(ctx).firstOrNull { it.packageName == p } ?: return no()
        lateinit var b: MediaBrowser
        b = MediaBrowser(ctx, ComponentName(p, s.name), object : MediaBrowser.ConnectionCallback() {
            override fun onConnected() { if (!chiuso) fatto(b) }
            override fun onConnectionFailed() { Diario.scrivi(ctx, "autoradio: ${nome(ctx, p)} non apre i suoi elenchi ad altre app"); no() }
        }, if (recente) Bundle().apply { putBoolean(MediaBrowserService.BrowserRoot.EXTRA_RECENT, true) } else null)
        sfoglia = b; sfogliaRecente = recente; b.connect()
    }

    private fun elenco(p: String, id: String) {
        fun rispondi(l: List<MediaBrowser.MediaItem>?) = manda(JSONObject().put("t", "elenco").put("p", p).put("id", id).put("ok", l != null).put("l", JSONArray().apply {
            l.orEmpty().take(200).forEach { v -> put(JSONObject().put("id", v.mediaId).put("titolo", v.description.title ?: "").put("sotto", v.description.subtitle ?: "").put("suona", v.isPlayable).put("apre", v.isBrowsable)) } }))
        collega(p, no = { rispondi(null) }) { b ->
            val quale = id.ifEmpty { b.root }
            var risposto = false
            h.postDelayed({ if (!risposto) { risposto = true; rispondi(null) } }, 12_000)
            b.unsubscribe(quale)
            b.subscribe(quale, object : MediaBrowser.SubscriptionCallback() {
                override fun onChildrenLoaded(x: String, l: MutableList<MediaBrowser.MediaItem>) { risposto = true; if (!chiuso) rispondi(l) }
                override fun onError(x: String) { if (!risposto) { risposto = true; rispondi(null) } }
            })
        }
    }

    private fun suonaVoce(p: String, id: String) = collega(p) { b -> MediaController(ctx, b.sessionToken).transportControls.playFromMediaId(id, null) }

    companion object {
        private const val MASSIMA = 4_000_000
        private val ESCLUSE = setOf("com.android.server.telecom", "com.google.android.projection.gearhead", "com.android.bluetooth", "com.google.android.googlequicksearchbox")

        private fun servizi(ctx: Context) = ctx.packageManager.queryIntentServices(Intent(MediaBrowserService.SERVICE_INTERFACE), 0).map { it.serviceInfo }
            .filter { it.packageName !in ESCLUSE && !it.packageName.endsWith(".bluetooth") && it.packageName != ctx.packageName }

        fun nome(ctx: Context, p: String) = try { ctx.packageManager.run { getApplicationLabel(getApplicationInfo(p, 0)).toString() } } catch (_: Exception) { p }

        /** App musicali del telefono: pacchetto e nome. */
        fun app(ctx: Context) = servizi(ctx).map { it.packageName }.distinct().map { it to nome(ctx, it) }.sortedBy { it.second.lowercase() }
    }
}
