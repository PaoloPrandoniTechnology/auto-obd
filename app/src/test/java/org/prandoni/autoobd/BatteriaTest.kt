package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteriaTest {
    @Test fun correggeEScarta() {
        assertEquals(12.7, Batteria.daDongle("11.8V\r")!!, 1e-9)
        assertEquals(14.4, Batteria.daDongle("13.5V")!!, 1e-9)
        for (x in listOf("3.3V", "1140080V", "UNABLE TO CONNECT", "", null)) assertNull(x, Batteria.daDongle(x))
    }

    @Test fun riposoSoloAMotoreSpentoDaUnPo() {
        assertTrue(Batteria.aRiposo(12.7, 120_000))
        assertFalse(Batteria.aRiposo(12.7, 30_000))
        assertFalse(Batteria.aRiposo(14.6, 600_000))       // dongle muto ma motore acceso
    }
}
