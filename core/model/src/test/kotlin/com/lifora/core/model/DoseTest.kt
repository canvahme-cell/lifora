package com.lifora.core.model

import com.lifora.core.model.records.Dose
import org.junit.Assert.assertEquals
import org.junit.Test

class DoseTest {
    @Test fun roundTrip() {
        assertEquals("1+0+½", Dose.frequency(listOf(1.0, 0.0, 0.5)))
        assertEquals("1½+1+2", Dose.frequency(listOf(1.5, 1.0, 2.0)))
        assertEquals(listOf(1.0, 0.0, 1.0), Dose.parse("১+০+১"))
        assertEquals(listOf(1.0, 0.0, 0.5), Dose.parse("1-0-½"))
        assertEquals(emptyList<Double>(), Dose.parse("twice a day"))
        assertEquals(listOf("08:00", "21:00"), Dose.times(listOf(1.0, 0.0, 1.0)))
    }
}
