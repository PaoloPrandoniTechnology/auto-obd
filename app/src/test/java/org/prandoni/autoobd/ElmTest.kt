package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ElmTest {
    @Test fun rispostaSemplice() {
        assertEquals(listOf(0x1A, 0xF8), Elm.dati("410C1AF8\r\r>", 0x01, 0x0C)?.toList())
        assertEquals(listOf(0x1A, 0xF8), Elm.dati("41 0C 1A F8 \r\r>", 0x01, 0x0C)?.toList())
        assertEquals(listOf(0x32), Elm.dati("SEARCHING...\r410D32\r\r>", 0x01, 0x0D)?.toList())
    }

    @Test fun rispostaConEcoEPidSbagliato() {
        assertEquals(listOf(0x5A), Elm.dati("010D\r410D5A\r>", 0x01, 0x0D)?.toList())
        assertNull(Elm.dati("410C1AF8\r>", 0x01, 0x0D))
    }

    @Test fun errori() {
        for (e in listOf("NO DATA\r>", "?\r>", "STOPPED\r>", "CAN ERROR\r>", "UNABLE TO CONNECT\r>", "BUS INIT: ...ERROR\r>", "", ">"))
            assertNull(e, Elm.dati(e, 0x01, 0x0C))
    }

    @Test fun erroriConSpazioNonSonoRighe() {     // gli spazi si tolgono prima del confronto
        for (e in listOf("NO DATA\r\r>", "BUFFER FULL\r>", "NO RESPONSE\r>")) assertEquals(e, emptyList<String>(), Elm.righe(e))
    }

    @Test fun piuCentraliniPrendeIlPrimo() {
        assertEquals(listOf(0xBE, 0x3F, 0xA8, 0x13), Elm.dati("4100BE3FA813\r4100983B0011\r>", 0x01, 0x00)?.toList())
    }

    @Test fun decodifica() {
        assertEquals(1726.0, Elm.valore(0x0C, intArrayOf(0x1A, 0xF8))!!, 0.01)
        assertEquals(50.0, Elm.valore(0x0D, intArrayOf(50))!!, 0.01)
        assertEquals(50.0, Elm.valore(0x05, intArrayOf(90))!!, 0.01)
        assertEquals(100.0, Elm.valore(0x04, intArrayOf(255))!!, 0.01)
        assertEquals(12.34, Elm.valore(0x10, intArrayOf(0x04, 0xD2))!!, 0.001)
        assertEquals(14.2, Elm.valore(0x42, intArrayOf(0x37, 0x78))!!, 0.001)
        assertEquals(-64.0, Elm.valore(0x0E, intArrayOf(0))!!, 0.01)
        assertEquals(0.0, Elm.valore(0x06, intArrayOf(128))!!, 0.01)
        assertEquals(50.0, Elm.valore(0x23, intArrayOf(0x01, 0xF4))!!, 0.01)    // 500×10 kPa = 50 bar
        assertEquals(460.0, Elm.valore(0x3C, intArrayOf(0x13, 0x88))!!, 0.01)   // 5000/10 − 40
        assertEquals(1.0, Elm.valore(0x44, intArrayOf(0x80, 0x00))!!, 0.0001)
        assertEquals(0.45, Elm.valore(0x14, intArrayOf(90, 0x80))!!, 0.001)
        assertEquals(0.0, Elm.valore(0x49, intArrayOf(38))!!, 0.01)     // pedale a riposo
        assertEquals(100.0, Elm.valore(0x49, intArrayOf(205))!!, 0.01)  // pedale a fondo
        assertEquals(100.0, Elm.valore(0x49, intArrayOf(224))!!, 0.01)  // kickdown, non oltre 100
        assertEquals(0.0, Elm.valore(0x11, intArrayOf(29))!!, 0.01)     // farfalla in rilascio, non sotto 0
        assertEquals(100.0, Elm.valore(0x11, intArrayOf(225))!!, 0.01)
        assertEquals(67.5, Elm.valore(0x2F, intArrayOf(86))!!, 0.1)     // 33,7 l su 50 dopo il rifornimento
        assertEquals(100.0, Elm.valore(0x2F, intArrayOf(140))!!, 0.01)  // non oltre il pieno
        assertEquals(100.0, Elm.valore(0x04, intArrayOf(255))!!, 0.01)  // gli altri restano A·100/255
        assertNull(Elm.valore(0x0C, intArrayOf(0x1A)))   // byte mancante
        assertNull(Elm.valore(0x99, intArrayOf(1, 2)))   // PID sconosciuto
    }

    @Test fun pidSupportati() {
        // BE3FA813: bit alti → 01,03,04,05,06,07 ... (esempio classico Wikipedia)
        val s = Elm.supportati(0x00, intArrayOf(0xBE, 0x1F, 0xA8, 0x13))
        assertTrue(s.containsAll(listOf(0x01, 0x03, 0x04, 0x05, 0x06, 0x07, 0x0C, 0x0D, 0x0E, 0x0F, 0x10, 0x11, 0x13, 0x15, 0x1C, 0x1F, 0x20)))
        assertEquals(17, s.size)
        assertEquals(setOf(0x21), Elm.supportati(0x20, intArrayOf(0x80, 0, 0, 0)))
    }

    @Test fun multiFrameVin() {
        val r = "014\r0:490201575657\r1:5A5A5A41555A48\r2:50303030303031\r\r>"
        assertEquals("WVWZZZAUZHP000001", Elm.vin(r))
        assertNull(Elm.vin("NO DATA\r>"))
    }

    @Test fun codiciErrore() {
        assertEquals(listOf("P0133", "P0134"), Elm.dtc("43020133 0134\r>".replace(" ", ""), can = true))
        assertEquals(listOf("P0301", "C0145", "B1134", "U0100"),
            Elm.dtc("00A\r0:43040301414591\r1:34C10000000000\r>", can = true))
        assertEquals(emptyList<String>(), Elm.dtc("4300\r>", can = true))
        assertEquals(listOf("P0133"), Elm.dtc("4301330000\r>", can = false))
        assertNull(Elm.dtc("NO DATA\r>", can = true))
    }

    @Test fun consumo() {
        // MAF 10 g/s → 10*3600/(14.7*745) = 3.287 l/h
        assertEquals(3.287, Consumo.litriOra(maf = 10.0, map = null, iat = null, giri = null, cilindrataCc = 1395)!!, 0.01)
        // speed-density: MAP 100 kPa, 2000 giri, 25 °C, 1395 cc, VE 0.85
        val sd = Consumo.litriOra(maf = null, map = 100.0, iat = 25.0, giri = 2000.0, cilindrataCc = 1395)!!
        assertEquals(7.59, sd, 0.1)
        assertNull(Consumo.litriOra(null, null, null, null, 1395))
        assertEquals(6.0, Consumo.litri100(3.0, 50.0)!!, 0.001)
        assertNull(Consumo.litri100(3.0, 2.0))   // da fermo non ha senso
    }

    @Test fun consumoConLambda() {
        val base = Consumo.litriOra(null, 100.0, 25.0, 2000.0, 1395)!!
        // λ = 1 e λ assente danno lo stesso risultato della 2.3
        assertEquals(base, Consumo.litriOra(null, 100.0, 25.0, 2000.0, 1395, lambda = 1.0)!!, 1e-9)
        // miscela magra λ 1,25: un quinto di benzina in meno
        assertEquals(base / 1.25, Consumo.litriOra(null, 100.0, 25.0, 2000.0, 1395, lambda = 1.25)!!, 1e-9)
        // rilascio: la centralina dichiara λ 2,0 (1.99997 dal PID 44) → iniezione tagliata, zero litri
        assertEquals(0.0, Consumo.litriOra(null, 30.0, 25.0, 1800.0, 1395, lambda = 1.99997)!!, 0.0)
        // a motore spento la lambda 2 non conta (il calcolo da solo dà già quasi zero)
        assertEquals(Consumo.litriOra(null, 30.0, 25.0, 300.0, 1395)!!,
            Consumo.litriOra(null, 30.0, 25.0, 300.0, 1395, lambda = 2.0)!!, 1e-9)
        // valori assurdi della lambda: si ignora
        assertEquals(base, Consumo.litriOra(null, 100.0, 25.0, 2000.0, 1395, lambda = 0.1)!!, 1e-9)
    }

    @Test fun kmAlLitro() {
        assertEquals(12.5, Consumo.kmLitro(4.0, 50.0)!!, 1e-9)          // 50 km/h con 4 l/h
        assertNull(Consumo.kmLitro(1.0, 3.0))                            // da fermo
        assertNull(Consumo.kmLitro(null, 50.0))
        assertEquals(Consumo.KML_MAX, Consumo.kmLitro(0.0, 80.0)!!, 0.0) // rilascio
        assertEquals(Consumo.KML_MAX, Consumo.kmLitro(0.2, 80.0)!!, 0.0) // 400 km/l: si ferma al massimo
        assertEquals(12.5, Consumo.kmLitroMedio(14.9, 1.192)!!, 0.01)
        assertNull(Consumo.kmLitroMedio(0.3, 0.05))
        assertEquals(12.5, Consumo.daL100(8.0)!!, 1e-9)
        assertNull(Consumo.daL100(null)); assertNull(Consumo.daL100(0.0))
    }

    @Test fun contaECancellaUds() {
        assertEquals(2, Elm.contaUds("5901FF010002\r\r>"))
        assertNull(Elm.contaUds("7F1931\r>"))
        assertTrue(Elm.udsOk("54\r\r>", 0x14))
        assertTrue(!Elm.udsOk("7F1422\r>", 0x14))
    }

    @Test fun guastiUdsInUnaRiga() {
        // airbag: un guasto 9437440 (byte 90 01 00), stato 08 = memorizzato, non presente
        assertEquals(listOf("9437440" to 0x08), Elm.guastiUds("5902FF90010008\r\r>"))
        assertEquals(emptyList<Pair<String, Int>>(), Elm.guastiUds("5902FF\r>"))        // risponde, nessun guasto
        assertNull(Elm.guastiUds("NO DATA\r\r>"))                                       // centralina assente
        assertNull(Elm.guastiUds("7F1911\r>"))
    }

    @Test fun guastiUdsInPiuPezziSenzaRiempitivo() {
        // 11 byte utili: 59 02 FF + due guasti; l'ultimo pezzo ha 2 byte di riempitivo AA che non devono diventare un guasto
        val raw = "00B\r0:5902FF900100\r1:0956014300AAAA\r\r>"
        assertEquals(listOf("9437440" to 0x09), Elm.guastiUds(raw))   // il secondo (56 01 43 00) ha stato 0: scartato
        val due = "00F\r0:5902FF900100\r1:09C1601401D013\r2:00010900000000\r\r>"
        // 15 byte: 59 02 FF | 90 01 00 09 | C1 60 14 01 | D0 13 00 01 (il resto è riempitivo)
        assertEquals(listOf("9437440" to 0x09, "12673044" to 0x01, "13636352" to 0x01), Elm.guastiUds(due))
    }

    @Test fun guastiUdsComeVcds() {
        // dalla Golf il 17/12/2026: clima 05 05 04 presente; esempio VCDS 0x082A14 = 535060
        assertEquals(listOf("328964" to 0x09, "535060" to 0x08), Elm.guastiUds("00B\r0:5902FF050504\r1:09082A1408AAAA\r\r>"))
    }

    @Test fun rifiutiUds() {
        assertEquals(0x22, Elm.rifiuto("7F1422\r>", 0x14))
        assertNull(Elm.rifiuto("54\r>", 0x14))
        assertEquals("serve un accesso protetto (codice di sicurezza)", Elm.spiegaRifiuto(0x33))
    }
}
