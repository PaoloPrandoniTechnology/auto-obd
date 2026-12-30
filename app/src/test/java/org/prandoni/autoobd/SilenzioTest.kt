package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenzioTest {
    private var lat = 45.0
    /** Un punto al secondo da [da] a [a] (secondi escluso l'ultimo) a [v] km/h verso nord. */
    private fun tratto(da: Int, a: Int, v: Double) = (da until a).map { Punto(it * 1000L, lat, 8.7, v).also { lat += v / 3600 / 111.32 } }

    @Test fun centralinaMutaInMarciaNonEUnaSosta() {
        val e = Silenzio.leggi(0, 71_000, tratto(0, 71, 60.0), false)     // come il 19/12: 71 s di silenzio a 60 km/h
        assertTrue(e.soste.isEmpty()); assertEquals(1.17, e.km, 0.02)
    }

    @Test fun autoFermaOSenzaGpsESosta() {
        for (p in listOf(emptyList(), tratto(0, 24, 0.0), tratto(0, 24, 5.0)))     // anche a piedi: niente km né punti
            Silenzio.leggi(0, 24_000, p, false).let { assertEquals(listOf(0L to 24_000L), it.soste); assertEquals(0.0, it.km, 0.0); assertTrue(it.marcia.isEmpty()) }
    }

    @Test fun sostaPoiMarciaMuta() {
        val e = Silenzio.leggi(0, 540_000, tratto(0, 300, 0.0) + tratto(300, 540, 50.0), false)
        assertEquals(listOf(0L to 300_000L), e.soste); assertEquals(3.32, e.km, 0.03)
    }

    @Test fun semaforoInMarciaMutaNonEUnaSosta() {
        val e = Silenzio.leggi(0, 200_000, tratto(0, 60, 50.0) + tratto(60, 140, 0.0) + tratto(140, 200, 50.0), false)
        assertTrue(e.soste.isEmpty()); assertEquals(1.66, e.km, 0.03)
    }

    @Test fun viaggioChiusoInSilenzio() {
        assertEquals(0L, Silenzio.leggi(0, 90_000, tratto(0, 90, 4.0), true).arrivo)      // quadro spento e via a piedi: si arriva all'inizio
        val e = Silenzio.leggi(0, 300_000, tratto(0, 60, 50.0) + tratto(60, 300, 4.0), true)
        assertEquals(59_000L, e.arrivo); assertTrue(e.soste.isEmpty()); assertTrue(e.marcia.all { it.t <= 59_000 })
    }

    @Test fun partenzaSoloConCinquePuntiDiFilaE200Metri() {
        assertEquals(0L, Silenzio.partenza(tratto(0, 30, 50.0)))                                     // 50 km/h: dopo 15 s, 200 m
        assertEquals(null, Silenzio.partenza(tratto(0, 10, 50.0)))                                   // 140 m: non ancora
        val salti = (0 until 40).map { Punto(it * 1000L, 45.0, 8.7, if (it % 3 == 0) 0.0 else 40.0) }   // GPS che salta da fermo
        assertEquals(null, Silenzio.partenza(salti))
        assertEquals(20_000L, Silenzio.partenza(tratto(0, 20, 5.0) + tratto(20, 60, 60.0)))       // a piedi, poi in auto
    }
}
