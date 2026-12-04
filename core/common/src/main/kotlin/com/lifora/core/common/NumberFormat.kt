package com.lifora.core.common

import kotlin.math.abs

/**
 * Locale-independent number formatting used across the app.
 *
 * Grouping follows the South Asian system used in Bangladesh (12,34,567) or the
 * international system (1,234,567). Digits can be rendered as Bangla numerals.
 */
data class NumberStyle(
    val banglaDigits: Boolean = false,
    val southAsianGrouping: Boolean = true,
)

object NumberFormat {

    fun groupDigits(digits: String, southAsian: Boolean): String {
        if (digits.length <= 3) return digits
        val last3 = digits.takeLast(3)
        val rest = digits.dropLast(3)
        val groupSize = if (southAsian) 2 else 3
        val groups = ArrayList<String>()
        var end = rest.length
        while (end > 0) {
            val start = maxOf(0, end - groupSize)
            groups.add(0, rest.substring(start, end))
            end = start
        }
        return groups.joinToString(",") + "," + last3
    }

    fun formatInteger(value: Long, style: NumberStyle = NumberStyle()): String {
        val negative = value < 0
        val digits = if (value == Long.MIN_VALUE) "9223372036854775808" else abs(value).toString()
        val grouped = groupDigits(digits, style.southAsianGrouping)
        val text = (if (negative) "-" else "") + grouped
        return if (style.banglaDigits) Digits.toBangla(text) else text
    }

    /**
     * Formats an amount stored in minor units (paisa/cents).
     * Decimals are shown only when the amount has a fractional part, unless [alwaysShowDecimals].
     */
    fun formatMinor(
        amountMinor: Long,
        minorDigits: Int,
        style: NumberStyle = NumberStyle(),
        alwaysShowDecimals: Boolean = false,
    ): String {
        require(minorDigits in 0..4) { "minorDigits must be 0..4" }
        val negative = amountMinor < 0
        val absValue = if (amountMinor == Long.MIN_VALUE) Long.MAX_VALUE else abs(amountMinor)
        var factor = 1L
        repeat(minorDigits) { factor *= 10 }
        val whole = absValue / factor
        val fraction = absValue % factor
        val grouped = groupDigits(whole.toString(), style.southAsianGrouping)
        val sb = StringBuilder()
        if (negative) sb.append('-')
        sb.append(grouped)
        if (minorDigits > 0 && (fraction != 0L || alwaysShowDecimals)) {
            sb.append('.').append(fraction.toString().padStart(minorDigits, '0'))
        }
        val text = sb.toString()
        return if (style.banglaDigits) Digits.toBangla(text) else text
    }
}
