package com.lifora.core.model

import com.lifora.core.model.prayer.Mosque
import com.lifora.core.model.prayer.Mosques
import com.lifora.core.model.prayer.Prayer
import com.lifora.core.model.prayer.SavedSpot
import com.lifora.core.model.prayer.SavedSpots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class MosquesTest {
    private val base = mapOf(Prayer.DHUHR to "+20", Prayer.ASR to "+15")
    private val office = Mosque("o", "Office", 23.80, 90.41, jamaat = mapOf("ASR" to "16:30"), jumuah = "13:15", walkMinutes = 5)

    @Test
    fun fridayUsesJumuahAndMosquesTheirOwnTimes() {
        val friday = LocalDate.of(2026, 12, 11)
        val monday = LocalDate.of(2026, 12, 7)
        assertEquals("13:30", Mosques.jamaatSlot(base, null, "13:30", Prayer.DHUHR, friday))
        assertEquals("+20", Mosques.jamaatSlot(base, null, "13:30", Prayer.DHUHR, monday))
        assertEquals("13:15", Mosques.jamaatSlot(base, office, "", Prayer.DHUHR, friday))
        assertEquals("16:30", Mosques.jamaatSlot(base, office, "", Prayer.ASR, monday))
        assertEquals("+20", Mosques.jamaatSlot(base, office, "", Prayer.DHUHR, monday))
    }

    @Test
    fun nearestMosqueAndNamedSpots() {
        assertEquals("o", Mosques.nearest(listOf(office), 23.801, 90.411)?.id)
        assertNull(Mosques.nearest(listOf(office), 23.90, 90.41))
        assertEquals("Home", SavedSpots.nameAt(listOf(SavedSpot("Home", 23.75, 90.37)), 23.7505, 90.3702))
        assertNull(SavedSpots.nameAt(listOf(SavedSpot("Home", 23.75, 90.37)), 23.76, 90.37))
    }

    @Test
    fun qazaCountsOnlyDaysWithTicksMinusMadeUp() {
        val today = LocalDate.of(2026, 12, 7)
        val ticks = mapOf(
            today.minusDays(1) to setOf("FAJR", "DHUHR", "ASR", "MAGHRIB"),
            today.minusDays(2) to setOf("DHUHR", "ASR", "MAGHRIB", "ISHA"),
        )
        val left = Mosques.qazaLeft(ticks, mapOf("FAJR" to 1), today)
        assertEquals(0, left[Prayer.FAJR])
        assertEquals(1, left[Prayer.ISHA])
        assertEquals(0, left[Prayer.DHUHR])
    }
}
