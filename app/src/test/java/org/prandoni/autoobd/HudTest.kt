package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HudTest {
    @Test fun secondariPredefinitiSeNonImpostati() = assertEquals(Hud.PREDEFINITI, Hud.secondari(null))

    @Test fun consumiInKmLitro() {
        assertEquals("km_l", Hud.inKmLitro("consumo_l100"))
        assertEquals("km_l_medio", Hud.inKmLitro("consumo_medio"))
        assertEquals("giri", Hud.inKmLitro("giri"))
        assertTrue(Hud.PREDEFINITI.all { Sensori.di(it) != null })
    }

    @Test fun secondariSoloSensoriVeriAlMassimoDue() {
        assertEquals(listOf("giri", "carburante"), Hud.secondari("giri, inesistente,carburante,turbo"))
        assertEquals(emptyList<String>(), Hud.secondari(""))          // l'utente può non volerne nessuno
        assertEquals(listOf("giri"), Hud.secondari("giri,giri"))
    }

    @Test fun fasceDeiGiri() {
        assertEquals(0, Hud.fasciaGiri(3999.0)); assertEquals(1, Hud.fasciaGiri(4000.0)); assertEquals(2, Hud.fasciaGiri(5500.0))
    }

    @Test fun testoDelValore() {
        assertEquals("87", Hud.testo(87.4, 0)); assertEquals("14,6", Hud.testo(14.62, 1)); assertEquals("–", Hud.testo(null, 0))
    }
}
