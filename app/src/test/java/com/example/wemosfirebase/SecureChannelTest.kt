package com.example.wemosfirebase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureChannelTest {

    private val clave = "CAMBIA_ESTA_CLAVE_2026"

    @Test
    fun hmac16_esDeterministicoYAbreviado() {
        val firma = SecureChannel.hmac16(clave, "1|PING|{}|1700000000")
        assertEquals("9a77f9162ac9e347", firma)
        assertEquals(16, firma.length)
    }

    @Test
    fun verify_aceptaFirmaCorrectaYRechazaManipulada() {
        val base = "7|CMD|{\"cmd\":\"OPEN\"}|1700000123"
        val firma = SecureChannel.hmac16(clave, base)
        assertTrue(SecureChannel.verify(clave, base, firma))
        assertFalse(SecureChannel.verify(clave, base, "0000000000000000"))
        assertFalse(SecureChannel.verify(clave, "$base|extra", firma))
        assertFalse(SecureChannel.verify("otra-clave", base, firma))
    }

    @Test
    fun verify_esCaseInsensitiveConLaFirmaRecibida() {
        val base = "3|TELEMETRIA|{\"dist\":15}|1700000200"
        val firma = SecureChannel.hmac16(clave, base)
        assertTrue(SecureChannel.verify(clave, base, firma.uppercase()))
    }

    @Test
    fun sha256Hex_coincideConVectorConocido() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            SecureChannel.sha256Hex("abc")
        )
    }

    @Test
    fun constantTimeEquals_comparaLargoYContenido() {
        assertTrue(SecureChannel.constantTimeEquals("abc123", "abc123"))
        assertFalse(SecureChannel.constantTimeEquals("abc123", "abc124"))
        assertFalse(SecureChannel.constantTimeEquals("abc", "abc "))
    }
}
