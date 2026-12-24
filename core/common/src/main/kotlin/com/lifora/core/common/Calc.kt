package com.lifora.core.common

import java.math.BigDecimal
import java.math.RoundingMode

/** What the calculator keypad does with each key, and what the sum on it is worth. Sums are Latin digits with + - × ÷ % ( ). */
object Calc {
    sealed interface Result {
        /** Nothing typed: the field becomes empty. */
        data object Empty : Result
        data class Value(val value: BigDecimal) : Result {
            /** As an amount field takes it: no grouping, no trailing zeros. */
            val text: String get() = if (value.signum() == 0) "0" else value.stripTrailingZeros().toPlainString()
        }

        /** "450 +" or an open bracket. */
        data object Unfinished : Result
        data object DividedByZero : Result
        data object Negative : Result
        data object TooBig : Result
    }

    private const val OPS = "+-×÷"
    private const val MAX_LENGTH = 60
    private const val MAX_WHOLE = 12

    private fun Char.endsValue() = isDigit() || this == ')' || this == '%'

    fun result(sum: String, decimals: Int): Result {
        if (sum.isBlank()) return Result.Empty
        val last = sum.last()
        if (!(last.endsValue() || last == '.') || sum.count { it == '(' } != sum.count { it == ')' }) return Result.Unfinished
        // A finished sum can only fail by dividing by zero.
        val v = (MoneyInput.evaluate(sum) ?: return Result.DividedByZero).setScale(decimals, RoundingMode.HALF_UP)
        return when {
            v.signum() < 0 -> Result.Negative
            v.precision() - v.scale() > MAX_WHOLE -> Result.TooBig
            else -> Result.Value(v)
        }
    }

    /** [sum] after [key]: a digit, "00", ".", an operator, "%", "()" (opens or closes, whichever fits), "C" or "⌫". */
    fun press(sum: String, key: String, decimals: Int): String {
        val next = when (key) {
            "C" -> ""
            "⌫" -> sum.dropLast(1)
            "." -> point(sum, decimals)
            "%" -> if (sum.isNotEmpty() && (sum.last().isDigit() || sum.last() == ')')) "$sum%" else sum
            "()" -> bracket(sum)
            else -> if (key[0] in OPS) operator(sum, key[0]) else key.fold(sum) { s, d -> digit(s, d, decimals) }
        }
        return if (next.length > MAX_LENGTH && next.length > sum.length) sum else next
    }

    private fun number(sum: String) = sum.takeLastWhile { it.isDigit() || it == '.' }

    private fun digit(sum: String, d: Char, decimals: Int): String {
        val n = number(sum)
        val at = if (n.isEmpty() && sum.isNotEmpty() && sum.last().endsValue()) "$sum×" else sum
        val plain = n.length == sum.length
        return when {
            n == "0" -> sum.dropLast(1) + d
            // A plain number keeps to the field's decimals; inside a sum a finer price or weight is fine.
            '.' in n -> if (n.substringAfter('.').length >= (if (plain) decimals else maxOf(decimals, 6))) sum else sum + d
            n.length >= MAX_WHOLE -> sum
            else -> at + d
        }
    }

    private fun point(sum: String, decimals: Int): String {
        val n = number(sum)
        return when {
            '.' in n || (decimals == 0 && n.length == sum.length) -> sum
            n.isNotEmpty() -> "$sum."
            sum.isNotEmpty() && sum.last().endsValue() -> "$sum×0."
            else -> sum + "0."
        }
    }

    private fun operator(sum: String, op: Char): String {
        val s = sum.trimEnd('.')
        return when {
            s.isEmpty() -> s
            s.last() == '(' -> if (op == '-') s + op else s
            s.last() in OPS -> if (s.dropLast(1).endsWith("(")) s else s.dropLast(1) + op
            else -> s + op
        }
    }

    private fun bracket(sum: String): String {
        val s = sum.trimEnd('.')
        val value = s.isNotEmpty() && s.last().endsValue()
        return when {
            value && s.count { it == '(' } > s.count { it == ')' } -> "$s)"
            value -> "$s×("
            else -> "$s("
        }
    }
}
