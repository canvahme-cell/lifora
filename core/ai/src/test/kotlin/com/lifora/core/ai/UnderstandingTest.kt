package com.lifora.core.ai

import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class UnderstandingTest {
    private val lists = Understanding.Lists(
        accounts = mapOf("a1" to Understanding.Lists.Named("id-cash", "Cash", "CASH"), "a2" to Understanding.Lists.Named("id-bkash", "দোকানের বিকাশ", "BKASH, for দোকান")),
        businesses = mapOf("b1" to Understanding.Lists.Named("id-shop", "দোকান")),
        categories = mapOf("c1" to Understanding.Lists.Named("id-groceries", "groceries", "expense")),
        people = listOf("রহিম"),
    )

    private fun p(account: String? = null, category: String? = null) = SmartProposal(SmartKind.EXPENSE, 0.9, "x", "", accountId = account, categoryId = category)

    @Test
    fun codesBecomeRealIds() {
        val r = lists.resolve(p("a2", "C1"))
        assertEquals("id-bkash", r.accountId)
        assertEquals("id-groceries", r.categoryId)
        assertTrue(r.unsure.isEmpty())
        assertEquals("a name works too", "id-cash", lists.resolve(p("cash")).accountId)
    }

    @Test
    fun anUnknownCodeIsLeftToTheUser() {
        val r = lists.resolve(p("a9", null))
        assertNull(r.accountId)
        assertEquals(listOf("account"), r.unsure)
    }

    @Test
    fun theUsersOwnListsMomentRulesAndHabitsAreInThePrompt() {
        val t = Understanding.prompt(LocalDateTime.of(2026, 12, 24, 9, 5), lists, listOf("\"চাল\" → EXPENSE, c1"), listOf("when it has \"x\" → NOTE"))
        listOf("Thursday 2026-12-24 09:05", "a2 = দোকানের বিকাশ (BKASH, for দোকান)", "b1 = দোকান", "c1 = groceries (expense)", "রহিম", "\"চাল\" → EXPENSE, c1", "when it has \"x\"").forEach { assertTrue(it, it in t) }
        assertTrue("ids are never typed by the AI", "id-cash" !in t)
        SmartKind.entries.forEach { assertTrue(it.name, it.name in t) }
    }
}
