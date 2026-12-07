package com.lifora.core.model

import com.lifora.core.model.records.Bazar
import com.lifora.core.model.records.BazarData
import com.lifora.core.model.records.BazarItem
import com.lifora.core.model.records.BazarPayment
import com.lifora.core.model.records.BazarList
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class BazarTest {
    private val trip = BazarData(
        items = listOf(
            BazarItem("1", "Rice", "5", "kg", expectedMinor = 35_000, actualMinor = 36_000, bought = true, categoryId = "cat_groceries"),
            BazarItem("2", "Onion", "1", "kg", actualMinor = 22_000, bought = true, groupId = "g", categoryId = "cat_groceries"),
            BazarItem("3", "Garlic", actualMinor = 0, bought = true, groupId = "g", categoryId = "cat_groceries"),
            BazarItem("4", "Napa", "10", actualMinor = 12_000, bought = true, categoryId = "cat_medicine"),
            BazarItem("5", "Fish", expectedMinor = 50_000),
        ),
        payments = listOf(BazarPayment("bkash", 50_000), BazarPayment("cash", 15_000)),
    )

    @Test
    fun totalsAndGroups() {
        assertEquals(70_000L, Bazar.spent(trip))
        assertEquals(65_000L, Bazar.paid(trip))
        assertEquals(5_000L, Bazar.credit(trip))
        val lots = Bazar.lots(trip)
        assertEquals(listOf("Rice (5 kg)", "Onion (1 kg) + Garlic", "Napa (10)"), lots.map { it.name })
    }

    @Test
    fun eachPaymentIsSplitByCategoryAndTotalsMatch() {
        val charges = Bazar.allocate(Bazar.lots(trip), trip.payments, Bazar.credit(trip))
        // bKash 500: rice 360 + onion group 140 (groceries); cash 150: rest of the group 80 + napa 70; credit 50: napa.
        assertEquals(listOf("bkash" to "cat_groceries", "cash" to "cat_groceries", "cash" to "cat_medicine", null to "cat_medicine"), charges.map { it.accountId to it.categoryId })
        assertEquals(listOf(50_000L, 8_000L, 7_000L, 5_000L), charges.map { it.totalMinor })
        assertEquals(Bazar.spent(trip), charges.sumOf { it.totalMinor })
        assertEquals(true, charges.last().credit)
    }

    @Test
    fun groupsAreCheckedOutTogetherAndListHelpers() {
        assertEquals(setOf("2", "3"), Bazar.withGroups(trip, setOf("3")))
        assertEquals(setOf("1", "2", "3"), Bazar.withGroups(trip, setOf("1", "2")))
        assertEquals(listOf("Fish"), Bazar.toGet(trip).map { it.name })
        assertEquals(22_000L, Bazar.lots(trip.items.filter { it.groupId == "g" }).single().amountMinor)
        assertEquals("10" to "tablet", com.lifora.core.model.records.BazarList.splitQuantity("10 tablet"))
        assertEquals("2.5" to "kg", com.lifora.core.model.records.BazarList.splitQuantity("২.৫kg"))
        assertEquals("5", com.lifora.core.model.records.BazarList.addQuantity("2", "3"))
        assertEquals(com.lifora.core.model.records.BazarList.Shelf.MEDICINE, com.lifora.core.model.records.BazarList.shelfOf("sys:medicine"))
        assertEquals(true, com.lifora.core.model.records.ProductCatalog.all.size > 200)
        val hits = com.lifora.core.model.records.BazarList.match(com.lifora.core.model.records.ProductCatalog.all, "pot", { it.bn }, { it.en })
        assertEquals("আলু", hits.first().bn)
    }

    @Test
    fun banglishTypingFindsBanglaNames() {
        assertTrue(BazarList.banglishFits("আলু", "alu"))
        assertTrue(BazarList.banglishFits("পেঁয়াজ", "piyaj"))
        assertTrue(BazarList.banglishFits("পেঁয়াজ", "peyaz"))
        assertTrue(BazarList.banglishFits("মুরগির ডিম", "dim"))
        assertTrue(BazarList.banglishFits("সয়াবিন তেল", "soybean"))
        assertFalse(BazarList.banglishFits("আলু", "dim"))
        val names = com.lifora.core.model.records.ProductCatalog.all
        assertEquals("আলু", BazarList.match(names, "alu", { it.bn }, { it.en }, 3).first().bn)
        assertTrue(com.lifora.core.model.records.ProductCatalog.popular.all { com.lifora.core.model.records.ProductCatalog.find(it) != null })
    }

    @Test
    fun spokenBazarItems() {
        assertEquals(Triple("আলু", "2", "কেজি"), BazarList.spoken("আলু দুই কেজি"))
        assertEquals(Triple("ডিম", "1", "ডজন"), BazarList.spoken("১ ডজন ডিম"))
        assertEquals(Triple("সয়াবিন তেল", "", ""), BazarList.spoken("সয়াবিন তেল"))
        assertEquals(Triple("onion", "2", "কেজি"), BazarList.spoken("onion 2 kg"))
    }
}
