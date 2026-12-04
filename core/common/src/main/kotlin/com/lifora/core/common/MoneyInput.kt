package com.lifora.core.common

import java.math.BigDecimal

/** Parses what the user typed into an amount field (Latin or Bangla digits, commas allowed). */
object MoneyInput {

    /** Keeps only digits and one decimal point, converting Bangla digits, and limits decimals. */
    fun sanitize(text: String, minorDigits: Int = 2): String {
        val latin = Digits.toLatin(text)
        val sb = StringBuilder()
        var dot = false
        var decimals = 0
        for (c in latin) {
            when {
                c in '0'..'9' -> {
                    if (dot) {
                        if (decimals >= minorDigits) continue
                        decimals++
                    }
                    if (sb.length >= 15) continue
                    sb.append(c)
                }
                (c == '.' || c == '।') && !dot && minorDigits > 0 -> {
                    dot = true
                    if (sb.isEmpty()) sb.append('0')
                    sb.append('.')
                }
            }
        }
        return sb.toString()
    }

    /** Returns the amount in minor units, or null when empty/invalid. */
    fun toMinor(text: String, minorDigits: Int = 2): Long? {
        val clean = sanitize(text, minorDigits).trimEnd('.')
        if (clean.isEmpty()) return null
        return runCatching { BigDecimal(clean).movePointRight(minorDigits).longValueExact() }.getOrNull()
    }

    /** Text for editing an existing amount (no grouping, no trailing zeros). */
    fun fromMinor(amountMinor: Long, minorDigits: Int = 2): String =
        BigDecimal.valueOf(amountMinor).movePointLeft(minorDigits).stripTrailingZeros().toPlainString()
}
