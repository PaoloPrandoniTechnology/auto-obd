package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RifornimentoTest {
    @Test fun numeri() {
        assertEquals(1.839, Rifornimento.numero("1,839")!!, 1e-9)
        assertEquals(1.839, Rifornimento.numero("1.839")!!, 1e-9)
        assertEquals(50.0, Rifornimento.numero("50,00")!!, 1e-9)
        assertEquals(1234.5, Rifornimento.numero("1.234,5")!!, 1e-9)
        assertNull(Rifornimento.numero(""))
        assertNull(Rifornimento.numero("abc"))
    }

    @Test fun kmInteri() {
        assertEquals(87500.0, Rifornimento.km("87.500")!!, 0.0)       // il punto delle migliaia, come li mostra l'app
        assertEquals(87500.0, Rifornimento.km("87 500")!!, 0.0)
        assertEquals(158241.0, Rifornimento.km("158.241,3")!!, 0.0)
        assertEquals(87.0, Rifornimento.km("87,5")!!, 0.0)
        assertEquals(30000.0, Rifornimento.km(" 30000 ")!!, 0.0)
        assertNull(Rifornimento.km(""))
        assertNull(Rifornimento.km("abc"))
        assertNull(Rifornimento.km("-5"))
    }

    @Test fun numeriStrani() {
        assertNull(Rifornimento.strano(27.19, 50.0, 1.839, 50.0))
        assertTrue(Rifornimento.strano(0.0, 50.0, 1.839, 50.0)!!.startsWith("Litri a zero"))
        assertTrue(Rifornimento.strano(0.03, 50.0, 1839.0, 50.0)!!.contains("Manca la virgola"))   // "1839" scritto senza virgola
        assertTrue(Rifornimento.strano(60.0, 110.0, 1.839, 50.0)!!.contains("più del serbatoio"))
        assertNull(Rifornimento.strano(52.0, 95.0, 1.83, 50.0))                                   // il collo del serbatoio tiene qualche litro
    }

    @Test fun terzoCalcolato() {
        assertEquals(27.19, Rifornimento.completa(null, 50.0, 1.839)!!.first, 1e-9)
        assertEquals(50.0, Rifornimento.completa(27.19, null, 1.839)!!.second, 0.01)
        assertEquals(1.839, Rifornimento.completa(27.19, 50.0, null)!!.third, 0.001)
        assertNull(Rifornimento.completa(27.19, null, null))
    }

    @Test fun coerenza() {
        assertTrue(Rifornimento.coerente(27.19, 50.0, 1.839))
        assertFalse(Rifornimento.coerente(30.0, 50.0, 1.839))
    }

    @Test fun riga() {
        val r = Rifornimento(7, 27.19, 50.0, 1.839, true, "mano", annullato = true).riga("WVW")!!
        assertTrue(r, r.startsWith("rifornimento,auto=WVW "))
        assertTrue(r, r.contains("pieno=1.0") && r.contains("annullato=1.0") && r.contains("fonte=\"mano\""))
        assertFalse(r, r.contains("lat="))
        assertTrue(r, r.endsWith(" 7"))
    }

    @Test fun rispostaFoto() {
        val l = Rifornimento.leggiRisposta("""{"litri":null,"euro":50,"prezzo":null,"dubbi":"riflesso"}""")
        assertNull(l.litri); assertEquals(50.0, l.euro!!, 1e-9); assertEquals("riflesso", l.dubbi)
    }

    @Test fun jsonAndataERitorno() {
        val r = Rifornimento(7, 27.19, 50.0, 1.839, false, "foto", 12.0, 85000.0, 45.7, 8.8)
        assertEquals(r, Rifornimento.daJson(r.aJson()))
    }

    private fun v(fine: Long, km: Double, litri: Double) =
        ViaggioSalvato("v$fine", fine - 1, fine, km, 0.0, 0.0, 0.0, 0, litri, null, 0.0, null, 0.0, null, null, null, null)

    @Test fun pienoPieno() {
        val p1 = Rifornimento(100, 40.0, 70.0, 1.75, true, "mano")
        val mezzo = Rifornimento(200, 10.0, 18.0, 1.8, false, "mano")
        val annullato = Rifornimento(250, 99.0, 1.0, 1.0, false, "mano", annullato = true)
        val p2 = Rifornimento(300, 20.0, 36.0, 1.8, true, "mano")
        val viaggi = listOf(v(50, 999.0, 1.0), v(150, 200.0, 13.0), v(250, 250.0, 14.0), v(350, 999.0, 1.0))
        val pp = Rifornimento.pienoPieno(p2, listOf(p1, mezzo, annullato, p2), viaggi)!!
        assertEquals(450.0, pp.km, 1e-9)          // solo i viaggi finiti tra i due pieni
        assertEquals(30.0, pp.litri, 1e-9)        // 10 in mezzo + 20 di questo; il primo pieno e l'annullato no
        assertEquals(15.0, pp.kmL, 1e-9)
        assertEquals(30.0 / 27.0, pp.fattore!!, 1e-9)
        assertNull(Rifornimento.pienoPieno(p1, listOf(p1), viaggi))           // nessun pieno prima
        assertNull(Rifornimento.pienoPieno(mezzo, listOf(p1, mezzo), viaggi)) // non è un pieno
        val r = p2.copy(pp = pp).riga("V")!!
        assertTrue(r, r.contains("km_l_pieno=15.0") && r.contains("km_pieno=450.0"))
        assertEquals(p2.copy(pp = pp), Rifornimento.daJson(p2.copy(pp = pp).aJson()))
    }

    @Test fun annullareUnPienoRimetteIViaggi() {
        fun g(fine: Long, km: Double, litri: Double) = v(fine, km, litri).copy(tipo = "gps")
        val p1 = Rifornimento(100, 40.0, 70.0, 1.75, true, "mano")
        val p2 = Rifornimento(300, 20.0, 36.0, 1.8, true, "mano")
        val p3 = Rifornimento(500, 30.0, 54.0, 1.8, true, "mano")
        val viaggi = listOf(v(200, 300.0, 18.0), g(250, 100.0, 7.0), v(400, 400.0, 24.0))
        val tutti = listOf(p1, p2, p3).map { it.copy(pp = Rifornimento.pienoPieno(it, listOf(p1, p2, p3), viaggi)) }
        // p2 nuovo: il viaggio senza dongle prende i litri al km veri del tratto p1-p2 (20 l / 400 km)
        val (r, vv) = Rifornimento.ricalcola(300, tutti.map { if (it.ms == 300L) it.copy(pp = null) else it }, viaggi, { emptyList() }, 0.07)
        assertEquals(listOf(300L), r.map { it.ms })
        assertEquals(5.0, vv.single().litri, 1e-9)
        // p2 annullato (non c'è mai stato): p3 copre da p1, 800 km con i suoi 30 l, e il viaggio senza dongle passa a quei litri al km
        val corretti = viaggi.map { if (it.tipo == "gps") it.copy(litri = 5.0) else it }
        val (r2, vv2) = Rifornimento.ricalcola(300, tutti.filter { it.ms != 300L }, corretti, { emptyList() }, 0.07)
        assertEquals(listOf(500L), r2.map { it.ms })
        assertEquals(800.0, r2.single().pp!!.km, 1e-9); assertEquals(30.0, r2.single().pp!!.litri, 1e-9)
        assertEquals(100 * 30.0 / 800, vv2.single().litri, 1e-9)
        // nessun pieno dopo (p2 annullato, p3 non è un pieno): torna la stima
        val (_, vv3) = Rifornimento.ricalcola(300, listOf(p1, p3.copy(pieno = false)), corretti, { emptyList() }, 0.07)
        assertEquals(7.0, vv3.single().litri, 1e-9)
    }

    @Test fun postoEKmDiUnRifornimentoScrittoDopo() {
        val viaggi = listOf(v(1_000_000, 10.0, 1.0), v(5_000_000, 20.0, 2.0))
        val punti = { x: ViaggioSalvato -> listOf(Punto(x.fine - 1000, 45.0, 9.0, 0.0), Punto(x.fine, 45.1, 9.1, 0.0)) }
        assertEquals(45.1, Rifornimento.posizioneAlle(viaggi, punti, 1_200_000)!!.lat, 0.0)      // 200 s dopo la fine del primo
        assertNull(Rifornimento.posizioneAlle(viaggi, punti, 3_000_000))                        // a più di mezz'ora da tutti
        assertEquals(1000.0 - 20.0, Rifornimento.kmAlle(1000.0, viaggi, 2_000_000)!!, 1e-9)
    }

    @Test fun pienoDentroIlViaggio() {
        // casa → distributore (pieno alle 1000, a motore spento) → ufficio: un viaggio solo, 10 km prima e 30 dopo
        fun p(t: Long, km: Double) = Punto(t, 45.0, 9.0 + km / (111.32 * Math.cos(Math.toRadians(45.0))), 50.0)
        val viaggio = ViaggioSalvato("v", 0, 2000, 40.0, 0.0, 0.0, 0.0, 1, 4.0, null, 0.0, null, 0.0, null, null, null, null)
        val punti = listOf(p(0, 0.0), p(500, 10.0), p(1500, 10.0), p(2000, 40.0))
        val primo = Rifornimento(-100, 30.0, 50.0, 1.7, true, "mano")
        val pieno = Rifornimento(1000, 10.0, 17.0, 1.7, true, "mano")
        val dopo = Rifornimento(5000, 20.0, 34.0, 1.7, true, "mano")
        val tutti = listOf(primo, pieno, dopo)
        val a = Rifornimento.pienoPieno(pieno, tutti, listOf(viaggio)) { punti }!!
        assertEquals(10.0, a.km, 0.01); assertEquals(1.0, a.litriStimati, 0.01)
        val b = Rifornimento.pienoPieno(dopo, tutti, listOf(viaggio)) { punti }!!
        assertEquals(30.0, b.km, 0.01)
        // senza punti si conta come prima: tutto il viaggio dopo il pieno
        assertNull(Rifornimento.pienoPieno(pieno, tutti, listOf(viaggio)))
        assertEquals(40.0, Rifornimento.pienoPieno(dopo, tutti, listOf(viaggio))!!.km, 0.0)
    }
}
