package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class Vista3DTest {
    @Test fun autonomia() {
        assertEquals(410, Vista3DConti.autonomia(50.0, 50.0, 6.0))     // 25 l a 6 l/100 km = 416 km
        assertNull(Vista3DConti.autonomia(null, 50.0, 6.0)); assertNull(Vista3DConti.autonomia(50.0, 50.0, null)); assertNull(Vista3DConti.autonomia(50.0, 50.0, 0.0))
    }

    @Test fun imbardataComunqueGirato() {
        // in piedi: la verticale è l'asse y del telefono; sdraiato: l'asse z
        assertEquals(0.4f, Vista3DConti.imbardata(floatArrayOf(0f, 0.4f, 0f), floatArrayOf(0f, 9.81f, 0f)), 1e-4f)
        assertEquals(0.4f, Vista3DConti.imbardata(floatArrayOf(0f, 0f, 0.4f), floatArrayOf(0f, 0f, 9.81f)), 1e-4f)
        assertEquals(0f, Vista3DConti.imbardata(floatArrayOf(0f, 0.4f, 0f), FloatArray(3)), 0f)   // gravità non ancora arrivata
    }

    @Test fun spintaInAvanti() {
        // schermo verso chi guida: accelerando la spinta va verso il retro del telefono (−z)
        assertEquals(2f, Vista3DConti.avanti(floatArrayOf(0f, 0f, -2f), floatArrayOf(0f, 9.81f, 0f))!!, 1e-4f)
        // inclinato di 30° all'indietro: stessa spinta orizzontale, stesso risultato
        val k = Math.toRadians(30.0); val c = cos(k).toFloat(); val s = sin(k).toFloat()
        assertEquals(2f, Vista3DConti.avanti(floatArrayOf(0f, 2 * s, -2 * c), floatArrayOf(0f, 9.81f * c, 9.81f * s))!!, 1e-3f)
        assertNull(Vista3DConti.avanti(floatArrayOf(0f, 0f, -2f), floatArrayOf(0f, 0f, 9.81f)))     // sdraiato: non si sa dov'è avanti
    }
}
