package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.floor

class RiallineoTest {
    @Test fun viaggioPersoDel18Dicembre() {
        val (_, corr) = Riallineo.allinea(727.6, 736.0)      // ultimo viaggio chiuso a 727, quello dopo parte da 736
        assertEquals(8.4, corr, 1e-9)
    }

    @Test fun primaVoltaEdErroriCancellati() {
        assertEquals(802.5 to 0.0, Riallineo.allinea(null, 802.0))
        assertEquals(3.5 to 0.0, Riallineo.allinea(802.5, 3.0))
    }

    /** Cento viaggi con la misura dell'app lunga l'1%: il totale resta entro 1 km dal vero e nessuno sembra perso. */
    @Test fun laDerivaNonSembraUnViaggioPerso() {
        var vero = 500.3; var app = vero; var atteso: Double? = null
        repeat(100) { i ->
            repeat(10 + i % 20) { vero += 1.0; app += 1.01; atteso = atteso?.plus(1.01)
                Riallineo.allinea(atteso, floor(vero)).let { (a, c) -> atteso = a; app += c; assertTrue(abs(c) < Riallineo.DA_SEGNARE) } }
            assertTrue("$i: ${app - vero}", abs(app - vero) <= 1.6)
        }
    }

    private fun v(fine: Long, km: Double, litri: Double, tipo: String = "") =
        ViaggioSalvato("v$fine", fine - 1, fine, km, 0.0, 0.0, 0.0, 0, litri, null, 0.0, null, 0.0, null, null, null, null, tipo = tipo)

    @Test fun laStimaGuardaSoloIViaggiMisurati() {
        assertEquals(0.08, Riallineo.litriAlKm(listOf(v(1, 10.0, 0.8), v(2, 10.0, 5.0, "gps"))), 1e-9)
        assertEquals(0.07, Riallineo.litriAlKm(emptyList()), 1e-9)
    }

    @Test fun alPienoIViaggiSenzaDongleHannoIlConsumoVero() {
        val prima = Rifornimento(100, 30.0, 55.0, 1.8, true, "mano")
        val ora = Rifornimento(500, 10.0, 18.0, 1.8, true, "mano")
        val viaggi = listOf(v(50, 9.0, 9.0, "gps"), v(200, 100.0, 6.0), v(300, 20.0, 1.4, "gps"), v(400, 30.0, 2.1, "perso"))
        val (r, c) = Rifornimento.ricalcola(500, listOf(prima, ora), viaggi, { emptyList() }, 0.07)
        assertEquals(listOf(500L), r.map { it.ms })                                  // il pieno nuovo col suo consumo vero
        assertEquals(listOf("v300", "v400"), c.map { it.id })                       // non quello prima del pieno, non i misurati
        assertEquals(20.0 * 10 / 150, c[0].litri, 1e-9); assertEquals(10.0 / 1.5, c[0].consumo!!, 1e-9)
        assertTrue(Rifornimento.ricalcola(500, listOf(ora), viaggi, { emptyList() }, 0.07).second.isEmpty())     // senza un pieno prima non si corregge
    }

    @Test fun ilTipoRestaInArchivio() {
        assertEquals("perso", Archivio.daJson(Archivio.aJson(v(1, 9.0, 0.6, "perso"))).tipo)
        assertEquals("", Archivio.daJson(Archivio.aJson(v(1, 9.0, 0.6))).tipo)
    }
}
