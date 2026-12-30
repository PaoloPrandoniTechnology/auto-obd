package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LineaTest {
    @Test fun rigaConDecimali() {
        assertEquals("obd,auto=WVW,viaggio=20261216-0800 giri=1726.0,velocita=50.5 1797400000000",
            Linea.riga("obd", mapOf("auto" to "WVW", "viaggio" to "20261216-0800"),
                mapOf("giri" to 1726.0, "velocita" to 50.5, "maf" to null), 1797400000000))
    }

    @Test fun interiDiventanoDecimali() {
        // mai il suffisso "i": un campo deve avere sempre lo stesso tipo in Influx
        assertEquals("app batteria=80.0 1", Linea.riga("app", emptyMap(), mapOf("batteria" to 80), 1))
    }

    @Test fun nienteCampiNienteRiga() {
        assertNull(Linea.riga("obd", emptyMap(), mapOf("giri" to null, "x" to Double.NaN), 1))
    }

    @Test fun escapeTagETesti() {
        assertEquals("log,auto=a\\ b\\,c\\=d msg=\"dice \\\"ciao\\\" \\\\ fine\" 5",
            Linea.riga("log", mapOf("auto" to "a b,c=d"), mapOf("msg" to "dice \"ciao\" \\ fine"), 5))
        assertEquals("log msg=\"due righe\" 5", Linea.riga("log", mapOf("vuoto" to ""), mapOf("msg" to "due\nrighe"), 5))
    }
}
