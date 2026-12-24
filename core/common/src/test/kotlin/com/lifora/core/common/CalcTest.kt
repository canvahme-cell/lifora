package com.lifora.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalcTest {
    private fun type(vararg keys: String, decimals: Int = 2, from: String = "") = keys.fold(from) { s, k -> Calc.press(s, k, decimals) }
    private fun worth(sum: String, decimals: Int = 2) = (Calc.result(sum, decimals) as Calc.Result.Value).text

    @Test
    fun sumsAreWorkedOut() {
        assertEquals("690", worth(type("4", "5", "0", "+", "1", "2", "0", "×", "2")))
        assertEquals("100", worth("(120+80)÷2"))
        assertEquals("66.67", worth("200÷3"))
        assertEquals("66.667", worth("200÷3", 3))
        assertEquals("1200", worth("1200"))
        assertEquals("0", worth("5-5"))
    }

    @Test
    fun percentWorksLikeOnAPhone() {
        assertEquals("550", worth("500+10%"))
        assertEquals("450", worth("500-10%"))
        assertEquals("50", worth("500×10%"))
        assertEquals("0.1", worth("10%"))
        assertEquals("560", worth("500+10%+10"))
        assertEquals("505", worth("500+10%×50"))
        assertEquals("a field takes it too", 55000L, MoneyInput.toMinor(MoneyInput.sanitizeExpression("৫০০+১০%")))
    }

    @Test
    fun whatCannotBeSavedSaysWhy() {
        assertEquals(Calc.Result.Empty, Calc.result("", 2))
        listOf("450+", "(4+5", "-", "(").forEach { assertEquals(it, Calc.Result.Unfinished, Calc.result(it, 2)) }
        assertEquals(Calc.Result.DividedByZero, Calc.result("5÷0", 2))
        assertEquals(Calc.Result.Negative, Calc.result("5-9", 2))
        assertEquals(Calc.Result.TooBig, Calc.result("999999999999×999", 2))
    }

    @Test
    fun keysNeverMakeNonsense() {
        assertEquals("the newer operator wins", "5×", type("5", "+", "×"))
        assertEquals("5", type("0", "0", "5"))
        assertEquals("0.5", type(".", "5"))
        assertEquals("1.5", type("1", ".", ".", "5"))
        assertEquals("decimals of the field", "1.25", type("1", ".", "2", "5", "7"))
        assertEquals("(5+2)×3", type("()", "5", "+", "2", "()", "3"))
        assertEquals("5×(2)", type("5", "()", "2", "()"))
        assertEquals("", type("+", "%"))
        assertEquals("12", type("1", "2", "3", "⌫"))
        assertEquals("", type("1", "2", "C"))
        assertEquals("500", type("5", "00"))
    }

    /** Whatever is pressed, a finished sum has a value or a reason, and the field reads the result as the same number. */
    @Test
    fun anyKeysInAnyOrder() {
        val keys = listOf("C", "()", "%", "÷", "7", "8", "×", "4", "-", "1", "+", "00", "0", ".", "⌫")
        val r = java.util.Random(7)
        repeat(3_000) {
            var s = ""
            repeat(12) {
                s = Calc.press(s, keys[r.nextInt(keys.size)], 2)
                val v = Calc.result(s, 2)
                if (v is Calc.Result.Value) assertEquals(s, v.text.toBigDecimal().movePointRight(2).longValueExact(), MoneyInput.toMinor(v.text))
                if (v == Calc.Result.DividedByZero) assertTrue(s, '÷' in s)
            }
        }
    }
}
