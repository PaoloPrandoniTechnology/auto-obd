package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AllarmiTest {
    private val caldo = Allarme("liquido", "Liquido troppo caldo", "temp_liquido", true, 105.0)
    private val carica = Allarme("carica", "Batteria non in carica", "tensione_ecu", false, 12.6, "giri", true, 500.0)

    @Test fun serveDurataDiTreSecondi() {
        val v = Valutatore()
        assertTrue(v.valuta(listOf(caldo), mapOf("temp_liquido" to 108.0), 0).isEmpty())
        assertTrue(v.valuta(listOf(caldo), mapOf("temp_liquido" to 108.0), 2_000).isEmpty())
        assertEquals(listOf(caldo), v.valuta(listOf(caldo), mapOf("temp_liquido" to 108.0), 3_000))
        assertTrue("liquido" in v.inCorso)
    }

    @Test fun isteresiEPausa() {
        val v = Valutatore()
        v.valuta(listOf(caldo), mapOf("temp_liquido" to 108.0), 0); v.valuta(listOf(caldo), mapOf("temp_liquido" to 108.0), 3_000)
        v.valuta(listOf(caldo), mapOf("temp_liquido" to 104.0), 4_000)            // sotto soglia ma dentro il margine (3 % di 90 = 2,7)
        assertTrue("liquido" in v.inCorso)
        v.valuta(listOf(caldo), mapOf("temp_liquido" to 100.0), 5_000)            // rientrato
        assertTrue(v.inCorso.isEmpty())
        v.valuta(listOf(caldo), mapOf("temp_liquido" to 108.0), 6_000)
        assertTrue(v.valuta(listOf(caldo), mapOf("temp_liquido" to 108.0), 9_000).isEmpty())   // pausa di 5 min: attivo ma muto
        assertTrue("liquido" in v.inCorso)
    }

    @Test fun condizioneESensoreAssente() {
        val v = Valutatore()
        v.valuta(listOf(carica), mapOf("tensione_ecu" to 12.0, "giri" to 300.0), 0)
        assertTrue(v.valuta(listOf(carica), mapOf("tensione_ecu" to 12.0, "giri" to 300.0), 4_000).isEmpty())  // motore spento
        v.valuta(listOf(carica), mapOf("tensione_ecu" to 12.0, "giri" to 800.0), 5_000)
        assertEquals(1, v.valuta(listOf(carica), mapOf("tensione_ecu" to 12.0, "giri" to 800.0), 8_000).size)
        assertTrue(Valutatore().valuta(listOf(caldo), emptyMap(), 0).isEmpty())
    }

    @Test fun batteriaNonInCaricaIgnoraLoStartAndStop() {
        val carica = Allarmi.partenza().first { it.id == "carica" }
        val v = Valutatore()
        // motore appena ripartito: la tensione è ancora quella bassa dell'avviamento
        for (t in 0..20) assertTrue(v.valuta(listOf(carica), mapOf("tensione_ecu" to 11.6, "motore_acceso_s" to t.toDouble()), t * 1000L).isEmpty())
        // a motore acceso da più di 30 s serve che resti bassa per 30 s
        for (t in 31..60) assertTrue(v.valuta(listOf(carica), mapOf("tensione_ecu" to 12.0, "motore_acceso_s" to t.toDouble()), t * 1000L).isEmpty())
        assertEquals(1, v.valuta(listOf(carica), mapOf("tensione_ecu" to 12.0, "motore_acceso_s" to 61.0), 61_000).size)
    }

    @Test fun pausaTraUnViaggioELaltro() {
        val riserva = Allarmi.partenza().first { it.id == "riserva" }.copy(attivo = true)
        val primo = Valutatore()
        primo.valuta(listOf(riserva), mapOf("carburante" to 6.0), 0)
        assertEquals(1, primo.valuta(listOf(riserva), mapOf("carburante" to 6.0), 3_000).size)
        val secondo = Valutatore(primo.suonate)      // viaggio dopo un'ora
        secondo.valuta(listOf(riserva), mapOf("carburante" to 6.0), 3_600_000)
        assertTrue(secondo.valuta(listOf(riserva), mapOf("carburante" to 6.0), 3_603_000).isEmpty())
    }

    @Test fun vecchieRegoleBatteriaSostituite() {
        val vecchie = listOf(carica.copy(attivo = false), Allarme("scarica", "Batteria scarica", "tensione_batteria", false, 11.8, "giri", false, 300.0))
        val l = Allarmi.aggiorna(vecchie)
        assertEquals("motore_acceso_s", l[0].condSensore); assertEquals(false, l[0].attivo); assertEquals(12.8, l[0].soglia, 0.0)
        assertEquals("motore_spento_s", l[1].condSensore)
    }

    @Test fun jsonEPartenza() {
        val l = Allarmi.partenza()
        assertEquals(l, Allarmi.daJson(Allarmi.aJson(l)))
        l.forEach { assertTrue(it.sensore, Sensori.di(it.sensore) != null) }
    }
}
