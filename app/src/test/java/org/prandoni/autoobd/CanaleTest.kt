package org.prandoni.autoobd

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dongle che risponde a ogni domanda dopo [ritardo] ms (tempo finto), come quando l'autoradio scarica la rubrica. */
private class DongleLento(var ritardo: Long, val risposte: (String) -> String) : Canale() {
    var ora = 0L; val arrivi = ArrayDeque<Pair<Long, String>>(); val domande = mutableListOf<String>()
    override val nome = "finto"
    override fun chiudi() {}
    override fun manda(cmd: String) { domande += cmd; arrivi.addLast(ora + ritardo to risposte(cmd)) }
    override fun aspetta(ms: Long): String? {
        val (quando, testo) = arrivi.firstOrNull() ?: run { ora += ms; return null }
        if (quando > ora + ms) { ora += ms; return null }
        ora = maxOf(ora, quando); arrivi.removeFirst(); return testo
    }
}

class CanaleTest {
    @Test fun laRispostaInRitardoNonFinisceAllaDomandaDopo() {
        val d = DongleLento(3000) { "r:$it" }
        assertNull(d.comando("ATAT1", 2000))
        assertEquals("r:ATDPN", d.comando("ATDPN", 4000))
    }

    @Test fun unRitardoBreveDaComunqueIlValore() {
        val obd = Obd(DongleLento(3500) { if (it == "010C") "410C1AF8" else "NO DATA" }) {}
        assertEquals(1726.0, obd.leggi(0x0C)!!, 0.01)
    }

    @Test fun seTaceDelTuttoIlCanaleSiRiapre() {
        val d = DongleLento(60_000) { "" }
        assertNull(d.comando("010C1", 4000))
        assertThrows(IOException::class.java) { d.comando("010D1", 4000) }
        assertEquals(listOf("010C1"), d.domande)
        assertTrue("accorgersene in fretta: ${d.ora} ms", d.ora <= 10_000)
    }

    @Test fun inizializzaRifiutaUnProtocolloCheNonEsiste() {
        val obd = Obd(DongleLento(0) { when (it) { "0100" -> "4100BE3FA813"; "ATDPN" -> "ATH0"; else -> "OK" } }) {}
        assertEquals(false, obd.inizializza("6"))
    }
}
