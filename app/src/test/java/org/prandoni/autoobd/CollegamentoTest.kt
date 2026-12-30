package org.prandoni.autoobd

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.prandoni.comune.Canale
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CompletableFuture

class CollegamentoTest {
    private fun <T> coppia(telefono: (Socket) -> T, radio: (Socket) -> Unit): T = ServerSocket(0).use { ss ->
        val t = CompletableFuture.supplyAsync { ss.accept().use { telefono(it) } }
        try { Socket("127.0.0.1", ss.localPort).use(radio) } finally { }
        t.get()
    }
    private val k = ByteArray(32) { it.toByte() }

    @Test fun `abbinamento - stesso numero e stessa chiave, poi si parla nei due versi`() {
        var chiaveT: ByteArray? = null; var chiaveR: ByteArray? = null; var nT = ""; var nR = ""
        coppia({ Canale.rispondi(it, null, { n -> nT = n; true }) { c -> chiaveT = c } }) { s -> chiaveR = Canale.abbina(s) { nR = it } }
        assertEquals(6, nT.length); assertEquals(nT, nR); assertArrayEquals(chiaveT, chiaveR)
        val eco = coppia({ s -> Canale.rispondi(s, chiaveT, null) {}!!.run { val m = leggi(); invia(m.put("eco", true)); leggi().getString("a") } }) { s ->
            Canale.chiama(s, chiaveR!!).run { invia(JSONObject().put("a", "è")); val r = leggi(); assertEquals("è", r.getString("a")); assertTrue(r.getBoolean("eco")); invia(JSONObject().put("a", "fine")) } }
        assertEquals("fine", eco)
    }

    @Test fun `senza conferma niente chiave`() {
        var chiave: ByteArray? = null
        coppia({ Canale.rispondi(it, null, { false }) { c -> chiave = c } }) { s -> assertThrows(Canale.Rifiutato::class.java) { Canale.abbina(s) {} } }
        assertNull(chiave)
    }

    @Test fun `abbinamento chiuso e radio sconosciuta sono rifiutati`() {
        coppia({ try { Canale.rispondi(it, k, null) {}; fail() } catch (_: Canale.Rifiutato) {} }) { s -> assertThrows(Canale.Rifiutato::class.java) { Canale.abbina(s) {} } }
        coppia({ try { Canale.rispondi(it, null, null) {}; fail() } catch (_: Canale.Rifiutato) {} }) { s -> assertThrows(Canale.Rifiutato::class.java) { Canale.chiama(s, k) } }
    }

    @Test fun `chiave sbagliata non passa`() {
        coppia({ try { Canale.rispondi(it, k, null) {}; fail() } catch (_: IOException) {} }) { s -> assertThrows(Canale.Rifiutato::class.java) { Canale.chiama(s, ByteArray(32)) } }
    }

    @Test fun `byte a caso non fanno danni`() {
        coppia({ try { Canale.rispondi(it, k, null) {}; fail() } catch (_: IOException) {} }) { s -> s.getOutputStream().write(ByteArray(64) { -1 }); s.getOutputStream().flush() }
    }

    @Test fun `il collegamento dell'audio si riconosce e non si scambia per quello principale`() {
        assertEquals(Canale.SOLO_AUDIO, coppia({ s -> Canale.rispondi(s, k, null) {}!!.run { invia(byteArrayOf(Canale.AUDIO, 1)); invia(JSONObject()); uso } }) { s -> Canale.chiama(s, k, Canale.SOLO_AUDIO).leggi() })
        assertEquals("", coppia({ s -> Canale.rispondi(s, k, null) {}!!.uso }) { s -> Canale.chiama(s, k) })
    }

    @Test fun `video e audio passano in mezzo ai messaggi, interi e in ordine`() {
        val fotogramma = ByteArray(300_000) { (it * 31).toByte() }.also { it[0] = Canale.VIDEO }; val suono = byteArrayOf(Canale.AUDIO, 7, 8)
        val arrivati = mutableListOf<ByteArray>()
        coppia({ s -> Canale.rispondi(s, k, null) {}!!.run { invia(fotogramma); invia(suono); invia(JSONObject().put("a", 1)); leggi() } }) { s ->
            Canale.chiama(s, k).run { assertEquals(1, leggi(arrivati::add).getInt("a")); invia(JSONObject()) } }
        assertEquals(2, arrivati.size); assertArrayEquals(fotogramma, arrivati[0]); assertArrayEquals(suono, arrivati[1])
    }

    @Test fun `il cancello ripetuto subito non passa`() {
        val u = UnaVolta(10_000)
        assertEquals(listOf(true, false, false), listOf(0L, 400L, 9_999L).map(u::passa))
        assertFalse("casa non ha ancora risposto", u.passa(12_000))
        u.fatto(15_000)
        assertEquals(listOf(false, true), listOf(24_999L, 25_000L).map(u::passa))
    }

    @Test fun `un messaggio che non è JSON salta da solo e il collegamento resta`() {
        val letti = coppia({ s -> Canale.rispondi(s, k, null) {}!!.run { listOf(leggi(), leggi()) } }) { s ->
            Canale.chiama(s, k).run { invia("{rotto".toByteArray()); invia(JSONObject().put("t", "eco")) } }
        assertEquals(Canale.NON_VALIDO, letti[0].getString("t"))
        assertEquals("eco", letti[1].getString("t"))
    }

    @Test fun `chi si collega e tace viene chiuso dopo 5 secondi`() {
        val attesa = coppia({ val t0 = System.nanoTime(); try { Canale.rispondi(it, k, null) {}; fail() } catch (_: IOException) {}; (System.nanoTime() - t0) / 1e9 }) { Thread.sleep(6500) }
        assertTrue("$attesa s", attesa in 4.5..6.0)
    }
}
