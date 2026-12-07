package com.lifora.core.model

import com.lifora.core.model.prayer.Qibla
import org.junit.Assert.assertEquals
import org.junit.Test

class QiblaTest {
    @Test
    fun bearings() {
        assertEquals(277.5, Qibla.bearing(23.8103, 90.4125), 1.0) // Dhaka
        assertEquals(119.0, Qibla.bearing(51.5074, -0.1278), 1.0) // London
        assertEquals(58.5, Qibla.bearing(40.7128, -74.0060), 1.0) // New York
        assertEquals(10.0, Qibla.turn(20.0, 10.0), 0.001)
        assertEquals(-20.0, Qibla.turn(350.0, 10.0), 0.001)
        assertEquals(5000.0, Qibla.km(23.8103, 90.4125), 250.0)
    }
}
