package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class RadioDatiTest {
    @Test fun `scadenze dalla più vicina, tagliando a km solo se i suoi km sono plausibili`() {
        val d = DatiAuto(kmTotali = 158_000.0, bollo = "2026-11-20", revisione = "2027-03-01", tagliandoData = "2026-06-01", tagliandoOgniMesi = 12,
            tagliandoKm = 150_000.0, tagliandoOgniKm = 15_000.0)
        val l = scadenze(d)
        assertEquals(listOf("Bollo", "Revisione", "Tagliando"), l.map { it.nome })
        assertEquals(LocalDate.parse("2027-06-01"), l.last().data)
        assertEquals(7_000.0, l.last().km!!, 0.1)
        assertNull("3.000 su 158.000 è un errore di battitura", scadenze(d.copy(tagliandoKm = 3_000.0)).last().km)
    }

    @Test fun `il tagliando solo a km va in fondo, senza date niente`() {
        assertEquals(listOf("Assicurazione", "Tagliando"), scadenze(DatiAuto(kmTotali = 1_000.0, assicurazione = "2027-01-10", tagliandoKm = 0.0, tagliandoOgniKm = 15_000.0)).map { it.nome })
        assertEquals(emptyList<Scadenza>(), scadenze(DatiAuto(kmTotali = 1_000.0, bollo = "domani")))
    }
}
