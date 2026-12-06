package com.lifora.core.model

import com.lifora.core.model.records.Vital
import com.lifora.core.model.records.VitalFlag
import com.lifora.core.model.records.VitalType
import com.lifora.core.model.records.Vitals
import org.junit.Assert.assertEquals
import org.junit.Test

class VitalsTest {
    @Test
    fun flagsOutOfRangeValues() {
        assertEquals(VitalFlag.HIGH, Vitals.flag(Vital(VitalType.BP, 150.0, 95.0, 0)))
        assertEquals(VitalFlag.NORMAL, Vitals.flag(Vital(VitalType.BP, 120.0, 80.0, 0)))
        assertEquals(VitalFlag.LOW, Vitals.flag(Vital(VitalType.SUGAR, 3.2, at = 0)))
        assertEquals(-2.5, Vitals.change(listOf(Vital(VitalType.WEIGHT, 72.5, at = 1), Vital(VitalType.WEIGHT, 70.0, at = 2)))!!, 0.001)
    }
}
