package com.lifora.core.security.vault

import java.net.URLDecoder
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Two-factor codes (RFC 6238 TOTP), as shown by Google Authenticator. */
object Totp {
    data class Params(val secret: ByteArray, val digits: Int = 6, val period: Int = 30, val algorithm: String = "SHA1")

    /** Accepts a plain Base32 secret or an otpauth:// URI. Returns null when it cannot be read. */
    fun parse(input: String): Params? {
        val text = input.trim()
        if (text.startsWith("otpauth://", ignoreCase = true)) {
            val query = text.substringAfter('?', "")
            val q = query.split('&').mapNotNull {
                val k = it.substringBefore('=', "")
                if (k.isEmpty()) null else k.lowercase() to URLDecoder.decode(it.substringAfter('='), "UTF-8")
            }.toMap()
            val secret = q["secret"]?.let { base32Decode(it) } ?: return null
            return Params(
                secret,
                digits = q["digits"]?.toIntOrNull()?.takeIf { it in 6..8 } ?: 6,
                period = q["period"]?.toIntOrNull()?.takeIf { it in 10..120 } ?: 30,
                algorithm = when (q["algorithm"]?.uppercase()) { "SHA256" -> "SHA256"; "SHA512" -> "SHA512"; else -> "SHA1" },
            )
        }
        return base32Decode(text)?.let { Params(it) }
    }

    fun code(p: Params, timeMillis: Long): String {
        val counter = timeMillis / 1000 / p.period
        val mac = Mac.getInstance("Hmac${p.algorithm}")
        mac.init(SecretKeySpec(p.secret, "RAW"))
        val hash = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array())
        val offset = hash.last().toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        var mod = 1
        repeat(p.digits) { mod *= 10 }
        return (binary % mod).toString().padStart(p.digits, '0')
    }

    fun secondsLeft(p: Params, timeMillis: Long): Int = p.period - ((timeMillis / 1000) % p.period).toInt()

    fun base32Decode(input: String): ByteArray? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val clean = input.uppercase().filter { it != ' ' && it != '-' && it != '=' }
        if (clean.isEmpty() || clean.any { it !in alphabet }) return null
        var buffer = 0
        var bits = 0
        val out = java.io.ByteArrayOutputStream()
        for (c in clean) {
            buffer = (buffer shl 5) or alphabet.indexOf(c)
            bits += 5
            if (bits >= 8) {
                out.write((buffer shr (bits - 8)) and 0xFF)
                bits -= 8
            }
        }
        return out.toByteArray()
    }
}
