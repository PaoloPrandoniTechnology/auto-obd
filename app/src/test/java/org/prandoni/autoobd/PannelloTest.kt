package org.prandoni.autoobd

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PannelloTest {
    private fun vale(l: String, spento: Boolean) = GuscioServizio.Pannello.vale(l, spento)

    @Test fun inTascaLoSchermoSpentoNonSiRiaccende() {
        assertFalse(vale("/dev/input/event3: 0003 0035 000001f4", true))     // dito o stoffa sullo schermo
        assertFalse(vale("/dev/input/event3: 0001 014a 00000001", true))
        assertTrue(vale("/dev/input/event0: 0001 0074 00000001", true))       // tasto laterale
        assertTrue(vale("/dev/input/event0: 0001 0073 00000001", true))       // volume
    }

    @Test fun conLoSchermoAccesoOgniToccoLoTieneAcceso() {
        assertTrue(vale("/dev/input/event3: 0003 0035 000001f4", false))
        assertTrue(vale("/dev/input/event0: 0001 0074 00000001", false))
        assertFalse(vale("/dev/input/event3: 0000 0000 00000000", false))
        assertFalse(vale("aggiungi dispositivo", false))
    }
}
