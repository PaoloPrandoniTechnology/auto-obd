package org.prandoni.autoobd

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import org.prandoni.comune.Canale
import java.io.DataInputStream
import java.io.InputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * L'audio del telefono per la radio: compresso (AAC, un sesto dei dati) e messo in una coda di 3 secondi. Chi cattura non aspetta mai il Wi-Fi:
 * se la rete si ferma un attimo, i pezzi partono appena torna e la radio li copre con la sua scorta.
 */
class AudioRadio {
    private val coda = LinkedBlockingQueue<ByteArray>(140)
    /** Pezzi buttati perché la rete è rimasta ferma più di 3 secondi. */
    @Volatile var persi = 0; private set

    val attesa get() = coda.size * 21.3
    /** Il prossimo pezzo da mandare; vuoto se non c'è audio, per dire che il collegamento è vivo. */
    fun prossimo(): ByteArray = coda.poll(4, TimeUnit.SECONDS) ?: VUOTO
    fun svuota() = coda.clear()

    /** Comprime [da] (16 bit, 48 kHz, stereo) finché non finisce. */
    fun codifica(da: InputStream) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
        val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            c.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 48_000, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_BIT_RATE, 256_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, GuscioServizio.PEZZO * 2)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()
            val i = DataInputStream(da); val b = ByteArray(GuscioServizio.PEZZO); val info = MediaCodec.BufferInfo(); var t = 0L
            while (true) {
                i.readFully(b)
                var n = c.dequeueInputBuffer(0)
                while (n < 0) { esce(c, info, 5_000); n = c.dequeueInputBuffer(0) }
                c.getInputBuffer(n)!!.put(b); c.queueInputBuffer(n, 0, b.size, t, 0); t += 20_000
                esce(c, info, 0)
            }
        } catch (_: java.io.IOException) {}       // finito: telefonata, o radio scollegata
        finally { metti(VUOTO); try { c.stop() } catch (_: Exception) {}; c.release() }
    }

    private fun esce(c: MediaCodec, info: MediaCodec.BufferInfo, attesa: Long) {
        var n = c.dequeueOutputBuffer(info, attesa)
        while (n >= 0 || n == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            if (n >= 0) {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0)
                    metti(ByteArray(info.size + 1).also { it[0] = Canale.AUDIO; c.getOutputBuffer(n)!!.apply { position(info.offset) }.get(it, 1, info.size) })
                c.releaseOutputBuffer(n, false)
            }
            n = c.dequeueOutputBuffer(info, 0)
        }
    }
    private fun metti(b: ByteArray) { while (!coda.offer(b)) { coda.poll(); persi++ } }

    private companion object { val VUOTO = byteArrayOf(Canale.AUDIO) }
}
