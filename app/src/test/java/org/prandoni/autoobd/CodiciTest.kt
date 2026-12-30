package org.prandoni.autoobd

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CodiciTest {
    private val c = File("src/main/assets/codici.csv").useLines { Codici(it) }

    @Test fun spiegaICodiciDellaGolf() {
        assertTrue("ricircolo" in c.spiega("Clima", "329476").titolo)
        assertEquals("", c.spiega("Clima", "329476").nota)
        assertTrue("carburante" in c.spiega("Elettronica centrale", "197644").titolo)
        assertEquals(c.spiega("Porta guidatore", "65588"), c.spiega("Porta passeggero", "65588"))
    }

    @Test fun codiceSconosciutoHaSempreUnaRisposta() {
        assertTrue("ricircolo" in c.spiega("Clima", "329477").titolo && "tipo di guasto" in c.spiega("Clima", "329477").nota)
        for ((nome) in Obd.CENTRALINE) assertTrue(nome, c.spiega(nome, "999999").run { cosaFare.isNotEmpty() && nota.isNotEmpty() })
        assertTrue("Non smontare" in c.spiega("Airbag", "999999").cosaFare)
        assertTrue(c.spiega("Mai vista", "1").cosaFare.isNotEmpty())
    }

    @Test fun stessaTabellaDelRicevitore() {
        val casa = File("../../04-proxmox/auto/codici.csv")      // c'è solo nella repo della domotica
        if (casa.exists()) assertEquals(casa.readLines(), File("src/main/assets/codici.csv").readLines())
    }

    /** Dongle finto: l'airbag risponde solo con l'attesa lunga, l'ABS è occupato due volte, il cambio non c'è. */
    private class Finto : Trasporto {
        override val nome = "finto"
        val comandi = mutableListOf<String>(); private var a = "7E0"; private var lungo = false; private var abs = 0
        override fun chiudi() {}
        override fun comando(cmd: String, timeoutMs: Long): String? {
            comandi += cmd
            return when {
                cmd.startsWith("ATSH") -> { a = cmd.drop(4); "OK" }
                cmd == "ATSTFF" -> { lungo = true; "OK" }
                cmd == "ATST32" -> { lungo = false; "OK" }
                cmd == "ATDPN" -> "A6"
                cmd.startsWith("0100") -> "4100BE1FA813"
                cmd == "190209" -> when (a) {
                    "715" -> if (lungo) "5902FF90010009" else "NO DATA"
                    "713" -> if (abs++ < 2) "7F1921" else "5902FF"
                    "7E1" -> "NO DATA"
                    else -> "5902FF"
                }
                else -> "OK"
            }
        }
    }

    @Test fun airbagLentoEAbsOccupatoSiLeggono() {
        val t = Finto(); val o = Obd(t) {}
        assertTrue(o.inizializza("6"))
        val l = o.guasti()!!
        assertEquals(listOf(Obd.Guasto("Airbag", "9437440", true)), l.guasti)
        assertEquals(listOf("Cambio"), l.mute)
        assertTrue(t.comandi.lastIndexOf("ATST32") > t.comandi.lastIndexOf("ATSTFF"))     // l'attesa torna normale
        assertTrue(t.comandi.lastIndexOf("ATAT1") > t.comandi.lastIndexOf("ATAT0"))
    }
}
