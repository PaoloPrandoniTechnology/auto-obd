package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Test

class FrasiTest {
    private fun a(id: String) = Allarmi.partenza().first { it.id == id }

    @Test fun frasiNaturali() {
        assertEquals("Attenzione, il motore si sta scaldando troppo: il liquido è a 108 gradi. Se puoi, accosta e lascialo raffreddare.",
            Frasi.di(a("liquido"), 108.0))
        assertEquals("La batteria è un po' scarica, siamo a 11,6 volt. Meglio fare un giro lungo per ricaricarla.", Frasi.di(a("scarica"), 11.6))
        assertEquals("Vacci piano con i giri, il motore è ancora freddo.", Frasi.di(a("freddo"), 4500.0))
        assertEquals("La batteria non si sta caricando. Fai controllare l'alternatore appena puoi.", Frasi.di(a("carica"), null))
    }

    @Test fun allarmeAggiuntoAMano() {
        val x = Allarme("mio", "Velocità alta", "velocita", true, 130.0)
        assertEquals("Attenzione: velocità alta, siamo a 135 chilometri all'ora.", Frasi.di(x, 135.0))
    }
}
