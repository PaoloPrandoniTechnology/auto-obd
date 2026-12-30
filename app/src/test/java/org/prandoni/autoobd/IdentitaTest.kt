package org.prandoni.autoobd

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentitaTest {
    private val oggi = LocalDate.of(2026, 12, 20)

    @Test fun telaio() {
        assertEquals(listOf("Modello" to "Volkswagen Golf 7", "Anno modello" to "2017", "Fabbrica" to "Zwickau"), Identita.daTelaio("WVWZZZAUZHP000001"))
        assertTrue(Identita.daTelaio("").isEmpty())
    }

    @Test fun testoDalleCentraline() {
        assertEquals("CZCA", Elm.testoUds("62F1AD435A4341\r\r>", "F1AD"))
        assertEquals("1.4l R4 TFSI", Elm.testoUds("010\r0:62F197312E\r1:346C2052342054\r2:465349202020AA\r\r>", "F197"))
        assertNull(Elm.testoUds("7F2231\r\r>", "F197"))
        assertNull(Elm.testoUds("6222030269E3\r\r>", "2203"))   // numero, non testo
        assertEquals("1.4 TSI 125 CV (92 kW)", Identita.daCentraline(mapOf("Motore F1AD" to "CZCA", "Motore F197" to "R4 1,4l"))[0].second)
        assertEquals("R4 1,4l", Identita.daCentraline(mapOf("Motore F197" to "R4 1,4l"))[0].second)
    }

    @Test fun senzaCentralinaDelCambioEManuale() {
        assertEquals(listOf("Cambio" to "manuale (dedotto)"), Identita.daCentraline(emptyMap(), cambioMuto = true))
        assertEquals(listOf("Cambio" to "DQ200"), Identita.daCentraline(mapOf("Cambio F197" to "DQ200"), cambioMuto = true))
    }

    /** ABS del 20/12/2026: dopo un "occupata" il riempitivo AAAAAA diventava il guasto 11184810. */
    @Test fun riempitivoDopoOccupataNonEGuasto() {
        assertEquals(listOf("16401" to 9), Elm.guastiUds("7F1921\r007\r0:590299004011\r1:09AAAAAAAAAAAA\r\r>"))
    }

    @Test fun motoreMutoSiRitentaRifiutoNo() {
        fun obd(motore: String) = Obd(object : Trasporto {
            override val nome = "finto"; override fun chiudi() {}
            override fun comando(cmd: String, timeoutMs: Long) = when { cmd.startsWith("0100") -> "4100BE3FA813"; cmd == "ATDPN" -> "A6"; cmd.startsWith("22") -> motore; else -> "OK" }
        }) {}.also { it.inizializza("6") }
        assertNull(obd("NO DATA").identita())
        assertEquals(emptyMap<String, String>(), obd("7F2231").identita())
    }

    @Test fun mancanti() {
        val pieno = DatiAuto(kmTotali = 1.0, tagliandoData = "2026-09-15", tagliandoKm = 1.0, tagliandoOgniKm = 20000.0,
            revisione = "2027-04-30", bollo = "2027-04-30", assicurazione = "2027-03-22", batteria = "2024-01-01")
        assertTrue(pieno.daInserire(oggi).isEmpty())
        assertEquals(listOf("Scadenza bollo", "Batteria cambiata il"), pieno.copy(bollo = "2026-11-20", batteria = null).daInserire(oggi).map { it.first })
        assertTrue(pieno.copy(revisione = "2026-04-30").daInserire(oggi).single().second.startsWith("data passata"))
        assertEquals(8, DatiAuto().daInserire(oggi).size)
    }
}
