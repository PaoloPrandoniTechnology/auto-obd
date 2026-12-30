package org.prandoni.autoobd

import org.junit.Assert.*
import org.junit.Test

class OrologioTest {
    private val k = Orologio.chiave("prova"); private val np = ByteArray(16) { 7 }; private val nw = ByteArray(16) { 9 }

    @Test fun `i pezzi si ricompongono e solo l'ultimo chiude`() {
        for (n in listOf(1, 499, 500, 501, 1700)) { val m = ByteArray(n) { it.toByte() }; val p = Orologio.pezzi(m, 500)
            assertArrayEquals(m, p.map { it.drop(1) }.flatten().toByteArray()); assertEquals(1, p.last()[0].toInt()); assertTrue(p.dropLast(1).all { it[0].toInt() == 0 }) }
    }

    @Test fun `una risposta non vale come domanda, né con un altro collegamento, giro o chiave`() {
        // domanda fatta come la fa l'orologio
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding"); val nonce = ByteArray(12) { 3 }
        c.init(1, javax.crypto.spec.SecretKeySpec(k, "AES"), javax.crypto.spec.GCMParameterSpec(128, nonce)); c.updateAAD(byteArrayOf('O'.code.toByte()) + np + nw + byteArrayOf(2))
        val m = nw + nonce + c.doFinal("""{"da":0,"x":"è"}""".toByteArray())
        assertEquals("""{"da":0,"x":"è"}""", Orologio.apri(k, np, 2, m).second)
        fun no(f: () -> Unit) = assertThrows(Exception::class.java) { f() }
        no { Orologio.apri(k, np, 3, m) }; no { Orologio.apri(k, ByteArray(16), 2, m) }; no { Orologio.apri(Orologio.chiave("altra"), np, 2, m) }
        no { Orologio.apri(k, np, 2, nw + Orologio.chiudi(k, np, nw, 2, "ciao, come stai oggi?")) }
    }

    @Test fun `le scritte per l'orologio perdono faccine e segni che non conosce`() {
        assertEquals("Ciao, arrivo alle 8…", Orologio.pulito("Ciao\u200E, arrivo 🚗 alle 8…", 60)); assertEquals("Citta è qui Muller", Orologio.pulito("Cittã è\u00A0qui Müller", 60))
        assertEquals("a\nb", Orologio.pulito("a\n\n  \nb", 60)); assertEquals("abc…", Orologio.pulito("abcdefgh", 4)); assertEquals("", Orologio.pulito(null, 9))
    }

    @Test fun `le notifiche non prese tornano in coda e le chiamate passano davanti`() {
        val l = (1..5).map { Orologio.Nota("$it", "App", "t$it", "x", if (it == 5) "chiamata" else "") }
        Orologio.rimetti(l); val a = Orologio.prendi(); assertEquals(listOf("5", "1", "2", "3"), a.map { it.chiave }); assertTrue(Orologio.restano())
        Orologio.rimetti(a); assertEquals(4, Orologio.prendi().size); assertEquals(1, Orologio.prendi().size); assertFalse(Orologio.restano())
    }
}
