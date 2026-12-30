package org.prandoni.comune

import org.json.JSONObject
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Socket
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Canale cifrato tra il telefono (Auto OBD, in ascolto) e l'autoradio (app Golf, che chiama).
 * Lo stesso file è compilato nelle due app. Messaggi JSON, ognuno preceduto dalla lunghezza;
 * schermo e audio del telefono viaggiano come blocchi di byte (il primo dice cosa sono, [VIDEO] o [AUDIO]). L'audio ha un collegamento
 * tutto suo ([SOLO_AUDIO]): in fila dietro al video arriverebbe tardi.
 *
 * Abbinamento (una volta): scambio di chiavi ECDH; i due schermi mostrano lo stesso numero di 6 cifre e chi guida conferma sul telefono,
 * come col Bluetooth. La radio si impegna sulla propria chiave prima di vedere quella del telefono: chi si mette in mezzo non può
 * scegliersi il numero. Poi ogni collegamento prova da entrambe le parti di avere la chiave, e i messaggi sono AES-GCM.
 */
class Canale private constructor(private val s: Socket, private val i: DataInputStream, private val o: DataOutputStream,
                                 chiaveMia: ByteArray, chiaveSua: ByteArray, /** "" o [SOLO_AUDIO]. */ val uso: String) : Closeable {
    init { if (uso == SOLO_AUDIO) try { s.trafficClass = 0xB8 } catch (_: IOException) {} }      // il Wi-Fi lo fa passare davanti al resto

    private val mia = SecretKeySpec(chiaveMia, "AES")
    private val sua = SecretKeySpec(chiaveSua, "AES")
    private var inviati = 0L
    private var letti = 0L

    /** Byte passati finora nei due versi: non sono internet. */
    @Volatile var passati = 0L; private set

    fun invia(m: JSONObject) = invia(m.toString().toByteArray())
    /** [b]: un messaggio JSON, o un blocco che comincia con [VIDEO] o [AUDIO]. */
    @Synchronized fun invia(b: ByteArray) { scrivi(o, cifra(Cipher.ENCRYPT_MODE, mia, inviati++, b)); passati += b.size }

    /** Aspetta il prossimo messaggio; i blocchi di byte che arrivano intanto vanno a [blocco]. IOException se il collegamento cade o i dati sono stati alterati. */
    fun leggi(blocco: (ByteArray) -> Unit = {}): JSONObject {
        while (true) {
            val b = try { cifra(Cipher.DECRYPT_MODE, sua, letti++, leggi(i)) } catch (e: java.security.GeneralSecurityException) { throw IOException("messaggio non valido", e) }
            passati += b.size
            if (b.isNotEmpty() && (b[0] == VIDEO || b[0] == AUDIO)) blocco(b)
            // cifrato bene ma non è JSON (un errore dell'altra app): salta solo lui, il collegamento resta
            else return try { JSONObject(String(b)) } catch (e: org.json.JSONException) { JSONObject().put("t", NON_VALIDO).put("errore", "${e.message}") }
        }
    }

    override fun close() = s.close()

    companion object {
        const val PORTA = 8377
        const val VIDEO: Byte = 1       // [VIDEO, 1 = formato | 0 = fotogramma, dati]; il formato comincia con larghezza e altezza (2 byte l'una)
        const val AUDIO: Byte = 2       // [AUDIO, un pezzo AAC-LC da 1024 campioni, 48 kHz, stereo]; vuoto = per ora niente audio
        const val SOLO_AUDIO = "audio"
        /** Tipo del messaggio che [leggi] restituisce al posto di uno che non è JSON; chi non lo conosce lo ignora. */
        const val NON_VALIDO = "non valido"
        const val SILENZIO_MS = 15_000          // nessun messaggio per 15 s: collegamento morto (ognuno manda almeno un "ping" ogni 5 s)
        private const val PRESENTAZIONE_MS = 5_000
        private const val MASSIMO = 2 * 1024 * 1024
        private val caso = SecureRandom()

        /** Lato radio: [chiave] è quella dell'abbinamento. */
        fun chiama(s: Socket, chiave: ByteArray, uso: String = ""): Canale {
            val (i, o) = flussi(s)
            val nr = casuale()
            scrivi(o, JSONObject().put("ciao", 1).put("nr", hex(nr)).put("uso", uso))
            val r = leggiJson(i)
            if (r.has("no")) throw Rifiutato(r.getString("no"))
            val nt = bytes(r.getString("nt"))
            verifica(r.getString("prova"), hmac(chiave, "prova telefono$uso", nr, nt))
            scrivi(o, JSONObject().put("prova", hex(hmac(chiave, "prova radio$uso", nr, nt))))
            return Canale(s, i, o, hmac(chiave, "radio", nr, nt), hmac(chiave, "telefono", nr, nt), uso)
        }

        /** Lato telefono: risponde a chi chiama. Null se era un abbinamento (la nuova chiave è già passata a [abbinata]). */
        fun rispondi(s: Socket, chiave: ByteArray?, conferma: ((String) -> Boolean)?, abbinata: (ByteArray) -> Unit): Canale? {
            val (i, o) = flussi(s)
            s.soTimeout = PRESENTAZIONE_MS      // chi si collega e tace non tiene occupato il telefono
            val c = leggiJson(i)
            if (c.has("impegno")) {
                if (conferma == null) { scrivi(o, JSONObject().put("no", "apri l'abbinamento sul telefono")); throw Rifiutato("abbinamento non aperto") }
                val kp = coppia(); val nt = casuale(); val pt = kp.public.encoded
                scrivi(o, JSONObject().put("pub", hex(pt)).put("nt", hex(nt)))
                val r = leggiJson(i)
                val pr = bytes(r.getString("pub")); val nr = bytes(r.getString("nr"))
                verifica(c.getString("impegno"), sha(pr, nr))
                if (!conferma(numero(pr, pt, nr, nt))) { scrivi(o, JSONObject().put("no", "abbinamento annullato sul telefono")); return null }
                abbinata(segreto(kp.private, pr, nr, nt))
                scrivi(o, JSONObject().put("ok", 1))
                return null
            }
            if (chiave == null) { scrivi(o, JSONObject().put("no", NON_ABBINATA)); throw Rifiutato(NON_ABBINATA) }
            val nr = bytes(c.getString("nr")); val nt = casuale(); val uso = c.optString("uso")
            scrivi(o, JSONObject().put("nt", hex(nt)).put("prova", hex(hmac(chiave, "prova telefono$uso", nr, nt))))
            verifica(leggiJson(i).getString("prova"), hmac(chiave, "prova radio$uso", nr, nt))
            s.soTimeout = SILENZIO_MS
            return Canale(s, i, o, hmac(chiave, "telefono", nr, nt), hmac(chiave, "radio", nr, nt), uso)
        }

        /** Lato radio: [mostra] riceve il numero da confrontare; ritorna la chiave, dopo la conferma sul telefono. */
        fun abbina(s: Socket, mostra: (String) -> Unit): ByteArray {
            val (i, o) = flussi(s)
            s.soTimeout = 120_000
            val kp = coppia(); val nr = casuale(); val pr = kp.public.encoded
            scrivi(o, JSONObject().put("impegno", hex(sha(pr, nr))))
            val r = leggiJson(i)
            if (r.has("no")) throw Rifiutato(r.getString("no"))
            val pt = bytes(r.getString("pub")); val nt = bytes(r.getString("nt"))
            scrivi(o, JSONObject().put("pub", hex(pr)).put("nr", hex(nr)))
            mostra(numero(pr, pt, nr, nt))
            val f = leggiJson(i)
            if (f.has("no")) throw Rifiutato(f.getString("no"))
            return segreto(kp.private, pt, nr, nt)
        }

        const val NON_ABBINATA = "radio non abbinata"

        private fun flussi(s: Socket): Pair<DataInputStream, DataOutputStream> {
            // poco in viaggio (128 KB, un terzo di secondo di video a 3 Mbit/s): se il Wi-Fi rallenta, il video salta invece di accumulare ritardo
            s.tcpNoDelay = true; s.soTimeout = SILENZIO_MS; s.sendBufferSize = 128 * 1024
            return DataInputStream(s.getInputStream().buffered()) to DataOutputStream(s.getOutputStream().buffered())
        }
        private fun scrivi(o: DataOutputStream, j: JSONObject) = scrivi(o, j.toString().toByteArray())
        private fun scrivi(o: DataOutputStream, b: ByteArray) { o.writeInt(b.size); o.write(b); o.flush() }
        private fun leggi(i: DataInputStream, massimo: Int = MASSIMO): ByteArray {
            val n = i.readInt(); if (n !in 1..massimo) throw IOException("messaggio di $n byte")
            return ByteArray(n).also { i.readFully(it) }
        }
        private fun leggiJson(i: DataInputStream) = try { JSONObject(String(leggi(i, 4096))) } catch (e: org.json.JSONException) { throw IOException("saluto non valido", e) }

        private fun casuale() = ByteArray(16).also(caso::nextBytes)
        private fun coppia() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        private fun segreto(mia: java.security.PrivateKey, sua: ByteArray, nr: ByteArray, nt: ByteArray): ByteArray {
            val k = KeyAgreement.getInstance("ECDH").apply { init(mia); doPhase(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(sua)), true) }
            return hmac(k.generateSecret(), "chiave lunga", nr, nt)
        }
        private fun sha(vararg p: ByteArray) = MessageDigest.getInstance("SHA-256").run { p.forEach { update(ByteBuffer.allocate(4).putInt(it.size).array()); update(it) }; digest() }
        private fun numero(vararg p: ByteArray) = "%06d".format((ByteBuffer.wrap(sha(*p)).long and Long.MAX_VALUE) % 1_000_000)
        private fun hmac(k: ByteArray, uso: String, a: ByteArray, b: ByteArray): ByteArray =
            Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(k, "HmacSHA256")); update(uso.toByteArray()); update(0); update(a); update(b); doFinal() }
        private fun verifica(avuta: String, attesa: ByteArray) { if (!MessageDigest.isEqual(bytes(avuta), attesa)) throw Rifiutato("la radio e il telefono non sono più abbinati, abbinali di nuovo") }
        // il contatore fa da IV: con una chiave nuova a ogni collegamento e per ogni verso non si ripete mai
        private fun cifra(modo: Int, k: SecretKeySpec, n: Long, b: ByteArray): ByteArray =
            Cipher.getInstance("AES/GCM/NoPadding").run { init(modo, k, GCMParameterSpec(128, ByteBuffer.allocate(12).putInt(0).putLong(n).array())); doFinal(b) }

        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        fun bytes(h: String): ByteArray {
            if (h.length % 2 != 0) throw IOException("esadecimale non valido")
            return ByteArray(h.length / 2) { h.substring(2 * it, 2 * it + 2).toIntOrNull(16)?.toByte() ?: throw IOException("esadecimale non valido") }
        }
    }

    class Rifiutato(m: String) : IOException(m)
}
