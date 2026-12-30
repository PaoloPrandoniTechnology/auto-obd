package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class PlanciaTest {
    private fun st(x: Int, y: Int, w: Int, h: Int) = Strumento("giri", Tipo.NUMERICO, x, y, w, h)

    @Test fun sovrapposizioniEBordi() {
        val a = st(0, 0, 6, 6)
        assertFalse(Griglia.valido(st(3, 3, 4, 4), listOf(a)))   // tocca a
        assertTrue(Griglia.valido(st(6, 0, 6, 6), listOf(a)))    // affiancato
        assertFalse(Griglia.valido(st(8, 0, 6, 2), emptyList())) // esce a destra
        assertFalse(Griglia.valido(st(0, 0, 1, 3), emptyList())) // sotto il minimo
        assertFalse(Griglia.valido(st(-1, 0, 2, 2), emptyList()))
    }

    @Test fun primoPostoLibero() {
        val l = listOf(st(0, 0, 6, 6), st(6, 0, 6, 3))
        assertEquals(6 to 3, Griglia.libero(l, 4, 3))
        assertEquals(0 to 6, Griglia.libero(l, 12, 2))
        assertEquals(0 to 0, Griglia.libero(emptyList(), 6, 6))
    }

    @Test fun partenzaValidaESenzaSovrapposizioni() {
        Plance.partenza().forEach { p -> p.strumenti.forEach { s ->
            assertTrue("${p.nome} ${s.sensore}", Griglia.valido(s, p.strumenti))
            assertTrue(s.sensore, Sensori.di(s.sensore) != null)
        } }
    }

    @Test fun salvataggioERilettura() {
        val p = listOf(Pagina("Prova", listOf(st(1, 2, 3, 4).copy(min = 0.5, rossoDa = 9.0, dec = 2, stile = "aereo"), st(0, 6, 2, 2)), stile = "lusso"),
            Pagina("Senza stile", listOf(st(0, 0, 2, 2))))
        assertEquals(p, Plance.daJson(Plance.aJson(p)))
    }

    @Test fun pagineVecchieInKmLitro() {
        // file salvato dalla 2.3 (versione 1): consumo in l/100 con scala propria → km/l con la scala del sensore
        val vecchio = """{"versione":1,"pagine":[{"id":"p","nome":"Guida","strumenti":[
            {"id":"a","sensore":"consumo_l100","tipo":"NUMERICO","x":0,"y":0,"w":4,"h":3,"max":20,"dec":1},
            {"id":"b","sensore":"consumo_medio","tipo":"LANCETTA","x":4,"y":0,"w":6,"h":6,"rossoDa":12},
            {"id":"c","sensore":"giri","tipo":"LANCETTA","x":0,"y":6,"w":6,"h":6,"rossoDa":5500}]}]}"""
        val s = Plance.daJson(vecchio).single().strumenti
        assertEquals(listOf("km_l", "km_l_medio", "giri"), s.map { it.sensore })
        assertEquals(null, s[0].max); assertEquals(1, s[0].dec); assertEquals(null, s[1].rossoDa)
        assertEquals(5500.0, s[2].rossoDa)
        // salvate dalla 2.4 restano come sono, anche se qualcuno sceglie di nuovo i l/100
        val nuovo = listOf(Pagina("P", listOf(Strumento("consumo_l100", Tipo.NUMERICO, 0, 0, 4, 3, max = 20.0))))
        assertEquals(nuovo, Plance.daJson(Plance.aJson(nuovo)))
    }

    @Test fun fileRottoRipartenza() {
        val d = Files.createTempDirectory("plancia").toFile()
        java.io.File(d, "plancia.json").writeText("{rotto")
        assertEquals(Plance.partenza().map { it.nome }, Plance.leggi(d).map { it.nome })
        assertTrue(java.io.File(d, "plancia.rotto.json").exists())
    }

    @Test fun stiliConIdUniciEPredefinito() {
        val id = org.prandoni.autoobd.ui.Stili.tutti.map { it.id }
        assertEquals(id.size, id.toSet().size)
        assertTrue(id.size >= 15)
        assertEquals("golf7", org.prandoni.autoobd.ui.Stili.di(null).id)
        assertEquals("golf7", org.prandoni.autoobd.ui.Stili.di("sparito").id)   // stile tolto in una versione futura
    }
}
