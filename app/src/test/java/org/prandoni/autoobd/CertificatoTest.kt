package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator

class CertificatoTest {
    @Test fun `il certificato fatto a mano si legge, è firmato dalla sua chiave e dura 30 anni`() {
        val k = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val ora = 1_800_000_000_000L
        val c = Certificato.crea(k, ora = ora)
        c.verify(k.public)                                   // eccezione se la firma non torna
        assertEquals(k.public, c.publicKey)
        assertEquals("CN=Auto OBD", c.subjectX500Principal.name)
        assertEquals(3, c.version)
        assertTrue(c.notAfter.time - ora > 29L * 365 * 86_400_000L)     // oltre il 2049: data "generalizzata"
        c.checkValidity(java.util.Date(ora))
    }
}
