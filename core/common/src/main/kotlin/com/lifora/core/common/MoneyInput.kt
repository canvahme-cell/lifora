package com.lifora.core.common

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** Parses what the user typed into an amount field (Latin or Bangla digits, commas allowed, simple sums allowed). */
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

    /**
     * Like [sanitize] but keeps a calculation: digits, points and + − × ÷ ( ). "500+250×2" stays as typed (× and ÷
     * are shown; * and / are turned into them). Plain numbers come out exactly as [sanitize] would give them.
     */
    fun sanitizeExpression(text: String, minorDigits: Int = 2): String {
        val latin = Digits.toLatin(text).replace('*', '×').replace('x', '×').replace('X', '×').replace('/', '÷').replace('−', '-').replace('।', '.')
        if (latin.none { it in OPS || it == '(' || it == ')' }) return sanitize(latin, minorDigits)
        val sb = StringBuilder()
        for (c in latin) {
            if (sb.length >= 60) break
            when {
                c in '0'..'9' || c == '.' || c == '(' || c == ')' -> sb.append(c)
                c in OPS -> {
                    // Two operators in a row: the newer one wins (except a minus after an opening bracket).
                    if (sb.isNotEmpty() && sb.last() in OPS) sb.setLength(sb.length - 1)
                    if (sb.isEmpty() && c != '-') continue
                    sb.append(c)
                }
            }
        }
        return sb.toString()
    }

    /** True when [text] is a calculation, not a plain number. */
    fun isExpression(text: String): Boolean = Digits.toLatin(text).trimStart('-').any { it in OPS || it == '*' || it == '/' || it == '(' }

    /** The value of a plain number or a calculation such as "500+250×2" or "(120+80)÷2"; null when incomplete. */
    fun evaluate(text: String): BigDecimal? {
        val t = Digits.toLatin(text).replace(",", "").replace(" ", "").replace('*', '×').replace('/', '÷').replace('−', '-').replace('।', '.')
        if (t.isEmpty()) return null
        return runCatching { Parser(t).parse() }.getOrNull()
    }

    /** Returns the amount in minor units, or null when empty/invalid. Calculations are worked out first. */
    fun toMinor(text: String, minorDigits: Int = 2): Long? {
        if (isExpression(text)) {
            val v = evaluate(text) ?: return null
            return runCatching { v.setScale(minorDigits, RoundingMode.HALF_UP).movePointRight(minorDigits).longValueExact() }.getOrNull()
        }
        val clean = sanitize(text, minorDigits).trimEnd('.')
        if (clean.isEmpty()) return null
        return runCatching { BigDecimal(clean).movePointRight(minorDigits).longValueExact() }.getOrNull()
    }

    /** Text for editing an existing amount (no grouping, no trailing zeros). */
    fun fromMinor(amountMinor: Long, minorDigits: Int = 2): String =
        BigDecimal.valueOf(amountMinor).movePointLeft(minorDigits).stripTrailingZeros().toPlainString()

    private const val OPS = "+-×÷"

    /** expr := term (('+'|'-') term)*; term := factor (('×'|'÷') factor)*; factor := '-'? (number | '(' expr ')'). */
    private class Parser(val s: String) {
        var i = 0
        fun parse(): BigDecimal {
            val v = expr()
            require(i == s.length)
            return v
        }

        private fun expr(): BigDecimal {
            var v = term()
            while (i < s.length && (s[i] == '+' || s[i] == '-')) {
                val op = s[i++]
                val r = term()
                v = if (op == '+') v + r else v - r
            }
            return v
        }

        private fun term(): BigDecimal {
            var v = factor()
            while (i < s.length && (s[i] == '×' || s[i] == '÷')) {
                val op = s[i++]
                val r = factor()
                v = if (op == '×') v.multiply(r) else {
                    require(r.signum() != 0)
                    v.divide(r, MathContext.DECIMAL64)
                }
            }
            return v
        }

        private fun factor(): BigDecimal {
            require(i < s.length)
            if (s[i] == '-') { i++; return factor().negate() }
            if (s[i] == '(') {
                i++
                val v = expr()
                require(i < s.length && s[i] == ')')
                i++
                return v
            }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            require(i > start)
            return BigDecimal(s.substring(start, i))
        }
    }
}
