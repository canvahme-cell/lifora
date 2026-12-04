package com.lifora.core.common

import java.security.SecureRandom

/**
 * Record IDs are UUID v7 strings generated on the device: time-ordered, so new rows sort
 * naturally, and random enough that two offline devices never produce the same ID.
 */
object Ids {
    private val random = SecureRandom()

    fun newId(nowMillis: Long = System.currentTimeMillis()): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        // 48-bit big-endian Unix timestamp in milliseconds.
        for (i in 0 until 6) {
            bytes[i] = (nowMillis ushr (40 - 8 * i)).toByte()
        }
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x70).toByte() // version 7
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte() // RFC 4122 variant
        return format(bytes)
    }

    private fun format(b: ByteArray): String {
        val hex = "0123456789abcdef"
        val sb = StringBuilder(36)
        for (i in b.indices) {
            if (i == 4 || i == 6 || i == 8 || i == 10) sb.append('-')
            val v = b[i].toInt() and 0xFF
            sb.append(hex[v ushr 4]).append(hex[v and 0x0F])
        }
        return sb.toString()
    }
}
