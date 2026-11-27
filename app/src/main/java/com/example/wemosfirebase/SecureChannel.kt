package com.example.wemosfirebase

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Integridad de tramas: HMAC-SHA256 con clave compartida.
 * La misma clave debe configurarse en el Wemos (DEVICE_KEY).
 */
object SecureChannel {

    fun hmacSha256(key: String, data: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8))
    }

    fun hmac16(key: String, data: String): String =
        hmacSha256(key, data).joinToString("") { "%02x".format(it) }.take(16)

    fun verify(key: String, data: String, signature: String): Boolean =
        constantTimeEquals(hmac16(key, data), signature.lowercase())

    fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }

    fun sha256Hex(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
