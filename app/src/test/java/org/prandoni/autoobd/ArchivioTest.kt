package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ArchivioTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun viaggio(id: String, inizio: Long, km: Double = 10.0, litri: Double = 0.8) = ViaggioSalvato(
        id, inizio, inizio + 1_200_000, km, 1200.0, 1000.0, 200.0, 1, litri, litri / km * 100, 110.0, 36.0, 4200.0,
        92.0, 14.2, null, null, listOf("Liquido troppo caldo, 106 °C"), listOf(Punto(inizio + 600_000, 41.9, 12.5, 0.0)))

    @Test fun salvaELeggeUgualeConPercorso() {
        val d = tmp.root
        val v = viaggio("20261216-101500", 1_000_000L)
        val punti = listOf(Punto(1_000_000, 41.91, 12.51, 0.0), Punto(1_005_000, 41.912, 12.513, 47.3))
        Archivio.salva(d, v, punti)
        assertEquals(listOf(v), Archivio.elenco(d))
        assertEquals(punti, Archivio.punti(d, v.id))
        assertTrue(File(d, "viaggi").listFiles()!!.none { it.name.endsWith(".tmp") })
    }

    @Test fun caselliSalvatiNelViaggio() {
        val d = tmp.root
        val v = viaggio("b", 2_000_000L)
        Archivio.salva(d, v, emptyList())
        val c = v.copy(caselli = listOf(Attraversato(2_100_000, Varco("Nocera", "NOCERA", 40.7, 14.6))), caselliDi = 412)
        Archivio.riscrivi(d, c)
        assertEquals(listOf(c), Archivio.elenco(d))
        assertNull(Archivio.daJson(Archivio.aJson(v)).caselli)      // viaggi di prima: si cercano alla prima apertura
        Archivio.riscrivi(d, viaggio("mai-salvato", 1L)); assertEquals(1, Archivio.elenco(d).size)
    }

    @Test fun campiMancantiRestanoNull() {
        val v = viaggio("a", 1L).copy(consumo = null, tempMax = null, carbInizio = null, velMedia = null)
        val letto = Archivio.daJson(Archivio.aJson(v))
        assertNull(letto.consumo); assertNull(letto.tempMax); assertNull(letto.carbInizio)
        assertEquals(v, letto)
    }

    @Test fun elencoDalPiuRecenteESaltaIFileRotti() {
        val d = tmp.root
        Archivio.salva(d, viaggio("20261210-080000", 100L), emptyList())
        Archivio.salva(d, viaggio("20261216-080000", 300L), emptyList())
        File(Archivio.cartella(d), "20261212-080000.json").writeText("{rotto")
        assertEquals(listOf("20261216-080000", "20261210-080000"), Archivio.elenco(d).map { it.id })
    }

    @Test fun tieneSoloGliUltimiMax() {
        val d = tmp.root
        for (i in 0 until Archivio.MAX + 3) Archivio.salva(d, viaggio("2026%07d".format(i), i.toLong()), listOf(Punto(i.toLong(), 1.0, 2.0, 3.0)))
        val l = Archivio.elenco(d)
        assertEquals(Archivio.MAX, l.size)
        assertEquals("20260000003", l.last().id)                    // i 3 più vecchi tolti, anche il percorso
        assertTrue(Archivio.punti(d, "20260000000").isEmpty())
    }

    @Test fun eliminaTogliePercorsoERiepilogo() {
        val d = tmp.root
        Archivio.salva(d, viaggio("x", 1L), listOf(Punto(1, 1.0, 1.0, 1.0)))
        Archivio.elimina(d, "x")
        assertTrue(Archivio.elenco(d).isEmpty()); assertTrue(Archivio.punti(d, "x").isEmpty())
    }

    @Test fun totaliDalGiornoIndicato() {
        val l = listOf(viaggio("a", 100L, 10.0, 0.8), viaggio("b", 200L, 30.0, 2.0), viaggio("c", 50L, 99.0, 9.0))
        val t = Archivio.totali(l, 100L)
        assertEquals(2, t.viaggi); assertEquals(40.0, t.km, 1e-9); assertEquals(2000.0, t.guidaS, 1e-9)
        assertEquals(7.0, t.consumo!!, 1e-9)
        assertNull(Archivio.totali(emptyList(), 0).consumo)
    }

    @Test fun righeDelPercorsoRovinateSiSaltano() {
        val d = tmp.root
        File(Archivio.cartella(d), "p.punti").writeText("1,41.9,12.5,10.0\nrotta\n2,x,12.5,1\n3,42.0,12.6,20.0")
        assertEquals(listOf(1L, 3L), Archivio.punti(d, "p").map { it.t })
    }

    @Test fun carburanteDeiViaggiVecchiDaLitriAPercentuale() {
        // prima della 2.6.4 la Golf dava i litri: 31 l di 50 = 62 %; dopo, il valore è già in percentuale
        val vecchio = viaggio("v", Archivio.CARB_IN_LITRI_FINO - 3_600_000).copy(carbInizio = 31.0, carbFine = 30.5)
        val nuovo = viaggio("n", Archivio.CARB_IN_LITRI_FINO + 3_600_000).copy(carbInizio = 61.0, carbFine = 60.0)
        Archivio.daJson(Archivio.aJson(vecchio)).let { assertEquals(62.0, it.carbInizio); assertEquals(61.0, it.carbFine) }
        assertEquals(nuovo, Archivio.daJson(Archivio.aJson(nuovo)))
    }
}
