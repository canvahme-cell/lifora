package com.lifora.core.model

import com.lifora.core.model.finance.BdTax
import com.lifora.core.model.finance.PayFirst
import com.lifora.core.model.finance.RepeatRule
import com.lifora.core.model.finance.Subscriptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Planning2Test {
    @Test
    fun bangladeshTaxEstimate() {
        // ৳8,00,000 general: 1,00,000×5% + 3,50,000×10% = 5,000 + 35,000 = ৳40,000; rebate min(24,000; 15% of 1,00,000 = 15,000) = 15,000.
        val r = BdTax.estimate(800_000_00, BdTax.Payer.GENERAL, BdTax.Area.DHAKA_CTG_CITY, 100_000_00)
        assertEquals(40_000_00L, r.grossTax)
        assertEquals(15_000_00L, r.rebate)
        assertEquals(25_000_00L, r.payable)
        // Just over the threshold: the minimum tax applies.
        assertEquals(5_000_00L, BdTax.estimate(360_000_00, BdTax.Payer.GENERAL, BdTax.Area.DHAKA_CTG_CITY, 0).payable)
        assertEquals(0L, BdTax.estimate(300_000_00, BdTax.Payer.GENERAL, BdTax.Area.ELSEWHERE, 0).payable)
    }

    @Test
    fun subscriptionsAndPayFirst() {
        assertTrue(Subscriptions.isSubscription("Netflix monthly"))
        assertFalse(Subscriptions.isSubscription("বাসা ভাড়া"))
        assertEquals(12_000L, Subscriptions.yearly(1_000, RepeatRule.MONTHLY, 1))
        val m = PayFirst.month(5_000_000, 20, 400_000)
        assertEquals(1_000_000L, m.target)
        assertEquals(600_000L, m.left)
    }
}
