package org.prandoni.autoobd

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Avviso di eccesso di velocità: due note morbide che salgono (do6 → mi6), timbro "a campanella" (fondamentale più un
 * filo di armonica), attacco di 5 ms per non schioccare e coda che si spegne da sola. Niente file audio: si genera qui.
 */
object Suono {
    const val HZ = 44_100
    private val NOTE = listOf(1046.5 to 0.0, 1318.5 to 0.16)    // frequenza, inizio in secondi
    private const val DURATA = 0.55                              // ogni nota suona 0,55 s (si sovrappongono un poco)
    private const val VOLUME = 0.45                              // sul massimo del campione: deciso ma non aggressivo

    fun campioni(): ShortArray {
        val n = ((NOTE.last().second + DURATA) * HZ).toInt()
        val s = DoubleArray(n)
        for ((f, t0) in NOTE) {
            val i0 = (t0 * HZ).toInt()
            for (i in 0 until (DURATA * HZ).toInt()) {
                val t = i.toDouble() / HZ
                val inv = min(1.0, t / 0.005) * exp(-t * 7.0)      // attacco 5 ms, poi decadimento
                s[i0 + i] += inv * (sin(2 * PI * f * t) + 0.25 * sin(2 * PI * 2 * f * t) * exp(-t * 10.0))
            }
        }
        val picco = s.maxOf { kotlin.math.abs(it) }
        return ShortArray(n) { (s[it] / picco * VOLUME * Short.MAX_VALUE).toInt().toShort() }
    }

    /** Una traccia pronta da suonare più volte; esce come le indicazioni del navigatore (abbassa la musica, va in auto). */
    fun traccia(): AudioTrack {
        val c = campioni()
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(HZ)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(c.size * 2).build()
            .also { it.write(c, 0, c.size) }
    }

    /** Bip d'allarme; il generatore va rilasciato o dopo una trentina di allarmi Android non ne dà altri. */
    fun bip() = try {
        val t = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
        t.startTone(ToneGenerator.TONE_PROP_BEEP2, 500)
        Handler(Looper.getMainLooper()).postDelayed({ t.release() }, 800)
        Unit
    } catch (_: Exception) {}

    fun suona(t: AudioTrack) { try { t.stop(); t.reloadStaticData(); t.play() } catch (_: Exception) {} }
}
