package com.lifora.core.model

import com.lifora.core.model.finance.Zakat
import com.lifora.core.model.finance.ZakatInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ZakatTest {
    @Test
    fun twoAndAHalfPercentAboveNisab() {
        // Silver ৳180/g → nisab ≈ ৳110,225. Assets ৳300,000 cash + 10 g gold at ৳10,000/g, debts ৳50,000.
        val r = Zakat.calculate(
            ZakatInput(cashMinor = 300_000_00, goldGrams = 10.0, goldPricePerGramMinor = 10_000_00, silverPricePerGramMinor = 180_00, debtsDueMinor = 50_000_00),
        )
        assertEquals(350_000_00L, r.netMinor)
        assertEquals(8_750_00L, r.dueMinor)
        assertEquals(110_224_80L, r.nisabMinor)
    }

    @Test
    fun belowNisabNothingDue() {
        val r = Zakat.calculate(ZakatInput(cashMinor = 50_000_00, silverPricePerGramMinor = 180_00))
        assertFalse(r.payable)
        assertEquals(0L, r.dueMinor)
    }
}
