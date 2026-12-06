package com.lifora.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiAdviceTest {
    private val a = RouteStep("c1", "big")
    private val b = RouteStep("c2", "small")

    @Test
    fun putsReliableCheapModelsFirst() {
        val stats = listOf(StepStats("c1", "big", 10, 6, 50_000, 30_000), StepStats("c2", "small", 10, 10, 5_000, 10_000))
        assertEquals(listOf(b, a), AiAdvice.suggest(listOf(a, b), stats))
        assertNull(AiAdvice.suggest(listOf(b, a), stats))
    }

    @Test
    fun needsEnoughHistory() {
        assertNull(AiAdvice.suggest(listOf(a, b), listOf(StepStats("c2", "small", 2, 2, 0, 0))))
    }
}
