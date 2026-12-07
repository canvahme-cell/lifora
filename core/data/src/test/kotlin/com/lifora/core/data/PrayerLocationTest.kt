package com.lifora.core.data

import com.lifora.core.data.reminders.PrayerLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrayerLocationTest {
    @Test
    fun readsRoadAreaAndCityFromOpenStreetMap() {
        val json = """
            {"display_name":"Road 5, Section 10, Mirpur, Dhaka, Dhaka Division, 1216, Bangladesh",
             "address":{"road":"Road 5","neighbourhood":"Section 10","suburb":"Mirpur","city":"Dhaka","postcode":"1216","country":"Bangladesh"}}
        """.trimIndent()
        val s = PrayerLocation.parseOsm(json)!!
        assertEquals("Road 5, Section 10, Dhaka", s.name)
        assertEquals("Road 5, Section 10, Mirpur, Dhaka, Dhaka Division, 1216", s.address)
    }

    @Test
    fun nothingUsefulGivesNull() {
        assertNull(PrayerLocation.parseOsm("""{"address":{"country":"Bangladesh"}}"""))
        assertNull(PrayerLocation.parseOsm("not json"))
    }
}
