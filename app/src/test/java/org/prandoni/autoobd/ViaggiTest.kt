package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Test
import org.prandoni.autoobd.ui.indiceGiorno
import org.prandoni.autoobd.ui.inizioSettimana
import org.prandoni.autoobd.ui.kmPerGiorno
import org.prandoni.autoobd.ui.titoloGiorno
import java.util.Calendar
import java.util.Locale

class ViaggiTest {
    private fun ms(g: Int, h: Int) = Calendar.getInstance(Locale.ITALY).apply { clear(); set(2026, Calendar.DECEMBER, g, h, 0) }.timeInMillis
    private fun v(inizio: Long, km: Double) = ViaggioSalvato("x$inizio", inizio, inizio + 60_000, km, 60.0, 60.0, 0.0, 0, 0.1,
        null, 50.0, null, 2000.0, null, null, null, null)

    @Test fun kmDivisiPerGiornoDellaSettimana() {
        val lun = inizioSettimana(ms(17, 12))                 // giovedì 17/12/2026 → lunedì 14
        assertEquals(ms(14, 0), lun)
        val l = listOf(v(ms(14, 8), 5.0), v(ms(14, 23), 1.5), v(ms(17, 0), 13.1), v(ms(21, 9), 99.0), v(ms(13, 9), 7.0))
        assertEquals(listOf(6.5, 0.0, 0.0, 13.1, 0.0, 0.0, 0.0), kmPerGiorno(l, lun, 7))
    }

    @Test fun oggiIeriEGiorno() {
        val ora = ms(17, 15)
        assertEquals("Oggi", titoloGiorno(ms(17, 8), ora))
        assertEquals("Ieri", titoloGiorno(ms(16, 23), ora))
        assertEquals("Martedì 15 dicembre", titoloGiorno(ms(15, 10), ora))
    }

    @Test fun oggiColCambioDellOra() {
        val prima = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Rome"))
        try {
            fun t(g: Int, h: Int, m: Int = 0) = Calendar.getInstance(Locale.ITALY).apply { clear(); set(2027, Calendar.OCTOBER, g, h, m) }.timeInMillis
            val lun = inizioSettimana(t(27, 12))                      // domenica 31/10/2027 si torna all'ora solare: 25 ore
            assertEquals(t(25, 0), lun)
            assertEquals(0, indiceGiorno(lun, t(25, 8)))
            assertEquals(5, indiceGiorno(lun, t(30, 23, 30)))
            assertEquals(6, indiceGiorno(lun, t(31, 23, 30)))          // con le 24 ore fisse sarebbe "lunedì"
        } finally { java.util.TimeZone.setDefault(prima) }
    }
}
