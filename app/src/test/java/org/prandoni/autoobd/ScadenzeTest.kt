package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.prandoni.autoobd.ui.prossimaScadenza
import java.time.LocalDate

class ScadenzeTest {
    private val oggi = LocalDate.of(2026, 12, 17)

    @Test fun laPiuVicinaTraLeScadenze() {
        val d = DatiAuto(revisione = "2027-01-10", bollo = "2027-06-30", assicurazione = "2026-12-18")
        assertEquals("assicurazione domani", prossimaScadenza(d, oggi))
        assertEquals("revisione tra 24 giorni", prossimaScadenza(d.copy(assicurazione = null), oggi))
    }

    @Test fun tagliandoDaDataPiuMesiEScadute() {
        // tagliando il 2026-06-10 ogni 6 mesi = 2026-12-10, scaduto da 7 giorni
        assertEquals("tagliando scaduto da 7 giorni", prossimaScadenza(DatiAuto(tagliandoData = "2026-06-10", tagliandoOgniMesi = 6), oggi))
        assertEquals("bollo oggi", prossimaScadenza(DatiAuto(bollo = "2026-12-17"), oggi))
    }

    @Test fun senzaDateValideNiente() {
        assertNull(prossimaScadenza(DatiAuto(), oggi))
        assertNull(prossimaScadenza(DatiAuto(revisione = "31/12/2026", tagliandoData = "2026-01-01"), oggi))
    }
}
