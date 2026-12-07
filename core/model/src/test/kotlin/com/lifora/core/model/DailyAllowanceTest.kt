package com.lifora.core.model

import com.lifora.core.model.finance.DailyAllowance
import org.junit.Assert.assertEquals
import org.junit.Test

class DailyAllowanceTest {
    @Test
    fun sharesWhatIsLeftOverTheDaysLeft() {
        // 30,000 budget, 12,000 spent before today, 10 days left, 500 spent today → 1,800 − 500.
        assertEquals(130_000L, DailyAllowance.today(3_000_000, 1_200_000, 50_000, 10))
        // Already over budget.
        assertEquals(-50_000L, DailyAllowance.today(1_000_000, 1_000_000, 50_000, 5))
        assertEquals(100_000L, DailyAllowance.today(100_000, 0, 0, 0))
    }
}
