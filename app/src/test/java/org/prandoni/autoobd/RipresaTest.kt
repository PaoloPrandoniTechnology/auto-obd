package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class RipresaTest {
    private val r = Ripresa("20261221-080100", 1_000L, 61_000L, 12.5, 0.9, 98.0, 3100.0, 92.0, null, 1, 180_000L, 30.0, 28.5,
        true, true, listOf("Liquido caldo, 108 °C"), listOf(Punto(5_000L, 45.1, 7.6, 240.0)),
        listOf(Punto(1_000L, 45.0, 7.5, 0.0), Punto(6_000L, 45.0001, 7.5002, 31.5)), 45.2, null)

    @Test fun siRileggeComeEra() = assertEquals(r, Ripresa.daJson(r.aJson()))

    @Test fun siRiprendeSoloEntroLaSostaMassima() {
        assertTrue(r.recente(30, 61_000L + 29 * 60_000L))
        assertFalse(r.recente(30, 61_000L + 31 * 60_000L))
    }

    @Test fun fileRottoNonBloccaIViaggi() {
        val dir = Files.createTempDirectory("ripresa").toFile()
        Ripresa.salva(dir, r); assertEquals(r, Ripresa.leggi(dir))
        dir.resolve("viaggio_in_corso.json").writeText("{\"id\":")
        assertNull(Ripresa.leggi(dir)); assertFalse(dir.resolve("viaggio_in_corso.json").exists())
        dir.deleteRecursively()
    }

    @Test fun codaRecuperaLeRigheIntereDiUnCrash() {
        val dir = Files.createTempDirectory("coda").toFile()
        val f = dir.resolve("1734.tmp"); f.writeText("gps a=1 1\ngps a=2 2\ngps a=")
        f.setLastModified(0)
        Coda.recupera(dir, 120_000L)
        assertEquals("gps a=1 1\ngps a=2 2\n", dir.resolve("1734.lp").readText()); assertFalse(f.exists())
        dir.deleteRecursively()
    }
}
