package org.prandoni.autoobd

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Il certificato con cui Auto OBD si presenta al debug wireless del telefono: autofirmato, RSA con SHA-256.
 * Android non ha un modo pubblico per farlo e una libreria intera sarebbe troppo: bastano poche righe di DER.
 */
object Certificato {
    private fun lunghezza(n: Int): ByteArray = if (n < 0x80) byteArrayOf(n.toByte())
        else BigInteger.valueOf(n.toLong()).toByteArray().dropWhile { it == 0.toByte() }.toByteArray().let { byteArrayOf((0x80 or it.size).toByte()) + it }
    private fun tlv(tag: Int, v: ByteArray) = byteArrayOf(tag.toByte()) + lunghezza(v.size) + v
    private fun seq(vararg parti: ByteArray) = tlv(0x30, ByteArrayOutputStream().apply { parti.forEach { write(it) } }.toByteArray())
    private fun data(t: Long, generalizzata: Boolean) = tlv(if (generalizzata) 0x18 else 0x17,
        SimpleDateFormat(if (generalizzata) "yyyyMMddHHmmss'Z'" else "yyMMddHHmmss'Z'", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(t)).toByteArray())

    // 1.2.840.113549.1.1.11 sha256WithRSAEncryption, con parametri NULL
    private val SHA256_RSA = seq(tlv(0x06, byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B)), byteArrayOf(0x05, 0x00))

    fun crea(k: KeyPair, nome: String = "Auto OBD", ora: Long = System.currentTimeMillis()): X509Certificate {
        // CN = nome (2.5.4.3), come stringa UTF-8
        val chi = seq(tlv(0x31, seq(tlv(0x06, byteArrayOf(0x55, 0x04, 0x03)), tlv(0x0C, nome.toByteArray()))))
        val tbs = seq(
            tlv(0xA0, tlv(0x02, byteArrayOf(2))),                       // versione 3
            tlv(0x02, BigInteger.valueOf(ora / 1000).toByteArray()),    // numero di serie positivo
            SHA256_RSA, chi,
            seq(data(ora - 86_400_000L, false), data(ora + 30L * 365 * 86_400_000L, true)),     // valido 30 anni
            chi, k.public.encoded)
        val firma = Signature.getInstance("SHA256withRSA").run { initSign(k.private); update(tbs); sign() }
        val der = seq(tbs, SHA256_RSA, tlv(0x03, byteArrayOf(0) + firma))
        return CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream()) as X509Certificate
    }
}
