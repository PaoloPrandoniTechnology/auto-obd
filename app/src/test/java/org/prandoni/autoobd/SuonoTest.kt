package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SuonoTest {
    @Test fun suonoMorbido() {
        val c = Suono.campioni()
        assertEquals((0.71 * Suono.HZ).toInt(), c.size)                         // poco più di due terzi di secondo
        assertTrue(abs(c[0].toInt()) < 200)                                       // parte da zero: nessuno schiocco
        assertTrue(c.maxOf { abs(it.toInt()) } <= (0.46 * Short.MAX_VALUE))      // mai al massimo
        assertTrue(c.takeLast(200).all { abs(it.toInt()) < 0.05 * Short.MAX_VALUE })   // la coda si spegne
    }
}
