package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DatiAutoTest {
    private val d = DatiAuto(kmTotali = 85000.0, kmData = 1797400000000, bollo = "2027-03-31", tagliandoOgniKm = 15000.0)

    @Test fun rigaSoloCampiPresenti() {
        val r = d.riga("WVW", 5)!!
        assertTrue(r, r.startsWith("auto_dati,auto=WVW "))
        assertTrue(r, r.contains("km_totali=85000.0"))
        assertTrue(r, r.contains("scadenza_bollo=\"2027-03-31\""))
        assertTrue(r, r.contains("serbatoio=50.0") && r.contains("riserva=7.0"))
        assertTrue(r, r.contains("tagliando_ogni_km=15000.0"))
        assertFalse(r, r.contains("revisione"))
        assertTrue(r, r.endsWith(" 5"))
    }

    @Test fun contachilometriSegueIViaggi() {
        assertEquals(85013.1, d.conViaggio(13.1).kmTotali!!, 1e-9)
        assertNull(DatiAuto().conViaggio(13.1).kmTotali)   // non impostato: resta vuoto
    }

    @Test fun jsonAndataERitorno() {
        assertEquals(d, DatiAuto.daJson(d.aJson()))
        assertEquals(DatiAuto(), DatiAuto.daJson(""))      // prefs vuote = valori di partenza
    }

    @Test fun sogliaRiservaInPercento() {
        assertEquals(14.0, DatiAuto().sogliaRiserva(), 1e-9)   // 7 l su 50
    }

    @Test fun tagliandoPlausibile() {
        val a = DatiAuto(kmTotali = 158152.0)
        assertFalse(a.copy(tagliandoKm = 3000.0).tagliandoPlausibile())
        assertFalse(a.copy(tagliandoKm = 160000.0).tagliandoPlausibile())
        assertTrue(a.copy(tagliandoKm = 155000.0).tagliandoPlausibile() && a.tagliandoPlausibile())
    }

    @Test fun dataValida() {
        assertTrue(DatiAuto.dataValida("2027-03-31"))
        assertFalse(DatiAuto.dataValida("31/03/2027"))
        assertFalse(DatiAuto.dataValida("2027-02-30"))
    }
}
